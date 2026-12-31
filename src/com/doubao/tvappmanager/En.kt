package com.doubao.tvappmanager

/**
 * v9.9.13：英文介面字表（全 Kotlin 常數，沒有任何 .java）。
 *
 * 由 tools\gen_en.ps1 依 tools\en_exact_*.txt 與 tools\en_frag.txt 生成：
 * · EXACT 逐條對應完整句子（先試這個，命中率最高、譯文最自然）
 * · FRAG 逐段對應（應付含變數的組合句，長句優先，避免碎片錯序）
 * 兩者都不命中時原樣返回，寧可夾中文都不亂譯。
 */
object En {

    private val EXACT = HashMap<String, String>().apply {
        put("再按一次返回鍵即可退出應用", "Press Back again to exit")
        put("等待手機上傳…\n\n· 安裝包：接收完成後即時檢查，並詢問是否安裝\n· 圖片：儲存至「圖片/AppManagerTV」，可設為壁紙", "Waiting for your phone…\n\n· APK: checked on arrival, then we ask before installing\n· Images: saved to Pictures/AppManagerTV, usable as wallpaper")
        put("方向鍵移動焦點 · 確定鍵進入\nMENU 開設定（主題 · 縮放 · 更新 · 備份）", "D-pad moves focus · OK to enter\nMENU opens settings (theme · scale · update · backup)")
        put("已安裝的桌面 · 確定鍵選擇操作（改預設會跳系統頁面確認）", "Installed launchers · press OK to act (changing default opens the system page)")
        put("推送：本機 HTTP 服務，掃碼上傳 APK 或圖片。", "Push: a local HTTP service — scan the code to upload an APK or image.")
        put("清理：掃描快取、推送殘留、縮圖、舊安裝包，勾選後實際刪除。", "Clean: scans cache, push leftovers, thumbnails and old installers; tick then delete.")
        put("桌面：列已安裝桌面，可設預設或清除目前預設。", "Launchers: list installed launchers, set default or clear the current default.")
        put("手機連接同一 Wi-Fi，掃碼或直接輸入上方網址。", "Same Wi-Fi as the TV. Scan the code or type the address above.")
        put("請先允許「安裝未知應用」，授權後返回會自動續裝", "Allow \"install unknown apps\" first; it resumes automatically when you come back")
        put("未開啟「所有檔案存取」，無法掃描下載資料夾內的安裝包", "\"All files access\" is off, so installers in Downloads cannot be scanned")
        put("系統不允許直接清除，請使用右側的系統桌面設定", "The system blocks clearing it directly — use the system launcher settings")
        put("此檔案不是有效的 APK（無法讀取包名）", "Not a valid APK (package name unreadable)")
        put("安裝前會核對結構／解析／包名／版本／簽名", "Before installing it verifies structure / parse / package / version / signature")
        put("目前未發現可清理的項目，電視狀態良好。", "Nothing to clean right now — the TV is pretty tidy.")
        put("全部檔案存取權限（掃描 APK 需要）", "All files access (needed to scan APKs)")
        put("會逐個顯示系統確認對話框，全部確認後方完成。", "Each app gets a system confirmation; it finishes when all are confirmed.")
        put("安全校驗失敗：無法讀取檔案，已停止安裝", "Safety check failed: cannot read the file, install stopped")
        put("（這個 release 沒有填說明）", "(this release has no notes)")
        put("首頁：六個常用工具，確定鍵即時執行。", "Home: six everyday tools, OK runs them instantly.")
        put("上傳 APK 會先檢查，並詢問是否安裝", "Uploaded APKs are checked first, then we ask before installing")
        put("無法開啟系統安裝器，可能被機型封鎖", "Cannot open the system installer — this model may block it")
        put("無法讀取應用清單 · 進入查看原因", "Cannot read the app list · open it to see why")
        put("應用清單未載入，暫時無法加速", "App list not loaded, cannot boost yet")
        put("崩潰日誌：無（即從未崩潰）\n", "Crash log: none (never crashed)\n")
        put("確定鍵進入 · 返回鍵返回上一層", "OK enters · BACK goes up one level")
        put("手機掃碼上傳安裝包 / 壁紙", "Scan to send an APK / wallpaper from your phone")
        put("未授權，無法掃描下載資料夾內的安裝包", "Not granted, so installers in Downloads cannot be scanned")
        put("結束後台進程 · 回收記憶體", "End background processes · reclaim memory")
        put("掃描裝置／檔案選擇／手機推送", "Scan device / pick a file / push from phone")
        put("按「掃描裝置 APK」開始", "Press \"Scan device APKs\" to start")
        put("本裝置沒有提供所有檔案權限頁面", "This device has no all-files-access page")
        put("已收到安裝包，交由系統安裝器處理", "APK received, handing it to the system installer")
        put("本裝置沒有提供預設桌面設定頁面", "This device has no default-launcher settings page")
        put("預設桌面 · 已安裝桌面", "Default launcher · installed launchers")
        put("本裝置不支援讀取檔案授權", "This device does not support storage permission")
        put("清單未載入，請稍後再試", "List not loaded yet, try again in a moment")
        put("下載完成，交給系統安裝器", "Download finished, handing it to the system installer")
        put("未知（側載／檔案管理器）", "Unknown (sideload / file manager)")
        put("安裝包殘留（本應用匯出）", "Leftover installers (exported by this app)")
        put("更新檢查或下載仍在進行", "An update check or download is still running")
        put("暫時沒有可結束的背景進程", "No background processes to end right now")
        put("已授權，重新掃描安裝包", "Granted — rescanning installers")
        put("無法開啟系統應用資訊頁面", "Cannot open the system app-info page")
        put("已清除崩潰與安裝日誌", "Crash and install logs cleared")
        put("系統不允許讀取應用清單", "The system does not allow reading the app list")
        put("（本次執行未發現錯誤）", "(no errors in this run)")
        put("啟動時會靜默檢查更新", "Checks for updates quietly on launch")
        put("本裝置沒有檔案選擇器", "This device has no file picker")
        put("輸入期間即時篩選", "Filters as you type")
        put("沒有偵測到其他桌面", "No other launchers detected")
        put("正在啟動推送服務…", "Starting the push service…")
        put("無法讀取目前預設桌面", "Cannot read the current default launcher")
        put("已關閉安裝前校驗", "Pre-install verification turned off")
        put("無法開啟系統卸載頁面", "Cannot open the system uninstall page")
        put("沒有未處理的崩潰記錄", "No unhandled crash records")
        put("輸入名稱或包名…", "Type a name or package…")
        put("推送服務運行中", "Push service running")
        put("開（逐項校驗）", "On (verify each step)")
        put("已更新系統應用", "Updated system app")
        put("應用清單未載入", "App list not loaded")
        put("關（直接安裝）", "Off (install directly)")
        put("推送服務已停止", "Push service stopped")
        put("崩潰與安裝日誌", "Crash and install logs")
        put("已關閉自動檢查", "Auto-check turned off")
        put("聚焦動效已關", "Focus animation off")
        put("未選擇任何應用", "No app selected")
        put("應用大小排行", "App size ranking")
        put("系統桌面設定", "System launcher settings")
        put("清除目前預設", "Clear current default")
        put("重新整理清單", "Refresh list")
        put("分頁載入失敗", "Page failed to load")
        put("設為預設桌面", "Set as default launcher")
        put("打開這個桌面", "Open this launcher")
        put("卡片顯示大小", "Card size")
        put("聚焦動效已開", "Focus animation on")
        put("清除崩潰記錄", "Clear crash log")
        put("匯出應用清單", "Export app list")
        put("安裝包有問題", "Problem with the installer")
        put("無法開啟瀏覽器", "Cannot open a browser")
        put("讀取檔案失敗", "Failed to read the file")
        put("備份 APK", "Back up APK")
        put("選擇設定備份", "Pick a settings backup")
        put("清理更新快取", "Clear update cache")
        put("全部檔案權限", "All files access")
        put("匯出失敗：", "Export failed: ")
        put("無法開啟檔案", "Cannot open the file")
        put("授權與來源", "Licence and sources")
        put("下載並安裝", "Download and install")
        put("儲存：剩 ", "Storage: ")
        put("開始下載…", "Starting download…")
        put("崩潰日誌：", "Crash log: ")
        put("每行卡片數", "Cards per row")
        put("預設桌面：", "Default launcher: ")
        put("啟動時分類", "Startup filter")
        put("未選擇檔案", "No file picked")
        put("區域網絡：", "Local network: ")
        put("已經在下載", "Already downloading")
        put("最近問題：", "Latest problem: ")
        put("還原失敗：", "Restore failed: ")
        put("安裝來源：", "Installed from: ")
        put("已清除搜尋", "Search cleared")
        put("設定與關於", "Settings and about")
        put("第三方應用", "Third-party app")
        put("資料目錄：", "Data dir: ")
        put("最後更新：", "Last updated: ")
        put("檔案不存在", "File does not exist")
        put("首次安裝：", "First installed: ")
        put("搜尋應用", "Search apps")
        put("清除搜尋", "Clear search")
        put("取消搜尋", "Cancel search")
        put("系統應用", "System app")
        put("最近推送", "Recent pushes")
        put("強制停止", "Force stop")
        put("開啟推送", "Start push")
        put("權限清單", "Permissions")
        put("其他已用", "Other used")
        put("應用程式", "Apps")
        put("返回介面", "Back to UI")
        put("關閉設定", "Close settings")
        put("操作要點", "How to use")
        put("使用說明", "Help")
        put("問題回報", "Report a problem")
        put("進階資訊", "Advanced info")
        put("全部通過", "All passed")
        put("執行檢查", "Run check")
        put("功能自檢", "Self-test")
        put("讀取中…", "Reading…")
        put("取消多選", "Cancel multi-select")
        put("批量卸載", "Batch uninstall")
        put("佔用明細", "Usage details")
        put("安裝時間", "Installed")
        put("跟隨系統", "Follow system")
        put("简体中文", "简体中文")
        put("繁體中文", "繁體中文")
        put("應用管家", "App Manager")
        put("清除崩潰", "Clear crash log")
        put("匯出報告", "Export report")
        put("切換分頁", "Switch tab")
        put("載入中…", "Loading…")
        put("當前桌面", "Current launcher")
        put("運行狀態", "Running status")
        put("常用工具", "Quick tools")
        put("未知原因", "Unknown reason")
        put("重新嘗試", "Try again")
        put("一鍵加速", "One-tap boost")
        put("垃圾清理", "Junk clean")
        put("應用管理", "App manager")
        put("推送中心", "Push centre")
        put("桌面管理", "Launchers")
        put("重讀清單", "Reload list")
        put("已匯出：", "Exported: ")
        put("批量備份", "Batch backup")
        put("大小排行", "Size ranking")
        put("卸載所選", "Uninstall selected")
        put("備份所選", "Back up selected")
        put("設備診斷", "Device info")
        put("應用資訊", "App info")
        put("儲存空間", "Storage")
        put("推送開關", "Push switch")
        put("停止推送", "Stop push")
        put("重新整理", "Refresh")
        put("聚焦動效", "Focus animation")
        put("清除預設", "Clear default")
        put("點擊操作", "Press to act")
        put("目前預設", "Current default")
        put("允許備份", "Backup allowed")
        put("無法解析", "Cannot parse")
        put("開啟權限", "Grant access")
        put("介面語言", "Language")
        put("垃圾掃描", "Junk scan")
        put("介面縮放", "UI scale")
        put("掃描中…", "Scanning…")
        put("再試一次", "Try again")
        put("清單為空", "The list is empty")
        put("重新掃描", "Rescan")
        put("清理所選", "Clean selected")
        put("清理所選項目", "Clean selected items")
        put("尚未完成掃描", "Scan has not finished yet")
        put("請先勾選要清理的項目", "Tick the items you want to clean first")
        put("所選項目已不存在，請重新掃描", "The selected items no longer exist — please rescan")
        put("正在清理…", "Cleaning…")
        put("正在掃描儲存空間…", "Scanning storage…")
        put("準備掃描…", "Preparing to scan…")
        put("系統預裝", "Preinstalled")
        put("桌面設定", "Launcher settings")
        put("取消收藏", "Remove favourite")
        put("還原設定", "Restore settings")
        put("加入多選", "Add to selection")
        put("備份設定", "Back up settings")
        put("線上更新", "Online update")
        put("安全更新", "Safe update")
        put("包名：", "Package: ")
        put("版本：", "Version: ")
        put("機型：", "Model: ")
        put("旗標：", "Flags: ")
        put("品牌：", "Brand: ")
        put("螢幕：", "Screen: ")
        put("失敗：", "Failed: ")
        put("新安裝", "New install")
        put("大小：", "Size: ")
        put("套件：", "Package: ")
        put("類型：", "Type: ")
        put("未連網", "Offline")
        put("未設定", "Not set")
        put("簽名：", "Signature: ")
        put("無法讀取", "Unreadable")
        put("第三方", "Third-party")
        put("已停用", "Disabled")
        put("內存", "RAM")
        put("儲存", "Storage")
        put("即時", "Instant")
        put("系統", "System")
        put("應用", "Apps")
        put("品牌", "Brand")
        put("桌面", "Launcher")
        put("勾選", "Tick")
        put("推送", "Push")
        put("設定", "Settings")
        put("安裝", "Install")
        put("全部", "All")
        put("大小", "Size")
        put("名稱", "Name")
        put("收藏", "Favourites")
        put("最近", "Recent")
        put("清理", "Clean")
        put("重試", "Retry")
        put("搜尋", "Search")
        put("選檔", "Pick file")
        put("關閉", "Close")
        put("卸載", "Uninstall")
        put("關於", "About")
        put("權限", "Permissions")
        put("可用", "Available")
        put("剩餘", "Free")
        put("共 ", "Total ")
        put("打開", "Open")
        put("正常", "OK")
        put("狀態", "Status")
        put("類型", "Type")
        put("版本", "Version")
        put("掃描", "Scan")
        put("標準", "Standard")
        put("套用", "Apply")
        put("清除", "Clear")
        put("完成", "Done")
        put("開始", "Start")
        put("主題", "Theme")
        put("篩選", "Filter")
        put("重讀", "Reload")
        put("語言", "Language")
        put("排序", "Sort")
        put("多選", "Select")
        put("自動", "Auto")
        put("全選", "Select all")
        put("取消", "Cancel")
        put("稍後", "Later")
        put("大堆", "Large heap")
        put("排行", "Ranking")
        put("首頁", "Home")
        put("小", "Small")
        put("無", "None")
        put("關", "Off")
        put("開", "On")
        put("大", "Large")
        put("5 列", "5 columns")
        put("6 列", "6 columns")
        put("7 列", "7 columns")
        put("全部 Kotlin 重寫，免電腦、免 ADB、免 root，只用普通權限。\n", "Rewritten entirely in Kotlin. No PC, no ADB, no root — ordinary permissions only.\n")
        put("更新來源：GitHub benchan5110/AppManagerTV", "Update source: GitHub benchan5110/AppManagerTV")
        put("未找到 APK（可嘗試「所有檔案權限」或使用檔案選擇器）", "No APK found (try \"All files access\" or pick a file)")
        put("應用：篩選／搜尋／排序／詳情／批量卸載／批量備份。", "Apps: filter / search / sort / details / batch uninstall / batch backup.")
        put("確定鍵進入 · 返回鍵返回上一層 · MENU 開啟設定", "OK to enter · BACK goes up · MENU opens settings")
        put("快取 · 安裝包 · 縮圖 · 殘留", "Cache · installers · thumbnails · leftovers")
        put("正在檢查 GitHub 最新版本…", "Checking GitHub for the latest version…")
        put("打開 · 備份 · 詳情 · 卸載", "Open · backup · details · uninstall")
        put("主題 · 縮放 · 更新 · 備份", "Theme · scale · update · backup")
        put("\n安裝日誌（最近）：\n", "\nInstall log (latest):\n")
        put("簽名 SHA-256：\n", "Signature SHA-256:\n")
        put("系統 / 記憶體 / 網絡", "System / RAM / network")
        put("檢查 GitHub 最新版", "Check GitHub for the latest")
        put(" 個應用（APK 本體）", " apps (APK itself)")
        put("「安裝未知應用」已授權", "\"Install unknown apps\" granted")
        put("系統：Android ", "System: Android ")
        put("應用管家 TV · v", "App Manager TV · v")
        put("\n（目前預設桌面）", "\n(current default launcher)")
        put(" · APK 備份 ", " · APK backup ")
        put("Release 頁", "Release page")
        put("下載資料夾的安裝包", "Installers in Downloads")
        put("由 JSON 匯入", "Import from JSON")
        put("清理所選（0 B）", "Clean selected (0 B)")
        put("0 類 · 0 B", "0 groups · 0 B")
        put("重新讀取應用清單…", "Re-reading the app list…")
        put("未選中可清理的項目", "No cleanable items selected")
        put("啟動時自動檢查更新", "Check for updates on launch")
        put(" · 更新暫存 ", " · update cache ")
        put("掃描裝置 APK", "Scan device APKs")
        put("讀到 0 個應用", "Read 0 apps")
        put(" · 已停用\n", " · disabled\n")
        put("\n最近問題：", "\nLatest problem:")
        put(" 個（第三方 ", " third-party)")
        put("功能自檢 · ", "Self-test · ")
        put("清理所選（—）", "Clean selected (—)")
        put("記憶體：可用 ", "RAM: ")
        put("CPU 架構：", "CPU architecture: ")
        put(", 0)} 列", ", 0)} columns")
        put("APK 路徑：", "APK path: ")
        put("匯出 JSON", "Export JSON")
        put("安裝 APK", "Install APK")
        put("已安裝應用：", "Installed apps: ")
        put("選擇 APK", "Pick APK")
        put("本應用快取 ", "App cache ")
        put("未選擇備份檔", "No backup file picked")
        put("佔用最大的 ", "Largest ")
        put(" · 已用 ", " · used ")
        put("已選 0 個", "0 selected")
        put("無法開啟卸載頁面", "Cannot open the uninstall page")
        put(" · 本應用", " · this app")
        put("推送殘留 ", "Push leftovers ")
        put(" / 共 ", " / ")
        put("下載中\n", "Downloading\n")
        put(" · 佔用", " · usage")
        put("用檔案選擇", "Pick a file")
        put("無法讀取：", "Unreadable: ")
        put(" 可用", " available")
        put("外觀", "Appearance")
        put("更新", "Update")
        put("備份", "Backup")
        put("工具", "Tools")
        put("配色、字級、語言與應用頁排版", "Colours, type sizes, language and app grid")
        put("5 套配色", "5 palettes")
        put("6 套配色", "6 palettes")
        put("琥珀金", "Amber Gold")
        put("沒有符合條件的應用", "No matching apps")
        put("啟動時自動檢查", "Auto-check on launch")
        put("無法存取外部儲存空間", "Cannot access external storage")
        put("視窗原本沒有焦點", "window had no focus")
        put("焦點位於已隱藏的控制項", "focus sat on a hidden view")
        put("全部 Kotlin 重寫，免電腦、免 ADB、免 root，只用普通權限。\n", "Fully rewritten in Kotlin — no PC, no ADB, no root, ordinary permissions only.\n")
        put("刪除安裝包", "Delete installer")
        put("已取消", "Cancelled")
        put("已選", "Selected")
        put("失敗", "Failed")
        put("快取", "Cache")
        put("下載中\n", "Downloading\n")
        put("已起系統安裝確認頁", "System install confirmation shown")
        put("沒有可寫入目錄", "No writable folder")
        put("未報大小", "size unknown")
        put("連結已失效", "Link expired")
        put("更新暫存", "Update temp files")
        put("操作出錯：", "Action failed: ")
        put("繁中 · 简中 · English", "Traditional · Simplified · English")
        put("外部暫存", "External cache")
        put("全選重複副本", "Select all duplicates")
        put("全選空資料夾", "Select all empty folders")
        put("全選大檔案", "Select all large files")
        put("清理統計", "Cleanup statistics")
        put("取消全選", "Clear selection")
        put("退格", "Backspace")
        put("清空", "Clear")
        put("空白", "Space")
        put("儲存空間分析", "Storage analysis")
        put("大檔案 · 空資料夾 · 重複 APK", "Large files · empty folders · duplicate APKs")
        put("深入掃描共用空間", "Deep scan of shared storage")
        put("空間分析", "Space analysis")
        put("準備掃描…", "Preparing…")
        put("正在掃描儲存空間…", "Scanning storage…")
        put("大檔案 Top 20", "Largest files Top 20")
        put("只列出 5 MB 以上的檔案", "Only files over 5 MB are listed")
        put("未發現 5 MB 以上的大檔案", "No files over 5 MB found")
        put("未發現空資料夾", "No empty folders found")
        put("未發現重複安裝包", "No duplicate installers found")
        put("整體大小", "Overall size")
        put("應用頁密度", "App grid density")
        put("圖示與文字比例", "Icon and text ratio")
        put("選中時放大回顯示", "Zooms and bounces when focused")
        put("啟動分類與安裝前的安全校驗", "Start filter and pre-install checks")
        put("啟動時預設顯示的分類", "Which filter opens first")
        put("結構／包名／簽名核對", "Structure / package / signature checks")
        put("GitHub 版本檢查與快取", "GitHub release check and cache")
        put("背景靜默檢查新版本", "Silently checks for new builds")
        put("檢查最新版", "Check the latest build")
        put("刪除暫存的 zip 檔案", "Delete staged zips")
        put("設定檔、應用清單與儲存空間", "Settings, app list and storage")
        put("主題／語言／開關", "Theme / language / toggles")
        put("更換裝置或重設後使用", "For a new box or after a reset")
        put("名稱／包名／版本", "Name / package / version")
        put("三段環形明細", "Three-segment ring breakdown")
        put("診斷、自檢與說明", "Diagnostics, self-check and help")
        put("可匯出報告", "Can export a report")
        put("逐項檢查介面", "Tests every interface")
        put("發生錯誤時查看此處", "Look here when something breaks")
        put("方向鍵／確定鍵", "D-pad / OK key")
        put("版本、授權與來源", "Version, licence and sources")
        put("MIT · 開源", "MIT · open source")
        put("或按 BACK", "or press BACK")
        put("方向鍵選擇 · 確定鍵進入", "D-pad to move · OK to open")
        put("改用系統安裝器", "Switching to the system installer")
        put("上傳 APK 會先檢查，再交由系統確認安裝", "APKs are checked first, then handed to the system to confirm")
        put("安裝完成後清除來源檔案", "Source file removed after install")
        put("安裝記錄", "Install log")
        put("全選／全不選", "Select all / none")
        put("重設介面偏好", "Reset look & feel")
        put("主題／縮放／排版", "Theme / scale / layout")
        put("還原出廠外觀", "Back to factory look")
        put("清空記錄", "Clear log")
        put("還原", "Reset")
        put("已全部取消勾選", "All items unchecked")
        put("已清空安裝記錄", "Install log cleared")
        put("已還原介面預設", "Interface settings restored")
        put("最近 40 行 · 安裝／推送／錯誤", "Last 40 lines · install / push / errors")
        put("暫時沒有安裝或推送記錄。\n\n由檔案安裝、手機推送、安裝完成或失敗，均會逐行記錄於此。", "No install or push records yet.\n\nInstalls from a file, phone pushes, successes and failures are all written here line by line.")
        put("已清空。之後的安裝與推送會重新記錄。", "Cleared. New installs and pushes will be recorded from now on.")
        put("主題、介面縮放、每行卡片數、卡片大小、聚焦動效 全部還原預設？語言、收藏與其他開關不受影響。", "Reset theme, UI scale, cards per row, card size and focus animation to defaults? Language, favourites and other switches are untouched.")
        put("應用：篩選／搜尋／排序／詳情／多選批量／安裝記錄。", "Apps: filter / search / sort / details / multi-select / install log.")
        put("本應用快取", "App cache")
        put("上傳殘留", "Upload leftovers")
        put("縮圖快取", "Thumbnail cache")
        put("安裝包", "Installers")
        put("卸載殘留", "Uninstall leftovers")
        put("沒有可清理項目", "No cleanable items")
        put("未開啟「所有檔案存取」，無法掃描安裝包與卸載殘留", "\"All files access\" is off; installers and uninstall leftovers cannot be scanned")
        put("快取 · 更新暫存 · 外部暫存", "Cache · update cache · external cache")
        put("DCIM/.thumbnails · 相簿會自動重建", "DCIM/.thumbnails · the gallery rebuilds them")
        put("清理：五類固定掃描（快取／上傳殘留／縮圖／安裝包／卸載殘留）；每行按 OK 即可勾選／取消，清理所選即實際刪除。", "Clean: five fixed groups (cache / upload leftovers / thumbnails / installers / uninstall leftovers); OK on a row ticks or unticks it, and Clean selected really deletes.")
        put("系統封鎖，無法讀取 Android/data", "Blocked by the system; Android/data cannot be read")
        put("暫無可清理項目", "No cleanable items")
        put("目前未發現可清理項目，系統狀態良好。", "No cleanable junk files found; the system is in good shape.")
        put("未選擇任何可清理項目", "No cleanable items selected")
        put("需開啟「所有檔案存取」權限方可掃描", "Requires All files access to scan")
        put("系統限制，無法讀取 Android/data", "Blocked by the system; Android/data cannot be read")
        put("未開啟「所有檔案存取」，無法掃描安裝包與卸載殘留", "\"All files access\" is off; installers and uninstall leftovers cannot be scanned")
        put("自動（5 列）", "Auto (5 columns)")
        put("4 列", "4 columns")
        put("應用頁疏密", "App grid density")
        put("上傳後未安裝的殘留檔案", "Uploads never installed")
        put("DCIM／Pictures／Movies 的縮圖 · 相簿會自動重建", "Thumbnails in DCIM / Pictures / Movies · the gallery rebuilds them")
        put("需開啟「所有檔案存取」，安裝包、縮圖與卸載殘留可能無法刪除", "Turn on All files access; installers, thumbnails and uninstall leftovers may not be deletable")
        put("刪除卸載殘留", "Delete uninstall leftovers")
        put("會永久刪除已卸載應用留在 Android/data、Android/obb 的資料夾，刪除後無法復原。", "This permanently deletes folders left in Android/data and Android/obb by uninstalled apps; it cannot be undone.")
        put("刪除", "Delete")
        put("遙控操作\n· 方向鍵移動焦點，確定鍵（OK）進入，返回鍵返回上一層\n· MENU 鍵 = 開／關設定\n\n首頁\n· 一鍵加速：結束第三方後台進程再回收記憶體\n· 其餘五格均為入口，直接跳到對應分頁\n\n清理\n· 固定五類：本應用快取、上傳殘留、縮圖快取、安裝包、卸載殘留\n· 本應用快取＝快取＋更新暫存＋外部暫存；安裝包＝本應用匯出的副本＋下載資料夾內存放超過 1 日的 APK（備份目錄不計）\n· 上傳殘留＝手機上傳後未安裝的殘留檔案；縮圖＝DCIM／Pictures／Movies 的 .thumbnails（相簿會自動重建）\n· 卸載殘留＝Android/data、Android/obb 內已卸載應用的資料夾（逐個核對包名，無法確認者一律不清理）\n· 每行按 OK 即可勾選／取消：左側方塊實心＝已選、空心＝未選，畫面即時變更底色並顯示提示\n· 無可清理內容的行會顯示「暫無可清理項目」；每類掃描結果均寫入「應用 → 安裝記錄」，便於查閱原因\n· 左下「一鍵加速」＝首頁第一格，同一個動作；勾選後按「清理所選」實際刪除，並報告實際釋放量\n\n應用\n· 全部／第三方／系統／已停用 即時篩選，可搜尋、可按名稱／大小／安裝時間排序\n· 確定鍵＝詳情：開啟、應用資訊、備份 APK、強制停止、權限清單、卸載\n· 「多選」→「全選」→「備份所選」＝批量備份；「卸載所選」＝批量卸載\n· 「安裝記錄」查看最近 40 行安裝／推送日誌，無需再進入問題回報查找\n\nAPK 管理\n· 頂欄「APK 管理」：掃描裝置、檔案選擇、全部檔案權限\n· 列表每行顯示與已安裝版本的比較（新安裝／可升級／同版本／舊版本）；按 OK 選擇安裝或刪除檔案\n· 亦可由「推送」用手機上傳\n\n桌面\n· 列出已安裝桌面，可設為預設、開啟、清除目前預設\n\n推送\n· 手機連接同一個 Wi-Fi，掃碼或輸入網址\n· 上傳 APK 會自動檢查，並詢問是否安裝\n· 上傳圖片會儲存至「圖片/AppManagerTV」\n· 「手機領取檔案」：手機掃碼將電視上的匯出報告、CSV、備份 APK 下載至手機", "Remote\n· D-pad moves focus, OK enters, BACK goes one level up\n· MENU toggles Settings\n\nHome\n· One-tap boost ends third-party background processes, then frees memory\n· The other five tiles open their tabs directly\n\nCleaner\n· Five fixed groups: app cache, upload leftovers, thumbnail cache, installers, uninstall leftovers\n· App cache = cache + update cache + external cache; installers = copies exported by this app + APKs left in Downloads for over a day (backup folder excluded)\n· Upload leftovers = files staged by phone uploads that never got installed; thumbnails = .thumbnails in DCIM / Pictures / Movies (the gallery rebuilds them)\n· Uninstall leftovers = Android/data and Android/obb folders of uninstalled apps (each package name is verified; anything unclear is skipped)\n· Press OK on a row to tick or untick it: a solid box means selected, a hollow one means not; the row changes colour and a toast confirms\n· A group with nothing found shows No cleanable items; every scan result is written to Apps > Install log so you can check why\n· One-tap boost at the bottom left is the same action as the first Home tile; tick items, then Clean selected to really delete — freed size is reported\n\nApps\n· All / Third-party / System / Disabled filter instantly; search; sort by name / size / install time\n· OK opens details: open, app info, back up APK, force stop, permissions, uninstall\n· Multi-select -> Select all -> Back up selected = batch backup; Uninstall selected = batch uninstall\n· Install log shows the last 40 lines of install / push events\n\nAPK manager\n· Top bar APK manager: scan the device, pick a file, all-files access\n· Each row compares with the installed version (new / upgrade / same / older); press OK to install or delete the file\n· You can also push from a phone on the Push tab\n\nLauncher\n· Lists installed launchers; set default, open one, clear the current default\n\nPush\n· Phone on the same Wi-Fi: scan the QR or type the address\n· Uploaded APKs are checked first, then you choose whether to install\n· Uploaded images are saved to Pictures/AppManagerTV\n· Receive files on phone: scan the code to download reports, CSV and backed-up APKs to your phone")
        put("手機領取檔案", "Receive files on phone")
        put("手機領取", "Receive on phone")
        put("掃碼上傳", "Scan to upload")
        put("手機連接同一 Wi-Fi，掃碼即可下載", "Same Wi-Fi as the TV; scan to download")
        put("正在準備推送服務…", "Preparing the push service…")
        put("可下載的檔案", "Files available to download")
        put("推送服務尚未啟動", "Push service has not started yet")
        put("在手機瀏覽器開啟上方網址，或直接掃描左側二維碼。", "Open the address above in your phone browser, or scan the QR code on the left.")
        put("電視上暫時沒有可領取的檔案。\n請先在「應用」備份 APK，或於設定匯出報告／CSV。", "Nothing on the TV to receive yet.\nBack up an APK in Apps, or export a report / CSV in Settings first.")
        put("掃描裝置 · 與已安裝版本比較 · 安裝或刪除", "Scan device · compare versions · install or delete")
        put("APK 管理", "APK manager")
        put("新安裝（電視未裝）", "New install (not on the TV)")
        put("無效安裝包", "Invalid package")
        put("刪除檔案", "Delete file")
        put("刪除安裝包", "Delete installer")
        put("無效的安裝包，無法安裝", "Invalid package, cannot install")
        put("刪除失敗，可能沒有權限（請開啟「所有檔案存取」）", "Delete failed — probably no permission (turn on All files access)")
    }

