package com.utku.perde

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.media.AudioManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Slide-in side panel: volume, sleep timer, screen off and quick jumps. */
class QuickPanelActivity : Activity() {

    private lateinit var audio: AudioManager

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withFixedDensity())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        window.setBackgroundDrawable(ColorDrawable(Color.parseColor("#99000000")))
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)

        val pad = Look.dp(this, 24)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F2131A2C"))
            setPadding(pad, pad, pad, pad)
        }
        panel.addView(TextView(this).apply {
            text = "Hızlı panel"
            textSize = 22f
            setTextColor(Color.WHITE)
            setPadding(Look.dp(this@QuickPanelActivity, 6), 0, 0, Look.dp(this@QuickPanelActivity, 12))
        })

        // Volume: left/right change it, OK mutes/unmutes.
        lateinit var volumeValue: TextView
        val (volumeRow, vv) = tvRow("Ses", volumeText(), onStep = { d ->
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (d > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0,
            )
            volumeValue.text = volumeText()
        }, onClick = {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0)
            volumeValue.text = volumeText()
        })
        volumeValue = vv
        panel.addView(volumeRow)

        // Sleep timer: cycles off / 15 / 30 / 60 / 90 / 120 minutes.
        lateinit var sleepValue: TextView
        val (sleepRow, sv) = tvRow("Uyku zamanlayıcısı", sleepText(), onStep = { d -> stepSleep(d); sleepValue.text = sleepText() },
            onClick = { stepSleep(1); sleepValue.text = sleepText() })
        sleepValue = sv
        panel.addView(sleepRow)

        panel.addView(tvRow("Ekranı şimdi kapat", if (SystemTweaks.isAdmin(this)) "" else "sesi durdurur", onClick = {
            finish()
            SleepTimer.sleepNow(this)
        }).first)
        panel.addView(tvRow("Belleği boşalt", "", onClick = ::cleanMemory).first)
        panel.addView(tvRow("HDMI'ye geç", "", onClick = {
            open(Intent().setClassName("com.softwinner.vis", "com.softwinner.vis.VideoInputActivity"))
        }).first)
        panel.addView(tvRow("Projektör ayarları", "", onClick = {
            open(Intent().setClassName("com.htc.luminaos", "com.htc.luminaos.activity.MainSettingActivity"))
        }).first)
        panel.addView(tvRow("Perde ayarları", "", onClick = {
            open(Intent(this, SettingsActivity::class.java))
        }).first)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setOnClickListener { finish() }
        }
        root.addView(panel, LinearLayout.LayoutParams(Look.dp(this, 360), LinearLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)
        volumeRow.requestFocus()
    }

    private fun volumeText(): String {
        val v = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val muted = audio.isStreamMute(AudioManager.STREAM_MUSIC)
        return if (muted) "Sessiz" else "‹  ${v * 100 / max}%  ›"
    }

    private fun sleepText(): String {
        val left = SleepTimer.minutesLeft(this)
        return if (left == 0) "‹  Kapalı  ›" else "‹  $left dk  ›"
    }

    private fun stepSleep(delta: Int) {
        val steps = SleepTimer.STEPS
        val left = SleepTimer.minutesLeft(this)
        // Jump to the nearest step from the time left, then move.
        val current = steps.indexOfFirst { it >= left }.let { if (it < 0) steps.lastIndex else it }
        val next = (current + delta + steps.size) % steps.size
        SleepTimer.set(this, steps[next])
        if (steps[next] > 0) toast("${steps[next]} dakika sonra uyku")
    }

    private fun cleanMemory() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        toast("Bellek boşaltılıyor…")
        thread {
            packageManager.getInstalledApplications(0)
                .filter { it.packageName != packageName }
                .forEach { runCatching { am.killBackgroundProcesses(it.packageName) } }
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            runOnUiThread { toast("Boş bellek: ${mi.availMem / (1024 * 1024)} MB") }
        }
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { finish() }
            .onFailure { toast("Bu cihazda açılamadı") }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
