package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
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
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callStaticMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import java.lang.ref.WeakReference
import java.util.Collections
import kotlin.math.hypot

class UnlockHomeAnimation(context: Context) : ModPack(context) {

    @Volatile
    private var enabled = false
    private var speedMultiplier = 1f
    private var intensityMultiplier = 1f

    @Volatile
    private var prepared = false
    private var targets: List<AnimTarget> = emptyList()
    private var runningAnimations = 0
    private var launcherRef: WeakReference<Activity>? = null
    private var floatingViewClass: Class<*>? = null
    private val hookedControllerClasses: MutableSet<Class<*>> = Collections.synchronizedSet(HashSet())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            enabled = getBoolean(UNLOCK_HOME_ANIMATION, false)
            speedMultiplier = (getSliderInt(UNLOCK_HOME_ANIMATION_SPEED, 100) / 100f).coerceIn(0.5f, 2f)
            intensityMultiplier = (getSliderInt(UNLOCK_HOME_ANIMATION_INTENSITY, 100) / 100f).coerceIn(0.2f, 2f)
        }
        if (!enabled) mainHandler.post { restoreTargets() }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        floatingViewClass = findClass("com.android.launcher3.AbstractFloatingView", suppressError = true)

        findClass("com.android.quickstep.SystemUiProxy", suppressError = true)
            .hookMethod("setLauncherUnlockAnimationController")
            .suppressError()
            .runBefore { param ->
                param.args.getOrNull(1)?.let { hookUnlockController(it.javaClass) }
            }

        findClass("com.android.quickstep.util.LauncherUnlockAnimationController", suppressError = true)
            ?.let { hookUnlockController(it) }

        val launcherClass = findClass("com.android.launcher3.Launcher", suppressError = true)

        launcherClass
            .hookMethod("onCreate")
            .suppressError()
            .runAfter { param ->
                (param.thisObject as? Activity)?.let { launcherRef = WeakReference(it) }
            }

        launcherClass
            .hookMethod("onPause")
            .suppressError()
            .runAfter { restoreTargets() }

        launcherClass
            .hookMethod("onWindowFocusChanged")
            .parameters(Boolean::class.javaPrimitiveType!!)
            .suppressError()
            .runAfter { param ->
                if (param.args.getOrNull(0) == true && prepared) animateTargets(0L)
            }
    }

    private fun hookUnlockController(controllerClass: Class<*>) {
        if (!hookedControllerClasses.add(controllerClass)) return

        controllerClass
            .hookMethod("prepareForUnlock")
            .suppressError()
            .runBefore { param ->
                if (!enabled || param.args.getOrNull(0) == true) return@runBefore
                param.result = null
                mainHandler.postAtFrontOfQueue { prepareTargets() }
            }

        controllerClass
            .hookMethod("playUnlockAnimation")
            .suppressError()
            .runBefore { param ->
                if (!prepared) return@runBefore
                param.result = null
                val unlocked = param.args.getOrNull(0) != false
                val startDelay = param.args.getOrNull(2) as? Long ?: 0L
                mainHandler.postAtFrontOfQueue {
                    if (unlocked) animateTargets(startDelay) else restoreTargets()
                }
            }

        controllerClass
            .hookMethod("setUnlockAmount")
            .suppressError()
            .runBefore { param ->
                if (prepared) param.result = null
            }
    }

    private fun prepareTargets() {
        val launcher = launcherRef?.get()?.takeUnless { it.isDestroyed || it.isFinishing } ?: return
        if (!launcher.isOnHomeScreen()) return

        restoreTargets()
        val collected = collectTargets(launcher)
        if (collected.isEmpty()) return

        collected.forEach { target ->
            target.view.apply {
                translationX = target.originX + target.offsetX
                translationY = target.originY + target.offsetY
                scaleX = target.originScaleX * target.startScale
                scaleY = target.originScaleY * target.startScale
                alpha = 0f
            }
        }
        targets = collected
        prepared = true
    }

    private fun animateTargets(startDelay: Long) {
        if (!prepared) return
        prepared = false
        val running = targets
        if (running.isEmpty()) return

        val duration = (ANIM_DURATION_MS / speedMultiplier).toLong()
        runningAnimations = running.size
        running.forEach { target ->
            target.view.animate()
                .translationX(target.originX)
                .translationY(target.originY)
                .scaleX(target.originScaleX)
                .scaleY(target.originScaleY)
                .alpha(target.originAlpha)
                .setDuration(duration)
                .setStartDelay(startDelay + target.delayMs)
                .setInterpolator(interpolator)
                .setListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        target.view.animate().setListener(null)
                        onTargetFinished(target)
                    }
                })
                .start()
        }
    }

    private fun onTargetFinished(target: AnimTarget) {
        target.reset()
        runningAnimations--
        if (runningAnimations == 0) {
            targets = emptyList()
            BlurPanel.refreshAllSoon()
        }
    }

    private fun restoreTargets() {
        val current = targets
        prepared = false
        targets = emptyList()
        runningAnimations = 0
        current.forEach { target ->
            target.view.animate().setListener(null).cancel()
            target.reset()
        }
    }

    private fun Activity.isOnHomeScreen(): Boolean {
        val state = callMethodSilently("getStateManager")?.getFieldSilently("mState")?.toString()
        if (state != null && !state.equals("Normal", ignoreCase = true)) return false
        return floatingViewClass?.callStaticMethodSilently("getTopOpenView", this) == null
    }

    private fun collectTargets(launcher: Activity): List<AnimTarget> {
        val workspace = launcher.getFieldSilently("mWorkspace") as? ViewGroup
        val hotseat = launcher.getFieldSilently("mHotseat") as? ViewGroup
        val intensity = intensityMultiplier
        val maxOffset = (mContext.toPx(120) * intensity).coerceAtLeast(mContext.toPx(24).toFloat())
        val maxStagger = MAX_STAGGER_MS / speedMultiplier
        val pageScale = (1f - 0.18f * intensity).coerceIn(0.55f, 0.96f)
        val dockScale = (1f - 0.12f * intensity).coerceIn(0.65f, 0.96f)
        val lift = mContext.toPx(20) * intensity
        val result = mutableListOf<AnimTarget>()

        workspace?.visiblePages()?.forEach { page ->
            val container = page.getFieldSilently("mShortcutsAndWidgets") as? ViewGroup ?: page
            if (container.width <= 0 || container.height <= 0) return@forEach
            val centerX = container.width / 2f
            val centerY = container.height / 2f
            val maxDistance = hypot(centerX, centerY).coerceAtLeast(1f)
            container.visibleChildren().forEach { child ->
                val dx = child.left + child.width / 2f - centerX
                val dy = child.top + child.height / 2f - centerY
                val delay = (hypot(dx, dy) / maxDistance).coerceIn(0f, 1f) * maxStagger
                result += AnimTarget(
                    child,
                    (dx * 0.35f * intensity).coerceIn(-maxOffset, maxOffset),
                    (dy * 0.35f * intensity + lift).coerceIn(-maxOffset, maxOffset),
                    pageScale,
                    delay.toLong()
                )
            }
        }

        val dock = hotseat?.getFieldSilently("mShortcutsAndWidgets") as? ViewGroup ?: hotseat
        dock?.visibleChildren()?.forEach { child ->
            result += AnimTarget(child, 0f, mContext.toPx(40) * intensity, dockScale, (DOCK_DELAY_MS / speedMultiplier).toLong())
        }

        return result
    }

    private fun ViewGroup.visiblePages(): List<ViewGroup> {
        val current = callMethodSilently("getCurrentPage") as? Int ?: return emptyList()
        val panels = (callMethodSilently("getPanelCount") as? Int ?: 1).coerceAtLeast(1)
        return (current until current + panels).mapNotNull { callMethodSilently("getPageAt", it) as? ViewGroup }
    }

    private fun ViewGroup.visibleChildren(): List<View> =
        (0 until childCount).mapNotNull { getChildAt(it) }.filter { it.visibility == View.VISIBLE }

    private class AnimTarget(
        val view: View,
        val offsetX: Float,
        val offsetY: Float,
        val startScale: Float,
        val delayMs: Long
    ) {
        val originX = view.translationX
        val originY = view.translationY
        val originScaleX = view.scaleX
        val originScaleY = view.scaleY
        val originAlpha = view.alpha

        fun reset() {
            view.translationX = originX
            view.translationY = originY
            view.scaleX = originScaleX
            view.scaleY = originScaleY
            view.alpha = originAlpha
        }
    }

    companion object {
        private const val ANIM_DURATION_MS = 420f
        private const val MAX_STAGGER_MS = 90f
        private const val DOCK_DELAY_MS = 40f
    }
}
