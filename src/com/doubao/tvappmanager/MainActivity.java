package com.doubao.tvappmanager;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 主畫面 v4。
 * UI：左分類欄改成頂部 tab、卡片放大、詳情面板改成分段小卡 + 兩欄按鈕、
 * 多選列做成浮島；設定頁分成「外觀 / 行為 / 關於」三段。
 * 修正：詳情不再被 reload 搶回第一個、焦點丟失、圖示預取塞住主線程、
 * 掃描應用 3×N 次 IPC 改成固定 3 次。
 */
public class MainActivity extends Activity {

    private static final int CAT_ALL = 0;
    private static final int CAT_RECENT = 1;
    private static final int CAT_SYSTEM = 2;
    private static final int CAT_THIRD = 3;
    private static final int CAT_DISABLED = 4;

    private static final int[] CAT_LABELS = {
            R.string.cat_all, R.string.cat_recent, R.string.cat_system,
            R.string.cat_third, R.string.cat_disabled
    };

    private static final String PREFS = "appmgr";
    private static final String KEY_SORT = "sort_mode";
    private static final String KEY_COLS = "cols_mode";
    private static final String KEY_SUB = "show_size";
    private static final String KEY_ANIM = "anim_on";
    private static final String KEY_START = "start_cat";
    private static final String KEY_FAVS = "favs";
    private static final String KEY_AUTO_UPDATE = "auto_update";
    /** v7.4：安全更新開關（預設開）——安裝前五關校驗，並另存一份到 Downloads。 */
    private static final String KEY_SAFE_UPDATE = "safe_update";
    /** v7.0：改完語言要 recreate()，用這個旗標把設定頁重新打開，不讓使用者自己再點一次。 */
    private static final String KEY_REOPEN_SETTINGS = "reopen_settings";

    private static final int UPD_IDLE = 0;
    private static final int UPD_CHECKING = 1;
    private static final int UPD_LATEST = 2;
    private static final int UPD_FOUND = 3;
    private static final int UPD_DOWNLOADING = 4;
    private static final int UPD_ERROR = 5;
    /** v7.1：下載完、校驗過、已交系統安裝器。 */
    private static final int UPD_INSTALLING = 6;

    private static final int REQ_LEGACY_STORAGE = 1001;
    private static final int REQ_PICK_APK = 1002;
    private static final int REQ_READ_STORAGE = 1003;
    /** v8.0：還原設定時用 SAF 揀 JSON。 */
    private static final int REQ_PICK_SETTINGS = 1004;

    private static final int INFO_FROM_MAIN = 0;
    private static final int INFO_FROM_SETTINGS = 1;
    private static final int INFO_FROM_DETAIL = 2;

    private AppRepository repo;
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** v9.9.4：session 交出去之後，等系統回報；冇回報就自己去看裝咗未。 */
    private Runnable installWatch;
    private Theme theme;
    private IconLoader icons;
    private SharedPreferences prefs;

    private float f = 1f;
    private int screenWidthDp = 960;
    private int sortMode = 0;
    private int colsMode = 0;
    private boolean showSize = false;
    private boolean animOn = true;
    private int startCat = 0;

    private RelativeLayout root;
    private LinearLayout tabBar;
    private final List<TextView> tabItems = new ArrayList<TextView>();
    private GridView appGrid;
    private GridView searchGrid;
    private AppAdapter appAdapter;
    private AppAdapter searchAdapter;
    private LinearLayout detailPanel;   // v5：指向中央浮層 detailCard，沿用舊的組裝邏輯
    private LinearLayout settingsBox;
    private LinearLayout infoBox;
    private ImageView ivLogo;
    private FrameLayout logoBox;
    private View headerRule;
    private TextView tvTitle;
    private TextView tvCount;
    private TextView tvEmpty;
    private TextView tvSearchEmpty;
    private TextView tvSearchLabel;
    private TextView btnSearch;
    private TextView btnSettings;
    private TextView btnClean;
    private FrameLayout searchOverlay;
    private FrameLayout settingsOverlay;
    private FrameLayout infoOverlay;
    private EditText searchInput;
    private TextView tvInfoTitle;
    private TextView tvInfoText;
    private TextView btnInfoClose;

    private LinearLayout selectionBar;
    private TextView tvSelCount;
    private TextView btnSelAll;
    private TextView btnSelBackup;
    private TextView btnSelUninstall;
    private TextView btnSelCancel;

    private List<AppEntry> allApps = new ArrayList<AppEntry>();
    private int currentCat = CAT_ALL;
    private boolean firstLoadDone = false;
    private boolean selectionMode = false;
    private String currentDetailPkg;
    private String lastFocusPkg;
    private boolean refocusAfterLoad;
    private int infoFrom = INFO_FROM_MAIN;
    private View firstSettingsChip;

    private ArrayList<String> pendingUninstall;
    private List<AppEntry> pendingBackup;
    private boolean uninstallActive;
    /** 正在等系統卸載對話框回應的包名，用來判斷用戶是否按了「取消」。 */
    private String uninstallCurrent;
    /** 因為「未知來源」被擋下的安裝，回前台且已授權時自動續跑。 */
    private Uri pendingInstallUri;

    // v5：中央詳情浮層 + 安裝 APK 層
    private FrameLayout detailOverlay;
    private LinearLayout detailCard;
    private FrameLayout apkOverlay;
    private LinearLayout apkCard;
    private GridView apkGrid;
    private TextView btnInstall;
    private TextView tvApkTitle;
    private TextView tvApkHint;
    private TextView tvApkEmpty;
    private TextView btnApkRescan;
    private TextView btnApkBack;
    private TextView btnApkGrant;
    private TextView btnApkPick;
    private View firstDetailBtn;
    private AppEntry detailEntry;
    private final List<ApkFinder.ApkFile> apkFiles = new ArrayList<ApkFinder.ApkFile>();
    private final java.util.Map<String, String> apkNotes =
            new java.util.HashMap<String, String>();
    private int scanGen = 0;

    // v6.1 線上更新（v7.1 模組重寫）
    private boolean autoUpdate = true;
    private String curVersion = "";
    private int curCode = 0;
    private int updState = UPD_IDLE;
    private Updater.Release updInfo;
    private String updError = "";
    private int updPct = -1;
    private long updDone = 0;
    private long updTotal = 0;
    private volatile boolean updCancel = false;
    /** 面板狀態文字的一次性覆寫（校驗中、已交安裝器、已取消…）。 */
    private String updStatusOverride = null;
    /** 面板是從設定頁開上來的，關閉時要把設定頁還原。 */
    private boolean updOverSettings = false;
    private TextView tvUpdateStatus;
    private TextView btnUpdateAction;
    /** v7.3：更新暫存空間顯示與清理鍵。 */
    private TextView tvUpdCache;
    private TextView btnUpdCacheClear;
    /** v7.3：Activity 已結束。背景執行緒 post 回來的東西要全部丟掉，否則會碰已 destroy 的 View。 */
    private boolean dead = false;
    /** v7.3：下載速度估算（KB/s）與剩餘時間（秒）。 */
    private long updSpeedBps = 0;
    private long updEtaSec = 0;
    private long updLastTick = 0;
    private long updLastBytes = 0;
    /** v7.4：安全更新（安裝前五關校驗 + 另存 Downloads 保底）。 */
    private boolean safeUpdate = true;
    /** v7.4：上一次校驗通過的簽名指紋，顯示在面板上讓用戶自己核對。 */
    private String updSignerSha = "";

    // v7.1：更新面板（版本對比 + Release 說明 + 進度 + 四顆鍵）
    private FrameLayout updOverlay;
    private LinearLayout updCard;
    private TextView tvUpdMeta;
    private TextView tvUpdSafe;
    private TextView tvUpdState;
    private TextView tvUpdNotes;
    private TextView btnUpdMain;
    private TextView btnUpdRecheck;
    private TextView btnUpdRelease;
    private TextView btnUpdClose;
    private ProgressBar pbUpd;
    private ScrollView updScroll;
    private final Set<String> favs = new HashSet<String>();

    // v8.0：儲存空間總覽（環形圖 + Top 8），整個浮層在程式內建，不靠 XML
    private FrameLayout storageOverlay;
    private StorageRing storageRing;
    private TextView tvStorageNums;
    private TextView tvStorageTop;
    private TextView btnStorageClose;

    // v9.0：掃碼推送 / 桌面管理 / 垃圾清理 / 設備診斷（同樣全部程式內建）
    private PushCenter pushCenter;
    private FrameLayout pushOverlay;
    private QrView pushQr;
    private TextView tvPushUrl;
    private TextView tvPushStatus;
    private TextView tvPushAlt;
    private TextView tvPushLog;
    private final StringBuilder pushLogBuf = new StringBuilder();

    private FrameLayout launchOverlay;
    private LinearLayout launchList;
    private TextView tvLaunchNow;

    private FrameLayout cleanOverlay;
    private LinearLayout cleanList;
    private TextView tvCleanTotal;
    private final List<Cleaner.Item> cleanItems = new ArrayList<Cleaner.Item>();

    private FrameLayout reportOverlay;
    private TextView tvReportBody;
    private String reportText = "";

    // 每個浮層第一顆可聚焦鍵：開層時把焦點搶過來，否則遙控器仍然按到後面那頁
    private TextView fPushBtn;
    private TextView fHomeBtn;
    private TextView fCleanBtn;
    private TextView fReportBtn;

    // ------------------------------------------------------------------ 生命週期

    /**
     * v7.0：介面語言覆寫要在 setContentView 之前生效，所以在這裡包 Context。
     * v7.2：再加一層密度覆寫——先換語言，再依電視解像度校正邏輯寬度，
     * 這樣 xml 裡的固定 dp 與程式裡算出來的 dp 才會用同一把尺。
     */
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(UiScale.wrap(Lang.wrap(base)));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        repo = new AppRepository(this);
        theme = Theme.load(this);
        sortMode = prefs.getInt(KEY_SORT, 0);
        colsMode = prefs.getInt(KEY_COLS, 0);
        showSize = prefs.getBoolean(KEY_SUB, false);
        animOn = prefs.getBoolean(KEY_ANIM, true);
        startCat = prefs.getInt(KEY_START, 0);
        autoUpdate = prefs.getBoolean(KEY_AUTO_UPDATE, true);
        safeUpdate = prefs.getBoolean(KEY_SAFE_UPDATE, true);
        try {
            PackageInfo self = getPackageManager().getPackageInfo(getPackageName(), 0);
            curVersion = self.versionName != null ? self.versionName : String.valueOf(self.versionCode);
            curCode = self.versionCode;
        } catch (Throwable ignored) { }
        currentCat = startCatToCat(startCat);
        icons = new IconLoader(repo.pm());
        loadFavs();

        measureScreen();
        setContentView(R.layout.activity_main);
        bindViews();
        applyThemeChrome();
        applyScale();

        appAdapter = new AppAdapter(this, theme, icons, f);
        appAdapter.setShowSize(showSize);
        appAdapter.setAnimate(animOn);
        appAdapter.setFavs(favs);
        searchAdapter = new AppAdapter(this, theme, icons, f);
        searchAdapter.setAnimate(false);
        searchAdapter.setShowSize(showSize);   // v6.2：之前搜尋結果永遠不顯示大小，跟主畫面不一致
        searchAdapter.setFavs(favs);

        appAdapter.setListener(new AppAdapter.Listener() {
            @Override
            public void onOpen(AppEntry entry) {
                showDetail(entry);
            }

            @Override
            public void onLongPress(AppEntry entry) {
                enterSelection(entry);
            }

            @Override
            public void onToggle(AppEntry entry) {
                appAdapter.toggle(entry.pkg);
                if (appAdapter.selectedCount() == 0) exitSelection(true);
                else {
                    refreshSelectionUi();
                    keepGridFocus();
                }
            }

            @Override
            public void onFocus(AppEntry entry) {
                // v5：詳情改成浮層，焦點移動只記住位置，不再即時更新詳情
                if (entry != null) lastFocusPkg = entry.pkg;
            }
        });
        searchAdapter.setListener(new AppAdapter.Listener() {
            @Override
            public void onOpen(AppEntry entry) {
                hideSearch();          // 詳情浮層在搜尋層下面，先把搜尋關掉才看得見
                showDetail(entry);
            }

            @Override
            public void onLongPress(AppEntry entry) { }

            @Override
            public void onToggle(AppEntry entry) { }

            @Override
            public void onFocus(AppEntry entry) { }
        });
        appGrid.setAdapter(appAdapter);
        searchGrid.setAdapter(searchAdapter);

