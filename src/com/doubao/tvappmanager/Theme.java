package com.doubao.tvappmanager;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 執行期主題（不再依賴 @color 資源，所以可以直接換色不用重裝）。
 *
 * v9.9 重新配過色：由「深灰 + 單色描邊」改成「近黑藍底 + 極光色光暈 + 玻璃卡」，
 * 四套主題只換強調色與底色，卡片的玻璃層與文字色共用同一套階梯，避免舊版那種
 * 四套色但每套都要個別微調的死結。
 */
public final class Theme {

    private static final String PREFS = "appmgr";
    private static final String KEY_THEME = "theme_index";

    public static final String[] NAMES = {"極光青", "霓虹紫", "冰川藍", "日落橙"};

    public final String name;

    /** 強調色（focus 邊、選中填色、強調文字）。 */
    public final int accent;
    /** 填在強調色上面的文字色（必須深色，否則對比不足）。 */
    public final int onAccent;

    // 背景三層：上、中、下；glow 是打在右上角的極光光暈。
    public final int bgTop;
    public final int bgMid;
    public final int bgBottom;
    public final int glow;

    // 玻璃卡：常態用兩段半透白做縱向漸層，聚焦時換成強調色薄霧。
    public final int cardTop;
    public final int cardBottom;
    public final int cardBorder;
    public final int cardBorderFocused;

    // 舊欄位（其他畫面仍在用，保留語意不變）
    public final int cardBg;
    public final int cardBgFocused;

    public final int panelTop;
    public final int panelBottom;
    public final int textPrimary;
    public final int textSecondary;
    public final int textDim;
    public final int knobs;
    public final int dangerTint;
    public final int statBg;
    public final int divider;
    public final int hairline;

    private Theme(String name, int accent, int glow, int bgTop, int bgMid, int bgBottom) {
        this.name = name;
        this.accent = accent;
        this.onAccent = 0xFF0A0C10;
        this.glow = glow;
        this.bgTop = bgTop;
        this.bgMid = bgMid;
        this.bgBottom = bgBottom;

        this.cardTop = 0x1FFFFFFF;
        this.cardBottom = 0x0AFFFFFF;
        this.cardBorder = 0x1FFFFFFF;
        this.cardBorderFocused = accent;

        this.cardBg = 0x1AFFFFFF;
        this.cardBgFocused = tint(accent, 0x2E);

        this.panelTop = 0xF720242B;
        this.panelBottom = 0xFB0B0D12;
        this.textPrimary = 0xFFF5F7FB;
        this.textSecondary = 0xFFADB6C6;
        this.textDim = 0xFF6E7889;
        this.knobs = tint(accent, 0x59);
        this.dangerTint = 0xFFFF8B72;
        this.statBg = 0x12FFFFFF;
        this.divider = 0x14FFFFFF;
        this.hairline = tint(accent, 0x66);
    }

    private static int tint(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static final Theme[] ALL = {
            new Theme(NAMES[0], 0xFF5BE3C2, 0x2E5BE3C2, 0xFF0C1319, 0xFF080D12, 0xFF04060A),
            new Theme(NAMES[1], 0xFFA98BFF, 0x2EA98BFF, 0xFF100D1A, 0xFF0A0812, 0xFF05040A),
            new Theme(NAMES[2], 0xFF74B9FF, 0x2E74B9FF, 0xFF0A1219, 0xFF070D13, 0xFF04070A),
            new Theme(NAMES[3], 0xFFFF9E64, 0x2EFF9E64, 0xFF170F0B, 0xFF100A08, 0xFF070505)
    };

    public static int count() {
        return ALL.length;
    }

    public static Theme byIndex(int i) {
        if (i < 0 || i >= ALL.length) i = 0;
        return ALL[i];
    }

    public static int loadIndex(Context c) {
        return prefs(c).getInt(KEY_THEME, 0);
    }

    public static void saveIndex(Context c, int i) {
        prefs(c).edit().putInt(KEY_THEME, i).apply();
    }

    public static Theme load(Context c) {
        return byIndex(loadIndex(c));
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
