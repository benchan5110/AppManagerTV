package com.doubao.tvappmanager

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.TreeSet
import java.util.zip.ZipFile

/**
 * v7.4「安全更新」：
 *
 * 電視上出現 There was a problem parsing the package. 之後，只靠
 * 「下載完就丟給安裝器」是不夠的 —— 系統解析失敗時只會回一句廢話，沒有人知是邊一環壞。
 * 這個類把「安裝之前應該問清楚的事」集中一處：
 *
 *  1. 檔案完整性：ZIP 中央目錄讀得完（截斷會拋 IOException）、
 *     必須有 AndroidManifest.xml 與 classes.dex；
 *  2. 真的解析得開：getPackageArchiveInfo 拿得到 PackageInfo；
 *  3. 包名與版本：必須是 com.doubao.tvappmanager 且 versionCode 比現時大；
 *  4. 簽名一致：APK 簽證書 SHA-256 必須與已安裝版本完全相同 ——
 *     這一關擋的是「被換過的 APK」，同時也預先排除系統那句
 *     INSTALL_FAILED_UPDATE_INCOMPATIBLE；
 *  5. 空間夠：安裝時系統要再展開一份，至少要 apk 大小 ×2 + 4 MB 可用。
 *
 * 另外提供 [exportToDownloads]：把校驗通過的 APK 抄一份到公共
 * Downloads/AppManagerTV/。所有 content:// 串流路線都失敗時，
 * 用戶仍然可以用電視的檔案管理器手動裝 —— 這是最後的保底，不再是一句 parse error。
 *
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
object SafeInstall {

    const val OK = 0
    const val E_SDK = 1     // 電視 Android 版本低於 minSdk 21
    const val E_ZIP = 2     // 不是完整 ZIP
    const val E_DEX = 3     // 缺 AndroidManifest.xml 或 classes.dex
    const val E_PARSE = 4   // 系統解析不開
    const val E_PKG = 5     // 包名不符
    const val E_OLD = 6     // versionCode 不比現時大
    const val E_SIG = 7     // 簽名不符（可能被替換）
    const val E_SPACE = 8   // 空間不足

    /** 校驗結果。code == OK 才准安裝。 */
    class Result {
        @JvmField var code: Int = OK
        @JvmField var detail: String = ""
        @JvmField var versionName: String = ""
        @JvmField var versionCode: Int = 0
        @JvmField var bytes: Long = 0
        @JvmField var signerSha: String = ""
        @JvmField var pkgName: String = ""

        fun ok(): Boolean = code == OK
    }

    // ------------------------------------------------------------------ 校驗

    @JvmStatic
    fun preflight(ctx: Context, apk: File?, curCode: Int): Result {
        val r = Result()
        if (apk == null || !apk.isFile) {
            r.code = E_ZIP
            r.detail = "missing"
            return r
        }
        r.bytes = apk.length()
        if (r.bytes <= 0) {
            r.code = E_ZIP
            r.detail = "0 B"
            return r
        }

        // 1. ZIP 結構：能列完中央目錄 = 檔案沒有被截斷
        var hasManifest = false
        var hasDex = false
        var zf: ZipFile? = null
        try {
            zf = ZipFile(apk)
            val en = zf.entries()
            while (en.hasMoreElements()) {
                val e = en.nextElement()
                val n = e.name
                if ("AndroidManifest.xml" == n) hasManifest = true
                else if (n != null && n.startsWith("classes") && n.endsWith(".dex")) hasDex = true
            }
        } catch (t: Throwable) {
            r.code = E_ZIP
            r.detail = t.javaClass.simpleName
            return r
        } finally {
            try { zf?.close() } catch (ignored: Throwable) { }
        }
        if (!hasManifest) {
            r.code = E_DEX
            r.detail = "AndroidManifest.xml"
            return r
        }
        if (!hasDex) {
            r.code = E_DEX
            r.detail = "classes.dex"
            return r
        }

        // 2. 電視版本：minSdk 21，低過就根本裝不上（正是 parse error 的頭號成因）
        if (Build.VERSION.SDK_INT < 21) {
            r.code = E_SDK
            r.detail = Build.VERSION.SDK_INT.toString()
            return r
        }

        // 3. 系統真解析
        val pm = ctx.packageManager
        var pi: PackageInfo? = null
        try {
            pi = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES)
        } catch (t: Throwable) {
            pi = null
        }
        val info = pi
        if (info == null) {
            r.code = E_PARSE
            return r
        }
        r.versionCode = info.versionCode
        r.versionName = if (info.versionName == null) info.versionCode.toString() else info.versionName
        r.pkgName = info.packageName ?: ""

        if (Updater.PKG != info.packageName) {
            r.code = E_PKG
            r.detail = info.packageName ?: "?"
            return r
        }
        if (info.versionCode <= curCode) {
            r.code = E_OLD
            r.detail = info.versionCode.toString() + " <= " + curCode
            return r
        }

        // 4. 簽名比對：與「正在跑的這一版」同一把 key 才准覆蓋
        val own = signerSha(ctx, Updater.PKG)
        val got = signerSha(info.signatures)
        r.signerSha = got
        if (own.isNotEmpty() && got.isNotEmpty() && own != got) {
            r.code = E_SIG
            r.detail = shortSha(got) + " ≠ " + shortSha(own)
            return r
        }

        // 5. 空間
        val need = r.bytes * 2 + 4L * 1024 * 1024
        try {
            val st = StatFs(ctx.filesDir.absolutePath)
            val free = st.availableBytes
            if (free < need) {
                r.code = E_SPACE
                r.detail = Ui.readableSize(free) + " < " + Ui.readableSize(need)
                return r
            }
        } catch (ignored: Throwable) { }
        return r
    }

    /**
     * v9.0：給「掃碼推送」用的寬鬆校驗 —— 只問「這個 APK 到底裝不裝得上」，
     * 不要求是自家包名、也不要求 versionCode 更大（推送過來的多半是第三方 APK）。
     *
     * 仍然保留三關：ZIP 完整（截斷的傳輸最常見）、系統解析得開（parse error 的真正成因）、
     * 空間夠。回傳的 [Result.pkgName] 給 UI 顯示「是哪個 App」。
     */
    @JvmStatic
    fun inspectAny(ctx: Context, apk: File?): Result {
        val r = Result()
        if (apk == null || !apk.isFile) {
            r.code = E_ZIP
            r.detail = "missing"
            return r
        }
        r.bytes = apk.length()
        if (r.bytes <= 0) {
            r.code = E_ZIP
            r.detail = "0 B"
            return r
        }
        var hasManifest = false
        var hasDex = false
        var zf: ZipFile? = null
        try {
            zf = ZipFile(apk)
            val en = zf.entries()
            while (en.hasMoreElements()) {
                val e = en.nextElement()
                val n = e.name
                if ("AndroidManifest.xml" == n) hasManifest = true
                else if (n != null && n.startsWith("classes") && n.endsWith(".dex")) hasDex = true
            }
        } catch (t: Throwable) {
            r.code = E_ZIP
            r.detail = t.javaClass.simpleName
            return r
        } finally {
            try { zf?.close() } catch (ignored: Throwable) { }
        }
        if (!hasManifest) {
            r.code = E_DEX
            r.detail = "AndroidManifest.xml"
            return r
        }
        if (!hasDex) {
            r.code = E_DEX
            r.detail = "classes.dex"
            return r
        }
        var pi: PackageInfo? = null
        try {
            pi = ctx.packageManager.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES)
        } catch (t: Throwable) {
            pi = null
        }
        val info = pi
        if (info == null) {
            r.code = E_PARSE
            return r
        }
        r.versionCode = info.versionCode
        r.versionName = if (info.versionName == null) info.versionCode.toString() else info.versionName
        r.pkgName = info.packageName ?: ""
        r.signerSha = signerSha(info.signatures)

        val need = r.bytes * 2 + 4L * 1024 * 1024
        try {
            val st = StatFs(ctx.filesDir.absolutePath)
            val free = st.availableBytes
            if (free < need) {
                r.code = E_SPACE
                r.detail = Ui.readableSize(free) + " < " + Ui.readableSize(need)
                return r
            }
        } catch (ignored: Throwable) { }
        return r
    }

    /** 取某個已安裝套件的簽證書 SHA-256（十六進位小寫）。 */
    @JvmStatic
    fun signerSha(ctx: Context, pkg: String): String {
        return try {
            val pi = ctx.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            signerSha(pi.signatures)
        } catch (t: Throwable) {
            ""
        }
    }

    private fun signerSha(sigs: Array<Signature>?): String {
        if (sigs == null || sigs.isEmpty()) return ""
        val set = TreeSet<String>()
        for (s in sigs) {
            if (s == null) continue
            try {
                val md = MessageDigest.getInstance("SHA-256")
                md.update(s.toByteArray())
                set.add(hex(md.digest()))
            } catch (ignored: Throwable) { }
        }
        val b = StringBuilder()
        for (s in set) {
            if (b.isNotEmpty()) b.append(' ')
            b.append(s)
        }
        return b.toString()
    }

    private fun hex(d: ByteArray): String {
        val b = StringBuilder(d.size * 2)
        for (x in d) {
            val v = x.toInt() and 0xff
            if (v < 16) b.append('0')
            b.append(Integer.toHexString(v))
        }
        return b.toString()
    }

    private fun shortSha(sha: String?): String {
        if (sha == null) return ""
        if (sha.length < 12) return sha
        return sha.substring(0, 12) + "…"
    }

    // ------------------------------------------------------------------ 交安裝器

    /**
     * v9.7：交系統安裝器的 intent。三個地方一起補：
     *  1. ClipData —— 只靠 FLAG_GRANT_READ_URI_PERMISSION＋setData 在部分
     *     ROM（尤其國產電視盒的舊 packageinstaller）未收到讀取授權，InstallStaging 只抄到
     *     0 個位元組，於是就報 "problem parsing the package"。帶 ClipData 才是官方建議做法；
     *  2. ACTION_VIEW 打頭陣，失敗（無 activity）才退回舊的 ACTION_INSTALL_PACKAGE；
     *  3. 一律 NEW_TASK，由 Receiver 叫出來也不會拋。
     */
    @JvmStatic
    fun installerIntent(uri: Uri): Intent {
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(uri, "application/vnd.android.package-archive")
        i.clipData = ClipData.newRawUri("", uri)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return i
    }

    /** 開系統安裝器；成功回 true。 */
    @JvmStatic
    fun launchInstaller(ctx: Context?, uri: Uri?): Boolean {
        if (ctx == null || uri == null) return false
        return try {
            ctx.startActivity(installerIntent(uri))
            InstallLog.add(ctx, "install", "已交系統安裝器：$uri")
            true
        } catch (first: Throwable) {
            try {
                val i = installerIntent(uri)
                i.action = Intent.ACTION_INSTALL_PACKAGE
                ctx.startActivity(i)
                InstallLog.add(ctx, "install", "ACTION_VIEW 失敗，改 ACTION_INSTALL_PACKAGE 成功")
                true
            } catch (second: Throwable) {
                InstallLog.add(ctx, "install", "開安裝器失敗："
                    + second.javaClass.simpleName
                    + (if (second.message == null) "" else " · " + second.message))
                false
            }
        }
    }

    // ------------------------------------------------------------------ 匯出

    /**
     * 把 APK 抄一份到公共 Downloads/AppManagerTV/，回傳可交給安裝器的 Uri。
     * API 29 起走 MediaStore（不需要任何儲存權限）；之前的版本直接用公共目錄
     * （APK 已申請 WRITE_EXTERNAL_STORAGE maxSdk 28）。
     * 失敗回 null —— 呼叫方要當「只是少了一條備援路」，不是致命錯。
     */
    @JvmStatic
    fun exportToDownloads(ctx: Context, apk: File?, displayName: String?): Uri? {
        if (apk == null || !apk.isFile) return null
        var name = if (displayName == null || displayName.isEmpty())
            "AppManagerTV-" + System.currentTimeMillis() + ".apk" else displayName
        if (!name.lowercase().endsWith(".apk")) name = "$name.apk"

        if (Build.VERSION.SDK_INT >= 29) {
            var out: Uri? = null
            try {
                val v = ContentValues()
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
                v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/AppManagerTV")
                v.put(MediaStore.MediaColumns.IS_PENDING, 1)
                out = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                if (out == null) return null
                copy(apk, ctx.contentResolver.openOutputStream(out))
                val done = ContentValues()
                done.put(MediaStore.MediaColumns.IS_PENDING, 0)
                ctx.contentResolver.update(out, done, null, null)
                return out
            } catch (t: Throwable) {
                try { if (out != null) ctx.contentResolver.delete(out, null, null) } catch (ignored: Throwable) { }
                return null
            }
        }

        val dir = File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS), "AppManagerTV")
        val dst = File(dir, name)
        return try {
            if (!dir.isDirectory && !dir.mkdirs()) return null
            copy(apk, FileOutputStream(dst))
            ApkProvider.uriFor(dst)
        } catch (t: Throwable) {
            null
        }
    }

    @Throws(Exception::class)
    private fun copy(src: File, out: OutputStream?) {
        if (out == null) throw Exception("no stream")
        var input: InputStream? = null
        try {
            input = FileInputStream(src)
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            out.flush()
        } finally {
            try { input?.close() } catch (ignored: Throwable) { }
            try { out.close() } catch (ignored: Throwable) { }
        }
    }

    /** 公共 Downloads 目錄（給「手動安裝」提示用，可能不存在）。 */
    @JvmStatic
    fun downloadsHint(): String = "Downloads/AppManagerTV"
}