        buildTabs();
        buildSearch();
        buildDetailPlaceholder();
        prepareSelectionBar();
        setupGridKeys();
        refreshSelectionUi();
        tvCount.setText("");
        reload();
        if (autoUpdate) {
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    checkUpdate(false);
                }
            }, 1500);
        }

        // v7.0：剛剛在設定頁換了語言 → 整個 Activity 重建，回來時把設定頁重新打開
        if (prefs.getBoolean(KEY_REOPEN_SETTINGS, false)) {
            prefs.edit().putBoolean(KEY_REOPEN_SETTINGS, false).apply();
            ui.post(new Runnable() {
                @Override
                public void run() {
                    openSettings();
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (firstLoadDone) {
            refocusAfterLoad = true;
            reload();
        }
        // 從「所有檔案存取」設定頁回來：按鈕狀態要更新，並自動重掃一次
        if (apkOverlay != null && apkOverlay.getVisibility() == View.VISIBLE) {
            updateGrantButton();
            scanApks();
        }
        // 從「安裝未知應用」設定頁回來：已授權就自動接著裝，不用再按一次
        if (pendingInstallUri != null) {
            final Uri again = pendingInstallUri;
            pendingInstallUri = null;
            if (canInstallApk()) {
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        installUri(again);
                    }
                }, 350);
            }
        }
        if (uninstallActive && pendingUninstall != null) {
            // v6：先看剛才那一個是否真的卸掉了。仍是安裝狀態 = 用戶在系統對話框按了取消，
            // 這時整條佇列要停，不能再一個接一個彈下去。
            final String waited = uninstallCurrent;
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (dead) return;
                    if (!uninstallActive) return;
                    if (waited != null && isInstalled(waited)) {
                        cancelUninstallQueue();
                        return;
                    }
                    startNextUninstall();
                }
            }, 700);
        }
        // v7.3：剛把 APK 交了給安裝器就回到前台 —— 要問一次系統到底裝成沒有。
        // 成功的話進程會被殺掉，正常不會走到這裡；會走到的多數是「用戶取消了」。
        if (updState == UPD_INSTALLING) {
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (dead) return;
                    resolvePendingInstall();
                }
            }, 900);
        }
    }

    /** v7.3：把「已交安裝器」這個不明狀態收斂成事實——裝了／沒裝。 */
    private void resolvePendingInstall() {
        if (updState != UPD_INSTALLING) return;
        int now = -1;
        try {
            now = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Throwable ignored) { }
        if (now > curCode) {
            // 已經是新版在跑（某些 ROM 會保留原進程）
            updState = UPD_LATEST;
            updStatusOverride = null;
            if (updOverlay != null && updOverlay.getVisibility() == View.VISIBLE) {
                toast(getString(R.string.upd_installed_ok));
            }
        } else {
            updState = updInfo != null && updInfo.hasApk() ? UPD_FOUND : UPD_IDLE;
            updStatusOverride = getString(R.string.upd_install_not_done);
        }
        renderUpdateUi();
    }

    private boolean isInstalled(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * v7.3：收尾。之前沒有這一段，換語言（recreate）或按 BACK 退出時，
     * 排程中的自動檢查、下載進度、圖示執行緒仍然會把結果 post 回來，
     * 對已 destroy 的 Activity 動 View，運氣好只是白做，運氣不好就是 NPE／閃退。
     */
    @Override
    protected void onDestroy() {
        dead = true;
        updCancel = true;
        ui.removeCallbacksAndMessages(null);
        if (icons != null) icons.shutdown();
        // v9.0：推送服務不能在 App 死掉後還在監聽端口
        try {
            if (pushCenter != null) pushCenter.stop();
        } catch (Throwable ignored) { }
        super.onDestroy();
    }

    /**
     * v9.9.5：TV／盒子 RAM 少，系統一緊張就會開始殺進程。收到「記憶體緊張」時
     * 主動放掉圖示快取（最多 10 MB），不要等 LMK 直接把我們殺掉——
     * 那時候用戶見到的是「應用管家 TV 已停止」，看起來像閃退。
     */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            try { if (icons != null) icons.trim(); } catch (Throwable ignored) { }
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        try { if (icons != null) icons.clear(); } catch (Throwable ignored) { }
    }

    private int startCatToCat(int start) {
        if (start == 1) return CAT_THIRD;
        if (start == 2) return CAT_RECENT;
        return CAT_ALL;
    }

    private void bindViews() {
        root = (RelativeLayout) findViewById(R.id.root);
        ivLogo = (ImageView) findViewById(R.id.ivLogo);
        logoBox = (FrameLayout) findViewById(R.id.logoBox);
        headerRule = (View) findViewById(R.id.headerRule);
        tvTitle = (TextView) findViewById(R.id.tvTitle);
        tvCount = (TextView) findViewById(R.id.tvCount);
        tvEmpty = (TextView) findViewById(R.id.tvEmpty);
        btnSearch = (TextView) findViewById(R.id.btnSearch);
        btnSettings = (TextView) findViewById(R.id.btnSettings);
        btnClean = (TextView) findViewById(R.id.btnClean);
        tabBar = (LinearLayout) findViewById(R.id.tabBar);
        appGrid = (GridView) findViewById(R.id.appGrid);
        searchGrid = (GridView) findViewById(R.id.searchGrid);
        settingsBox = (LinearLayout) findViewById(R.id.settingsBox);
        infoBox = (LinearLayout) findViewById(R.id.infoBox);
        searchOverlay = (FrameLayout) findViewById(R.id.searchOverlay);
        settingsOverlay = (FrameLayout) findViewById(R.id.settingsOverlay);
        infoOverlay = (FrameLayout) findViewById(R.id.infoOverlay);
        searchInput = (EditText) findViewById(R.id.searchInput);
        tvSearchLabel = (TextView) findViewById(R.id.tvSearchLabel);
        tvSearchEmpty = (TextView) findViewById(R.id.tvSearchEmpty);
        tvInfoTitle = (TextView) findViewById(R.id.tvInfoTitle);
        tvInfoText = (TextView) findViewById(R.id.tvInfoText);
        btnInfoClose = (TextView) findViewById(R.id.btnInfoClose);

        selectionBar = (LinearLayout) findViewById(R.id.selectionBar);
        tvSelCount = (TextView) findViewById(R.id.tvSelCount);
        btnSelAll = (TextView) findViewById(R.id.btnSelAll);
        btnSelBackup = (TextView) findViewById(R.id.btnSelBackup);
        btnSelUninstall = (TextView) findViewById(R.id.btnSelUninstall);
        btnSelCancel = (TextView) findViewById(R.id.btnSelCancel);

        btnInstall = (TextView) findViewById(R.id.btnInstall);
        detailOverlay = (FrameLayout) findViewById(R.id.detailOverlay);
        detailCard = (LinearLayout) findViewById(R.id.detailCard);
        apkOverlay = (FrameLayout) findViewById(R.id.apkOverlay);
        apkCard = (LinearLayout) findViewById(R.id.apkCard);
        apkGrid = (GridView) findViewById(R.id.apkGrid);
        tvApkTitle = (TextView) findViewById(R.id.tvApkTitle);
        tvApkHint = (TextView) findViewById(R.id.tvApkHint);
        tvApkEmpty = (TextView) findViewById(R.id.tvApkEmpty);
        btnApkRescan = (TextView) findViewById(R.id.btnApkRescan);
        btnApkBack = (TextView) findViewById(R.id.btnApkBack);
        btnApkGrant = (TextView) findViewById(R.id.btnApkGrant);
        btnApkPick = (TextView) findViewById(R.id.btnApkPick);
        btnApkGrant.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 30 && !hasAllFiles()) gotoAllFilesSettings();
                else requestReadStorage();
            }
        });
        btnApkPick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickApk();
            }
        });
        btnApkRescan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scanApks();
            }
        });
        btnApkBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideApkList();
            }
        });

        // v7.1：更新面板
        updOverlay = (FrameLayout) findViewById(R.id.updOverlay);
        updCard = (LinearLayout) findViewById(R.id.updCard);
        tvUpdMeta = (TextView) findViewById(R.id.tvUpdMeta);
        tvUpdSafe = (TextView) findViewById(R.id.tvUpdSafe);
        tvUpdState = (TextView) findViewById(R.id.tvUpdState);
        tvUpdNotes = (TextView) findViewById(R.id.tvUpdNotes);
        pbUpd = (ProgressBar) findViewById(R.id.pbUpd);
        updScroll = (ScrollView) findViewById(R.id.updScroll);
        btnUpdMain = (TextView) findViewById(R.id.btnUpdMain);
        btnUpdRecheck = (TextView) findViewById(R.id.btnUpdRecheck);
        btnUpdRelease = (TextView) findViewById(R.id.btnUpdRelease);
        btnUpdClose = (TextView) findViewById(R.id.btnUpdClose);
        btnUpdMain.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onUpdMain();
            }
        });
        btnUpdRecheck.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkUpdate(true);
            }
        });
        btnUpdRelease.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openReleasePage();
            }
        });
        btnUpdClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideUpdatePanel();
            }
        });
        detailPanel = detailCard;
    }

    private void applyThemeChrome() {
        root.setBackground(Shapes.screenBg(this, theme));
        tvTitle.setTextColor(theme.textPrimary);
        tvCount.setTextColor(theme.textDim);
        tvEmpty.setTextColor(theme.textDim);
        tvSearchEmpty.setTextColor(theme.textDim);
        tvSearchLabel.setTextColor(theme.accent);

        if (logoBox != null) logoBox.setBackground(Shapes.logoChip(this, theme));
        if (headerRule != null) headerRule.setBackground(Shapes.hairline(this, theme));

        try { ivLogo.setImageResource(R.drawable.ic_launcher); } catch (Throwable ignored) { }

        styleButton(btnSearch);
        styleButton(btnSettings);
        styleButton(btnClean);
        styleButton(btnInstall);

        detailCard.setBackground(Shapes.panelBg(this, theme));
        apkCard.setBackground(Shapes.panelBg(this, theme));
        tvApkTitle.setTextColor(theme.textPrimary);
        tvApkHint.setTextColor(theme.textDim);
        tvApkEmpty.setTextColor(theme.textDim);
        styleButton(btnApkRescan);
        styleButton(btnApkBack);
        styleButton(btnApkGrant);
        styleButton(btnApkPick);
        settingsBox.setBackground(Shapes.panelBg(this, theme));
        infoBox.setBackground(Shapes.panelBg(this, theme));

        searchInput.setBackground(Shapes.searchBox(this, theme));
        searchInput.setTextColor(theme.textPrimary);
        searchInput.setHintTextColor(theme.textDim);

        tvInfoTitle.setTextColor(theme.textPrimary);
        tvInfoText.setTextColor(theme.textSecondary);
        styleButton(btnInfoClose);

        selectionBar.setBackground(Shapes.floatBar(this, theme));
        tvSelCount.setTextColor(theme.accent);
        styleButton(btnSelAll);
        styleButton(btnSelBackup);
        styleButton(btnSelUninstall);
        styleButton(btnSelCancel);

        // v7.1：更新面板
        if (updCard != null) {
            updCard.setBackground(Shapes.panelBg(this, theme));
            tvUpdMeta.setTextColor(theme.textSecondary);
            tvUpdState.setTextColor(theme.textDim);
            tvUpdNotes.setTextColor(theme.textSecondary);
            tvUpdNotes.setLineSpacing(d(3), 1f);
            ((TextView) findViewById(R.id.tvUpdTitle)).setTextColor(theme.accent);
            ((TextView) findViewById(R.id.tvUpdNotesTitle)).setTextColor(theme.textDim);
            styleButton(btnUpdMain);
            styleButton(btnUpdClose);
            styleButton(btnUpdRecheck);
            styleButton(btnUpdRelease);
        }
    }

    private void styleButton(final TextView b) {
        b.setBackground(Shapes.buttonSelector(this, theme));
        b.setTextColor(theme.textPrimary);
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                ((TextView) v).setTextColor(hasFocus ? theme.onAccent : theme.textPrimary);
            }
        });
    }

    private void measureScreen() {
        Configuration cfg = getResources().getConfiguration();
        int dpW = cfg.screenWidthDp;
        if (dpW <= 0) {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            dpW = Math.round(dm.widthPixels / dm.density);
        }
        if (dpW <= 0) dpW = 960;
        screenWidthDp = dpW;
        float s = dpW / 960f;
        if (s < 0.85f) s = 0.85f;
        if (s > 1.35f) s = 1.35f;
        f = s;
    }

    /** v7.2：設定頁顯示電視回報的解像度，以及實際生效的邏輯尺寸。 */
    private String scaleInfoText() {
        int[] r = UiScale.real(this);
        int effW = UiScale.effectiveWidthDp(this);
        Configuration cfg = getResources().getConfiguration();
        int effH = cfg.screenHeightDp > 0 ? cfg.screenHeightDp : effW * 9 / 16;
        try {
            return getString(R.string.scale_info, r[0], r[1], r[2], effW, effH);
        } catch (Throwable t) {
            return "";
        }
    }

    private int d(float dp) {
        return Ui.dp(this, dp * f);
    }

    private int columns() {
        if (colsMode == 1) return 5;
        if (colsMode == 2) return 6;
        if (colsMode == 3) return 7;
        if (screenWidthDp >= 1600) return 7;
        if (screenWidthDp >= 1200) return 6;
        if (screenWidthDp >= 1000) return 5;
        return 5;
    }

    private void applyScale() {
        int cols = columns();
        appGrid.setNumColumns(cols);
        searchGrid.setNumColumns(cols);
        appGrid.setHorizontalSpacing(d(12));
        appGrid.setVerticalSpacing(d(12));
        searchGrid.setHorizontalSpacing(d(12));
        searchGrid.setVerticalSpacing(d(12));
        if (tabBar != null) tabBar.setPadding(0, d(2), 0, d(2));
    }

    // ------------------------------------------------------------------ 分類 tab

    private void buildTabs() {
        tabBar.removeAllViews();
        tabItems.clear();

        for (int i = 0; i < CAT_LABELS.length; i++) {
            final int index = i;
            TextView tab = new TextView(this);
            tab.setText(CAT_LABELS[i]);
            tab.setTextSize(16f * f);
            tab.setGravity(Gravity.CENTER);
            tab.setFocusable(true);
            tab.setLetterSpacing(0.02f);
            tab.setPadding(d(24), d(11), d(24), d(11));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = d(8);
            tab.setLayoutParams(lp);

            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectCategory(index);
                }
            });
            tab.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    boolean on = hasFocus || index == currentCat;
                    ((TextView) v).setTextColor(on ? theme.accent : theme.textSecondary);
                }
            });

            tabBar.addView(tab);
            tabItems.add(tab);
        }

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        tabBar.addView(spacer);

        TextView hint = new TextView(this);
        hint.setText(R.string.main_hint);
        hint.setTextSize(12f * f);
        hint.setTextColor(theme.textDim);
        tabBar.addView(hint);

        refreshTabs();
    }

    private void refreshTabs() {
        for (int i = 0; i < tabItems.size(); i++) {
            TextView tab = tabItems.get(i);
            boolean selected = (i == currentCat);
            tab.setBackground(selected ? Shapes.tabSelected(this, theme)
                    : Shapes.tabSelector(this, theme));
            tab.setTextColor(selected ? theme.accent : theme.textSecondary);
        }
    }

    private void selectCategory(int index) {
        if (index < 0 || index >= CAT_LABELS.length) return;
        if (selectionMode) exitSelection(false);
        currentCat = index;
        refreshTabs();
        applyCategory();
        if (index < tabItems.size()) tabItems.get(index).requestFocus();
    }

    // ------------------------------------------------------------------ 資料

    private void reload() {
        if (allApps.isEmpty()) tvCount.setText(R.string.loading);
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AppEntry> list = repo.loadAll();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;   // v7.3：Activity 已結束就別再碰 View
                        allApps = list;
                        firstLoadDone = true;
                        refreshTabs();
                        applyCategory();
                        if (refocusAfterLoad) {
                            refocusAfterLoad = false;
                            if (!anyOverlayOpen() && !selectionMode) focusGridAt(lastFocusPkg);
                        }
                    }
                });
            }
        }).start();
    }

    private void applyCategory() {
        List<AppEntry> result = new ArrayList<AppEntry>();

        if (currentCat == CAT_RECENT) {
            List<String> order = repo.recentList();
            for (int i = 0; i < order.size(); i++) {
                for (int j = 0; j < allApps.size(); j++) {
                    if (allApps.get(j).pkg.equals(order.get(i))) {
                        result.add(allApps.get(j));
                        break;
                    }
                }
            }
        } else {
            for (int i = 0; i < allApps.size(); i++) {
                AppEntry e = allApps.get(i);
                if (currentCat == CAT_ALL) {
                    result.add(e);
                } else if (currentCat == CAT_SYSTEM && e.system && !e.disabled) {
                    result.add(e);
                } else if (currentCat == CAT_THIRD && !e.system && !e.disabled) {
                    result.add(e);
                } else if (currentCat == CAT_DISABLED && e.disabled) {
                    result.add(e);
                }
            }
        }

        sortApps(result);
        appAdapter.setData(result);
        icons.prefetch(result, 18);
        // 重載後把游標放回原來那個應用，否則從應用回來會跳回第一格（v4.1）
        int keepIdx = appAdapter.indexOf(lastFocusPkg);
        if (keepIdx >= 0) appGrid.setSelection(keepIdx);
        if (selectionMode && appAdapter.selectedCount() == 0) {
            exitSelection(false);
        }
        updateCount(result.size());
        tvEmpty.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);

        // v5：詳情是浮層，重載時只需要確認那個應用還在，不要搶開浮層
        if (detailOverlay.getVisibility() == View.VISIBLE && detailEntry != null) {
            if (findIn(allApps, detailEntry.pkg) == null) hideDetail();
        }
        refreshSelectionUi();
    }

    private AppEntry findIn(List<AppEntry> list, String pkg) {
        if (pkg == null) return null;
        for (int i = 0; i < list.size(); i++) {
            if (pkg.equals(list.get(i).pkg)) return list.get(i);
        }
        return null;
    }

    private void sortApps(List<AppEntry> list) {
        // v5：收藏的應用永遠排最前（其餘才依所選排序）
        if (!favs.isEmpty()) {
            Collections.sort(list, new Comparator<AppEntry>() {
                @Override
                public int compare(AppEntry a, AppEntry b) {
                    boolean fa = favs.contains(a.pkg);
                    boolean fb = favs.contains(b.pkg);
                    if (fa == fb) return 0;
                    return fa ? -1 : 1;
                }
            });
        }
        if (sortMode == 1) {
            Collections.sort(list, new Comparator<AppEntry>() {
                @Override
                public int compare(AppEntry a, AppEntry b) {
                    return Long.compare(b.size, a.size);
                }
            });
        } else if (sortMode == 2) {
            Collections.sort(list, new Comparator<AppEntry>() {
                @Override
                public int compare(AppEntry a, AppEntry b) {
                    return Long.compare(b.installTime, a.installTime);
                }
            });
        }
    }

    private void open(AppEntry e) {
        if (e == null) return;
        if (selectionMode) {
            appAdapter.toggle(e.pkg);
            if (appAdapter.selectedCount() == 0) exitSelection(true);
            else refreshSelectionUi();
            return;
        }
        if (!repo.open(e)) toast(getString(R.string.no_launcher));
    }

    // ------------------------------------------------------------------ 多選

    private void prepareSelectionBar() {
        btnSelAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                appAdapter.selectAll();
                refreshSelectionUi();
            }
        });
        btnSelCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitSelection(true);
            }
        });
        btnSelBackup.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<AppEntry> picked = appAdapter.selectedEntries();
                if (picked.isEmpty()) return;
                startBackup(picked);
            }
        });
        btnSelUninstall.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<AppEntry> picked = appAdapter.selectedEntries();
                if (picked.isEmpty()) return;
                pendingUninstall = new ArrayList<String>();
                for (int i = 0; i < picked.size(); i++) pendingUninstall.add(picked.get(i).pkg);
                uninstallActive = true;
                exitSelection(false);
                startNextUninstall();
            }
        });
    }

    private void enterSelection(AppEntry first) {
        if (selectionMode) return;
        selectionMode = true;
        appAdapter.setSelectionMode(true);
        appAdapter.clearSelection();
        if (first != null) appAdapter.toggle(first.pkg);
        selectionBar.setVisibility(View.VISIBLE);
        appGrid.setPadding(appGrid.getPaddingLeft(), appGrid.getPaddingTop(),
                appGrid.getPaddingRight(), d(96));
        refreshSelectionUi();
    }

    /** 離開多選：焦點一定要回到看得到的地方，否則遙控器會「沒反應」。 */
    private void exitSelection(boolean refocus) {
        selectionMode = false;
        appAdapter.setSelectionMode(false);
        appAdapter.clearSelection();
        selectionBar.setVisibility(View.GONE);
        appGrid.setPadding(appGrid.getPaddingLeft(), appGrid.getPaddingTop(),
                appGrid.getPaddingRight(), d(4));
        refreshSelectionUi();
        if (refocus) focusGrid();
    }

    private void focusGrid() {
        focusGridAt(lastFocusPkg);
    }

    /** 把焦點放回某個應用所在的格子（pkg 為 null 就第一格）。 */
    private void focusGridAt(String pkg) {
        if (appAdapter != null && appAdapter.getCount() > 0) {
            int idx = appAdapter.indexOf(pkg);
            if (idx < 0) idx = 0;
            appGrid.setSelection(idx);
            appGrid.requestFocus();
        } else if (!tabItems.isEmpty()) {
            int i = currentCat >= 0 && currentCat < tabItems.size() ? currentCat : 0;
            tabItems.get(i).requestFocus();
        }
    }

    /** 勾選後如果焦點被 notifyDataSetChanged 弄丟，補回同一格，遙控器才不會「沒反應」。 */
    private void keepGridFocus() {
        if (appGrid.getFocusedChild() == null) focusGridAt(lastFocusPkg);
    }

    private boolean anyOverlayOpen() {
        return searchOverlay.getVisibility() == View.VISIBLE
                || settingsOverlay.getVisibility() == View.VISIBLE
                || infoOverlay.getVisibility() == View.VISIBLE
                || detailOverlay.getVisibility() == View.VISIBLE
                || apkOverlay.getVisibility() == View.VISIBLE
                || (updOverlay != null && updOverlay.getVisibility() == View.VISIBLE)
                || (storageOverlay != null && storageOverlay.getVisibility() == View.VISIBLE)
                || (pushOverlay != null && pushOverlay.getVisibility() == View.VISIBLE)
                || (launchOverlay != null && launchOverlay.getVisibility() == View.VISIBLE)
                || (cleanOverlay != null && cleanOverlay.getVisibility() == View.VISIBLE)
                || (reportOverlay != null && reportOverlay.getVisibility() == View.VISIBLE);
    }

    /** 多選時：網格最底一行再按「下」→ 焦點交給動作列；動作列按「上」→ 回網格。 */
    private void setupGridKeys() {
        appGrid.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode != KeyEvent.KEYCODE_DPAD_DOWN || !selectionMode) return false;
                if (appAdapter == null || appAdapter.getCount() == 0) return false;
                int cols = Math.max(1, appGrid.getNumColumns());
                View foc = appGrid.getFocusedChild();
                if (foc == null) return false;
                int pos = appGrid.getPositionForView(foc);
                if (pos < 0) return false;
                if (pos >= appAdapter.getCount() - cols) {
                    btnSelAll.requestFocus();
                    return true;
                }
                return false;
            }
        });

        View.OnKeyListener toGrid = new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN
                        && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    focusGridAt(lastFocusPkg);
                    return true;
                }
                return false;
            }
        };
        btnSelAll.setOnKeyListener(toGrid);
        btnSelBackup.setOnKeyListener(toGrid);
        btnSelUninstall.setOnKeyListener(toGrid);
        btnSelCancel.setOnKeyListener(toGrid);
    }

    private void refreshSelectionUi() {
        int n = appAdapter == null ? 0 : appAdapter.selectedCount();
        tvSelCount.setText(getString(R.string.sel_fmt, n));
        boolean has = n > 0;
        btnSelBackup.setEnabled(has);
        btnSelUninstall.setEnabled(has);
        btnSelBackup.setAlpha(has ? 1f : 0.4f);
        btnSelUninstall.setAlpha(has ? 1f : 0.4f);
    }

    private void startNextUninstall() {
        if (pendingUninstall == null || !uninstallActive) return;
        if (pendingUninstall.isEmpty()) {
            pendingUninstall = null;
            uninstallActive = false;
            uninstallCurrent = null;
            toast(getString(R.string.uninstall_done));
            reload();
            return;
        }
        String pkg = pendingUninstall.remove(0);
        uninstallCurrent = pkg;
        try {
            Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            startNextUninstall();
        }
    }

    private void cancelUninstallQueue() {
        if (pendingUninstall == null) return;
        pendingUninstall = null;
        uninstallActive = false;
        uninstallCurrent = null;
        toast(getString(R.string.uninstall_cancel));
    }

    // ------------------------------------------------------------------ 匯出 APK

    private void startBackup(List<AppEntry> list) {
        if (list.isEmpty()) return;
        pendingBackup = list;
        if (BackupHelper.needsLegacyPermission()
                && Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQ_LEGACY_STORAGE);
            return;
        }
        runBackup(list);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_READ_STORAGE) {
            boolean granted = results != null && results.length > 0
                    && results[0] == PackageManager.PERMISSION_GRANTED;
            updateGrantButton();
            if (granted) scanApks();
            else toast(getString(R.string.install_grant_denied));
            return;
        }
        if (req != REQ_LEGACY_STORAGE) return;
        boolean granted = results != null && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED;
        if (granted && pendingBackup != null) {
            runBackup(pendingBackup);
        } else {
            pendingBackup = null;
            showInfo(getString(R.string.backup_title),
                    getString(R.string.backup_no_perm), INFO_FROM_MAIN);
        }
    }

    private void runBackup(final List<AppEntry> list) {
        showInfo(getString(R.string.backup_title),
                getString(R.string.backup_running) + "\n\n"
                        + getString(R.string.backup_count, list.size()), INFO_FROM_MAIN);
        BackupHelper.backupAsync(this, list, new BackupHelper.Callback() {
            @Override
            public void onDone(int success, int failed, String location) {
                pendingBackup = null;
                showInfo(getString(R.string.backup_title),
                        getString(R.string.backup_done, success, failed, location), INFO_FROM_MAIN);
                if (selectionMode) exitSelection(false);
            }
        });
    }

    // ------------------------------------------------------------------ 清理

    private void cleanBackground() {
        // v6.2：100 幾個應用逐個 IPC 會在主線程卡住一兩秒（弱 CPU 的電視特別明顯），搬到背景做
        final List<AppEntry> snapshot = new ArrayList<AppEntry>(allApps);
        toast(getString(R.string.clean_running));
        new Thread(new Runnable() {
            @Override
            public void run() {
                final int n = repo.cleanBackground(snapshot);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        toast(getString(R.string.clean_done, n));
                    }
                });
            }
        }).start();
    }

    private void forceStop(final AppEntry e) {
        if (repo.killBackground(e.pkg)) toast(getString(R.string.stop_done, e.label));
        else toast(getString(R.string.stop_unsupported));
    }

    // ------------------------------------------------------------------ 收藏 / 儲存空間

    private void loadFavs() {
        favs.clear();
        String raw = prefs.getString(KEY_FAVS, "");
        if (raw != null && raw.length() > 0) {
            String[] parts = raw.split("\\|");
            for (int i = 0; i < parts.length; i++) {
                if (parts[i].length() > 0) favs.add(parts[i]);
            }
        }
    }

    private void saveFavs() {
        StringBuilder sb = new StringBuilder();
        for (String p : favs) {
            if (sb.length() > 0) sb.append('|');
            sb.append(p);
        }
        prefs.edit().putString(KEY_FAVS, sb.toString()).apply();
    }

    /** 品牌列右上角的計數：應用數 + 內部儲存已用／總量。 */
    private void updateCount(int shown) {
        String used = "—", total = "—";
        try {
            android.os.StatFs fs = new android.os.StatFs(
                    android.os.Environment.getDataDirectory().getAbsolutePath());
            long totalB = fs.getTotalBytes();
            long freeB = fs.getAvailableBytes();
            used = Ui.readableSize(totalB - freeB);
            total = Ui.readableSize(totalB);
        } catch (Throwable ignored) { }
        tvCount.setText(getString(R.string.count_storage, shown, used, total));
    }

    // ------------------------------------------------------------------ 安裝 APK（含本程式升級）

    private void showApkList() {
        if (selectionMode) exitSelection(false);
        hideDetail();
        apkOverlay.setVisibility(View.VISIBLE);
        updateGrantButton();
        scanApks();
    }

    private void hideApkList() {
        apkOverlay.setVisibility(View.GONE);
        scanGen++;              // 作廢還在跑的掃描
        btnApkRescan.setEnabled(true);
        focusGrid();
    }

    /** Android 11 起，沒有「所有檔案存取」就掃不到「下載」資料夾。 */
    private boolean hasAllFiles() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                return android.os.Environment.isExternalStorageManager();
            } catch (Throwable t) {
                return false;
            }
        }
        return true;
    }

    private void updateGrantButton() {
        boolean needAllFiles = Build.VERSION.SDK_INT >= 30 && !hasAllFiles();
        boolean needRead = !needAllFiles && needsReadStorage() && !hasReadStorage();
        if (needAllFiles) {
            btnApkGrant.setText(R.string.install_grant);
            btnApkGrant.setVisibility(View.VISIBLE);
        } else if (needRead) {
            btnApkGrant.setText(R.string.install_grant_read);
            btnApkGrant.setVisibility(View.VISIBLE);
        } else {
            btnApkGrant.setVisibility(View.GONE);
        }
        btnApkPick.setVisibility(View.VISIBLE);
    }

    /** Android 10~12 要讀 MediaStore 的 .apk 索引，必須有 READ_EXTERNAL_STORAGE。 */
    private boolean needsReadStorage() {
        return Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT <= 32;
    }

    private boolean hasReadStorage() {
        if (Build.VERSION.SDK_INT < 23) return true;
        if (Build.VERSION.SDK_INT > 32) return true;   // 33 起這個權限已無效，改走「所有檔案存取」
        try {
            return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private void requestReadStorage() {
        if (!needsReadStorage() || hasReadStorage()) return;
        try {
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE},
                    REQ_READ_STORAGE);
        } catch (Throwable t) {
            toast(getString(R.string.install_grant_failed, t.getClass().getSimpleName()));
        }
    }

    private void gotoAllFilesSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            try {
                Intent i2 = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                i2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i2);
            } catch (Throwable t2) {
                toast(getString(R.string.allfiles_no_page));
            }
        }
    }

    /** 手動選 APK：走系統文件選擇器，不需要任何儲存權限，USB 也選得到。 */
    private void pickApk() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"application/vnd.android.package-archive", "application/octet-stream"});
            startActivityForResult(i, REQ_PICK_APK);
        } catch (Throwable t) {
            toast(getString(R.string.install_pick_failed, t.getClass().getSimpleName()));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK_SETTINGS) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                restoreSettingsFrom(data.getData());
            }
            return;
        }
        if (req != REQ_PICK_APK) return;
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        installUri(data.getData());
    }

    private void scanApks() {
        final int gen = ++scanGen;
        apkFiles.clear();
        apkNotes.clear();
        apkGrid.setAdapter(new ApkAdapter());
        tvApkEmpty.setVisibility(View.GONE);
        tvApkHint.setText(R.string.install_scanning);
        btnApkRescan.setEnabled(false);

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<ApkFinder.ApkFile> found = ApkFinder.scan(MainActivity.this);
                // v6.2：清單先顯示，版本備註逐個補上。之前是全部算完才顯示，
                // 而內容 URI 可能要複製整份 APK 才解析得到，電視上會白等十幾秒。
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != scanGen) return;
                        btnApkRescan.setEnabled(true);
                        tvApkHint.setText(R.string.install_hint);
                        apkFiles.clear();
                        apkFiles.addAll(found);
                        apkNotes.clear();
                        apkGrid.setAdapter(new ApkAdapter());
                        boolean empty = apkFiles.isEmpty();
                        tvApkEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
                        if (empty) {
                            boolean noGrant = Build.VERSION.SDK_INT >= 30 && !hasAllFiles();
                            boolean noRead = needsReadStorage() && !hasReadStorage();
                            if (noGrant) tvApkEmpty.setText(R.string.install_no_grant);
                            else if (noRead) tvApkEmpty.setText(R.string.install_no_read);
                            else tvApkEmpty.setText(R.string.install_empty);
                            if (btnApkGrant.getVisibility() == View.VISIBLE) btnApkGrant.requestFocus();
                            else if (btnApkPick.getVisibility() == View.VISIBLE) btnApkPick.requestFocus();
                            else btnApkRescan.requestFocus();
                        } else {
                            apkGrid.requestFocus();
                            apkGrid.setSelection(0);
                        }
                    }
                });

                // 只為前 10 個算版本關係：再多就要複製太多檔案，不值得
                int noteLimit = Math.min(found.size(), 10);
                for (int i = 0; i < noteLimit; i++) {
                    if (gen != scanGen) return;
                    final ApkFinder.ApkFile f = found.get(i);
                    final String note = versionNote(f);
                    if (note == null || note.length() == 0) continue;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (gen != scanGen) return;
                            apkNotes.put(f.path + "|" + f.name, note);
                            apkGrid.invalidateViews();
                        }
                    });
                }
            }
        }).start();
    }

    /**
     * 讀 APK 的 packageInfo，跟已安裝版本比，回一句人話。
     *
     * v6.2：Android 11 起 MediaStore 給的 DATA 路徑通常「讀得到路徑、讀不到內容」，
     * 舊版直接 getPackageArchiveInfo(path) 會回 null，於是每一個 APK 都被標成
     * 「此檔不是有效的 APK」——明明是好的檔案。現在讀不到就改用 content:// 複製一份到
     * cache 再解析（上限 48 MB），仍然解析不到就留空，不誤導。
     */
    private String versionNote(ApkFinder.ApkFile a) {
        boolean readable = false;
        try {
            readable = a.path != null && a.path.length() > 0 && new File(a.path).canRead();
        } catch (Throwable ignored) { }
        PackageInfo pi = null;
        try {
            if (readable) pi = getPackageManager().getPackageArchiveInfo(a.path, 0);
            else pi = archiveInfoViaUri(a);
        } catch (Throwable ignored) { }
        if (pi == null) {
            return readable ? getString(R.string.install_bad_apk) : "";
        }
        try {
            String nv = pi.versionName != null ? pi.versionName : String.valueOf(pi.versionCode);
            PackageInfo cur = null;
            try {
                cur = getPackageManager().getPackageInfo(pi.packageName, 0);
            } catch (Throwable ignored) { }
            if (cur == null) return getString(R.string.install_ver_new) + " · " + nv;
            String cv = cur.versionName != null ? cur.versionName : String.valueOf(cur.versionCode);
            if (pi.versionCode > cur.versionCode) return getString(R.string.install_ver_up, cv, nv);
            if (pi.versionCode == cur.versionCode) return getString(R.string.install_ver_same, cv);
            return getString(R.string.install_ver_down, cv, nv);
        } catch (Throwable t) {
            return "";
        }
    }

    /** 內容 URI 的 APK：先複製到 cache 才能用 PackageManager 解析。 */
    private PackageInfo archiveInfoViaUri(ApkFinder.ApkFile a) {
        if (a == null || a.uri == null) return null;
        final long cap = 48L * 1024 * 1024;   // 超過就不為了顯示版本去搬檔（電視寫入很慢）
        if (a.size > 0 && a.size > cap) return null;
        File tmp = new File(getCacheDir(), "scan_" + Math.abs(
                (a.path + "|" + a.name).hashCode()) + ".apk");
        java.io.InputStream in = null;
        java.io.FileOutputStream out = null;
        try {
            in = getContentResolver().openInputStream(a.uri);
            if (in == null) return null;
            out = new java.io.FileOutputStream(tmp);
            byte[] buf = new byte[65536];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
                if (total > cap) return null;
            }
            out.flush();
            return getPackageManager().getPackageArchiveInfo(tmp.getAbsolutePath(), 0);
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (out != null) out.close(); } catch (Throwable ignored) { }
            try { tmp.delete(); } catch (Throwable ignored) { }
        }
    }

    private boolean canInstallApk() {
        if (Build.VERSION.SDK_INT < 26) return true;
        try {
            return getPackageManager().canRequestPackageInstalls();
        } catch (Throwable t) {
            return true;
        }
    }

    private void gotoToggleUnknownSource() {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) { }
    }

    private void installApk(ApkFinder.ApkFile f) {
        if (f == null) return;
        installUri(f.uri != null ? f.uri : ApkProvider.uriFor(f.file));
    }

    private void installUri(Uri uri) {
        if (uri == null) return;
        if (!canInstallApk()) {
            // v6.2：舊版先彈一個說明層再跳設定頁，使用者回來時那個層還掛在畫面上；
            // 現在只提示一句、直接跳設定，授權完回到 App 會自動續裝。
            pendingInstallUri = uri;
            toast(getString(R.string.install_unknown_toast));
            gotoToggleUnknownSource();
            return;
        }
        pendingInstallUri = null;

        // v9.2：先走 PackageInstaller session。很多電視 ROM（創維／部分國產固件）的安裝器
        // 讀 content:// 的副本會截斷，然後只彈一句 "There was a problem parsing the package."，
        // 明明檔案本身完好（本機 ZIP + getPackageArchiveInfo 都過）。用 session 由我們自己
        // 把位元組寫入安裝器的 staging，就不再經那條跨 App 的檔案通道。
        File file = fileOfApkUri(uri);
        String pkg = null;
        if (file != null) {
            try {
                PackageInfo pi = getPackageManager()
                        .getPackageArchiveInfo(file.getAbsolutePath(), 0);
                if (pi != null) pkg = pi.packageName;
            } catch (Throwable ignored) { }
            // v9.5：session 若被系統回 STATUS_INVALID，InstallReceiver 會自動用這條再試
            rememberFallback(uri);
            if (installBySession(file, pkg)) return;
        }
        // session 都開唔成（少數 ROM 封了）才退回系統安裝器。
        // v9.4：API 29 起改交公共 Downloads（MediaProvider）那份，唔用自己的 provider
        // —— 我們一退到背景就有機會被電視殺掉，安裝器讀唔到 fd 就報 parse error。
        Uri fallback = uri;
        if (file != null && Build.VERSION.SDK_INT >= 29) {
            Uri pub = SafeInstall.exportToDownloads(this, file, file.getName());
            if (pub != null) fallback = pub;
        }
        if (!SafeInstall.launchInstaller(this, fallback)) {
            toast(getString(R.string.install_failed, "no-installer"));
        }
    }

    /** 由自己的 content://…apk/<path> 反推檔案（別的 App 傳來的 Uri 則回 null，照舊交系統安裝器）。 */
    private File fileOfApkUri(Uri uri) {
        try {
            if (uri == null || !"content".equals(uri.getScheme())) return null;
            if (!ApkProvider.AUTHORITY.equals(uri.getAuthority())) return null;
            String path = uri.getPath();
            if (path == null) return null;
            if (path.startsWith("/")) path = path.substring(1);
            File f = new File(path);
            return f.isFile() ? f : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private class ApkAdapter extends android.widget.BaseAdapter {
        @Override
        public int getCount() {
            return apkFiles.size();
        }

        @Override
        public Object getItem(int position) {
            return apkFiles.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final ApkFinder.ApkFile apk = apkFiles.get(position);
            String note = apkNotes.get(apk.path + "|" + apk.name);

            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setClickable(true);
            row.setBackground(Shapes.buttonSelector(MainActivity.this, theme));
            row.setPadding(d(16), d(6), d(16), d(6));
            row.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, d(note != null && note.length() > 0 ? 70 : 54)));

            LinearLayout top = new LinearLayout(MainActivity.this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            TextView name = new TextView(MainActivity.this);
            name.setText(apk.name);
            name.setTextSize(13.5f * f);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            name.setTextColor(theme.textPrimary);
            name.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            top.addView(name);

            TextView meta = new TextView(MainActivity.this);
            meta.setText(Ui.readableSize(apk.size) + " · " + Ui.date(apk.time));
            meta.setTextSize(11f * f);
            meta.setTextColor(theme.textDim);
            top.addView(meta);
            row.addView(top);

            final TextView sub;
            if (note != null && note.length() > 0) {
                sub = new TextView(MainActivity.this);
                sub.setText(note);
                sub.setTextSize(10.5f * f);
                sub.setSingleLine(true);
                sub.setEllipsize(TextUtils.TruncateAt.END);
                sub.setTextColor(theme.accent);
                sub.setPadding(0, d(2), 0, 0);
                row.addView(sub);
            } else {
                sub = null;
            }

            row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    LinearLayout r = (LinearLayout) v;
                    LinearLayout t = (LinearLayout) r.getChildAt(0);
                    ((TextView) t.getChildAt(0)).setTextColor(
                            hasFocus ? 0xFF14161B : theme.textPrimary);
                    ((TextView) t.getChildAt(1)).setTextColor(
                            hasFocus ? 0xFF14161B : theme.textDim);
                    if (sub != null) sub.setTextColor(hasFocus ? 0xFF14161B : theme.accent);
                }
            });
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    installApk(apk);
                }
            });
            return row;
        }
    }

    // ------------------------------------------------------------------ 詳情面板

    private void buildDetailPlaceholder() {
        detailPanel.removeAllViews();
        TextView t = new TextView(this);
        t.setText(R.string.detail_hint);
        t.setTextSize(13.5f * f);
        t.setTextColor(theme.textDim);
        t.setLineSpacing(d(6), 1f);
        detailPanel.addView(t);
    }

    /** v5：詳情改成中央浮層，卡片直接建在 detailCard 裡。 */
    private void showDetail(final AppEntry e) {
        if (e == null) return;
        detailEntry = e;
        if (e.pkg.equals(currentDetailPkg) && detailPanel.getChildCount() > 0) {
            detailOverlay.setVisibility(View.VISIBLE);
            if (firstDetailBtn != null) firstDetailBtn.requestFocus();
            return;
        }
        currentDetailPkg = e.pkg;
        firstDetailBtn = null;
        detailPanel.removeAllViews();

        // 標頭：圖示 + 名稱 + 包名
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        int isz = d(58);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(isz, isz);
        ilp.rightMargin = d(10);
        icon.setLayoutParams(ilp);
        icons.load(e.info, icon);
        head.addView(icon);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(e.label);
        title.setTextSize(16.5f * f);
        title.setTextColor(theme.textPrimary);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(title);

        TextView pkg = new TextView(this);
        pkg.setText(e.pkg);
        pkg.setTextSize(10.5f * f);
        pkg.setTextColor(theme.textDim);
        pkg.setSingleLine(true);
        pkg.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        pkg.setPadding(0, d(3), 0, 0);
        titles.addView(pkg);

        head.addView(titles);
        detailPanel.addView(head);

        // 統計小卡 2×2
        addStatRow(getString(R.string.stat_version), e.versionLabel(),
                getString(R.string.stat_size), Ui.readableSize(e.size));
        addStatRow(getString(R.string.stat_install), Ui.date(e.installTime),
                getString(R.string.stat_type),
                getString(e.system ? R.string.type_system : R.string.type_user));
        if (e.disabled) {
            addStatRow(getString(R.string.stat_state), getString(R.string.state_off),
                    getString(R.string.stat_note), getString(R.string.need_system_right));
        }

        divider();

        // 兩欄按鈕
        addButtonRow(
                new Btn(getString(R.string.action_open), 0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        open(e);
                    }
                }),
                new Btn(getString(R.string.action_backup), 0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        List<AppEntry> one = new ArrayList<AppEntry>();
                        one.add(e);
                        startBackup(one);
                    }
                })
        );
        addButtonRow(
                new Btn(getString(R.string.action_stop), 0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        forceStop(e);
                    }
                }),
                new Btn(getString(R.string.action_perm), 0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        List<String> lines = repo.permissionLines(e.pkg);
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < lines.size(); i++) {
                            if (i > 0) sb.append('\n');
                            sb.append(lines.get(i));
                        }
                        showInfo(getString(R.string.info_perm_title, e.label), sb.toString(), INFO_FROM_DETAIL);
                    }
                })
        );
        addButtonRow(
                new Btn(getString(R.string.action_adv), 0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        // v8.0：權限 + 進階資訊（來源／SDK／簽名／UID／資料目錄／ABI／旗標）
                        StringBuilder sb = new StringBuilder();
                        List<String> lines = repo.permissionLines(e.pkg);
                        sb.append("── ").append(getString(R.string.info_perm_section))
                                .append(" ──\n");
                        if (lines.isEmpty()) {
                            sb.append(getString(R.string.perm_none));
                        } else {
                            for (int i = 0; i < lines.size(); i++) {
                                if (i > 0) sb.append('\n');
                                sb.append(lines.get(i));
                            }
                        }
                        sb.append("\n\n").append(AppFacts.build(MainActivity.this, e));
                        showInfo(getString(R.string.info_adv_title, e.label), sb.toString(),
                                INFO_FROM_DETAIL);
                    }
                }),
                new Btn(getString(R.string.action_perm), 0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        List<String> lines = repo.permissionLines(e.pkg);
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < lines.size(); i++) {
                            if (i > 0) sb.append('\n');
                            sb.append(lines.get(i));
                        }
                        showInfo(getString(R.string.info_perm_title, e.label), sb.toString(), INFO_FROM_DETAIL);
                    }
                })
        );
        addButtonRow(
                new Btn(getString(R.string.action_info), 0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + e.pkg));
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(i);
                        } catch (Throwable t) {
                            toast(getString(R.string.app_info_unsupported));
                        }
                    }
                }),
                new Btn(getString(R.string.action_uninstall), 1, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        hideDetail();
                        pendingUninstall = new ArrayList<String>();
                        pendingUninstall.add(e.pkg);
                        uninstallActive = true;
                        startNextUninstall();
                    }
                })
        );

        final boolean fav = favs.contains(e.pkg);
        addButtonRow(
                new Btn(getString(fav ? R.string.action_unfav : R.string.action_fav), 0,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if (favs.contains(e.pkg)) favs.remove(e.pkg);
                                else favs.add(e.pkg);
                                saveFavs();
                                appAdapter.setFavs(favs);
                                searchAdapter.setFavs(favs);
                                applyCategory();
                                hideDetail();
                                focusGridAt(e.pkg);
                            }
                        }),
                new Btn(getString(R.string.close), 0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        hideDetail();
                    }
                })
        );

        detailOverlay.setVisibility(View.VISIBLE);
        if (firstDetailBtn != null) firstDetailBtn.requestFocus();
    }

    private void hideDetail() {
        detailOverlay.setVisibility(View.GONE);
        currentDetailPkg = null;   // 下次開啟要重新建，避免顯示舊資料（例如卸載／改收藏後）
    }

    private void divider() {
        View line = new View(this);
        line.setBackgroundColor(theme.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, d(0.7f)));
        lp.topMargin = d(12);
        lp.bottomMargin = d(12);
        line.setLayoutParams(lp);
        detailPanel.addView(line);
    }

    private void addStatRow(String k1, String v1, String k2, String v2) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = d(8);
        row.setLayoutParams(rlp);

        row.addView(makeStat(k1, v1, true));
        row.addView(makeStat(k2, v2, false));
        detailPanel.addView(row);
    }

    private View makeStat(String key, String value, boolean leftCell) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setBackground(Shapes.statCell(this, theme));
        cell.setPadding(d(9), d(7), d(9), d(7));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (leftCell) lp.rightMargin = d(4);
        else lp.leftMargin = d(4);
        cell.setLayoutParams(lp);

        TextView k = new TextView(this);
        k.setText(key);
        k.setTextSize(10f * f);
        k.setTextColor(theme.textDim);
        cell.addView(k);

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(12.5f * f);
        v.setTextColor(theme.textSecondary);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setPadding(0, d(2), 0, 0);
        cell.addView(v);
        return cell;
    }

    private static class Btn {
        final String text;
        final int kind;
        final View.OnClickListener click;

        Btn(String text, int kind, View.OnClickListener click) {
            this.text = text;
            this.kind = kind;
            this.click = click;
        }
    }

    private void addButtonRow(Btn a, Btn b) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = d(6);
        row.setLayoutParams(rlp);
        row.addView(makeButton(a, true));
        row.addView(makeButton(b, false));
        detailPanel.addView(row);
    }

    private View makeButton(Btn spec, boolean left) {
        TextView b = new TextView(this);
        b.setText(spec.text);
        b.setTextSize(12.5f * f);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setBackground(spec.kind == 1 ? Shapes.dangerButtonSelector(this, theme)
                : Shapes.buttonSelector(this, theme));
        b.setTextColor(theme.textPrimary);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, d(38), 1f);
        if (left) lp.rightMargin = d(3);
        else lp.leftMargin = d(3);
        b.setLayoutParams(lp);

        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                ((TextView) v).setTextColor(hasFocus ? theme.onAccent : theme.textPrimary);
            }
        });
        b.setOnClickListener(spec.click);
        if (firstDetailBtn == null) firstDetailBtn = b;
        return b;
    }

    // ------------------------------------------------------------------ 搜尋

    private void buildSearch() {
        searchInput.setTextSize(19f * f);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderSearch(s == null ? "" : s.toString().trim());
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

        btnSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSearch();
            }
        });
        btnSettings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettings();
            }
        });
        btnClean.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cleanBackground();
            }
        });
        btnInstall.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showApkList();
            }
        });
    }

    private void showSearch() {
        if (selectionMode) exitSelection(false);
        searchOverlay.setVisibility(View.VISIBLE);
        searchInput.setText("");
        renderSearch("");
        searchInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(searchInput, InputMethodManager.SHOW_FORCED);
    }

    private void hideSearch() {
        searchOverlay.setVisibility(View.GONE);
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        btnSearch.requestFocus();
    }

    private void renderSearch(String q) {
        String key = q == null ? "" : q.toLowerCase();
        List<AppEntry> result = new ArrayList<AppEntry>();
        for (int i = 0; i < allApps.size(); i++) {
            AppEntry e = allApps.get(i);
            if (key.length() == 0
                    || e.label.toLowerCase().contains(key)
                    || e.pkg.toLowerCase().contains(key)) {
                result.add(e);
            }
        }
        sortApps(result);
        searchAdapter.setData(result);
        icons.prefetch(result, 12);
        tvSearchEmpty.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ 設定

    private void openSettings() {
        if (selectionMode) exitSelection(false);
        settingsOverlay.setVisibility(View.VISIBLE);
        buildSettings();
    }

    private void closeSettings() {
        settingsOverlay.setVisibility(View.GONE);
        btnSettings.requestFocus();
    }

    private void buildSettings() {
        settingsBox.removeAllViews();
        firstSettingsChip = null;

        TextView head = new TextView(this);
        head.setText(R.string.settings);
        head.setTextSize(21f * f);
        head.setTextColor(theme.textPrimary);
        head.setPadding(0, 0, 0, d(6));
        settingsBox.addView(head);

        addSection(R.string.sec_lang);
        // v9.9.1：四個選項，顯示順序與 Lang 的編號是兩件事，所以用一張表對應
        final int[] langModes = {Lang.AUTO, Lang.ZH, Lang.HANS, Lang.EN};
        int langPos = 0;
        for (int i = 0; i < langModes.length; i++) {
            if (langModes[i] == Lang.index(this)) langPos = i;
        }
        addOptionRow(getString(R.string.settings_lang),
                new String[]{getString(R.string.lang_auto), getString(R.string.lang_zh),
                        getString(R.string.lang_hans), getString(R.string.lang_en)},
                langPos, new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        int mode = langModes[index];
                        if (Lang.index(MainActivity.this) == mode) return;
                        Lang.save(MainActivity.this, mode);
                        // 語言要影響 attachBaseContext，只能整個 Activity 重建；
                        // 用旗標讓重建後自動再打開設定頁，使用者不用自己再點一次
                        prefs.edit().putBoolean(KEY_REOPEN_SETTINGS, true).apply();
                        recreate();
                    }
                });

        TextView langHint = new TextView(this);
        langHint.setText(R.string.lang_hint);
        langHint.setTextSize(10.5f * f);
        langHint.setTextColor(theme.textDim);
        langHint.setPadding(d(2), d(4), d(2), 0);
        settingsBox.addView(langHint);

        addSection(R.string.sec_look);
        addOptionRow(getString(R.string.settings_theme),
                getResources().getStringArray(R.array.theme_names),
                Theme.loadIndex(this), new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        Theme.saveIndex(MainActivity.this, index);
                        recreate();
                    }
                });

        // v7.2：依電視解像度自動調介面密度（4K 電視上不再變螞蟻）
        addOptionRow(getString(R.string.settings_scale),
                new String[]{getString(R.string.scale_auto), getString(R.string.scale_small),
                        getString(R.string.scale_normal), getString(R.string.scale_large),
                        getString(R.string.scale_off)},
                UiScale.index(this), new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        if (UiScale.index(MainActivity.this) == index) return;
                        UiScale.save(MainActivity.this, index);
                        // 密度是在 attachBaseContext 決定的，只能整個 Activity 重建
                        prefs.edit().putBoolean(KEY_REOPEN_SETTINGS, true).apply();
                        recreate();
                    }
                });

        TextView scaleInfo = new TextView(this);
        scaleInfo.setText(scaleInfoText());
        scaleInfo.setTextSize(10.5f * f);
        scaleInfo.setTextColor(theme.textDim);
        scaleInfo.setLineSpacing(d(2), 1f);
        scaleInfo.setPadding(d(2), d(2), d(2), d(4));
        settingsBox.addView(scaleInfo);

        addOptionRow(getString(R.string.settings_cols),
                new String[]{getString(R.string.cols_auto), getString(R.string.cols_5),
                        getString(R.string.cols_6), getString(R.string.cols_7)},
                colsMode, new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        colsMode = index;
                        prefs.edit().putInt(KEY_COLS, index).apply();
                        applyScale();
                        appGrid.requestLayout();
                        appGrid.invalidateViews();
                        buildSettings();
                    }
                });
        addOptionRow(getString(R.string.settings_sub),
                new String[]{getString(R.string.off), getString(R.string.on)},
                showSize ? 1 : 0, new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        showSize = index == 1;
                        prefs.edit().putBoolean(KEY_SUB, showSize).apply();
                        appAdapter.setShowSize(showSize);
                        searchAdapter.setShowSize(showSize);
                        buildSettings();
                    }
                });
        addOptionRow(getString(R.string.settings_anim),
                new String[]{getString(R.string.off), getString(R.string.on)},
                animOn ? 1 : 0, new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        animOn = index == 1;
                        prefs.edit().putBoolean(KEY_ANIM, animOn).apply();
                        appAdapter.setAnimate(animOn);
                        buildSettings();
                    }
                });

        addSection(R.string.sec_behavior);
        addOptionRow(getString(R.string.settings_sort),
                new String[]{getString(R.string.sort_name), getString(R.string.sort_size),
                        getString(R.string.sort_time)},
                sortMode, new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        sortMode = index;
                        prefs.edit().putInt(KEY_SORT, index).apply();
                        buildSettings();
                        applyCategory();
                    }
                });
        addOptionRow(getString(R.string.settings_start),
                new String[]{getString(R.string.start_all), getString(R.string.start_third),
                        getString(R.string.start_recent)},
                startCat, new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        startCat = index;
                        prefs.edit().putInt(KEY_START, index).apply();
                        buildSettings();
                    }
                });

        addSection(R.string.sec_update);
        tvUpdateStatus = new TextView(this);
        tvUpdateStatus.setTextSize(12.5f * f);
        tvUpdateStatus.setTextColor(theme.textDim);
        tvUpdateStatus.setLineSpacing(d(3), 1f);
        tvUpdateStatus.setPadding(d(2), d(4), d(2), d(6));
        settingsBox.addView(tvUpdateStatus);

        btnUpdateAction = new TextView(this);
        btnUpdateAction.setTextSize(14f * f);
        btnUpdateAction.setGravity(Gravity.CENTER);
        btnUpdateAction.setFocusable(true);
        btnUpdateAction.setBackground(Shapes.buttonSelector(this, theme));
        btnUpdateAction.setTextColor(theme.textPrimary);
        btnUpdateAction.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, d(42)));
        btnUpdateAction.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                ((TextView) v).setTextColor(hasFocus ? theme.onAccent : theme.textPrimary);
            }
        });
        btnUpdateAction.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // v7.1：設定頁只留一顆「開啟更新面板」，下載與進度都在面板裡
                if (updState == UPD_CHECKING) return;
                showUpdatePanel();
                if (updState == UPD_IDLE || updState == UPD_ERROR) checkUpdate(true);
            }
        });
        settingsBox.addView(btnUpdateAction);
        renderUpdateRow();

        // v7.3：更新暫存一覽 + 一鍵清理（.part 續傳檔會一直佔位）
        tvUpdCache = new TextView(this);
        tvUpdCache.setTextSize(10.5f * f);
        tvUpdCache.setTextColor(theme.textDim);
        tvUpdCache.setPadding(d(2), d(6), d(2), d(4));
        tvUpdCache.setText(cacheInfoText());
        settingsBox.addView(tvUpdCache);

        btnUpdCacheClear = new TextView(this);
        btnUpdCacheClear.setText(R.string.upd_cache_clear);
        btnUpdCacheClear.setTextSize(13f * f);
        btnUpdCacheClear.setGravity(Gravity.CENTER);
        btnUpdCacheClear.setFocusable(true);
        btnUpdCacheClear.setBackground(Shapes.buttonSelector(this, theme));
        btnUpdCacheClear.setTextColor(theme.textPrimary);
        btnUpdCacheClear.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, d(38)));
        btnUpdCacheClear.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                ((TextView) v).setTextColor(hasFocus ? theme.onAccent : theme.textPrimary);
            }
        });
        btnUpdCacheClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearUpdateCache();
            }
        });
        settingsBox.addView(btnUpdCacheClear);

        // v7.4：安全更新開關（預設開）。開＝安裝前五關校驗 + 另存 Downloads；關＝舊行為。
        addOptionRow(getString(R.string.upd_safe_title),
                new String[]{getString(R.string.off), getString(R.string.on)},
                safeUpdate ? 1 : 0, new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        safeUpdate = index == 1;
                        prefs.edit().putBoolean(KEY_SAFE_UPDATE, safeUpdate).apply();
                        buildSettings();
                    }
                });

        TextView safeHint = new TextView(this);
        safeHint.setText(R.string.upd_safe_hint);
        safeHint.setTextSize(10.5f * f);
        safeHint.setTextColor(theme.textDim);
        safeHint.setPadding(d(2), d(2), d(2), d(8));
        settingsBox.addView(safeHint);

        addOptionRow(getString(R.string.update_auto),
                new String[]{getString(R.string.off), getString(R.string.on)},
                autoUpdate ? 1 : 0, new OptionCallback() {
                    @Override
                    public void onPick(int index) {
                        autoUpdate = index == 1;
                        prefs.edit().putBoolean(KEY_AUTO_UPDATE, autoUpdate).apply();
                        buildSettings();
                    }
                });

        TextView srcHint = new TextView(this);
        srcHint.setText(R.string.update_source);
        srcHint.setTextSize(10.5f * f);
        srcHint.setTextColor(theme.textDim);
        srcHint.setPadding(d(2), d(6), d(2), 0);
        settingsBox.addView(srcHint);

        // v9.0：工具段——掃碼推送、桌面管理、垃圾清理、設備診斷
        addSection(R.string.sec_tools);
        TextView bPush = settingsAction(R.string.act_push);
        bPush.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPush();
            }
        });
        settingsBox.addView(bPush);

        TextView bHome = settingsAction(R.string.act_launcher);
        bHome.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLauncher();
            }
        });
        settingsBox.addView(bHome);

        TextView bClean = settingsAction(R.string.act_clean);
        bClean.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCleaner();
            }
        });
        settingsBox.addView(bClean);

        TextView bReport = settingsAction(R.string.act_report);
        bReport.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showReport();
            }
        });
        settingsBox.addView(bReport);

        TextView toolsHint = new TextView(this);
        toolsHint.setText(R.string.tools_hint);
        toolsHint.setTextSize(10.5f * f);
        toolsHint.setTextColor(theme.textDim);
        toolsHint.setLineSpacing(d(2), 1f);
        toolsHint.setPadding(d(2), d(6), d(2), 0);
        settingsBox.addView(toolsHint);

        // v8.0：資料工具——空間總覽、清單 CSV、設定備份／還原
        addSection(R.string.sec_data);
        TextView bStorage = settingsAction(R.string.act_storage);
        bStorage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showStorage();
            }
        });
        settingsBox.addView(bStorage);

        TextView bCsv = settingsAction(R.string.act_csv);
        bCsv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exportAppsCsv();
            }
        });
        settingsBox.addView(bCsv);

        TextView bCfg = settingsAction(R.string.act_backup_cfg);
        bCfg.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exportSettingsJson();
            }
        });
        settingsBox.addView(bCfg);

        TextView bRestore = settingsAction(R.string.act_restore_cfg);
        bRestore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickSettingsFile();
            }
        });
        settingsBox.addView(bRestore);

        TextView dataHint = new TextView(this);
        dataHint.setText(R.string.data_hint);
        dataHint.setTextSize(10.5f * f);
        dataHint.setTextColor(theme.textDim);
        dataHint.setLineSpacing(d(2), 1f);
        dataHint.setPadding(d(2), d(6), d(2), 0);
        settingsBox.addView(dataHint);

        addSection(R.string.sec_about);
        TextView rank = new TextView(this);
        rank.setText(getString(R.string.action_rank));
        rank.setTextSize(14f * f);
        rank.setGravity(Gravity.CENTER);
        rank.setFocusable(true);
        rank.setBackground(Shapes.buttonSelector(this, theme));
        rank.setTextColor(theme.textPrimary);
        rank.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, d(42)));
        rank.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                ((TextView) v).setTextColor(hasFocus ? theme.onAccent : theme.textPrimary);
            }
        });
        rank.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRank();
            }
        });
        settingsBox.addView(rank);

        TextView about = new TextView(this);
        about.setText(getString(R.string.settings_about));
        about.setTextSize(14f * f);
        about.setGravity(Gravity.CENTER);
        about.setFocusable(true);
        about.setBackground(Shapes.buttonSelector(this, theme));
        about.setTextColor(theme.textPrimary);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, d(42));
        about.setLayoutParams(alp);
        about.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                ((TextView) v).setTextColor(hasFocus ? theme.onAccent : theme.textPrimary);
            }
        });
        about.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAbout();
            }
        });
        settingsBox.addView(about);

        TextView hint = new TextView(this);
        hint.setText(R.string.settings_hint);
        hint.setTextSize(11.5f * f);
        hint.setTextColor(theme.textDim);
        hint.setPadding(0, d(12), 0, 0);
        settingsBox.addView(hint);

        if (firstSettingsChip != null) firstSettingsChip.requestFocus();
    }

    private void addSection(int titleRes) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = d(12);
        rlp.bottomMargin = d(6);
        row.setLayoutParams(rlp);

        TextView t = new TextView(this);
        t.setText(titleRes);
        t.setTextSize(13f * f);
        t.setTextColor(theme.accent);
        row.addView(t);

        View line = new View(this);
        line.setBackgroundColor(theme.divider);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, Math.max(1, d(0.7f)), 1f);
        llp.leftMargin = d(10);
        line.setLayoutParams(llp);
        row.addView(line);

        settingsBox.addView(row);
    }

    private interface OptionCallback {
        void onPick(int index);
    }

    private void addOptionRow(String label, String[] options, int selected,
                              final OptionCallback callback) {
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(12.5f * f);
        l.setTextColor(theme.textDim);
        l.setPadding(0, 0, 0, d(6));
        settingsBox.addView(l);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = d(6);
        row.setLayoutParams(rlp);

        for (int i = 0; i < options.length; i++) {
            final int index = i;
            TextView chip = new TextView(this);
            chip.setText(options[i]);
            chip.setTextSize(13.5f * f);
            chip.setGravity(Gravity.CENTER);
            chip.setFocusable(true);
            chip.setPadding(d(18), d(9), d(18), d(9));
            chip.setTextColor(index == selected ? theme.accent : theme.textSecondary);
            chip.setBackground(index == selected ? Shapes.chipSelected(this, theme)
                    : Shapes.chipSelector(this, theme));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = d(8);
            chip.setLayoutParams(clp);

            chip.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    // v6.2：離開焦點要還原顏色，否則掃過一輪之後所有 chip 都變成強調色，
                    // 看起來像全部都被選中了
                    ((TextView) v).setTextColor(hasFocus || index == selected
                            ? theme.accent : theme.textSecondary);
                }
            });
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    callback.onPick(index);
                }
            });

            row.addView(chip);
            if (firstSettingsChip == null) firstSettingsChip = chip;
        }

        settingsBox.addView(row);
    }

    /** v6：應用大小排行，用方塊字元畫橫條，不用額外 View。 */
    private void showRank() {
        List<AppEntry> list = new ArrayList<AppEntry>();
        for (int i = 0; i < allApps.size(); i++) {
            AppEntry e = allApps.get(i);
            if (e.size > 0) list.add(e);
        }
        Collections.sort(list, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return Long.compare(b.size, a.size);
            }
        });

        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.rank_hint)).append("\n\n");
        long max = list.isEmpty() ? 1 : list.get(0).size;
        int top = Math.min(15, list.size());
        for (int i = 0; i < top; i++) {
            AppEntry e = list.get(i);
            int cells = (int) Math.max(1, Math.round(e.size * 16.0 / max));
            StringBuilder bar = new StringBuilder();
            for (int c = 0; c < 16; c++) bar.append(c < cells ? '\u2588' : '\u2591');
            String label = e.label == null ? e.pkg : e.label;
            if (label.length() > 12) label = label.substring(0, 12);
            sb.append(String.format("%2d. %-12s %s %s\n",
                    i + 1, label, bar.toString(), Ui.readableSize(e.size)));
        }
        long total = 0;
        for (int i = 0; i < list.size(); i++) total += list.get(i).size;
        sb.append("\n").append(getString(R.string.rank_total, list.size(), Ui.readableSize(total)));
        showInfo(getString(R.string.rank_title), sb.toString(), INFO_FROM_SETTINGS);
    }

    // ------------------------------------------------------------------ 線上更新（GitHub Releases）

    /** v7.1：更新失敗原因一律走 Updater.Fail 的代碼，才能按目前介面語言顯示。 */
    private String updateErrorText(Throwable t) {
        if (t instanceof Updater.Fail) {
            Updater.Fail f = (Updater.Fail) t;
            switch (f.kind) {
                case Updater.KIND_RATE:      return getString(R.string.err_rate);
                case Updater.KIND_404:       return getString(R.string.err_404);
                case Updater.KIND_HTTP:      return getString(R.string.err_http, f.detail);
                case Updater.KIND_NOVER:     return getString(R.string.err_nover);
                case Updater.KIND_NOAPK:     return getString(R.string.err_noapk);
                case Updater.KIND_EMPTY:     return getString(R.string.err_empty_file);
                case Updater.KIND_CANCELLED: return getString(R.string.upd_err_cancel);
                case Updater.KIND_HASH:      return getString(R.string.upd_err_hash);
                case Updater.KIND_ZIP:       return getString(R.string.upd_err_zip);
                case Updater.KIND_PARTIAL:
                    return getString(R.string.err_partial, f.detail, f.detail2);
                case Updater.KIND_NET:
                    return getString(R.string.err_net, f.detail);
                default: break;
            }
        }
        String m = t == null ? null : t.getMessage();
        if (m == null || m.length() == 0) {
            return t == null ? getString(R.string.err_empty_file) : t.getClass().getSimpleName();
        }
        return getString(R.string.err_net, m);
    }

