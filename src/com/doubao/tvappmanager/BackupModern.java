package com.doubao.tvappmanager;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Android 10+ 用 MediaStore 寫入「下載/AppBackup」，不需要任何存儲權限。 */
final class BackupModern {

    private BackupModern() { }

    static boolean copy(Context ctx, File src, String name) {
        if (Build.VERSION.SDK_INT < 29) return false;
        ContentResolver cr = ctx.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/" + BackupHelper.FOLDER);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);

        Uri uri = null;
        InputStream in = null;
        OutputStream out = null;
        try {
            uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return false;
            out = cr.openOutputStream(uri);
            if (out == null) {
                cr.delete(uri, null, null);
                return false;
            }
            in = new FileInputStream(src);
            byte[] buf = new byte[65536];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
            }
            out.flush();

            ContentValues ready = new ContentValues();
            ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, ready, null, null);
            return total > 0;
        } catch (Throwable t) {
            if (uri != null) {
                try { cr.delete(uri, null, null); } catch (Throwable ignored) { }
            }
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (out != null) out.close(); } catch (Throwable ignored) { }
        }
    }
}