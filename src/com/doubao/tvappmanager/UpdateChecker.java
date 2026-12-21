package com.doubao.tvappmanager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 內建更新：直接查 GitHub Releases（benchan5110/AppManagerTV）。
 * 只讀公開 API，不需要 token；用的是純 Framework（HttpURLConnection + org.json），沒有第三方依賴。
 */
public final class UpdateChecker {

    public static final String OWNER = "benchan5110";
    public static final String REPO = "AppManagerTV";
    private static final String API =
            "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest";

    public static class Info {
        public String tag;          // v6.1
        public String version;      // 6.1
        public String apkUrl;       // 下載連結
        public String apkName;
        public long apkSize;
        public String notes;        // Release 說明
    }

    public interface Progress {
        void onProgress(int percent);
    }

    // v7.0：錯誤改用代碼往外丟，介面層才能按目前語言翻成文字。
    // 舊版直接在這裡寫死中文 exception message，切到 English 時會夾著一行中文。
    public static final int KIND_UNKNOWN = 0;
    public static final int KIND_HTTP = 1;
    public static final int KIND_RATE = 2;
    public static final int KIND_404 = 3;
    public static final int KIND_NOVER = 4;
    public static final int KIND_NOAPK = 5;
    public static final int KIND_EMPTY = 6;
    public static final int KIND_PARTIAL = 7;

    public static class Fail extends Exception {
        public final int kind;
        public final String detail;
        public final String detail2;

        Fail(int kind, String detail) {
            this(kind, detail, null);
        }

        Fail(int kind, String detail, String detail2) {
            super(detail == null ? "" : detail);
            this.kind = kind;
            this.detail = detail;
            this.detail2 = detail2;
        }
    }

    private UpdateChecker() { }

    /** 讀最新 release。失敗會拋例外，由呼叫方顯示原因。 */
    public static Info fetchLatest() throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", "AppManagerTV-Android");
            c.setRequestProperty("Accept", "application/vnd.github+json");
            int code = c.getResponseCode();
            if (code == 403) throw new Fail(KIND_RATE, "403");
            if (code == 404) throw new Fail(KIND_404, "404");
            if (code != 200) throw new Fail(KIND_HTTP, String.valueOf(code));

            String body = readAll(c.getInputStream());
            JSONObject root = new JSONObject(body);

            Info info = new Info();
            info.tag = root.optString("tag_name", "");
            info.version = info.tag.startsWith("v") ? info.tag.substring(1) : info.tag;
            String notes = root.optString("body", "");
            if (notes.length() > 900) notes = notes.substring(0, 900) + "…";
            info.notes = notes;

            JSONArray assets = root.optJSONArray("assets");
            if (assets != null) {
                JSONObject best = null;
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String n = a.optString("name", "");
                    if (!n.toLowerCase().endsWith(".apk")) continue;
                    if (best == null) best = a;
                    // 優先揀 appmanager-tv-*.apk
                    if (n.startsWith("appmanager-tv-")) { best = a; break; }
                }
                if (best != null) {
                    info.apkName = best.optString("name", "");
                    info.apkUrl = best.optString("browser_download_url", "");
                    info.apkSize = best.optLong("size", 0);
                }
            }
            if (info.version.length() == 0) throw new Fail(KIND_NOVER, "");
            if (info.apkUrl == null || info.apkUrl.length() == 0) {
                throw new Fail(KIND_NOAPK, "");
            }
            return info;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /**
     * 下載 APK 到 target，回傳實際位元數。
     *
     * v6.2 修兩個實機一定會遇到的問題：
     *  1) GitHub 的資產會 302 到 objects.githubusercontent.com，那個 response 沒有 Content-Length，
     *     getContentLength() 回 -1 → 進度條永遠停在 0%。現在用 release 記錄的檔案大小當後備總長。
     *  2) 連線中途斷掉會留下半個檔案，舊版照樣當成 APK 交安裝器 → 系統報「剖析套件時發生問題」。
     *     現在下載完先比對位元數，不符就刪檔並報錯。
     */
    public static long download(String url, File target, long expectSize, Progress p) throws Exception {
        HttpURLConnection c = null;
        InputStream in = null;
        FileOutputStream out = null;
        boolean ok = false;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "AppManagerTV-Android");
            int code = c.getResponseCode();
            if (code != 200) throw new Fail(KIND_HTTP, String.valueOf(code));
            // minSdk 21：getContentLengthLong() 要 API 24；跟隨轉址後可能拿不到長度
            long total = c.getContentLength();
            if (total <= 0) total = expectSize;

            in = c.getInputStream();
            out = new FileOutputStream(target);
            byte[] buf = new byte[16 * 1024];
            long done = 0;
            int lastPct = -1;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (p != null && total > 0) {
                    int pct = (int) (done * 100 / total);
                    if (pct > 100) pct = 100;
                    if (pct != lastPct) {
                        lastPct = pct;
                        p.onProgress(pct);
                    }
                }
            }
            out.flush();

            if (done <= 0) throw new Fail(KIND_EMPTY, "");
            if (expectSize > 0 && done != expectSize) {
                throw new Fail(KIND_PARTIAL, String.valueOf(done), String.valueOf(expectSize));
            }
            ok = true;
            return done;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (out != null) out.close(); } catch (Throwable ignored) { }
            if (c != null) c.disconnect();
            if (!ok) {
                try { if (target.exists()) target.delete(); } catch (Throwable ignored) { }
            }
        }
    }

    /** 檢查檔案是不是一個真的 APK（ZIP 開頭必須是 PK\x03\x04）。 */
    public static boolean looksLikeApk(File f) {
        if (f == null || !f.exists() || f.length() < 1024) return false;
        java.io.FileInputStream in = null;
        try {
            in = new java.io.FileInputStream(f);
            byte[] head = new byte[4];
            int read = 0;
            while (read < 4) {
                int r = in.read(head, read, 4 - read);
                if (r <= 0) break;
                read += r;
            }
            return read == 4 && head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4;
        } catch (Throwable t) {
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    private static String readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    /** "6.10" 對 "6.9" 要判對，所以逐段比數字，不是字典序。 */
    public static int compareVersion(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? toInt(pa[i]) : 0;
            int vb = i < pb.length ? toInt(pb[i]) : 0;
            if (va != vb) return va > vb ? 1 : -1;
        }
        return 0;
    }

    private static int toInt(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '0' && ch <= '9') sb.append(ch);
            else break;
        }
        if (sb.length() == 0) return 0;
        try {
            return Integer.parseInt(sb.toString());
        } catch (Throwable t) {
            return 0;
        }
    }
}