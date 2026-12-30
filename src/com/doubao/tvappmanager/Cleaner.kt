package com.doubao.tvappmanager

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * v9.0：垃圾清理 —— 只掃「確定是垃圾、刪錯都不會痛」的六類。
 *
 *  1. 本 App 快取（cacheDir，包括網頁推送暫存與匯出中間檔）；
 *  2. 更新暫存（files/update.apk 與 .part 續傳檔）；
 *  3. 推送暫存（cache/push，已上傳但未保留的 APK／圖片）；
 *  4. 系統縮圖快取（DCIM/.thumbnails，相簿會自動重建）；
 *  5. 下載資料夾內放超過 3 日的 APK（安裝包，安裝完成後就無用）；
 *  6. 本 App 外部私有目錄（Android/data/…/files）。
 *
 * 刻意不碰：其他 App 的 cache（沒有 root 讀不到）、Android/data 其他人的資料、
 * 用戶自己的文件與相片。全部項目預設勾選，但每一項都寫清楚路徑與大小，刪之前看得到。
 *
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
object Cleaner {

    const val K_CACHE = 0
    const val K_UPDATE = 1
    const val K_PUSH = 2
    const val K_THUMB = 3
    const val K_OLDAPK = 4
    const val K_EXTERNAL = 5

    class Item {
        @JvmField var label: String = ""
        @JvmField var detail: String = ""
        @JvmField var size: Long = 0
        @JvmField var checked: Boolean = true
        @JvmField var kind: Int = 0
        @JvmField val targets: MutableList<File> = ArrayList()
    }

    @JvmStatic
    fun scan(ctx: Context): List<Item> {
        val out = ArrayList<Item>()

        val cache = ctx.cacheDir
        var push: Item? = null
        var c: Item? = null
        if (cache != null && cache.isDirectory) {
            val pd = File(cache, "push")
            val ps = sizeOf(pd)
            if (ps > 0) {
                push = Item()
                push.kind = K_PUSH
                push.label = "推送暫存"
                push.detail = pd.absolutePath
                push.size = ps
                push.targets.add(pd)
                out.add(push)
            }
            val cs = sizeOf(cache) - ps
            if (cs > 0) {
                c = Item()
                c.kind = K_CACHE
                c.label = "本 App 快取"
                c.detail = cache.absolutePath
                c.size = cs
                c.targets.add(cache)
                out.add(c)
            }
        }

        val files = ctx.filesDir
        if (files != null) {
            val u = Item()
            u.kind = K_UPDATE
            u.label = "更新暫存"
            u.detail = files.absolutePath
            val fs = files.listFiles()
            if (fs != null) {
                for (f in fs) {
                    val n = f.name
                    if (n.startsWith("update.apk") || n.endsWith(".part")) {
                        u.size += sizeOf(f)
                        u.targets.add(f)
                    }
                }
            }
            if (u.size > 0) out.add(u)
        }

        var ext: File? = null
        try {
            ext = ctx.getExternalFilesDir(null)
        } catch (ignored: Throwable) { }
        if (ext != null) {
            val es = sizeOf(ext)
            if (es > 0) {
                val e = Item()
                e.kind = K_EXTERNAL
                e.label = "App 外部暫存"
                e.detail = ext.absolutePath
                e.size = es
                e.targets.add(ext)
                out.add(e)
            }
        }

        val thumb = File(Environment.getExternalStorageDirectory(), "DCIM/.thumbnails")
        val ts = sizeOf(thumb)
        if (ts > 0) {
            val t = Item()
            t.kind = K_THUMB
            t.label = "系統縮圖快取"
            t.detail = thumb.absolutePath
            t.size = ts
            t.targets.add(thumb)
            out.add(t)
        }

        val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val old = Item()
        old.kind = K_OLDAPK
        old.label = "下載資料夾的舊 APK"
        old.detail = "超過 3 日的安裝包"
        val now = System.currentTimeMillis()
        collectOldApks(dl, old, now, 0)
        if (old.size > 0) out.add(old)

        return out
    }

    private fun collectOldApks(dir: File?, item: Item, now: Long, depth: Int) {
        if (dir == null || depth > 1) return
        var fs: Array<File>? = null
        try {
            fs = dir.listFiles()
        } catch (t: Throwable) {
            return
        }
        if (fs == null) return
        for (f in fs) {
            if (f.isDirectory) {
                collectOldApks(f, item, now, depth + 1)
                continue
            }
            val n = f.name.lowercase()
            if (!n.endsWith(".apk")) continue
            if (now - f.lastModified() < 3L * 24L * 3600L * 1000L) continue
            item.size += f.length()
            item.targets.add(f)
        }
        if (item.targets.isNotEmpty()) {
            item.detail = "超過 3 日 · " + item.targets.size + " 個"
        }
    }

    /** 遞迴算大小（讀不到的目錄當 0，不拋錯）。 */
    @JvmStatic
    fun sizeOf(f: File?): Long {
        if (f == null || !f.exists()) return 0
        if (f.isFile) return f.length()
        var total = 0L
        var fs: Array<File>? = null
        try {
            fs = f.listFiles()
        } catch (t: Throwable) {
            return 0
        }
        if (fs == null) return 0
        for (x in fs) total += sizeOf(x)
        return total
    }

    /** 刪勾選的項目，回傳實際釋放位元組。 */
    @JvmStatic
    fun clean(items: List<Item>?): Long {
        var freed = 0L
        if (items == null) return 0
        for (it in items) {
            if (it == null || !it.checked) continue
            for (f in it.targets) {
                val before = sizeOf(f)
                if (deleteRecursive(f)) freed += before
            }
        }
        return freed
    }

    private fun deleteRecursive(f: File?): Boolean {
        if (f == null || !f.exists()) return true
        if (f.isDirectory) {
            var fs: Array<File>? = null
            try {
                fs = f.listFiles()
            } catch (t: Throwable) {
                fs = null
            }
            if (fs != null) {
                for (x in fs) deleteRecursive(x)
            }
        }
        var ok: Boolean
        ok = try {
            f.delete()
        } catch (t: Throwable) {
            false
        }
        // 刪到「快取／推送」目錄本身時要保留目錄，否則下次寫入要重建
        if (!ok && f.isDirectory) return true
        return ok
    }

    @JvmStatic
    fun totalChecked(items: List<Item>?): Long {
        var n = 0L
        if (items == null) return 0
        for (it in items) {
            if (it != null && it.checked) n += it.size
        }
        return n
    }
}
