package com.doubao.tvappmanager.ui2

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.doubao.tvappmanager.AppEntry
import com.doubao.tvappmanager.AppRepository
import com.doubao.tvappmanager.ApkProvider
import com.doubao.tvappmanager.Cleaner
import com.doubao.tvappmanager.En
import com.doubao.tvappmanager.IconLoader
import com.doubao.tvappmanager.InstallLog
import com.doubao.tvappmanager.LauncherHub
import com.doubao.tvappmanager.Installer
import com.doubao.tvappmanager.PushCenter
import com.doubao.tvappmanager.QrCode
import com.doubao.tvappmanager.QrView
import com.doubao.tvappmanager.R
import com.doubao.tvappmanager.SafeInstall
import com.doubao.tvappmanager.SettingsBackup
import com.doubao.tvappmanager.Shapes
import com.doubao.tvappmanager.Theme
import com.doubao.tvappmanager.Ui
import com.doubao.tvappmanager.UiScale
import com.doubao.tvappmanager.Updater
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 新版 UI 主殼（v9.9.9）。
 *
 * 版面：頂部膠囊分頁 → 左欄（機型 + 執行狀態）→ 右側內容區 → 底部提示列。
 * 功能：五個分頁全部接真資料／真動作，設定層補齊舊版所有入口。
 *
 * 全部 Kotlin，沒有任何 .java 檔。尺寸以 1920×1080 為基準換算。
 */
class DemoShell : Activity() {

    private var t: Theme = Theme.byIndex(0)
    private var scale = 1f
    private var screenW = 1920
    private var screenH = 1080
    private var tabIndex = 0
    private val tabNames = arrayOf("首頁", "清理", "應用", "桌面", "推送")
    private val tabPills = ArrayList<TextView>()
    private var host: FrameLayout? = null
    private val views = arrayOfNulls<View>(5)
    // v9.9.70：應用頁改為全寬排版（對齊參考圖），其餘分頁仍保留左側裝置與運行狀態欄。
    private var leftPane: View? = null
    private var deviceCard: View? = null
    private var deviceGap: View? = null
    private var rightPane: View? = null
    private var heroWrap: View? = null
    private var heroGap: View? = null

    private lateinit var repo: AppRepository
    private var icons: IconLoader? = null
    private var apps: List<AppEntry> = ArrayList()
    private var appsLoading = true
    private var appsError: String? = null
    private var startApplied = false
    private var lastProblem = ""

    // 左欄
    private var tvMemValue: TextView? = null
    private var tvMemPct: TextView? = null
    private var tvStoreValue: TextView? = null
    private var tvStorePct: TextView? = null
    private var tvModel: TextView? = null
    private var tvBrand: TextView? = null
    private var tvIp: TextView? = null
    private var tvHome: TextView? = null
    private var tvClock: TextView? = null
    private var memBarHost: LinearLayout? = null
    private var storeBarHost: LinearLayout? = null

    private val homeSubs = arrayOfNulls<TextView>(6)
    private var memAvail = 0L
    private var memTotal = 0L
    private var storeFree = 0L
    private var storeTotal = 0L

    // 應用頁
    private val filterChips = ArrayList<TextView>()
    private var filterMode = 0
    private var sortMode = 0
    private var query = ""
    private var shownApps: List<AppEntry> = ArrayList()
    /**
     * v9.9.32：應用清單由 GridView 改成 ScrollView + 垂直 LinearLayout。
     *
     * GridView 只會為「可視範圍」建立子項，下一行未建立時焦點搜尋找不到目標（按向下沒有反應／跳至第二度）；
     * 而 scrollListBy 又會把有焦點的子項回收掉，令焦點亂跳。改成全部磁貼一次建立：
     * 焦點搜尋永遠找到下一行，ScrollView 亦會自動把聚焦中的子項捲入視窗（requestChildFocus）。
     */
    private var appGrid: ScrollView? = null
    private var appGridBox: LinearLayout? = null
    /** adapter 索引 → 磁貼 View（全部已建立，位置固定）。 */
    private val tileViews = ArrayList<View>()
    private var tvAppState: TextView? = null
    private var tvSort: TextView? = null
    private var tvMulti: TextView? = null
    private var selectBar: LinearLayout? = null
    private var tvSelectInfo: TextView? = null
    private var selectMode = false
    private val selected = HashSet<String>()
    private val filterNames = arrayOf("全部", "第三方", "系統", "已停用", "最近", "收藏")
    private val sortNames = arrayOf("名稱", "大小", "安裝時間")
    private var favs: MutableSet<String> = HashSet()
    private var recents: List<String> = ArrayList()

    // 清理頁
    private var cleanItems: List<Cleaner.Item> = ArrayList()
    private var cleanListHost: LinearLayout? = null
    private var cleanPermBar: View? = null
    private var cleanSummary: TextView? = null
    private var btnClean: TextView? = null
    // v9.9.54：全部可清理總量與「掃過至少一次」記號，主頁摘要不再停留在「掃描中…」
    private var cleanTotal = 0L
    private var cleanScanned = false
    private var cacheBytes = 0L
    private var pushBytes = 0L
    private var apkBytes = 0L

    // v9.9.21：清理頁五個固定分類的桶代號（不再用 Cleaner 內部 kind，避免名目浮動）
    private val K_CLEAN_CACHE = 0
    private val K_CLEAN_PUSH = 1
    private val K_CLEAN_THUMB = 2
    private val K_CLEAN_APK = 3
    private val K_CLEAN_ORPHAN = 4

    // v9.9.39：儲存空間分析（大檔案 Top 20／空資料夾／重複安裝包）
    private var spaceHost: LinearLayout? = null
    private var spaceSub: TextView? = null
    private var spacePermBar: View? = null
    private var spaceSeq = 0
    /** v9.9.42：最後一次掃描結果與已勾選項目（key：B:大檔案路徑／E:空資料夾／D:重複組第一份路徑）。 */
    private var spaceReport: SpaceReport? = null
    private val spaceSelected = HashSet<String>()
    private var spaceBtnClean: TextView? = null
    /** v9.9.43：底部「已選 N 項 · 可釋放 X」即時摘要。 */
    private var spaceSelInfo: TextView? = null
    /** v9.9.45：「全選重複副本」快捷鍵與清理後標記。 */
    private var spaceDupToggle: TextView? = null
    // v9.9.48：空資料夾段標題右邊的「全選空資料夾／取消全選」快捷鍵
    private var spaceEmptyToggle: TextView? = null
    // v9.9.50：大檔案段標題右邊的「全選大檔案／取消全選」快捷鍵
    private var spaceBigToggle: TextView? = null
    private var spaceCleaned = false

    private var tvBottomHint: TextView? = null
    private var tvHeroTitle: TextView? = null
    private var tvHeroSub: TextView? = null
    // v9.9.59：首頁返回鍵改為兩段式確認，避免按一次返回就直接關閉應用而被誤認為閃退。
    private var backExitArmed = false
    private val backExitReset = Runnable { backExitArmed = false }

    // 推送頁
    private var qrHost: FrameLayout? = null
    private var tvPushUrl: TextView? = null
    private var pushCenter: PushCenter? = null
    private var tvPushStatus: TextView? = null
    private var tvPushLog: TextView? = null
    private var btnPushToggle: TextView? = null
    private val pushLogBuf = StringBuilder()
    private var pushReady = false

    // v9.9.33：手機領取（掃碼把電視上的匯出檔／備份下載到手機）
    private var shareQrHost: FrameLayout? = null
    private var shareUrlText: TextView? = null
    private var shareListHost: LinearLayout? = null
    private var shareStatus: TextView? = null

    // 圖層（設定／詳情／安裝／資訊）
    private var rootView: FrameLayout? = null
    private var overlay: FrameLayout? = null
    private var overlayKind = ""
    /** v9.9.16：啟動後第一次 onResume 不重新讀取清單（onCreate 已經讀過一次）。 */
    private var justCreated = false
    /** v9.9.17：設定頁記住上次開到哪個分類，改完設定不會跳回第一個。 */
    private var settingsGroup = 0
    /** v9.9.17：上次讀應用清單的時間，用來擋掉密集 resume 造成的重複掃描。 */
    private var lastAppsLoad = 0L

    // v9.9.36：自家對話框層（取代系統 AlertDialog，統一深色玻璃樣式）
    private var dialogLayer: FrameLayout? = null
    private var dialogReturnFocus: View? = null
    private var dialogOnCancel: (() -> Unit)? = null
    private var dialogMsgView: TextView? = null
    private var dialogFocusTarget: View? = null

    /** v9.9.37：圖層內最後一個有焦點的控件；焦點掉出圖層時將其拉回。 */
    private var overlayLastFocus: View? = null
    /** v9.9.68：對話框內最後一個有焦點的控件；方向鍵越界時拉回。 */
    private var dialogLastFocus: View? = null
    /** v9.9.68：觸控後第一次按確定鍵只用來恢復焦點，不立即執行點擊，避免誤觸主要動作。 */
    private var okFocusOnly = false
    // v9.9.53：搜尋螢幕鍵盤自家選取模型（dispatchKeyEvent 直接操控，不依賴系統焦點）
    private var searchRows: ArrayList<ArrayList<TextView>> = ArrayList()
    private var searchRuns: ArrayList<ArrayList<() -> Unit>> = ArrayList()
    private var searchRow = 0
    private var searchCol = 0

    private var updBusy = false
    private var updCancel = false

