package com.eazaz.eztaploop.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Small helpers for building the floating bubble and panel with plain Android views. */
object Ui {
    val BG = Color.parseColor("#12151B")
    val CARD = Color.parseColor("#171A21")
    val BORDER = Color.parseColor("#262A33")
    val TEXT = Color.parseColor("#ECEEF2")
    val MUTED = Color.parseColor("#9AA1AE")
    val ACCENT = Color.parseColor("#5EEAD4")
    val ACCENT_DARK = Color.parseColor("#12302B")
    val ON_ACCENT = Color.parseColor("#0E1014")
    val WARN = Color.parseColor("#FDBA74")
    val DANGER_BG = Color.parseColor("#3A1A1A")
    val DANGER = Color.parseColor("#FCA5A5")

    fun dp(ctx: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    fun rounded(ctx: Context, fill: Int, radiusDp: Float, stroke: Int? = null, dashed: Boolean = false) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(ctx, radiusDp).toFloat()
            if (stroke != null) {
                if (dashed) setStroke(dp(ctx, 1f), stroke, dp(ctx, 4f).toFloat(), dp(ctx, 3f).toFloat())
                else setStroke(dp(ctx, 1f), stroke)
            }
        }

    fun text(ctx: Context, s: String, sizeSp: Float = 14f, color: Int = TEXT, bold: Boolean = false) =
        TextView(ctx).apply {
            text = s
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    /** A rounded button made from a TextView. */
    fun button(
        ctx: Context,
        label: String,
        primary: Boolean = false,
        heightDp: Float = 44f,
        onClick: () -> Unit,
    ): TextView = TextView(ctx).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (primary) 16f else 14f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (primary) ON_ACCENT else TEXT)
        background = if (primary) rounded(ctx, ACCENT, 14f) else rounded(ctx, CARD, 12f, BORDER)
        minHeight = dp(ctx, heightDp)
        setPadding(dp(ctx, 12f), dp(ctx, 4f), dp(ctx, 12f), dp(ctx, 4f))
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun lp(w: Int, h: Int, weight: Float = 0f, topDp: Float = 0f, ctx: Context? = null) =
        LinearLayout.LayoutParams(w, h, weight).apply {
            if (ctx != null) topMargin = dp(ctx, topDp)
        }

    fun View.hidden(hide: Boolean) {
        visibility = if (hide) View.GONE else View.VISIBLE
    }
}
