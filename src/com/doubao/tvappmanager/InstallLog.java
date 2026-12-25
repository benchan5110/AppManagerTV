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
