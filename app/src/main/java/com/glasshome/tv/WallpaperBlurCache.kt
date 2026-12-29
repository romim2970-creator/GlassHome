package com.glasshome.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

object WallpaperBlurCache {
    private const val CACHE_FILE = "wallpaper_blur_cache.png"
    private const val BLUR_WIDTH = 160
    private const val BLUR_HEIGHT = 90
    private var memoryBlurred: Bitmap? = null
    private var memoryOriginal: Bitmap? = null

    fun getOriginal(context: Context): Bitmap {
        memoryOriginal?.let { if (!it.isRecycled) return it }
        val customUri = Prefs.wallpaperUri
        val loaded = if (!customUri.isNullOrBlank()) {
            loadScaledFromUri(context, Uri.parse(customUri), 1920, 1080)
        } else {
            val bundledOpts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            BitmapFactory.decodeResource(context.resources, R.drawable.wallpaper_default, bundledOpts)
        }
        val result = loaded ?: createCalmGradientWallpaper(1280, 720)
        memoryOriginal = result
        return result
    }

    fun getBlurred(context: Context): Bitmap {
        memoryBlurred?.let { if (!it.isRecycled) return it }
        val cacheFile = File(context.cacheDir, CACHE_FILE)
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            BitmapFactory.decodeFile(cacheFile.absolutePath)?.let {
                memoryBlurred = it
                return it
            }
        }
        val source = getOriginal(context)
        val tiny = Bitmap.createScaledBitmap(source, BLUR_WIDTH, BLUR_HEIGHT, true)
        val blurred = stackBlur(tiny, 6)
        if (tiny != blurred && !tiny.isRecycled) tiny.recycle()

        try {
            FileOutputStream(cacheFile).use { out ->
                blurred.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
        } catch (_: Exception) {
        }
        memoryBlurred = blurred
        return blurred
    }

    fun invalidate(context: Context) {
        memoryOriginal?.let { if (!it.isRecycled) it.recycle() }
        memoryBlurred?.let { if (!it.isRecycled) it.recycle() }
        memoryOriginal = null
        memoryBlurred = null
        File(context.cacheDir, CACHE_FILE).delete()
    }

    private fun loadScaledFromUri(context: Context, uri: Uri, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while ((bounds.outWidth / sample) > reqW * 2 || (bounds.outHeight / sample) > reqH * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun createCalmGradientWallpaper(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = Paint().apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFF101927.toInt(), 0xFF182436.toInt(), 0xFF0B0E14.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        return bmp
    }

    // Fast lightweight box-blur passes on a 160x90 bitmap (< 5ms on ATBR1)
    private fun stackBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val temp = IntArray(w * h)

        repeat(2) {
            // Horizontal pass
            for (y in 0 until h) {
                var rSum = 0; var gSum = 0; var bSum = 0; var count = 0
                val row = y * w
                for (x in 0 until w) {
                    val c = pixels[row + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                    count++
                    if (x >= radius * 2 + 1) {
                        val old = pixels[row + x - (radius * 2 + 1)]
                        rSum -= (old shr 16) and 0xFF
                        gSum -= (old shr 8) and 0xFF
                        bSum -= old and 0xFF
                        count--
                    }
                    val targetX = (x - radius).coerceAtLeast(0)
                    temp[row + targetX] = (0xFF shl 24) or
                        ((rSum / count) shl 16) or
                        ((gSum / count) shl 8) or
                        (bSum / count)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var rSum = 0; var gSum = 0; var bSum = 0; var count = 0
                for (y in 0 until h) {
                    val c = temp[y * w + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                    count++
                    if (y >= radius * 2 + 1) {
                        val old = temp[(y - (radius * 2 + 1)) * w + x]
                        rSum -= (old shr 16) and 0xFF
                        gSum -= (old shr 8) and 0xFF
                        bSum -= old and 0xFF
                        count--
                    }
                    val targetY = (y - radius).coerceAtLeast(0)
                    pixels[targetY * w + x] = (0xFF shl 24) or
                        ((rSum / count) shl 16) or
                        ((gSum / count) shl 8) or
                        (bSum / count)
                }
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }
}
