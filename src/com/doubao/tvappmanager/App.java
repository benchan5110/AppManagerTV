package com.doubao.tvappmanager;

import android.app.Application;
import android.content.Context;

/**
 * v7.0：讓 application context 也套用使用者在設定頁選的介面語言。
 * 否則 AppRepository 這類只拿 application context 的地方，字串會跟著系統語言走，
 * 出現「介面英文、權限清單中文」的混搭。
 */
public class App extends Application {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Lang.wrap(base));
    }
}