package com.glasshome.tv

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button

class SidePanelOverlay(private val context: Context) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: View? = null

    fun isShowing(): Boolean = root != null

    fun toggle() {
        if (isShowing()) dismiss() else show()
    }

    fun show() {
        if (isShowing()) return
        if (!Settings.canDrawOverlays(context)) {
            openTab("home")
            return
        }
        val themed = LocaleHelper.wrap(context)
        val view = LayoutInflater.from(themed).inflate(R.layout.view_side_panel, null)
        view.setBackgroundResource(
            if (Prefs.isLiteMode) R.drawable.bg_lite_panel else R.drawable.bg_glass_panel
        )

        view.findViewById<Button>(R.id.spHome).setOnClickListener { openTab("home"); dismiss() }
        view.findViewById<Button>(R.id.spApps).setOnClickListener { openTab("apps"); dismiss() }
        view.findViewById<Button>(R.id.spRecent).setOnClickListener { openTab("recent"); dismiss() }
        view.findViewById<Button>(R.id.spInputs).setOnClickListener { openTab("inputs"); dismiss() }
        view.findViewById<Button>(R.id.spCleaner).setOnClickListener { openTab("cleaner"); dismiss() }
        view.findViewById<Button>(R.id.spSettings).setOnClickListener { openTab("settings"); dismiss() }

        view.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                dismiss()
                true
            } else {
                false
            }
        }

        val widthPx = (290 * context.resources.displayMetrics.density).toInt()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END
        }

        try {
            wm.addView(view, lp)
            root = view
            view.alpha = 0f
            view.translationX = 48f
            view.animate().alpha(1f).translationX(0f).setDuration(180L).start()
            view.findViewById<Button>(R.id.spHome).requestFocus()
        } catch (_: Exception) {
            root = null
        }
    }

    fun dismiss() {
        root?.let { v ->
            try { wm.removeView(v) } catch (_: Exception) {}
            root = null
        }
    }

    private fun openTab(tab: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("open_tab", tab)
        }
        context.startActivity(intent)
    }
}
