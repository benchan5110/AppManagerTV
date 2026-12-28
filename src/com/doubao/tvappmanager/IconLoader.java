package com.doubao.tvappmanager;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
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
 *
 * <p>v9.9.5 穩定性改動（TV / Google TV 盒子 RAM 少，這是最常見的殺進程原因）：</p>
 * <ol>
 *   <li>快取由「160 個」改成<b>按位元組計</b>（上限 10 MB）。舊版計數不計大小，
 *       一個 512×512 的圖示就 1 MB，160 個最多 160 MB，1 GB RAM 的盒子一定被 LMK 殺；</li>
 *   <li>載入時把圖示<b>壓到 192 px</b> 以內（卡片圖示只有 78 dp，根本用不到 4K 圖）；
 *       非點陣圖的 Drawable（自適應圖示等）就直接柵格化到這個尺寸；</li>
 *   <li>提供 {@link #trim()}，由 Activity 的 onTrimMemory／onLowMemory 叫，
 *       系統喊記憶體緊張時即刻放掉圖示，唔等被殺。</li>
 * </ol>
 */
public class IconLoader {

    /** 圖示快取上限：10 MB（按位元組計）。 */
    private static final int MEM_BUDGET = 10 * 1024 * 1024;
    /** 單一圖示最長邊上限（px）。78 dp 在 2x 密度電視上約 156 px，留一點餘裕。 */
    private static final int MAX_PX = 192;
    /** 非點陣圖 Drawable 的估值，避免 sizeOf 回 0 讓快取無限長。 */
    private static final int FALLBACK_BYTES = 96 * 1024;

    private final PackageManager pm;
    private final Resources res;
    private final LruCache<String, Drawable> cache;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final ExecutorService prefetchPool = Executors.newSingleThreadExecutor();
    private volatile int prefetchGen;
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** v7.3：Activity 已結束就不要再碰任何 ImageView。 */
    private volatile boolean stopped;

    public IconLoader(PackageManager pm) {
        this.pm = pm;
        this.res = Resources.getSystem();
        this.cache = new LruCache<String, Drawable>(MEM_BUDGET) {
            @Override
            protected int sizeOf(String key, Drawable d) {
                return bytesOf(d);
            }
        };
    }

    private static int bytesOf(Drawable d) {
        if (d instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) d).getBitmap();
            if (b != null && !b.isRecycled()) {
                try {
                    return Math.max(1, b.getByteCount());
                } catch (Throwable ignored) { }
            }
        }
        return FALLBACK_BYTES;
    }

    /**
     * 把圖示壓到 {@link #MAX_PX} 以內。失敗或本來就夠細就原樣回傳。
     * 這一步是記憶體的主要來源：電視上一堆 App 的圖示本來是 512 或 1024 方形。
     */
    private Drawable bound(Drawable d) {
        if (d == null) return null;
        int w = d.getIntrinsicWidth();
        int h = d.getIntrinsicHeight();
        if (w <= 0 || h <= 0) return d;
        if (w <= MAX_PX && h <= MAX_PX) return d;
        try {
            float s = Math.min((float) MAX_PX / (float) w, (float) MAX_PX / (float) h);
            int tw = Math.max(1, Math.round(w * s));
            int th = Math.max(1, Math.round(h * s));
            Bitmap bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, tw, th);
            d.draw(c);
            BitmapDrawable bd = new BitmapDrawable(res, bmp);
            return bd;
        } catch (Throwable t) {
            return d;
        }
    }

    public void clear() {
        cache.evictAll();
    }

    /** v9.9.5：系統記憶體緊張時主動放掉圖示，唔好等 LMK 殺進程。 */
    public void trim() {
        clear();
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
        clear();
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
                        Drawable d = bound(e.info.loadIcon(pm));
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
                    d = bound(info.loadIcon(pm));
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
