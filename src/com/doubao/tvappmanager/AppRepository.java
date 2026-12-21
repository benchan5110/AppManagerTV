package com.doubao.tvappmanager;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.io.File;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 讀取已安裝應用、記錄最近使用、啟動/停止應用。
 *
 * v4 效能重點：舊版每個應用要 3 次 IPC（launchIntent、getPackageInfo、enabledSetting），
 * 100 個應用就是 300 次。現在固定 3 次：
 *   1) getInstalledPackages —— 一次拿到版本、安裝時間、split 清單；
 *   2) queryIntentActivities(LAUNCHER, MATCH_DISABLED_COMPONENTS)
 *   3) queryIntentActivities(LEANBACK_LAUNCHER, 同上)
 */
public class AppRepository {

    private static final String PREFS = "appmgr";
    private static final String KEY_RECENT = "recent";
    private static final int RECENT_MAX = 20;

    private final Context ctx;
    private final PackageManager pm;
    private final SharedPreferences prefs;

    public AppRepository(Context context) {
        this.ctx = context.getApplicationContext();
        this.pm = this.ctx.getPackageManager();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public PackageManager pm() {
        return pm;
    }

    public List<AppEntry> loadAll() {
        List<AppEntry> out = new ArrayList<AppEntry>();

        Map<String, PackageInfo> infos = new HashMap<String, PackageInfo>();
        try {
            List<PackageInfo> all = pm.getInstalledPackages(0);
            if (all != null) {
                for (int i = 0; i < all.size(); i++) {
                    PackageInfo pi = all.get(i);
                    if (pi != null && pi.applicationInfo != null) {
                        infos.put(pi.packageName, pi);
                    }
                }
            }
        } catch (Throwable t) {
            return out;
        }

        Set<String> merged = queryLaunchable();

        String self = ctx.getPackageName();
        for (Map.Entry<String, PackageInfo> en : infos.entrySet()) {
            PackageInfo pi = en.getValue();
            ApplicationInfo ai = pi.applicationInfo;
            if (self.equals(ai.packageName)) continue;
            if (!merged.contains(ai.packageName)) continue;

            CharSequence cs = null;
            try { cs = ai.loadLabel(pm); } catch (Throwable ignored) { }
            String label = (cs == null || cs.length() == 0) ? ai.packageName : cs.toString();

            long size = lengthOf(ai.sourceDir);
            if (ai.splitSourceDirs != null) {
                for (int i = 0; i < ai.splitSourceDirs.length; i++) {
                    size += lengthOf(ai.splitSourceDirs[i]);
                }
            }

            out.add(new AppEntry(ai, label, pi.versionName, pi.versionCode,
                    !ai.enabled, pi.firstInstallTime, size));
        }

        final Collator collator = Collator.getInstance(Locale.CHINA);
        Collections.sort(out, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return collator.compare(a.label, b.label);
            }
        });
        return out;
    }

    private long lengthOf(String path) {
        if (path == null) return 0L;
        try {
            File f = new File(path);
            return f.exists() ? f.length() : 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    /** 一次查詢拿到所有有 LAUNCHER 或 LEANBACK 入口的包名（含已停用的）。 */
    private Set<String> queryLaunchable() {
        Set<String> set = new HashSet<String>();
        // v6.2：舊版 API<24 傳 0，已停用的應用不會出現，「已停用」分類在 Android 5/6/7.0 永遠空白。
        // MATCH_DISABLED_COMPONENTS 的實際數值就是 0x220（GET_DISABLED_COMPONENTS | GET_DISABLED_UNTIL_USED），
        // 這兩個底層 flag 由 API 1／18 起就存在，所以直接寫數值在舊機一樣有效。
        int flags = 0x00000220;
        addFromIntent(set, new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER), flags);
        addFromIntent(set, new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), flags);
        return set;
    }

    private void addFromIntent(Set<String> set, Intent intent, int flags) {
        try {
            List<ResolveInfo> list = pm.queryIntentActivities(intent, flags);
            if (list == null) return;
            for (int i = 0; i < list.size(); i++) {
                ResolveInfo ri = list.get(i);
                if (ri != null && ri.activityInfo != null) {
                    set.add(ri.activityInfo.packageName);
                }
            }
        } catch (Throwable ignored) { }
    }

    public boolean isLaunchable(String pkg) {
        try {
            if (pm.getLaunchIntentForPackage(pkg) != null) return true;
        } catch (Throwable ignored) { }
        try {
            return pm.getLeanbackLaunchIntentForPackage(pkg) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean open(AppEntry e) {
        Intent i = null;
        try { i = pm.getLaunchIntentForPackage(e.pkg); } catch (Throwable ignored) { }
        if (i == null) {
            try { i = pm.getLeanbackLaunchIntentForPackage(e.pkg); } catch (Throwable ignored) { }
        }
        if (i == null) return false;
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            markRecent(e.pkg);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 強制停止（清掉背景行程）。需要 KILL_BACKGROUND_PROCESSES，屬普通權限。 */
    public boolean killBackground(String pkg) {
        try {
            Object am = ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            ((android.app.ActivityManager) am).killBackgroundProcesses(pkg);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public int cleanBackground(List<AppEntry> apps) {
        int n = 0;
        for (int i = 0; i < apps.size(); i++) {
            AppEntry e = apps.get(i);
            if (e.system) continue;
            if (killBackground(e.pkg)) n++;
        }
        return n;
    }

    /** 已申請的權限清單（含中文說明）。 */
    public List<String> permissionLines(String pkg) {
        List<String> out = new ArrayList<String>();
        try {
            PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS);
            String[] req = pi.requestedPermissions;
            if (req == null || req.length == 0) {
                out.add(ctx.getString(R.string.perm_none));
                return out;
            }
            for (int i = 0; i < req.length; i++) {
                String name = req[i];
                String label = null;
                try {
                    android.content.pm.PermissionInfo info = pm.getPermissionInfo(name, 0);
                    CharSequence cs = info.loadLabel(pm);
                    if (cs != null && cs.length() > 0) label = cs.toString();
                } catch (Throwable ignored) { }
                if (label == null || label.length() == 0) {
                    int dot = name.lastIndexOf('.');
                    label = dot >= 0 ? name.substring(dot + 1) : name;
                }
                out.add("· " + label + "\n   " + name);
            }
        } catch (Throwable t) {
            out.add(ctx.getString(R.string.perm_read_failed, t.getClass().getSimpleName()));
        }
        return out;
    }

    public List<String> recentList() {
        List<String> list = new ArrayList<String>();
        String raw = prefs.getString(KEY_RECENT, "");
        if (raw != null) {
            String[] parts = raw.split("\\|");
            for (int i = 0; i < parts.length; i++) {
                if (parts[i].length() > 0) list.add(parts[i]);
            }
        }
        return list;
    }

    public void markRecent(String pkg) {
        ArrayList<String> list = new ArrayList<String>();
        list.add(pkg);
        String raw = prefs.getString(KEY_RECENT, "");
        if (raw != null) {
            String[] parts = raw.split("\\|");
            for (int i = 0; i < parts.length && list.size() < RECENT_MAX; i++) {
                String p = parts[i];
                if (p.length() == 0 || p.equals(pkg) || list.contains(p)) continue;
                list.add(p);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append('|');
            sb.append(list.get(i));
        }
        prefs.edit().putString(KEY_RECENT, sb.toString()).apply();
    }
}