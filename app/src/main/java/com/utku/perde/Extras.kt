package com.utku.perde

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import android.provider.Settings
import java.io.File

/** Recently used apps, needs GET_USAGE_STATS (granted over ADB). */
object Recents {
    fun allowed(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName,
        ) == AppOpsManager.MODE_ALLOWED
    }

    /** Launchable packages used in the last week, most recent first. */
    fun packages(ctx: Context, launchable: Set<String>, limit: Int = 6): List<String> {
        if (!allowed(ctx)) return emptyList()
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 7L * 24 * 3600 * 1000, now)
        }.getOrNull().orEmpty()
        return stats
            .filter { it.packageName in launchable && it.packageName != ctx.packageName && it.totalTimeInForeground > 0 }
            .groupBy { it.packageName }
            .mapValues { (_, v) -> v.maxOf { it.lastTimeUsed } }
            .entries.sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }
}

/** What to open right after the projector boots. */
object BootAction {
    val NAMES = listOf("Ana ekran", "HDMI", "YouTube", "Son kullanılan uygulama")

    /** True once per boot: compares the system boot counter with the last one handled. */
    fun firstStartThisBoot(ctx: Context): Boolean {
        val boot = Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, -1)
        val prefs = Prefs(ctx)
        if (boot < 0 || boot == prefs.lastBoot) return false
        prefs.lastBoot = boot
        return true
    }
}

/** Home-screen background picture uploaded through the web panel. */
object Wallpaper {
    fun file(ctx: Context) = File(ctx.filesDir, "wallpaper.jpg")

    /** Decode [raw] at most at screen size and store it as a compact JPEG. */
    fun save(ctx: Context, raw: File): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(raw.path, bounds)
        if (bounds.outWidth <= 0) return false
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1920 || bounds.outHeight / (sample * 2) >= 1080) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(raw.path, opts) ?: return false
        val scale = minOf(1f, maxOf(1920f / decoded.width, 1080f / decoded.height))
        val bmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        } else decoded
        file(ctx).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        if (bmp !== decoded) bmp.recycle()
        decoded.recycle()
        true
    }.getOrDefault(false)

    fun clear(ctx: Context) {
        file(ctx).delete()
    }

    /** RGB_565 keeps a full-HD picture around 4 MB of RAM. */
    fun load(ctx: Context): Bitmap? {
        val f = file(ctx)
        if (!f.exists()) return null
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        return runCatching { BitmapFactory.decodeFile(f.path, opts) }.getOrNull()
    }
}
