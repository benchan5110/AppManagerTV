package com.doubao.tvappmanager

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.Locale
import java.util.Random

/**
 * v9.0：局域網推送中心 —— 手機掃碼上傳 APK，電視自動調起安裝器。
 *
 * 存在的理由：電視上裝 APK 最麻煩的一步從來不是「按安裝」，而是「如何把檔案弄上去」。
 * USB 要先找線找檔案管理器，ADB 要先開無線調試（用戶明確要求免 ADB）。這裡的做法是
 * 在電視上開一個只活在本頁面的 HTTP 服務，把 http://<電視IP>:<端口>/<token>
 * 畫成 QR，手機同一個 Wi-Fi 掃一下就開上傳頁，選擇檔即傳，電視收到後直接叫系統安裝器。
 *
 * 安全設計（用戶一直盯這一塊）：
 *  - 路徑帶 6 位隨機 token，QR 以外的請求一律 403 —— 同一個 Wi-Fi 下的陌生裝置
 *    就算掃到端口，沒有 token 也上傳不到；
 *  - 只在本機 Wi-Fi 監聽，離開推送頁即關閉 ServerSocket，不常駐、不開機自啟；
 *  - 單檔上限 300 MB，超過即斷；只收 .apk 與圖片，其餘即時拒絕；
 *  - 收到的檔案先落本 App 的 cache，只有 APK 會再由「安全檢查」判斷能不能裝。
 *
 * 沒有第三方依賴：HTTP 用 ServerSocket 手寫，multipart 也不用解 —— 網頁是我們自己寫的，
 * 直接用 fetch(url, {body: file}) 把原始位元組 POST 過來，檔名放 X-File-Name
 * 標頭（URL 編碼），伺服器一次串流落盤，記憶體佔用與檔案大小無關。
 *
 * v9.9.40：由 Java 改寫成 Kotlin（行為逐段對照，無改動）。
 */
class PushCenter(ctx: Context) {

    interface Listener {
        /** 服務起好。 */
        fun onReady(url: String?, ip: String?, port: Int)

        /** 一句狀態（接收中／已收到／被拒）。 */
        fun onInfo(text: String?)

        /** 收到一個可用檔案（APK 或圖片），已在主執行緒。 */
        fun onFile(file: File?, name: String?, apk: Boolean)

        /** 服務已停止。 */
        fun onStopped()

        /** 起不來（例如沒有 Wi-Fi）。 */
        fun onFail(why: String?)
    }

    /**
     * v9.8：手機端遠端管理要的能力。PushCenter 不碰 UI／PackageManager，
     * 由 MainActivity 實作這幾條，手機頁面就有一份「真」清單。
     */
    interface Remote {
        /** 應用清單的 JSON 陣列字串（[{"n":名稱,"p":包名,...}]）。 */
        fun appsJson(): String

        fun openApp(pkg: String): Boolean

        fun stopApp(pkg: String): Boolean

        fun uninstallApp(pkg: String): Boolean
    }

    /** 可以給手機下載的一個檔案（不含絕對路徑，只留相對 key）。 */
    class ShareFile(
        val key: String,
        val name: String,
        val group: String,
        val size: Long,
        val time: Long,
        val file: File
    )

    private val ctx: Context = ctx.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private var server: ServerSocket? = null
    private var accepter: Thread? = null

    @Volatile
    private var running = false
    private var clients = 0
    private var token = ""
    private var ip = ""
    private var port = 0

    @Volatile
    private var remote: Remote? = null
    private var listener: Listener? = null

    /** v9.8：手機管理頁要用的資料來源（MainActivity 提供）。 */
    fun setRemote(r: Remote?) {
        remote = r
    }

    fun url(): String = urlFor(ip)

    /** 同一條連結換成另一個網卡位址（v9.1：電視有多網卡時的後備網址）。 */
    fun urlFor(host: String?): String {
        if (host == null || host.isEmpty() || token.isEmpty()) return ""
        return "http://$host:$port/$token"
    }

    fun port(): Int = port

    fun isRunning(): Boolean = running && server != null && !server!!.isClosed

    /** 起服務（背景執行緒做 bind，結果回到主執行緒）。 */
    fun start(l: Listener?) {
        stop()
        val t = Thread({ doStart(l) }, "push-bind")
        t.isDaemon = true
        t.start()
    }

    private fun doStart(l: Listener?) {
        val local = localIp()
        if (local.isEmpty()) {
            postFail(l, "no-lan")
            return
        }
        var ss: ServerSocket? = null
        var bound = 0
        for (i in 0 until PORT_TRIES) {
            val p = PORT_START + i
            try {
                val s = ServerSocket()
                s.reuseAddress = true
                s.bind(InetSocketAddress(p), 16)
                ss = s
                bound = p
                break
            } catch (ignored: Throwable) {
                // 端口被佔用就順延
            }
        }
        if (ss == null) {
            postFail(l, "no-port")
            return
        }
        server = ss
        ip = local
        port = bound
        token = randomToken()
        running = true
        listener = l

        main.post { l?.onReady(url(), ip, port) }

        val ac = Thread({ acceptLoop(l) }, "push-accept")
        ac.isDaemon = true
        ac.start()
        accepter = ac
    }

    private fun acceptLoop(l: Listener?) {
        while (running) {
            val s: Socket = try {
                server?.accept() ?: break
            } catch (t: Throwable) {
                break
            }
            var reject = false
            synchronized(this) {
                if (clients >= MAX_CLIENTS) reject = true else clients++
            }
            if (reject) {
                closeQuietly(s)
                continue
            }
            val h = Thread({
                try {
                    handle(s, l)
                } catch (ignored: Throwable) {
                } finally {
                    closeQuietly(s)
                    synchronized(this@PushCenter) {
                        clients--
                    }
                }
            }, "push-conn")
            h.isDaemon = true
            h.start()
        }
        running = false
        main.post {
            listener?.onStopped()
        }
    }

    fun stop() {
        running = false
        listener = null
        try {
            server?.close()
        } catch (ignored: Throwable) {
        }
        server = null
        clients = 0
    }

    // ------------------------------------------------------------------ 單個請求

