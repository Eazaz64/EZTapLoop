package com.eazaz.eztaploop.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Shows the frozen screenshot. The user taps where the click should go, and can drag the
 * corners of the picture box. Everything is kept in screen pixels so it lines up with taps later.
 */
@SuppressLint("ViewConstructor")
class PickerView(
    context: Context,
    val shot: Bitmap,
    private val searchMarginPx: Int,
    private val onChanged: () -> Unit,
) : View(context) {

    var tap: Pair<Int, Int>? = null
        private set
    var crop: Rect? = null
        private set

    private val loc = IntArray(2)
    private val d = context.resources.displayMetrics.density
    private val defaultW = (140 * d).toInt()
    private val defaultH = (80 * d).toInt()
    private val minSide = (24 * d).toInt()
    private val handleTouch = 30 * d

    private val dim = Paint().apply { color = 0x66000000 }
    private val cropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ui.ACCENT; style = Paint.Style.STROKE; strokeWidth = 2.5f * d
    }
    private val handlePaint = Paint().apply { color = Ui.ACCENT }
    private val searchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ui.WARN; style = Paint.Style.STROKE; strokeWidth = 2f * d
        pathEffect = DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f)
    }
    private val tapFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x4DFB923C }
    private val tapRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFB923C.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f * d
    }

    private enum class Drag { NONE, TL, TR, BL, BR, TAP }
    private var drag = Drag.NONE
    private var movingNewCrop = false

    fun undoTap() {
        tap = null
        crop = null
        invalidate()
        onChanged()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        getLocationOnScreen(loc)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.translate(-loc[0].toFloat(), -loc[1].toFloat())
        canvas.drawBitmap(shot, 0f, 0f, null)

        val c = crop
        if (c != null) {
            canvas.save()
            canvas.clipOutRect(c)
            canvas.drawRect(0f, 0f, shot.width.toFloat(), shot.height.toFloat(), dim)
            canvas.restore()
            val s = searchArea(c)
            canvas.drawRect(s, searchPaint)
            canvas.drawRect(c, cropPaint)
            val h = 5 * d
            for ((x, y) in corners(c)) canvas.drawRect(x - h, y - h, x + h, y + h, handlePaint)
        } else {
            canvas.drawRect(0f, 0f, shot.width.toFloat(), shot.height.toFloat(), dim)
        }
        tap?.let { (x, y) ->
            canvas.drawCircle(x.toFloat(), y.toFloat(), 14 * d, tapFill)
            canvas.drawCircle(x.toFloat(), y.toFloat(), 14 * d, tapRing)
        }
        canvas.restore()
    }

    private fun corners(c: Rect) = listOf(
        c.left.toFloat() to c.top.toFloat(),
        c.right.toFloat() to c.top.toFloat(),
        c.left.toFloat() to c.bottom.toFloat(),
        c.right.toFloat() to c.bottom.toFloat(),
    )

    fun searchArea(c: Rect) = Rect(
        max(0, c.left - searchMarginPx),
        max(0, c.top - searchMarginPx),
        min(shot.width, c.right + searchMarginPx),
        min(shot.height, c.bottom + searchMarginPx),
    )

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.rawX.toInt().coerceIn(0, shot.width - 1)
        val y = e.rawY.toInt().coerceIn(0, shot.height - 1)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val c = crop
                drag = Drag.NONE
                if (c != null) {
                    val names = listOf(Drag.TL, Drag.TR, Drag.BL, Drag.BR)
                    corners(c).forEachIndexed { i, (cx, cy) ->
                        if (drag == Drag.NONE && hypot(cx - x, cy - y) < handleTouch) drag = names[i]
                    }
                }
                if (drag == Drag.NONE) {
                    drag = Drag.TAP
                    tap = x to y
                    movingNewCrop = c == null || !c.contains(x, y)
                    if (movingNewCrop) crop = boxAround(x, y)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val c = crop
                when (drag) {
                    Drag.TAP -> {
                        tap = x to y
                        if (movingNewCrop) crop = boxAround(x, y)
                    }
                    Drag.TL -> if (c != null) crop = Rect(min(x, c.right - minSide), min(y, c.bottom - minSide), c.right, c.bottom)
                    Drag.TR -> if (c != null) crop = Rect(c.left, min(y, c.bottom - minSide), max(x, c.left + minSide), c.bottom)
                    Drag.BL -> if (c != null) crop = Rect(min(x, c.right - minSide), c.top, c.right, max(y, c.top + minSide))
                    Drag.BR -> if (c != null) crop = Rect(c.left, c.top, max(x, c.left + minSide), max(y, c.top + minSide))
                    Drag.NONE -> {}
                }
                crop = crop?.let { clamp(it) }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                drag = Drag.NONE
                onChanged()
            }
        }
        return true
    }

    private fun boxAround(x: Int, y: Int): Rect {
        val l = (x - defaultW / 2).coerceIn(0, max(0, shot.width - defaultW))
        val t = (y - defaultH / 2).coerceIn(0, max(0, shot.height - defaultH))
        return Rect(l, t, min(shot.width, l + defaultW), min(shot.height, t + defaultH))
    }

    private fun clamp(r: Rect) = Rect(
        r.left.coerceIn(0, shot.width - 1),
        r.top.coerceIn(0, shot.height - 1),
        r.right.coerceIn(1, shot.width),
        r.bottom.coerceIn(1, shot.height),
    ).takeIf { abs(it.width()) >= 4 && abs(it.height()) >= 4 } ?: r
}
