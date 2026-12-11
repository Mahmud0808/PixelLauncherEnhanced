package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.animation.AnimatorSet
import android.content.Context
import android.os.Build
import android.view.SurfaceControl
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DISABLE_APP_LAUNCH_BLUR
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import java.util.Collections
import java.util.WeakHashMap

class AppLaunchBlur(context: Context) : ModPack(context) {

    private var mDisableAppLaunchBlur = false
    private var inNormalDepthBlur = false
    private val blurLayerBuilders: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())
    private val blurLayerSurfaces: MutableSet<SurfaceControl> = Collections.newSetFromMap(WeakHashMap())

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            mDisableAppLaunchBlur = getBoolean(DISABLE_APP_LAUNCH_BLUR, false)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        findClass("com.android.launcher3.QuickstepTransitionManager", suppressError = true)
            .hookMethod("getBackgroundAnimator")
            .suppressError()
            .runBefore { param ->
                if (mDisableAppLaunchBlur) {
                    param.result = AnimatorSet()
                }
            }

        val baseDepthControllerClass = findClass(
            "com.android.quickstep.util.BaseDepthController",
            "com.android.quickstep.util.BaseDepthControllerImpl",
            suppressError = true
        )

        baseDepthControllerClass
            .hookMethod("applyDepthAndBlur")
            .suppressError()
            .runBefore { param ->
                if (!mDisableAppLaunchBlur) return@runBefore
                val stateName = param.thisObject
                    .getFieldSilently("mLauncher")
                    ?.callMethodSilently("getStateManager")
                    ?.callMethodSilently("getState")
                    ?.toString()
                if (stateName.equals("Normal", ignoreCase = true)) {
                    inNormalDepthBlur = true
                }
            }
            .runAfter {
                inNormalDepthBlur = false
            }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SurfaceControl.Builder::class.java
                .hookMethod("setName")
                .parameters(String::class.java)
                .suppressError()
                .runAfter { param ->
                    if (param.args.getOrNull(0) == "Blur layer") {
                        blurLayerBuilders.add(param.thisObject)
                    }
                }

            SurfaceControl.Builder::class.java
                .hookMethod("build")
                .suppressError()
                .runAfter { param ->
                    if (param.thisObject in blurLayerBuilders) {
                        (param.result as? SurfaceControl)?.let { blurLayerSurfaces.add(it) }
                    }
                }

            SurfaceControl.Transaction::class.java
                .hookMethod("setBackgroundBlurRadius")
                .parameters(SurfaceControl::class.java, Int::class.javaPrimitiveType!!)
                .suppressError()
                .runBefore { param ->
                    if (!mDisableAppLaunchBlur) return@runBefore
                    val surface = param.args.getOrNull(0) as? SurfaceControl
                    if (inNormalDepthBlur || (surface != null && surface in blurLayerSurfaces)) {
                        param.args[1] = 0
                    }
                }
        }
    }
}
