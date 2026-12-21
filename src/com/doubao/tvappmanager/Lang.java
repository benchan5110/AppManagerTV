package com.doubao.tvappmanager;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import java.util.Locale;

/**
 * v7.0：介面語言覆寫。
 *
 * 預設「跟隨系統」——電視是中文就中文，是英文就英文。
 * 但如果電視系統語言不是你想要的那一種，可以在設定頁強制指定繁體中文或 English。
 *
 * 做法是包一層 Configuration 的 Context（API 17 起可用），
 * Application 與 Activity 都在 attachBaseContext 包一次，
 * 所以連 getApplicationContext().getString() 拿到的也是同一語言。
 */
public final class Lang {

    public static final int AUTO = 0;
    public static final int ZH = 1;
    public static final int EN = 2;

    private static final String PREFS = "appmgr";
    private static final String KEY = "lang_mode";

    private Lang() { }

    public static int index(Context c) {
        try {
            return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, AUTO);
        } catch (Throwable t) {
            return AUTO;
        }
    }

    public static void save(Context c, int mode) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY, mode).apply();
    }

    /** 只換語言，其他（字體縮放、深色模式…）保持系統原樣。 */
    public static Context wrap(Context base) {
        int mode = index(base);
        if (mode == AUTO) return base;
        try {
            Locale loc = mode == EN ? Locale.US : Locale.TRADITIONAL_CHINESE;
            Configuration cfg = new Configuration(base.getResources().getConfiguration());
            cfg.setLocale(loc);
            cfg.setLayoutDirection(loc);
            return base.createConfigurationContext(cfg);
        } catch (Throwable t) {
            return base;
        }
    }
}