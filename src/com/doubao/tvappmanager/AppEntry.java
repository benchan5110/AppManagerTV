package com.doubao.tvappmanager;

import android.content.pm.ApplicationInfo;

/** 單一應用程式的資料模型。v4 把版本號也先算好，避免詳情頁再發 IPC。 */
public class AppEntry {

    public final ApplicationInfo info;
    public final String label;
    public final String pkg;
    public final String versionName;
    public final int versionCode;
    public final boolean system;
    public final boolean disabled;
    public final long installTime;
    public final long size;
    public final String apkPath;

    public AppEntry(ApplicationInfo info, String label, String versionName, int versionCode,
                    boolean disabled, long installTime, long size) {
        this.info = info;
        this.label = label;
        this.pkg = info.packageName;
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.system = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        this.disabled = disabled;
        this.installTime = installTime;
        this.size = size;
        this.apkPath = info.sourceDir;
    }

    public String versionLabel() {
        if (versionName != null && versionName.length() > 0) return versionName;
        return String.valueOf(versionCode);
    }

    /** 匯出檔案用的安全檔名。 */
    public String fileName() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < label.length(); i++) {
            char ch = label.charAt(i);
            if (ch == '/' || ch == '\\' || ch == ':' || ch == '*' || ch == '?'
                    || ch == '"' || ch == '<' || ch == '>' || ch == '|') {
                sb.append('_');
            } else {
                sb.append(ch);
            }
        }
        String base = sb.toString().trim();
        if (base.length() == 0) base = pkg;
        return base + "_" + pkg + ".apk";
    }
}