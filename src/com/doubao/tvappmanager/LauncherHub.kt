package com.doubao.tvappmanager

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import java.util.LinkedHashMap

/**
 * v9.0：桌面（Launcher）管理。
 *
 * 電視用戶最常問的「為何開機不是我隻桌面」其實有兩件事：系統有沒有預設桌面、
 * 有邊幾隻候選。這裡只做「查詢 + 引導」：列出所有宣告 CATEGORY_HOME 的桌面、
 * 標出目前預設、能開的就開，要改預設就交給系統自己的授權畫面
 * （API 29 起是 RoleManager 的 HOME 角色，更早是「主畫面」設定頁）。
 *
 * 刻意不做：不嘗試用 addPreferredActivity 靜默搶預設桌面 ——
 * 那需要 SET_PREFERRED_APPLICATIONS（系統簽名權限），普通 APK 拿不到，
 * 硬寫只會令 App 在部分 ROM 上被當成惡意行為。失敗就明說失敗，交給用戶自己在系統設定按。
 *
 * v9.9.40：由 Java 改寫成 Kotlin（object + @JvmStatic）。
 */
object LauncherHub {

    const val ROLE_HOME = "android.app.role.HOME"

    class Home {
        @JvmField var pkg: String = ""
        @JvmField var label: String = ""
        @JvmField var icon: Drawable? = null
        @JvmField var current: Boolean = false
        @JvmField var activity: String = ""
    }

    private fun homeIntent(): Intent {
        val i = Intent(Intent.ACTION_MAIN)
        i.addCategory(Intent.CATEGORY_HOME)
        return i
    }

    /** 目前的預設桌面包名；未設定（會落到系統 Resolver）回空字串。 */
    @JvmStatic
    fun currentPkg(ctx: Context): String {
        return try {
            val ri: ResolveInfo? = ctx.packageManager
                .resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY)
            val ai = ri?.activityInfo ?: return ""
            val p = ai.packageName
            if ("android" == p) "" else p
        } catch (t: Throwable) {
            ""
        }
    }

    /** 所有候選桌面（同一包名只留第一個）。 */
    @JvmStatic
    fun list(ctx: Context): List<Home> {
        val out = ArrayList<Home>()
        val pm = ctx.packageManager
        val cur = currentPkg(ctx)
        try {
            val ris = pm.queryIntentActivities(homeIntent(), 0)
            val seen = LinkedHashMap<String, Home>()
            for (ri in ris) {
                val ai = ri.activityInfo ?: continue
                val pkg = ai.packageName ?: continue
                if (seen.containsKey(pkg)) continue
                val h = Home()
                h.pkg = pkg
                h.activity = ai.name
                h.label = try {
                    ri.loadLabel(pm).toString()
                } catch (t: Throwable) {
                    pkg
                }
                h.icon = try {
                    ri.loadIcon(pm)
                } catch (t: Throwable) {
                    null
                }
                h.current = pkg == cur
                seen[pkg] = h
            }
            out.addAll(seen.values)
        } catch (ignored: Throwable) { }
        return out
    }

    /** 直接打開某個桌面（有些桌面被開啟後會問「設為預設」）。 */
    @JvmStatic
    fun openIntent(ctx: Context, pkg: String): Intent? {
        return try {
            val i = ctx.packageManager.getLaunchIntentForPackage(pkg)
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return i
            }
            val cat = Intent(Intent.ACTION_MAIN)
            cat.addCategory(Intent.CATEGORY_HOME)
            cat.setPackage(pkg)
            cat.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            cat
        } catch (t: Throwable) {
            null
        }
    }

    /** API 29+：HOME 角色的授權畫面（系統顯示窗，用戶自己按「一律使用」）。 */
    @JvmStatic
    fun roleIntent(ctx: Context): Intent? {
        if (Build.VERSION.SDK_INT < 29) return null
        return try {
            val rm = ctx.getSystemService("role") ?: return null
            val c = Class.forName("android.app.role.RoleManager")
            val avail = c.getMethod("isRoleAvailable", String::class.java).invoke(rm, ROLE_HOME)
            if (java.lang.Boolean.TRUE != avail) return null
            val i = c.getMethod("createRequestRoleIntent", String::class.java).invoke(rm, ROLE_HOME)
            i as? Intent
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * 系統「主畫面」設定頁。不同 ROM 叫法不同，逐個試，全部試不到就回
     * 應用程式設定（至少讓用戶自己找）。
     */
    @JvmStatic
    fun settingsIntent(ctx: Context): Intent? {
        val acts = arrayOf(
            "android.settings.HOME_SETTINGS",
            Settings.ACTION_HOME_SETTINGS,
            "android.settings.MANAGE_DEFAULT_APPS_SETTINGS",
            Settings.ACTION_SETTINGS
        )
        for (act in acts) {
            try {
                val it = Intent(act)
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (ctx.packageManager.resolveActivity(it, 0) != null) return it
            } catch (ignored: Throwable) { }
        }
        return null
    }

    /** 清除目前的預設桌面設定（之後按 HOME 會再問一次）。 */
    @JvmStatic
    fun clearDefault(ctx: Context, pkg: String?): Boolean {
        if (pkg == null || pkg.isEmpty()) return false
        return try {
            ctx.packageManager.clearPackagePreferredActivities(pkg)
            true
        } catch (t: Throwable) {
            false
        }
    }
}