    private val FRAG: Array<Array<String>> = arrayOf(
        arrayOf("已寫入安裝記錄，可於「應用 → 安裝記錄」查看", "written to the install log (Apps → Install log)"),
        arrayOf(" · 已寫入安裝記錄，可於「應用 → 安裝記錄」查看", " · written to the install log (Apps → Install log)"),
        arrayOf("儲存空間清理：", "Storage cleanup: "),
        arrayOf("會永久刪除以下 ", "This permanently deletes the following "),
        arrayOf(" 項，刪除後無法復原：", " item(s); it cannot be undone:"),
        arrayOf("合計可釋放約 ", "Frees about "),
        arrayOf("已刪除 ", "Deleted "),
        arrayOf(" 個檔案、", " file(s), "),
        arrayOf(" 個空資料夾，釋放 ", " empty folder(s), freed "),
        arrayOf(" 項刪除失敗（可能沒有權限）", " item(s) could not be deleted (probably no permission)"),
        arrayOf("刪除檔案：", "Delete file: "),
        arrayOf("刪除空資料夾：", "Delete empty folder: "),
        arrayOf("刪除重複副本：", "Delete duplicate copy: "),
        arrayOf("另有 ", "and "),
        arrayOf(" 項", " more"),
        arrayOf(" · 合計 ", " · total "),
        arrayOf("（按 OK 選擇安裝或刪除）", "(press OK to install or delete)"),
        arrayOf("可升級 · 已裝 ", "Upgrade · installed "),
        arrayOf("同版本 · 已裝 ", "Same version · installed "),
        arrayOf("舊版本 · 已裝 ", "Older version · installed "),
        arrayOf("會永久刪除這個檔案，刪除後無法復原。", "This permanently deletes the file; it cannot be undone."),
        arrayOf("已刪除：", "Deleted: "),
        arrayOf("ACTION_VIEW 失敗，改 ACTION_INSTALL_PACKAGE 成功", "ACTION_VIEW failed; ACTION_INSTALL_PACKAGE worked"),
        arrayOf("\n位置：Downloads/AppManagerTV/backup", "\nLocation: Downloads/AppManagerTV/backup"),
        arrayOf("）→ Downloads/AppManagerTV/backup", ") → Downloads/AppManagerTV/backup"),
        arrayOf("，部分項目無法刪除（請開啟「所有檔案存取」後重試）", ", some items could not be deleted (turn on All files access and retry)"),
        arrayOf("依 APK 實際佔用排序，前 15 名 · 合計 ", "Sorted by real APK usage, top 15 · total "),
        arrayOf("sha256 與 Release 報的不符", "sha256 differs from what the release says"),
        arrayOf(" 的預設桌面（可按 HOME 重新選擇）", " default launcher (press HOME to choose again)"),
        arrayOf("（資產被重建過，改以 APK 自身為準）", "(asset was rebuilt, trusting the APK itself)"),
        arrayOf("，部分無法刪除（請開啟「所有檔案存取」後重試）", ", some items could not be deleted (turn on All files access and retry)"),
        arrayOf("下載/AppManagerTV · ", "Downloads/AppManagerTV · "),
        arrayOf("（圖片/AppManagerTV）", " (Pictures/AppManagerTV)"),
        arrayOf(" 沒有可開啟的入口（多數為系統元件）", " has no launchable entry (usually a system component)"),
        arrayOf(" 個背景進程 · 現時可用 ", " background processes · now available "),
        arrayOf(" ≠ Release 報的 ", " ≠ reported by the release "),
        arrayOf("要開「所有檔案存取」先掃得到", "Turn on All files access to scan these"),
        arrayOf("推送服務已就緒 · 端口 ", "Push service ready · port "),
        arrayOf(" 個可開啟應用 · 錯誤=", " launchable apps · error="),
        arrayOf("，請用右邊的系統桌面設定", " — use the system launcher settings"),
        arrayOf("上傳後未安裝的殘留檔案 · ", "Uploads never installed · "),
        arrayOf(" · 設定 → 線上更新", " · Settings → Online update"),
        arrayOf("安全校驗未通過，已停止：", "Safety check failed, stopped: "),
        arrayOf("找不到 release", "release not found"),
        arrayOf("下載資料夾的舊 APK", "Old APKs in Downloads"),
        arrayOf("：目前未掃描到相關內容", ": nothing found to scan"),
        arrayOf(" 未附帶 APK 資產", " has no APK asset"),
        arrayOf("已上傳但未保留的暫存", "Not kept after upload"),
        arrayOf("已卸載應用的資料夾 ", "folders of uninstalled apps · "),
        arrayOf("上傳的安裝包有問題：", "Problem with the uploaded APK: "),
        arrayOf("超過 3 日的安裝包", "Installers older than 3 days"),
        arrayOf("下載資料夾放超過 1 日", "Downloads, older than 1 day"),
        arrayOf("下載資料夾的安裝包", "Installers in Downloads"),
        arrayOf("超過 3 日 · ", "Older than 3 days · "),
        arrayOf("超過 1 日 · ", "Older than 1 day · "),
        arrayOf("  →  最新 v", "  →  latest v"),
        arrayOf(" 個 · 第三方 ", " · third-party "),
        arrayOf("不是有效的 APK", "not a valid APK"),
        arrayOf(" 個 · 下載資料夾 ", " · Downloads: "),
        arrayOf(" 類 · 可清理 ", " groups · cleanable "),
        arrayOf("sha256 不符", "sha256 mismatch"),
        arrayOf("自動檢查發現 v", "Auto-check found v"),
        arrayOf("App 外部暫存", "App external cache"),
        arrayOf("本 App 快取", "App cache"),
        arrayOf("已交系統安裝器：", "Handed to the system installer: "),
        arrayOf(" 類 · 已選 ", " groups · selected "),
        arrayOf("清理完成：釋放 ", "Clean done: freed "),
        arrayOf("內容不是 APK", "content is not an APK"),
        arrayOf("備份完成：成功 ", "Backup done: "),
        arrayOf("已要求系統結束 ", "Asked the system to stop "),
        arrayOf(" 個更新快取檔（", " update cache files ("),
        arrayOf("已是最新版本 v", "Already latest v"),
        arrayOf("安裝包檢查未通過：", "Installer check failed: "),
        arrayOf(" · 推送殘留 ", " · push leftovers "),
        arrayOf(" 個可開啟應用", " launchable apps"),
        arrayOf("已安裝同版本 ", "Same version installed "),
        arrayOf("批量卸載完成：", "Batch uninstall done: "),
        arrayOf(" 個 APK…", " APKs…"),
        arrayOf("APK 本體：", "APK: "),
        arrayOf("TV 版 · ", "TV · "),
        arrayOf("APK 備份 ", "APK backups "),
        arrayOf("推送啟動失敗：", "Push failed to start: "),
        arrayOf("發現新版本 v", "New version found v"),
        arrayOf("：目前未發現可掃描項目", ": nothing found to scan"),
        arrayOf("無法跳轉至卸載頁面：", "Cannot open uninstall page: "),
        arrayOf(" · 可清理 ", " · cleanable "),
        arrayOf("儲存讀數正常（", "Storage reads fine ("),
        arrayOf(" · 安裝包 ", " · installers "),
        arrayOf("所有檔案存取＝", "All files access = "),
        arrayOf("沒有附 APK", "no APK attached"),
        arrayOf("版本不比目前新", "not newer than the installed version"),
        arrayOf("壁紙儲存失敗：", "Wallpaper save failed: "),
        arrayOf(" · 進階資訊", " · advanced info"),
        arrayOf("，但無法安裝：", ", but cannot install: "),
        arrayOf("開安裝器失敗：", "Cannot open the installer: "),
        arrayOf("已取消收藏 ", "Removed favourite "),
        arrayOf(" · 失敗 ", " · failed "),
        arrayOf("介面版本 v", "UI version v"),
        arrayOf(" 個 APK", " APKs"),
        arrayOf("已重新掃描：", "Rescanned: "),
        arrayOf("系統縮圖快取", "Thumbnail cache"),
        arrayOf(" · 檢查=", " · check="),
        arrayOf("降級：已安裝 ", "Downgrade: installed "),
        arrayOf("本應用快取 ", "App cache "),
        arrayOf("本應用匯出 ", "exported by this app: "),
        arrayOf("已重新掃描：", "Rescanned: "),
        arrayOf("服務已啟動：", "Service started: "),
        arrayOf("已要求結束 ", "Asked to end "),
        arrayOf("沒有版本號", "no version number"),
        arrayOf("建立分頁 ", "Building page "),
        arrayOf("更新失敗：", "Update failed: "),
        arrayOf("沒有 APK", "No APK"),
        arrayOf("下載失敗：", "Download failed: "),
        arrayOf("啟動失敗：", "Start failed: "),
        arrayOf("備份失敗：", "Backup failed: "),
        arrayOf("系統拒絕：", "System refused: "),
        arrayOf("檔案不完整", "incomplete file"),
        arrayOf("清理所選（", "Clean selected ("),
        arrayOf("開始備份 ", "Backing up "),
        arrayOf("已儲存壁紙：", "Wallpaper saved: "),
        arrayOf(" · 權限", " · permissions"),
        arrayOf(" 項要注意", " items need attention"),
        arrayOf("校驗通過 ", "Verified "),
        arrayOf("準備安裝 ", "Preparing to install "),
        arrayOf("安裝失敗：", "Install failed: "),
        arrayOf("，無法刪除 ", ", failed "),
        arrayOf("讀取失敗：", "Read failed: "),
        arrayOf("五類掃描：", "Five-group scan: "),
        arrayOf(" → 未選", " → cleared"),
        arrayOf("最新版 v", "Latest v"),
        arrayOf("掃描出錯：", "Scan error: "),
        arrayOf("推送殘留 ", "Push leftovers "),
        arrayOf("更新暫存 ", "Update cache "),
        arrayOf(" → 已選", " → selected"),
        arrayOf("上傳殘留 ", "Upload leftovers "),
        arrayOf("下載不完整", "incomplete download"),
        arrayOf("批量卸載 ", "Batch uninstall "),
        arrayOf("外部暫存 ", "external cache "),
        arrayOf("資料目錄：", "Data dir: "),
        arrayOf(" / 共 ", " / "),
        arrayOf("安裝位置：", "Install location: "),
        arrayOf(" 類有可清理項目", " groups with junk"),
        arrayOf(" 個應用", " apps"),
        arrayOf("，此檔 ", ", this file "),
        arrayOf(" 個檔案", " files"),
        arrayOf("已全選 ", "Selected "),
        arrayOf("已備份 ", "Backed up "),
        arrayOf("接收中：", "Receiving: "),
        arrayOf(" 項設定", " settings"),
        arrayOf(" 類垃圾", " junk groups"),
        arrayOf("位元數 ", "bytes "),
        arrayOf(" 個位置", " locations"),
        arrayOf("：已取消", ": cleared"),
        arrayOf("已安裝 ", "Installed "),
        arrayOf(" 升至 ", " to "),
        arrayOf("已清除 ", "Cleared "),
        arrayOf("下載中 ", "Downloading "),
        arrayOf("網絡錯誤", "network error"),
        arrayOf("無法開啟：", "Cannot open: "),
        arrayOf("無法開啟 ", "Cannot open "),
        arrayOf(" 失敗：", " failed: "),
        arrayOf("已收藏 ", "Favourited "),
        arrayOf("已還原 ", "Restored "),
        arrayOf("已匯出：", "Exported: "),
        arrayOf(" 出錯：", " failed: "),
        arrayOf("推送暫存", "Push cache"),
        arrayOf("已讀到 ", "Found "),
        arrayOf("無法讀取：", "Unreadable: "),
        arrayOf("關鍵字：", "Keyword: "),
        arrayOf("下載 v", "Download v"),
        arrayOf("將篩選：", "Will filter: "),
        arrayOf("（重新安裝）", " (reinstall)"),
        arrayOf("檔案損壞", "file damaged"),
        arrayOf("空間不足", "not enough space"),
        arrayOf("簽名不符", "signature mismatch"),
        arrayOf("包名不符", "package mismatch"),
        arrayOf(" 個可搜", " searchable"),
        arrayOf("解析失敗", "parse failed"),
        arrayOf("目前 v", "Current v"),
        arrayOf(" 可用）", " available)"),
        arrayOf("已清理 ", "Cleaned "),
        arrayOf("找到 ", "Found "),
        arrayOf("已選 ", "Selected "),
        arrayOf("可用 ", "Available "),
        arrayOf("勾選 ", "Tick "),
        arrayOf("已用 ", "Used "),
        arrayOf("顯示 ", "Showing "),
        arrayOf("快取 ", "Cache "),
        arrayOf("拒絕 ", "Rejected "),
        arrayOf("讀到 ", "Read "),
        arrayOf("：已選", ": selected"),
        arrayOf("已選 ", "Selected "),
        arrayOf("霓虹紫", "Neon Violet"),
        arrayOf("當前：", "Current: "),
        arrayOf("日落橙", "Sunset Orange"),
        arrayOf("冰川藍", "Glacier Blue"),
        arrayOf("橫幅藍", "Banner Blue"),
        arrayOf("已掃描 ", "Scanned "),
        arrayOf("用時 ", "Took "),
        arrayOf(" 秒", " s"),
        arrayOf("可節省 ", "Save "),
        arrayOf("空資料夾", "Empty folders"),
        arrayOf("重複安裝包", "Duplicate installers"),
        arrayOf("已達掃描上限", "Scan cap reached"),
        arrayOf("極光青", "Aurora Teal"),
        arrayOf("篩選：", "Filter: "),
        arrayOf("空檔案", "empty file"),
        arrayOf("排序·", "Sort · "),
        arrayOf("收到 ", "Received "),
        arrayOf("錯誤 ", "Error "),
        arrayOf("失敗：", " failed: "),
        arrayOf(" 無", " none"),
        arrayOf("共 ", "Total "),
        arrayOf(" 項", " items"),
        arrayOf("由 ", "From "),
        arrayOf("未開", "off"),
        arrayOf("已開", "on"),
        arrayOf(" 類", " kinds"),
        arrayOf("剩 ", "Free "),
        arrayOf(" 個", " "),
        arrayOf("限流", "rate limited"),
        arrayOf("學習", "Learn"),
        arrayOf(" 個", " "),
        arrayOf("可釋放 ", "reclaimable "),
        arrayOf(" · 已清理所選項目", " · selected items cleaned"),
        arrayOf("→ 改用系統安裝器再試一次", "→ Try again with the system installer"),
        arrayOf("刪除安裝包 ", "Delete installer "),
        arrayOf("下載完成 ", "Downloaded "),
        arrayOf("下載 ", "Download "),
        arrayOf("）", ")"),
        arrayOf("（", "("),
        arrayOf("；", "; "),
        arrayOf("：", ": "),
        arrayOf("｜", " | "),
    )

    /** 逐條對照；未命中就逐段換；仍然未命中便保留原文。 */
    @JvmStatic
    fun of(text: String?): String {
        if (text.isNullOrEmpty()) return text ?: ""
        val hit = EXACT[text]
        if (hit != null) return hit
        var out: String = text
        for (f in FRAG) {
            if (out.indexOf(f[0]) >= 0) out = out.replace(f[0], f[1])
        }
        return out
    }
}
