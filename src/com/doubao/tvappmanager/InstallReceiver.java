package com.doubao.tvappmanager;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

import java.io.File;

/**
 * v7.1：PackageInstaller session 的結果回報。
 *
 * 舊版用 ACTION_VIEW 交系統安裝器，成敗完全看不到：安裝器只在自己畫面彈一句
 * 「There was a problem parsing the package.」就結束，我們連錯誤碼都拿不到。
 * 改用 session 之後，系統會把 STATUS_* 與 STATUS_MESSAGE 經這個廣播交回來，
 * 我們終於可以講清楚是「簽名衝突」、「空間不足」還是「檔案壞了」。
 */
public class InstallReceiver extends BroadcastReceiver {

    public static final String ACTION = "com.doubao.tvappmanager.INSTALL_RESULT";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        InstallLog.add(ctx, "result", "STATUS=" + status + (msg == null ? "" : (" · " + msg)));

        // v9.9.14：第三方 session 唔會直接裝，系統會回「等你確認」並附一條 Intent，
        // 要我們自己起確認頁 —— 唔處理就會靜靜卡住，用戶只見到「冇反應」。
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent go = (Intent) intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (go != null) {
                go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    ctx.startActivity(go);
                    InstallLog.add(ctx, "result", "已起系統安裝確認頁");
                } catch (Throwable t) {
                    InstallLog.add(ctx, "result", "起確認頁失敗：" + t.getClass().getSimpleName());
                }
            }
            return;
        }

        if (status == PackageInstaller.STATUS_SUCCESS) {
            // 更新自己時進程通常已被取代，這個 toast 多數看不到；舊機/自裝其他包時才有用
            toast(ctx, ctx.getString(R.string.upd_install_ok));
            try {
                File f = new File(ctx.getFilesDir(), Updater.TARGET);
                if (f.exists()) f.delete();
                File part = new File(f.getAbsolutePath() + ".part");
                if (part.exists()) part.delete();
            } catch (Throwable ignored) { }
            // v9.9.17：推送／選檔裝完，源檔即刻清走（session 已經自己抄一份，唔再需要留底）
            try {
                android.content.SharedPreferences sp =
                        ctx.getSharedPreferences("appmgr", Context.MODE_PRIVATE);
                String path = sp.getString("last_apk_path", null);
                if (path != null && path.length() > 0) {
                    File src = new File(path);
                    if (src.exists() && src.isFile()) {
                        long len = src.length();
                        if (src.delete()) {
                            InstallLog.add(ctx, "cleanup", "裝完清走源檔：" + src.getName()
                                    + " · " + len + " B");
                        }
                    }
                    sp.edit().remove("last_apk_path").apply();
                }
            } catch (Throwable ignored) { }
            return;
        }

        int res;
        switch (status) {
            case PackageInstaller.STATUS_FAILURE_ABORTED:   res = R.string.upd_fail_aborted; break;
            case PackageInstaller.STATUS_FAILURE_BLOCKED:   res = R.string.upd_fail_blocked; break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:  res = R.string.upd_fail_conflict; break;
            case PackageInstaller.STATUS_FAILURE_INVALID:   res = R.string.upd_fail_invalid; break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:   res = R.string.upd_fail_storage; break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE: res = R.string.upd_fail_incompatible; break;
            default: res = R.string.upd_fail_generic; break;
        }
        String text = ctx.getString(res);
        if (msg != null && msg.length() > 0) {
            text = text + "\n" + msg;
        }

        // v9.5：session 通道被系統否決時，自動改用系統安裝器再試一次（只試一次），
        // 兩條通道互相補位；唔使再由用戶決定走邊條。
        if (retryThroughInstaller(ctx, status)) {
            toast(ctx, text + "\n→ 改用系統安裝器再試一次");
            return;
        }
        toast(ctx, text);
    }

    /** 回傳 true 代表已經改交系統安裝器重試。 */
    private static boolean retryThroughInstaller(Context ctx, int status) {
        // 被攔（BLOCKED）或本來就係用戶自己取消（ABORTED）就唔重試，重試都係同一結果
        if (status == PackageInstaller.STATUS_FAILURE_BLOCKED
                || status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            return false;
        }
        try {
            android.content.SharedPreferences sp =
                    ctx.getSharedPreferences("appmgr", Context.MODE_PRIVATE);
            if (sp.getBoolean("fallback_tried", false)) return false;
            String u = sp.getString("fallback_uri", null);
            if (u == null || u.length() == 0) return false;
            sp.edit().putBoolean("fallback_tried", true).apply();
            InstallLog.add(ctx, "retry", "session 回 " + status + "，改交系統安裝器：" + u);
            // v9.7：統一走 SafeInstall（帶 ClipData，ACTION_VIEW → ACTION_INSTALL_PACKAGE）
            return SafeInstall.launchInstaller(ctx, android.net.Uri.parse(u));
        } catch (Throwable t) {
            InstallLog.add(ctx, "retry", "重試失敗：" + t.getClass().getSimpleName());
            return false;
        }
    }

    private static void toast(Context ctx, String s) {
        try {
            Toast.makeText(ctx.getApplicationContext(), s, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) { }
    }
}