package com.doubao.tvappmanager;

import android.content.Context;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * v9.0：局域網推送中心 —— 手機掃碼上傳 APK，電視自動調起安裝器。
 *
 * <p>存在的理由：電視上裝 APK 最麻煩的一步從來不是「按安裝」，而是「點樣把檔案弄上去」。
 * USB 要先找線找檔案管理器，ADB 要先開無線調試（用戶明確要求免 ADB）。這裡的做法是
 * 在電視上開一個只活在本頁面的 HTTP 服務，把 {@code http://<電視IP>:<端口>/<token>}
 * 畫成 QR，手機同一個 Wi-Fi 掃一下就開上傳頁，揀檔即傳，電視收到後直接叫系統安裝器。</p>
 *
 * <p><b>安全設計（用戶一直盯這一塊）</b>：</p>
 * <ul>
 *   <li>路徑帶 6 位隨機 token，QR 以外的請求一律 403 —— 同一個 Wi-Fi 下的陌生裝置
 *       就算掃到端口，沒有 token 也上傳不到；</li>
 *   <li>只在本機 Wi-Fi 監聽，離開推送頁即關閉 ServerSocket，不常駐、不開機自啟；</li>
 *   <li>單檔上限 300 MB，超過即斷；只收 .apk 與圖片，其餘即時拒絕；</li>
 *   <li>收到的檔案先落本 App 的 cache，只有 APK 會再由「安全檢查」判斷能不能裝。</li>
 * </ul>
 *
 * <p>沒有第三方依賴：HTTP 用 ServerSocket 手寫，multipart 也不用解 —— 網頁是我們自己寫的，
 * 直接用 {@code fetch(url, {body: file})} 把原始位元組 POST 過來，檔名放 {@code X-File-Name}
 * 標頭（URL 編碼），伺服器一次串流落盤，記憶體佔用與檔案大小無關。</p>
 */
public final class PushCenter {

    public interface Listener {
        /** 服務起好。 */
        void onReady(String url, String ip, int port);

        /** 一句狀態（接收中／已收到／被拒）。 */
        void onInfo(String text);

        /** 收到一個可用檔案（APK 或圖片），已在主執行緒。 */
        void onFile(File file, String name, boolean apk);

        /** 服務已停止。 */
        void onStopped();

        /** 起不來（例如冇 Wi-Fi）。 */
        void onFail(String why);
    }

    /**
     * v9.8：手機端遠端管理要的能力。PushCenter 不碰 UI／PackageManager，
     * 由 MainActivity 實作這幾條，手機頁面就有一份「真」清單。
     */
    public interface Remote {
        /** 應用清單的 JSON 陣列字串（[{"n":名稱,"p":包名,...}]）。 */
        String appsJson();

        boolean openApp(String pkg);

        boolean stopApp(String pkg);

        boolean uninstallApp(String pkg);
    }

    public static final int PORT_START = 8080;
    private static final int PORT_TRIES = 20;
    private static final long MAX_BYTES = 300L * 1024L * 1024L;
    /**
     * 同時連線上限。手機瀏覽器開一頁就會先開幾條 preconnect／keep-alive socket 並閒置十幾秒，
     * 名額太細（v9.0 是 4）會令真正那條上傳連線被即時 close，手機端只見到「連線中斷」。
     */
    private static final int MAX_CLIENTS = 24;
    /** 讀請求行的等待上限；空閒的 preconnect socket 不應該佔住名額太久。 */
    private static final int TIMEOUT_HEAD = 12000;
    /** 開始收檔案之後放寬，慢速 Wi-Fi 大檔也不會被切。 */
    private static final int TIMEOUT_BODY = 120000;

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());

    private ServerSocket server;
    private Thread accepter;
    private volatile boolean running;
    private int clients;
    private String token = "";
    private String ip = "";
    private int port;

    public PushCenter(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    /** v9.8：手機管理頁要用的資料來源（MainActivity 提供）。 */
    public void setRemote(Remote r) {
        this.remote = r;
    }

    private volatile Remote remote;

    public String url() {
        return urlFor(ip);
    }

    /** 同一條連結換成另一個網卡位址（v9.1：電視有多網卡時的後備網址）。 */
    public String urlFor(String host) {
        if (host == null || host.length() == 0 || token.length() == 0) return "";
        return "http://" + host + ":" + port + "/" + token;
    }

    public int port() {
        return port;
    }

    public boolean isRunning() {
        return running && server != null && !server.isClosed();
    }

    /** 起服務（背景執行緒做 bind，結果回到主執行緒）。 */
    public void start(final Listener l) {
        stop();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                doStart(l);
            }
        }, "push-bind");
        t.setDaemon(true);
        t.start();
    }

    private void doStart(Listener l) {
        String local = localIp();
        if (local.length() == 0) {
            postFail(l, "no-lan");
            return;
        }
        ServerSocket ss = null;
        int bound = 0;
        for (int i = 0; i < PORT_TRIES; i++) {
            int p = PORT_START + i;
            try {
                ServerSocket s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(p), 16);
                ss = s;
                bound = p;
                break;
            } catch (Throwable ignored) {
                // 端口被佔用就順延
            }
        }
        if (ss == null) {
            postFail(l, "no-port");
            return;
        }
        server = ss;
        ip = local;
        port = bound;
        token = randomToken();
        running = true;
        listener = l;

        final Listener lis = l;
        main.post(new Runnable() {
            @Override
            public void run() {
                lis.onReady(url(), ip, port);
            }
        });

        accepter = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptLoop(lis);
            }
        }, "push-accept");
        accepter.setDaemon(true);
        accepter.start();
    }

    private void acceptLoop(Listener l) {
        while (running) {
            Socket s;
            try {
                s = server.accept();
            } catch (Throwable t) {
                break;
            }
            synchronized (this) {
                if (clients >= MAX_CLIENTS) {
                    closeQuietly(s);
                    continue;
                }
                clients++;
            }
            final Socket fs = s;
            Thread h = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        handle(fs, l);
                    } catch (Throwable ignored) {
                    } finally {
                        closeQuietly(fs);
                        synchronized (PushCenter.this) {
                            clients--;
                        }
                    }
                }
            }, "push-conn");
            h.setDaemon(true);
            h.start();
        }
        running = false;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (listener != null) listener.onStopped();
            }
        });
    }

    private Listener listener;

    public void stop() {
        running = false;
        listener = null;
        try {
            if (server != null) server.close();
        } catch (Throwable ignored) {
        }
        server = null;
        clients = 0;
    }

    // ------------------------------------------------------------------ 圖片落地

    /**
     * 把推送過來的圖片存到 {@code Pictures/AppManagerTV/}。
     * API 29 起走 MediaStore（零權限），更早版本寫公共目錄。
     *
     * <p>不做「設為桌布」：那要 {@code SET_WALLPAPER} 權限，而用戶一直要求最少權限，
     * 為一個附帶功能多要一條權限不值得 —— 存好之後用戶自己在系統相簿／設定裡設。</p>
     */
    public static boolean keepImage(Context ctx, File src, String name) {
        if (src == null || !src.isFile()) return false;
        String n = safeName(name);
        if (n.length() == 0) n = "pushed.jpg";
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, n);
                String mime = n.toLowerCase().endsWith(".png") ? "image/png"
                        : n.toLowerCase().endsWith(".webp") ? "image/webp" : "image/jpeg";
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_PICTURES + "/AppManagerTV");
                v.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
                android.net.Uri uri = ctx.getContentResolver()
                        .insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return false;
                OutputStream out = null;
                InputStream in = null;
                try {
                    out = ctx.getContentResolver().openOutputStream(uri);
                    if (out == null) return false;
                    in = new java.io.FileInputStream(src);
                    byte[] buf = new byte[64 * 1024];
                    int r;
                    while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                    out.flush();
                    android.content.ContentValues done = new android.content.ContentValues();
                    done.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0);
                    ctx.getContentResolver().update(uri, done, null, null);
                    return true;
                } finally {
                    try { if (in != null) in.close(); } catch (Throwable ignored) { }
                    try { if (out != null) out.close(); } catch (Throwable ignored) { }
                }
            }
            File dir = new File(android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_PICTURES), "AppManagerTV");
            if (!dir.isDirectory() && !dir.mkdirs()) return false;
            File dst = new File(dir, n);
            InputStream in = null;
            OutputStream out = null;
            try {
                in = new java.io.FileInputStream(src);
                out = new FileOutputStream(dst);
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                out.flush();
                return true;
            } finally {
                try { if (in != null) in.close(); } catch (Throwable ignored) { }
                try { if (out != null) out.close(); } catch (Throwable ignored) { }
            }
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------------ 單個請求

    private void handle(Socket s, Listener l) throws Exception {
        s.setSoTimeout(TIMEOUT_HEAD);
        InputStream raw = s.getInputStream();
        BufferedInputStream in = new BufferedInputStream(raw, 16384);
        OutputStream out = s.getOutputStream();

        String reqLine = readLine(in, 4096);
        if (reqLine == null) return;
        String[] parts = reqLine.split(" ");
        if (parts.length < 2) {
            send(out, 400, "text/plain; charset=utf-8", "bad request".getBytes("UTF-8"));
            return;
        }
        String method = parts[0];
        String path = parts[1];
        String query = "";
        int q = path.indexOf('?');
        if (q >= 0) {
            query = path.substring(q + 1);
            path = path.substring(0, q);
        }

        Map<String, String> hd = new HashMap<String, String>();
        while (true) {
            String line = readLine(in, 8192);
            if (line == null || line.length() == 0) break;
            int c = line.indexOf(':');
            if (c > 0) hd.put(line.substring(0, c).trim().toLowerCase(), line.substring(c + 1).trim());
        }

        // 部分客戶端會先問一句 Expect: 100-continue，不回就一直乾等，手機端看起來就是「卡住冇反應」。
        String expect = hd.get("expect");
        if (expect != null && expect.toLowerCase().contains("100-continue")) {
            out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes("UTF-8"));
            out.flush();
        }
        s.setSoTimeout(TIMEOUT_BODY);

        if ("/favicon.ico".equals(path)) {
            send(out, 204, "text/plain", new byte[0]);
            return;
        }

        String base = "/" + token;
        boolean authed = path.equals(base) || path.equals(base + "/") || path.startsWith(base + "/");
        if (!authed) {
            byte[] b = page("403", "連結已失效",
                    "<p class=hint>呢條連結唔對，請喺電視上重新打開「推送中心」再掃一次碼。</p>")
                    .getBytes("UTF-8");
            send(out, 403, "text/html; charset=utf-8", b);
            return;
        }

        String sub = path.length() > base.length() ? path.substring(base.length()) : "/";

        // v9.4：手機頁查「電視那邊裝成未」。取安裝日誌最後幾行，失敗原因直接顯示在手機上，
        // 不用回頭看電視螢幕那一閃即逝的 toast。
        if ("GET".equals(method) && "/status".equals(sub)) {
            String tail = InstallLog.tail(ctx, 8);
            if (Lang.isHans(ctx)) tail = Hans.of(tail);
            sendJson(out, 200, "{\"ok\":true,\"log\":\"" + jsonEscape(tail) + "\"}");
            return;
        }

        // ---------------- v9.8：手機端遠端管理（免 ADB、免裝 App，開瀏覽器就得）
        if ("GET".equals(method) && "/apps".equals(sub)) {
            String json = remote == null ? "[]" : remote.appsJson();
            sendJson(out, 200, "{\"ok\":true,\"apps\":" + (json == null ? "[]" : json) + "}");
            return;
        }
        if ("GET".equals(method) && "/manage".equals(sub)) {
            byte[] b = page("手機管理", "管理電視上的應用", managePage()).getBytes("UTF-8");
            send(out, 200, "text/html; charset=utf-8", b);
            return;
        }
        // ---------------- v9.9.33：手機領取（反方向：把電視上的匯出檔／備份下載到手機）
        if ("GET".equals(method) && "/share".equals(sub)) {
            byte[] b = page("手機領取", "領取電視上的檔案", sharePage()).getBytes("UTF-8");
            send(out, 200, "text/html; charset=utf-8", b);
            return;
        }
        if ("GET".equals(method) && "/share/list".equals(sub)) {
            sendJson(out, 200, shareJson());
            return;
        }
        if ("GET".equals(method) && "/share/file".equals(sub)) {
            // qparam 取到的是未解碼字串，這裡先解 URL 編碼（key 內的檔名可能有中文／空格）
            serveShareFile(out, urlDecode(qparam(query, "k")));
            return;
        }
        // 上傳頁：其餘所有 GET 都去這裡（一定要排在上面兩條之後）
        if ("GET".equals(method) || "HEAD".equals(method)) {
            byte[] b = page("推送中心", "把檔案推上電視", uploadForm()).getBytes("UTF-8");
            send(out, 200, "text/html; charset=utf-8", b);
            return;
        }
        if ("POST".equals(method)
                && ("/open".equals(sub) || "/stop".equals(sub) || "/uninstall".equals(sub))) {
            String pkg = urlDecode(qparam(query, "pkg"));
            boolean ok = false;
            String what = sub.substring(1);
            if (remote != null && pkg.length() > 0) {
                if ("open".equals(what)) ok = remote.openApp(pkg);
                else if ("stop".equals(what)) ok = remote.stopApp(pkg);
                else ok = remote.uninstallApp(pkg);
            }
            InstallLog.add(ctx, "remote", what + " " + pkg + " → " + ok);
            sendJson(out, 200, "{\"ok\":" + ok + "}");
            return;
        }
        if ("POST".equals(method) && "/fetch".equals(sub)) {
            // 手機貼一條 APK 下載連結，電視自己去抓 —— 電視冇瀏覽器／唔識下載時特別有用
            String url = readBodyText(in, hd);
            if (url.length() == 0
                    || !(url.startsWith("http://") || url.startsWith("https://"))) {
                sendJson(out, 400, "{\"ok\":false,\"err\":\"bad-url\"}");
                return;
            }
            sendJson(out, 200, "{\"ok\":true}");
            startFetch(url, l);
            return;
        }

        if ("POST".equals(method) && ("/up".equals(sub) || "/upload".equals(sub))) {
            receive(in, out, hd, l);
            return;
        }

        send(out, 404, "text/plain; charset=utf-8", "not found".getBytes("UTF-8"));
    }

    private void receive(InputStream in, OutputStream out, Map<String, String> hd, Listener l)
            throws Exception {
        long len;
        try {
            String cl = hd.get("content-length");
            len = cl == null ? -1 : Long.parseLong(cl);
        } catch (Throwable t) {
            len = -1;
        }
        String te = hd.get("transfer-encoding");
        boolean chunked = te != null && te.toLowerCase().contains("chunked");
        // v9.1：有客戶端（部分手機瀏覽器／掃碼 App 內建 webview）用 chunked 而唔報 Content-Length，
        // v9.0 直接回 no-length，手機只見到「上傳失敗」。現在兩者都收。
        if (!chunked && len <= 0) {
            sendJson(out, 400, "{\"ok\":false,\"err\":\"no-length\"}");
            return;
        }
        if (!chunked && len > MAX_BYTES) {
            sendJson(out, 413, "{\"ok\":false,\"err\":\"too-large\"}");
            return;
        }

        String name = hd.get("x-file-name");
        name = name == null ? "" : urlDecode(name);
        name = safeName(name);
        if (name.length() == 0) {
            sendJson(out, 400, "{\"ok\":false,\"err\":\"no-name\"}");
            return;
        }
        boolean apk = name.toLowerCase().endsWith(".apk");
        boolean img = isImage(name);
        if (!apk && !img) {
            sendJson(out, 415, "{\"ok\":false,\"err\":\"unsupported\"}");
            return;
        }

        final String fname = name;
        main.post(new Runnable() {
            @Override
            public void run() {
                Listener li = listener;
                if (li != null) li.onInfo("receiving:" + fname);
            }
        });

        // v9.7：直接落在 externalFilesDir/apk，唔再經 cacheDir 再複製一次 —— 大 APK 省一次
        // 整檔 copy（幾秒），同時避開部分電視 ROM 在安裝器讀檔前清 cache 的行為。
        File dir = apkDir();
        if (dir == null) dir = new File(ctx.getCacheDir(), "push");
        if (!dir.isDirectory()) dir.mkdirs();
        File dst = new File(dir, apk ? uniqueApk(dir, name) : name);
        FileOutputStream fo = new FileOutputStream(dst);
        long got = 0;
        boolean shortRead = false;
        boolean tooBig = false;
        byte[] buf = new byte[64 * 1024];
        try {
            if (chunked) {
                got = copyChunked(in, fo, buf);
                if (got < 0) {
                    shortRead = true;
                    got = -got;
                }
                if (got > MAX_BYTES) tooBig = true;
            } else {
                long left = len;
                while (left > 0) {
                    int r = in.read(buf, 0, (int) Math.min(buf.length, left));
                    if (r < 0) break;
                    fo.write(buf, 0, r);
                    left -= r;
                    got += r;
                }
                if (left > 0) shortRead = true;
            }
            fo.flush();
        } finally {
            try { fo.close(); } catch (Throwable ignored) { }
        }
        if (tooBig) {
            dst.delete();
            sendJson(out, 413, "{\"ok\":false,\"err\":\"too-large\"}");
            return;
        }
        if (shortRead || got <= 0) {
            dst.delete();
            sendJson(out, 400, "{\"ok\":false,\"err\":\"short\"}");
            return;
        }

        final File ff = dst;
        final boolean fapk = apk;
        InstallLog.add(ctx, "recv", fname + " · " + got + " B"
                + (chunked ? " (chunked)" : " (len=" + len + ")"));
        main.post(new Runnable() {
            @Override
            public void run() {
                Listener li = listener;
                if (li != null) li.onFile(ff, fname, fapk);
            }
        });
        sendJson(out, 200, "{\"ok\":true,\"name\":\"" + jsonEscape(fname) + "\",\"bytes\":" + got + "}");
    }

    /**
     * 讀 {@code Transfer-Encoding: chunked} 的 body 並寫入 {@code fo}（v9.1）。
     *
     * @return 成功時為已寫入位元數；中途斷開時回傳負數（絕對值為已收到位元數）
     */
    private static long copyChunked(InputStream in, OutputStream fo, byte[] buf) throws Exception {
        long total = 0;
        while (true) {
            String line = readLine(in, 128);
            if (line == null) return -total;
            int semi = line.indexOf(';');
            if (semi >= 0) line = line.substring(0, semi);
            line = line.trim();
            if (line.length() == 0) continue;
            long size;
            try {
                size = Long.parseLong(line, 16);
            } catch (Throwable t) {
                return -total;
            }
            if (size == 0) {
                // 尾部的 trailer 段，讀到空行為止
                while (true) {
                    String tail = readLine(in, 8192);
                    if (tail == null || tail.length() == 0) break;
                }
                return total;
            }
            if (total + size > MAX_BYTES) {
                // 超過上限：照樣讀完（否則客戶端只見到斷線，唔知係太大）
                long drop = size;
                while (drop > 0) {
                    int r = in.read(buf, 0, (int) Math.min(buf.length, drop));
                    if (r < 0) return -(total + (size - drop));
                    drop -= r;
                }
                total += size;
                readLine(in, 8);
                continue;
            }
            long left = size;
            while (left > 0) {
                int r = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (r < 0) return -(total + (size - left));
                fo.write(buf, 0, r);
                left -= r;
                total += r;
            }
            readLine(in, 8); // 每塊之後的 CRLF
        }
    }

    // ------------------------------------------------------------------ v9.8 遠端下載／管理

    /** 由 query 字串取參數（未解 URL 編碼）。 */
    private static String qparam(String query, String key) {
        if (query == null || query.length() == 0) return "";
        String[] kv = query.split("&");
        for (int i = 0; i < kv.length; i++) {
            int eq = kv[i].indexOf('=');
            String k = eq < 0 ? kv[i] : kv[i].substring(0, eq);
            if (k.equals(key)) return eq < 0 ? "" : kv[i].substring(eq + 1);
        }
        return "";
    }

    /** 讀一個短短的純文字 body（貼下載連結用），上限 4 KB。 */
    private static String readBodyText(InputStream in, Map<String, String> hd) {
        try {
            long len = -1;
            String cl = hd.get("content-length");
            if (cl != null) len = Long.parseLong(cl.trim());
            if (len <= 0 || len > 4096) return "";
            byte[] buf = new byte[(int) len];
            int off = 0;
            while (off < buf.length) {
                int r = in.read(buf, off, buf.length - off);
                if (r < 0) break;
                off += r;
            }
            String s = new String(buf, 0, off, "UTF-8").trim();
            // 手機如果送 JSON（{"url":"…"}）也接得住
            if (s.startsWith("{")) {
                int i = s.indexOf("http");
                if (i >= 0) {
                    s = s.substring(i);
                    int end = s.indexOf('"');
                    if (end > 0) s = s.substring(0, end);
                }
            }
            return s;
        } catch (Throwable t) {
            return "";
        }
    }

    /** 由 URL／Content-Disposition 猜一個安全的 .apk 檔名。 */
    private static String apkName(String url, String disposition) {
        String n = "";
        if (disposition != null) {
            int i = disposition.toLowerCase().indexOf("filename=");
            if (i >= 0) {
                n = disposition.substring(i + 9).trim();
                if (n.startsWith("\"")) {
                    int e = n.indexOf('"', 1);
                    n = e > 0 ? n.substring(1, e) : n.substring(1);
                }
                int semi = n.indexOf(';');
                if (semi > 0) n = n.substring(0, semi);
            }
        }
        if (n.length() == 0) {
            String p = url;
            int qm = p.indexOf('?');
            if (qm >= 0) p = p.substring(0, qm);
            int slash = p.lastIndexOf('/');
            if (slash >= 0) p = p.substring(slash + 1);
            n = urlDecode(p);
        }
        n = safeName(n);
        if (n.length() == 0) n = "downloaded.apk";
        if (!n.toLowerCase().endsWith(".apk")) n = n + ".apk";
        return n;
    }

    /** v9.8：電視自己去抓手機貼過來的那條連結，抓完照正常流程送安裝。 */
    private void startFetch(final String url, final Listener l) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                java.net.HttpURLConnection c = null;
                FileOutputStream fo = null;
                File dst = null;
                try {
                    File dir = apkDir();
                    if (dir == null) {
                        InstallLog.add(ctx, "fetch", "冇可寫目錄");
                        return;
                    }
                    c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(60000);
                    c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "AppManagerTV/9.8");
                    int code = c.getResponseCode();
                    if (code / 100 != 2) {
                        InstallLog.add(ctx, "fetch", "HTTP " + code + " · " + url);
                        return;
                    }
                    String name = apkName(url, c.getHeaderField("Content-Disposition"));
                    long hint = c.getContentLength();
                    postInfo(l, "receiving:" + name);
                    InstallLog.add(ctx, "fetch",
                            "下載 " + name + " · " + (hint > 0 ? hint + " B" : "未報大小"));
                    dst = new File(dir, uniqueApk(dir, name));
                    fo = new FileOutputStream(dst);
                    InputStream in = c.getInputStream();
                    byte[] buf = new byte[64 * 1024];
                    long total = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_BYTES) throw new Exception("too-large");
                        fo.write(buf, 0, n);
                    }
                    fo.flush();
                    fo.close();
                    fo = null;
                    in.close();
                    if (hint > 0 && total != hint) {
                        InstallLog.add(ctx, "fetch", "大小不符：收到 " + total + " B ≠ 報 " + hint + " B");
                    }
                    final File ff = dst;
                    final String fname = name;
                    InstallLog.add(ctx, "fetch", "下載完成 " + fname + " · " + total + " B");
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            Listener li = listener;
                            if (li != null) li.onFile(ff, fname, true);
                        }
                    });
                } catch (Throwable t2) {
                    InstallLog.add(ctx, "fetch", "失敗：" + t2.getClass().getSimpleName()
                            + (t2.getMessage() == null ? "" : (" · " + t2.getMessage())));
                    try {
                        if (dst != null && dst.exists() && dst.length() == 0) dst.delete();
                    } catch (Throwable ignored) { }
                } finally {
                    try { if (fo != null) fo.close(); } catch (Throwable ignored) { }
                    try { if (c != null) c.disconnect(); } catch (Throwable ignored) { }
                    postInfo(l, "idle");
                }
            }
        }, "push-fetch");
        t.setDaemon(true);
        t.start();
    }

    /** 收檔／下載共用的落地目錄：externalFilesDir/apk（唔行得就退 cache）。 */
    private File apkDir() {
        File dir = ctx.getExternalFilesDir(null);
        if (dir != null) dir = new File(dir, "apk");
        else dir = new File(ctx.getCacheDir(), "push");
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        return dir;
    }

    private void postInfo(final Listener l, final String s) {
        if (l == null) return;
        main.post(new Runnable() {
            @Override
            public void run() {
                l.onInfo(s);
            }
        });
    }

    // ------------------------------------------------------------------ 工具

    private static String uniqueApk(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return name;
        String base = name.substring(0, name.length() - 4);
        for (int i = 2; i < 100; i++) {
            String cand = base + "_" + i + ".apk";
            if (!new File(dir, cand).exists()) return cand;
        }
        return "push_" + System.currentTimeMillis() + ".apk";
    }

    private static boolean isImage(String n) {
        String s = n.toLowerCase();
        return s.endsWith(".png") || s.endsWith(".jpg") || s.endsWith(".jpeg")
                || s.endsWith(".webp") || s.endsWith(".gif") || s.endsWith(".bmp");
    }

    /** 只留檔名本身，去掉路徑與控制字元，避免寫出 cache 目錄。 */
    private static String safeName(String raw) {
        if (raw == null) return "";
        String s = raw.replace('\\', '/');
        int p = s.lastIndexOf('/');
        if (p >= 0) s = s.substring(p + 1);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < 96; i++) {
            char c = s.charAt(i);
            if (c < 32 || c == 127) continue;
            if (c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') continue;
            b.append(c);
        }
        String out = b.toString().trim();
        if (out.startsWith(".")) out = "_" + out.substring(1);
        return out;
    }

    private static String jsonEscape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32) b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }

    private static String urlDecode(String s) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '%' && i + 2 < s.length()) {
                    bo.write(Integer.parseInt(s.substring(i + 1, i + 3), 16));
                    i += 2;
                } else if (c == '+') {
                    bo.write(' ');
                } else {
                    byte[] bb = String.valueOf(c).getBytes("UTF-8");
                    bo.write(bb, 0, bb.length);
                }
            }
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return s;
        }
    }

    private static String randomToken() {
        String abc = "abcdefghijkmnpqrstuvwxyz23456789";
        Random r = new Random(System.currentTimeMillis() ^ (long) (Math.random() * 1e9));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 6; i++) b.append(abc.charAt(r.nextInt(abc.length())));
        return b.toString();
    }

    /** 找本機在區網的 IPv4（優先 wlan / eth），只回第一個。 */
    public static String localIp() {
        java.util.List<String> all = localIps();
        return all.size() == 0 ? "" : all.get(0);
    }

    /**
     * 所有可用的區網 IPv4（v9.1）。電視同時接有線與無線、或者有 VPN／虛擬網卡時，
     * v9.0 只會盲揀一條，揀中手機去不到那個網段就等於掃碼開不到頁；
     * 這裡全部列出，第一條仍然是最可能的，其餘在電視介面上寫出來當後備。
     */
    public static java.util.List<String> localIps() {
        java.util.List<String> lan = new java.util.ArrayList<String>();
        java.util.List<String> other = new java.util.ArrayList<String>();
        try {
            Enumeration<NetworkInterface> list = NetworkInterface.getNetworkInterfaces();
            while (list != null && list.hasMoreElements()) {
                NetworkInterface ni = list.nextElement();
                try {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    String nn = ni.getName() == null ? "" : ni.getName().toLowerCase();
                    boolean wired = nn.startsWith("wlan") || nn.startsWith("eth");
                    Enumeration<java.net.InetAddress> addrs = ni.getInetAddresses();
                    while (addrs != null && addrs.hasMoreElements()) {
                        java.net.InetAddress a = addrs.nextElement();
                        if (a == null) continue;
                        String h = a.getHostAddress();
                        if (h == null || h.length() == 0) continue;
                        if (h.indexOf(':') >= 0 || h.indexOf('%') >= 0) continue;
                        if (h.startsWith("127.") || h.startsWith("169.254.")) continue;
                        if (!isPrivate(h)) continue;
                        java.util.List<String> dst = wired ? lan : other;
                        if (!dst.contains(h) && !lan.contains(h) && !other.contains(h)) dst.add(h);
                    }
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        lan.addAll(other);
        return lan;
    }

    /** 只認私網段，避免把公網 IP／運營商位址畫進 QR。 */
    private static boolean isPrivate(String h) {
        if (h.startsWith("192.168.") || h.startsWith("10.")) return true;
        if (!h.startsWith("172.")) return false;
        int dot = h.indexOf('.', 4);
        if (dot < 0) return false;
        try {
            int second = Integer.parseInt(h.substring(4, dot));
            return second >= 16 && second <= 31;
        } catch (Throwable t) {
            return false;
        }
    }

    private void postFail(final Listener l, final String why) {
        main.post(new Runnable() {
            @Override
            public void run() {
                l.onFail(why);
            }
        });
    }

    // ------------------------------------------------------------------ HTTP 收發

    private static String readLine(InputStream in, int max) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') bo.write(c);
            if (bo.size() > max) break;
        }
        if (c < 0 && bo.size() == 0) return null;
        return new String(bo.toByteArray(), "UTF-8");
    }

    private static void send(OutputStream out, int code, String type, byte[] body) throws Exception {
        String head = "HTTP/1.1 " + code + " " + reason(code) + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes("UTF-8"));
        if (body.length > 0) out.write(body);
        out.flush();
    }

    private static void sendJson(OutputStream out, int code, String json) throws Exception {
        send(out, code, "application/json; charset=utf-8", json.getBytes("UTF-8"));
    }

    private static String reason(int code) {
        if (code == 200) return "OK";
        if (code == 204) return "No Content";
        if (code == 400) return "Bad Request";
        if (code == 403) return "Forbidden";
        if (code == 404) return "Not Found";
        if (code == 413) return "Payload Too Large";
        if (code == 415) return "Unsupported Media Type";
        return "Error";
    }

    private static void closeQuietly(Socket s) {
        try { if (s != null) s.close(); } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ 網頁

    private String page(String title, String h1, String body) {
        String css = "body{margin:0;padding:28px 20px 40px;background:#0f1116;color:#f4f6fa;"
                + "font:15px/1.6 -apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'Noto Sans TC',sans-serif;}"
                + "h1{font-size:22px;margin:0 0 4px;color:#ffc46b;font-weight:600}"
                + ".sub{color:#a9b1bf;font-size:13px;margin:0 0 22px}"
                + ".card{background:#181c23;border:1px solid #262b34;border-radius:16px;padding:18px;margin:0 0 14px}"
                + "label.pick{display:block;text-align:center;padding:26px 12px;border:1.5px dashed #3a4050;"
                + "border-radius:14px;color:#a9b1bf}"
                + "input[type=file]{display:none}"
                + "button{width:100%;margin-top:14px;padding:14px;border:0;border-radius:12px;"
                + "background:#ffc46b;color:#14161b;font-size:16px;font-weight:700}"
                + "button:disabled{background:#3a404b;color:#8c95a3}"
                + ".item{padding:10px 0;border-bottom:1px solid #232833;font-size:13.5px}"
                + ".item:last-child{border:0}.ok{color:#7fe3be}.bad{color:#ff8a74}.dim{color:#6d7683}"
                + "progress{width:100%;height:8px;margin-top:10px}"
                + ".hint{color:#6d7683;font-size:12.5px;margin:6px 0 0}"
                + "b{color:#f4f6fa}";
        String html = "<!doctype html><html lang=" + (Lang.isHans(ctx) ? "zh-Hans" : "zh-Hant")
                + "><head><meta charset=utf-8>"
                + "<meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>" + title + " · 應用管家 TV</title><style>" + css + "</style></head><body>"
                + "<h1>" + h1 + "</h1>"
                + "<p class=sub>應用管家 TV · 局域網推送</p>"
                + body
                + "</body></html>";
        // v9.9.1：手機頁的文案寫死在這支程式裡，沒有進資源檔；簡體模式在這裡統一轉一次
        return Lang.isHans(ctx) ? Hans.of(html) : html;
    }

    private String uploadForm() {
        return "<div class=card>"
                + "<label class=pick for=f id=pick>點一下揀 APK／圖片</label>"
                + "<input id=f type=file multiple accept='.apk,image/*'>"
                + "<button id=go disabled>開始上傳</button>"
                + "<progress id=p value=0 max=100 style='display:none'></progress>"
                + "<p class=hint id=h>手機要同電視同一個 Wi-Fi。上傳完電視會自動彈安裝器。</p>"
                + "</div><div class=card id=log></div>"
                + "<div class=card><p class=hint style='margin:0 0 8px'>或者：貼一條 APK 下載連結，由電視自己去抓（電視冇瀏覽器都裝得）</p>"
                + "<input id=u type=text placeholder='https://…/app.apk' "
                + "style='width:100%;box-sizing:border-box;padding:13px;border-radius:12px;"
                + "border:1px solid #262b34;background:#0f1116;color:#f4f6fa;font-size:15px'>"
                + "<button id=gu>電視下載並安裝</button>"
                + "<p class=hint id=hu></p></div>"
                + "<div class=card id=mg></div>"
                + "<div class=card><p class=hint style='margin:0 0 8px'>電視那邊的安裝狀態（自動更新）</p>"
                + "<pre id=st style='white-space:pre-wrap;word-break:break-all;font-size:13px;line-height:1.5;margin:0;opacity:.85'></pre></div>"
                + "<script>"
                + "var B=location.pathname.replace(/\\/$/,'');"
                + "var f=document.getElementById('f'),go=document.getElementById('go'),"
                + "pk=document.getElementById('pick'),h=document.getElementById('h'),"
                + "pr=document.getElementById('p'),lg=document.getElementById('log'),st=document.getElementById('st');"
                + "f.onchange=function(){if(f.files.length){pk.textContent='已揀 '+f.files.length+' 個檔案';"
                + "go.disabled=false;}else{pk.textContent='點一下揀 APK／圖片';go.disabled=true;}};"
                + "function add(t,c){var d=document.createElement('div');d.className='item '+c;d.textContent=t;"
                + "lg.appendChild(d);}"
                + "function why(x){var t='';try{t=(JSON.parse(x.responseText)||{}).err||'';}catch(e){t='';}"
                + "if(x.status===413||t==='too-large')return '檔案太大（上限 300 MB）';"
                + "if(t==='no-name')return '收唔到檔名，請用頁面上面嗰個按鈕揀檔';"
                + "if(t==='unsupported')return '只收 APK 或圖片';"
                + "if(t==='short')return '傳輸中斷，檔案唔完整，請再傳一次';"
                + "if(t==='no-length')return '手機冇報檔案大小，請換用 Chrome／Safari 再試';"
                + "if(t==='bad-url')return '連結唔啱，要 http:// 或 https:// 開頭';"
                + "if(x.status===403)return '連結已失效，請在電視上重新掃碼';"
                + "return 'HTTP '+x.status;}"
                + "function poll(){var r=new XMLHttpRequest();r.open('GET',B+'/status');"
                + "r.onload=function(){try{var j=JSON.parse(r.responseText);"
                + "if(j&&typeof j.log==='string'&&j.log){st.textContent=j.log;}}catch(e){}};"
                + "try{r.send();}catch(e){}}"
                + "poll();setInterval(poll,2500);"
                // v9.8：貼連結由電視下載
                + "var u=document.getElementById('u'),gu=document.getElementById('gu'),hu=document.getElementById('hu');"
                + "gu.onclick=function(){var v=u.value.trim();"
                + "if(!/^https?:\\/\\//i.test(v)){hu.textContent='要係 http:// 或 https:// 開頭';return;}"
                + "gu.disabled=true;var x=new XMLHttpRequest();x.open('POST',B+'/fetch');"
                + "x.setRequestHeader('Content-Type','text/plain');"
                + "x.onload=function(){if(x.status===200){hu.textContent='已叫電視下載，下面狀態欄有進度';"
                + "add('… 電視開始下載連結','dim');setTimeout(poll,800);}"
                + "else{hu.textContent='電視收唔到（HTTP '+x.status+'）';}gu.disabled=false;};"
                + "x.onerror=function(){hu.textContent='連線中斷，請確認電視仍在推送頁';gu.disabled=false;};x.send(v);};"
                // v9.8：入口去管理頁
                + "var mg=document.getElementById('mg');var ma=document.createElement('a');ma.href=B+'/manage';"
                + "ma.textContent='管理電視上的應用 →';"
                + "ma.style.cssText='color:#ffc46b;text-decoration:none;font-size:15px';mg.appendChild(ma);"
                // v9.9.33：反方向入口 —— 領取電視上的匯出檔／備份
                + "var ma2=document.createElement('a');ma2.href=B+'/share';ma2.textContent='領取電視上的檔案 →';"
                + "ma2.style.cssText='display:inline-block;margin-left:16px;color:#ffc46b;text-decoration:none;font-size:15px';"
                + "mg.appendChild(ma2);"
                + "go.onclick=function(){var fs=Array.prototype.slice.call(f.files);go.disabled=true;pr.style.display='block';"
                + "var i=0;(function next(){if(i>=fs.length){go.disabled=false;h.textContent='全部完成。可以再揀檔。';pr.style.display='none';return;}"
                + "var file=fs[i++];var x=new XMLHttpRequest();x.open('POST',B+'/up');"
                + "x.setRequestHeader('X-File-Name',encodeURIComponent(file.name));"
                + "x.setRequestHeader('Content-Type','application/octet-stream');"
                + "x.upload.onprogress=function(e){if(e.lengthComputable){var pc=Math.round(e.loaded*100/e.total);"
                + "pr.value=pc;h.textContent=file.name+' · '+pc+'%';}};"
                + "x.onload=function(){var ok=x.status===200;add((ok?'✓ ':'✗ ')+file.name+(ok?'  已送到電視':'  '+why(x)),ok?'ok':'bad');"
                + "if(ok)setTimeout(poll,700);next();};"
                + "x.onerror=function(){if(!file._r){file._r=1;add('… '+file.name+'  連線中斷，自動重試一次','dim');i--;setTimeout(next,800);return;}"
                + "add('✗ '+file.name+'  連線中斷（重試後仍失敗，請確認電視仍在推送頁、手機同一個 Wi-Fi）','bad');next();};"
                + "x.send(file);})()};"
                + "</script>";
    }

    /**
     * v9.8：手機端「管理電視上的應用」頁。純瀏覽器，唔裝 App、唔開 ADB。
     * 只做三件普通權限下真做得到的事：打開、強制停止、卸載（系統自己彈確認框）。
     * 停用／清除資料這些要系統權限的，一律唔假裝做得到。
     */
    private String managePage() {
        return "<div class=card>"
                + "<input id=q type=text placeholder='搵應用（名稱或包名）' "
                + "style='width:100%;box-sizing:border-box;padding:13px;border-radius:12px;"
                + "border:1px solid #262b34;background:#0f1116;color:#f4f6fa;font-size:15px'>"
                + "<div id=list style='margin-top:8px'></div>"
                + "<p class=hint>清單直接讀電視的系統，唔經 ADB、唔上網。卸載會彈電視自己的確認框。</p>"
                + "</div>"
                + "<div class=card><a href='javascript:history.length>1?history.back():0' "
                + "style='color:#ffc46b;text-decoration:none;font-size:15px'>← 返上傳頁</a></div>"
                + "<script>"
                + "var B=location.pathname.replace(/\\/manage$/,'');"
                + "var list=document.getElementById('list'),q=document.getElementById('q'),ALL=[];"
                + "function esc(s){return String(s).replace(/[&<>]/g,function(c){"
                + "return {'&':'&amp;','<':'&lt;','>':'&gt;'}[c];});}"
                + "function sz(b){return b>1073741824?(b/1073741824).toFixed(1)+' GB':"
                + "b>1048576?(b/1048576).toFixed(0)+' MB':Math.round(b/1024)+' KB';}"
                + "function btn(t,f){var b=document.createElement('button');b.textContent=t;"
                + "b.style.cssText='width:auto;display:inline-block;margin:8px 8px 0 0;padding:8px 16px;"
                + "font-size:13px;background:#262b34;color:#ffc46b;border-radius:10px';b.onclick=f;return b;}"
                + "function act(p,what){var x=new XMLHttpRequest();x.open('POST',B+'/'+what+'?pkg='+encodeURIComponent(p));"
                + "x.onload=function(){if(what==='uninstall'){setTimeout(load,2500);}};"
                + "x.onerror=function(){};x.send();}"
                + "function draw(){var k=(q.value||'').toLowerCase();list.innerHTML='';var n=0;"
                + "ALL.forEach(function(a){if(k&&a.n.toLowerCase().indexOf(k)<0&&a.p.indexOf(k)<0)return;n++;"
                + "var d=document.createElement('div');d.className='item';"
                + "d.innerHTML='<b>'+esc(a.n)+'</b><br><span class=dim>'+esc(a.p)+'</span> · "
                + "<span class=dim>v'+esc(a.v)+' · '+sz(a.s)+(a.sys?' · 系統預裝':'')+(a.en?'':' · 已停用')+'</span>';"
                + "var row=document.createElement('div');"
                + "row.appendChild(btn('打開',function(){act(a.p,'open');}));"
                + "if(!a.sys){row.appendChild(btn('停止',function(){act(a.p,'stop');}));"
                + "row.appendChild(btn('卸載',function(){act(a.p,'uninstall');}));}"
                + "d.appendChild(row);list.appendChild(d);});"
                + "if(!n){list.innerHTML='<p class=hint>搵唔到；清單可能仲未讀完，等一秒再打。</p>';}}"
                + "function load(){var x=new XMLHttpRequest();x.open('GET',B+'/apps');"
                + "x.onload=function(){try{var j=JSON.parse(x.responseText);"
                + "ALL=(j.apps||[]).sort(function(a,b){return a.n.localeCompare(b.n);});draw();}catch(e){}};"
                + "x.send();}"
                + "q.oninput=draw;load();"
                + "</script>";
    }

    // ------------------------------------------------------------------ v9.9.33 手機領取

    /** 可以給手機下載的一個檔案（不含絕對路徑，只留相對 key）。 */
    public static final class ShareFile {
        public final String key;
        public final String name;
        public final String group;
        public final long size;
        public final long time;
        public final File file;

        ShareFile(String key, String name, String group, long size, long time, File file) {
            this.key = key;
            this.name = name;
            this.group = group;
            this.size = size;
            this.time = time;
            this.file = file;
        }
    }

    /**
     * 列出電視上可以領取的檔案：Downloads/AppManagerTV（匯出 CSV／設定備份／報告）連 backup 子目錄，
     * 以及本 App 外部目錄（手機推送收到的 APK、崩潰日誌）。
     * 只讀目錄，唔會改動任何檔案；冇權限時目錄列出為空，唔會拋錯。
     */
    public static List<ShareFile> listShareFiles(Context ctx) {
        List<ShareFile> out = new ArrayList<ShareFile>();
        try {
            File dl = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AppManagerTV");
            collectShare(out, dl, dl, "dl:", "Downloads/AppManagerTV", 0);
        } catch (Throwable ignored) { }
        try {
            File ext = ctx.getExternalFilesDir(null);
            if (ext != null) collectShare(out, ext, ext, "ext:", "應用目錄", 0);
        } catch (Throwable ignored) { }
        Collections.sort(out, new java.util.Comparator<ShareFile>() {
            @Override
            public int compare(ShareFile a, ShareFile b) {
                if (a.time == b.time) return 0;
                return a.time > b.time ? -1 : 1;
            }
        });
        return out;
    }

    private static void collectShare(List<ShareFile> out, File root, File dir, String prefix, String group, int depth) {
        if (dir == null || depth > 2 || out.size() >= 150) return;
        File[] fs;
        try { fs = dir.listFiles(); } catch (Throwable t) { return; }
        if (fs == null) return;
        for (File f : fs) {
            if (f == null) continue;
            String n = f.getName();
            if (n.length() == 0 || n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth >= 2) continue;
                collectShare(out, root, f, prefix, group + "/" + n, depth + 1);
            } else if (f.isFile() && shareable(n)) {
                String rel = relTo(root, f);
                if (rel == null) continue;
                out.add(new ShareFile(prefix + rel, n, group, f.length(), f.lastModified(), f));
            }
        }
    }

    private static boolean shareable(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        return l.endsWith(".apk") || l.endsWith(".csv") || l.endsWith(".json") || l.endsWith(".txt")
                || l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".webp");
    }

    private static String relTo(File root, File f) {
        try {
            String r = root.getCanonicalPath();
            String p = f.getCanonicalPath();
            if (!p.startsWith(r + File.separator)) return null;
            return p.substring(r.length() + 1).replace(File.separatorChar, '/');
        } catch (Throwable t) {
            return null;
        }
    }

    /** 由 key 還原成檔案，嚴格限制在兩個根目錄之內（擋路徑穿越）。 */
    private static File resolveShare(Context ctx, String key) {
        if (key == null || key.length() == 0 || key.indexOf("..") >= 0 || key.indexOf('\\') >= 0) return null;
        File root;
        String rel;
        if (key.startsWith("dl:")) {
            rel = key.substring(3);
            root = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AppManagerTV");
        } else if (key.startsWith("ext:")) {
            rel = key.substring(4);
            root = ctx.getExternalFilesDir(null);
        } else {
            return null;
        }
        if (root == null || rel.length() == 0 || rel.startsWith("/")) return null;
        try {
            File r = root.getCanonicalFile();
            File f = new File(r, rel).getCanonicalFile();
            if (!f.getPath().startsWith(r.getPath() + File.separator)) return null;
            if (!f.isFile()) return null;
            return f;
        } catch (Throwable t) {
            return null;
        }
    }

    private String shareJson() {
        List<ShareFile> list = listShareFiles(ctx);
        StringBuilder sb = new StringBuilder("{\"ok\":true,\"files\":[");
        for (int i = 0; i < list.size(); i++) {
            ShareFile s = list.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"k\":\"").append(jsonEscape(s.key))
                    .append("\",\"n\":\"").append(jsonEscape(s.name))
                    .append("\",\"g\":\"").append(jsonEscape(s.group))
                    .append("\",\"s\":").append(s.size).append('}');
        }
        return sb.append("]}").toString();
    }

    private void serveShareFile(OutputStream out, String key) throws Exception {
        File f = resolveShare(ctx, key);
        if (f == null) {
            send(out, 404, "text/plain; charset=utf-8", "not found".getBytes("UTF-8"));
            return;
        }
        String name = f.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        String type = "application/octet-stream";
        if (lower.endsWith(".apk")) type = "application/vnd.android.package-archive";
        else if (lower.endsWith(".txt")) type = "text/plain; charset=utf-8";
        else if (lower.endsWith(".csv")) type = "text/csv; charset=utf-8";
        else if (lower.endsWith(".json")) type = "application/json; charset=utf-8";
        else if (lower.endsWith(".png")) type = "image/png";
        else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) type = "image/jpeg";
        else if (lower.endsWith(".webp")) type = "image/webp";
        long len = f.length();
        String head = "HTTP/1.1 200 OK\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + len + "\r\n"
                + "Content-Disposition: attachment; filename=\"" + asciiName(name) + "\"; filename*=UTF-8''" + pctEncode(name) + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes("UTF-8"));
        InputStream in = null;
        try {
            in = new BufferedInputStream(new FileInputStream(f), 65536);
            byte[] buf = new byte[64 * 1024];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            out.flush();
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    private static String pctEncode(String s) {
        try {
            byte[] b = s.getBytes("UTF-8");
            StringBuilder sb = new StringBuilder(b.length + 16);
            for (byte x : b) {
                int c = x & 0xFF;
                if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                        || c == '-' || c == '_' || c == '.' || c == '~') {
                    sb.append((char) c);
                } else {
                    sb.append('%');
                    String h = Integer.toHexString(c).toUpperCase(Locale.ROOT);
                    if (h.length() < 2) sb.append('0');
                    sb.append(h);
                }
            }
            return sb.toString();
        } catch (Throwable t) {
            return "file";
        }
    }

    private static String asciiName(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '-' || c == '_';
            sb.append(ok ? c : '_');
        }
        return sb.length() == 0 ? "file" : sb.toString();
    }

    private String sharePage() {
        return "<div class=card>"
                + "<p class=hint style='margin:0 0 10px'>以下係電視上嘅匯出檔同備份，點一下即可下載到手機。</p>"
                + "<div id=list style='margin-top:4px'><p class=hint>讀取中…</p></div>"
                + "</div>"
                + "<div class=card><a href='javascript:history.length>1?history.back():0' "
                + "style='color:#ffc46b;text-decoration:none;font-size:15px'>← 返上傳頁</a></div>"
                + "<script>"
                + "var B=location.pathname.replace(/\\/share$/,'');"
                + "var list=document.getElementById('list');"
                + "function esc(s){return String(s).replace(/[&<>\"]/g,function(c){"
                + "return {'&':'&amp;','<':'&lt;','>':'&gt;','\"':'&quot;'}[c];});}"
                + "function sz(b){return b>1073741824?(b/1073741824).toFixed(1)+' GB':"
                + "b>1048576?(b/1048576).toFixed(1)+' MB':b>1024?(b/1024).toFixed(0)+' KB':b+' B';}"
                + "function load(){list.innerHTML='<p class=hint>讀取中…</p>';"
                + "var x=new XMLHttpRequest();x.open('GET',B+'/share/list');"
                + "x.onload=function(){try{var j=JSON.parse(x.responseText);var fs=j.files||[];"
                + "if(!fs.length){list.innerHTML='<p class=hint>電視上暫時未有可以領取嘅檔案。先喺電視匯出報告或備份應用再嚟。</p>';return;}"
                + "list.innerHTML='';fs.forEach(function(f){var a=document.createElement('a');"
                + "a.className='item';a.style.cssText='display:block;color:#f4f6fa;text-decoration:none';"
                + "a.href=B+'/share/file?k='+encodeURIComponent(f.k);"
                + "a.innerHTML='<b>'+esc(f.n)+'</b><br><span class=dim>'+esc(f.g)+' · '+sz(f.s)+'</span>';"
                + "list.appendChild(a);});"
                + "}catch(e){list.innerHTML='<p class=hint>讀取失敗，請重新整理。</p>';}};"
                + "x.onerror=function(){list.innerHTML='<p class=hint>連線中斷，請確認電視仍在領取頁。</p>';};"
                + "x.send();}"
                + "load();"
                + "</script>";
    }
}
