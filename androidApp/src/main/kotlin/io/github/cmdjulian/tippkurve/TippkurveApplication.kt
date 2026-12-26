package io.github.cmdjulian.tippkurve

import android.app.Application
import io.github.cmdjulian.tippkurve.reminder.initReminders

class TippkurveApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initReminders(this)
    }
}
