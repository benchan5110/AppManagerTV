package com.doubao.tvappmanager

/**
 * v9.0：純 Kotlin 的 QR Code 產生器（byte mode，版本 1~12，ECC L／M）。
 *
 * 為甚麼要自己寫：本專案零第三方依賴（沒有 ZXing、沒有 AndroidX），
 * 但「掃碼推送」必須在電視上把 http://192.168.x.x:8080/xxxx 畫成 QR，
 * 手機一掃就開上傳頁 —— 否則用戶要拿遙控器逐個字打 IP，等於沒有做。
 *
 * 做法照 ISO/IEC 18004：模式＋字數＋資料 → Reed-Solomon 糾錯 → 交錯 →
 * 鋪入矩陣（定位圖、時序、校正圖、格式資訊、版本資訊）→ 八個遮罩逐個算罰分取最好。
 * 只實作 byte mode，因為只需要放網址；矩陣以 [get] 對外，
 * 由 [QrView] 放大畫到 Canvas。
 *
 * v9.9.40：由 Java 改寫成 Kotlin（演算法逐行對照，無改動行為）。
 */
class QrCode private constructor(
    private val version: Int,
    private val ecc: Int
) {
    private val size: Int = version * 4 + 17
    private val modules: Array<BooleanArray> = Array(size) { BooleanArray(size) }
    private val isFunction: Array<BooleanArray> = Array(size) { BooleanArray(size) }

    fun version(): Int = version

    fun size(): Int = size

    /** x = 列（0 起，由左至右），y = 行（0 起，由上至下）。true = 深色。 */
    fun get(x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x >= size || y >= size) return false
        return modules[y][x]
    }

    // ------------------------------------------------------------------ 編碼

    private fun pickInitialMaskBytes(codewords: ByteArray): ByteArray = codewords

    private fun chooseMask(codewords: ByteArray): Int {
        var best = 0
        var bestScore = Int.MAX_VALUE
        for (m in 0 until 8) {
            clear()
            paint(codewords, m)
            val s = penalty()
            if (s < bestScore) {
                bestScore = s
                best = m
            }
        }
        clear()
        return best
    }

    private fun clear() {
        for (y in 0 until size) {
            for (x in 0 until size) {
                modules[y][x] = false
                isFunction[y][x] = false
            }
        }
    }

    private fun paint(codewords: ByteArray, mask: Int) {
        clear()
        drawFunctionPatterns()
        drawCodewords(codewords)
        applyMask(mask)
        drawFormatBits(mask)
        drawVersionBits()
    }

    private fun setFunction(x: Int, y: Int, dark: Boolean) {
        if (x < 0 || y < 0 || x >= size || y >= size) return
        modules[y][x] = dark
        isFunction[y][x] = true
    }

    private fun drawFunctionPatterns() {
        for (i in 0 until size) {
            setFunction(6, i, i % 2 == 0)
            setFunction(i, 6, i % 2 == 0)
        }
        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        val pos = ALIGN[version - 1]
        val n = pos.size
        for (i in 0 until n) {
            for (j in 0 until n) {
                val corner = (i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)
                if (!corner) drawAlignment(pos[i], pos[j])
            }
        }
        drawFormatBits(0)
        drawVersionBits()
    }

    private fun drawFinder(cx: Int, cy: Int) {
        for (dy in -4..4) {
            for (dx in -4..4) {
                val dist = Math.max(Math.abs(dx), Math.abs(dy))
                setFunction(cx + dx, cy + dy, dist != 2 && dist != 4)
            }
        }
    }

    private fun drawAlignment(cx: Int, cy: Int) {
        for (dy in -2..2) {
            for (dx in -2..2) {
                setFunction(cx + dx, cy + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1)
            }
        }
    }

    private fun drawFormatBits(mask: Int) {
        val eccFormat = if (ecc == ECC_M) 0 else 1   // L = 01, M = 00
        val data = (eccFormat shl 3) or mask
        var rem = data
        for (i in 0 until 10) rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) setFunction(8, i, bit(bits, i))
        setFunction(8, 7, bit(bits, 6))
        setFunction(8, 8, bit(bits, 7))
        setFunction(7, 8, bit(bits, 8))
        for (i in 9 until 15) setFunction(14 - i, 8, bit(bits, i))

        for (i in 0 until 8) setFunction(size - 1 - i, 8, bit(bits, i))
        for (i in 8 until 15) setFunction(8, size - 15 + i, bit(bits, i))
        setFunction(8, size - 8, true)
    }

    private fun drawVersionBits() {
        if (version < 7) return
        var rem = version
        for (i in 0 until 12) rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
        val bits = (version shl 12) or rem
        for (i in 0 until 18) {
            val b = bit(bits, i)
            val a = size - 11 + i % 3
            val c = i / 3
            setFunction(a, c, b)
            setFunction(c, a, b)
        }
    }

    private fun drawCodewords(data: ByteArray) {
        var i = 0
        val total = data.size * 8
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                for (j in 0 until 2) {
                    val x = right - j
                    val upward = ((right + 1) and 2) == 0
                    val y = if (upward) size - 1 - vert else vert
                    if (!isFunction[y][x] && i < total) {
                        modules[y][x] = bit(data[i ushr 3].toInt(), 7 - (i and 7))
                        i++
                    }
                }
            }
            right -= 2
        }
    }

    private fun applyMask(mask: Int) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (isFunction[y][x]) continue
                if (maskHit(mask, x, y)) modules[y][x] = !modules[y][x]
            }
        }
    }

    // ------------------------------------------------------------------ 罰分

    private fun penalty(): Int {
        var score = 0
        // 規則 1：同色連續 5 個以上
        for (y in 0 until size) {
            var run = 1
            for (x in 1 until size) {
                if (modules[y][x] == modules[y][x - 1]) {
                    run++
                } else {
                    if (run >= 5) score += 3 + (run - 5)
                    run = 1
                }
            }
            if (run >= 5) score += 3 + (run - 5)
        }
        for (x in 0 until size) {
            var run = 1
            for (y in 1 until size) {
                if (modules[y][x] == modules[y - 1][x]) {
                    run++
                } else {
                    if (run >= 5) score += 3 + (run - 5)
                    run = 1
                }
            }
            if (run >= 5) score += 3 + (run - 5)
        }
        // 規則 2：2x2 同色
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = modules[y][x]
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) {
                    score += 3
                }
            }
        }
        // 規則 3：1:1:3:1:1 的定位圖樣（前後 4 個淺色）
        val pat = intArrayOf(1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0)
        val rev = intArrayOf(0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1)
        for (y in 0 until size) {
            for (x in 0..size - 11) {
                if (match(pat, x, y, true) || match(rev, x, y, true)) score += 40
            }
        }
        for (x in 0 until size) {
            for (y in 0..size - 11) {
                if (match(pat, x, y, false) || match(rev, x, y, false)) score += 40
            }
        }
        // 規則 4：深色比例偏離 50%
        var dark = 0
        for (y in 0 until size) {
            for (x in 0 until size) if (modules[y][x]) dark++
        }
        val total = size * size
        val k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1
        if (k > 0) score += k * 10
        return score
    }

    private fun match(pat: IntArray, x: Int, y: Int, horizontal: Boolean): Boolean {
        for (i in pat.indices) {
            val dark = if (horizontal) modules[y][x + i] else modules[y + i][x]
            if ((if (dark) 1 else 0) != pat[i]) return false
        }
        return true
    }

    // ------------------------------------------------------------------ 位元緩衝

    private class BitBuf(cap: Int) {
        private var buf = ByteArray(64)
        private var len = 0

        init {
            if (cap > 0) buf = ByteArray(cap / 8 + 8)
        }

        fun append(value: Int, n: Int) {
            for (i in n - 1 downTo 0) {
                if ((len shr 3) >= buf.size) {
                    val nb = ByteArray(buf.size * 2 + 8)
                    System.arraycopy(buf, 0, nb, 0, buf.size)
                    buf = nb
                }
                if (((value ushr i) and 1) != 0) {
                    buf[len shr 3] = (buf[len shr 3].toInt() or (1 shl (7 - (len and 7)))).toByte()
                }
                len++
            }
        }

        fun length(): Int = len

        fun bytes(): ByteArray {
            val out = ByteArray((len + 7) / 8)
            System.arraycopy(buf, 0, out, 0, out.size)
            return out
        }
    }

    companion object {
        const val ECC_L = 0
        const val ECC_M = 1

        /** 每個版本的校正圖中心座標（版本 1 沒有校正圖）。 */
        private val ALIGN: Array<IntArray> = arrayOf(
            intArrayOf(),
            intArrayOf(6, 18), intArrayOf(6, 22), intArrayOf(6, 26), intArrayOf(6, 30),
            intArrayOf(6, 34), intArrayOf(6, 22, 38), intArrayOf(6, 24, 42),
            intArrayOf(6, 26, 46), intArrayOf(6, 28, 50), intArrayOf(6, 30, 54),
            intArrayOf(6, 32, 58)
        )

        /**
         * 每個版本／糾錯級的分塊表：{每塊糾錯碼字, 第1組塊數, 第1組資料碼字,
         * 第2組塊數, 第2組資料碼字}。數字由 python-qrcode 的 rs_blocks() 匯出後核對，
         * 避免手抄出錯。
         */
        private val BLOCKS_L: Array<IntArray> = arrayOf(
            intArrayOf(7, 1, 19, 0, 0), intArrayOf(10, 1, 34, 0, 0), intArrayOf(15, 1, 55, 0, 0),
            intArrayOf(20, 1, 80, 0, 0), intArrayOf(26, 1, 108, 0, 0), intArrayOf(18, 2, 68, 0, 0),
            intArrayOf(20, 2, 78, 0, 0), intArrayOf(24, 2, 97, 0, 0), intArrayOf(30, 2, 116, 0, 0),
            intArrayOf(18, 2, 68, 2, 69), intArrayOf(20, 4, 81, 0, 0), intArrayOf(24, 2, 92, 2, 93)
        )

        private val BLOCKS_M: Array<IntArray> = arrayOf(
            intArrayOf(10, 1, 16, 0, 0), intArrayOf(16, 1, 28, 0, 0), intArrayOf(26, 1, 44, 0, 0),
            intArrayOf(18, 2, 32, 0, 0), intArrayOf(24, 2, 43, 0, 0), intArrayOf(16, 4, 27, 0, 0),
            intArrayOf(18, 4, 31, 0, 0), intArrayOf(22, 2, 38, 2, 39), intArrayOf(22, 3, 36, 2, 37),
            intArrayOf(26, 4, 43, 1, 44), intArrayOf(30, 1, 50, 4, 51), intArrayOf(22, 6, 36, 2, 37)
        )

        private const val MAX_VERSION = 12

        /** 對外入口：自動選最小版本，自動選遮罩。 */
        @JvmStatic
        fun encode(text: String, eccLevel: Int): QrCode = encode(text, eccLevel, 0, -1)

        /**
         * @param forcedVersion 0 = 自動；否則強制用該版本（測試用）
         * @param forcedMask    -1 = 自動算罰分；0~7 = 強制該遮罩（測試用）
         */
        @JvmStatic
        @JvmOverloads
        fun encode(text: String, eccLevel: Int, forcedVersion: Int, forcedMask: Int = -1): QrCode {
            val data = utf8(text)
            var version = forcedVersion
            if (version <= 0) {
                for (v in 1..MAX_VERSION) {
                    val ccBits = if (v <= 9) 8 else 16
                    val need = 4L + ccBits + 8L * data.size
                    if (need <= 8L * dataCodewords(v, eccLevel)) {
                        version = v
                        break
                    }
                }
            }
            if (version <= 0 || version > MAX_VERSION) {
                // 放不下：截短再試一次（正常網址不會走到這裡）
                return encode(if (text.length > 60) text.substring(0, 60) else text, eccLevel, 0, forcedMask)
            }

            val qr = QrCode(version, eccLevel)
            val all = buildCodewords(data, version, eccLevel)
            val base = qr.pickInitialMaskBytes(all)
            var mask = forcedMask
            if (mask < 0) mask = qr.chooseMask(base)
            qr.paint(base, mask)
            return qr
        }

        private fun dataCodewords(version: Int, ecc: Int): Int {
            val b = table(ecc)[version - 1]
            return b[1] * b[2] + b[3] * b[4]
        }

        private fun table(ecc: Int): Array<IntArray> = if (ecc == ECC_M) BLOCKS_M else BLOCKS_L

        private fun buildCodewords(data: ByteArray, version: Int, ecc: Int): ByteArray {
            val b = table(ecc)[version - 1]
            val ecLen = b[0]
            val totalData = b[1] * b[2] + b[3] * b[4]

            // 1. 位元流：0100（byte mode）＋ 字數 ＋ 內容
            val ccBits = if (version <= 9) 8 else 16
            val bb = BitBuf(totalData * 8 + 32)
            bb.append(0x4, 4)
            bb.append(data.size, ccBits)
            for (x in data) bb.append(x.toInt() and 0xFF, 8)
            // 2. 終止符與補位
            val cap = totalData * 8
            val term = Math.min(4, cap - bb.length())
            bb.append(0, term)
            bb.append(0, (8 - bb.length() % 8) % 8)
            var pad = 0xEC
            while (bb.length() < cap) {
                bb.append(pad, 8)
                pad = pad xor (0xEC xor 0x11)
            }

            val dat = bb.bytes()

            // 3. 分塊 + 每塊 Reed-Solomon
            val nBlocks = b[1] + b[3]
            val dataBlocks = Array(nBlocks) { ByteArray(0) }
            val ecBlocks = Array(nBlocks) { ByteArray(0) }
            var off = 0
            for (i in 0 until nBlocks) {
                val len = if (i < b[1]) b[2] else b[4]
                val blk = ByteArray(len)
                System.arraycopy(dat, off, blk, 0, len)
                off += len
                dataBlocks[i] = blk
                ecBlocks[i] = reedSolomon(blk, ecLen)
            }

            // 4. 交錯：先資料（逐位元組輪流），後糾錯
            val out = ByteArray(totalData + nBlocks * ecLen)
            var p = 0
            val maxData = Math.max(b[2], b[4])
            for (i in 0 until maxData) {
                for (k in 0 until nBlocks) {
                    if (i < dataBlocks[k].size) out[p++] = dataBlocks[k][i]
                }
            }
            for (i in 0 until ecLen) {
                for (k in 0 until nBlocks) out[p++] = ecBlocks[k][i]
            }
            return out
        }

        private fun utf8(s: String): ByteArray {
            return try {
                s.toByteArray(Charsets.UTF_8)
            } catch (t: Throwable) {
                s.toByteArray()
            }
        }

        /** 有限體 GF(2^8) 乘法，模數 0x11D。 */
        private fun gfMul(x: Int, y: Int): Int {
            var z = 0
            for (i in 7 downTo 0) {
                z = (z shl 1) xor ((z ushr 7) * 0x11D)
                z = z xor (((y ushr i) and 1) * x)
            }
            return z and 0xFF
        }

        /** 產生 degree 次生成多項式（省略最高次項的 1）。 */
        private fun generator(degree: Int): ByteArray {
            val result = ByteArray(degree)
            result[degree - 1] = 1
            var root = 1
            for (i in 0 until degree) {
                for (j in result.indices) {
                    result[j] = gfMul(result[j].toInt() and 0xFF, root).toByte()
                    if (j + 1 < result.size) result[j] = (result[j].toInt() xor result[j + 1].toInt()).toByte()
                }
                root = gfMul(root, 0x02)
            }
            return result
        }

        private fun reedSolomon(data: ByteArray, ecLen: Int): ByteArray {
            val gen = generator(ecLen)
            val rem = ByteArray(ecLen)
            for (value in data) {
                val factor = (value.toInt() xor rem[0].toInt()) and 0xFF
                System.arraycopy(rem, 1, rem, 0, ecLen - 1)
                rem[ecLen - 1] = 0
                for (i in 0 until ecLen) {
                    rem[i] = (rem[i].toInt() xor gfMul(gen[i].toInt() and 0xFF, factor)).toByte()
                }
            }
            return rem
        }

        private fun maskHit(mask: Int, x: Int, y: Int): Boolean {
            return when (mask) {
                0 -> (x + y) % 2 == 0
                1 -> y % 2 == 0
                2 -> x % 3 == 0
                3 -> (x + y) % 3 == 0
                4 -> (x / 3 + y / 2) % 2 == 0
                5 -> x * y % 2 + x * y % 3 == 0
                6 -> (x * y % 2 + x * y % 3) % 2 == 0
                7 -> ((x + y) % 2 + x * y % 3) % 2 == 0
                else -> false
            }
        }

        private fun bit(v: Int, i: Int): Boolean = ((v ushr i) and 1) != 0
    }
}
