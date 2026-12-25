package com.doubao.tvappmanager;

/**
 * v9.0：純 Java 的 QR Code 產生器（byte mode，版本 1~12，ECC L／M）。
 *
 * <p>為甚麼要自己寫：本專案零第三方依賴（沒有 ZXing、沒有 AndroidX），
 * 但「掃碼推送」必須在電視上把 {@code http://192.168.x.x:8080/xxxx} 畫成 QR，
 * 手機一掃就開上傳頁 —— 否則用戶要拿遙控器逐個字打 IP，等於冇做。</p>
 *
 * <p>做法照 ISO/IEC 18004：模式＋字數＋資料 → Reed-Solomon 糾錯 → 交錯 →
 * 鋪入矩陣（定位圖、時序、校正圖、格式資訊、版本資訊）→ 八個遮罩逐個算罰分取最好。
 * 只實作 byte mode，因為只需要放網址；矩陣以 {@link #get(int, int)} 對外，
 * 由 {@link QrView} 放大畫到 Canvas。</p>
 */
public final class QrCode {

    public static final int ECC_L = 0;
    public static final int ECC_M = 1;

    /** 每個版本的校正圖中心座標（版本 1 沒有校正圖）。 */
    private static final int[][] ALIGN = {
            {},
            {6, 18}, {6, 22}, {6, 26}, {6, 30}, {6, 34},
            {6, 22, 38}, {6, 24, 42}, {6, 26, 46}, {6, 28, 50},
            {6, 30, 54}, {6, 32, 58}
    };

    /**
     * 每個版本／糾錯級的分塊表：{每塊糾錯碼字, 第1組塊數, 第1組資料碼字,
     * 第2組塊數, 第2組資料碼字}。數字由 python-qrcode 的 rs_blocks() 匯出後核對，
     * 避免手抄出錯。
     */
    private static final int[][] BLOCKS_L = {
            {7, 1, 19, 0, 0}, {10, 1, 34, 0, 0}, {15, 1, 55, 0, 0}, {20, 1, 80, 0, 0},
            {26, 1, 108, 0, 0}, {18, 2, 68, 0, 0}, {20, 2, 78, 0, 0}, {24, 2, 97, 0, 0},
            {30, 2, 116, 0, 0}, {18, 2, 68, 2, 69}, {20, 4, 81, 0, 0}, {24, 2, 92, 2, 93}
    };

    private static final int[][] BLOCKS_M = {
            {10, 1, 16, 0, 0}, {16, 1, 28, 0, 0}, {26, 1, 44, 0, 0}, {18, 2, 32, 0, 0},
            {24, 2, 43, 0, 0}, {16, 4, 27, 0, 0}, {18, 4, 31, 0, 0}, {22, 2, 38, 2, 39},
            {22, 3, 36, 2, 37}, {26, 4, 43, 1, 44}, {30, 1, 50, 4, 51}, {22, 6, 36, 2, 37}
    };

    private static final int MAX_VERSION = 12;

    private final int version;
    private final int ecc;
    private final int size;
    private final boolean[][] modules;
    private final boolean[][] isFunction;

    private QrCode(int version, int ecc) {
        this.version = version;
        this.ecc = ecc;
        this.size = version * 4 + 17;
        this.modules = new boolean[size][size];
        this.isFunction = new boolean[size][size];
    }

    /** 對外入口：自動選最小版本，自動選遮罩。 */
    public static QrCode encode(String text, int eccLevel) {
        return encode(text, eccLevel, 0, -1);
    }

    /**
     * @param forcedVersion 0 = 自動；否則強制用該版本（測試用）
     * @param forcedMask    -1 = 自動算罰分；0~7 = 強制該遮罩（測試用）
     */
    public static QrCode encode(String text, int eccLevel, int forcedVersion, int forcedMask) {
        byte[] data = utf8(text);
        int version = forcedVersion;
        if (version <= 0) {
            for (int v = 1; v <= MAX_VERSION; v++) {
                int ccBits = v <= 9 ? 8 : 16;
                long need = 4L + ccBits + 8L * data.length;
                if (need <= 8L * dataCodewords(v, eccLevel)) {
                    version = v;
                    break;
                }
            }
        }
        if (version <= 0 || version > MAX_VERSION) {
            // 放不下：截短再試一次（正常網址不會走到這裡）
            return encode(text.length() > 60 ? text.substring(0, 60) : text, eccLevel, 0, forcedMask);
        }

        QrCode qr = new QrCode(version, eccLevel);
        byte[] all = buildCodewords(data, version, eccLevel);
        byte[] base = qr.pickInitialMaskBytes(all);
        int mask = forcedMask;
        if (mask < 0) mask = qr.chooseMask(base);
        qr.paint(base, mask);
        return qr;
    }

    public int version() {
        return version;
    }

    public int size() {
        return size;
    }

    /** x = 列（0 起，由左至右），y = 行（0 起，由上至下）。true = 深色。 */
    public boolean get(int x, int y) {
        if (x < 0 || y < 0 || x >= size || y >= size) return false;
        return modules[y][x];
    }

    // ------------------------------------------------------------------ 編碼

