package com.doubao.tvappmanager;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * GridView 轉接器：convertView + ViewHolder 回收、圖示非同步、勾選／聚焦雙軌背景。
 *
 * v4.1 修的三個實機問題：
 *  1) 舊版用 View.setSelected() 表示「已勾選」，但 GridView（AbsListView）在 layout 時
 *     會自己對 children 呼叫 setSelected(false)，勾選高亮一閃就消失；連帶文字顏色用深色，
 *     背景消失後就變成「黑底黑字 → 名字好像不見了」。現在改成由程式直接換背景。
 *  2) OK 鍵改用 OnKeyListener 自己處理（短按＝開啟／勾選，長按 550ms＝進入多選），
 *     不再依賴 click / longClick 的時序，避免「按一下同時觸發兩個動作」。
 *  3) 勾選文字改成強調色 + ✓，不再用深色字。
 */
public class AppAdapter extends BaseAdapter {

    private static final long LONG_PRESS_MS = 550L;

    public interface Listener {
        void onOpen(AppEntry entry);

        void onLongPress(AppEntry entry);

        void onToggle(AppEntry entry);

        void onFocus(AppEntry entry);
    }

    private static class Holder {
        LinearLayout root;
        ImageView icon;
        TextView name;
        TextView sub;
        AppEntry entry;
    }

    private final Context ctx;
    private final Theme theme;
    private final IconLoader icons;
    private final float scale;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<AppEntry> data = new ArrayList<AppEntry>();
    private final Set<String> selected = new HashSet<String>();

    private Listener listener;
    private boolean selectionMode;
    private boolean showSize;
    private boolean animate = true;
    private Set<String> favs = new HashSet<String>();

