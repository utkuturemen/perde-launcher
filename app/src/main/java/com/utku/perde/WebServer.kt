package com.utku.perde

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * Tiny LAN control panel at http://<projector-ip>:8080, usable from any phone,
 * tablet or PC browser on the same Wi-Fi:
 *  - upload an APK and install it (no USB stick needed)
 *  - list and open installed apps
 *  - device report and the remote's key log (from the diagnostics screen)
 */
object WebServer {

    private val CANDIDATE_PORTS = listOf(8080, 8090, 8888, 9090, 18080)

    /** Port the panel is actually listening on, or 0 if it could not start. */
    @Volatile var port: Int = 0
        private set
    private const val MAX_UPLOAD = 400L * 1024 * 1024

    @Volatile private var server: ServerSocket? = null
    private lateinit var app: Context

    private val keyLog = ArrayDeque<String>()

    fun logKey(line: String) = synchronized(keyLog) {
        keyLog.addLast(line)
        while (keyLog.size > 200) keyLog.removeFirst()
    }

    fun start(ctx: Context) {
        if (server != null) return
        app = ctx.applicationContext
        thread(isDaemon = true, name = "perde-web") {
            var ss: ServerSocket? = null
            for (p in CANDIDATE_PORTS) {
                ss = runCatching { ServerSocket(p) }.getOrNull()
                if (ss != null) { port = p; break }
            }
            if (ss == null) return@thread
            server = ss
            while (!ss.isClosed) {
                val socket = runCatching { ss.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching { handle(socket) }
                    runCatching { socket.close() }
                }
            }
            server = null
            port = 0
        }
    }

    // ---------- HTTP ----------

