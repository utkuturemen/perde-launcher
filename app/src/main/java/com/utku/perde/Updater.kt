package com.utku.perde

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Checks the repo's builds branch for a newer Perde and installs it. */
object Updater {

    private const val RAW = "https://raw.githubusercontent.com/utkuturemen/perde-launcher/builds"
    private const val API = "https://api.github.com/repos/utkuturemen/perde-launcher/contents"

    /** Last failure reason, shown to the user when a check or download fails. */
    @Volatile var lastError: String? = null
        private set

    fun installedVersion(ctx: Context): Long {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()
    }

    /** Latest published versionCode, or null if unreachable. Call off the main thread. */
    fun latestVersion(): Long? = runCatching {
        val text = fetch("version.json").use { it.bufferedReader().readText() }
        JSONObject(text).getLong("versionCode")
    }.onFailure { lastError = describe(it) }.getOrNull()

    /** Downloads the latest APK and hands it to the installer. Call off the main thread. */
    fun downloadAndInstall(ctx: Context): Boolean {
        val target = File(ctx.cacheDir, "update.apk")
        val ok = runCatching {
            fetch("perde.apk").use { input -> target.outputStream().use { input.copyTo(it, 64 * 1024) } }
        }.onFailure { lastError = describe(it) }.isSuccess
        if (!ok) {
            Installer.toast(ctx, "Güncelleme indirilemedi: $lastError")
            return false
        }
        return Installer.install(ctx, target)
    }

    /** raw.githubusercontent.com first; GitHub's API as a fallback if that host is unreachable. */
    private fun fetch(file: String): InputStream {
        val attempts = listOf(
            "$RAW/$file?t=${System.currentTimeMillis()}" to null,
            "$API/$file?ref=builds" to "application/vnd.github.raw",
        )
        var last: Throwable? = null
        for ((url, accept) in attempts) {
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 60_000
                    useCaches = false
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Perde-Launcher")
                    if (accept != null) setRequestProperty("Accept", accept)
                }
                val code = conn.responseCode
                if (code == 200) return conn.inputStream
                last = IllegalStateException("HTTP $code (${URL(url).host})")
                conn.disconnect()
            } catch (e: Throwable) {
                last = e
            }
        }
        throw last ?: IllegalStateException("bilinmeyen hata")
    }

    private fun describe(t: Throwable): String = when (t) {
        is java.net.UnknownHostException -> "sunucu bulunamadı (DNS / internet)"
        is java.net.SocketTimeoutException -> "zaman aşımı"
        is javax.net.ssl.SSLException -> "güvenli bağlantı kurulamadı (saat/tarih doğru mu?)"
        else -> t.message ?: t.javaClass.simpleName
    }
}
