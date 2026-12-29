package com.glasshome.tv

import android.graphics.drawable.Drawable
import java.io.File

data class TvAppItem(
    val packageName: String,
    val label: String,
    val banner: Drawable?,
    val icon: Drawable,
    val isLeanback: Boolean,
    val isFavorite: Boolean
)

data class InputSourceItem(
    val id: String,
    val label: String,
    val typeName: String,
    val isPassthrough: Boolean,
    val connected: Boolean
)

data class BrowserFile(
    val file: File,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val mimeCategory: FileCategory
)

enum class FileCategory { FOLDER, VIDEO, APK, OTHER }

data class CleanableFile(
    val file: File,
    val reason: String,
    val sizeBytes: Long,
    var selected: Boolean = false
)
