package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DESKTOP_SEARCH_BAR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DISABLE_DOCK
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_CORNER
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_MARGIN
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_PADDING_BOTTOM
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_PADDING_TOP
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_STYLE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_TINT_COLOR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_SEARCH_BAR_ABOVE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_SEARCH_PILL_ABOVE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LAUNCHER_HIDE_PAGE_INDICATOR
import com.drdisagree.pixellauncherenhanced.data.common.PanelBackground
import com.drdisagree.pixellauncherenhanced.data.glass.GlassShader
import com.drdisagree.pixellauncherenhanced.data.glass.GlassStyle
import com.drdisagree.pixellauncherenhanced.data.glass.GlassTarget
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime.modRes
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.BlurPanel
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.BlurPanelDrawable
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.Helpers.toPx
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.ResourceIds
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.WallpaperGlass
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callStaticMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getStaticFieldSilently
import java.lang.ref.WeakReference
import java.lang.reflect.Proxy
import java.util.WeakHashMap
import kotlin.math.min

class SearchPillAboveDock(context: Context) : ModPack(context) {

    private var enabled = false
    private var dockDisabled = false
    private var searchBarAbove = false
    private var desktopSearchBarHidden = false
    private var hidePageIndicator = false

    private var dockBackground = PanelBackground.OFF
    private var dockBlurRadius = DEFAULT_BLUR
    private var dockBlurTint = DEFAULT_TINT
    private var dockBlurCorner = DEFAULT_DOCK_CORNER
    private var dockBlurMargin = DEFAULT_DOCK_MARGIN
    private var dockPaddingTop = DOCK_PADDING
    private var dockPaddingBottom = DOCK_PADDING
    private var dockAttached = false
    private var dockTintWidgetColor = false
    private var dockStyle = GlassStyle.DEFAULT

    private var hotseatRef: WeakReference<ViewGroup>? = null
    private var pillRef: WeakReference<View>? = null
    private var workspaceRef: WeakReference<View>? = null
    private var launcherRef: WeakReference<Any>? = null
    private var launcherStateClass: Class<*>? = null
    private var folderClass: Class<*>? = null

    private val handler = Handler(Looper.getMainLooper())
    private val showPillRunnable = Runnable { onScrollSettled() }
    private var scrolling = false
    private val pillPanels = WeakHashMap<View, BlurPanel>()
    private var normalState: Any? = null
    private var allAppsState: Any? = null
    private var overviewState: Any? = null
    private var shouldFocusSearch = false
    private val focusSearchRunnable = Runnable {
        if (shouldFocusSearch) {
            val launcher = launcherRef?.get() ?: getLauncher()
            if (launcher != null) {
                focusDrawerSearch(launcher)
            }
        }
    }

