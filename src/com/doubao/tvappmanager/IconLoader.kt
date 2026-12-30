package com.doubao.tvappmanager

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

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
 *   <li>提供 [trim]，由 Activity 的 onTrimMemory／onLowMemory 叫，
 *       系統喊記憶體緊張時即刻放掉圖示，不等待被殺。</li>
 * </ol>
 *
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
class IconLoader(pm: PackageManager) {

    private val pm: PackageManager = pm
    private val res: Resources = Resources.getSystem()
    private val cache: LruCache<String, Drawable>
    private val pool: ExecutorService = Executors.newFixedThreadPool(2)
    private val prefetchPool: ExecutorService = Executors.newSingleThreadExecutor()

    @Volatile
    private var prefetchGen = 0
    private val ui = Handler(Looper.getMainLooper())

    /** v7.3：Activity 已結束就不要再碰任何 ImageView。 */
    @Volatile
    private var stopped = false

    init {
        cache = object : LruCache<String, Drawable>(MEM_BUDGET) {
            override fun sizeOf(key: String, value: Drawable): Int = bytesOf(value)
        }
    }

    /**
     * 把圖示壓到 [MAX_PX] 以內。失敗或本來就夠細就原樣回傳。
     * 這一步是記憶體的主要來源：電視上一堆 App 的圖示本來是 512 或 1024 方形。
     */
    private fun bound(d: Drawable?): Drawable? {
        if (d == null) return null
        val w = d.intrinsicWidth
        val h = d.intrinsicHeight
        if (w <= 0 || h <= 0) return d
        if (w <= MAX_PX && h <= MAX_PX) return d
        return try {
            val s = Math.min(MAX_PX.toFloat() / w.toFloat(), MAX_PX.toFloat() / h.toFloat())
            val tw = Math.max(1, Math.round(w * s))
            val th = Math.max(1, Math.round(h * s))
            val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            d.setBounds(0, 0, tw, th)
            d.draw(c)
            BitmapDrawable(res, bmp)
        } catch (t: Throwable) {
            d
        }
    }

    fun clear() {
        cache.evictAll()
    }

    /** v9.9.5：系統記憶體緊張時主動放掉圖示，不要等 LMK 殺進程。 */
    fun trim() {
        clear()
    }

    /**
     * v7.3：Activity 結束時收線程。
     * 之前沒有這個方法，換語言（recreate）一次就多留下兩個常駐線程，
     * 而且它們還會把舊 Activity 的 ImageView 抓在手裡。
     */
    fun shutdown() {
        stopped = true
        try { pool.shutdownNow() } catch (ignored: Throwable) { }
        try { prefetchPool.shutdownNow() } catch (ignored: Throwable) { }
        ui.removeCallbacksAndMessages(null)
        clear()
    }

    /** 預熱前 limit 個圖示，滑到第二屏時已經有圖，減少白格。
     *  v4：改用獨立單線程 + 延遲 220ms，避免跟正在顯示的圖示搶那兩個線程（這是舊版會頓的原因）。 */
    fun prefetch(list: List<AppEntry>?, limit: Int) {
        if (list == null || list.isEmpty()) return
        val n = Math.min(limit, list.size)
        val myGen = ++prefetchGen
        prefetchPool.execute {
            try { Thread.sleep(220) } catch (ignored: InterruptedException) { }
            for (i in 0 until n) {
                if (myGen != prefetchGen) return@execute   // 已經換了分類／關鍵字，這批可以丟掉
                val e = list[i] ?: continue
                val info = e.info ?: continue
                if (cache.get(e.pkg) != null) continue
                try {
                    val d = bound(info.loadIcon(pm))
                    if (d != null) cache.put(e.pkg, d)
                } catch (ignored: Throwable) { }
            }
        }
    }

    fun load(info: ApplicationInfo?, target: ImageView) {
        if (info == null || stopped) return
        val key = info.packageName
        val hit = cache.get(key)
        if (hit != null) {
            target.tag = key
            target.setImageDrawable(hit)
            return
        }
        target.tag = key
        target.setImageDrawable(null)
        pool.execute {
            var d: Drawable? = null
            try {
                d = bound(info.loadIcon(pm))
            } catch (ignored: Throwable) { }
            val result = d
            if (result == null || stopped) return@execute
            ui.post {
                if (stopped) return@post
                cache.put(key, result)
                if (key == target.tag) target.setImageDrawable(result)
            }
        }
    }

    companion object {
        /** 圖示快取上限：10 MB（按位元組計）。 */
        private const val MEM_BUDGET = 10 * 1024 * 1024

        /** 單一圖示最長邊上限（px）。78 dp 在 2x 密度電視上約 156 px，留一點餘裕。 */
        private const val MAX_PX = 192

        /** 非點陣圖 Drawable 的估值，避免 sizeOf 回 0 讓快取無限長。 */
        private const val FALLBACK_BYTES = 96 * 1024

        private fun bytesOf(d: Drawable?): Int {
            if (d is BitmapDrawable) {
                val b = d.bitmap
                if (b != null && !b.isRecycled) {
                    try {
                        return Math.max(1, b.byteCount)
                    } catch (ignored: Throwable) { }
                }
            }
            return FALLBACK_BYTES
        }
    }
}
