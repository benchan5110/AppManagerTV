package com.doubao.tvappmanager

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable

/**
 * 用代碼生形狀，換主題即時生效（XML 資源做不到）。
 *
 * v9.9 統一了「圓角階梯」：卡 22dp、膠囊 14dp、按鈕 14dp、面板 24dp、小格 12dp。
 * 舊版每個畫面各自寫 14 / 16 / 18 / 20 / 26，視覺上湊不出一個系統，這次一次收乾淨。
 * v9.9.30：膠囊／按鈕原本用 22～30dp，高度不夠就被夾成「正橢圓」，整塊看起來太圓太腫；
 * 現在收到 14dp（接近方圓的圓角矩形），只保留卡片與面板的大圓角層級。
 *
 * v9.9.58：對齊手機推送網頁的「極光玻璃」風格：
 * - 卡片改深藍玻璃縱向漸層＋細白描邊；聚焦改青綠→冰藍半透明漸層＋亮青邊。
 * - 主要按鈕、選中分頁、選中篩選改青綠 #5BE3C2 → 冰藍 #74B9FF 對角漸層；
 *   一般按鈕與篩選改半透深色玻璃，聚焦時才亮起漸層。
 *
 * v9.9.40：由 Java 改寫成 Kotlin（object + @JvmStatic，Java／Kotlin 呼叫端語法不變）。
 */
object Shapes {

    private fun tint(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    @JvmStatic
    fun roundRect(c: Context, fill: Int, radiusDp: Float, strokeColor: Int, strokeDp: Float): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.setColor(fill)
        d.cornerRadius = Ui.dp(c, radiusDp).toFloat()
        if (strokeDp > 0f) d.setStroke(Math.max(1, Ui.dp(c, strokeDp)), strokeColor)
        return d
    }

