package com.doubao.tvappmanager;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 非同步圖示載入：LruCache 命中就直接給，未命中丟到雙執行緒池，
 * 回來時先確認 ImageView 還掛在同一個包名上（避免滾動錯位）。
 */
public class IconLoader {

    private final PackageManager pm;
    private final LruCache<String, Drawable> cache = new LruCache<String, Drawable>(160);
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final ExecutorService prefetchPool = Executors.newSingleThreadExecutor();
    private volatile int prefetchGen;
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** v7.3：Activity 已結束就不要再碰任何 ImageView。 */
    private volatile boolean stopped;

    public IconLoader(PackageManager pm) {
        this.pm = pm;
    }

    public void clear() {
        cache.evictAll();
    }

    /**
     * v7.3：Activity 結束時收線程。
     * 之前沒有這個方法，換語言（recreate）一次就多留下兩個常駐線程，
     * 而且它們還會把舊 Activity 的 ImageView 抓在手裡。
     */
    public void shutdown() {
        stopped = true;
        try { pool.shutdownNow(); } catch (Throwable ignored) { }
        try { prefetchPool.shutdownNow(); } catch (Throwable ignored) { }
        ui.removeCallbacksAndMessages(null);
    }

    /** 預熱前 limit 個圖示，滑到第二屏時已經有圖，減少白格。
     *  v4：改用獨立單線程 + 延遲 220ms，避免跟正在顯示的圖示搶那兩個線程（這是舊版會頓的原因）。 */
    public void prefetch(final java.util.List<AppEntry> list, final int limit) {
        if (list == null || list.isEmpty()) return;
        final int n = Math.min(limit, list.size());
        final int myGen = ++prefetchGen;
        prefetchPool.execute(new Runnable() {
            @Override
            public void run() {
                try { Thread.sleep(220); } catch (InterruptedException ignored) { }
                for (int i = 0; i < n; i++) {
                    if (myGen != prefetchGen) return;   // 已經換了分類／關鍵字，這批可以丟掉
                    AppEntry e = list.get(i);
                    if (e == null || e.info == null) continue;
                    if (cache.get(e.pkg) != null) continue;
                    try {
                        Drawable d = e.info.loadIcon(pm);
                        if (d != null) cache.put(e.pkg, d);
                    } catch (Throwable ignored) { }
                }
            }
        });
    }

    public void load(final ApplicationInfo info, final ImageView target) {
        if (info == null || stopped) return;
        final String key = info.packageName;
        Drawable hit = cache.get(key);
        if (hit != null) {
            target.setTag(key);
            target.setImageDrawable(hit);
            return;
        }
        target.setTag(key);
        target.setImageDrawable(null);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                Drawable d = null;
                try {
                    d = info.loadIcon(pm);
                } catch (Throwable ignored) { }
                final Drawable result = d;
                if (result == null || stopped) return;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (stopped) return;
                        cache.put(key, result);
                        if (key.equals(target.getTag())) target.setImageDrawable(result);
                    }
                });
            }
        });
    }
}
