package com.utku.perde

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Accent palette the user can pick in Perde settings. */
object Look {
    val ACCENT_NAMES = listOf("Mavi", "Yeşil", "Mercan", "Pembe", "Turuncu")
    private val ACCENTS = listOf("#7C9CFF", "#5DCAA5", "#F0997B", "#ED93B1", "#EF9F27")

    fun accent(ctx: Context): Int =
        Color.parseColor(ACCENTS[Prefs(ctx).accent.coerceIn(0, ACCENTS.lastIndex)])

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusPx: Float) = GradientDrawable().apply {
        setColor(color); cornerRadius = radiusPx
    }

    /** Pill background: translucent white, accent when focused. */
    fun focusBackground(ctx: Context, radiusDp: Int = 14): StateListDrawable {
        val r = dp(ctx, radiusDp).toFloat()
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rounded(accent(ctx), r))
            addState(intArrayOf(), rounded(Color.parseColor("#1FFFFFFF"), r))
        }
    }
}

/**
 * A focusable TV list row: title on the left, value on the right.
 * OK triggers [onClick]; left/right trigger [onStep] if given.
 */
fun Activity.tvRow(
    title: String,
    value: String = "",
    onStep: ((Int) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
): Pair<View, TextView> {
    val pad = Look.dp(this, 14)
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isClickable = true
        background = Look.focusBackground(this@tvRow, 12)
        setPadding(pad + pad / 2, pad, pad + pad / 2, pad)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = Look.dp(this@tvRow, 8) }
    }
    row.addView(TextView(this).apply {
        text = title
        textSize = 16f
        setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    })
    val valueView = TextView(this).apply {
        text = value
        textSize = 15f
        setTextColor(Color.parseColor("#DDE3F5"))
        setTypeface(typeface, Typeface.BOLD)
    }
    row.addView(valueView)
    if (onClick != null) row.setOnClickListener { onClick() }
    if (onStep != null) {
        row.setOnKeyListener { _, code, ev ->
            if (ev.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { onStep(-1); true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { onStep(1); true }
                else -> false
            }
        }
    }
    return row to valueView
}

fun Activity.sectionTitle(text: String): TextView = TextView(this).apply {
    this.text = text
    textSize = 13f
    letterSpacing = 0.06f
    setTextColor(Color.parseColor("#A9B1C6"))
    setTypeface(typeface, Typeface.BOLD)
    setPadding(Look.dp(this@sectionTitle, 6), Look.dp(this@sectionTitle, 16), 0, Look.dp(this@sectionTitle, 8))
}
