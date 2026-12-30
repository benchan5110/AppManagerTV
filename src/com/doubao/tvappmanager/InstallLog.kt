package com.doubao.tvappmanager

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v9.3：安裝過程的文字日誌，寫到 {@code Android/data/com.doubao.tvappmanager/files/install_log.txt}。
 *
 * <p>存在理由：電視上的 Toast 一閃就過、系統安裝器又只講一句「problem parsing the package」，
 * 隔住螢幕根本判斷不到是檔案壞、簽名衝突、還是 ROM 封了通道。這裡把「收到幾多位元組、
 * 解析出什麼包名／版本、session 有沒有開成、系統回報哪個 STATUS」逐行落地，
 * 出事時打開檔案就見到原因，不用再猜。</p>
 *
 * v9.9.40：由 Java 改寫成 Kotlin（object + @JvmStatic，Java 呼叫端語法不變）。
 */
object InstallLog {

    private const val NAME = "install_log.txt"
    private const val MAX_CHARS = 32 * 1024

    @JvmStatic
    fun file(ctx: Context): File {
        var dir = ctx.getExternalFilesDir(null)
        if (dir == null) dir = ctx.filesDir
        return File(dir, NAME)
    }

    @JvmStatic
    fun clear(ctx: Context) {
        try {
            val f = file(ctx)
            if (f.exists()) f.delete()
        } catch (ignored: Throwable) { }
    }

    /** 讀最後 [lines] 行（給手機頁的「電視安裝狀態」用）。沒有日誌回空字串。 */
    @JvmStatic
    fun tail(ctx: Context, lines: Int): String {
        try {
            val f = file(ctx)
            if (!f.isFile || f.length() == 0L) return ""
            var all = ByteArray(Math.min(f.length(), MAX_CHARS.toLong()).toInt())
            val input = FileInputStream(f)
            try {
                input.skip(Math.max(0L, f.length() - all.size))
                var off = 0
                while (off < all.size) {
                    val n = input.read(all, off, all.size - off)
                    if (n <= 0) break
                    off += n
                }
                if (off < all.size) all = all.copyOf(off)
            } finally {
                input.close()
            }
            val s = String(all, Charsets.UTF_8)
            var from = s.length
            for (i in 0 until lines) {
                val p = s.lastIndexOf('\n', from - 2)
                if (p < 0) { from = 0; break }
                from = p + 1
            }
            return s.substring(Math.max(0, from))
        } catch (t: Throwable) {
            return ""
        }
    }

    @JvmStatic
    fun add(ctx: Context?, tag: String?, text: String?) {
        if (ctx == null) return
        val line = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date()) +
            "  [" + tag + "]  " + (if (text == null) "" else text) + "\n"
        try {
            val f = file(ctx)
            val dir = f.parentFile
            if (dir != null && !dir.isDirectory) dir.mkdirs()
            if (f.exists() && f.length() > MAX_CHARS) f.delete()
            val w = FileWriter(f, true)
            try {
                w.write(line)
            } finally {
                w.close()
            }
        } catch (ignored: Throwable) { }
    }
}
