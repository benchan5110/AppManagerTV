package com.doubao.tvappmanager;

import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * v7.4「安全更新」：
 *
 * 電視上出現 {@code There was a problem parsing the package.} 之後，只靠
 * 「下載完就丟給安裝器」是不夠的 —— 系統解析失敗時只會回一句廢話，冇人知係邊一環壞。
 * 這個類把「安裝之前應該問清楚的事」集中一處：
 *
 * <ol>
 *   <li><b>檔案完整性</b>：ZIP 中央目錄讀得完（截斷會拋 IOException）、
 *       必須有 {@code AndroidManifest.xml} 與 {@code classes.dex}；</li>
 *   <li><b>真的解析得開</b>：{@code getPackageArchiveInfo} 拿得到 PackageInfo；</li>
 *   <li><b>包名與版本</b>：必須是 {@code com.doubao.tvappmanager} 且 versionCode 比現時大；</li>
 *   <li><b>簽名一致</b>：APK 簽證書 SHA-256 必須與已安裝版本完全相同 ——
 *       這一關擋的是「被換過的 APK」，同時也預先排除系統那句
 *       INSTALL_FAILED_UPDATE_INCOMPATIBLE；</li>
 *   <li><b>空間夠</b>：安裝時系統要再展開一份，至少要 apk 大小 ×2 + 4 MB 可用。</li>
 * </ol>
 *
 * 另外提供 {@link #exportToDownloads}：把校驗通過的 APK 抄一份到公共
 * {@code Downloads/AppManagerTV/}。所有 content:// 串流路線都失敗時，
 * 用戶仍然可以用電視的檔案管理器手動裝 —— 這是最後的保底，不再是一句 parse error。
 */
public final class SafeInstall {

    public static final int OK = 0;
    public static final int E_SDK = 1;     // 電視 Android 版本低於 minSdk 21
    public static final int E_ZIP = 2;     // 不是完整 ZIP
    public static final int E_DEX = 3;     // 缺 AndroidManifest.xml 或 classes.dex
    public static final int E_PARSE = 4;   // 系統解析不開
    public static final int E_PKG = 5;     // 包名不符
    public static final int E_OLD = 6;     // versionCode 不比現時大
    public static final int E_SIG = 7;     // 簽名不符（可能被替換）
    public static final int E_SPACE = 8;   // 空間不足

    /** 校驗結果。code == OK 才准安裝。 */
    public static class Result {
        public int code = OK;
        public String detail = "";
        public String versionName = "";
        public int versionCode = 0;
        public long bytes = 0;
        public String signerSha = "";
        public String pkgName = "";

        public boolean ok() {
            return code == OK;
        }
    }

    private SafeInstall() { }

    // ------------------------------------------------------------------ 校驗

    public static Result preflight(Context ctx, File apk, int curCode) {
        Result r = new Result();
        if (apk == null || !apk.isFile()) {
            r.code = E_ZIP;
            r.detail = "missing";
            return r;
        }
        r.bytes = apk.length();
        if (r.bytes <= 0) {
            r.code = E_ZIP;
            r.detail = "0 B";
            return r;
        }

        // 1. ZIP 結構：能列完中央目錄 = 檔案冇被截斷
        boolean hasManifest = false;
        boolean hasDex = false;
        ZipFile zf = null;
        try {
            zf = new ZipFile(apk);
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if ("AndroidManifest.xml".equals(n)) hasManifest = true;
                else if (n != null && n.startsWith("classes") && n.endsWith(".dex")) hasDex = true;
            }
        } catch (Throwable t) {
            r.code = E_ZIP;
            r.detail = t.getClass().getSimpleName();
            return r;
        } finally {
            try { if (zf != null) zf.close(); } catch (Throwable ignored) { }
        }
        if (!hasManifest) {
            r.code = E_DEX;
            r.detail = "AndroidManifest.xml";
            return r;
        }
        if (!hasDex) {
            r.code = E_DEX;
            r.detail = "classes.dex";
            return r;
        }

        // 2. 電視版本：minSdk 21，低過就根本裝不上（正是 parse error 的頭號成因）
        if (Build.VERSION.SDK_INT < 21) {
            r.code = E_SDK;
            r.detail = String.valueOf(Build.VERSION.SDK_INT);
            return r;
        }

        // 3. 系統真解析
        PackageManager pm = ctx.getPackageManager();
        PackageInfo pi = null;
        try {
            pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        } catch (Throwable t) {
            pi = null;
        }
        if (pi == null) {
            r.code = E_PARSE;
            return r;
        }
        r.versionCode = pi.versionCode;
        r.versionName = pi.versionName == null ? String.valueOf(pi.versionCode) : pi.versionName;
        r.pkgName = pi.packageName == null ? "" : pi.packageName;

        if (!Updater.PKG.equals(pi.packageName)) {
            r.code = E_PKG;
            r.detail = pi.packageName == null ? "?" : pi.packageName;
            return r;
        }
        if (pi.versionCode <= curCode) {
            r.code = E_OLD;
            r.detail = pi.versionCode + " <= " + curCode;
            return r;
        }

        // 4. 簽名比對：與「正在跑的這一版」同一把 key 才准覆蓋
        String own = signerSha(ctx, Updater.PKG);
        String got = signerSha(pi.signatures);
        r.signerSha = got;
        if (own.length() > 0 && got.length() > 0 && !own.equals(got)) {
            r.code = E_SIG;
            r.detail = shortSha(got) + " ≠ " + shortSha(own);
            return r;
        }

        // 5. 空間
        long need = r.bytes * 2 + 4L * 1024 * 1024;
        try {
            StatFs st = new StatFs(ctx.getFilesDir().getAbsolutePath());
            long free = st.getAvailableBytes();
            if (free < need) {
                r.code = E_SPACE;
                r.detail = Ui.readableSize(free) + " < " + Ui.readableSize(need);
                return r;
            }
        } catch (Throwable ignored) { }
        return r;
    }

    /**
     * v9.0：給「掃碼推送」用的寬鬆校驗 —— 只問「這個 APK 到底裝不裝得上」，
     * 不要求是自家包名、也不要求 versionCode 更大（推送過來的多半是第三方 APK）。
     *
     * <p>仍然保留三關：ZIP 完整（截斷的傳輸最常見）、系統解析得開（parse error 的真正成因）、
     * 空間夠。回傳的 {@link Result#pkgName} 給 UI 顯示「係邊個 App」。</p>
     */
    public static Result inspectAny(Context ctx, File apk) {
        Result r = new Result();
        if (apk == null || !apk.isFile()) {
            r.code = E_ZIP;
            r.detail = "missing";
            return r;
        }
        r.bytes = apk.length();
        if (r.bytes <= 0) {
            r.code = E_ZIP;
            r.detail = "0 B";
            return r;
        }
        boolean hasManifest = false;
        boolean hasDex = false;
        ZipFile zf = null;
        try {
            zf = new ZipFile(apk);
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if ("AndroidManifest.xml".equals(n)) hasManifest = true;
                else if (n != null && n.startsWith("classes") && n.endsWith(".dex")) hasDex = true;
            }
        } catch (Throwable t) {
            r.code = E_ZIP;
            r.detail = t.getClass().getSimpleName();
            return r;
        } finally {
            try { if (zf != null) zf.close(); } catch (Throwable ignored) { }
        }
        if (!hasManifest) {
            r.code = E_DEX;
            r.detail = "AndroidManifest.xml";
            return r;
        }
        if (!hasDex) {
            r.code = E_DEX;
            r.detail = "classes.dex";
            return r;
        }
        PackageInfo pi = null;
        try {
            pi = ctx.getPackageManager()
                    .getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        } catch (Throwable t) {
            pi = null;
        }
        if (pi == null) {
            r.code = E_PARSE;
            return r;
        }
        r.versionCode = pi.versionCode;
        r.versionName = pi.versionName == null ? String.valueOf(pi.versionCode) : pi.versionName;
        r.pkgName = pi.packageName == null ? "" : pi.packageName;
        r.signerSha = signerSha(pi.signatures);

        long need = r.bytes * 2 + 4L * 1024 * 1024;
        try {
            StatFs st = new StatFs(ctx.getFilesDir().getAbsolutePath());
            long free = st.getAvailableBytes();
            if (free < need) {
                r.code = E_SPACE;
                r.detail = Ui.readableSize(free) + " < " + Ui.readableSize(need);
                return r;
            }
        } catch (Throwable ignored) { }
        return r;
    }

    /** 取某個已安裝套件的簽證書 SHA-256（十六進位小寫）。 */
    public static String signerSha(Context ctx, String pkg) {
        try {
            PackageInfo pi = ctx.getPackageManager()
                    .getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
            return signerSha(pi.signatures);
        } catch (Throwable t) {
            return "";
        }
    }

    private static String signerSha(Signature[] sigs) {
        if (sigs == null || sigs.length == 0) return "";
        TreeSet<String> set = new TreeSet<String>();
        for (Signature s : sigs) {
            if (s == null) continue;
            try {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                md.update(s.toByteArray());
                set.add(hex(md.digest()));
            } catch (Throwable ignored) { }
        }
        StringBuilder b = new StringBuilder();
        for (String s : set) {
            if (b.length() > 0) b.append(' ');
            b.append(s);
        }
        return b.toString();
    }

    private static String hex(byte[] d) {
        StringBuilder b = new StringBuilder(d.length * 2);
        for (byte x : d) {
            int v = x & 0xff;
            if (v < 16) b.append('0');
            b.append(Integer.toHexString(v));
        }
        return b.toString();
    }

    private static String shortSha(String sha) {
        if (sha == null || sha.length() < 12) return sha == null ? "" : sha;
        return sha.substring(0, 12) + "…";
    }

    // ------------------------------------------------------------------ 交安裝器

    /**
     * v9.7：交系統安裝器的 intent。三個地方一起補：
     * <ol>
     *   <li>{@code ClipData} —— 只靠 {@code FLAG_GRANT_READ_URI_PERMISSION}＋setData 在部分
     *       ROM（尤其國產電視盒的舊 packageinstaller）收唔到讀取授權，InstallStaging 只抄到
     *       0 個位元組，於是就報 "problem parsing the package"。帶 ClipData 才是官方建議做法；</li>
     *   <li>{@code ACTION_VIEW} 打頭陣，失敗（無 activity）才退回舊的 {@code ACTION_INSTALL_PACKAGE}；</li>
     *   <li>一律 {@code NEW_TASK}，由 Receiver 叫出來也不會拋。</li>
     * </ol>
     */
    public static android.content.Intent installerIntent(Uri uri) {
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.setClipData(android.content.ClipData.newRawUri("", uri));
        i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    /** 開系統安裝器；成功回 true。 */
    public static boolean launchInstaller(Context ctx, Uri uri) {
        if (ctx == null || uri == null) return false;
        try {
            ctx.startActivity(installerIntent(uri));
            InstallLog.add(ctx, "install", "已交系統安裝器：" + uri);
            return true;
        } catch (Throwable first) {
            try {
                android.content.Intent i = installerIntent(uri);
                i.setAction(android.content.Intent.ACTION_INSTALL_PACKAGE);
                ctx.startActivity(i);
                InstallLog.add(ctx, "install", "ACTION_VIEW 失敗，改 ACTION_INSTALL_PACKAGE 成功");
                return true;
            } catch (Throwable second) {
                InstallLog.add(ctx, "install", "開安裝器失敗："
                        + second.getClass().getSimpleName()
                        + (second.getMessage() == null ? "" : (" · " + second.getMessage())));
                return false;
            }
        }
    }

    // ------------------------------------------------------------------ 匯出

    /**
     * 把 APK 抄一份到公共 {@code Downloads/AppManagerTV/}，回傳可交給安裝器的 Uri。
     * API 29 起走 MediaStore（不需要任何儲存權限）；之前的版本直接用公共目錄
     * （APK 已申請 WRITE_EXTERNAL_STORAGE maxSdk 28）。
     * 失敗回 null —— 呼叫方要當「只是少了一條備援路」，不是致命錯。
     */
    public static Uri exportToDownloads(Context ctx, File apk, String displayName) {
        if (apk == null || !apk.isFile()) return null;
        String name = displayName == null || displayName.length() == 0
                ? "AppManagerTV-" + System.currentTimeMillis() + ".apk" : displayName;
        if (!name.toLowerCase().endsWith(".apk")) name = name + ".apk";

        if (Build.VERSION.SDK_INT >= 29) {
            Uri out = null;
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE,
                        "application/vnd.android.package-archive");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/AppManagerTV");
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                out = ctx.getContentResolver()
                        .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (out == null) return null;
                copy(apk, ctx.getContentResolver().openOutputStream(out));
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                ctx.getContentResolver().update(out, done, null, null);
                return out;
            } catch (Throwable t) {
                try { if (out != null) ctx.getContentResolver().delete(out, null, null); }
                catch (Throwable ignored) { }
                return null;
            }
        }

        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "AppManagerTV");
        File dst = new File(dir, name);
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            copy(apk, new FileOutputStream(dst));
            return ApkProvider.uriFor(dst);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void copy(File src, OutputStream out) throws Exception {
        if (out == null) throw new Exception("no stream");
        InputStream in = null;
        try {
            in = new FileInputStream(src);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { out.close(); } catch (Throwable ignored) { }
        }
    }

    /** 公共 Downloads 目錄（給「手動安裝」提示用，可能不存在）。 */
    public static String downloadsHint() {
        return "Downloads/AppManagerTV";
    }
}