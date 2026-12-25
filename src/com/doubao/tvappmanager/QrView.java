package com.doubao.tvappmanager;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * v9.0：把 {@link QrCode} 畫出來。白底黑碼 + 4 個模組的靜區（quiet zone），
 * 掃描器認得；不加任何裝飾（電視上隔一米用手機掃，對比度比美觀重要）。
 */
public final class QrView extends View {

    private QrCode qr;
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public QrView(Context ctx) {
        super(ctx);
        bg.setColor(0xFFFFFFFF);
        fg.setColor(0xFF000000);
        fg.setStyle(Paint.Style.FILL);
    }

    public void setQr(QrCode code) {
        this.qr = code;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float side = Math.min(w, h);
        float left = (w - side) / 2f;
        float top = (h - side) / 2f;
        rect.set(left, top, left + side, top + side);
        c.drawRoundRect(rect, side * 0.06f, side * 0.06f, bg);
        if (qr == null) return;

        int n = qr.size();
        int quiet = 4;
        int total = n + quiet * 2;
        float mod = side / total;
        // 取整數模組寬，避免每格邊緣出現灰邊（電視上會變成一條條摩爾紋）
        float cell = (float) Math.floor(mod);
        if (cell < 1f) cell = mod;
        float drawn = cell * total;
        float ox = left + (side - drawn) / 2f + cell * quiet;
        float oy = top + (side - drawn) / 2f + cell * quiet;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                if (!qr.get(x, y)) continue;
                float px = ox + x * cell;
                float py = oy + y * cell;
                c.drawRect(px, py, px + cell, py + cell, fg);
            }
        }
    }
}
