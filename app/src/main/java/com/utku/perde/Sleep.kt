package com.utku.perde

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/** Only needed for "force lock", which turns the projector's screen off. */
class SleepAdmin : DeviceAdminReceiver()

object SleepTimer {
    val STEPS = listOf(0, 15, 30, 60, 90, 120)

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, SleepReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Minutes left, or 0 when no timer is running. */
    fun minutesLeft(ctx: Context): Int {
        val at = Prefs(ctx).sleepAt
        val left = at - System.currentTimeMillis()
        return if (at == 0L || left <= 0) 0 else ((left + 59_999) / 60_000).toInt()
    }

    fun set(ctx: Context, minutes: Int) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(ctx))
        if (minutes <= 0) {
            Prefs(ctx).sleepAt = 0
            return
        }
        val at = System.currentTimeMillis() + minutes * 60_000L
        Prefs(ctx).sleepAt = at
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx))
    }

    /**
     * Turn the screen off if Perde is a device admin; otherwise at least stop
     * playback (take audio focus) and go back to the home screen.
     */
    fun sleepNow(ctx: Context) {
        Prefs(ctx).sleepAt = 0
        if (SystemTweaks.isAdmin(ctx)) {
            val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            if (runCatching { dpm.lockNow() }.isSuccess) return
        }
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build(),
            ).build()
        audio.requestAudioFocus(focus)
        runCatching {
            ctx.startActivity(
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

class SleepReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = SleepTimer.sleepNow(context)
}
