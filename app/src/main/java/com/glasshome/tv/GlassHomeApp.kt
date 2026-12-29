package com.glasshome.tv

import android.app.Application

class GlassHomeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        CrashGuard.install(this)
    }
}
