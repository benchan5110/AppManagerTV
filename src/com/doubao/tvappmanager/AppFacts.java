package com.doubao.tvappmanager;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.security.MessageDigest;
import java.util.Locale;

/**
 * v8.0：把「這支 App 到底乜嚟」一次問清楚。
 *
 * 詳情頁原本只有版本／大小／安裝日期／類型四格，遇到「為什麼它裝唔到」「邊個裝佢返嚟」
 * 「簽名同唔同」這些問題就完全幫不上。這裡集中所有 PackageManager 查得到的事實，
 * 做成一段可捲動的文字，全部 try/catch 包住 —— 任何一項查不到只顯示「-」，不會拋出去。
 */
public final class AppFacts {

    private AppFacts() { }

    public static String build(Context ctx, AppEntry e) {
        StringBuilder sb = new StringBuilder();
        PackageManager pm = ctx.getPackageManager();

        // 安裝來源
        String installer = "-";
        try {
            installer = pm.getInstallerPackageName(e.pkg);
            if (installer == null || installer.length() == 0) {
                installer = ctx.getString(R.string.fact_side_loaded);
            } else {
                String name = installer;
                try {
                    name = pm.getApplicationLabel(pm.getApplicationInfo(installer, 0)).toString();
                } catch (Throwable ignored) { }
                installer = name + "\n" + installer;
            }
        } catch (Throwable ignored) { }
        add(sb, ctx.getString(R.string.fact_installer), installer);

        // SDK
        int target = -1;
        int minSdk = -1;
        try {
            target = e.info.targetSdkVersion;
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                minSdk = e.info.minSdkVersion;
            }
        } catch (Throwable ignored) { }
        add(sb, ctx.getString(R.string.fact_sdk),
                (minSdk > 0 ? "minSdk " + minSdk + " · " : "") + "targetSdk " + target
                        + " · " + ctx.getString(R.string.fact_device_api,
                        android.os.Build.VERSION.SDK_INT));

        PackageInfo pi = null;
        try {
            pi = pm.getPackageInfo(e.pkg, PackageManager.GET_SIGNATURES);
        } catch (Throwable ignored) { }

        // 首次安裝 / 最後更新（與 AppEntry.installTime 不同：那是 sourceDir 的檔案時間）
        String first = "-";
        String last = "-";
        if (pi != null) {
            if (android.os.Build.VERSION.SDK_INT >= 9) {
                first = Ui.date(pi.firstInstallTime);
                last = Ui.date(pi.lastUpdateTime);
            }
        }
        add(sb, ctx.getString(R.string.fact_first_install), first);
        add(sb, ctx.getString(R.string.fact_last_update), last);

        // 簽名指紋（前 24 位，足夠人眼比對）
        add(sb, ctx.getString(R.string.fact_signature), shortSha(pi));

        // UID / 資料目錄 / ABI
        add(sb, ctx.getString(R.string.fact_uid), String.valueOf(e.info.uid));
        String dir = e.info.dataDir == null ? "-" : e.info.dataDir;
        add(sb, ctx.getString(R.string.fact_data_dir), dir);
        add(sb, ctx.getString(R.string.fact_abi), joinAbis(e));

        // 旗標
        StringBuilder flags = new StringBuilder();
        if ((e.info.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
            flags.append(ctx.getString(R.string.type_system));
        } else {
            flags.append(ctx.getString(R.string.type_user));
        }
        if ((e.info.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            flags.append(" · debug");
        }
        if ((e.info.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) {
            flags.append(" · system+update");
        }
        if ((e.info.flags & ApplicationInfo.FLAG_EXTERNAL_STORAGE) != 0) {
            flags.append(" · external");
        }
        if (e.disabled) flags.append(" · ").append(ctx.getString(R.string.state_off));
        add(sb, ctx.getString(R.string.fact_flags), flags.toString());

        return sb.toString();
    }

    private static void add(StringBuilder sb, String key, String value) {
        if (value == null) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("── ").append(key).append(" ──");
            return;
        }
        if (sb.length() > 0) sb.append('\n');
        sb.append(key).append("：").append(value);
    }

    private static String shortSha(PackageInfo pi) {
        if (pi == null || pi.signatures == null || pi.signatures.length == 0) return "-";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(pi.signatures[0].toByteArray());
            byte[] d = md.digest();
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < d.length && i < 12; i++) {
                b.append(String.format(Locale.US, "%02x", d[i]));
            }
            return b.append("…").toString().toUpperCase(Locale.US);
        } catch (Throwable t) {
            return "-";
        }
    }

    private static String joinAbis(AppEntry e) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                String[] abis = android.os.Build.SUPPORTED_ABIS;
                if (abis != null && abis.length > 0) {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < abis.length && i < 4; i++) {
                        if (i > 0) b.append(", ");
                        b.append(abis[i]);
                    }
                    return b.toString();
                }
            }
            return e.info.nativeLibraryDir == null ? "-" : e.info.nativeLibraryDir;
        } catch (Throwable t) {
            return "-";
        }
    }
}