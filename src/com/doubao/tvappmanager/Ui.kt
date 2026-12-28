package com.doubao.tvappmanager

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 尺寸、時間、字串的小工具（v9.9.3 由 Java 改寫成 Kotlin，Java 端呼叫語法完全一樣）。 */
object Ui {

    @JvmStatic
    fun dp(c: Context, v: Float): Int = Math.round(v * c.resources.displayMetrics.density)

    @JvmStatic
    fun readableSize(bytes: Long): String {
        if (bytes <= 0L) return "-"
        val units = arrayOf("B", "KB", "MB", "GB")
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1024.0 && i < units.size - 1) {
            v /= 1024.0
            i++
        }
        return if (v >= 100.0 || i == 0) String.format(Locale.US, "%.0f %s", v, units[i])
        else String.format(Locale.US, "%.1f %s", v, units[i])
    }

    @JvmStatic
    fun date(time: Long): String {
        if (time <= 0L) return "-"
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))
    }
}
