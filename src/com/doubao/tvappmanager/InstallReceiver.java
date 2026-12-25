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

        if (status == PackageInstaller.STATUS_SUCCESS) {
            // 更新自己時進程通常已被取代，這個 toast 多數看不到；舊機/自裝其他包時才有用
            toast(ctx, ctx.getString(R.string.upd_install_ok));
            try {
                File f = new File(ctx.getFilesDir(), Updater.TARGET);
                if (f.exists()) f.delete();
                File part = new File(f.getAbsolutePath() + ".part");
                if (part.exists()) part.delete();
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
        toast(ctx, text);
    }

    private static void toast(Context ctx, String s) {
        try {
            Toast.makeText(ctx.getApplicationContext(), s, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) { }
    }
}