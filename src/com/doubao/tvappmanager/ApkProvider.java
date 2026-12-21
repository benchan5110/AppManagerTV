package com.doubao.tvappmanager;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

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

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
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