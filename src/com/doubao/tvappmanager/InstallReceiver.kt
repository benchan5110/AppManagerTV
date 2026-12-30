package com.doubao.tvappmanager

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.widget.Toast
import java.io.File

/**
 * v7.1：PackageInstaller session 的結果回報。
 *
 * 舊版用 ACTION_VIEW 交系統安裝器，成敗完全看不到：安裝器只在自己畫面顯示一句
 * 「There was a problem parsing the package.」就結束，我們連錯誤碼都拿不到。
 * 改用 session 之後，系統會把 STATUS_* 與 STATUS_MESSAGE 經這個廣播交回來，
 * 我們終於可以講清楚是「簽名衝突」、「空間不足」還是「檔案壞了」。
 *
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
class InstallReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent?) {
        if (intent == null) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        InstallLog.add(ctx, "result", "STATUS=" + status + (if (msg == null) "" else " · $msg"))

        // v9.9.14：第三方 session 不會直接裝，系統會回「等你確認」並附一條 Intent，
        // 要我們自己起確認頁 —— 不處理就會靜靜卡住，用戶只見到「沒有反應」。
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val go = intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
            if (go != null) {
                go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    ctx.startActivity(go)
                    InstallLog.add(ctx, "result", "已起系統安裝確認頁")
                } catch (t: Throwable) {
                    InstallLog.add(ctx, "result", "起確認頁失敗：" + t.javaClass.simpleName)
                }
            }
            return
        }

        if (status == PackageInstaller.STATUS_SUCCESS) {
            // 更新自己時進程通常已被取代，這個 toast 多數看不到；舊機/自裝其他包時才有用
            toast(ctx, ctx.getString(R.string.upd_install_ok))
            try {
                val f = File(ctx.filesDir, Updater.TARGET)
                if (f.exists()) f.delete()
                val part = File(f.absolutePath + ".part")
                if (part.exists()) part.delete()
            } catch (ignored: Throwable) { }
            // v9.9.17：推送／選檔安裝完成後，源檔即刻清除（session 已經自己抄一份，不再需要留底）
            try {
                val sp = ctx.getSharedPreferences("appmgr", Context.MODE_PRIVATE)
                val path = sp.getString("last_apk_path", null)
                if (path != null && path.isNotEmpty()) {
                    val src = File(path)
                    if (src.exists() && src.isFile) {
                        val len = src.length()
                        if (src.delete()) {
                            InstallLog.add(ctx, "cleanup", "安裝完成後清除來源檔案：" + src.name + " · " + len + " B")
                        }
                    }
                    sp.edit().remove("last_apk_path").apply()
                }
            } catch (ignored: Throwable) { }
            return
        }

        val res: Int = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> R.string.upd_fail_aborted
            PackageInstaller.STATUS_FAILURE_BLOCKED -> R.string.upd_fail_blocked
            PackageInstaller.STATUS_FAILURE_CONFLICT -> R.string.upd_fail_conflict
            PackageInstaller.STATUS_FAILURE_INVALID -> R.string.upd_fail_invalid
            PackageInstaller.STATUS_FAILURE_STORAGE -> R.string.upd_fail_storage
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> R.string.upd_fail_incompatible
            else -> R.string.upd_fail_generic
        }
        var text = ctx.getString(res)
        if (msg != null && msg.isNotEmpty()) {
            text = "$text\n$msg"
        }

        // v9.5：session 通道被系統否決時，自動改用系統安裝器再試一次（只試一次），
        // 兩條通道互相補位；無需再由用戶決定走邊條。
        if (retryThroughInstaller(ctx, status)) {
            toast(ctx, "$text\n→ 改用系統安裝器再試一次")
            return
        }
        toast(ctx, text)
    }

    /** 回傳 true 代表已經改交系統安裝器重試。 */
    private fun retryThroughInstaller(ctx: Context, status: Int): Boolean {
        // 被攔（BLOCKED）或本來就是用戶自己取消（ABORTED）就不重試，重試都是同一結果
        if (status == PackageInstaller.STATUS_FAILURE_BLOCKED
            || status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            return false
        }
        return try {
            val sp = ctx.getSharedPreferences("appmgr", Context.MODE_PRIVATE)
            if (sp.getBoolean("fallback_tried", false)) return false
            val u = sp.getString("fallback_uri", null)
            if (u == null || u.isEmpty()) return false
            sp.edit().putBoolean("fallback_tried", true).apply()
            InstallLog.add(ctx, "retry", "session 回 $status，改交系統安裝器：$u")
            // v9.7：統一走 SafeInstall（帶 ClipData，ACTION_VIEW → ACTION_INSTALL_PACKAGE）
            SafeInstall.launchInstaller(ctx, Uri.parse(u))
        } catch (t: Throwable) {
            InstallLog.add(ctx, "retry", "重試失敗：" + t.javaClass.simpleName)
            false
        }
    }

    companion object {
        const val ACTION = "com.doubao.tvappmanager.INSTALL_RESULT"

        private fun toast(ctx: Context, s: String) {
            try {
                Toast.makeText(ctx.applicationContext, s, Toast.LENGTH_LONG).show()
            } catch (ignored: Throwable) { }
        }
    }
}
