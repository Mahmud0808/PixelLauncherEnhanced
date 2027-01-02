package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.PathInterpolator
import com.drdisagree.pixellauncherenhanced.data.common.Constants.UNLOCK_HOME_ANIMATION
import com.drdisagree.pixellauncherenhanced.data.common.Constants.UNLOCK_HOME_ANIMATION_INTENSITY
import com.drdisagree.pixellauncherenhanced.data.common.Constants.UNLOCK_HOME_ANIMATION_SPEED
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.BlurPanel
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callStaticMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import java.lang.ref.WeakReference
import java.util.Collections
import kotlin.math.abs
import kotlin.math.sign

class UnlockHomeAnimation(context: Context) : ModPack(context) {

    @Volatile
    private var enabled = false
    private var speedMultiplier = 1f
    private var intensityMultiplier = 1f

    @Volatile
    private var prepared = false

    @Volatile
    private var handlingUnlock = false

    @Volatile
    private var armed = true

    @Volatile
    private var returningFromLock = false
    private val pendingLock = Any()
    private var pendingPrepare = false
    private var pendingPlay: PendingPlay? = null
    private val applyPending = Runnable { runPending() }
    private val playFallback = Runnable { if (prepared) animateTargets(0L) }
    private var targets: List<AnimTarget> = emptyList()
    private val unclipped = mutableMapOf<ViewGroup, Pair<Boolean, Boolean>>()
    private var animator: ValueAnimator? = null
    private var launcherRef: WeakReference<Activity>? = null
    private var floatingViewClass: Class<*>? = null
    private val hookedControllerClasses: MutableSet<Class<*>> = Collections.synchronizedSet(HashSet())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val iconInterpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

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
        registerScreenEvents(mContext)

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

        launcherClass.declaring("onStart")
            .hookMethod("onStart")
            .suppressError()
            .runBefore { param ->
                val launcher = param.thisObject as? Activity ?: return@runBefore
                if (launcher !== launcherRef?.get()) return@runBefore
                playWithoutEvent(launcher)
            }

        launcherClass
            .hookMethod("onPause")
            .suppressError()
            .runAfter {
                handlingUnlock = false
                restoreTargets()
            }

