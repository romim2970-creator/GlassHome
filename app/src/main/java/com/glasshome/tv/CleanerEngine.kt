package com.glasshome.tv

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.view.inputmethod.InputMethodManager
import java.io.File
import java.util.Locale

data class BgCleanReport(
    val stoppedCount: Int,
    val ramBeforeBytes: Long,
    val ramAfterBytes: Long
)

class CleanerEngine(private val context: Context) {

    private val protectedPrefixes = listOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.tv.settings",
        "com.android.providers",
        "com.google.android.inputmethod",
        "com.android.inputmethod",
        "com.mediatek.tvinput",
        "com.realtek.tv",
        "com.droidlogic"
    )

    fun readRam(): Pair<Long, Long> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return Pair(info.availMem, info.totalMem)
    }

    fun freeStorageBytes(): Long {
        val stat = StatFs(Environment.getDataDirectory().path)
        return stat.availableBytes
    }

    fun totalStorageBytes(): Long {
        val stat = StatFs(Environment.getDataDirectory().path)
        return stat.totalBytes
    }

    fun stopBackgroundApps(): BgCleanReport {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val before = readRam().first

        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val activeImePkgs = imm?.enabledInputMethodList?.map { it.packageName }?.toSet().orEmpty()
        val stockHome = AppRepository(context).findStockHomePackage()

        val installed = context.packageManager.getInstalledPackages(0)
        var stopped = 0

        for (pkgInfo in installed) {
            val pkg = pkgInfo.packageName
            if (pkg == context.packageName) continue
            if (pkg == stockHome) continue
            if (activeImePkgs.contains(pkg)) continue
            if (protectedPrefixes.any { pkg == it || pkg.startsWith("$it.") }) continue

            try {
                am.killBackgroundProcesses(pkg)
                stopped++
            } catch (_: Exception) {
            }
        }

        // Allow OS to reclaim memory before measuring again
        try { Thread.sleep(250L) } catch (_: Exception) {}
        val after = readRam().first
        return BgCleanReport(stopped, before, after)
    }

    fun scanCleanableFiles(maxResults: Int = 80): List<CleanableFile> {
        val found = mutableListOf<CleanableFile>()
        val root = Environment.getExternalStorageDirectory()
        val largeThreshold = 50L * 1024L * 1024L // 50 MB

        fun walk(dir: File, depth: Int) {
            if (depth > 4 || found.size >= maxResults) return
            val children = dir.listFiles() ?: return
            for (f in children) {
                if (found.size >= maxResults) return
                if (f.name.startsWith(".")) continue
                if (f.isDirectory) {
                    walk(f, depth + 1)
                } else {
                    val ext = f.extension.lowercase()
                    val size = f.length()
                    when {
                        ext == "apk" -> found.add(CleanableFile(f, "APK installer", size))
                        ext == "tmp" || ext == "log" || ext == "temp" || ext == "bak" ->
                            found.add(CleanableFile(f, "Temp file", size))
                        size >= largeThreshold ->
                            found.add(CleanableFile(f, "Large file (50MB+)", size))
                    }
                }
            }
        }

        walk(root, 0)
        return found.sortedByDescending { it.sizeBytes }
    }

    fun deleteFiles(items: List<CleanableFile>): Int {
        var deleted = 0
        for (item in items) {
            if (item.file.exists() && item.file.delete()) {
                deleted++
            }
        }
        return deleted
    }

    fun formatBytes(bytes: Long): String {
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.0f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
