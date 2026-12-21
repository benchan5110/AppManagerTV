package com.doubao.tvappmanager;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 執行期主題（不再依賴 @color 資源，所以可以直接換色不用重裝）。
 * 目前四套：琥珀金 / 冰川藍 / 紫羅蘭 / 薄荷綠。
 */
public final class Theme {

    private static final String PREFS = "appmgr";
    private static final String KEY_THEME = "theme_index";

    public static final String[] NAMES = {"琥珀金", "冰川藍", "紫羅蘭", "薄荷綠"};

    public final String name;
    public final int accent;
    public final int cardBg;
    public final int cardBorder;
    public final int cardBgFocused;
    public final int panelTop;
    public final int panelBottom;
    public final int textPrimary;
    public final int textSecondary;
    public final int textDim;
    public final int bgTop;
    public final int bgBottom;
    public final int knobs;          // 進度條／細線等裝飾色
    public final int dangerTint;
    public final int statBg;         // 詳情頁小卡底色
    public final int divider;

    private Theme(String name, int accent, int bgTop, int bgBottom) {
        this.name = name;
        this.accent = accent;
        this.cardBg = 0x16FFFFFF;
        this.cardBorder = 0x26FFFFFF;
        this.cardBgFocused = (accent & 0x00FFFFFF) | 0x33000000;
        this.panelTop = 0xF4202329;
        this.panelBottom = 0xF80C0E12;
        this.textPrimary = 0xFFF4F6FA;
        this.textSecondary = 0xFFA9B1BF;
        this.textDim = 0xFF6D7683;
        this.bgTop = bgTop;
        this.bgBottom = bgBottom;
        this.knobs = (accent & 0x00FFFFFF) | 0x66000000;
        this.dangerTint = 0xFFFF8A74;
        this.statBg = 0x12FFFFFF;
        this.divider = 0x1AFFFFFF;
    }

    private static final Theme[] ALL = {
            new Theme(NAMES[0], 0xFFFFC46B, 0xFF171A20, 0xFF07080B),
            new Theme(NAMES[1], 0xFF7FC7FF, 0xFF131A24, 0xFF06090E),
            new Theme(NAMES[2], 0xFFC9A8FF, 0xFF191524, 0xFF08060E),
            new Theme(NAMES[3], 0xFF7FE3BE, 0xFF111E1B, 0xFF060B0A)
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