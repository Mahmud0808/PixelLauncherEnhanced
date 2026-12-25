package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.animation.AnimatorSet
import android.content.Context
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DISABLE_APP_LAUNCH_BLUR
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.liveItems
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getAnyFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import java.util.Collections
import java.util.WeakHashMap

class AppLaunchBlur(context: Context) : ModPack(context) {

    private var mDisableAppLaunchBlur = false
    private val transitionManagers: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())
    private val stateManagers: MutableMap<Any, Any?> = WeakHashMap()

    private fun Any.findStateManager(): Any? {
        if (stateManagers.containsKey(this)) return stateManagers[this]
        val container = getAnyFieldSilently("mLauncher", "mActivity", "mContainer")
        val stateManager = container?.callMethodSilently("getStateManager")
            ?: container?.getFieldSilently("mStateManager")
        stateManagers[this] = stateManager
        return stateManager
    }

    private fun Any.isOverviewOrAllApps(): Boolean {
        val stateManager = findStateManager() ?: return false
        return listOf("mState", "mCurrentStableState").any { field ->
            val name = stateManager.getFieldSilently(field)?.toString().orEmpty()
            name.contains("Overview", ignoreCase = true) || name.contains("AllApps", ignoreCase = true)
        }
    }

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            mDisableAppLaunchBlur = getBoolean(DISABLE_APP_LAUNCH_BLUR, false)
        }
        transitionManagers.liveItems().forEach { applyTransitionManagerState(it) }
    }

    private fun applyTransitionManagerState(manager: Any) {
        val origEnabled = manager.getExtraFieldSilently(ORIG_LAUNCH_BLUR_ENABLED) as? Boolean
            ?: (manager.getFieldSilently("mIsAppLaunchBlurEnabled") as? Boolean)?.also {
                manager.setExtraField(ORIG_LAUNCH_BLUR_ENABLED, it)
            }
        val origMaxBlur = manager.getExtraFieldSilently(ORIG_MAX_BLUR_RADIUS) as? Int
            ?: (manager.getFieldSilently("mMaxBlurRadius") as? Int)?.also {
                manager.setExtraField(ORIG_MAX_BLUR_RADIUS, it)
            }

        if (mDisableAppLaunchBlur) {
            manager.setFieldSilently("mIsAppLaunchBlurEnabled", false)
            manager.setFieldSilently("mMaxBlurRadius", 0)
        } else {
            if (origEnabled != null) manager.setFieldSilently("mIsAppLaunchBlurEnabled", origEnabled)
            if (origMaxBlur != null) manager.setFieldSilently("mMaxBlurRadius", origMaxBlur)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val transitionManagerClass = findClass(
            "com.android.launcher3.QuickstepTransitionManager",
            suppressError = true
        )

        transitionManagerClass
            .hookConstructor()
            .suppressError()
            .runAfter { param ->
                transitionManagers.add(param.thisObject)
                applyTransitionManagerState(param.thisObject)
            }

        transitionManagerClass
            .hookMethod("getBackgroundAnimator")
            .suppressError()
            .runBefore { param ->
                if (mDisableAppLaunchBlur) {
                    param.result = AnimatorSet()
                }
            }

        listOf(
            "com.android.launcher3.statehandlers.DepthController",
            "com.android.quickstep.util.BaseDepthController",
            "com.android.quickstep.util.BaseDepthControllerImpl"
        ).forEach { className ->
            val depthClass = findClass(className, suppressError = true) ?: return@forEach
            depthClass
                .hookMethod("applyDepthAndBlur")
                .suppressError()
                .runBefore { param ->
                    if (!mDisableAppLaunchBlur) return@runBefore
                    if (!param.thisObject.isOverviewOrAllApps()) {
                        val savedRadius = param.thisObject.getFieldSilently("mMaxBlurRadius") as? Int
                        if (savedRadius != null && savedRadius != 0) {
                            param.thisObject.setExtraField(SAVED_DEPTH_MAX_BLUR, savedRadius)
                            param.thisObject.setFieldSilently("mMaxBlurRadius", 0)
                        }
                    }
                }
                .runAfter { param ->
                    val savedRadius = param.thisObject.getExtraFieldSilently(SAVED_DEPTH_MAX_BLUR) as? Int
                    if (savedRadius != null) {
                        param.thisObject.setFieldSilently("mMaxBlurRadius", savedRadius)
                        param.thisObject.setExtraField(SAVED_DEPTH_MAX_BLUR, null)
                    }
                }
        }
    }

    companion object {
        private const val ORIG_LAUNCH_BLUR_ENABLED = "pleOrigLaunchBlurEnabled"
        private const val ORIG_MAX_BLUR_RADIUS = "pleOrigMaxBlurRadius"
        private const val SAVED_DEPTH_MAX_BLUR = "pleSavedDepthMaxBlur"
    }
}
