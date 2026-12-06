package com.utku.perde

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * System settings Perde can change once the matching permission was granted
 * over ADB (see [GRANT_COMMAND]). Every setter returns false instead of throwing.
 */
object SystemTweaks {

    const val GRANT_COMMAND =
        "adb shell \"pm grant com.utku.perde android.permission.WRITE_SECURE_SETTINGS; " +
            "appops set com.utku.perde WRITE_SETTINGS allow; " +
            "appops set com.utku.perde GET_USAGE_STATS allow; " +
            "appops set com.utku.perde SYSTEM_ALERT_WINDOW allow; " +
            "dpm set-active-admin com.utku.perde/.SleepAdmin\""

    private const val OWN_DREAM = "com.utku.perde/com.utku.perde.PerdeDream"
    private const val STOCK_DREAM = "com.htc.screensaver/com.htc.screensaver.ScreenSaverService"

    fun canWriteSecure(ctx: Context) =
        ctx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    fun canWriteSystem(ctx: Context) = Settings.System.canWrite(ctx)

    fun isAdmin(ctx: Context): Boolean {
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(ComponentName(ctx, SleepAdmin::class.java))
    }

    // ---- Animation speed: 1.0, 0.5 or 0 (off) ----
    val ANIM_STEPS = listOf(1.0f, 0.5f, 0f)
    val ANIM_NAMES = listOf("Normal", "Hızlı", "Kapalı")

    fun animationScale(ctx: Context): Float =
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.WINDOW_ANIMATION_SCALE, 1f)

    fun setAnimationScale(ctx: Context, scale: Float): Boolean = runCatching {
        val cr = ctx.contentResolver
        Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, scale)
        Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, scale)
        Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }.isSuccess

    // ---- Screensaver: 0 = Perde clock, 1 = projector's own, 2 = off ----
    val DREAM_NAMES = listOf("Perde saati", "Projektörün kendi", "Kapalı")

    fun dreamChoice(ctx: Context): Int {
        val cr = ctx.contentResolver
        if (Settings.Secure.getInt(cr, "screensaver_enabled", 1) == 0) return 2
        val comp = Settings.Secure.getString(cr, "screensaver_components").orEmpty()
        return if (comp.contains("com.utku.perde")) 0 else 1
    }

    fun setDreamChoice(ctx: Context, choice: Int): Boolean = runCatching {
        val cr = ctx.contentResolver
        when (choice) {
            0 -> {
                Settings.Secure.putInt(cr, "screensaver_enabled", 1)
                Settings.Secure.putString(cr, "screensaver_components", OWN_DREAM)
            }
            1 -> {
                Settings.Secure.putInt(cr, "screensaver_enabled", 1)
                Settings.Secure.putString(cr, "screensaver_components", STOCK_DREAM)
            }
            else -> Settings.Secure.putInt(cr, "screensaver_enabled", 0)
        }
    }.isSuccess

    // ---- Idle time before the screensaver starts ----
    val TIMEOUT_MINUTES = listOf(5, 10, 20, 30, 60)

    fun timeoutMinutes(ctx: Context): Int =
        Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 1_200_000) / 60_000

    fun setTimeoutMinutes(ctx: Context, minutes: Int): Boolean = runCatching {
        Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, minutes * 60_000)
    }.isSuccess
}
