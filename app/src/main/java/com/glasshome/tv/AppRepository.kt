package com.glasshome.tv

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings

class AppRepository(private val context: Context) {

    fun loadAllApps(): List<TvAppItem> = loadApps(includeHidden = false)

    fun loadAllInstalledIncludingHidden(): List<TvAppItem> = loadApps(includeHidden = true)

    private fun loadApps(includeHidden: Boolean): List<TvAppItem> {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val hiddenSet = if (includeHidden) emptySet() else Prefs.hidden
        val favSet = Prefs.favorites.toSet()

        val found = linkedMapOf<String, TvAppItem>()

        // 1. Leanback TV apps first
        val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        for (ri in pm.queryIntentActivities(leanbackIntent, 0)) {
            val pkg = ri.activityInfo.packageName
            if (pkg == selfPkg || hiddenSet.contains(pkg) || found.containsKey(pkg)) continue
            val banner = ri.activityInfo.loadBanner(pm) ?: ri.activityInfo.applicationInfo.loadBanner(pm)
            val icon = ri.loadIcon(pm)
            found[pkg] = TvAppItem(
                packageName = pkg,
                label = ri.loadLabel(pm).toString(),
                banner = banner,
                icon = icon,
                isLeanback = true,
                isFavorite = favSet.contains(pkg)
            )
        }

        // 2. Standard & sideloaded Android apps
        val stdIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        for (ri in pm.queryIntentActivities(stdIntent, 0)) {
            val pkg = ri.activityInfo.packageName
            if (pkg == selfPkg || hiddenSet.contains(pkg) || found.containsKey(pkg)) continue
            found[pkg] = TvAppItem(
                packageName = pkg,
                label = ri.loadLabel(pm).toString(),
                banner = null,
                icon = ri.loadIcon(pm),
                isLeanback = false,
                isFavorite = favSet.contains(pkg)
            )
        }

        val order = Prefs.customOrder
        return found.values.sortedWith(compareBy<TvAppItem> {
            val idx = order.indexOf(it.packageName)
            if (idx >= 0) idx else Int.MAX_VALUE
        }.thenBy { it.label.lowercase() })
    }

    fun getFavorites(all: List<TvAppItem>): List<TvAppItem> {
        val byPkg = all.associateBy { it.packageName }
        return Prefs.favorites.mapNotNull { byPkg[it] }
    }

    fun getRecent(all: List<TvAppItem>): List<TvAppItem> {
        val byPkg = all.associateBy { it.packageName }
        return Prefs.recent.mapNotNull { byPkg[it] }
    }

    fun launchApp(pkg: String): Boolean {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
            ?: pm.getLaunchIntentForPackage(pkg)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            Prefs.pushRecent(pkg)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openAppInfo(pkg: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$pkg")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { context.startActivity(intent) } catch (_: Exception) {}
    }

    fun uninstallApp(pkg: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$pkg")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { context.startActivity(intent) } catch (_: Exception) {}
    }

    fun findStockHomePackage(): String {
        val saved = Prefs.stockLauncherPackage
        if (saved.isNotBlank() && saved != context.packageName) return saved
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val matches = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        val other = matches.firstOrNull {
            it.activityInfo.packageName != context.packageName &&
                it.activityInfo.packageName != "android"
        }?.activityInfo?.packageName.orEmpty()
        if (other.isNotBlank()) Prefs.stockLauncherPackage = other
        return other
    }
}
