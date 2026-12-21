package com.doubao.tvappmanager;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;

/** 用代碼生形狀，換主題即時生效（XML 資源做不到）。v4 圓角統一放大、加入 tab 與浮島樣式。 */
public final class Shapes {

    private Shapes() { }

    public static GradientDrawable roundRect(Context c, int fill, float radiusDp,
                                             int strokeColor, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(Ui.dp(c, radiusDp));
        if (strokeDp > 0f) d.setStroke(Math.max(1, Ui.dp(c, strokeDp)), strokeColor);
        return d;
    }

    public static GradientDrawable gradientRect(Context c, int top, int bottom,
                                                float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{top, bottom});
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(Ui.dp(c, radiusDp));
        if (strokeDp > 0f) d.setStroke(Math.max(1, Ui.dp(c, strokeDp)), strokeColor);
        return d;
    }

    public static Drawable screenBg(Context c, Theme t) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{t.bgTop, t.bgBottom});
        d.setShape(GradientDrawable.RECTANGLE);
        return d;
    }

    /** 卡片四態：聚焦+已選 > 已選 > 聚焦 > 常態。圓角 20dp。 */
    public static Drawable cardSelector4(Context c, Theme t) {
        float r = 20f;
        GradientDrawable normal = roundRect(c, t.cardBg, r, t.cardBorder, 1f);
        GradientDrawable focused = roundRect(c, t.cardBgFocused, r, t.accent, 2.5f);
        GradientDrawable selected = roundRect(c, (t.accent & 0x00FFFFFF) | 0x3A000000,
                r, t.accent, 2f);
        GradientDrawable both = roundRect(c, t.accent, r, t.accent, 2.5f);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_selected}, both);
        s.addState(new int[]{android.R.attr.state_selected}, selected);
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{android.R.attr.state_pressed}, focused);
        s.addState(new int[]{}, normal);
        return s;
    }

    /**
     * 卡片背景（雙軌：由程式決定「有沒有被勾選」，只讓 focus/pressed 交給系統）。
     * v4.1：GridView 內部會自己對 children 呼叫 setSelected，導致勾選態被清掉，
     * 所以不再用 state_selected，改成「已選 / 未選」兩組 drawable 直接換。
     */
    public static Drawable cardState(Context c, Theme t, boolean selected) {
        float r = 20f;
        if (selected) {
            GradientDrawable on = roundRect(c, (t.accent & 0x00FFFFFF) | 0x3C000000,
                    r, t.accent, 2f);
            GradientDrawable onFocused = roundRect(c, (t.accent & 0x00FFFFFF) | 0x66000000,
                    r, t.accent, 3f);
            return twoState(on, onFocused);
        }
        GradientDrawable normal = roundRect(c, t.cardBg, r, t.cardBorder, 1f);
        GradientDrawable focused = roundRect(c, t.cardBgFocused, r, t.accent, 2.5f);
        return twoState(normal, focused);
    }

    /** 分類 tab：聚焦＝淡底＋accent 邊；選中由 chipSelected 另外指定。 */
    public static Drawable tabSelector(Context c, Theme t) {
        return twoState(
                roundRect(c, 0x00000000, 18f, 0x00000000, 0f),
                roundRect(c, 0x24FFFFFF, 18f, t.accent, 2f));
    }

    public static Drawable tabSelected(Context c, Theme t) {
        return roundRect(c, (t.accent & 0x00FFFFFF) | 0x2A000000, 18f, t.knobs, 1f);
    }

    public static Drawable chipSelector(Context c, Theme t) {
        return twoState(
                roundRect(c, 0x10FFFFFF, 14f, 0x00000000, 0f),
                roundRect(c, 0x26FFFFFF, 14f, t.accent, 2f));
    }

    public static Drawable chipSelected(Context c, Theme t) {
        return roundRect(c, (t.accent & 0x00FFFFFF) | 0x2A000000, 14f, t.knobs, 1f);
    }

    /** 一般按鈕：聚焦時整塊填強調色（文字轉深色）。 */
    public static Drawable buttonSelector(Context c, Theme t) {
        return twoState(
                roundRect(c, 0x1AFFFFFF, 20f, 0x00000000, 0f),
                roundRect(c, t.accent, 20f, 0x00000000, 0f));
    }

    public static Drawable dangerButtonSelector(Context c, Theme t) {
        int soft = (t.dangerTint & 0x00FFFFFF) | 0x1F000000;
        return twoState(
                roundRect(c, soft, 20f, 0x00000000, 0f),
                roundRect(c, t.dangerTint, 20f, 0x00000000, 0f));
    }

    public static Drawable panelBg(Context c, Theme t) {
        return gradientRect(c, t.panelTop, t.panelBottom, 26f, t.knobs, 1f);
    }

    /** 搜尋／設定層的內層卡（比面板更淡）。 */
    public static Drawable innerCard(Context c, Theme t) {
        return gradientRect(c, 0x18FFFFFF, 0x0AFFFFFF, 22f, 0x00000000, 0f);
    }

    public static Drawable statCell(Context c, Theme t) {
        return roundRect(c, t.statBg, 16f, 0x00000000, 0f);
    }

    public static Drawable searchBox(Context c, Theme t) {
        return roundRect(c, 0x26FFFFFF, 18f, t.accent, 2f);
    }

    /** 底部多選浮島。 */
    public static Drawable floatBar(Context c, Theme t) {
        return gradientRect(c, 0xF51A1D24, 0xFA0C0E13, 26f, t.knobs, 1f);
    }

    private static Drawable twoState(Drawable normal, Drawable focused) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{android.R.attr.state_pressed}, focused);
        s.addState(new int[]{}, normal);
        return s;
    }
}