package net.stellafield.lumintap

import android.app.Application

class LuminTapApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NativeCore.ensureLoaded()
    }
}
