package com.doubao.tvappmanager;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;

/**
 * 用代碼生形狀，換主題即時生效（XML 資源做不到）。
 *
 * v9.9 統一了「圓角階梯」：卡 22dp、膠囊 14dp、按鈕 14dp、面板 24dp、小格 12dp。
 * 舊版每個畫面各自寫 14 / 16 / 18 / 20 / 26，視覺上湊不出一個系統，這次一次收乾淨。
 * v9.9.30：膠囊／按鈕原本用 22～30dp，高度不夠就被夾成「正橢圓」，整塊看起來太圓太腫；
 * 現在收到 14dp（接近方圓的圓角矩形），只保留卡片與面板的大圓角層級。
 */
public final class Shapes {

    private Shapes() { }

    private static int tint(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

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

    /** 縱向漸層（卡片用，比 TL_BR 更像玻璃）。 */
    private static GradientDrawable vertical(Context c, int top, int bottom, float radiusDp,
                                             int strokeColor, float strokeDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, bottom});
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(Ui.dp(c, radiusDp));
        if (strokeDp > 0f) d.setStroke(Math.max(1, Ui.dp(c, strokeDp)), strokeColor);
        return d;
    }

    /** 背景：底色漸層 + 兩團極光 + 底部暗角（見 Backdrop）。 */
    public static Drawable screenBg(Context c, Theme t) {
        return new Backdrop(t.bgTop, t.bgMid, t.bgBottom, t.glow);
    }

    /** 卡片四態：聚焦+已選 > 已選 > 聚焦 > 常態。 */
    public static Drawable cardSelector4(Context c, Theme t) {
        float r = 22f;
        GradientDrawable normal = vertical(c, t.cardTop, t.cardBottom, r, t.cardBorder, 1f);
        GradientDrawable focused = vertical(c, tint(t.accent, 0x24), tint(t.accent, 0x08),
                r, t.accent, 1.5f);
        GradientDrawable selected = vertical(c, tint(t.accent, 0x30), tint(t.accent, 0x14),
                r, t.accent, 1.5f);
        GradientDrawable both = vertical(c, t.accent, tint(t.accent, 0xCC), r, t.accent, 1.5f);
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
     * GridView 內部會自己對 children 呼叫 setSelected，勾選態用 state_selected 會被清掉，
     * 所以照舊由程式直接換 drawable。
     */
    public static Drawable cardState(Context c, Theme t, boolean selected) {
        float r = 22f;
        if (selected) {
            GradientDrawable on = vertical(c, tint(t.accent, 0x30), tint(t.accent, 0x14),
                    r, t.accent, 1.5f);
            GradientDrawable onFocused = vertical(c, tint(t.accent, 0x46), tint(t.accent, 0x1E),
                    r, t.accent, 2f);
            return twoState(on, onFocused);
        }
        GradientDrawable normal = vertical(c, t.cardTop, t.cardBottom, r, t.cardBorder, 1f);
        GradientDrawable focused = vertical(c, tint(t.accent, 0x26), tint(t.accent, 0x0A),
                r, t.accent, 1.5f);
        return twoState(normal, focused);
    }

    /** 分類 tab（膠囊）：常態無底，聚焦淡霧 + accent 邊。 */
    public static Drawable tabSelector(Context c, Theme t) {
        return twoState(
                roundRect(c, 0x00000000, 14f, 0x14FFFFFF, 1f),
                roundRect(c, tint(t.accent, 0x1F), 14f, t.accent, 1.5f));
    }

    public static Drawable tabSelected(Context c, Theme t) {
        return roundRect(c, tint(t.accent, 0x26), 14f, tint(t.accent, 0x8C), 1.5f);
    }

    public static Drawable chipSelector(Context c, Theme t) {
        return twoState(
                roundRect(c, 0x14FFFFFF, 12f, 0x00000000, 0f),
                roundRect(c, tint(t.accent, 0x26), 12f, t.accent, 1.5f));
    }

    public static Drawable chipSelected(Context c, Theme t) {
        return roundRect(c, tint(t.accent, 0x28), 12f, tint(t.accent, 0x80), 1.5f);
    }

    /** 一般按鈕：常態玻璃膠囊，聚焦整塊填強調色（文字轉深色）。 */
    public static Drawable buttonSelector(Context c, Theme t) {
        return twoState(
                vertical(c, 0x1FFFFFFF, 0x0FFFFFFF, 14f, 0x1FFFFFFF, 1f),
                roundRect(c, t.accent, 14f, 0x00000000, 0f));
    }

    public static Drawable dangerButtonSelector(Context c, Theme t) {
        int soft = tint(t.dangerTint, 0x22);
        return twoState(
                vertical(c, soft, tint(t.dangerTint, 0x10), 14f, tint(t.dangerTint, 0x66), 1f),
                roundRect(c, t.dangerTint, 14f, 0x00000000, 0f));
    }

    public static Drawable panelBg(Context c, Theme t) {
        return vertical(c, t.panelTop, t.panelBottom, 24f, t.knobs, 1f);
    }

    /** 搜尋／設定層的內層卡（比面板更淡）。 */
    public static Drawable innerCard(Context c, Theme t) {
        return vertical(c, 0x1AFFFFFF, 0x08FFFFFF, 18f, 0x0FFFFFFF, 1f);
    }

    public static Drawable statCell(Context c, Theme t) {
        return vertical(c, 0x1AFFFFFF, 0x0CFFFFFF, 14f, 0x0FFFFFFF, 1f);
    }

    public static Drawable searchBox(Context c, Theme t) {
        return vertical(c, 0x26FFFFFF, 0x14FFFFFF, 14f, tint(t.accent, 0xB3), 1.5f);
    }

    /** 底部多選浮島。 */
    public static Drawable floatBar(Context c, Theme t) {
        return vertical(c, 0xF51E2229, 0xFB0B0D12, 20f, t.knobs, 1f);
    }

    /** 左上角品牌標記的底：圓角方塊 + 強調色薄霧 + 一圈細邊。 */
    public static Drawable logoChip(Context c, Theme t) {
        return vertical(c, tint(t.accent, 0x38), tint(t.accent, 0x10), 14f, tint(t.accent, 0x66), 1f);
    }

    /** 標題列底下的極細分隔線（中間亮、兩端淡出）。 */
    public static Drawable hairline(Context c, Theme t) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00FFFFFF, tint(t.accent, 0x52), 0x00FFFFFF});
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(Ui.dp(c, 1f));
        return d;
    }

    private static Drawable twoState(Drawable normal, Drawable focused) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{android.R.attr.state_pressed}, focused);
        s.addState(new int[]{}, normal);
        return s;
    }
}
