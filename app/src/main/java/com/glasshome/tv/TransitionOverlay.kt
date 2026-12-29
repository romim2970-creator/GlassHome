package com.glasshome.tv

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager

class TransitionOverlay(private val context: Context) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null

    fun flash() {
        if (Prefs.isLiteMode || !Prefs.overlaysEnabled) return
        if (!Settings.canDrawOverlays(context)) return

        handler.post {
            try {
                if (view == null) {
                    val v = View(context).apply {
                        setBackgroundColor(Color.argb(44, 215, 228, 245))
                        alpha = 0f
                    }
                    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    } else {
                        @Suppress("DEPRECATION")
                        WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY
                    }
                    val lp = WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT
                    )
                    wm.addView(v, lp)
                    view = v
                }
                view?.let { v ->
                    v.animate().cancel()
                    v.alpha = 0.85f
                    v.animate()
                        .alpha(0f)
                        .setDuration(250L)
                        .withEndAction { removeQuietly() }
                        .start()
                }
            } catch (_: Exception) {
                removeQuietly()
            }
        }
    }

    fun removeQuietly() {
        view?.let {
            try { wm.removeView(it) } catch (_: Exception) {}
            view = null
        }
    }
}
