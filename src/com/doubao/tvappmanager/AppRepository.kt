package com.doubao.tvappmanager

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import java.io.File
import java.text.Collator
import java.util.Locale

/**
 * 讀取已安裝應用、記錄最近使用、啟動/停止應用。
 *
 * v4 效能重點：舊版每個應用要 3 次 IPC（launchIntent、getPackageInfo、enabledSetting），
 * 100 個應用就是 300 次。現在固定 3 次：
 *   1) getInstalledPackages —— 一次拿到版本、安裝時間、split 清單；
 *   2) queryIntentActivities(LAUNCHER, MATCH_DISABLED_COMPONENTS)
 *   3) queryIntentActivities(LEANBACK_LAUNCHER, 同上)
 *
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
class AppRepository(context: Context) {

    private val ctx: Context = context.applicationContext
    private val pm: PackageManager = ctx.packageManager
    private val prefs: SharedPreferences = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun pm(): PackageManager = pm

    fun loadAll(): List<AppEntry> {
        val out = ArrayList<AppEntry>()

        val infos = HashMap<String, PackageInfo>()
        try {
            val all = pm.getInstalledPackages(0)
            if (all != null) {
                for (pi in all) {
                    if (pi != null && pi.applicationInfo != null) {
                        infos[pi.packageName] = pi
                    }
                }
            }
        } catch (t: Throwable) {
            return out
        }

        val merged = queryLaunchable()

        val self = ctx.packageName
        for ((_, pi) in infos) {
            val ai: ApplicationInfo = pi.applicationInfo ?: continue
            if (self == ai.packageName) continue
            if (!merged.contains(ai.packageName)) continue

            var cs: CharSequence? = null
            try { cs = ai.loadLabel(pm) } catch (ignored: Throwable) { }
            val label = if (cs == null || cs.isEmpty()) ai.packageName else cs.toString()

            var size = lengthOf(ai.sourceDir)
            val splits = ai.splitSourceDirs
            if (splits != null) {
                for (s in splits) size += lengthOf(s)
            }

            out.add(AppEntry(ai, label, pi.versionName ?: "", pi.versionCode,
                !ai.enabled, pi.firstInstallTime, size))
        }

        val collator = Collator.getInstance(Locale.CHINA)
        out.sortWith(Comparator { a, b -> collator.compare(a.label, b.label) })
        return out
    }

    private fun lengthOf(path: String?): Long {
        if (path == null) return 0L
        return try {
            val f = File(path)
            if (f.exists()) f.length() else 0L
        } catch (t: Throwable) {
            0L
        }
    }

    /** 一次查詢拿到所有有 LAUNCHER 或 LEANBACK 入口的包名（含已停用的）。 */
    private fun queryLaunchable(): Set<String> {
        val set = HashSet<String>()
        // v6.2：舊版 API<24 傳 0，已停用的應用不會出現，「已停用」分類在 Android 5/6/7.0 永遠空白。
        // MATCH_DISABLED_COMPONENTS 的實際數值就是 0x220（GET_DISABLED_COMPONENTS | GET_DISABLED_UNTIL_USED），
        // 這兩個底層 flag 由 API 1／18 起就存在，所以直接寫數值在舊機一樣有效。
        val flags = 0x00000220
        addFromIntent(set, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), flags)
        addFromIntent(set, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), flags)
        return set
    }

    private fun addFromIntent(set: MutableSet<String>, intent: Intent, flags: Int) {
        try {
            val list: List<ResolveInfo>? = pm.queryIntentActivities(intent, flags)
            if (list == null) return
            for (ri in list) {
                val ai = ri?.activityInfo ?: continue
                set.add(ai.packageName)
            }
        } catch (ignored: Throwable) { }
    }

    fun isLaunchable(pkg: String): Boolean {
        try {
            if (pm.getLaunchIntentForPackage(pkg) != null) return true
        } catch (ignored: Throwable) { }
        return try {
            pm.getLeanbackLaunchIntentForPackage(pkg) != null
        } catch (t: Throwable) {
            false
        }
    }

    fun open(e: AppEntry): Boolean {
        var i: Intent? = null
        try { i = pm.getLaunchIntentForPackage(e.pkg) } catch (ignored: Throwable) { }
        if (i == null) {
            try { i = pm.getLeanbackLaunchIntentForPackage(e.pkg) } catch (ignored: Throwable) { }
        }
        if (i == null) return false
        return try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            markRecent(e.pkg)
            true
        } catch (t: Throwable) {
            false
        }
    }

    /** 強制停止（清掉背景行程）。需要 KILL_BACKGROUND_PROCESSES，屬普通權限。 */
    fun killBackground(pkg: String): Boolean {
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) ?: return false
            (am as android.app.ActivityManager).killBackgroundProcesses(pkg)
            true
        } catch (t: Throwable) {
            false
        }
    }

    fun cleanBackground(apps: List<AppEntry>): Int {
        var n = 0
        for (e in apps) {
            if (e.system) continue
            if (killBackground(e.pkg)) n++
        }
        return n
    }

    /** 已申請的權限清單（含中文說明）。 */
    fun permissionLines(pkg: String): List<String> {
        val out = ArrayList<String>()
        try {
            val pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
            val req = pi.requestedPermissions
            if (req == null || req.isEmpty()) {
                out.add(ctx.getString(R.string.perm_none))
                return out
            }
            for (name in req) {
                var label: String? = null
                try {
                    val info = pm.getPermissionInfo(name, 0)
                    val cs: CharSequence? = info.loadLabel(pm)
                    if (cs != null && cs.isNotEmpty()) label = cs.toString()
                } catch (ignored: Throwable) { }
                if (label == null || label.isEmpty()) {
                    val dot = name.lastIndexOf('.')
                    label = if (dot >= 0) name.substring(dot + 1) else name
                }
                out.add("· $label\n   $name")
            }
        } catch (t: Throwable) {
            out.add(ctx.getString(R.string.perm_read_failed, t.javaClass.simpleName))
        }
        return out
    }

    fun recentList(): List<String> {
        val list = ArrayList<String>()
        val raw = prefs.getString(KEY_RECENT, "")
        if (raw != null) {
            val parts = raw.split("\\|".toRegex()).toTypedArray()
            for (p in parts) {
                if (p.isNotEmpty()) list.add(p)
            }
        }
        return list
    }

    fun markRecent(pkg: String) {
        val list = ArrayList<String>()
        list.add(pkg)
        val raw = prefs.getString(KEY_RECENT, "")
        if (raw != null) {
            val parts = raw.split("\\|".toRegex()).toTypedArray()
            for (p in parts) {
                if (list.size >= RECENT_MAX) break
                if (p.isEmpty() || p == pkg || list.contains(p)) continue
                list.add(p)
            }
        }
        val sb = StringBuilder()
        for (i in list.indices) {
            if (i > 0) sb.append('|')
            sb.append(list[i])
        }
        prefs.edit().putString(KEY_RECENT, sb.toString()).apply()
    }

    companion object {
        private const val PREFS = "appmgr"
        private const val KEY_RECENT = "recent"
        private const val RECENT_MAX = 20
    }
}