        launcherClass.declaring("onWindowFocusChanged")
            .hookMethod("onWindowFocusChanged")
            .suppressError()
            .runAfter { param ->
                if (param.thisObject !== launcherRef?.get()) return@runAfter
                if (param.args.getOrNull(0) == true && !handlingUnlock) animateTargets(0L)
            }
    }

    private fun Class<*>?.declaring(method: String): Class<*>? =
        generateSequence(this) { it.superclass }
            .firstOrNull { type -> type.declaredMethods.any { it.name == method } }

    private fun hookUnlockController(controllerClass: Class<*>) {
        if (!hookedControllerClasses.add(controllerClass)) return

        controllerClass
            .hookMethod("prepareForUnlock")
            .suppressError()
            .runBefore { param ->
                returningFromLock = false
                if (!enabled || param.args.getOrNull(0) == true) return@runBefore
                param.result = null
                handlingUnlock = true
                if (!armed) return@runBefore
                armed = false
                synchronized(pendingLock) {
                    pendingPrepare = true
                    pendingPlay = null
                }
                mainHandler.postAtFrontOfQueue(applyPending)
            }

        controllerClass
            .hookMethod("playUnlockAnimation")
            .suppressError()
            .runBefore { param ->
                if (!handlingUnlock) return@runBefore
                param.result = null
                handlingUnlock = false
                val play = PendingPlay(
                    unlocked = param.args.getOrNull(0) != false,
                    startDelay = param.args.getOrNull(2) as? Long ?: 0L,
                    duration = param.args.getOrNull(1) as? Long ?: DEFAULT_DURATION_MS
                )
                synchronized(pendingLock) { pendingPlay = play }
                mainHandler.postAtFrontOfQueue(applyPending)
            }

        controllerClass
            .hookMethod("setUnlockAmount")
            .suppressError()
            .runBefore { param ->
                if (!handlingUnlock) return@runBefore
                param.result = null
                if ((param.args.getOrNull(0) as? Float ?: 0f) >= 1f) {
                    handlingUnlock = false
                    synchronized(pendingLock) { pendingPlay = PendingPlay(true, 0L, DEFAULT_DURATION_MS) }
                    mainHandler.postAtFrontOfQueue(applyPending)
                }
            }
    }

    private fun runPending() {
        val prepare: Boolean
        val play: PendingPlay?
        synchronized(pendingLock) {
            prepare = pendingPrepare
            play = pendingPlay
            pendingPrepare = false
            pendingPlay = null
        }
        if (prepare) {
            prepareTargets()
            if (prepared && play == null) {
                mainHandler.removeCallbacks(playFallback)
                mainHandler.postDelayed(playFallback, PLAY_TIMEOUT_MS)
            }
        }
        if (play != null) {
            mainHandler.removeCallbacks(playFallback)
            if (play.unlocked) {
                animateTargets(play.startDelay, play.duration)
            } else {
                armed = true
                restoreTargets()
            }
        }
    }

    private fun registerScreenEvents(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        armed = true
                        noteKeyguard()
                    }

                    Intent.ACTION_SCREEN_ON -> noteKeyguard()

                    Intent.ACTION_USER_PRESENT -> {
                        if (isLauncherVisible() || !isLauncherOnTop()) returningFromLock = false
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            ModuleRuntime.onDispose { runCatching { context.unregisterReceiver(receiver) } }
        }
    }

    private fun isKeyguardLocked(): Boolean =
        mContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    private fun isLauncherVisible(): Boolean =
        launcherRef?.get()?.window?.decorView?.windowVisibility == View.VISIBLE

    @Suppress("DEPRECATION")
    private fun isLauncherOnTop(): Boolean = runCatching {
        mContext.getSystemService(ActivityManager::class.java)
            ?.getRunningTasks(1)?.firstOrNull()?.topActivity?.packageName == mContext.packageName
    }.getOrDefault(false)

    private fun noteKeyguard() {
        if (enabled && isKeyguardLocked()) returningFromLock = true
    }

    private fun playWithoutEvent(launcher: Activity) {
        if (!enabled || !returningFromLock || !armed || handlingUnlock) return
        returningFromLock = false
        prepareTargets()
        if (prepared) animateOnFirstDraw(launcher.window.decorView)
    }

    private fun animateOnFirstDraw(view: View) {
        view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                view.viewTreeObserver.removeOnPreDrawListener(this)
                if (prepared && !handlingUnlock) {
                    armed = false
                    prepareTargets()
                    animateTargets(0L)
                }
                return true
            }
        })
    }

    private class PendingPlay(val unlocked: Boolean, val startDelay: Long, val duration: Long)

    private fun prepareTargets() {
        val launcher = launcherRef?.get()?.takeUnless { it.isDestroyed || it.isFinishing } ?: return
        if (!launcher.isOnHomeScreen()) return

        restoreTargets()
        val collected = collectTargets(launcher)
        if (collected.isEmpty()) return

        collected.forEach { target ->
            target.update(0f, 0f)
            target.view.unclipAncestors()
        }
        targets = collected
        prepared = true
    }

    private fun animateTargets(startDelay: Long, duration: Long = DEFAULT_DURATION_MS) {
        if (!prepared) return
        prepared = false
        val running = targets
        if (running.isEmpty()) return

        val total = duration.coerceAtLeast(MIN_DURATION_MS) + startDelay
        val startFraction = startDelay.toFloat() / total
        val itemStarts = running.map { startFraction + (1f - startFraction) * it.stagger }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = (total / speedMultiplier).toLong()
            interpolator = null
            addUpdateListener { animation ->
                if (running.count { it.view.isAttachedToWindow } < minOf(2, running.size)) {
                    restoreTargets()
                    BlurPanel.refreshAllSoon()
                    return@addUpdateListener
                }
                val fraction = animation.animatedFraction
                running.forEachIndexed { index, target ->
                    val itemStart = itemStarts[index]
                    val alphaEnd = itemStart + (1f - itemStart) * ALPHA_DURATION_FRACTION
                    target.update(
                        iconInterpolator.getInterpolation(fraction.clampTo(itemStart, 1f)),
                        fraction.clampTo(itemStart, alphaEnd)
                    )
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    animator = null
                    restoreTargets()
                    BlurPanel.refreshAllSoon()
                }
            })
            start()
        }
    }

    private fun Float.clampTo(low: Float, high: Float): Float = when {
        this <= low -> 0f
        this >= high || high <= low -> 1f
        else -> (this - low) / (high - low)
    }

    private fun restoreTargets() {
        val current = targets
        prepared = false
        targets = emptyList()
        animator?.let {
            animator = null
            it.removeAllListeners()
            it.cancel()
        }
        current.forEach { it.reset() }
        restoreClipping()
    }

    private fun View.unclipAncestors() {
        var parent = parent as? ViewGroup
        while (parent != null) {
            if (parent !in unclipped) {
                unclipped[parent] = parent.clipChildren to parent.clipToPadding
                parent.clipChildren = false
                parent.clipToPadding = false
            }
            parent = parent.parent as? ViewGroup
        }
    }

    private fun restoreClipping() {
        unclipped.forEach { (group, clip) ->
            group.clipChildren = clip.first
            group.clipToPadding = clip.second
        }
        unclipped.clear()
    }

    private fun Activity.isOnHomeScreen(): Boolean {
        val state = callMethodSilently("getStateManager")?.getFieldSilently("mState")?.toString()
        if (state != null && !state.equals("Normal", ignoreCase = true)) return false
        return floatingViewClass?.callStaticMethodSilently("getTopOpenView", this) == null
    }

    private fun collectTargets(launcher: Activity): List<AnimTarget> {
        val workspace = launcher.getFieldSilently("mWorkspace") as? ViewGroup ?: return emptyList()
        val hotseat = launcher.getFieldSilently("mHotseat") as? ViewGroup
        val pages = workspace.visiblePages()
        if (pages.isEmpty()) return emptyList()

        val views = mutableListOf<View>()
        pages.forEach { page -> (page.cellContainer() ?: page).let { views += it.visibleChildren() } }
        if (hotseat != null && hotseat.visibility == View.VISIBLE) {
            hotseat.cellContainer()?.let { views += it.visibleChildren() }
            if (views.isEmpty()) return emptyList()
            (hotseat.getFieldSilently("mQsb") as? View)?.takeIf { it.visibility == View.VISIBLE }?.let { views += it }
        }

        val location = IntArray(2)
        var pivotX = 0f
        var pivotY = 0f
        pages.forEach { page ->
            val container = page.cellContainer() ?: page
            container.getLocationInWindow(location)
            pivotX += location[0] + container.width / 2f
            pivotY += location[1] + container.height / 2f
        }
        pivotX /= pages.size
        pivotY /= pages.size

        val placed = views.distinct().filter { it.width > 0 && it.height > 0 }.map { view ->
            view.getLocationInWindow(location)
            Triple(view, location[0] + view.pivotX - pivotX, location[1] + view.pivotY - pivotY)
        }
        if (placed.isEmpty()) return emptyList()

        val rowTolerance = placed.minOf { it.first.height } / 2f
        val rowStarts = mutableListOf<Float>()
        placed.map { it.third }.sorted().forEach { y ->
            if (rowStarts.isEmpty() || y - rowStarts.last() > rowTolerance) rowStarts += y
        }
        val rowStep = if (rowStarts.size > 1) minOf(ROW_STAGGER, MAX_ROW_SPAN / (rowStarts.size - 1)) else 0f
        val maxDx = placed.maxOf { abs(it.second) }.coerceAtLeast(1f)

        val intensity = intensityMultiplier
        val startScale = 1f + SCALE_GAIN * intensity
        val horizontalPush = workspace.width * HORIZONTAL_PUSH_RATIO
        return placed.map { (view, dx, dy) ->
            val row = rowStarts.indexOfLast { dy >= it - rowTolerance }.coerceAtLeast(0)
            val edge = abs(dx) / maxDx
            val offsetX = (dx * HORIZONTAL_FACTOR + sign(dx) * horizontalPush * edge) * intensity
            val offsetY = dy * TRANSLATION_FACTOR * intensity
            AnimTarget(view, edge * EDGE_STAGGER_SPAN + row * rowStep, offsetX, offsetY, startScale)
        }
    }

    private fun ViewGroup.visibleChildren(): List<View> =
        (0 until childCount).mapNotNull { getChildAt(it) }.filter { it.visibility == View.VISIBLE }

    private fun ViewGroup.visiblePages(): List<ViewGroup> {
        val current = callMethodSilently("getCurrentPage") as? Int ?: return emptyList()
        val panels = (callMethodSilently("getPanelCount") as? Int ?: 1).coerceAtLeast(1)
        return (current until current + panels).mapNotNull { callMethodSilently("getPageAt", it) as? ViewGroup }
    }

    private fun ViewGroup.cellContainer(): ViewGroup? = getFieldSilently("mShortcutsAndWidgets") as? ViewGroup

    private class AnimTarget(
        val view: View,
        val stagger: Float,
        val offsetX: Float,
        val offsetY: Float,
        val startScale: Float
    ) {
        val originX = view.translationX
        val originY = view.translationY
        val originScaleX = view.scaleX
        val originScaleY = view.scaleY
        val originAlpha = view.alpha

        fun update(progress: Float, alphaProgress: Float) {
            val remaining = 1f - progress
            val scale = startScale + (1f - startScale) * progress
            view.translationX = originX + offsetX * remaining
            view.translationY = originY + offsetY * remaining
            view.scaleX = originScaleX * scale
            view.scaleY = originScaleY * scale
            view.alpha = originAlpha * alphaProgress
        }

        fun reset() {
            view.translationX = originX
            view.translationY = originY
            view.scaleX = originScaleX
            view.scaleY = originScaleY
            view.alpha = originAlpha
        }
    }

    companion object {
        private const val DEFAULT_DURATION_MS = 633L
        private const val ALPHA_DURATION_FRACTION = 0.25f
        private const val SCALE_GAIN = 0.6f
        private const val TRANSLATION_FACTOR = 0.6f
        private const val HORIZONTAL_FACTOR = 1.2f
        private const val HORIZONTAL_PUSH_RATIO = 0.3f
        private const val EDGE_STAGGER_SPAN = 0.45f
        private const val MIN_DURATION_MS = 900L
        private const val ROW_STAGGER = 0.05f
        private const val MAX_ROW_SPAN = 0.25f
        private const val PLAY_TIMEOUT_MS = 1500L
    }
}