    private var stateListenerInstance: Any? = null
    private var preDrawAttached = false
    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        onPreDrawSync()
        true
    }

    private var pillFadeAnimator: ValueAnimator? = null
    private var isFadingOut = false

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            enabled = getBoolean(DOCK_SEARCH_PILL_ABOVE, false)
            dockDisabled = getBoolean(DISABLE_DOCK, false)
            searchBarAbove = getBoolean(DOCK_SEARCH_BAR_ABOVE, false)
            desktopSearchBarHidden = getBoolean(DESKTOP_SEARCH_BAR, false)
            hidePageIndicator = getBoolean(LAUNCHER_HIDE_PAGE_INDICATOR, false)

            dockBackground = PanelBackground.supported(getString(DOCK_BACKGROUND, PanelBackground.OFF))
            val dockEnabled = dockBackground != PanelBackground.OFF
            dockBlurRadius = if (dockEnabled) getSliderInt(DOCK_BLUR_RADIUS, DEFAULT_BLUR) else 0
            dockBlurTint = if (dockEnabled) getSliderInt(DOCK_BLUR_TINT, DEFAULT_TINT) else 0
            dockBlurCorner = getSliderInt(DOCK_BLUR_CORNER, DEFAULT_DOCK_CORNER)
            dockBlurMargin = getSliderInt(DOCK_BLUR_MARGIN, DEFAULT_DOCK_MARGIN)
            dockPaddingTop = getSliderInt(DOCK_BLUR_PADDING_TOP, DOCK_PADDING)
            dockPaddingBottom = getSliderInt(DOCK_BLUR_PADDING_BOTTOM, DOCK_PADDING)
            dockAttached = getString(DOCK_BLUR_STYLE, STYLE_FLOATING) == STYLE_ATTACHED
            dockTintWidgetColor = getString(DOCK_BLUR_TINT_COLOR, TINT_FOLDER) == TINT_WIDGET
            dockStyle = GlassTarget.DOCK.readStyle(this::getSliderInt, this::getInt)
        }

        if (!enabled) cleanup()
        if (hidePageIndicator) {
            scrolling = false
            handler.removeCallbacks(showPillRunnable)
        }
        handler.post { updatePill() }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        launcherStateClass = findClass("com.android.launcher3.LauncherState", suppressError = true)
        normalState = launcherStateClass.getStaticFieldSilently("NORMAL")
        allAppsState = launcherStateClass.getStaticFieldSilently("ALL_APPS")
        overviewState = launcherStateClass.getStaticFieldSilently("OVERVIEW")
        folderClass = findClass("com.android.launcher3.folder.Folder", suppressError = true)

        val launcherClass = findClass("com.android.launcher3.Launcher", suppressError = true)
        launcherClass
            ?.hookMethod("setupViews")
            ?.suppressError()
            ?.runAfter { param ->
                launcherRef = WeakReference(param.thisObject)
                registerStateListener(param.thisObject)
                val hotseat = param.thisObject.getFieldSilently("mHotseat") as? ViewGroup ?: return@runAfter
                hotseatRef = WeakReference(hotseat)
                val workspace = param.thisObject.getFieldSilently("mWorkspace") as? View
                workspaceRef = WeakReference(workspace)
                hotseat.post { 
                    ensurePill(hotseat)
                    updatePill() 
                }
            }

        launcherClass
            ?.hookMethod("onDestroy")
            ?.suppressError()
            ?.runAfter { param ->
                unregisterStateListener(param.thisObject)
            }

        val hotseatClass = findClass("com.android.launcher3.Hotseat", suppressError = true)

        hotseatClass
            ?.hookConstructor()
            ?.suppressError()
            ?.runAfter { param ->
                val hotseat = param.thisObject as? ViewGroup ?: return@runAfter
                hotseat.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(view: View) {
                        hotseat.post {
                            hotseatRef = WeakReference(hotseat)
                            ensurePill(hotseat)
                            updatePill()
                        }
                    }

                    override fun onViewDetachedFromWindow(view: View) {}
                })
                if (hotseat.isAttachedToWindow) {
                    hotseat.post {
                        hotseatRef = WeakReference(hotseat)
                        ensurePill(hotseat)
                        updatePill()
                    }
                }
            }

        hotseatClass
            ?.hookMethod("onLayout")
            ?.suppressError()
            ?.runAfter { param ->
                val hotseat = param.thisObject as? ViewGroup ?: return@runAfter
                if (!isPreview(hotseat)) {
                    hotseatRef = WeakReference(hotseat)
                }
                ensurePill(hotseat)
                positionPill(hotseat)
            }

        hotseatClass
            ?.hookMethod("setInsets")
            ?.suppressError()
            ?.runAfter { param ->
                val hotseat = param.thisObject as? ViewGroup ?: return@runAfter
                hotseat.post { positionPill(hotseat) }
            }

        val workspaceClass = findClass("com.android.launcher3.Workspace", suppressError = true)
        workspaceClass
            ?.hookMethod("onPageBeginTransition")
            ?.suppressError()
            ?.runAfter { onScrollStarted() }

        workspaceClass
            ?.hookMethod("onPageEndTransition")
            ?.suppressError()
            ?.runAfter { onScrollMaybeSettled() }

        workspaceClass
            ?.hookMethod("onScrollChanged")
            ?.suppressError()
            ?.runAfter { onScrollMaybeSettled() }

        workspaceClass
            ?.hookMethod("onScrollInteractionBegin")
            ?.suppressError()
            ?.runAfter { onScrollStarted() }

        workspaceClass
            ?.hookMethod("onScrollInteractionEnd")
            ?.suppressError()
            ?.runAfter { onScrollMaybeSettled() }

        findClass("com.android.launcher3.PagedView", suppressError = true)
            ?.hookMethod("onScrollInteractionBegin")
            ?.suppressError()
            ?.runAfter { param ->
                if (isWorkspace(param.thisObject)) onScrollStarted()
            }

        findClass("com.android.launcher3.PagedView", suppressError = true)
            ?.hookMethod("onScrollInteractionEnd")
            ?.suppressError()
            ?.runAfter { param ->
                if (isWorkspace(param.thisObject)) onScrollMaybeSettled()
            }

        findClass("com.android.launcher3.statemanager.StateManager", suppressError = true)
            ?.hookMethod("goToState")
            ?.suppressError()
            ?.runAfter { param ->
                val targetState = param.args.getOrNull(0)
                if (targetState != null) {
                    if ((overviewState != null && targetState == overviewState) ||
                        (allAppsState != null && targetState == allAppsState) ||
                        targetState.javaClass.name.contains("AllApps", true) ||
                        targetState.javaClass.name.contains("Overview", true) ||
                        targetState.javaClass.name.contains("Recents", true)) {
                        handler.post { 
                            pillRef?.get()?.let { pill ->
                                pillFadeAnimator?.cancel()
                                pill.visibility = View.INVISIBLE
                                pill.alpha = 0f
                            }
                        }
                    }
                }
                handler.post { updatePill() }
            }

        folderClass?.hookMethod("animateOpen")?.suppressError()?.runAfter { handler.post { updatePill() } }
        folderClass?.hookMethod("animateClosed")?.suppressError()?.runAfter { handler.post { updatePill() } }
        folderClass?.hookMethod("close")?.suppressError()?.runAfter { handler.post { updatePill() } }
        findClass("com.android.launcher3.folder.FolderAnimationManager", suppressError = true)
            ?.hookMethod("getAnimator")
            ?.suppressError()
            ?.runAfter { handler.post { updatePill() } }

        val abstractViewClass = findClass("com.android.launcher3.AbstractFloatingView", suppressError = true)
        abstractViewClass?.hookMethod("close")?.suppressError()?.runAfter { handler.post { updatePill() } }
    }

    private fun registerStateListener(launcher: Any) {
        val stateListenerClass = findClass(
            "com.android.launcher3.statemanager.StateManager\$StateListener",
            suppressError = true
        ) ?: return
        val stateManager = launcher.callMethodSilently("getStateManager")
            ?: launcher.getFieldSilently("mStateManager") ?: return

        unregisterStateListener(launcher)

        val listener = Proxy.newProxyInstance(
            stateListenerClass.classLoader,
            arrayOf(stateListenerClass)
        ) { proxy, method, args ->
            when (method?.name) {
                "onStateTransitionStart" -> {
                    val toState = args?.getOrNull(0)
                    if (toState != null) {
                        val name = toState.javaClass.name
                        if (toState == allAppsState || toState == overviewState ||
                            name.contains("AllApps", true) || name.contains("Overview", true) || name.contains("Recents", true)) {
                            handler.post {
                                pillRef?.get()?.let { pill ->
                                    pillFadeAnimator?.cancel()
                                    pill.visibility = View.INVISIBLE
                                    pill.alpha = 0f
                                }
                            }
                        }
                    }
                }
                "onStateTransitionComplete" -> {
                    val finalState = args?.getOrNull(0)
                    if (finalState != null && shouldFocusSearch) {
                        if (finalState == allAppsState || finalState.javaClass.name.contains("AllApps", true)) {
                            handler.removeCallbacks(focusSearchRunnable)
                            focusDrawerSearch(launcher)
                        }
                    }
                    handler.post { 
                        updatePill()
                        pillRef?.get()?.let { pill ->
                            if (shouldShowPill(hotseatRef?.get())) {
                                if (hidePageIndicator) {
                                    scrolling = false
                                    pillFadeAnimator?.cancel()
                                    pill.visibility = View.VISIBLE
                                    pill.alpha = 1f
                                } else {
                                    fadeIn(pill, 200L)
                                }
                            } else {
                                pillFadeAnimator?.cancel()
                                pill.visibility = View.INVISIBLE
                                pill.alpha = 0f
                            }
                        }
                    }
                }
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                else -> null
            }
        }

        stateListenerInstance = listener
        stateManager.callMethodSilently("addStateListener", listener)
    }

    private fun unregisterStateListener(launcher: Any) {
        if (stateListenerInstance != null) {
            val stateManager = launcher.callMethodSilently("getStateManager")
                ?: launcher.getFieldSilently("mStateManager")
            runCatching { stateManager?.callMethodSilently("removeStateListener", stateListenerInstance) }
            stateListenerInstance = null
        }
    }

    private fun isWorkspace(obj: Any?): Boolean {
        return obj?.javaClass?.name?.contains("Workspace") == true
    }

    private fun View?.isInAllApps(): Boolean {
        var p = this?.parent
        while (p is View) {
            val name = p.javaClass.name
            if (name.contains("AllApps", true) || name.contains("SearchContainerView", true)) return true
            p = p.parent
        }
        return false
    }

    private fun shouldShowPill(view: View? = null): Boolean {
        if (!enabled || dockDisabled || searchBarAbove || !desktopSearchBarHidden) {
            return false
        }
        if (view != null && isPreview(view)) {
            return true
        }
        return isHomeState()
    }

    private fun isOverviewState(): Boolean {
        val launcher = launcherRef?.get() ?: getLauncher() ?: return false
        val stateManager = launcher.callMethodSilently("getStateManager")
            ?: launcher.getFieldSilently("mStateManager")
        val state = stateManager?.callMethodSilently("getState")
            ?: stateManager?.getFieldSilently("mState")

        if (state != null) {
            if (overviewState != null && state == overviewState) return true
            val name = state.javaClass.name
            if (name.contains("Overview", true) ||
                name.contains("Recents", true) ||
                name.contains("BackgroundApp", true) ||
                name.contains("QuickSwitch", true)
            ) return true
        }

        val recentsView = launcher.callMethodSilently("getOverviewPanel") as? View
        if (recentsView != null && recentsView.visibility == View.VISIBLE && recentsView.alpha > 0.05f) {
            return true
        }

        return false
    }

    private fun isAllAppsState(): Boolean {
        val launcher = launcherRef?.get() ?: getLauncher() ?: return false
        val stateManager = launcher.callMethodSilently("getStateManager")
            ?: launcher.getFieldSilently("mStateManager")
        val state = stateManager?.callMethodSilently("getState")
            ?: stateManager?.getFieldSilently("mState")

        if (state != null) {
            if (allAppsState != null && state == allAppsState) return true
            val name = state.javaClass.name
            if (name.contains("AllApps", true)) return true
        }

        val appsView = launcher.callMethodSilently("getAppsView") as? View
        if (appsView != null && appsView.visibility == View.VISIBLE && appsView.alpha > 0.05f) {
            if (appsView.translationY < appsView.height * 0.9f) return true
        }

        return false
    }

    private fun isPreview(view: View?): Boolean {
        if (view == null) return false
        var ctx: Context? = view.context
        var hasActivity = false
        while (ctx != null) {
            val name = ctx.javaClass.name
            if (name.contains("Preview", ignoreCase = true) || name.contains("Sandbox", ignoreCase = true)) {
                return true
            }
            if (ctx is android.app.Activity) {
                hasActivity = true
                break
            }
            ctx = (ctx as? android.content.ContextWrapper)?.baseContext
        }
        if (!hasActivity) {
            return true
        }
        var p = view.parent
        while (p is View) {
            val name = p.javaClass.name
            if (name.contains("Preview", ignoreCase = true)) return true
            p = p.parent
        }
        return false
    }

    private fun isHomeState(): Boolean {
        val hotseat = hotseatRef?.get()
        if (hotseat != null && isPreview(hotseat)) {
            return true
        }

        val pill = pillRef?.get()
        if (pill != null && isPreview(pill)) {
            return true
        }

        if (pill.isInAllApps() || hotseatRef?.get()?.isInAllApps() == true) {
            return false
        }

        val launcher = launcherRef?.get() ?: getLauncher()
        if (launcher == null) {
            return hotseat != null && isPreview(hotseat)
        }

        val abstractFloatingViewClass = findClass("com.android.launcher3.AbstractFloatingView", suppressError = true)
        val topOpenView = abstractFloatingViewClass?.callStaticMethodSilently("getTopOpenView", launcher)
        if (topOpenView != null) {
            val topName = topOpenView.javaClass.name
            if (topName.contains("AllApps", true) || topName.contains("Search", true)) {
                return false
            }
        }

        val stateManager = launcher.callMethodSilently("getStateManager")
            ?: launcher.getFieldSilently("mStateManager")
            ?: return false
        val state = stateManager.callMethodSilently("getState")
            ?: stateManager.getFieldSilently("mState")
            ?: return false

        if (allAppsState != null && state == allAppsState) return false
        if (overviewState != null && state == overviewState) return false

        val clsName = state.javaClass.name
        if (clsName.contains("AllApps", true) || clsName.contains("Overview", true) || clsName.contains("Recents", true)) {
            return false
        }

        if (normalState != null) {
            return state === normalState
        }

        return runCatching {
            val cls = state.javaClass
            val isNormal = cls.getMethod("isNormal").invoke(state) as? Boolean
            if (isNormal != null) return@runCatching isNormal
            val name = cls.getMethod("toString").invoke(state)?.toString().orEmpty()
            name.contains("NORMAL", true) && !name.contains("ALL_APPS", true) && !name.contains("OVERVIEW", true)
        }.getOrDefault(false)
    }

    private fun attachPreDrawListener(parent: ViewGroup) {
        if (preDrawAttached) return
        val obs = parent.viewTreeObserver
        if (obs.isAlive) {
            obs.removeOnPreDrawListener(preDrawListener)
            obs.addOnPreDrawListener(preDrawListener)
            preDrawAttached = true
        }

        parent.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                val vto = v.viewTreeObserver
                if (vto.isAlive) {
                    vto.removeOnPreDrawListener(preDrawListener)
                    vto.addOnPreDrawListener(preDrawListener)
                    preDrawAttached = true
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                preDrawAttached = false
            }
        })
    }

    private fun drawerCover(parent: ViewGroup): Float {
        var cover = 0f
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val name = child.javaClass.name
            if (!name.contains("SearchContainerView", true) && !name.contains("AllAppsContainerView", true)) continue
            if (child.visibility != View.VISIBLE) continue
            val h = if (child.height > 0) child.height.toFloat() else parent.height.toFloat()
            if (h <= 0f) continue
            val shown = (1f - (child.translationY / h)).coerceIn(0f, 1f)
            cover = maxOf(cover, shown * child.alpha)
        }
        return cover.coerceIn(0f, 1f)
    }

    private fun fadeIn(pill: View, durationMs: Long = 200L) {
        if (pillFadeAnimator?.isRunning == true && !isFadingOut) return
        pillFadeAnimator?.cancel()
        isFadingOut = false
        pill.visibility = View.VISIBLE
        val startAlpha = pill.alpha.coerceIn(0f, 1f)
        if (startAlpha >= 0.99f) {
            pill.alpha = 1f
            return
        }
        pillFadeAnimator = ValueAnimator.ofFloat(startAlpha, 1f).apply {
            duration = ((1f - startAlpha) * durationMs).toLong().coerceAtLeast(60L)
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                pill.alpha = it.animatedValue as Float
            }
            start()
        }
    }

    private fun fadeOut(pill: View, durationMs: Long = 160L, onComplete: (() -> Unit)? = null) {
        if (pillFadeAnimator?.isRunning == true && isFadingOut) return
        pillFadeAnimator?.cancel()
        isFadingOut = true
        val startAlpha = pill.alpha.coerceIn(0f, 1f)
        if (startAlpha <= 0.01f) {
            pill.alpha = 0f
            pill.visibility = View.INVISIBLE
            isFadingOut = false
            onComplete?.invoke()
            return
        }
        pillFadeAnimator = ValueAnimator.ofFloat(startAlpha, 0f).apply {
            duration = (startAlpha * durationMs).toLong().coerceAtLeast(60L)
            interpolator = AccelerateInterpolator()
            addUpdateListener {
                pill.alpha = it.animatedValue as Float
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    pill.alpha = 0f
                    pill.visibility = View.INVISIBLE
                    isFadingOut = false
                    onComplete?.invoke()
                }
            })
            start()
        }
    }

    private fun getRestDockVisualTop(hotseat: ViewGroup): Float {
        var minChildTop = Float.MAX_VALUE
        val qsb = hotseat.getFieldSilently("mQsb") as? View

        for (i in 0 until hotseat.childCount) {
            val child = hotseat.getChildAt(i)
            if (child.visibility != View.VISIBLE || child.height == 0) continue
            if (child === qsb) continue
            if (child.top < minChildTop) minChildTop = child.top.toFloat()
        }

        val baseTop = hotseat.top.toFloat()
        if (minChildTop == Float.MAX_VALUE) return baseTop

        val autoPadding = mContext.toPx(DOCK_PADDING).toFloat()
        val paddingTop = if (dockPaddingTop != DOCK_PADDING) mContext.toPx(dockPaddingTop).toFloat() else autoPadding
        val panelTop = minChildTop - (if (dockBackground != PanelBackground.OFF) paddingTop else 0f)
        return baseTop + minOf(0f, panelTop)
    }

    private fun getDockVisualTop(hotseat: ViewGroup): Float {
        var minChildTop = Float.MAX_VALUE
        val qsb = hotseat.getFieldSilently("mQsb") as? View

        for (i in 0 until hotseat.childCount) {
            val child = hotseat.getChildAt(i)
            if (child.visibility != View.VISIBLE || child.height == 0) continue
            if (child === qsb) continue
            val cTop = child.top + child.translationY
            if (cTop < minChildTop) minChildTop = cTop
        }

        val baseTop = hotseat.top + hotseat.translationY
        if (minChildTop == Float.MAX_VALUE) return baseTop

        val autoPadding = mContext.toPx(DOCK_PADDING).toFloat()
        val paddingTop = if (dockPaddingTop != DOCK_PADDING) mContext.toPx(dockPaddingTop).toFloat() else autoPadding
        val panelTop = minChildTop - (if (dockBackground != PanelBackground.OFF) paddingTop else 0f)
        return baseTop + minOf(0f, panelTop)
    }

    private fun onPreDrawSync() {
        val pill = pillRef?.get() ?: return
        val hotseat = hotseatRef?.get() ?: return
        val parent = hotseat.parent as? ViewGroup ?: return

        if (!enabled || dockDisabled || searchBarAbove || !desktopSearchBarHidden) {
            pillFadeAnimator?.cancel()
            if (pill.visibility != View.GONE) pill.visibility = View.GONE
            return
        }

        if (isPreview(hotseat) || isPreview(pill)) {
            pillFadeAnimator?.cancel()
            pill.visibility = View.VISIBLE
            pill.alpha = 1f
            return
        }

        if (hotseat.visibility != View.VISIBLE || hotseat.alpha <= 0.01f) {
            pillFadeAnimator?.cancel()
            if (pill.visibility != View.INVISIBLE) {
                pill.visibility = View.INVISIBLE
                pill.alpha = 0f
            }
            return
        }

        if (!isHomeState() || isOverviewState() || isAllAppsState()) {
            pillFadeAnimator?.cancel()
            if (pill.visibility != View.INVISIBLE) {
                pill.visibility = View.INVISIBLE
                pill.alpha = 0f
            }
            return
        }

        val cover = drawerCover(parent)
        if (cover >= 0.05f) {
            pillFadeAnimator?.cancel()
            if (pill.visibility != View.INVISIBLE) {
                pill.visibility = View.INVISIBLE
                pill.alpha = 0f
            }
            return
        }

        if (scrolling && !hidePageIndicator) {
            if (pillFadeAnimator?.isRunning != true) {
                if (pill.visibility != View.INVISIBLE) {
                    pill.visibility = View.INVISIBLE
                    pill.alpha = 0f
                }
            }
            return
        }

        val currentDockTop = getDockVisualTop(hotseat)
        val restDockTop = getRestDockVisualTop(hotseat)
        val dockDeltaY = currentDockTop - restDockTop

        if (pill.translationY != dockDeltaY) {
            pill.translationY = dockDeltaY
        }
        if (pill.translationX != hotseat.translationX) {
            pill.translationX = hotseat.translationX
        }
        if (pill.scaleX != hotseat.scaleX) {
            pill.scaleX = hotseat.scaleX
        }
        if (pill.scaleY != hotseat.scaleY) {
            pill.scaleY = hotseat.scaleY
        }

        val drawerAlpha = (1f - cover * 1.5f).coerceIn(0f, 1f)
        val targetAlpha = (hotseat.alpha * drawerAlpha).coerceIn(0f, 1f)

        if (targetAlpha <= 0.01f) {
            pillFadeAnimator?.cancel()
            if (pill.visibility != View.INVISIBLE) {
                pill.visibility = View.INVISIBLE
                pill.alpha = 0f
            }
        } else if (pillFadeAnimator?.isRunning == true) {
            pill.alpha = minOf(pill.alpha, targetAlpha)
        } else {
            if (pill.visibility != View.VISIBLE) {
                pill.visibility = View.VISIBLE
            }
            if (pill.alpha != targetAlpha) {
                pill.alpha = targetAlpha
            }
        }
    }

    private fun ensurePillOrder(parent: ViewGroup, hotseat: ViewGroup, pill: View) {
        val hotseatIndex = parent.indexOfChild(hotseat)
        val pillIndex = parent.indexOfChild(pill)
        if (hotseatIndex < 0 || pillIndex < 0) return

        var appsViewIndex = -1
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val name = child.javaClass.name
            if (name.contains("AllAppsContainerView", true) || name.contains("SearchContainerView", true)) {
                appsViewIndex = i
                break
            }
        }

        val targetIndex = if (appsViewIndex > hotseatIndex) {
            (hotseatIndex + 1).coerceAtMost(appsViewIndex)
        } else {
            hotseatIndex + 1
        }.coerceIn(0, parent.childCount)

        if (pillIndex != targetIndex && pillIndex != targetIndex - 1) {
            runCatching {
                parent.removeView(pill)
                parent.addView(pill, targetIndex.coerceIn(0, parent.childCount))
            }
        }
    }

    private fun ensurePill(hotseat: ViewGroup): View? {
        val parent = hotseat.parent as? ViewGroup ?: return null
        var pill = parent.findViewWithTag<View>(PILL_TAG)
            ?: (if (pillRef?.get()?.parent === parent) pillRef?.get() else null)
        if (pill == null || pill.parent !== parent) {
            parent.findViewWithTag<View>(PILL_TAG)?.let { old ->
                runCatching { (old.parent as? ViewGroup)?.removeView(old) }
            }
            pill = createPill(parent.context)
            pill.tag = PILL_TAG
            val index = (parent.indexOfChild(hotseat) + 1).coerceIn(0, parent.childCount)
            val lp = createLayoutParams(parent, ViewGroup.LayoutParams.WRAP_CONTENT, mContext.toPx(PILL_HEIGHT_DP))
            val added = runCatching { parent.addView(pill, index, lp) }.isSuccess
            if (!added) return null
            if (!isPreview(hotseat)) {
                pillRef = WeakReference(pill)
            }
            attachPreDrawListener(parent)
        }
        if (!isPreview(hotseat)) {
            ensurePillOrder(parent, hotseat, pill)
        }
        return pill
    }

    private fun createLayoutParams(parent: ViewGroup, width: Int, height: Int): ViewGroup.LayoutParams {
        return runCatching {
            val lpClass = parent.javaClass
            val method = lpClass.getMethod("generateDefaultLayoutParams")
            method.isAccessible = true
            val lp = method.invoke(parent) as ViewGroup.LayoutParams
            lp.width = width
            lp.height = height
            lp
        }.getOrElse { FrameLayout.LayoutParams(width, height) }
    }

    private fun createPill(context: Context): View {
        val pill = object : LinearLayout(context) {
            override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
                when (ev.action) {
                    android.view.MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            val padH = mContext.toPx(16)
            val padV = mContext.toPx(6)
            setPadding(padH, padV, padH, padV)
            minimumHeight = mContext.toPx(PILL_HEIGHT_DP)
            isClickable = true
            isFocusable = true
            contentDescription = runCatching { modRes.getString(R.string.dock_search_pill_above_title) }.getOrDefault("Search")
        }

        val iconView = android.widget.ImageView(context).apply {
            val size = mContext.toPx(14)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = mContext.toPx(5)
            }
            val drawable = runCatching { ResourcesCompat.getDrawable(modRes, R.drawable.ic_search, null)?.mutate() }.getOrNull()
                ?: runCatching { context.getDrawable(android.R.drawable.ic_menu_search)?.mutate() }.getOrNull()
            drawable?.setTint(resolvePillForeground(context))
            setImageDrawable(drawable)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
        }

        val label = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            text = runCatching { modRes.getString(R.string.search) }.getOrElse {
                runCatching {
                    val id = modRes.getIdentifier("search", "string", "com.drdisagree.pixellauncherenhanced")
                    if (id != 0) modRes.getString(id) else "Search"
                }.getOrDefault("Search")
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(resolvePillForeground(context))
            includeFontPadding = false
        }

        pill.addView(iconView)
        pill.addView(label)
        pill.setOnClickListener { openAppDrawerSearch() }
        installPillBackground(pill)
        pill.minimumWidth = mContext.toPx(64)
        return pill
    }

    private fun installPillBackground(pill: View) {
        val original = pill.background ?: GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = mContext.toPx(24).toFloat()
            setColor(Color.TRANSPARENT)
        }
        pill.background = BlurPanelDrawable(original, onShown = { getPillPanel(pill).refreshSoon() }) { canvas ->
            drawPillBackground(pill, canvas)
        }
    }

    private fun getPillPanel(pill: View): BlurPanel {
        return pillPanels.getOrPut(pill) { BlurPanel(pill) }
    }

    private fun drawPillBackground(pill: View, canvas: Canvas) {
        if (pill.width <= 0 || pill.height <= 0) return
        val rect = RectF(0f, 0f, pill.width.toFloat(), pill.height.toFloat())
        val corner = min(mContext.toPx(dockBlurCorner).toFloat(), rect.height() / 2f)

        val blur = mContext.toPx(dockBlurRadius).toFloat()
        val tint = dockTint(pill, dockBlurTint)
        val liquid = dockBackground == PanelBackground.LIQUID

        if (dockBackground != PanelBackground.OFF) {
            if (WallpaperGlass.draw(
                    host = pill,
                    canvas = canvas,
                    rect = rect,
                    corner = corner,
                    bottomCorner = corner,
                    blurRadius = blur,
                    tintColor = tint,
                    liquid = liquid,
                    style = dockStyle
                )
            ) return

            if (canvas.isHardwareAccelerated) {
                getPillPanel(pill).draw(
                    canvas = canvas,
                    rect = rect,
                    cornerRadius = corner,
                    blurRadius = blur,
                    tintColor = tint,
                    outline = dockStyle.takeUnless { liquid }
                )
            } else {
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = tint
                }
                canvas.drawRoundRect(rect, corner, corner, paint)
                val radii = FloatArray(8) { corner }
                GlassShader.drawOutline(
                    canvas, rect, radii, dockStyle.takeUnless { liquid }, 1f, pill.resources.displayMetrics.density
                )
            }
        } else {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = colorWithAlpha(resolveFallbackBackground(pill.context), 180)
            }
            canvas.drawRoundRect(rect, corner, corner, paint)
        }
    }

    private fun resolveFallbackBackground(context: Context): Int {
        val isDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        return if (isDark) Color.parseColor("#2B2B2F") else Color.parseColor("#F1F3F5")
    }

    private fun colorWithAlpha(color: Int, alpha: Int): Int {
        return (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    }

    private fun dockTint(view: View, opacity: Int): Int {
        val base = if (dockTintWidgetColor) {
            val name = if (isNightMode(view)) "system_widget_background_dark" else "system_widget_background_light"
            val id = ResourceIds.find(view.resources, name, "color", "android").takeIf { it != 0 }
            if (id != null) runCatching { view.context.getColor(id) }.getOrNull() else null
        } else {
            val name = if (isNightMode(view)) "folder_background_dark" else "folder_background_light"
            val id = ResourceIds.find(view.resources, name, "color", view.context.packageName).takeIf { it != 0 }
            if (id != null) runCatching { view.context.getColor(id) }.getOrNull() else null
        } ?: if (isNightMode(view)) Color.BLACK else Color.WHITE
        return colorWithAlpha(base, opacity.coerceIn(0, 100) * 255 / 100)
    }

    private fun isNightMode(view: View): Boolean {
        return view.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private fun resolvePillForeground(context: Context): Int {
        val typedValue = TypedValue()
        val attr = context.resources.getIdentifier("android:textColorPrimary", "attr", "android")
        return if (attr != 0 && context.theme.resolveAttribute(attr, typedValue, true)) {
            if (typedValue.resourceId != 0) context.getColor(typedValue.resourceId) else typedValue.data
        } else {
            if (isNightMode(View(context))) Color.WHITE else Color.BLACK
        }
    }

    private fun updatePill() {
        val hotseat = hotseatRef?.get() ?: return
        if (!shouldShowPill(hotseat)) {
            pillFadeAnimator?.cancel()
            pillRef?.get()?.let { pill ->
                if (pill.visibility != View.GONE) pill.visibility = View.GONE
            }
            return
        }
        val pill = ensurePill(hotseat) ?: return
        val parent = hotseat.parent as? ViewGroup ?: return

        ensurePillOrder(parent, hotseat, pill)

        (pill as? LinearLayout)?.let { layout ->
            val fg = resolvePillForeground(layout.context)
            for (i in 0 until layout.childCount) {
                when (val child = layout.getChildAt(i)) {
                    is TextView -> child.setTextColor(fg)
                    is android.widget.ImageView -> child.drawable?.setTint(fg)
                }
            }
        }

        pill.background?.invalidateSelf()
        pill.invalidate()
        positionPill(hotseat)
        pill.post { if (shouldShowPill(hotseat) && (!scrolling || hidePageIndicator)) positionPill(hotseat) }
    }

    private fun positionPill(hotseat: ViewGroup) {
        val parent = hotseat.parent as? ViewGroup ?: return
        val pill = parent.findViewWithTag<View>(PILL_TAG)
            ?: (if (pillRef?.get()?.parent === parent) pillRef?.get() else null)
            ?: return
        if (!shouldShowPill(hotseat)) {
            pillFadeAnimator?.cancel()
            pill.visibility = View.GONE
            return
        }

        pill.measure(
            View.MeasureSpec.makeMeasureSpec(parent.width.coerceAtLeast(0), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(mContext.toPx(PILL_HEIGHT_DP), View.MeasureSpec.EXACTLY)
        )
        val pillW = pill.measuredWidth.coerceAtLeast(mContext.toPx(72))
        val pillH = pill.measuredHeight.coerceAtLeast(mContext.toPx(PILL_HEIGHT_DP))

        val lp = pill.layoutParams ?: createLayoutParams(parent, pillW, pillH)

        val restDockTop = getRestDockVisualTop(hotseat)
        val marginBottom = mContext.toPx(2)
        val topMargin = (restDockTop - pillH - marginBottom).toInt().coerceAtLeast(0)

        var changed = false
        if (lp.width != pillW) {
            lp.width = pillW
            changed = true
        }
        if (lp.height != pillH) {
            lp.height = pillH
            changed = true
        }

        when (lp) {
            is FrameLayout.LayoutParams -> {
                if (lp.gravity != (Gravity.TOP or Gravity.CENTER_HORIZONTAL)) {
                    lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    changed = true
                }
                if (lp.topMargin != topMargin) {
                    lp.topMargin = topMargin
                    changed = true
                }
            }
            is ViewGroup.MarginLayoutParams -> {
                if (lp.topMargin != topMargin) {
                    lp.topMargin = topMargin
                    changed = true
                }
            }
        }

        if (changed) {
            runCatching { pill.layoutParams = lp }
        }

        val pillLeft = (parent.width - pillW) / 2
        pill.measure(
            View.MeasureSpec.makeMeasureSpec(pillW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(pillH, View.MeasureSpec.EXACTLY)
        )
        pill.layout(pillLeft, topMargin, pillLeft + pillW, topMargin + pillH)

        if (isPreview(hotseat) || isPreview(pill)) {
            pillFadeAnimator?.cancel()
            pill.visibility = View.VISIBLE
            pill.alpha = 1f
            pill.translationX = 0f
            pill.translationY = 0f
            pill.scaleX = 1f
            pill.scaleY = 1f
            pill.invalidate()
            return
        }

        val currentDockTop = getDockVisualTop(hotseat)
        val dockDeltaY = currentDockTop - restDockTop

        pill.translationX = hotseat.translationX
        pill.translationY = dockDeltaY
        pill.scaleX = hotseat.scaleX
        pill.scaleY = hotseat.scaleY

        onPreDrawSync()
    }

    private fun onScrollStarted() {
        if (!shouldShowPill(hotseatRef?.get())) return
        if (hidePageIndicator) return
        scrolling = true
        handler.removeCallbacks(showPillRunnable)
        pillRef?.get()?.let { pill ->
            fadeOut(pill, 150L)
        }
    }

    private fun onScrollMaybeSettled() {
        if (!shouldShowPill(hotseatRef?.get())) return
        if (hidePageIndicator) return
        handler.removeCallbacks(showPillRunnable)
        handler.postDelayed(showPillRunnable, INDICATOR_HIDE_DELAY_MS)
    }

    private fun cleanup() {
        pillFadeAnimator?.cancel()
        pillFadeAnimator = null
        handler.removeCallbacks(showPillRunnable)
        handler.removeCallbacks(focusSearchRunnable)
        val pill = pillRef?.get()
        if (pill != null) {
            val parent = pill.parent as? ViewGroup
            runCatching {
                parent?.viewTreeObserver?.removeOnPreDrawListener(preDrawListener)
                parent?.removeView(pill)
            }
        }
        val launcher = launcherRef?.get()
        if (launcher != null) {
            unregisterStateListener(launcher)
        }
    }

    private fun onScrollSettled() {
        scrolling = false
        updatePill()
        pillRef?.get()?.let { pill ->
            if (shouldShowPill(hotseatRef?.get())) {
                fadeIn(pill, 200L)
            }
        }
    }

    private fun getLauncher(): Any? {
        launcherRef?.get()?.let { return it }
        var ctx: Context? = pillRef?.get()?.context ?: hotseatRef?.get()?.context ?: mContext
        while (ctx is android.content.ContextWrapper) {
            val name = ctx.javaClass.name
            if (name.contains("Launcher") || name.endsWith("NexusLauncherActivity") || name.endsWith("QuickstepLauncher")) {
                return ctx
            }
            ctx = ctx.baseContext
        }
        return ctx?.takeIf { it.javaClass.name.contains("Launcher") }
    }

    private fun openAppDrawerSearch() {
        val launcher = getLauncher() ?: return
        val stateManager = launcher.callMethodSilently("getStateManager")
            ?: launcher.getFieldSilently("mStateManager")
        val allApps = allAppsState ?: launcherStateClass?.getStaticFieldSilently("ALL_APPS")
            ?: findClass("com.android.launcher3.LauncherState", suppressError = true)?.getStaticFieldSilently("ALL_APPS")

        shouldFocusSearch = true
        handler.removeCallbacks(focusSearchRunnable)
        handler.postDelayed(focusSearchRunnable, 600)

        if (allApps != null && stateManager != null) {
            runCatching { stateManager.callMethodSilently("goToState", allApps, true) }
                .onFailure { 
                    runCatching { stateManager.callMethodSilently("goToState", allApps) }
                        .onFailure { launcher.callMethodSilently("showAllApps") }
                }
        } else {
            launcher.callMethodSilently("showAllApps")
        }
    }

    private fun focusDrawerSearch(launcher: Any) {
        shouldFocusSearch = false
        handler.removeCallbacks(focusSearchRunnable)
        runCatching {
            val appsView = launcher.callMethodSilently("getAppsView")
                ?: launcher.getFieldSilently("mAppsView") ?: return@runCatching

            val searchUiManager = appsView.getFieldSilently("mSearchUiManager")
                ?: appsView.callMethodSilently("getSearchUiManager")

            val editText = searchUiManager?.callMethodSilently("getEditText")
                ?: appsView.getFieldSilently("mSearchContainer")?.let { container ->
                    if (container is ViewGroup) findEditTextInGroup(container) else container
                }
                ?: findEditTextInGroup(appsView as? ViewGroup)

            if (editText != null) {
                editText.callMethodSilently("requestFocus")
                val context = (editText as? View)?.context ?: launcher as? Context ?: mContext
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                imm?.showSoftInput(editText as? View, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun findEditTextInGroup(group: ViewGroup?): View? {
        if (group == null) return null
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is android.widget.EditText || child.javaClass.name.contains("EditText", true) || child.javaClass.name.contains("Search", true)) {
                return child
            }
            if (child is ViewGroup) {
                findEditTextInGroup(child)?.let { return it }
            }
        }
        return null
    }

    companion object {
        private const val PILL_TAG = "ple_search_pill_above_dock"
        private const val PILL_HEIGHT_DP = 32
        private const val INDICATOR_HIDE_DELAY_MS = 1500L

        private const val DEFAULT_BLUR = 5
        private const val DEFAULT_TINT = 40
        private const val DEFAULT_DOCK_CORNER = 28
        private const val DEFAULT_DOCK_MARGIN = 12
        private const val DOCK_PADDING = 12
        private const val STYLE_FLOATING = "floating"
        private const val STYLE_ATTACHED = "attached"
        private const val TINT_FOLDER = "folder"
        private const val TINT_WIDGET = "widget"
    }
}
