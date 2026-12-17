package com.sft.sf2toolbox

import android.app.Application

class SftApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
    }

    companion object {
        lateinit var instance: SftApp
            private set
    }
}
