package io.github.deluf.c1tydash

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import io.github.deluf.c1tydash.led.LedController

class DashApp : Application() {
    lateinit var settings: AppSettings
        private set
    lateinit var leds: LedController
        private set

    override fun onCreate() {
        super.onCreate()
        settings = AppSettings(this)
        leds = LedController(this)
    }
}

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var startOnBoot: Boolean
        get() = prefs.getBoolean("start_on_boot", false)
        set(value) = prefs.edit { putBoolean("start_on_boot", value) }
}
