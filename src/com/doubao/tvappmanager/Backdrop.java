package com.doubao.tvappmanager;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * v9.9 背景：一層線性底色 + 兩團極光光暈 + 底部暗角，全部在同一個 Drawable 畫完，
 * 避免用幾個半透 View 疊出來（疊 View 在部分電視 GPU 上會明顯掉幀）。
 */
public final class Backdrop extends Drawable {

    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint aurora = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint aurora2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vignette = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final int top;
    private final int mid;
    private final int bottom;
    private final int glowColor;

    private int builtW = -1;
    private int builtH = -1;

    public Backdrop(int top, int mid, int bottom, int glowColor) {
        this.top = top;
        this.mid = mid;
        this.bottom = bottom;
        this.glowColor = glowColor;
    }

    private void build(int w, int h) {
        base.setShader(new LinearGradient(0f, 0f, w * 0.45f, h,
                new int[]{top, mid, bottom}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));

        aurora.setShader(new RadialGradient(w * 0.80f, -h * 0.12f, Math.max(w, h) * 0.62f,
                new int[]{glowColor, glowColor & 0x00FFFFFF}, new float[]{0f, 1f},
                Shader.TileMode.CLAMP));

        aurora2.setShader(new RadialGradient(w * 0.02f, h * 1.05f, Math.max(w, h) * 0.5f,
                new int[]{glowColor & 0x60FFFFFF, glowColor & 0x00FFFFFF}, new float[]{0f, 1f},
                Shader.TileMode.CLAMP));

        vignette.setShader(new LinearGradient(0f, h * 0.55f, 0f, h,
                0x00000000, 0x38000000, Shader.TileMode.CLAMP));

        builtW = w;
        builtH = h;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        int w = b.width();
        int h = b.height();
        if (w <= 0 || h <= 0) return;
        if (w != builtW || h != builtH) build(w, h);

        canvas.drawRect(b, base);
        canvas.drawRect(b, aurora);
        canvas.drawRect(b, aurora2);
        canvas.drawRect(b, vignette);
    }

    @Override
    public void setAlpha(int alpha) {
        base.setAlpha(alpha);
        aurora.setAlpha(alpha);
        aurora2.setAlpha(alpha);
        vignette.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        base.setColorFilter(cf);
        aurora.setColorFilter(cf);
        aurora2.setColorFilter(cf);
        vignette.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
