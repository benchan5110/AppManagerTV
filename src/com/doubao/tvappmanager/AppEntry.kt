package com.doubao.tvappmanager

import android.content.pm.ApplicationInfo

/**
 * 單一應用程式的資料模型（v9.9.3 由 Java 改寫成 Kotlin，公開欄位用 @JvmField 保持 Java 端直接取用不變）。
 *
 * v4 把版本號也先算好，避免詳情頁再發 IPC。
 */
class AppEntry(
    @JvmField val info: ApplicationInfo,
    @JvmField val label: String,
    @JvmField val versionName: String,
    @JvmField val versionCode: Int,
    @JvmField val disabled: Boolean,
    @JvmField val installTime: Long,
    @JvmField val size: Long
) {
    @JvmField
    val pkg: String = info.packageName

    @JvmField
    val system: Boolean = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0

    @JvmField
    val apkPath: String = info.sourceDir

    fun versionLabel(): String = if (versionName.isNotEmpty()) versionName else versionCode.toString()

    /** 匯出檔案用的安全檔名。 */
    fun fileName(): String {
        val sb = StringBuilder()
        for (ch in label) {
            sb.append(
                if (ch == '/' || ch == '\\' || ch == ':' || ch == '*' || ch == '?' ||
                    ch == '"' || ch == '<' || ch == '>' || ch == '|'
                ) '_' else ch
            )
        }
        var base = sb.toString().trim()
        if (base.isEmpty()) base = pkg
        return "${base}_$pkg.apk"
    }
}
