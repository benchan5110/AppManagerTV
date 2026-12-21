# 應用管家 TV（Android TV 應用管理器）

[![build](https://github.com/benchan5110/AppManagerTV/actions/workflows/build.yml/badge.svg)](https://github.com/benchan5110/AppManagerTV/actions/workflows/build.yml)

從零重寫的電視應用管理器，操作邏輯參考 `com.tv.appmanager`（第三方「我的應用」），
但代碼完全獨立：純 Android Framework、零第三方依賴。v6.1 起唯一會連網的地方是查本 repo 的 GitHub Releases（可關閉），其餘功能全部離線。

- 包名：`com.doubao.tvappmanager`
- 版本：6.1（versionCode 8）
- minSdk 21 / targetSdk 34（compileSdk 34）
- 入口：LAUNCHER + LEANBACK_LAUNCHER（電視桌面直接出現）
- 簽名：v1 + v2 + v3 全簽（Android 5 到 15 都能直接點擊安裝）
- 下載：[Releases](https://github.com/benchan5110/AppManagerTV/releases) 內的 `appmanager-tv-v6.1.apk`

![主界面](docs/v5-main.png)

![詳情浮層](docs/v5-detail.png)

## 這個版本沒有的東西

原作者的 APK 內有廣告模組、友盟統計、積分／打賞對話框、熱更新（HotModuleManager）、
遠端安裝（RemoteInstallManager）。本專案**一行都沒有**，不是「刪掉」而是「不存在」：

| 項目 | 狀態 |
| --- | --- |
| 廣告 | 無 |
| 統計上報 | 無（沒有接入任何統計 SDK） |
| 付款／打賞連結 | 無 |
| 遠端更新檢查 | v6.1 起有，只查 `api.github.com` 上本 repo 的 Releases |
| 積分任務 | 無 |

`aapt2 dump permissions` 只會看到 5 個權限，全部是本機功能所需：

```
QUERY_ALL_PACKAGES                 列出已安裝應用
REQUEST_DELETE_PACKAGES            發起卸載
REQUEST_INSTALL_PACKAGES           以系統安裝器開啟 APK
KILL_BACKGROUND_PROCESSES          強制停止／一鍵清理
WRITE_EXTERNAL_STORAGE (maxSdk 28) Android 9 及以下匯出 APK 用
READ_EXTERNAL_STORAGE (maxSdk 32)   Android 10~12 用 MediaStore 找 APK
MANAGE_EXTERNAL_STORAGE             Android 11+ 掃「下載」資料夾（用戶自己在設定頁開）
```

## v4.1（修正選擇應用／按應用）

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 勾選後高亮一閃就消失、看起來像沒選 | `convertView.setSelected()` 被 GridView（AbsListView）在 layout 時清掉 | 不再用 `state_selected`，改由 `Shapes.cardState()` 直接換「已選／未選」兩組背景 |
| 勾選後應用名好像不見了 | 選中態把文字改成深色，背景一失效就變黑底黑字 | 選中改用強調色文字 + `✓` 前綴 |
| 按一下 OK 有時勾選、有時直接開啟，或長按與短按打架 | 依賴 `onClick` + `onLongClick` 的系統時序 | 卡片自己用 `OnKeyListener` 分辨：短按＝開啟／勾選，按住 550ms＝進入多選 |
| 進入多選後找不到「全選／匯出／卸載」 | 浮島在 GridView 下方，D-pad「下」被列表滾動吃掉 | 最底一行按「下」直接跳到動作列；動作列按「上」回網格 |
| 開啟應用後返回，列表跳回第一格 | 每次 `onResume` 重載後沒有還原位置 | 記 `lastFocusPkg`，重載後 `setSelection()` 回原位並把焦點交回 |
| 勾選後遙控器像沒反應 | `notifyDataSetChanged()` 可能讓焦點掉出網格 | `keepGridFocus()`：焦點不見就補回同一格 |

## v6.1（內建線上更新）

App 自己查 `github.com/benchan5110/AppManagerTV` 的 Releases，有新版本就在設定頁一鍵下載並安裝，
不用再手動搬 APK 去電視。

- `UpdateChecker.java`：`HttpURLConnection` 打 `GET /repos/benchan5110/AppManagerTV/releases/latest`，
  用 `org.json`（Framework 內建，不是第三方）解 `tag_name` 與 `assets[]`，揀 `.apk` 資產。
- 版本比較逐段比數字，不是字典序——否則 `6.10` 會被判成比 `6.9` 舊。
- 下載到 `getCacheDir()/update.apk`，帶百分比進度，完成後交 `ApkProvider` + 系統安裝器。
- 設定 → 更新：狀態文字（目前版本／發現新版本／下載中 %／失敗原因）＋一顆動作鍵，
  同一顆鍵會按狀態切換「檢查更新」→「下載並安裝」。
- 啟動 1.5 秒後自動檢查（設定可關）；發現新版本只彈一次 toast，不會打斷操作。

權限變化：多了 `INTERNET` 與 `ACCESS_NETWORK_STATE`。這是整個專案第一次申請網路權限，
但只用於 `api.github.com` 這一個網域，沒有廣告、統計、remote config 任何其他連線。
不想它連網就把「啟動時自動檢查」關掉（手動按檢查才會連）。
## v6（修 Android 11+ 的致命 BUG + 大更新）

### 最關鍵的一修：安裝／升級通道在 Android 11+ 是死的

v5 的「安裝 APK」用 `File.listFiles()` 直接掃 `/sdcard/Download`。由 Android 11（API 30）起，
`targetSdk 30+` 的應用受分區儲存限制，這行會回空陣列或只見到自己建的檔——
也就是說在 2021 年之後的電視上，整個「本機升級」功能其實一個 APK 都找不到，
而且失敗得無聲無息（畫面只顯示「找不到 APK」）。

v6 改成三個入口並存：

| 入口 | 原理 | 需要權限 |
| --- | --- | --- |
| MediaStore 查詢 | `MediaStore.Files` 用 `DISPLAY_NAME LIKE '%.apk'` 查系統索引，拿到 `content://` URI 直接交安裝器 | Android 10~12 需 `READ_EXTERNAL_STORAGE` |
| File 掃描 | 傳統目錄走訪，USB 隨身碟／AppBackup 靠這條 | Android 11+ 需「所有檔案存取」 |
| 手動選擇 | `ACTION_OPEN_DOCUMENT` 系統文件選擇器，拿回 URI 直接安裝 | **完全不需要權限** |

安裝層多了兩顆按鈕：「開啟檔案權限」（跳 `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`）
同「手動選擇」。三者結果按路徑合併去重，並把掃描搬到背景執行緒——
之前 120 個檔的 I/O 全在主線程，弱 CPU 的電視會卡住一兩秒。

### 其他修正

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 批次卸載時在系統對話框按「取消」，之後仍然一個接一個彈下一個 | `onResume` 只判斷佇列非空就續跑，沒檢查這一個是否真的卸掉了 | 記 `uninstallCurrent`，回前台先 `getPackageInfo` 檢查；仍在 = 用戶取消 → `cancelUninstallQueue()` |
| 詳情／安裝浮層開著時按 1~5 會偷偷切換背景分類 | `anyOverlayOpen`／`overlayOpen` 沒納入 v5 新增的兩個浮層 | 加進判斷，MENU 也一併擋 |
| 搜尋結果看不到收藏星號 | `searchAdapter` 從沒 `setFavs()` | 建立時與切換收藏時都同步 |
| 從「所有檔案存取」設定頁回來，畫面狀態沒更新 | `onResume` 沒處理 | 安裝層開著就更新授權按鈕並自動重掃 |
| 系統未允許「安裝未知應用」時，按 APK 只彈一句錯誤 | 沒檢查 `canRequestPackageInstalls()` | 先檢查，未允許就說明並直接跳到該設定頁 |

### 新功能

- **APK 列表直接標版本關係**：每個 APK 讀 `getPackageArchiveInfo()` 與已安裝版本比對，
  顯示「由 5.0 升到 6.0」／「新安裝 · 6.0」／「已安裝同版本（重裝）」／「降版：已裝 6.0，此檔 5.0」。
  升級前一眼看出會不會降版，不用先裝了才後悔。
- **應用大小排行**：設定 → 關於 → 「應用大小排行」，前 15 名用方塊字元畫橫條 + 合計佔用。
## v5（UI 大改 + 安裝／升級 + 收藏）

**參考對象**：原 App「應用管家 TV 版」本身用中央彈出詳情卡（icon／名稱／版本 + 圖示按鈕），
Google TV「應用程式」頁則是左網格 + 右詳情（Open／Force stop／Uninstall／Storage used）。
兩者共同點是「詳情不長期佔用一欄」，所以 v5 把 v4 釘死的 304dp 右側欄拆掉。

| 項目 | v4 | v5 |
| --- | --- | --- |
| 詳情面板 | 固定在右側，佔 304dp，網格只有 5 列 | 中央浮層（760dp 寬），網格拿回全寬，自動 5/6/7 列 |
| 卡片按 OK | 直接啟動應用（容易誤觸） | 開詳情浮層，預設焦點在「開啟」；要開要再按一次 |
| 品牌列 | 清理／設定／搜尋 | 加第 4 顆「安裝」，計數改成「N 個應用 · 已用 X / Y」 |
| 詳情按鈕 | 三行兩欄（6 顆） | 四行兩欄（8 顆）：開啟｜匯出、停止｜權限、資訊｜卸載、收藏｜關閉 |
| 收藏 | 無 | ★ 排最前（穩定排序），名稱前加 `★ ` |
| 安裝 APK | 無 | 新層：掃描 `/sdcard`、`Download`、`AppBackup`、各外接卷，點擊交系統安裝器 |

**「安裝 APK」＝本機升級通道**：把新版本 APK 放進電視的下載資料夾或 USB 隨身碟，
在這層點它 → 系統安裝器 → 覆蓋安裝、版本更新、資料保留。全程不聯網，
v6.1 起多了 `INTERNET`（僅用於檢查更新與下載 Release 的 APK）。

**v5 修的 BUG**

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 批次卸載按 BACK 之後，安裝器還在一個接一個彈 | 卸載佇列沒有中止旗標 | 加 `uninstallActive`，BACK 走 `cancelUninstallQueue()`，`onResume` 只在旗標為真時續跑 |
| 從搜尋層點結果，詳情看不到 | `searchOverlay` 疊在 `detailOverlay` 之上 | 點結果先 `hideSearch()` 再開詳情 |
| 關掉詳情再開另一個應用，還看到上一個的資料 | `hideDetail()` 沒清 `currentDetailPkg` | 關閉時設 null |
| BACK 要按很多次才退出 | 各層沒有統一關閉順序 | 統一：資訊 → 詳情 → 安裝 → 設定 → 搜尋 → 取消卸載 → 退出多選 → 退出 App |
| D-pad 移焦點就彈詳情 | `onFocus` 直接刷新詳情 | `onFocus` 只記 `lastFocusPkg`，詳情只由 OK 觸發 |
| 應用被卸載後詳情浮層還掛著 | `applyCategory()` 無條件重建 | 只在詳情開著且該應用已不存在時 `hideDetail()` |

## 功能

| 分類 | 內容 |
| --- | --- |
| 瀏覽 | 全部／最近使用／系統／第三方／已停用，頂部 tab 切換，GridView 虛擬滾動 |
| 搜尋 | 名稱或包名即時過濾，輸入法由系統提供 |
| 排序 | 名稱、大小（大到小）、安裝時間（新到舊），收藏優先，記憶上次選擇 |
| 多選 | 長按 OK 進入，OK 勾選／取消，全選、批次匯出、批次卸載（底部浮島動作列） |
| 匯出 APK | 單個或批次，寫到 `Download/AppBackup`，檔名 `名稱_包名.apk` |
| 安裝 APK | 掃描下載夾／USB／AppBackup，點擊交系統安裝器（＝本機覆蓋升級） |
| 管理 | 開啟、系統資訊、強制停止、一鍵清理背景、權限清單、卸載、收藏 |
| 外觀 | 四套主題、每行 5/6/7 列（或自動）、卡片可顯示大小、聚焦動效可關 |
| 啟動 | 可設定啟動時停在「全部／第三方／最近」 |
| 按鍵 | 數字鍵 1~5 切分類、MENU 開設定、BACK 逐層返回 |

## v4 相對 v3 的改動

**資料層（真正的效能優化）**

- 舊版每個應用要 3 次 IPC（launchIntent、getPackageInfo、getApplicationEnabledSetting），
  100 個應用約 300 次，電視機 CPU 弱所以會拖。
- v4 固定 3 次總量：`getInstalledPackages(0)` 一次拿齊版本／安裝時間，再加兩次
  `queryIntentActivities`（LAUNCHER 與 LEANBACK_LAUNCHER，API 24+ 帶 `MATCH_DISABLED_COMPONENTS`）
  建可啟動集合。停用判斷改用 `!ai.enabled`。
- 版本號、大小（base + split 合計）全部預先算進 `AppEntry`，詳情頁不再發 IPC。

**UI 大改**

- 左側 168dp 分類欄整個移除 → 改成頂部 tab 列（5 個 tab + 右側快捷提示），
  把 168dp 寬度還給卡片網格。
- 品牌列：46dp logo + 標題 + 應用計數 + 清理／設定／搜尋 三顆按鈕。
- 卡片放大：icon 60dp、卡片高 156dp、圓角 20、名稱 12.5sp；可選顯示大小副標。
- 詳情頁重做：標頭（icon 58 + 名稱 + 包名）→ 2×2 統計小卡（版本／大小／安裝／類型）
  → 分隔線 → 三行兩欄按鈕（開啟｜匯出 APK、停止｜權限、資訊｜卸載），卸載用 danger 色。
- 多選列改成底部浮島（左右 36dp 邊距、圓角 26）。
- 設定頁分三段：外觀（主題／每行卡片／顯示大小／聚焦動效）、
  行為（排序／啟動分類）、關於。

**BUG 修正**

- 詳情頁不會再被資料重載搶回第一個應用（記 `currentDetailPkg`，只有該應用不存在才換）。
- 離開多選後焦點確實回到網格（`focusGrid()`，刪掉原本寫錯的 `isInSelectionBar`/`isChild` 判斷）。
- 圖示預取改用獨立單線程 + 延遲 220ms + 世代號，不再跟正在顯示的圖示搶那兩個線程；
  快速切分類時舊批次自動作廢。
- 同一個應用連續聚焦不再重建詳情 view（D-pad 掃過幾十張卡只建一次）。
- 系統資訊層關閉後依來源回到設定層或網格（`INFO_FROM_MAIN` / `INFO_FROM_SETTINGS`）。
- 全域 overlay 開著時不攔數字鍵。
- 設定 box 包進 ScrollView（寬 820dp），小屏電視不會被切掉。

## 目錄

```
AndroidManifest.xml
build.ps1                     # 七步建置：aapt2 → javac → d8 → 塞 dex → zipalign → apksigner
debug.keystore                # alias appmanager / 密碼 android
res/layout/activity_main.xml  # 品牌列 + tabBar + GridView + 詳情(ScrollView) + 多選浮島 + overlay
res/values/*                  # 顏色、字串（全繁體）、主題
res/drawable-nodpi/*          # ic_launcher.png、tv_banner.png
src/com/doubao/tvappmanager/
  MainActivity.java   畫面組裝、tab、搜尋、設定、多選、匯出、按鍵分發
  AppRepository.java  PackageManager 掃描（3 次 IPC）、排序、最近使用、強制停止、權限查詢
  AppEntry.java       資料模型（含 sourceDir、版本號、可啟動／停用旗標）
  AppAdapter.java     GridView 適配器（回收 + 多選 + 四態背景）
  IconLoader.java     非同步圖示 + LruCache(160) + 世代號 prefetch
  BackupHelper.java   匯出 APK（分流派：MediaStore / 直寫公共目錄）
  BackupModern.java   Android 10+ 的 MediaStore 實作（獨立類，避免舊機載入）
  Theme.java          四套主題、持久化
  Shapes.java         圓角／描邊／漸層 drawable 生成
  Ui.java             dp 換算、大小、日期
  ApkFinder.java      掃描下載夾／USB／AppBackup 內可安裝的 APK（上限 80，依時間倒序）
  ApkProvider.java    純 Framework ContentProvider，只放行 .apk，供系統安裝器讀取
```

## 升級到新版（不需要 ADB）

1. 把新的 `应用管家TV_vX.apk` 放進電視的 `Download`，或 USB 隨身碟根目錄。
2. 開本 App → 右上「安裝」→ 選那個 APK。
3. 系統問「要更新此應用程式嗎」→ 安裝。資料（主題／排序／收藏）全部保留。

因為簽名 keystore 固定不變，可以直接覆蓋安裝；不需要先卸載，也不需要電腦。

## 建置

```powershell
cd AppManagerTV
pwsh -NoProfile -File .\build.ps1
```

需要 JDK 17 與 Android SDK（platforms;android-34、build-tools;34.0.0）。
`apksigner --out` 只餵 ASCII 路徑，中文檔名由 PowerShell 最後複製。

## 安裝（不需要 ADB）

1. 把 `应用管家TV_v5.0.apk` 放到 USB 隨身碟根目錄。
2. 電視插上隨身碟 → 開「檔案管理／媒體瀏覽器」→ 點 APK。
3. 首次會提示「未知來源」，允許該檔案管理器安裝即可。

或：電視瀏覽器開 APK 的下載鏈接下載後點安裝；也可以用手機的「傳檔案到 TV」類 App。

## 已知限制

- 未在實機／模擬器跑過，只做靜態驗證（`apksigner verify`、`aapt2 dump badging/permissions`）。
- 匯出只會拿到 base.apk；用 split APK 的應用（部分商店版）匯出後未必能單獨安裝。
- 批次卸載是逐個呼叫系統卸載對話框（Android 不允許第三方靜默卸載）。
- 停用／啟用應用需要系統簽名權限，第三方做不到，所以「已停用」只列出、不提供切換。