    private fun handle(s: Socket, l: Listener?) {
        s.soTimeout = TIMEOUT_HEAD
        val raw = s.getInputStream()
        val `in` = BufferedInputStream(raw, 16384)
        val out = s.getOutputStream()

        val reqLine = readLine(`in`, 4096) ?: return
        val parts = reqLine.split(" ")
        if (parts.size < 2) {
            send(out, 400, "text/plain; charset=utf-8", "bad request".toByteArray(Charsets.UTF_8))
            return
        }
        val method = parts[0]
        var path = parts[1]
        var query = ""
        val q = path.indexOf('?')
        if (q >= 0) {
            query = path.substring(q + 1)
            path = path.substring(0, q)
        }

        val hd = HashMap<String, String>()
        while (true) {
            val line = readLine(`in`, 8192)
            if (line == null || line.isEmpty()) break
            val c = line.indexOf(':')
            if (c > 0) hd[line.substring(0, c).trim().lowercase()] = line.substring(c + 1).trim()
        }

        // 部分客戶端會先問一句 Expect: 100-continue，不回就一直乾等，手機端看起來就是「卡住沒有反應」。
        val expect = hd["expect"]
        if (expect != null && expect.lowercase().contains("100-continue")) {
            out.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.UTF_8))
            out.flush()
        }
        s.soTimeout = TIMEOUT_BODY

        if ("/favicon.ico" == path) {
            send(out, 204, "text/plain", ByteArray(0))
            return
        }

        val base = "/$token"
        val authed = path == base || path == "$base/" || path.startsWith("$base/")
        if (!authed) {
            val b = page("連結已失效", "無法連線到電視",
                "<div class=\"card error\"><div class=\"ei\">" +
                    "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.9\" stroke-linecap=\"round\" stroke-linejoin=\"round\"><circle cx=\"12\" cy=\"12\" r=\"9\"/><path d=\"M12 8v5\"/><path d=\"M12 16.5h.01\"/></svg>" +
                    "</div><h2>連結已失效</h2><p>此連結不正確或已過期，請在電視上重新開啟「推送中心」後再次掃碼。</p></div>",
                "")
                .toByteArray(Charsets.UTF_8)
            send(out, 403, "text/html; charset=utf-8", b)
            return
        }

        val sub = if (path.length > base.length) path.substring(base.length) else "/"

        // v9.4：手機頁查「電視端安裝完成與否」。取安裝日誌最後幾行，失敗原因直接顯示在手機上，
        // 不用回頭看電視螢幕那一閃即逝的 toast。
        if ("GET" == method && "/status" == sub) {
            var tail = InstallLog.tail(ctx, 8)
            if (Lang.isHans(ctx)) tail = Hans.of(tail)
            sendJson(out, 200, "{\"ok\":true,\"log\":\"" + jsonEscape(tail) + "\"}")
            return
        }

        // ---------------- v9.8：手機端遠端管理（免 ADB、免裝 App，開瀏覽器就得）
        if ("GET" == method && "/apps" == sub) {
            val json = remote?.appsJson() ?: "[]"
            sendJson(out, 200, "{\"ok\":true,\"apps\":" + json + "}")
            return
        }
        if ("GET" == method && "/manage" == sub) {
            val b = page("手機管理", "管理電視上的應用", managePage(), "manage").toByteArray(Charsets.UTF_8)
            send(out, 200, "text/html; charset=utf-8", b)
            return
        }
        // ---------------- v9.9.33：手機領取（反方向：把電視上的匯出檔／備份下載到手機）
        if ("GET" == method && "/share" == sub) {
            val b = page("手機領取", "領取電視上的檔案", sharePage(), "share").toByteArray(Charsets.UTF_8)
            send(out, 200, "text/html; charset=utf-8", b)
            return
        }
        if ("GET" == method && "/share/list" == sub) {
            sendJson(out, 200, shareJson())
            return
        }
        if ("GET" == method && "/share/file" == sub) {
            // qparam 取到的是未解碼字串，這裡先解 URL 編碼（key 內的檔名可能有中文／空格）
            serveShareFile(out, urlDecode(qparam(query, "k")))
            return
        }
        // 上傳頁：其餘所有 GET 都去這裡（一定要排在上面兩條之後）
        if ("GET" == method || "HEAD" == method) {
            val b = page("推送中心", "把檔案推上電視", uploadForm()).toByteArray(Charsets.UTF_8)
            send(out, 200, "text/html; charset=utf-8", b)
            return
        }
        if ("POST" == method && ("/open" == sub || "/stop" == sub || "/uninstall" == sub)) {
            val pkg = urlDecode(qparam(query, "pkg"))
            var ok = false
            val what = sub.substring(1)
            val rm = remote
            if (rm != null && pkg.isNotEmpty()) {
                if ("open" == what) ok = rm.openApp(pkg)
                else if ("stop" == what) ok = rm.stopApp(pkg)
                else ok = rm.uninstallApp(pkg)
            }
            InstallLog.add(ctx, "remote", "$what $pkg → $ok")
            sendJson(out, 200, "{\"ok\":$ok}")
            return
        }
        if ("POST" == method && "/fetch" == sub) {
            // 手機貼一條 APK 下載連結，電視自己去抓 —— 電視沒有瀏覽器／不識下載時特別有用
            val url = readBodyText(`in`, hd)
            if (url.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://"))) {
                sendJson(out, 400, "{\"ok\":false,\"err\":\"bad-url\"}")
                return
            }
            sendJson(out, 200, "{\"ok\":true}")
            startFetch(url, l)
            return
        }

        if ("POST" == method && ("/up" == sub || "/upload" == sub)) {
            receive(`in`, out, hd, l)
            return
        }

        send(out, 404, "text/plain; charset=utf-8", "not found".toByteArray(Charsets.UTF_8))
    }

    private fun receive(`in`: InputStream, out: OutputStream, hd: Map<String, String>, l: Listener?) {
        var len: Long
        try {
            val cl = hd["content-length"]
            len = if (cl == null) -1 else cl.toLong()
        } catch (t: Throwable) {
            len = -1
        }
        val te = hd["transfer-encoding"]
        val chunked = te != null && te.lowercase().contains("chunked")
        // v9.1：有客戶端（部分手機瀏覽器／掃碼 App 內建 webview）用 chunked 而不回報 Content-Length，
        // v9.0 直接回 no-length，手機只見到「上傳失敗」。現在兩者都收。
        if (!chunked && len <= 0) {
            sendJson(out, 400, "{\"ok\":false,\"err\":\"no-length\"}")
            return
        }
        if (!chunked && len > MAX_BYTES) {
            sendJson(out, 413, "{\"ok\":false,\"err\":\"too-large\"}")
            return
        }

        var name = hd["x-file-name"] ?: ""
        name = urlDecode(name)
        name = safeName(name)
        if (name.isEmpty()) {
            sendJson(out, 400, "{\"ok\":false,\"err\":\"no-name\"}")
            return
        }
        val apk = name.lowercase().endsWith(".apk")
        val img = isImage(name)
        if (!apk && !img) {
            sendJson(out, 415, "{\"ok\":false,\"err\":\"unsupported\"}")
            return
        }

        val fname = name
        main.post {
            listener?.onInfo("receiving:$fname")
        }

        // v9.7：直接落在 externalFilesDir/apk，不再經 cacheDir 再複製一次 —— 大 APK 省一次
        // 整檔 copy（幾秒），同時避開部分電視 ROM 在安裝器讀檔前清 cache 的行為。
        var dir = apkDir()
        if (dir == null) dir = File(ctx.cacheDir, "push")
        if (!dir.isDirectory) dir.mkdirs()
        val dst = File(dir, if (apk) uniqueApk(dir, name) else name)
        val fo = FileOutputStream(dst)
        var got = 0L
        var shortRead = false
        var tooBig = false
        val buf = ByteArray(64 * 1024)
        try {
            if (chunked) {
                got = copyChunked(`in`, fo, buf)
                if (got < 0) {
                    shortRead = true
                    got = -got
                }
                if (got > MAX_BYTES) tooBig = true
            } else {
                var left = len
                while (left > 0) {
                    val r = `in`.read(buf, 0, Math.min(buf.size.toLong(), left).toInt())
                    if (r < 0) break
                    fo.write(buf, 0, r)
                    left -= r
                    got += r
                }
                if (left > 0) shortRead = true
            }
            fo.flush()
        } finally {
            try { fo.close() } catch (ignored: Throwable) { }
        }
        if (tooBig) {
            dst.delete()
            sendJson(out, 413, "{\"ok\":false,\"err\":\"too-large\"}")
            return
        }
        if (shortRead || got <= 0) {
            dst.delete()
            sendJson(out, 400, "{\"ok\":false,\"err\":\"short\"}")
            return
        }

        val ff = dst
        val fapk = apk
        InstallLog.add(ctx, "recv", fname + " · " + got + " B"
            + (if (chunked) " (chunked)" else " (len=$len)"))
        main.post {
            listener?.onFile(ff, fname, fapk)
        }
        sendJson(out, 200, "{\"ok\":true,\"name\":\"" + jsonEscape(fname) + "\",\"bytes\":" + got + "}")
    }

    /**
     * 讀 Transfer-Encoding: chunked 的 body 並寫入 fo（v9.1）。
     *
     * @return 成功時為已寫入位元數；中途斷開時回傳負數（絕對值為已收到位元數）
     */
    private fun copyChunked(`in`: InputStream, fo: OutputStream, buf: ByteArray): Long {
        var total = 0L
        while (true) {
            var line = readLine(`in`, 128) ?: return -total
            val semi = line.indexOf(';')
            if (semi >= 0) line = line.substring(0, semi)
            line = line.trim()
            if (line.isEmpty()) continue
            val size: Long
            try {
                size = line.toLong(16)
            } catch (t: Throwable) {
                return -total
            }
            if (size == 0L) {
                // 尾部的 trailer 段，讀到空行為止
                while (true) {
                    val tail = readLine(`in`, 8192)
                    if (tail == null || tail.isEmpty()) break
                }
                return total
            }
            if (total + size > MAX_BYTES) {
                // 超過上限：照樣讀完（否則客戶端只見到斷線，未知是太大）
                var drop = size
                while (drop > 0) {
                    val r = `in`.read(buf, 0, Math.min(buf.size.toLong(), drop).toInt())
                    if (r < 0) return -(total + (size - drop))
                    drop -= r
                }
                total += size
                readLine(`in`, 8)
                continue
            }
            var left = size
            while (left > 0) {
                val r = `in`.read(buf, 0, Math.min(buf.size.toLong(), left).toInt())
                if (r < 0) return -(total + (size - left))
                fo.write(buf, 0, r)
                left -= r
                total += r
            }
            readLine(`in`, 8) // 每塊之後的 CRLF
        }
    }

    // ------------------------------------------------------------------ v9.8 遠端下載／管理

    /** v9.8：電視自己去抓手機貼過來的那條連結，抓完照正常流程送安裝。 */
    private fun startFetch(url: String, l: Listener?) {
        val t = Thread({
            var c: HttpURLConnection? = null
            var fo: FileOutputStream? = null
            var dst: File? = null
            try {
                val dir = apkDir()
                if (dir == null) {
                    InstallLog.add(ctx, "fetch", "沒有可寫入目錄")
                    return@Thread
                }
                c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 20000
                c.readTimeout = 60000
                c.instanceFollowRedirects = true
                c.setRequestProperty("User-Agent", "AppManagerTV/9.8")
                val code = c.responseCode
                if (code / 100 != 2) {
                    InstallLog.add(ctx, "fetch", "HTTP $code · $url")
                    return@Thread
                }
                val name = apkName(url, c.getHeaderField("Content-Disposition"))
                val hint = c.contentLengthLong
                postInfo(l, "receiving:$name")
                InstallLog.add(ctx, "fetch",
                    "下載 $name · " + (if (hint > 0) "$hint B" else "未報大小"))
                dst = File(dir, uniqueApk(dir, name))
                fo = FileOutputStream(dst)
                val input = c.inputStream
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_BYTES) throw Exception("too-large")
                    fo.write(buf, 0, n)
                }
                fo.flush()
                fo.close()
                fo = null
                input.close()
                if (hint > 0 && total != hint) {
                    InstallLog.add(ctx, "fetch", "大小不符：收到 $total B ≠ 報 $hint B")
                }
                val ff = dst
                val fname = name
                InstallLog.add(ctx, "fetch", "下載完成 $fname · $total B")
                main.post {
                    listener?.onFile(ff, fname, true)
                }
            } catch (t2: Throwable) {
                InstallLog.add(ctx, "fetch", "失敗：" + t2.javaClass.simpleName
                    + (if (t2.message == null) "" else " · " + t2.message))
                try {
                    if (dst != null && dst!!.exists() && dst!!.length() == 0L) dst!!.delete()
                } catch (ignored: Throwable) { }
            } finally {
                try { fo?.close() } catch (ignored: Throwable) { }
                try { c?.disconnect() } catch (ignored: Throwable) { }
                postInfo(l, "idle")
            }
        }, "push-fetch")
        t.isDaemon = true
        t.start()
    }

    /** 收檔／下載共用的落地目錄：externalFilesDir/apk（不行得就退 cache）。 */
    private fun apkDir(): File? {
        var dir: File? = ctx.getExternalFilesDir(null)
        dir = if (dir != null) File(dir, "apk") else File(ctx.cacheDir, "push")
        if (!dir.isDirectory && !dir.mkdirs()) return null
        return dir
    }

    private fun postInfo(l: Listener?, s: String?) {
        if (l == null) return
        main.post { l.onInfo(s) }
    }

    private fun postFail(l: Listener?, why: String) {
        main.post { l?.onFail(why) }
    }

    // ------------------------------------------------------------------ HTTP 收發

    private fun page(title: String, h1: String, body: String, active: String = "push"): String {
        val css = """
:root{color-scheme:dark;--bg:#070b11;--bg2:#0b131b;--panel:rgba(18,27,38,.84);--stroke:rgba(255,255,255,.09);--stroke2:rgba(255,255,255,.15);--text:#eef4f8;--muted:#97a8ba;--dim:#68798b;--accent:#5be3c2;--accent2:#74b9ff;--accent-ink:#05131a;--warn:#ffc46b;--danger:#ff7d6e;--radius:22px}
*{box-sizing:border-box}
html{-webkit-text-size-adjust:100%}
body{margin:0;min-height:100vh;padding:calc(18px + env(safe-area-inset-top)) 16px calc(34px + env(safe-area-inset-bottom));background:radial-gradient(900px 520px at 12% -8%,rgba(91,227,194,.16),transparent 60%),radial-gradient(820px 520px at 105% 0%,rgba(116,185,255,.16),transparent 58%),linear-gradient(180deg,var(--bg2),var(--bg) 62%);color:var(--text);font:15px/1.62 -apple-system,BlinkMacSystemFont,'SF Pro Text','Segoe UI',Roboto,'PingFang TC','Noto Sans TC','Microsoft JhengHei',sans-serif;-webkit-font-smoothing:antialiased}
body:before{content:"";position:fixed;inset:0;pointer-events:none;background-image:radial-gradient(rgba(255,255,255,.05) 1px,transparent 1px);background-size:26px 26px;-webkit-mask-image:linear-gradient(to bottom,rgba(0,0,0,.55),transparent 60%);mask-image:linear-gradient(to bottom,rgba(0,0,0,.55),transparent 60%);opacity:.35}
a{color:var(--accent);text-decoration:none}
button,input{font:inherit}
button{-webkit-tap-highlight-color:transparent}
.wrap{max-width:760px;margin:0 auto;position:relative}
.topbar{display:flex;align-items:center;gap:12px;padding:6px 2px 18px}
.logo{width:44px;height:44px;border-radius:14px;display:grid;place-items:center;background:linear-gradient(145deg,rgba(91,227,194,.26),rgba(116,185,255,.16));border:1px solid rgba(91,227,194,.38);box-shadow:0 8px 24px rgba(0,0,0,.35),inset 0 1px 0 rgba(255,255,255,.18);color:var(--accent);flex:0 0 auto}
.logo svg{width:24px;height:24px}
.brand{min-width:0;flex:1}
.brand b{display:block;font-size:16px;letter-spacing:.3px;font-weight:700}
.brand span{display:block;color:var(--muted);font-size:12px;margin-top:1px;letter-spacing:.4px}
.live{display:inline-flex;align-items:center;gap:7px;padding:7px 11px;border-radius:999px;background:rgba(91,227,194,.09);border:1px solid rgba(91,227,194,.22);color:var(--accent);font-size:12px;font-weight:600;white-space:nowrap}
.live i{width:7px;height:7px;border-radius:50%;background:var(--accent);box-shadow:0 0 0 0 rgba(91,227,194,.5);animation:pulse 2s infinite}
@keyframes pulse{70%{box-shadow:0 0 0 7px rgba(91,227,194,0)}100%{box-shadow:0 0 0 0 rgba(91,227,194,0)}}
.hero{padding:8px 4px 20px}
.eyebrow{display:inline-flex;align-items:center;gap:7px;font-size:11px;letter-spacing:1.4px;text-transform:uppercase;color:var(--accent);font-weight:700;margin-bottom:9px}
.eyebrow:before{content:"";width:16px;height:1.5px;background:var(--accent);border-radius:2px}
h1{font-size:clamp(27px,6vw,36px);line-height:1.18;letter-spacing:-.4px;margin:0 0 8px;font-weight:750;color:#f4fbff}
@supports ((-webkit-background-clip:text) or (background-clip:text)){h1{background:linear-gradient(105deg,#fff 10%,#cfe9ff 58%,#8cebd5);-webkit-background-clip:text;background-clip:text;color:transparent;-webkit-text-fill-color:transparent}}
.sub{color:var(--muted);font-size:14px;margin:0;max-width:540px}
.tabs{display:grid;grid-template-columns:repeat(3,1fr);gap:6px;padding:6px;border:1px solid var(--stroke);border-radius:18px;background:rgba(10,17,25,.78);backdrop-filter:blur(18px);-webkit-backdrop-filter:blur(18px);margin:0 0 18px;position:sticky;top:calc(8px + env(safe-area-inset-top));z-index:20;box-shadow:0 10px 30px rgba(0,0,0,.22)}
.tab{display:flex;align-items:center;justify-content:center;gap:6px;padding:11px 6px;border-radius:13px;color:var(--muted);font-size:13px;font-weight:600;transition:.18s ease;border:1px solid transparent;white-space:nowrap}
.tab svg{width:17px;height:17px;flex:0 0 auto}
.tab:hover{color:var(--text);background:rgba(255,255,255,.04)}
.tab.on{color:var(--accent-ink);background:linear-gradient(135deg,#8bf1dc,#5be3c2 46%,#74b9ff);border-color:rgba(255,255,255,.28);box-shadow:0 8px 22px rgba(91,227,194,.22)}
.card{background:linear-gradient(180deg,rgba(24,36,50,.82),rgba(14,22,32,.86));border:1px solid var(--stroke);border-radius:var(--radius);padding:18px;margin:0 0 14px;box-shadow:0 14px 36px rgba(0,0,0,.22),inset 0 1px 0 rgba(255,255,255,.04);backdrop-filter:blur(14px);-webkit-backdrop-filter:blur(14px)}
.card-title{display:flex;align-items:center;justify-content:space-between;gap:10px;margin:0 0 12px}
.card-title h2{font-size:16px;margin:0;font-weight:700;letter-spacing:.1px}
.card-title span{font-size:12px;color:var(--dim)}
.card-title .spinner{width:12px;height:12px;border-width:1.5px;margin-right:5px}
.drop{display:flex;flex-direction:column;align-items:center;justify-content:center;gap:7px;padding:28px 16px;border:1.5px dashed rgba(91,227,194,.36);border-radius:18px;background:radial-gradient(circle at 50% 0,rgba(91,227,194,.09),transparent 70%);color:var(--text);text-align:center;cursor:pointer;transition:.2s ease;user-select:none;-webkit-user-select:none}
.drop:hover,.drop.hot{border-color:var(--accent);background:rgba(91,227,194,.09);transform:translateY(-1px)}
.drop .di{width:48px;height:48px;border-radius:16px;display:grid;place-items:center;background:rgba(91,227,194,.12);color:var(--accent);margin-bottom:2px}
.drop .di svg{width:24px;height:24px}
.drop b{font-size:16px}
.drop small{color:var(--muted);font-size:12.5px}
.drop.has{border-style:solid;border-color:rgba(91,227,194,.55)}
input[type=file]{display:none}
.field{width:100%;box-sizing:border-box;padding:14px 15px;border-radius:14px;border:1px solid var(--stroke);background:rgba(5,10,16,.68);color:var(--text);font-size:16px;outline:none;transition:.18s}
.field::placeholder{color:#617385}
.field:focus{border-color:rgba(91,227,194,.65);box-shadow:0 0 0 3px rgba(91,227,194,.12);background:rgba(5,10,16,.9)}
.btn{display:inline-flex;align-items:center;justify-content:center;gap:8px;width:100%;min-height:52px;margin-top:14px;padding:13px 18px;border:0;border-radius:15px;background:linear-gradient(135deg,#8bf1dc,#5be3c2 46%,#74b9ff);color:var(--accent-ink);font-size:16px;font-weight:750;cursor:pointer;transition:.18s ease;box-shadow:0 10px 24px rgba(91,227,194,.18)}
.btn:hover{filter:brightness(1.04);transform:translateY(-1px)}
.btn:active{transform:scale(.985)}
.btn:disabled{background:rgba(255,255,255,.07);color:#667889;box-shadow:none;cursor:not-allowed;transform:none;filter:none}
.btn svg{width:18px;height:18px}
.btn.ghost{background:rgba(255,255,255,.05);color:var(--text);border:1px solid var(--stroke2);box-shadow:none;font-weight:650}
.btn.small{width:auto;min-height:38px;margin:0;padding:8px 14px;font-size:13px;border-radius:11px}
.btn.danger{background:rgba(255,125,110,.11);color:#ff9d91;border:1px solid rgba(255,125,110,.24);box-shadow:none;font-weight:650}
.btn.ok{background:rgba(91,227,194,.12);color:var(--accent);border:1px solid rgba(91,227,194,.25);box-shadow:none;font-weight:650}
.filelist{display:none;margin-top:12px;border:1px solid var(--stroke);border-radius:15px;overflow:hidden;background:rgba(5,10,16,.45)}
.filelist.on{display:block}
.fitem{display:flex;align-items:center;gap:10px;padding:10px 12px;border-bottom:1px solid rgba(255,255,255,.055);font-size:13px}
.fitem:last-child{border-bottom:0}
.fitem .ext{flex:0 0 auto;min-width:42px;text-align:center;padding:4px 7px;border-radius:9px;background:rgba(91,227,194,.12);color:var(--accent);font-size:10.5px;font-weight:800;letter-spacing:.4px}
.fitem .fn{flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.fitem .fs{color:var(--dim);font-size:11.5px;white-space:nowrap}
.progress{display:none;margin-top:14px}
.progress.on{display:block}
.ptrack{height:9px;border-radius:999px;background:rgba(255,255,255,.08);overflow:hidden}
.pfill{height:100%;width:0%;border-radius:999px;background:linear-gradient(90deg,#5be3c2,#74b9ff);transition:width .12s linear;box-shadow:0 0 14px rgba(91,227,194,.45)}
.pmeta{display:flex;justify-content:space-between;gap:10px;margin-top:8px;color:var(--muted);font-size:12px}
.pmeta b{color:var(--text);font-weight:600;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.hint{color:var(--muted);font-size:12.5px;margin:10px 0 0;line-height:1.55}
.hint.err{color:#ff9d91}
.hint.ok{color:var(--accent)}
.feed{display:flex;flex-direction:column;gap:8px}
.feed:empty:before{content:"尚未推送檔案，上傳完成後會在此顯示結果。";color:var(--dim);font-size:12.5px}
.item{display:flex;align-items:flex-start;gap:9px;padding:10px 12px;border-radius:12px;background:rgba(255,255,255,.035);border:1px solid rgba(255,255,255,.055);font-size:13px;line-height:1.45;word-break:break-word}
.item:before{content:"";width:7px;height:7px;margin-top:6px;border-radius:50%;background:var(--dim);flex:0 0 auto}
.item.ok{color:#c9f8ec;border-color:rgba(91,227,194,.18);background:rgba(91,227,194,.07)}
.item.ok:before{background:var(--accent);box-shadow:0 0 8px rgba(91,227,194,.55)}
.item.bad{color:#ffc2ba;border-color:rgba(255,125,110,.2);background:rgba(255,125,110,.07)}
.item.bad:before{background:var(--danger)}
.item.dim{color:var(--muted)}
.quick{display:grid;grid-template-columns:repeat(2,1fr);gap:10px;margin:0 0 14px}
.quick a{display:flex;flex-direction:column;gap:6px;padding:15px;border-radius:18px;background:linear-gradient(160deg,rgba(255,255,255,.065),rgba(255,255,255,.025));border:1px solid var(--stroke);color:var(--text);transition:.18s}
.quick a:hover{border-color:rgba(91,227,194,.38);transform:translateY(-1px);background:rgba(91,227,194,.07)}
.quick .qi{width:34px;height:34px;border-radius:11px;display:grid;place-items:center;background:rgba(91,227,194,.12);color:var(--accent);margin-bottom:3px}
.quick .qi svg{width:18px;height:18px}
.quick b{font-size:14px;font-weight:700}
.quick span{font-size:11.5px;color:var(--muted);line-height:1.45}
.terminal{margin:0;padding:13px 14px;border-radius:14px;border:1px solid rgba(255,255,255,.07);background:rgba(3,7,12,.72);color:#b8cbd8;font:12.5px/1.65 ui-monospace,SFMono-Regular,Menlo,Consolas,'Noto Sans Mono',monospace;white-space:pre-wrap;word-break:break-all;min-height:76px;max-height:220px;overflow:auto}
.terminal:empty:before{content:"等候電視端狀態…";color:#506475}
.toolbar{display:flex;gap:10px;align-items:center;margin-bottom:12px}
.search{position:relative;flex:1;min-width:0}
.search svg{position:absolute;left:14px;top:50%;transform:translateY(-50%);width:17px;height:17px;color:var(--dim);pointer-events:none}
.search .field{padding-left:40px}
.chips{display:flex;gap:8px;flex-wrap:wrap;margin:0 0 12px}
.chip{padding:7px 12px;border-radius:999px;border:1px solid var(--stroke);background:rgba(255,255,255,.03);color:var(--muted);font-size:12.5px;font-weight:600;cursor:pointer;transition:.15s}
.chip.on{color:var(--accent-ink);background:linear-gradient(135deg,#8bf1dc,#5be3c2 50%,#74b9ff);border-color:transparent}
.applist{display:flex;flex-direction:column;gap:10px;margin-bottom:8px}
.app{display:flex;gap:12px;padding:14px;border-radius:17px;background:linear-gradient(180deg,rgba(23,35,49,.78),rgba(13,20,29,.82));border:1px solid var(--stroke);box-shadow:0 8px 20px rgba(0,0,0,.14)}
.app .ai{width:42px;height:42px;border-radius:13px;flex:0 0 auto;display:grid;place-items:center;background:linear-gradient(145deg,rgba(91,227,194,.18),rgba(116,185,255,.12));border:1px solid rgba(91,227,194,.2);color:var(--accent);font-weight:800;font-size:17px;text-transform:uppercase}
.app .ab{flex:1;min-width:0}
.app .an{display:flex;align-items:center;gap:7px;flex-wrap:wrap;font-size:14.5px;font-weight:700;line-height:1.3}
.badge{display:inline-flex;align-items:center;padding:2px 7px;border-radius:6px;font-size:10px;font-weight:700;letter-spacing:.2px;background:rgba(255,255,255,.07);color:var(--muted);border:1px solid rgba(255,255,255,.06)}
.badge.sys{background:rgba(116,185,255,.1);color:#9ed3ff;border-color:rgba(116,185,255,.18)}
.badge.off{background:rgba(255,125,110,.1);color:#ff9d91;border-color:rgba(255,125,110,.18)}
.app .ap{font-size:11.5px;color:var(--dim);margin-top:2px;word-break:break-all;font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace}
.app .am{font-size:11.5px;color:var(--muted);margin-top:4px}
.app .aa{display:flex;gap:7px;flex-wrap:wrap;margin-top:10px}
.empty{padding:30px 14px;text-align:center;color:var(--muted);font-size:13px;line-height:1.65}
.empty .ei{width:46px;height:46px;margin:0 auto 9px;border-radius:15px;display:grid;place-items:center;background:rgba(255,255,255,.05);color:var(--dim)}
.empty .ei svg{width:22px;height:22px}
.share-card{display:flex;align-items:center;gap:12px;padding:14px;border-radius:17px;background:linear-gradient(180deg,rgba(23,35,49,.78),rgba(13,20,29,.82));border:1px solid var(--stroke);color:var(--text);transition:.18s;margin-bottom:10px}
.share-card:hover{border-color:rgba(91,227,194,.35);transform:translateY(-1px)}
.share-card .ft{width:44px;height:44px;border-radius:13px;display:grid;place-items:center;flex:0 0 auto;font-size:10px;font-weight:800;letter-spacing:.3px;background:rgba(91,227,194,.12);color:var(--accent);border:1px solid rgba(91,227,194,.18)}
.share-card .fb{flex:1;min-width:0}
.share-card .fn{font-size:14px;font-weight:700;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.share-card .fm{font-size:11.5px;color:var(--muted);margin-top:3px}
.share-card .dl{width:34px;height:34px;border-radius:11px;display:grid;place-items:center;background:rgba(255,255,255,.05);color:var(--accent);flex:0 0 auto}
.share-card .dl svg{width:17px;height:17px}
.toast{position:fixed;left:50%;bottom:calc(20px + env(safe-area-inset-bottom));transform:translate(-50%,16px);max-width:calc(100vw - 32px);padding:10px 15px;border-radius:12px;background:rgba(13,22,31,.96);border:1px solid var(--stroke2);color:var(--text);font-size:13px;box-shadow:0 14px 36px rgba(0,0,0,.45);opacity:0;pointer-events:none;transition:.22s;z-index:60;text-align:center}
.toast.on{opacity:1;transform:translate(-50%,0)}
.spinner{width:18px;height:18px;border:2px solid rgba(255,255,255,.14);border-top-color:var(--accent);border-radius:50%;animation:spin .8s linear infinite;display:inline-block;vertical-align:middle;margin-right:7px}
@keyframes spin{to{transform:rotate(360deg)}}
.error{text-align:center;padding:28px 10px 10px}
.error .ei{width:58px;height:58px;margin:0 auto 14px;border-radius:19px;display:grid;place-items:center;background:rgba(255,125,110,.1);color:var(--danger);border:1px solid rgba(255,125,110,.22)}
.error .ei svg{width:28px;height:28px}
.error h2{margin:0 0 6px;font-size:19px}
.error p{margin:0;color:var(--muted);font-size:13px}
@media(max-width:420px){body{padding-left:12px;padding-right:12px}.card{padding:15px;border-radius:19px}.tab{font-size:12px;gap:5px;padding:10px 4px}.tab svg{width:15px;height:15px}.quick{grid-template-columns:1fr}.topbar{gap:10px}.brand span{font-size:11px}}
@media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
""".trimIndent()
        val icLogo = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="5" width="18" height="13" rx="3"/><path d="M8 21h8"/><path d="M12 18v3"/><path d="m8.5 9.5 2 2-2 2"/><path d="m13 13.5 4-4"/></svg>"""
        val icPush = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M12 16V4"/><path d="m7 9 5-5 5 5"/><path d="M4 16v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/></svg>"""
        val icApps = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="7" height="7" rx="2"/><rect x="14" y="4" width="7" height="7" rx="2"/><rect x="3" y="13" width="7" height="7" rx="2"/><rect x="14" y="13" width="7" height="7" rx="2"/></svg>"""
        val icShare = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"/><path d="M12 11v5"/><path d="m9.5 14 2.5 2.5L14.5 14"/></svg>"""
        val icUpload = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M12 16V4"/><path d="m7 9 5-5 5 5"/><path d="M5 20h14"/></svg>"""
        val icSearch = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-4-4"/></svg>"""
        val icDownload = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v11"/><path d="m7.5 11 4.5 4.5 4.5-4.5"/><path d="M5 20h14"/></svg>"""
        val icFolder = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"/></svg>"""
        val icAlert = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 8v5"/><path d="M12 16.5h.01"/></svg>"""
        val nav = if (active.isEmpty()) "" else
            "<nav class=\"tabs\" aria-label=\"功能切換\">" +
                "<a class=\"tab" + (if (active == "push") " on" else "") + "\" data-tab=\"push\" href=\"#\">" + icPush + "<span>推送</span></a>" +
                "<a class=\"tab" + (if (active == "manage") " on" else "") + "\" data-tab=\"manage\" href=\"#\">" + icApps + "<span>應用</span></a>" +
                "<a class=\"tab" + (if (active == "share") " on" else "") + "\" data-tab=\"share\" href=\"#\">" + icShare + "<span>領取</span></a>" +
                "</nav>"
        val sharedJs = """
(function(){
  window.toast=function(m){
    var t=document.getElementById('toast');
    if(!t)return;
    t.textContent=m;t.className='toast on';
    clearTimeout(window._tt);
    window._tt=setTimeout(function(){t.className='toast';},2200);
  };
  var p=location.pathname;
  if(p.length>1&&p.charAt(p.length-1)==='/')p=p.substring(0,p.length-1);
  if(p.length>=7&&p.substring(p.length-7)==='/manage')p=p.substring(0,p.length-7);
  else if(p.length>=6&&p.substring(p.length-6)==='/share')p=p.substring(0,p.length-6);
  var links=document.querySelectorAll('[data-tab]');
  for(var i=0;i<links.length;i++){
    var t=links[i].getAttribute('data-tab');
    links[i].setAttribute('href',t==='push'?(p+'/'):(p+'/'+t));
  }
})();
""".trimIndent()
        val html = "<!doctype html><html lang=" + (if (Lang.isHans(ctx)) "zh-Hans" else "zh-Hant") +
            "><head><meta charset=utf-8>" +
            "<meta name=viewport content='width=device-width,initial-scale=1,viewport-fit=cover'>" +
            "<meta name=theme-color content='#070b11'><meta name=color-scheme content='dark'>" +
            "<title>$title · 應用管家 TV</title><style>$css</style></head><body><div class=wrap>" +
            "<header class=topbar><div class=logo>$icLogo</div>" +
            "<div class=brand><b>應用管家 TV</b><span>局域網傳輸中心</span></div>" +
            "<div class=live><i></i>已連線</div></header>" +
            "<section class=hero><div class=eyebrow>APP MANAGER TV</div><h1>$h1</h1>" +
            "<p class=sub>在同一 Wi-Fi 下，以手機瀏覽器傳輸檔案、管理電視應用及領取電視檔案。</p></section>" +
            nav + body +
            "<div id=toast class=toast role=status aria-live=polite></div></div>" +
            "<script>$sharedJs</script></body></html>"
        // v9.9.1：手機頁的文案寫死在這支程式裡，沒有進資源檔；簡體模式在這裡統一轉一次
        return if (Lang.isHans(ctx)) Hans.of(html) else html
    }

    private fun uploadForm(): String {
        return """<div class="card">""" +
            """<div class="card-title"><h2>推送檔案到電視</h2><span>APK / 圖片</span></div>""" +
            """<label class="drop" id="pick" for="f">""" +
            """<div class="di">""" + icUploadInline() + """</div>""" +
            """<b id="pickTitle">輕按選擇 APK 或圖片</b>""" +
            """<small>可一次選取多個檔案 · 單檔上限 300 MB</small></label>""" +
            """<input id="f" type="file" multiple accept=".apk,image/*">""" +
            """<div class="filelist" id="fl"></div>""" +
            """<button class="btn" id="go" disabled>開始上傳</button>""" +
            """<div class="progress" id="pw"><div class="ptrack"><div class="pfill" id="pf"></div></div>""" +
            """<div class="pmeta"><b id="pname">準備中…</b><span id="ppc">0%</span></div></div>""" +
            """<p class="hint" id="h">手機須與電視連接同一 Wi-Fi。上傳完成後，電視會自動開啟安裝器。</p>""" +
            """<div class="feed" id="log" style="margin-top:14px"></div>""" +
            """</div>""" +
            """<div class="quick">""" +
            """<a data-tab="manage" href="#"><div class="qi">""" + icAppsInline() + """</div><b>管理電視應用</b>""" +
            """<span>開啟、停止或卸載電視上的應用</span></a>""" +
            """<a data-tab="share" href="#"><div class="qi">""" + icShareInline() + """</div><b>領取電視檔案</b>""" +
            """<span>下載電視匯出的報告、備份與截圖</span></a></div>""" +
            """<div class="card"><div class="card-title"><h2>由電視下載連結</h2><span>免手機上傳</span></div>""" +
            """<p class="hint" style="margin:0 0 10px">貼上 APK 下載連結，由電視自行下載並安裝；電視沒有瀏覽器亦可使用。</p>""" +
            """<input class="field" id="u" type="url" inputmode="url" autocomplete="off" placeholder="https://example.com/app.apk">""" +
            """<button class="btn ghost" id="gu">電視下載並安裝</button><p class="hint" id="hu"></p></div>""" +
            """<div class="card"><div class="card-title"><h2>電視端狀態</h2><span id="stState"><i class="spinner"></i>自動更新</span></div>""" +
            """<pre class="terminal" id="st"></pre></div>""" +
            """<script>""" +
            """var B=location.pathname.replace(/\/$/,'');""" +
            """var f=document.getElementById('f'),go=document.getElementById('go'),""" +
            """pick=document.getElementById('pick'),pickTitle=document.getElementById('pickTitle'),""" +
            """fl=document.getElementById('fl'),pw=document.getElementById('pw'),pf=document.getElementById('pf'),""" +
            """pname=document.getElementById('pname'),ppc=document.getElementById('ppc'),""" +
            """h=document.getElementById('h'),lg=document.getElementById('log'),st=document.getElementById('st'),""" +
            """stState=document.getElementById('stState'),files=[];""" +
            """function esc(s){return String(s).replace(/[&<>"]/g,function(c){""" +
            """return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c];});}""" +
            """function sz(b){return b>1073741824?(b/1073741824).toFixed(1)+' GB':""" +
            """b>1048576?(b/1048576).toFixed(1)+' MB':b>1024?(b/1024).toFixed(0)+' KB':Math.round(b)+' B';}""" +
            """function ext(n){var a=String(n||'').split('.');return a.length>1?a.pop().slice(0,4).toUpperCase():'FILE';}""" +
            """function renderFiles(){fl.innerHTML='';if(!files.length){fl.className='filelist';""" +
            """pick.className='drop';pickTitle.textContent='輕按選擇 APK 或圖片';go.disabled=true;return;}""" +
            """fl.className='filelist on';pick.className='drop has';""" +
            """pickTitle.textContent='已選 '+files.length+' 個檔案';go.disabled=false;""" +
            """files.forEach(function(x){var d=document.createElement('div');d.className='fitem';""" +
            """d.innerHTML='<span class="ext">'+esc(ext(x.name))+'</span><span class="fn">'+esc(x.name)+""" +
            """'</span><span class="fs">'+sz(x.size)+'</span>';fl.appendChild(d);});}""" +
            """f.onchange=function(){files=Array.prototype.slice.call(f.files||[]);f.value='';renderFiles();};""" +
            """['dragenter','dragover'].forEach(function(n){pick.addEventListener(n,function(e){e.preventDefault();pick.className='drop hot';});});""" +
            """['dragleave','drop'].forEach(function(n){pick.addEventListener(n,function(e){e.preventDefault();pick.className='drop';});});""" +
            """pick.addEventListener('drop',function(e){if(e.dataTransfer&&e.dataTransfer.files&&e.dataTransfer.files.length){""" +
            """files=Array.prototype.slice.call(e.dataTransfer.files);renderFiles();}});""" +
            """function add(t,c){var d=document.createElement('div');d.className='item '+c;d.textContent=t;lg.appendChild(d);}""" +
            """function why(x){var t='';try{t=(JSON.parse(x.responseText)||{}).err||'';}catch(e){t='';}""" +
            """if(x.status===413||t==='too-large')return '檔案太大（上限 300 MB）';""" +
            """if(t==='no-name')return '未收到檔案名稱，請使用頁面上方的按鈕選擇檔案';""" +
            """if(t==='unsupported')return '只收 APK 或圖片';""" +
            """if(t==='short')return '傳輸中斷，檔案不完整，請重新傳輸';""" +
            """if(t==='no-length')return '手機未提供檔案大小，請改用 Chrome／Safari 重試';""" +
            """if(t==='bad-url')return '連結不正確，須以 http:// 或 https:// 開頭';""" +
            """if(x.status===403)return '連結已失效，請在電視上重新掃碼';""" +
            """return 'HTTP '+x.status;}""" +
            """function poll(){if(document.hidden)return;var r=new XMLHttpRequest();r.open('GET',B+'/status');r.timeout=6000;""" +
            """r.onload=function(){try{var j=JSON.parse(r.responseText);if(j&&typeof j.log==='string'&&j.log){st.textContent=j.log;""" +
            """st.scrollTop=st.scrollHeight;}stState.innerHTML='自動更新';}catch(e){}};""" +
            """r.onerror=function(){stState.innerHTML='等待電視回應';};try{r.send();}catch(e){}}""" +
            """poll();setInterval(poll,2500);""" +
            """var u=document.getElementById('u'),gu=document.getElementById('gu'),hu=document.getElementById('hu');""" +
            """gu.onclick=function(){var v=u.value.trim();if(!/^https?:\/\//i.test(v)){hu.className='hint err';""" +
            """hu.textContent='連結須以 http:// 或 https:// 開頭';return;}gu.disabled=true;hu.className='hint';""" +
            """hu.textContent='正在通知電視…';var x=new XMLHttpRequest();x.open('POST',B+'/fetch');""" +
            """x.setRequestHeader('Content-Type','text/plain');x.onload=function(){""" +
            """if(x.status===200){hu.className='hint ok';hu.textContent='已通知電視下載，下方狀態欄會顯示進度';""" +
            """add('… 電視開始下載連結','dim');setTimeout(poll,800);}""" +
            """else{hu.className='hint err';hu.textContent='電視未收到回應（HTTP '+x.status+'）';}gu.disabled=false;};""" +
            """x.onerror=function(){hu.className='hint err';hu.textContent='連線中斷，請確認電視仍在推送頁';gu.disabled=false;};x.send(v);};""" +
            """go.onclick=function(){if(!files.length)return;go.disabled=true;go.textContent='上傳中…';""" +
            """pw.className='progress on';pf.style.width='0%';ppc.textContent='0%';var list=files.slice();var i=0;""" +
            """(function next(){if(i>=list.length){go.disabled=false;go.textContent='開始上傳';pw.className='progress';""" +
            """h.className='hint ok';h.textContent='全部完成。可再次選擇檔案。';""" +
            """setTimeout(function(){h.className='hint';""" +
            """h.textContent='手機須與電視連接同一 Wi-Fi。上傳完成後，電視會自動開啟安裝器。';},5000);""" +
            """files=[];renderFiles();return;}var file=list[i++];pname.textContent=file.name;""" +
            """ppc.textContent='0%';pf.style.width='0%';var x=new XMLHttpRequest();x.open('POST',B+'/up');""" +
            """x.setRequestHeader('X-File-Name',encodeURIComponent(file.name));""" +
            """x.setRequestHeader('Content-Type','application/octet-stream');""" +
            """x.upload.onprogress=function(e){if(e.lengthComputable){var pc=Math.round(e.loaded*100/e.total);""" +
            """pf.style.width=pc+'%';ppc.textContent=pc+'%';pname.textContent=file.name;}};""" +
            """x.onload=function(){var ok=x.status===200;add((ok?'✓ ':'✗ ')+file.name+(ok?' 已送到電視':' · '+why(x)),ok?'ok':'bad');""" +
            """if(ok)setTimeout(poll,700);next();};""" +
            """x.onerror=function(){if(!file._r){file._r=1;add('… '+file.name+' 連線中斷，自動重試一次','dim');""" +
            """i--;setTimeout(next,800);return;}add('✗ '+file.name+' · 連線中斷（重試後仍失敗，請確認電視仍在推送頁、手機連接同一 Wi-Fi）','bad');next();};""" +
            """x.send(file);})()};""" +
            """</script>"""
    }

    private fun icUploadInline(): String =
        """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M12 16V4"/><path d="m7 9 5-5 5 5"/><path d="M5 20h14"/></svg>"""

    private fun icAppsInline(): String =
        """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="7" height="7" rx="2"/><rect x="14" y="4" width="7" height="7" rx="2"/><rect x="3" y="13" width="7" height="7" rx="2"/><rect x="14" y="13" width="7" height="7" rx="2"/></svg>"""

    private fun icShareInline(): String =
        """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"/><path d="M12 11v5"/><path d="m9.5 14 2.5 2.5L14.5 14"/></svg>"""

    /**
     * v9.8：手機端「管理電視上的應用」頁。純瀏覽器，不裝 App、不開 ADB。
     * 只做三件普通權限下真做得到的事：打開、強制停止、卸載（系統自己顯示確認框）。
     * 停用／清除資料這些要系統權限的，一律不假裝做得到。
     * v9.9.57：介面重新設計為卡片清單，加入搜尋、篩選、載入狀態與操作提示。
     */
    private fun managePage(): String {
        return """<div class="card" style="padding-bottom:14px">""" +
            """<div class="toolbar"><div class="search">""" +
            """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-4-4"/></svg>""" +
            """<input class="field" id="q" type="search" placeholder="搜尋應用名稱或包名" autocomplete="off"></div>""" +
            """<button class="btn ghost small" id="rf">重新整理</button></div>""" +
            """<div class="chips" id="chips">""" +
            """<button class="chip on" data-f="all">全部</button>""" +
            """<button class="chip" data-f="third">第三方</button>""" +
            """<button class="chip" data-f="sys">系統</button></div>""" +
            """<p class="hint" id="cnt" style="margin:0">正在讀取電視應用清單…</p></div>""" +
            """<div class="applist" id="list"><div class="empty"><span class="spinner"></span>正在讀取電視應用清單…</div></div>""" +
            """<div class="card" style="margin-top:6px"><p class="hint" style="margin:0">清單直接讀取電視系統，不經 ADB、不連外網。""" +
            """開啟、停止與卸載均由電視端執行；卸載時電視會顯示系統確認對話框。</p></div>""" +
            """<script>""" +
            """var B=location.pathname.replace(/\/manage$/,'');""" +
            """var list=document.getElementById('list'),q=document.getElementById('q'),""" +
            """cnt=document.getElementById('cnt'),rf=document.getElementById('rf'),""" +
            """chips=document.getElementById('chips'),ALL=[],FILTER='all',LOADED=false;""" +
            """function esc(s){return String(s).replace(/[&<>"]/g,function(c){""" +
            """return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c];});}""" +
            """function sz(b){return b>1073741824?(b/1073741824).toFixed(1)+' GB':""" +
            """b>1048576?(b/1048576).toFixed(0)+' MB':Math.round(b/1024)+' KB';}""" +
            """function btn(t,cls,f){var b=document.createElement('button');b.className='btn small '+cls;""" +
            """b.textContent=t;b.onclick=f;return b;}""" +
            """function act(p,what,b){var old=b.textContent;b.disabled=true;b.textContent='處理中…';""" +
            """var x=new XMLHttpRequest();x.open('POST',B+'/'+what+'?pkg='+encodeURIComponent(p));""" +
            """x.onload=function(){var ok=false;try{ok=!!(JSON.parse(x.responseText)||{}).ok;}catch(e){}""" +
            """if(what==='open')toast(ok?'已通知電視開啟應用':'電視未執行開啟動作');""" +
            """else if(what==='stop')toast(ok?'已通知電視停止應用':'電視未執行停止動作');""" +
            """else{toast(ok?'已通知電視顯示卸載確認':'電視未執行卸載動作');if(ok)setTimeout(load,2500);}""" +
            """b.disabled=false;b.textContent=old;};""" +
            """x.onerror=function(){toast('連線中斷，請確認電視仍在推送頁');b.disabled=false;b.textContent=old;};""" +
            """x.send();}""" +
            """function draw(){var k=(q.value||'').trim().toLowerCase();list.innerHTML='';var n=0;""" +
            """ALL.forEach(function(a){if(FILTER==='sys'&&!a.sys)return;if(FILTER==='third'&&a.sys)return;""" +
            """if(k&&String(a.n||'').toLowerCase().indexOf(k)<0&&String(a.p||'').toLowerCase().indexOf(k)<0)return;n++;""" +
            """var d=document.createElement('div');d.className='app';""" +
            """var initial=String(a.n||'?').trim().charAt(0).toUpperCase()||'?';""" +
            """var badges=(a.sys?'<span class="badge sys">系統預裝</span>':'')+(a.en?'':'<span class="badge off">已停用</span>');""" +
            """d.innerHTML='<div class="ai">'+esc(initial)+'</div><div class="ab"><div class="an">'+esc(a.n)+badges+""" +
            """'</div><div class="ap">'+esc(a.p)+'</div><div class="am">v'+esc(a.v)+' · '+sz(a.s)+'</div><div class="aa"></div></div>';""" +
            """var aa=d.querySelector('.aa');var bo=btn('打開','ok',function(){act(a.p,'open',bo);});aa.appendChild(bo);""" +
            """if(!a.sys){var bs=btn('停止','ghost',function(){act(a.p,'stop',bs);});""" +
            """var bu=btn('卸載','danger',function(){act(a.p,'uninstall',bu);});aa.appendChild(bs);aa.appendChild(bu);}""" +
            """list.appendChild(d);});""" +
            """cnt.textContent='共 '+ALL.length+' 個應用'+(n!==ALL.length?' · 顯示 '+n+' 個':'');""" +
            """if(!n){list.innerHTML='<div class="empty"><div class="ei">""" +
            """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-4-4"/></svg>""" +
            """</div>'+(LOADED?'找不到符合條件的應用。':'清單可能尚未讀取完成，請稍候再試。')+'</div>';}}""" +
            """function load(){LOADED=false;rf.disabled=true;cnt.textContent='正在讀取電視應用清單…';""" +
            """list.innerHTML='<div class="empty"><span class="spinner"></span>正在讀取電視應用清單…</div>';""" +
            """var x=new XMLHttpRequest();x.open('GET',B+'/apps');x.timeout=12000;""" +
            """x.onload=function(){rf.disabled=false;try{var j=JSON.parse(x.responseText);ALL=(j.apps||[]).slice();LOADED=true;draw();}""" +
            """catch(e){cnt.textContent='讀取失敗';list.innerHTML='<div class="empty">讀取失敗，請按「重新整理」重試。</div>';}};""" +
            """x.onerror=function(){rf.disabled=false;cnt.textContent='連線中斷';list.innerHTML='<div class="empty">連線中斷，請確認電視仍在推送頁後重新整理。</div>';};""" +
            """x.ontimeout=x.onerror;try{x.send();}catch(e){x.onerror();}}""" +
            """q.oninput=function(){if(LOADED)draw();};""" +
            """for(var i=0;i<chips.children.length;i++){(function(el){el.onclick=function(){""" +
            """for(var j=0;j<chips.children.length;j++)chips.children[j].className='chip';""" +
            """el.className='chip on';FILTER=el.getAttribute('data-f')||'all';if(LOADED)draw();};""" +
            """})(chips.children[i]);}""" +
            """rf.onclick=load;""" +
            """load();""" +
            """</script>"""
    }

    // ------------------------------------------------------------------ v9.9.33 手機領取

    private fun shareJson(): String {
        val list = listShareFiles(ctx)
        val sb = StringBuilder("{\"ok\":true,\"files\":[")
        for (i in list.indices) {
            val s = list[i]
            if (i > 0) sb.append(',')
            sb.append("{\"k\":\"").append(jsonEscape(s.key))
                .append("\",\"n\":\"").append(jsonEscape(s.name))
                .append("\",\"g\":\"").append(jsonEscape(s.group))
                .append("\",\"s\":").append(s.size).append('}')
        }
        return sb.append("]}").toString()
    }

    private fun serveShareFile(out: OutputStream, key: String) {
        val f = resolveShare(ctx, key)
        if (f == null) {
            send(out, 404, "text/plain; charset=utf-8", "not found".toByteArray(Charsets.UTF_8))
            return
        }
        val name = f.name
        val lower = name.lowercase(Locale.ROOT)
        var type = "application/octet-stream"
        if (lower.endsWith(".apk")) type = "application/vnd.android.package-archive"
        else if (lower.endsWith(".txt")) type = "text/plain; charset=utf-8"
        else if (lower.endsWith(".csv")) type = "text/csv; charset=utf-8"
        else if (lower.endsWith(".json")) type = "application/json; charset=utf-8"
        else if (lower.endsWith(".png")) type = "image/png"
        else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) type = "image/jpeg"
        else if (lower.endsWith(".webp")) type = "image/webp"
        val len = f.length()
        val head = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: $type\r\n" +
            "Content-Length: $len\r\n" +
            "Content-Disposition: attachment; filename=\"" + asciiName(name) + "\"; filename*=UTF-8''" + pctEncode(name) + "\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.UTF_8))
        var `in`: InputStream? = null
        try {
            `in` = BufferedInputStream(FileInputStream(f), 65536)
            val buf = ByteArray(64 * 1024)
            while (true) {
                val r = `in`.read(buf)
                if (r <= 0) break
                out.write(buf, 0, r)
            }
            out.flush()
        } finally {
            try { `in`?.close() } catch (ignored: Throwable) { }
        }
    }

    private fun sharePage(): String {
        return """<div class="card">""" +
            """<div class="card-title"><h2>電視上的可領取檔案</h2>""" +
            """<button class="btn ghost small" id="rf">重新整理</button></div>""" +
            """<p class="hint" id="info" style="margin:0 0 12px">正在讀取檔案清單…</p>""" +
            """<div id="list"><div class="empty"><span class="spinner"></span>讀取中…</div></div>""" +
            """</div>""" +
            """<div class="card"><p class="hint" style="margin:0">檔案由電視端匯出或備份產生，""" +
            """點選檔案即可下載至手機。所有傳輸僅在目前 Wi-Fi 區域網路內進行。</p></div>""" +
            """<script>""" +
            """var B=location.pathname.replace(/\/share$/,'');""" +
            """var list=document.getElementById('list'),info=document.getElementById('info'),""" +
            """rf=document.getElementById('rf');""" +
            """function esc(s){return String(s).replace(/[&<>"]/g,function(c){""" +
            """return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c];});}""" +
            """function sz(b){return b>1073741824?(b/1073741824).toFixed(1)+' GB':""" +
            """b>1048576?(b/1048576).toFixed(1)+' MB':b>1024?(b/1024).toFixed(0)+' KB':b+' B';}""" +
            """function ext(n){var a=String(n||'').split('.');return a.length>1?a.pop().slice(0,4).toUpperCase():'FILE';}""" +
            """function load(){rf.disabled=true;info.textContent='正在讀取檔案清單…';""" +
            """list.innerHTML='<div class="empty"><span class="spinner"></span>讀取中…</div>';""" +
            """var x=new XMLHttpRequest();x.open('GET',B+'/share/list');x.timeout=12000;""" +
            """x.onload=function(){rf.disabled=false;try{var j=JSON.parse(x.responseText);var fs=j.files||[];""" +
            """if(!fs.length){info.textContent='暫時沒有可領取的檔案';""" +
            """list.innerHTML='<div class="empty"><div class="ei">""" +
            """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"/></svg>""" +
            """</div>電視上暫時沒有可領取的檔案。<br>請先在電視端匯出報告或備份應用。</div>';return;}""" +
            """info.textContent='共 '+fs.length+' 個檔案 · 點選即可下載至手機';list.innerHTML='';""" +
            """fs.forEach(function(f){var a=document.createElement('a');a.className='share-card';""" +
            """a.href=B+'/share/file?k='+encodeURIComponent(f.k);""" +
            """a.innerHTML='<div class="ft">'+esc(ext(f.n))+'</div><div class="fb"><div class="fn">'+esc(f.n)+""" +
            """'</div><div class="fm">'+esc(f.g)+' · '+sz(f.s)+'</div></div><div class="dl">""" +
            """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v11"/><path d="m7.5 11 4.5 4.5 4.5-4.5"/><path d="M5 20h14"/></svg>""" +
            """</div>';list.appendChild(a);});}catch(e){info.textContent='讀取失敗';""" +
            """list.innerHTML='<div class="empty">讀取失敗，請按「重新整理」重試。</div>';}};""" +
            """x.onerror=function(){rf.disabled=false;info.textContent='連線中斷';""" +
            """list.innerHTML='<div class="empty">連線中斷，請確認電視仍在推送頁後重新整理。</div>';};""" +
            """x.ontimeout=x.onerror;try{x.send();}catch(e){x.onerror();}}""" +
            """rf.onclick=load;load();""" +
            """</script>"""
    }

    companion object {
        const val PORT_START = 8080
        private const val PORT_TRIES = 20
        private const val MAX_BYTES = 300L * 1024L * 1024L

        /**
         * 同時連線上限。手機瀏覽器開一頁就會先開幾條 preconnect／keep-alive socket 並閒置十幾秒，
         * 名額太細（v9.0 是 4）會令真正那條上傳連線被即時 close，手機端只見到「連線中斷」。
         */
        private const val MAX_CLIENTS = 24

        /** 讀請求行的等待上限；空閒的 preconnect socket 不應該佔住名額太久。 */
        private const val TIMEOUT_HEAD = 12000

        /** 開始收檔案之後放寬，慢速 Wi-Fi 大檔也不會被切。 */
        private const val TIMEOUT_BODY = 120000

        /**
         * 把推送過來的圖片存到 Pictures/AppManagerTV/。
         * API 29 起走 MediaStore（零權限），更早版本寫公共目錄。
         *
         * 不做「設為桌布」：那要 SET_WALLPAPER 權限，而用戶一直要求最少權限，
         * 為一個附帶功能多要一條權限不值得 —— 存好之後用戶自己在系統相簿／設定裡設。
         */
        @JvmStatic
        fun keepImage(ctx: Context, src: File?, name: String?): Boolean {
            if (src == null || !src.isFile) return false
            var n = safeName(name)
            if (n.isEmpty()) n = "pushed.jpg"
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    val v = ContentValues()
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, n)
                    val lower = n.lowercase()
                    val mime = if (lower.endsWith(".png")) "image/png"
                    else if (lower.endsWith(".webp")) "image/webp" else "image/jpeg"
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/AppManagerTV")
                    v.put(MediaStore.MediaColumns.IS_PENDING, 1)
                    val uri: Uri = ctx.contentResolver
                        .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return false
                    var out: OutputStream? = null
                    var `in`: InputStream? = null
                    try {
                        out = ctx.contentResolver.openOutputStream(uri)
                        if (out == null) return false
                        `in` = FileInputStream(src)
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val r = `in`.read(buf)
                            if (r <= 0) break
                            out.write(buf, 0, r)
                        }
                        out.flush()
                        val done = ContentValues()
                        done.put(MediaStore.MediaColumns.IS_PENDING, 0)
                        ctx.contentResolver.update(uri, done, null, null)
                        return true
                    } finally {
                        try { `in`?.close() } catch (ignored: Throwable) { }
                        try { out?.close() } catch (ignored: Throwable) { }
                    }
                }
                val dir = File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_PICTURES), "AppManagerTV")
                if (!dir.isDirectory && !dir.mkdirs()) return false
                val dst = File(dir, n)
                var `in`: InputStream? = null
                var out: OutputStream? = null
                try {
                    `in` = FileInputStream(src)
                    out = FileOutputStream(dst)
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val r = `in`.read(buf)
                        if (r <= 0) break
                        out.write(buf, 0, r)
                    }
                    out.flush()
                    return true
                } finally {
                    try { `in`?.close() } catch (ignored: Throwable) { }
                    try { out?.close() } catch (ignored: Throwable) { }
                }
            } catch (t: Throwable) {
                return false
            }
        }

        /** 由 query 字串取參數（未解 URL 編碼）。 */
        private fun qparam(query: String?, key: String): String {
            if (query == null || query.isEmpty()) return ""
            val kv = query.split("&")
            for (x in kv) {
                val eq = x.indexOf('=')
                val k = if (eq < 0) x else x.substring(0, eq)
                if (k == key) return if (eq < 0) "" else x.substring(eq + 1)
            }
            return ""
        }

        /** 讀一個短短的純文字 body（貼下載連結用），上限 4 KB。 */
        private fun readBodyText(`in`: InputStream, hd: Map<String, String>): String {
            return try {
                var len = -1L
                val cl = hd["content-length"]
                if (cl != null) len = cl.trim().toLong()
                if (len <= 0 || len > 4096) return ""
                val buf = ByteArray(len.toInt())
                var off = 0
                while (off < buf.size) {
                    val r = `in`.read(buf, off, buf.size - off)
                    if (r < 0) break
                    off += r
                }
                var s = String(buf, 0, off, Charsets.UTF_8).trim()
                // 手機如果送 JSON（{"url":"…"}）也接得住
                if (s.startsWith("{")) {
                    val i = s.indexOf("http")
                    if (i >= 0) {
                        s = s.substring(i)
                        val end = s.indexOf('"')
                        if (end > 0) s = s.substring(0, end)
                    }
                }
                s
            } catch (t: Throwable) {
                ""
            }
        }

        /** 由 URL／Content-Disposition 猜一個安全的 .apk 檔名。 */
        private fun apkName(url: String, disposition: String?): String {
            var n = ""
            if (disposition != null) {
                val i = disposition.lowercase().indexOf("filename=")
                if (i >= 0) {
                    n = disposition.substring(i + 9).trim()
                    if (n.startsWith("\"")) {
                        val e = n.indexOf('"', 1)
                        n = if (e > 0) n.substring(1, e) else n.substring(1)
                    }
                    val semi = n.indexOf(';')
                    if (semi > 0) n = n.substring(0, semi)
                }
            }
            if (n.isEmpty()) {
                var p = url
                val qm = p.indexOf('?')
                if (qm >= 0) p = p.substring(0, qm)
                val slash = p.lastIndexOf('/')
                if (slash >= 0) p = p.substring(slash + 1)
                n = urlDecode(p)
            }
            n = safeName(n)
            if (n.isEmpty()) n = "downloaded.apk"
            if (!n.lowercase().endsWith(".apk")) n = "$n.apk"
            return n
        }

        private fun uniqueApk(dir: File, name: String): String {
            val f = File(dir, name)
            if (!f.exists()) return name
            val base = name.substring(0, name.length - 4)
            for (i in 2 until 100) {
                val cand = "${base}_$i.apk"
                if (!File(dir, cand).exists()) return cand
            }
            return "push_" + System.currentTimeMillis() + ".apk"
        }

        private fun isImage(n: String): Boolean {
            val s = n.lowercase()
            return s.endsWith(".png") || s.endsWith(".jpg") || s.endsWith(".jpeg") ||
                s.endsWith(".webp") || s.endsWith(".gif") || s.endsWith(".bmp")
        }

        /** 只留檔名本身，去掉路徑與控制字元，避免寫出 cache 目錄。 */
        private fun safeName(raw: String?): String {
            if (raw == null) return ""
            var s = raw.replace('\\', '/')
            val p = s.lastIndexOf('/')
            if (p >= 0) s = s.substring(p + 1)
            val b = StringBuilder()
            var i = 0
            while (i < s.length && b.length < 96) {
                val c = s[i]
                i++
                if (c.code < 32 || c.code == 127) continue
                if (c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') continue
                b.append(c)
            }
            var out = b.toString().trim()
            if (out.startsWith(".")) out = "_" + out.substring(1)
            return out
        }

        private fun jsonEscape(s: String?): String {
            if (s == null) return ""
            val b = StringBuilder()
            for (c in s) {
                if (c == '"' || c == '\\') b.append('\\').append(c)
                else if (c.code < 32) b.append(' ')
                else b.append(c)
            }
            return b.toString()
        }

        private fun urlDecode(s: String?): String {
            if (s == null) return ""
            try {
                val bo = ByteArrayOutputStream()
                var i = 0
                while (i < s.length) {
                    val c = s[i]
                    if (c == '%' && i + 2 < s.length) {
                        bo.write(Integer.parseInt(s.substring(i + 1, i + 3), 16))
                        i += 2
                    } else if (c == '+') {
                        bo.write(' '.code)
                    } else {
                        val bb = c.toString().toByteArray(Charsets.UTF_8)
                        bo.write(bb, 0, bb.size)
                    }
                    i++
                }
                return String(bo.toByteArray(), Charsets.UTF_8)
            } catch (t: Throwable) {
                return s
            }
        }

        private fun randomToken(): String {
            val abc = "abcdefghijkmnpqrstuvwxyz23456789"
            val r = Random(System.currentTimeMillis() xor (Math.random() * 1e9).toLong())
            val b = StringBuilder()
            for (i in 0 until 6) b.append(abc[r.nextInt(abc.length)])
            return b.toString()
        }

        /** 找本機在區網的 IPv4（優先 wlan / eth），只回第一個。 */
        @JvmStatic
        fun localIp(): String {
            val all = localIps()
            return if (all.isEmpty()) "" else all[0]
        }

        /**
         * 所有可用的區網 IPv4（v9.1）。電視同時接有線與無線、或者有 VPN／虛擬網卡時，
         * v9.0 只會盲選擇一條，選擇中手機去不到那個網段就等於掃碼開不到頁；
         * 這裡全部列出，第一條仍然是最可能的，其餘在電視介面上寫出來當後備。
         */
        @JvmStatic
        fun localIps(): List<String> {
            val lan = ArrayList<String>()
            val other = ArrayList<String>()
            try {
                val list = NetworkInterface.getNetworkInterfaces()
                while (list != null && list.hasMoreElements()) {
                    val ni = list.nextElement()
                    try {
                        if (!ni.isUp || ni.isLoopback) continue
                        val nn = ni.name?.lowercase() ?: ""
                        val wired = nn.startsWith("wlan") || nn.startsWith("eth")
                        val addrs = ni.inetAddresses
                        while (addrs != null && addrs.hasMoreElements()) {
                            val a: InetAddress = addrs.nextElement()
                            val h = a.hostAddress
                            if (h == null || h.isEmpty()) continue
                            if (h.indexOf(':') >= 0 || h.indexOf('%') >= 0) continue
                            if (h.startsWith("127.") || h.startsWith("169.254.")) continue
                            if (!isPrivate(h)) continue
                            val dst = if (wired) lan else other
                            if (!dst.contains(h) && !lan.contains(h) && !other.contains(h)) dst.add(h)
                        }
                    } catch (ignored: Throwable) { }
                }
            } catch (ignored: Throwable) { }
            lan.addAll(other)
            return lan
        }

        /** 只認私網段，避免把公網 IP／運營商位址畫進 QR。 */
        private fun isPrivate(h: String): Boolean {
            if (h.startsWith("192.168.") || h.startsWith("10.")) return true
            if (!h.startsWith("172.")) return false
            val dot = h.indexOf('.', 4)
            if (dot < 0) return false
            return try {
                val second = h.substring(4, dot).toInt()
                second in 16..31
            } catch (t: Throwable) {
                false
            }
        }

        private fun readLine(`in`: InputStream, max: Int): String? {
            val bo = ByteArrayOutputStream()
            var c: Int
            while (true) {
                c = `in`.read()
                if (c < 0) break
                if (c == '\n'.code) break
                if (c != '\r'.code) bo.write(c)
                if (bo.size() > max) break
            }
            if (c < 0 && bo.size() == 0) return null
            return String(bo.toByteArray(), Charsets.UTF_8)
        }

        private fun send(out: OutputStream, code: Int, type: String, body: ByteArray) {
            val head = "HTTP/1.1 $code ${reason(code)}\r\n" +
                "Content-Type: $type\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n"
            out.write(head.toByteArray(Charsets.UTF_8))
            if (body.isNotEmpty()) out.write(body)
            out.flush()
        }

        private fun sendJson(out: OutputStream, code: Int, json: String) {
            send(out, code, "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
        }

        private fun reason(code: Int): String {
            if (code == 200) return "OK"
            if (code == 204) return "No Content"
            if (code == 400) return "Bad Request"
            if (code == 403) return "Forbidden"
            if (code == 404) return "Not Found"
            if (code == 413) return "Payload Too Large"
            if (code == 415) return "Unsupported Media Type"
            return "Error"
        }

        private fun closeQuietly(s: Socket?) {
            try { s?.close() } catch (ignored: Throwable) { }
        }

        /**
         * 列出電視上可以領取的檔案：Downloads/AppManagerTV（匯出 CSV／設定備份／報告）連 backup 子目錄，
         * 以及本 App 外部目錄（手機推送收到的 APK、崩潰日誌）。
         * 只讀目錄，不會改動任何檔案；沒有權限時目錄列出為空，不會拋錯。
         */
        @JvmStatic
        fun listShareFiles(ctx: Context): List<ShareFile> {
            val out = ArrayList<ShareFile>()
            try {
                val dl = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AppManagerTV")
                collectShare(out, dl, dl, "dl:", "Downloads/AppManagerTV", 0)
            } catch (ignored: Throwable) { }
            try {
                val ext = ctx.getExternalFilesDir(null)
                if (ext != null) collectShare(out, ext, ext, "ext:", "應用目錄", 0)
            } catch (ignored: Throwable) { }
            out.sortWith(Comparator { a, b ->
                if (a.time == b.time) 0 else if (a.time > b.time) -1 else 1
            })
            return out
        }

        private fun collectShare(out: MutableList<ShareFile>, root: File, dir: File?,
                                 prefix: String, group: String, depth: Int) {
            if (dir == null || depth > 2 || out.size >= 150) return
            val fs: Array<File> = try { dir.listFiles() ?: return } catch (t: Throwable) { return }
            for (f in fs) {
                if (f == null) continue
                val n = f.name
                if (n.isEmpty() || n.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth >= 2) continue
                    collectShare(out, root, f, prefix, "$group/$n", depth + 1)
                } else if (f.isFile && shareable(n)) {
                    val rel = relTo(root, f) ?: continue
                    out.add(ShareFile(prefix + rel, n, group, f.length(), f.lastModified(), f))
                }
            }
        }

        private fun shareable(n: String): Boolean {
            val l = n.lowercase(Locale.ROOT)
            return l.endsWith(".apk") || l.endsWith(".csv") || l.endsWith(".json") || l.endsWith(".txt") ||
                l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".webp")
        }

        private fun relTo(root: File, f: File): String? {
            return try {
                val r = root.canonicalPath
                val p = f.canonicalPath
                if (!p.startsWith(r + File.separator)) return null
                p.substring(r.length + 1).replace(File.separatorChar, '/')
            } catch (t: Throwable) {
                null
            }
        }

        /** 由 key 還原成檔案，嚴格限制在兩個根目錄之內（擋路徑穿越）。 */
        private fun resolveShare(ctx: Context, key: String?): File? {
            if (key == null || key.isEmpty() || key.indexOf("..") >= 0 || key.indexOf('\\') >= 0) return null
            val root: File?
            val rel: String
            if (key.startsWith("dl:")) {
                rel = key.substring(3)
                root = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AppManagerTV")
            } else if (key.startsWith("ext:")) {
                rel = key.substring(4)
                root = ctx.getExternalFilesDir(null)
            } else {
                return null
            }
            if (root == null || rel.isEmpty() || rel.startsWith("/")) return null
            return try {
                val r = root.canonicalFile
                val f = File(r, rel).canonicalFile
                if (!f.path.startsWith(r.path + File.separator)) return null
                if (!f.isFile) return null
                f
            } catch (t: Throwable) {
                null
            }
        }

        private fun pctEncode(s: String): String {
            return try {
                val b = s.toByteArray(Charsets.UTF_8)
                val sb = StringBuilder(b.size + 16)
                for (x in b) {
                    val c = x.toInt() and 0xFF
                    if ((c >= 'A'.code && c <= 'Z'.code) || (c >= 'a'.code && c <= 'z'.code) ||
                        (c >= '0'.code && c <= '9'.code) ||
                        c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code) {
                        sb.append(c.toChar())
                    } else {
                        sb.append('%')
                        val h = Integer.toHexString(c).uppercase(Locale.ROOT)
                        if (h.length < 2) sb.append('0')
                        sb.append(h)
                    }
                }
                sb.toString()
            } catch (t: Throwable) {
                "file"
            }
        }

        private fun asciiName(s: String): String {
            val sb = StringBuilder(s.length)
            for (c in s) {
                val ok = (c in 'A'..'Z') || (c in 'a'..'z') || (c in '0'..'9') ||
                    c == '.' || c == '-' || c == '_'
                sb.append(if (ok) c else '_')
            }
            return if (sb.isEmpty()) "file" else sb.toString()
        }
    }
}
