package com.glasshome.tv

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast

object SettingsDialog {

    fun show(
        context: Context,
        repo: AppRepository,
        onModeOrLocaleChanged: () -> Unit,
        onPickWallpaper: () -> Unit,
        onUnhideAll: () -> Unit,
        onAppsChanged: () -> Unit
    ) {
        val modeLabel = context.getString(
            if (Prefs.isLiteMode) R.string.settings_mode_lite else R.string.settings_mode_glass
        )
        val overlayLabel = context.getString(
            R.string.settings_overlays_toggle,
            context.getString(if (Prefs.overlaysEnabled) R.string.on else R.string.off)
        )
        val keyLabel = context.getString(R.string.settings_trigger_key, Prefs.triggerKeyLabel())
        val syncState = context.getString(if (Prefs.wifiSyncEnabled) R.string.on else R.string.off)
        val syncUrl = WallpaperSyncServer.getServerUrl(context)
        val syncLabel = context.getString(R.string.settings_wifi_sync, syncState, syncUrl)

        val options = arrayOf(
            modeLabel,
            context.getString(R.string.settings_language),
            keyLabel,
            overlayLabel,
            syncLabel,
            context.getString(R.string.settings_manage_apps),
            context.getString(R.string.settings_pick_wallpaper),
            context.getString(R.string.action_unhide_all),
            context.getString(R.string.settings_open_android),
            context.getString(R.string.settings_return_stock)
        )

        AlertDialog.Builder(context, R.style.Theme_GlassDialog)
            .setTitle(R.string.settings_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        Prefs.isLiteMode = !Prefs.isLiteMode
                        onModeOrLocaleChanged()
                    }
                    1 -> {
                        Prefs.localeCode = if (Prefs.localeCode == "bn") "en" else "bn"
                        onModeOrLocaleChanged()
                    }
                    2 -> pickTriggerKey(context)
                    3 -> {
                        Prefs.overlaysEnabled = !Prefs.overlaysEnabled
                        Toast.makeText(
                            context,
                            if (Prefs.overlaysEnabled) "250ms glass fade ON" else "250ms glass fade OFF",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    4 -> {
                        Prefs.wifiSyncEnabled = !Prefs.wifiSyncEnabled
                        if (Prefs.wifiSyncEnabled) {
                            WallpaperSyncServer.start(context)
                            Toast.makeText(
                                context,
                                context.getString(R.string.wifi_sync_enabled_toast, WallpaperSyncServer.getServerUrl(context)),
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            WallpaperSyncServer.stop()
                            Toast.makeText(context, R.string.wifi_sync_disabled_toast, Toast.LENGTH_SHORT).show()
                        }
                    }
                    5 -> openManageAppsDialog(context, repo, onAppsChanged)
                    6 -> onPickWallpaper()
                    7 -> onUnhideAll()
                    8 -> {
                        val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try { context.startActivity(intent) } catch (_: Exception) {}
                    }
                    9 -> returnToOriginalLauncher(context, repo)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun openManageAppsDialog(
        context: Context,
        repo: AppRepository,
        onAppsChanged: () -> Unit
    ) {
        val installed = repo.loadAllInstalledIncludingHidden()
        if (installed.isEmpty()) {
            Toast.makeText(context, "No apps found", Toast.LENGTH_SHORT).show()
            return
        }
        val hiddenNow = Prefs.hidden
        val labels = installed.map { it.label }.toTypedArray()
        val checked = BooleanArray(installed.size) { i -> !hiddenNow.contains(installed[i].packageName) }

        AlertDialog.Builder(context, R.style.Theme_GlassDialog)
            .setTitle(R.string.manage_apps_title)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(R.string.action_save) { _, _ ->
                val nextHidden = mutableSetOf<String>()
                installed.forEachIndexed { idx, app ->
                    if (!checked[idx]) nextHidden.add(app.packageName)
                }
                Prefs.hidden = nextHidden
                onAppsChanged()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun pickTriggerKey(context: Context) {
        val keys = arrayOf(
            "Menu" to KeyEvent.KEYCODE_MENU,
            "Info" to KeyEvent.KEYCODE_INFO,
            "Yellow" to KeyEvent.KEYCODE_PROG_YELLOW,
            "Bookmark" to KeyEvent.KEYCODE_BOOKMARK
        )
        AlertDialog.Builder(context, R.style.Theme_GlassDialog)
            .setTitle("Hold Button for Quick Panel")
            .setItems(keys.map { it.first }.toTypedArray()) { _, i ->
                Prefs.sidePanelKeyCode = keys[i].second
                Toast.makeText(context, "Hold ${keys[i].first} to open panel", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun returnToOriginalLauncher(context: Context, repo: AppRepository) {
        HomeSwitchState.allowStockUntilNextAppOrHome = true
        val stockPkg = repo.findStockHomePackage()
        if (stockPkg.isNotBlank()) {
            val launch = context.packageManager.getLaunchIntentForPackage(stockPkg)
                ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(stockPkg)
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(launch)
                return
            } catch (_: Exception) {}
        }
        // Fallback: open Android Home App selector in Settings
        val fallback = Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(fallback) } catch (_: Exception) {
            Toast.makeText(context, "Run ADB undo command to restore stock launcher.", Toast.LENGTH_LONG).show()
        }
    }
}