    private static int dataCodewords(int version, int ecc) {
        int[] b = table(ecc)[version - 1];
        return b[1] * b[2] + b[3] * b[4];
    }

    private static int[][] table(int ecc) {
        return ecc == ECC_M ? BLOCKS_M : BLOCKS_L;
    }

    private static byte[] buildCodewords(byte[] data, int version, int ecc) {
        int[] b = table(ecc)[version - 1];
        int ecLen = b[0];
        int totalData = b[1] * b[2] + b[3] * b[4];

        // 1. 位元流：0100（byte mode）＋ 字數 ＋ 內容
        int ccBits = version <= 9 ? 8 : 16;
        BitBuf bb = new BitBuf(totalData * 8 + 32);
        bb.append(0x4, 4);
        bb.append(data.length, ccBits);
        for (byte x : data) bb.append(x & 0xFF, 8);
        // 2. 終止符與補位
        int cap = totalData * 8;
        int term = Math.min(4, cap - bb.length());
        bb.append(0, term);
        bb.append(0, (8 - bb.length() % 8) % 8);
        for (int pad = 0xEC; bb.length() < cap; pad ^= 0xEC ^ 0x11) bb.append(pad, 8);

        byte[] dat = bb.bytes();

        // 3. 分塊 + 每塊 Reed-Solomon
        int nBlocks = b[1] + b[3];
        byte[][] dataBlocks = new byte[nBlocks][];
        byte[][] ecBlocks = new byte[nBlocks][];
        int off = 0;
        for (int i = 0; i < nBlocks; i++) {
            int len = i < b[1] ? b[2] : b[4];
            byte[] blk = new byte[len];
            System.arraycopy(dat, off, blk, 0, len);
            off += len;
            dataBlocks[i] = blk;
            ecBlocks[i] = reedSolomon(blk, ecLen);
        }

        // 4. 交錯：先資料（逐位元組輪流），後糾錯
        byte[] out = new byte[totalData + nBlocks * ecLen];
        int p = 0;
        int maxData = Math.max(b[2], b[4]);
        for (int i = 0; i < maxData; i++) {
            for (int k = 0; k < nBlocks; k++) {
                if (i < dataBlocks[k].length) out[p++] = dataBlocks[k][i];
            }
        }
        for (int i = 0; i < ecLen; i++) {
            for (int k = 0; k < nBlocks; k++) out[p++] = ecBlocks[k][i];
        }
        return out;
    }

    private static byte[] utf8(String s) {
        try {
            return s.getBytes("UTF-8");
        } catch (Throwable t) {
            return s.getBytes();
        }
    }

