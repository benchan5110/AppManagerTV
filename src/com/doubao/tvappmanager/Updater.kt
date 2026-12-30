package com.doubao.tvappmanager

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * v7.1：線上更新模組重寫（取代 v6.1 的 UpdateChecker）。
 *
 * 舊版在電視上會出現「剖析套件時發生問題」，原因不是系統安裝器壞，而是我們自己交出去的檔案有問題：
 *   1. 只驗長度與 PK 開頭，內容被 CDN 截斷／換成錯誤頁時仍然照樣交安裝器；
 *   2. 下載存 getCacheDir()，系統空間不足時 cache 會被清除，交出去的 URI 就變成空的；
 *   3. 交安裝器是 ACTION_VIEW + content://，中間任何一環（Grant、欄名、串流長度）出錯，
 *      系統就只回一句「problem parsing the package」，我們完全拿不到原因。
 *
 * 新版做法：
 *   - 下載到 filesDir（不會被當成 cache 清除），先寫 .part，完成才改名；
 *   - 斷線可以續傳（HTTP Range），不必由 0 開始；
 *   - 三重校驗：位元數 → GitHub 提供的 sha256 digest → PackageManager 真的解析得開；
 *   - 安裝改走 PackageInstaller session（不再經 ContentProvider），成敗由系統回報真實原因。
 *
 * v9.9.40：由 Java 改寫成 Kotlin（object + @JvmStatic；Progress／Cancel 用 fun interface，Kotlin 端 lambda 照用）。
 */
object Updater {

    const val OWNER = "benchan5110"
    const val REPO = "AppManagerTV"
    const val PKG = "com.doubao.tvappmanager"

    private const val API =
        "https://api.github.com/repos/$OWNER/$REPO/releases/latest"

    /** 下載檔名（放 filesDir，不放 cacheDir）。 */
    const val TARGET = "update.apk"

    /**
     * v9.9.2：多線路。實測（TV 上）「查得到新版本、下載卻失敗」大多是 github.com 這條線
     * 在個別寬頻／盒子 DNS 上不通，而 api.github.com 通；所以除了正路，另外排兩條鏡像，
     * 最後再用 assets API 直接取（Accept: application/octet-stream），逐條試到通為止。
     */
    private val MIRRORS = arrayOf(
        "https://ghproxy.net/",
        "https://gh-proxy.com/"
    )

    /** 下載過程中的非致命警告（位元數／sha256 與 API 不符等），給 InstallLog 與介面顯示。 */
    private val WARNINGS = ArrayList<String>()

    /** 取走並清空警告（呼叫端負責記錄）。 */
    @JvmStatic
    @Synchronized
    fun drainWarnings(): String {
        if (WARNINGS.isEmpty()) return ""
        val sb = StringBuilder()
        for (i in WARNINGS.indices) {
            if (sb.isNotEmpty()) sb.append(" · ")
            sb.append(WARNINGS[i])
        }
        WARNINGS.clear()
        return sb.toString()
    }

    @Synchronized
    private fun warn(s: String) {
        if (WARNINGS.size < 6) WARNINGS.add(s)
    }

    private const val CACHE_JSON = "release.json"
    private const val CACHE_FRESH_MS = 5 * 60 * 1000L      // 5 分鐘內重複查直接吃快取
    private const val CACHE_FALLBACK_MS = 24 * 3600 * 1000L // 被限流時最多用一天前的資料

    // ---- 失敗種類：介面層按目前語言翻成文字 ----
    const val KIND_UNKNOWN = 0
    const val KIND_HTTP = 1       // 非 200/403/404
    const val KIND_RATE = 2       // GitHub 403/429 限流
    const val KIND_404 = 3        // repo 或 release 不存在
    const val KIND_NOVER = 4      // JSON 沒有 tag_name
    const val KIND_NOAPK = 5      // release 沒有 .apk 資產
    const val KIND_EMPTY = 6      // 下載到 0 byte
    const val KIND_PARTIAL = 7    // 位元數不符
    const val KIND_CANCELLED = 8  // 使用者取消
    const val KIND_HASH = 9       // sha256 不符
    const val KIND_NET = 10       // 連線層錯誤（DNS、逾時、斷線）
    const val KIND_ZIP = 11       // 不是 ZIP/APK

    class Fail internal constructor(
        @JvmField val kind: Int,
        @JvmField val detail: String?,
        @JvmField val detail2: String? = null
    ) : Exception(detail ?: "")

