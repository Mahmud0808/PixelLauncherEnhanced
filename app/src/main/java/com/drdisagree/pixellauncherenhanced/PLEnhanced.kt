package com.drdisagree.pixellauncherenhanced

import android.app.Application
import android.content.Context
import com.drdisagree.pixellauncherenhanced.data.iconpack.CustomIconStore
import com.drdisagree.pixellauncherenhanced.data.module.ModuleServiceManager
import com.drdisagree.pixellauncherenhanced.data.prefs.RemotePrefsSync
import com.drdisagree.pixellauncherenhanced.utils.UpdateManager
import com.google.android.material.color.DynamicColors

class PLEnhanced : Application() {

    companion object {
        private lateinit var instance: PLEnhanced

        val appContext: Context
            get() = instance
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        instance = this
    }

    override fun onCreate() {
        super.onCreate()
        Thread { CustomIconStore.migrate(this) }.start()
        RemotePrefsSync.startNotifying(this)
        ModuleServiceManager.start()
        DynamicColors.applyToActivitiesIfAvailable(this)
        UpdateManager.schedule(this)
        UpdateManager.cleanup(this)
    }
}