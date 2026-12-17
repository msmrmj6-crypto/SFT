package com.sft.sf2toolbox

import android.app.Application

class SftApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        ShizukuHelper.init(this)
    }
}
