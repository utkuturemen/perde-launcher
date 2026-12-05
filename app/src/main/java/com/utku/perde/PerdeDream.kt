package com.utku.perde

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import kotlin.random.Random

/** Ad-free screensaver: a big clock and date that drift slowly around the screen. */
class PerdeDream : DreamService() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var block: LinearLayout
    private lateinit var root: FrameLayout

    private val drift = object : Runnable {
        override fun run() {
            val maxX = (root.width - block.width).coerceAtLeast(0)
            val maxY = (root.height - block.height).coerceAtLeast(0)
            block.animate()
                .x(Random.nextInt(maxX + 1).toFloat())
                .y(Random.nextInt(maxY + 1).toFloat())
                .setDuration(4000)
                .start()
            handler.postDelayed(this, 60_000)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            alpha = 0.85f
        }
        block.addView(TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            textSize = 96f
            setTextColor(Color.WHITE)
        })
        block.addView(TextClock(this).apply {
            format24Hour = "d MMMM EEEE"
            format12Hour = "d MMMM EEEE"
            textSize = 24f
            setTextColor(Look.accent(this@PerdeDream))
        })
        root.addView(
            block,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT),
        )
        setContentView(root)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        root.post(drift)
    }

    override fun onDreamingStopped() {
        handler.removeCallbacks(drift)
        super.onDreamingStopped()
    }
}
