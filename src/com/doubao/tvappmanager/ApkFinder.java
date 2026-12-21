package com.doubao.tvappmanager;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 找電視上的 APK。
 *
 * v6 修了一個關鍵 BUG：Android 11 起（targetSdk 30+）分區儲存生效，
 * 直接 File.listFiles() 掃「下載」資料夾會回空，等於整個安裝／升級通道失效。
 * 現在兩條路一起走：
 *   1. MediaStore 查詢（系統索引，任何版本都能列出 .apk）
 *   2. File 掃描（有「所有檔案存取」權限、或 Android 10 及以下時有效）
 * 兩邊結果按路徑合併去重。
 */
public final class ApkFinder {

    private static final int LIMIT = 120;

    public static class ApkFile {
        public final String name;
        public final long size;
        public final long time;
        public final File file;     // File 掃描來的有值；MediaStore 來的可能為 null
        public final Uri uri;       // 交給系統安裝器的 URI
        public final String path;   // 顯示用路徑，可能為空

        ApkFile(String name, long size, long time, File file, Uri uri, String path) {
            this.name = name;
            this.size = size;
            this.time = time;
            this.file = file;
            this.uri = uri;
            this.path = path;
        }
    }

    private ApkFinder() { }

    public static List<ApkFile> scan(Context ctx) {
        Map<String, ApkFile> map = new LinkedHashMap<String, ApkFile>();
        try {
            scanMediaStore(ctx, map);
        } catch (Throwable ignored) { }
        try {
            scanFiles(map);
        } catch (Throwable ignored) { }

        List<ApkFile> out = new ArrayList<ApkFile>(map.values());
        Collections.sort(out, new Comparator<ApkFile>() {
            @Override
            public int compare(ApkFile a, ApkFile b) {
                return Long.compare(b.time, a.time);
            }
        });
        if (out.size() > LIMIT) return new ArrayList<ApkFile>(out.subList(0, LIMIT));
        return out;
    }

    // ---------------------------------------------------------------- MediaStore

    private static void scanMediaStore(Context ctx, Map<String, ApkFile> map) {
        Uri base = MediaStore.Files.getContentUri("external");
        String[] proj = {
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.DATA
        };
        String sel = MediaStore.Files.FileColumns.DISPLAY_NAME + " LIKE ?";
        String[] args = {"%.apk"};
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(base, proj, sel, args,
                    MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC");
            if (c == null) return;
            int iId = c.getColumnIndex(MediaStore.Files.FileColumns._ID);
            int iName = c.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
            int iSize = c.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
            int iTime = c.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED);
            int iData = c.getColumnIndex(MediaStore.Files.FileColumns.DATA);
            while (c.moveToNext()) {
                long id = iId >= 0 ? c.getLong(iId) : -1;
                String name = iName >= 0 ? c.getString(iName) : null;
                long size = iSize >= 0 ? c.getLong(iSize) : 0;
                long time = iTime >= 0 ? c.getLong(iTime) * 1000L : 0;
                String data = iData >= 0 ? c.getString(iData) : null;
                if (name == null || !name.toLowerCase().endsWith(".apk") || size <= 0) continue;
                Uri uri = id >= 0 ? ContentUris.withAppendedId(base, id) : null;
                String key = (data != null && data.length() > 0) ? data : String.valueOf(uri);
                if (map.containsKey(key)) continue;
                map.put(key, new ApkFile(name, size, time, null, uri, data == null ? "" : data));
            }
        } finally {
            if (c != null) c.close();
        }
    }

    // ---------------------------------------------------------------- 檔案系統

    private static void scanFiles(Map<String, ApkFile> map) {
        List<File> dirs = dirs();
        for (int i = 0; i < dirs.size(); i++) {
            File d = dirs.get(i);
            File[] files;
            try {
                files = d.listFiles();
            } catch (Throwable t) {
                continue;
            }
            if (files == null) continue;
            for (int j = 0; j < files.length; j++) {
                File f = files[j];
                if (f == null || !f.isFile()) continue;
                String n = f.getName();
                if (n == null || !n.toLowerCase().endsWith(".apk")) continue;
                long len = f.length();
                if (len <= 0) continue;
                String path = f.getAbsolutePath();
                if (map.containsKey(path)) continue;
                map.put(path, new ApkFile(n, len, f.lastModified(), f, null, path));
            }
        }
    }

    private static List<File> dirs() {
        List<File> list = new ArrayList<File>();
        Map<String, Boolean> seen = new LinkedHashMap<String, Boolean>();

        add(list, seen, Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS));
        add(list, seen, new File("/sdcard/Download"));
        add(list, seen, new File("/sdcard/AppBackup"));
        add(list, seen, new File("/sdcard"));
        add(list, seen, new File("/sdcard/Movies"));
        add(list, seen, new File("/sdcard/Documents"));

        File storage = new File("/storage");
        File[] vols = null;
        try {
            vols = storage.listFiles();
        } catch (Throwable ignored) { }
        if (vols != null) {
            for (int i = 0; i < vols.length; i++) {
                File v = vols[i];
                if (v == null || !v.isDirectory()) continue;
                String n = v.getName();
                if ("emulated".equals(n) || "self".equals(n) || "enc_emulated".equals(n)) continue;
                add(list, seen, v);
                add(list, seen, new File(v, "Download"));
            }
        }
        return list;
    }

    private static void add(List<File> list, Map<String, Boolean> seen, File f) {
        if (f == null) return;
        String path;
        try {
            path = f.getAbsolutePath();
        } catch (Throwable t) {
            return;
        }
        if (seen.containsKey(path)) return;
        seen.put(path, Boolean.TRUE);
        try {
            if (f.isDirectory() && f.canRead()) list.add(f);
        } catch (Throwable ignored) { }
    }
}