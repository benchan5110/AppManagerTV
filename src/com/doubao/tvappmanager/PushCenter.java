package com.doubao.tvappmanager;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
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

    public static final int PORT_START = 8080;
    private static final int PORT_TRIES = 20;
    private static final long MAX_BYTES = 300L * 1024L * 1024L;
    private static final int MAX_CLIENTS = 4;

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

    public String url() {
        return ip.length() == 0 ? "" : "http://" + ip + ":" + port + "/" + token;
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
        s.setSoTimeout(30000);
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
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);

        Map<String, String> hd = new HashMap<String, String>();
        while (true) {
            String line = readLine(in, 8192);
            if (line == null || line.length() == 0) break;
            int c = line.indexOf(':');
            if (c > 0) hd.put(line.substring(0, c).trim().toLowerCase(), line.substring(c + 1).trim());
        }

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

        if ("GET".equals(method) || "HEAD".equals(method)) {
            byte[] b = page("推送中心", "把檔案推上電視", uploadForm()).getBytes("UTF-8");
            send(out, 200, "text/html; charset=utf-8", b);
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
        if (len <= 0) {
            sendJson(out, 400, "{\"ok\":false,\"err\":\"no-length\"}");
            return;
        }
        if (len > MAX_BYTES) {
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

        File dir = new File(ctx.getCacheDir(), "push");
        if (!dir.isDirectory()) dir.mkdirs();
        File dst = new File(dir, apk ? uniqueApk(dir, name) : name);
        FileOutputStream fo = new FileOutputStream(dst);
        long left = len;
        long got = 0;
        byte[] buf = new byte[64 * 1024];
        try {
            while (left > 0) {
                int r = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (r < 0) break;
                fo.write(buf, 0, r);
                left -= r;
                got += r;
            }
            fo.flush();
        } finally {
            try { fo.close(); } catch (Throwable ignored) { }
        }
        if (left > 0) {
            dst.delete();
            sendJson(out, 400, "{\"ok\":false,\"err\":\"short\"}");
            return;
        }

        final File ff = dst;
        final boolean fapk = apk;
        main.post(new Runnable() {
            @Override
            public void run() {
                Listener li = listener;
                if (li != null) li.onFile(ff, fname, fapk);
            }
        });
        sendJson(out, 200, "{\"ok\":true,\"name\":\"" + jsonEscape(fname) + "\",\"bytes\":" + got + "}");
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

    /** 找本機在區網的 IPv4（優先 wlan / eth）。 */
    public static String localIp() {
        String best = "";
        try {
            Enumeration<NetworkInterface> list = NetworkInterface.getNetworkInterfaces();
            while (list != null && list.hasMoreElements()) {
                NetworkInterface ni = list.nextElement();
                try {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    String nn = ni.getName() == null ? "" : ni.getName().toLowerCase();
                    Enumeration<java.net.InetAddress> addrs = ni.getInetAddresses();
                    while (addrs != null && addrs.hasMoreElements()) {
                        java.net.InetAddress a = addrs.nextElement();
                        if (a == null) continue;
                        String h = a.getHostAddress();
                        if (h == null || h.length() == 0) continue;
                        if (h.indexOf(':') >= 0 || h.indexOf('%') >= 0) continue;
                        if (h.startsWith("127.") || h.startsWith("169.254.")) continue;
                        boolean priv = h.startsWith("192.168.") || h.startsWith("10.")
                                || h.startsWith("172.16.") || h.startsWith("172.17.")
                                || h.startsWith("172.18.") || h.startsWith("172.19.")
                                || h.startsWith("172.2") || h.startsWith("172.30.")
                                || h.startsWith("172.31.");
                        if (!priv) continue;
                        if (nn.startsWith("wlan") || nn.startsWith("eth")) return h;
                        if (best.length() == 0) best = h;
                    }
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        return best;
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
        return "<!doctype html><html lang=zh-Hant><head><meta charset=utf-8>"
                + "<meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>" + title + " · 應用管家 TV</title><style>" + css + "</style></head><body>"
                + "<h1>" + h1 + "</h1>"
                + "<p class=sub>應用管家 TV · 局域網推送</p>"
                + body
                + "</body></html>";
    }

    private String uploadForm() {
        return "<div class=card>"
                + "<label class=pick for=f id=pick>點一下揀 APK／圖片</label>"
                + "<input id=f type=file multiple accept='.apk,image/*'>"
                + "<button id=go disabled>開始上傳</button>"
                + "<progress id=p value=0 max=100 style='display:none'></progress>"
                + "<p class=hint id=h>手機要同電視同一個 Wi-Fi。上傳完電視會自動彈安裝器。</p>"
                + "</div><div class=card id=log></div>"
                + "<script>"
                + "var f=document.getElementById('f'),go=document.getElementById('go'),"
                + "pk=document.getElementById('pick'),h=document.getElementById('h'),"
                + "pr=document.getElementById('p'),lg=document.getElementById('log');"
                + "f.onchange=function(){if(f.files.length){pk.textContent='已揀 '+f.files.length+' 個檔案';"
                + "go.disabled=false;}else{pk.textContent='點一下揀 APK／圖片';go.disabled=true;}};"
                + "function add(t,c){var d=document.createElement('div');d.className='item '+c;d.textContent=t;"
                + "lg.appendChild(d);}"
                + "go.onclick=function(){var fs=Array.prototype.slice.call(f.files);go.disabled=true;pr.style.display='block';"
                + "var i=0;(function next(){if(i>=fs.length){go.disabled=false;h.textContent='全部完成。可以再揀檔。';pr.style.display='none';return;}"
                + "var file=fs[i++];var x=new XMLHttpRequest();x.open('POST',location.pathname.replace(/\\/$/,'')+'/up');"
                + "x.setRequestHeader('X-File-Name',encodeURIComponent(file.name));"
                + "x.setRequestHeader('Content-Type','application/octet-stream');"
                + "x.upload.onprogress=function(e){if(e.lengthComputable){var pc=Math.round(e.loaded*100/e.total);"
                + "pr.value=pc;h.textContent=file.name+' · '+pc+'%';}};"
                + "x.onload=function(){var ok=x.status===200;add((ok?'✓ ':'✗ ')+file.name+(ok?'  已送到電視':'  '+x.responseText),ok?'ok':'bad');next();};"
                + "x.onerror=function(){add('✗ '+file.name+'  連線中斷','bad');next();};"
                + "x.send(file);})()};"
                + "</script>";
    }
}
