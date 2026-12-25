package com.doubao.tvappmanager;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * v8.0：把「設定」與「已安裝清單」變成可以帶走的檔案。
 *
 * 兩個用途：
 * <ol>
 *   <li><b>設定備份／還原</b> —— 換電視、洗機、或者手多多改壞了，可以一鍵匯出成 JSON
 *       （白名單：主題、排序、欄位、分類、縮放、語言、自動檢查、安全更新、收藏），
 *       再用系統檔案選擇器揀回來還原。刻意<b>不</b>備份更新暫存與下載狀態。</li>
 *   <li><b>應用清單 CSV</b> —— 名稱、包名、版本、大小、安裝日期、類型、狀態，
 *       Excel／Google Sheets 直接開得，方便同人對名或者查「邊個佔位」。</li>
 * </ol>
 *
 * 匯出全部寫到 {@code Downloads/AppManagerTV/}：API 29 起走 MediaStore（零權限），
 * 更早版本用公共目錄 + 已有的 WRITE_EXTERNAL_STORAGE (maxSdk 28)。
 */
public final class SettingsBackup {

    public static final String FOLDER = "AppManagerTV";
    private static final String PREF_FILE = "appmgr";

    /** 會備份的 key（其餘一律不碰，尤其 ui 暫存、update 狀態）。 */
    private static final String[] KEYS = {
            "theme_index", "sort_mode", "cols_mode", "show_size", "anim_on",
            "start_cat", "favs", "auto_update", "lang_mode", "ui_scale", "safe_update"
    };

    private SettingsBackup() { }

    // ------------------------------------------------------------------ 匯出設定

    /** @return 成功時回傳寫入的檔名，失敗回傳 null。 */
    public static String exportSettings(Context ctx) {
        JSONObject root = new JSONObject();
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
            Map<String, ?> all = p.getAll();
            JSONObject data = new JSONObject();
            for (int i = 0; i < KEYS.length; i++) {
                String k = KEYS[i];
                if (!all.containsKey(k)) continue;
                Object v = all.get(k);
                if (v != null) data.put(k, String.valueOf(v));
            }
            root.put("app", "AppManagerTV");
            root.put("schema", 1);
            root.put("savedAt", System.currentTimeMillis());
            root.put("version", versionName(ctx));
            root.put("settings", data);
        } catch (Throwable t) {
            return null;
        }
        String name = "appmgr_settings_" + stamp() + ".json";
        return writeText(ctx, name, root.toString(), "application/json") ? name : null;
    }

    /** 由 SAF 揀回來的 JSON 還原。@return 還原了幾個 key，失敗回 -1。 */
    public static int importSettings(Context ctx, InputStream in) {
        if (in == null) return -1;
        int n = 0;
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) bos.write(buf, 0, r);
            JSONObject root = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
            JSONObject data = root.optJSONObject("settings");
            if (data == null) data = root;   // 容錯：直接給 settings 內容也收
            SharedPreferences.Editor ed =
                    ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE).edit();
            Iterator<String> it = data.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!allowed(k)) continue;
                String v = data.optString(k, null);
                if (v == null) continue;
                Object cur = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                        .getAll().get(k);
                if (cur instanceof Boolean) {
                    ed.putBoolean(k, Boolean.parseBoolean(v));
                } else if (cur instanceof Integer || looksInt(v)) {
                    try { ed.putInt(k, Integer.parseInt(v.trim())); }
                    catch (Throwable t) { ed.putString(k, v); }
                } else {
                    ed.putString(k, v);
                }
                n++;
            }
            ed.apply();
        } catch (Throwable t) {
            return -1;
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
        }
        return n;
    }

    private static boolean allowed(String k) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(k)) return true;
        return false;
    }

    private static boolean looksInt(String v) {
        String s = v.trim();
        if (s.length() == 0 || s.length() > 10) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (i == 0 && c == '-') continue;
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ 清單 CSV

    /** @return 成功時回傳寫入的檔名，失敗回傳 null。 */
    public static String exportAppsCsv(Context ctx, List<AppEntry> apps) {
        StringBuilder sb = new StringBuilder();
        sb.append("Name,Package,Version,VersionCode,Size,Bytes,Installed,Type,State\n");
        int n = 0;
        for (int i = 0; apps != null && i < apps.size(); i++) {
            AppEntry e = apps.get(i);
            sb.append(csv(e.label)).append(',')
                    .append(csv(e.pkg)).append(',')
                    .append(csv(e.versionLabel())).append(',')
                    .append(e.versionCode).append(',')
                    .append(csv(Ui.readableSize(e.size))).append(',')
                    .append(e.size).append(',')
                    .append(csv(Ui.date(e.installTime))).append(',')
                    .append(csv(ctx.getString(e.system ? R.string.type_system : R.string.type_user)))
                    .append(',')
                    .append(csv(ctx.getString(e.disabled ? R.string.state_off : R.string.state_on)))
                    .append('\n');
            n++;
        }
        if (n == 0) return null;
        String name = "appmgr_apps_" + stamp() + ".csv";
        return writeText(ctx, name, sb.toString(), "text/csv") ? name : null;
    }

    private static String csv(String v) {
        if (v == null) return "";
        String s = v.replace("\"", "\"\"");
        if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0) {
            s = "\"" + s + "\"";
        }
        return s;
    }

    private static String stamp() {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US);
        return f.format(new java.util.Date());
    }

    private static String versionName(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "?";
        }
    }

    // ------------------------------------------------------------------ 落地

    /** v9.0：把任意純文字（例如設備診斷報告）寫到 Downloads/AppManagerTV/。 */
    public static String exportText(Context ctx, String name, String content, String mime) {
        if (name == null || name.length() == 0 || content == null) return null;
        return writeText(ctx, name, content, mime == null ? "text/plain" : mime) ? name : null;
    }

    private static boolean writeText(Context ctx, String name, String content, String mime) {
        File tmp = new File(ctx.getCacheDir(), "export.tmp");
        OutputStream fo = null;
        try {
            fo = new FileOutputStream(tmp);
            fo.write(content.getBytes("UTF-8"));
            fo.flush();
        } catch (Throwable t) {
            return false;
        } finally {
            try { if (fo != null) fo.close(); } catch (Throwable ignored) { }
        }
        boolean ok = put(ctx, tmp, name, mime);
        try { tmp.delete(); } catch (Throwable ignored) { }
        return ok;
    }

    private static boolean put(Context ctx, File src, String name, String mime) {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = null;
            InputStream in = null;
            OutputStream out = null;
            try {
                uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return false;
                out = cr.openOutputStream(uri);
                if (out == null) {
                    cr.delete(uri, null, null);
                    return false;
                }
                in = new FileInputStream(src);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
                ContentValues ready = new ContentValues();
                ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(uri, ready, null, null);
                return true;
            } catch (Throwable t) {
                if (uri != null) {
                    try { cr.delete(uri, null, null); } catch (Throwable ignored) { }
                }
                return false;
            } finally {
                try { if (in != null) in.close(); } catch (Throwable ignored) { }
                try { if (out != null) out.close(); } catch (Throwable ignored) { }
            }
        }

        // API < 29：公共 Downloads 目錄（已有 WRITE_EXTERNAL_STORAGE maxSdk 28）
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), FOLDER);
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        File dst = new File(dir, name);
        InputStream in = null;
        OutputStream out = null;
        try {
            in = new FileInputStream(src);
            out = new FileOutputStream(dst);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (out != null) out.close(); } catch (Throwable ignored) { }
        }
    }
}