private void checkUpdate(final boolean userInitiated) {
        if (updState == UPD_CHECKING || updState == UPD_DOWNLOADING) return;
        updState = UPD_CHECKING;
        updError = "";
        updStatusOverride = null;
        if (userInitiated) showUpdatePanel();
        renderUpdateUi();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Updater.Release rel = null;
                Throwable err = null;
                try {
                    // 手動按檢查時 force=true，不吃 5 分鐘快取
                    rel = Updater.fetch(MainActivity.this, userInitiated);
                } catch (Throwable t) {
                    err = t;
                }
                final Updater.Release fr = rel;
                final Throwable fe = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        if (fe != null) {
                            String msg = updateErrorText(fe);
                            if (!userInitiated) {
                                // 開機自動檢查失敗（沒網絡、限流）不該在設定頁留紅字
                                updState = UPD_IDLE;
                                updError = "";
                            } else {
                                updState = UPD_ERROR;
                                updError = msg;
                            }
                            renderUpdateUi();
                            if (userInitiated) toast(getString(R.string.update_failed, msg));
                            return;
                        }
                        updInfo = fr;
                        boolean newer = fr != null && Updater.compareVersion(fr.version, curVersion) > 0;
                        updState = newer ? UPD_FOUND : UPD_LATEST;
                        renderUpdateUi();
                        if (newer && !userInitiated) {
                            toast(getString(R.string.update_new_toast, fr.version));
                        } else if (!newer && userInitiated) {
                            toast(getString(R.string.update_latest, curVersion));
                        }
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------------ 更新面板

    private void showUpdatePanel() {
        if (updOverlay == null) return;
        // 面板浮在設定頁之上：先把設定頁收起來，避免 D-pad 焦點漏到後面那一層
        if (settingsOverlay.getVisibility() == View.VISIBLE) {
            updOverSettings = true;
            settingsOverlay.setVisibility(View.GONE);
        }
        updOverlay.setVisibility(View.VISIBLE);
        renderUpdateUi();
        if (btnUpdMain != null) btnUpdMain.requestFocus();
    }

    private void hideUpdatePanel() {
        if (updOverlay != null) updOverlay.setVisibility(View.GONE);
        if (updOverSettings) {
            updOverSettings = false;
            settingsOverlay.setVisibility(View.VISIBLE);
            if (firstSettingsChip != null) {
                firstSettingsChip.requestFocus();
            }
            return;
        }
        if (settingsOverlay.getVisibility() == View.VISIBLE && firstSettingsChip != null) {
            firstSettingsChip.requestFocus();
            return;
        }
        focusGrid();
    }

    private void renderUpdateUi() {
        renderUpdateRow();
        renderUpdatePanel();
    }

    private void renderUpdatePanel() {
        if (updOverlay == null || tvUpdMeta == null) return;

        // 版本對比行
        if (updInfo != null && updInfo.version.length() > 0
                && Updater.compareVersion(updInfo.version, curVersion) > 0) {
            tvUpdMeta.setText(getString(R.string.upd_meta, curVersion, updInfo.version,
                    updInfo.apkSize > 0 ? Ui.readableSize(updInfo.apkSize) : "-"));
        } else {
            tvUpdMeta.setText(getString(R.string.upd_meta_same, curVersion));
        }

        // v7.4：安全更新狀態 + 校驗通過後的簽名指紋（讓用戶自己核對是不是同一把 key）
        if (tvUpdSafe != null) {
            String line = getString(R.string.upd_safe_row,
                    getString(safeUpdate ? R.string.on : R.string.off));
            if (safeUpdate && updSignerSha.length() >= 12) {
                line += "\n" + getString(R.string.upd_sig_ok, updSignerSha.substring(0, 12) + "…");
            }
            tvUpdSafe.setText(line);
        }

        // 狀態行
        String status;
        if (updStatusOverride != null) {
            status = updStatusOverride;
        } else {
            switch (updState) {
                case UPD_CHECKING:
                    status = getString(R.string.upd_state_checking);
                    break;
                case UPD_FOUND:
                    status = getString(R.string.upd_state_found, updInfo == null ? "" : updInfo.version);
                    break;
                case UPD_LATEST:
                    status = getString(R.string.upd_state_latest);
                    break;
                case UPD_DOWNLOADING:
                    if (updPct >= 0) {
                        status = getString(R.string.upd_state_dling, updPct,
                                Ui.readableSize(updDone), Ui.readableSize(updTotal));
                    } else {
                        status = getString(R.string.upd_state_dling_nolen, Ui.readableSize(updDone));
                    }
                    // v7.3：加上速度與剩餘時間，慢速網絡一眼知道要等多久
                    if (updSpeedBps > 0) {
                        status += " · " + getString(R.string.upd_speed, Ui.readableSize(updSpeedBps));
                    }
                    if (updEtaSec > 0) {
                        status += " · " + getString(R.string.upd_eta, etaText(updEtaSec));
                    }
                    break;
                case UPD_INSTALLING:
                    status = getString(R.string.upd_state_installing,
                            updInfo == null ? "-" : updInfo.apkName);
                    break;
                case UPD_ERROR:
                    status = getString(R.string.upd_state_error, updError);
                    break;
                default:
                    status = getString(R.string.upd_state_idle, getString(R.string.upd_btn_recheck));
                    break;
            }
        }
        tvUpdState.setText(status);
        tvUpdState.setTextColor(updState == UPD_ERROR ? theme.dangerTint
                : (updState == UPD_FOUND ? theme.accent : theme.textDim));

        // 進度條
        boolean showBar = updState == UPD_DOWNLOADING && updPct >= 0;
        pbUpd.setVisibility(showBar ? View.VISIBLE : View.GONE);
        if (showBar) pbUpd.setProgress(updPct);

        // Release 說明
        String notes = updInfo == null ? "" : updInfo.notes;
        tvUpdNotes.setText(notes.length() == 0 ? getString(R.string.upd_notes_empty) : notes);
        if (updScroll != null) updScroll.scrollTo(0, 0);

        // 三顆鍵的狀態
        boolean downloading = updState == UPD_DOWNLOADING;
        // v7.3：已交給安裝器之後不能再按下載，否則會把同一版重新下載一次
        // v8.1：已是最新時亦鎖住主鍵（以前會照落載，落到同一個 code 被 preflight 擋）
        boolean latest = alreadyLatest();
        boolean canDownload = updInfo != null && updInfo.hasApk() && !latest
                && updState != UPD_CHECKING && updState != UPD_INSTALLING;
        if (downloading) {
            btnUpdMain.setText(R.string.upd_btn_cancel);
            setEnabled(btnUpdMain, true);
        } else if (latest) {
            btnUpdMain.setText(R.string.upd_btn_latest);
            setEnabled(btnUpdMain, false);
        } else {
            btnUpdMain.setText(R.string.upd_btn_download);
            setEnabled(btnUpdMain, canDownload);
        }
        setEnabled(btnUpdRecheck, !downloading && updState != UPD_CHECKING);
        setEnabled(btnUpdRelease, updInfo != null && updInfo.pageUrl != null
                && updInfo.pageUrl.length() > 0);
    }

    /** v7.3：剩餘時間文字，秒以上自動換成分。 */
    private String etaText(long sec) {
        if (sec < 60) return getString(R.string.upd_eta_s, (int) sec);
        return getString(R.string.upd_eta_m, (int) (sec / 60), (int) (sec % 60));
    }

    /** v7.3：filesDir 裡更新檔（update.apk 與續傳的 .part）佔用多少。 */
    private long updateCacheBytes() {
        long sum = 0;
        try {
            java.io.File dir = getFilesDir();
            java.io.File a = new java.io.File(dir, Updater.TARGET);
            java.io.File p = new java.io.File(dir, Updater.TARGET + ".part");
            if (a.exists()) sum += a.length();
            if (p.exists()) sum += p.length();
        } catch (Throwable ignored) { }
        return sum;
    }

    private String cacheInfoText() {
        long b = updateCacheBytes();
        return b <= 0 ? getString(R.string.upd_cache_none)
                : getString(R.string.upd_cache_row, Ui.readableSize(b));
    }

    private void clearUpdateCache() {
        if (updState == UPD_DOWNLOADING) {
            toast(getString(R.string.upd_cache_busy));
            return;
        }
        try {
            java.io.File dir = getFilesDir();
            new java.io.File(dir, Updater.TARGET).delete();
            new java.io.File(dir, Updater.TARGET + ".part").delete();
        } catch (Throwable ignored) { }
        if (tvUpdCache != null) tvUpdCache.setText(cacheInfoText());
        toast(getString(R.string.upd_cache_cleared));
    }

    private void setEnabled(TextView b, boolean enabled) {
        if (b == null) return;
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.4f);
    }

    private void onUpdMain() {
        if (updState == UPD_DOWNLOADING) {
            // 取消：下載執行緒會看到旗標，保留 .part 檔，下次續傳
            updCancel = true;
            updStatusOverride = getString(R.string.upd_state_cancelled);
            renderUpdateUi();
            return;
        }
        if (updInfo == null || !updInfo.hasApk()) {
            checkUpdate(true);
            return;
        }
        if (alreadyLatest()) {
            // v8.1：已經最新就不要再落載 —— 以前會落到同一個 code，然後被 preflight 擋住彈紅字
            updState = UPD_LATEST;
            updStatusOverride = null;
            renderUpdateUi();
            toast(getString(R.string.update_latest, curVersion));
            return;
        }
        startDownload();
    }

    /** v8.1：伺服器版本不比目前新（含狀態已判定為最新）。 */
    private boolean alreadyLatest() {
        if (updState == UPD_LATEST) return true;
        if (updInfo == null || updInfo.version == null || updInfo.version.length() == 0) return false;
        if (curVersion.length() == 0) return false;
        return Updater.compareVersion(updInfo.version, curVersion) <= 0;
    }

    private void startDownload() {
        if (updInfo == null || !updInfo.hasApk()) return;
        if (updState == UPD_DOWNLOADING) return;
        // v8.1：再擋一次，避免舊狀態（面板開著期間偷偷查到最新）仍然落載
        if (alreadyLatest()) {
            updState = UPD_LATEST;
            updStatusOverride = null;
            renderUpdateUi();
            toast(getString(R.string.update_latest, curVersion));
            return;
        }
        if (!canInstallApk()) {
            toast(getString(R.string.install_unknown_toast));
            gotoToggleUnknownSource();
            return;
        }
        updState = UPD_DOWNLOADING;
        updPct = -1;
        updDone = 0;
        updTotal = updInfo.apkSize;
        updCancel = false;
        updStatusOverride = null;
        updError = "";
        updSpeedBps = 0;
        updEtaSec = 0;
        updLastTick = 0;
        updLastBytes = 0;
        updSignerSha = "";
        renderUpdateUi();

        final Updater.Release rel = updInfo;
        new Thread(new Runnable() {
            @Override
            public void run() {
                Throwable err = null;
                File apk = new File(getFilesDir(), Updater.TARGET);
                try {
                    Updater.download(rel, apk, new Updater.Progress() {
                        @Override
                        public void onProgress(final int percent, final long done, final long total) {
                            ui.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (dead) return;
                                    // v7.3：算速度與剩餘時間（每 1% 回呼一次，樣本夠密）
                                    long now = System.currentTimeMillis();
                                    if (updLastTick > 0 && now > updLastTick) {
                                        long db = done - updLastBytes;
                                        long dt = now - updLastTick;
                                        if (db >= 0 && dt >= 250) {
                                            long bps = (long) (db * 1000.0 / dt);
                                            // 指數平滑，避免數字亂跳
                                            updSpeedBps = updSpeedBps <= 0 ? bps
                                                    : (updSpeedBps * 3 + bps) / 4;
                                            if (total > done && updSpeedBps > 0) {
                                                updEtaSec = (total - done) / updSpeedBps;
                                            } else {
                                                updEtaSec = 0;
                                            }
                                            updLastTick = now;
                                            updLastBytes = done;
                                        }
                                    } else {
                                        updLastTick = now;
                                        updLastBytes = done;
                                    }
                                    updPct = percent;
                                    updDone = done;
                                    updTotal = total;
                                    renderUpdateUi();
                                }
                            });
                        }
                    }, new Updater.Cancel() {
                        @Override
                        public boolean cancelled() {
                            return updCancel;
                        }
                    });
                } catch (Throwable t) {
                    err = t;
                }
                final Throwable fe = err;
                final File fapk = apk;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        if (fe != null) {
                            boolean cancelled = fe instanceof Updater.Fail
                                    && ((Updater.Fail) fe).kind == Updater.KIND_CANCELLED;
                            if (cancelled) {
                                updState = UPD_FOUND;
                                updStatusOverride = getString(R.string.upd_state_cancelled);
                            } else {
                                updState = UPD_ERROR;
                                updError = updateErrorText(fe);
                                updStatusOverride = null;
                            }
                            renderUpdateUi();
                            if (!cancelled) {
                                toast(getString(R.string.update_dl_failed, updError));
                            }
                            return;
                        }
                        String warn = Updater.drainWarnings();
                        if (warn.length() > 0) {
                            InstallLog.add(MainActivity.this, "update", warn);
                        }
                        verifyAndInstall(fapk);
                    }
                });
            }
        }).start();
    }

    /**
     * v7.4 安全更新：下載完先過 {@link SafeInstall#preflight} 五關
     * （ZIP 結構 → 系統解析 → 包名 → 版本 → 簽名 → 空間），
     * 全部通過才交付安裝，並另存一份到公共 Downloads 保底。
     * 任何一關不過都刪檔並講清楚是哪一關 —— 不會再把壞檔丟給系統換一句 parse error。
     */
    private void verifyAndInstall(final File apk) {
        updStatusOverride = getString(R.string.upd_safe_checking);
        updState = UPD_INSTALLING;
        renderUpdateUi();

        // v9.9.5：校驗會開 ZIP、解析 APK、算簽名 SHA-256，慢盒子要 0.5–1 秒。
        // 舊版放主線程，正好撞上「正在安裝」畫面刷新，TV 上很容易被判 ANR（畫面黑住、遙控冇反應）。
        new Thread(new Runnable() {
            @Override
            public void run() {
                final SafeInstall.Result r =
                        SafeInstall.preflight(MainActivity.this, apk, curCode);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        applySafeResult(apk, r);
                    }
                });
            }
        }, "preflight").start();
    }

    /** 校驗結果落到 UI（原 verifyAndInstall 的後半段）。 */
    private void applySafeResult(final File apk, final SafeInstall.Result r) {
        if (!r.ok()) {
            try { if (apk.exists()) apk.delete(); } catch (Throwable ignored) { }
            try { new File(getFilesDir(), Updater.TARGET + ".part").delete(); } catch (Throwable ignored) { }
            if (r.code == SafeInstall.E_OLD) {
                // v8.1：落到的版本同機上相同 —— 這不是錯誤，就當「已是最新」，
                // 綠色收尾，不要再用紅字罵人（電視上就是撞這句）
                updState = UPD_LATEST;
                updError = "";
                updStatusOverride = null;
                renderUpdateUi();
                if (tvUpdCache != null) tvUpdCache.setText(cacheInfoText());
                toast(getString(R.string.update_latest, curVersion));
                return;
            }
            String err = safeErrorText(r);
            updState = UPD_ERROR;
            updError = err;
            updStatusOverride = null;
            renderUpdateUi();
            toast(getString(R.string.update_dl_failed, err));
            return;
        }
        updSignerSha = r.signerSha;
        toast(getString(R.string.upd_verify_ok, r.versionName, r.versionCode,
                Ui.readableSize(r.bytes)));

        if (!safeUpdate) {
            // 安全更新關掉：照舊直接交安裝器（session 失敗時才臨時導出一份）
            handToInstaller(apk, null);
            return;
        }

        // 另存到 Downloads/AppManagerTV：API 29 起走 MediaStore，不用任何儲存權限。
        // 400 KB 的複製放在背景執行緒，避免主線程卡一下。
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Uri exported = SafeInstall.exportToDownloads(MainActivity.this, apk,
                        "应用管家TV_v" + r.versionName + ".apk");
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        handToInstaller(apk, exported);
                    }
                });
            }
        }).start();
    }

    /**
     * 逐級交付安裝：PackageInstaller session → ACTION_INSTALL_PACKAGE + content Uri →
     * 兩條都失敗就只告訴用戶檔案在哪裡（Downloads/AppManagerTV），叫他用檔案管理器手動裝。
     */
    private void handToInstaller(File apk, Uri exported) {
        // v9.9.4 修正：以前只在「session 開唔成」之後才記 fallback_uri，於是
        // session 交出去、系統後來非同步回 STATUS_FAILURE_INVALID 時，InstallReceiver
        // 手上一條 uri 都冇，重試機制等於冇開——用戶就只見到「安裝失敗」四個字。
        // 現在先記低，成敗都留一條後路。
        Uri fallback = exported != null ? exported : ApkProvider.uriFor(apk);
        rememberFallback(fallback);
        if (installBySession(apk)) {
            updState = UPD_INSTALLING;
            updStatusOverride = getString(R.string.upd_state_installing, apk.getName());
            renderUpdateUi();
            scheduleInstallWatch();
            return;
        }
        Uri target = exported;
        if (target == null) {
            // 安全更新關掉時 session 又失敗：臨時導出一份（400 KB，同步做可接受）
            target = SafeInstall.exportToDownloads(this, apk,
                    "应用管家TV_v" + (updInfo == null ? "new" : updInfo.version) + ".apk");
        }
        if (target == null) target = fallback;
        rememberFallback(target);
        if (installPackageUri(target)) {
            updState = UPD_INSTALLING;
            updStatusOverride = getString(R.string.upd_install_start);
            renderUpdateUi();
            scheduleInstallWatch();
            return;
        }
        updState = UPD_ERROR;
        updError = getString(R.string.upd_manual_hint);
        updStatusOverride = null;
        renderUpdateUi();
        toast(updError);
    }

    /**
     * v9.9.4：安裝結果的看門狗。
     *
     * <p>部分電視 ROM 的 packageinstaller 做完之後<b>唔會</b>送 STATUS 廣播（尤其
     * 「未知來源」授權頁跳出去再回來那條路），UI 就永遠停在「正在安裝」。
     * 這裡 70 秒後自己查一次 versionCode：升了就收成「已安裝」，冇升就給「手動安裝」提示。</p>
     */
    private void scheduleInstallWatch() {
        cancelInstallWatch();
        installWatch = new Runnable() {
            @Override
            public void run() {
                installWatch = null;
                if (dead) return;
                if (updState != UPD_INSTALLING) return;
                int now = -1;
                try {
                    now = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
                } catch (Throwable ignored) { }
                if (now > curCode) {
                    updState = UPD_LATEST;
                    updStatusOverride = null;
                    renderUpdateUi();
                    return;
                }
                InstallLog.add(MainActivity.this, "result", "70 秒內冇收到 session 回報，versionCode 仍是 " + now);
                updState = UPD_ERROR;
                updError = getString(R.string.upd_manual_hint);
                updStatusOverride = null;
                renderUpdateUi();
            }
        };
        ui.postDelayed(installWatch, 70000);
    }

    private void cancelInstallWatch() {
        if (installWatch != null) {
            ui.removeCallbacks(installWatch);
            installWatch = null;
        }
    }

    /** 用系統安裝器交一個内容 Uri（帶 ClipData，ACTION_VIEW → ACTION_INSTALL_PACKAGE 兩級）。 */
    private boolean installPackageUri(Uri uri) {
        if (uri == null) return false;
        if (!canInstallApk()) {
            pendingInstallUri = uri;
            toast(getString(R.string.install_unknown_toast));
            gotoToggleUnknownSource();
            return true;
        }
        pendingInstallUri = null;
        // v9.9.4：統一走 SafeInstall.installerIntent —— 帶 ClipData 才有讀取授權，
        // 舊版自己拼 ACTION_INSTALL_PACKAGE 冇 ClipData，部分 ROM 只抄到 0 B 就報 parse error。
        return SafeInstall.launchInstaller(this, uri);
    }

    /** v7.4：把校驗結果碼翻成人話。 */
    private String safeErrorText(SafeInstall.Result r) {
        switch (r.code) {
            case SafeInstall.E_SDK:
                return getString(R.string.upd_err_sdk, r.detail);
            case SafeInstall.E_ZIP:
                return getString(R.string.upd_err_zipbroken, r.detail);
            case SafeInstall.E_DEX:
                return getString(R.string.upd_err_dex, r.detail);
            case SafeInstall.E_PKG:
                return getString(R.string.upd_err_pkg, r.detail);
            case SafeInstall.E_OLD:
                return getString(R.string.upd_err_oldver, r.versionCode, curCode);
            case SafeInstall.E_SIG:
                return getString(R.string.upd_err_sig, r.detail);
            case SafeInstall.E_SPACE:
                return getString(R.string.upd_err_space, r.detail);
            default:
                return getString(R.string.upd_err_parse);
        }
    }

    /**
     * 用 PackageInstaller session 安裝（API 21+）。
     * 這條路不用把檔案經 ContentProvider 交給別的 App，串流錯誤、權限、檔名問題一次消失，
     * 而且系統會把 STATUS_* 回報給 InstallReceiver，失敗有原因可講。
     */
    private boolean installBySession(File apk) {
        return installBySession(apk, Updater.PKG);
    }

    /**
     * v9.7：安裝改為「兩次 session」——第一次報大小，第二次完全裸裝。
     *
     * <p>關鍵修正：<b>第三方 APK 不再呼叫 {@code setAppPackageName}</b>。普通 App
     * （沒有 {@code INSTALL_PACKAGES} 特權）在很多 ROM 上設這個欄位，{@code createSession}
     * 會直接拋 SecurityException／IllegalArgumentException，整個 session 就此開唔成，
     * 程式於是退回系統安裝器，用戶就只見到那句
     * "There was a problem parsing the package."。包名系統自己會由 APK 讀，唔需要我們報。</p>
     */
    private boolean installBySession(File apk, String pkgName) {
        if (Build.VERSION.SDK_INT < 21) return false;
        if (apk == null || !apk.isFile() || apk.length() <= 0) return false;
        if (sessionWrite(apk, true)) return true;
        InstallLog.add(this, "session", "首次 session 未成，改為裸裝再試一次");
        return sessionWrite(apk, false);
    }

    /** 一次 session 寫入。withSize=true 時先向系統報 APK 大小。 */
    private boolean sessionWrite(File apk, boolean withSize) {
        PackageInstaller.Session session = null;
        PackageInstaller installer = null;
        InputStream in = null;
        OutputStream out = null;
        int id = -1;
        try {
            installer = getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            // v9.7：不再 setAppPackageName，見上面方法註解
            // v9.5：部分 ROM 靠大小預留 staging 空間，唔報會在 commit 回 STATUS_FAILURE_STORAGE
            if (withSize) {
                try { params.setSize(apk.length()); } catch (Throwable ignored) { }
            }
            id = installer.createSession(params);
            InstallLog.add(this, "session", "createSession id=" + id
                    + (withSize ? " · size=" + apk.length() : " · no-size")
                    + " · " + apk.getName());
            session = installer.openSession(id);
            in = new FileInputStream(apk);
            out = session.openWrite("base.apk", 0, apk.length());
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
            }
            // v9.4 關鍵修正：openWrite 拿到的是管道／socket 一類的 fd，對它 fsync 會拋
            // IOException(EINVAL)。v9.2 把 fsync 放在這個 try 裡，一拋就整個 session 作廢、
            // 退回舊的 ACTION_VIEW，於是又見到安裝器那句 "problem parsing the package"。
            // fsync 只是「早點落盤」，失敗不算數，這裡吞掉。
            try { out.flush(); } catch (Throwable ignored) { }
            try { session.fsync(out); } catch (Throwable fsyncIgnored) {
                InstallLog.add(this, "session", "fsync 略過（" + fsyncIgnored.getMessage() + "）");
            }
            out.close();
            out = null;
            in.close();
            in = null;
            if (total != apk.length()) {
                InstallLog.add(this, "session", "寫入 " + total + " B ≠ 檔案 " + apk.length() + " B，放棄");
                abandon(installer, session, id);
                return false;
            }

            Intent status = new Intent(this, InstallReceiver.class);
            status.setAction(InstallReceiver.ACTION);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) {
                // API 31 起要 mutable，系統才填得進 STATUS / STATUS_MESSAGE
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent pending = PendingIntent.getBroadcast(this, id, status, flags);
            session.commit(pending.getIntentSender());
            session.close();
            session = null;
            InstallLog.add(this, "session", "commit 已交系統 " + total + " B");
            return true;
        } catch (SecurityException se) {
            // 未開「安裝未知來源」時，createSession / commit 會拋這個
            InstallLog.add(this, "session", "SecurityException：" + se.getMessage());
            abandon(installer, session, id);
            return false;
        } catch (Throwable t) {
            InstallLog.add(this, "session", "開 session 失敗：" + t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : (" · " + t.getMessage())));
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (out != null) out.close(); } catch (Throwable ignored) { }
            abandon(installer, session, id);
            return false;
        }
    }

    /**
     * 放棄一個 session（不留殘骸，免得佔住安裝器的名額）。
     *
     * <p>v9.9.4 修正：舊版當 {@code openSession} 就已經拋錯時 {@code session} 係 null，
     * 於是 {@code createSession} 建出嚟那個 session 一直冇人關，累積幾個之後
     * {@code createSession} 會開始回 {@code STATUS_FAILURE_STORAGE}／直接拋
     * "Too many sessions"。現在連 id 一齊收，按 id 收屍。</p>
     */
    private static void abandon(PackageInstaller installer, PackageInstaller.Session session, int id) {
        if (session != null) {
            try { session.abandon(); } catch (Throwable ignored) { }
            try { session.close(); } catch (Throwable ignored) { }
            return;
        }
        if (installer != null && id >= 0) {
            try { installer.abandonSession(id); } catch (Throwable ignored) { }
        }
    }

    private void openReleasePage() {
        String url = updInfo != null && updInfo.pageUrl != null && updInfo.pageUrl.length() > 0
                ? updInfo.pageUrl
                : "https://github.com/" + Updater.OWNER + "/" + Updater.REPO + "/releases";
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            toast(getString(R.string.upd_open_release_failed));
        }
    }

    /** 設定頁那一行：狀態文字 + 一顆鍵（開面板／檢查）。 */
    private void renderUpdateRow() {
        if (tvUpdateStatus == null || btnUpdateAction == null) return;
        String status;
        String action = getString(R.string.update_check);
        boolean enabled = true;
        switch (updState) {
            case UPD_CHECKING:
                status = getString(R.string.update_checking);
                action = getString(R.string.update_checking);
                enabled = false;
                break;
            case UPD_LATEST:
                status = getString(R.string.update_latest, curVersion);
                break;
            case UPD_FOUND:
                status = getString(R.string.update_found, updInfo == null ? "" : updInfo.version);
                action = getString(R.string.upd_title);
                break;
            case UPD_DOWNLOADING:
                status = updPct >= 0
                        ? getString(R.string.update_downloading, updPct)
                        : getString(R.string.upd_state_dling_nolen, Ui.readableSize(updDone));
                action = getString(R.string.upd_title);
                break;
            case UPD_INSTALLING:
                status = getString(R.string.upd_state_installing,
                        updInfo == null ? "-" : updInfo.apkName);
                action = getString(R.string.upd_title);
                break;
            case UPD_ERROR:
                status = getString(R.string.update_failed, updError);
                break;
            default:
                status = getString(R.string.update_current, curVersion);
                break;
        }
        tvUpdateStatus.setText(status);
        tvUpdateStatus.setTextColor(updState == UPD_FOUND ? theme.accent
                : (updState == UPD_ERROR ? theme.dangerTint : theme.textDim));
        btnUpdateAction.setText(action);
        setEnabled(btnUpdateAction, enabled);
        if (tvUpdCache != null) tvUpdCache.setText(cacheInfoText());
    }

    private void showAbout() {
        String ver = curVersion.length() > 0 ? curVersion : "?";
        int code = 0;
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi.versionName != null) ver = pi.versionName;
            code = pi.versionCode;
        } catch (Throwable ignored) { }

        // v7.0：這一整段原本寫死在 Java 裡，現在搬到 res/values/strings.xml 的 about_body，
        // 中英文各一份，才不會出現「介面英文、關於頁中文」的破口
        showInfo(getString(R.string.about_title),
                getString(R.string.about_body, ver, code), INFO_FROM_SETTINGS);
    }

    // ------------------------------------------------------------------ 通用文字層

    private void showInfo(String title, String body, int from) {
        infoFrom = from;
        tvInfoTitle.setText(title);
        tvInfoText.setText(body);
        infoOverlay.setVisibility(View.VISIBLE);
        btnInfoClose.requestFocus();
    }

    private void hideInfo() {
        infoOverlay.setVisibility(View.GONE);
        if (infoFrom == INFO_FROM_DETAIL && detailOverlay.getVisibility() == View.VISIBLE) {
            if (firstDetailBtn != null) firstDetailBtn.requestFocus();
            return;
        }
        // v7.3：資訊層是從更新面板開的，關掉要回到面板，否則焦點會掉到後面的網格
        if (updOverlay != null && updOverlay.getVisibility() == View.VISIBLE) {
            btnUpdMain.requestFocus();
            return;
        }
        if (infoFrom == INFO_FROM_SETTINGS
                && settingsOverlay.getVisibility() == View.VISIBLE
                && firstSettingsChip != null) {
            firstSettingsChip.requestFocus();
            return;
        }
        if (settingsOverlay.getVisibility() == View.VISIBLE && firstSettingsChip != null) {
            firstSettingsChip.requestFocus();
            return;
        }
        if (searchOverlay.getVisibility() == View.VISIBLE) {
            searchInput.requestFocus();
            return;
        }
        if (apkOverlay.getVisibility() == View.VISIBLE) {
            if (apkFiles.isEmpty()) btnApkPick.requestFocus();
            else apkGrid.requestFocus();
            return;
        }
        focusGrid();
    }

    // ------------------------------------------------------------------ v8.0 儲存空間總覽

    /** 首次打開時才建浮層：程式內畫，不加 XML，aapt 不會因為它而多一次編譯風險。 */
    private void ensureStorageOverlay() {
        if (storageOverlay != null) return;
        ViewGroup content = (ViewGroup) findViewById(android.R.id.content);
        if (content == null) return;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xF0080A0D);
        root.setClickable(true);
        root.setVisibility(View.GONE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Shapes.panelBg(this, theme));
        card.setPadding(d(26), d(22), d(26), d(20));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                d(800), ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        card.setLayoutParams(clp);

        TextView title = new TextView(this);
        title.setText(R.string.storage_title);
        title.setTextSize(21f * f);
        title.setTextColor(theme.accent);
        card.addView(title);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, d(14), 0, d(8));

        storageRing = new StorageRing(this);
        storageRing.setColors(theme.accent, 0x16FFFFFF, theme.textPrimary, theme.textDim);
        row.addView(storageRing, new LinearLayout.LayoutParams(d(270), d(270)));

        tvStorageNums = new TextView(this);
        tvStorageNums.setTextSize(14f * f);
        tvStorageNums.setTextColor(theme.textSecondary);
        tvStorageNums.setLineSpacing(d(7), 1f);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nlp.leftMargin = d(24);
        row.addView(tvStorageNums, nlp);
        card.addView(row);

        TextView lab = new TextView(this);
        lab.setText(R.string.storage_top);
        lab.setTextSize(11.5f * f);
        lab.setTextColor(theme.textDim);
        lab.setPadding(d(2), d(6), 0, d(6));
        card.addView(lab);

        tvStorageTop = new TextView(this);
        tvStorageTop.setTextSize(13f * f);
        tvStorageTop.setTextColor(theme.textSecondary);
        tvStorageTop.setLineSpacing(d(5), 1f);
        card.addView(tvStorageTop);

        btnStorageClose = new TextView(this);
        btnStorageClose.setText(R.string.storage_close);
        btnStorageClose.setTextSize(15f * f);
        btnStorageClose.setGravity(Gravity.CENTER);
        btnStorageClose.setFocusable(true);
        btnStorageClose.setBackground(Shapes.buttonSelector(this, theme));
        btnStorageClose.setTextColor(theme.textPrimary);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, d(46));
        blp.topMargin = d(16);
        btnStorageClose.setLayoutParams(blp);
        btnStorageClose.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                ((TextView) v).setTextColor(hasFocus ? theme.onAccent : theme.textPrimary);
            }
        });
        btnStorageClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideStorage();
            }
        });
        card.addView(btnStorageClose);

        root.addView(card);
        content.addView(root);
        storageOverlay = root;
    }

    private void showStorage() {
        ensureStorageOverlay();
        if (storageOverlay == null) {
            toast(getString(R.string.storage_fail));
            return;
        }
        long total = 0;
        long free = 0;
        try {
            android.os.StatFs st = new android.os.StatFs(
                    android.os.Environment.getDataDirectory().getPath());
            total = st.getTotalBytes();
            free = st.getAvailableBytes();
        } catch (Throwable t) {
            total = 0;
            free = 0;
        }
        long apps = 0;
        for (int i = 0; i < allApps.size(); i++) {
            AppEntry e = allApps.get(i);
            if (e.size > 0) apps += e.size;
        }
        long used = Math.max(0, total - free);

        if (storageRing != null) storageRing.setValues(used, apps, total);
        if (tvStorageNums != null) {
            int pct = total > 0 ? (int) Math.round(used * 100.0 / total) : 0;
            tvStorageNums.setText(getString(R.string.storage_nums,
                    Ui.readableSize(total), Ui.readableSize(used), pct,
                    Ui.readableSize(apps), allApps.size(), Ui.readableSize(free)));
        }
        if (tvStorageTop != null) tvStorageTop.setText(topAppsText());

        storageOverlay.setVisibility(View.VISIBLE);
        if (btnStorageClose != null) btnStorageClose.requestFocus();
    }

    private String topAppsText() {
        List<AppEntry> list = new ArrayList<AppEntry>();
        for (int i = 0; i < allApps.size(); i++) {
            if (allApps.get(i).size > 0) list.add(allApps.get(i));
        }
        Collections.sort(list, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return Long.compare(b.size, a.size);
            }
        });
        if (list.isEmpty()) return getString(R.string.storage_empty);
        StringBuilder sb = new StringBuilder();
        int top = Math.min(8, list.size());
        long max = Math.max(1, list.get(0).size);
        for (int i = 0; i < top; i++) {
            AppEntry e = list.get(i);
            int cells = (int) Math.max(1, Math.round(e.size * 10.0 / max));
            StringBuilder bar = new StringBuilder();
            for (int c = 0; c < 10; c++) bar.append(c < cells ? '\u25A0' : '\u00B7');
            String label = e.label == null ? e.pkg : e.label;
            if (label.length() > 14) label = label.substring(0, 14);
            if (i > 0) sb.append('\n');
            sb.append(bar).append("  ").append(label).append("  ")
                    .append(Ui.readableSize(e.size));
        }
        return sb.toString();
    }

    private void hideStorage() {
        if (storageOverlay != null) storageOverlay.setVisibility(View.GONE);
        focusGridAt(lastFocusPkg);
    }

    // ------------------------------------------------------------------ v8.0 資料匯出／設定備份

    /** 設定頁共用的小按鈕（全寬 42dp，聚焦轉深色字）。 */
    private TextView settingsAction(int textRes) {
        TextView b = new TextView(this);
        b.setText(textRes);
        b.setTextSize(13.5f * f);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setBackground(Shapes.buttonSelector(this, theme));
        b.setTextColor(theme.textPrimary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, d(42));
        lp.topMargin = d(8);
        b.setLayoutParams(lp);
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                ((TextView) v).setTextColor(hasFocus ? theme.onAccent : theme.textPrimary);
            }
        });
        return b;
    }

    private void exportAppsCsv() {
        final List<AppEntry> copy = new ArrayList<AppEntry>(allApps);
        toast(getString(R.string.csv_working));
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String name = SettingsBackup.exportAppsCsv(MainActivity.this, copy);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        toast(name == null ? getString(R.string.csv_fail)
                                : getString(R.string.csv_ok, name, SettingsBackup.FOLDER));
                    }
                });
            }
        }).start();
    }

    private void exportSettingsJson() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String name = SettingsBackup.exportSettings(MainActivity.this);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        toast(name == null ? getString(R.string.cfg_fail)
                                : getString(R.string.cfg_ok, name, SettingsBackup.FOLDER));
                    }
                });
            }
        }).start();
    }

    /** 用系統檔案選擇器揀一個 .json（不需要任何儲存權限）。 */
    private void pickSettingsFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_PICK_SETTINGS);
        } catch (Throwable t) {
            toast(getString(R.string.cfg_nopicker));
        }
    }

    private void restoreSettingsFrom(Uri uri) {
        if (uri == null) return;
        java.io.InputStream in = null;
        int n;
        try {
            in = getContentResolver().openInputStream(uri);
            n = SettingsBackup.importSettings(this, in);
        } catch (Throwable t) {
            n = -1;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
        if (n <= 0) {
            toast(getString(R.string.cfg_bad));
            return;
        }
        toast(getString(R.string.cfg_restored, n));
        // 大部分設定要重開 Activity 才生效（語言／縮放／主題都在 attach 時決定）
        prefs.edit().putBoolean(KEY_REOPEN_SETTINGS, true).apply();
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (dead) return;
                recreate();
            }
        }, 900);
    }

    // ------------------------------------------------------------------ v9.0 掃碼推送

    private TextView panelAction(int textRes) {
        TextView b = new TextView(this);
        b.setText(textRes);
        b.setTextSize(14f * f);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setBackground(Shapes.buttonSelector(this, theme));
        b.setTextColor(theme.textPrimary);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, d(44), 1f));
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                ((TextView) v).setTextColor(hasFocus ? theme.onAccent : theme.textPrimary);
            }
        });
        return b;
    }

    private LinearLayout panelRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = d(14);
        r.setLayoutParams(lp);
        return r;
    }

    private FrameLayout panelRoot(int widthDp) {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xF0080A0D);
        root.setClickable(true);
        root.setVisibility(View.GONE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Shapes.panelBg(this, theme));
        card.setPadding(d(26), d(22), d(26), d(20));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                d(widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        card.setLayoutParams(clp);
        root.addView(card);
        return root;
    }

    private LinearLayout panelCard(FrameLayout root) {
        return (LinearLayout) root.getChildAt(0);
    }

    private void ensurePushOverlay() {
        if (pushOverlay != null) return;
        ViewGroup content = (ViewGroup) findViewById(android.R.id.content);
        if (content == null) return;

        FrameLayout root = panelRoot(840);
        LinearLayout card = panelCard(root);

        TextView title = new TextView(this);
        title.setText(R.string.push_title);
        title.setTextSize(21f * f);
        title.setTextColor(theme.accent);
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText(R.string.push_sub);
        sub.setTextSize(11.5f * f);
        sub.setTextColor(theme.textDim);
        sub.setLineSpacing(d(2), 1f);
        sub.setPadding(0, d(6), 0, d(12));
        card.addView(sub);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        pushQr = new QrView(this);
        // v9.1：240dp 的碼在 1080p 電視上每個模組只有幾 px，隔一米好難掃，放大到 320dp。
        row.addView(pushQr, new LinearLayout.LayoutParams(d(320), d(320)));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.leftMargin = d(22);
        right.setLayoutParams(rlp);

        tvPushUrl = new TextView(this);
        tvPushUrl.setTextSize(13.5f * f);
        tvPushUrl.setTextColor(theme.textSecondary);
        tvPushUrl.setText(R.string.push_starting);
        tvPushUrl.setLineSpacing(d(3), 1f);
        right.addView(tvPushUrl);

        tvPushStatus = new TextView(this);
        tvPushStatus.setTextSize(12f * f);
        tvPushStatus.setTextColor(theme.accent);
        tvPushStatus.setPadding(0, d(10), 0, 0);
        right.addView(tvPushStatus);

        tvPushAlt = new TextView(this);
        tvPushAlt.setTextSize(10.5f * f);
        tvPushAlt.setTextColor(theme.textDim);
        tvPushAlt.setLineSpacing(d(2), 1f);
        tvPushAlt.setPadding(0, d(8), 0, 0);
        tvPushAlt.setVisibility(View.GONE);
        right.addView(tvPushAlt);

        tvPushLog = new TextView(this);
        tvPushLog.setTextSize(11f * f);
        tvPushLog.setTextColor(theme.textDim);
        tvPushLog.setLineSpacing(d(3), 1f);
        tvPushLog.setPadding(0, d(10), 0, 0);
        right.addView(tvPushLog);

        row.addView(right);
        card.addView(row);

        LinearLayout btns = panelRow();
        TextView bRestart = panelAction(R.string.push_restart);
        fPushBtn = bRestart;
        bRestart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startPushServer();
            }
        });
        btns.addView(bRestart);
        TextView bClose = panelAction(R.string.push_close);
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(0, d(44), 1f);
        clp2.leftMargin = d(12);
        bClose.setLayoutParams(clp2);
        bClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hidePush();
            }
        });
        btns.addView(bClose);
        card.addView(btns);

        content.addView(root);
        pushOverlay = root;
    }

    private void showPush() {
        ensurePushOverlay();
        if (pushOverlay == null) {
            toast(getString(R.string.push_nopanel));
            return;
        }
        pushOverlay.setVisibility(View.VISIBLE);
        if (fPushBtn != null) fPushBtn.requestFocus();
        startPushServer();
    }

    private void startPushServer() {
        if (pushCenter == null) pushCenter = new PushCenter(this);
        pushCenter.stop();
        pushLogBuf.setLength(0);
        if (pushQr != null) pushQr.setQr(null);
        if (tvPushUrl != null) tvPushUrl.setText(R.string.push_starting);
        if (tvPushStatus != null) tvPushStatus.setText("");
        if (tvPushAlt != null) {
            tvPushAlt.setText("");
            tvPushAlt.setVisibility(View.GONE);
        }
        if (tvPushLog != null) tvPushLog.setText("");

        // v9.8：手機管理頁的資料來源（免 ADB、免 root，只動普通權限做得到的事）
        pushCenter.setRemote(new PushCenter.Remote() {
            @Override
            public String appsJson() {
                return remoteAppsJson();
            }

            @Override
            public boolean openApp(String pkg) {
                return remoteOpen(pkg);
            }

            @Override
            public boolean stopApp(String pkg) {
                return remoteStop(pkg);
            }

            @Override
            public boolean uninstallApp(String pkg) {
                return remoteUninstall(pkg);
            }
        });

        pushCenter.start(new PushCenter.Listener() {
            @Override
            public void onReady(String url, String ip, int port) {
                if (dead) return;
                if (tvPushUrl != null) tvPushUrl.setText(url);
                if (pushQr != null) {
                    try {
                        pushQr.setQr(QrCode.encode(url, QrCode.ECC_M));
                    } catch (Throwable t) {
                        pushQr.setQr(null);
                    }
                }
                if (tvPushStatus != null) tvPushStatus.setText(getString(R.string.push_ready, port));
                if (tvPushAlt != null) {
                    StringBuilder alt = new StringBuilder();
                    java.util.List<String> all = PushCenter.localIps();
                    for (int i = 0; i < all.size(); i++) {
                        String host = all.get(i);
                        if (host == null || host.equals(ip)) continue;
                        String u = pushCenter == null ? "" : pushCenter.urlFor(host);
                        if (u.length() == 0) continue;
                        if (alt.length() > 0) alt.append('\n');
                        alt.append(u);
                    }
                    if (alt.length() > 0) {
                        tvPushAlt.setText(getString(R.string.push_alt) + "\n" + alt.toString());
                        tvPushAlt.setVisibility(View.VISIBLE);
                    } else {
                        tvPushAlt.setVisibility(View.GONE);
                        tvPushAlt.setText("");
                    }
                }
            }

            @Override
            public void onInfo(String text) {
                if (dead) return;
                if (text != null && text.startsWith("receiving:")) {
                    if (tvPushStatus != null)
                        tvPushStatus.setText(getString(R.string.push_receiving,
                                text.substring("receiving:".length())));
                }
            }

            @Override
            public void onFile(File file, String name, boolean apk) {
                if (dead) return;
                if (!apk) {
                    boolean ok = PushCenter.keepImage(MainActivity.this, file, name);
                    pushLog(ok ? getString(R.string.push_log_img, name)
                            : getString(R.string.push_log_img_fail, name));
                    return;
                }
                pushLog(getString(R.string.push_log_apk, name));
                handlePushedApk(file, name);
            }

            @Override
            public void onStopped() { }

            @Override
            public void onFail(String why) {
                if (dead) return;
                if (tvPushStatus != null)
                    tvPushStatus.setText(getString(R.string.push_fail, String.valueOf(why)));
                pushLog(getString(R.string.push_fail_log, String.valueOf(why)));
            }
        });
    }

    private void pushLog(String line) {
        if (line == null) return;
        pushLogBuf.insert(0, line + "\n");
        if (pushLogBuf.length() > 600) pushLogBuf.setLength(600);
        if (tvPushLog != null) tvPushLog.setText(pushLogBuf.toString().trim());
    }

    private void hidePush() {
        if (pushCenter != null) pushCenter.stop();
        if (pushOverlay != null) pushOverlay.setVisibility(View.GONE);
        closeSettingsThenFocus();
    }

    private void closeSettingsThenFocus() {
        // 由設定頁叫出來的浮層，關掉之後回設定頁；否則回網格
        if (settingsOverlay.getVisibility() == View.VISIBLE) {
            if (firstSettingsChip != null) firstSettingsChip.requestFocus();
            return;
        }
        focusGridAt(lastFocusPkg);
    }

    // ------------------------------------------------ v9.8 手機端遠端管理

    /** 應用清單 JSON。PushCenter 在背景執行緒呼叫，所以這裡只碰 PackageManager。 */
    private String remoteAppsJson() {
        StringBuilder b = new StringBuilder();
        try {
            android.content.pm.PackageManager pm = getPackageManager();
            java.util.List<android.content.pm.PackageInfo> all = pm.getInstalledPackages(0);
            if (all == null) return "[]";
            String self = getPackageName();
            java.util.List<String> rows = new java.util.ArrayList<String>();
            for (int i = 0; i < all.size(); i++) {
                android.content.pm.PackageInfo pi = all.get(i);
                if (pi == null || pi.applicationInfo == null) continue;
                android.content.pm.ApplicationInfo ai = pi.applicationInfo;
                // v9.8：連冇桌面圖示的預裝 App 都列出來（清 bloatware 才是重點），只跳過自己
                if (self.equals(ai.packageName)) continue;
                CharSequence cs = null;
                try { cs = ai.loadLabel(pm); } catch (Throwable ignored) { }
                String label = cs == null || cs.length() == 0 ? ai.packageName : cs.toString();
                long size = 0;
                try {
                    java.io.File f = new java.io.File(ai.sourceDir);
                    size = f.length();
                    if (ai.splitSourceDirs != null) {
                        for (int k = 0; k < ai.splitSourceDirs.length; k++) {
                            size += new java.io.File(ai.splitSourceDirs[k]).length();
                        }
                    }
                } catch (Throwable ignored) { }
                boolean sys = (ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                boolean enabled = ai.enabled;
                rows.add("{\"n\":\"" + jsonEsc(label)
                        + "\",\"p\":\"" + jsonEsc(ai.packageName)
                        + "\",\"v\":\"" + jsonEsc(pi.versionName == null
                            ? String.valueOf(pi.versionCode) : pi.versionName)
                        + "\",\"s\":" + size
                        + ",\"sys\":" + (sys ? 1 : 0)
                        + ",\"en\":" + (enabled ? 1 : 0) + "}");
            }
            java.util.Collections.sort(rows);
            for (int i = 0; i < rows.size(); i++) {
                if (b.length() > 0) b.append(',');
                b.append(rows.get(i));
            }
        } catch (Throwable ignored) { }
        return "[" + b.toString() + "]";
    }

    private static String jsonEsc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n' || c == '\r' || c == '\t' || c < 32) b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }

    private boolean remoteOpen(final String pkg) {
        if (pkg == null || pkg.length() == 0) return false;
        try {
            final Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try { startActivity(i); } catch (Throwable ignored) { }
                }
            });
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean remoteStop(String pkg) {
        if (pkg == null || pkg.length() == 0) return false;
        try {
            android.app.ActivityManager am =
                    (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am == null) return false;
            am.killBackgroundProcesses(pkg);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean remoteUninstall(final String pkg) {
        if (pkg == null || pkg.length() == 0) return false;
        if (Updater.PKG.equals(pkg)) return false; // 唔好由手機把自己卸載
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Throwable t) {
                    toast(getString(R.string.install_failed, "uninstall"));
                }
            }
        });
        return true;
    }

    /**
     * v9.9.5：推送過來的 APK 改成「先落背景做，再回主線程裝」。
     *
     * <p>舊版由推送回呼直接在主線程做：解 ZIP 中央目錄、`getPackageArchiveInfo`、
     * 算簽名 SHA-256、複製兩份（Downloads 一份 + 外部目錄一份）。慢盒子上一份 300 MB 的
     * APK 可以卡 3–5 秒，遙控完全冇反應，系統就有機會判 ANR（畫面「應用管家 TV 沒有回應」）。</p>
     */
    private void handlePushedApk(final File f, final String name) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                doHandlePushedApk(f, name);
            }
        }, "push-apk");
        t.setDaemon(true);
        t.start();
    }

    private void doHandlePushedApk(final File f, final String name) {
        final SafeInstall.Result r = SafeInstall.inspectAny(this, f);
        InstallLog.add(this, "push", "收到 " + name + " · " + f.length() + " B · 檢查=" + r.code
                + (r.ok() ? (" · " + r.pkgName + " v" + r.versionName + " (" + r.versionCode + ")") : (" · " + r.detail)));
        if (!r.ok()) {
            final String why = safeErrorText(r);
            ui.post(new Runnable() {
                @Override
                public void run() {
                    if (dead) return;
                    toast(getString(R.string.push_bad_apk, why));
                    pushLog(getString(R.string.push_log_bad, name, why));
                }
            });
            return;
        }
        if (Updater.PKG.equals(r.pkgName)) {
            final SafeInstall.Result p = SafeInstall.preflight(this, f, curCode);
            if (p.code == SafeInstall.E_OLD) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        toast(getString(R.string.push_own_old, p.versionName));
                        pushLog(getString(R.string.push_log_old, name, p.versionName));
                    }
                });
                return;
            }
            if (!p.ok()) {
                final String why = safeErrorText(p);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        toast(getString(R.string.push_bad_apk, why));
                        pushLog(getString(R.string.push_log_bad, name, why));
                    }
                });
                return;
            }
        }
        // 另存一份到 Downloads/AppManagerTV，方便日後重裝，也是安裝器的最後備援
        final Uri pub = SafeInstall.exportToDownloads(this, f, name);

        // v9.3：先在自己的外部目錄留一份副本再裝。部分電視把 cacheDir 的檔案當成
        // 「可能隨時被清」，交去安裝器時只抄到一部分；用外部目錄那份最穩。
        File copy = copyToInstallDir(f, name);
        if (copy == null) copy = f;
        final File fin = copy;

        ui.post(new Runnable() {
            @Override
            public void run() {
                if (dead) return;
                pushLog(getString(R.string.push_log_install, r.pkgName, r.versionName));
                toast(getString(R.string.push_installing, r.pkgName, r.versionName));
                pushLog(getString(R.string.push_log_hint));
                if (!canInstallApk()) {
                    pendingInstallUri = ApkProvider.uriFor(fin);
                    toast(getString(R.string.install_unknown_toast));
                    gotoToggleUnknownSource();
                    return;
                }
                // v9.5：記住「系統安裝器那條路」的 uri。session 若被系統回 STATUS_INVALID 之類，
                // InstallReceiver 會自動改用這條再試一次，兩條通道互相補位。
                rememberFallback(pub != null ? pub : ApkProvider.uriFor(fin));
                if (!installBySession(fin, r.pkgName)) {
                    // session 都開不成（少數 ROM 封了）才退回系統安裝器；優先用公共 Downloads 那份
                    installUri(pub != null ? pub : ApkProvider.uriFor(fin));
                }
            }
        });
    }

    /** 記下後備的系統安裝器 uri，並把「已試過」標記歸零。 */
    private void rememberFallback(Uri uri) {
        if (uri == null) return;
        try {
            getSharedPreferences("appmgr", MODE_PRIVATE).edit()
                    .putString("fallback_uri", uri.toString())
                    .putBoolean("fallback_tried", false)
                    .apply();
        } catch (Throwable ignored) { }
    }

    /** 把收到的 APK 複製到 {@code externalFilesDir/apk}，回傳副本；失敗回 null。 */
    private File copyToInstallDir(File src, String name) {
        try {
            File dir = new File(getExternalFilesDir(null), "apk");
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            // v9.7：上傳已經直接落這個目錄，唔需要再整檔複製一次
            if (src != null && src.getParentFile() != null
                    && src.getParentFile().getAbsolutePath().equals(dir.getAbsolutePath())) {
                return src;
            }
            String safe = name == null || name.length() == 0 ? "push.apk" : name;
            File dst = new File(dir, safe);
            // v9.7：同名舊檔（上次中斷留下的殘檔）一律清掉重寫，唔好重用
            if (dst.exists()) dst.delete();
            InputStream in = new FileInputStream(src);
            OutputStream out = new FileOutputStream(dst);
            try {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
            } finally {
                try { in.close(); } catch (Throwable ignored) { }
                try { out.close(); } catch (Throwable ignored) { }
            }
            return dst;
        } catch (Throwable t) {
            InstallLog.add(this, "copy", t.getClass().getSimpleName() + ": " + t.getMessage());
            return null;
        }
    }

    // ------------------------------------------------------------------ v9.0 桌面管理

    private void ensureLauncherOverlay() {
        if (launchOverlay != null) return;
        ViewGroup content = (ViewGroup) findViewById(android.R.id.content);
        if (content == null) return;

        FrameLayout root = panelRoot(820);
        LinearLayout card = panelCard(root);

        TextView title = new TextView(this);
        title.setText(R.string.home_title);
        title.setTextSize(21f * f);
        title.setTextColor(theme.accent);
        card.addView(title);

        tvLaunchNow = new TextView(this);
        tvLaunchNow.setTextSize(13f * f);
        tvLaunchNow.setTextColor(theme.textSecondary);
        tvLaunchNow.setLineSpacing(d(3), 1f);
        tvLaunchNow.setPadding(0, d(8), 0, d(10));
        card.addView(tvLaunchNow);

        ScrollView sv = new ScrollView(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, d(300));
        sv.setLayoutParams(slp);
        launchList = new LinearLayout(this);
        launchList.setOrientation(LinearLayout.VERTICAL);
        sv.addView(launchList);
        card.addView(sv);

        LinearLayout btns = panelRow();
        TextView bRole = panelAction(R.string.home_set);
        bRole.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent role = LauncherHub.roleIntent(MainActivity.this);
                if (role != null) {
                    try {
                        startActivity(role);
                        toast(getString(R.string.home_role_tip));
                        return;
                    } catch (Throwable ignored) { }
                }
                Intent st = LauncherHub.settingsIntent(MainActivity.this);
                if (st != null) {
                    try {
                        startActivity(st);
                        return;
                    } catch (Throwable ignored) { }
                }
                toast(getString(R.string.home_no_settings));
            }
        });
        btns.addView(bRole);
        fHomeBtn = bRole;

        TextView bClear = panelAction(R.string.home_clear);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, d(44), 1f);
        lp2.leftMargin = d(12);
        bClear.setLayoutParams(lp2);
        bClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String cur = LauncherHub.currentPkg(MainActivity.this);
                boolean ok = LauncherHub.clearDefault(MainActivity.this, cur);
                toast(getString(ok ? R.string.home_cleared : R.string.home_clear_fail));
                rebuildLauncherList();
            }
        });
        btns.addView(bClear);

        TextView bClose = panelAction(R.string.home_close);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, d(44), 1f);
        lp3.leftMargin = d(12);
        bClose.setLayoutParams(lp3);
        bClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideLauncher();
            }
        });
        btns.addView(bClose);
        card.addView(btns);

        content.addView(root);
        launchOverlay = root;
    }

    private void showLauncher() {
        ensureLauncherOverlay();
        if (launchOverlay == null) {
            toast(getString(R.string.push_nopanel));
            return;
        }
        rebuildLauncherList();
        launchOverlay.setVisibility(View.VISIBLE);
        if (launchList != null && launchList.getChildCount() > 0) {
            launchList.getChildAt(0).requestFocus();
        } else if (fHomeBtn != null) {
            fHomeBtn.requestFocus();
        }
    }

    private void rebuildLauncherList() {
        if (launchList == null) return;
        launchList.removeAllViews();
        String cur = LauncherHub.currentPkg(this);
        List<LauncherHub.Home> homes = LauncherHub.list(this);
        String curLabel = "";
        for (int i = 0; i < homes.size(); i++) {
            if (homes.get(i).pkg.equals(cur)) curLabel = homes.get(i).label;
        }
        if (tvLaunchNow != null) {
            tvLaunchNow.setText(cur.length() == 0
                    ? getString(R.string.home_none)
                    : getString(R.string.home_now, curLabel, cur));
        }
        if (homes.isEmpty()) {
            TextView t = new TextView(this);
            t.setText(R.string.home_empty);
            t.setTextSize(12.5f * f);
            t.setTextColor(theme.textDim);
            launchList.addView(t);
            return;
        }
        for (int i = 0; i < homes.size(); i++) {
            final LauncherHub.Home h = homes.get(i);
            TextView row = new TextView(this);
            row.setText(getString(h.current ? R.string.home_row_now : R.string.home_row,
                    h.label, h.pkg));
            row.setTextSize(13f * f);
            row.setTextColor(h.current ? theme.accent : theme.textPrimary);
            row.setFocusable(true);
            row.setClickable(true);
            row.setBackground(Shapes.chipSelector(this, theme));
            row.setPadding(d(14), d(10), d(14), d(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = d(8);
            row.setLayoutParams(lp);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent it = LauncherHub.openIntent(MainActivity.this, h.pkg);
                    if (it == null) {
                        toast(getString(R.string.home_open_fail, h.pkg));
                        return;
                    }
                    try {
                        startActivity(it);
                    } catch (Throwable t) {
                        toast(getString(R.string.home_open_fail, h.pkg));
                    }
                }
            });
            launchList.addView(row);
        }
    }

    private void hideLauncher() {
        if (launchOverlay != null) launchOverlay.setVisibility(View.GONE);
        closeSettingsThenFocus();
    }

    // ------------------------------------------------------------------ v9.0 垃圾清理

    private void ensureCleanerOverlay() {
        if (cleanOverlay != null) return;
        ViewGroup content = (ViewGroup) findViewById(android.R.id.content);
        if (content == null) return;

        FrameLayout root = panelRoot(820);
        LinearLayout card = panelCard(root);

        TextView title = new TextView(this);
        title.setText(R.string.clean_title);
        title.setTextSize(21f * f);
        title.setTextColor(theme.accent);
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText(R.string.clean_sub);
        sub.setTextSize(11f * f);
        sub.setTextColor(theme.textDim);
        sub.setLineSpacing(d(2), 1f);
        sub.setPadding(0, d(6), 0, d(10));
        card.addView(sub);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, d(330)));
        cleanList = new LinearLayout(this);
        cleanList.setOrientation(LinearLayout.VERTICAL);
        sv.addView(cleanList);
        card.addView(sv);

        tvCleanTotal = new TextView(this);
        tvCleanTotal.setTextSize(12.5f * f);
        tvCleanTotal.setTextColor(theme.textSecondary);
        tvCleanTotal.setPadding(0, d(12), 0, 0);
        card.addView(tvCleanTotal);

        LinearLayout btns = panelRow();
        TextView bScan = panelAction(R.string.clean_rescan);
        bScan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startCleanScan();
            }
        });
        btns.addView(bScan);
        fCleanBtn = bScan;

        TextView bGo = panelAction(R.string.clean_go);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, d(44), 1f);
        lp2.leftMargin = d(12);
        bGo.setLayoutParams(lp2);
        bGo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doClean();
            }
        });
        btns.addView(bGo);

        TextView bClose = panelAction(R.string.home_close);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, d(44), 1f);
        lp3.leftMargin = d(12);
        bClose.setLayoutParams(lp3);
        bClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideCleaner();
            }
        });
        btns.addView(bClose);
        card.addView(btns);

        content.addView(root);
        cleanOverlay = root;
    }

    private void showCleaner() {
        ensureCleanerOverlay();
        if (cleanOverlay == null) {
            toast(getString(R.string.push_nopanel));
            return;
        }
        cleanOverlay.setVisibility(View.VISIBLE);
        if (fCleanBtn != null) fCleanBtn.requestFocus();
        startCleanScan();
    }

    private void startCleanScan() {
        if (cleanList != null) {
            cleanList.removeAllViews();
            TextView t = new TextView(this);
            t.setText(R.string.clean_scanning);
            t.setTextSize(12.5f * f);
            t.setTextColor(theme.textDim);
            cleanList.addView(t);
        }
        if (tvCleanTotal != null) tvCleanTotal.setText("");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Cleaner.Item> items = Cleaner.scan(MainActivity.this);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        cleanItems.clear();
                        cleanItems.addAll(items);
                        renderCleanRows();
                    }
                });
            }
        }).start();
    }

    private void renderCleanRows() {
        if (cleanList == null) return;
        cleanList.removeAllViews();
        if (cleanItems.isEmpty()) {
            TextView t = new TextView(this);
            t.setText(R.string.clean_none);
            t.setTextSize(12.5f * f);
            t.setTextColor(theme.textDim);
            cleanList.addView(t);
            updateCleanTotal();
            return;
        }
        for (int i = 0; i < cleanItems.size(); i++) {
            final Cleaner.Item it = cleanItems.get(i);
            final TextView row = new TextView(this);
            row.setText(cleanRowText(it));
            row.setTextSize(12.5f * f);
            row.setTextColor(theme.textPrimary);
            row.setFocusable(true);
            row.setClickable(true);
            row.setBackground(Shapes.chipSelector(this, theme));
            row.setPadding(d(14), d(9), d(14), d(9));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = d(6);
            row.setLayoutParams(lp);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    it.checked = !it.checked;
                    row.setText(cleanRowText(it));
                    updateCleanTotal();
                }
            });
            cleanList.addView(row);
        }
        updateCleanTotal();
    }

    private String cleanRowText(Cleaner.Item it) {
        return (it.checked ? "\u2611  " : "\u2610  ") + it.label + "   " + Ui.readableSize(it.size);
    }

    private void updateCleanTotal() {
        if (tvCleanTotal == null) return;
        tvCleanTotal.setText(getString(R.string.clean_total,
                Ui.readableSize(Cleaner.totalChecked(cleanItems))));
    }

    private void doClean() {
        final long want = Cleaner.totalChecked(cleanItems);
        if (want <= 0) {
            toast(getString(R.string.clean_nothing));
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final long freed = Cleaner.clean(cleanItems);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        toast(getString(R.string.clean_freed, Ui.readableSize(freed)));
                        startCleanScan();
                        if (settingsOverlay.getVisibility() == View.VISIBLE) {
                            // 更新暫存清掉了，設定頁那句摘要要跟著更新
                            if (tvUpdCache != null) tvUpdCache.setText(cacheInfoText());
                        }
                    }
                });
            }
        }).start();
    }

    private void hideCleaner() {
        if (cleanOverlay != null) cleanOverlay.setVisibility(View.GONE);
        closeSettingsThenFocus();
    }

    // ------------------------------------------------------------------ v9.0 設備診斷

    private void ensureReportOverlay() {
        if (reportOverlay != null) return;
        ViewGroup content = (ViewGroup) findViewById(android.R.id.content);
        if (content == null) return;

        FrameLayout root = panelRoot(860);
        LinearLayout card = panelCard(root);

        TextView title = new TextView(this);
        title.setText(R.string.report_title);
        title.setTextSize(21f * f);
        title.setTextColor(theme.accent);
        card.addView(title);

        ScrollView sv = new ScrollView(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, d(430));
        slp.topMargin = d(10);
        sv.setLayoutParams(slp);
        tvReportBody = new TextView(this);
        tvReportBody.setTextSize(11.5f * f);
        tvReportBody.setTextColor(theme.textSecondary);
        tvReportBody.setLineSpacing(d(3), 1f);
        tvReportBody.setTextIsSelectable(true);
        sv.addView(tvReportBody);
        card.addView(sv);

        LinearLayout btns = panelRow();
        TextView bExport = panelAction(R.string.report_export);
        bExport.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (reportText.length() == 0) return;
                final String name = DeviceReport.fileName();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final String got = SettingsBackup.exportText(
                                MainActivity.this, name, reportText, "text/plain");
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                if (dead) return;
                                toast(got == null ? getString(R.string.report_fail)
                                        : getString(R.string.report_ok, got,
                                        SettingsBackup.FOLDER));
                            }
                        });
                    }
                }).start();
            }
        });
        btns.addView(bExport);
        fReportBtn = bExport;

        TextView bClose = panelAction(R.string.home_close);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, d(44), 1f);
        lp2.leftMargin = d(12);
        bClose.setLayoutParams(lp2);
        bClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideReport();
            }
        });
        btns.addView(bClose);
        card.addView(btns);

        content.addView(root);
        reportOverlay = root;
    }

    private void showReport() {
        ensureReportOverlay();
        if (reportOverlay == null) {
            toast(getString(R.string.push_nopanel));
            return;
        }
        reportOverlay.setVisibility(View.VISIBLE);
        if (fReportBtn != null) fReportBtn.requestFocus();
        if (tvReportBody != null) tvReportBody.setText(R.string.report_building);
        new Thread(new Runnable() {
            @Override
            public void run() {
                int third = 0;
                int sys = 0;
                int dis = 0;
                for (int i = 0; i < allApps.size(); i++) {
                    AppEntry e = allApps.get(i);
                    if (e.system) sys++;
                    else third++;
                    if (e.disabled) dis++;
                }
                final String txt = DeviceReport.build(MainActivity.this, curVersion, curCode,
                        allApps.size(), third, sys, dis, safeUpdate,
                        Cleaner.sizeOf(new File(getFilesDir(), "update.apk")),
                        hasAllFiles(), pushCenter != null && pushCenter.isRunning(),
                        pushCenter == null ? 0 : pushCenter.port());
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dead) return;
                        reportText = txt;
                        if (tvReportBody != null) tvReportBody.setText(txt);
                    }
                });
            }
        }).start();
    }

    private void hideReport() {
        if (reportOverlay != null) reportOverlay.setVisibility(View.GONE);
        closeSettingsThenFocus();
    }

    // ------------------------------------------------------------------ 按鍵

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        boolean up = event.getAction() == KeyEvent.ACTION_UP;
        int code = event.getKeyCode();

        if (up && code == KeyEvent.KEYCODE_BACK) {
            if (pushOverlay != null && pushOverlay.getVisibility() == View.VISIBLE) {
                hidePush();
                return true;
            }
            if (launchOverlay != null && launchOverlay.getVisibility() == View.VISIBLE) {
                hideLauncher();
                return true;
            }
            if (cleanOverlay != null && cleanOverlay.getVisibility() == View.VISIBLE) {
                hideCleaner();
                return true;
            }
            if (reportOverlay != null && reportOverlay.getVisibility() == View.VISIBLE) {
                hideReport();
                return true;
            }
            if (storageOverlay != null && storageOverlay.getVisibility() == View.VISIBLE) {
                hideStorage();
                return true;
            }
            if (updOverlay != null && updOverlay.getVisibility() == View.VISIBLE) {
                // 下載中按 BACK 只關面板，下載繼續（.part 會續傳）
                hideUpdatePanel();
                return true;
            }
            if (infoOverlay.getVisibility() == View.VISIBLE) {
                hideInfo();
                return true;
            }
            if (detailOverlay.getVisibility() == View.VISIBLE) {
                hideDetail();
                focusGridAt(lastFocusPkg);
                return true;
            }
            if (apkOverlay.getVisibility() == View.VISIBLE) {
                hideApkList();
                return true;
            }
            if (settingsOverlay.getVisibility() == View.VISIBLE) {
                closeSettings();
                return true;
            }
            if (searchOverlay.getVisibility() == View.VISIBLE) {
                hideSearch();
                return true;
            }
            if (uninstallActive) {
                cancelUninstallQueue();
                return true;
            }
            if (selectionMode) {
                exitSelection(true);
                return true;
            }
        }

        // v7.3：更新面板也算「有一層浮層開著」，否則按 1~5 會在面板後面偷偷切分類，
        // 按 MENU 更會在面板上再疊一層設定頁，兩層焦點互相打架
        boolean overlayOpen = searchOverlay.getVisibility() == View.VISIBLE
                || settingsOverlay.getVisibility() == View.VISIBLE
                || infoOverlay.getVisibility() == View.VISIBLE
                || detailOverlay.getVisibility() == View.VISIBLE
                || apkOverlay.getVisibility() == View.VISIBLE
                || (updOverlay != null && updOverlay.getVisibility() == View.VISIBLE)
                || (storageOverlay != null && storageOverlay.getVisibility() == View.VISIBLE);
        if (up && !overlayOpen) {
            switch (code) {
                case KeyEvent.KEYCODE_1: selectCategory(0); return true;
                case KeyEvent.KEYCODE_2: selectCategory(1); return true;
                case KeyEvent.KEYCODE_3: selectCategory(2); return true;
                case KeyEvent.KEYCODE_4: selectCategory(3); return true;
                case KeyEvent.KEYCODE_5: selectCategory(4); return true;
                case KeyEvent.KEYCODE_MENU: openSettings(); return true;
                default: break;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}



