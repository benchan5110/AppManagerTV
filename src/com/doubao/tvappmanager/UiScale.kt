package com.doubao.tvappmanager

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * v7.2：依電視解像度自動調整介面密度。
 *
 * 問題：Android TV 的「邏輯寬度」不是固定的。同樣 1920×1080 的面板，
 * 有些電視回報 320dpi（＝960dp 寬），有些回報 240dpi（＝1280dp 寬），
 * 4K 電視甚至可能回報 1920dp 寬。同一份 dp 版面放到這些機器上，
 * 大小可以相差一倍以上——4K 電視上像螞蟻，某些盒子又大到按鈕被切掉。
 *
 * 做法：在 attachBaseContext 時，把「真實像素寬度 ÷ 目標邏輯寬度」算成新的 densityDpi，
 * 連 screenWidthDp / screenHeightDp 一起覆寫，讓介面永遠落在一個舒服的區間。
 * 這裡改的是 Resources 的密度，不是電視的輸出解像度——App 無權改系統顯示模式。
 *
 * v9.9.40：由 Java 改寫成 Kotlin（object + @JvmStatic，呼叫端語法不變）。
 */
object UiScale {

    /** 跟隨解像度自動（預設）。 */
    const val AUTO = 0

    /** 介面偏小：邏輯寬度 1100dp。 */
    const val SMALL = 1

    /** 標準：邏輯寬度 1000dp。 */
    const val NORMAL = 2

    /** 介面偏大：邏輯寬度 940dp。 */
    const val LARGE = 3

    /** 不調整，完全用電視回報的密度。 */
    const val OFF = 4

    /** 版面最寬的固定元素是設定面板 900dp，所以邏輯寬度不能低於 940dp。 */
    internal const val MIN_DP = 940
    internal const val MAX_DP = 1120
    internal const val AUTO_TARGET = 1000

    private const val PREFS = "appmgr"
    private const val KEY = "ui_scale"

    @JvmStatic
    fun index(c: Context): Int {
        return try {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, AUTO)
        } catch (t: Throwable) {
            AUTO
        }
    }

    @JvmStatic
    fun save(c: Context, mode: Int) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY, mode).apply()
    }

    @JvmStatic
    fun targetDp(mode: Int): Int {
        if (mode == SMALL) return 1100
        if (mode == NORMAL) return AUTO_TARGET
        if (mode == LARGE) return MIN_DP
        return 0
    }

    /**
     * 回傳 {寬px, 高px, 目前dpi}。用 Display.getRealMetrics 拿真實面板像素，
     * 拿不到就退回 Resources 的 metrics。
     */
    @JvmStatic
    fun real(c: Context): IntArray {
        val out = intArrayOf(0, 0, 0)
        try {
            val wm = c.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val d = wm?.defaultDisplay
            if (d != null) {
                val m = DisplayMetrics()
                if (Build.VERSION.SDK_INT >= 17) {
                    d.getRealMetrics(m)
                } else {
                    @Suppress("DEPRECATION")
                    d.getMetrics(m)
                }
                out[0] = m.widthPixels
                out[1] = m.heightPixels
                out[2] = m.densityDpi
            }
        } catch (t: Throwable) {
            // 某些廠商精簡過的 TV 會拋例外，下面用 Resources 兜底
        }
        if (out[0] <= 0 || out[2] <= 0) {
            val m = c.resources.displayMetrics
            out[0] = m.widthPixels
            out[1] = m.heightPixels
            out[2] = m.densityDpi
        }
        return out
    }

    /** 不加任何覆寫時，這台電視的邏輯寬度（dp）。 */
    @JvmStatic
    fun rawWidthDp(c: Context): Int {
        val r = real(c)
        if (r[0] <= 0 || r[2] <= 0) return 0
        return Math.round(r[0] * 160f / r[2])
    }

    /**
     * 依目前設定算出「實際生效」的邏輯寬度；AUTO 且已在舒服區間時等於原始值。
     * 設定頁顯示用。
     */
    @JvmStatic
    fun effectiveWidthDp(c: Context): Int {
        val r = real(c)
        if (r[0] <= 0 || r[2] <= 0) return 0
        val mode = index(c)
        if (mode == OFF) return rawWidthDp(c)
        var target = targetDp(mode)
        if (target == 0) {
            val raw = rawWidthDp(c)
            if (raw in MIN_DP..MAX_DP) return raw
            target = if (raw > MAX_DP) AUTO_TARGET else MIN_DP
        }
        var dpi = Math.round(r[0] * 160f / target)
        if (dpi < 120) dpi = 120
        if (dpi > 640) dpi = 640
        return Math.round(r[0] * 160f / dpi)
    }

    /**
     * 包一層「密度被改寫」的 Context。必須在 setContentView 之前呼叫，
     * 否則 inflate 出來的版面仍然用舊密度。
     */
    @JvmStatic
    fun wrap(base: Context): Context {
        try {
            val mode = index(base)
            if (mode == OFF) return base

            val r = real(base)
            val pxW = r[0]
            val pxH = r[1]
            val dpi = r[2]
            if (pxW < 480 || dpi <= 0) return base

            val raw = Math.round(pxW * 160f / dpi)
            var target = targetDp(mode)
            if (target == 0) {
                // AUTO：本來就在舒服區間就完全不插手，避免無謂的 1~2% 差異
                if (raw in MIN_DP..MAX_DP) return base
                target = if (raw > MAX_DP) AUTO_TARGET else MIN_DP
            }

            var ndpi = Math.round(pxW * 160f / target)
            if (ndpi < 120) ndpi = 120
            if (ndpi > 640) ndpi = 640
            if (ndpi == dpi) return base

            val cfg = Configuration(base.resources.configuration)
            cfg.densityDpi = ndpi
            // 這三個欄位系統不會幫我們重算，要自己按新密度填回去
            val wDp = Math.max(1, Math.round(pxW * 160f / ndpi))
            val hDp = Math.max(1, if (pxH > 0) Math.round(pxH * 160f / ndpi) else wDp * 9 / 16)
            cfg.screenWidthDp = wDp
            cfg.screenHeightDp = hDp
            cfg.smallestScreenWidthDp = Math.min(wDp, hDp)
            return base.createConfigurationContext(cfg)
        } catch (t: Throwable) {
            return base
        }
    }
}
