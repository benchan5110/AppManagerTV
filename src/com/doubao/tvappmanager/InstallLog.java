package com.doubao.tvappmanager;

import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * v9.3：安裝過程的文字日誌，寫到 {@code Android/data/com.doubao.tvappmanager/files/install_log.txt}。
 *
 * <p>存在理由：電視上的 Toast 一閃就過、系統安裝器又只講一句「problem parsing the package」，
 * 隔住螢幕根本判斷不到是檔案壞、簽名衝突、還是 ROM 封了通道。這裡把「收到幾多位元組、
 * 解析出什麼包名／版本、session 有沒有開成、系統回報哪個 STATUS」逐行落地，
 * 出事時打開檔案就見到原因，不用再猜。</p>
 */
public final class InstallLog {

    private static final String NAME = "install_log.txt";
    private static final int MAX_CHARS = 32 * 1024;

    private InstallLog() {
    }

    public static File file(Context ctx) {
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        return new File(dir, NAME);
    }

    public static void clear(Context ctx) {
        try {
            File f = file(ctx);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) { }
    }

    /** 讀最後 {@code lines} 行（給手機頁的「電視安裝狀態」用）。沒有日誌回空字串。 */
    public static String tail(Context ctx, int lines) {
        try {
            File f = file(ctx);
            if (!f.isFile() || f.length() == 0) return "";
            byte[] all = new byte[(int) Math.min(f.length(), MAX_CHARS)];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                in.skip(Math.max(0, f.length() - all.length));
                int off = 0;
                int n;
                while (off < all.length && (n = in.read(all, off, all.length - off)) > 0) off += n;
                if (off < all.length) {
                    byte[] cut = new byte[off];
                    System.arraycopy(all, 0, cut, 0, off);
                    all = cut;
                }
            } finally {
                in.close();
            }
            String s = new String(all, "UTF-8");
            int from = s.length();
            for (int i = 0; i < lines; i++) {
                int p = s.lastIndexOf('\n', from - 2);
                if (p < 0) { from = 0; break; }
                from = p + 1;
            }
            return s.substring(Math.max(0, from));
        } catch (Throwable t) {
            return "";
        }
    }

    public static void add(Context ctx, String tag, String text) {
        if (ctx == null) return;
        String line = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date())
                + "  [" + tag + "]  " + (text == null ? "" : text) + "\n";
        try {
            File f = file(ctx);
            File dir = f.getParentFile();
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
            if (f.exists() && f.length() > MAX_CHARS) f.delete();
            FileWriter w = new FileWriter(f, true);
            try {
                w.write(line);
            } finally {
                w.close();
            }
        } catch (Throwable ignored) { }
    }
}
