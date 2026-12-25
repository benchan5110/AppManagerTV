package com.doubao.tvappmanager;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v9.0：桌面（Launcher）管理。
 *
 * <p>電視用戶最常問的「點解開機唔係我隻桌面」其實有兩件事：系統有冇預設桌面、
 * 有邊幾隻候選。這裡只做「查詢 + 引導」：列出所有宣告 CATEGORY_HOME 的桌面、
 * 標出目前預設、能開的就開，要改預設就交給系統自己的授權畫面
 * （API 29 起是 RoleManager 的 HOME 角色，更早是「主畫面」設定頁）。</p>
 *
 * <p><b>刻意不做</b>：不嘗試用 {@code addPreferredActivity} 靜默搶預設桌面 ——
 * 那需要 {@code SET_PREFERRED_APPLICATIONS}（系統簽名權限），普通 APK 拿不到，
 * 硬寫只會令 App 在部分 ROM 上被當成惡意行為。失敗就明說失敗，交給用戶自己在系統設定按。</p>
 */
public final class LauncherHub {

    public static final String ROLE_HOME = "android.app.role.HOME";

    public static final class Home {
        public String pkg = "";
        public String label = "";
        public Drawable icon;
        public boolean current;
        public String activity = "";
    }

    private LauncherHub() { }

    private static Intent homeIntent() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_HOME);
        return i;
    }

    /** 目前的預設桌面包名；未設定（會落到系統 Resolver）回空字串。 */
    public static String currentPkg(Context ctx) {
        try {
            ResolveInfo ri = ctx.getPackageManager()
                    .resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY);
            if (ri == null || ri.activityInfo == null) return "";
            String p = ri.activityInfo.packageName;
            return "android".equals(p) ? "" : p;
        } catch (Throwable t) {
            return "";
        }
    }

    /** 所有候選桌面（同一包名只留第一個）。 */
    public static List<Home> list(Context ctx) {
        List<Home> out = new ArrayList<Home>();
        PackageManager pm = ctx.getPackageManager();
        String cur = currentPkg(ctx);
        try {
            List<ResolveInfo> ris = pm.queryIntentActivities(homeIntent(), 0);
            Map<String, Home> seen = new LinkedHashMap<String, Home>();
            for (int i = 0; i < ris.size(); i++) {
                ResolveInfo ri = ris.get(i);
                if (ri == null || ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || seen.containsKey(pkg)) continue;
                Home h = new Home();
                h.pkg = pkg;
                h.activity = ri.activityInfo.name;
                try {
                    h.label = String.valueOf(ri.loadLabel(pm));
                } catch (Throwable t) {
                    h.label = pkg;
                }
                try {
                    h.icon = ri.loadIcon(pm);
                } catch (Throwable t) {
                    h.icon = null;
                }
                h.current = pkg.equals(cur);
                seen.put(pkg, h);
            }
            out.addAll(seen.values());
        } catch (Throwable ignored) { }
        return out;
    }

    /** 直接打開某個桌面（有些桌面被開啟後會問「設為預設」）。 */
    public static Intent openIntent(Context ctx, String pkg) {
        try {
            Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                return i;
            }
            Intent cat = new Intent(Intent.ACTION_MAIN);
            cat.addCategory(Intent.CATEGORY_HOME);
            cat.setPackage(pkg);
            cat.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return cat;
        } catch (Throwable t) {
            return null;
        }
    }

    /** API 29+：HOME 角色的授權畫面（系統彈窗，用戶自己按「一律使用」）。 */
    public static Intent roleIntent(Context ctx) {
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            Object rm = ctx.getSystemService("role");
            if (rm == null) return null;
            Class<?> c = Class.forName("android.app.role.RoleManager");
            Object avail = c.getMethod("isRoleAvailable", String.class).invoke(rm, ROLE_HOME);
            if (!Boolean.TRUE.equals(avail)) return null;
            Object i = c.getMethod("createRequestRoleIntent", String.class).invoke(rm, ROLE_HOME);
            return i instanceof Intent ? (Intent) i : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 系統「主畫面」設定頁。不同 ROM 叫法不同，逐個試，全部試不到就回
     * 應用程式設定（至少讓用戶自己找）。
     */
    public static Intent settingsIntent(Context ctx) {
        String[] acts = new String[]{
                "android.settings.HOME_SETTINGS",
                Settings.ACTION_HOME_SETTINGS,
                "android.settings.MANAGE_DEFAULT_APPS_SETTINGS",
                Settings.ACTION_SETTINGS
        };
        for (int i = 0; i < acts.length; i++) {
            try {
                Intent it = new Intent(acts[i]);
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (ctx.getPackageManager().resolveActivity(it, 0) != null) return it;
            } catch (Throwable ignored) { }
        }
        return null;
    }

    /** 清掉目前的預設桌面設定（之後按 HOME 會再問一次）。 */
    public static boolean clearDefault(Context ctx, String pkg) {
        if (pkg == null || pkg.length() == 0) return false;
        try {
            ctx.getPackageManager().clearPackagePreferredActivities(pkg);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
