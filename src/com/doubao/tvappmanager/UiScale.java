package com.doubao.tvappmanager;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

/**
 * v7.2：依電視解像度自動調整介面密度。
 *
 * 問題：Android TV 的「邏輯寬度」不是固定的。同樣 1920×1080 的面板，
 * 有些電視回報 320dpi（＝960dp 寬），有些回報 240dpi（＝1280dp 寬），
 * 4K 電視甚至可能回報 1920dp 寬。同一份 dp 版面放到這些機器上，
 * 大小可以相差一倍以上——4K 電視上像螞蟻，某些盒子又大到按鈕被切掉。
 *
 * 做法：在 attachBaseContext 時，把「真實像素寬度 ÷ 目標邏輯寬度」算成新的 densityDpi，
 * 連 screenWidthDp / screenHeightDp 一起覆寫，讓介面永遠落在一個舒服的區間。
 * 這裡改的是 Resources 的密度，不是電視的輸出解像度——App 無權改系統顯示模式。
 */
public final class UiScale {

    /** 跟隨解像度自動（預設）。 */
    public static final int AUTO = 0;
    /** 介面偏小：邏輯寬度 1100dp。 */
    public static final int SMALL = 1;
    /** 標準：邏輯寬度 1000dp。 */
    public static final int NORMAL = 2;
    /** 介面偏大：邏輯寬度 940dp。 */
    public static final int LARGE = 3;
    /** 不調整，完全用電視回報的密度。 */
    public static final int OFF = 4;

    /** 版面最寬的固定元素是設定面板 900dp，所以邏輯寬度不能低於 940dp。 */
    static final int MIN_DP = 940;
    static final int MAX_DP = 1120;
    static final int AUTO_TARGET = 1000;

    private static final String PREFS = "appmgr";
    private static final String KEY = "ui_scale";

    private UiScale() { }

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

    public static int targetDp(int mode) {
        if (mode == SMALL) return 1100;
        if (mode == NORMAL) return AUTO_TARGET;
        if (mode == LARGE) return MIN_DP;
        return 0;
    }

    /**
     * 回傳 {寬px, 高px, 目前dpi}。用 Display.getRealMetrics 拿真實面板像素，
     * 拿不到就退回 Resources 的 metrics。
     */
    public static int[] real(Context c) {
        int[] out = new int[]{0, 0, 0};
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            Display d = wm == null ? null : wm.getDefaultDisplay();
            if (d != null) {
                DisplayMetrics m = new DisplayMetrics();
                if (Build.VERSION.SDK_INT >= 17) {
                    d.getRealMetrics(m);
                } else {
                    d.getMetrics(m);
                }
                out[0] = m.widthPixels;
                out[1] = m.heightPixels;
                out[2] = m.densityDpi;
            }
        } catch (Throwable t) {
            // 某些廠商精簡過的 TV 會拋例外，下面用 Resources 兜底
        }
        if (out[0] <= 0 || out[2] <= 0) {
            DisplayMetrics m = c.getResources().getDisplayMetrics();
            out[0] = m.widthPixels;
            out[1] = m.heightPixels;
            out[2] = m.densityDpi;
        }
        return out;
    }

    /** 不加任何覆寫時，這台電視的邏輯寬度（dp）。 */
    public static int rawWidthDp(Context c) {
        int[] r = real(c);
        if (r[0] <= 0 || r[2] <= 0) return 0;
        return Math.round(r[0] * 160f / r[2]);
    }

    /**
     * 依目前設定算出「實際生效」的邏輯寬度；AUTO 且已在舒服區間時等於原始值。
     * 設定頁顯示用。
     */
    public static int effectiveWidthDp(Context c) {
        int[] r = real(c);
        if (r[0] <= 0 || r[2] <= 0) return 0;
        int mode = index(c);
        if (mode == OFF) return rawWidthDp(c);
        int target = targetDp(mode);
        if (target == 0) {
            int raw = rawWidthDp(c);
            if (raw >= MIN_DP && raw <= MAX_DP) return raw;
            target = raw > MAX_DP ? AUTO_TARGET : MIN_DP;
        }
        int dpi = Math.round(r[0] * 160f / target);
        if (dpi < 120) dpi = 120;
        if (dpi > 640) dpi = 640;
        return Math.round(r[0] * 160f / dpi);
    }

    /**
     * 包一層「密度被改寫」的 Context。必須在 setContentView 之前呼叫，
     * 否則 inflate 出來的版面仍然用舊密度。
     */
    public static Context wrap(Context base) {
        try {
            int mode = index(base);
            if (mode == OFF) return base;

            int[] r = real(base);
            int pxW = r[0];
            int pxH = r[1];
            int dpi = r[2];
            if (pxW < 480 || dpi <= 0) return base;

            int raw = Math.round(pxW * 160f / dpi);
            int target = targetDp(mode);
            if (target == 0) {
                // AUTO：本來就在舒服區間就完全不插手，避免無謂的 1~2% 差異
                if (raw >= MIN_DP && raw <= MAX_DP) return base;
                target = raw > MAX_DP ? AUTO_TARGET : MIN_DP;
            }

            int ndpi = Math.round(pxW * 160f / target);
            if (ndpi < 120) ndpi = 120;
            if (ndpi > 640) ndpi = 640;
            if (ndpi == dpi) return base;

            Configuration cfg = new Configuration(base.getResources().getConfiguration());
            cfg.densityDpi = ndpi;
            // 這三個欄位系統不會幫我們重算，要自己按新密度填回去
            int wDp = Math.max(1, Math.round(pxW * 160f / ndpi));
            int hDp = Math.max(1, pxH > 0 ? Math.round(pxH * 160f / ndpi) : wDp * 9 / 16);
            cfg.screenWidthDp = wDp;
            cfg.screenHeightDp = hDp;
            cfg.smallestScreenWidthDp = Math.min(wDp, hDp);
            return base.createConfigurationContext(cfg);
        } catch (Throwable t) {
            return base;
        }
    }
}