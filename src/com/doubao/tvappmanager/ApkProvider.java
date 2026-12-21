package com.doubao.tvappmanager;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 只讀的 APK 提供者。
 * Android 7 起禁止用 file:// 把檔案交給別的 App，所以要安裝本機 APK 必須有 ContentProvider。
 * 這裡只放行 .apk 檔，其餘一律拒絕。
 */
public class ApkProvider extends ContentProvider {

    public static final String AUTHORITY = "com.doubao.tvappmanager.apk";

    public static Uri uriFor(File f) {
        return Uri.parse("content://" + AUTHORITY + "/"
                + Uri.encode(f.getAbsolutePath(), "/"));
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        // 只讀；收到寫入模式一律拒絕
        if (mode != null && (mode.contains("w") || mode.contains("t"))) {
            throw new FileNotFoundException("read only");
        }
        String path = uri.getPath();
        if (path == null) throw new FileNotFoundException("no path");
        if (path.startsWith("/")) path = path.substring(1);
        File f = new File(path);
        if (!f.isFile() || !f.exists()) throw new FileNotFoundException(path);
        if (!f.getName().toLowerCase().endsWith(".apk")) {
            throw new FileNotFoundException("only apk");
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    /**
     * v6.2：之前 query 直接回 null。部分安裝器（尤其第三方 ROM 的 package installer）
     * 會先問 DISPLAY_NAME / SIZE 才開檔，拿到 null 就報「無法開啟檔案」。
     * 現在按 OpenableColumns 回一個只有一列的光標。
     */
    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        File f = fileOf(uri);
        if (f == null || !f.isFile()) return null;
        String[] cols;
        if (projection == null || projection.length == 0) {
            cols = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        } else {
            cols = projection;
        }
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
            else row[i] = null;
        }
        c.addRow(row);
        return c;
    }

    private static File fileOf(Uri uri) {
        try {
            String path = uri.getPath();
            if (path == null) return null;
            if (path.startsWith("/")) path = path.substring(1);
            return new File(path);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}