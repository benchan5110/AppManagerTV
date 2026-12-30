package com.doubao.tvappmanager

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * 只讀的 APK 提供者。
 * Android 7 起禁止用 file:// 把檔案交給別的 App，所以要安裝本機 APK 必須有 ContentProvider。
 * 這裡只放行 .apk 檔，其餘一律拒絕。
 *
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
class ApkProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    @Throws(FileNotFoundException::class)
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        // 只讀；收到寫入模式一律拒絕
        if (mode.contains("w") || mode.contains("t")) {
            throw FileNotFoundException("read only")
        }
        var path = uri.path ?: throw FileNotFoundException("no path")
        if (path.startsWith("/")) path = path.substring(1)
        val f = File(path)
        if (!f.isFile || !f.exists()) throw FileNotFoundException(path)
        if (!f.name.lowercase().endsWith(".apk")) {
            throw FileNotFoundException("only apk")
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"

    /**
     * v6.2：之前 query 直接回 null。部分安裝器（尤其第三方 ROM 的 package installer）
     * 會先問 DISPLAY_NAME / SIZE 才開檔，拿到 null 就報「無法開啟檔案」。
     * 現在按 OpenableColumns 回一個只有一列的光標。
     */
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val f = fileOf(uri)
        if (f == null || !f.isFile) return null
        val cols: Array<out String> = if (projection == null || projection.isEmpty()) {
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        } else {
            projection
        }
        val c = MatrixCursor(cols as Array<String>, 1)
        val row = arrayOfNulls<Any>(cols.size)
        for (i in cols.indices) {
            if (OpenableColumns.DISPLAY_NAME == cols[i]) row[i] = f.name
            else if (OpenableColumns.SIZE == cols[i]) row[i] = f.length()
            else row[i] = null
        }
        c.addRow(row as Array<Any?>)
        return c
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val AUTHORITY = "com.doubao.tvappmanager.apk"

        @JvmStatic
        fun uriFor(f: File): Uri {
            return Uri.parse("content://$AUTHORITY/" + Uri.encode(f.absolutePath, "/"))
        }

        private fun fileOf(uri: Uri): File? {
            return try {
                var path = uri.path ?: return null
                if (path.startsWith("/")) path = path.substring(1)
                File(path)
            } catch (t: Throwable) {
                null
            }
        }
    }
}
