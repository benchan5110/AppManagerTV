# 應用管家 TV

[![build](https://github.com/benchan5110/AppManagerTV/actions/workflows/build.yml/badge.svg)](https://github.com/benchan5110/AppManagerTV/actions/workflows/build.yml)
[![release](https://img.shields.io/github/v/release/benchan5110/AppManagerTV?label=release)](https://github.com/benchan5110/AppManagerTV/releases/latest)
[![platform](https://img.shields.io/badge/Android%20TV-5.0%20~%2015-3DDC84)](https://github.com/benchan5110/AppManagerTV/releases/latest)
[![size](https://img.shields.io/badge/APK-490%20KB-blue)](https://github.com/benchan5110/AppManagerTV/releases/latest)

**應用管家 TV（AppManagerTV）** 是一個專為 Android TV／電視盒子而設的本機應用管理工具：一個 APK 看清電視裝了什麼、佔幾多空間、幾時裝、由邊個裝，並可直接管理、備份、清理與更新——全程一隻遙控器操作，不需要 ADB，不需要 root，也不需要電腦。

- **遙控器優先** —— 由首頁到每個浮層都以 D-pad 設計：方向鍵逐項移動、OK 確認、返回關層、MENU 開設定；數字鍵 1~5 直接切分類。
- **唔使駁電腦、唔使 ADB** —— 一般 APK 安裝即可；想裝新 APK 又冇 USB？開「推送中心」，電視出 QR，手機同一個 Wi-Fi 掃碼上傳即裝。
- **本機、零第三方依賴** —— 純 Android Framework、100% Kotlin（零 `.java`），無支援庫、無廣告 SDK、無分析服務，整包約 498 KB。
- **六套外觀主題、三種語言** —— 極光青／霓虹紫／冰川藍／日落橙／橫幅藍／琥珀金；繁體中文、简体中文、English 即時切換，亦可跟隨系統。
- **主要功能** —— 應用清單與詳情、批量管理／卸載、APK 管理與匯出備份、儲存空間環圖與空間分析、五類垃圾清理、應用清單 CSV 與設定備份還原、推送中心（掃碼上傳 APK／圖片、手機端管理、手機領取檔案）、桌面管理、設備診斷、內建線上更新。
- 包名 `com.doubao.tvappmanager`｜v9.9.54（versionCode 82）｜Android 5.0 ~ 15（minSdk 21 / targetSdk 34）
## 下載

到 [**Releases**](https://github.com/benchan5110/AppManagerTV/releases/latest) 下載 `AppManagerTV-9.9.54.apk`（約 500 KB），同一頁另有 `AppManagerTV-9.9.54-src.zip`（同版原始碼，不含建置產物）。
簽名 v1 + v2 + v3 全簽，Android 5.0 到 15 都可以直接點擊安裝。

想經 Wi-Fi 裝？開 App → 設定 → 工具 → **推送中心**，手機掃碼上傳，唔使 USB 唔使 ADB。

## 安裝（三種方式，都不需要電腦）

1. **USB**：把 APK 放進隨身碟根目錄 → 電視插上 → 開檔案管理器 → 點 APK
2. **電視內下載**：用電視瀏覽器開 Release 頁下載 → 通知欄／檔案管理器點它
3. **手機推送**：用「傳檔案到 TV」類 App 丟進電視 `Download`

首次會提示「未知來源」，允許該檔案管理器安裝即可。
因為 keystore 固定不變，新版本可以**直接覆蓋安裝**，主題／排序／收藏全部保留，不用先卸載。

## 功能

| 分類 | 內容 |
| --- | --- |
| 瀏覽 | 全部／最近使用／系統／第三方／已停用，頂部 tab 切換，GridView 虛擬滾動 |
| 詳情 | 中央浮層：圖示、版本、大小、安裝日期，2×2 統計卡 + 動作鍵；另有「進階資訊」（安裝來源、SDK、簽名、ABI、UID、dataDir）與權限清單（v8.0） |
| 資料 | 儲存空間環圖（總量／應用／可用＋前 8 大）、應用清單出 CSV、設定備份／還原，全部寫到 `Downloads/AppManagerTV`（v8.0）｜
| 搜尋 | 名稱或包名即時過濾，用系統輸入法 |
| 排序 | 名稱、大小（大到小）、安裝時間（新到舊），收藏優先，記憶上次選擇 |
| 多選 | 長按 OK 進入，OK 勾選，全選／批次匯出／批次卸載（底部浮島） |
| 匯出 APK | 單個或批次，寫到 `Download/AppBackup`，檔名 `名稱_包名.apk` |
| 安裝 APK | 「APK 管理」：掃下載夾／USB／備份目錄，標明「新安裝／可升級／同版本／舊版本」；按 OK 可揀安裝或刪除檔案（v9.9.33 加刪除與狀態標籤） |
| 管理 | 開啟、系統資訊、強制停止、一鍵清背景、權限清單、卸載、收藏 |
| 外觀 | 六套主題（極光青／霓虹紫／冰川藍／日落橙／橫幅藍／琥珀金）、畫面縮放（自動／偏小／標準／偏大／關閉）、每行 4/5/6 列或自動（預設 5 列）、顯示大小、聚焦動效 |
| 語言 | 跟隨系統／繁體中文／简体中文／English 四選一，選完即時重載介面（v7.0 新增，v9.9.1 加簡體） |
| 更新 | 查本 repo 的 Releases；面板顯示版本對比與改動說明、續傳下載（顯示速度與剩餘時間）、三重校驗後交系統安裝；設定頁可看更新暫存大小並一鍵清除（可關自動檢查） |
| 工具（v9.8） | 推送中心（掃碼上傳 APK／圖片、手機端管理電視應用、貼下載連結由電視自己抓、手機頁同步顯示安裝狀態；v9.9.33 加「手機領取檔案」：手機掃碼下載電視匯出的報告／CSV／備份 APK）、桌面管理（候選桌面／預設／清除預設）、垃圾清理（五類逐項勾選，可逐包核對卸載殘留）、設備診斷（可匯出 txt） |

## 介面一覽（v9.9.54）

> 以下為照程式碼還原的介面示意圖（非實機截圖），以 1920×1080 電視畫面比例繪製。

| 首頁（橫幅藍主題） | 應用清單（極光青） |
| --- | --- |
| ![首頁](docs/main.jpg) | ![應用清單](docs/apps.jpg) |
| **垃圾清理** | **設定（外觀，6 套配色）** |
| ![垃圾清理](docs/clean.jpg) | ![設定](docs/settings.jpg) |
| **儲存空間分析（勾選清理／全選快捷鍵／匯出報告）** | **搜尋應用（遙控器螢幕鍵盤）** |
| ![儲存空間分析](docs/storage.jpg) | ![搜尋應用鍵盤](docs/search.jpg) |

## 中英切換（v7.0 起，v9.9.1 加簡體）

設定 → **語言**，四顆 chip：

| 選項 | 行為 |
| --- | --- |
| 跟隨系統 | 電視是中文就中文，是英文就英文（預設） |
| 繁體中文 | 一律繁體中文，不理系統語言 |
| 简体中文 | 一律簡體中文；連手機掃碼頁的文案都一併轉簡體 |
| English | 一律英文 |

選完**即時重建介面**，並自動回到設定頁（不會把你踢回主畫面）；選擇寫進
`SharedPreferences("appmgr").lang_mode`，重開 App 依然生效。

實作見 `Lang.kt` 二十行：把 `Configuration` 複製一份、`setLocale` 之後用
`createConfigurationContext()` 包一層 Context，`App`（Application）與 `DemoShell`
都在 `attachBaseContext` 各包一次，所以連 `getApplicationContext().getString()` 都是同一語言。
所有文案已從 Java 硬編碼搬進 `res/values/strings.xml`（繁體，304 條）、
`res/values-zh-rCN/strings.xml`（簡體，由繁體逐字轉出）與 `res/values-en/strings.xml`
（English，304 條一一對應），換語言不需要重新編譯資源。手機掃碼頁的文案寫死在 `PushCenter` 裡，
簡體模式由 `Hans.kt` 的字表在輸出前轉一次。

> 注意：**桌面／啟動器上顯示的 App 名稱**由系統語言決定（Android 的 manifest label 不跟 App 內設定），
> App 內部所有畫面才是跟這裡的選擇。

## 依電視解像度自適應（v7.2 起）

同一個 APK，落到不同電視上介面大小可以差一倍——因為 Android 交出來的「邏輯寬度」不一致：
1920×1080 面板可能回報 320dpi（＝960dp 寬），也可能回報 240dpi（＝1280dp 寬），
4K 面板甚至可能回報 1920dp 寬。v7.2 起會在啟動時量一次，然後把密度改寫成合適值。

設定 → **外觀 → 畫面縮放**：

| 選項 | 目標邏輯寬 | 說明 |
| --- | --- | --- |
| 自動（預設） | 940~1120dp 之間就唔插手；超出就拉到 1000dp | 4K 電視會由 1920dp 收到 1000dp（介面放大近一倍）；撞到超細邏輯寬的盒子會拉到 940dp，按鈕不再被切 |
| 偏小 | 1100dp | 想要一屏睇多幾行、字細一點 |
| 標準 | 1000dp | 固定用標準密度 |
| 偏大 | 940dp | 字最大（已經是版面能承受的下限，再細就會切走 900dp 設定面板） |
| 關閉 | — | 完全用電視回報的密度（等於 v7.1 行為） |

設定頁會直接顯示電視回報的數字，例如
`電視回報 3840×2160 px · 320 dpi → 介面約 1000×563 dp`，出問題時一眼看到實際值。

實作（`UiScale.kt`，約 150 行）：

```	ext
新dpi = 真實像素寬 × 160 ÷ 目標邏輯寬
cfg.densityDpi = 新dpi;
cfg.screenWidthDp / screenHeightDp / smallestScreenWidthDp = 按新密度重算;
return base.createConfigurationContext(cfg);   // 在 attachBaseContext，早過 setContentView
```

關鍵是**同時**改 `screenWidthDp` 等三個欄位：系統只認 `densityDpi`，不會幫你重算這三個值，
漏了就會出現「xml 用新密度、程式用舊 dp」的分裂。改完之後 xml 的 `860dp` 面板與程式算的 dp
終於用同一把尺，`f = widthDp / 960` 那層補償也自然回到 1 附近。

> 這改的是 **App 自己看到的密度**，不是電視的 HDMI 輸出解像度——App 無權改系統顯示模式，
> 要 4K/1080p 輸出仍然要去電視設定。這樣做的好處是：不論電視輸出什麼，介面比例都一致。
## 內建線上更新（v6.1 起，v7.1 重寫）

> **v9.9.2**：下載不再只靠 `github.com` 一條線。實測個別寬頻／盒子 DNS 只擋了這一條，查得到新版本但下載永遠失敗；現在會依次試 `github.com` → `api.github.com` 的資產位址 → 兩個 ghproxy 鏡像，同一條線斷了可以續傳，全失敗才報錯並列出每條線的原因。

不用再手動搬 APK 去電視。開法：設定 → 更新 → 開更新面板。

### 面板看得到什麼

- **版本對比**：目前 `7.0` → 最新 `7.1`，附 APK 大小
- **這一版改了什麼**：直接把 Release 說明渲染出來（markdown 會先清成純文字，表格壓成 `a · b`）
- **下載進度**：`下載中 42%（166 KB / 394 KB）`＋進度條；可中途取消，下次**續傳**
- **四顆鍵**：下載並安裝／取消下載、關閉、重新檢查、開啟 Release 頁

### 為什麼重寫（舊版在電視上報「剖析套件時發生問題」）

舊版（v6.1~v7.0）把「下載完的檔案」直接交系統安裝器，問題出在我們自己這一邊：

| 舊做法 | 為什麼會炸 | 新做法 |
| --- | --- | --- |
| 只驗「長度 > 0」與 `PK\x03\x04` | CDN 斷流／回 HTML 錯誤頁時，位元數對不上但檔頭仍在 | 位元數 → **GitHub 提供的 sha256 digest** → **`getPackageArchiveInfo()` 真的解析得開**，三關全過才准安裝 |
| 存 `getCacheDir()` | 空間緊張時系統會清 cache，交給安裝器的 `content://` 就指向空檔 | 存 `getFilesDir()`（不會被當 cache 清），先寫 `.part`，完成才改名 |
| 一次下載到底，斷了重來 | 電視 Wi-Fi 不穩，400 KB 也可能斷 | HTTP `Range` 續傳，斷了下次接著下 |
| `ACTION_VIEW` + `ApkProvider` 串流 | 中間任何一環（grant、欄名、串流長度）出錯，系統只回一句「problem parsing the package」，我們拿不到原因 | 改用 **`PackageInstaller` session**：把位元組直接寫進 session，不經別的 App 讀檔；成敗由 `InstallReceiver` 收到 `STATUS_*`＋`STATUS_MESSAGE` |
| 版本比較只看 tag | tag 寫錯就誤判 | 再比 APK 內的 `versionCode`，不比目前大就拒裝 |
| 每次開 App 都打一次 API | GitHub 未登入 API 每 IP 每小時 60 次，容易撞 403 | 查詢結果快取 5 分鐘；被限流／斷網時退回 24 小時內的舊資料，安靜降級 |

安裝失敗現在會講原因，例如：

- `簽名衝突：這部機上的版本不是同一把金鑰簽的，要先卸載舊版`
- `空間不足`
- `APK 無效（檔案損壞或不是 APK）`
- `被系統阻擋（多數是「未知來源」未允許）`

### 實作位置

- `Updater.kt`：查 Releases（含快取與 markdown 清理）、續傳下載、三重校驗、`compareVersion()`
- `InstallReceiver.kt`：`PackageInstaller` 的 `STATUS_*` → 可翻譯的 toast
- 面板：`res/layout/activity_main.xml` 的 `updOverlay`；邏輯在 `DemoShell` 的「線上更新」區段
- 啟動 1.5 秒後自動檢查（可關）；發現新版只彈一次 toast，不中斷操作

想自己 fork 一份用？改 `Updater.kt` 頂部的 `OWNER` / `REPO` / `PKG` 三個常數，再把下面「建置」跑一次就得。

## v9.0：推送中心 · 桌面管理 · 垃圾清理 · 設備診斷

挑了四項電視端最缺、而且**不需要任何新權限**的功能做進來。

### 1. 推送中心（最重要的一項）：手機掃碼，APK 直接落電視

電視上裝 APK，難的從來不是「按安裝」，而是「點樣把檔案弄上去」：USB 要搵線搵檔案管理器，ADB 要開無線調試（本專案一直強調免 ADB）。現在：

1. 設定 → 工具 → **推送中心**，電視出現 QR 與網址（例 `http://192.168.1.115:8080/a7k2m9`）；
2. 手機連同一個 Wi-Fi，相機或任何掃碼 App 掃一下即開上傳頁；
3. 揀 APK（可多選）→ 電視顯示「接收中」，收完自動彈系統安裝器；
4. 圖片也可以傳，會存到 `Pictures/AppManagerTV`（刻意不做「設為桌布」：那要多一條 `SET_WALLPAPER`，為附帶功能多要權限唔值得）。

**安全設計**（用戶一直盯這一塊，所以逐條講）：

| 風險 | 做法 |
| --- | --- |
| 同一個 Wi-Fi 下陌生裝置亂傳 | 網址帶 6 位隨機 token，其他路徑一律 403；每次開頁重新生成 |
| 服務常駐被掃端口 | 只在推送面板開著時監聽，關面板或退出 App 即 `ServerSocket.close()`，無開機自啟 |
| 被當成中轉站／塞大檔 | 單檔上限 300 MB，超即 413；只收 `.apk` 與圖片，其他 415 |
| 檔案寫出目錄 | 檔名先剝路徑與控制字元，一律落在本 App 的 cache |
| 收到壞 APK 照樣交安裝器 | 先過 `SafeInstall.inspectAny`（ZIP 完整／系統真解析／空間夠）；自家更新包再加驗包名、versionCode、簽名 |

**為甚麼不用 multipart**：上傳頁是本專案自己寫的，直接用 `fetch(url, {body: file})` 把原始位元組 POST 過來、檔名放 `X-File-Name`（URL 編碼），伺服器一次串流落盤 —— 不需要寫 multipart 解析器，記憶體佔用與檔案大小無關，300 MB 的檔也不會 OOM。

### 2. QR 碼是自己寫的（`QrCode.kt`）

零第三方依賴的規矩唔可以為這個功能破例，所以照 ISO/IEC 18004 寫了一個 byte mode 編碼器：版本 1~12、ECC L/M、Reed-Solomon 分塊、交錯、定位／時序／校正圖、格式與版本資訊、八個遮罩逐個算罰分取最好。

**怎麼確認它真的對**：本機用 `python-qrcode` 產生參考矩陣，再叫 `QrTest` 印出自己算的矩陣，逐格比對 ——

- 4 組文字 × 2 級 ECC × 8 個遮罩 = **48 組，全部 0 格差異**（連格式資訊位、版本資訊位都對得上）；
- 自動選版／自動選遮罩的路徑，輸出亦等於 `python-qrcode` 在同版本下的其中一個合法矩陣；
- 預覽圖上那個 QR，就是用 App 自己的 `QrCode` 算出來的矩陣畫的（`work/qr_preview.py`）。

RS 分塊表與校正圖座標冇手抄：由 `qrcode.base.rs_blocks()`、`qrcode.util.pattern_position()` 匯出後貼進 Kotlin 原始碼（`work/qr_tables.py`）。

### 3. 桌面管理（`LauncherHub.kt`）

列出所有宣告 `CATEGORY_HOME` 的候選桌面、標出目前預設、按 OK 直接開啟；「設為預設」走 API 29+ 的 `RoleManager` HOME 角色授權畫面，更早版本或 Role 不可用時退回系統「主畫面」設定頁；「清除預設」用 `clearPackagePreferredActivities`。

刻意不做 `addPreferredActivity` 靜默搶預設 —— 那要 `SET_PREFERRED_APPLICATIONS`（系統簽名權限），普通 APK 拿不到，硬寫只會被部分 ROM 當惡意行為。做不到就明說做不到。

### 4. 垃圾清理（清理頁五類掃描）

只掃「確定係垃圾」的五類，每類都寫清楚來源與大小，逐項勾選再刪：

| 分類 | 實際掃什麼 |
| --- | --- |
| 本應用快取 | 快取目錄（排除上傳暫存）＋ `filesDir` 內的更新暫存（`update.apk`／`.part`）＋ App 外部暫存 |
| 上傳殘留 | 手機上傳後未安裝的殘檔：`externalFilesDir/apk`（並相容舊版 `cache/push`）；10 分鐘內改動過的視為正在上傳，不列入 |
| 縮圖快取 | `DCIM/.thumbnails`、`Pictures/.thumbnails`、`Movies/.thumbnails`（相簿會自行重建） |
| 安裝包 | 本應用匯出到 `Downloads/AppManagerTV` 的副本＋下載夾放超過 1 日的 APK；`backup` 子目錄（備份正本）不列入 |
| 卸載殘留 | `Android/data`、`Android/obb` 內已卸載應用的資料夾：逐個包名向系統核對，只有明確「查無此包」才算已卸載，問不到一律保留 |

其他 App 的 `cache` 與沙箱內部檔案一律不碰。Android 11+ 要讀 `Android/data` 與下載夾需「所有檔案存取」；未開時對應分類會直接寫明「需開啟「所有檔案存取」權限方可掃描」，不會假裝「暫無可清理項目」。清除卸載殘留會先彈確認框（刪除後無法復原）。

### 5. 設備診斷（`DemoShell` 內）

解像度、dpi、介面縮放模式、儲存（已用／總量／可用）、記憶體、預設桌面與候選清單、應用統計、本 App 狀態（安全更新／所有檔案存取／推送端口），可一鍵匯出 `Downloads/AppManagerTV/tv_report_*.txt` —— 報問題時直接把這個檔傳過來，唔使再猜「你部機係乜」。

## v8.1 修了什麼（更新流程）

電視上撞到的情況：面板寫住「目前 8.0（已是最新）」，但「下載並安裝」仍然是可按的淺色正常鍵；
一按就真的落載同一個 `versionCode 15`，落到機前被安裝前檢查擋住，畫面彈紅字
`失敗：下載到的版本不比目前新（code 15 ≤ 15）` —— 明明乜都唔需要做，卻好似壞了。

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 已是最新仍可按下載 | `renderUpdateUi` 的 `canDownload` 只排除「檢查中／已交安裝器」，沒有排除「已是最新」 | 新增 `alreadyLatest()`（狀態為最新，或伺服器版本逐段比對 ≤ 目前），主鍵改顯示「已是最新」並鎖住 |
| 按下去照樣落載 | `onUpdMain` → `startDownload` 沒有任何版本閘 | 兩處都先問 `alreadyLatest()`，中了就只 toast「已是最新版本」，不發任何請求 |
| 同版本落到機被判成錯誤 | `preflight` 回 `E_OLD` 就一律走紅字錯誤分支 | `E_OLD` 改為收成 `UPD_LATEST`：刪走 `update.apk` 與 `.part`、清掉覆寫文字、更新暫存數字，靜靜回到「已是最新」 |

其餘流程（Release 查詢、續傳下載、位元數＋SHA-256＋解析三重校驗、簽名比對、三段式交付）完全冇改。
字串 247 → 248 條（新增 `upd_btn_latest`）。
## v8.0 超級大改版（儲存、資訊、備份）

這一版一次加四個新功能，全部係「電視上用得到但原本睇唔到」的東西，而且照舊零依賴、唔加權限。

### 1. 儲存空間總覽（`DemoShell` 內）

設定 → 資料 → **儲存空間總覽**：自繪環圖 + 數字 + 前 8 大。

| 區塊 | 內容 |
| --- | --- |
| 環圖 | 三段弧：應用實心強調色、其他已用同色 40%、底色為軌道；中央顯示百分比與 `已用 / 總容量` |
| 右側 | 總容量、已用、應用程式合計（N 個）、可用 |
| 下方 | 按大小取前 8 名，`■/·` 十分格條 + 名稱 + 大小 |

數字來源：`StatFs(Environment.getDataDirectory())` 取 total/free，應用合計係把 `allApps` 的
base + split 大小累加。環圖係自繪 `View`（`onDraw` 用 `Canvas.drawArc` 三段），
所以唔需要引入任何圖表庫，APK 只多幾 KB。

### 2. 進階應用資訊（`DemoShell` 內）

詳情頁新增 **進階資訊**（原本的「系統資訊」保留）：

| 欄位 | 怎樣拿 |
| --- | --- |
| 安裝來源 | `getInstallerPackageName()`；空 = 側載（非商店安裝），若來源是某個 App 會顯示其名稱 |
| SDK | APK 的 `minSdk` / `targetSdk` + 這部電視的 `Build.VERSION.SDK_INT` |
| 首次安裝 / 最後更新 | `PackageInfo.firstInstallTime` / `lastUpdateTime` |
| 簽名 | 簽證書 SHA-256 前 24 位（同 v7.4 安全更新用同一把尺） |
| UID / dataDir | `ApplicationInfo.uid` / `dataDir` |
| CPU ABI | `Build.SUPPORTED_ABIS` |
| 旗標 | system / user / debug / system+update / external / 已停用 |

用途：想知道邊個 App 係側載入、邊個仲係舊 targetSdk（商店會逐步拒收）、
邊個簽名同其他版本唔同，一眼看到。

### 3. 應用清單出 CSV

設定 → 資料 → **匯出清單 CSV**，欄位：

```
Name,Package,Version,VersionCode,Size,Bytes,Installed,Type,State
```

寫到 `Downloads/AppManagerTV/apps_yyyyMMdd_HHmm.csv`，Excel／Numbers 直接開，
用來點算「邊部電視裝咗幾多嘢、邊個版本舊」最方便。

### 4. 設定備份／還原（`SettingsBackup.kt`）

| 動作 | 產物 | 說明 |
| --- | --- | --- |
| 備份設定 | `appmgr_settings_yyyyMMdd_HHmm.json` | 白名單 11 個 key：`theme_index`、`sort_mode`、`cols_mode`、`show_size`、`anim_on`、`start_cat`、`favs`、`auto_update`、`lang_mode`、`ui_scale`、`safe_update` |
| 還原設定 | 用系統文件選擇器（`ACTION_OPEN_DOCUMENT`）揀 JSON | 逐 key 按現有型別還原（Boolean / Integer / String），完成後重開設定頁 |

備份唔含 APK、唔含任何帳號或裝置識別碼，純 UI 偏好；換電視、換 ROM 之後一鍵搬過去。

### 5. 一併修正

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 儲存空間浮層開著時，按 1~5／MENU 會在背後操作 | `dispatchKeyEvent` 與 `anyOverlayOpen()` 未納入新浮層 | 兩處都加入 `storageOverlay`，BACK 優先關它 |
| 從浮層關掉後焦點掉到亂處 | 關閉時未指定下一個焦點 | 關閉後焦點回到設定頁／網格的原位 |

字串 213 → 247 條，中英一一對應；`about_body` 補 v8.0 段。

## v7.4 安全更新（安全更新通道）

你上次在電視拍到的那句 **`There was a problem parsing the package.`** 是系統安裝器講的，
它永遠不會告訴你是哪一環壞 —— 可能是下載殘缺、可能是包名不符、可能是簽名跟機上那版不是同一把 key、
也可能只是這部電視的 Android 版本低過 `minSdk 21`。所以 v7.4 的思路是：
**把所有能事先問清楚的事，全部搬回 App 內先問，問完才准交出去。**

### 安裝前的六關（`SafeInstall.preflight`）

| # | 關卡 | 怎樣驗 | 不過時顯示 |
| --- | --- | --- | --- |
| 1 | ZIP 結構 | `ZipFile` 列完中央目錄（截斷必拋 IOException），並要求有 `AndroidManifest.xml` 與 `classes.dex` | `APK 檔案不完整（原因）` |
| 2 | 系統真解析 | `getPackageArchiveInfo(path, GET_SIGNATURES)` 拿到 `PackageInfo` | `APK 解析失敗` |
| 3 | 包名 | 必須等於 `com.doubao.tvappmanager` | `APK 包名不符（x）` |
| 4 | 版本 | `versionCode` 必須大於現時 | `不比目前新（code x ≤ y）` |
| 5 | **簽名** | APK 簽證書 SHA-256 必須與**已安裝這一份**完全相同 | `簽名不符，已拒絕安裝（前 12 位對比）` |
| 6 | 空間 | `StatFs(filesDir)` 可用 ≥ apk ×2 + 4 MB | `儲存空間不足（free < need）` |

第 5 關是這一版真正的重點：它同時擋住「檔案被換過」與系統那句
`INSTALL_FAILED_UPDATE_INCOMPATIBLE`，而且**在交出去之前**就講清楚，不會再讓電視彈一句廢話。

### 交付安裝改成三段式

1. `PackageInstaller` session（v7.1 起的主路，成功有 `STATUS_*` 回報）
2. 失敗 → `ACTION_INSTALL_PACKAGE` + `setDataAndType(... package-archive)` 帶 content Uri
3. 再失敗 → 提示「已存到 `Downloads/AppManagerTV`，請用電視檔案管理器手動裝」

第 3 段是新的保底：**下載好的 APK 一律另存一份到公共 `Downloads/AppManagerTV/`**。
API 29 起走 `MediaStore.Downloads`（不需要任何儲存權限），之前的版本用公共目錄 + 已有的
`WRITE_EXTERNAL_STORAGE (maxSdk 28)`。所以就算三條安裝路都死，檔案仍然在你手裡。

### UI

- 設定 → 更新：「安全更新」開／關（預設**開**），下面一行講清楚它做什麼
- 更新面板：多一行 `安全更新：開 · 安裝檔另存 Downloads/AppManagerTV`；
  校驗通過後再顯示 `簽名 2270b7a9a301… 與已安裝版本一致`，讓你自己核對是不是同一把 key

字串 202 → 213 條，中英一一對應。

## v7.3 修了什麼（更新鏈路加固）

這一輪沒有新增大功能，全部圍繞一件事：**令更新這條路不再有「明明做了但畫面不知道」的死角**。

### 修的 BUG

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 更新面板開著，按 1~5 會在背後偷偷切分類；按 MENU 更會把設定頁疊在面板上，兩層焦點互相打架 | `dispatchKeyEvent` 的 `overlayOpen` 判斷漏了 `updOverlay` | 把更新面板納入「浮層開著」判斷，數字鍵與 MENU 一併擋掉 |
| 換語言（recreate）或退出 App 之後，排程中的自動檢查、下載進度仍會 post 回主線程，對已 destroy 的 View 動手 | 整個 Activity 冇 `onDestroy`，`ui` Handler 的排程與背景執行緒完全冇收線 | 新增 `onDestroy`：設 `dead` 旗標、`removeCallbacksAndMessages(null)`、取消下載、關掉圖示執行緒；所有 post 回來的 runnable 開頭檢查 `dead` |
| 換一次語言就多留兩個常駐線程，而且它們仍然抓住舊 Activity 的 ImageView | `IconLoader` 的兩個 `ExecutorService` 從來冇 shutdown | 新增 `IconLoader.shutdown()`，並在 `load()`／回呼裡檢查 `stopped` |
| 安裝完（或按了取消）再開面板，狀態永遠停在「已交給系統安裝器」，唔知到底裝成未 | `InstallReceiver` 只 toast，Activity 冇把結果寫回狀態機 | `onResume` 見到 `UPD_INSTALLING` 就延 900ms 核對真實 `versionCode`：已升級 → 「已是最新」；未升級 → 「安裝未完成，可重試」 |
| 已交安裝器後主鍵仍然可按，會把同一版重新下載一次 | `canDownload` 只排除 `UPD_CHECKING` | 同時排除 `UPD_INSTALLING` |
| 資訊層（關於／排行）由更新面板開出來時，關掉之後焦點掉到後面的網格 | `hideInfo()` 冇處理 `updOverlay` 這一層 | 補上分支，回到面板主鍵 |

### 新東西

**下載速度與剩餘時間**——`onProgress` 每 1% 回呼一次，樣本夠密；用 4 次指數平滑避免數字亂跳：

```
下載中 42%（166 KB / 398 KB）· 210 KB/s · 剩 1 秒
```

**更新暫存一覽 + 一鍵清除**——`update.apk` 與續傳用的 `.part` 都在 `filesDir`，之前只能靠安裝成功才自動刪。
現在設定 → 更新 多一行 `更新暫存：390 KB（下載檔與續傳檔）` 與一顆「清除更新暫存」，
下載中會擋住（提示先取消），避免一邊寫一邊刪。

中英各加 11 條字串（現時 202 條），`about_body` 補 v7.3 段，README 這一段整段同步。

## v7.1 重寫了什麼

### 1. 線上更新模組重寫（`UpdateChecker` → `Updater`）

舊模組在電視上會報「There was a problem parsing the package.」，四個根因一次修掉：

| 根因 | 修法 |
| --- | --- |
| 壞檔照樣交安裝器（只驗長度與 `PK` 頭） | 位元數 + **sha256 digest**（GitHub 資產自帶）+ `getPackageArchiveInfo()` 解析，三關全過才裝 |
| 下載放 `getCacheDir()`，可能被系統清掉 | 改 `getFilesDir()/update.apk`，先寫 `.part` 完成才改名 |
| 斷線就得由 0 重下 | HTTP `Range` 續傳；取消時保留 `.part` |
| 交安裝器方式拿不到失敗原因 | 改 `PackageInstaller` session + `InstallReceiver`，`STATUS_*` 翻成中文／英文原因 |

另外：查詢結果快取 5 分鐘、被限流或斷網時退回 24 小時內舊資料；安裝前再比一次 APK 內的 `versionCode`。

### 2. 新的更新面板

原本設定頁只有一行狀態 + 一顆鍵，現在是一整層面板：

- 目前版本 → 最新版本（附檔案大小）
- 「這一版改了什麼」：Release 說明轉純文字，可上下捲動
- 下載進度條 + `下載中 42%（166 KB / 394 KB）`
- 四顆鍵：下載並安裝／取消下載、關閉、重新檢查、開啟 Release 頁
- 開面板時會先把設定頁收起，避免 D-pad 焦點漏到後層；BACK 關面板會回到設定頁

### 3. 一併修的小問題

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 自動檢查失敗也在設定頁留紅字 | 使用者根本沒按檢查 | 只有**手動**檢查才顯示錯誤，自動檢查失敗靜默 |
| 下載完成後按鈕文字卡在「下載中」 | 狀態機只有 FOUND／DOWNLOADING／ERROR | 加 `UPD_INSTALLING`，並用一次性狀態文字覆寫（校驗中／已交安裝器） |
| 取消下載後檔案留一半，下次又從 0 開始 | 每次都 `delete()` | 保留 `.part`，下次用 `Range` 續傳 |

## v7.0 更新了什麼

### 1. 介面語言可切換（繁中／English／跟隨系統）

新增 `Lang.kt` 與 `App.kt`，Activity 與 Application 都在 `attachBaseContext` 套一層語言
Configuration；設定頁最上方多了「語言」段，選完 `recreate()` 即時生效並自動重開設定頁。

### 2. 全體文案搬出 Java

原本散落在 `DemoShell`、`AppRepository`、更新模組的中文字串（行首提示、讀取中、
備份計數、強制停止、詳情 2×2 統計、權限清單、關於頁 changelog、各種錯誤訊息…）
全部改成資源字串，中英各 213 條。更新失敗也由原本一句中文，改成可翻譯的錯誤碼
（`KIND_HTTP` / `KIND_RATE` / `KIND_404` / `KIND_NOVER` / `KIND_NOAPK` / `KIND_EMPTY` / `KIND_PARTIAL`），
畫面文字才在 UI 執行緒翻成當前語言。

### 3. 換新圖示

`ic_launcher.png` 與電視橫幅 `tv_banner.png` 換成新版：深炭灰底 + 暖金高光 + 2×2 金色方陣，
右下角一顆實心齒輪（應用管理器語義：格 = 應用、齒輪 = 管理）。無文字，電視桌面小尺寸都睇得清。

| 項目 | 舊 | 新 |
| --- | --- | --- |
| 圖示 | 深色圓角方＋細線格（線太細，小尺寸糊） | 滿版深底＋粗金格＋實心齒輪，四邊留白 19% |
| 橫幅 | 640×360，只有文字 | 640×360，左圖示右標題＋金線副標 |

### 4. 一併修的 BUG

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 設定頁在 960×540 電視底部被切掉 | 語言段加進來後總高再增一行 | 語言段插最上、提示文字縮一行、行距收緊到 50/52dp，面板高度重新配平 |
| 「關於」頁 changelog 是寫死在 Java 裡的長字串 | 無法翻譯、每次改版要動程式 | 搬成 `R.string.about_body`（含 `%1$s` 版本／`%2$d` versionCode），中英各一份 |
| 「0%」造成 aapt2 編譯失敗（`multiple substitutions...non-positional`） | 字串裡同時有 `%1$s` 與裸 `%` | 裸百分比一律寫 `%%` |

## v6.2 修了什麼

一輪純 BUG 修復，沒有新功能，全部是「在實機上一定會撞到」的問題：

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 安裝層裡每個 APK 都被標「此檔不是有效的 APK」 | Android 11+ 分區儲存下，MediaStore 給的 DATA 路徑**讀得到路徑、讀不到內容**，`getPackageArchiveInfo(path)` 一律回 null | 路徑讀不到就改用 `content://` 複製到 cache 再解析（上限 48 MB）；仍解析不到就**留空不亂講** |
| Android 10~12 掃不到「下載」夾的 APK | `READ_EXTERNAL_STORAGE` 只寫在 manifest，**整個 App 從未申請過**，MediaStore 查詢靜默回空 | 安裝層按鈕改成雙用途：需要時顯示「允許讀取檔案」並發起權限請求，授權後自動重掃 |
| 更新下載斷線後仍彈安裝器，系統報「剖析套件時發生問題」 | 舊版只看檔案長度 > 0 就當成功 | 下載完比對位元數（對不上就刪檔報錯），再檢查 ZIP magic `PK\x03\x04` |
| 更新進度條永遠 0% | GitHub 資產會 302 到 CDN，那個 response 沒有 `Content-Length`，`getContentLength()` 回 -1 | 拿不到長度時用 release 記錄的檔案大小當總量 |
| 960×540 的電視上，安裝層底部按鈕被切出畫面 | 面板 `wrap_content` + 清單固定 360dp，總高超過 540dp | 面板改 `match_parent` 加邊距，清單高度改 `0dp + weight`，隨螢幕伸縮 |
| 設定頁 chip 掃過一輪全部變成強調色 | 焦點監聽只設「聚焦→強調色」，**離開時沒有還原** | 失焦時按「是否為已選項」還原顏色 |
| Android 5／6／7.0 的「已停用」分類永遠空白 | `MATCH_DISABLED_COMPONENTS` 是 API 24 常數，舊機傳 0 就查不到停用元件 | 直接傳底層 flag 數值 `0x220`（API 1／18 起就存在） |
| 沒網絡時開設定頁見到紅字「檢查失敗」 | 開機自動檢查失敗也寫進狀態列 | 自動檢查失敗靜默回到待機，只有**手動**按檢查才報錯 |
| 未允許「安裝未知應用」時，說明層卡在畫面上 | 先彈說明層再跳設定頁，回來時那層還在 | 改為 toast 提示 + 直接跳設定，授權完成回前台**自動續裝** |
| 部分安裝器打不開我們給的 APK | `ApkProvider.query()` 直接回 `null`，安裝器問不到檔名／大小 | 實作 `OpenableColumns` 查詢，並拒絕任何寫入模式 |
| 「清理」按下去畫面停一兩秒 | 100+ 個應用逐個 IPC 全在主線程 | 搬到背景執行緒，完成才 toast |

另外兩處一致性修正：搜尋結果現在跟主畫面一樣會顯示應用大小；「關於」頁的版本號 fallback 改成真實版本（之前寫死 `4.0`）。

## 權限（9 條，逐條可解釋）

| 權限 | 用途 | 可否拒 |
| --- | --- | --- |
| `QUERY_ALL_PACKAGES` | 列出已安裝應用 | 必需 |
| `REQUEST_DELETE_PACKAGES` | 發起卸載（系統仍會彈確認框） | 必需 |
| `REQUEST_INSTALL_PACKAGES` | 以系統安裝器開啟 APK | 必需 |
| `KILL_BACKGROUND_PROCESSES` | 強制停止／一鍵清背景 | 必需 |
| `INTERNET` | **只**用於查 api.github.com 的 Releases，以及 v9.0 推送中心的局域網網頁（本機 Wi-Fi） | 關掉自動檢查即不查更新 |
| `ACCESS_NETWORK_STATE` | 檢查更新前判斷有無網路 | 同上 |
| `WRITE_EXTERNAL_STORAGE` (maxSdk 28) | Android 9 及以下匯出 APK | 可拒，只影響匯出 |
| `READ_EXTERNAL_STORAGE` (maxSdk 32) | Android 10~12 用 MediaStore 找 APK | 可拒，可改用手動選擇 |
| `MANAGE_EXTERNAL_STORAGE` | Android 11+ 掃「下載」資料夾 | 可拒，可改用手動選擇 |

沒有接入任何統計、廣告、打賞、積分、熱更新、遠端安裝 SDK。
`INTERNET` 只在兩處使用：`Updater` 查 api.github.com 與下載 release 資產，以及 v9.0 推送中心的
**本機** HTTP 服務（不出公網、不連第三方）。v9.0 冇加任何新權限，仍然係 9 條。

## 設計取向（為什麼這樣寫）

**資料層只做 3 次 IPC。** 一般寫法每個應用要 3 次（launchIntent、getPackageInfo、
getApplicationEnabledSetting），100 個應用就 300 次，電視 CPU 弱會明顯拖。
本專案固定 3 次總量：`getInstalledPackages(0)` 一次拿齊版本／安裝時間，再加兩次
`queryIntentActivities`（LAUNCHER 與 LEANBACK_LAUNCHER，API 24+ 帶 `MATCH_DISABLED_COMPONENTS`）
建可啟動集合；版本、大小（base + split 合計）全部預先算進 `AppEntry`，詳情頁不再發 IPC。

**圖示非同步 + 世代號。** 獨立單線程 prefetch，延遲 220ms 啟動，`LruCache(160)`；
快速切分類時舊批次靠世代號自動作廢，不會搶正在顯示的圖示。

**密度自適應（v7.2 重做）。** 電視的「邏輯寬度」不受控：同樣 1920×1080 面板，
有的回報 320dpi（960dp 寬），有的回報 240dpi（1280dp 寬），4K 機甚至可能回報 1920dp 寬。
v7.1 之前只用 `f = clamp(widthDp / 960, 0.85, 1.35)` 去乘程式裡算的 dp，
但 xml 裡寫死的 `860dp`／`900dp` 不受影響，結果兩把尺不一致——4K 電視上面板只佔畫面一半、字細到看不清。
v7.2 改成在 `attachBaseContext` 直接改寫 Resources 密度（`UiScale.kt`）：
`新dpi = 真實像素寬 × 160 ÷ 目標邏輯寬`，同時重填 `screenWidthDp / screenHeightDp / smallestScreenWidthDp`，
讓 xml 與程式用同一把尺。目標邏輯寬落在 940~1120dp（版面最寬的固定元素是 900dp 設定面板，
低過 940dp 就會被切），本來就在區間內就完全不插手。

## 程式語言：全 Kotlin（v9.9.40 起）

建置由 v9.6 起已是 **Gradle + Kotlin DSL**；原始碼的 Java → Kotlin 遷移已於 v9.9.40 完成：
`src` 下 25 個原始檔全部是 `.kt`，`.java` 檔數為 0（release APK 的 dex 亦核實無 Java 來源檔）。

| 批次 | 內容 | 狀態 |
| --- | --- | --- |
| 0 | `Lang`（語言覆寫） | ✅ v9.6 |
| 1 | `AppEntry`、`Ui`、`Theme` | ✅ v9.9.3 |
| 2 | 舊版主介面及工具類改寫、遷移到 `ui2/DemoShell` 新介面 | ✅ v9.9.x |
| 3 | 最後一批 17 個：`Shapes`、`Backdrop`、`UiScale`、`IconLoader`、`InstallLog`、`QrView`、`ApkProvider`、`LauncherHub`、`App`、`AppRepository`、`Cleaner`、`InstallReceiver`、`SettingsBackup`、`SafeInstall`、`QrCode`、`Updater`、`PushCenter` | ✅ v9.9.40 |

規矩：公開欄位一律 `@JvmField`、靜態方法一律 `@JvmStatic`，對外呼叫語法不變；不再新增 `.java`，
每批都要能建置、可覆蓋安裝，功能與畫面零改動。

**零依賴的代价。** 沒有 RecyclerView / AppCompat / Material，全部自己用
`GridView` + `Shapes.kt` 生成 drawable。好處是細、啟動快、無供應鏈風險；
壞處是每個控制項都要手寫焦點態。

v9.9 起背景不再用 XML gradient，改成自繪的 `Backdrop`（`Drawable` 子類）：
線性底色 + 兩團 `RadialGradient` 極光 + 底部 `LinearGradient` 暗角在同一個 `draw()` 內完成，
換主題只換四個色值，不必準備四套背景圖。圓角也收了階梯：卡 22dp、膠囊 22dp、按鈕 24dp、
面板 30dp、小格 18dp——舊版每個畫面各自寫 14/16/18/20/26，湊不出一個系統。

v9.9.1 的語言是同一套機制多一個取值：`Lang.HANS`（3）走 `Locale.SIMPLIFIED_CHINESE`，文案由
`res/values-zh-rCN` 供應；舊存檔的 0／1／2 含意不變，所以升級後不會被誤讀成別的語言。

## 版本沿革

| 版本 | 重點 |
| --- | --- |
| **v9.9.54** | 垃圾清理大修：① 刪除改逐個檔案核實，只計真正消失嘅位元組，失敗檔案逐個點數（修好小項目失敗誤報成功）；② 清理完成彈出「清理完成」面板，列每類釋放明細、總計、累計與失敗原因；③ 安裝包唔再盲目刪「下載夾放超過 1 日」嘅 APK，只清「機上已安裝且版本唔舊過 APK」嘅重複安裝包，未安裝或較新嘅保留，避免誤刪用家專登下載嘅檔；④ 安裝包／卸載殘留刪除前有確認框列明類別同合計；⑤ 卸載殘留加掃 Android/media；⑥ 權限提示條高度改自適應唔再裁切；⑦ 主頁清理摘要涵蓋全部五類、清到 0 都會更新，唔再停喺舊字。介面示意圖同步到 9.9.54。APK 500 KB |
| **v9.9.53** | 修好搜尋應用螢幕鍵盤「按鍵仍然失靈」：整塊螢幕鍵盤改由自家按鍵模型接管（dispatchKeyEvent 直接處理方向鍵移動選取格、確定鍵輸入，高亮由程式自己畫），完全唔再靠系統焦點同 ROM 的 OK→click 轉換，焦點喺邊都照用；空白／退格／清空同套用／清除／取消全部入同一走訪格；確定鍵支援 DPAD_CENTER、ENTER、NUMPAD_ENTER、BUTTON_A、BUTTON_1。介面示意圖同步到 9.9.53。APK 499 KB |
| **v9.9.52** | 修好搜尋應用螢幕鍵盤「按鍵完全冇反應」：輸入框唔再入焦點鏈（之前焦點被困在 EditText，方向鍵出唔到去鍵盤），彈出時焦點直接落第一粒鍵「1」；每粒鍵加明確 ID 同上下左右走訪（nextFocus*），唔靠個別 ROM 幾何搜尋；空白／退格／清空同套用／清除／取消照用。APK 498 KB |
| **v9.9.51** | 新增清理統計：每次在「垃圾清理」或「儲存空間分析 → 清理所選」實際刪除項目後，累計釋放空間與清理次數（存本機偏好設定）；完成提示加「累計已釋放 X」；「設定 → 工具 → 清理統計」可睇累計已釋放、清理次數與說明。介面示意圖同步到 9.9.51。APK 498 KB |
| **v9.9.50** | 儲存空間分析「大檔案 Top 20」段標題右邊加「全選大檔案／取消全選」快捷鍵：一鍵勾選（或取消）全部大檔案，底部「已選 N 項 · 可釋放 X」即時更新，焦點留在該鍵；英文介面同步顯示 "Select all large files"。介面示意圖同步更新到 9.9.50。APK 497 KB |
| **v9.9.49** | README「介面一覽」更新：5 張示意圖按現行介面重畫（版本 9.9.48、設定 6 套配色、儲存分析勾選方塊／全選快捷鍵／匯出報告／已選合計），另加第 6 張「搜尋應用」遙控器螢幕鍵盤示意圖；APK 程式碼與 v9.9.48 相同，只升版本號。APK 497 KB |
| **v9.9.48** | 儲存空間分析「空資料夾」段標題右邊加「全選空資料夾／取消全選」快捷鍵：同「全選重複副本」一樣一鍵勾選（或取消）全部空資料夾，焦點會留返喺該掣方便遙控器連續操作；英文介面同步顯示 "Select all empty folders"。APK 497 KB |
| **v9.9.47** | 儲存空間分析加「匯出報告」：底部多一粒掣，將掃描結果（大檔案 Top 20、空資料夾、重複安裝包分組與可省空間、掃描檔案數／用時）寫成 `storage-report-<日期時間>.txt` 存去 `Downloads/AppManagerTV`，配合「手機領取」可以掃碼拎落手機；檔名帶時間戳唔會覆蓋舊報告。APK 496 KB |
| **v9.9.46** | 搜尋應用加遙控器螢幕鍵盤：對話框下方新增 4 排字母數字鍵（0-9／QWERTY／ASDF／ZXCV）＋空白／退格／清空，D-pad 逐格揀、確定鍵即時輸入，唔使靠系統輸入法都得；輸入照樣即時更新「將篩選：…」，按「套用」才會真正篩選清單。APK 494 KB |
| **v9.9.45** | 儲存空間分析加「全選重複副本／取消全選」快捷鍵：重複安裝包段標題右邊多一粒掣，一按勾選全部重複組（每組保留第一份、其餘副本可刪），再按變取消全選，焦點留在原掣唔會跳返頂；重新掃描後自動清走已不存在的勾選鍵，避免「清理所選（N）」個數與實際可刪項目對不上。APK 493 KB |
| **v9.9.44** | 英文介面徹底收尾：掃描全份介面字串表後，補回遺漏的「操作出錯：」「外部暫存」「繁中 · 简中 · English」等條目；把七句由片段表拼湊的動態句子改成英文模式直接組英文（應用大小排行副標、備份完成結果、改用系統安裝器提示、功能自檢摘要、還原設定數目、儲存掃描上限／已清理後綴），不再出現「more要注意」這種半中半英。APK 492 KB |
| **v9.9.43** | 儲存空間分析體驗收尾：勾選任何項目即時在底部顯示「已選 N 項 · 可釋放 X」（重複安裝包只計保留第一份以外的副本，空資料夾不計）；清理完成後直接在現有報告上移除已刪項目再重畫，標題列加註「已清理所選項目」，不再整盤重掃，要重掃可撳「重新掃描」；新增第 6 套外觀主題「琥珀金」（暖黑棕底＋琥珀金光暈＋暖色玻璃卡）；補齊英文介面漏譯（如「沒有符合條件的應用」「啟動時自動檢查」「無法存取外部儲存空間」等）。APK 492 KB |
| **v9.9.42** | 儲存空間分析由「只讀」變成可清理：每行加大勾選方塊（大檔案／空資料夾／重複安裝包），按確定鍵勾選，底部新增「清理所選（N）」主鍵，確認框逐項列出會刪的檔案與可釋放空間，背景執行緒刪除（重複安裝包保留第一份、空資料夾只刪真正空的）再自動重掃；另錯誤頁顯示例外類別並提示已寫入安裝記錄，應用頁重建後保留原本聚焦應用與捲動位置，改完列數／卡片大小唔會跳返最頂。APK 490 KB |
| **v9.9.41** | 修好應用頁「分頁載入失敗 length=6; index=6」：在設定改完「每行卡片數」或「卡片顯示大小」後重建應用頁時，舊的篩選膠囊沒有清走，`filterChips` 累積成 12 個，重畫篩選列讀到 `filterNames[6]` 即時拋出越界例外，整頁變錯誤畫面；現在 `buildApps()` 一開始先清空篩選膠囊，`paintFilters()` 亦加上索引護欄，重建後六個膠囊與應用清單正常顯示。APK 487 KB |
| **v9.9.40** | 程式碼徹底去 Java：最後 17 個 `.java` 檔（`Shapes`、`Backdrop`、`UiScale`、`IconLoader`、`InstallLog`、`QrView`、`ApkProvider`、`LauncherHub`、`App`、`AppRepository`、`Cleaner`、`InstallReceiver`、`SettingsBackup`、`SafeInstall`、`QrCode`、`Updater`、`PushCenter`）全部改寫成 Kotlin 並刪除原檔，`src` 下再無任何 `.java`（dex 核實無 Java 來源檔）；公開欄位與靜態方法以 `@JvmField`／`@JvmStatic` 保持對外語法不變，功能與畫面零改動；README 語言分界與專案結構同步更新。APK 487 KB |
| **v9.9.39** | 新增「儲存空間分析」（設定 → 資料 → 儲存空間分析，或「儲存空間」面板底部按鈕）：背景執行緒深入掃描共用空間一次過列出 ① 大檔案 Top 20（≥ 5 MB，按大小排）、② 空資料夾（總數＋最多 40 個路徑）、③ 重複安裝包（先按大小分組、再抽 CRC32 核實內容真係一樣，顯示每組可省空間）；列表行可聚焦（遙控方向鍵逐行捲動），頂部實時顯示已掃描檔案數／總大小／用時，未開「所有檔案存取」時顯示授權提示列（授權返回自動重掃）；只讀唔刪檔，掃描上限 22 萬目錄項防卡死；英文介面同步補翻譯 |
| **v9.9.38** | 新增第 5 套外觀主題「橫幅藍」（設定 → 主題）：深寶藍漸層底＋右上藍色光暈，卡片常態就係飽和亮藍玻璃橫幅（`#2E90F0 → #1661BF`），聚焦時整塊提亮成 `#5AB2FF → #1F7AD9` 加淺藍白邊，浮層面板同步改藍玻璃，文字改用純白／淺藍階梯；`Theme` 由只換底色＋強調色擴充成可換整套餐具（卡片、聚焦卡、面板、文字色），另四套主題外觀不變；設定頁與主題選擇面板的「套配色」數量改為讀 `Theme.count()`（動態顯示 5 套），英文補「橫幅藍 = Banner Blue」「5 套配色 = 5 palettes」 |
| **v9.9.37** | 修復應用詳情面板全部按鈕「㩒唔到」：① 圖層／對話框開住時，派鍵前先檢查焦點是否真的留在圖層內，若跌咗去被遮住的背景（ROM 喺 addView 同一幀 requestFocus 失敗就會咁）即刻強制拉返並重派該鍵，權威性地封死「背景控件偷咗個鍵」呢條路；② `showLayer` 加 200ms 後備焦點補位，並記住圖層內最後聚焦控件；③ 應用詳情面板 11 粒掣寫死上下左右 `nextFocus*` 鄰居（3-3-2-3 排列），唔再靠系統 FocusFinder 猜；④ 全部標準按鈕自帶遙控確定鍵監聽（按落＋放手由按鈕自己收，放手即 `performClick`），唔靠 ROM 預設 View 按下狀態流程，避免個別電視喺浮層內按鍵冇反應 |
| **v9.9.36** | 全面收拾介面質感：① 全部 8 處系統 `AlertDialog`（批量卸載、APK 安裝／刪除確認、卸載殘留清理確認、桌面選單、線上更新檢查、發現新版本、下載進度）換成自家深色玻璃對話框——標題＋分隔線＋訊息＋直排按鈕（主動作強調色），返回鍵即取消，關框還原焦點，長文可捲動；② 首頁六格工具、設定頁徽章、設定卡箭咀、收藏星號、已選剔號、底部圓點全部由文字字符（↗ ▤ ▦ ⇪ ▣ ◎ ⚙ › ★ ✓ ＋）改成向量圖示（`res/drawable/ic_*.xml`），唔怕個別 ROM 缺字變豆腐；③ 左欄設備卡不再重複用 app icon，改放電視機圖示；④ 推送頁左欄 QR、網址、提示、狀態整組置中並補「掃碼上傳」標題，「手機領取」面板左欄同樣置中；⑤ 資訊面板（使用說明／自檢報告等）文字區可聚焦捲動，遙控上下鍵睇得完長文；移除已廢棄的舊設定列元件；APK 476 KB |
| **v9.9.35** | 修好垃圾清理五類掃描的兩個關鍵 bug：①「安裝包」一類——掃描收集 APK 時已把路徑寫入去重集合，之後入桶時被當成重複全部跳過，所以一直顯示 0 B、清唔到；②「卸載殘留」一類——`scanOrphanDirs` 同樣先寫入去重集合，結果永遠 0 B。兩處改成「只檢查唔寫入」，寫入同累加大小統一交 `addCleanTarget` 做；安裝包計數改用實際入桶數量，下載夾掃描一律跳過 `AppManagerTV` 與 `backup` 目錄（唔會誤清備份正本）。另外：本應用快取唔再清走 `crash_log.txt`／`install_log.txt` 診斷日誌；冇嘢好清的類別（0 B）不再預設打勾，重掃亦唔會把勾選帶落空桶。APK 470 KB |
| **v9.9.34** | 設定介面重排：左欄頂部改成「⚙ 圖示＋設定＋版本」同一行（移除之前單獨佔位的大齒輪），加分隔線、分類列加高到 56dp；右欄標題下加分隔線，設定卡片加高到 116dp、間距放寬到 16dp，卡面改成「標題＋› 箭咀 / 目前值（強調色）/ 說明」三層。所有「揀一個」的設定（主題、縮放、語言、每行卡片數、卡片大小、啟動分類、重設確認）由系統 AlertDialog 換成自家圓角選擇面板（目前值帶 ✓、聚焦放大、返回鍵退回設定頁）。順手修好「重設介面偏好」漏還原介面縮放的問題。APK 470 KB |
| **v9.9.33** | 兩個新功能。① **手機領取檔案**：推送頁新增「手機領取檔案」，電視出一個帶 token 的二維碼（網址 `…/share`），手機同一個 Wi-Fi 掃碼即可把電視上的匯出報告、CSV、設定備份、備份 APK 與推送暫存下載返手機；手機上傳頁亦加了入口連結。只讀兩個目錄（`Downloads/AppManagerTV` 與本 App 外部目錄），下載請求逐個核對 canonical 路徑，擋路徑穿越，維持 token 驗證。② **APK 管理**：頂欄「安裝 APK」改名「APK 管理」，列表每行加狀態標籤（新安裝／可升級 · 已裝 x／同版本／舊版本／無效安裝包），掃描深度加到 3 層（連備份目錄都掃到）；按 OK 彈出動作框，可揀安裝或刪除檔案（刪除有二次確認）。APK 470 KB |
| **v9.9.32** | 修好應用頁遙控「拉唔落」的根因：舊版用 GridView，只會為可視範圍建立子項，下一行未建立時焦點搜尋搵唔到目標；而用 scrollListBy 補捲又會把有焦點的子項回收，焦點亂跳。現在改為 ScrollView + 垂直 LinearLayout，全部磁貼一次建立（焦點搜尋永遠搵到下一行，ScrollView 自己把聚焦格捲入視窗），列表重建（篩選／排序／多選）會記住原本聚焦位置並還原；按鍵兜底改為補完焦點即刻重派該鍵，唔使再按第二下。APK 464 KB |
| **v9.9.31** | 細節收拾：聚焦描邊由 2～2.5dp 收到 1.5dp（原本粗白邊壓住圓角顯得髒）；分頁膠囊 128×52 → 120×50、字 23 → 22sp、間距 8 → 10dp，頂部按鈕 126×46 → 122×44、設定 96×46 → 92×44；勾選方塊描邊同樣收到 1.5dp。整體比例更收斂，圓角不會被粗邊吃掉。APK 465 KB |
| **v9.9.30** | 圓角收斂：分頁膠囊、按鈕、篩選膠囊、搜尋框、設定內層卡等原本用 22～30dp 圓角，高度不夠就被夾成「正橢圓」，整塊看起來太圓太腫。現在一律收到 12～14dp 的方圓角矩形，只保留卡片（22dp）與面板（24dp）的大圓角層級，視覺上更像介面元件而不是一顆顆藥丸。APK 465 KB |
| **v9.9.29** | 修大面积按键失灵：电视上一旦「视窗没有焦点」（关图层、清单重建、筛选后原磁贴消失、由安装器返回），方向键同确定键就会全部无反应，看起来像整片按钮坏掉。现在有两层兜底：`dispatchKeyEvent` 接管无人处理的方向键／确定键，焦点为空或指到已隐藏的控件就先自救回焦点，确定键无人处理就直接触发按钮；同时图层弹出、清理页重扫、筛选排序、`onResume` 后都会补回焦点。应用页遥控捲动亦改为「捲完不吞键」，避免连按漏掉。APK 465 KB |
| **v9.9.28** | 真正修好應用頁遙控向下：GridView 只會建立可視範圍內嘅子項，下一行未建立時焦點搜尋搵唔到目標，所以按向下會「冇反應或者跳去第二度」。現在磁貼自己接住上下鍵：目標未建立就先捲一行（`scrollListBy`，同步建立子項）再交焦點，已建立就交返系統處理；並把版面數字（列數、清單高度、已建立格數）寫入安裝記錄方便核對。APK 464 KB |
| **v9.9.27** | 修應用頁遙控「拉唔落」：磁貼自行聚焦時 GridView 唔會跟住捲動，焦點落到畫面外的行就只動焦點唔動畫面；現在聚焦即把該格捲入視窗（含上下留 10dp），並且由篩選列／工具列按向下鍵直接交焦點給清單第一格，唔再卡喺同一列。APK 463 KB |
| **v9.9.26** | 清理頁「垃圾掃描」五類全部重做：上傳殘留改掃 `externalFilesDir/apk`（之前只掃 `cache/push`，所以永遠 0 B）、縮圖補上 Pictures／Movies、安裝包與外部暫存不再重複計算、快取說明開頭不再多一個分隔符；卸載殘留改逐包向系統核對（只認明確「查無此包」，避免誤刪在用 App 的資料）、刪除前加二次確認；重掃保留已勾選、舊掃描結果不再覆蓋新結果；權限不足時明確寫「需開啟「所有檔案存取」權限方可掃描」。應用頁沿用 5 列疏朗橫卡。APK 473 KB |
| **v9.9.25** | 應用頁改成疏朗橫卡排法：預設 5 列（可選 4／5／6 列），左圖示 + 右名稱／分類副標，卡片 96dp 高、格子間距橫 16dp 縱 14dp；收藏星移到卡片右端，勾選用畫出的方塊。APK 472 KB |
| **v9.9.24** | 修清理頁「五類全部失效」：五類掃描改為逐類獨立計算（一類出錯不再拖累其餘四類）、勾選改用形狀方塊並支援 OK／Enter 雙通道、掃描診斷寫入安裝記錄；文案改專業書面語（暫無可清理項目等）。APK 472 KB |
| **v9.9.22** | 重繪 TV 首頁橫幅（320×180）：深藍綠漸層 + 圓角圖示卡 + 「應用管家 TV」字標 |
| **v9.9.21** | 垃圾掃描改成固定五類（本應用快取／上傳殘留／縮圖快取／安裝包／卸載殘留），新增卸載殘留掃描 |
| **v9.9.20** | 全新應用圖示（薄荷玻璃電視）；回退 v9.9.19 誤改的清理頁按鈕，保留「一鍵加速」 |
| **v9.9.6 – v9.9.19** | 安裝通道、推送頁、介面去重與細節修整，逐版說明見 Releases 頁 |
| **v9.9.5** | TV／Google TV 穩定性：圖示快取改按位元組計（10 MB 上限）並壓到 192 px、記憶體緊張時主動釋放、uiMode 變更不重建介面、更新校驗與推送解析搬離主線程、新增全局崩潰記錄 `crash_log.txt`。APK 474 KB |
| **v9.9.4** | 修安裝通道四個實質問題：更新失敗沒有後備網址可重試、session 開啟失敗未關閉（累積後 Too many sessions）、安裝結果廣播不送時面板永遠停在「正在安裝」（改 70 秒版本看門狗）、交系統安裝器沒帶 ClipData（個別 ROM 只抄 0 B 報 parse error）。APK 469 KB |
| **v9.9.3** | 程式碼開始 Java → Kotlin 遷移，第一批：`AppEntry`（資料模型）、`Ui`（dp／大小／日期）、`Theme`（四套主題）三個類改寫成 Kotlin；公開欄位一律 `@JvmField`、靜態方法一律 `@JvmStatic`，Java 端的取值與呼叫語法完全不變，行為與畫面零改動。APK 466 KB |
| **v9.9.2** | 線上更新下載改成**多線路**：github.com → `api.github.com` 資產位址（`Accept: application/octet-stream`）→ `ghproxy.net` → `gh-proxy.com`，逐條試、同一條線內可續傳，全部失敗才報錯，錯誤訊息列出每條線的失敗原因（HTTP 碼／timeout／TLS）；Release 資產被重建導致位元數／sha256 與 API 不符時，改為警告而不再當致命錯誤（安裝前的包名／版本／簽名／解析檢查照舊）；API 被限流或封鎖時，改由 Releases 頁轉址讀版本號。APK 464 KB |
| **v9.9.1** | 新增簡體中文介面：`res/values-zh-rCN` 由繁體逐字轉出（304 條），設定 → 語言由三顆 chip 變四顆（跟隨系統／繁體中文／简体中文／English），`Lang.HANS` 走 `Locale.SIMPLIFIED_CHINESE`；系統語言是簡體時「跟隨系統」即自動用簡體；手機掃碼頁與安裝狀態改用 `Hans.kt` 字表轉簡體。APK 461 KB |
| **v9.9** | 介面大改（極光玻璃）：背景改用自繪 `Backdrop`（三層底色漸層 + 右上／左下兩團極光光暈 + 底部暗角，一個 Drawable 畫完，不用疊 View）；應用卡改成 22dp 圓角玻璃卡（半透白縱向漸層 + 1px 細邊），聚焦時邊框換強調色、卡片浮起 10dp、圖示由 60dp 放大到 78dp；分類改膠囊列；品牌列重排成「圓角標記 + 標題／統計副行 + 四顆膠囊按鈕」並加一條極細發光分隔線；四套主題重配為極光青／霓虹紫／冰川藍／日落橙；啟動圖標與 TV banner 一併換新。APK 436 KB |
| **v9.8** | 新增「手機端管理」（同一個掃碼頁，加 `/manage`）：瀏覽器列出電視上**全部**應用（連冇桌面圖示的預裝 App 都列），可搜尋、打開、強制停止、卸載（系統自己彈確認框）；另加「貼一條 APK 連結由電視自己下載並安裝」，電視冇瀏覽器／唔識下載都裝得。全程免 ADB、免 root、免裝手機 App |
| **v9.7** | 修「上傳完自動安裝唔到」：`PackageInstaller` 只用 `MODE_FULL_INSTALL` 裸裝（第三方 APK 唔再 `setAppPackageName`，普通權限下設這個欄位會令 `createSession` 拋 SecurityException，整個 session 作廢後就退到安裝器、只見 "problem parsing the package"）；首試報大小、失敗即改裸裝再試一次；交安裝器的 intent 補 `ClipData`（部分國產 ROM 收唔到讀取授權，staging 抄到 0 位元組）；上傳檔直接落 `externalFilesDir/apk`、同名殘檔即刪，少一次整檔複製；`ACTION_VIEW` 無 activity 時自動退 `ACTION_INSTALL_PACKAGE` |
| **v9.6** | 建置系統改為 **Gradle + Kotlin DSL**（AGP 8.7.3、Kotlin 2.1.0、Gradle 8.11.1 wrapper），Java 原始碼一個字都沒改，`Lang` 先轉成 Kotlin 做混編樣板；release 開 R8，dex 由 2.26 MB 收窄回 209 KB，APK 459 KB（比純 Java 版細 3 KB）；同時刪掉自製的 `build.ps1`，`version.properties` 成為版本號單一來源，CI 改用 `gradlew` |
| **v9.5** | 安裝雙通道自動補位'：session 被系統回 `STATUS_FAILURE_INVALID` 等非阻塞錯誤時，自動改用系統安裝器重試一次（只試一次，`BLOCKED`／`ABORTED` 不重試）；`SessionParams.setSize()` 先報大小，避免部分 ROM 因 staging 未預留空間而回 `STATUS_FAILURE_STORAGE`；三條安裝入口（推送中心／APK 層／線上更新）都登記後備 uri |
| **v9.4** | 修「掃碼／下載後裝唔到」：`PackageInstaller` 的 `openWrite()` 交返嘅係管道，舊版對它 `fsync` 會拋 EINVAL，整個 session 即時作廢、退回 `ACTION_VIEW`，安裝器就只彈 "There was a problem parsing the package"；改為 fsync 只作盡力而為、寫入位元數對不上才放棄；APK 先複製到 `Android/data/.../files/apk` 再裝；session 真開唔成才退，且 API 29+ 改交公共 Downloads（MediaProvider）；手機上傳頁新增「電視安裝狀態」一欄，直接讀 `install_log.txt` |
| **v9.3** | 安裝全過程落地日誌 `install_log.txt`（檔案大小／包名版本／session 開成未／系統 STATUS） |
| **v9.2** | 安裝改走 session 先行（反推檔案＋該 APK 自己的包名），失敗才退回系統安裝器 |
| **v9.1** | 推送中心加固：連線上限 4 → 24、讀標頭 12 s／讀內容 120 s、支援 `Expect: 100-continue` 與 `Transfer-Encoding: chunked`、列出多個內網網址、QR 由 240dp 放大到 320dp |
| **v9.0** | 工具大版：推送中心（電視開帶 token 的局域網頁，手機掃碼上傳 APK 即裝，亦可傳圖）、自寫 QR 編碼器（48 組矩陣與 python-qrcode 逐格比對全對）、桌面管理（候選／預設／清除）、垃圾清理（五類勾選）、設備診斷（可匯出 txt）；**唔加任何新權限**，字串 301 條 |
| **v8.1** | 修更新流程：已是最新時主鍵鎖住並顯示「已是最新」；同版本落到機上亦收成「已是最新」，不再彈紅字 |
| **v8.0** | 超級大改版：儲存空間環圖（總量／應用／可用＋前 8 大）、進階應用資訊（安裝來源／SDK／簽名／ABI／UID）、應用清單出 CSV、設定備份與還原；設定頁新增「資料」段，字串 247 條 |
| **v7.4** | 安全更新：安裝前六關（ZIP／解析／包名／版本／**簽名**／空間）全過才交手；APK 另存 `Downloads/AppManagerTV`；交付改 session → `ACTION_INSTALL_PACKAGE` → 手動提示 |
| **v7.3** | 更新鏈路加固：下載顯示速度／剩餘時間、更新暫存一覽與清除；修 5 個 BUG（面板不擋數字鍵與 MENU、無 onDestroy 導致回呼碰已關畫面、狀態卡在「已交安裝器」、交安裝器後可重覆下載） |
| **v7.2** | 依電視解像度自動校正介面密度（4K 不再變螞蟻、細盒子不再被切）、設定頁新增「畫面縮放」並顯示電視回報的 px 與目前 dp |
| **v7.1** | 線上更新模組重寫（filesDir + 續傳 + 位元數／sha256／解析三重校驗、PackageInstaller session 安裝、失敗有原因）、全新更新面板（版本對比／Release 說明／進度／取消） |
| **v7.0** | 介面語言切換（繁中／English／跟隨系統）、全體文案搬出 Java（中英各 213 條）、換新圖示與電視橫幅 |
| **v6.2** | 修 9 個 BUG：APK 版本誤判、Android 10~12 讀取權限、更新下載校驗、安裝層在 540dp 電視被切、chip 顏色、舊機「已停用」空白 |
| **v6.1** | 內建線上更新（查 GitHub Releases、一鍵下載覆蓋安裝），首次引入 `INTERNET` |
| **v6.0** | 修 Android 11+ 安裝通道失效；三入口並存（MediaStore／File 掃描／手動選擇）、APK 版本關係標註、應用大小排行 |
| **v5.0** | 詳情改中央浮層、網格全寬 5/6/7 列、安裝 APK 層、收藏 |
| **v4.1** | 修「選擇應用／按應用」的勾選與按鍵衝突 |
| **v4.0** | 資料層重寫（3 次 IPC）、左欄改頂部 tab、詳情 2×2 統計 |
| v3.0 | 多選、匯出 APK、強制停止、權限清單 |
| v2.0 | 非同步圖示 + LruCache、虛擬滾動、四套主題 |
| v1.0 | 骨架：GridView、LAUNCHER + LEANBACK 雙入口 |

<details>
<summary><b>v6.0 修了什麼（點開）</b></summary>

### 最關鍵的一修：安裝／升級通道在 Android 11+ 是死的

v5 的「安裝 APK」用 `File.listFiles()` 直接掃 `/sdcard/Download`。由 Android 11（API 30）起，
`targetSdk 30+` 的應用受分區儲存限制，這行會回空陣列或只見到自己建的檔——
2021 年之後的電視上，整個「本機升級」功能其實一個 APK 都找不到，而且失敗得無聲無息。

v6 改成三個入口並存：

| 入口 | 原理 | 需要權限 |
| --- | --- | --- |
| MediaStore 查詢 | `MediaStore.Files` 用 `DISPLAY_NAME LIKE '%.apk'` 查系統索引，拿 `content://` 直接交安裝器 | Android 10~12 需 `READ_EXTERNAL_STORAGE` |
| File 掃描 | 傳統目錄走訪，USB／AppBackup 靠這條 | Android 11+ 需「所有檔案存取」 |
| 手動選擇 | `ACTION_OPEN_DOCUMENT` 系統文件選擇器 | **完全不需要權限** |

三者結果按路徑合併去重，掃描搬到背景執行緒（之前 120 個檔的 I/O 全在主線程，弱 CPU 會卡一兩秒）。

### 其他修正

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 批次卸載按「取消」後仍逐個彈 | `onResume` 只判斷佇列非空就續跑 | 記 `uninstallCurrent`，回前台先 `getPackageInfo` 檢查，仍在 = 用戶取消 → 中止佇列 |
| 浮層開著按 1~5 會偷偷切分類 | `anyOverlayOpen` 沒納入新增浮層 | 加進判斷，MENU 一併擋 |
| 搜尋結果看不到收藏星號 | `searchAdapter` 從沒 `setFavs()` | 建立時與切換收藏時都同步 |
| 從「所有檔案存取」設定頁回來狀態沒更新 | `onResume` 沒處理 | 安裝層開著就更新按鈕並自動重掃 |
| 未允許「安裝未知應用」時只彈一句錯誤 | 沒檢查 `canRequestPackageInstalls()` | 先檢查，未允許就說明並直接跳該設定頁 |

</details>

<details>
<summary><b>v5.0 修了什麼（點開）</b></summary>

參考對象：原 App「應用管家 TV 版」用中央彈出詳情卡，Google TV「應用程式」頁是左網格 + 右詳情。
兩者共同點是「詳情不長期佔用一欄」，所以 v5 把 v4 釘死的 304dp 右側欄拆掉。

| 項目 | v4 | v5 |
| --- | --- | --- |
| 詳情面板 | 固定右側 304dp，網格只有 5 列 | 中央浮層 760dp，網格全寬，自動 5/6/7 列 |
| 卡片按 OK | 直接啟動（容易誤觸） | 開詳情，預設焦點在「開啟」 |
| 品牌列 | 清理／設定／搜尋 | 加第 4 顆「安裝」，計數改「N 個應用 · 已用 X / Y」 |
| 詳情按鈕 | 三行兩欄（6 顆） | 四行兩欄（8 顆） |
| 收藏 | 無 | ★ 排最前（穩定排序） |

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 批次卸載按 BACK 後安裝器還在彈 | 卸載佇列沒有中止旗標 | 加 `uninstallActive`，BACK 走 `cancelUninstallQueue()` |
| 從搜尋層點結果，詳情看不到 | `searchOverlay` 疊在 `detailOverlay` 之上 | 點結果先 `hideSearch()` 再開詳情 |
| 關掉詳情再開另一個 App 看到舊資料 | `hideDetail()` 沒清 `currentDetailPkg` | 關閉時設 null |
| BACK 要按很多次才退出 | 各層沒有統一關閉順序 | 統一：資訊 → 詳情 → 安裝 → 設定 → 搜尋 → 取消卸載 → 退出多選 → 退出 App |
| D-pad 移焦點就彈詳情 | `onFocus` 直接刷新詳情 | `onFocus` 只記 `lastFocusPkg`，詳情只由 OK 觸發 |

</details>

<details>
<summary><b>v4.1 修了什麼（點開）</b></summary>

| 症狀 | 原因 | 修法 |
| --- | --- | --- |
| 勾選後高亮一閃就消失 | `convertView.setSelected()` 被 GridView 在 layout 時清掉 | 不用 `state_selected`，改由 `Shapes.cardState()` 直接換背景 |
| 勾選後應用名好像不見了 | 選中態文字改深色，背景一失效就變黑底黑字 | 選中改用強調色文字 + `✓` 前綴 |
| 按一下 OK 有時勾選、有時直接開啟 | 依賴 `onClick` + `onLongClick` 的系統時序 | 卡片自己用 `OnKeyListener`：短按＝開啟／勾選，按住 550ms＝多選 |
| 進入多選後找不到動作列 | 浮島在 GridView 下方，D-pad「下」被滾動吃掉 | 最底行按「下」跳動作列，動作列按「上」回網格 |
| 開啟應用返回後列表跳回第一格 | `onResume` 重載後沒還原位置 | 記 `lastFocusPkg`，重載後 `setSelection()` 回原位 |
| 勾選後遙控器像沒反應 | `notifyDataSetChanged()` 讓焦點掉出網格 | `keepGridFocus()`：焦點不見就補回同一格 |

</details>

## 專案結構

```
AndroidManifest.xml
build.gradle.kts              # AGP 8.7.3 + Kotlin 2.1.0，release 開 R8 收窄
settings.gradle.kts           # 倉庫宣告（google / mavenCentral）
gradle.properties             # JVM 參數、關 AndroidX
version.properties            # 版本號單一來源：versionCode / versionName
proguard-rules.pro            # -keep 自己的包，其餘交給 R8
gradlew / gradlew.bat         # Gradle 8.11.1 wrapper
debug.keystore                # alias appmanager / 密碼 android（公開，只為本專案覆蓋安裝）
res/layout/activity_main.xml  # 品牌列 + tabBar + GridView + 詳情層 + 安裝層 + 多選浮島
res/values/*                  # 顏色、主題、主題配色、繁體中文字串（304 條）
res/values-zh-rCN/strings.xml # 簡體字串（304 條，由繁體版逐字轉出，v9.9.1 新增）
res/values-en/strings.xml     # English 字串（304 條，與中文一一對應）
res/drawable-nodpi/*          # ic_launcher.png、tv_banner.png（v7.0 新版）
.github/workflows/build.yml   # push / tag 自動編譯，打 tag 自動發 Release
src/com/doubao/tvappmanager/
  ui2/DemoShell.kt    主介面：應用頁、清理頁、工具、設定、各浮層、遙控按鍵分發
  App.kt              Application，attachBaseContext 套語言、全局崩潰記錄
  AppRepository.kt    PackageManager 掃描、排序、最近使用、強制停止、權限查詢
  AppEntry.kt         資料模型（sourceDir、版本號、可啟動／停用旗標）
  IconLoader.kt       非同步圖示 + LruCache(10 MB) + 世代號 prefetch
  Theme.kt            六套主題（極光青／霓虹紫／冰川藍／日落橙／橫幅藍／琥珀金）、持久化
  Shapes.kt           圓角／描邊／漸層 drawable 生成
  Backdrop.kt         背景自繪（底色 + 極光 + 暗角）
  Ui.kt               dp 換算、大小、日期
  UiScale.kt          依電視真實解像度改寫 Resources 密度
  Lang.kt             介面語言覆寫（AUTO／ZH／HANS／EN + Configuration 包裝）
  Hans.kt             繁→簡字對照（補寫死文案用）
  En.kt               英文介面字串對照表
  Installer.kt        系統安裝器 / PackageInstaller 通道與 session 回報
  InstallReceiver.kt  PackageInstaller 成敗回報 → 可翻譯的 toast
  InstallLog.kt       安裝／診斷記錄（install_log.txt）
  Updater.kt          查 Releases（含快取／markdown 清理）、續傳下載、三重校驗
  SafeInstall.kt      安裝前六關 preflight + 另存 Downloads
  Cleaner.kt          垃圾掃描五類與刪除
  SettingsBackup.kt   設定 JSON 備份／還原、應用清單 CSV、任意文字報告落地
  QrCode.kt           自寫 QR 編碼器（byte mode、v1~12、ECC L/M、八遮罩）
  QrView.kt           把 QR 矩陣放大畫到 Canvas（白底黑碼＋4 模組靜區）
  ApkProvider.kt      純 Framework ContentProvider，只放行 .apk
  LauncherHub.kt      候選桌面／目前預設／Role 授權／清除預設
  PushCenter.kt       局域網 HTTP 服務：上傳頁、token 校驗、串流落盤、圖片落地
```

## 建置

**本機**（需要 JDK 17 與 Android SDK 的 `platforms;android-34`、`build-tools;34.0.0`）：

```powershell
cd AppManagerTV
.\gradlew.bat assembleRelease
# 產物：build\outputs\apk\release\应用管家TV_v<版本>.apk
```

第一次跑要由網路抓 Gradle 8.11.1、AGP 與 Kotlin 外掛（約 3 分鐘），之後改一行重編約 8 秒。
`local.properties` 寫自己那部機的 `sdk.dir`（已列入 `.gitignore`），或者先設好 `ANDROID_HOME`。
版本號只寫在 `version.properties`，Gradle 與產物檔名都讀它，不用手動同步兩處。

舊的自製 `build.ps1`（aapt2 → javac → d8 → zipalign → apksigner 七步、不吃 Gradle）已在 v9.6 移除；
它的兩個坑仍值得記住：`apksigner --out` 只餵 ASCII 路徑、`jar.exe` 打包中文路徑會失敗。

**GitHub Actions**：push 到 `main` 會自動編譯驗證；打 `v*` tag 會建 Release 並上傳
ASCII 名的 `appmanager-tv-v<ver>.apk`（GitHub 會把中文資產名截斷，所以另存一份）。

發版流程：

```bash
# 先改 version.properties 的 versionCode / versionName
git commit -am "v8.1: ..."
git push
git tag -a v8.1 -m "v8.1"
git push origin v8.1
```

## 已知限制

- **v9.0 四項新功能全部未上機驗證**：`PushCenter` 綁端口與上傳頁在手機瀏覽器的實際行為、收到 APK 後
  `ApkProvider` 交安裝器的授權鏈、`RoleManager` HOME 角色在國產電視盒是否可用、
  `Cleaner` 在「所有檔案存取」未授權時能否列出 `DCIM/.thumbnails`，都要上機試
- **QR 只在矩陣層面驗證過**：與 `python-qrcode` 逐格比對 48 組全對，但未用真實手機掃過電視畫面上的版本
  （電視縮放、抗鋸齒、相機對焦都會影響）。如掃唔到請講，可以改畫大一格或加大靜區
- 推送中心綁 8080~8099；若路由器封了這些端口，或手機與電視不在同一子網（訪客 Wi-Fi、AP 隔離），
  手機就開不到上傳頁 —— 這不是 App 能繞過的
- 桌面管理在部分 TV 固件上，`CATEGORY_HOME` 只會列出原廠桌面；第三方桌面要自己開過一次再按 HOME 才會被系統納入

- **未在實機／模擬器跑過**，只做靜態驗證（`apksigner verify`、`aapt2 dump badging/permissions`）與
  GitHub API 實測。待驗項目：浮層焦點流、`ApkProvider` 交安裝器的授權、4K 電視 7 列密度、
  MediaStore 能否列出下載夾的 APK、電視端有無「所有檔案存取」設定頁
- **v8.0 四項新功能全部未上機驗證**：`StorageRing` 的三段弧在 21~34 各版本的比例是否正確、
  `AppFacts` 的 `getInstallerPackageName` 在國產 ROM 是否回空（回空會顯示「側載」）、
  `MediaStore.Downloads` 寫 CSV／JSON 在部分電視是否被索引延遲（要等通知欄或檔案管理器刷新才見到）、
  還原設定用的 `ACTION_OPEN_DOCUMENT` 在精簡版 TV 有無文件選擇器（沒有會靜默失敗，需自行用其他 App 開）
- **語言切換的 `attachBaseContext` + `recreate()` 只在程式層面驗過**：真機上切換後是否即時重繪、
  English 文案在 960×540 會不會換行溢出、新圖示在桌面小尺寸的可讀性，都要上機確認
- 桌面／啟動器的 App 名稱跟**系統語言**走，不受 App 內「語言」設定影響（Android 限制）
- 匯出只會拿到 base.apk；用 split APK 的應用（部分商店版）匯出後未必能單獨安裝
- 批次卸載是逐個呼叫系統卸載對話框（Android 不允許第三方靜默卸載）
- 停用／啟用應用需要系統簽名權限，第三方做不到，所以「已停用」只列出、不提供切換
- 更新檢查受 GitHub 未登入 API 限制：**每 IP 每小時 60 次**。v7.1 起查詢結果快取 5 分鐘，
  被限流或斷網時退回 24 小時內的舊資料，所以多數情況不會再見到紅字；真的撞上等一小時即恢復
- **v7.4 的簽名校驗未在「舊版用另一把 key 簽」的情況下上機測過**：正常升級到 v7.4 之後，之後每一版都用同一把
  debug keystore，所以第 5 關一定過；如果哪天你換了簽名（或裝了別人的同包名版本），把「安全更新」關掉也救不了
  ，只能先卸載舊版 —— 這是 Android 的簽名一致性規則，不是這個 App 的限制
- **v7.3 的下載速度／剩餘時間與暫存清理亦未上機驗過**：速度是 250ms 取樣的平滑值，剩 N 秒 只是線性估算
  （實際會因網絡抖動而偏）；暫存清理靠 ilesDir 的兩個檔案大小加總，若系統把 ilesDir 遷到 adoptable storage，
  數字會顯示該儲存空間的用量，屬正常
- `PackageInstaller` session 這條路未上機驗證：理論上 API 21+ 全支援，但個別 TV 廠商精簡過的
  安裝器可能拒收，程式已在失敗時自動退回舊的 `ACTION_VIEW` 路線
- **密度覆寫（v7.2）只在程式層面驗過**：`densityDpi` 改寫靠 `createConfigurationContext`，
  理論上 API 17+ 全部支援，但個別廠商 ROM 可能忽略 `screenWidthDp` 覆寫，出現「字大了但版面沒跟著」。
  若真的遇到，設定 → 外觀 → 畫面縮放 選「關閉」即時回到舊行為，唔會令 App 用不到
- `debug.keystore` 是公開的，只適合自用與側載；上架商店前必須換私鑰（換了就不能覆蓋升級，要先卸載）

## 授權

目前未指定開源授權（All rights reserved）。想轉載、二次修改或打包分發，請先開 issue 講一聲。