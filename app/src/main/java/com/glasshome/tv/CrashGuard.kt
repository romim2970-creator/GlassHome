package com.glasshome.tv

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock

object CrashGuard {
    private const val WINDOW_MS = 30_000L

    fun install(context: Context) {
        val appContext = context.applicationContext
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                Prefs.init(appContext)
                val now = System.currentTimeMillis()
                val withinWindow = (now - Prefs.lastCrashTimeMs) < WINDOW_MS
                val count = if (withinWindow) Prefs.crashCount + 1 else 1
                Prefs.crashCount = count
                Prefs.lastCrashTimeMs = now

                if (count >= 2) {
                    // Enter safe Lite mode with overlays disabled
                    Prefs.isLiteMode = true
                    Prefs.overlaysEnabled = false
                    Prefs.showCrashNotice = true
                    Prefs.crashCount = 0
                }

                val restart = Intent(appContext, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra("safe_restart", count >= 2)
                }
                val pi = PendingIntent.getActivity(
                    appContext,
                    901,
                    restart,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
                val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                am.set(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + 800L,
                    pi
                )
            } catch (_: Throwable) {
                defaultHandler?.uncaughtException(thread, throwable)
            }
            Process.killProcess(Process.myPid())
        }
    }

    fun markHealthyLaunch() {
        Prefs.crashCount = 0
    }
}
