package com.glasshome.tv

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent

object Prefs {
    private const val FILE = "glasshome_prefs"
    private lateinit var sp: SharedPreferences

    private const val KEY_FAVORITES = "favorites"
    private const val KEY_HIDDEN = "hidden"
    private const val KEY_RECENT = "recent"
    private const val KEY_ORDER = "order"
    private const val KEY_LITE_MODE = "lite_mode"
    private const val KEY_OVERLAYS = "overlays_enabled"
    private const val KEY_LOCALE = "locale"
    private const val KEY_WALLPAPER = "wallpaper_uri"
    private const val KEY_TRIGGER_KEY = "trigger_key_code"
    private const val KEY_STOCK_PKG = "stock_launcher_pkg"
    private const val KEY_CRASH_COUNT = "crash_count"
    private const val KEY_CRASH_TIME = "crash_time"
    private const val KEY_CRASH_NOTICE = "crash_notice"
    private const val KEY_LOW_STORAGE_MB = "low_storage_mb"
    private const val KEY_WIFI_SYNC = "wifi_sync_enabled"

    fun init(context: Context) {
        if (!::sp.isInitialized) {
            sp = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        }
    }

    private fun readList(key: String): MutableList<String> {
        val raw = sp.getString(key, "").orEmpty()
        if (raw.isBlank()) return mutableListOf()
        return raw.split("|").filter { it.isNotBlank() }.toMutableList()
    }

    private fun writeList(key: String, list: List<String>) {
        sp.edit().putString(key, list.distinct().joinToString("|")).apply()
    }

    var favorites: MutableList<String>
        get() = readList(KEY_FAVORITES)
        set(value) = writeList(KEY_FAVORITES, value)

    var hidden: MutableSet<String>
        get() = readList(KEY_HIDDEN).toMutableSet()
        set(value) = writeList(KEY_HIDDEN, value.toList())

    var recent: MutableList<String>
        get() = readList(KEY_RECENT)
        set(value) = writeList(KEY_RECENT, value.take(12))

    var customOrder: MutableList<String>
        get() = readList(KEY_ORDER)
        set(value) = writeList(KEY_ORDER, value)

    var isLiteMode: Boolean
        get() = sp.getBoolean(KEY_LITE_MODE, false)
        set(value) = sp.edit().putBoolean(KEY_LITE_MODE, value).apply()

    var overlaysEnabled: Boolean
        get() = sp.getBoolean(KEY_OVERLAYS, false)
        set(value) = sp.edit().putBoolean(KEY_OVERLAYS, value).apply()

    var localeCode: String
        get() = sp.getString(KEY_LOCALE, "en") ?: "en"
        set(value) = sp.edit().putString(KEY_LOCALE, value).apply()

    var wallpaperUri: String?
        get() = sp.getString(KEY_WALLPAPER, null)
        set(value) = sp.edit().putString(KEY_WALLPAPER, value).apply()

    var sidePanelKeyCode: Int
        get() = sp.getInt(KEY_TRIGGER_KEY, KeyEvent.KEYCODE_MENU)
        set(value) = sp.edit().putInt(KEY_TRIGGER_KEY, value).apply()

    var stockLauncherPackage: String
        get() = sp.getString(KEY_STOCK_PKG, "") ?: ""
        set(value) = sp.edit().putString(KEY_STOCK_PKG, value).apply()

    var crashCount: Int
        get() = sp.getInt(KEY_CRASH_COUNT, 0)
        set(value) = sp.edit().putInt(KEY_CRASH_COUNT, value).apply()

    var lastCrashTimeMs: Long
        get() = sp.getLong(KEY_CRASH_TIME, 0L)
        set(value) = sp.edit().putLong(KEY_CRASH_TIME, value).apply()

    var showCrashNotice: Boolean
        get() = sp.getBoolean(KEY_CRASH_NOTICE, false)
        set(value) = sp.edit().putBoolean(KEY_CRASH_NOTICE, value).apply()

    var lowStorageThresholdMb: Long
        get() = sp.getLong(KEY_LOW_STORAGE_MB, 500L)
        set(value) = sp.edit().putLong(KEY_LOW_STORAGE_MB, value).apply()

    var wifiSyncEnabled: Boolean
        get() = sp.getBoolean(KEY_WIFI_SYNC, true)
        set(value) = sp.edit().putBoolean(KEY_WIFI_SYNC, value).apply()

    fun pushRecent(pkg: String) {
        val list = recent
        list.remove(pkg)
        list.add(0, pkg)
        recent = list
    }

    fun toggleFavorite(pkg: String): Boolean {
        val list = favorites
        val added = if (list.contains(pkg)) {
            list.remove(pkg)
            false
        } else {
            list.add(pkg)
            true
        }
        favorites = list
        return added
    }

    fun moveApp(pkg: String, delta: Int, currentList: List<String>) {
        val order = currentList.toMutableList()
        val idx = order.indexOf(pkg)
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, order.lastIndex)
        if (idx == target) return
        order.removeAt(idx)
        order.add(target, pkg)
        customOrder = order
        if (favorites.contains(pkg)) {
            val fav = favorites.filter { it != pkg }.toMutableList()
            val favIdx = favorites.indexOf(pkg)
            val favTarget = (favIdx + delta).coerceIn(0, fav.size)
            fav.add(favTarget, pkg)
            favorites = fav
        }
    }

    fun triggerKeyLabel(): String = when (sidePanelKeyCode) {
        KeyEvent.KEYCODE_MENU -> "Menu"
        KeyEvent.KEYCODE_INFO -> "Info"
        KeyEvent.KEYCODE_PROG_YELLOW -> "Yellow"
        KeyEvent.KEYCODE_BOOKMARK -> "Bookmark"
        KeyEvent.KEYCODE_SETTINGS -> "Settings"
        else -> KeyEvent.keyCodeToString(sidePanelKeyCode).removePrefix("KEYCODE_")
    }
}
