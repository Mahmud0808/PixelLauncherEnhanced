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
import com.drdisagree.pixellauncherenhanced.data.common.Constants.UNLOCK_HOME_ANIMATION_INTENSITY
import com.drdisagree.pixellauncherenhanced.data.common.Constants.UNLOCK_HOME_ANIMATION_SPEED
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
    private var speedMultiplier = 1f
    private var intensityMultiplier = 1f
    private var pendingUnlock = false
    private var isLauncherResumed = false
    private var lastResumedAtMs = 0L
    private var lastPausedAtMs = 0L
    private var userPresentAtMs = 0L
    private var lastUnlockAnimAtMs = 0L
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
                    val now = SystemClock.uptimeMillis()
                    val wasOnHome = isLauncherResumed ||
                        (lastPausedAtMs > lastResumedAtMs && now - lastPausedAtMs <= SCREEN_OFF_GRACE_MS)
                    pendingUnlock = wasOnHome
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
            speedMultiplier = (getSliderInt(UNLOCK_HOME_ANIMATION_SPEED, 100) / 100f).coerceIn(0.5f, 2.0f)
            intensityMultiplier = (getSliderInt(UNLOCK_HOME_ANIMATION_INTENSITY, 100) / 100f).coerceIn(0.2f, 2.0f)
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
                isLauncherResumed = true
                lastResumedAtMs = SystemClock.uptimeMillis()
                (param.thisObject as? Activity)?.let { launcherRef = WeakReference(it) }
                if (enabled && pendingUnlock) {
                    mainHandler.post { maybeRunUnlockAnimation() }
                }
            }

        launcherClass
            .hookMethod("onPause")
            .suppressError()
            .runAfter {
                isLauncherResumed = false
                lastPausedAtMs = SystemClock.uptimeMillis()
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
                val now = SystemClock.uptimeMillis()
                pendingUnlock = true
                userPresentAtMs = now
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
        if (now - lastUnlockAnimAtMs < UNLOCK_DEBOUNCE_MS) {
            pendingUnlock = false
            return
        }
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
        lastUnlockAnimAtMs = now
        animateHomeItems(launcher)
    }

    private fun animateHomeItems(launcher: Activity) {
        val workspace = launcher.callMethodSilently("getWorkspace")
            ?: launcher.getFieldSilently("mWorkspace")
        val hotseat = launcher.callMethodSilently("getHotseat")
            ?: launcher.getFieldSilently("mHotseat")

        val targets = mutableListOf<AnimTarget>()
        val speed = speedMultiplier
        val intensity = intensityMultiplier
        val maxOffset = (mContext.toPx(120) * intensity).coerceAtLeast(mContext.toPx(24).toFloat())
        val durationMs = (ANIM_DURATION_MS / speed).toLong().coerceIn(180L, 900L)
        val maxStaggerMs = MAX_STAGGER_MS / speed
        val workspaceStartScale = (1f - 0.18f * intensity).coerceIn(0.55f, 0.96f)
        val dockStartScale = (1f - 0.12f * intensity).coerceIn(0.65f, 0.96f)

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

                val startX = (dx * 0.35f * intensity).coerceIn(-maxOffset, maxOffset)
                val startY = (dy * 0.35f * intensity + mContext.toPx(20) * intensity).coerceIn(-maxOffset, maxOffset)
                val delay = (distRatio * maxStaggerMs).toLong()

                targets.add(AnimTarget(child, startX, startY, workspaceStartScale, delay))
            }
        }

        val hotseatContainer = (hotseat?.getFieldSilently("mShortcutsAndWidgets") as? ViewGroup)
            ?: (hotseat as? ViewGroup)
        if (hotseatContainer != null) {
            val dockStartY = mContext.toPx(40) * intensity
            val dockDelay = (40f / speed).toLong()
            for (i in 0 until hotseatContainer.childCount) {
                val child = hotseatContainer.getChildAt(i) ?: continue
                if (child.visibility != View.VISIBLE) continue
                targets.add(AnimTarget(child, 0f, dockStartY, dockStartScale, dockDelay))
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
                .setDuration(durationMs)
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
        private const val UNLOCK_WINDOW_MS = 900L
        private const val UNLOCK_DEBOUNCE_MS = 1000L
        private const val SCREEN_OFF_GRACE_MS = 1000L
    }
}
