package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import com.drdisagree.pixellauncherenhanced.data.common.Constants.UNLOCK_HOME_ANIMATION
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.BlurPanel
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.Helpers.toPx
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import java.lang.ref.WeakReference
import java.util.Collections
import kotlin.math.hypot

class UnlockHomeAnimation(context: Context) : ModPack(context) {

    private var enabled = false
    private var pendingUnlock = false
    private var userPresentAtMs = 0L
    private var launcherRef: WeakReference<Activity>? = null
    private var receiverRegistered = false
    private val hookedControllerClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(HashSet())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    pendingUnlock = true
                    userPresentAtMs = 0L
                }

                Intent.ACTION_USER_PRESENT -> {
                    if (!enabled || !pendingUnlock) return
                    userPresentAtMs = SystemClock.uptimeMillis()
                    mainHandler.post { maybeRunUnlockAnimation() }
                }
            }
        }
    }

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            enabled = getBoolean(UNLOCK_HOME_ANIMATION, false)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        if (!receiverRegistered) {
            receiverRegistered = true
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            runCatching {
                mContext.registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED)
            }
        }

        findClass("com.android.quickstep.SystemUiProxy", suppressError = true)
            .hookMethod("setLauncherUnlockAnimationController")
            .suppressError()
            .runBefore { param ->
                val controller = param.args.getOrNull(1) ?: return@runBefore
                hookUnlockControllerClass(controller.javaClass)
            }

        findClass("com.android.quickstep.util.LauncherUnlockAnimationController", suppressError = true)
            ?.let { hookUnlockControllerClass(it) }

        val launcherClass = findClass("com.android.launcher3.Launcher", suppressError = true)

        launcherClass
            .hookMethod("onCreate")
            .suppressError()
            .runAfter { param ->
                (param.thisObject as? Activity)?.let { launcherRef = WeakReference(it) }
            }

        launcherClass
            .hookMethod("onResume")
            .suppressError()
            .runAfter { param ->
                (param.thisObject as? Activity)?.let { launcherRef = WeakReference(it) }
                if (enabled && pendingUnlock) {
                    mainHandler.post { maybeRunUnlockAnimation() }
                }
            }

        launcherClass
            .hookMethod("onWindowFocusChanged")
            .parameters(Boolean::class.javaPrimitiveType!!)
            .suppressError()
            .runAfter { param ->
                if (param.args.getOrNull(0) == true && enabled && pendingUnlock) {
                    mainHandler.post { maybeRunUnlockAnimation() }
                }
            }
    }

    private fun hookUnlockControllerClass(controllerClass: Class<*>) {
        if (!hookedControllerClasses.add(controllerClass)) return

        controllerClass
            .hookMethod("prepareForUnlock")
            .suppressError()
            .runBefore { param ->
                if (enabled) param.result = null
            }

        controllerClass
            .hookMethod("playUnlockAnimation")
            .suppressError()
            .runBefore { param ->
                if (!enabled) return@runBefore
                param.result = null
                userPresentAtMs = SystemClock.uptimeMillis()
                mainHandler.post { maybeRunUnlockAnimation(ignoreKeyguard = true) }
            }

        controllerClass
            .hookMethod("setUnlockAmount")
            .suppressError()
            .runBefore { param ->
                if (enabled) param.result = null
            }
    }

    private fun maybeRunUnlockAnimation(ignoreKeyguard: Boolean = false) {
        if (!enabled || !pendingUnlock) return
        val launcher = launcherRef?.get() ?: return
        if (launcher.isDestroyed || launcher.isFinishing) return

        if (!ignoreKeyguard) {
            val keyguard = launcher.getSystemService(KeyguardManager::class.java)
            if (keyguard?.isKeyguardLocked == true) return
            if (!launcher.hasWindowFocus()) return
        }

        val now = SystemClock.uptimeMillis()
        if (userPresentAtMs != 0L && now - userPresentAtMs > UNLOCK_WINDOW_MS) {
            pendingUnlock = false
            return
        }

        val stateName = launcher.callMethodSilently("getStateManager")
            ?.callMethodSilently("getState")
            ?.toString()
        if (stateName != null && !stateName.equals("Normal", ignoreCase = true)) {
            pendingUnlock = false
            return
        }

        pendingUnlock = false
        animateHomeItems(launcher)
    }

    private fun animateHomeItems(launcher: Activity) {
        val workspace = launcher.callMethodSilently("getWorkspace")
            ?: launcher.getFieldSilently("mWorkspace")
        val hotseat = launcher.callMethodSilently("getHotseat")
            ?: launcher.getFieldSilently("mHotseat")

        val targets = mutableListOf<AnimTarget>()
        val maxOffset = mContext.toPx(120).toFloat()

        val currentPageIndex = workspace?.callMethodSilently("getCurrentPage") as? Int ?: 0
        val currentPage = workspace?.callMethodSilently("getPageAt", currentPageIndex) as? ViewGroup
        val pageContainer = (currentPage?.getFieldSilently("mShortcutsAndWidgets") as? ViewGroup)
            ?: currentPage

        if (pageContainer != null && pageContainer.width > 0 && pageContainer.height > 0) {
            val centerX = pageContainer.width / 2f
            val centerY = pageContainer.height / 2f
            val maxDist = hypot(centerX, centerY).coerceAtLeast(1f)

            for (i in 0 until pageContainer.childCount) {
                val child = pageContainer.getChildAt(i) ?: continue
                if (child.visibility != View.VISIBLE) continue

                val childCenterX = child.left + child.width / 2f
                val childCenterY = child.top + child.height / 2f
                val dx = childCenterX - centerX
                val dy = childCenterY - centerY
                val distRatio = (hypot(dx, dy) / maxDist).coerceIn(0f, 1f)

                val startX = (dx * 0.35f).coerceIn(-maxOffset, maxOffset)
                val startY = (dy * 0.35f + mContext.toPx(20)).coerceIn(-maxOffset, maxOffset)
                val delay = (distRatio * MAX_STAGGER_MS).toLong()

                targets.add(AnimTarget(child, startX, startY, 0.82f, delay))
            }
        }

        val hotseatContainer = (hotseat?.getFieldSilently("mShortcutsAndWidgets") as? ViewGroup)
            ?: (hotseat as? ViewGroup)
        if (hotseatContainer != null) {
            val dockStartY = mContext.toPx(40).toFloat()
            for (i in 0 until hotseatContainer.childCount) {
                val child = hotseatContainer.getChildAt(i) ?: continue
                if (child.visibility != View.VISIBLE) continue
                targets.add(AnimTarget(child, 0f, dockStartY, 0.88f, 40L))
            }
        }

        if (targets.isEmpty()) return

        targets.forEachIndexed { index, target ->
            val view = target.view
            view.animate().cancel()
            view.translationX = target.startX
            view.translationY = target.startY
            view.scaleX = target.startScale
            view.scaleY = target.startScale
            view.alpha = 0f

            val anim = view.animate()
                .translationX(0f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(ANIM_DURATION_MS)
                .setStartDelay(target.delayMs)
                .setInterpolator(interpolator)

            if (index == targets.lastIndex) {
                anim.withEndAction { BlurPanel.refreshAllSoon() }
            }
            anim.start()
        }
    }

    private data class AnimTarget(
        val view: View,
        val startX: Float,
        val startY: Float,
        val startScale: Float,
        val delayMs: Long
    )

    companion object {
        private const val ANIM_DURATION_MS = 420L
        private const val MAX_STAGGER_MS = 90f
        private const val UNLOCK_WINDOW_MS = 1800L
    }
}
