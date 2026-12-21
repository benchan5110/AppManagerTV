package com.doubao.tvappmanager;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * v7.1：線上更新模組重寫（取代 v6.1 的 UpdateChecker）。
 *
 * 舊版在電視上會出現「剖析套件時發生問題」，原因不是系統安裝器壞，而是我們自己交出去的檔案有問題：
 *   1. 只驗長度與 PK 開頭，內容被 CDN 截斷／換成錯誤頁時仍然照樣交安裝器；
 *   2. 下載存 getCacheDir()，系統空間不足時 cache 會被清掉，交出去的 URI 就變成空的；
 *   3. 交安裝器是 ACTION_VIEW + content://，中間任何一環（Grant、欄名、串流長度）出錯，
 *      系統就只回一句「problem parsing the package」，我們完全拿不到原因。
 *
 * 新版做法：
 *   - 下載到 filesDir（不會被當成 cache 清掉），先寫 .part，完成才改名；
 *   - 斷線可以續傳（HTTP Range），不必由 0 開始；
 *   - 三重校驗：位元數 → GitHub 提供的 sha256 digest → PackageManager 真的解析得開；
 *   - 安裝改走 PackageInstaller session（不再經 ContentProvider），成敗由系統回報真實原因。
 */
public final class Updater {

    public static final String OWNER = "benchan5110";
    public static final String REPO = "AppManagerTV";
    public static final String PKG = "com.doubao.tvappmanager";

    private static final String API =
            "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest";
    /** 下載檔名（放 filesDir，不放 cacheDir）。 */
    public static final String TARGET = "update.apk";
    private static final String CACHE_JSON = "release.json";
    private static final long CACHE_FRESH_MS = 5 * 60 * 1000L;      // 5 分鐘內重複查直接吃快取
    private static final long CACHE_FALLBACK_MS = 24 * 3600 * 1000L; // 被限流時最多用一天前的資料

    // ---- 失敗種類：介面層按目前語言翻成文字 ----
    public static final int KIND_UNKNOWN = 0;
    public static final int KIND_HTTP = 1;       // 非 200/403/404
    public static final int KIND_RATE = 2;       // GitHub 403/429 限流
    public static final int KIND_404 = 3;        // repo 或 release 不存在
    public static final int KIND_NOVER = 4;      // JSON 沒有 tag_name
    public static final int KIND_NOAPK = 5;      // release 沒有 .apk 資產
    public static final int KIND_EMPTY = 6;      // 下載到 0 byte
    public static final int KIND_PARTIAL = 7;    // 位元數不符
    public static final int KIND_CANCELLED = 8;  // 使用者取消
    public static final int KIND_HASH = 9;       // sha256 不符
    public static final int KIND_NET = 10;       // 連線層錯誤（DNS、逾時、斷線）
    public static final int KIND_ZIP = 11;       // 不是 ZIP/APK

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

    /** 一個 Release 我們真正需要的欄位。 */
    public static class Release {
        public String tag = "";
        public String version = "";
        public String notes = "";
        public String pageUrl = "";
        public String apkName = "";
        public String apkUrl = "";
        public String sha256 = "";
        public long apkSize = 0;
        public long fetchedAt = 0;

        public boolean hasApk() {
            return apkUrl != null && apkUrl.length() > 0;
        }
    }

    public interface Progress {
        /** percent 可能是 -1（總長未知），介面就只顯示已下載位元數。 */
        void onProgress(int percent, long done, long total);
    }

    public interface Cancel {
        boolean cancelled();
    }

    private Updater() { }

    // ------------------------------------------------------------------ 查

    /**
     * 查最新 release。
     *
     * @param force true = 忽略 5 分鐘快取，真的打一次 API
     */
    public static Release fetch(Context ctx, boolean force) throws Fail {
        File cache = new File(ctx.getCacheDir(), CACHE_JSON);
        if (!force) {
            Release c = readCache(cache, CACHE_FRESH_MS);
            if (c != null) return c;
        }

        HttpURLConnection con = null;
        try {
            con = open(API, 8000, 12000);
            con.setRequestProperty("Accept", "application/vnd.github+json");
            int code = con.getResponseCode();
            if (code == 403 || code == 429) {
                // 限流：手上有一天內的舊資料就先頂著，總比整個功能變紅字好
                Release c = readCache(cache, CACHE_FALLBACK_MS);
                if (c != null) return c;
                throw new Fail(KIND_RATE, String.valueOf(code));
            }
            if (code == 404) throw new Fail(KIND_404, String.valueOf(code));
            if (code != 200) throw new Fail(KIND_HTTP, String.valueOf(code));

            String body = readAll(con.getInputStream());
            Release r = parse(body);
            if (r == null) throw new Fail(KIND_NOVER, "");
            writeCache(cache, body);
            return r;
        } catch (Fail f) {
            throw f;
        } catch (Throwable t) {
            // 沒網絡時也讓一天內的舊資料頂上，避免開機檢查每次都閃紅字
            Release c = readCache(cache, CACHE_FALLBACK_MS);
            if (c != null) return c;
            throw new Fail(KIND_NET, brief(t));
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static Release parse(String body) throws Exception {
        JSONObject root = new JSONObject(body);
        Release r = new Release();
        r.tag = root.optString("tag_name", "");
        r.version = r.tag.startsWith("v") || r.tag.startsWith("V") ? r.tag.substring(1) : r.tag;
        r.pageUrl = root.optString("html_url", "");
        r.notes = cleanNotes(root.optString("body", ""));
        r.fetchedAt = System.currentTimeMillis();
        if (r.version.length() == 0) return null;

        JSONArray assets = root.optJSONArray("assets");
        if (assets != null) {
            JSONObject best = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null) continue;
                String n = a.optString("name", "");
                if (!n.toLowerCase().endsWith(".apk")) continue;
                if (best == null) best = a;
                if (n.startsWith("appmanager-tv-")) { best = a; break; }
            }
            if (best != null) {
                r.apkName = best.optString("name", "");
                r.apkUrl = best.optString("browser_download_url", "");
                r.apkSize = best.optLong("size", 0);
                String dg = best.optString("digest", "");
                int colon = dg.indexOf(':');
                if (colon > 0 && dg.substring(0, colon).equalsIgnoreCase("sha256")) {
                    r.sha256 = dg.substring(colon + 1).trim().toLowerCase();
                }
            }
        }
        return r;
    }

