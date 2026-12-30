package com.doubao.tvappmanager

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File
import java.io.FileInputStream

/**
 * v9.9.14：統一的安裝通道（純 Kotlin）。
 *
 * 之前把 APK 抄一份去公共 Downloads 再交系統安裝器，Android 10 以上拿到的是
 * MediaStore 的 content:// 連結 —— 系統安裝器無法讀取（MediaProvider 不會因為
 * Intent 授權而開放），手機推送完就只見到「發生錯誤／無法剖析套件」。
 *
 * 現在改成兩條互補通道，兩條都用自家 [ApkProvider]（檔案留在應用私有目錄）：
 *   1. PackageInstaller session —— 系統會把真實結果（BLOCKED / CONFLICT / INVALID…）
 *      經 InstallReceiver 廣播回來，不再是一句「安裝失敗」；
 *   2. 系統安裝器 Intent（SafeInstall.launchInstaller，帶 ClipData 授權）。
 * session 交不出去（部分舊 ROM 不支援第三方 session）就即刻轉 2。
 */
object Installer {

    /** session 通道。成功交出去回 null，否則回一句「交不出去」的原因。 */
    fun viaSession(ctx: Context, apk: File): String? {
        if (!apk.isFile) return "檔案不存在"
        var session: PackageInstaller.Session? = null
        try {
            val pi = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            )
            // API 31 起 session 需要宣告「這是 APK」，不說明會被系統直接 reject
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    val m = PackageInstaller.SessionParams::class.java
                        .getMethod("setRequireUserAction", Int::class.javaPrimitiveType)
                    m.invoke(params, 1)
                } catch (ignored: Throwable) { }
            }
            val id = pi.createSession(params)
            val s = pi.openSession(id)
            session = s
            var copied = 0L
            FileInputStream(apk).use { input ->
                s.openWrite("base.apk", 0L, apk.length()).use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        copied += n
                    }
                    out.flush()
                    try { s.fsync(out) } catch (ignored: Throwable) { }
                }
            }
            if (copied <= 0L) {
                try { s.abandon() } catch (ignored: Throwable) { }
                return "寫入 session 失敗（0 位元組）"
            }
            // 交系統安裝器 fallback 用的 URI 先擺好，session 被否決時 Receiver 會自動接力
            rememberFallback(ctx, ApkProvider.uriFor(apk).toString(), apk)
            val flags = if (Build.VERSION.SDK_INT >= 31)
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            else PendingIntent.FLAG_UPDATE_CURRENT
            val cb = PendingIntent.getBroadcast(
                ctx, id,
                Intent(InstallReceiver.ACTION).setPackage(ctx.packageName),
                flags
            )
            s.commit(cb.intentSender)
            InstallLog.add(ctx, "install", "session #$id 已提交（$copied B）· ${apk.name}")
            return null
        } catch (t: Throwable) {
            try { session?.abandon() } catch (ignored: Throwable) { }
            val why = t.javaClass.simpleName + (t.message?.let { " · " + it } ?: "")
            InstallLog.add(ctx, "install", "session 失敗：$why")
            return why
        } finally {
            try { session?.close() } catch (ignored: Throwable) { }
        }
    }

    /** Intent 通道：自家 ApkProvider 只讀授權，不經 MediaStore。 */
    fun viaIntent(ctx: Context, apk: File): Boolean {
        if (!apk.isFile) return false
        return try {
            SafeInstall.launchInstaller(ctx, ApkProvider.uriFor(apk))
        } catch (t: Throwable) {
            InstallLog.add(ctx, "install", "Intent 通道失敗：${t.javaClass.simpleName}")
            false
        }
    }

    /** 記住後備 URI 與源檔路徑，並清除上一次的「已重試」旗標。 */
    private fun rememberFallback(ctx: Context, uri: String, apk: File) {
        try {
            ctx.getSharedPreferences("appmgr", Context.MODE_PRIVATE).edit()
                .putString("fallback_uri", uri)
                .putBoolean("fallback_tried", false)
                .putString("last_apk_path", apk.absolutePath)
                .apply()
        } catch (ignored: Throwable) { }
    }
}
