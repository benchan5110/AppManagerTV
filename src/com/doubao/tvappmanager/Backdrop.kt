package com.doubao.tvappmanager

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * v9.9 背景：一層線性底色 + 兩團極光光暈 + 底部暗角，全部在同一個 Drawable 畫完，
 * 避免用幾個半透 View 疊出來（疊 View 在部分電視 GPU 上會明顯掉幀）。
 *
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
class Backdrop(
    private val top: Int,
    private val mid: Int,
    private val bottom: Int,
    private val glowColor: Int
) : Drawable() {

    private val base = Paint(Paint.ANTI_ALIAS_FLAG)
    private val aurora = Paint(Paint.ANTI_ALIAS_FLAG)
    private val aurora2 = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignette = Paint(Paint.ANTI_ALIAS_FLAG)

    private var builtW = -1
    private var builtH = -1

    private fun build(w: Int, h: Int) {
        base.shader = LinearGradient(0f, 0f, w * 0.45f, h.toFloat(),
            intArrayOf(top, mid, bottom), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)

        aurora.shader = RadialGradient(w * 0.80f, -h * 0.12f, Math.max(w, h) * 0.62f,
            intArrayOf(glowColor, glowColor and 0x00FFFFFF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

        aurora2.shader = RadialGradient(w * 0.02f, h * 1.05f, Math.max(w, h) * 0.5f,
            intArrayOf(glowColor and 0x60FFFFFF, glowColor and 0x00FFFFFF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

        vignette.shader = LinearGradient(0f, h * 0.55f, 0f, h.toFloat(),
            0x00000000, 0x38000000, Shader.TileMode.CLAMP)

        builtW = w
        builtH = h
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width()
        val h = b.height()
        if (w <= 0 || h <= 0) return
        if (w != builtW || h != builtH) build(w, h)

        canvas.drawRect(b, base)
        canvas.drawRect(b, aurora)
        canvas.drawRect(b, aurora2)
        canvas.drawRect(b, vignette)
    }

    override fun setAlpha(alpha: Int) {
        base.alpha = alpha
        aurora.alpha = alpha
        aurora2.alpha = alpha
        vignette.alpha = alpha
    }

    override fun setColorFilter(cf: ColorFilter?) {
        base.colorFilter = cf
        aurora.colorFilter = cf
        aurora2.colorFilter = cf
        vignette.colorFilter = cf
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
