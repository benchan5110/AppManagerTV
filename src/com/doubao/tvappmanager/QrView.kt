package com.doubao.tvappmanager

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * v9.0：把 [QrCode] 畫出來。白底黑碼 + 4 個模組的靜區（quiet zone），
 * 掃描器認得；不加任何裝飾（電視上隔一米用手機掃，對比度比美觀重要）。
 *
 * v9.9.40：由 Java 改寫成 Kotlin。
 */
class QrView(ctx: Context) : View(ctx) {

    private var qr: QrCode? = null
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        bg.color = 0xFFFFFFFF.toInt()
        fg.color = 0xFF000000.toInt()
        fg.style = Paint.Style.FILL
    }

    fun setQr(code: QrCode?) {
        qr = code
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val side = Math.min(w, h).toFloat()
        val left = (w - side) / 2f
        val top = (h - side) / 2f
        rect.set(left, top, left + side, top + side)
        c.drawRoundRect(rect, side * 0.06f, side * 0.06f, bg)
        val code = qr ?: return

        val n = code.size()
        val quiet = 4
        val total = n + quiet * 2
        val mod = side / total
        // 取整數模組寬，避免每格邊緣出現灰邊（電視上會變成一條條摩爾紋）
        var cell = Math.floor(mod.toDouble()).toFloat()
        if (cell < 1f) cell = mod
        val drawn = cell * total
        val ox = left + (side - drawn) / 2f + cell * quiet
        val oy = top + (side - drawn) / 2f + cell * quiet
        for (y in 0 until n) {
            for (x in 0 until n) {
                if (!code.get(x, y)) continue
                val px = ox + x * cell
                val py = oy + y * cell
                c.drawRect(px, py, px + cell, py + cell, fg)
            }
        }
    }
}
