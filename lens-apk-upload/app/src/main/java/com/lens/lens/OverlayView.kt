package com.lens.lens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.TypedValue
import android.view.View

/**
 * 小窗。两种形态：
 *   · 预览：缩略画面 + 红框（看起来像"识别"）
 *   · 条状：只列方向箭头 + 距离（更不显眼）
 *
 * 窗口不设 FLAG_NOT_TOUCHABLE（不穿透）—— 触摸事件不会落到游戏，游戏也就不会
 * 收到带 FLAG_WINDOW_IS_OBSCURED 的事件。代价是这块区域会吃掉触摸，所以放角落。
 */
class OverlayView(context: Context) : View(context) {

    private var thumb: Bitmap? = null
    private var boxes: List<Box> = emptyList()
    private var fps = 0f

    private val framePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = Color.rgb(255, 70, 70)
        isAntiAlias = true
    }
    private val textPaint = Paint().apply {
        color = Color.WHITE
        textSize = dp(9f)
        isAntiAlias = true
    }
    private val bgPaint = Paint().apply { color = Color.argb(150, 0, 0, 0) }
    private val borderPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = Color.argb(160, 120, 200, 120)
    }

    private fun dp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    fun onFrame(f: Frame) {
        val old = thumb
        if (old != null && old !== f.thumb && !old.isRecycled) old.recycle()
        thumb = f.thumb
        boxes = f.boxes
        fps = f.fps
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        if (Cfg.previewMode) drawPreview(canvas) else drawBars(canvas)
        canvas.drawRect(1f, 1f, width - 1f, height - 1f, borderPaint)
    }

    private fun drawPreview(canvas: Canvas) {
        val pad = dp(2f)
        val headerH = dp(12f)
        val bmp = thumb
        if (bmp == null) {
            canvas.drawText("等待数据…", pad, headerH, textPaint)
            return
        }
        val availW = width - pad * 2
        val availH = height - headerH - pad * 2
        val scale = minOf(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val left = (width - dw) / 2f
        val top = headerH + pad

        canvas.drawBitmap(bmp, null, android.graphics.RectF(left, top, left + dw, top + dh), null)

        for (b in boxes) {
            val l = left + b.x * dw
            val t = top + b.y * dh
            canvas.drawRect(l, t, l + b.w * dw, t + b.h * dh, framePaint)
        }
        canvas.drawText("${boxes.size} 目标  ${"%.1f".format(fps)}fps", pad, headerH, textPaint)
    }

    private fun drawBars(canvas: Canvas) {
        val pad = dp(4f)
        val lineH = dp(13f)
        var y = pad + lineH
        canvas.drawText("${boxes.size} 目标  ${"%.1f".format(fps)}fps", pad, y, textPaint)
        val sorted = boxes.sortedBy { it.dist }.take(6)
        for (b in sorted) {
            y += lineH
            if (y > height - pad) break
            val cx = b.x + b.w / 2f
            val arrow = when {
                cx < 0.42f -> "◀"
                cx > 0.58f -> "▶"
                else -> "▲"
            }
            canvas.drawText("$arrow ${b.dist.toInt()}m", pad, y, textPaint)
        }
        if (sorted.isEmpty()) {
            y += lineH
            canvas.drawText("无目标", pad, y, textPaint)
        }
    }
}
