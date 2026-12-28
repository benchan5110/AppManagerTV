package com.doubao.tvappmanager

import android.content.Context
import android.content.SharedPreferences

/**
 * 執行期主題（v9.9.3 由 Java 改寫成 Kotlin，公開欄位與靜態方法對 Java 端完全一致）。
 *
 * 不再依賴 @color 資源，所以可以直接換色不用重裝。
 * v9.9 重新配過色：由「深灰 + 單色描邊」改成「近黑藍底 + 極光色光暈 + 玻璃卡」，
 * 四套主題只換強調色與底色，卡片的玻璃層與文字色共用同一套階梯。
 */
class Theme private constructor(
    @JvmField val name: String,
    /** 強調色（focus 邊、選中填色、強調文字）。 */
    @JvmField val accent: Int,
    /** 打在右上角的極光光暈。 */
    @JvmField val glow: Int,
    @JvmField val bgTop: Int,
    @JvmField val bgMid: Int,
    @JvmField val bgBottom: Int
) {
    /** 填在強調色上面的文字色（必須深色，否則對比不足）。 */
    @JvmField
    val onAccent: Int = 0xFF0A0C10.toInt()

    // 玻璃卡：常態用兩段半透白做縱向漸層，聚焦時換成強調色薄霧。
    @JvmField
    val cardTop: Int = 0x1FFFFFFF

    @JvmField
    val cardBottom: Int = 0x0AFFFFFF

    @JvmField
    val cardBorder: Int = 0x1FFFFFFF

    @JvmField
    val cardBorderFocused: Int = accent

    // 舊欄位（其他畫面仍在用，保留語意不變）
    @JvmField
    val cardBg: Int = 0x1AFFFFFF

    @JvmField
    val cardBgFocused: Int = tint(accent, 0x2E)

    @JvmField
    val panelTop: Int = 0xF720242B.toInt()

    @JvmField
    val panelBottom: Int = 0xFB0B0D12.toInt()

    @JvmField
    val textPrimary: Int = 0xFFF5F7FB.toInt()

    @JvmField
    val textSecondary: Int = 0xFFADB6C6.toInt()

    @JvmField
    val textDim: Int = 0xFF6E7889.toInt()

    @JvmField
    val knobs: Int = tint(accent, 0x59)

    @JvmField
    val dangerTint: Int = 0xFFFF8B72.toInt()

    @JvmField
    val statBg: Int = 0x12FFFFFF

    @JvmField
    val divider: Int = 0x14FFFFFF

    @JvmField
    val hairline: Int = tint(accent, 0x66)

    companion object {
        private const val PREFS = "appmgr"
        private const val KEY_THEME = "theme_index"

        @JvmField
        val NAMES = arrayOf("極光青", "霓虹紫", "冰川藍", "日落橙")

        private val ALL = arrayOf(
            Theme(NAMES[0], 0xFF5BE3C2.toInt(), 0x2E5BE3C2, 0xFF0C1319.toInt(), 0xFF080D12.toInt(), 0xFF04060A.toInt()),
            Theme(NAMES[1], 0xFFA98BFF.toInt(), 0x2EA98BFF, 0xFF100D1A.toInt(), 0xFF0A0812.toInt(), 0xFF05040A.toInt()),
            Theme(NAMES[2], 0xFF74B9FF.toInt(), 0x2E74B9FF, 0xFF0A1219.toInt(), 0xFF070D13.toInt(), 0xFF04070A.toInt()),
            Theme(NAMES[3], 0xFFFF9E64.toInt(), 0x2EFF9E64, 0xFF170F0B.toInt(), 0xFF100A08.toInt(), 0xFF070505.toInt())
        )

        private fun tint(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

        @JvmStatic
        fun count(): Int = ALL.size

        @JvmStatic
        fun byIndex(i: Int): Theme = ALL[if (i < 0 || i >= ALL.size) 0 else i]

        @JvmStatic
        fun loadIndex(c: Context): Int = prefs(c).getInt(KEY_THEME, 0)

        @JvmStatic
        fun saveIndex(c: Context, i: Int) {
            prefs(c).edit().putInt(KEY_THEME, i).apply()
        }

        @JvmStatic
        fun load(c: Context): Theme = byIndex(loadIndex(c))

        private fun prefs(c: Context): SharedPreferences =
            c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }
}
