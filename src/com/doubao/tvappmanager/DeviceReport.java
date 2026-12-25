package com.doubao.tvappmanager;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * v9.0：設備診斷報告。
 *
 * <p>電視出問題時最難的是「講清楚你部機係乜」。這份純文字報告把解像度、dpi、
 * 實際套用的介面縮放、儲存、記憶體、預設桌面、本 App 狀態一次列清，
 * 可以即場睇，也可以一鍵匯出到 {@code Downloads/AppManagerTV/} 再傳給人。</p>
 */
public final class DeviceReport {

    private DeviceReport() { }

    public static String build(Context ctx, String version, int versionCode,
                               int total, int third, int system, int disabled,
                               boolean safeUpdate, long updCache,
                               boolean allFiles, boolean pushRunning, int pushPort) {
        StringBuilder b = new StringBuilder();
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        b.append("應用管家 TV · 設備診斷報告\n");
        b.append("時間：").append(f.format(new Date())).append('\n');
        b.append("App：").append(version).append("（versionCode ").append(versionCode)
                .append("）· ").append(ctx.getPackageName()).append('\n');
        b.append('\n');

        b.append("[機型]\n");
        b.append("品牌：").append(safe(Build.MANUFACTURER)).append('\n');
        b.append("型號：").append(safe(Build.MODEL)).append('\n');
        b.append("裝置：").append(safe(Build.DEVICE)).append(" / ").append(safe(Build.PRODUCT)).append('\n');
        b.append("Android：").append(safe(Build.VERSION.RELEASE)).append("（SDK ")
                .append(Build.VERSION.SDK_INT).append("）\n");
        String[] abis = Build.SUPPORTED_ABIS;
        b.append("ABI：");
        if (abis != null) {
            for (int i = 0; i < abis.length; i++) {
                if (i > 0) b.append(", ");
                b.append(abis[i]);
            }
        } else {
            b.append(safe(Build.CPU_ABI));
        }
        b.append('\n');

        b.append("\n[顯示]\n");
        try {
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            Display d = wm == null ? null : wm.getDefaultDisplay();
            DisplayMetrics m = new DisplayMetrics();
            if (d != null) {
                d.getRealMetrics(m);
            } else {
                m = ctx.getResources().getDisplayMetrics();
            }
            b.append("實際解像度：").append(m.widthPixels).append("×").append(m.heightPixels)
                    .append(" px\n");
            b.append("螢幕密度：").append(m.densityDpi).append(" dpi（").append(m.density)
                    .append("x）\n");
        } catch (Throwable t) {
            b.append("實際解像度：讀取失敗\n");
        }
        try {
            DisplayMetrics cur = ctx.getResources().getDisplayMetrics();
            b.append("介面目前用：").append(cur.widthPixels).append("×").append(cur.heightPixels)
                    .append(" dp 基準 · ").append(cur.densityDpi).append(" dpi\n");
            b.append("介面縮放模式：").append(UiScale.index(ctx)).append('\n');
        } catch (Throwable ignored) { }

        b.append("\n[儲存]\n");
        try {
            StatFs st = new StatFs(Environment.getDataDirectory().getPath());
            long totalB = st.getTotalBytes();
            long freeB = st.getAvailableBytes();
            b.append("內部儲存：已用 ").append(Ui.readableSize(Math.max(0, totalB - freeB)))
                    .append(" / ").append(Ui.readableSize(totalB))
                    .append("（剩 ").append(Ui.readableSize(freeB)).append("）\n");
        } catch (Throwable t) {
            b.append("內部儲存：讀取失敗\n");
        }
        b.append("更新暫存：").append(Ui.readableSize(updCache)).append('\n');

        b.append("\n[記憶體]\n");
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            b.append("總量：").append(Ui.readableSize(mi.totalMem))
                    .append(" · 可用：").append(Ui.readableSize(mi.availMem))
                    .append(mi.lowMemory ? " · 系統表示記憶體緊張" : "").append('\n');
        } catch (Throwable t) {
            b.append("讀取失敗\n");
        }

        b.append("\n[桌面]\n");
        String cur = LauncherHub.currentPkg(ctx);
        List<LauncherHub.Home> homes = LauncherHub.list(ctx);
        String curLabel = "";
        for (int i = 0; i < homes.size(); i++) {
            if (homes.get(i).pkg.equals(cur)) curLabel = homes.get(i).label;
        }
        b.append("預設：").append(cur.length() == 0 ? "未設定（每次按 HOME 由系統問）"
                : curLabel + "（" + cur + "）").append('\n');
        b.append("候選：").append(homes.size()).append(" 個");
        for (int i = 0; i < homes.size(); i++) {
            b.append('\n').append("  - ").append(homes.get(i).label)
                    .append("（").append(homes.get(i).pkg).append("）")
                    .append(homes.get(i).current ? "  ← 目前" : "");
        }
        b.append('\n');

        b.append("\n[應用]\n");
        b.append("共 ").append(total).append(" 個（第三方 ").append(third)
                .append(" · 系統 ").append(system).append("）· 已停用 ").append(disabled).append('\n');

        b.append("\n[本 App 狀態]\n");
        b.append("安全更新：").append(safeUpdate ? "開" : "關").append('\n');
        b.append("所有檔案存取：").append(allFiles ? "已授權" : "未授權").append('\n');
        b.append("推送中心：").append(pushRunning ? "運行中（端口 " + pushPort + "）" : "未運行")
                .append('\n');
        return b.toString();
    }

    private static String safe(String s) {
        return s == null || s.length() == 0 ? "?" : s;
    }

    public static String fileName() {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US);
        return "tv_report_" + f.format(new Date()) + ".txt";
    }
}
