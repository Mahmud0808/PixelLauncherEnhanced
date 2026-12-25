package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.SystemClock
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently

class ExternalDisplayFix(context: Context) : ModPack(context) {

    override fun updatePrefs(vararg key: String) = Unit

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val factoryClass = findClass(
            "com.android.launcher3.dagger.PerDisplayScopedProviderModule_ProvidePerDisplayComponentFactory",
            suppressError = true
        ) ?: return

        factoryClass
            .hookMethod("providePerDisplayComponent")
            .suppressError()
            .runBefore { param ->
                val displayId = param.args.firstOrNull { it is Int } as? Int ?: return@runBefore
                val repository = param.args.firstOrNull { it != null && it !is Int } ?: return@runBefore
                waitForDisplay(displayId, repository)
            }

        factoryClass.declaredMethods
            .filter { it.name == "get" }
            .forEach { runCatching { ModuleRuntime.module.deoptimize(it) } }
    }

    private fun waitForDisplay(displayId: Int, repository: Any) {
        if (repository.callMethodSilently("get", displayId) != null) return

        val displayManager = mContext.getSystemService(DisplayManager::class.java) ?: return
        val startedAt = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() - startedAt < TIMEOUT_MS) {
            if (displayManager.getDisplay(displayId) == null) {
                log(this, "Display $displayId disconnected")
                return
            }
            SystemClock.sleep(POLL_MS)
            if (repository.callMethodSilently("get", displayId) != null) {
                log(this, "Display $displayId ready after ${SystemClock.uptimeMillis() - startedAt} ms")
                return
            }
        }
        log(this, "Display $displayId not ready after $TIMEOUT_MS ms")
    }

    private companion object {
        const val TIMEOUT_MS = 500L
        const val POLL_MS = 10L
    }
}
