package com.doubao.tvappmanager;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.List;

/**
 * 匯出已安裝應用的 APK 到「下載/AppBackup」。
 * Android 10+ 走 MediaStore.Downloads（免權限）；Android 9 及以下直接寫公共目錄（要 WRITE_EXTERNAL_STORAGE）。
 */
public final class BackupHelper {

    public static final String FOLDER = "AppBackup";

    public interface Callback {
        void onDone(int success, int failed, String location);
    }

    private BackupHelper() { }

    public static String locationLabel() {
        return "Download/" + FOLDER;
    }

    /** Android 9 及以下需要存儲權限；10 以上走 MediaStore 不用。 */
    public static boolean needsLegacyPermission() {
        return Build.VERSION.SDK_INT < 29;
    }

    public static void backupAsync(final Context ctx, final List<AppEntry> apps,
                                   final Callback cb) {
        final Context app = ctx.getApplicationContext();
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                int fail = 0;
                for (int i = 0; i < apps.size(); i++) {
                    boolean done = false;
                    try {
                        done = copyOne(app, apps.get(i));
                    } catch (Throwable t) {
                        done = false;
                    }
                    if (done) ok++;
                    else fail++;
                }
                final int fOk = ok;
                final int fFail = fail;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (cb != null) cb.onDone(fOk, fFail, locationLabel());
                    }
                });
            }
        }).start();
    }

    private static boolean copyOne(Context ctx, AppEntry e) throws Exception {
        if (e == null || e.apkPath == null) return false;
        File src = new File(e.apkPath);
        if (!src.exists() || src.length() <= 0) return false;
        String name = e.fileName();
        if (Build.VERSION.SDK_INT >= 29) {
            return BackupModern.copy(ctx, src, name);
        }
        return copyLegacy(src, name);
    }

    private static boolean copyLegacy(File src, String name) throws Exception {
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), FOLDER);
        if (!dir.exists() && !dir.mkdirs()) return false;
        File dst = new File(dir, name);
        FileInputStream in = new FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[65536];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
            }
            out.flush();
            return total > 0;
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
            try { out.close(); } catch (Throwable ignored) { }
        }
    }
}