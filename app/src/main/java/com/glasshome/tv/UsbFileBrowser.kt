package com.glasshome.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

class UsbFileBrowser(private val context: Context) {

    private val videoExts = setOf("mp4", "mkv", "avi", "mov", "webm", "ts", "flv", "wmv", "3gp")

    fun listMountedRoots(): List<BrowserFile> {
        val roots = linkedMapOf<String, File>()

        // Internal shared storage
        val internal = Environment.getExternalStorageDirectory()
        if (internal.exists() && internal.canRead()) {
            roots[internal.absolutePath] = internal
        }

        // Standard Android TV USB mount points
        listOf("/storage", "/mnt/media_rw", "/mnt/usb").forEach { basePath ->
            val base = File(basePath)
            base.listFiles()?.forEach { child ->
                if (child.isDirectory &&
                    child.canRead() &&
                    child.name != "emulated" &&
                    child.name != "self"
                ) {
                    roots[child.absolutePath] = child
                }
            }
        }

        return roots.values.map { f ->
            val display = if (f.absolutePath == internal.absolutePath) "Internal Storage" else "USB: ${f.name}"
            BrowserFile(f, display, true, 0L, FileCategory.FOLDER)
        }
    }

    fun listDirectory(dir: File): List<BrowserFile> {
        val files = dir.listFiles() ?: return emptyList()
        return files
            .filter { !it.name.startsWith(".") }
            .map { f ->
                val ext = f.extension.lowercase()
                val cat = when {
                    f.isDirectory -> FileCategory.FOLDER
                    ext == "apk" -> FileCategory.APK
                    videoExts.contains(ext) -> FileCategory.VIDEO
                    else -> FileCategory.OTHER
                }
                BrowserFile(f, f.name, f.isDirectory, if (f.isDirectory) 0L else f.length(), cat)
            }
            .sortedWith(compareBy<BrowserFile>({ !it.isDirectory }, { it.name.lowercase() }))
    }

    fun openVideo(file: File): Boolean {
        val uri = toContentUri(file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            context.startActivity(Intent.createChooser(intent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun installApk(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val allowIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            Toast.makeText(context, "Allow Install Unknown Apps, then tap the APK again.", Toast.LENGTH_LONG).show()
            try { context.startActivity(allowIntent) } catch (_: Exception) {}
            return
        }

        val uri = toContentUri(file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Could not launch APK installer.", Toast.LENGTH_SHORT).show()
        }
    }

    fun openGeneric(file: File) {
        val uri = toContentUri(file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "*/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "No app available to open ${file.name}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toContentUri(file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}
