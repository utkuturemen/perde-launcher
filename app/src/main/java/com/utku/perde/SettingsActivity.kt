package com.utku.perde

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/** Perde's own settings: look, home screen, projector tweaks and tools. */
class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private val executor = Executors.newSingleThreadExecutor()

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withFixedDensity())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun render() {
        val focusedTitle = (currentFocus as? LinearLayout)?.let { (it.getChildAt(0) as? TextView)?.text }
        val pad = Look.dp(this, 40)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad * 3, pad / 2, pad * 3, pad)
        }
        column.addView(TextView(this).apply {
            text = "Perde ayarları"
            textSize = 26f
            setTextColor(Color.WHITE)
            setPadding(Look.dp(this@SettingsActivity, 6), 0, 0, Look.dp(this@SettingsActivity, 6))
        })

        // ---------- Look ----------
        column.addView(sectionTitle("GÖRÜNÜM"))
        column.addView(cycleRow("Vurgu rengi", Look.ACCENT_NAMES, prefs.accent) { prefs.accent = it })
        val colIndex = listOf(5, 6, 7).indexOf(prefs.columns).coerceAtLeast(0)
        column.addView(cycleRow("Izgara sütun sayısı", listOf("5", "6", "7"), colIndex) {
            prefs.columns = listOf(5, 6, 7)[it]
        })
        column.addView(cycleRow("Uygulama adları", listOf("Göster", "Gizle"), if (prefs.showLabels) 0 else 1) {
            prefs.showLabels = it == 0
        })
        column.addView(tvRow("Gizli uygulamalar", "${prefs.hidden.size} gizli", onClick = ::editHidden).first)
        column.addView(tvRow(
            "Arka plan fotoğrafı",
            if (Wallpaper.file(this).exists()) "Var · OK ile kaldır" else "Web panelinden yükle",
            onClick = {
                if (Wallpaper.file(this).exists()) { Wallpaper.clear(this); render() }
            },
        ).first)
        column.addView(cycleRow("Açılışta", BootAction.NAMES, prefs.bootAction) { prefs.bootAction = it })
        column.addView(tvRow(
            "\"Devam et\" satırı",
            if (Recents.allowed(this)) "Etkin" else "ADB izni gerekli",
            onClick = { if (!Recents.allowed(this)) showGrantHelp() },
        ).first)

        // ---------- Projector ----------
        column.addView(sectionTitle("PROJEKTÖR"))
        column.addView(cycleRow("HDMI takılınca otomatik geç", listOf("Açık", "Kapalı"), if (prefs.autoHdmi) 0 else 1) {
            prefs.autoHdmi = it == 0
        })
        val secure = SystemTweaks.canWriteSecure(this)
        val animIndex = SystemTweaks.ANIM_STEPS.indexOfFirst { it == SystemTweaks.animationScale(this) }
            .let { if (it < 0) 0 else it }
        column.addView(cycleRow("Animasyon hızı", SystemTweaks.ANIM_NAMES, animIndex, needs = secure) {
            SystemTweaks.setAnimationScale(this, SystemTweaks.ANIM_STEPS[it])
        })
        column.addView(cycleRow("Ekran koruyucu", SystemTweaks.DREAM_NAMES, SystemTweaks.dreamChoice(this), needs = secure) {
            SystemTweaks.setDreamChoice(this, it)
        })
        val minutes = SystemTweaks.TIMEOUT_MINUTES
        val timeoutIndex = minutes.indexOf(SystemTweaks.timeoutMinutes(this)).let { if (it < 0) 2 else it }
        column.addView(cycleRow(
            "Ekran koruyucu başlama süresi", minutes.map { "$it dk" }, timeoutIndex,
            needs = SystemTweaks.canWriteSystem(this),
        ) { SystemTweaks.setTimeoutMinutes(this, minutes[it]) })
        column.addView(tvRow(
            "Uyku zamanlayıcısıyla ekranı kapatma",
            if (SystemTweaks.isAdmin(this)) "Etkin" else "ADB izni gerekli",
            onClick = { if (!SystemTweaks.isAdmin(this)) showGrantHelp() },
        ).first)

        // ---------- System ----------
        column.addView(sectionTitle("SİSTEM"))
        column.addView(cycleRow("Açılışta güncelleme denetle", listOf("Açık", "Kapalı"), if (prefs.autoUpdate) 0 else 1) {
            prefs.autoUpdate = it == 0
        })
        column.addView(tvRow("Güncellemeleri şimdi denetle", "", onClick = ::checkUpdateNow).first)
        column.addView(tvRow("Cihaz tanılama", "", onClick = {
            startActivity(Intent(this, DiagnosticsActivity::class.java))
        }).first)
        column.addView(tvRow("Projektör ayarları (LuminaOS)", "", onClick = {
            open(Intent().setClassName("com.htc.luminaos", "com.htc.luminaos.activity.MainSettingActivity"))
        }).first)
        column.addView(tvRow("Android sistem ayarları", "", onClick = {
            open(Intent().setClassName("com.android.settings", "com.android.settings.Settings"))
        }).first)
        column.addView(tvRow("ADB izin komutu", if (secure) "Verildi" else "Göster", onClick = ::showGrantHelp).first)

        // ---------- About ----------
        column.addView(sectionTitle("HAKKINDA"))
        val version = runCatching { Updater.installedVersion(this) }.getOrDefault(0)
        val ip = localIpv4()
        column.addView(tvRow("Perde", "sürüm $version").first)
        column.addView(tvRow("Web paneli", if (ip != null && WebServer.port > 0) "http://$ip:${WebServer.port}" else "kapalı").first)

        setContentView(ScrollView(this).apply {
            setBackgroundResource(R.drawable.bg_gradient)
            isFillViewport = true
            addView(column)
        })

        // Keep focus on the row the user just changed.
        val target = (0 until column.childCount).map { column.getChildAt(it) }
            .firstOrNull { (it as? LinearLayout)?.let { r -> (r.getChildAt(0) as? TextView)?.text == focusedTitle } == true }
        (target ?: column.getChildAt(2))?.requestFocus()
    }

    /** Row whose value cycles through [options] with OK or left/right. */
    private fun cycleRow(
        title: String,
        options: List<String>,
        current: Int,
        needs: Boolean = true,
        apply: (Int) -> Unit,
    ): LinearLayout {
        var index = current.coerceIn(0, options.lastIndex)
        lateinit var valueView: TextView
        val step: (Int) -> Unit = { delta ->
            if (!needs) {
                showGrantHelp()
            } else {
                index = (index + delta + options.size) % options.size
                apply(index)
                valueView.text = "‹  ${options[index]}  ›"
                if (title == "Vurgu rengi") render()
            }
        }
        val (row, value) = tvRow(
            title,
            if (needs) "‹  ${options[index]}  ›" else "ADB izni gerekli",
            onStep = step,
            onClick = { step(1) },
        )
        valueView = value
        return row as LinearLayout
    }

    private fun editHidden() {
        executor.execute {
            val apps = AppRepository.load(applicationContext)
            runOnUiThread {
                val hidden = prefs.hidden.toMutableSet()
                val checked = BooleanArray(apps.size) { apps[it].pkg in hidden }
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Ana ekranda gizlenecek uygulamalar")
                    .setMultiChoiceItems(apps.map { it.label }.toTypedArray(), checked) { _, i, on ->
                        if (on) hidden += apps[i].pkg else hidden -= apps[i].pkg
                    }
                    .setPositiveButton("Kaydet") { _, _ -> prefs.hidden = hidden; render() }
                    .setNegativeButton("İptal", null)
                    .show()
            }
        }
    }

    private fun showGrantHelp() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Bu ayar için bir kerelik ADB izni gerekli")
            .setMessage(
                "Bilgisayarda, projektöre ADB ile bağlıyken şu komutu çalıştır:\n\n" +
                    SystemTweaks.GRANT_COMMAND +
                    "\n\nSonra bu ekrana geri dön. Komut web panelinde de yazıyor, oradan kopyalayabilirsin.",
            )
            .setPositiveButton("Tamam", null)
            .show()
    }

    private fun checkUpdateNow() {
        toast("Güncelleme denetleniyor…")
        executor.execute {
            val current = Updater.installedVersion(this)
            val latest = Updater.latestVersion()
            runOnUiThread {
                when {
                    latest == null -> toast("Sunucuya ulaşılamadı: ${Updater.lastError}")
                    latest <= current -> toast("Perde güncel (sürüm $current)")
                    else -> {
                        toast("Sürüm $latest indiriliyor…")
                        executor.execute { Updater.downloadAndInstall(this) }
                    }
                }
            }
        }
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { toast("Bu cihazda açılamadı") }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
