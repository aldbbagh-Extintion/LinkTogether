package com.nj.linktogether

import android.app.Application
import com.nj.linktogether.core.Notif

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Notif.createChannels(this)
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
