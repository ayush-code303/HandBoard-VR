package com.handboardvr.app

import android.app.Application
import com.handboardvr.app.core.Prefs
import com.handboardvr.app.core.ThermalGuardian

class HandBoardApp : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var thermalGuardian: ThermalGuardian
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        thermalGuardian = ThermalGuardian(this)
        thermalGuardian.start()
    }

    override fun onTerminate() {
        thermalGuardian.stop()
        super.onTerminate()
    }

    companion object {
        lateinit var instance: HandBoardApp
            private set
    }
}
