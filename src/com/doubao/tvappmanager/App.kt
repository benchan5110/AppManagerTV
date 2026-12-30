package com.doubao.tvappmanager

import android.app.Application
import android.content.Context
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v7.0：讓 application context 也套用使用者在設定頁選的介面語言。
 * 否則 AppRepository 這類只拿 application context 的地方，字串會跟著系統語言走，
 * 出現「介面英文、權限清單中文」的混搭。
 *
 * v9.9.5 穩定性：加全局崩潰記錄。
 *
 * 電視上出事時只有一句「應用管家 TV 已停止」，連哪一行都沒有——盒子型號幾十款，
 * 沒有 stack trace 根本改不到。這裡把未捕獲異常寫到
 * Android/data/com.doubao.tvappmanager/files/crash_log.txt（最多 32 KB，
 * 記住時間、線程名、例外全文），下次啟動再抄一行摘要到安裝日誌。用戶可以經
 * 手機推送頁的「電視安裝狀態」或者檔案管理器把檔案拿走回報。
 *
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
class App : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Lang.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        notePreviousCrash()
        installCrashHandler()
    }

    /** 上次崩過就在安裝日誌留一行，方便對時間點。 */
    private fun notePreviousCrash() {
        try {
            val f = File(dir(), CRASH)
            if (f.isFile && f.length() > 0) {
                InstallLog.add(this, "crash", "上次執行有崩潰記錄（" + f.length() + " B）："
                    + f.absolutePath)
            }
        } catch (ignored: Throwable) { }
    }

    private fun installCrashHandler() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            write(t, e)
            prev?.uncaughtException(t, e)
        }
    }

    private fun write(t: Thread?, e: Throwable?) {
        try {
            val sw = StringWriter()
            val pw = PrintWriter(sw)
            sw.write(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(Date()) + "  thread=" + (if (t == null) "?" else t.name) + "\n")
            if (e != null) e.printStackTrace(pw)
            pw.flush()
            val text = sw.toString()

            val f = File(dir(), CRASH)
            if (f.isFile && f.length() + text.length > MAX_BYTES) {
                // 舊記錄太多就整檔換掉，只留最近這次（崩潰通常會連環發生）
                try { f.delete() } catch (ignored: Throwable) { }
            }
            val fresh = !f.isFile
            val w = FileWriter(f, true)
            try {
                if (!fresh) w.write("\n---\n")
                w.write(text)
            } finally {
                w.close()
            }
        } catch (ignored: Throwable) { }
    }

    private fun dir(): File {
        val d = getExternalFilesDir(null)
        return d ?: filesDir
    }

    companion object {
        private const val CRASH = "crash_log.txt"
        private const val MAX_BYTES = 32 * 1024L
    }
}
