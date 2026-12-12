package com.utku.perde

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("perde", Context.MODE_PRIVATE)

    var favorites: List<String>
        get() = sp.getString("favs", "").orEmpty().split(',').filter { it.isNotBlank() }
        set(value) = sp.edit().putString("favs", value.joinToString(",")).apply()

    var initialized: Boolean
        get() = sp.getBoolean("initialized", false)
        set(value) = sp.edit().putBoolean("initialized", value).apply()

    fun addFavorite(pkg: String) {
        if (pkg !in favorites) favorites = favorites + pkg
    }

    fun removeFavorite(pkg: String) {
        favorites = favorites - pkg
    }

    fun moveFavorite(pkg: String, delta: Int) {
        val list = favorites.toMutableList()
        val from = list.indexOf(pkg)
        if (from < 0) return
        val to = (from + delta).coerceIn(0, list.size - 1)
        list.removeAt(from)
        list.add(to, pkg)
        favorites = list
    }

    fun shortcutApp(id: String): String? = sp.getString("sc_$id", null)

    fun setShortcutApp(id: String, pkg: String) = sp.edit().putString("sc_$id", pkg).apply()

    var accent: Int
        get() = sp.getInt("accent", 0)
        set(value) = sp.edit().putInt("accent", value).apply()

    var columns: Int
        get() = sp.getInt("columns", 6)
        set(value) = sp.edit().putInt("columns", value).apply()

    var showLabels: Boolean
        get() = sp.getBoolean("labels", true)
        set(value) = sp.edit().putBoolean("labels", value).apply()

    var autoUpdate: Boolean
        get() = sp.getBoolean("auto_update", true)
        set(value) = sp.edit().putBoolean("auto_update", value).apply()

    var hidden: Set<String>
        get() = sp.getStringSet("hidden", emptySet()).orEmpty().toSet()
        set(value) = sp.edit().putStringSet("hidden", value).apply()

    /** Wall-clock time the sleep timer fires, or 0 when off. */
    var sleepAt: Long
        get() = sp.getLong("sleep_at", 0)
        set(value) = sp.edit().putLong("sleep_at", value).apply()

    var lastApp: String?
        get() = sp.getString("last_app", null)
        set(value) = sp.edit().putString("last_app", value).apply()

    var lastBoot: Int
        get() = sp.getInt("last_boot", -1)
        set(value) = sp.edit().putInt("last_boot", value).apply()

    /** Index into [BootAction.NAMES]. */
    var bootAction: Int
        get() = sp.getInt("boot_action", 0)
        set(value) = sp.edit().putInt("boot_action", value).apply()

    var lastHdmi: String?
        get() = sp.getString("last_hdmi", null)
        set(value) = sp.edit().putString("last_hdmi", value).apply()

    /** Switch to HDMI when a cable is plugged in. */
    var autoHdmi: Boolean
        get() = sp.getBoolean("auto_hdmi", true)
        set(value) = sp.edit().putBoolean("auto_hdmi", value).apply()
}
