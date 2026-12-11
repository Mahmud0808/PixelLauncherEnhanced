package com.drdisagree.pixellauncherenhanced.xposed.mods

import java.lang.reflect.Array as ReflectArray
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Insets
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FIXED_GESTURE_PILL
import com.drdisagree.pixellauncherenhanced.data.common.Constants.HIDE_GESTURE_PILL
import com.drdisagree.pixellauncherenhanced.data.common.Constants.HIDE_NAVIGATION_SPACE
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.restartLauncher
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.hasMethod
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setField
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap

class TaskbarHandle(context: Context) : ModPack(context) {

    private var mHidePill = false
    private var mHideNavSpace = false
    private var mFixedPill = false
    private var stashedHandleViewObj: Any? = null
    private var mIsRegionDark: Boolean? = null
    private var taskbarManagerRef: WeakReference<Any>? = null
    private val detachedControllers: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())
    private var allowingDetachOnce = false

    private fun recreateTaskbar() {
        val manager = taskbarManagerRef?.get()
        val recreated = manager != null && listOf("recreateTaskbars", "recreateTaskbar").any { name ->
            manager.hasMethod(name) && runCatching { manager.callMethod(name) }.isSuccess
        }
        if (!recreated) restartLauncher(mContext)
    }

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            mHidePill = getBoolean(HIDE_GESTURE_PILL, false)
            mHideNavSpace = mHidePill && getBoolean(HIDE_NAVIGATION_SPACE, false)
            mFixedPill = getBoolean(FIXED_GESTURE_PILL, false)
        }

        when (key.firstOrNull()) {
            HIDE_GESTURE_PILL -> updateHandleColor(true)
            HIDE_NAVIGATION_SPACE -> Handler(Looper.getMainLooper()).post { recreateTaskbar() }
            FIXED_GESTURE_PILL -> if (mFixedPill) {
                (stashedHandleViewObj as? View)?.let { view ->
                    view.post { view.translationY = 0f }
                }
            }
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        listOf(
            "com.android.launcher3.taskbar.TaskbarManagerImpl",
            "com.android.launcher3.taskbar.TaskbarManager"
        ).forEach { className ->
            val managerClass = findClass(className, suppressError = true)?.takeUnless { it.isInterface }

            managerClass
                .hookConstructor()
                .suppressError()
                .capability("Taskbar manager")
                .runAfter { param -> taskbarManagerRef = WeakReference(param.thisObject) }

            managerClass
                .hookMethod("createTaskbarActivityContext", "setUiController", "recreateTaskbars")
                .suppressError()
                .capability("Taskbar manager")
                .runAfter { param ->
                    if (taskbarManagerRef?.get() !== param.thisObject) taskbarManagerRef = WeakReference(param.thisObject)
                }
        }

        val stashedHandleViewClass = findClass("com.android.launcher3.taskbar.StashedHandleView")

        stashedHandleViewClass
            .hookConstructor()
            .runAfter { param ->
                stashedHandleViewObj = param.thisObject
                updateHandleColor()
            }

        stashedHandleViewClass
            .hookMethod("updateHandleColor")
            .runBefore { param ->
                mIsRegionDark = param.args[0] as? Boolean
            }

        View::class.java
            .hookMethod("setTranslationY")
            .parameters(Float::class.javaPrimitiveType!!)
            .runBefore { param ->
                if (mFixedPill && stashedHandleViewClass?.isInstance(param.thisObject) == true) {
                    param.args[0] = 0f
                }
            }

        findClass("com.android.launcher3.taskbar.StashedHandleViewController", suppressError = true)
            .hookMethod("setTranslationYForSwipe")
            .suppressError()
            .runBefore { param ->
                if (mFixedPill && param.args.isNotEmpty()) {
                    param.args[0] = 0f
                }
            }

        findClass("com.android.quickstep.AbsSwipeUpHandler", suppressError = true)
            .hookMethod("onRecentsAnimationStart")
            .suppressError()
            .runBefore { param ->
                if (!mFixedPill || param.args.isEmpty()) return@runBefore
                val controller = param.args[0] ?: return@runBefore
                val compat = controller.getFieldSilently("mController")
                val target = compat ?: controller
                if (detachedControllers.add(target)) {
                    allowingDetachOnce = true
                    try {
                        runCatching {
                            target.callMethod("detachNavigationBarFromApp", true)
                        }
                    } finally {
                        allowingDetachOnce = false
                    }
                }
            }

        findClass("com.android.systemui.shared.system.RecentsAnimationControllerCompat", suppressError = true)
            .hookMethod("detachNavigationBarFromApp")
            .suppressError()
            .runBefore { param ->
                if (mFixedPill && !allowingDetachOnce && param.thisObject in detachedControllers) {
                    param.result = null
                }
            }

        findClass("com.android.quickstep.RemoteAnimationTargets", suppressError = true)
            .hookMethod("getNavBarRemoteAnimationTarget")
            .suppressError()
            .runBefore { param ->
                if (mFixedPill) {
                    param.result = null
                }
            }

        val taskbarActivityContextClass =
            findClass("com.android.launcher3.taskbar.TaskbarActivityContext")

        @Suppress("UNCHECKED_CAST")
        taskbarActivityContextClass
            .hookMethod("notifyUpdateLayoutParams")
            .runBefore { param ->
                if (!mHideNavSpace) return@runBefore

                val layoutParams =
                    param.thisObject.getFieldSilently("mWindowLayoutParams") as? WindowManager.LayoutParams
                        ?: return@runBefore
                layoutParams.transformLayoutParams()

                val rotationParams =
                    layoutParams.getFieldSilently("paramsForRotation") as? Array<WindowManager.LayoutParams?>
                        ?: return@runBefore

                rotationParams.forEach { rotationLayoutParams ->
                    rotationLayoutParams.transformLayoutParams()
                }
            }
    }

    @SuppressLint("DiscouragedApi")
    private fun updateHandleColor(apply: Boolean = false) {
        val mStashedHandleLightColor = if (!mHidePill) ContextCompat.getColor(
            mContext,
            mContext.resources.getIdentifier(
                "taskbar_stashed_handle_light_color",
                "color",
                mContext.packageName
            )
        ) else Color.TRANSPARENT
        val mStashedHandleDarkColor = if (!mHidePill) ContextCompat.getColor(
            mContext,
            mContext.resources.getIdentifier(
                "taskbar_stashed_handle_dark_color",
                "color",
                mContext.packageName
            )
        ) else Color.TRANSPARENT

        stashedHandleViewObj?.apply {
            setField("mStashedHandleLightColor", mStashedHandleLightColor)
            setField("mStashedHandleDarkColor", mStashedHandleDarkColor)

            if (apply) {
                if (mIsRegionDark != null) {
                    callMethod("updateHandleColor", mIsRegionDark != true, true)
                    callMethod("updateHandleColor", mIsRegionDark == true, true)
                } else {
                    callMethod("updateHandleColor", false, true)
                    callMethod("updateHandleColor", true, true)
                }
            }
        }
    }

    @SuppressLint("NewApi")
    private fun WindowManager.LayoutParams?.transformLayoutParams() {
        if (this == null) return

        val providedInsets = getFieldSilently("providedInsets") ?: return

        val providedInsetsLength = ReflectArray.getLength(providedInsets)

        for (i in 0..<providedInsetsLength) {
            val insetsFrame = ReflectArray.get(providedInsets, i) ?: continue

            if (!insetsFrame.toString().contains("type=navigationBars", ignoreCase = true)) continue

            insetsFrame.callMethod("setInsetsSize", Insets.NONE)
        }
    }
}