    private fun handle(socket: Socket) {
        socket.soTimeout = 60_000
        val input = socket.getInputStream().buffered()
        val out = socket.getOutputStream()
        val requestLine = readLine(input) ?: return
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val parts = requestLine.split(' ')
        val method = parts.getOrElse(0) { "GET" }
        val target = parts.getOrElse(1) { "/" }
        val path = target.substringBefore('?')
        val query = parseQuery(target.substringAfter('?', ""))

        when {
            method == "GET" && path == "/" ->
                respond(out, 200, "text/html; charset=utf-8", PanelPage.HTML)
            method == "GET" && path == "/apps" ->
                respond(out, 200, "application/json; charset=utf-8", appsJson())
            method == "GET" && path == "/report" ->
                respond(out, 200, "text/plain; charset=utf-8", reportText())
            method == "POST" && path == "/launch" ->
                respond(out, 200, "text/plain; charset=utf-8", launch(query["pkg"].orEmpty()))
            method == "GET" && path == "/status" ->
                respond(out, 200, "application/json; charset=utf-8", statusJson())
            method == "POST" && path == "/volume" ->
                respond(out, 200, "text/plain; charset=utf-8", volume(query["d"].orEmpty()))
            method == "POST" && path == "/sleep" -> {
                SleepTimer.set(app, query["min"]?.toIntOrNull() ?: 0)
                respond(out, 200, "text/plain; charset=utf-8", "Tamam")
            }
            method == "POST" && path == "/screenoff" -> {
                SleepTimer.sleepNow(app)
                respond(out, 200, "text/plain; charset=utf-8", "Tamam")
            }
            method == "POST" && path == "/open" -> {
                val length = headers["content-length"]?.toLongOrNull() ?: 0
                val body = if (length in 1..8192) String(readExactly(input, length.toInt()), Charsets.UTF_8) else ""
                val url = query["url"] ?: body.trim()
                respond(out, 200, "text/plain; charset=utf-8", openUrl(url))
            }
            method == "POST" && path == "/clean" ->
                respond(out, 200, "text/plain; charset=utf-8", clean())
            method == "POST" && path == "/wallpaper" -> {
                val length = headers["content-length"]?.toLongOrNull() ?: -1
                respond(out, 200, "text/plain; charset=utf-8", wallpaper(input, length))
            }
            method == "POST" && path == "/wallpaper/clear" -> {
                Wallpaper.clear(app)
                respond(out, 200, "text/plain; charset=utf-8", "Arka plan kaldırıldı")
            }
            method == "POST" && path == "/upload" -> {
                val length = headers["content-length"]?.toLongOrNull() ?: -1
                respond(out, 200, "text/plain; charset=utf-8", upload(input, length, query["name"].orEmpty()))
            }
            else -> respond(out, 404, "text/plain; charset=utf-8", "Bulunamadı")
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) return sb.toString()
            sb.append(b.toChar())
        }
    }

    private fun parseQuery(q: String): Map<String, String> =
        q.split('&').filter { it.contains('=') }.associate {
            val (k, v) = it.split('=', limit = 2)
            k to URLDecoder.decode(v, "UTF-8")
        }

    private fun respond(out: OutputStream, code: Int, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val status = if (code == 200) "OK" else "Not Found"
        out.write(
            ("HTTP/1.1 $code $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray()
        )
        out.write(bytes)
        out.flush()
    }

    // ---------- Routes ----------

    private fun appsJson(): String {
        val arr = JSONArray()
        for (a in AppRepository.load(app)) {
            arr.put(JSONObject().put("label", a.label).put("pkg", a.pkg))
        }
        return arr.toString()
    }

    private fun reportText(): String {
        val keys = synchronized(keyLog) { keyLog.joinToString("\n") }
        return DeviceReport.build(app) +
            "\n\n==================== KUMANDA TUŞLARI ====================\n" +
            keys.ifEmpty { "(Tanılama ekranında tuşlara basılmadı)" }
    }

    private fun launch(pkg: String): String {
        val pm = app.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            ?: return "Uygulama bulunamadı"
        return runCatching {
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Açıldı"
        }.getOrElse { "Açılamadı (projektörde ana ekran açıkken dene)" }
    }

    private fun audio() = app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager

    private fun statusJson(): String {
        val a = audio()
        val m = android.media.AudioManager.STREAM_MUSIC
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return JSONObject()
            .put("volume", a.getStreamVolume(m) * 100 / a.getStreamMaxVolume(m).coerceAtLeast(1))
            .put("muted", a.isStreamMute(m))
            .put("sleepLeft", SleepTimer.minutesLeft(app))
            .put("ramFree", mi.availMem / (1024 * 1024))
            .put("wallpaper", Wallpaper.file(app).exists())
            .toString()
    }

    private fun volume(d: String): String {
        val m = android.media.AudioManager.STREAM_MUSIC
        val dir = when (d) {
            "up" -> android.media.AudioManager.ADJUST_RAISE
            "down" -> android.media.AudioManager.ADJUST_LOWER
            else -> android.media.AudioManager.ADJUST_TOGGLE_MUTE
        }
        audio().adjustStreamVolume(m, dir, android.media.AudioManager.FLAG_SHOW_UI)
        return "Tamam"
    }

    private fun readExactly(input: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var read = 0
        while (read < n) {
            val r = input.read(buf, read, n - read)
            if (r == -1) break
            read += r
        }
        return buf.copyOf(read)
    }

    private val SMARTTUBE = listOf("com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta")

    /** Open a link sent from the phone: YouTube links in SmartTube, the rest in the browser. */
    private fun openUrl(raw: String): String {
        val text = raw.trim()
        // Shared text sometimes carries a title before the link; take the first URL in it.
        val url = Regex("https?://\\S+").find(text)?.value ?: return "Geçerli bir link bulunamadı"
        val uri = android.net.Uri.parse(url)
        val host = uri.host.orEmpty().lowercase()
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (host.endsWith("youtube.com") || host.endsWith("youtu.be")) {
            SMARTTUBE.firstOrNull { pkg ->
                runCatching { app.packageManager.getPackageInfo(pkg, 0) }.isSuccess
            }?.let { intent.setPackage(it) }
        }
        return runCatching {
            app.startActivity(intent)
            "Projektörde açılıyor"
        }.getOrElse { "Açılamadı: ${it.message}" }
    }

    private fun clean(): String {
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        app.packageManager.getInstalledApplications(0)
            .filter { it.packageName != app.packageName }
            .forEach { runCatching { am.killBackgroundProcesses(it.packageName) } }
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return "Boş bellek: ${mi.availMem / (1024 * 1024)} MB"
    }

    private fun wallpaper(input: InputStream, length: Long): String {
        if (length <= 0) return "Dosya boş"
        if (length > 40L * 1024 * 1024) return "Fotoğraf çok büyük (en fazla 40 MB)"
        val raw = File(app.cacheDir, "wallpaper_upload")
        if (!receive(input, length, raw)) return "Yükleme yarıda kesildi"
        val ok = Wallpaper.save(app, raw)
        raw.delete()
        return if (ok) "Arka plan güncellendi" else "Bu fotoğraf açılamadı (JPEG ya da PNG dene)"
    }

    private fun receive(input: InputStream, length: Long, target: File): Boolean {
        target.outputStream().use { fileOut ->
            val buf = ByteArray(64 * 1024)
            var remaining = length
            while (remaining > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n == -1) return false
                fileOut.write(buf, 0, n)
                remaining -= n
            }
        }
        return true
    }

    private fun upload(input: InputStream, length: Long, name: String): String {
        if (length <= 0) return "Dosya boş"
        if (length > MAX_UPLOAD) return "Dosya çok büyük"
        if (!name.lowercase().endsWith(".apk")) return "Sadece .apk dosyaları yüklenebilir"
        val file = File(app.cacheDir, "upload.apk")
        file.outputStream().use { fileOut ->
            val buf = ByteArray(64 * 1024)
            var remaining = length
            while (remaining > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n == -1) break
                fileOut.write(buf, 0, n)
                remaining -= n
            }
            if (remaining > 0) return "Yükleme yarıda kesildi"
        }
        return if (Installer.install(app, file)) {
            "Dosya alındı. Projektör ekranındaki kurulum onayına bas."
        } else {
            "Önce projektörde açılan ekrandan Perde'ye uygulama yükleme izni ver, sonra tekrar gönder."
        }
    }
}