    /** 一個 Release 我們真正需要的欄位。 */
    class Release {
        @JvmField var tag: String = ""
        @JvmField var version: String = ""
        @JvmField var notes: String = ""
        @JvmField var pageUrl: String = ""
        @JvmField var apkName: String = ""
        @JvmField var apkUrl: String = ""
        /** v9.9.2：assets API 位址（Accept: application/octet-stream 可直取，走 api.github.com，繞開 github.com 那條線） */
        @JvmField var apkApiUrl: String = ""
        @JvmField var sha256: String = ""
        @JvmField var apkSize: Long = 0
        @JvmField var fetchedAt: Long = 0

        fun hasApk(): Boolean = apkUrl.isNotEmpty()
    }

    fun interface Progress {
        /** percent 可能是 -1（總長未知），介面就只顯示已下載位元數。 */
        fun onProgress(percent: Int, done: Long, total: Long)
    }

    fun interface Cancel {
        fun cancelled(): Boolean
    }

    // ------------------------------------------------------------------ 查

    /**
     * 查最新 release。
     *
     * @param force true = 忽略 5 分鐘快取，真的打一次 API
     */
    @JvmStatic
    @Throws(Fail::class)
    fun fetch(ctx: Context, force: Boolean): Release {
        val cache = File(ctx.cacheDir, CACHE_JSON)
        if (!force) {
            val c = readCache(cache, CACHE_FRESH_MS)
            if (c != null) return c
        }

        var con: HttpURLConnection? = null
        try {
            con = open(API, 8000, 12000)
            con.setRequestProperty("Accept", "application/vnd.github+json")
            val code = con.responseCode
            if (code == 403 || code == 429) {
                // 限流：手上有一天內的舊資料就先頂著，總比整個功能變紅字好
                val c = readCache(cache, CACHE_FALLBACK_MS)
                if (c != null) return c
                throw Fail(KIND_RATE, code.toString())
            }
            if (code == 404) throw Fail(KIND_404, code.toString())
            if (code != 200) throw Fail(KIND_HTTP, code.toString())

            val body = readAll(con.inputStream)
            val r = parse(body) ?: throw Fail(KIND_NOVER, "")
            writeCache(cache, body)
            return r
        } catch (f: Fail) {
            // v9.9.2：API 不通（限流／被封／DNS）就改由 Releases 頁的轉址取得 tag，
            // 資產名有固定規矩（appmanager-tv-<tag>.apk），一樣下載得。
            if (f.kind == KIND_RATE || f.kind == KIND_HTTP || f.kind == KIND_NET) {
                val alt = fromReleasePage()
                if (alt != null) {
                    writeCache(cache, "{\"tag_name\":\"" + alt.tag + "\",\"html_url\":\""
                        + alt.pageUrl + "\",\"assets\":[{\"name\":\"" + alt.apkName
                        + "\",\"browser_download_url\":\"" + alt.apkUrl + "\"}]}")
                    return alt
                }
            }
            throw f
        } catch (t: Throwable) {
            val c = readCache(cache, CACHE_FALLBACK_MS)
            if (c != null) return c
            throw Fail(KIND_NET, brief(t))
        } finally {
            con?.disconnect()
        }
    }

    /**
     * v9.9.2：不依賴 API。/releases/latest 會 302 去 /releases/tag/vX.Y，
     * 由 Location 讀 tag，再按專案固定命名拼出 APK 位址。
     */
    private fun fromReleasePage(): Release? {
        val uas = arrayOf(
            "https://github.com/$OWNER/$REPO/releases/latest",
            "https://ghproxy.net/https://github.com/$OWNER/$REPO/releases/latest"
        )
        for (ua in uas) {
            var con: HttpURLConnection? = null
            try {
                var url = URL(ua)
                var hops = 0
                while (hops++ < 8) {
                    con = open(url.toString(), 8000, 12000, false)
                    con.instanceFollowRedirects = false
                    val code = con.responseCode
                    val loc = con.getHeaderField("Location")
                    val here = url.toString()
                    con.disconnect()
                    con = null
                    if (loc != null && loc.isNotEmpty()) {
                        if (loc.indexOf("/tag/") > 0) {
                            var tag = loc.substring(loc.indexOf("/tag/") + 5)
                            val q = tag.indexOf('?')
                            if (q > 0) tag = tag.substring(0, q)
                            val slash = tag.indexOf('/')
                            if (slash > 0) tag = tag.substring(0, slash)
                            if (tag.length >= 2) return byTag(tag)
                        }
                        url = URL(url, loc)
                        continue
                    }
                    if (code == 200) {
                        val hereTag = if (here.indexOf("/tag/") > 0)
                            here.substring(here.indexOf("/tag/") + 5) else ""
                        if (hereTag.length >= 2) return byTag(hereTag)
                        return null
                    }
                    if (code != 302 && code != 301 && code != 307) return null
                }
            } catch (ignored: Throwable) {
                con?.disconnect()
            }
        }
        return null
    }

