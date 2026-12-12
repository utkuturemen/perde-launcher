package com.utku.perde

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.media.tv.TvView
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Full-screen HDMI viewer. Tunes the standard Android TvView straight to the
 * firmware's HDMI input service, so it does not depend on the stock
 * VideoInputActivity / awlivetv apps (which close immediately when started
 * from Perde). OK cycles between HDMI ports, Back returns home.
 */
class HdmiActivity : Activity() {
    private lateinit var tvView: TvView
    private lateinit var status: TextView
    private var inputs: List<String> = emptyList()
    private var index = 0

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withFixedDensity())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        tvView = TvView(this)
        root.addView(tvView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
        }
        root.addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        tvView.setCallback(object : TvView.TvInputCallback() {
            override fun onConnectionFailed(inputId: String) = show("Bağlanamadı: ${name(inputId)}", "connectionFailed")
            override fun onDisconnected(inputId: String) = show("Bağlantı kesildi: ${name(inputId)}", "disconnected")
            override fun onVideoAvailable(inputId: String) {
                Log.i(TAG, "video available $inputId")
                status.text = ""
            }
            override fun onVideoUnavailable(inputId: String, reason: Int) =
                show("${name(inputId)}\nSinyal yok (kod $reason)\n\nOK: sonraki giriş   Geri: ana ekran", "unavailable $reason")
        })

        val tv = getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
        inputs = tv?.tvInputList.orEmpty()
            .filter { it.type == TvInputInfo.TYPE_HDMI || it.id.contains("Hdmi", true) }
            .map { it.id }
            .sortedBy { it }
        if (inputs.isEmpty()) {
            show("HDMI girişi bulunamadı", "no inputs")
            return
        }
        val wanted = intent.getStringExtra(EXTRA_INPUT)
            ?: inputs.firstOrNull { tv?.getInputState(it) == TvInputManager.INPUT_STATE_CONNECTED }
            ?: Prefs(this).lastHdmi
        index = inputs.indexOf(wanted).coerceAtLeast(0)
        tune()
    }

    private fun tune() {
        val id = inputs[index]
        Log.i(TAG, "tune $id")
        status.text = "${name(id)} açılıyor…"
        Prefs(this).lastHdmi = id
        runCatching { tvView.tune(id, TvContract.buildChannelUriForPassthroughInput(id)) }
            .onFailure { show("Açılamadı: ${it.message}", "tune failed $it") }
    }

    private fun show(text: String, log: String) {
        Log.i(TAG, log)
        status.text = text
    }

    private fun name(id: String) = "HDMI " + id.substringAfterLast("HW", "?")

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) && inputs.size > 1) {
            index = (index + 1) % inputs.size
            tune()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_INPUT)?.let { id ->
            inputs.indexOf(id).takeIf { it >= 0 }?.let { index = it; tune() }
        }
    }

    override fun onStop() {
        super.onStop()
        runCatching { tvView.reset() }
        finish()
    }

    companion object {
        private const val TAG = "PerdeHdmi"
        const val EXTRA_INPUT = "input"

        fun open(ctx: Context, inputId: String? = null) {
            ctx.startActivity(Intent(ctx, HdmiActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                inputId?.let { putExtra(EXTRA_INPUT, it) }
            })
        }
    }
}