    private AppEntry pendingEntry;
    private boolean longFired;

    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            if (pendingEntry == null || listener == null) return;
            longFired = true;
            listener.onLongPress(pendingEntry);
        }
    };

    public AppAdapter(Context ctx, Theme theme, IconLoader icons, float scale) {
        this.ctx = ctx;
        this.theme = theme;
        this.icons = icons;
        this.scale = scale;
    }

    public void setData(List<AppEntry> list) {
        data.clear();
        if (list != null) data.addAll(list);
        Set<String> keep = new HashSet<String>();
        for (int i = 0; i < data.size(); i++) {
            String p = data.get(i).pkg;
            if (selected.contains(p)) keep.add(p);
        }
        selected.clear();
        selected.addAll(keep);
        notifyDataSetChanged();
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public void setShowSize(boolean on) {
        if (showSize != on) {
            showSize = on;
            notifyDataSetChanged();
        }
    }

    public void setAnimate(boolean on) {
        this.animate = on;
    }

    /** v5：收藏的應用在名稱前加 ★。 */
    public void setFavs(Set<String> set) {
        favs.clear();
        if (set != null) favs.addAll(set);
        notifyDataSetChanged();
    }

    public void setSelectionMode(boolean on) {
        if (selectionMode != on) {
            selectionMode = on;
            notifyDataSetChanged();
        }
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public void toggle(String pkg) {
        if (selected.contains(pkg)) selected.remove(pkg);
        else selected.add(pkg);
        notifyDataSetChanged();
    }

    public void selectAll() {
        for (int i = 0; i < data.size(); i++) selected.add(data.get(i).pkg);
        notifyDataSetChanged();
    }

    public void clearSelection() {
        selected.clear();
        notifyDataSetChanged();
    }

    public int selectedCount() {
        return selected.size();
    }

    /** 應用在目前清單的位置，找不到回 -1（用來在重載後把游標放回原位）。 */
    public int indexOf(String pkg) {
        if (pkg == null) return -1;
        for (int i = 0; i < data.size(); i++) {
            if (pkg.equals(data.get(i).pkg)) return i;
        }
        return -1;
    }

    public List<AppEntry> selectedEntries() {
        List<AppEntry> out = new ArrayList<AppEntry>();
        for (int i = 0; i < data.size(); i++) {
            if (selected.contains(data.get(i).pkg)) out.add(data.get(i));
        }
        return out;
    }

    @Override
    public int getCount() {
        return data.size();
    }

    @Override
    public AppEntry getItem(int position) {
        return data.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder h;
        if (convertView == null) {
            LinearLayout root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER);
            root.setFocusable(true);
            root.setClickable(true);
            root.setLongClickable(true);
            int padX = Ui.dp(ctx, 10f * scale);
            int padY = Ui.dp(ctx, 12f * scale);
            root.setPadding(padX, padY, padX, padY);

            ImageView icon = new ImageView(ctx);
            int size = Ui.dp(ctx, 78f * scale);
            icon.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            icon.setDuplicateParentStateEnabled(false);
            root.addView(icon);

            TextView name = new TextView(ctx);
            name.setTextSize(13.5f * scale);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setLetterSpacing(0.01f);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = Ui.dp(ctx, 11f * scale);
            name.setLayoutParams(nlp);
            root.addView(name);

            TextView sub = new TextView(ctx);
            sub.setTextSize(11f * scale);
            sub.setGravity(Gravity.CENTER);
            sub.setSingleLine(true);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(ctx, 4f * scale);
            sub.setLayoutParams(slp);
            sub.setVisibility(View.GONE);
            root.addView(sub);

            h = new Holder();
            h.root = root;
            h.icon = icon;
            h.name = name;
            h.sub = sub;
            root.setTag(h);

            root.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    if (animate) {
                        v.animate().scaleX(hasFocus ? 1.045f : 1f).scaleY(hasFocus ? 1.045f : 1f)
                                .translationZ(hasFocus ? Ui.dp(ctx, 10f) : 0f)
                                .setDuration(120).start();
                    } else {
                        v.setScaleX(1f);
                        v.setScaleY(1f);
                        v.setTranslationZ(0f);
                    }
                    Holder hh = (Holder) v.getTag();
                    if (hasFocus && listener != null && hh != null && hh.entry != null) {
                        listener.onFocus(hh.entry);
                    }
                }
            });

            // OK 鍵：自己分辨「短按／長按」，避免 click 與 longClick 打架
            root.setOnKeyListener(new View.OnKeyListener() {
                @Override
                public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER
                            && keyCode != KeyEvent.KEYCODE_ENTER
                            && keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) {
                        return false;
                    }
                    if (!v.isFocused()) return false;
                    Holder hh = (Holder) v.getTag();
                    if (hh == null || hh.entry == null) return false;

                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) {
                            pendingEntry = hh.entry;
                            longFired = false;
                            ui.removeCallbacks(longPress);
                            ui.postDelayed(longPress, LONG_PRESS_MS);
                        }
                        return true;
                    }
                    if (event.getAction() == KeyEvent.ACTION_UP) {
                        ui.removeCallbacks(longPress);
                        pendingEntry = null;
                        if (longFired) {
                            longFired = false;
                            return true;
                        }
                        if (listener == null) return true;
                        if (selectionMode) listener.onToggle(hh.entry);
                        else listener.onOpen(hh.entry);
                        return true;
                    }
                    return true;
                }
            });

            // 觸控／滑鼠仍可用（電視遙控走上面的按鍵處理）
            root.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Holder hh = (Holder) v.getTag();
                    if (hh == null || hh.entry == null || listener == null) return;
                    if (selectionMode) listener.onToggle(hh.entry);
                    else listener.onOpen(hh.entry);
                }
            });

            root.setLayoutParams(new AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 178f * scale)));
            convertView = root;
        } else {
            h = (Holder) convertView.getTag();
        }

        AppEntry e = data.get(position);
        h.entry = e;
        boolean sel = selected.contains(e.pkg);
        boolean fav = favs.contains(e.pkg);

        // 勾選態由程式決定（不碰 View.setSelected，GridView 會把它清掉）
        convertView.setBackgroundDrawable(Shapes.cardState(ctx, theme, sel));

        String label = e.label;
        if (fav) label = "★ " + label;
        h.name.setText(sel ? ("✓ " + label) : label);
        if (sel) {
            h.name.setTextColor(theme.accent);
            h.sub.setTextColor(theme.accent);
        } else {
            h.name.setTextColor(e.disabled ? theme.textDim : theme.textPrimary);
            h.sub.setTextColor(theme.textDim);
        }

        if (showSize) {
            h.sub.setVisibility(View.VISIBLE);
            h.sub.setText(Ui.readableSize(e.size));
        } else {
            h.sub.setVisibility(View.GONE);
        }

        icons.load(e.info, h.icon);
        return convertView;
    }
}