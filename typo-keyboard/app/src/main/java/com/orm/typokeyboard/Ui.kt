package com.orm.typokeyboard

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView

object Ui {
    const val BRAND = 0xFF7A2F36.toInt()      // 팥색 (ORM 대표색)
    const val BRAND_LIGHT = 0xFFF3E6E8.toInt()
    const val BG = 0xFFE9EBEE.toInt()
    const val KEY = Color.WHITE
    const val KEY_PRESSED = 0xFFC9CDD3.toInt()
    const val KEY_FN = 0xFFD5D9DF.toInt()
    const val TEXT = 0xFF1C1C1E.toInt()
    const val SUB = 0xFF6B6F76.toInt()

    fun dp(ctx: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    fun rounded(ctx: Context, color: Int, radiusDp: Float = 7f, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(ctx, radiusDp).toFloat()
        if (stroke != null) setStroke(dp(ctx, 1f), stroke)
    }

    fun keyBackground(ctx: Context, normal: Int, pressed: Int = KEY_PRESSED) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), rounded(ctx, pressed))
        addState(intArrayOf(), rounded(ctx, normal))
    }

    /** 툴바/패널에 쓰는 둥근 칩 버튼 */
    fun chip(ctx: Context, text: String, accent: Boolean = false, onClick: () -> Unit): TextView =
        TextView(ctx).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(if (accent) Color.WHITE else TEXT)
            gravity = Gravity.CENTER
            val h = dp(ctx, 12f); val v = dp(ctx, 6f)
            setPadding(h, v, h, v)
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), rounded(ctx, if (accent) 0xFF5C2228.toInt() else KEY_PRESSED, 16f))
                addState(intArrayOf(), rounded(ctx, if (accent) BRAND else KEY, 16f, if (accent) null else 0xFFD0D3D8.toInt()))
            }
            isClickable = true
            setOnClickListener { onClick() }
        }
}
