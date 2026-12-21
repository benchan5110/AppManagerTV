package com.doubao.tvappmanager;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 找電視上的 APK：內建「下載」資料夾、AppBackup、以及插上的 USB 隨身碟。
 * 只掃目錄第一層，避免在弱 CPU 的盒子上掃到卡住。
 */
public final class ApkFinder {

    public static class ApkFile {
        public final File file;
        public final long size;
        public final long time;

        ApkFile(File f) {
            this.file = f;
            this.size = f.length();
            this.time = f.lastModified();
        }
    }

    private ApkFinder() { }

    public static List<ApkFile> scan(Context ctx) {
        Set<String> names = new HashSet<String>();
        List<ApkFile> out = new ArrayList<ApkFile>();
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
                if (f.length() <= 0) continue;
                String key = f.getAbsolutePath();
                if (!names.add(key)) continue;
                out.add(new ApkFile(f));
                if (out.size() >= 80) break;
            }
        }
        Collections.sort(out, new Comparator<ApkFile>() {
            @Override
            public int compare(ApkFile a, ApkFile b) {
                return Long.compare(b.time, a.time);
            }
        });
        return out;
    }

    private static List<File> dirs() {
        List<File> list = new ArrayList<File>();
        Set<String> seen = new HashSet<String>();

        add(list, seen, Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS));
        add(list, seen, new File("/sdcard/Download"));
        add(list, seen, new File("/sdcard/AppBackup"));
        add(list, seen, new File("/sdcard"));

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
                if ("emulated".equals(n) || "self".equals(n)) continue;
                add(list, seen, v);
                add(list, seen, new File(v, "Download"));
            }
        }
        return list;
    }

    private static void add(List<File> list, Set<String> seen, File f) {
        if (f == null) return;
        String path;
        try {
            path = f.getAbsolutePath();
        } catch (Throwable t) {
            return;
        }
        if (!seen.add(path)) return;
        if (f.isDirectory() && f.canRead()) list.add(f);
    }
}