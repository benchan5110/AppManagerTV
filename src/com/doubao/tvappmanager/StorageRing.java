package com.doubao.tvappmanager;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import java.util.Locale;

/**
 * v8.0 空間環形圖。
 *
 * 環由三段組成（順時針，由 12 點開始）：
 * <ol>
 *   <li>應用程式佔用（強調色，實心）</li>
 *   <li>其他已用（強調色 35% 透明）—— 系統、快取、媒體等都算在這裡</li>
 *   <li>剩餘（白色 8%）</li>
 * </ol>
 * 中間兩行字：已用百分比 + 具體數字。全部自繪，零依賴、零 XML。
 */
public class StorageRing extends View {

    private long total = 1;
    private long apps = 0;
    private long used = 0;

    private int accent = 0xFFFFC46B;
    private int track = 0x14FFFFFF;
    private int textPrimary = 0xFFF4F6FA;
    private int textDim = 0xFF6D7683;

    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);

    public StorageRing(Context c) {
        super(c);
        init();
    }

    public StorageRing(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    private void init() {
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.BUTT);
        arc.setStrokeWidth(getResources().getDisplayMetrics().density * 22f);
        txt.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
    }

    /** 顏色由 MainActivity 依目前主題餵進來，避免與 Theme 兩份定義。 */
    public void setColors(int accent, int track, int textPrimary, int textDim) {
        this.accent = accent;
        this.track = track;
        this.textPrimary = textPrimary;
        this.textDim = textDim;
        invalidate();
    }

    public void setValues(long used, long apps, long total) {
        this.total = total <= 0 ? 1 : total;
        this.used = Math.max(0, Math.min(used, this.total));
        this.apps = Math.max(0, Math.min(apps, this.used));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        int pad = (int) arc.getStrokeWidth() / 2 + 2;
        int size = Math.min(w, h) - pad * 2;
        if (size <= 0) return;
        float left = (w - size) / 2f;
        float top = (h - size) / 2f;
        RectF box = new RectF(left, top, left + size, top + size);

        // 底環
        arc.setColor(track);
        c.drawArc(box, 0f, 360f, false, arc);

        float sweepApps = 360f * apps / total;
        float sweepOther = 360f * (used - apps) / total;

        float start = -90f;
        arc.setColor(accent);
        if (sweepApps > 0.2f) c.drawArc(box, start, sweepApps, false, arc);
        start += sweepApps;

        int soft = (accent & 0x00FFFFFF) | 0x66000000;
        arc.setColor(soft);
        if (sweepOther > 0.2f) c.drawArc(box, start, sweepOther, false, arc);

        // 中央文字
        int pct = (int) Math.round(used * 100.0 / total);
        txt.setColor(textPrimary);
        txt.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        txt.setTextSize(size * 0.20f);
        txt.setTextAlign(Paint.Align.CENTER);
        c.drawText(pct + "%", w / 2f, h / 2f + size * 0.06f, txt);

        txt.setColor(textDim);
        txt.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        txt.setTextSize(size * 0.085f);
        c.drawText(String.format(Locale.US, "%s / %s",
                Ui.readableSize(used), Ui.readableSize(total)),
                w / 2f, h / 2f + size * 0.24f, txt);
    }
}