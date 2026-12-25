package com.doubao.tvappmanager;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * v9.0：垃圾清理 —— 只掃「確定係垃圾、刪錯都唔會痛」的六類。
 *
 * <ol>
 *   <li>本 App 快取（{@code cacheDir}，包括網頁推送暫存與匯出中間檔）；</li>
 *   <li>更新暫存（{@code files/update.apk} 與 {@code .part} 續傳檔）；</li>
 *   <li>推送暫存（{@code cache/push}，已上傳但未保留的 APK／圖片）；</li>
 *   <li>系統縮圖快取（{@code DCIM/.thumbnails}，相簿會自己重建）；</li>
 *   <li>下載資料夾內放超過 3 日的 APK（安裝包，裝完就冇用）；</li>
 *   <li>本 App 外部私有目錄（{@code Android/data/…/files}）。</li>
 * </ol>
 *
 * <p>刻意<b>不</b>碰：其他 App 的 cache（冇 root 讀不到）、{@code Android/data} 其他人的資料、
 * 用戶自己的文件與相片。全部項目預設勾選，但每一項都寫清楚路徑與大小，刪之前看得到。</p>
 */
public final class Cleaner {

    public static final int K_CACHE = 0;
    public static final int K_UPDATE = 1;
    public static final int K_PUSH = 2;
    public static final int K_THUMB = 3;
    public static final int K_OLDAPK = 4;
    public static final int K_EXTERNAL = 5;

    public static final class Item {
        public String label = "";
        public String detail = "";
        public long size;
        public boolean checked = true;
        public int kind;
        public final List<File> targets = new ArrayList<File>();
    }

    private Cleaner() { }

    public static List<Item> scan(Context ctx) {
        List<Item> out = new ArrayList<Item>();

        File cache = ctx.getCacheDir();
        Item push = null;
        Item c = null;
        if (cache != null && cache.isDirectory()) {
            File pd = new File(cache, "push");
            long ps = sizeOf(pd);
            if (ps > 0) {
                push = new Item();
                push.kind = K_PUSH;
                push.label = "推送暫存";
                push.detail = pd.getAbsolutePath();
                push.size = ps;
                push.targets.add(pd);
                out.add(push);
            }
            long cs = sizeOf(cache) - ps;
            if (cs > 0) {
                c = new Item();
                c.kind = K_CACHE;
                c.label = "本 App 快取";
                c.detail = cache.getAbsolutePath();
                c.size = cs;
                c.targets.add(cache);
                out.add(c);
            }
        }

        File files = ctx.getFilesDir();
        if (files != null) {
            Item u = new Item();
            u.kind = K_UPDATE;
            u.label = "更新暫存";
            u.detail = files.getAbsolutePath();
            File[] fs = files.listFiles();
            if (fs != null) {
                for (int i = 0; i < fs.length; i++) {
                    String n = fs[i].getName();
                    if (n.startsWith("update.apk") || n.endsWith(".part")) {
                        u.size += sizeOf(fs[i]);
                        u.targets.add(fs[i]);
                    }
                }
            }
            if (u.size > 0) out.add(u);
        }

        File ext = null;
        try {
            ext = ctx.getExternalFilesDir(null);
        } catch (Throwable ignored) { }
        if (ext != null) {
            long es = sizeOf(ext);
            if (es > 0) {
                Item e = new Item();
                e.kind = K_EXTERNAL;
                e.label = "App 外部暫存";
                e.detail = ext.getAbsolutePath();
                e.size = es;
                e.targets.add(ext);
                out.add(e);
            }
        }

        File thumb = new File(Environment.getExternalStorageDirectory(), "DCIM/.thumbnails");
        long ts = sizeOf(thumb);
        if (ts > 0) {
            Item t = new Item();
            t.kind = K_THUMB;
            t.label = "系統縮圖快取";
            t.detail = thumb.getAbsolutePath();
            t.size = ts;
            t.targets.add(thumb);
            out.add(t);
        }

        File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        Item old = new Item();
        old.kind = K_OLDAPK;
        old.label = "下載資料夾的舊 APK";
        old.detail = "超過 3 日的安裝包";
        long now = System.currentTimeMillis();
        collectOldApks(dl, old, now, 0);
        if (old.size > 0) out.add(old);

        return out;
    }

    private static void collectOldApks(File dir, Item item, long now, int depth) {
        if (dir == null || depth > 1) return;
        File[] fs = null;
        try {
            fs = dir.listFiles();
        } catch (Throwable t) {
            return;
        }
        if (fs == null) return;
        for (int i = 0; i < fs.length; i++) {
            File f = fs[i];
            if (f.isDirectory()) {
                collectOldApks(f, item, now, depth + 1);
                continue;
            }
            String n = f.getName().toLowerCase();
            if (!n.endsWith(".apk")) continue;
            if (now - f.lastModified() < 3L * 24L * 3600L * 1000L) continue;
            item.size += f.length();
            item.targets.add(f);
        }
        if (!item.targets.isEmpty()) {
            item.detail = "超過 3 日 · " + item.targets.size() + " 個";
        }
    }

    /** 遞迴算大小（讀不到的目錄當 0，不拋錯）。 */
    public static long sizeOf(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long total = 0;
        File[] fs = null;
        try {
            fs = f.listFiles();
        } catch (Throwable t) {
            return 0;
        }
        if (fs == null) return 0;
        for (int i = 0; i < fs.length; i++) total += sizeOf(fs[i]);
        return total;
    }

    /** 刪勾選的項目，回傳實際釋放位元組。 */
    public static long clean(List<Item> items) {
        long freed = 0;
        if (items == null) return 0;
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            if (it == null || !it.checked) continue;
            for (int j = 0; j < it.targets.size(); j++) {
                File f = it.targets.get(j);
                long before = sizeOf(f);
                if (deleteRecursive(f)) freed += before;
            }
        }
        return freed;
    }

    private static boolean deleteRecursive(File f) {
        if (f == null || !f.exists()) return true;
        if (f.isDirectory()) {
            File[] fs = null;
            try {
                fs = f.listFiles();
            } catch (Throwable t) {
                fs = null;
            }
            if (fs != null) {
                for (int i = 0; i < fs.length; i++) deleteRecursive(fs[i]);
            }
        }
        boolean ok;
        try {
            ok = f.delete();
        } catch (Throwable t) {
            ok = false;
        }
        // 刪到「快取／推送」目錄本身時要保留目錄，否則下次寫入要重建
        if (!ok && f.isDirectory()) return true;
        return ok;
    }

    public static long totalChecked(List<Item> items) {
        long n = 0;
        if (items == null) return 0;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i) != null && items.get(i).checked) n += items.get(i).size;
        }
        return n;
    }
}