    /** Release 說明是 markdown，直接丟上電視會滿屏 `##` 和表格線，這裡做最小程度的清理。 */
    public static String cleanNotes(String md) {
        if (md == null) return "";
        String s = md.replace("\r", "");
        String[] lines = s.split("\n");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String ln = lines[i].trim();
            if (ln.length() == 0) {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
                continue;
            }
            if (ln.equals("---") || ln.equals("***") || ln.equals("___")) continue;
            if (ln.startsWith("<!--")) continue;
            while (ln.startsWith("#")) ln = ln.substring(1).trim();
            ln = ln.replace("**", "").replace("`", "");
            if (ln.startsWith(">")) ln = ln.substring(1).trim();
            if (ln.startsWith("|")) {
                // 表格：`| a | b |` → `a · b`，分隔線整行丟掉
                if (ln.matches("\\|?[\\s:\\-|]+\\|?")) continue;
                String[] cells = ln.split("\\|");
                StringBuilder row = new StringBuilder();
                for (int c = 0; c < cells.length; c++) {
                    String cell = cells[c].trim();
                    if (cell.length() == 0) continue;
                    if (row.length() > 0) row.append(" · ");
                    row.append(cell);
                }
                ln = row.toString();
            }
            ln = ln.replaceAll("\\[([^\\]]*)\\]\\(([^)]*)\\)", "$1");
            if (ln.length() == 0) continue;
            sb.append(ln).append('\n');
            if (sb.length() > 4000) { sb.append("…\n"); break; }
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------------ 下載

    /**
     * 下載到 target（先寫 target.part，完成才改名）。
     * 支援續傳與取消；完成後做「位元數 + sha256」兩重校驗。
     */
    public static void download(Release r, File target, Progress p, Cancel cancel) throws Fail {
        if (r == null || !r.hasApk()) throw new Fail(KIND_NOAPK, "");
        File part = new File(target.getAbsolutePath() + ".part");
        try {
            if (target.exists() && r.apkSize > 0 && target.length() == r.apkSize
                    && (r.sha256.length() == 0 || r.sha256.equals(sha256(target)))) {
                return;     // 已經有完整且校驗過的檔案
            }
        } catch (Throwable ignored) { }

        if (target.exists()) { try { target.delete(); } catch (Throwable ignored) { } }

        long have = part.exists() ? part.length() : 0;
        if (r.apkSize > 0 && have > r.apkSize) {
            try { part.delete(); } catch (Throwable ignored) { }
            have = 0;
        }

        HttpURLConnection con = null;
        InputStream in = null;
        FileOutputStream out = null;
        try {
            URL url = new URL(r.apkUrl);
            // 自己跟轉址：GitHub 會 302 去 objects.githubusercontent.com，
            // 中間可能換主機名，讓 HttpURLConnection 自動跟會漏 header（尤其 Range）。
            int hops = 0;
            while (true) {
                con = open(url.toString(), 10000, 20000);
                con.setInstanceFollowRedirects(false);
                if (have > 0) con.setRequestProperty("Range", "bytes=" + have + "-");
                int code = con.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = con.getHeaderField("Location");
                    con.disconnect();
                    con = null;
                    if (loc == null) throw new Fail(KIND_HTTP, String.valueOf(code));
                    url = new URL(url, loc);
                    if (++hops > 6) throw new Fail(KIND_HTTP, "redirect");
                    continue;
                }
                if (code == 416) {
                    // 上次留下的 .part 已經超出範圍，丟掉重來
                    try { if (part.exists()) part.delete(); } catch (Throwable ignored) { }
                    have = 0;
                    con.disconnect();
                    con = null;
                    continue;
                }
                if (code == 200) {
                    if (have > 0) { have = 0; }        // 伺服器不支援續傳，從 0 覆蓋
                } else if (code != 206) {
                    throw new Fail(KIND_HTTP, String.valueOf(code));
                }
                break;
            }

            long total = r.apkSize > 0 ? r.apkSize : (have + Math.max(0, con.getContentLength()));
            in = con.getInputStream();
            out = new FileOutputStream(part, have > 0);

            byte[] buf = new byte[16 * 1024];
            long done = have;
            int lastPct = -2;
            int n;
            while ((n = in.read(buf)) > 0) {
                if (cancel != null && cancel.cancelled()) {
                    throw new Fail(KIND_CANCELLED, String.valueOf(done));
                }
                out.write(buf, 0, n);
                done += n;
                int pct = total > 0 ? (int) (done * 100 / total) : -1;
                if (pct > 100) pct = 100;
                if (pct != lastPct) {
                    lastPct = pct;
                    if (p != null) p.onProgress(pct, done, total);
                }
            }
            out.flush();
            out.close();
            out = null;
            in.close();
            in = null;

            long len = part.length();
            if (len <= 0) throw new Fail(KIND_EMPTY, "");
            if (r.apkSize > 0 && len != r.apkSize) {
                throw new Fail(KIND_PARTIAL, String.valueOf(len), String.valueOf(r.apkSize));
            }
            if (r.sha256.length() > 0) {
                String got = sha256(part);
                if (got == null || !got.equalsIgnoreCase(r.sha256)) {
                    try { part.delete(); } catch (Throwable ignored) { }
                    throw new Fail(KIND_HASH, got == null ? "?" : got.substring(0, Math.min(12, got.length())));
                }
            }
            checkZip(part);
            if (target.exists()) { try { target.delete(); } catch (Throwable ignored) { } }
            if (!part.renameTo(target)) {
                // 個別檔案系統不讓 rename 覆蓋，退一步用複製
                copy(part, target);
                try { part.delete(); } catch (Throwable ignored) { }
            }
            if (p != null) p.onProgress(100, target.length(), target.length());
        } catch (Fail f) {
            throw f;
        } catch (Throwable t) {
            throw new Fail(KIND_NET, brief(t));
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (out != null) out.close(); } catch (Throwable ignored) { }
            if (con != null) con.disconnect();
        }
    }

    /** ZIP 標頭必須是 PK\x03\x04：HTML 錯誤頁、JSON 錯誤訊息都不會過。 */
    public static void checkZip(File f) throws Fail {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] head = new byte[4];
            int read = 0;
            while (read < 4) {
                int n = in.read(head, read, 4 - read);
                if (n <= 0) break;
                read += n;
            }
            if (read != 4 || head[0] != 'P' || head[1] != 'K' || head[2] != 3 || head[3] != 4) {
                throw new Fail(KIND_ZIP, "");
            }
        } catch (Fail fe) {
            throw fe;
        } catch (Throwable t) {
            throw new Fail(KIND_ZIP, "");
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    public static String sha256(File f) {
        FileInputStream in = null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            in = new FileInputStream(f);
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < d.length; i++) {
                String h = Integer.toHexString(d[i] & 0xff);
                if (h.length() == 1) sb.append('0');
                sb.append(h);
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    // ------------------------------------------------------------------ 小工具

    private static HttpURLConnection open(String url, int connectMs, int readMs) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(connectMs);
        con.setReadTimeout(readMs);
        con.setRequestProperty("User-Agent", "AppManagerTV-Android/7.1 (+" + REPO + ")");
        con.setRequestProperty("Cache-Control", "no-cache");
        return con;
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
        }
        return new String(bo.toByteArray(), "UTF-8");
    }

    private static void copy(File from, File to) throws Exception {
        FileInputStream in = null;
        FileOutputStream out = null;
        try {
            in = new FileInputStream(from);
            out = new FileOutputStream(to);
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (out != null) out.close(); } catch (Throwable ignored) { }
        }
    }

    private static String brief(Throwable t) {
        String m = t.getLocalizedMessage();
        if (m == null || m.length() == 0) m = t.getClass().getSimpleName();
        return m.length() > 120 ? m.substring(0, 120) + "…" : m;
    }

    private static void writeCache(File f, String body) {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(f);
            out.write(body.getBytes("UTF-8"));
            out.flush();
        } catch (Throwable ignored) {
        } finally {
            try { if (out != null) out.close(); } catch (Throwable ignored) { }
        }
    }

    private static Release readCache(File f, long maxAge) {
        try {
            if (!f.isFile() || f.length() == 0) return null;
            if (System.currentTimeMillis() - f.lastModified() > maxAge) return null;
            FileInputStream in = new FileInputStream(f);
            String body = readAll(in);
            Release r = parse(body);
            if (r != null) r.fetchedAt = f.lastModified();
            return r;
        } catch (Throwable t) {
            return null;
        }
    }

    /** "7.10" 對 "7.9" 要判對：逐段比數字，不是字典序。 */
    public static int compareVersion(String a, String b) {
        String[] pa = a == null ? new String[0] : a.split("\\.");
        String[] pb = b == null ? new String[0] : b.split("\\.");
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