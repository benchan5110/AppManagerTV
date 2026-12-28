package com.doubao.tvappmanager;

import android.app.Application;
import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * v7.0：讓 application context 也套用使用者在設定頁選的介面語言。
 * 否則 AppRepository 這類只拿 application context 的地方，字串會跟著系統語言走，
 * 出現「介面英文、權限清單中文」的混搭。
 *
 * <p>v9.9.5 穩定性：加全局崩潰記錄。</p>
 *
 * <p>電視上出事時只有一句「應用管家 TV 已停止」，連哪一行都冇——盒子型號幾十款，
 * 冇 stack trace 根本改唔到。這裡把未捕獲異常寫到
 * {@code Android/data/com.doubao.tvappmanager/files/crash_log.txt}（最多 32 KB，
 * 記住時間、線程名、例外全文），下次啟動再抄一行摘要到安裝日誌。用戶可以經
 * 手機推送頁的「電視安裝狀態」或者檔案管理器把檔案拿走回報。</p>
 */
public class App extends Application {

    private static final String CRASH = "crash_log.txt";
    private static final long MAX_BYTES = 32 * 1024;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Lang.wrap(base));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        notePreviousCrash();
        installCrashHandler();
    }

    /** 上次崩過就喺安裝日誌留一行，方便對時間點。 */
    private void notePreviousCrash() {
        try {
            File f = new File(dir(), CRASH);
            if (f.isFile() && f.length() > 0) {
                InstallLog.add(this, "crash", "上次執行有崩潰記錄（" + f.length() + " B）："
                        + f.getAbsolutePath());
            }
        } catch (Throwable ignored) { }
    }

    private void installCrashHandler() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                write(t, e);
                if (prev != null) {
                    prev.uncaughtException(t, e);
                }
            }
        });
    }

    private void write(Thread t, Throwable e) {
        try {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            sw.write(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    .format(new Date()) + "  thread=" + (t == null ? "?" : t.getName()) + "\n");
            if (e != null) e.printStackTrace(pw);
            pw.flush();
            String text = sw.toString();

            File f = new File(dir(), CRASH);
            if (f.isFile() && f.length() + text.length() > MAX_BYTES) {
                // 舊記錄太多就整檔換掉，只留最近這次（崩潰通常會連環發生）
                try { f.delete(); } catch (Throwable ignored) { }
            }
            boolean fresh = !f.isFile();
            FileWriter w = new FileWriter(f, true);
            try {
                if (!fresh) w.write("\n---\n");
                w.write(text);
            } finally {
                w.close();
            }
        } catch (Throwable ignored) { }
    }

    private File dir() {
        File d = getExternalFilesDir(null);
        return d != null ? d : getFilesDir();
    }
}