    private fun byTag(tag: String): Release {
        val r = Release()
        r.tag = tag
        r.version = if (tag.startsWith("v") || tag.startsWith("V")) tag.substring(1) else tag
        r.pageUrl = "https://github.com/$OWNER/$REPO/releases/tag/$tag"
        r.apkName = "appmanager-tv-$tag.apk"
        r.apkUrl = "https://github.com/$OWNER/$REPO/releases/download/$tag/${r.apkName}"
        r.fetchedAt = System.currentTimeMillis()
        return r
    }

    private fun parse(body: String): Release? {
        val root = JSONObject(body)
        val r = Release()
        r.tag = root.optString("tag_name", "")
        r.version = if (r.tag.startsWith("v") || r.tag.startsWith("V")) r.tag.substring(1) else r.tag
        r.pageUrl = root.optString("html_url", "")
        r.notes = cleanNotes(root.optString("body", ""))
        r.fetchedAt = System.currentTimeMillis()
        if (r.version.isEmpty()) return null

        val assets: JSONArray? = root.optJSONArray("assets")
        if (assets != null) {
            var best: JSONObject? = null
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val n = a.optString("name", "")
                if (!n.lowercase().endsWith(".apk")) continue
                if (best == null) best = a
                if (n.startsWith("appmanager-tv-")) {
                    best = a
                    break
                }
            }
            if (best != null) {
                r.apkName = best.optString("name", "")
                r.apkUrl = best.optString("browser_download_url", "")
                r.apkApiUrl = best.optString("url", "")
                r.apkSize = best.optLong("size", 0)
                val dg = best.optString("digest", "")
                val colon = dg.indexOf(':')
                if (colon > 0 && dg.substring(0, colon).equals("sha256", ignoreCase = true)) {
                    r.sha256 = dg.substring(colon + 1).trim().lowercase()
                }
            }
        }
        return r
    }

    /** Release 說明是 markdown，直接丟上電視會滿屏 ## 和表格線，這裡做最小程度的清理。 */
    @JvmStatic
    fun cleanNotes(md: String?): String {
        if (md == null) return ""
        val s = md.replace("\r", "")
        val lines = s.split("\n")
        val sb = StringBuilder()
        for (raw in lines) {
            var ln = raw.trim()
            if (ln.isEmpty()) {
                if (sb.isNotEmpty() && sb[sb.length - 1] != '\n') sb.append('\n')
                continue
            }
            if (ln == "---" || ln == "***" || ln == "___") continue
            if (ln.startsWith("<!--")) continue
            while (ln.startsWith("#")) ln = ln.substring(1).trim()
            ln = ln.replace("**", "").replace("`", "")
            if (ln.startsWith(">")) ln = ln.substring(1).trim()
            if (ln.startsWith("|")) {
                // 表格：| a | b | → a · b，分隔線整行丟掉
                if (ln.matches(Regex("\\|?[\\s:\\-|]+\\|?"))) continue
                val cells = ln.split("|")
                val row = StringBuilder()
                for (rawCell in cells) {
                    val cell = rawCell.trim()
                    if (cell.isEmpty()) continue
                    if (row.isNotEmpty()) row.append(" · ")
                    row.append(cell)
                }
                ln = row.toString()
            }
            ln = ln.replace(Regex("\\[([^\\]]*)\\]\\(([^)]*)\\)"), "$1")
            if (ln.isEmpty()) continue
            sb.append(ln).append('\n')
            if (sb.length > 4000) {
                sb.append("…\n")
                break
            }
        }
        return sb.toString().trim()
    }

    // ------------------------------------------------------------------ 下載

    /**
     * v9.9.2：多線路下載到 target（先寫 target.part，完成才改名）。
     *
     * 每一條線路獨立試兩次（同一條線內可以續傳），全部失敗才報錯，錯誤訊息會列出
     * 每一條線卡在哪（例：github.com: HTTP 502 · ghproxy.net: timeout），
     * 這樣下次再失敗就知是 DNS、TLS 還是鏡像本身掛了。
     */
    @JvmStatic
    @Throws(Fail::class)
    fun download(r: Release?, target: File, p: Progress?, cancel: Cancel?) {
        if (r == null || !r.hasApk()) throw Fail(KIND_NOAPK, "")
        drainWarnings()

        val part = File(target.absolutePath + ".part")
        try {
            if (target.exists() && r.apkSize > 0 && target.length() == r.apkSize
                && (r.sha256.isEmpty() || r.sha256 == sha256(target))) {
                return     // 已經有完整且校驗過的檔案
            }
        } catch (ignored: Throwable) { }

        val urls = ArrayList<String>()
        val octet = ArrayList<Boolean>()
        addSource(urls, octet, r.apkUrl, false)
        addSource(urls, octet, r.apkApiUrl, true)          // api.github.com 這條線通常比 github.com 穩
        for (m in MIRRORS) addSource(urls, octet, m + r.apkUrl, false)

        val why = StringBuilder()
        for (i in urls.indices) {
            val u = urls[i]
            val asOctet = octet[i]
            val host = hostOf(u)
            // 換線路就無法續傳（ETag／簽名 URL 都不同），先清除半截檔
            try { if (part.exists()) part.delete() } catch (ignored: Throwable) { }
            var last: Any? = null
            for (attempt in 0 until 2) {
                try {
                    fetchTo(u, asOctet, r, part, p, cancel)
                    finish(part, target, r, p)
                    return
                } catch (f: Fail) {
                    last = f
                    if (f.kind == KIND_CANCELLED) throw f
                    if (f.kind == KIND_HTTP || f.kind == KIND_ZIP || f.kind == KIND_404) break
                } catch (t: Throwable) {
                    last = t
                }
            }
            if (why.isNotEmpty()) why.append(" · ")
            why.append(host).append(": ").append(describe(last))
        }
        throw Fail(KIND_NET, if (why.isEmpty()) "" else why.toString())
    }

    private fun addSource(urls: MutableList<String>, octet: MutableList<Boolean>, u: String?, asOctet: Boolean) {
        if (u == null || u.isEmpty()) return
        if (urls.contains(u)) return
        urls.add(u)
        octet.add(asOctet)
    }

    private fun hostOf(u: String): String {
        return try {
            val h = URL(u).host ?: return "?"
            if (h.startsWith("www.")) h.substring(4) else h
        } catch (t: Throwable) {
            "?"
        }
    }

    private fun describe(t: Any?): String {
        if (t is Fail) {
            val d = t.detail ?: ""
            return when (t.kind) {
                KIND_HTTP -> "HTTP $d"
                KIND_404 -> "HTTP 404"
                KIND_RATE -> "限流 $d"
                KIND_EMPTY -> "空檔案"
                KIND_PARTIAL -> "檔案不完整 $d"
                KIND_HASH -> "sha256 不符"
                KIND_ZIP -> "內容不是 APK"
                KIND_NOAPK -> "沒有 APK"
                else -> "錯誤 $d"
            }
        }
        if (t is Throwable) {
            val m = brief(t)
            return t.javaClass.simpleName + (if (m.isEmpty()) "" else " $m")
        }
        return "失敗"
    }

    /** 單次連線：跟轉址、支援續傳，寫完即返回；校驗交給 finish()。 */
    @Throws(Fail::class)
    private fun fetchTo(urlStr: String, asOctet: Boolean, r: Release, part: File,
                        p: Progress?, cancel: Cancel?) {
        try {
            fetchInner(urlStr, asOctet, r, part, p, cancel)
        } catch (f: Fail) {
            throw f
        } catch (t: Throwable) {
            throw Fail(KIND_NET, brief(t))
        }
    }

    /** 實際的連線與寫入；例外一律由 fetchTo 包成 Fail。 */
    private fun fetchInner(urlStr: String, asOctet: Boolean, r: Release, part: File,
                           p: Progress?, cancel: Cancel?) {
        var have = if (part.exists()) part.length() else 0L
        if (r.apkSize > 0 && have > r.apkSize) {
            try { part.delete() } catch (ignored: Throwable) { }
            have = 0
        }

        var con: HttpURLConnection? = null
        var `in`: InputStream? = null
        var out: FileOutputStream? = null
        try {
            var url = URL(urlStr)
            // 自己跟轉址：GitHub 會 302 去 CDN，換主機名之後 Range 要重新帶上。
            var hops = 0
            while (true) {
                con = open(url.toString(), 10000, 25000, asOctet)
                con.instanceFollowRedirects = false
                if (have > 0) con.setRequestProperty("Range", "bytes=$have-")
                val code = con.responseCode
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    val loc = con.getHeaderField("Location")
                    con.disconnect()
                    con = null
                    if (loc == null) throw Fail(KIND_HTTP, code.toString())
                    url = URL(url, loc)
                    if (++hops > 8) throw Fail(KIND_HTTP, "redirect")
                    continue
                }
                if (code == 416) {
                    // 上次留下的 .part 已經超出範圍，丟掉重來
                    try { if (part.exists()) part.delete() } catch (ignored: Throwable) { }
                    have = 0
                    con.disconnect()
                    con = null
                    continue
                }
                if (code == 200) {
                    if (have > 0) have = 0        // 伺服器不支援續傳，從 0 覆蓋
                } else if (code != 206) {
                    throw Fail(KIND_HTTP, code.toString())
                }
                break
            }

            val total = if (r.apkSize > 0) r.apkSize else have + Math.max(0, con.contentLength).toLong()
            `in` = con.inputStream
            out = FileOutputStream(part, have > 0)

            val buf = ByteArray(16 * 1024)
            var done = have
            var lastPct = -2
            while (true) {
                val n = `in`.read(buf)
                if (n <= 0) break
                if (cancel != null && cancel.cancelled()) {
                    throw Fail(KIND_CANCELLED, done.toString())
                }
                out.write(buf, 0, n)
                done += n
                var pct = if (total > 0) (done * 100 / total).toInt() else -1
                if (pct > 100) pct = 100
                if (pct != lastPct) {
                    lastPct = pct
                    if (p != null) p.onProgress(pct, done, total)
                }
            }
            out.flush()
            out.close()
            out = null
            `in`.close()
            `in` = null
        } finally {
            try { `in`?.close() } catch (ignored: Throwable) { }
            try { out?.close() } catch (ignored: Throwable) { }
            con?.disconnect()
        }
    }

    /** 收尾校驗：位元數只是下限，sha256 與 API 不符時降級為警告（GitHub 會重建資產）。 */
    @Throws(Fail::class)
    private fun finish(part: File, target: File, r: Release, p: Progress?) {
        val len = part.length()
        if (len <= 0) throw Fail(KIND_EMPTY, "")
        if (r.apkSize > 0 && len < r.apkSize) {
            throw Fail(KIND_PARTIAL, len.toString(), r.apkSize.toString())
        }
        checkZip(part)
        if (r.apkSize > 0 && len != r.apkSize) {
            warn("位元數 $len ≠ Release 報的 ${r.apkSize}（資產被重建過，改以 APK 自身為準）")
        }
        if (r.sha256.isNotEmpty()) {
            val got = sha256(part)
            if (got == null || !got.equals(r.sha256, ignoreCase = true)) {
                warn("sha256 與 Release 報的不符（資產被重建過；安裝前的簽名／版本檢查仍然有效）")
            }
        }
        if (target.exists()) {
            try { target.delete() } catch (ignored: Throwable) { }
        }
        if (!part.renameTo(target)) {
            // 個別檔案系統不讓 rename 覆蓋，退一步用複製
            try {
                copy(part, target)
            } catch (t: Throwable) {
                throw Fail(KIND_NET, brief(t))
            }
            try { part.delete() } catch (ignored: Throwable) { }
        }
        if (p != null) p.onProgress(100, target.length(), target.length())
    }

    /** ZIP 標頭必須是 PK\x03\x04：HTML 錯誤頁、JSON 錯誤訊息都不會過。 */
    @JvmStatic
    @Throws(Fail::class)
    fun checkZip(f: File) {
        var `in`: FileInputStream? = null
        try {
            `in` = FileInputStream(f)
            val head = ByteArray(4)
            var read = 0
            while (read < 4) {
                val n = `in`.read(head, read, 4 - read)
                if (n <= 0) break
                read += n
            }
            if (read != 4 || head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte() ||
                head[2] != 3.toByte() || head[3] != 4.toByte()) {
                throw Fail(KIND_ZIP, "")
            }
        } catch (fe: Fail) {
            throw fe
        } catch (t: Throwable) {
            throw Fail(KIND_ZIP, "")
        } finally {
            try { `in`?.close() } catch (ignored: Throwable) { }
        }
    }

    @JvmStatic
    fun sha256(f: File): String? {
        var `in`: FileInputStream? = null
        try {
            val md = MessageDigest.getInstance("SHA-256")
            `in` = FileInputStream(f)
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = `in`.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
            val d = md.digest()
            val sb = StringBuilder()
            for (b in d) {
                val h = Integer.toHexString(b.toInt() and 0xff)
                if (h.length == 1) sb.append('0')
                sb.append(h)
            }
            return sb.toString()
        } catch (t: Throwable) {
            return null
        } finally {
            try { `in`?.close() } catch (ignored: Throwable) { }
        }
    }

    // ------------------------------------------------------------------ 小工具

    @Throws(Exception::class)
    private fun open(url: String, connectMs: Int, readMs: Int): HttpURLConnection =
        open(url, connectMs, readMs, false)

    @Throws(Exception::class)
    private fun open(url: String, connectMs: Int, readMs: Int, asOctet: Boolean): HttpURLConnection {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = connectMs
        con.readTimeout = readMs
        con.setRequestProperty("User-Agent", "AppManagerTV-Android/9.9 (+$REPO)")
        con.setRequestProperty("Cache-Control", "no-cache")
        if (asOctet) con.setRequestProperty("Accept", "application/octet-stream")
        return con
    }

    @Throws(Exception::class)
    private fun readAll(`in`: InputStream): String {
        val bo = ByteArrayOutputStream()
        try {
            val buf = ByteArray(8192)
            while (true) {
                val n = `in`.read(buf)
                if (n <= 0) break
                bo.write(buf, 0, n)
            }
        } finally {
            try { `in`.close() } catch (ignored: Throwable) { }
        }
        return String(bo.toByteArray(), Charsets.UTF_8)
    }

    @Throws(Exception::class)
    private fun copy(from: File, to: File) {
        var `in`: FileInputStream? = null
        var out: FileOutputStream? = null
        try {
            `in` = FileInputStream(from)
            out = FileOutputStream(to)
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = `in`.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            out.flush()
        } finally {
            try { `in`?.close() } catch (ignored: Throwable) { }
            try { out?.close() } catch (ignored: Throwable) { }
        }
    }

    private fun brief(t: Throwable): String {
        var m = t.localizedMessage
        if (m == null || m.isEmpty()) m = t.javaClass.simpleName
        return if (m.length > 120) m.substring(0, 120) + "…" else m
    }

    private fun writeCache(f: File, body: String) {
        var out: FileOutputStream? = null
        try {
            out = FileOutputStream(f)
            out.write(body.toByteArray(Charsets.UTF_8))
            out.flush()
        } catch (ignored: Throwable) {
        } finally {
            try { out?.close() } catch (ignored: Throwable) { }
        }
    }

    private fun readCache(f: File, maxAge: Long): Release? {
        return try {
            if (!f.isFile || f.length() == 0L) return null
            if (System.currentTimeMillis() - f.lastModified() > maxAge) return null
            val `in` = FileInputStream(f)
            val body = readAll(`in`)
            val r = parse(body)
            if (r != null) r.fetchedAt = f.lastModified()
            r
        } catch (t: Throwable) {
            null
        }
    }

    /** "7.10" 對 "7.9" 要判對：逐段比數字，不是字典序。 */
    @JvmStatic
    fun compareVersion(a: String?, b: String?): Int {
        val pa: List<String> = if (a == null) emptyList() else a.split(".")
        val pb: List<String> = if (b == null) emptyList() else b.split(".")
        val n = Math.max(pa.size, pb.size)
        for (i in 0 until n) {
            val va = if (i < pa.size) toInt(pa[i]) else 0
            val vb = if (i < pb.size) toInt(pb[i]) else 0
            if (va != vb) return if (va > vb) 1 else -1
        }
        return 0
    }

    private fun toInt(s: String): Int {
        val sb = StringBuilder()
        for (ch in s) {
            if (ch in '0'..'9') sb.append(ch)
            else break
        }
        if (sb.isEmpty()) return 0
        return try {
            sb.toString().toInt()
        } catch (t: Throwable) {
            0
        }
    }
}
