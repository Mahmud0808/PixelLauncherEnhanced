package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LAUNCHER_HIDE_STATUSBAR_CLOCK
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.ClockWidgetDetector
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getStaticFieldSilently
import java.lang.ref.WeakReference
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

class HideStatusbarClock(context: Context) : ModPack(context) {

    private var hideClock = false
    private var normalState: Any? = null
    private var overlayProgress = 0f
    private var launcherRef: WeakReference<Activity>? = null
    private var workspaceRef: WeakReference<ViewGroup>? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val updateRunnable = Runnable { updateClock() }

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            hideClock = getBoolean(LAUNCHER_HIDE_STATUSBAR_CLOCK, false)
        }

        when (key.firstOrNull()) {
            LAUNCHER_HIDE_STATUSBAR_CLOCK -> scheduleUpdate(true)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        normalState = findClass("com.android.launcher3.LauncherState", suppressError = true)
            .getStaticFieldSilently("NORMAL") ?: return
        val stateListenerClass = findClass(
            $$"com.android.launcher3.statemanager.StateManager$StateListener",
            suppressError = true
        ) ?: return

        findClass("com.android.launcher3.Launcher")
            .hookMethod("onCreate")
            .suppressError()
            .runAfter { param ->
                val launcher = param.thisObject as? Activity ?: return@runAfter
                val workspace = launcher.getFieldSilently("mWorkspace") as? ViewGroup ?: return@runAfter
                launcherRef = WeakReference(launcher)
                workspaceRef = WeakReference(workspace)
                overlayProgress = 0f

                launcher.callMethodSilently("getStateManager")
                    ?.callMethodSilently("addStateListener", createStateListener(stateListenerClass))
                workspace.viewTreeObserver.addOnGlobalLayoutListener(
                    ViewTreeObserver.OnGlobalLayoutListener { scheduleUpdate() }
                )
                scheduleUpdate()
            }

        hookWidgetUpdates()

        findClass("com.android.launcher3.PagedView", suppressError = true)
            .hookMethod("snapToPage", "notifyPageSwitchListener", "pageEndTransition")
            .suppressError()
            .runAfter { param ->
                if (param.thisObject === workspaceRef?.get()) scheduleUpdate()
            }

        findClass("com.android.launcher3.Workspace", suppressError = true)
            .hookMethod("onOverlayScrollChanged")
            .suppressError()
            .runAfter { param ->
                if (param.thisObject !== workspaceRef?.get()) return@runAfter
                overlayProgress = param.args.getOrNull(0) as? Float ?: 0f
                scheduleUpdate()
            }
    }

    private fun hookWidgetUpdates() {
        AppWidgetHostView::class.java
            .hookMethod("updateAppWidget")
            .suppressError()
            .runAfter { scheduleUpdate() }
    }

    private fun createStateListener(listenerClass: Class<*>): Any = Proxy.newProxyInstance(
        listenerClass.classLoader,
        arrayOf(listenerClass),
        InvocationHandler { proxy, method, args ->
            when (method.name) {
                "equals" -> return@InvocationHandler proxy === args?.getOrNull(0)
                "hashCode" -> return@InvocationHandler System.identityHashCode(proxy)
                "toString" -> return@InvocationHandler javaClass.simpleName
                else -> scheduleUpdate()
            }
            null
        }
    )

    private fun scheduleUpdate(force: Boolean = false) {
        if (!hideClock && !force) return
        if (!mainHandler.hasCallbacks(updateRunnable)) mainHandler.post(updateRunnable)
    }

    private fun updateClock() {
        val launcher = launcherRef?.get()?.takeUnless { it.isDestroyed } ?: return
        val workspace = workspaceRef?.get() ?: return
        val hide = hideClock && overlayProgress <= 0f && launcher.isInNormalState() && workspace.currentPages().any { ClockWidgetDetector.showsClock(it) }

        @Suppress("DEPRECATION")
        val visibility = workspace.systemUiVisibility
        val updated = if (hide) {
            visibility or STATUS_BAR_DISABLE_CLOCK
        } else {
            visibility and STATUS_BAR_DISABLE_CLOCK.inv()
        }
        if (updated != visibility) {
            @Suppress("DEPRECATION")
            workspace.systemUiVisibility = updated
        }
    }

    private fun Activity.isInNormalState(): Boolean {
        val stateManager = callMethodSilently("getStateManager") ?: return false
        val state = stateManager.getFieldSilently("mState") ?: stateManager.callMethodSilently("getState")
        return state === normalState
    }

    private fun ViewGroup.currentPages(): List<View> {
        val first = callMethodSilently("getNextPage") as? Int ?: return emptyList()
        val count = callMethodSilently("getPanelCount") as? Int ?: 1
        return (first until first + count).mapNotNull { getChildAt(it) }
    }

    companion object {
        private const val STATUS_BAR_DISABLE_CLOCK = 0x00800000
    }
}