    /** 有限體 GF(2^8) 乘法，模數 0x11D。 */
    private static int gfMul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z & 0xFF;
    }

    /** 產生 degree 次生成多項式（省略最高次項的 1）。 */
    private static byte[] generator(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < result.length; j++) {
                result[j] = (byte) gfMul(result[j] & 0xFF, root);
                if (j + 1 < result.length) result[j] ^= result[j + 1];
            }
            root = gfMul(root, 0x02);
        }
        return result;
    }

    private static byte[] reedSolomon(byte[] data, int ecLen) {
        byte[] gen = generator(ecLen);
        byte[] rem = new byte[ecLen];
        for (byte value : data) {
            int factor = (value ^ rem[0]) & 0xFF;
            System.arraycopy(rem, 1, rem, 0, ecLen - 1);
            rem[ecLen - 1] = 0;
            for (int i = 0; i < ecLen; i++) {
                rem[i] ^= (byte) gfMul(gen[i] & 0xFF, factor);
            }
        }
        return rem;
    }

    // ------------------------------------------------------------------ 矩陣

    private byte[] pickInitialMaskBytes(byte[] codewords) {
        return codewords;
    }

    private int chooseMask(byte[] codewords) {
        int best = 0;
        int bestScore = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            clear();
            paint(codewords, m);
            int s = penalty();
            if (s < bestScore) {
                bestScore = s;
                best = m;
            }
        }
        clear();
        return best;
    }

    private void clear() {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                modules[y][x] = false;
                isFunction[y][x] = false;
            }
        }
    }

    private void paint(byte[] codewords, int mask) {
        clear();
        drawFunctionPatterns();
        drawCodewords(codewords);
        applyMask(mask);
        drawFormatBits(mask);
        drawVersionBits();
    }

    private void setFunction(int x, int y, boolean dark) {
        if (x < 0 || y < 0 || x >= size || y >= size) return;
        modules[y][x] = dark;
        isFunction[y][x] = true;
    }

    private void drawFunctionPatterns() {
        for (int i = 0; i < size; i++) {
            setFunction(6, i, i % 2 == 0);
            setFunction(i, 6, i % 2 == 0);
        }
        drawFinder(3, 3);
        drawFinder(size - 4, 3);
        drawFinder(3, size - 4);

        int[] pos = ALIGN[version - 1];
        int n = pos.length;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                boolean corner = (i == 0 && j == 0) || (i == 0 && j == n - 1)
                        || (i == n - 1 && j == 0);
                if (!corner) drawAlignment(pos[i], pos[j]);
            }
        }
        drawFormatBits(0);
        drawVersionBits();
    }

    private void drawFinder(int cx, int cy) {
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                setFunction(cx + dx, cy + dy, dist != 2 && dist != 4);
            }
        }
    }

    private void drawAlignment(int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                setFunction(cx + dx, cy + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
            }
        }
    }

    private void drawFormatBits(int mask) {
        int eccFormat = ecc == ECC_M ? 0 : 1;   // L = 01, M = 00
        int data = (eccFormat << 3) | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = ((data << 10) | rem) ^ 0x5412;

        for (int i = 0; i <= 5; i++) setFunction(8, i, bit(bits, i));
        setFunction(8, 7, bit(bits, 6));
        setFunction(8, 8, bit(bits, 7));
        setFunction(7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) setFunction(14 - i, 8, bit(bits, i));

        for (int i = 0; i < 8; i++) setFunction(size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) setFunction(8, size - 15 + i, bit(bits, i));
        setFunction(8, size - 8, true);
    }

    private void drawVersionBits() {
        if (version < 7) return;
        int rem = version;
        for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        int bits = (version << 12) | rem;
        for (int i = 0; i < 18; i++) {
            boolean b = bit(bits, i);
            int a = size - 11 + i % 3;
            int c = i / 3;
            setFunction(a, c, b);
            setFunction(c, a, b);
        }
    }

    private void drawCodewords(byte[] data) {
        int i = 0;
        int total = data.length * 8;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!isFunction[y][x] && i < total) {
                        modules[y][x] = bit(data[i >>> 3], 7 - (i & 7));
                        i++;
                    }
                }
            }
        }
    }

    private void applyMask(int mask) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (isFunction[y][x]) continue;
                if (maskHit(mask, x, y)) modules[y][x] = !modules[y][x];
            }
        }
    }

    private static boolean maskHit(int mask, int x, int y) {
        switch (mask) {
            case 0: return (x + y) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return x * y % 2 + x * y % 3 == 0;
            case 6: return (x * y % 2 + x * y % 3) % 2 == 0;
            case 7: return ((x + y) % 2 + x * y % 3) % 2 == 0;
            default: return false;
        }
    }

    private static boolean bit(int v, int i) {
        return ((v >>> i) & 1) != 0;
    }

    // ------------------------------------------------------------------ 罰分

    private int penalty() {
        int score = 0;
        // 規則 1：同色連續 5 個以上
        for (int y = 0; y < size; y++) {
            int run = 1;
            for (int x = 1; x < size; x++) {
                if (modules[y][x] == modules[y][x - 1]) {
                    run++;
                } else {
                    if (run >= 5) score += 3 + (run - 5);
                    run = 1;
                }
            }
            if (run >= 5) score += 3 + (run - 5);
        }
        for (int x = 0; x < size; x++) {
            int run = 1;
            for (int y = 1; y < size; y++) {
                if (modules[y][x] == modules[y - 1][x]) {
                    run++;
                } else {
                    if (run >= 5) score += 3 + (run - 5);
                    run = 1;
                }
            }
            if (run >= 5) score += 3 + (run - 5);
        }
        // 規則 2：2x2 同色
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = modules[y][x];
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) {
                    score += 3;
                }
            }
        }
        // 規則 3：1:1:3:1:1 的定位圖樣（前後 4 個淺色）
        int[] pat = {1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0};
        int[] rev = {0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1};
        for (int y = 0; y < size; y++) {
            for (int x = 0; x <= size - 11; x++) {
                if (match(pat, x, y, true) || match(rev, x, y, true)) score += 40;
            }
        }
        for (int x = 0; x < size; x++) {
            for (int y = 0; y <= size - 11; y++) {
                if (match(pat, x, y, false) || match(rev, x, y, false)) score += 40;
            }
        }
        // 規則 4：深色比例偏離 50%
        int dark = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) if (modules[y][x]) dark++;
        }
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        if (k > 0) score += k * 10;
        return score;
    }

    private boolean match(int[] pat, int x, int y, boolean horizontal) {
        for (int i = 0; i < pat.length; i++) {
            boolean dark = horizontal ? modules[y][x + i] : modules[y + i][x];
            if ((dark ? 1 : 0) != pat[i]) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ 位元緩衝

    private static final class BitBuf {
        private byte[] buf = new byte[64];
        private int len = 0;

        BitBuf(int cap) {
            if (cap > 0) buf = new byte[cap / 8 + 8];
        }

        void append(int value, int n) {
            for (int i = n - 1; i >= 0; i--) {
                if ((len >> 3) >= buf.length) {
                    byte[] nb = new byte[buf.length * 2 + 8];
                    System.arraycopy(buf, 0, nb, 0, buf.length);
                    buf = nb;
                }
                if (((value >>> i) & 1) != 0) {
                    buf[len >> 3] |= (byte) (1 << (7 - (len & 7)));
                }
                len++;
            }
        }

        int length() {
            return len;
        }

        byte[] bytes() {
            byte[] out = new byte[(len + 7) / 8];
            System.arraycopy(buf, 0, out, 0, out.length);
            return out;
        }
    }
}
