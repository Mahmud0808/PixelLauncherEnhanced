package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.content.Context
import android.graphics.Canvas
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DISABLE_UNLOCK_RIPPLE
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs

class SystemUIUnlockRipple(context: Context) : ModPack(context) {

    private var disableUnlockRipple = false

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            disableUnlockRipple = getBoolean(DISABLE_UNLOCK_RIPPLE, false)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val controllerClass = findClass(
            "com.android.systemui.biometrics.AuthRippleController",
            suppressError = true
        )

        controllerClass
            .hookMethod("showUnlockedRipple", "access\$showUnlockRippleInternal")
            .suppressError()
            .runBefore { param ->
                if (disableUnlockRipple) {
                    param.result = null
                }
            }

        val rippleViewClass = findClass(
            "com.android.systemui.biometrics.AuthRippleView",
            suppressError = true
        )

        rippleViewClass
            .hookMethod("startUnlockedRipple")
            .suppressError()
            .runBefore { param ->
                if (!disableUnlockRipple) return@runBefore
                (param.args.getOrNull(0) as? Runnable)?.run()
                param.result = null
            }

        rippleViewClass
            .hookMethod("onDraw")
            .parameters(Canvas::class.java)
            .suppressError()
            .runBefore { param ->
                if (disableUnlockRipple) {
                    param.result = null
                }
            }
    }
}