    @JvmStatic
    fun gradientRect(c: Context, top: Int, bottom: Int, radiusDp: Float,
                     strokeColor: Int, strokeDp: Float): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom))
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = Ui.dp(c, radiusDp).toFloat()
        if (strokeDp > 0f) d.setStroke(Math.max(1, Ui.dp(c, strokeDp)), strokeColor)
        return d
    }

    /** 多色對角漸層（主要按鈕、選中分頁、主要標籤共用）。 */
    @JvmStatic
    fun gradient3(c: Context, colors: IntArray, radiusDp: Float,
                  strokeColor: Int, strokeDp: Float): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors)
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = Ui.dp(c, radiusDp).toFloat()
        if (strokeDp > 0f) d.setStroke(Math.max(1, Ui.dp(c, strokeDp)), strokeColor)
        return d
    }

    /** 極光青→冰藍漸層（手機推送介面按鈕／選中分頁的主視覺）。 */
    @JvmStatic
    fun accentGradient(c: Context, t: Theme, radiusDp: Float = 14f,
                       strokeColor: Int = 0x47FFFFFF, strokeDp: Float = 1f): GradientDrawable {
        return gradient3(c, intArrayOf(0xFF8BF1DC.toInt(), t.accent, t.accent2),
            radiusDp, strokeColor, strokeDp)
    }

    /** 無描邊的小面積漸層色塊（勾選框、進度條、底欄小圓點）。 */
    @JvmStatic
    fun accentBlock(c: Context, t: Theme, radiusDp: Float = 8f): Drawable {
        return accentGradient(c, t, radiusDp, 0, 0f)
    }

    /** 縱向漸層（卡片用，比 TL_BR 更像玻璃）。 */
    private fun vertical(c: Context, top: Int, bottom: Int, radiusDp: Float,
                         strokeColor: Int, strokeDp: Float): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = Ui.dp(c, radiusDp).toFloat()
        if (strokeDp > 0f) d.setStroke(Math.max(1, Ui.dp(c, strokeDp)), strokeColor)
        return d
    }

    /** 背景：底色漸層 + 兩團極光 + 點陣 + 底部暗角（見 Backdrop）。 */
    @JvmStatic
    fun screenBg(c: Context, t: Theme): Drawable {
        return Backdrop(t.bgTop, t.bgMid, t.bgBottom, t.glow, t.glow2)
    }

    /** 卡片四態：聚焦+已選 > 已選 > 聚焦 > 常態。 */
    @JvmStatic
    fun cardSelector4(c: Context, t: Theme): Drawable {
        val r = 22f
        val normal = vertical(c, t.cardTop, t.cardBottom, r, t.cardBorder, 1f)
        val focused = vertical(c, t.cardFocusTop, t.cardFocusBottom, r, t.cardFocusBorder, 1.5f)
        val selected = vertical(c, tint(t.accent, 0x3D), tint(t.accent2, 0x1E), r, t.accent, 1.5f)
        val both = vertical(c, tint(t.accent, 0x5C), tint(t.accent2, 0x30), r, t.accent, 2f)
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_focused, android.R.attr.state_selected), both)
        s.addState(intArrayOf(android.R.attr.state_selected), selected)
        s.addState(intArrayOf(android.R.attr.state_focused), focused)
        s.addState(intArrayOf(android.R.attr.state_pressed), focused)
        s.addState(intArrayOf(), normal)
        return s
    }

    /**
     * 卡片背景（雙軌：由程式決定「有沒有被勾選」，只讓 focus/pressed 交給系統）。
     * GridView 內部會自己對 children 呼叫 setSelected，勾選態用 state_selected 會被清除，
     * 所以照舊由程式直接換 drawable。
     */
    @JvmStatic
    fun cardState(c: Context, t: Theme, selected: Boolean): Drawable {
        val r = 22f
        // v9.9.67：勾選與焦點分開表達——勾選只在方塊與淡底色顯示，焦點用粗亮框＋提亮玻璃。
        if (selected) {
            val on = vertical(c, tint(t.accent, 0x1A), tint(t.accent2, 0x0A), r, tint(t.accent, 0x4D), 1f)
            val onFocused = vertical(c, t.cardFocusTop, t.cardFocusBottom, r, t.cardFocusBorder, 3f)
            return twoState(on, onFocused)
        }
        val normal = vertical(c, t.cardTop, t.cardBottom, r, t.cardBorder, 1f)
        val focused = vertical(c, t.cardFocusTop, t.cardFocusBottom, r, t.cardFocusBorder, 3f)
        return twoState(normal, focused)
    }

    /** 分類 tab（膠囊）：常態透明細邊，聚焦淡霧 + accent 邊。 */
    @JvmStatic
    fun tabSelector(c: Context, t: Theme): Drawable {
        return twoState(
            roundRect(c, 0x0AFFFFFF, 14f, 0x14FFFFFF, 1f),
            roundRect(c, tint(t.accent, 0x26), 14f, t.accent, 1.5f)
        )
    }

    @JvmStatic
    fun tabSelected(c: Context, t: Theme): Drawable {
        return accentGradient(c, t, 14f, 0x1FFFFFFF, 1f)
    }

    /** 已選中的頂部分頁：極光青→冰藍漸層＋細白邊。 */
    @JvmStatic
    fun tabActive(c: Context, t: Theme): Drawable {
        return accentGradient(c, t, 14f, 0x47FFFFFF, 1f)
    }

    /** 常態分頁：深色半透玻璃。 */
    @JvmStatic
    fun tabIdle(c: Context, t: Theme): Drawable {
        return roundRect(c, 0x0AFFFFFF, 14f, 0x14FFFFFF, 1f)
    }

    @JvmStatic
    fun chipSelector(c: Context, t: Theme): Drawable {
        return twoState(
            roundRect(c, 0x0DFFFFFF, 12f, 0x17FFFFFF, 1f),
            roundRect(c, tint(t.accent, 0x26), 12f, t.accent, 1.5f)
        )
    }

    @JvmStatic
    fun chipSelected(c: Context, t: Theme): Drawable {
        return accentGradient(c, t, 12f, 0x2EFFFFFF, 1f)
    }

    /** 一般按鈕：常態半透玻璃，聚焦轉極光漸層（文字由呼叫端轉深色）。 */
    @JvmStatic
    fun buttonSelector(c: Context, t: Theme): Drawable {
        return twoState(
            vertical(c, 0x16FFFFFF, 0x0AFFFFFF, 14f, 0x26FFFFFF, 1f),
            accentGradient(c, t, 14f, 0x47FFFFFF, 1.5f)
        )
    }

    /** 主要按鈕：極光青→冰藍漸層，聚焦加亮邊。 */
    @JvmStatic
    fun buttonPrimary(c: Context, t: Theme): Drawable {
        val normal = accentGradient(c, t, 14f, 0x26FFFFFF, 1f)
        val focused = accentGradient(c, t, 14f, 0x80FFFFFF.toInt(), 2f)
        return twoState(normal, focused)
    }

    @JvmStatic
    fun dangerButtonSelector(c: Context, t: Theme): Drawable {
        val soft = tint(t.dangerTint, 0x22)
        return twoState(
            vertical(c, soft, tint(t.dangerTint, 0x10), 14f, tint(t.dangerTint, 0x66), 1f),
            roundRect(c, t.dangerTint, 14f, 0x00000000, 0f)
        )
    }

    @JvmStatic
    fun panelBg(c: Context, t: Theme): Drawable {
        return vertical(c, t.panelTop, t.panelBottom, 24f, 0x1FFFFFFF, 1f)
    }

    /** 搜尋／設定層的內層卡（比面板更淡）。 */
    @JvmStatic
    fun innerCard(c: Context, t: Theme): Drawable {
        return vertical(c, 0x14FFFFFF, 0x08FFFFFF, 18f, 0x17FFFFFF, 1f)
    }

    @JvmStatic
    fun statCell(c: Context, t: Theme): Drawable {
        return vertical(c, 0x14FFFFFF, 0x0AFFFFFF, 14f, 0x17FFFFFF, 1f)
    }

    @JvmStatic
    fun searchBox(c: Context, t: Theme): Drawable {
        return vertical(c, 0xCC050A10.toInt(), 0xE6050A10.toInt(), 14f, tint(t.accent, 0x8C), 1.5f)
    }

    /** 底部多選浮島。 */
    @JvmStatic
    fun floatBar(c: Context, t: Theme): Drawable {
        return vertical(c, 0xF5162432.toInt(), 0xFB0D151F.toInt(), 20f, 0x26FFFFFF, 1f)
    }

    /** 左上角品牌標記的底：圓角方塊 + 青綠到冰藍薄霧 + 一圈細邊。 */
    @JvmStatic
    fun logoChip(c: Context, t: Theme): Drawable {
        return vertical(c, tint(t.accent, 0x42), tint(t.accent2, 0x26), 14f, tint(t.accent, 0x8C), 1f)
    }

    /** 標題列底下的極細分隔線（中間亮、兩端淡出）。 */
    @JvmStatic
    fun hairline(c: Context, t: Theme): Drawable {
        val d = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0x00FFFFFF, tint(t.accent, 0x52), 0x00FFFFFF))
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = Ui.dp(c, 1f).toFloat()
        return d
    }

    private fun twoState(normal: Drawable, focused: Drawable): Drawable {
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_focused), focused)
        s.addState(intArrayOf(android.R.attr.state_pressed), focused)
        s.addState(intArrayOf(), normal)
        return s
    }
}
