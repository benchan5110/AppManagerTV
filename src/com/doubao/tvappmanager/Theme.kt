package com.doubao.tvappmanager

import android.content.Context
import android.content.SharedPreferences

/**
 * 執行期主題（v9.9.3 由 Java 改寫成 Kotlin，公開欄位與靜態方法對 Java 端完全一致）。
 *
 * 不再依賴 @color 資源，所以可以直接換色不用重裝。
 * v9.9 重新配過色：由「深灰 + 單色描邊」改成「近黑藍底 + 極光色光暈 + 玻璃卡」，
 * 四套主題只換強調色與底色，卡片的玻璃層與文字色共用同一套階梯。
 *
 * v9.9.38：Theme 由「只換底色＋強調色」擴充成可以換埋整套餐具（卡片漸層、聚焦卡、面板、
 * 文字色），第 5 套「橫幅藍」就是照電視管家橫幅風格配：深寶藍底 + 亮藍色玻璃卡磚，
 * 常態卡已經是飽和藍漸層，聚焦時整塊提亮，不是得個邊框。
 */
class Theme private constructor(
    @JvmField val name: String,
    /** 強調色（focus 邊、選中填色、強調文字）。 */
    @JvmField val accent: Int,
    /** 打在右上角的極光光暈。 */
    @JvmField val glow: Int,
    @JvmField val bgTop: Int,
    @JvmField val bgMid: Int,
    @JvmField val bgBottom: Int,
    /** 打右上角的第二團極光光暈（青綠＋冰藍，對應手機推送介面）。 */
    @JvmField val glow2: Int = 0x2E74B9FF,
    /** 第二強調色：按鈕與選中分頁的青綠→冰藍漸層終點。 */
    @JvmField val accent2: Int = 0xFF74B9FF.toInt(),
    /** 填在強調色上面的文字色（必須跟強調色有足夠對比）。 */
    @JvmField val onAccent: Int = 0xFF0A0C10.toInt(),
    // 卡片：常態漸層＋邊，聚焦漸層＋邊
    @JvmField val cardTop: Int = 0x1FFFFFFF,
    @JvmField val cardBottom: Int = 0x0AFFFFFF,
    @JvmField val cardBorder: Int = 0x1FFFFFFF,
    @JvmField val cardFocusTop: Int = tint(accent, 0x24),
    @JvmField val cardFocusBottom: Int = tint(accent, 0x08),
    @JvmField val cardFocusBorder: Int = accent,
    // 浮層面板（設定／資訊／詳情等）
    @JvmField val panelTop: Int = 0xF720242B.toInt(),
    @JvmField val panelBottom: Int = 0xFB0B0D12.toInt(),
    // 文字
    @JvmField val textPrimary: Int = 0xFFF5F7FB.toInt(),
    @JvmField val textSecondary: Int = 0xFFADB6C6.toInt(),
    @JvmField val textDim: Int = 0xFF6E7889.toInt()
) {
    @JvmField
    val cardBorderFocused: Int = accent

    // 舊欄位（其他畫面仍在用，保留語意不變）
    @JvmField
    val cardBg: Int = 0x1AFFFFFF

    @JvmField
    val cardBgFocused: Int = tint(accent, 0x2E)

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
        val NAMES = arrayOf("極光青", "霓虹紫", "冰川藍", "日落橙", "橫幅藍", "琥珀金")

        private val ALL = arrayOf(
            // v9.9.58「極光青」：與手機推送網頁同一套配色（#070B11 底、青綠 #5BE3C2 → 冰藍 #74B9FF 漸層、
            // 深藍玻璃卡 rgba(24,36,50,.82)、細白描邊）。
            Theme(
                name = NAMES[0],
                accent = 0xFF5BE3C2.toInt(),
                glow = 0x295BE3C2,
                bgTop = 0xFF0B131B.toInt(),
                bgMid = 0xFF070B11.toInt(),
                bgBottom = 0xFF05080D.toInt(),
                glow2 = 0x2974B9FF,
                accent2 = 0xFF74B9FF.toInt(),
                onAccent = 0xFF05131A.toInt(),
                cardTop = 0xF0162432.toInt(),
                cardBottom = 0xF70D151F.toInt(),
                cardBorder = 0x17FFFFFF,
                cardFocusTop = 0x4D5BE3C2,
                cardFocusBottom = 0x2E74B9FF,
                cardFocusBorder = 0xE65BE3C2.toInt(),
                panelTop = 0xF2162432.toInt(),
                panelBottom = 0xF90D151F.toInt(),
                textPrimary = 0xFFEEF4F8.toInt(),
                textSecondary = 0xFF97A8BA.toInt(),
                textDim = 0xFF68798B.toInt()
            ),
            Theme(NAMES[1], 0xFFA98BFF.toInt(), 0x2EA98BFF, 0xFF100D1A.toInt(), 0xFF0A0812.toInt(), 0xFF05040A.toInt(),
                glow2 = 0x2E74B9FF, accent2 = 0xFFC4B5FF.toInt()),
            Theme(NAMES[2], 0xFF74B9FF.toInt(), 0x2E74B9FF, 0xFF0A1219.toInt(), 0xFF070D13.toInt(), 0xFF04070A.toInt(),
                glow2 = 0x2E5BE3C2, accent2 = 0xFFA8D4FF.toInt()),
            Theme(NAMES[3], 0xFFFF9E64.toInt(), 0x2EFF9E64, 0xFF170F0B.toInt(), 0xFF100A08.toInt(), 0xFF070505.toInt(),
                glow2 = 0x2EFF9E64, accent2 = 0xFFFFC29E.toInt()),
            // v9.9.38「橫幅藍」：深寶藍底 + 亮藍玻璃橫幅卡（參考電視管家橫幅／應用縮圖風格）
            Theme(
                NAMES[4],
                accent = 0xFF7FD0FF.toInt(),
                glow = 0x553B9BFF,
                bgTop = 0xFF12418F.toInt(),
                bgMid = 0xFF0B2A66.toInt(),
                bgBottom = 0xFF061A45.toInt(),
                glow2 = 0x2E74B9FF,
                accent2 = 0xFF7FD0FF.toInt(),
                onAccent = 0xFF06152E.toInt(),
                cardTop = 0xFF2E90F0.toInt(),
                cardBottom = 0xFF1661BF.toInt(),
                cardBorder = 0x997CC6FF.toInt(),
                cardFocusTop = 0xFF5AB2FF.toInt(),
                cardFocusBottom = 0xFF1F7AD9.toInt(),
                cardFocusBorder = 0xFFD6EEFF.toInt(),
                panelTop = 0xF7153C7E.toInt(),
                panelBottom = 0xFB0A2455.toInt(),
                textPrimary = 0xFFFFFFFF.toInt(),
                textSecondary = 0xFFC6DCFF.toInt(),
                textDim = 0xFF9DB8E6.toInt()
            ),
            // v9.9.43「琥珀金」：暖黑棕底 + 琥珀金光暈 + 暖色玻璃卡
            Theme(
                NAMES[5],
                accent = 0xFFF5C26B.toInt(),
                glow = 0x33F0B44C,
                bgTop = 0xFF1C140A.toInt(),
                bgMid = 0xFF110C07.toInt(),
                bgBottom = 0xFF070503.toInt(),
                glow2 = 0x2EFFD08A,
                accent2 = 0xFFFFE0A3.toInt(),
                onAccent = 0xFF2A1A04.toInt(),
                cardTop = 0x24FFE2A6,
                cardBottom = 0x0FFFD08A,
                cardBorder = 0x33FFE2A6,
                cardFocusTop = 0x3DF5C26B,
                cardFocusBottom = 0x14F5C26B,
                cardFocusBorder = 0xFFF5C26B.toInt(),
                panelTop = 0xF7231B11.toInt(),
                panelBottom = 0xFB0D0906.toInt(),
                textPrimary = 0xFFFFF6E4.toInt(),
                textSecondary = 0xFFE3CFAF.toInt(),
                textDim = 0xFF9C8A70.toInt()
            )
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
