package com.glasshome.tv

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

object HomeSwitchState {
    @Volatile var allowStockUntilNextAppOrHome: Boolean = false
    @Volatile var lastHomePressMs: Long = 0L
    @Volatile var lastStockBounceMs: Long = 0L
}

class HomeGuardAccessibilityService : AccessibilityService() {

    private lateinit var transitionOverlay: TransitionOverlay
    private lateinit var sidePanelOverlay: SidePanelOverlay
    private val handler = Handler(Looper.getMainLooper())
    private var lastPackage: String = ""
    private var longPressFired = false
    private var holdRunnable: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        Prefs.init(this)
        transitionOverlay = TransitionOverlay(this)
        sidePanelOverlay = SidePanelOverlay(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "android" || pkg == "com.android.systemui") return

        val stockPkg = Prefs.stockLauncherPackage
        val now = android.os.SystemClock.elapsedRealtime()

        if (stockPkg.isNotBlank() && pkg == stockPkg) {
            // Double-press Home lets the user stay peacefully in their original stock launcher
            if (HomeSwitchState.allowStockUntilNextAppOrHome) {
                lastPackage = pkg
                return
            }
            if (now - HomeSwitchState.lastStockBounceMs in 1..900L) {
                HomeSwitchState.allowStockUntilNextAppOrHome = true
                HomeSwitchState.lastStockBounceMs = 0L
                lastPackage = pkg
                return
            }
            HomeSwitchState.lastStockBounceMs = now
            val backHome = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(backHome)
            return
        }

        // Opening any regular app clears the temporary stock-launcher bypass so next 1x Home opens GlassHome
        if (pkg != stockPkg && pkg != lastPackage) {
            HomeSwitchState.allowStockUntilNextAppOrHome = false
            lastPackage = pkg
            if (Prefs.overlaysEnabled && !Prefs.isLiteMode) {
                transitionOverlay.flash()
            }
        }
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        // Never block standard TV remote navigation or Back
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_BACK -> return false
        }
        if (event.keyCode == Prefs.sidePanelKeyCode) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                longPressFired = false
                holdRunnable?.let { handler.removeCallbacks(it) }
                holdRunnable = Runnable {
                    longPressFired = true
                    sidePanelOverlay.toggle()
                }
                handler.postDelayed(holdRunnable!!, 550L)
                return false
            }
            if (event.action == KeyEvent.ACTION_UP) {
                holdRunnable?.let { handler.removeCallbacks(it) }
                holdRunnable = null
                if (longPressFired) {
                    longPressFired = false
                    return true
                }
            }
        }
        return false
    }

    override fun onInterrupt() {
        if (::sidePanelOverlay.isInitialized) sidePanelOverlay.dismiss()
        if (::transitionOverlay.isInitialized) transitionOverlay.removeQuietly()
    }

    override fun onDestroy() {
        onInterrupt()
        super.onDestroy()
    }
}
