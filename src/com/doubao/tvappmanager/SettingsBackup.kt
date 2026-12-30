package com.doubao.tvappmanager

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v8.0：把「設定」與「已安裝清單」變成可以帶走的檔案。
 *
 * 兩個用途：
 *  1. 設定備份／還原 —— 換電視、洗機、或者手多多改壞了，可以一鍵匯出成 JSON
 *     （白名單：主題、排序、欄位、分類、縮放、語言、自動檢查、安全更新、收藏），
 *     再用系統檔案選擇器選擇回來還原。刻意不備份更新暫存與下載狀態。
 *  2. 應用清單 CSV —— 名稱、包名、版本、大小、安裝日期、類型、狀態，
 *     Excel／Google Sheets 直接開得，方便同人對名或者查「哪個佔位」。
 *
 * 匯出全部寫到 Downloads/AppManagerTV/：API 29 起走 MediaStore（零權限），
 * 更早版本用公共目錄 + 已有的 WRITE_EXTERNAL_STORAGE (maxSdk 28)。
 *
 * v9.9.40：由 Java 改寫成 Kotlin（object + @JvmStatic）。
 */
object SettingsBackup {

    const val FOLDER = "AppManagerTV"
    private const val PREF_FILE = "appmgr"

    /** 會備份的 key（其餘一律不碰，尤其 ui 暫存、update 狀態）。 */
    private val KEYS = arrayOf(
        "theme_index", "sort_mode", "cols_mode", "show_size", "anim_on",
        "start_cat", "favs", "auto_update", "lang_mode", "ui_scale", "safe_update"
    )

    // ------------------------------------------------------------------ 匯出設定

    /** @return 成功時回傳寫入的檔名，失敗回傳 null。 */
    @JvmStatic
    fun exportSettings(ctx: Context): String? {
        val root = JSONObject()
        try {
            val p = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            val all = p.all
            val data = JSONObject()
            for (k in KEYS) {
                if (!all.containsKey(k)) continue
                val v = all[k]
                if (v != null) data.put(k, v.toString())
            }
            root.put("app", "AppManagerTV")
            root.put("schema", 1)
            root.put("savedAt", System.currentTimeMillis())
            root.put("version", versionName(ctx))
            root.put("settings", data)
        } catch (t: Throwable) {
            return null
        }
        val name = "appmgr_settings_" + stamp() + ".json"
        return if (writeText(ctx, name, root.toString(), "application/json")) name else null
    }

