package com.flightylite.app

import android.app.Application
import com.flightylite.app.fcm.NotificationHelper

class FlightyLiteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannel(this)
    }
}
