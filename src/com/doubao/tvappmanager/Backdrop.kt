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
 * 背景：線性底色 + 兩團極光光暈（左上青綠、右上冰藍）+ 頂部微細點陣 + 底部暗角，
 * 全部在同一個 Drawable 畫完，避免用幾個半透 View 疊出來（疊 View 在部分電視 GPU 上會明顯掉幀）。
 *
 * v9.9.58：對齊手機推送網頁的極光玻璃風格，光暈改為左青右藍、加入低透明度點陣。
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
class Backdrop(
    private val top: Int,
    private val mid: Int,
    private val bottom: Int,
    private val glowColor: Int,
    private val glow2Color: Int = 0x2E74B9FF
) : Drawable() {

    private val base = Paint(Paint.ANTI_ALIAS_FLAG)
    private val aurora = Paint(Paint.ANTI_ALIAS_FLAG)
    private val aurora2 = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignette = Paint(Paint.ANTI_ALIAS_FLAG)

    private var builtW = -1
    private var builtH = -1
    private var dotPts: FloatArray = FloatArray(0)
    private var dotCols = 0
    private var dotRows = 0

    private fun build(w: Int, h: Int) {
        base.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(top, mid, bottom), floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)

        val maxDim = Math.max(w, h).toFloat()
        aurora.shader = RadialGradient(w * 0.12f, -h * 0.08f, maxDim * 0.62f,
            intArrayOf(glowColor, glowColor and 0x00FFFFFF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

        aurora2.shader = RadialGradient(w * 1.05f, 0f, maxDim * 0.58f,
            intArrayOf(glow2Color, glow2Color and 0x00FFFFFF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)

        vignette.shader = LinearGradient(0f, h * 0.58f, 0f, h.toFloat(),
            0x00000000, 0x42000000, Shader.TileMode.CLAMP)

        // v9.9.59：點陣預先算成一個點陣列，每次重繪用 drawPoints 一次過畫，
        // 不再逐點 drawCircle（原本每次重繪約 2,000 個繪圖呼叫，低階電視會卡頓甚至被系統回收）。
        val step = Math.max(18f, w / 1920f * 26f)
        val dotR = Math.max(1f, step * 0.055f)
        dotCols = (w / step).toInt() + 1
        dotRows = (h * 0.62f / step).toInt() + 1
        val pts = FloatArray(dotCols * dotRows * 2)
        var p = 0
        for (r in 0 until dotRows) {
            val y = r * step + step * 0.5f
            for (c in 0 until dotCols) {
                pts[p++] = c * step + step * 0.5f
                pts[p++] = y
            }
        }
        dotPts = pts
        dots.style = Paint.Style.STROKE
        dots.strokeCap = Paint.Cap.ROUND
        dots.strokeWidth = dotR * 2f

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

        // 頂部 62% 區域的微細點陣：每行一個 drawPoints，保留原本由上而下淡出的層次。
        if (dotCols > 0 && dotRows > 0 && dotPts.size >= dotCols * dotRows * 2) {
            val rowFloats = dotCols * 2
            for (r in 0 until dotRows) {
                val fade = 1f - (r.toFloat() / dotRows) * 0.85f
                val a = (0.055f * fade * 255f).toInt().coerceIn(0, 255)
                dots.color = (a shl 24) or 0x00FFFFFF
                canvas.drawPoints(dotPts, r * rowFloats, rowFloats, dots)
            }
        }

        canvas.drawRect(b, vignette)
    }

    override fun setAlpha(alpha: Int) {
        base.alpha = alpha
        aurora.alpha = alpha
        aurora2.alpha = alpha
        dots.alpha = alpha
        vignette.alpha = alpha
    }

    override fun setColorFilter(cf: ColorFilter?) {
        base.colorFilter = cf
        aurora.colorFilter = cf
        aurora2.colorFilter = cf
        dots.colorFilter = cf
        vignette.colorFilter = cf
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