    private val clock = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            tvClock?.text = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            clock.postDelayed(this, 20_000)
        }
    }

    // ------------------------------------------------------------------ 生命週期

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dm = resources.displayMetrics
        screenW = if (dm.widthPixels > 0) dm.widthPixels else 1920
        screenH = if (dm.heightPixels > 0) dm.heightPixels else 1080
        scale = Math.min(screenW / 1920f, screenH / 1080f)
        if (scale <= 0f) scale = 1f
        // v9.9.60：不再在升級時自動改寫主題。使用者選定的 theme_index 一律原樣沿用，
        // 避免版本更新或從背景返回時介面無故切換成其他主題。
        t = Theme.byIndex(themeIndex())
        // v9.9.60：介面開啟期間保持螢幕常亮，避免電視的屏保／待機畫面在使用途中自動彈出。
        try { window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } catch (ignored: Throwable) { }
        // v9.9.17：舊版 ui_lang=2 代表「跟隨系統」，v9.9.13 之後 2 變成 English。
        // 升級上來的舊用戶一次性遷成 3（跟隨系統），免得無故變英文。
        if (!prefBool("lang_migrated", false)) {
            if (prefInt("ui_lang", 0) == 2) savePref("ui_lang", 3)
            savePref("lang_migrated", true)
        }
        langPref = prefInt("ui_lang", 0)
        langIndex = resolveLang(langPref)
        sortMode = prefInt("sort", 0).let { if (it < 0 || it > 2) 0 else it }
        repo = AppRepository(this)
        icons = IconLoader(packageManager)
        val v = buildRoot()
        rootView = v as FrameLayout
        setContentView(v)
        clock.post(clockTick)
        justCreated = true
        loadApps()
        Thread({ sweepPushApks() }, "push-sweep").start()
        // v9.9.60：已移除啟動時自動檢查更新。更新只在「設定 → 更新 → 線上更新」
        // 由使用者主動按下時才查詢與顯示，不在背景自動彈出任何提示或對話框。
    }

    override fun onResume() {
        super.onResume()
        if (justCreated) { justCreated = false; return }
        val pend = pendingInstall
        if (pend != null && pend.isFile && canInstallApk()) {
            pendingInstall = null
            installApkFile(pend)
            return
        }
        // 由系統權限頁返回：重新掃描，讓下載資料夾的安裝包即刻出現
        cleanPermBar?.let { bar ->
            val need = needsAllFiles()
            val was = bar.visibility == View.VISIBLE
            bar.visibility = if (need) View.VISIBLE else View.GONE
            if (was && !need) refreshClean()
        }
        // v9.9.39：空間分析面板開住時，由系統授權頁回來即刻重新掃描
        spacePermBar?.let { bar ->
            val need = needsAllFiles()
            val was = bar.visibility == View.VISIBLE
            bar.visibility = if (need) View.VISIBLE else View.GONE
            if (was && !need && overlayKind == "space") startSpaceScan()
        }
        // v9.9.16：由安裝器／系統設定頁／外部應用回來一律重讀清單。
        // 之前安裝完成後新 app 回來仍然是舊清單，看來就似「安裝完成後都沒有出現」。
        // v9.9.17：2 秒內的重複 resume 不再掃一次（低階盒子掃全清單要時間）。
        if (!appsLoading && System.currentTimeMillis() - lastAppsLoad > 2000L) loadApps()
        // v9.9.29：由安裝器／系統頁回來，視窗可能已經沒有焦點（遙控全部沒有反應），補回一次
        rootView?.post {
            val f = currentFocus
            if (f == null || !f.isShown || !f.isAttachedToWindow) ensureFocus()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_READ_STORAGE) {
            if (grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                toast("已授權，重新掃描安裝包")
                refreshClean()
            } else toast("未授權，無法掃描下載資料夾內的安裝包")
        }
    }

    override fun onDestroy() {
        clock.removeCallbacksAndMessages(null)
        clock.removeCallbacks(backExitReset)
        backExitArmed = false
        icons?.shutdown()
        try { pushCenter?.stop() } catch (ignored: Throwable) { }
        super.onDestroy()
    }

    /**
     * v9.9.16：清除推送收落來、超過 3 日的 APK。
     *
     * session 安裝時系統已經自己抄一份入 staging，原檔安裝完成後就無用；
     * 之前不清理，每傳一個 200MB 的包就長住一份，佔空間又會被「垃圾清理」漏掉。
     */
    private fun sweepPushApks() {
        try {
            val base = getExternalFilesDir(null) ?: getCacheDir()
            val dir = File(base, "apk")
            if (!dir.isDirectory) return
            val cutoff = System.currentTimeMillis() - 3L * 24L * 3600L * 1000L
            val files = dir.listFiles() ?: return
            var n = 0
            var bytes = 0L
            for (f in files) {
                if (!f.isFile) continue
                if (!f.name.lowercase(Locale.ROOT).endsWith(".apk")) continue
                if (f.lastModified() >= cutoff) continue
                bytes += f.length()
                if (f.delete()) n++
            }
            if (n > 0) {
                try {
                    InstallLog.add(this, "push", "已清除 $n 個舊推送 APK（${Ui.readableSize(bytes)}）")
                } catch (ignored: Throwable) { }
            }
        } catch (ignored: Throwable) { }
    }

    private fun disarmBackExit() {
        backExitArmed = false
        clock.removeCallbacks(backExitReset)
    }

    override fun onBackPressed() {
        // v9.9.36：自家對話框最優先（等同系統對話框按返回＝取消）
        if (dialogLayer != null) { disarmBackExit(); dismissDialog(); return }
        if (overlay?.visibility == View.VISIBLE) {
            // v9.9.34：選擇面板由設定頁進入，返回鍵退回設定頁（不是一次過全部關閉）
            disarmBackExit()
            if (overlayKind == "choose") { openSettings(settingsGroup); return }
            closeOverlay(); return
        }
        if (selectMode) { disarmBackExit(); exitSelect(); return }
        if (tabIndex != 0) { disarmBackExit(); selectTab(0); return }
        // v9.9.59：首頁按返回不再一按即退出。部分電視 ROM（例如 SKYWORTH）會在 Activity 結束後
        // 立即強制終止背景進程，用戶剛按返回就整頁消失，觀感等同閃退；改為兩段式確認。
        if (backExitArmed) {
            disarmBackExit()
            super.onBackPressed()
            return
        }
        backExitArmed = true
        toast(z("再按一次返回鍵即可退出應用"))
        clock.removeCallbacks(backExitReset)
        clock.postDelayed(backExitReset, 2200)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_MENU) {
            // v9.9.36：對話框開住時 MENU 不要跳至設定
            if (dialogLayer != null) return true
            if (overlay?.visibility == View.VISIBLE) closeOverlay() else openSettings()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /**
     * v9.9.29：按鍵總兜底。
     *
     * 遙控「大規模失靈」通常不是某個按鈕寫錯，而是整個視窗沒有了焦點（例如圖層關閉、
     * 清單重建、把有焦點的控件移走之後）——Android TV 沒有焦點時，方向鍵同確定鍵一律沒有反應，
     * 看來就似乎全部按鈕都壞。這裡在三種情況下自救：
     *   1. 完全沒有焦點 → 找回目前頁面／頂欄的第一個可聚焦控件；
     *   2. 焦點仍指住已隱藏或已移走的控件 → 同樣重放焦點；
     *   3. 確定鍵完全無人處理 → 直接對焦點控件 performClick（個別 ROM 不會自動轉 click）。
     */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val kk = event.keyCode
        // v9.9.53：搜尋圖層的螢幕鍵盤完全由這裡接管（方向鍵移動選取格、確定鍵直接輸入）。
        // 不管系統焦點在邊，亦不等待 ROM 把 OK 轉成 click，避免圖層內按鍵失靈。
        if (dialogLayer == null && overlayKind == "search" && overlay != null && overlay!!.visibility == View.VISIBLE) {
            if (isOkKeyCode(kk) || isDpadKeyCode(kk)) {
                if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                    try { searchKey(kk) } catch (e: Throwable) { toast("鍵盤出錯：${e.message ?: e.javaClass.simpleName}") }
                }
                return true
            }
        }

        // v9.9.68：按鍵總入口加固。
        // 1) 派鍵前先確保目前圖層（對話框／浮層／頁面）有可用焦點；焦點不見了就即時補回，
        //    之後照常派發同一個按鍵，無需用戶再按一次。
        if (isOkKeyCode(kk) || isDpadKeyCode(kk)) {
            rescueFocusBeforeKey()
        }

        // 2) 確定鍵全介面統一由視窗接手（不再只限設定頁／選擇面板，亦不再依賴 ROM 把 OK 轉成 click）。
        //    所有按鈕、卡片、應用磁貼、清理列、空間分析列、對話框按鈕一視同仁；按下吞掉、放手才點一次。
        if (isOkKeyCode(kk)) {
            val layer = activeLayer()
            if (event.action == android.view.KeyEvent.ACTION_DOWN) okFocusOnly = false
            var f = currentFocus
            if (f == null || !focusUsable(f) || (layer != null && !isInside(f, layer))) {
                val restored = if (layer != null) focusLayerNow(layer) else ensureFocus()
                f = currentFocus
                if (restored && f != null && focusUsable(f) && (layer == null || isInside(f, layer))) {
                    if (layer != null) rememberLayerFocus(layer, f)
                    okFocusOnly = true
                    return true
                }
            }
            if (event.action == android.view.KeyEvent.ACTION_UP && okFocusOnly) {
                okFocusOnly = false
                return true
            }
            if (f != null && (layer == null || isInside(f, layer)) && focusUsable(f) &&
                f.isClickable && f !is android.widget.EditText
            ) {
                if (layer != null) rememberLayerFocus(layer, f)
                if (event.action == android.view.KeyEvent.ACTION_UP) {
                    try { f.performClick() } catch (e: Throwable) {
                        toast("操作出錯：${e.message ?: e.javaClass.simpleName}")
                    }
                }
                return true
            }
        }

        val handled = super.dispatchKeyEvent(event)
        // 3) 派鍵後檢查焦點：若方向鍵令焦點走出目前圖層、或停在已隱藏／已移除的控制項，
        //    即刻拉回原本圖層的最後焦點（或第一個可點擊控制項）並吞掉這次越界效果。
        //    主頁面則只補回焦點，不吞按鍵。
        val healed = healFocusAfterKey(kk)
        if (healed) return true
        if (handled) return true

        // 4) 最後兜底：未處理的方向鍵／確定鍵，若焦點失效就先補焦點再重派一次。
        if (event.action != android.view.KeyEvent.ACTION_DOWN) return false
        if (!isOkKeyCode(kk) && !isDpadKeyCode(kk)) return false
        val focus = currentFocus
        if (focus == null || !focusUsable(focus)) {
            if (ensureFocus()) {
                keyFixLog("按鍵自救：視窗原本沒有焦點或焦點已隱藏（key=$kk），已把焦點放回目前頁面")
                return super.dispatchKeyEvent(event)
            }
            keyFixLog("按鍵自救：視窗沒有焦點且找不到可聚焦控制項（key=$kk）")
        }
        return false
    }

    /** v9.9.68：確定鍵（相容有線電視遙控、遊戲手柄 A／1 鍵）。 */
    private fun isOkKeyCode(k: Int): Boolean =
        k == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
            k == android.view.KeyEvent.KEYCODE_ENTER ||
            k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ||
            k == android.view.KeyEvent.KEYCODE_BUTTON_A ||
            k == android.view.KeyEvent.KEYCODE_BUTTON_1

    private fun isDpadKeyCode(k: Int): Boolean =
        k == android.view.KeyEvent.KEYCODE_DPAD_UP ||
            k == android.view.KeyEvent.KEYCODE_DPAD_DOWN ||
            k == android.view.KeyEvent.KEYCODE_DPAD_LEFT ||
            k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT

    /** 圖層或控制項是否真的可以接收／執行焦點（已接上視窗、可見、啟用中）。 */
    private fun focusUsable(v: View?): Boolean =
        v != null && v.isAttachedToWindow && v.isShown && v.visibility == View.VISIBLE && v.isEnabled

    /** 目前最上層、仍在顯示的圖層：自家對話框優先，其次全頁浮層。 */
    private fun activeLayer(): View? {
        val dlg = dialogLayer
        if (dlg != null && dlg.visibility == View.VISIBLE) return dlg
        val ov = overlay
        if (ov != null && ov.visibility == View.VISIBLE) return ov
        return null
    }

    /**
     * v9.9.68：真正隔離圖層焦點。
     *
     * 舊做法只在方向鍵派發後「拉回」焦點，但 Android 焦點搜尋其實早已用幾何位置揀了被遮住的背景控件，
     * 拉回之後又吞掉按鍵，結果在圖層某些位置（例如設定頁左欄「外觀」向右、對話框邊界向下）按極都冇反應。
     * 這裡直接把最上層以外的 root 子樹設成 FOCUS_BLOCK_DESCENDANTS，令方向鍵只在目前圖層內移動；
     * 圖層關閉後即時還原背景可聚焦。
     */
    private fun applyLayerFocusLock() {
        val root = rootView ?: return
        val top = activeLayer()
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is ViewGroup) {
                child.descendantFocusability =
                    if (top != null && child !== top) ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    else if (top != null) ViewGroup.FOCUS_AFTER_DESCENDANTS
                    else ViewGroup.FOCUS_BEFORE_DESCENDANTS
            }
        }
    }

    private fun rememberLayerFocus(layer: View, v: View) {
        if (layer === dialogLayer) dialogLastFocus = v
        else if (layer === overlay) overlayLastFocus = v
    }

    /** 圖層內下一個應該聚焦的目標：指定焦點 → 上次焦點 → 第一個可點擊控制項。 */
    private fun focusTargetForLayer(layer: View): View? {
        val wanted = if (layer === dialogLayer) dialogFocusTarget else null
        if (wanted != null && isInside(wanted, layer) && focusUsable(wanted) && wanted.isFocusable) return wanted
        val saved = if (layer === dialogLayer) dialogLastFocus else if (layer === overlay) overlayLastFocus else null
        if (saved != null && isInside(saved, layer) && focusUsable(saved) && saved.isFocusable) return saved
        return firstFocusable(layer)
    }

    /** 強制把焦點交給 v：一般情況用 requestFocus；若視窗仍在觸控模式（用過滑鼠／觸控）就退出觸控模式再聚焦。 */
    private fun forceRequestFocus(v: View?): Boolean {
        if (v == null || !v.isAttachedToWindow || !v.isShown || v.visibility != View.VISIBLE || !v.isEnabled || !v.isFocusable) return false
        if (v.requestFocus()) return true
        return try { v.requestFocusFromTouch() } catch (ignored: Throwable) { false }
    }

    private fun tryFocusInLayer(layer: View, v: View?): Boolean {
        if (v == null || !isInside(v, layer) || !focusUsable(v) || !v.isFocusable) return false
        if (!forceRequestFocus(v)) return false
        rememberLayerFocus(layer, v)
        return true
    }

    /** 把焦點收進指定圖層；已在圖層內就只更新記錄，不搶焦點。 */
    private fun focusLayerNow(layer: View, preferred: View? = null): Boolean {
        val cur = currentFocus
        if (cur != null && isInside(cur, layer) && focusUsable(cur)) {
            rememberLayerFocus(layer, cur)
            return true
        }
        if (tryFocusInLayer(layer, preferred)) return true
        return tryFocusInLayer(layer, focusTargetForLayer(layer))
    }

    /** 派鍵前：確保目前最上層有可用焦點。 */
    private fun rescueFocusBeforeKey() {
        val layer = activeLayer()
        if (layer != null) {
            val cur = currentFocus
            if (cur != null && isInside(cur, layer) && focusUsable(cur)) {
                rememberLayerFocus(layer, cur)
                return
            }
            if (focusLayerNow(layer)) {
                keyFixLog("按鍵自救：焦點移出圖層，已移回圖層內的控制項")
            }
            return
        }
        val cur = currentFocus
        if (cur == null || !focusUsable(cur)) {
            if (ensureFocus()) {
                keyFixLog("按鍵自救：視窗原本沒有焦點或焦點已隱藏，已補回目前頁面")
            }
        }
    }

    /** 派鍵後：圖層焦點越界即拉回並回報 true（呼叫端會吞掉這次按鍵）；主頁面只補回失效焦點。 */
    private fun healFocusAfterKey(keyCode: Int): Boolean {
        val layer = activeLayer()
        if (layer != null) {
            val cur = currentFocus
            if (cur != null && isInside(cur, layer) && focusUsable(cur)) {
                rememberLayerFocus(layer, cur)
                return false
            }
            if (focusLayerNow(layer)) {
                keyFixLog("按鍵自救：按鍵令焦點走出圖層，已即時拉回")
                return true
            }
            return false
        }
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK) return false
        val cur = currentFocus
        if (cur == null || !focusUsable(cur)) {
            if (ensureFocus()) {
                keyFixLog("按鍵自救：按鍵後焦點失效，已補回目前頁面")
                return true
            }
        }
        return false
    }

    /** v9.9.37：v 是否位於 root 的子樹之內。 */
    private fun isInside(v: View?, root: View?): Boolean {
        var p = v
        while (p != null) {
            if (p === root) return true
            p = p.parent as? View
        }
        return false
    }
    /** v9.9.53：重畫搜尋鍵盤的選取格（自己畫焦點，不依賴系統 state_focused）。 */
    private fun searchPaint() {
        for ((r, row) in searchRows.withIndex()) {
            for ((c, v) in row.withIndex()) {
                val on = r == searchRow && c == searchCol
                v.setBackgroundDrawable(
                    if (on) Shapes.accentGradient(this, t, 14f, 0x47FFFFFF, 1f)
                    else Shapes.roundRect(this, 0x12FFFFFF, 12f, 0x1FFFFFFF, 1f)
                )
                v.setTextColor(if (on) t.onAccent else t.textPrimary)
                v.scaleX = if (on) 1.06f else 1f
                v.scaleY = if (on) 1.06f else 1f
            }
        }
    }

    /** v9.9.53：搜尋鍵盤方向鍵移動＋確定鍵執行；回傳 true 表示已處理。 */
    private fun searchKey(k: Int): Boolean {
        if (searchRows.isEmpty()) return false
        when (k) {
            android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                if (searchRow > 0) searchRow--
                val len = searchRows[searchRow].size
                if (searchCol >= len) searchCol = len - 1
            }
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (searchRow < searchRows.size - 1) searchRow++
                val len = searchRows[searchRow].size
                if (searchCol >= len) searchCol = len - 1
            }
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (searchCol > 0) searchCol--
            }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (searchCol < searchRows[searchRow].size - 1) searchCol++
            }
            android.view.KeyEvent.KEYCODE_DPAD_CENTER,
            android.view.KeyEvent.KEYCODE_ENTER,
            android.view.KeyEvent.KEYCODE_NUMPAD_ENTER,
            android.view.KeyEvent.KEYCODE_BUTTON_A,
            android.view.KeyEvent.KEYCODE_BUTTON_1 -> {
                val run = searchRuns.getOrNull(searchRow)?.getOrNull(searchCol)
                if (run != null) run()
                return true
            }
            else -> return false
        }
        searchPaint()
        return true
    }

    private var lastKeyFixAt = 0L

    /** 自救記錄不要洗版：同類情況 2 秒內只寫一次。 */
    private fun keyFixLog(msg: String) {
        val now = System.currentTimeMillis()
        if (now - lastKeyFixAt < 2000L) return
        lastKeyFixAt = now
        try { InstallLog.add(this, "ui", msg) } catch (ignored: Throwable) { }
    }

    /** 保證畫面有焦點：先找最上層（對話框 → 圖層）上次焦點或可點擊控制項，再退回目前分頁／頂欄。 */
    private fun ensureFocus(): Boolean {
        // v9.9.36：有對話框開住，焦點一定要收回入對話框，不是就會「按極都沒有反應」
        val dlg = dialogLayer
        if (dlg != null && dlg.visibility == View.VISIBLE) {
            if (focusLayerNow(dlg)) return true
            dialogFocusTarget?.let { tgt ->
                if (isInside(tgt, dlg) && forceRequestFocus(tgt)) return true
            }
        }
        val ov = overlay
        if (ov != null && ov.visibility == View.VISIBLE) {
            // v9.9.68：先還原圖層內上次焦點（overlayLastFocus），冇才用第一個可點擊控制項
            if (focusLayerNow(ov)) return true
        }
        val target = views.getOrNull(tabIndex)?.let { firstFocusable(it) }
        if (forceRequestFocus(target)) return true
        val pill = tabPills.getOrNull(tabIndex)
        if (forceRequestFocus(pill)) return true
        for (p in tabPills) if (forceRequestFocus(p)) return true
        return false
    }

    // ------------------------------------------------------------------ 尺寸與小工具

    private fun s(v: Float): Int = Math.max(1, Math.round(v * scale))

    private fun tint(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    // ------------------------------------------------------------------ 偏好設定（沿用舊介面同一份 prefs）

    private fun prefInt(key: String, def: Int): Int = try {
        getSharedPreferences("appmgr", MODE_PRIVATE).getInt(key, def)
    } catch (ignored: Throwable) { def }

    private fun prefBool(key: String, def: Boolean): Boolean = try {
        getSharedPreferences("appmgr", MODE_PRIVATE).getBoolean(key, def)
    } catch (ignored: Throwable) { def }

    private fun prefStr(key: String, def: String): String = try {
        getSharedPreferences("appmgr", MODE_PRIVATE).getString(key, def) ?: def
    } catch (ignored: Throwable) { def }

    private fun savePref(key: String, value: Any) {
        try {
            val e = getSharedPreferences("appmgr", MODE_PRIVATE).edit()
            when (value) {
                is Int -> e.putInt(key, value)
                is Boolean -> e.putBoolean(key, value)
                else -> e.putString(key, value.toString())
            }
            e.apply()
        } catch (ignored: Throwable) { }
    }

    private fun prefLong(key: String, def: Long): Long = try {
        getSharedPreferences("appmgr", MODE_PRIVATE).getLong(key, def)
    } catch (ignored: Throwable) { def }

    /** v9.9.51：累積清理統計（freed_total 位元組、freed_count 次數），供「設定 → 工具 → 清理統計」顯示。 */
    private fun addFreedStat(bytes: Long) {
        if (bytes <= 0) return
        try {
            val sp = getSharedPreferences("appmgr", MODE_PRIVATE)
            sp.edit()
                .putLong("freed_total", sp.getLong("freed_total", 0L) + bytes)
                .putInt("freed_count", sp.getInt("freed_count", 0) + 1)
                .apply()
        } catch (ignored: Throwable) { }
    }

    private fun freedTotal(): Long = prefLong("freed_total", 0L)

    private fun freedCount(): Int = prefInt("freed_count", 0)

    private fun showCleanStats() {
        val en = isEnglish()
        val total = freedTotal()
        val cnt = freedCount()
        if (cnt <= 0) {
            showInfoPanel(if (en) "Cleanup statistics" else "清理統計",
                if (en) "No cleanup has been recorded yet.\nFreed space from 垃圾清理 and storage analysis cleanup will be counted here."
                else "尚未有清理記錄。\n日後在「垃圾清理」或「儲存空間分析」清理所選項目，都會累計到這裡。")
        } else {
            showInfoPanel(if (en) "Cleanup statistics" else "清理統計",
                if (en) "Total freed: ${Ui.readableSize(total)}\nCleanups: $cnt\n\nCounts every cleanup in 垃圾清理 and storage analysis cleanup; reset is not included, uninstalling the app clears it."
                else "累計已釋放：${Ui.readableSize(total)}\n清理次數：$cnt 次\n\n包括「垃圾清理」與「儲存空間分析 → 清理所選」；記錄存在本機，卸載應用會一併清除。")
        }
    }

    /** 介面語言：pref 0 繁體、1 簡體、2 English、3 跟隨系統；實際用 langIndex（0/1/2）。 */

    private var langPref = 0
    private var langIndex = 0

    /** 3 = 跟隨系統（依電視本身的語系決定繁／簡）。 */
    private fun resolveLang(pref: Int): Int {
        when (pref) {
            1 -> return 1
            2 -> return 2
            3 -> {
                val loc = try { resources.configuration.locales[0] } catch (e: Throwable) { Locale.getDefault() }
                val cn = loc.country ?: ""
                val language = loc.language ?: ""
                if (language != "zh") return 2   // 系統不是中文就用英文
                return if (cn == "TW" || cn == "HK" || cn == "MO" || cn == "Hant") 0 else 1
            }
            else -> return 0
        }
    }

    private fun langName(): String = when (langPref) {
        3 -> "跟隨系統"
        2 -> "English"
        1 -> "简体中文"
        else -> "繁體中文"
    }

    private fun z(text: String): String {
        if (langIndex == 0 || text.isEmpty()) return text
        if (langIndex == 2) return En.of(text)
        val sb = StringBuilder(text.length)
        for (ch in text) sb.append(T2S[ch] ?: ch)
        return sb.toString()
    }

    /** 所有 TextView 都經這裡：設定一轉就直接全介面換字，不需要逐句處理。 */
    private open inner class TrText(ctx: android.content.Context) : TextView(ctx) {
        override fun setText(text: CharSequence?, type: BufferType?) {
            super.setText(z(text?.toString() ?: ""), type)
        }
    }

    private fun label(text: String, size: Float, color: Int, medium: Boolean = false): TextView {
        val v = TrText(this)
        v.text = text
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, s(size).toFloat())
        v.setTextColor(color)
        v.includeFontPadding = false
        v.typeface = if (medium) Typeface.create("sans-serif-medium", Typeface.NORMAL)
        else Typeface.create("sans-serif", Typeface.NORMAL)
        return v
    }

    /** 主標題漸層字：白 → 冰藍 → 薄荷綠，對應手機推送網頁 h1 的漸層文字。 */
    private inner class HeroText(ctx: android.content.Context) : TrText(ctx) {
        private var grad: LinearGradient? = null
        private var gradW = -1f
        private var gradText = ""

        private fun gradientFor(tw: Float, s: String): LinearGradient? {
            if (tw <= 0f) return null
            val old = grad
            if (old != null && tw == gradW && s == gradText) return old
            return try {
                LinearGradient(0f, 0f, tw, 0f,
                    intArrayOf(0xFFF6FDFF.toInt(), 0xFFD7ECFF.toInt(), 0xFF8CEBD5.toInt()),
                    floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP).also {
                    grad = it
                    gradW = tw
                    gradText = s
                }
            } catch (ignored: Throwable) {
                null
            }
        }

        override fun onDraw(canvas: Canvas) {
            // v9.9.59：快取漸層 Shader，避免每次重繪都重新建立原生 LinearGradient；
            // 增減焦點動畫時每個 frame 重繪，低階電視會明顯掉幀甚至因記憶體壓力被系統終止。
            val s = text?.toString() ?: ""
            val tw = Math.min(width.toFloat(), paint.measureText(s))
            val sh = try { gradientFor(tw, s) } catch (ignored: Throwable) { null }
            if (sh != null) paint.shader = sh
            try {
                super.onDraw(canvas)
            } finally {
                paint.shader = null
            }
        }
    }

    private fun heroLabel(text: String, size: Float): TextView {
        val v = HeroText(this)
        v.text = text
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, s(size).toFloat())
        v.setTextColor(0xFFF4FBFF.toInt())
        v.includeFontPadding = false
        v.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        return v
    }

    private fun hLine(): View {
        val v = View(this)
        v.setBackgroundDrawable(Shapes.hairline(this, t))
        v.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, s(2f))
        return v
    }

    private fun vSpace(h: Float): View {
        val v = View(this)
        v.layoutParams = LinearLayout.LayoutParams(1, s(h))
        return v
    }

    /** 聚焦縮放 + 空 click（之後可以覆寫成真正的動作）。 */
    private fun focusFocus(v: View, zoom: Float = 1.03f, lift: Boolean = true) {
        v.isFocusable = true
        v.setOnFocusChangeListener { view, has ->
            view.animate().scaleX(if (has) zoom else 1f).scaleY(if (has) zoom else 1f)
                .setDuration(110).start()
            if (lift) view.elevation = if (has) s(14f).toFloat() else 0f
        }
        v.setOnClickListener { }
        // v9.9.56：設定頁卡片、分類列、選擇面板選項等自訂控制項，全部由自己接住確定鍵。
        okKeyClick(v)
    }

    /** v9.9.36：向量圖示（取代 ↗ ▤ ▦ ⇪ ▣ ◎ ★ ⚙ 等文字字符，不怕個別 ROM 字型缺字變豆腐）。 */
    private fun icon(res: Int, size: Float, color: Int): ImageView {
        val v = ImageView(this)
        try { v.setImageResource(res) } catch (ignored: Throwable) { }
        try { v.setColorFilter(color) } catch (ignored: Throwable) { }
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        v.layoutParams = LinearLayout.LayoutParams(s(size), s(size))
        return v
    }

    /** 通用按鈕：主要動作＝極光青→冰藍漸層；一般動作＝半透玻璃，聚焦亮起漸層。 */
    private fun button(text: String, size: Float = 21f, primary: Boolean = false): TextView {
        val b = label(text, size, if (primary) t.onAccent else t.textPrimary, true)
        b.gravity = Gravity.CENTER
        b.setBackgroundDrawable(if (primary) Shapes.buttonPrimary(this, t)
        else Shapes.buttonSelector(this, t))
        focusFocus(b, 1.04f, false)
        b.setOnFocusChangeListener { view, has ->
            view.animate().scaleX(if (has) 1.04f else 1f).scaleY(if (has) 1.04f else 1f)
                .setDuration(110).start()
            view.elevation = if (has) s(8f).toFloat() else 0f
            b.setTextColor(if (primary || has) t.onAccent else t.textPrimary)
        }
        okKeyClick(b)
        return b
    }

    /**
     * v9.9.37：遙控「確定鍵」由按鈕自己接住（按下與放手都收），放手時直接 performClick。
     *
     * 不再依賴 ROM 預設 View 的按下狀態流程：個別電視（TCL 等）在圖層入面會出現
     * 「焦點明明在按鈕上面，但按確定鍵完全沒有反應」。由按鈕自己處理，確保一按即觸發。
     */
    private fun okKeyClick(v: View) {
        v.setOnKeyListener { view, keyCode, ev ->
            val ok = keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ||
                keyCode == android.view.KeyEvent.KEYCODE_BUTTON_A ||
                keyCode == android.view.KeyEvent.KEYCODE_BUTTON_1
            if (!ok) return@setOnKeyListener false
            if (ev.action == android.view.KeyEvent.ACTION_UP) {
                try {
                    if (view.isEnabled && view.isClickable) view.performClick()
                } catch (ignored: Throwable) { }
            }
            true
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, z(msg), Toast.LENGTH_SHORT).show()
    }

    /** 所有使用者動作都經這裡：出錯即時講出原因，不會再「按下後沒有反應」。 */
    private fun act(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            val msg = e.message ?: e.javaClass.simpleName
            lastProblem = "$tag：$msg"
            try { InstallLog.add(this, "ui", "$tag 失敗：${e.javaClass.name}: $msg") } catch (ignored: Throwable) { }
            toast("$tag 出錯：$msg")
        }
    }

    private fun firstFocusable(v: View): View? {
        // v9.9.68：先搵「可點擊」可聚焦控制項，再退而求其次搵任何可聚焦控件。
        // 舊寫法遇到說明面板（ScrollView 本身可聚焦、關閉按鈕在下面）會先揀 ScrollView，
        // 令焦點落在無 click 的捲動區，用戶就覺得「確定鍵同方向鍵都失靈」。
        val all = ArrayList<View>()
        collectFocusable(v, all)
        for (x in all) if (x.isClickable && x.isEnabled) return x
        return all.firstOrNull()
    }

    private fun collectFocusable(v: View, out: MutableList<View>) {
        if (v.visibility != View.VISIBLE || !v.isEnabled) return
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) collectFocusable(v.getChildAt(i), out)
        }
        if (v.isFocusable) out.add(v)
    }

    private fun focusFirstIn(container: View) {
        container.post {
            if (firstFocusable(container)?.requestFocus() != true) ensureFocus()
        }
    }

    private fun progress(pct: Float, color: Int): LinearLayout {
        val trackLayout = LinearLayout(this)
        trackLayout.orientation = LinearLayout.HORIZONTAL
        trackLayout.setBackgroundDrawable(Shapes.roundRect(this, 0x14FFFFFF, 6f, 0, 0f))
        trackLayout.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, s(9f))
        val w = Math.min(1f, Math.max(0.02f, pct))
        val fill = View(this)
        fill.setBackgroundDrawable(
            if (color == t.accent) Shapes.accentGradient(this, t, 6f, 0, 0f)
            else Shapes.roundRect(this, color, 6f, 0, 0f)
        )
        trackLayout.addView(fill, LinearLayout.LayoutParams(0, MATCH_PARENT, w))
        trackLayout.addView(View(this), LinearLayout.LayoutParams(0, MATCH_PARENT, Math.max(0.001f, 1f - w)))
        return trackLayout
    }

    // ------------------------------------------------------------------ 外殼

    private fun buildRoot(): View {
        val root = FrameLayout(this)
        root.setBackgroundDrawable(Shapes.screenBg(this, t))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(s(50f), s(26f), s(50f), s(22f))
        root.addView(col, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        col.addView(buildTopBar(), LinearLayout.LayoutParams(MATCH_PARENT, s(76f)))
        col.addView(vSpace(8f))
        col.addView(hLine())
        col.addView(vSpace(14f))

        val body = LinearLayout(this)
        body.orientation = LinearLayout.HORIZONTAL
        val left = buildLeft()
        leftPane = left
        body.addView(left, LinearLayout.LayoutParams(0, MATCH_PARENT, 25f))
        val right = buildRight()
        rightPane = right
        body.addView(right, LinearLayout.LayoutParams(0, MATCH_PARENT, 75f).apply {
            leftMargin = s(18f)
        })
        col.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        applyTabLayout(tabIndex)

        col.addView(vSpace(12f))
        col.addView(buildBottom(), LinearLayout.LayoutParams(MATCH_PARENT, s(34f)))
        return root
    }

    private fun buildTopBar(): View {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL

        // v9.9.58：頂欄對齊手機推送網頁——品牌 Logo＋品牌名／副標，中間分頁收入深色玻璃導覽槽。
        // v9.9.69：移除應用縮圖後面的圓形玻璃底，避免與整體極光玻璃介面衝突。
        val logo = ImageView(this)
        try { logo.setImageDrawable(packageManager.getApplicationIcon(packageName)) } catch (ignored: Throwable) { }
        logo.setPadding(0, 0, 0, 0)
        logo.scaleType = ImageView.ScaleType.FIT_CENTER
        bar.addView(logo, LinearLayout.LayoutParams(s(54f), s(54f)))

        val brand = LinearLayout(this)
        brand.orientation = LinearLayout.VERTICAL
        brand.setPadding(s(14f), 0, 0, 0)
        brand.addView(label("應用管家 TV", 26f, t.textPrimary, true))
        brand.addView(label("智慧電視管理中心 · v${appVersionName()}", 13.5f, t.textSecondary))
        bar.addView(brand, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.gravity = Gravity.CENTER_VERTICAL
        tabs.setPadding(s(6f), s(5f), s(6f), s(5f))
        tabs.setBackgroundDrawable(Shapes.roundRect(this, 0xCC0A1119.toInt(), 18f, 0x1FFFFFFF, 1f))
        for (i in tabNames.indices) {
            val pill = buildTabPill(tabNames[i], i)
            tabPills.add(pill)
            tabs.addView(pill, LinearLayout.LayoutParams(s(112f), s(46f)).apply {
                if (i > 0) leftMargin = s(4f)
            })
        }
        bar.addView(tabs, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = s(24f) })

        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        val right = LinearLayout(this)
        right.orientation = LinearLayout.HORIZONTAL
        right.gravity = Gravity.CENTER_VERTICAL

        // 連線狀態膠囊（對應手機網頁的「已連線」pill）
        val live = LinearLayout(this)
        live.orientation = LinearLayout.HORIZONTAL
        live.gravity = Gravity.CENTER_VERTICAL
        live.setPadding(s(11f), 0, s(12f), 0)
        live.setBackgroundDrawable(Shapes.roundRect(this, tint(t.accent, 0x17), 12f, tint(t.accent, 0x38), 1f))
        val dot = View(this)
        dot.setBackgroundDrawable(Shapes.accentBlock(this, t, 4f))
        live.addView(dot, LinearLayout.LayoutParams(s(7f), s(7f)).apply { rightMargin = s(7f) })
        tvIp = label("—", 15f, t.accent, true)
        live.addView(tvIp)
        right.addView(live, LinearLayout.LayoutParams(WRAP_CONTENT, s(36f)).apply { rightMargin = s(14f) })

        tvClock = label("--:--", 16f, t.textSecondary)
        right.addView(tvClock, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = s(14f) })

        // v9.9.67：APK 管理與設定同屬次級入口，移除漸層搶焦，避免與目前分頁同時出現兩個高亮。
        val install = button("APK 管理", 18f, false)
        install.setOnClickListener { act("APK 管理") { openInstall() } }
        right.addView(install, LinearLayout.LayoutParams(s(118f), s(44f)).apply { rightMargin = s(8f) })

        val cfg = button("設定", 18f, false)
        cfg.setOnClickListener { act("設定") { openSettings() } }
        right.addView(cfg, LinearLayout.LayoutParams(s(84f), s(44f)))
        bar.addView(right, LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
        return bar
    }

    private fun buildTabPill(name: String, index: Int): TextView {
        val pill = label(name, 20f, t.textSecondary, true)
        pill.gravity = Gravity.CENTER
        pill.isFocusable = true
        pill.setOnClickListener { act("切換分頁") { selectTab(index) } }
        okKeyClick(pill)
        pill.setOnFocusChangeListener { v, has ->
            v.animate().scaleX(if (has) 1.04f else 1f).scaleY(if (has) 1.04f else 1f).setDuration(110).start()
            if (tabIndex != index) {
                (v as TextView).setTextColor(if (has) t.textPrimary else t.textSecondary)
                v.setBackgroundDrawable(
                    if (has) Shapes.roundRect(this, tint(t.accent, 0x26), 14f, t.accent, 1.5f)
                    else Shapes.tabIdle(this, t)
                )
            }
        }
        return pill
    }

    private fun paintTabs() {
        for (i in tabPills.indices) {
            val p = tabPills[i]
            val on = i == tabIndex
            p.setTextColor(if (on) t.onAccent else t.textSecondary)
            p.setBackgroundDrawable(
                if (on) Shapes.tabActive(this, t)
                else Shapes.tabIdle(this, t)
            )
        }
    }

    // ------------------------------------------------------------------ 左欄

    private fun buildLeft(): View {
        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL

        val dev = buildDeviceCard()
        deviceCard = dev
        left.addView(dev, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val devGap = vSpace(14f)
        deviceGap = devGap
        left.addView(devGap)
        left.addView(buildStatusCard(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        left.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        left.addView(buildHintCard(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return left
    }

    private fun panel(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        p.setBackgroundDrawable(Shapes.panelBg(this, t))
        p.setPadding(s(22f), s(20f), s(22f), s(20f))
        return p
    }

    private fun buildDeviceCard(): View {
        val card = panel()

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val box = FrameLayout(this)
        box.setBackgroundDrawable(Shapes.logoChip(this, t))
        // v9.9.36：不再重複用 app icon（頂欄 logo 已經是），改放電視機圖示代表裝置
        val tvIc = icon(R.drawable.ic_t_tv, 28f, t.accent)
        box.addView(tvIc, FrameLayout.LayoutParams(s(28f), s(28f), Gravity.CENTER))
        head.addView(box, LinearLayout.LayoutParams(s(54f), s(54f)))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(s(14f), 0, 0, 0)
        tvModel = label("載入中…", 23f, t.textPrimary, true)
        tvModel!!.maxLines = 1
        tvModel!!.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(tvModel)
        texts.addView(label("Android ${android.os.Build.VERSION.RELEASE ?: "—"}", 15f, t.textDim))
        head.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        card.addView(head)

        card.addView(vSpace(14f))
        tvBrand = kvRow(card, "品牌", "—", true)
        tvHome = kvRow(card, "當前桌面", "—", false)
        return card
    }

    private fun kvRow(parent: LinearLayout, key: String, value: String, first: Boolean): TextView {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(label(key, 16f, t.textDim))
        val v = label(value, 17f, t.textPrimary, true)
        v.maxLines = 1
        v.ellipsize = android.text.TextUtils.TruncateAt.END
        v.gravity = Gravity.END
        row.addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        parent.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(32f)).apply {
            if (!first) topMargin = s(6f)
        })
        return v
    }

    private fun buildStatusCard(): View {
        val card = panel()
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(label("運行狀態", 20f, t.textPrimary, true))
        head.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        head.addView(label("即時", 15f, t.textDim))
        card.addView(head)

        val memHead = LinearLayout(this)
        memHead.orientation = LinearLayout.HORIZONTAL
        memHead.gravity = Gravity.CENTER_VERTICAL
        memHead.addView(label("內存", 16f, t.textSecondary))
        memHead.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        tvMemPct = label("—", 14f, t.textDim)
        memHead.addView(tvMemPct)
        card.addView(memHead, LinearLayout.LayoutParams(MATCH_PARENT, s(28f)).apply { topMargin = s(12f) })

        tvMemValue = label("—", 17f, t.textPrimary, true)
        tvMemValue!!.maxLines = 1
        tvMemValue!!.ellipsize = android.text.TextUtils.TruncateAt.END
        card.addView(tvMemValue, LinearLayout.LayoutParams(MATCH_PARENT, s(26f)))
        memBarHost = LinearLayout(this)
        memBarHost!!.orientation = LinearLayout.VERTICAL
        memBarHost!!.addView(progress(0.5f, t.accent), LinearLayout.LayoutParams(MATCH_PARENT, s(9f)))
        card.addView(memBarHost, LinearLayout.LayoutParams(MATCH_PARENT, s(9f)).apply { topMargin = s(6f) })

        val stHead = LinearLayout(this)
        stHead.orientation = LinearLayout.HORIZONTAL
        stHead.gravity = Gravity.CENTER_VERTICAL
        stHead.addView(label("儲存", 16f, t.textSecondary))
        stHead.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        tvStorePct = label("—", 14f, t.textDim)
        stHead.addView(tvStorePct)
        card.addView(stHead, LinearLayout.LayoutParams(MATCH_PARENT, s(28f)).apply { topMargin = s(14f) })

        tvStoreValue = label("—", 17f, t.textPrimary, true)
        tvStoreValue!!.maxLines = 1
        tvStoreValue!!.ellipsize = android.text.TextUtils.TruncateAt.END
        card.addView(tvStoreValue, LinearLayout.LayoutParams(MATCH_PARENT, s(26f)))
        storeBarHost = LinearLayout(this)
        storeBarHost!!.orientation = LinearLayout.VERTICAL
        storeBarHost!!.addView(progress(0.25f, t.accent), LinearLayout.LayoutParams(MATCH_PARENT, s(9f)))
        card.addView(storeBarHost, LinearLayout.LayoutParams(MATCH_PARENT, s(9f)).apply { topMargin = s(6f) })
        return card
    }

    private fun buildHintCard(): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundDrawable(Shapes.innerCard(this, t))
        card.setPadding(s(16f), s(12f), s(16f), s(12f))
        card.addView(label("方向鍵移動焦點 · 確定鍵進入\nMENU 開設定（主題 · 縮放 · 更新 · 備份）", 14f, t.textSecondary))
        return card
    }

    // ------------------------------------------------------------------ 右欄

    private fun buildRight(): View {
        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL

        // v9.9.58：對齊手機推送網頁的 Hero 區——大寫細字眉標＋漸層大標＋說明副標。
        val hero = LinearLayout(this)
        hero.orientation = LinearLayout.VERTICAL
        val eyebrowRow = LinearLayout(this)
        eyebrowRow.orientation = LinearLayout.HORIZONTAL
        eyebrowRow.gravity = Gravity.CENTER_VERTICAL
        val bar = View(this)
        bar.setBackgroundDrawable(Shapes.accentBlock(this, t, 2f))
        eyebrowRow.addView(bar, LinearLayout.LayoutParams(s(18f), s(2.5f)).apply { rightMargin = s(8f) })
        val eyebrow = label("APP MANAGER TV", 13f, t.accent, true)
        try { eyebrow.letterSpacing = 0.16f } catch (ignored: Throwable) { }
        eyebrowRow.addView(eyebrow)
        hero.addView(eyebrowRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        tvHeroTitle = heroLabel("常用工具", 36f)
        tvHeroTitle!!.maxLines = 1
        tvHeroTitle!!.ellipsize = android.text.TextUtils.TruncateAt.END
        hero.addView(tvHeroTitle, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(5f) })

        tvHeroSub = label("", 15f, t.textSecondary)
        tvHeroSub!!.maxLines = 1
        tvHeroSub!!.ellipsize = android.text.TextUtils.TruncateAt.END
        hero.addView(tvHeroSub, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(5f) })
        hero.setPadding(s(2f), 0, 0, 0)
        heroWrap = hero
        right.addView(hero, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val gap = vSpace(10f)
        heroGap = gap
        right.addView(gap)

        host = FrameLayout(this)
        right.addView(host, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        paintTabs()
        selectTab(0)
        return right
    }

    /**
     * v9.9.70：應用頁全寬顯示（隱藏左側品牌／目前桌面／運行狀態欄與 Hero 標題），其餘分頁維持左右分欄。
     * v9.9.72：垃圾清理頁同樣隱藏左側裝置資訊欄（品牌／目前桌面／運行狀態），清單與底部按鈕改為全寬；
     * 清理頁保留共用 Hero 標題（「垃圾清理」大標題與副標）。
     */
    /**
     * v9.9.70：應用頁全寬顯示（隱藏左側裝置資訊欄與 Hero 標題），其餘分頁維持左右分欄。
     * v9.9.72：垃圾清理頁只隱藏左側「裝置資訊卡」，保留「運行狀態」卡與提示卡。
     * v9.9.73：桌面管理頁全寬顯示（隱藏左側裝置資訊卡、運行狀態卡與提示卡），保留共用 Hero 標題。
     * v9.9.74：推送中心頁同樣全寬顯示（隱藏左側裝置資訊卡、運行狀態卡與提示卡），保留共用 Hero 標題。
     */
    private fun applyTabLayout(index: Int) {
        val left = leftPane ?: return
        val right = rightPane ?: return
        val hideLeft = index == 2 || index == 3 || index == 4
        val hideHero = index == 2
        left.visibility = if (hideLeft) View.GONE else View.VISIBLE
        val lpL = left.layoutParams as? LinearLayout.LayoutParams ?: return
        lpL.width = 0
        lpL.weight = if (hideLeft) 0f else 25f
        left.layoutParams = lpL
        val lpR = right.layoutParams as? LinearLayout.LayoutParams ?: return
        lpR.width = 0
        lpR.weight = if (hideLeft) 1f else 75f
        lpR.leftMargin = if (hideLeft) 0 else s(18f)
        right.layoutParams = lpR
        heroWrap?.visibility = if (hideHero) View.GONE else View.VISIBLE
        heroGap?.visibility = if (hideHero) View.GONE else View.VISIBLE
        val hideDevice = index == 1
        deviceCard?.visibility = if (hideDevice) View.GONE else View.VISIBLE
        deviceGap?.visibility = if (hideDevice) View.GONE else View.VISIBLE
    }

    private fun selectTab(index: Int) {
        tabIndex = index
        applyTabLayout(index)
        paintTabs()
        val heroTitles = arrayOf("常用工具", "垃圾清理", "應用管理", "桌面管理", "推送中心")
        val heroSubs = arrayOf(
            "在同一個 Wi-Fi 下管理電視應用、儲存空間、桌面與手機推送。",
            "掃描快取、上傳殘留、縮圖、安裝包與卸載殘留，一鍵釋放空間。",
            "搜尋、篩選、開啟、備份或卸載電視上的應用程式。",
            "檢視已安裝桌面，設定或清除目前預設桌面。",
            "以手機掃碼上傳 APK 或圖片，亦可下載電視匯出的備份與報告。"
        )
        tvHeroTitle?.text = heroTitles.getOrElse(index) { "" }
        tvHeroSub?.text = heroSubs.getOrElse(index) { "" }
        val h = host ?: return
        var target = views[index]
        if (target == null) {
            target = try {
                when (index) {
                    0 -> buildHome()
                    1 -> buildClean()
                    2 -> buildApps()
                    3 -> buildDesktop()
                    else -> buildPush()
                }
            } catch (e: Throwable) {
                lastProblem = "建立分頁 $index 失敗：${e.message}"
                try { InstallLog.add(this, "ui", lastProblem) } catch (ignored: Throwable) { }
                buildErrorPage("分頁載入失敗", e)
            }
            views[index] = target
        }
        h.removeAllViews()
        h.addView(target, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        paintBottomHint()
        focusFirstIn(target)
        // 應用頁：磁貼是自己可聚焦，頁面一出現就把焦點放到第一格，遙控不會「未知去邊」
        if (index == 2) {
            appGrid?.post {
                if (tileViews.none { it.isFocused || it.hasFocus() }) tileViews.firstOrNull()?.requestFocus()
            }
        }
    }

    /** 分頁建立失敗時的替代頁：不會白屏，會講原因。 */
    private fun buildErrorPage(title: String, e: Throwable?) : View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setGravity(Gravity.CENTER)
        wrap.setBackgroundDrawable(Shapes.panelBg(this, t))
        wrap.setPadding(s(30f), s(26f), s(30f), s(26f))
        wrap.addView(label(title, 26f, t.textPrimary, true))
        wrap.addView(vSpace(10f))
        val detail = e?.message ?: "未知原因"
        val msg = label(detail, 18f, t.textDim)
        wrap.addView(msg)
        wrap.addView(vSpace(6f))
        val kind = e?.javaClass?.simpleName ?: "Error"
        wrap.addView(label("$kind · 已寫入安裝記錄，可於「應用 → 安裝記錄」查看", 15f, t.textDim))
        wrap.addView(vSpace(16f))
        val retry = button("重新嘗試", 20f, true)
        retry.setOnClickListener { act("重試") { views[tabIndex] = null; selectTab(tabIndex) } }
        wrap.addView(retry, LinearLayout.LayoutParams(s(220f), s(52f)))
        return wrap
    }

    // ------------------------------------------------------------------ 首頁

    private fun buildHome(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        // v9.9.36：工具圖示改用向量圖（舊版用 ↗ ▤ ▦ ⇪ ▣ ◎ 文字字符，個別 ROM 顯示生硬／缺字）
        val toolIcons = intArrayOf(
            R.drawable.ic_t_boost, R.drawable.ic_t_clean, R.drawable.ic_t_apps,
            R.drawable.ic_t_push, R.drawable.ic_t_tv, R.drawable.ic_t_settings
        )
        val tools = arrayOf(
            arrayOf("一鍵加速", "結束後台進程 · 回收記憶體"),
            arrayOf("垃圾清理", "快取 · 安裝包 · 縮圖 · 殘留"),
            arrayOf("應用管理", "打開 · 備份 · 詳情 · 卸載"),
            arrayOf("推送中心", "手機掃碼上傳安裝包 / 壁紙"),
            arrayOf("桌面管理", "預設桌面 · 已安裝桌面"),
            arrayOf("設定與關於", "主題 · 縮放 · 更新 · 備份")
        )
        for (r in 0 until 3) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (c in 0 until 2) {
                val idx = r * 2 + c
                val card = toolCard(toolIcons[idx], tools[idx][0], tools[idx][1], idx)
                focusFocus(card, 1.02f)
                card.setOnClickListener { act(tools[idx][0]) { onToolClick(idx) } }
                row.addView(card, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                    if (c > 0) leftMargin = s(16f)
                })
            }
            wrap.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
                if (r > 0) topMargin = s(14f)
            })
        }
        updateHomeSubs()
        return wrap
    }

    private fun updateHomeSubs() {
        if (memTotal > 0) homeSubs[0]?.text = "可用 ${Ui.readableSize(memAvail)} / 共 ${Ui.readableSize(memTotal)}"
        // v9.9.54：主頁摘要涵蓋全部五類；清到 0 都會更新（之前清完仍然停舊字）
        if (cleanScanned) {
            if (cleanTotal > 0) {
                homeSubs[1]?.text = "可清理 ${Ui.readableSize(cleanTotal)} · 快取 ${Ui.readableSize(cacheBytes)} · 上傳殘留 ${Ui.readableSize(pushBytes)}"
            } else {
                homeSubs[1]?.text = "目前未發現垃圾，系統狀態良好"
            }
        }
        if (apps.isNotEmpty()) {
            homeSubs[2]?.text = "已安裝 ${apps.size} 個 · 第三方 ${apps.count { !it.system }} 個"
        } else if (!appsLoading) {
            homeSubs[2]?.text = "無法讀取應用清單 · 進入查看原因"
        }
        val ip = tvIp?.text?.toString()
        if (ip != null && ip != "—" && ip != "未連網") homeSubs[3]?.text = "http://$ip:8081"
        homeSubs[4]?.text = "當前：${tvHome?.text ?: "—"}"
        homeSubs[5]?.text = "Android ${android.os.Build.VERSION.RELEASE} · ${screenW}×$screenH"
    }

    private fun onToolClick(idx: Int) {
        when (idx) {
            0 -> accelerate()
            1 -> selectTab(1)
            2 -> selectTab(2)
            3 -> selectTab(4)
            4 -> selectTab(3)
            else -> openSettings()
        }
    }

    private fun toolCard(res: Int, title: String, sub: String, idx: Int): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.setBackgroundDrawable(Shapes.cardSelector4(this, t))
        card.setPadding(s(22f), s(16f), s(20f), s(16f))

        val box = FrameLayout(this)
        box.setBackgroundDrawable(Shapes.logoChip(this, t))
        box.addView(icon(res, 34f, t.accent), FrameLayout.LayoutParams(s(34f), s(34f), Gravity.CENTER))
        card.addView(box, LinearLayout.LayoutParams(s(66f), s(66f)))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(s(16f), 0, s(6f), 0)
        texts.addView(label(title, 25f, t.textPrimary, true))
        texts.addView(vSpace(6f))
        val subView = label(sub, 16f, t.textSecondary)
        subView.maxLines = 1
        subView.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(subView)
        homeSubs[idx] = subView
        card.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

        val chev = icon(R.drawable.ic_chevron, 26f, tint(t.accent, 0xCC))
        card.addView(chev, LinearLayout.LayoutParams(s(26f), s(26f)))
        return card
    }

    // ------------------------------------------------------------------ 應用頁

    /** v9.9.25：預設每行 5 格（對齊參考圖的疏朗排法），可用設定改成 4 或 6 列。 */
    private fun gridCols(): Int {
        val p = prefInt("cols", 0)
        return if (p in 4..6) p else 5
    }

    /** 橫向卡片：左圖示、右名稱＋副標，逐級放大留白。 */
    private fun cardH(): Float = when (prefInt("card_size", 1)) {        0 -> 82f
        2 -> 112f
        else -> 96f
    }

    private fun cardIcon(): Float = when (prefInt("card_size", 1)) {
        0 -> 44f
        2 -> 66f
        else -> 58f
    }

    /**
     * v9.9.32：把已聚焦的磁貼捲入清單可視範圍（保險用）。
     *
     * ScrollView 自己會在 requestChildFocus 時捲動，但個別 ROM 在「版面未完成」時會漏掉，
     * 這裡再補一次：用座標比對，上緣超出頂部就向上捲，下緣超出底部就向下捲。
     */
    private fun revealTile(v: View?) {
        val sv = appGrid ?: return
        if (v == null) return
        sv.post {
            if (v !== currentFocus) return@post
            if (sv.height <= 0 || v.height <= 0 || v.width <= 0) return@post
            if (v.height >= sv.height) return@post
            val pad = s(10f)
            val r = android.graphics.Rect()
            v.getDrawingRect(r)
            try {
                sv.offsetDescendantRectToMyCoords(v, r)
            } catch (t: Throwable) { return@post }
            val dy = when {
                r.top < pad -> r.top - pad
                r.bottom > sv.height - pad -> r.bottom - (sv.height - pad)
                else -> 0
            }
            if (dy != 0) sv.smoothScrollBy(0, dy)
        }
    }

    /**
     * v9.9.27：篩選列／工具列按「向下」時，直接把焦點交給應用清單第一格。
     *
     * 個別電視 ROM 由按鈕向下搜尋焦點時，會停留在同一列或者跳至其他按鈕，令遙控似乎「拉不落」。
     * 按鈕本身不處理 DPAD_DOWN，事件會浮上容器，這裡一次過接住；清單為空就交回系統處理。
     */
    private fun downToGrid(row: ViewGroup?) {
        if (row == null) return
        row.setOnKeyListener { _, keyCode, ev ->
            if (ev.action == android.view.KeyEvent.ACTION_DOWN &&
                keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
            ) {
                val first = tileViews.firstOrNull()
                if (first != null && first.requestFocus()) true else false
            } else false
        }
    }

    /** v9.9.28：按位置（清單索引）找回磁貼；v9.9.32 起全部已建立，直接取。 */
    private fun findTileAt(position: Int): View? = tileViews.getOrNull(position)

    /** 目前聚焦中的磁貼位置，沒有就回 -1。 */
    private fun focusedTilePosition(): Int {
        val f = currentFocus ?: return -1
        for (i in tileViews.indices) if (tileViews[i] === f) return i
        return -1
    }

    private fun buildApps(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        // v9.9.41：分頁重建（例如改完每行卡片數／卡片大小）會再入一次 buildApps，
        // 舊的篩選膠囊一定要清除，否則 filterChips 會累積成 12 個，paintFilters 讀 filterNames[6] 即崩潰。
        filterChips.clear()

        // v9.9.71：應用頁全寬排版下恢復與其他分頁一致的頁首標題（眉標／大標題／副標各自成行），
        // 加大行距與下方留白，避免文字擠在同一行、版面侷促。
        val pageHead = LinearLayout(this)
        pageHead.orientation = LinearLayout.VERTICAL
        pageHead.setPadding(s(2f), s(2f), 0, 0)
        val eyeRow = LinearLayout(this)
        eyeRow.orientation = LinearLayout.HORIZONTAL
        eyeRow.gravity = Gravity.CENTER_VERTICAL
        val eyeBar = View(this)
        eyeBar.setBackgroundDrawable(Shapes.accentBlock(this, t, 2f))
        eyeRow.addView(eyeBar, LinearLayout.LayoutParams(s(18f), s(2.5f)).apply { rightMargin = s(8f) })
        val eye = label("APP MANAGER TV", 13f, t.accent, true)
        try { eye.letterSpacing = 0.16f } catch (ignored: Throwable) { }
        eyeRow.addView(eye)
        pageHead.addView(eyeRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val pageTitle = heroLabel("應用管理", 36f)
        pageTitle.maxLines = 1
        pageTitle.ellipsize = android.text.TextUtils.TruncateAt.END
        pageHead.addView(pageTitle, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(6f) })

        val pageSub = label("搜尋、篩選、開啟、備份或卸載電視上的應用程式。", 15f, t.textSecondary)
        pageSub.maxLines = 1
        pageSub.ellipsize = android.text.TextUtils.TruncateAt.END
        pageHead.addView(pageSub, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(7f) })
        wrap.addView(pageHead, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        wrap.addView(vSpace(14f))

        // 第一行：篩選膠囊 + 狀態
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.gravity = Gravity.CENTER_VERTICAL
        for (i in filterNames.indices) {
            val chip = label("", 16f, t.textSecondary, true)
            chip.gravity = Gravity.CENTER
            chip.setPadding(s(15f), 0, s(15f), 0)
            chip.setBackgroundDrawable(Shapes.chipSelector(this, t))
            focusFocus(chip, 1.04f, false)
            val mode = i
            chip.setOnClickListener { act("篩選") { filterMode = mode; applyFilter() } }
            filterChips.add(chip)
            chips.addView(chip, LinearLayout.LayoutParams(WRAP_CONTENT, s(42f)).apply {
                if (i > 0) leftMargin = s(7f)
            })
        }
        tvAppState = label("", 15f, t.textDim)
        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.gravity = Gravity.CENTER_VERTICAL
        chipRow.addView(chips, LinearLayout.LayoutParams(WRAP_CONTENT, s(42f)))
        chipRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        chipRow.addView(tvAppState)
        val bReload = button("重讀", 16f)
        bReload.setOnClickListener { act("重讀清單") { loadApps(); toast("重新讀取應用清單…") } }
        chipRow.addView(bReload, LinearLayout.LayoutParams(s(86f), s(38f)).apply { leftMargin = s(10f) })
        downToGrid(chipRow)
        wrap.addView(chipRow, LinearLayout.LayoutParams(MATCH_PARENT, s(42f)))

        wrap.addView(vSpace(12f))

        // 第二行：搜尋 / 排序 / 多選 / 全部備份
        val tools = LinearLayout(this)
        tools.orientation = LinearLayout.HORIZONTAL
        tools.gravity = Gravity.CENTER_VERTICAL
        val bSearch = button("搜尋", 17f)
        bSearch.setOnClickListener { act("搜尋") { showSearch() } }
        tools.addView(bSearch, LinearLayout.LayoutParams(s(104f), s(40f)))

        tvSort = button("排序·${sortNames[sortMode]}", 17f)
        tvSort!!.setOnClickListener {
            act("排序") {
                sortMode = (sortMode + 1) % sortNames.size
                savePref("sort", sortMode)
                tvSort?.text = "排序·${sortNames[sortMode]}"
                applyFilter()
            }
        }
        tools.addView(tvSort, LinearLayout.LayoutParams(s(150f), s(40f)).apply { leftMargin = s(8f) })

        tvMulti = button("多選", 17f)
        tvMulti!!.setOnClickListener { act("多選") { if (selectMode) exitSelect() else enterSelect(null) } }
        tools.addView(tvMulti, LinearLayout.LayoutParams(s(96f), s(40f)).apply { leftMargin = s(8f) })

        val bRank = button("大小排行", 17f)
        bRank.setOnClickListener { act("排行") { showRank() } }
        tools.addView(bRank, LinearLayout.LayoutParams(s(132f), s(40f)).apply { leftMargin = s(8f) })

        // v9.9.18：原本這裡是「安裝 APK」，同頂欄常駐的按鈕一模一樣 → 改為安裝記錄。
        val bLog = button("安裝記錄", 17f)
        bLog.setOnClickListener { act("安裝記錄") { showInstallLog() } }
        tools.addView(bLog, LinearLayout.LayoutParams(s(132f), s(40f)).apply { leftMargin = s(8f) })

        tools.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        downToGrid(tools)
        wrap.addView(tools, LinearLayout.LayoutParams(MATCH_PARENT, s(40f)))

        // 多選工具列（平常隱藏）
        selectBar = LinearLayout(this)
        selectBar!!.orientation = LinearLayout.HORIZONTAL
        selectBar!!.gravity = Gravity.CENTER_VERTICAL
        selectBar!!.visibility = View.GONE
        tvSelectInfo = label(selText(0), 17f, t.textPrimary, true)
        selectBar!!.addView(tvSelectInfo)
        selectBar!!.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val bAll = button("全選", 16f)
        bAll.setOnClickListener {
            act("全選") {
                selected.clear()
                for (e in shownApps) selected.add(e.pkg)
                renderAppsGrid()
                updateSelectInfo()
            }
        }
        selectBar!!.addView(bAll, LinearLayout.LayoutParams(s(88f), s(38f)))
        val bUnSel = button("卸載所選", 16f)
        bUnSel.setOnClickListener { act("批量卸載") { batchUninstall() } }
        selectBar!!.addView(bUnSel, LinearLayout.LayoutParams(s(130f), s(38f)))
        val bBakSel = button("備份所選", 16f)
        bBakSel.setOnClickListener { act("批量備份") { backupSelected() } }
        selectBar!!.addView(bBakSel, LinearLayout.LayoutParams(s(130f), s(38f)).apply { leftMargin = s(8f) })
        val bExit = button("取消", 16f)
        bExit.setOnClickListener { act("取消多選") { exitSelect() } }
        selectBar!!.addView(bExit, LinearLayout.LayoutParams(s(96f), s(38f)).apply { leftMargin = s(8f) })
        wrap.addView(selectBar!!, LinearLayout.LayoutParams(MATCH_PARENT, s(38f)).apply { topMargin = s(8f) })

        // v9.9.32：ScrollView + 垂直 LinearLayout，全部磁貼一次建立（不再用會回收子項的 GridView）
        val sv = ScrollView(this)
        sv.isFocusable = false
        sv.isVerticalScrollBarEnabled = false
        sv.setFillViewport(true)
        sv.overScrollMode = View.OVER_SCROLL_NEVER
        val box2 = LinearLayout(this)
        box2.orientation = LinearLayout.VERTICAL
        sv.addView(box2, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        appGrid = sv
        appGridBox = box2
        wrap.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = s(12f) })

        paintFilters()
        applyFilter()
        // v9.9.28：把版面數字寫入「安裝記錄」，回報「拉不落」時可以直接看到是哪個環節
        sv.post {
            try {
                InstallLog.add(this, "apps",
                    "應用頁版面：${gridCols()} 列 · 清單高 ${sv.height}px · 已建立 ${tileViews.size} 格" +
                    " · 共 ${shownApps.size} 個 · 卡片 ${s(cardH())}px · 間距 ${s(14f)}px")
            } catch (ignored: Throwable) { }
        }
        return wrap
    }

    private fun loadFavs() {
        favs = HashSet()
        val raw = prefStr("favs", "")
        for (p in raw.split("|")) if (p.isNotEmpty()) favs.add(p)
    }

    private fun saveFavs() {
        savePref("favs", favs.joinToString("|"))
    }

    private fun toggleFav(e: AppEntry): Boolean {
        val on = if (!favs.remove(e.pkg)) { favs.add(e.pkg); true } else false
        saveFavs()
        applyFilter()
        return on
    }

    private fun paintFilters() {
        val counts = intArrayOf(apps.size, apps.count { !it.system }, apps.count { it.system },
            apps.count { it.disabled }, apps.count { recents.contains(it.pkg) },
            apps.count { favs.contains(it.pkg) })
        for (i in filterChips.indices) {
            if (i >= filterNames.size || i >= counts.size) break
            val c = filterChips[i]
            c.text = "${filterNames[i]} ${counts[i]}"
            val on = i == filterMode
            c.setTextColor(if (on) t.onAccent else t.textSecondary)
            c.setBackgroundDrawable(
                if (on) Shapes.chipSelected(this, t) else Shapes.chipSelector(this, t)
            )
        }
    }

    private fun applyFilter() {
        var list = when (filterMode) {
            1 -> apps.filter { !it.system }
            2 -> apps.filter { it.system }
            3 -> apps.filter { it.disabled }
            4 -> {
                val idx = HashMap<String, Int>()
                for ((i, p) in recents.withIndex()) idx[p] = i
                apps.filter { idx.containsKey(it.pkg) }.sortedBy { idx[it.pkg] ?: 99 }
            }
            5 -> apps.filter { favs.contains(it.pkg) }
            else -> apps
        }
        if (query.isNotEmpty()) {
            val q = query.lowercase(Locale.ROOT)
            list = list.filter { it.label.lowercase(Locale.ROOT).contains(q) || it.pkg.lowercase(Locale.ROOT).contains(q) }
        }
        if (filterMode != 4) {
            list = when (sortMode) {
                1 -> list.sortedByDescending { it.size }
                2 -> list.sortedByDescending { it.installTime }
                else -> list
            }
        }
        shownApps = list
        renderAppsGrid()
        paintFilters()
        val state = when {
            appsLoading -> "讀取中…"
            appsError != null -> "讀取失敗：$appsError"
            apps.isEmpty() -> "讀到 0 個應用"
            else -> "顯示 ${shownApps.size} / 共 ${apps.size} 個"
        }
        tvAppState?.text = state
        updateSelectInfo()
        updateHomeSubs()
        // v9.9.29：篩選／排序後，原本聚焦的磁貼可能已經不存在 → 補回焦點
        appGrid?.post {
            val f = currentFocus
            if (f == null || !f.isShown || !f.isAttachedToWindow) ensureFocus()
        }
    }

    private fun enterSelect(first: AppEntry?) {
        selectMode = true
        selected.clear()
        if (first != null) selected.add(first.pkg)
        if (selectBar != null) selectBar!!.visibility = View.VISIBLE
        tvMulti?.text = "完成"
        renderAppsGrid()
        updateSelectInfo()
    }

    private fun exitSelect() {
        selectMode = false
        selected.clear()
        if (selectBar != null) selectBar!!.visibility = View.GONE
        tvMulti?.text = "多選"
        renderAppsGrid()
        updateSelectInfo()
    }

    private fun toggleSelect(e: AppEntry) {
        if (!selected.remove(e.pkg)) selected.add(e.pkg)
        renderAppsGrid()
        updateSelectInfo()
    }

    /** v9.9.43：英文介面直接組英文句，免片段表逐字替換出「3 more」這種半中半英。 */
    private fun isEnglish(): Boolean = langIndex == 2

    private fun selText(n: Int): String =
        if (isEnglish()) "Selected $n" else "已選 $n 個"

    /** v9.9.44：自檢結果摘要（英文介面直接組英文句，免得片段表拼出「more要注意」）。 */
    private fun selfCheckSummary(fail: Int): String = when {
        fail < 0 -> if (isEnglish()) "Run check" else "執行檢查"
        fail == 0 -> if (isEnglish()) "All passed" else "全部通過"
        else -> if (isEnglish()) "$fail item(s) to review" else "$fail 項要注意"
    }

    private fun updateSelectInfo() {
        tvSelectInfo?.text = selText(selected.size)
    }

    private fun showSearch() {
        val box = FrameLayout(this)
        box.setBackgroundColor(tint(t.bgBottom, 0xF2))
        box.isClickable = true

        val card = panel()
        card.setPadding(s(26f), s(22f), s(26f), s(22f))
        box.addView(card, FrameLayout.LayoutParams(s(760f), WRAP_CONTENT).apply { gravity = Gravity.CENTER })

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(label("搜尋應用", 24f, t.textPrimary, true))
        head.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        head.addView(label("${apps.size} 個可搜", 15f, t.textDim))
        card.addView(head)
        card.addView(vSpace(14f))

        val input = EditText(this)
        input.hint = "輸入名稱或包名…"
        input.setTextSize(TypedValue.COMPLEX_UNIT_PX, s(22f).toFloat())
        input.setTextColor(t.textPrimary)
        input.setHintTextColor(t.textDim)
        input.setSingleLine(true)
        input.setBackgroundDrawable(Shapes.searchBox(this, t))
        input.setPadding(s(18f), s(10f), s(18f), s(10f))
        input.setText(query)
        // v9.9.52：EditText 會攔截方向鍵，所以輸入框只負責顯示，不納入焦點鏈
        input.isFocusable = false
        input.isFocusableInTouchMode = false
        input.isCursorVisible = false
        card.addView(input, LinearLayout.LayoutParams(MATCH_PARENT, s(58f)))

        val result = label(if (query.isEmpty()) "輸入期間即時篩選" else "關鍵字：$query", 16f, t.textDim)
        card.addView(result, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(10f) })

        // v9.9.53：不再依賴系統焦點／預設 click 轉換。整塊螢幕鍵盤由 dispatchKeyEvent 自己接管：
        // 方向鍵移動自家選取格、確定鍵直接執行。個別電視圖層內焦點入不到或者 OK 不會變 click 都照樣用得。
        val kbHost = LinearLayout(this)
        kbHost.orientation = LinearLayout.VERTICAL
        val rowViews = ArrayList<ArrayList<TextView>>()
        val rowRuns = ArrayList<ArrayList<() -> Unit>>()

        fun addRow(items: List<Pair<String, () -> Unit>>, weights: FloatArray?, h: Float, top: Float) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            val vs = ArrayList<TextView>()
            val rs = ArrayList<() -> Unit>()
            for ((i, it) in items.withIndex()) {
                val b = label(it.first, 17f, t.textPrimary, true)
                b.gravity = Gravity.CENTER
                b.setPadding(0, 0, 0, 0)
                b.isFocusable = false
                b.isClickable = true
                val run = it.second
                b.setOnClickListener {
                    try { run() } catch (e: Throwable) { toast("鍵盤出錯：${e.message ?: e.javaClass.simpleName}") }
                }
                r.addView(b, LinearLayout.LayoutParams(0, s(h), if (weights != null) weights[i] else 1f).apply {
                    if (i > 0) leftMargin = s(5f)
                })
                vs.add(b)
                rs.add(run)
            }
            rowViews.add(vs)
            rowRuns.add(rs)
            kbHost.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, s(h)).apply { topMargin = s(top) })
        }

        fun typeChar(ch: Char) {
            act("鍵盤") {
                input.text.append(ch)
                input.setSelection(input.text.length)
            }
        }

        for (line in listOf("1234567890", "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")) {
            val items = ArrayList<Pair<String, () -> Unit>>()
            for (ch in line) items.add(ch.toString() to { typeChar(ch.lowercaseChar()) })
            addRow(items, null, 42f, 5f)
        }
        val spItems = ArrayList<Pair<String, () -> Unit>>()
        spItems.add("空白" to { typeChar(' ') })
        spItems.add("退格" to {
            act("鍵盤") {
                val t0 = input.text
                if (t0.isNotEmpty()) t0.delete(t0.length - 1, t0.length)
            }
        })
        spItems.add("清空" to { act("鍵盤") { input.setText("") } })
        addRow(spItems, floatArrayOf(2f, 1f, 1f), 42f, 5f)

        val okItems = ArrayList<Pair<String, () -> Unit>>()
        okItems.add("套用" to {
            act("搜尋") {
                query = input.text.toString().trim()
                dismissOverlayOnly()
                applyFilter()
                toast(if (query.isEmpty()) "已清除搜尋" else "篩選：$query")
            }
        })
        okItems.add("清除" to {
            act("清除搜尋") {
                query = ""
                input.setText("")
                result.text = "輸入期間即時篩選"
                applyFilter()
            }
        })
        okItems.add("取消" to { act("取消搜尋") { dismissOverlayOnly() } })
        addRow(okItems, null, 48f, 18f)
        card.addView(kbHost, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(10f) })

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                val kw = s?.toString()?.trim() ?: ""
                result.text = if (kw.isEmpty()) "輸入期間即時篩選" else "將篩選：$kw"
            }
            override fun afterTextChanged(s: Editable?) { }
        })

        searchRows = rowViews
        searchRuns = rowRuns
        searchRow = 0
        searchCol = 0
        showLayer(box, "search")
        searchPaint()
        box.post { if (overlay === box) searchPaint() }
    }
    /** v9.9.32：建立一格磁貼（左圖示、右名稱＋分類副標）。 */
    private fun makeTile(position: Int, e: AppEntry): View {
        val on = selected.contains(e.pkg)
        val tile = LinearLayout(this)
        // v9.9.25：改成「左圖示、右名稱＋分類」的橫卡，比舊版直排大頭卡疏朗，5 列剛好不逼
        tile.orientation = LinearLayout.HORIZONTAL
        tile.gravity = Gravity.CENTER_VERTICAL
        tile.setBackgroundDrawable(Shapes.cardState(this, t, selectMode && on))
        tile.setPadding(s(18f), s(10f), s(18f), s(10f))
        tile.isFocusable = true
        tile.tag = position
        tile.setOnFocusChangeListener { v, has ->
            // 聚焦即捲入可視範圍（ScrollView 自己會做，這裡再補一次保險）
            if (has) revealTile(v)
            if (prefBool("anim", true)) {
                v.animate().scaleX(if (has) 1.02f else 1f).scaleY(if (has) 1.02f else 1f)
                    .setDuration(100).start()
            }
        }
        tile.setOnClickListener {
            act("應用") { if (selectMode) toggleSelect(e) else showAppDetail(e) }
        }

        val iconView = ImageView(this)
        iconView.scaleType = ImageView.ScaleType.FIT_CENTER
        tile.addView(iconView, LinearLayout.LayoutParams(s(cardIcon()), s(cardIcon())))
        icons?.load(e.info, iconView)

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(s(16f), 0, s(8f), 0)
        val name = label(e.label, 18f,
            if (e.disabled) t.textDim else t.textPrimary, true)
        name.maxLines = 1
        name.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(name, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        texts.addView(vSpace(4f))
        val sub = label(if (e.system) "系統應用" else "第三方應用", 13f, t.textDim)
        sub.maxLines = 1
        texts.addView(sub)
        tile.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

        if (favs.contains(e.pkg)) {
            val star = icon(R.drawable.ic_star, 16f, t.accent)
            tile.addView(star, LinearLayout.LayoutParams(s(16f), s(16f))
                .apply { rightMargin = s(8f) })
        }

        if (selectMode) {
            // 勾選用畫出來的方塊，不依賴 ☑ 字型（個別 ROM 會變豆腐）
            val mark = View(this)
            mark.setBackgroundDrawable(
                if (on) Shapes.accentBlock(this, t, 6f)
                else Shapes.roundRect(this, 0x00000000, 6f, 0x5AFFFFFF, 1.5f)
            )
            tile.addView(mark, LinearLayout.LayoutParams(s(22f), s(22f)))
        }
        return tile
    }

    /**
     * v9.9.32：重建整張應用清單（每行 `gridCols()` 格）。
     *
     * 重建前記住原本聚焦的位置，重建後把焦點放回同一格；原本沒有焦點就不搶佔（交 ensureFocus 處理）。
     */
    private fun renderAppsGrid() {
        val box = appGridBox ?: return
        val keep = focusedTilePosition()
        box.removeAllViews()
        tileViews.clear()
        val cols = gridCols().coerceAtLeast(1)
        val gap = s(16f)
        val rowGap = s(14f)
        var row: LinearLayout? = null
        for ((i, e) in shownApps.withIndex()) {
            val col = i % cols
            val r: LinearLayout
            if (col == 0) {
                r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                box.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    if (i > 0) topMargin = rowGap
                })
                row = r
            } else {
                r = row!!
            }
            val tile = makeTile(i, e)
            val lp = LinearLayout.LayoutParams(0, s(cardH()), 1f)
            if (col > 0) lp.leftMargin = gap
            r.addView(tile, lp)
            tileViews.add(tile)
        }
        // 最後一行不足 cols 格：補透明佔位，令每格闊度同上面一致
        val lastCount = shownApps.size % cols
        if (shownApps.isNotEmpty() && lastCount != 0) {
            row?.let { r ->
                for (k in lastCount until cols) {
                    val lp = LinearLayout.LayoutParams(0, s(cardH()), 1f)
                    lp.leftMargin = gap
                    r.addView(View(this), lp)
                }
            }
        }
        if (shownApps.isEmpty()) {
            val empty = label(if (appsLoading) "讀取中…" else "沒有符合條件的應用", 20f, t.textDim)
            empty.gravity = Gravity.CENTER
            empty.setPadding(s(20f), s(40f), s(20f), s(40f))
            box.addView(empty, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        if (keep in tileViews.indices) tileViews[keep].requestFocus()
    }

    private fun loadApps() {
        appsLoading = true
        lastAppsLoad = System.currentTimeMillis()
        appsError = null
        applyFilter()
        Thread {
            var list: List<AppEntry> = ArrayList()
            var err: String? = null
            try {
                list = repo.loadAll()
            } catch (e: Throwable) {
                err = e.message ?: e.javaClass.simpleName
            }
            if (list.isEmpty()) {
                // 後備：直接問 PackageManager 邊些有入口，避免某些 ROM 限制 getInstalledPackages 就整個空白
                val fb = fallbackApps()
                if (fb.isNotEmpty()) list = fb
            }
            val snapshot = list
            val error = err
            runOnUiThread {
                apps = snapshot
                appsLoading = false
                appsError = if (snapshot.isEmpty()) (error ?: "系統不允許讀取應用清單") else null
                try { InstallLog.add(this, "apps", "讀到 ${snapshot.size} 個可開啟應用 · 錯誤=${error ?: "無"}") } catch (ignored: Throwable) { }
                try { icons?.prefetch(snapshot, 40) } catch (ignored: Throwable) { }
                loadFavs()
                recents = try { repo.recentList() } catch (e: Throwable) { ArrayList() }
                if (!startApplied) {
                    startApplied = true
                    filterMode = when (prefStr("start_cat", "全部")) {
                        "第三方" -> 1
                        "最近" -> 4
                        "收藏" -> 5
                        else -> 0
                    }
                }
                applyFilter()
                tvModel?.text = (android.os.Build.MODEL ?: "TV").uppercase(Locale.US)
                tvBrand?.text = android.os.Build.MANUFACTURER ?: "—"
                tvIp?.text = localIp() ?: "未連網"
                var homeName = "未設定"
                try {
                    val cur = LauncherHub.currentPkg(this)
                    for (h in LauncherHub.list(this)) if (h.pkg == cur) homeName = h.label
                } catch (ignored: Throwable) { }
                tvHome?.text = homeName
                refreshStats()
                refreshClean()
                paintQr()
            }
        }.start()
    }

    /** 後備清單：queryIntentActivities 抓有 LAUNCHER / LEANBACK 入口的包。 */
    private fun fallbackApps(): List<AppEntry> {
        val out = ArrayList<AppEntry>()
        val seen = HashSet<String>()
        try {
            val pm = packageManager
            val intents = listOf(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            )
            for (it0 in intents) {
                val ris = try { pm.queryIntentActivities(it0, 0) } catch (e: Throwable) { null } ?: continue
                for (ri in ris) {
                    val ai = ri.activityInfo?.applicationInfo ?: continue
                    if (ai.packageName == packageName) continue
                    if (!seen.add(ai.packageName)) continue
                    var size = 0L
                    try { size = File(ai.sourceDir).length() } catch (ignored: Throwable) { }
                    val label = try { pm.getApplicationLabel(ai).toString() } catch (ignored: Throwable) { ai.packageName }
                    out.add(AppEntry(ai, label, "", 0, !ai.enabled, 0L, size))
                }
            }
        } catch (ignored: Throwable) { }
        return out.sortedBy { it.label }
    }

    private fun reloadApps() {
        loadApps()
        views[2]?.let { focusFirstIn(it) }
    }

    // ------------------------------------------------------------------ 應用詳情

    private fun showAppDetail(e: AppEntry) {
        val box = FrameLayout(this)
        box.setBackgroundColor(tint(t.bgBottom, 0xF2))
        box.isClickable = true

        val card = panel()
        card.setPadding(s(28f), s(24f), s(28f), s(24f))
        box.addView(card, FrameLayout.LayoutParams(s(780f), WRAP_CONTENT).apply { gravity = Gravity.CENTER })

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val icon = ImageView(this)
        icon.scaleType = ImageView.ScaleType.FIT_CENTER
        head.addView(icon, LinearLayout.LayoutParams(s(58f), s(58f)))
        icons?.load(e.info, icon)
        val nameCol = LinearLayout(this)
        nameCol.orientation = LinearLayout.VERTICAL
        nameCol.setPadding(s(16f), 0, 0, 0)
        val nm = label(e.label, 25f, t.textPrimary, true)
        nm.maxLines = 1
        nm.ellipsize = android.text.TextUtils.TruncateAt.END
        nameCol.addView(nm)
        nameCol.addView(label(e.pkg, 14f, t.textDim))
        head.addView(nameCol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        card.addView(head)

        card.addView(vSpace(14f))
        card.addView(kvLine("版本", e.versionLabel()))
        card.addView(kvLine("大小", Ui.readableSize(e.size)))
        card.addView(kvLine("類型", if (e.system) "系統應用" else "第三方應用"))
        card.addView(kvLine("狀態", if (e.disabled) "已停用" else "正常"))
        card.addView(kvLine("安裝時間", Ui.date(e.installTime)))
        card.addView(vSpace(16f))

        val row1 = LinearLayout(this)
        row1.orientation = LinearLayout.HORIZONTAL
        val bOpen = button("打開", 20f, true)
        bOpen.setOnClickListener { act("打開") { openApp(e) } }
        val bInfo = button("應用資訊", 19f)
        bInfo.setOnClickListener { act("應用資訊") { openAppInfo(e.pkg) } }
        val bStop = button("強制停止", 19f)
        bStop.setOnClickListener {
            act("強制停止") {
                val ok = repo.killBackground(e.pkg)
                toast(if (ok) "已要求系統結束 ${e.label}" else "系統拒絕：${e.label}")
            }
        }
        row1.addView(bOpen, LinearLayout.LayoutParams(0, s(52f), 1f))
        row1.addView(bInfo, LinearLayout.LayoutParams(0, s(52f), 1f).apply { leftMargin = s(10f) })
        row1.addView(bStop, LinearLayout.LayoutParams(0, s(52f), 1f).apply { leftMargin = s(10f) })
        card.addView(row1, LinearLayout.LayoutParams(MATCH_PARENT, s(52f)))

        val row2 = LinearLayout(this)
        row2.orientation = LinearLayout.HORIZONTAL
        val bBackup = button("備份 APK", 19f)
        bBackup.setOnClickListener { act("備份 APK") { backupOne(e) } }
        val bPerm = button("權限清單", 19f)
        bPerm.setOnClickListener { act("權限") { showPermissions(e) } }
        val bUn = button("卸載", 19f)
        bUn.setOnClickListener { act("卸載") { uninstallPkg(e.pkg) } }
        row2.addView(bBackup, LinearLayout.LayoutParams(0, s(52f), 1f))
        row2.addView(bPerm, LinearLayout.LayoutParams(0, s(52f), 1f).apply { leftMargin = s(10f) })
        row2.addView(bUn, LinearLayout.LayoutParams(0, s(52f), 1f).apply { leftMargin = s(10f) })
        card.addView(row2, LinearLayout.LayoutParams(MATCH_PARENT, s(52f)).apply { topMargin = s(10f) })

        val rowAdv = LinearLayout(this)
        rowAdv.orientation = LinearLayout.HORIZONTAL
        val bAdv = button("進階資訊", 19f)
        bAdv.setOnClickListener { act("進階資訊") { showAdvancedInfo(e) } }
        val bSize = button("佔用明細", 19f)
        bSize.setOnClickListener {
            act("佔用明細") {
                val ai = e.info
                val dataSize = Cleaner.sizeOf(File(ai.dataDir))
                val ext = (ai.flags and android.content.pm.ApplicationInfo.FLAG_EXTERNAL_STORAGE) != 0
                showInfoPanel(e.label + " · 佔用",
                    "APK 本體：${Ui.readableSize(e.size)}\n" +
                        "資料目錄：${Ui.readableSize(dataSize)}\n" +
                        "安裝位置：${if (ext) "外部儲存" else "內部儲存"}")
            }
        }
        rowAdv.addView(bAdv, LinearLayout.LayoutParams(0, s(48f), 1f))
        rowAdv.addView(bSize, LinearLayout.LayoutParams(0, s(48f), 1f).apply { leftMargin = s(10f) })
        card.addView(rowAdv, LinearLayout.LayoutParams(MATCH_PARENT, s(48f)).apply { topMargin = s(10f) })

        val row3 = LinearLayout(this)
        row3.orientation = LinearLayout.HORIZONTAL
        val bFav = button(if (favs.contains(e.pkg)) "取消收藏" else "收藏", 18f)
        bFav.setOnClickListener {
            act("收藏") {
                val on = toggleFav(e)
                bFav.text = if (on) "取消收藏" else "收藏"
                toast(if (on) "已收藏 ${e.label}" else "已取消收藏 ${e.label}")
            }
        }
        val bMulti = button("加入多選", 18f)
        bMulti.setOnClickListener { act("多選") { dismissOverlayOnly(); enterSelect(e) } }
        val bClose = button("關閉", 18f)
        bClose.setOnClickListener { act("關閉") { dismissOverlayOnly(); views[tabIndex]?.let { focusFirstIn(it) } } }
        row3.addView(bFav, LinearLayout.LayoutParams(0, s(48f), 1f))
        row3.addView(bMulti, LinearLayout.LayoutParams(0, s(48f), 1f).apply { leftMargin = s(10f) })
        row3.addView(bClose, LinearLayout.LayoutParams(0, s(48f), 1f).apply { leftMargin = s(10f) })
        card.addView(row3, LinearLayout.LayoutParams(MATCH_PARENT, s(48f)).apply { topMargin = s(10f) })

        // v9.9.37：明確指定每個按鈕的上下左右鄰居（不依賴系統 FocusFinder 猜）。
        // 之前遙控一入詳情面板就「全部按鈕按不到」，其中一個成因是 FocusFinder 在這種
        // WRAP_CONTENT 高度面板度找不到目標；寫死 nextFocus* 之後方向鍵一定行得通。
        val grid = listOf(
            listOf(bOpen, bInfo, bStop),
            listOf(bBackup, bPerm, bUn),
            listOf(bAdv, bSize),
            listOf(bFav, bMulti, bClose)
        )
        for (row in grid) for (b in row) b.id = View.generateViewId()
        for (r in grid.indices) {
            val row = grid[r]
            for (c in row.indices) {
                val b = row[c]
                if (c > 0) b.nextFocusLeftId = row[c - 1].id
                if (c < row.size - 1) b.nextFocusRightId = row[c + 1].id
                val up = grid.getOrNull(r - 1)?.let { it.getOrNull(c) ?: it.last() }
                if (up != null) b.nextFocusUpId = up.id
                val dn = grid.getOrNull(r + 1)?.let { it.getOrNull(c) ?: it.last() }
                if (dn != null) b.nextFocusDownId = dn.id
            }
        }

        showLayer(box, "detail")
        bOpen.requestFocus()
        bOpen.post {
            if (overlay === box) {
                val f = currentFocus
                if (f == null || !isInside(f, box)) bOpen.requestFocus()
            }
        }
    }

    private fun kvLine(key: String, value: String): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(label(key, 16f, t.textDim))
        val v = label(value, 17f, t.textPrimary, true)
        v.maxLines = 1
        v.ellipsize = android.text.TextUtils.TruncateAt.END
        v.gravity = Gravity.END
        row.addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        return row.also { it.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, s(34f)) }
    }

    private fun showPermissions(e: AppEntry) {
        val lines = try { repo.permissionLines(e.pkg) } catch (ex: Throwable) { listOf("無法讀取：${ex.message}") }
        showInfoPanel("${e.label} · 權限", lines.joinToString("\n"))
    }

    /**
     * v9.9.12：詳情「進階資訊」——舊版 v8.0 的安裝來源、minSdk/targetSdk、首次安裝與最後更新、
     * 簽名指紋、UID、資料目錄、CPU 架構、旗標，全部由系統公開 API 讀，不需要額外權限。
     */
    private fun showAdvancedInfo(e: AppEntry) {
        val sb = StringBuilder()
        val pm = packageManager
        var pi: android.content.pm.PackageInfo? = null
        try { pi = pm.getPackageInfo(e.pkg, 0) } catch (ignored: Throwable) { }

        sb.append("版本：").append(e.versionLabel()).append('\n')
        sb.append("大小：").append(Ui.readableSize(e.size)).append('\n')
        sb.append("類型：").append(if (e.system) "系統應用" else "第三方應用")
        sb.append(if (e.disabled) " · 已停用\n" else "\n")

        // 簽名指紋（SHA-256 前 32 位）
        val sig = try { signingShaOf(e.pkg) } catch (ignored: Throwable) { null }
        sb.append("簽名：").append(sig ?: "無法讀取").append('\n')

        // 安裝來源
        val src = try {
            if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(e.pkg).installingPackageName
            else pm.getInstallerPackageName(e.pkg)
        } catch (ignored: Throwable) { null }
        sb.append("安裝來源：").append(src ?: if (e.system) "系統預裝" else "未知（側載／檔案管理器）").append('\n')

        if (pi != null) {
            sb.append("首次安裝：").append(Ui.date(pi.firstInstallTime)).append('\n')
            sb.append("最後更新：").append(Ui.date(pi.lastUpdateTime)).append('\n')
        }

        val ai = pi?.applicationInfo ?: e.info
        if (Build.VERSION.SDK_INT >= 24) {
            sb.append("minSdk / targetSdk：").append(ai.minSdkVersion).append(" / ").append(ai.targetSdkVersion).append('\n')
        }
        sb.append("UID：").append(ai.uid).append('\n')
        sb.append("資料目錄：").append(ai.dataDir ?: "—").append('\n')
        sb.append("CPU 架構：").append(Build.SUPPORTED_ABIS.firstOrNull() ?: "—").append('\n')

        val flags = ArrayList<String>()
        if (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0) flags.add("SYSTEM")
        if (ai.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0) flags.add("已更新系統應用")
        if (ai.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) flags.add("DEBUGGABLE")
        if (ai.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP != 0) flags.add("允許備份")
        if (ai.flags and android.content.pm.ApplicationInfo.FLAG_LARGE_HEAP != 0) flags.add("大堆")
        sb.append("旗標：").append(if (flags.isEmpty()) "—" else flags.joinToString(" · ")).append('\n')

        sb.append("APK 路徑：").append(e.apkPath).append('\n')
        sb.append("包名：").append(e.pkg)
        showInfoPanel("${e.label} · 進階資訊", sb.toString())
    }

    /** 取某個包的簽名 SHA-256（小寫十六進位）。 */
    private fun signingShaOf(pkg: String): String? {
        val pm = packageManager
        val pi = try {
            pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_SIGNATURES)
        } catch (e: Throwable) { return null }
        val arr = pi.signatures ?: return null
        val first = arr.firstOrNull() ?: return null
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val d = md.digest(first.toByteArray())
        val sb = StringBuilder()
        for (b in d) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    /** 應用大小排行：按 APK 實際佔用排前 15，長條越長代表越大（同一尺度換算）。 */
    private fun showRank() {
        val list = apps.sortedByDescending { it.size }.take(15)
        if (list.isEmpty()) { toast("應用清單未載入"); return }
        val max = Math.max(1L, list.first().size)
        val total = list.sumOf { it.size }

        val box = FrameLayout(this)
        box.setBackgroundColor(tint(t.bgBottom, 0xF2))
        box.isClickable = true
        val card = panel()
        card.setPadding(s(28f), s(22f), s(28f), s(22f))
        card.addView(label("應用大小排行", 24f, t.textPrimary, true))
        card.addView(vSpace(4f))
        val sizeHint = if (isEnglish()) "Sorted by real APK usage, top 15 · total ${Ui.readableSize(total)}" else "依 APK 實際佔用排序，前 15 名 · 合計 ${Ui.readableSize(total)}"
        card.addView(label(sizeHint, 15f, t.textDim))
        card.addView(vSpace(12f))

        val bars = LinearLayout(this)
        bars.orientation = LinearLayout.VERTICAL
        for ((i, e) in list.withIndex()) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val nm = label(e.label, 16f, t.textPrimary, true)
            nm.maxLines = 1
            nm.ellipsize = android.text.TextUtils.TruncateAt.END
            row.addView(nm, LinearLayout.LayoutParams(s(280f), WRAP_CONTENT))
            val track = LinearLayout(this)
            track.orientation = LinearLayout.HORIZONTAL
            val w = Math.max(0.02f, e.size.toFloat() / max)
            val fill = View(this)
            fill.setBackgroundDrawable(Shapes.accentBlock(this, t, 6f))
            track.addView(fill, LinearLayout.LayoutParams(0, MATCH_PARENT, w))
            track.addView(View(this), LinearLayout.LayoutParams(0, MATCH_PARENT, Math.max(0.001f, 1f - w)))
            row.addView(track, LinearLayout.LayoutParams(0, s(14f), 1f).apply { leftMargin = s(10f) })
            row.addView(label(Ui.readableSize(e.size), 15f, t.textSecondary, true),
                LinearLayout.LayoutParams(s(110f), WRAP_CONTENT).apply { leftMargin = s(10f) })
            bars.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(34f)).apply {
                if (i > 0) topMargin = s(4f)
            })
        }
        val sv = ScrollView(this)
        sv.addView(bars)
        card.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val close = button("關閉", 19f, true)
        close.setOnClickListener { act("關閉") { closeOverlay() } }
        card.addView(close, LinearLayout.LayoutParams(MATCH_PARENT, s(46f)).apply { topMargin = s(10f) })

        box.addView(card, FrameLayout.LayoutParams(s(880f), s(740f)).apply { gravity = Gravity.CENTER })
        showLayer(box, "rank")
        close.requestFocus()
    }

    // ------------------------------------------------------------------ 批量 / 備份 / 卸載

    private var uninstallQueue: List<String> = ArrayList()
    private var uninstallTotal = 0
    private var uninstallDone = 0

    private fun batchUninstall() {
        val list = selected.toList()
        if (list.isEmpty()) { toast("未選擇任何應用"); return }
        appDialog(
            "批量卸載 ${list.size} 個",
            "會逐個顯示系統確認對話框，全部確認後方完成。",
            listOf(
                "開始" to {
                    uninstallQueue = list
                    uninstallTotal = list.size
                    uninstallDone = 0
                    nextUninstall()
                },
                "取消" to { }
            )
        )
    }

    private fun nextUninstall() {
        val pkg = uninstallQueue.firstOrNull()
        if (pkg == null) {
            toast("批量卸載完成：$uninstallDone / $uninstallTotal")
            exitSelect()
            loadApps()
            return
        }
        uninstallQueue = uninstallQueue.drop(1)
        try {
            startActivityForResult(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")), REQ_UNINSTALL)
        } catch (e: Throwable) {
            toast("無法跳轉至卸載頁面：$pkg")
            nextUninstall()
        }
    }

    private fun backupSelected() {
        val list = apps.filter { selected.contains(it.pkg) }
        if (list.isEmpty()) { toast("未選擇任何應用"); return }
        backupMany(list)
    }

    private fun backupMany(list: List<AppEntry>) {
        if (list.isEmpty()) { toast("清單為空"); return }
        toast("開始備份 ${list.size} 個 APK…")
        Thread {
            var ok = 0
            var fail = 0
            var bytes = 0L
            for (e in list) {
                try {
                    val n = copyApkToBackup(e)
                    bytes += n
                    if (n > 0) ok++ else fail++
                } catch (ignored: Throwable) { fail++ }
            }
            val msg = if (isEnglish()) "Backup done: $ok ok · $fail failed · ${Ui.readableSize(bytes)}\nLocation: Downloads/AppManagerTV/backup"
            else "備份完成：成功 $ok · 失敗 $fail · ${Ui.readableSize(bytes)}\n位置：Downloads/AppManagerTV/backup"
            ui { toast(msg); InstallLog.add(this, "backup", msg.replace('\n', ' ')) }
        }.start()
    }

    private fun backupOne(e: AppEntry) {
        Thread {
            val n = try { copyApkToBackup(e) } catch (ex: Throwable) { 0L }
            ui {
                toast(if (n > 0) "已備份 ${e.label}（${Ui.readableSize(n)}）→ Downloads/AppManagerTV/backup"
                else "備份失敗：${e.label}")
            }
        }.start()
    }

    /** 把 APK（含 split）抄到 Downloads/AppManagerTV/backup，回傳總位元數。 */
    private fun copyApkToBackup(e: AppEntry): Long {
        val root = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AppManagerTV/backup")
        if (!root.exists()) root.mkdirs()
        var total = 0L
        val srcs = ArrayList<String>()
        srcs.add(e.apkPath)
        e.info.splitSourceDirs?.forEach { srcs.add(it) }
        for (p in srcs) {
            val src = File(p)
            if (!src.isFile) continue
            val name = if (srcs.size == 1) e.fileName() else src.name
            val dst = File(root, name)
            var fin: java.io.InputStream? = null
            var fout: FileOutputStream? = null
            try {
                fin = java.io.FileInputStream(src)
                fout = FileOutputStream(dst)
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val r = fin.read(buf)
                    if (r <= 0) break
                    fout.write(buf, 0, r)
                    total += r.toLong()
                }
            } finally {
                try { fout?.flush(); fout?.close() } catch (ignored: Throwable) { }
                try { fin?.close() } catch (ignored: Throwable) { }
            }
        }
        return total
    }

    private fun uninstallPkg(pkg: String) {
        try {
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
        } catch (t: Throwable) {
            toast("無法開啟卸載頁面")
        }
    }

    private fun openApp(e: AppEntry) {
        try {
            var i = packageManager.getLaunchIntentForPackage(e.pkg)
            if (i == null) {
                // 只有 LEANBACK 入口的電視 App，getLaunchIntentForPackage 會回 null，改用清單內的元件直接拉起
                for (cat in arrayOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)) {
                    val probe = Intent(Intent.ACTION_MAIN).addCategory(cat).setPackage(e.pkg)
                    val list = try { packageManager.queryIntentActivities(probe, 0) } catch (ex: Throwable) { null }
                    val act = list?.firstOrNull()?.activityInfo
                    if (act != null && act.name != null) {
                        i = Intent(Intent.ACTION_MAIN).addCategory(cat)
                            .setComponent(android.content.ComponentName(act.packageName, act.name))
                        break
                    }
                }
            }
            if (i == null) {
                toast("${e.label} 沒有可開啟的入口（多數為系統元件）")
                return
            }
            startActivity(i)
            try { repo.markRecent(e.pkg); recents = repo.recentList() } catch (ignored: Throwable) { }
        } catch (t: Throwable) {
            toast("無法開啟：${t.javaClass.simpleName}")
        }
    }

    private fun openAppInfo(pkg: String) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        } catch (t: Throwable) {
            toast("無法開啟系統應用資訊頁面")
        }
    }

    // ------------------------------------------------------------------ 安裝 APK

    private data class ApkFile(val f: File, val label: String, val pkg: String, val ver: String, val size: Long)

    private fun openInstall() {
        val ov = FrameLayout(this)
        // v9.9.63：APK 管理改為與主介面相同的全頁極光玻璃版面，不再使用舊版深色遮罩與置中面板。
        ov.setBackgroundDrawable(Shapes.screenBg(this, t))
        ov.isClickable = true

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(s(50f), s(26f), s(50f), s(22f))
        col.addView(
            brandTopBar(
                "APK 管理 · v${appVersionName()}",
                "APK 管理",
                "方向鍵選擇 · 確定鍵安裝或管理 · 返回鍵關閉",
                148f
            ),
            LinearLayout.LayoutParams(MATCH_PARENT, s(76f))
        )
        col.addView(vSpace(8f))
        col.addView(hLine())
        col.addView(vSpace(14f))

        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL

        // v9.9.67：左側摘要欄（掃描結果），令 APK 管理與主介面／設定頁同一欄寬比例與右欄起點。
        val sideCount = label("—", 17f, t.textSecondary, true)
        val sideSize = label("—", 17f, t.textSecondary, true)
        val sideState = label("等待掃描", 15f, t.textSecondary)
        sideState.maxLines = 2
        sideState.ellipsize = android.text.TextUtils.TruncateAt.END

        val eyebrowRow = LinearLayout(this)
        eyebrowRow.orientation = LinearLayout.HORIZONTAL
        eyebrowRow.gravity = Gravity.CENTER_VERTICAL
        val eyebrowBar = View(this)
        eyebrowBar.setBackgroundDrawable(Shapes.accentBlock(this, t, 2f))
        eyebrowRow.addView(eyebrowBar, LinearLayout.LayoutParams(s(18f), s(2.5f)).apply { rightMargin = s(8f) })
        val eyebrow = label("APP MANAGER TV", 13f, t.accent, true)
        try { eyebrow.letterSpacing = 0.16f } catch (ignored: Throwable) { }
        eyebrowRow.addView(eyebrow)
        body.addView(eyebrowRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        body.addView(heroLabel("APK 管理", 36f), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(5f) })
        body.addView(label("掃描裝置安裝包、與已安裝版本比較，並直接安裝或刪除。", 15f, t.textSecondary),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(5f) })
        body.addView(vSpace(12f))
        body.addView(hLine())
        body.addView(vSpace(14f))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        val bScan = button("掃描裝置 APK", 18f, true)
        val bPick = button("用檔案選擇", 18f)
        val bAll = button("全部檔案權限", 18f)
        val bClose = button("關閉", 18f)
        val status = label("等待掃描：按「掃描裝置 APK」開始", 15.5f, t.textSecondary, true)
        status.maxLines = 2
        bar.addView(bScan, LinearLayout.LayoutParams(0, s(48f), 1f))
        bar.addView(bPick, LinearLayout.LayoutParams(0, s(48f), 1f).apply { leftMargin = s(10f) })
        bar.addView(bAll, LinearLayout.LayoutParams(0, s(48f), 1f).apply { leftMargin = s(10f) })
        bar.addView(bClose, LinearLayout.LayoutParams(0, s(48f), 1f).apply { leftMargin = s(10f) })
        body.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, s(48f)))
        body.addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(12f) })

        val listHost = LinearLayout(this)
        listHost.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        // 與設定頁一致：不讓 ScrollView 本身搶走焦點，方向鍵直接走訪可聚焦列。
        sv.isFocusable = false
        sv.isFocusableInTouchMode = false
        sv.addView(listHost)
        body.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = s(12f) })

        fun showEmpty(msg: String) {
            listHost.removeAllViews()
            val holder = LinearLayout(this)
            holder.orientation = LinearLayout.VERTICAL
            holder.setBackgroundDrawable(Shapes.innerCard(this, t))
            holder.setPadding(s(22f), s(18f), s(22f), s(18f))
            val txt = label(msg, 15.5f, t.textSecondary)
            txt.gravity = Gravity.CENTER_HORIZONTAL
            holder.addView(txt, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            listHost.addView(holder, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        showEmpty("尚未掃描安裝包\n按下「掃描裝置 APK」開始，或使用「用檔案選擇」指定 APK。")

        bClose.setOnClickListener { act("關閉") { dismissOverlayOnly(); views[tabIndex]?.let { focusFirstIn(it) } } }
        bPick.setOnClickListener { act("選檔") { pickApkFile() } }
        bAll.setOnClickListener { act("權限") { gotoAllFilesSettings() } }
        bScan.setOnClickListener {
            act("掃描") {
                status.text = "掃描中…"
                sideState.text = "掃描中…"
                listHost.removeAllViews()
                Thread {
                    val found = scanApks()
                    var total = 0L
                    for (a in found) total += a.size
                    ui {
                        status.text = if (found.isEmpty()) "未找到 APK（可嘗試「所有檔案權限」或使用檔案選擇器）"
                        else "找到 ${found.size} 個 APK · 合計 ${Ui.readableSize(total)}（按 OK 選擇安裝或刪除）"
                        sideCount.text = found.size.toString() + " 個"
                        sideSize.text = Ui.readableSize(total)
                        sideState.text = if (found.isEmpty()) "未找到安裝包" else "掃描完成"
                        if (found.isEmpty()) showEmpty("未找到 APK\n可嘗試開啟「全部檔案權限」，或使用「用檔案選擇」指定 APK。")
                        else renderApkList(listHost, found)
                    }
                }.start()
            }
        }

        val sideCol = LinearLayout(this)
        sideCol.orientation = LinearLayout.VERTICAL
        val sidePanel = panel()
        val sideHead = LinearLayout(this)
        sideHead.orientation = LinearLayout.HORIZONTAL
        sideHead.gravity = Gravity.CENTER_VERTICAL
        val sideBox = FrameLayout(this)
        sideBox.setBackgroundDrawable(Shapes.logoChip(this, t))
        sideBox.addView(icon(R.drawable.ic_t_apps, 28f, t.accent),
            FrameLayout.LayoutParams(s(28f), s(28f), Gravity.CENTER))
        sideHead.addView(sideBox, LinearLayout.LayoutParams(s(54f), s(54f)))
        val sideTexts = LinearLayout(this)
        sideTexts.orientation = LinearLayout.VERTICAL
        sideTexts.setPadding(s(14f), 0, 0, 0)
        sideTexts.addView(label("本機安裝包", 23f, t.textPrimary, true))
        sideTexts.addView(label("掃描與管理 APK 檔案", 15f, t.textDim))
        sideHead.addView(sideTexts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        sidePanel.addView(sideHead)
        sidePanel.addView(vSpace(14f))
        sidePanel.addView(hLine())
        sidePanel.addView(vSpace(12f))
        fun sideKv(key: String, value: TextView, top: Int) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(label(key, 16f, t.textDim))
            value.gravity = Gravity.END
            row.addView(value, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            sidePanel.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(34f)).apply {
                topMargin = s(top.toFloat())
            })
        }
        sideKv("掃描結果", sideCount, 0)
        sideKv("合計大小", sideSize, 4)
        val stateRow = LinearLayout(this)
        stateRow.orientation = LinearLayout.VERTICAL
        stateRow.addView(label("狀態", 16f, t.textDim))
        stateRow.addView(sideState, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(4f) })
        sidePanel.addView(stateRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(10f) })
        sideCol.addView(sidePanel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        sideCol.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val sideFoot = LinearLayout(this)
        sideFoot.orientation = LinearLayout.VERTICAL
        sideFoot.setBackgroundDrawable(Shapes.innerCard(this, t))
        sideFoot.setPadding(s(16f), s(12f), s(16f), s(12f))
        sideFoot.addView(label("方向鍵瀏覽安裝包列表\n確定鍵開啟安裝或刪除選單", 13.5f, t.textSecondary))
        sideCol.addView(sideFoot, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val contentRow = LinearLayout(this)
        contentRow.orientation = LinearLayout.HORIZONTAL
        contentRow.addView(sideCol, LinearLayout.LayoutParams(0, MATCH_PARENT, 25f))
        contentRow.addView(body, LinearLayout.LayoutParams(0, MATCH_PARENT, 75f).apply { leftMargin = s(18f) })
        col.addView(contentRow, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        ov.addView(col, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // 觸控操作（或個別電視的觸控式遙控）會令視窗留在 touch mode；主要按鈕需可在 touch mode 取得焦點，
        // 否則方向鍵會落在被圖層蓋住的首頁，出現「按鍵失靈」。
        bScan.isFocusableInTouchMode = true
        showLayer(ov, "install", bScan)
        bScan.requestFocus()
        ov.post {
            if (overlay !== ov) return@post
            val cur = currentFocus
            if (cur == null || !isInside(cur, ov)) bScan.requestFocus()
        }
    }

    /** APK 與電視已安裝版本的比較說明（未安裝／可升級／同版本／降級／無效）。 */
    private fun apkCompareText(a: ApkFile): String {
        if (a.pkg.isEmpty()) return "此檔案不是有效的 APK（無法讀取包名）"
        var instCode = -1
        var instVer = ""
        try {
            val pi = packageManager.getPackageInfo(a.pkg, 0)
            instCode = pi.versionCode
            instVer = pi.versionName ?: ""
        } catch (ignored: Throwable) { }
        val newCode = try { packageManager.getPackageArchiveInfo(a.f.absolutePath, 0)?.versionCode ?: 0 } catch (e: Throwable) { 0 }
        val inst = if (instVer.isEmpty()) instCode.toString() else instVer
        return when {
            instCode < 0 -> "新安裝（電視未裝）"
            newCode > instCode -> "由 $inst 升至 ${a.ver}"
            newCode == instCode -> "已安裝同版本 $inst（重新安裝）"
            else -> "降級：已安裝 $inst，此檔 ${a.ver}"
        }
    }

    /** 列表每行的短狀態標籤。 */
    private fun apkBadge(a: ApkFile): String {
        if (a.pkg.isEmpty()) return "無效安裝包"
        var instCode = -1
        var instVer = ""
        try {
            val pi = packageManager.getPackageInfo(a.pkg, 0)
            instCode = pi.versionCode
            instVer = pi.versionName ?: ""
        } catch (ignored: Throwable) { }
        if (instCode < 0) return "新安裝"
        val newCode = try { packageManager.getPackageArchiveInfo(a.f.absolutePath, 0)?.versionCode ?: 0 } catch (e: Throwable) { 0 }
        val inst = if (instVer.isEmpty()) instCode.toString() else instVer
        return when {
            newCode > instCode -> "可升級 · 已安裝 $inst"
            newCode == instCode -> "同版本 · 已安裝 $inst"
            else -> "舊版本 · 已安裝 $inst"
        }
    }

    private fun renderApkList(host: LinearLayout, list: List<ApkFile>) {
        host.removeAllViews()
        for ((i, a) in list.withIndex()) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setBackgroundDrawable(Shapes.cardSelector4(this, t))
            row.setPadding(s(22f), s(12f), s(20f), s(12f))

            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            val nm = label(a.label, 20f, t.textPrimary, true)
            nm.maxLines = 1
            nm.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            col.addView(nm)
            val sub = label("${a.pkg.ifEmpty { "未知包名" }} · v${a.ver.ifEmpty { "?" }} · ${apkBadge(a)}" +
                (if (a.pkg == packageName) " · 本應用" else ""), 14f, t.textDim)
            sub.maxLines = 1
            sub.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            col.addView(sub, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(2f) })
            row.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            val sizeLb = label(Ui.readableSize(a.size), 18f, t.textSecondary, true)
            row.addView(sizeLb,
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = s(14f) })
            val chev = icon(R.drawable.ic_chevron, 20f, tint(t.accent, 0xCC))
            chev.visibility = View.INVISIBLE
            row.addView(chev, LinearLayout.LayoutParams(s(20f), s(20f)).apply { leftMargin = s(10f) })
            focusFocus(row, 1.012f, false)
            row.setOnFocusChangeListener { view, has ->
                view.animate().scaleX(if (has) 1.02f else 1f).scaleY(if (has) 1.02f else 1f)
                    .setDuration(110).start()
                view.elevation = 0f
                sizeLb.setTextColor(if (has) t.accent else t.textSecondary)
                chev.visibility = if (has) View.VISIBLE else View.INVISIBLE
            }
            row.setOnClickListener { act("安裝包") { showApkActions(a, row) } }
            host.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(82f)).apply {
                if (i > 0) topMargin = s(10f)
            })
        }
    }

    /** 按一下安裝包：安裝／刪除檔案／取消。 */
    private fun showApkActions(a: ApkFile, row: View) {
        appDialog(
            a.label,
            "${a.pkg.ifEmpty { "未知包名" }} · v${a.ver.ifEmpty { "?" }}\n${Ui.readableSize(a.size)}\n\n${apkCompareText(a)}\n\n${a.f.absolutePath}",
            listOf(
                "安裝" to { if (a.pkg.isEmpty()) toast("無效的安裝包，無法安裝") else installApkFile(a.f) },
                "刪除檔案" to { confirmDeleteApk(a, row) },
                "取消" to { }
            )
        )
    }

    private fun confirmDeleteApk(a: ApkFile, row: View) {
        appDialog(
            "刪除安裝包",
            "會永久刪除這個檔案，刪除後無法復原。\n\n${a.f.absolutePath}\n${Ui.readableSize(a.size)}",
            listOf(
                "刪除" to {
                    val ok = try { a.f.delete() } catch (e: Throwable) { false }
                    if (ok) {
                        toast("已刪除：${a.f.name}")
                        try { InstallLog.add(this, "apk", "刪除安裝包 ${a.f.absolutePath}") } catch (ignored: Throwable) { }
                        (row.parent as? ViewGroup)?.removeView(row)
                        overlay?.let { focusFirstIn(it) }
                    } else {
                        toast("刪除失敗，可能沒有權限（請開啟「所有檔案存取」）")
                    }
                },
                "取消" to { }
            )
        )
    }

    /** 掃描常見目錄找 APK；無法讀取目錄就當找不到，不會拋錯。 */
    private fun scanApks(): List<ApkFile> {
        val out = ArrayList<ApkFile>()
        val seen = HashSet<String>()
        val roots = ArrayList<File>()
        try { roots.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)) } catch (ignored: Throwable) { }
        try { getExternalFilesDir(null)?.let { roots.add(it) } } catch (ignored: Throwable) { }
        roots.add(cacheDir)
        roots.add(File("/storage/emulated/0"))
        // USB 隨身碟／其他儲存卷（部分盒子掛在 /storage/XXXX-XXXX 或 /mnt/usb）
        try {
            val st = File("/storage")
            val subs = st.listFiles()
            if (subs != null) for (f in subs) if (f.isDirectory && f.name != "emulated" && f.name != "self") roots.add(f)
        } catch (ignored: Throwable) { }
        try {
            val m = File("/mnt")
            val subs = m.listFiles()
            if (subs != null) for (f in subs) {
                val n = f.name.lowercase(Locale.ROOT)
                if (f.isDirectory && (n.contains("usb") || n.contains("media_rw") || n.contains("udisk"))) roots.add(f)
            }
        } catch (ignored: Throwable) { }
        for (r in roots) walkApk(r, 0, out, seen)
        return out.sortedByDescending { it.f.lastModified() }.take(80)
    }

    private fun walkApk(dir: File?, depth: Int, out: ArrayList<ApkFile>, seen: HashSet<String>) {
        if (dir == null || depth > 3 || out.size > 120) return
        val files = try { dir.listFiles() } catch (e: Throwable) { null } ?: return
        for (f in files) {
            if (f.isDirectory) {
                val n = f.name
                if (n.startsWith(".") || n == "Android" || n == "DCIM" || n == "Movies" || n == "Music"
                    || n == "Pictures" || n == "Download") {
                    if (n != "Download") continue
                }
                walkApk(f, depth + 1, out, seen)
            } else if (f.name.lowercase(Locale.ROOT).endsWith(".apk")) {
                val p = try { f.absolutePath } catch (ignored: Throwable) { "" }
                if (p.isEmpty() || !seen.add(p)) continue
                var label = f.name
                var pkg = ""
                var ver = ""
                try {
                    val pi = packageManager.getPackageArchiveInfo(p, 0)
                    if (pi != null) {
                        pkg = pi.packageName ?: ""
                        ver = pi.versionName ?: pi.versionCode.toString()
                        val ai = pi.applicationInfo
                        if (ai != null) {
                            ai.sourceDir = p
                            ai.publicSourceDir = p
                            label = try { packageManager.getApplicationLabel(ai).toString() } catch (ignored: Throwable) { f.name }
                        }
                    }
                } catch (ignored: Throwable) { }
                val size = try { f.length() } catch (ignored: Throwable) { 0L }
                out.add(ApkFile(f, label, pkg, ver, size))
            }
        }
    }

    private var pendingInstall: File? = null

    private fun canInstallApk(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 26) return true
        return try { packageManager.canRequestPackageInstalls() } catch (ignored: Throwable) { true }
    }

    private fun gotoToggleUnknownSource() {
        if (android.os.Build.VERSION.SDK_INT < 26) return
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (ignored: Throwable) { }
    }

    private fun gotoAllFilesSettings() {
        if (Build.VERSION.SDK_INT < 30) {
            try { requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), REQ_READ_STORAGE) }
            catch (e: Throwable) { toast("本裝置不支援讀取檔案授權") }
            return
        }
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: Throwable) {
            try { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            catch (e2: Throwable) { toast("本裝置沒有提供所有檔案權限頁面") }
        }
    }

    private fun pickApkFile() {
        try {
            val i = Intent(Intent.ACTION_GET_CONTENT)
            i.type = "application/vnd.android.package-archive"
            i.addCategory(Intent.CATEGORY_OPENABLE)
            startActivityForResult(Intent.createChooser(i, "選擇 APK"), REQ_PICK_APK)
        } catch (e: Throwable) {
            toast("本裝置沒有檔案選擇器")
        }
    }

    private fun installApkFile(f: File) {
        if (!f.isFile) { toast("檔案不存在"); return }
        if (!canInstallApk()) {
            pendingInstall = f
            toast("請先允許「安裝未知應用」，授權後返回會自動續裝")
            gotoToggleUnknownSource()
            return
        }
        // v9.9.12：安全更新（預設開）——交安裝器前逐項核對結構、解析、包名、版本、簽名
        if (prefBool("safe_update", true)) {
            val r = try { SafeInstall.inspectAny(this, f) } catch (e: Throwable) { null }
            if (r == null) { toast("安全校驗失敗：無法讀取檔案，已停止安裝"); return }
            if (r.code != SafeInstall.OK) {
                toast("安全校驗未通過，已停止：${r.detail}")
                try { InstallLog.add(this, "install", "拒絕 ${f.name}：${r.detail}") } catch (ignored: Throwable) { }
                return
            }
            try { InstallLog.add(this, "install", "校驗通過 ${r.pkgName} ${r.versionName}") } catch (ignored: Throwable) { }
        }
        // v9.9.14：不再抄去公共 Downloads（Android 10+ 拿到 MediaStore 連結，系統安裝器
        // 無法讀取 → 「無法剖析套件／發生錯誤」）。改走 session，失敗即刻轉系統安裝器，
        // 兩條通道都用自家 ApkProvider，檔案本身不搬移。
        val src = f
        val act0 = this
        Thread({
            val why = Installer.viaSession(act0, src)
            if (why != null) {
                act0.runOnUiThread { toast(if (isEnglish()) "Switching to the system installer (session: $why)" else "改用系統安裝器（session：$why）") }
                val ok = Installer.viaIntent(act0, src)
                if (!ok) act0.runOnUiThread { toast("無法開啟系統安裝器，可能被機型封鎖") }
            }
        }, "install").start()
    }

    // ------------------------------------------------------------------ 清理頁

    private fun buildClean(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(label("掃描結果", 20f, t.textPrimary, true))
        head.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        cleanSummary = label("掃描中…", 16f, t.textSecondary)
        head.addView(cleanSummary)
        wrap.addView(head, LinearLayout.LayoutParams(MATCH_PARENT, s(32f)))
        wrap.addView(vSpace(10f))

        cleanListHost = LinearLayout(this)
        cleanListHost!!.orientation = LinearLayout.VERTICAL

        // 無法掃描「下載」資料夾時的提示與授權入口（Android 11 起要「所有檔案存取」）
        val permBar = LinearLayout(this)
        permBar.orientation = LinearLayout.HORIZONTAL
        permBar.gravity = Gravity.CENTER_VERTICAL
        permBar.setBackgroundDrawable(Shapes.roundRect(this, tint(t.accent, 0x1A), 14f, tint(t.accent, 0x66), 1f))
        permBar.setPadding(s(16f), s(6f), s(16f), s(6f))
        permBar.addView(label("未開啟「所有檔案存取」，無法掃描安裝包與卸載殘留", 15f, t.textPrimary))
        permBar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val bPerm = button("開啟權限", 15f)
        bPerm.setOnClickListener { act("權限") { gotoAllFilesSettings() } }
        permBar.addView(bPerm, LinearLayout.LayoutParams(s(112f), s(34f)))
        permBar.visibility = if (needsAllFiles()) View.VISIBLE else View.GONE
        cleanPermBar = permBar
        // v9.9.54：高度改 WRAP_CONTENT，固定 42f 會裁切文字同「開啟權限」按鈕
        wrap.addView(permBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = s(10f) })

        val scroller = ScrollView(this)
        scroller.isFocusable = false
        scroller.isFocusableInTouchMode = false
        scroller.isVerticalScrollBarEnabled = false
        scroller.addView(cleanListHost, ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        wrap.addView(scroller, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        // v9.9.19：按用家要求，第一顆還原為「一鍵加速」（上一版改成的全選／全不選已撤回）。
        val bBoost = button("一鍵加速", 19f)
        bBoost.setOnClickListener { act("一鍵加速") { accelerate() } }
        bar.addView(bBoost, LinearLayout.LayoutParams(0, s(52f), 1f))
        val bRescan = button("重新掃描", 19f)
        bRescan.setOnClickListener { act("重新掃描") { refreshClean(announce = true) } }
        bar.addView(bRescan, LinearLayout.LayoutParams(0, s(52f), 1f).apply { leftMargin = s(12f) })
        val bGo = button("清理所選（—）", 19f, true)
        btnClean = bGo
        bGo.setOnClickListener { act("清理") { cleanSelected() } }
        bar.addView(bGo, LinearLayout.LayoutParams(0, s(52f), 1f).apply { leftMargin = s(12f) })
        wrap.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, s(52f)).apply { topMargin = s(14f) })
        refreshClean()
        return wrap
    }

    /** 掃描序號：防止先開後到的舊結果蓋掉新結果（例如載入時同「重新掃描」同時跑）。 */
    private var cleanScanSeq = 0

    private fun refreshClean(announce: Boolean = false) {
        val seq = ++cleanScanSeq
        Thread {
            var snapshot: List<Cleaner.Item> = ArrayList()
            var err: String? = null
            try { snapshot = scanClean() } catch (e: Throwable) {
                err = (e.message ?: e.javaClass.simpleName)
            }
            val snap = snapshot
            val e2 = err
            runOnUiThread {
                if (seq != cleanScanSeq) return@runOnUiThread
                // v9.9.26：重新掃描保留已勾選的類別，不會一掃就全部取消勾
                val prev = cleanItems
                for (it in snap) {
                    val p = prev.firstOrNull { o -> o.kind == it.kind }
                    // v9.9.35：已經清到 0 的類別一律取消勾，不要把上次的勾選帶入空分類
                    if (p != null) it.checked = p.checked && it.size > 0
                }
                renderClean(snap)
                cleanPermBar?.visibility = if (needsAllFiles()) View.VISIBLE else View.GONE
                if (e2 != null) {
                    toast("掃描出錯：$e2")
                    try { InstallLog.add(this, "clean", "掃描失敗：$e2") } catch (ignored: Throwable) { }
                } else if (announce) {
                    toast("已重新掃描：${snap.count { it.size > 0 }} 類有可清理項目")
                }
            }
        }.start()
    }

    /**
     * v9.9.23：五類掃描改成自己用 Kotlin 計，不再經 Cleaner.scan 轉手。
     *
     * 上一版把 Cleaner 的六個 kind 合併成五桶，但只要任何一步出錯（ROM 限制、權限、
     * 目錄列舉失敗），五桶就會靜靜變全部 0 B，看來似乎「五個功能全部失效」。
     * 現在每類獨立 try／catch，一類失敗不會拖累其他；無法掃描的原因會寫入「安裝記錄」，
     * 不會再無聲無息。
     */
    private fun scanClean(): List<Cleaner.Item> {
        val used = HashSet<String>()
        val cache = Cleaner.Item().apply { kind = K_CLEAN_CACHE; label = "本應用快取" }
        val push = Cleaner.Item().apply { kind = K_CLEAN_PUSH; label = "上傳殘留" }
        val thumb = Cleaner.Item().apply { kind = K_CLEAN_THUMB; label = "縮圖快取" }
        val apk = Cleaner.Item().apply { kind = K_CLEAN_APK; label = "安裝包" }
        val orphan = Cleaner.Item().apply { kind = K_CLEAN_ORPHAN; label = "卸載殘留" }

        fun note(tag: String, e: Throwable) {
            try {
                InstallLog.add(this, "clean",
                    "$tag 掃描出錯：${e.javaClass.simpleName}: ${e.message}")
            } catch (ignored: Throwable) { }
        }

        // 1) 本應用快取：快取目錄（除 push）＋ files 內的更新暫存 ＋ 外部暫存
        val parts = ArrayList<String>()
        try {
            val cacheKids = try { cacheDir?.listFiles() } catch (e: Throwable) { null }
            if (cacheKids != null) {
                for (k in cacheKids) {
                    if (k.name == "push") continue
                    addCleanTarget(cache, k, used)
                }
            }
            if (cache.size > 0) parts.add("快取")
        } catch (e: Throwable) { note("快取", e) }
        try {
            val fs = try { filesDir?.listFiles() } catch (e: Throwable) { null }
            if (fs != null) {
                var before = cache.size
                for (f in fs) {
                    val n = f.name
                    if (n.startsWith("update.apk") || n.endsWith(".part")) addCleanTarget(cache, f, used)
                }
                if (cache.size > before) parts.add("更新暫存")
            }
        } catch (e: Throwable) { note("更新暫存", e) }
        try {
            val ext = try { getExternalFilesDir(null) } catch (e: Throwable) { null }
            val ek = try { ext?.listFiles() } catch (e: Throwable) { null }
            if (ek != null) {
                val before = cache.size
                // apk 目錄是手機上傳的落腳點，歸「上傳殘留」，不要重複算入快取
                // v9.9.35：crash_log.txt／install_log.txt 是「問題回報」要讀的診斷日誌，不是快取，不要清除
                for (k in ek) {
                    if (k.name == "apk" || k.name == "crash_log.txt" || k.name == "install_log.txt") continue
                    addCleanTarget(cache, k, used)
                }
                if (cache.size > before) parts.add("外部暫存")
            }
        } catch (e: Throwable) { note("外部暫存", e) }
        cache.detail = if (cache.targets.isEmpty()) "暫無可清理項目"
        else (if (parts.isEmpty()) "快取" else parts.joinToString(" · ")) + " · ${cache.targets.size} 項"

        // 2) 上傳殘留：手機上傳後未安裝的殘留檔案（externalFilesDir/apk）＋ 舊版 cache/push
        try {
            val ext = try { getExternalFilesDir(null) } catch (e: Throwable) { null }
            val stage = if (ext != null) File(ext, "apk") else null
            val kids = try { stage?.listFiles() } catch (e: Throwable) { null }
            if (kids != null) {
                val now = System.currentTimeMillis()
                for (k in kids) {
                    if (!k.isFile) continue
                    // 10 分鐘內改動過的可能是正在上傳／安裝，不要改動
                    if (now - k.lastModified() < 10L * 60L * 1000L) continue
                    addCleanTarget(push, k, used)
                }
            }
            val legacy = File(cacheDir, "push")
            val lk = try { legacy.listFiles() } catch (e: Throwable) { null }
            if (lk != null) for (k in lk) addCleanTarget(push, k, used)
        } catch (e: Throwable) { note("上傳殘留", e) }
        push.detail = if (push.targets.isEmpty()) "暫無可清理項目"
        else "上傳後未安裝的殘留檔案 · ${push.targets.size} 個"

        // 3) 縮圖快取：三個相簿常見的 .thumbnails
        try {
            val sd = try { Environment.getExternalStorageDirectory() } catch (e: Throwable) { null }
            if (sd != null) {
                for (sub in arrayOf("DCIM/.thumbnails", "Pictures/.thumbnails", "Movies/.thumbnails")) {
                    addCleanTarget(thumb, File(sd, sub), used)
                }
            }
        } catch (e: Throwable) { note("縮圖快取", e) }
        thumb.detail = if (thumb.targets.isEmpty()) "暫無可清理項目"
        else "DCIM／Pictures／Movies 的縮圖 · 相簿會自動重建"
        if (thumb.targets.isEmpty() && needsAllFiles()) thumb.detail = "需開啟「所有檔案存取」權限方可掃描"

        // 4) 安裝包：本應用匯出的副本（不限日期）＋ 下載資料夾內「機上已安裝且版本不舊過 APK」的重複安裝包
        // v9.9.54：不再盲目刪「下載資料夾放超過 1 日」的 APK —— 用家可能專登下載定想裝；
        // 只清真正多餘的重複包（同包名已安裝、機上 versionCode >= APK 版本）。未安裝或較新的一律保留。
        var ownCount = 0
        var dlCount = 0
        try {
            val pub = try {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            } catch (e: Throwable) { null }
            val ownDir = if (pub != null) File(pub, "AppManagerTV") else null
            val ownFiles = ArrayList<File>()
            // v9.9.26：跳過 backup 子目錄 —— 那是應用頁「備份」留下的正本，不應該被當垃圾一鍵清除
            if (ownDir != null) collectApkFiles(ownDir, 0, Long.MAX_VALUE, used, ownFiles)
            val dlFiles = ArrayList<File>()
            val dirs = ArrayList<File>()
            if (pub != null) dirs.add(pub)
            val sd = try { Environment.getExternalStorageDirectory() } catch (e: Throwable) { null }
            if (sd != null) {
                val cap = File(sd, "Download")
                if (pub == null || cap.absolutePath != pub.absolutePath) dirs.add(cap)
            }
            for (d in dirs) collectApkFiles(d, 0, Long.MAX_VALUE, used, dlFiles)
            val dupFiles = ArrayList<File>()
            val instCache = HashMap<String, Long>()
            for (f in dlFiles) {
                val info = try { packageManager.getPackageArchiveInfo(f.absolutePath, 0) } catch (e: Throwable) { null }
                if (info == null || info.packageName == null) continue
                val apkVer = try {
                    if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                } catch (e: Throwable) { continue }
                val instVer = instCache.getOrPut(info.packageName) {
                    try {
                        val pi = packageManager.getPackageInfo(info.packageName, 0)
                        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
                    } catch (e: Throwable) { -1L }
                }
                if (instVer >= 0 && instVer >= apkVer) dupFiles.add(f)
            }
            // v9.9.35：計數改用「實際入桶」的數量（解壓重複檔不會再被重複計）
            val beforeOwn = apk.targets.size
            for (f in ownFiles) addCleanTarget(apk, f, used)
            ownCount = apk.targets.size - beforeOwn
            val beforeDl = apk.targets.size
            for (f in dupFiles) addCleanTarget(apk, f, used)
            dlCount = apk.targets.size - beforeDl
        } catch (e: Throwable) { note("安裝包", e) }
        apk.detail = when {
            apk.targets.isEmpty() && needsAllFiles() -> "需開啟「所有檔案存取」權限方可掃描"
            apk.targets.isEmpty() -> "暫無可清理項目（未安裝的 APK 會保留）"
            ownCount > 0 && dlCount > 0 -> "本應用匯出 $ownCount 個 · 已安裝重複包 $dlCount 個"
            ownCount > 0 -> "本應用匯出 $ownCount 個"
            else -> "已安裝應用的重複安裝包 · $dlCount 個"
        }

        // 5) 卸載殘留：Android/data 與 Android/obb 內「套件已經不在機」的資料夾
        var readable = false
        try {
            val orphanFiles = ArrayList<File>()
            readable = scanOrphanDirs(used, orphanFiles)
            for (f in orphanFiles) addCleanTarget(orphan, f, used)
        } catch (e: Throwable) { note("卸載殘留", e) }
        orphan.detail = when {
            orphan.targets.isNotEmpty() -> "已卸載應用的資料夾 · ${orphan.targets.size} 個"
            !readable && needsAllFiles() -> "需開啟「所有檔案存取」權限方可掃描"
            !readable -> "系統限制，無法讀取 Android/data"
            else -> "暫無可清理項目"
        }

        try {
            InstallLog.add(this, "clean",
                "五類掃描：快取 ${Ui.readableSize(cache.size)}｜上傳 ${Ui.readableSize(push.size)}" +
                "｜縮圖 ${Ui.readableSize(thumb.size)}｜安裝包 ${Ui.readableSize(apk.size)}" +
                "｜卸載 ${Ui.readableSize(orphan.size)}｜所有檔案存取＝${if (needsAllFiles()) "未開" else "已開"}")
        } catch (ignored: Throwable) { }

        // v9.9.35：沒有項目好清的類別不再預設打勾（Cleaner.Item 預設 checked=true，
        // 之前空桶都顯示實心勾，看來似「選擇了但清不到」，亦令「已選」數字同實際可清項目對不上）
        val all = arrayListOf(cache, push, thumb, apk, orphan)
        for (it in all) if (it.size <= 0L || it.targets.isEmpty()) it.checked = false
        return all
    }

    /** 把 f 加入桶；回傳本次加到的位元組（0 = 沒有加到）。 */
    private fun addCleanTarget(dst: Cleaner.Item, f: File?, used: MutableSet<String>): Long {
        if (f == null) return 0L
        if (!used.add(f.absolutePath)) return 0L
        val sz = try { treeSize(f) } catch (e: Throwable) { 0L }
        if (sz <= 0L) return 0L
        dst.targets.add(f)
        dst.size += sz
        return sz
    }

    /** 遞迴算大小（自成一體，不依賴 Cleaner）。 */
    private fun treeSize(f: File?, depth: Int = 0): Long {
        if (f == null || depth > 16) return 0L
        if (!f.exists()) return 0L
        if (f.isFile) return try { f.length() } catch (e: Throwable) { 0L }
        val kids = try { f.listFiles() } catch (e: Throwable) { null } ?: return 0L
        var total = 0L
        for (k in kids) total += treeSize(k, depth + 1)
        return total
    }

    /** 遞迴刪除；目錄內有檔案無法刪除時，目錄本身留低都當失敗（回傳 false）。 */
    private fun deleteTree(f: File?, depth: Int = 0): Boolean {
        if (f == null) return false
        if (!f.exists()) return true
        if (depth > 16) return false
        if (f.isDirectory) {
            val kids = try { f.listFiles() } catch (e: Throwable) { null }
            if (kids != null) for (k in kids) deleteTree(k, depth + 1)
        }
        return try { f.delete() || !f.exists() } catch (e: Throwable) { !f.exists() }
    }

    /**
     * v9.9.54：逐個檔案刪並核實，回傳 [實際釋放位元組, 無法刪除的檔案數]。
     * 不再用「刪之前的目錄大小」當釋放量（部分刪除會計多），亦不再把 0 B 失敗當成功。
     */
    private fun deleteTreeStat(f: File?): LongArray {
        val res = longArrayOf(0L, 0L)
        if (f != null && f.exists()) deleteInto(f, 0, res)
        return res
    }

    private fun deleteInto(f: File, depth: Int, res: LongArray) {
        if (depth > 24) { res[1] += 1; return }
        if (f.isDirectory) {
            val kids = try { f.listFiles() } catch (e: Throwable) { null }
            if (kids != null) for (k in kids) deleteInto(k, depth + 1, res)
            try { f.delete() } catch (ignored: Throwable) { }
            return
        }
        val len = try { f.length() } catch (e: Throwable) { 0L }
        val ok = try { f.delete() } catch (e: Throwable) { false }
        if (ok || !f.exists()) res[0] += len else res[1] += 1
    }

    /**
     * 掃 Android/data 與 Android/obb 內「套件已不存在」的資料夾；回傳是不是讀得到（Android 11+ 要所有檔案存取）。
     *
     * v9.9.26 安全修正：不再單靠 getInstalledPackages 的清單判斷「已卸載」——
     * 部分 ROM 只會回可見包，誤判就會把仍在用的 App 資料夾當垃圾清除。
     * 現在逐個目錄再問 PackageManager.getPackageInfo：只有明確 NameNotFoundException 才算已卸載，
     * 其他例外一律當「仍在使用」跳過；順手只認含「.」的包名，不會動到 media／隨機目錄。
     */
    private fun scanOrphanDirs(used: MutableSet<String>, out: ArrayList<File>): Boolean {
        val installed = HashSet<String>()
        try {
            for (pi in packageManager.getInstalledPackages(0)) installed.add(pi.packageName)
        } catch (ignored: Throwable) { }
        val sd = try { Environment.getExternalStorageDirectory() } catch (e: Throwable) { null } ?: return false
        var readable = false
        // v9.9.54：一併掃 Android/media（部分 App 把外部資料放此處）
        for (sub in arrayOf("Android/data", "Android/obb", "Android/media")) {
            val root = File(sd, sub)
            val kids = try { root.listFiles() } catch (e: Throwable) { null }
            if (kids == null) continue
            readable = true
            for (f in kids) {
                if (!f.isDirectory) continue
                val pkg = f.name
                if (pkg.isEmpty() || pkg == packageName) continue
                if (pkg == "media" || pkg == "0" || pkg.startsWith(".")) continue
                if (!pkg.contains(".")) continue
                if (installed.contains(pkg)) continue
                val gone = try {
                    packageManager.getPackageInfo(pkg, 0)
                    false
                } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                    true
                } catch (e: Throwable) {
                    false   // 問不到就當仍在使用，寧可漏清都不誤刪
                }
                if (!gone) continue
                // v9.9.35 修正（關鍵 bug）：以前此處自己 used.add 了，之後 addCleanTarget 見到「已存在」
                // 就全部跳過，「卸載殘留」一類因而永遠是 0 B。現在只檢查、不寫入，交由 addCleanTarget 統一處理。
                if (used.contains(f.absolutePath)) continue
                out.add(f)
            }
        }
        return readable
    }

    /**
     * 收集 dir 內（最多 3 層）的 APK 檔加入 out。
     *
     * v9.9.35 修正（關鍵 bug）：以前此處每收一個檔就即刻寫入 used，之後 addCleanTarget 見到路徑
     * 「已存在」就全部 return 0 —— 結果「安裝包」一類永遠是 0 B、清不到任何項目。
     * 現在此處只「讀」used（跳過已被其他類別認領的路徑），寫入 used 同累加大小統一由 addCleanTarget 做。
     * 另外一律不納入 AppManagerTV 目錄（本應用匯出／備份，另一段單獨處理）同 backup 目錄（應用備份正本）。
     */
    private fun collectApkFiles(dir: File?, depth: Int, cutoff: Long,
                                used: MutableSet<String>, out: ArrayList<File>) {
        if (dir == null || depth > 2) return
        val fs = try { dir.listFiles() } catch (e: Throwable) { null } ?: return
        for (f in fs) {
            if (f.isDirectory) {
                val dn = f.name.lowercase(Locale.ROOT)
                if (dn == "appmanagertv" || dn == "backup") continue
                collectApkFiles(f, depth + 1, cutoff, used, out)
                continue
            }
            if (!f.name.lowercase(Locale.ROOT).endsWith(".apk")) continue
            if (cutoff != Long.MAX_VALUE && f.lastModified() > cutoff) continue
            if (used.contains(f.absolutePath)) continue
            out.add(f)
        }
    }

    /** Android 11 起要「所有檔案存取」才讀得到下載資料夾；10 或以下要一般讀取權限。 */
    private fun needsAllFiles(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= 30) !Environment.isExternalStorageManager()
            else checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED
        } catch (e: Throwable) { false }
    }

    private fun renderClean(items: List<Cleaner.Item>) {
        cleanItems = items
        val host = cleanListHost ?: return
        host.removeAllViews()
        if (items.isEmpty()) {
            val empty = label("目前未發現可清理項目，系統狀態良好。", 21f, t.textDim)
            empty.gravity = Gravity.CENTER
            empty.setBackgroundDrawable(Shapes.roundRect(this, 0x0FFFFFFF, 20f, 0x1AFFFFFF, 1f))
            host.addView(empty, LinearLayout.LayoutParams(MATCH_PARENT, s(180f)))
            cleanSummary?.text = "0 類 · 0 B"
            btnClean?.text = "清理所選（0 B）"
            cacheBytes = 0; pushBytes = 0; apkBytes = 0
            cleanTotal = 0L; cleanScanned = true
            updateHomeSubs()
            return
        }
        cacheBytes = items.filter { it.kind == K_CLEAN_CACHE }.sumOf { it.size }
        pushBytes = items.filter { it.kind == K_CLEAN_PUSH }.sumOf { it.size }
        apkBytes = items.filter { it.kind == K_CLEAN_APK }.sumOf { it.size }
        cleanTotal = items.sumOf { it.size }
        cleanScanned = true
        for (i in items.indices) {
            val item = items[i]
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(s(16f), s(10f), s(16f), s(10f))
            row.isFocusable = true
            row.isClickable = true
            row.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS

            // 勾選方塊：實心＝已選、空心＝未選。用形狀畫，不依賴 ☑／☐ 字型，
            // 個別電視 ROM 沒有這兩個字符，會顯示成豆腐或者完全看不出分別。
            val chip = View(this)
            val title = label(item.label, 19f, t.textPrimary, true)
            val sizeText = label(Ui.readableSize(item.size), 18f, t.textSecondary, true)

            fun paintRow() {
                chip.setBackgroundDrawable(
                    if (item.checked) Shapes.accentBlock(this, t, 8f)
                    else Shapes.roundRect(this, 0x00000000, 8f, 0x5AFFFFFF, 2f)
                )
                row.setBackgroundDrawable(Shapes.cardState(this, t, item.checked))
                title.setTextColor(if (item.size <= 0L) t.textDim else t.textPrimary)
                sizeText.setTextColor(
                    when {
                        item.size <= 0L -> t.textDim
                        item.checked -> t.accent
                        else -> t.textSecondary
                    }
                )
            }
            paintRow()

            row.addView(chip, LinearLayout.LayoutParams(s(24f), s(24f)))

            val texts = LinearLayout(this)
            texts.orientation = LinearLayout.VERTICAL
            texts.setPadding(s(14f), 0, s(12f), 0)
            texts.addView(title)
            texts.addView(vSpace(3f))
            val detail = label(item.detail, 14f, t.textDim)
            detail.maxLines = 1
            detail.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            texts.addView(detail)
            row.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

            row.addView(sizeText)

            var lastFlip = 0L
            fun flip() {
                val now = System.currentTimeMillis()
                if (now - lastFlip < 200L) return
                lastFlip = now
                if (item.size <= 0L) {
                    // z(label) 先譯好個名，再拼「：目前未掃描到相關內容」整句交 z() 譯，英文版不會夾雜中文
                    toast(z(item.label) + "：目前未掃描到相關內容")
                    return
                }
                item.checked = !item.checked
                paintRow()
                refreshCleanTotal()
                toast(z(item.label) + "：" + (if (item.checked) "已選" else "已取消"))
                try {
                    InstallLog.add(this, "clean",
                        "勾選 ${item.label} → ${if (item.checked) "已選" else "未選"}")
                } catch (ignored: Throwable) { }
            }

            row.setOnFocusChangeListener { v, has ->
                v.animate().scaleX(if (has) 1.02f else 1f).scaleY(if (has) 1.02f else 1f)
                    .setDuration(110).start()
            }
            row.setOnClickListener { act("勾選") { flip() } }
            // 部分遙控／ROM 不會把 OK 轉成 click，這裡自己接一次鍵，兩條路都通。
            row.setOnKeyListener { _, keyCode, ev ->
                if (ev.action == android.view.KeyEvent.ACTION_UP &&
                    (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                        keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                        keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)
                ) {
                    act("勾選") { flip() }
                    true
                } else false
            }
            host.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(82f)).apply {
                if (i > 0) topMargin = s(10f)
            })
        }
        refreshCleanTotal()
        updateHomeSubs()
        // v9.9.29：重掃會重建整份清單，舊焦點控件會被移走 → 補回焦點，否則整頁按鍵沒有反應
        host.post {
            val f = currentFocus
            if (f == null || !f.isShown || !f.isAttachedToWindow) ensureFocus()
        }
    }

    private fun refreshCleanTotal() {
        val n = cleanItems.count { it.checked && it.size > 0 }
        val sum = cleanItems.sumOf { if (it.checked) it.size else 0L }
        cleanSummary?.text = "${cleanItems.size} 類 · 已選 $n · 可清理 ${Ui.readableSize(sum)}"
        btnClean?.text = "清理所選（${Ui.readableSize(sum)}）"
    }

    private fun cleanSelected() {
        val picked = cleanItems.filter { it.checked && it.size > 0 }
        if (picked.isEmpty()) { toast("未選擇任何可清理項目"); return }
        // v9.9.26：卸載殘留是其他 App 的資料夾，刪了救不回，先確認一次
        // v9.9.54：安裝包（下載資料夾／匯出副本）同樣是真正檔案，一併確認，列明類別同合計
        val risky = picked.filter { it.kind == K_CLEAN_APK || it.kind == K_CLEAN_ORPHAN }
        if (risky.isNotEmpty()) {
            val en = isEnglish()
            val total = picked.sumOf { it.size }
            val sb = StringBuilder()
            sb.append(if (en) "These files will be permanently deleted:\n" else "以下檔案會永久刪除，無法復原：\n")
            for (it in risky) sb.append("· ").append(it.label).append("（").append(Ui.readableSize(it.size)).append("）\n")
            sb.append("\n").append(if (en) "Total to clean: ${Ui.readableSize(total)}" else "合計清理：${Ui.readableSize(total)}")
            appDialog(
                if (en) "Confirm cleanup" else "確認清理",
                sb.toString().trim(),
                listOf(
                    (if (en) "Delete" else "刪除") to { doClean(picked) },
                    (if (en) "Cancel" else "取消") to { }
                )
            )
            return
        }
        doClean(picked)
    }

    private fun doClean(picked: List<Cleaner.Item>) {
        if (needsAllFiles() && picked.any {
                it.kind == K_CLEAN_APK || it.kind == K_CLEAN_THUMB || it.kind == K_CLEAN_ORPHAN
            }) {
            toast("需開啟「所有檔案存取」，安裝包、縮圖與卸載殘留可能無法刪除")
        }
        Thread {
            // v9.9.54：逐類記錄「實際刪到並核實不存在」的位元組同失敗檔案數
            val perKind = ArrayList<Pair<String, Long>>()
            var freed = 0L
            var failed = 0
            for (it in picked) {
                var fk = 0L
                for (f in it.targets) {
                    try {
                        val r = deleteTreeStat(f)
                        fk += r[0]
                        failed += r[1].toInt()
                    } catch (e: Throwable) { failed++ }
                }
                perKind.add(it.label to fk)
                freed += fk
            }
            val f = freed
            val bad = failed
            if (f > 0) addFreedStat(f)
            val totalAll = freedTotal()
            val en = isEnglish()
            val sb = StringBuilder()
            for ((lab, sz) in perKind) sb.append("· ").append(lab).append("：").append(Ui.readableSize(sz)).append("\n")
            sb.append("\n")
            sb.append(
                if (bad > 0) {
                    if (en) "Freed ${Ui.readableSize(f)}; $bad file(s) could not be deleted — turn on \"All files access\" and try again\n"
                    else "已釋放 ${Ui.readableSize(f)}；另有 $bad 個檔案無法刪除，請開啟「所有檔案存取」後重試\n"
                } else {
                    if (en) "Freed ${Ui.readableSize(f)}\n" else "已釋放 ${Ui.readableSize(f)}\n"
                }
            )
            sb.append(if (en) "Total freed so far: ${Ui.readableSize(totalAll)}" else "累計已釋放：${Ui.readableSize(totalAll)}")
            val msg = sb.toString().trim()
            runOnUiThread {
                val totalNote = if (en) " · total freed ${Ui.readableSize(totalAll)}" else " · 累計已釋放 ${Ui.readableSize(totalAll)}"
                toast(
                    (if (bad > 0) "已清理 ${Ui.readableSize(f)}，${bad} 個檔案無法刪除"
                    else "已清理 ${Ui.readableSize(f)}") + totalNote
                )
                try {
                    InstallLog.add(this, "clean", "清理完成：釋放 ${Ui.readableSize(f)}，$bad 個檔案無法刪除")
                } catch (ignored: Throwable) { }
                refreshClean()
                refreshStats()
                // v9.9.54：清理結果面板（各類釋放明細＋總計＋失敗提示），不再只靠幾秒就消失的 toast
                if (tabIndex == 1 && overlay == null && dialogLayer == null) {
                    appDialog(
                        if (en) "Cleanup complete" else "清理完成",
                        msg,
                        listOf((if (en) "OK" else "確定") to { })
                    )
                }
            }
        }.start()
    }

    private fun accelerate() {
        if (apps.isEmpty()) { toast("應用清單未載入，暫時無法加速"); return }
        Thread {
            var n = 0
            try {
                val am = getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                for (e in apps) {
                    if (e.system || e.pkg == packageName) continue
                    try { am.killBackgroundProcesses(e.pkg); n++ } catch (ignored: Throwable) { }
                }
            } catch (ignored: Throwable) { }
            System.gc()
            val killed = n
            runOnUiThread {
                refreshStats()
                toast(if (killed > 0) "已要求結束 $killed 個背景進程 · 現時可用 ${Ui.readableSize(memAvail)}"
                else "暫時沒有可結束的背景進程")
            }
        }.start()
    }

    // ------------------------------------------------------------------ 桌面頁

    private fun buildDesktop(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(label("已安裝的桌面", 20f, t.textPrimary, true))
        head.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        head.addView(label("確定鍵選擇操作 · 改預設會跳系統頁面確認", 14f, t.textDim))
        wrap.addView(head, LinearLayout.LayoutParams(MATCH_PARENT, s(32f)))
        wrap.addView(vSpace(10f))

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        try {
            val homes = LauncherHub.list(this)
            if (homes.isEmpty()) list.addView(label("沒有偵測到其他桌面", 21f, t.textDim))
            for (i in homes.indices) {
                val h = homes[i]
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setBackgroundDrawable(Shapes.cardSelector4(this, t))
                row.setPadding(s(18f), s(10f), s(18f), s(10f))

                val icon = ImageView(this)
                icon.scaleType = ImageView.ScaleType.FIT_CENTER
                if (h.icon != null) icon.setImageDrawable(h.icon)
                row.addView(icon, LinearLayout.LayoutParams(s(42f), s(42f)))

                val texts = LinearLayout(this)
                texts.orientation = LinearLayout.VERTICAL
                texts.setPadding(s(16f), 0, s(16f), 0)
                texts.addView(label(h.label, 20f, t.textPrimary, true))
                texts.addView(vSpace(3f))
                texts.addView(label(h.pkg, 14f, t.textDim))
                row.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

                row.addView(label(if (h.current) "目前預設" else "點擊操作", 16f,
                    if (h.current) t.accent else t.textSecondary, true))
                focusFocus(row, 1.012f, false)
                row.setOnClickListener { act("桌面") { showLauncherMenu(h) } }
                list.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(72f)).apply {
                    if (i > 0) topMargin = s(9f)
                })
            }
        } catch (ignored: Throwable) { }
        val scroller = ScrollView(this)
        scroller.isFocusable = false
        scroller.isFocusableInTouchMode = false
        scroller.isFillViewport = false
        scroller.isVerticalScrollBarEnabled = false
        scroller.addView(list, ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        wrap.addView(scroller, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val quick = LinearLayout(this)
        quick.orientation = LinearLayout.HORIZONTAL
        val qb = arrayOf("系統桌面設定", "清除目前預設", "重新整理清單")
        for (i in qb.indices) {
            val b = button(qb[i], 19f)
            when (i) {
                0 -> b.setOnClickListener { act("桌面設定") { openDefaultHomePage() } }
                1 -> b.setOnClickListener { act("清除預設") { clearDefaultHome() } }
                else -> b.setOnClickListener { act("重新整理") { views[3] = null; selectTab(3) } }
            }
            quick.addView(b, LinearLayout.LayoutParams(0, s(52f), 1f).apply {
                if (i > 0) leftMargin = s(12f)
            })
        }
        wrap.addView(quick, LinearLayout.LayoutParams(MATCH_PARENT, s(52f)).apply { topMargin = s(14f) })
        return wrap
    }

    private fun clearDefaultHome() {
        val pkg = try { LauncherHub.currentPkg(this) } catch (e: Throwable) { "" }
        if (pkg.isEmpty()) { toast("無法讀取目前預設桌面"); return }
        val ok = try { LauncherHub.clearDefault(this, pkg) } catch (e: Throwable) { false }
        toast(if (ok) "已清除 $pkg 的預設桌面（可按 HOME 重新選擇）" else "系統不允許直接清除，請使用右側的系統桌面設定")
        views[3] = null
        selectTab(3)
    }

    private fun showLauncherMenu(h: LauncherHub.Home) {
        appDialog(
            h.label,
            h.pkg + if (h.current) "\n（目前預設桌面）" else "",
            listOf(
                "設為預設桌面" to { openDefaultHomePage() },
                "打開這個桌面" to {
                    try { startActivity(LauncherHub.openIntent(this, h.pkg)) }
                    catch (t: Throwable) { toast("無法開啟 ${h.label}") }
                },
                "取消" to { }
            )
        )
    }

    private fun openDefaultHomePage() {
        try { startActivity(LauncherHub.settingsIntent(this)) }
        catch (t: Throwable) { toast("本裝置沒有提供預設桌面設定頁面") }
    }

    // ------------------------------------------------------------------ 推送頁

    private fun pushLog(line: String) {
        pushLogBuf.insert(0, line + "\n")
        if (pushLogBuf.length > 1400) pushLogBuf.setLength(1400)
        tvPushLog?.text = pushLogBuf.toString().trim()
    }

    private fun buildPush(): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.HORIZONTAL

        val leftCard = panel()
        val lHead = LinearLayout(this)
        lHead.orientation = LinearLayout.HORIZONTAL
        lHead.gravity = Gravity.CENTER_VERTICAL
        lHead.addView(label("推送檔案到電視", 20f, t.textPrimary, true))
        lHead.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        lHead.addView(label("APK / 圖片", 13f, t.textDim))
        leftCard.addView(lHead, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        leftCard.addView(vSpace(10f))
        qrHost = FrameLayout(this)
        qrHost!!.setBackgroundDrawable(Shapes.roundRect(this, 0xFFFFFFFF.toInt(), 20f, 0, 0f))
        val qrText = label("QR", 54f, 0xCC0A0C10.toInt(), true)
        qrText.gravity = Gravity.CENTER
        qrHost!!.addView(qrText, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        leftCard.addView(qrHost, LinearLayout.LayoutParams(s(208f), s(208f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        leftCard.addView(vSpace(10f))
        val urlText = label("http://—", 16f, t.accent, true)
        urlText.maxLines = 1
        urlText.gravity = Gravity.CENTER
        urlText.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        leftCard.addView(urlText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        tvPushUrl = urlText
        leftCard.addView(vSpace(5f))
        val lHint = label("手機連接同一 Wi-Fi，掃碼或直接輸入上方網址。", 13f, t.textSecondary)
        lHint.gravity = Gravity.CENTER
        lHint.maxLines = 2
        leftCard.addView(lHint, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        leftCard.addView(vSpace(8f))
        val st = label("正在啟動推送服務…", 13f, t.textDim)
        st.maxLines = 2
        st.gravity = Gravity.CENTER
        leftCard.addView(st, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        tvPushStatus = st
        leftCard.addView(vSpace(12f))
        val toggle = button("停止推送", 17f, true)
        toggle.setOnClickListener {
            act("推送開關") {
                if (pushCenter?.isRunning() == true) {
                    try { pushCenter?.stop() } catch (ignored: Throwable) { }
                    tvPushStatus?.text = "推送服務已停止"
                    toggle.text = "開啟推送"
                    pushReady = false
                } else startPush()
            }
        }
        leftCard.addView(toggle, LinearLayout.LayoutParams(MATCH_PARENT, s(46f)))
        btnPushToggle = toggle
        // v9.9.33：反方向 —— 手機掃碼領取電視上的匯出檔／備份
        val shareBtn = button("手機領取檔案", 17f)
        shareBtn.setOnClickListener { act("手機領取") { showSharePanel() } }
        leftCard.addView(shareBtn, LinearLayout.LayoutParams(MATCH_PARENT, s(44f)).apply { topMargin = s(9f) })
        wrap.addView(leftCard, LinearLayout.LayoutParams(0, WRAP_CONTENT, 33f))

        val rightCard = panel()
        val rh = LinearLayout(this)
        rh.orientation = LinearLayout.HORIZONTAL
        rh.gravity = Gravity.CENTER_VERTICAL
        rh.addView(label("最近推送", 20f, t.textPrimary, true))
        rh.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        rh.addView(label("上傳 APK 會先檢查，再交由系統確認安裝", 13f, t.textDim))
        rightCard.addView(rh, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        rightCard.addView(vSpace(10f))
        val sv = ScrollView(this)
        sv.isFocusable = false
        sv.isFocusableInTouchMode = false
        sv.isVerticalScrollBarEnabled = false
        sv.setBackgroundDrawable(Shapes.roundRect(this, 0xCC03070C.toInt(), 16f, 0x1FFFFFFF, 1f))
        sv.setPadding(s(16f), s(14f), s(16f), s(14f))
        val log = label("等待手機上傳…\n\n· 安裝包：接收完成後即時檢查，並詢問是否安裝\n· 圖片：儲存至「圖片/AppManagerTV」，可設為壁紙", 15f, t.textSecondary)
        try { log.typeface = Typeface.MONOSPACE } catch (ignored: Throwable) { }
        log.setLineSpacing(s(6f).toFloat(), 1f)
        sv.addView(log, ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        rightCard.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        tvPushLog = log
        wrap.addView(rightCard, LinearLayout.LayoutParams(0, MATCH_PARENT, 67f).apply {
            leftMargin = s(16f)
        })

        if (pushCenter?.isRunning() == true) {
            tvPushStatus?.text = "推送服務運行中"
            // v9.9.14：之前重入推送頁只寫死狀態、沒有補回地址，tvPushUrl 仍然是「http://—」，
            // paintQr 見不到 http 就直接 return → 二維碼一片空白，掃都沒有得掃。
            val u = try { pushCenter?.url() } catch (ignored: Throwable) { "" }
            tvPushUrl?.text = if (!u.isNullOrEmpty()) u
            else "http://${localIp() ?: "127.0.0.1"}:${pushCenter?.port() ?: 8080}"
            paintQr()
        } else startPush()
        return wrap
    }

    private fun startPush() {
        val pc = pushCenter ?: PushCenter(this).also { pushCenter = it }
        pc.setRemote(object : PushCenter.Remote {
            override fun appsJson(): String = remoteAppsJson()
            override fun openApp(pkg: String): Boolean = remoteOpen(pkg)
            override fun stopApp(pkg: String): Boolean = remoteStop(pkg)
            override fun uninstallApp(pkg: String): Boolean = remoteUninstall(pkg)
        })
        pushReady = false
        pushLogBuf.setLength(0)
        tvPushStatus?.text = "正在啟動推送服務…"
        btnPushToggle?.text = "停止推送"
        tvPushLog?.text = ""
        pc.start(object : PushCenter.Listener {
            override fun onReady(url: String?, ip: String?, port: Int) {
                runOnUiThread {
                    pushReady = true
                    tvPushUrl?.text = url ?: "http://${localIp() ?: "127.0.0.1"}:$port"
                    tvPushStatus?.text = "推送服務已就緒 · 端口 $port"
                    btnPushToggle?.text = "停止推送"
                    paintQr()
                    // v9.9.33：如果用戶正開住「手機領取」圖層，服務一就緒就即刻補畫它個二維碼
                    if (overlay != null && overlayKind == "share") paintShareQr()
                    pushLog("服務已啟動：${url ?: ""}")
                }
            }

            override fun onInfo(text: String?) {
                if (text != null && text.startsWith("receiving:")) {
                    runOnUiThread { tvPushStatus?.text = "接收中：${text.substring("receiving:".length)}" }
                }
            }

            override fun onFile(file: File?, name: String?, apk: Boolean) {
                val f = file ?: return
                val n = if (name.isNullOrEmpty()) f.name else name
                if (!apk) {
                    val ok = PushCenter.keepImage(this@DemoShell, f, n)
                    runOnUiThread { pushLog(if (ok) "已儲存壁紙：$n（圖片/AppManagerTV）" else "壁紙儲存失敗：$n") }
                    return
                }
                Thread({
                    val r = SafeInstall.inspectAny(this@DemoShell, f)
                    InstallLog.add(this@DemoShell, "push", "收到 $n · ${f.length()} B · 檢查=${r.code} · ${r.detail}")
                    if (r.code != SafeInstall.OK) {
                        val why = if (r.detail.isNullOrEmpty()) "無法解析" else r.detail
                        runOnUiThread {
                            pushLog("已收到 $n，但無法安裝：$why")
                            toast("上傳的安裝包有問題：$why")
                            tvPushStatus?.text = "安裝包有問題"
                        }
                        return@Thread
                    }
                    runOnUiThread {
                        pushLog("收到 $n（${r.pkgName} ${r.versionName}）")
                        tvPushStatus?.text = "準備安裝 ${r.pkgName}"
                        installApkFile(f)
                    }
                }, "push-apk").start()
            }

            override fun onStopped() {
                runOnUiThread {
                    pushReady = false
                    tvPushStatus?.text = "推送服務已停止"
                    btnPushToggle?.text = "開啟推送"
                }
            }

            override fun onFail(why: String?) {
                val w = if (why.isNullOrEmpty()) "未知原因" else why
                runOnUiThread {
                    pushReady = false
                    tvPushStatus?.text = "推送啟動失敗：$w"
                    btnPushToggle?.text = "再試一次"
                    pushLog("啟動失敗：$w")
                }
            }
        })
    }

    private fun remoteAppsJson(): String {
        val rows = ArrayList<String>()
        try {
            val pm = packageManager
            val all = pm.getInstalledPackages(0)
            for (pi in all) {
                val ai = pi.applicationInfo ?: continue
                var size = 0L
                try {
                    size = File(ai.sourceDir).length()
                    ai.splitSourceDirs?.forEach { size += File(it).length() }
                } catch (ignored: Throwable) { }
                val sys = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                val label = try { pm.getApplicationLabel(ai).toString() } catch (ignored: Throwable) { ai.packageName }
                val ver = pi.versionName ?: pi.versionCode.toString()
                rows.add("{\"n\":\"" + jsonEsc(label) + "\",\"p\":\"" + jsonEsc(ai.packageName)
                    + "\",\"v\":\"" + jsonEsc(ver) + "\",\"s\":" + size
                    + ",\"sys\":" + (if (sys) 1 else 0)
                    + ",\"en\":" + (if (ai.enabled) 1 else 0) + "}")
            }
            rows.sort()
        } catch (ignored: Throwable) { }
        return "[" + rows.joinToString(",") + "]"
    }

    private fun jsonEsc(s: String?): String {
        if (s == null) return ""
        val b = StringBuilder(s.length + 8)
        for (c in s) {
            when {
                c == '"' || c == '\\' -> b.append('\\').append(c)
                c == '\n' || c == '\r' || c == '\t' || c.code < 32 -> b.append(' ')
                else -> b.append(c)
            }
        }
        return b.toString()
    }

    private fun remoteOpen(pkg: String): Boolean {
        if (pkg.isEmpty()) return false
        return try {
            val i = packageManager.getLaunchIntentForPackage(pkg) ?: return false
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            runOnUiThread { try { startActivity(i) } catch (ignored: Throwable) { } }
            true
        } catch (ignored: Throwable) { false }
    }

    private fun remoteStop(pkg: String): Boolean {
        if (pkg.isEmpty()) return false
        return try {
            (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).killBackgroundProcesses(pkg)
            true
        } catch (ignored: Throwable) { false }
    }

    private fun remoteUninstall(pkg: String): Boolean {
        if (pkg.isEmpty()) return false
        if (pkg == packageName) return false
        runOnUiThread {
            try { startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (ignored: Throwable) { toast("無法開啟系統卸載頁面") }
        }
        return true
    }

    private fun paintQr() {
        val h = qrHost ?: return
        val url = tvPushUrl?.text?.toString() ?: return
        if (!url.startsWith("http") || url.contains("—")) return
        h.removeAllViews()
        try {
            val view = QrView(this)
            view.setQr(QrCode.encode(url, QrCode.ECC_M))
            view.setPadding(s(10f), s(10f), s(10f), s(10f))
            h.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        } catch (ignored: Throwable) {
            val fallback = label("QR", 54f, 0xCC0A0C10.toInt(), true)
            fallback.gravity = Gravity.CENTER
            h.addView(fallback, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
    }

    // ------------------------------------------------------------------ v9.9.33 手機領取

    /** 圖層：手機掃碼領取電視上的匯出檔／備份（反方向，重用推送中心的 HTTP 服務）。 */
    private fun showSharePanel() {
        val box = FrameLayout(this)
        box.setBackgroundColor(tint(t.bgBottom, 0xF2))
        box.isClickable = true
        val card = panel()
        card.setPadding(s(26f), s(22f), s(26f), s(22f))
        box.addView(card, FrameLayout.LayoutParams(s(1080f), s(780f)).apply { gravity = Gravity.CENTER })

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(label("手機領取", 24f, t.textPrimary, true))
        head.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        head.addView(label("手機連接同一 Wi-Fi，掃碼即可下載", 15f, t.textDim))
        card.addView(head)
        card.addView(vSpace(12f))

        val body2 = LinearLayout(this)
        body2.orientation = LinearLayout.HORIZONTAL

        val leftCol = LinearLayout(this)
        leftCol.orientation = LinearLayout.VERTICAL
        val qr = FrameLayout(this)
        qr.setBackgroundDrawable(Shapes.roundRect(this, 0xFFFFFFFF.toInt(), 18f, 0, 0f))
        val qrText = label("QR", 54f, 0xCC0A0C10.toInt(), true)
        qrText.gravity = Gravity.CENTER
        qr.addView(qrText, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        leftCol.addView(qr, LinearLayout.LayoutParams(s(196f), s(196f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        leftCol.addView(vSpace(10f))
        val u = label("http://—", 15f, t.accent, true)
        u.maxLines = 2
        u.gravity = Gravity.CENTER
        leftCol.addView(u, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        leftCol.addView(vSpace(6f))
        val st = label("正在準備推送服務…", 14f, t.textDim)
        st.maxLines = 4
        st.gravity = Gravity.CENTER
        leftCol.addView(st, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        body2.addView(leftCol, LinearLayout.LayoutParams(s(214f), WRAP_CONTENT))
        shareQrHost = qr
        shareUrlText = u
        shareStatus = st

        val rightCol = LinearLayout(this)
        rightCol.orientation = LinearLayout.VERTICAL
        rightCol.setPadding(s(18f), 0, 0, 0)
        rightCol.addView(label("可下載的檔案", 17f, t.textPrimary, true))
        rightCol.addView(vSpace(8f))
        val listHost = LinearLayout(this)
        listHost.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(this)
        sv.isFocusable = false
        sv.isFocusableInTouchMode = false
        sv.isVerticalScrollBarEnabled = false
        sv.addView(listHost)
        rightCol.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        shareListHost = listHost
        body2.addView(rightCol, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        card.addView(body2, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        card.addView(vSpace(12f))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val bRefresh = button("重新整理", 18f)
        bRefresh.setOnClickListener { act("重新整理") { refreshShareList(); paintShareQr() } }
        val bClose = button("關閉", 18f, true)
        bClose.setOnClickListener {
            act("關閉") {
                dismissOverlayOnly()
                views[tabIndex]?.let { focusFirstIn(it) }
            }
        }
        row.addView(bRefresh, LinearLayout.LayoutParams(0, s(46f), 1f))
        row.addView(bClose, LinearLayout.LayoutParams(0, s(46f), 1f).apply { leftMargin = s(10f) })
        card.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(46f)))

        showLayer(box, "share")
        if (pushCenter?.isRunning() == true) paintShareQr() else startPush()
        refreshShareList()
        bClose.requestFocus()
    }

    /** 畫「手機領取」頁的二維碼：網址 = 推送服務網址 + /share。 */
    private fun paintShareQr() {
        if (overlay == null || overlayKind != "share") return
        val h = shareQrHost ?: return
        val pc = pushCenter ?: return
        if (!pc.isRunning()) { shareStatus?.text = "推送服務尚未啟動"; return }
        val base = try { pc.url() } catch (ignored: Throwable) { "" }
        if (base.isNullOrEmpty()) return
        val shareUrl = "$base/share"
        shareUrlText?.text = shareUrl
        shareStatus?.text = "在手機瀏覽器開啟上方網址，或直接掃描左側二維碼。"
        h.removeAllViews()
        try {
            val view = QrView(this)
            view.setQr(QrCode.encode(shareUrl, QrCode.ECC_M))
            view.setPadding(s(10f), s(10f), s(10f), s(10f))
            h.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        } catch (ignored: Throwable) {
            val fallback = label("QR", 54f, 0xCC0A0C10.toInt(), true)
            fallback.gravity = Gravity.CENTER
            h.addView(fallback, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
    }

    /** 讀出可領取檔案清單（背景執行緒讀目錄，UI 執行緒填列表）。 */
    private fun refreshShareList() {
        val host = shareListHost ?: return
        host.removeAllViews()
        host.addView(label("讀取中…", 15f, t.textDim))
        Thread {
            val list = try { PushCenter.listShareFiles(this) } catch (e: Throwable) { ArrayList<PushCenter.ShareFile>() }
            ui {
                if (shareListHost !== host) return@ui
                host.removeAllViews()
                if (list.isEmpty()) {
                    host.addView(label("電視上暫時沒有可領取的檔案。\n請先在「應用」備份 APK，或於設定匯出報告／CSV。", 15f, t.textDim))
                    return@ui
                }
                var total = 0L
                for ((i, f) in list.withIndex()) {
                    total += f.size
                    val row = LinearLayout(this)
                    row.orientation = LinearLayout.HORIZONTAL
                    row.gravity = Gravity.CENTER_VERTICAL
                    row.setBackgroundDrawable(Shapes.cardSelector4(this, t))
                    row.setPadding(s(16f), s(10f), s(16f), s(10f))
                    val col = LinearLayout(this)
                    col.orientation = LinearLayout.VERTICAL
                    val nm = label(f.name, 17f, t.textPrimary, true)
                    nm.maxLines = 1
                    nm.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                    col.addView(nm)
                    col.addView(label("${f.group} · ${Ui.readableSize(f.size)}", 13f, t.textDim))
                    row.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                    host.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(64f)).apply {
                        if (i > 0) topMargin = s(8f)
                    })
                }
                host.addView(label("共 ${list.size} 個檔案 · 合計 ${Ui.readableSize(total)}", 14f, t.textDim),
                    LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(10f) })
            }
        }.start()
    }

    // ------------------------------------------------------------------ 統計

    private fun refreshStats() {
        try {
            val am = getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val used = mi.totalMem - mi.availMem
            val pct = if (mi.totalMem > 0) used.toFloat() / mi.totalMem else 0f
            tvMemValue?.text = "可用 ${Ui.readableSize(mi.availMem)} / 共 ${Ui.readableSize(mi.totalMem)}"
            tvMemPct?.text = "已用 ${Ui.readableSize(used)} · ${(pct * 100).toInt()}%"
            memBarHost?.removeAllViews()
            memBarHost?.addView(progress(pct, t.accent), LinearLayout.LayoutParams(MATCH_PARENT, s(9f)))
            memAvail = mi.availMem
            memTotal = mi.totalMem
        } catch (ignored: Throwable) { }

        try {
            val st = android.os.StatFs(Environment.getDataDirectory().path)
            val total = st.totalBytes
            val free = st.availableBytes
            val used = total - free
            val pct = if (total > 0) used.toFloat() / total else 0f
            tvStoreValue?.text = "剩 ${Ui.readableSize(free)} / 共 ${Ui.readableSize(total)}"
            tvStorePct?.text = "已用 ${Ui.readableSize(used)} · ${(pct * 100).toInt()}%"
            storeBarHost?.removeAllViews()
            storeBarHost?.addView(progress(pct, t.accent), LinearLayout.LayoutParams(MATCH_PARENT, s(9f)))
            storeFree = free
            storeTotal = total
        } catch (ignored: Throwable) { }
        updateHomeSubs()
    }

    private fun localIp(): String? {
        try {
            val en = NetworkInterface.getNetworkInterfaces() ?: return null
            for (ni in en) {
                if (!ni.isUp || ni.isLoopback) continue
                for (a in ni.inetAddresses) {
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        val ip = a.hostAddress ?: continue
                        if (ip.startsWith("169.254.")) continue
                        return ip
                    }
                }
            }
        } catch (ignored: Throwable) { }
        return null
    }

    // ------------------------------------------------------------------ 圖層管理

    private fun ui(block: () -> Unit) = runOnUiThread(block)

    private fun showLayer(box: FrameLayout, kind: String, initialFocus: View? = null) {
        val root = rootView ?: return
        if (overlay != null) { root.removeView(overlay); overlay = null }
        // v9.9.68：全屏遮罩只吞觸控，絕不成為焦點（否則觸控模式一用遙控，焦點會落在整塊遮罩上「按極都冇反應」）
        box.isFocusable = false
        box.isFocusableInTouchMode = false
        root.addView(box, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        overlay = box
        overlayKind = kind
        overlayLastFocus = null
        applyLayerFocusLock()
        // v9.9.29：圖層顯示後，如果焦點仍然留在後面的頁面，按鍵就會「似乎全部失效」
        // （其實是按落被蓋住的背景）。這裡強制把焦點收進圖層；v9.9.37 再加下一幀補一次，
        // 防止個別 ROM 在 addView 同一幀 requestFocus 失敗（詳情面板全部按鈕按不到的成因）。
        // v9.9.56：可指定首選焦點（例如設定頁目前分類、選擇面板目前選項），避免先落在 ScrollView。
        // v9.9.68：圖層 focus 用統一入口，分三拍補焦點（下一幀／120ms／360ms），
        // 避免個別 ROM 延後才完成版面令第一次 requestFocus 失敗。
        val focusTries = longArrayOf(0L, 120L, 360L)
        for ((idx, delay) in focusTries.withIndex()) {
            val run = Runnable {
                if (overlay !== box || box.visibility != View.VISIBLE) return@Runnable
                if (!focusLayerNow(box, initialFocus)) return@Runnable
                if (idx > 0) {
                    val cur = currentFocus
                    if (cur == null || !isInside(cur, box)) {
                        keyFixLog("按鍵自救：圖層開好後焦點仍未入圖層，已補一次")
                    }
                }
            }
            if (delay == 0L) box.post(run) else box.postDelayed(run, delay)
        }
    }

    private fun dismissOverlayOnly() {
        val root = rootView ?: return
        val ov = overlay ?: return
        root.removeView(ov)
        overlay = null
        applyLayerFocusLock()
        if (overlayKind == "search") {
            searchRows.clear()
            searchRuns.clear()
        }
        overlayKind = ""
        overlayLastFocus = null
        spaceHost = null
        spaceSub = null
        spacePermBar = null
        // v9.9.29：圖層一走，裡面原本有焦點的控件就跟住消失，不補回焦點就會「所有鍵都沒有反應」。
        root.post { if (currentFocus == null || !currentFocus!!.isShown) ensureFocus() }
    }

    private fun closeOverlay() {
        val ov = overlay
        if (ov == null) return
        dismissOverlayOnly()
        views.getOrNull(tabIndex)?.let { focusFirstIn(it) }
    }

    // ------------------------------------------------------------------ 自家對話框（v9.9.36）

    /**
     * v9.9.36：自家對話框，取代全部系統 AlertDialog。
     *
     * 系統 AlertDialog 在深色主題下是白底黑字、按鈕用系統預設字形，同全介面玻璃風格十分不匹配。
     * 這裡統一改成同設定面板一致的深色玻璃卡：標題＋分隔線＋訊息＋直排按鈕（第一顆是主要動作）。
     * 返回鍵＝取消；dialogReturnFocus 記住開框前焦點，關閉對話框後還原，避免焦點掉了「按鍵失靈」。
     */
    private fun appDialog(
        title: String,
        message: String,
        actions: List<Pair<String, () -> Unit>>,
        onCancel: (() -> Unit)? = null,
        tall: Boolean = false,
        cancelable: Boolean = true
    ) {
        val root = rootView ?: return
        dismissDialogInternal()
        dialogReturnFocus = currentFocus
        dialogOnCancel = if (cancelable) onCancel else null
        dialogFocusTarget = null

        val layer = FrameLayout(this)
        layer.setBackgroundColor(tint(t.bgBottom, 0xC8))
        layer.isClickable = true
        layer.isFocusable = false
        layer.isFocusableInTouchMode = false

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundDrawable(Shapes.panelBg(this, t))
        card.setPadding(s(28f), s(24f), s(28f), s(24f))
        card.isFocusable = actions.isEmpty()
        if (actions.isEmpty()) dialogFocusTarget = card

        val head = label(title, 25f, t.textPrimary, true)
        head.maxLines = 2
        head.ellipsize = android.text.TextUtils.TruncateAt.END
        card.addView(head, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        card.addView(vSpace(10f))
        card.addView(hLine())
        card.addView(vSpace(14f))

        val msg = label(message, 17f, t.textSecondary)
        msg.setLineSpacing(s(5f).toFloat(), 1f)
        dialogMsgView = msg
        if (tall) {
            // 長文（更新說明）可捲動：聚焦時上下鍵捲頁，捲至末尾再移至按鈕
            val sv = ScrollView(this)
            sv.isVerticalScrollBarEnabled = false
            sv.isFocusable = true
            sv.isFocusableInTouchMode = false
            sv.setBackgroundDrawable(Shapes.roundRect(this, 0x14FFFFFF, 18f, 0, 0f))
            sv.setPadding(s(14f), s(12f), s(14f), s(12f))
            sv.addView(msg, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            card.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, s(420f)))
            if (dialogFocusTarget == null) dialogFocusTarget = sv
        } else {
            card.addView(msg, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        if (actions.isNotEmpty()) {
            card.addView(vSpace(20f))
            for ((i, a) in actions.withIndex()) {
                val b = button(a.first, 19f, i == 0)
                b.setOnClickListener {
                    dismissDialog()
                    try { a.second() } catch (e: Throwable) {
                        toast("操作出錯：" + (e.message ?: e.javaClass.simpleName))
                    }
                }
                if (i == 0) dialogFocusTarget = b
                card.addView(b, LinearLayout.LayoutParams(MATCH_PARENT, s(48f)).apply {
                    if (i > 0) topMargin = s(10f)
                })
            }
        }

        layer.addView(card, FrameLayout.LayoutParams(if (tall) s(720f) else s(660f), WRAP_CONTENT, Gravity.CENTER))
        root.addView(layer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        dialogLayer = layer
        dialogLastFocus = null
        applyLayerFocusLock()
        // v9.9.68：對話框焦點補救同 showLayer 一樣分三拍，並以 dialogFocusTarget 為先。
        for ((idx, delay) in longArrayOf(0L, 120L, 360L).withIndex()) {
            val run = Runnable {
                if (dialogLayer !== layer || layer.visibility != View.VISIBLE) return@Runnable
                if (focusLayerNow(layer, dialogFocusTarget)) {
                    if (idx > 0) {
                        val cur = currentFocus
                        if (cur == null || !isInside(cur, layer)) {
                            keyFixLog("按鍵自救：對話框開好後焦點仍未入框，已補一次")
                        }
                    }
                } else if (idx == 2) {
                    // 最後仍無可聚焦控件就聚焦整個對話框，保證返回鍵以外仍有焦點
                    if (forceRequestFocus(card)) dialogLastFocus = card
                }
            }
            if (delay == 0L) layer.post(run) else layer.postDelayed(run, delay)
        }
    }

    /** 更新對話框內文（下載進度用）。 */
    private fun setDialogMessage(text: String) {
        dialogMsgView?.text = text
    }

    private fun dismissDialogInternal() {
        val d = dialogLayer ?: return
        dialogLayer = null
        dialogMsgView = null
        dialogOnCancel = null
        dialogFocusTarget = null
        dialogLastFocus = null
        try { rootView?.removeView(d) } catch (ignored: Throwable) { }
        applyLayerFocusLock()
    }

    /** 關閉對話框並還原焦點；若是「返回鍵」觸發，會先叫 onCancel。 */
    private fun dismissDialog() {
        val cancel = dialogOnCancel
        dismissDialogInternal()
        val back = dialogReturnFocus
        dialogReturnFocus = null
        rootView?.post {
            if (back != null && back.isAttachedToWindow && back.isShown && forceRequestFocus(back)) return@post
            ensureFocus()
        }
        if (cancel != null) try { cancel() } catch (ignored: Throwable) { }
    }

    /** v9.9.61：設定頁頂欄沿用主介面的品牌列與極光玻璃導覽槽，讓設定頁不再是另一套舊版面。 */
    private fun settingsTopBar(): View = brandTopBar(
        "系統設定 · v${appVersionName()}",
        "設定",
        "方向鍵選擇 · 確定鍵進入 · 返回鍵關閉",
        112f
    )

    /** v9.9.63：全頁浮層共用品牌頂欄（設定頁與 APK 管理一致）。 */
    private fun brandTopBar(subtitle: String, tabText: String, hintText: String, tabWidth: Float): View {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL

        val logo = ImageView(this)
        try { logo.setImageDrawable(packageManager.getApplicationIcon(packageName)) } catch (ignored: Throwable) { }
        logo.setPadding(0, 0, 0, 0)
        logo.scaleType = ImageView.ScaleType.FIT_CENTER
        bar.addView(logo, LinearLayout.LayoutParams(s(54f), s(54f)))

        val brand = LinearLayout(this)
        brand.orientation = LinearLayout.VERTICAL
        brand.setPadding(s(14f), 0, 0, 0)
        brand.addView(label("應用管家 TV", 26f, t.textPrimary, true))
        brand.addView(label(subtitle, 13.5f, t.textSecondary))
        bar.addView(brand, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.gravity = Gravity.CENTER_VERTICAL
        tabs.setPadding(s(6f), s(5f), s(6f), s(5f))
        tabs.setBackgroundDrawable(Shapes.roundRect(this, 0xCC0A1119.toInt(), 18f, 0x1FFFFFFF, 1f))
        val active = label(tabText, 20f, t.onAccent, true)
        active.gravity = Gravity.CENTER
        active.setBackgroundDrawable(Shapes.tabActive(this, t))
        tabs.addView(active, LinearLayout.LayoutParams(s(tabWidth), s(46f)))
        bar.addView(tabs, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = s(24f) })

        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        // v9.9.67：浮層頂欄沿用主介面的右側狀態膠囊與時鐘，切頁時頂欄不再變成另一套排版。
        val live = LinearLayout(this)
        live.orientation = LinearLayout.HORIZONTAL
        live.gravity = Gravity.CENTER_VERTICAL
        live.setPadding(s(11f), 0, s(12f), 0)
        live.setBackgroundDrawable(Shapes.roundRect(this, tint(t.accent, 0x17), 12f, tint(t.accent, 0x38), 1f))
        val dot = View(this)
        dot.setBackgroundDrawable(Shapes.accentBlock(this, t, 4f))
        live.addView(dot, LinearLayout.LayoutParams(s(7f), s(7f)).apply { rightMargin = s(7f) })
        live.addView(label(tvIp?.text?.toString()?.ifEmpty { "—" } ?: "—", 15f, t.accent, true))
        bar.addView(live, LinearLayout.LayoutParams(WRAP_CONTENT, s(36f)).apply { rightMargin = s(14f) })
        bar.addView(
            label(SimpleDateFormat("HH:mm", Locale.US).format(Date()), 16f, t.textSecondary),
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = s(14f) }
        )
        val hint = label(hintText, 14.5f, t.textSecondary, true)
        hint.gravity = Gravity.CENTER
        hint.setPadding(s(16f), 0, s(16f), 0)
        hint.setBackgroundDrawable(Shapes.roundRect(this, 0x0DFFFFFF, 14f, 0x1FFFFFFF, 1f))
        bar.addView(hint, LinearLayout.LayoutParams(WRAP_CONTENT, s(42f)))
        return bar
    }

    private fun openSettings(startGroup: Int = settingsGroup) {
        val root = rootView ?: return
        val ov = FrameLayout(this)
        // v9.9.61：設定頁改用與主介面一致的極光背景，不再以近不透明的純色底蓋住整頁。
        ov.setBackgroundDrawable(Shapes.screenBg(this, t))
        ov.isClickable = true

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(s(50f), s(26f), s(50f), s(22f))
        col.addView(settingsTopBar(), LinearLayout.LayoutParams(MATCH_PARENT, s(76f)))
        col.addView(vSpace(8f))
        col.addView(hLine())
        col.addView(vSpace(14f))
        val content = LinearLayout(this)
        content.orientation = LinearLayout.HORIZONTAL

        // ------------------------------------------------ 分類（左）
        // v9.9.61：左欄改為玻璃面板＋極光玻璃分頁列，與主介面左欄及頂部導覽槽同一套視覺語言。
        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.VERTICAL
        nav.setBackgroundDrawable(Shapes.panelBg(this, t))
        nav.setPadding(s(20f), s(18f), s(20f), s(18f))
        val headTexts = LinearLayout(this)
        headTexts.orientation = LinearLayout.VERTICAL
        headTexts.addView(label("設定分類", 23f, t.textPrimary, true))
        headTexts.addView(label("6 個設定分類", 13f, t.textDim))
        nav.addView(headTexts, LinearLayout.LayoutParams(MATCH_PARENT, s(46f)))
        nav.addView(vSpace(14f))
        nav.addView(hLine())
        nav.addView(vSpace(10f))

        class Item(val title: String, val value: String, val hint: String, val run: () -> Unit)

        val groups = LinkedHashMap<String, Pair<String, ArrayList<Item>>>()
        fun g(name: String, hint: String): ArrayList<Item> {
            val l = ArrayList<Item>()
            groups[name] = Pair(hint, l)
            return l
        }
        fun add(l: ArrayList<Item>, title: String, value: String, hint: String, run: () -> Unit) {
            l.add(Item(title, value, hint) { act(title) { run() } })
        }

        val look = g("外觀", "配色、字級、語言與應用頁排版")
        add(look, "主題", Theme.NAMES[themeIndex()], (Theme.count().toString() + " 套配色"), { showThemePicker() })
        add(look, "介面縮放", scaleName(), "整體大小", { showScalePicker() })
        add(look, "語言", langName(), "繁中 · 简中 · English", {
            pick("介面語言", arrayOf("繁體中文", "简体中文", "English", "跟隨系統"), langPref) { w ->
                savePref("ui_lang", w)
                langPref = w
                langIndex = resolveLang(w)
                recreate()
            }
        })
        add(look, "每行卡片數", if (prefInt("cols", 0) == 0) "自動（5 列）" else "${prefInt("cols", 0)} 列", "應用頁疏密", {
            pick("每行卡片數", arrayOf("自動（5 列）", "4 列", "5 列", "6 列"), colsIndexOf()) { w ->
                savePref("cols", intArrayOf(0, 4, 5, 6)[w])
                                rebuildApps()
                openSettings(settingsGroup)
            }
        })
        add(look, "卡片顯示大小", sizeName(), "圖示與文字比例", {
            pick("卡片顯示大小", arrayOf("小", "標準", "大"), prefInt("card_size", 1)) { w ->
                savePref("card_size", w)
                                rebuildApps()
                openSettings(settingsGroup)
            }
        })
        add(look, "聚焦動效", if (prefBool("anim", true)) "開" else "關", "選中時放大回顯示", {
            val now = !prefBool("anim", true)
            savePref("anim", now)
            openSettings(settingsGroup)
            toast(if (now) "聚焦動效已開" else "聚焦動效已關")
        })

        val apps = g("應用", "啟動分類與安裝前的安全校驗")
        add(apps, "啟動時分類", prefStr("start_cat", "全部"), "啟動時預設顯示的分類", {
            val opts = arrayOf("全部", "第三方", "最近", "收藏")
            val cur = opts.indexOfFirst { it == prefStr("start_cat", "全部") }.let { if (it < 0) 0 else it }
            pick("啟動時分類", opts, cur) { w ->
                savePref("start_cat", opts[w])
                openSettings(settingsGroup)
            }
        })
        add(apps, "安全更新", if (prefBool("safe_update", true)) "開" else "關", "結構／包名／簽名核對", {
            val now = !prefBool("safe_update", true)
            savePref("safe_update", now)
            openSettings(settingsGroup)
            toast(if (now) "安裝前會核對結構／解析／包名／版本／簽名" else "已關閉安裝前校驗")
        })

        val upd = g("更新", "GitHub 版本檢查與快取")
        // v9.9.60：移除「啟動時自動檢查」開關，更新改為完全手動觸發，避免自動提示或彈出。
        add(upd, "線上更新", "檢查最新版", "GitHub Release", { checkUpdate() })
        add(upd, "清理更新快取", updateCacheText(), "刪除暫存的 zip 檔案", { clearUpdateCache() })

        val data = g("備份", "設定檔、應用清單與儲存空間")
        add(data, "備份設定", "匯出 JSON", "主題／語言／開關", { backupSettings() })
        add(data, "還原設定", "由 JSON 匯入", "更換裝置或重設後使用", { pickSettingsFile() })
        add(data, "匯出應用清單", "CSV", "名稱／包名／版本", { exportAppsCsv() })
        add(data, "儲存空間", Ui.readableSize(storeFree) + " 可用", "三段環形明細", { showStorageInfo() })
        // v9.9.39：新功能——深入掃描共用空間：大檔案 Top 20／空資料夾／重複安裝包
        add(data, "儲存空間分析", "大檔案 · 空資料夾 · 重複 APK", "深入掃描共用空間", { showStorageAnalyzer() })

        val tools = g("工具", "診斷、自檢與說明")
        add(tools, "設備診斷", "系統 / 記憶體 / 網絡", "可匯出報告", { showDeviceInfo() })
        add(tools, "功能自檢", selfCheckSummary(selfCheckFail), "逐項檢查介面", { selfCheck() })
        add(tools, "清理統計",
            (if (isEnglish()) "Freed ${Ui.readableSize(freedTotal())}" else "累計釋放 ${Ui.readableSize(freedTotal())}"),
            (if (isEnglish()) "${freedCount()} cleanups" else "${freedCount()} 次清理"),
            { showCleanStats() })
        add(tools, "問題回報", "崩潰與安裝日誌", "發生錯誤時查看此處", { showProblemReport() })
        add(tools, "使用說明", "操作要點", "方向鍵／確定鍵", { showHelp() })

        val about = g("關於", "版本、授權與來源")
        add(about, "關於", "授權與來源", "MIT · 開源", { showAbout() })
        // v9.9.18：原本這格是「關閉設定」，同 BACK 鍵重複 → 改為重設介面偏好。
        add(about, "重設介面偏好", "主題／縮放／排版", "還原出廠外觀", { confirmResetLook() })

        // ------------------------------------------------ 右：內容
        // v9.9.61：右欄標題區比照主介面的 Hero 區：小眉標＋漸層大標＋說明副標。
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        val eyebrowRow = LinearLayout(this)
        eyebrowRow.orientation = LinearLayout.HORIZONTAL
        eyebrowRow.gravity = Gravity.CENTER_VERTICAL
        val eyebrowBar = View(this)
        eyebrowBar.setBackgroundDrawable(Shapes.accentBlock(this, t, 2f))
        eyebrowRow.addView(eyebrowBar, LinearLayout.LayoutParams(s(18f), s(2.5f)).apply { rightMargin = s(8f) })
        val eyebrow = label("APP MANAGER TV", 13f, t.accent, true)
        try { eyebrow.letterSpacing = 0.16f } catch (ignored: Throwable) { }
        eyebrowRow.addView(eyebrow)
        body.addView(eyebrowRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val bodyTitle = heroLabel("", 36f)
        val bodyHint = label("", 15f, t.textSecondary)
        body.addView(bodyTitle, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(5f) })
        body.addView(bodyHint, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(5f) })
        body.addView(vSpace(10f))
        body.addView(hLine())
        body.addView(vSpace(14f))
        val scroller = ScrollView(this)
        scroller.isVerticalScrollBarEnabled = false
        // v9.9.56：設定卡本身可聚焦，ScrollView 不再成為焦點（否則方向鍵只會捲動、確定鍵無反應）。
        scroller.isFocusable = false
        scroller.isFocusableInTouchMode = false
        val gridHost = LinearLayout(this)
        gridHost.orientation = LinearLayout.VERTICAL
        scroller.addView(gridHost)
        body.addView(scroller, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val navRows = ArrayList<LinearLayout>()
        val navLabels = ArrayList<TextView>()
        val navIcons = ArrayList<ImageView>()
        val names = groups.keys.toList()
        // v9.9.62：六個分類各用獨立圖示，不再重複同一圖示；分類列亦移除每列重複的箭咀。
        val groupIcons = intArrayOf(
            R.drawable.ic_t_palette, R.drawable.ic_t_apps, R.drawable.ic_t_push,
            R.drawable.ic_t_backup, R.drawable.ic_t_boost, R.drawable.ic_t_info
        )

        var render: (Int) -> Unit = { }

        for ((i, name) in names.withIndex()) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.isFocusable = true
            row.setPadding(s(16f), 0, s(16f), 0)
            val gi = icon(groupIcons.getOrElse(i) { R.drawable.ic_t_info }, 20f, tint(t.accent, 0x99))
            row.addView(gi, LinearLayout.LayoutParams(s(20f), s(20f)).apply { rightMargin = s(12f) })
            val lb = label(name, 19f, t.textSecondary, true)
            row.addView(lb, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            row.setOnFocusChangeListener { view, has ->
                view.animate().scaleX(if (has) 1.02f else 1f).scaleY(if (has) 1.02f else 1f)
                    .setDuration(110).start()
                view.elevation = 0f
                val on = settingsGroup == i
                lb.setTextColor(if (on) t.onAccent else if (has) t.textPrimary else t.textSecondary)
                try { gi.setColorFilter(if (on) t.onAccent else if (has) t.accent else tint(t.accent, 0x99)) }
                catch (ignored: Throwable) { }
            }
            okKeyClick(row)
            row.setOnClickListener { act(name) { render(i) } }
            navRows.add(row)
            navLabels.add(lb)
            navIcons.add(gi)
            nav.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(54f)).apply { topMargin = s(8f) })
        }

        // 左欄只包住分類面板，底部另放提示卡，中間留白透出極光背景（與主介面左欄同一排法）。
        nav.addView(vSpace(4f))

        render = render@{ idx ->
            val name = names[idx]
            val entry = groups[name] ?: return@render
            settingsGroup = idx
            bodyTitle.text = name
            bodyHint.text = entry.first
            for (i in navRows.indices) {
                val on = i == idx
                navLabels[i].setTextColor(
                    if (on) t.onAccent else if (navRows[i].isFocused) t.textPrimary else t.textSecondary
                )
                navRows[i].setBackgroundDrawable(
                    if (on) Shapes.tabActive(this, t) else Shapes.tabSelector(this, t)
                )
                try {
                    navIcons[i].setColorFilter(
                        if (on) t.onAccent else if (navRows[i].isFocused) t.accent else tint(t.accent, 0x99)
                    )
                } catch (ignored: Throwable) { }
            }
            gridHost.removeAllViews()
            val items = entry.second
            var first: View? = null
            var i = 0
            while (i < items.size) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                for (c in 0 until 2) {
                    val idx2 = i + c
                    if (idx2 < items.size) {
                        val it0 = items[idx2]
                        val card = settingCard(it0.title, it0.value, it0.hint) { it0.run() }
                        if (first == null) first = card
                        row.addView(card, LinearLayout.LayoutParams(0, s(116f), 1f).apply {
                            if (c == 1) leftMargin = s(16f)
                        })
                    } else {
                        row.addView(View(this), LinearLayout.LayoutParams(0, s(116f), 1f).apply {
                            if (c == 1) leftMargin = s(16f)
                        })
                    }
                }
                gridHost.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(116f)).apply {
                    if (i > 0) topMargin = s(16f)
                })
                i += 2
            }
            first?.requestFocus()
        }

        // v9.9.61：左欄分類直接接入主介面式版面，不再包在一個灰色大面板內。
        val navCol = LinearLayout(this)
        navCol.orientation = LinearLayout.VERTICAL
        navCol.addView(nav, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        navCol.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val footCard = LinearLayout(this)
        footCard.orientation = LinearLayout.VERTICAL
        footCard.setBackgroundDrawable(Shapes.innerCard(this, t))
        footCard.setPadding(s(16f), s(12f), s(16f), s(12f))
        footCard.addView(label("方向鍵選擇分類\n確定鍵進入 · 返回鍵關閉設定", 13.5f, t.textSecondary))
        navCol.addView(footCard, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        // v9.9.67：與主介面同一欄寬比例（左 25%／右 75%＋18dp 間距），切頁時右欄起點不再跳動。
        content.addView(navCol, LinearLayout.LayoutParams(0, MATCH_PARENT, 25f))
        content.addView(
            body,
            LinearLayout.LayoutParams(0, MATCH_PARENT, 75f).apply { leftMargin = s(18f) }
        )
        col.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        ov.addView(col, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // v9.9.17：保留上次停留的分類，改完設定原地重繪，不會顯示回去應用頁再開過。
        val start = if (startGroup in names.indices) startGroup else 0
        val startFocus = navRows.getOrNull(start)
        showLayer(ov, "settings", startFocus)
        render(start)
        startFocus?.requestFocus()
        ov.post {
            if (overlay !== ov) return@post
            val cur = currentFocus
            if (cur == null || !isInside(cur, ov)) {
                startFocus?.requestFocus()
                overlayLastFocus = currentFocus
            }
        }
    }

    /**
     * 設定頁的卡片（右邊兩欄）。
     * v9.9.62：移除每張卡重複的圖示框，改為純文字玻璃卡；箭咀只在聚焦時顯示，
     * 避免整頁出現大量相同圖案，並保留「可進入」的焦點提示。
     */
    private fun settingCard(title: String, value: String, hint: String, onClick: () -> Unit): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.isFocusable = true
        card.setBackgroundDrawable(Shapes.cardSelector4(this, t))
        card.setPadding(s(22f), s(14f), s(20f), s(14f))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL

        val topRow = LinearLayout(this)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.gravity = Gravity.CENTER_VERTICAL
        val tl = label(title, 20f, t.textPrimary, true)
        tl.maxLines = 1
        tl.ellipsize = android.text.TextUtils.TruncateAt.END
        topRow.addView(tl, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val chev = icon(R.drawable.ic_chevron, 20f, tint(t.accent, 0xCC))
        chev.visibility = View.INVISIBLE
        topRow.addView(chev, LinearLayout.LayoutParams(s(20f), s(20f)))
        texts.addView(topRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        texts.addView(vSpace(4f))
        // v9.9.67：設定值改回次級文字色，強調色只留給聚焦與可操作提示，避免整頁層級扁平。
        val v = label(value, 17f, t.textSecondary, true)
        v.maxLines = 1
        v.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        texts.addView(vSpace(2f))
        val h = label(hint, 13f, t.textDim)
        h.maxLines = 1
        h.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(h, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        card.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        focusFocus(card, 1.03f, false)
        card.setOnFocusChangeListener { view, has ->
            view.animate().scaleX(if (has) 1.03f else 1f).scaleY(if (has) 1.03f else 1f)
                .setDuration(110).start()
            view.elevation = 0f
            chev.visibility = if (has) View.VISIBLE else View.INVISIBLE
        }
        card.setOnClickListener { onClick() }
        return card
    }

    /**
     * v9.9.34：設定頁專用選擇面板（取代系統 AlertDialog 的單選清單）。
     *
     * 系統清單對話框是舊式黑底列表，同本 App 的圓角玻璃風格完全不夾，遙控器選擇時亦沒有放大提示。
     * 現在所有「選擇一個」的設定（主題／縮放／語言／列數／卡片大小／啟動分類／重設確認）都用這個面板：
     * 標題＋說明＋逐行選項（目前值帶 ✓ 同強調色），取消或按返回鍵會自動重建設定頁。
     */
    private fun choosePanel(title: String, subtitle: String, options: Array<String>, cur: Int, onPick: (Int) -> Unit) {
        val box = FrameLayout(this)
        // v9.9.61：選擇面板沿用全頁極光背景與玻璃面板，與設定頁同一個視覺語言。
        box.setBackgroundDrawable(Shapes.screenBg(this, t))
        box.isClickable = true
        val card = panel()
        card.setPadding(s(28f), s(24f), s(28f), s(24f))
        card.addView(heroLabel(title, 28f))
        if (subtitle.isNotEmpty()) {
            card.addView(vSpace(4f))
            card.addView(label(subtitle, 14f, t.textDim))
        }
        card.addView(vSpace(14f))
        card.addView(hLine())
        card.addView(vSpace(12f))

        val listHost = LinearLayout(this)
        listHost.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        // v9.9.56：選項列本身可聚焦，ScrollView 不再取得焦點（否則方向鍵只會捲動、確定鍵無反應）。
        sv.isFocusable = false
        sv.isFocusableInTouchMode = false
        sv.addView(listHost)
        card.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val rowH = if (options.size > 8) 48f else 56f
        var focusTarget: View? = null
        var firstRow: View? = null
        for ((i, opt) in options.withIndex()) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.isFocusable = true
            row.setPadding(s(18f), 0, s(18f), 0)
            val on = i == cur
            row.setBackgroundDrawable(
                if (on) Shapes.roundRect(this, tint(t.accent, 0x26), 14f, t.accent, 1.5f)
                else Shapes.chipSelector(this, t)
            )
            val mark = FrameLayout(this)
            if (on) mark.addView(icon(R.drawable.ic_check, 20f, t.accent),
                FrameLayout.LayoutParams(s(20f), s(20f), Gravity.CENTER))
            row.addView(mark, LinearLayout.LayoutParams(s(32f), MATCH_PARENT))
            val lb = label(opt, 19f, if (on) t.accent else t.textPrimary, true)
            lb.maxLines = 1
            lb.ellipsize = android.text.TextUtils.TruncateAt.END
            row.addView(lb, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            focusFocus(row, 1.02f, false)
            row.setOnClickListener {
                act(title) {
                    dismissOverlayOnly()
                    onPick(i)
                }
            }
            listHost.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(rowH)).apply {
                if (i > 0) topMargin = s(8f)
            })
            if (firstRow == null) firstRow = row
            if (on) focusTarget = row
        }
        card.addView(vSpace(14f))
        val cancel = button("取消", 18f)
        cancel.setOnClickListener {
            act("取消") {
                dismissOverlayOnly()
                openSettings(settingsGroup)
            }
        }
        card.addView(cancel, LinearLayout.LayoutParams(MATCH_PARENT, s(46f)))

        box.addView(card, FrameLayout.LayoutParams(s(760f), s(740f)).apply { gravity = Gravity.CENTER })
        val initialFocus = focusTarget ?: firstRow ?: cancel
        showLayer(box, "choose", initialFocus)
        initialFocus.requestFocus()
        box.post { if (overlay === box) { initialFocus.requestFocus(); overlayLastFocus = currentFocus } }
    }

    private fun showInfoPanel(title: String, body: String) {
        val box = FrameLayout(this)
        box.setBackgroundColor(tint(t.bgBottom, 0xF2))
        box.isClickable = true

        val card = panel()
        card.setPadding(s(26f), s(22f), s(26f), s(22f))
        card.addView(label(title, 25f, t.textPrimary, true), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        card.addView(vSpace(12f))
        // v9.9.36：文字區可以聚焦再捲動（舊版 ScrollView 不可聚焦，遙控按上下捲不到長文，例如使用說明）
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.isFocusable = true
        sv.isFocusableInTouchMode = false
        sv.setBackgroundDrawable(Shapes.cardSelector4(this, t))
        sv.setPadding(s(14f), s(12f), s(14f), s(12f))
        val tv = label(body, 16f, t.textSecondary)
        tv.setLineSpacing(s(5f).toFloat(), 1f)
        sv.addView(tv)
        card.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        val close = button("關閉", 19f, true)
        close.setOnClickListener { act("關閉") { closeOverlay() } }
        card.addView(close, LinearLayout.LayoutParams(MATCH_PARENT, s(48f)).apply { topMargin = s(12f) })

        box.addView(card, FrameLayout.LayoutParams(s(840f), s(700f)).apply { gravity = Gravity.CENTER })
        showLayer(box, "info")
        close.requestFocus()
    }

    private fun themeIndex(): Int {
        val i = try { getSharedPreferences("appmgr", MODE_PRIVATE).getInt("theme_index", 3) }
        catch (ignored: Throwable) { 3 }
        return if (i < 0 || i >= Theme.count()) 3 else i
    }

    private fun scaleName(): String = when (UiScale.index(this)) {
        UiScale.SMALL -> "小"
        UiScale.NORMAL -> "標準"
        UiScale.LARGE -> "大"
        UiScale.OFF -> "關閉"
        else -> "自動"
    }

    private fun showThemePicker() {
        val cur = themeIndex()
        choosePanel("主題", (Theme.count().toString() + " 套配色"), Theme.NAMES.toList().toTypedArray(), cur) { w ->
            // v9.9.60：同步寫入並確認成功後才重建畫面，避免非同步寫入未落地就被系統回收，
            // 下次開啟時又回到舊主題。
            val saved = try {
                getSharedPreferences("appmgr", MODE_PRIVATE).edit().putInt("theme_index", w).commit()
            } catch (ignored: Throwable) { false }
            if (saved) recreate() else toast("主題儲存失敗，請再選擇一次")
        }
    }

    private fun showScalePicker() {
        val names = arrayOf("自動", "小", "標準", "大", "關閉")
        val values = intArrayOf(UiScale.AUTO, UiScale.SMALL, UiScale.NORMAL, UiScale.LARGE, UiScale.OFF)
        val cur = values.indexOfFirst { it == UiScale.index(this) }.let { if (it < 0) 0 else it }
        choosePanel("介面縮放", "整體大小", names, cur) { w ->
            UiScale.save(this, values[w])
            recreate()
        }
    }

    /** 通用單選（設定用）：v9.9.34 起改用自家選擇面板，不再用系統 AlertDialog。 */
    private fun pick(title: String, options: Array<String>, cur: Int, onPick: (Int) -> Unit) {
        choosePanel(title, "", options, cur, onPick)
    }

    private fun colsIndexOf(): Int = when (prefInt("cols", 0)) {
        4 -> 1
        5 -> 2
        6 -> 3
        else -> 0
    }

    private fun sizeName(): String = when (prefInt("card_size", 1)) {
        0 -> "小"
        2 -> "大"
        else -> "標準"
    }

    private fun rebuildApps() {
        // v9.9.42：記住原本聚焦的應用與捲動位置，重建完還原，改完列數／卡片大小不會跳回最頂。
        var keepPkg: String? = null
        val pos = focusedTilePosition()
        if (pos in shownApps.indices) keepPkg = shownApps[pos].pkg
        val keepScroll = appGrid?.scrollY ?: 0
        views[2] = null
        if (tabIndex == 2) {
            selectTab(2)
            val pkg = keepPkg
            appGrid?.post {
                val idx = if (pkg != null) shownApps.indexOfFirst { it.pkg == pkg } else -1
                val target = if (idx >= 0) tileViews.getOrNull(idx) else null
                if (target != null && target.isAttachedToWindow) {
                    target.requestFocus()
                    appGrid?.post { appGrid?.scrollTo(0, keepScroll) }
                } else {
                    appGrid?.scrollTo(0, keepScroll)
                }
            }
        }
    }

    private fun dirBytes(f: File?): Long = try {
        if (f == null || !f.exists()) 0L else Cleaner.sizeOf(f)
    } catch (e: Throwable) { 0L }

    private fun showStorageInfo() {
        val cache = dirBytes(cacheDir)
        var upd = 0L
        try {
            val fs = cacheDir.listFiles()
            if (fs != null) for (f in fs) if (f.name.startsWith("update")) upd += f.length()
        } catch (ignored: Throwable) { }
        val push = dirBytes(File(cacheDir, "push"))
        val backup = try {
            dirBytes(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AppManagerTV/backup"))
        } catch (e: Throwable) { 0L }
        val appBytes = apps.sumOf { it.size }
        val total = Math.max(1L, storeTotal)
        val free = Math.max(0L, storeFree)
        val used = Math.max(0L, total - free)
        val appsPart = Math.min(appBytes, used)
        val other = Math.max(0L, used - appsPart)

        val box = FrameLayout(this)
        box.setBackgroundColor(tint(t.bgBottom, 0xF2))
        box.isClickable = true
        val card = panel()
        card.setPadding(s(28f), s(22f), s(28f), s(22f))
        card.addView(label("儲存空間", 25f, t.textPrimary, true))
        card.addView(vSpace(10f))

        val body = LinearLayout(this)
        body.orientation = LinearLayout.HORIZONTAL

        val ringBox = FrameLayout(this)
        val ring = RingView(
            this,
            floatArrayOf(appsPart.toFloat() / total, other.toFloat() / total, free.toFloat() / total),
            intArrayOf(t.accent, tint(t.accent2, 0xCC), tint(t.textDim, 0x33)),
            Ui.readableSize(free),
            "可用",
            s(26f).toFloat(),
            t.textPrimary,
            t.textDim
        )
        ringBox.addView(ring, FrameLayout.LayoutParams(s(210f), s(210f)))
        body.addView(ringBox, LinearLayout.LayoutParams(s(220f), s(220f)))

        val legend = LinearLayout(this)
        legend.orientation = LinearLayout.VERTICAL
        legend.setPadding(s(18f), s(6f), 0, 0)
        legend.addView(legendLine(t.accent, "應用程式", Ui.readableSize(appsPart) + " · " + pct(appsPart, total)))
        legend.addView(legendLine(tint(t.accent2, 0xCC), "其他已用", Ui.readableSize(other) + " · " + pct(other, total)))
        legend.addView(legendLine(tint(t.textDim, 0x33), "剩餘", Ui.readableSize(free) + " · " + pct(free, total)))
        legend.addView(vSpace(12f))
        legend.addView(label("共 " + Ui.readableSize(total) + " · 已用 " + Ui.readableSize(used), 16f, t.textSecondary))
        legend.addView(vSpace(6f))
        legend.addView(label("本應用快取 " + Ui.readableSize(cache) + " · 更新暫存 " + (if (upd > 0) Ui.readableSize(upd) else "無"), 15f, t.textDim))
        legend.addView(label("上傳殘留 " + Ui.readableSize(push) + " · APK 備份 " + (if (backup > 0) Ui.readableSize(backup) else "無"), 15f, t.textDim))
        body.addView(legend, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        card.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, s(214f)))

        card.addView(vSpace(10f))
        card.addView(hLine())
        card.addView(label("佔用最大的 " + Math.min(8, apps.size) + " 個應用（APK 本體）", 16f, t.textDim))
        card.addView(vSpace(6f))
        val top = LinearLayout(this)
        top.orientation = LinearLayout.VERTICAL
        var i = 0
        for (e in apps.sortedByDescending { it.size }.take(8)) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val nm = label(e.label, 16f, t.textPrimary)
            nm.maxLines = 1
            nm.ellipsize = android.text.TextUtils.TruncateAt.END
            row.addView(nm, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            row.addView(label(Ui.readableSize(e.size), 16f, t.textSecondary, true))
            top.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(30f)).apply { if (i > 0) topMargin = s(2f) })
            i++
        }
        card.addView(top)
        card.addView(vSpace(10f))

        // v9.9.39：加「空間分析」入口，順手由儲存空間面板跳至深入掃描
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        val bAna = button("空間分析", 19f)
        bAna.setOnClickListener { act("空間分析") { showStorageAnalyzer() } }
        bar.addView(bAna, LinearLayout.LayoutParams(0, s(48f), 1f))
        val close = button("關閉", 19f, true)
        close.setOnClickListener { act("關閉") { closeOverlay() } }
        bar.addView(close, LinearLayout.LayoutParams(0, s(48f), 1f).apply { leftMargin = s(12f) })
        card.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, s(48f)))

        box.addView(card, FrameLayout.LayoutParams(s(880f), WRAP_CONTENT).apply { gravity = Gravity.CENTER })
        showLayer(box, "info")
        close.requestFocus()
    }

    private fun pct(part: Long, total: Long): String {
        val p = if (total <= 0) 0 else Math.round(part * 1000.0 / total) / 10.0
        return p.toString() + "%"
    }

    private fun legendLine(color: Int, name: String, value: String): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val dot = View(this)
        dot.setBackgroundDrawable(Shapes.roundRect(this, color, 5f, 0, 0f))
        row.addView(dot, LinearLayout.LayoutParams(s(12f), s(12f)))
        val nm = label(name, 16f, t.textPrimary, true)
        row.addView(nm, LinearLayout.LayoutParams(s(88f), WRAP_CONTENT).apply { leftMargin = s(8f) })
        val v = label(value, 15f, t.textSecondary)
        v.maxLines = 1
        v.ellipsize = android.text.TextUtils.TruncateAt.END
        row.addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, s(30f))
        return row
    }

    // ------------------------------------------------------------------ 儲存空間分析（v9.9.39）

    /** 一個掃描到的檔案（大檔案／重複安裝包共用）。 */
    private class SpaceItem(val path: String, val size: Long) {
        val name: String get() = path.substringAfterLast('/')
    }

    /** 一次空間掃描的結果。 */
    private class SpaceReport {
        var root: String = ""
        var files = 0
        var dirs = 0
        var bytes = 0L
        var truncated = false
        var tookMs = 0L
        var error: String? = null
        val big = ArrayList<SpaceItem>()
        val emptyDirs = ArrayList<String>()
        var emptyTotal = 0
        val dupGroups = ArrayList<ArrayList<SpaceItem>>()
        var dupReclaim = 0L
    }

    /**
     * v9.9.39：深入掃描共用儲存空間（外部儲存根目錄），一次過收集三類資料：
     *
     * 1. 大檔案 Top 20（≥ 5 MB，按大小排序）；
     * 2. 空資料夾（一個檔都沒有的資料夾，最多記 40 個路徑、總數照計）；
     * 3. 重複安裝包（先按檔案大小分組，再計 CRC32 核實內容確實一樣，列出可省空間）。
     *
     * 全部只讀，不會刪任何項目。掃描有上限（22 萬個目錄項），到頂就停並標記 truncated，
     * 免得低階盒子掃半日都沒有反應；逐個目錄 try／catch，個別目錄無法讀取不會拖死全個掃描。
     */
    private fun scanSpace(): SpaceReport {
        val rep = SpaceReport()
        val t0 = System.currentTimeMillis()
        val root = try { Environment.getExternalStorageDirectory() } catch (e: Throwable) { null }
        if (root == null || !root.exists()) {
            rep.error = "無法存取外部儲存空間"
            return rep
        }
        rep.root = root.absolutePath
        val bigAll = ArrayList<SpaceItem>()
        val apkBySize = HashMap<Long, ArrayList<File>>()
        val stack = java.util.ArrayDeque<Pair<File, Int>>()
        stack.addLast(Pair(root, 0))
        var visited = 0
        val cap = 220_000
        while (!stack.isEmpty()) {
            if (visited > cap) { rep.truncated = true; break }
            val cur = stack.removeLast()
            val dir = cur.first
            val depth = cur.second
            val kids = try { dir.listFiles() } catch (e: Throwable) { null } ?: continue
            visited += kids.size
            rep.dirs++
            if (kids.isEmpty()) {
                if (dir.absolutePath != rep.root) {
                    rep.emptyTotal++
                    if (rep.emptyDirs.size < 40) rep.emptyDirs.add(dir.absolutePath)
                }
                continue
            }
            for (f in kids) {
                if (f.isDirectory) {
                    if (depth < 14) stack.addLast(Pair(f, depth + 1))
                    continue
                }
                if (!f.isFile) continue
                val sz = try { f.length() } catch (e: Throwable) { 0L }
                rep.files++
                rep.bytes += sz
                if (sz >= 5L * 1024L * 1024L) bigAll.add(SpaceItem(f.absolutePath, sz))
                if (sz >= 1024L * 1024L && f.name.lowercase(Locale.ROOT).endsWith(".apk")) {
                    val l = apkBySize[sz] ?: ArrayList<File>().also { apkBySize[sz] = it }
                    if (l.size < 12) l.add(f)
                }
            }
        }
        bigAll.sortByDescending { it.size }
        rep.big.addAll(bigAll.take(20))
        // 重複安裝包：同大小的先抽 CRC32 核實，避免「同大小但不同內容」誤判成重複
        for ((_, files) in apkBySize) {
            if (files.size < 2) continue
            val byCrc = HashMap<Long, ArrayList<SpaceItem>>()
            for (f in files) {
                val crc = crc32Of(f) ?: continue
                val l = byCrc[crc] ?: ArrayList<SpaceItem>().also { byCrc[crc] = it }
                l.add(SpaceItem(f.absolutePath, f.length()))
            }
            for ((_, g) in byCrc) {
                if (g.size < 2) continue
                rep.dupGroups.add(g)
                rep.dupReclaim += g[0].size * (g.size - 1)
            }
        }
        rep.dupGroups.sortByDescending { it[0].size * (it.size - 1) }
        rep.tookMs = System.currentTimeMillis() - t0
        return rep
    }

    /** 串流計 CRC32（大檔不會整個讀入記憶體）；無法讀取就回 null。 */
    private fun crc32Of(f: File): Long? {
        var input: java.io.InputStream? = null
        return try {
            val crc = java.util.zip.CRC32()
            input = java.io.BufferedInputStream(f.inputStream(), 64 * 1024)
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = try { input.read(buf) } catch (e: Throwable) { -1 }
                if (n < 0) break
                if (n > 0) crc.update(buf, 0, n)
            }
            crc.value
        } catch (e: Throwable) {
            null
        } finally {
            try { input?.close() } catch (ignored: Throwable) { }
        }
    }

    private fun showStorageAnalyzer() {
        // v9.9.42：每次開啟都由乾淨狀態開始，勾選與上次掃描結果不會殘留
        spaceSelected.clear()
        spaceReport = null
        spaceBtnClean = null
        spaceSelInfo = null
        spaceDupToggle = null
        spaceCleaned = false
        // v9.9.67：改為與主介面、設定頁、APK 管理一致的極光玻璃全頁版面（左 25% 摘要／右 75% 清單），
        // 不再用 980×760 的深色實心置中面板。
        val ov = FrameLayout(this)
        ov.setBackgroundDrawable(Shapes.screenBg(this, t))
        ov.isClickable = true

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(s(50f), s(26f), s(50f), s(22f))
        col.addView(
            brandTopBar(
                "儲存空間分析 · v${appVersionName()}",
                "儲存空間分析",
                "方向鍵選擇 · 確定鍵勾選 · 返回鍵關閉",
                196f
            ),
            LinearLayout.LayoutParams(MATCH_PARENT, s(76f))
        )
        col.addView(vSpace(8f))
        col.addView(hLine())
        col.addView(vSpace(14f))

        val content = LinearLayout(this)
        content.orientation = LinearLayout.HORIZONTAL

        // ------------------------------------------------ 左：掃描摘要
        val sideCol = LinearLayout(this)
        sideCol.orientation = LinearLayout.VERTICAL
        val sidePanel = panel()
        val sideHead = LinearLayout(this)
        sideHead.orientation = LinearLayout.HORIZONTAL
        sideHead.gravity = Gravity.CENTER_VERTICAL
        val sideBox = FrameLayout(this)
        sideBox.setBackgroundDrawable(Shapes.logoChip(this, t))
        sideBox.addView(icon(R.drawable.ic_t_backup, 28f, t.accent),
            FrameLayout.LayoutParams(s(28f), s(28f), Gravity.CENTER))
        sideHead.addView(sideBox, LinearLayout.LayoutParams(s(54f), s(54f)))
        val sideTexts = LinearLayout(this)
        sideTexts.orientation = LinearLayout.VERTICAL
        sideTexts.setPadding(s(14f), 0, 0, 0)
        sideTexts.addView(label("儲存空間分析", 23f, t.textPrimary, true))
        sideTexts.addView(label("共用儲存空間", 15f, t.textDim))
        sideHead.addView(sideTexts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        sidePanel.addView(sideHead)
        sidePanel.addView(vSpace(14f))
        sidePanel.addView(hLine())
        sidePanel.addView(vSpace(12f))
        val sub = label("準備掃描…", 15f, t.textSecondary)
        sub.maxLines = 6
        sub.ellipsize = android.text.TextUtils.TruncateAt.END
        spaceSub = sub
        sidePanel.addView(sub, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        sidePanel.addView(vSpace(14f))
        sidePanel.addView(label("掃描範圍", 16f, t.textDim))
        sidePanel.addView(label("· 大檔案（5 MB 以上）\n· 空資料夾\n· 重複安裝包", 15.5f, t.textSecondary),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(6f) })
        sideCol.addView(sidePanel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        sideCol.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val sideFoot = LinearLayout(this)
        sideFoot.orientation = LinearLayout.VERTICAL
        sideFoot.setBackgroundDrawable(Shapes.innerCard(this, t))
        sideFoot.setPadding(s(16f), s(12f), s(16f), s(12f))
        sideFoot.addView(label("方向鍵移動焦點\n確定鍵勾選項目 · 返回鍵關閉", 13.5f, t.textSecondary))
        sideCol.addView(sideFoot, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // ------------------------------------------------ 右：清單與操作
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        val eyebrowRow = LinearLayout(this)
        eyebrowRow.orientation = LinearLayout.HORIZONTAL
        eyebrowRow.gravity = Gravity.CENTER_VERTICAL
        val eyebrowBar = View(this)
        eyebrowBar.setBackgroundDrawable(Shapes.accentBlock(this, t, 2f))
        eyebrowRow.addView(eyebrowBar, LinearLayout.LayoutParams(s(18f), s(2.5f)).apply { rightMargin = s(8f) })
        val eyebrow = label("APP MANAGER TV", 13f, t.accent, true)
        try { eyebrow.letterSpacing = 0.16f } catch (ignored: Throwable) { }
        eyebrowRow.addView(eyebrow)
        body.addView(eyebrowRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        body.addView(heroLabel("儲存空間分析", 36f),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(5f) })
        body.addView(label("排除已勾選項目後一次清理，刪除前會再次確認。", 15f, t.textSecondary),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(5f) })
        body.addView(vSpace(12f))
        body.addView(hLine())
        body.addView(vSpace(14f))

        // 未開「所有檔案存取」時的提示列（同清理頁一致）
        val permBar = LinearLayout(this)
        permBar.orientation = LinearLayout.HORIZONTAL
        permBar.gravity = Gravity.CENTER_VERTICAL
        permBar.setBackgroundDrawable(Shapes.roundRect(this, tint(t.accent, 0x1A), 14f, tint(t.accent, 0x66), 1f))
        permBar.setPadding(s(16f), s(6f), s(16f), s(6f))
        permBar.addView(label("未開啟「所有檔案存取」，無法掃描安裝包與卸載殘留", 15f, t.textPrimary))
        permBar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val bPerm = button("開啟權限", 15f)
        bPerm.setOnClickListener { act("權限") { gotoAllFilesSettings() } }
        permBar.addView(bPerm, LinearLayout.LayoutParams(s(112f), s(34f)))
        permBar.visibility = if (needsAllFiles()) View.VISIBLE else View.GONE
        spacePermBar = permBar
        body.addView(permBar, LinearLayout.LayoutParams(MATCH_PARENT, s(42f)).apply { bottomMargin = s(10f) })

        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.isFocusable = false
        sv.isFocusableInTouchMode = false
        val host = LinearLayout(this)
        host.orientation = LinearLayout.VERTICAL
        sv.addView(host, ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        spaceHost = host
        body.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // v9.9.43：勾選即時顯示已選數與可釋放空間
        val selInfo = label("", 15f, t.accent, true)
        selInfo.gravity = Gravity.END
        selInfo.maxLines = 1
        selInfo.ellipsize = android.text.TextUtils.TruncateAt.END
        selInfo.visibility = View.INVISIBLE
        spaceSelInfo = selInfo
        body.addView(selInfo, LinearLayout.LayoutParams(MATCH_PARENT, s(24f)).apply { topMargin = s(6f) })

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        val bScan = button("重新掃描", 18f)
        bScan.setOnClickListener { act("重新掃描") { spaceSelected.clear(); updateSpaceCleanBtn(); startSpaceScan() } }
        bar.addView(bScan, LinearLayout.LayoutParams(0, s(52f), 1f))
        // v9.9.47：把掃描結果匯出成 txt（存去 Downloads/AppManagerTV，可用「手機領取」下載）
        val bExport = button("匯出報告", 18f)
        bExport.setOnClickListener { act("匯出報告") { exportSpaceReport() } }
        bar.addView(bExport, LinearLayout.LayoutParams(0, s(52f), 1f).apply { leftMargin = s(12f) })
        // v9.9.42：勾選大檔案／空資料夾／重複安裝包之後可以真正清理
        val bClean = button("清理所選", 18f, true)
        bClean.setOnClickListener { act("清理所選") { confirmSpaceClean() } }
        spaceBtnClean = bClean
        bar.addView(bClean, LinearLayout.LayoutParams(0, s(52f), 1f).apply { leftMargin = s(12f) })
        val bClose = button("關閉", 18f)
        bClose.setOnClickListener {
            act("關閉") {
                spaceSelected.clear()
                spaceReport = null
                spaceBtnClean = null
                spaceSelInfo = null
                spaceDupToggle = null
                spaceCleaned = false
                closeOverlay()
            }
        }
        bar.addView(bClose, LinearLayout.LayoutParams(0, s(52f), 1f).apply { leftMargin = s(12f) })
        body.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, s(52f)).apply { topMargin = s(12f) })

        content.addView(sideCol, LinearLayout.LayoutParams(0, MATCH_PARENT, 25f))
        content.addView(body, LinearLayout.LayoutParams(0, MATCH_PARENT, 75f).apply { leftMargin = s(18f) })
        col.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        ov.addView(col, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        showLayer(ov, "space")
        bScan.requestFocus()
        startSpaceScan()
    }

    /** v9.9.47：把儲存空間分析結果寫成 txt（Downloads/AppManagerTV/storage-report-<時間>.txt）。 */
    private fun exportSpaceReport() {
        val rep = spaceReport
        if (rep == null) { toast("尚未完成掃描"); return }
        val rootPrefix = rep.root.trimEnd('/') + "/"
        fun rel(p: String): String = if (p.startsWith(rootPrefix)) p.substring(rootPrefix.length) else p
        val en = isEnglish()
        val sb = StringBuilder()
        sb.append(if (en) "App Manager TV · Storage analysis report\n" else "應用管家 TV · 儲存空間分析報告\n")
        sb.append(if (en) "Time: " else "時間：").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())).append('\n')
        sb.append(if (en) "Root: " else "掃描根目錄：").append(rep.root).append('\n')
        sb.append(if (en) "Scanned " else "已掃描 ").append(rep.files)
            .append(if (en) " files · " else " 個檔案 · ").append(Ui.readableSize(rep.bytes))
            .append(if (en) " · took " else " · 用時 ")
            .append(String.format(Locale.ROOT, "%.1f", rep.tookMs / 1000.0))
            .append(if (en) " s\n" else " 秒\n")
        if (rep.truncated) sb.append(if (en) "Scan limit reached; results may be partial.\n" else "已達掃描上限，僅列出部份結果。\n")
        sb.append('\n')
        sb.append(if (en) "== Large files (top 20, 5 MB or larger) ==\n" else "== 大檔案 Top 20（5 MB 以上）==\n")
        if (rep.big.isEmpty()) sb.append(if (en) "(none)\n" else "（無）\n")
        else for (it in rep.big) sb.append(Ui.readableSize(it.size)).append("  ").append(rel(it.path)).append('\n')
        sb.append('\n')
        sb.append(if (en) "== Empty folders (" else "== 空資料夾（").append(rep.emptyTotal)
            .append(if (en) ") ==\n" else " 個）==\n")
        if (rep.emptyDirs.isEmpty()) sb.append(if (en) "(none)\n" else "（無）\n")
        else for (p in rep.emptyDirs) sb.append(rel(p)).append('\n')
        sb.append('\n')
        sb.append(if (en) "== Duplicate installers (" else "== 重複安裝包（").append(rep.dupGroups.size)
            .append(if (en) " groups) ==\n" else " 組）==\n")
        if (rep.dupGroups.isEmpty()) sb.append(if (en) "(none)\n" else "（無）\n")
        else {
            sb.append(if (en) "Reclaimable: " else "可省：").append(Ui.readableSize(rep.dupReclaim)).append('\n')
            for (g in rep.dupGroups) {
                sb.append('\n').append(g[0].name).append(" × ").append(g.size)
                    .append(if (en) " · keeps the first, " else " · 保留第一份，其餘 ").append(g.size - 1)
                    .append(if (en) " copy/copies reclaimable\n" else " 份可刪\n")
                for (it in g) sb.append("  ").append(Ui.readableSize(it.size)).append("  ").append(rel(it.path)).append('\n')
            }
        }
        val body = sb.toString()
        val name = "storage-report-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        val ctx = this@DemoShell
        Thread({
            val saved = try { SettingsBackup.exportText(ctx, name, body, "text/plain") } catch (e: Throwable) { null }
            ui {
                if (saved != null) {
                    toast(if (en) "Report saved: Downloads/AppManagerTV/$name" else "報告已儲存：Downloads/AppManagerTV/$name")
                    try { InstallLog.add(ctx, "space", "匯出空間報告 $name") } catch (ignored: Throwable) { }
                } else {
                    toast(if (en) "Export failed" else "匯出失敗")
                }
            }
        }, "space-export").start()
    }

    /** v9.9.42：空間分析面板的列表行：左邊勾選方塊＋名＋路徑、右邊大小；可聚焦，按確定鍵切換勾選。 */

    private fun spaceSelectRow(key: String, title: String, subline: String, right: String, subLines: Int = 1): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(s(16f), s(8f), s(16f), s(8f))
        row.isFocusable = true
        row.isClickable = true
        row.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS

        val chip = View(this)
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val nm = label(title, 17f, t.textPrimary, true)
        nm.maxLines = 1
        nm.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(nm, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val sub = label(subline, 13f, t.textDim)
        sub.maxLines = subLines
        sub.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        texts.addView(sub, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val rv = label(right, 17f, t.textSecondary, true)
        rv.maxLines = 1

        fun paint() {
            val on = spaceSelected.contains(key)
            // 勾選方塊同清理頁一致：實心＝已選、空心＝未選，用形狀畫不依賴字型
            chip.setBackgroundDrawable(
                if (on) Shapes.accentBlock(this, t, 8f)
                else Shapes.roundRect(this, 0x00000000, 8f, 0x5AFFFFFF, 2f)
            )
            row.setBackgroundDrawable(Shapes.cardState(this, t, on))
            nm.setTextColor(t.textPrimary)
            rv.setTextColor(if (on) t.accent else t.textSecondary)
        }
        paint()
        row.setOnFocusChangeListener { v, has ->
            v.animate().scaleX(if (has) 1.02f else 1f).scaleY(if (has) 1.02f else 1f)
                .setDuration(110).start()
        }

        row.addView(chip, LinearLayout.LayoutParams(s(24f), s(24f)))
        texts.setPadding(s(14f), 0, s(12f), 0)
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(rv, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = s(12f) })

        var lastFlip = 0L
        row.setOnClickListener {
            val now = System.currentTimeMillis()
            if (now - lastFlip < 200L) return@setOnClickListener
            lastFlip = now
            if (!spaceSelected.remove(key)) spaceSelected.add(key)
            paint()
            updateSpaceCleanBtn()
        }
        return row
    }

    /** v9.9.43：依勾選項目計算可釋放空間（大檔案全額、重複組保留第一份只計其餘副本、空資料夾 0 B）。 */
    private fun spaceReclaimOfSelection(): Long {
        val rep = spaceReport ?: return 0L
        var sum = 0L
        for (it in rep.big) if (spaceSelected.contains("B:" + it.path)) sum += it.size
        for (g in rep.dupGroups) {
            if (g.isNotEmpty() && spaceSelected.contains("D:" + g[0].path)) sum += g[0].size * (g.size - 1)
        }
        return sum
    }

    /** v9.9.42：更新「清理所選」按鈕上的已選數目；v9.9.43：同步顯示已選數與可釋放空間。 */
    private fun updateSpaceCleanBtn() {
        val n = spaceSelected.size
        spaceBtnClean?.text = if (n > 0) "清理所選（$n）" else "清理所選"
        val info = spaceSelInfo ?: return
        if (n > 0) {
            val rec = spaceReclaimOfSelection()
            val en = isEnglish()
            info.text = when {
                rec <= 0L -> if (en) "Selected $n" else "已選 $n 項"
                en -> "Selected $n · reclaimable ${Ui.readableSize(rec)}"
                else -> "已選 $n 項 · 可釋放 ${Ui.readableSize(rec)}"
            }
            info.visibility = View.VISIBLE
        } else {
            info.text = ""
            info.visibility = View.INVISIBLE
        }
    }

    /** v9.9.42：核對勾選項目、顯示確認框，確認後交背景執行緒刪除再自動重掃。 */
    private fun confirmSpaceClean() {
        val rep = spaceReport
        if (rep == null) { toast("尚未完成掃描"); return }
        val files = ArrayList<File>()
        val dirs = ArrayList<File>()
        var reclaim = 0L
        val lines = ArrayList<String>()
        val rootPrefix = rep.root.trimEnd('/') + "/"
        fun rel(p: String): String = if (p.startsWith(rootPrefix)) p.substring(rootPrefix.length) else p
        fun addFile(f: File, size: Long) {
            if (!files.contains(f)) { files.add(f); reclaim += size }
        }
        if (spaceSelected.isNotEmpty()) {
            for (it in rep.big) {
                if (!spaceSelected.contains("B:" + it.path)) continue
                val f = File(it.path)
                if (f.exists() && f.isFile) { addFile(f, it.size); lines.add("刪除檔案：${rel(it.path)}（${Ui.readableSize(it.size)}）") }
            }
            for (p in rep.emptyDirs) {
                if (!spaceSelected.contains("E:" + p)) continue
                val d = File(p)
                if (d.exists() && d.isDirectory) { if (!dirs.contains(d)) dirs.add(d); lines.add("刪除空資料夾：${rel(p)}") }
            }
            for (g in rep.dupGroups) {
                if (g.isEmpty() || !spaceSelected.contains("D:" + g[0].path)) continue
                // 保留第一份，其餘重複副本刪除
                for (k in 1 until g.size) {
                    val f = File(g[k].path)
                    if (f.exists() && f.isFile) { addFile(f, g[k].size); lines.add("刪除重複副本：${rel(g[k].path)}（${Ui.readableSize(g[k].size)}）") }
                }
            }
        }
        if (files.isEmpty() && dirs.isEmpty()) {
            toast(if (spaceSelected.isEmpty()) "請先勾選要清理的項目" else "所選項目已不存在，請重新掃描")
            return
        }
        val shown = if (lines.size > 6) lines.take(6).joinToString("\n") + "\n…另有 ${lines.size - 6} 項" else lines.joinToString("\n")
        val msg = "會永久刪除以下 ${files.size + dirs.size} 項，刪除後無法復原：\n\n$shown\n\n合計可釋放約 ${Ui.readableSize(reclaim)}。"
        appDialog(
            "清理所選項目",
            msg,
            listOf(
                "清理" to { runSpaceClean(files, dirs) },
                "取消" to { }
            ),
            tall = lines.size > 6
        )
    }

    private fun runSpaceClean(files: List<File>, dirs: List<File>) {
        toast("正在清理…")
        Thread({
            var okFiles = 0
            var okDirs = 0
            var fail = 0
            var freed = 0L
            val gone = HashSet<String>()
            for (f in files) {
                try {
                    val sz = if (f.exists()) f.length() else 0L
                    if (f.exists() && f.isFile && f.delete()) { okFiles++; freed += sz; gone.add(f.absolutePath) } else if (f.exists()) fail++
                } catch (e: Throwable) { fail++ }
            }
            for (d in dirs) {
                try {
                    val kids = d.listFiles()
                    if (kids != null && kids.isEmpty() && d.delete()) { okDirs++; gone.add(d.absolutePath) } else if (d.exists()) fail++
                } catch (e: Throwable) { fail++ }
            }
            addFreedStat(freed)
            val spaceTotalNote = if (isEnglish()) " · total freed ${Ui.readableSize(freedTotal())}" else " · 累計已釋放 ${Ui.readableSize(freedTotal())}"
            val msg = "已刪除 $okFiles 個檔案、$okDirs 個空資料夾，釋放 ${Ui.readableSize(freed)}" + (if (fail > 0) "；$fail 項刪除失敗（可能沒有權限）" else "") + spaceTotalNote
            try { InstallLog.add(this, "space", "儲存空間清理：$msg") } catch (ignored: Throwable) { }
            runOnUiThread {
                toast(msg)
                presentSpaceCleanResult(spaceReport, gone, okFiles, okDirs, freed)
            }
        }, "space-clean").start()
    }

    /** v9.9.43：清理完成後直接在現有報告上移除已刪項目再重畫，不再全盤重掃；要重掃可按「重新掃描」。 */
    private fun presentSpaceCleanResult(rep: SpaceReport?, gone: Set<String>, okFiles: Int, okDirs: Int, freed: Long) {
        spaceSelected.clear()
        if (overlayKind != "space" || rep == null || gone.isEmpty()) {
            updateSpaceCleanBtn()
            if (overlayKind == "space" && rep != null) renderSpace(rep)
            return
        }
        rep.big.removeAll { gone.contains(it.path) }
        rep.emptyDirs.removeAll { gone.contains(it) }
        rep.emptyTotal = (rep.emptyTotal - okDirs).coerceAtLeast(rep.emptyDirs.size)
        val iter = rep.dupGroups.iterator()
        var newReclaim = 0L
        while (iter.hasNext()) {
            val grp = iter.next()
            grp.removeAll { gone.contains(it.path) }
            if (grp.size < 2) iter.remove()
            else newReclaim += grp[0].size * (grp.size - 1)
        }
        rep.dupReclaim = newReclaim
        rep.bytes = (rep.bytes - freed).coerceAtLeast(0L)
        rep.files = (rep.files - okFiles).coerceAtLeast(0)
        rep.dirs = (rep.dirs - okDirs).coerceAtLeast(0)
        renderSpace(rep, cleaned = true)
    }
    private fun renderSpace(rep: SpaceReport, cleaned: Boolean = false) {
        val host = spaceHost ?: return
        spaceReport = rep
        spaceCleaned = cleaned
        // v9.9.45：重新掃描後清除已經不存在的勾選鍵，免得「清理所選（N）」個數同實際可刪項目對不上
        val validKeys = HashSet<String>()
        for (it in rep.big) validKeys.add("B:" + it.path)
        for (p in rep.emptyDirs) validKeys.add("E:$p")
        for (g in rep.dupGroups) if (g.isNotEmpty()) validKeys.add("D:" + g[0].path)
        spaceSelected.retainAll(validKeys)
        val prev = currentFocus
        val lost = prev == null || isInside(prev, host) || !prev.isShown
        host.removeAllViews()
        val rootPrefix = rep.root.trimEnd('/') + "/"
        fun rel(p: String): String = if (p.startsWith(rootPrefix)) p.substring(rootPrefix.length) else p

        val sec = String.format(Locale.ROOT, "%.1f", rep.tookMs / 1000.0)
        var subText = "已掃描 ${rep.files} 個檔案 · ${Ui.readableSize(rep.bytes)} · 用時 $sec 秒"
        if (rep.truncated) subText += if (isEnglish()) " · scan limit reached, results may be partial" else " · 已達掃描上限，僅列出部份結果"
        if (cleaned) subText += if (isEnglish()) " · selected items cleaned" else " · 已清理所選項目"
        spaceSub?.text = subText

        var firstRow: View? = null
        fun add(v: View, top: Float = 0f) {
            host.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(top) })
            if (firstRow == null && v.isFocusable) firstRow = v
        }
        fun header(text: String, note: String = "") {
            val h = label(text, 18f, t.accent, true)
            host.addView(h, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(14f) })
            if (note.isNotEmpty()) {
                host.addView(label(note, 14f, t.textDim), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(2f) })
            }
        }
        fun none(text: String) {
            val v = label(text, 16f, t.textDim)
            v.setPadding(s(16f), s(10f), s(16f), s(10f))
            add(v, 6f)
        }

        // 1) 大檔案 Top 20（v9.9.50：段標題右邊加「全選大檔案」快捷鍵）
        val bigHead = LinearLayout(this)
        bigHead.orientation = LinearLayout.HORIZONTAL
        bigHead.gravity = Gravity.CENTER_VERTICAL
        bigHead.addView(label("大檔案 Top 20", 18f, t.accent, true),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        spaceBigToggle = null
        if (rep.big.isNotEmpty()) {
            val allBig = rep.big.all { spaceSelected.contains("B:" + it.path) }
            val bb = button(if (allBig) "取消全選" else "全選大檔案", 14f)
            bb.setPadding(s(14f), 0, s(14f), 0)
            bb.setOnClickListener {
                act("全選大檔案") {
                    val cur = spaceReport ?: return@act
                    val keys = cur.big.map { "B:" + it.path }
                    val on = keys.all { spaceSelected.contains(it) }
                    if (on) for (k in keys) spaceSelected.remove(k) else for (k in keys) spaceSelected.add(k)
                    renderSpace(cur, spaceCleaned)
                    host.post { spaceBigToggle?.requestFocus() }
                }
            }
            spaceBigToggle = bb
            bigHead.addView(bb, LinearLayout.LayoutParams(WRAP_CONTENT, s(32f)).apply { leftMargin = s(10f) })
        }
        host.addView(bigHead, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(14f) })
        host.addView(label("只列出 5 MB 以上的檔案", 14f, t.textDim), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(2f) })
        if (rep.big.isEmpty()) none("未發現 5 MB 以上的大檔案")
        else for (it in rep.big) {
            add(spaceSelectRow("B:" + it.path, it.name, rel(it.path), Ui.readableSize(it.size)), 6f)
        }


        // 2) 空資料夾（v9.9.48：段標題右邊加「全選空資料夾」快捷鍵）
        val emptyHead = LinearLayout(this)
        emptyHead.orientation = LinearLayout.HORIZONTAL
        emptyHead.gravity = Gravity.CENTER_VERTICAL
        emptyHead.addView(label("空資料夾 · ${rep.emptyTotal}", 18f, t.accent, true),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        spaceEmptyToggle = null
        if (rep.emptyDirs.isNotEmpty()) {
            val allEmpty = rep.emptyDirs.all { spaceSelected.contains("E:$it") }
            val eb = button(if (allEmpty) "取消全選" else "全選空資料夾", 14f)
            eb.setPadding(s(14f), 0, s(14f), 0)
            eb.setOnClickListener {
                act("全選空資料夾") {
                    val cur = spaceReport ?: return@act
                    val keys = cur.emptyDirs.map { "E:$it" }
                    val on = keys.all { spaceSelected.contains(it) }
                    if (on) for (k in keys) spaceSelected.remove(k) else for (k in keys) spaceSelected.add(k)
                    renderSpace(cur, spaceCleaned)
                    host.post { spaceEmptyToggle?.requestFocus() }
                }
            }
            spaceEmptyToggle = eb
            emptyHead.addView(eb, LinearLayout.LayoutParams(WRAP_CONTENT, s(32f)).apply { leftMargin = s(10f) })
        }
        host.addView(emptyHead, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(14f) })
        if (rep.emptyDirs.isEmpty()) none("未發現空資料夾")
        else for (p in rep.emptyDirs) {
            val nm = p.substringAfterLast('/')
            add(spaceSelectRow("E:$p", nm, rel(p), ""), 6f)
        }


        // 3) 重複安裝包（v9.9.45：段標題右邊加「全選重複副本」快捷鍵）
        val dupHead = LinearLayout(this)
        dupHead.orientation = LinearLayout.HORIZONTAL
        dupHead.gravity = Gravity.CENTER_VERTICAL
        dupHead.addView(label("重複安裝包 · ${rep.dupGroups.size}", 18f, t.accent, true),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        spaceDupToggle = null
        if (rep.dupGroups.isNotEmpty()) {
            val allOn = rep.dupGroups.all { it.isNotEmpty() && spaceSelected.contains("D:" + it[0].path) }
            val tb = button(if (allOn) "取消全選" else "全選重複副本", 14f)
            tb.setPadding(s(14f), 0, s(14f), 0)
            tb.setOnClickListener {
                act("全選重複副本") {
                    val cur = spaceReport ?: return@act
                    val keys = cur.dupGroups.filter { it.isNotEmpty() }.map { "D:" + it[0].path }
                    val on = keys.all { spaceSelected.contains(it) }
                    if (on) for (k in keys) spaceSelected.remove(k) else for (k in keys) spaceSelected.add(k)
                    renderSpace(cur, spaceCleaned)
                    host.post { spaceDupToggle?.requestFocus() }
                }
            }
            spaceDupToggle = tb
            dupHead.addView(tb, LinearLayout.LayoutParams(WRAP_CONTENT, s(32f)).apply { leftMargin = s(10f) })
        }
        host.addView(dupHead, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(14f) })
        if (rep.dupGroups.isNotEmpty()) {
            host.addView(label("可節省 ${Ui.readableSize(rep.dupReclaim)}", 14f, t.textDim),
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = s(2f) })
        }
        if (rep.dupGroups.isEmpty()) none("未發現重複安裝包")
        else for (g in rep.dupGroups) {
            val lines = g.joinToString("\n") { rel(it.path) }
            add(spaceSelectRow("D:" + g[0].path, g[0].name, lines, "可節省 " + Ui.readableSize(g[0].size * (g.size - 1)), g.size.coerceAtMost(4)), 6f)
        }
        updateSpaceCleanBtn()

        if (lost && firstRow != null) {
            val target = firstRow
            host.post { if (overlayKind == "space") target?.requestFocus() }
        }
    }

    private fun startSpaceScan() {
        val seq = ++spaceSeq
        spaceSub?.text = "正在掃描儲存空間…"
        spacePermBar?.visibility = if (needsAllFiles()) View.VISIBLE else View.GONE
        Thread({
            val rep = try { scanSpace() } catch (e: Throwable) {
                SpaceReport().also { it.error = e.message ?: e.javaClass.simpleName }
            }
            runOnUiThread {
                if (seq != spaceSeq || overlayKind != "space") return@runOnUiThread
                if (rep.error != null) {
                    spaceSub?.text = "掃描出錯：${rep.error}"
                    toast("掃描出錯：${rep.error}")
                } else {
                    renderSpace(rep)
                }
                spacePermBar?.visibility = if (needsAllFiles()) View.VISIBLE else View.GONE
            }
        }, "space-scan").start()
    }

    /** 自繪環形圖：三段比例 + 中心大字（不用第三方庫）。 */
    private class RingView(
        ctx: android.content.Context,
        private val parts: FloatArray,
        private val colors: IntArray,
        private val centerTop: String,
        private val centerSub: String,
        private val stroke: Float,
        private val textColor: Int,
        private val subColor: Int
    ) : View(ctx) {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: android.graphics.Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val r = Math.min(w, h) / 2f - stroke
            val cx = w / 2f
            val cy = h / 2f

            p.reset()
            p.isAntiAlias = true
            p.style = android.graphics.Paint.Style.STROKE
            p.strokeWidth = stroke
            p.color = 0x1A808080
            canvas.drawCircle(cx, cy, r, p)

            p.strokeCap = android.graphics.Paint.Cap.BUTT
            var start = -90f
            for (i in parts.indices) {
                val sweep = 360f * parts[i].coerceAtLeast(0f)
                if (sweep <= 0.3f) { start += sweep; continue }
                p.color = if (i < colors.size) colors[i] else 0x33808080
                canvas.drawArc(cx - r, cy - r, cx + r, cy + r, start, Math.max(0.5f, sweep - 1.5f), false, p)
                start += sweep
            }

            p.style = android.graphics.Paint.Style.FILL
            p.textAlign = android.graphics.Paint.Align.CENTER
            p.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            p.color = textColor
            p.textSize = stroke * 0.78f
            canvas.drawText(centerTop, cx, cy + stroke * 0.12f, p)
            p.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            p.color = subColor
            p.textSize = stroke * 0.46f
            canvas.drawText(centerSub, cx, cy + stroke * 0.72f, p)
        }
    }

    // ------------------------------------------------------------------ 更新

    private fun updateCacheText(): String {
        var bytes = 0L
        try {
            val fs = cacheDir.listFiles()
            if (fs != null) for (f in fs) if (f.name.startsWith("update")) bytes += f.length()
        } catch (ignored: Throwable) { }
        return Ui.readableSize(bytes)
    }

    private fun clearUpdateCache() {
        var n = 0
        try {
            val fs = cacheDir.listFiles()
            if (fs != null) for (f in fs) {
                if (f.name.startsWith("update") && f.isFile) { if (f.delete()) n++ }
            }
        } catch (ignored: Throwable) { }
        toast("已清除 $n 個更新快取檔（${updateCacheText()}）")
    }

    private fun checkUpdate() = checkUpdate(true)

    private fun checkUpdate(force: Boolean) {
        if (updBusy) { if (force) toast("更新檢查或下載仍在進行"); return }
        updBusy = true
        updCancel = false
        val showing = force
        if (force) {
            appDialog(
                "線上更新",
                "正在檢查 GitHub 最新版本…",
                listOf("取消" to { updCancel = true }),
                cancelable = false
            )
        }
        Thread({
            try {
                val rel = Updater.fetch(this, force)
                val cur = appVersionName()
                if (Updater.compareVersion(rel.version, cur) <= 0) {
                    ui { if (showing) dismissDialog(); updBusy = false; if (force) toast("已是最新版本 v$cur") }
                    return@Thread
                }
                if (!rel.hasApk()) {
                    ui { if (showing) dismissDialog(); updBusy = false; if (force) toast("最新版 v${rel.version} 未附帶 APK 資產") }
                    return@Thread
                }
                val r = rel
                ui {
                    if (showing) dismissDialog()
                    updBusy = false
                    if (force) showUpdateFound(r, cur) else {
                        toast("發現新版本 v${r.version} · 設定 → 線上更新")
                        try { InstallLog.add(this, "update", "自動檢查發現 v${r.version}") } catch (ignored: Throwable) { }
                    }
                }
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                ui {
                    if (showing) dismissDialog()
                    updBusy = false
                    if (force) toast("更新失敗：$msg")
                }
            }
        }, "update-check").start()
    }

    private fun showUpdateFound(rel: Updater.Release, cur: String) {
        val notes = Updater.cleanNotes(rel.notes)
        val body = "目前 v$cur  →  最新 v${rel.version}\n\n" +
            if (notes.isEmpty()) "（這個 release 沒有填說明）" else notes.take(1200)
        appDialog(
            "發現新版本 v${rel.version}",
            body,
            listOf(
                "下載並安裝" to { downloadAndInstall(rel) },
                "Release 頁" to { openReleasePage() },
                "稍後" to { }
            ),
            tall = true
        )
    }

    private fun openReleasePage() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/benchan5110/AppManagerTV/releases/latest")))
        } catch (e: Throwable) {
            toast("無法開啟瀏覽器")
        }
    }

    private fun downloadAndInstall(rel: Updater.Release) {
        if (updBusy) { toast("已經在下載"); return }
        updBusy = true
        updCancel = false
        appDialog(
            "下載 v${rel.version}",
            "開始下載…",
            listOf("取消" to { updCancel = true }),
            cancelable = false
        )
        Thread({
            try {
                val target = File(cacheDir, "update-${rel.version}.apk")
                if (target.exists()) target.delete()
                val started = System.currentTimeMillis()
                Updater.download(rel, target, { pct, done, total ->
                    val sec = Math.max(1L, (System.currentTimeMillis() - started) / 1000L)
                    val speed = done / sec
                    ui {
                        setDialogMessage(
                            (if (pct >= 0) "下載中 $pct%\n" else "下載中\n") +
                                "${Ui.readableSize(done)} / ${Ui.readableSize(total)}" +
                                "\n${Ui.readableSize(speed)}/s"
                        )
                    }
                }, { updCancel })
                Updater.checkZip(target)
                ui {
                    dismissDialog()
                    updBusy = false
                    toast("下載完成，交給系統安裝器")
                    installApkFile(target)
                }
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                val cancelled = updCancel
                ui {
                    dismissDialog()
                    updBusy = false
                    if (!cancelled) toast("下載失敗：$msg")
                }
            }
        }, "update-download").start()
    }

    // ------------------------------------------------------------------ 備份 / 診斷 / 說明

    private fun backupSettings() {
        Thread({
            val r = try { "已匯出：" + SettingsBackup.exportSettings(this) }
            catch (e: Throwable) { "匯出失敗：" + (e.message ?: e.javaClass.simpleName) }
            ui { toast(r) }
        }, "backup").start()
    }

    private fun pickSettingsFile() {
        try {
            val i = Intent(Intent.ACTION_GET_CONTENT)
            i.type = "application/json"
            i.addCategory(Intent.CATEGORY_OPENABLE)
            startActivityForResult(Intent.createChooser(i, "選擇設定備份"), REQ_RESTORE)
        } catch (e: Throwable) {
            toast("本裝置沒有檔案選擇器")
        }
    }

    private fun exportAppsCsv() {
        val copy = apps
        if (copy.isEmpty()) { toast("清單未載入，請稍後再試"); return }
        Thread({
            val r = try { "已匯出：" + SettingsBackup.exportAppsCsv(this, copy) }
            catch (e: Throwable) { "匯出失敗：" + (e.message ?: e.javaClass.simpleName) }
            ui { toast(r) }
        }, "csv").start()
    }

    private fun showDeviceInfo() {
        val sb = StringBuilder()
        sb.append("機型：").append(android.os.Build.MODEL ?: "—").append('\n')
        sb.append("品牌：").append(android.os.Build.MANUFACTURER ?: "—").append('\n')
        sb.append("系統：Android ").append(android.os.Build.VERSION.RELEASE)
            .append("（API ").append(android.os.Build.VERSION.SDK_INT).append("）\n")
        val dm = resources.displayMetrics
        sb.append("螢幕：").append(dm.widthPixels).append("×").append(dm.heightPixels)
            .append(" · ").append(dm.densityDpi).append(" dpi\n")
        sb.append("記憶體：可用 ").append(Ui.readableSize(memAvail)).append(" / 共 ").append(Ui.readableSize(memTotal)).append('\n')
        sb.append("儲存：剩 ").append(Ui.readableSize(storeFree)).append(" / 共 ").append(Ui.readableSize(storeTotal)).append('\n')
        sb.append("區域網絡：").append(localIp() ?: "未連網").append('\n')
        sb.append("已安裝應用：").append(apps.size).append(" 個（第三方 ")
            .append(apps.count { !it.system }).append("）\n")
        sb.append("預設桌面：").append(tvHome?.text ?: "—").append('\n')
        sb.append("套件：").append(packageName).append('\n')
        sb.append("版本：").append(appVersionName())
        if (lastProblem.isNotEmpty()) sb.append("\n最近問題：").append(lastProblem)

        // v9.9.13：補回舊版「一鍵匯出 txt」
        val body = sb.toString()
        val box = FrameLayout(this)
        box.setBackgroundColor(tint(t.bgBottom, 0xF2))
        box.isClickable = true
        val card = panel()
        card.setPadding(s(26f), s(22f), s(26f), s(22f))
        card.addView(label("設備診斷", 25f, t.textPrimary, true))
        card.addView(vSpace(12f))
        val sv = ScrollView(this)
        val tv = label(body, 16f, t.textSecondary)
        tv.setLineSpacing(s(5f).toFloat(), 1f)
        sv.addView(tv)
        card.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val bExp = button("匯出報告", 19f)
        bExp.setOnClickListener {
            act("匯出報告") {
                val ctx = this@DemoShell
                Thread {
                    val p = try {
                        "已匯出：" + SettingsBackup.exportText(
                            ctx, "device-report-" + System.currentTimeMillis() + ".txt", body, "text/plain")
                    } catch (e: Throwable) {
                        "匯出失敗：" + (e.message ?: e.javaClass.simpleName)
                    }
                    ui { toast(p) }
                }.start()
            }
        }
        val bClose = button("關閉", 19f, true)
        bClose.setOnClickListener { act("關閉") { closeOverlay() } }
        row.addView(bExp, LinearLayout.LayoutParams(0, s(48f), 1f))
        row.addView(bClose, LinearLayout.LayoutParams(0, s(48f), 1f).apply { leftMargin = s(10f) })
        card.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(48f)).apply { topMargin = s(12f) })

        box.addView(card, FrameLayout.LayoutParams(s(880f), s(660f)).apply { gravity = Gravity.CENTER })
        showLayer(box, "info")
        bClose.requestFocus()
    }

    private var selfCheckFail = -1

    private fun selfCheck() {
        val lines = ArrayList<String>()
        var fail = 0
        fun line(ok: Boolean, text: String) {
            if (!ok) fail++
            lines.add((if (ok) "✓ " else "✗ ") + text)
        }
        line(true, "介面版本 v${appVersionName()}")
        line(apps.isNotEmpty(), "已讀到 ${apps.size} 個可開啟應用" + (if (apps.isEmpty() && appsError != null) "（${appsError}）" else ""))
        line(if (android.os.Build.VERSION.SDK_INT >= 30)
            try { Environment.isExternalStorageManager() } catch (e: Throwable) { false } else true,
            "全部檔案存取權限（掃描 APK 需要）")
        line(canInstallApk(), "「安裝未知應用」已授權")
        line(pushCenter?.isRunning() == true, "推送服務運行中")
        val crash = crashLogFile()
        line(crash == null || crash.length() == 0L, "沒有未處理的崩潰記錄" + (if (crash != null) "（${crash.length()} B）" else ""))
        line(storeTotal > 0, "儲存讀數正常（${Ui.readableSize(storeFree)} 可用）")
        selfCheckFail = fail
        showInfoPanel("功能自檢 · " + selfCheckSummary(fail), lines.joinToString("\n"))
    }

    private fun crashLogFile(): File? {
        return try {
            val d = getExternalFilesDir(null) ?: filesDir
            val f = File(d, "crash_log.txt")
            if (f.isFile) f else null
        } catch (e: Throwable) { null }
    }

    private fun showProblemReport() {
        val sb = StringBuilder()
        sb.append("最近問題：").append(if (lastProblem.isEmpty()) "（本次執行未發現錯誤）" else lastProblem).append("\n\n")
        val crash = crashLogFile()
        if (crash == null) sb.append("崩潰日誌：無（即從未崩潰）\n")
        else {
            sb.append("崩潰日誌：").append(crash.absolutePath).append("（").append(crash.length()).append(" B）\n")
            try {
                val text = crash.readText()
                sb.append(text.takeLast(1800)).append('\n')
            } catch (e: Throwable) { sb.append("無法讀取：").append(e.message).append('\n') }
        }
        val tail = try { InstallLog.tail(this, 25) } catch (e: Throwable) { "" }
        if (tail.isNotEmpty()) { sb.append("\n安裝日誌（最近）：\n").append(tail) }
        val body = sb.toString()

        val box = FrameLayout(this)
        box.setBackgroundColor(tint(t.bgBottom, 0xF2))
        box.isClickable = true
        val card = panel()
        card.setPadding(s(26f), s(22f), s(26f), s(22f))
        card.addView(label("問題回報", 25f, t.textPrimary, true))
        card.addView(vSpace(10f))
        val sv = ScrollView(this)
        val tv = label(body, 14f, t.textSecondary)
        tv.setLineSpacing(s(4f).toFloat(), 1f)
        sv.addView(tv)
        card.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val exp = button("匯出報告", 18f, true)
        exp.setOnClickListener {
            act("匯出報告") {
                Thread({
                    val p = try {
                        SettingsBackup.exportText(this, "AppManagerTV-report.txt", body, "text/plain")
                    } catch (e: Throwable) { "失敗：" + e.message }
                    ui { toast("已匯出：$p") }
                }, "report").start()
            }
        }
        val clr = button("清除崩潰記錄", 18f)
        clr.setOnClickListener {
            act("清除崩潰") {
                crashLogFile()?.delete()
                try { InstallLog.clear(this) } catch (ignored: Throwable) { }
                toast("已清除崩潰與安裝日誌")
                lastProblem = ""
            }
        }
        val close = button("關閉", 18f)
        close.setOnClickListener { act("關閉") { closeOverlay() } }
        row.addView(exp, LinearLayout.LayoutParams(0, s(46f), 1f))
        row.addView(clr, LinearLayout.LayoutParams(0, s(46f), 1f).apply { leftMargin = s(10f) })
        row.addView(close, LinearLayout.LayoutParams(0, s(46f), 1f).apply { leftMargin = s(10f) })
        card.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(46f)).apply { topMargin = s(12f) })

        box.addView(card, FrameLayout.LayoutParams(s(980f), s(720f)).apply { gravity = Gravity.CENTER })
        showLayer(box, "report")
        exp.requestFocus()
    }

    private fun showInstallLog() {
        val tail = try { InstallLog.tail(this, 40) } catch (e: Throwable) { "" }
        val body = if (tail.isEmpty())
            "暫時沒有安裝或推送記錄。\n\n由檔案安裝、手機推送、安裝完成或失敗，均會逐行記錄於此。"
        else tail

        val box = FrameLayout(this)
        box.setBackgroundColor(tint(t.bgBottom, 0xF2))
        box.isClickable = true
        val card = panel()
        card.setPadding(s(26f), s(22f), s(26f), s(22f))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(label("安裝記錄", 25f, t.textPrimary, true))
        head.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        head.addView(label("最近 40 行 · 安裝／推送／錯誤", 14f, t.textDim))
        card.addView(head, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        card.addView(vSpace(10f))

        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        val tv = label(body, 14f, t.textSecondary)
        tv.setLineSpacing(s(4f).toFloat(), 1f)
        sv.addView(tv)
        card.addView(sv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val clr = button("清空記錄", 18f)
        clr.setOnClickListener {
            act("清空記錄") {
                try { InstallLog.clear(this) } catch (ignored: Throwable) { }
                tv.text = "已清空。之後的安裝與推送會重新記錄。"
                toast("已清空安裝記錄")
            }
        }
        val close = button("關閉", 18f, true)
        close.setOnClickListener { act("關閉") { closeOverlay() } }
        row.addView(clr, LinearLayout.LayoutParams(0, s(46f), 1f))
        row.addView(close, LinearLayout.LayoutParams(0, s(46f), 1f).apply { leftMargin = s(12f) })
        card.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, s(46f)).apply { topMargin = s(12f) })

        box.addView(card, FrameLayout.LayoutParams(s(980f), s(700f)).apply { gravity = Gravity.CENTER })
        showLayer(box, "installlog")
        close.requestFocus()
    }

    private fun showHelp() {
        val text = """
            遙控操作
            · 方向鍵移動焦點，確定鍵（OK）進入，返回鍵返回上一層
            · MENU 鍵 = 開／關設定

            首頁
            · 一鍵加速：結束第三方後台進程再回收記憶體
            · 其餘五格均為入口，直接跳到對應分頁

            清理
            · 固定五類：本應用快取、上傳殘留、縮圖快取、安裝包、卸載殘留
            · 本應用快取＝快取＋更新暫存＋外部暫存；安裝包＝本應用匯出的副本＋下載資料夾內存放超過 1 日的 APK（備份目錄不計）
            · 上傳殘留＝手機上傳後未安裝的殘留檔案；縮圖＝DCIM／Pictures／Movies 的 .thumbnails（相簿會自動重建）
            · 卸載殘留＝Android/data、Android/obb 內已卸載應用的資料夾（逐個核對包名，無法確認者一律不清理）
            · 每行按 OK 即可勾選／取消：左側方塊實心＝已選、空心＝未選，畫面即時變更底色並顯示提示
            · 無可清理內容的行會顯示「暫無可清理項目」；每類掃描結果均寫入「應用 → 安裝記錄」，便於查閱原因
            · 左下「一鍵加速」＝首頁第一格，同一個動作；勾選後按「清理所選」實際刪除，並報告實際釋放量

            應用
            · 全部／第三方／系統／已停用 即時篩選，可搜尋、可按名稱／大小／安裝時間排序
            · 確定鍵＝詳情：開啟、應用資訊、備份 APK、強制停止、權限清單、卸載
            · 「多選」→「全選」→「備份所選」＝批量備份；「卸載所選」＝批量卸載
            · 「安裝記錄」查看最近 40 行安裝／推送日誌，無需再進入問題回報查找

            APK 管理
            · 頂欄「APK 管理」：掃描裝置、檔案選擇、全部檔案權限
            · 列表每行顯示與已安裝版本的比較（新安裝／可升級／同版本／舊版本）；按 OK 選擇安裝或刪除檔案
            · 亦可由「推送」用手機上傳

            桌面
            · 列出已安裝桌面，可設為預設、開啟、清除目前預設

            推送
            · 手機連接同一個 Wi-Fi，掃碼或輸入網址
            · 上傳 APK 會自動檢查，並詢問是否安裝
            · 上傳圖片會儲存至「圖片/AppManagerTV」
            · 「手機領取檔案」：手機掃碼將電視上的匯出報告、CSV、備份 APK 下載至手機
        """.trimIndent()
        showInfoPanel("使用說明", text)
    }

    private fun showAbout() {
        val sign = try { SafeInstall.signerSha(this, packageName) ?: "—" } catch (ignored: Throwable) { "—" }
        val text = StringBuilder()
        text.append("應用管家 TV · v").append(appVersionName()).append('\n')
        text.append("套件：").append(packageName).append('\n')
        text.append("簽名 SHA-256：\n").append(sign).append("\n\n")
        text.append("全部 Kotlin 重寫，免電腦、免 ADB、免 root，只用普通權限。\n")
        text.append("更新來源：GitHub benchan5110/AppManagerTV")
        showInfoPanel("關於", text.toString())
    }

    /** v9.9.18：設定 → 關於 → 重設介面偏好（只碰外觀，不會清語言、收藏、排序）。 */
    private fun confirmResetLook() {
        choosePanel("重設介面偏好",
            "主題、介面縮放、每行卡片數、卡片大小、聚焦動效 全部還原預設？語言、收藏與其他開關不受影響。",
            arrayOf("還原", "取消"), 1) { w ->
            if (w == 0) {
                savePref("theme_index", 0)
                savePref("cols", 0)
                savePref("card_size", 1)
                savePref("anim", true)
                // v9.9.34：之前漏了縮放，文字話還原但實際沒有還原
                UiScale.save(this, UiScale.AUTO)
                toast("已還原介面預設")
                recreate()
            } else {
                openSettings(settingsGroup)
            }
        }
    }

    private fun appVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "—"
    } catch (ignored: Throwable) { "—" }

    // ------------------------------------------------------------------ 底部

    private fun buildBottom(): View {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        // v9.9.36：原本用「＋」文字當裝飾圓點，改成真正小圓點
        val dot = View(this)
        dot.setBackgroundDrawable(Shapes.accentBlock(this, t, 4f))
        bar.addView(dot, LinearLayout.LayoutParams(s(8f), s(8f)))
        tvBottomHint = label("", 14f, t.textSecondary)
        tvBottomHint!!.setPadding(s(10f), 0, 0, 0)
        bar.addView(tvBottomHint!!, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(label("確定鍵進入 · 返回鍵返回上一層 · MENU 開啟設定", 13f, t.textDim))
        paintBottomHint()
        return bar
    }

    private fun paintBottomHint() {
        val tips = arrayOf(
            "首頁：六個常用工具，確定鍵即時執行。",
            "清理：五類固定掃描（快取／上傳殘留／縮圖／安裝包／卸載殘留）；每行按 OK 即可勾選／取消，清理所選即實際刪除。",
            "應用：篩選／搜尋／排序／詳情／多選批量／安裝記錄。",
            "桌面：列已安裝桌面，可設預設或清除目前預設。",
            "推送：本機 HTTP 服務，掃碼上傳 APK 或圖片。"
        )
        tvBottomHint?.text = tips.getOrNull(tabIndex) ?: ""
    }

    // ------------------------------------------------------------------ 結果回呼

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_UNINSTALL -> {
                uninstallDone++
                nextUninstall()
            }
            REQ_PICK_APK -> {
                val uri = data?.data
                if (uri == null) { toast("未選擇檔案"); return }
                Thread {
                    val dst = File(cacheDir, "picked-${System.currentTimeMillis()}.apk")
                    var ok = false
                    try {
                        val ins = contentResolver.openInputStream(uri)
                        if (ins != null) {
                            val out = FileOutputStream(dst)
                            try {
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val r = ins.read(buf)
                                    if (r <= 0) break
                                    out.write(buf, 0, r)
                                }
                                ok = true
                            } finally {
                                try { out.close() } catch (ignored: Throwable) { }
                                try { ins.close() } catch (ignored: Throwable) { }
                            }
                        }
                    } catch (e: Throwable) { ok = false }
                    val good = ok && dst.isFile && dst.length() > 0
                    ui {
                        if (good) {
                            val r = try { SafeInstall.inspectAny(this, dst) } catch (e: Throwable) { null }
                            if (r != null && r.code != SafeInstall.OK) {
                                toast("安裝包檢查未通過：${r.detail ?: "無法解析"}")
                            } else {
                                toast("已收到安裝包，交由系統安裝器處理")
                                installApkFile(dst)
                            }
                        } else toast("讀取檔案失敗")
                    }
                }.start()
            }
            REQ_RESTORE -> {
                val uri = data?.data
                if (uri == null) { toast("未選擇備份檔"); return }
                Thread {
                    val r = try {
                        val ins = contentResolver.openInputStream(uri)
                        if (ins == null) "無法開啟檔案" else {
                            val n = SettingsBackup.importSettings(this, ins)
                            try { ins.close() } catch (ignored: Throwable) { }
                            if (isEnglish()) "Restored $n settings" else "已還原 $n 項設定"
                        }
                    } catch (e: Throwable) { "還原失敗：" + (e.message ?: e.javaClass.simpleName) }
                    ui { toast(r) }
                }.start()
            }
        }
    }

    private companion object {
        const val REQ_PICK_APK = 901
        const val REQ_UNINSTALL = 902
        const val REQ_RESTORE = 903
        const val REQ_READ_STORAGE = 904

        /** 繁→簡字元表（由本專案 values 與 values-zh-rCN 逐字比對產生，已剔除對錯不成立的條目）。 */
        val T2S: Map<Char, Char> = mapOf(
            '並' to '并', '佔' to '占', '來' to '来', '個' to '个', '側' to '侧', '備' to '备',
            '傳' to '传', '儲' to '储', '內' to '内', '刪' to '删', '動' to '动', '務' to '务',
            '匯' to '汇', '問' to '问', '啟' to '启', '單' to '单', '圖' to '图', '報' to '报',
            '壞' to '坏', '夾' to '夹', '實' to '实', '寫' to '写', '尋' to '寻', '對' to '对',
            '導' to '导', '帶' to '带', '強' to '强', '彈' to '弹', '後' to '后', '態' to '态',
            '應' to '应', '掃' to '扫', '揀' to '拣', '換' to '换', '損' to '损', '搵' to '找',
            '擇' to '择', '擋' to '挡', '敗' to '败', '數' to '数', '斷' to '断', '於' to '于',
            '時' to '时', '暫' to '暂', '會' to '会', '條' to '条', '構' to '构', '標' to '标',
            '樣' to '样', '機' to '机', '檔' to '档', '檢' to '检', '權' to '权', '沒' to '没',
            '淨' to '净', '準' to '准', '瀏' to '浏', '為' to '为', '無' to '无', '狀' to '状',
            '現' to '现', '畫' to '画', '發' to '发', '確' to '确', '碼' to '码', '稱' to '称',
            '簡' to '简', '簽' to '签', '約' to '约', '級' to '级', '結' to '结', '絕' to '绝',
            '絡' to '络', '給' to '给', '統' to '统', '經' to '经', '網' to '网', '線' to '线',
            '縮' to '缩', '總' to '总', '繼' to '继', '續' to '续', '與' to '与', '舊' to '旧',
            '蓋' to '盖', '號' to '号', '衝' to '冲', '裝' to '装', '裡' to '里', '視' to '视',
            '覽' to '览', '觀' to '观', '計' to '计', '訊' to '讯', '記' to '记', '設' to '设',
            '許' to '许', '診' to '诊', '詢' to '询', '試' to '试', '話' to '话', '誌' to '志',
            '認' to '认', '語' to '语', '誤' to '误', '說' to '说', '請' to '请', '講' to '讲',
            '證' to '证', '讀' to '读', '資' to '资', '載' to '载', '輸' to '输', '這' to '这',
            '連' to '连', '進' to '进', '過' to '过', '選' to '选', '還' to '还', '邊' to '边',
            '錄' to '录', '錯' to '错', '鍵' to '键', '鑰' to '钥', '長' to '长', '閉' to '闭',
            '開' to '开', '間' to '间', '關' to '关', '階' to '阶', '際' to '际', '隨' to '随',
            '電' to '电', '頁' to '页', '項' to '项', '預' to '预', '頭' to '头', '題' to '题',
            '類' to '类', '顯' to '显', '餘' to '余', '驗' to '验', '體' to '体', '麼' to '么',
            '剛' to '刚', '隻' to '只', '來' to '来'
        )
    }
}
