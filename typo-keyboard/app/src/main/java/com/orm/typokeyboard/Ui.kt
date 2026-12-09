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
    const val BRAND_TEXT = 0xFFE58C95.toInt() // 어두운 바탕 위 글자용 밝은 팥색
    // ── 다크(검은색) 테마 ──
    const val BG = 0xFF0E0E10.toInt()
    const val KEY = 0xFF2C2C2F.toInt()
    const val KEY_PRESSED = 0xFF4A4A4F.toInt()
    const val KEY_FN = 0xFF1E1E21.toInt()
    const val TEXT = 0xFFF2F2F5.toInt()
    const val SUB = 0xFF9C9CA4.toInt()
    const val STROKE = 0xFF3C3C40.toInt()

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
                addState(intArrayOf(), rounded(ctx, if (accent) BRAND else KEY, 16f, if (accent) null else STROKE))
            }
            isClickable = true
            setOnClickListener { onClick() }
        }
}