    /** 由 SAF 選擇回來的 JSON 還原。@return 還原了幾個 key，失敗回 -1。 */
    @JvmStatic
    @JvmOverloads
    fun importSettings(ctx: Context, input: InputStream?): Int {
        val `in` = input ?: return -1
        var n = 0
        try {
            val bos = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val r = `in`.read(buf)
                if (r <= 0) break
                bos.write(buf, 0, r)
            }
            val root = JSONObject(String(bos.toByteArray(), Charsets.UTF_8))
            var data: JSONObject? = root.optJSONObject("settings")
            if (data == null) data = root   // 容錯：直接給 settings 內容也收
            val p = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            val ed = p.edit()
            val it = data.keys()
            while (it.hasNext()) {
                val k = it.next()
                if (!allowed(k)) continue
                val v: String? = data.optString(k, null)
                if (v == null) continue
                val cur = p.all[k]
                if (cur is Boolean) {
                    ed.putBoolean(k, java.lang.Boolean.parseBoolean(v))
                } else if (cur is Int || looksInt(v)) {
                    try {
                        ed.putInt(k, v.trim().toInt())
                    } catch (t: Throwable) {
                        ed.putString(k, v)
                    }
                } else {
                    ed.putString(k, v)
                }
                n++
            }
            ed.apply()
        } catch (t: Throwable) {
            return -1
        } finally {
            try { `in`.close() } catch (ignored: Throwable) { }
        }
        return n
    }

    private fun allowed(k: String): Boolean {
        for (x in KEYS) if (x == k) return true
        return false
    }

    private fun looksInt(v: String): Boolean {
        val s = v.trim()
        if (s.isEmpty() || s.length > 10) return false
        for (i in s.indices) {
            val c = s[i]
            if (i == 0 && c == '-') continue
            if (c < '0' || c > '9') return false
        }
        return true
    }

    // ------------------------------------------------------------------ 清單 CSV

    /** @return 成功時回傳寫入的檔名，失敗回傳 null。 */
    @JvmStatic
    fun exportAppsCsv(ctx: Context, apps: List<AppEntry>?): String? {
        val sb = StringBuilder()
        sb.append("Name,Package,Version,VersionCode,Size,Bytes,Installed,Type,State\n")
        var n = 0
        if (apps != null) {
            for (e in apps) {
                sb.append(csv(e.label)).append(',')
                    .append(csv(e.pkg)).append(',')
                    .append(csv(e.versionLabel())).append(',')
                    .append(e.versionCode).append(',')
                    .append(csv(Ui.readableSize(e.size))).append(',')
                    .append(e.size).append(',')
                    .append(csv(Ui.date(e.installTime))).append(',')
                    .append(csv(ctx.getString(if (e.system) R.string.type_system else R.string.type_user)))
                    .append(',')
                    .append(csv(ctx.getString(if (e.disabled) R.string.state_off else R.string.state_on)))
                    .append('\n')
                n++
            }
        }
        if (n == 0) return null
        val name = "appmgr_apps_" + stamp() + ".csv"
        return if (writeText(ctx, name, sb.toString(), "text/csv")) name else null
    }

    private fun csv(v: String?): String {
        if (v == null) return ""
        var s = v.replace("\"", "\"\"")
        if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0) {
            s = "\"$s\""
        }
        return s
    }

    private fun stamp(): String {
        val f = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        return f.format(Date())
    }

    private fun versionName(ctx: Context): String {
        return try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
        } catch (t: Throwable) {
            "?"
        }
    }

    // ------------------------------------------------------------------ 落地

    /** v9.0：把任意純文字（例如設備診斷報告）寫到 Downloads/AppManagerTV/。 */
    @JvmStatic
    fun exportText(ctx: Context, name: String?, content: String?, mime: String?): String? {
        if (name == null || name.isEmpty() || content == null) return null
        return if (writeText(ctx, name, content, mime ?: "text/plain")) name else null
    }

    private fun writeText(ctx: Context, name: String, content: String, mime: String): Boolean {
        val tmp = File(ctx.cacheDir, "export.tmp")
        var fo: OutputStream? = null
        try {
            fo = FileOutputStream(tmp)
            fo.write(content.toByteArray(Charsets.UTF_8))
            fo.flush()
        } catch (t: Throwable) {
            return false
        } finally {
            try { fo?.close() } catch (ignored: Throwable) { }
        }
        val ok = put(ctx, tmp, name, mime)
        try { tmp.delete() } catch (ignored: Throwable) { }
        return ok
    }

    private fun put(ctx: Context, src: File, name: String, mime: String): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = ctx.contentResolver
            val v = ContentValues()
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime)
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
            v.put(MediaStore.MediaColumns.IS_PENDING, 1)
            var uri: Uri? = null
            var input: InputStream? = null
            var out: OutputStream? = null
            try {
                uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                if (uri == null) return false
                out = cr.openOutputStream(uri)
                if (out == null) {
                    cr.delete(uri, null, null)
                    return false
                }
                input = FileInputStream(src)
                val buf = ByteArray(65536)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                out.flush()
                val ready = ContentValues()
                ready.put(MediaStore.MediaColumns.IS_PENDING, 0)
                cr.update(uri, ready, null, null)
                return true
            } catch (t: Throwable) {
                if (uri != null) {
                    try { cr.delete(uri, null, null) } catch (ignored: Throwable) { }
                }
                return false
            } finally {
                try { input?.close() } catch (ignored: Throwable) { }
                try { out?.close() } catch (ignored: Throwable) { }
            }
        }

        // API < 29：公共 Downloads 目錄（已有 WRITE_EXTERNAL_STORAGE maxSdk 28）
        val dir = File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS), FOLDER)
        if (!dir.isDirectory && !dir.mkdirs()) return false
        val dst = File(dir, name)
        var input: InputStream? = null
        var out: OutputStream? = null
        try {
            input = FileInputStream(src)
            out = FileOutputStream(dst)
            val buf = ByteArray(65536)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            out.flush()
            return true
        } catch (t: Throwable) {
            return false
        } finally {
            try { input?.close() } catch (ignored: Throwable) { }
            try { out?.close() } catch (ignored: Throwable) { }
        }
    }
}
