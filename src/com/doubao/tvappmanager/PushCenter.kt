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
            val b = page("403", "連結已失效",
                "<p class=hint>此連結不正確，請在電視上重新開啟「推送中心」後再次掃碼。</p>")
                .toByteArray(Charsets.UTF_8)
            send(out, 403, "text/html; charset=utf-8", b)
            return
        }

        val sub = if (path.length > base.length) path.substring(base.length) else "/"

        // v9.4：手機頁查「電視那邊裝成未」。取安裝日誌最後幾行，失敗原因直接顯示在手機上，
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
            val b = page("手機管理", "管理電視上的應用", managePage()).toByteArray(Charsets.UTF_8)
            send(out, 200, "text/html; charset=utf-8", b)
            return
        }
        // ---------------- v9.9.33：手機領取（反方向：把電視上的匯出檔／備份下載到手機）
        if ("GET" == method && "/share" == sub) {
            val b = page("手機領取", "領取電視上的檔案", sharePage()).toByteArray(Charsets.UTF_8)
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

    private fun page(title: String, h1: String, body: String): String {
        val css = "body{margin:0;padding:28px 20px 40px;background:#0f1116;color:#f4f6fa;" +
            "font:15px/1.6 -apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'Noto Sans TC',sans-serif;}" +
            "h1{font-size:22px;margin:0 0 4px;color:#ffc46b;font-weight:600}" +
            ".sub{color:#a9b1bf;font-size:13px;margin:0 0 22px}" +
            ".card{background:#181c23;border:1px solid #262b34;border-radius:16px;padding:18px;margin:0 0 14px}" +
            "label.pick{display:block;text-align:center;padding:26px 12px;border:1.5px dashed #3a4050;" +
            "border-radius:14px;color:#a9b1bf}" +
            "input[type=file]{display:none}" +
            "button{width:100%;margin-top:14px;padding:14px;border:0;border-radius:12px;" +
            "background:#ffc46b;color:#14161b;font-size:16px;font-weight:700}" +
            "button:disabled{background:#3a404b;color:#8c95a3}" +
            ".item{padding:10px 0;border-bottom:1px solid #232833;font-size:13.5px}" +
            ".item:last-child{border:0}.ok{color:#7fe3be}.bad{color:#ff8a74}.dim{color:#6d7683}" +
            "progress{width:100%;height:8px;margin-top:10px}" +
            ".hint{color:#6d7683;font-size:12.5px;margin:6px 0 0}" +
            "b{color:#f4f6fa}"
        val html = "<!doctype html><html lang=" + (if (Lang.isHans(ctx)) "zh-Hans" else "zh-Hant") +
            "><head><meta charset=utf-8>" +
            "<meta name=viewport content='width=device-width,initial-scale=1'>" +
            "<title>$title · 應用管家 TV</title><style>$css</style></head><body>" +
            "<h1>$h1</h1>" +
            "<p class=sub>應用管家 TV · 局域網推送</p>" +
            body +
            "</body></html>"
        // v9.9.1：手機頁的文案寫死在這支程式裡，沒有進資源檔；簡體模式在這裡統一轉一次
        return if (Lang.isHans(ctx)) Hans.of(html) else html
    }

    private fun uploadForm(): String {
        return """<div class=card>""" +
            """<label class=pick for=f id=pick>輕按一下選擇 APK／圖片</label>""" +
            """<input id=f type=file multiple accept='.apk,image/*'>""" +
            """<button id=go disabled>開始上傳</button>""" +
            """<progress id=p value=0 max=100 style='display:none'></progress>""" +
            """<p class=hint id=h>手機須與電視連接同一 Wi-Fi。上傳完成後，電視會自動開啟安裝器。</p>""" +
            """</div><div class=card id=log></div>""" +
            """<div class=card><p class=hint style='margin:0 0 8px'>或貼上 APK 下載連結，由電視自行下載（電視沒有瀏覽器亦可安裝）</p>""" +
            """<input id=u type=text placeholder='https://…/app.apk' """ +
            """style='width:100%;box-sizing:border-box;padding:13px;border-radius:12px;""" +
            """border:1px solid #262b34;background:#0f1116;color:#f4f6fa;font-size:15px'>""" +
            """<button id=gu>電視下載並安裝</button>""" +
            """<p class=hint id=hu></p></div>""" +
            """<div class=card id=mg></div>""" +
            """<div class=card><p class=hint style='margin:0 0 8px'>電視那邊的安裝狀態（自動更新）</p>""" +
            """<pre id=st style='white-space:pre-wrap;word-break:break-all;font-size:13px;line-height:1.5;margin:0;opacity:.85'></pre></div>""" +
            """<script>""" +
            """var B=location.pathname.replace(/\/$/,'');""" +
            """var f=document.getElementById('f'),go=document.getElementById('go'),""" +
            """pk=document.getElementById('pick'),h=document.getElementById('h'),""" +
            """pr=document.getElementById('p'),lg=document.getElementById('log'),st=document.getElementById('st');""" +
            """f.onchange=function(){if(f.files.length){pk.textContent='已選 '+f.files.length+' 個檔案';""" +
            """go.disabled=false;}else{pk.textContent='輕按一下選擇 APK／圖片';go.disabled=true;}};""" +
            """function add(t,c){var d=document.createElement('div');d.className='item '+c;d.textContent=t;""" +
            """lg.appendChild(d);}""" +
            """function why(x){var t='';try{t=(JSON.parse(x.responseText)||{}).err||'';}catch(e){t='';}""" +
            """if(x.status===413||t==='too-large')return '檔案太大（上限 300 MB）';""" +
            """if(t==='no-name')return '未收到檔案名稱，請使用頁面上方的按鈕選擇檔案';""" +
            """if(t==='unsupported')return '只收 APK 或圖片';""" +
            """if(t==='short')return '傳輸中斷，檔案不完整，請重新傳輸';""" +
            """if(t==='no-length')return '手機未提供檔案大小，請改用 Chrome／Safari 重試';""" +
            """if(t==='bad-url')return '連結不正確，須以 http:// 或 https:// 開頭';""" +
            """if(x.status===403)return '連結已失效，請在電視上重新掃碼';""" +
            """return 'HTTP '+x.status;}""" +
            """function poll(){var r=new XMLHttpRequest();r.open('GET',B+'/status');""" +
            """r.onload=function(){try{var j=JSON.parse(r.responseText);""" +
            """if(j&&typeof j.log==='string'&&j.log){st.textContent=j.log;}}catch(e){}};""" +
            """try{r.send();}catch(e){}}""" +
            """poll();setInterval(poll,2500);""" +
            // v9.8：貼連結由電視下載
            """var u=document.getElementById('u'),gu=document.getElementById('gu'),hu=document.getElementById('hu');""" +
            """gu.onclick=function(){var v=u.value.trim();""" +
            """if(!/^https?:\/\//i.test(v)){hu.textContent='須以 http:// 或 https:// 開頭';return;}""" +
            """gu.disabled=true;var x=new XMLHttpRequest();x.open('POST',B+'/fetch');""" +
            """x.setRequestHeader('Content-Type','text/plain');""" +
            """x.onload=function(){if(x.status===200){hu.textContent='已通知電視下載，下方狀態欄會顯示進度';""" +
            """add('… 電視開始下載連結','dim');setTimeout(poll,800);}""" +
            """else{hu.textContent='電視未收到回應（HTTP '+x.status+'）';}gu.disabled=false;};""" +
            """x.onerror=function(){hu.textContent='連線中斷，請確認電視仍在推送頁';gu.disabled=false;};x.send(v);};""" +
            // v9.8：入口去管理頁
            """var mg=document.getElementById('mg');var ma=document.createElement('a');ma.href=B+'/manage';""" +
            """ma.textContent='管理電視上的應用 →';""" +
            """ma.style.cssText='color:#ffc46b;text-decoration:none;font-size:15px';mg.appendChild(ma);""" +
            // v9.9.33：反方向入口 —— 領取電視上的匯出檔／備份
            """var ma2=document.createElement('a');ma2.href=B+'/share';ma2.textContent='領取電視上的檔案 →';""" +
            """ma2.style.cssText='display:inline-block;margin-left:16px;color:#ffc46b;text-decoration:none;font-size:15px';""" +
            """mg.appendChild(ma2);""" +
            """go.onclick=function(){var fs=Array.prototype.slice.call(f.files);go.disabled=true;pr.style.display='block';""" +
            """var i=0;(function next(){if(i>=fs.length){go.disabled=false;h.textContent='全部完成。可再次選擇檔案。';pr.style.display='none';return;}""" +
            """var file=fs[i++];var x=new XMLHttpRequest();x.open('POST',B+'/up');""" +
            """x.setRequestHeader('X-File-Name',encodeURIComponent(file.name));""" +
            """x.setRequestHeader('Content-Type','application/octet-stream');""" +
            """x.upload.onprogress=function(e){if(e.lengthComputable){var pc=Math.round(e.loaded*100/e.total);""" +
            """pr.value=pc;h.textContent=file.name+' · '+pc+'%';}};""" +
            """x.onload=function(){var ok=x.status===200;add((ok?'✓ ':'✗ ')+file.name+(ok?'  已送到電視':'  '+why(x)),ok?'ok':'bad');""" +
            """if(ok)setTimeout(poll,700);next();};""" +
            """x.onerror=function(){if(!file._r){file._r=1;add('… '+file.name+'  連線中斷，自動重試一次','dim');i--;setTimeout(next,800);return;}""" +
            """add('✗ '+file.name+'  連線中斷（重試後仍失敗，請確認電視仍在推送頁、手機同一個 Wi-Fi）','bad');next();};""" +
            """x.send(file);})()};""" +
            """</script>"""
    }

    /**
     * v9.8：手機端「管理電視上的應用」頁。純瀏覽器，不裝 App、不開 ADB。
     * 只做三件普通權限下真做得到的事：打開、強制停止、卸載（系統自己顯示確認框）。
     * 停用／清除資料這些要系統權限的，一律不假裝做得到。
     */
    private fun managePage(): String {
        return """<div class=card>""" +
            """<input id=q type=text placeholder='搜尋應用（名稱或包名）' """ +
            """style='width:100%;box-sizing:border-box;padding:13px;border-radius:12px;""" +
            """border:1px solid #262b34;background:#0f1116;color:#f4f6fa;font-size:15px'>""" +
            """<div id=list style='margin-top:8px'></div>""" +
            """<p class=hint>清單直接讀取電視系統，不經 ADB、不連網。卸載時會顯示電視本身的確認對話框。</p>""" +
            """</div>""" +
            """<div class=card><a href='javascript:history.length>1?history.back():0' """ +
            """style='color:#ffc46b;text-decoration:none;font-size:15px'>← 返回上傳頁</a></div>""" +
            """<script>""" +
            """var B=location.pathname.replace(/\/manage$/,'');""" +
            """var list=document.getElementById('list'),q=document.getElementById('q'),ALL=[];""" +
            """function esc(s){return String(s).replace(/[&<>]/g,function(c){""" +
            """return {'&':'&amp;','<':'&lt;','>':'&gt;'}[c];});}""" +
            """function sz(b){return b>1073741824?(b/1073741824).toFixed(1)+' GB':""" +
            """b>1048576?(b/1048576).toFixed(0)+' MB':Math.round(b/1024)+' KB';}""" +
            """function btn(t,f){var b=document.createElement('button');b.textContent=t;""" +
            """b.style.cssText='width:auto;display:inline-block;margin:8px 8px 0 0;padding:8px 16px;""" +
            """font-size:13px;background:#262b34;color:#ffc46b;border-radius:10px';b.onclick=f;return b;}""" +
            """function act(p,what){var x=new XMLHttpRequest();x.open('POST',B+'/'+what+'?pkg='+encodeURIComponent(p));""" +
            """x.onload=function(){if(what==='uninstall'){setTimeout(load,2500);}};""" +
            """x.onerror=function(){};x.send();}""" +
            """function draw(){var k=(q.value||'').toLowerCase();list.innerHTML='';var n=0;""" +
            """ALL.forEach(function(a){if(k&&a.n.toLowerCase().indexOf(k)<0&&a.p.indexOf(k)<0)return;n++;""" +
            """var d=document.createElement('div');d.className='item';""" +
            """d.innerHTML='<b>'+esc(a.n)+'</b><br><span class=dim>'+esc(a.p)+'</span> · '""" +
            """+'<span class=dim>v'+esc(a.v)+' · '+sz(a.s)+(a.sys?' · 系統預裝':'')+(a.en?'':' · 已停用')+'</span>';""" +
            """var row=document.createElement('div');""" +
            """row.appendChild(btn('打開',function(){act(a.p,'open');}));""" +
            """if(!a.sys){row.appendChild(btn('停止',function(){act(a.p,'stop');}));""" +
            """row.appendChild(btn('卸載',function(){act(a.p,'uninstall');}));}""" +
            """d.appendChild(row);list.appendChild(d);});""" +
            """if(!n){list.innerHTML='<p class=hint>找不到；清單可能尚未讀取完成，請稍候一秒再輸入。</p>';}}""" +
            """function load(){var x=new XMLHttpRequest();x.open('GET',B+'/apps');""" +
            """x.onload=function(){try{var j=JSON.parse(x.responseText);""" +
            """ALL=(j.apps||[]).sort(function(a,b){return a.n.localeCompare(b.n);});draw();}catch(e){}};""" +
            """x.send();}""" +
            """q.oninput=draw;load();""" +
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
        return """<div class=card>""" +
            """<p class=hint style='margin:0 0 10px'>以下為電視上的匯出檔案與備份，輕按一下即可下載至手機。</p>""" +
            """<div id=list style='margin-top:4px'><p class=hint>讀取中…</p></div>""" +
            """</div>""" +
            """<div class=card><a href='javascript:history.length>1?history.back():0' """ +
            """style='color:#ffc46b;text-decoration:none;font-size:15px'>← 返回上傳頁</a></div>""" +
            """<script>""" +
            """var B=location.pathname.replace(/\/share$/,'');""" +
            """var list=document.getElementById('list');""" +
            """function esc(s){return String(s).replace(/[&<>"]/g,function(c){""" +
            """return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c];});}""" +
            """function sz(b){return b>1073741824?(b/1073741824).toFixed(1)+' GB':""" +
            """b>1048576?(b/1048576).toFixed(1)+' MB':b>1024?(b/1024).toFixed(0)+' KB':b+' B';}""" +
            """function load(){list.innerHTML='<p class=hint>讀取中…</p>';""" +
            """var x=new XMLHttpRequest();x.open('GET',B+'/share/list');""" +
            """x.onload=function(){try{var j=JSON.parse(x.responseText);var fs=j.files||[];""" +
            """if(!fs.length){list.innerHTML='<p class=hint>電視上暫時沒有可領取的檔案。請先在電視匯出報告或備份應用。</p>';return;}""" +
            """list.innerHTML='';fs.forEach(function(f){var a=document.createElement('a');""" +
            """a.className='item';a.style.cssText='display:block;color:#f4f6fa;text-decoration:none';""" +
            """a.href=B+'/share/file?k='+encodeURIComponent(f.k);""" +
            """a.innerHTML='<b>'+esc(f.n)+'</b><br><span class=dim>'+esc(f.g)+' · '+sz(f.s)+'</span>';""" +
            """list.appendChild(a);});""" +
            """}catch(e){list.innerHTML='<p class=hint>讀取失敗，請重新整理。</p>';}};""" +
            """x.onerror=function(){list.innerHTML='<p class=hint>連線中斷，請確認電視仍在領取頁。</p>';};""" +
            """x.send();}""" +
            """load();""" +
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
