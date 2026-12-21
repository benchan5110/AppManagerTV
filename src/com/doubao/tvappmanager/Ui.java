package com.doubao.tvappmanager;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 尺寸、時間、字串的小工具。 */
public final class Ui {

    private Ui() { }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static String readableSize(long bytes) {
        if (bytes <= 0L) return "-";
        String[] units = {"B", "KB", "MB", "GB"};
        double v = bytes;
        int i = 0;
        while (v >= 1024d && i < units.length - 1) {
            v /= 1024d;
            i++;
        }
        if (v >= 100d || i == 0) return String.format(Locale.US, "%.0f %s", v, units[i]);
        return String.format(Locale.US, "%.1f %s", v, units[i]);
    }

    public static String date(long time) {
        if (time <= 0L) return "-";
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(time));
    }
}