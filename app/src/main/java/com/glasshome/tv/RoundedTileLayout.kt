package com.glasshome.tv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.widget.FrameLayout

class RoundedTileLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.density
    private val cornerRadiusPx = 18f * density
    private val focusedStrokePx = 2.6f * density
    private val idleStrokePx = 1.0f * density

    private val clipPath = Path()
    private val boundsRect = RectF()
    private val strokeRect = RectF()
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = idleStrokePx
        color = Color.argb(72, 255, 255, 255)
    }

    private var tileFocused = false

    init {
        setWillNotDraw(false)
    }

    fun setTileFocused(focused: Boolean) {
        if (tileFocused == focused) return
        tileFocused = focused
        borderPaint.strokeWidth = if (focused) focusedStrokePx else idleStrokePx
        borderPaint.color = if (focused) Color.WHITE else Color.argb(72, 255, 255, 255)
        updateStrokeRect()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        boundsRect.set(0f, 0f, w.toFloat(), h.toFloat())
        clipPath.reset()
        clipPath.addRoundRect(boundsRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
        updateStrokeRect()
    }

    private fun updateStrokeRect() {
        val inset = borderPaint.strokeWidth / 2f
        strokeRect.set(inset, inset, width - inset, height - inset)
    }

    override fun dispatchDraw(canvas: Canvas) {
        val saveCount = canvas.save()
        canvas.clipPath(clipPath)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(saveCount)

        val r = (cornerRadiusPx - borderPaint.strokeWidth / 2f).coerceAtLeast(0f)
        canvas.drawRoundRect(strokeRect, r, r, borderPaint)
    }
}
