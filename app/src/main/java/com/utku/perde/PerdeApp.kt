package com.utku.perde

import android.app.Application

class PerdeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        HdmiWatcher.start(this)
    }
}
