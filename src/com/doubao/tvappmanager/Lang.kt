package com.doubao.tvappmanager

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * v7.0：介面語言覆寫（v9.6 起改由 Kotlin 編寫，Java 呼叫端完全不用改）。
 *
 * 預設「跟隨系統」——電視是中文就中文，是英文就英文。
 * 但如果電視系統語言不是你想要的那一種，可以在設定頁強制指定繁體中文或 English。
 *
 * 做法是包一層 Configuration 的 Context（API 17 起可用），
 * Application 與 Activity 都在 attachBaseContext 包一次，
 * 所以連 getApplicationContext().getString() 拿到的也是同一語言。
 */
object Lang {

    const val AUTO = 0
    const val ZH = 1
    const val EN = 2

    private const val PREFS = "appmgr"
    private const val KEY = "lang_mode"

    @JvmStatic
    fun index(c: Context): Int = try {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, AUTO)
    } catch (t: Throwable) {
        AUTO
    }

    @JvmStatic
    fun save(c: Context, mode: Int) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, mode).apply()
    }

    /** 只換語言，其他（字體縮放、深色模式…）保持系統原樣。 */
    @JvmStatic
    fun wrap(base: Context): Context {
        val mode = index(base)
        if (mode == AUTO) return base
        return try {
            val loc = if (mode == EN) Locale.US else Locale.TRADITIONAL_CHINESE
            val cfg = Configuration(base.resources.configuration)
            cfg.setLocale(loc)
            cfg.setLayoutDirection(loc)
            base.createConfigurationContext(cfg)
        } catch (t: Throwable) {
            base
        }
    }
}
