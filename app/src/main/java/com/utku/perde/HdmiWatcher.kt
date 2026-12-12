package com.utku.perde

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * Switches to the HDMI input when a cable is plugged in while Perde is the
 * home app. The stock LuminaOS launcher did this; replacing it lost the
 * behaviour. Listens to every signal a normal app can see (the firmware's
 * TIF broadcasts and the standard TvInputManager callback) and logs each one
 * under the "PerdeHdmi" tag so we can tell which of them this firmware sends.
 */
object HdmiWatcher {
    private const val TAG = "PerdeHdmi"
    private const val ACTION_HOTPLUG = "android.intent.action.TIF_HOTPLUG_CHANGE"
    private const val ACTION_SIGNAL = "android.intent.action.TIF_SIGNAL_CHANGE"

    private var started = false
    private var lastSwitch = 0L
    private val main = Handler(Looper.getMainLooper())

    fun start(ctx: Context) {
        if (started) return
        started = true
        val app = ctx.applicationContext

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val extras = intent.extras?.keySet()?.joinToString { "$it=${intent.extras?.get(it)}" }
                Log.i(TAG, "broadcast ${intent.action} {$extras}")
                if (isInitialStickyBroadcast) return
                if (intent.action == ACTION_HOTPLUG && looksPluggedIn(intent)) {
                    val port = intent.extras?.get("device_id")?.toString()
                    switchToHdmi(app, "broadcast", port?.let { "com.softwinner.vis/.HdmiInputService/HW$it" })
                }
            }
        }
        runCatching {
            app.registerReceiver(receiver, IntentFilter().apply {
                addAction(ACTION_HOTPLUG)
                addAction(ACTION_SIGNAL)
            })
        }.onFailure { Log.w(TAG, "receiver failed", it) }

        val tv = app.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
        if (tv == null) {
            Log.i(TAG, "no TvInputManager")
            return
        }
        runCatching {
            tv.tvInputList.forEach {
                Log.i(TAG, "input ${it.id} type=${it.type} state=${tv.getInputState(it.id)}")
            }
            tv.registerCallback(object : TvInputManager.TvInputCallback() {
                override fun onInputStateChanged(inputId: String, state: Int) {
                    Log.i(TAG, "inputState $inputId -> $state")
                    if (state == TvInputManager.INPUT_STATE_CONNECTED && isHdmi(tv, inputId)) {
                        switchToHdmi(app, "tvinput", inputId)
                    }
                }
            }, main)
        }.onFailure { Log.w(TAG, "tv callback failed", it) }
    }

    private fun isHdmi(tv: TvInputManager, id: String): Boolean =
        id.contains("hdmi", ignoreCase = true) ||
            runCatching { tv.getTvInputInfo(id)?.type == TvInputInfo.TYPE_HDMI }.getOrDefault(false)

    /** Unknown extra names: treat any true / 1 / "in" value as "plugged". */
    private fun looksPluggedIn(intent: Intent): Boolean {
        val extras = intent.extras ?: return true
        if (extras.isEmpty) return true
        return extras.keySet().any { key ->
            when (val v = extras.get(key)) {
                is Boolean -> v
                is Int -> v == 1 && !key.contains("source", true) && !key.contains("id", true)
                is String -> v.equals("in", true) || v.equals("plug_in", true) || v == "1"
                else -> false
            }
        }
    }

    private fun switchToHdmi(ctx: Context, why: String, inputId: String?) {
        if (!Prefs(ctx).autoHdmi) {
            Log.i(TAG, "plug seen ($why) but auto switch is off")
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastSwitch < 10_000) return
        lastSwitch = now
        Log.i(TAG, "switching to HDMI ($why) $inputId")
        // Give the source a moment to start sending a picture.
        main.postDelayed({
            runCatching { HdmiActivity.open(ctx, inputId) }.onFailure { Log.w(TAG, "start failed", it) }
        }, 1500)
    }
}
