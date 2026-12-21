package com.drdisagree.pixellauncherenhanced.xposed.mods

import com.drdisagree.pixellauncherenhanced.xposed.reflection.removeExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableContainer
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_TABS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_TABS_AT_BOTTOM
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_TABS_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.NO_DRAWER_MODE
import com.drdisagree.pixellauncherenhanced.data.model.DrawerTab
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime.modRes
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.restartLauncher
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setField
import com.drdisagree.pixellauncherenhanced.xposed.utils.DebugRecorder
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Predicate
import kotlin.math.abs

class AppDrawerTabs(context: Context) : ModPack(context) {

    private var tabsEnabled = false
    private var tabsAtBottom = false
    private var noDrawerMode = false
    private var tabs: List<DrawerTab> = emptyList()
    private var selectedTabId = DrawerTab.Type.ALL.key
    private var lastPersonalTabId = DrawerTab.Type.ALL.key

    private var paneClass: Class<*>? = null
    private var containerRef: WeakReference<ViewGroup>? = null
    private var tabBar: TabBar? = null
    private var appsSourceRef: WeakReference<View>? = null
    private var gestureDetector: GestureDetector? = null
    private var swipeStartedOnBar = false
    private var overridingUsingTabs = false
    private var savedUsingTabs = false
    private var bindingTakeover = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val applicationInfoCache = ConcurrentHashMap<String, Any>()

    init {
        instance = WeakReference(this)
    }
    private val noApplicationInfo = Any()

    private val barActive: Boolean
        get() = tabsEnabled && !noDrawerMode

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            tabsEnabled = getBoolean(DRAWER_TABS_ENABLED, false)
            tabsAtBottom = getBoolean(DRAWER_TABS_AT_BOTTOM, false)
            noDrawerMode = getBoolean(NO_DRAWER_MODE, false)
            tabs = DrawerTab.parse(getString(DRAWER_TABS, null))
        }

        when (key.firstOrNull()) {
            DRAWER_TABS_ENABLED, DRAWER_TABS_AT_BOTTOM -> mainHandler.post { applyLive() }
            DRAWER_TABS -> mainHandler.post { onTabsChanged() }
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        DebugRecorder.registerCapture("appsSourceRef") { tabsEnabled }

        val containerClass = findClass(
            "com.android.launcher3.allapps.ActivityAllAppsContainerView",
            suppressError = true
        ) ?: return

        paneClass = findClass(
            $$"com.android.launcher3.allapps.ActivityAllAppsContainerView$LegacyAllAppsPane",
            suppressError = true
        )

        containerClass
            .hookConstructor()
            .runAfter { param -> containerRef = WeakReference(param.thisObject as ViewGroup) }

        (paneClass ?: containerClass)
            .hookMethod("setupHeader")
            .suppressError()
            .runBefore { param ->
                val state = param.thisObject
                savedUsingTabs = state.getFieldSilently("mUsingTabs") == true
                bindingTakeover = isWorkTakeover(state)

                if (bindingTakeover) {
                    overridingUsingTabs = true
                    state.setField("mUsingTabs", false)
                }
            }
            .runAfter { param ->
                if (overridingUsingTabs) {
                    param.thisObject.setField("mUsingTabs", savedUsingTabs)
                    overridingUsingTabs = false
                }
            }

        containerClass
            .hookMethod("layoutBelowSearchContainer", "alignParentTop")
            .suppressError()
            .runBefore { param ->
                val view = param.args.getOrNull(0) as? View ?: return@runBefore
                if (view.tag == DrawerSearchbar.PROBE_TAG) return@runBefore
                val container = param.thisObject

                if (param.args.getOrNull(1) == true &&
                    view !== container.tabsState().getFieldSilently("mHeader") &&
                    barActive &&
                    tabs.any { it.type == DrawerTab.Type.WORK && !it.hidden }
                ) {
                    param.args[1] = false
                    view.setPadding(view.paddingLeft, 0, view.paddingRight, view.paddingBottom)
                }
            }
            .runAfter { param ->
                if (!barActive) return@runAfter

                val view = param.args.getOrNull(0) as? View ?: return@runAfter
                if (view.tag == DrawerSearchbar.PROBE_TAG) return@runAfter
                val container = param.thisObject as ViewGroup
                val layoutParams = view.layoutParams as? RelativeLayout.LayoutParams ?: return@runAfter

                if (view.javaClass.name.contains("SearchRecyclerView")) return@runAfter

                if (view === container.tabsState().getFieldSilently("mHeader")) {
                    attachTabBar(container, layoutParams)
                }

                if (!tabsAtBottom) {
                    layoutParams.topMargin += barHeight(container)
                    view.layoutParams = layoutParams
                }
            }

        findClass($$"com.android.launcher3.allapps.ActivityAllAppsContainerView$AdapterHolder", suppressError = true)
            .hookMethod("applyPadding")
            .suppressError()
            .runAfter { param ->
                if (!barActive || !tabsAtBottom) return@runAfter
                val list = param.thisObject.getFieldSilently("mRecyclerView") as? View ?: return@runAfter
                val container = containerRef?.get() ?: return@runAfter
                val extra = barHeight(container) + container.context.dp(BAR_BOTTOM_GAP_DP)

                list.setPadding(list.paddingLeft, list.paddingTop, list.paddingRight, list.paddingBottom + extra)
            }

        containerClass
            .hookMethod("setInsets", "dispatchApplyWindowInsets")
            .suppressError()
            .runAfter { param ->
                if (barActive && tabsAtBottom) updateBottomMargin(param.thisObject as ViewGroup)
            }

        containerClass
            .hookMethod("reset")
            .suppressError()
            .runAfter {
                if (!tabsEnabled) return@runAfter
                val first = visibleTabs().firstOrNull() ?: return@runAfter
                if (first.id != selectedTab()?.id) selectTab(first)
            }

        containerClass
            .hookMethod("onActivePageChanged")
            .suppressError()
            .runAfter { param ->
                val container = param.thisObject
                if (!isWorkTakeover(container.tabsState())) return@runAfter

                val page = param.args.getOrNull(0) as? Int ?: return@runAfter
                val selected = selectedTab()

                if (page == 1 && selected?.type != DrawerTab.Type.WORK) {
                    visibleTabs().firstOrNull { it.type == DrawerTab.Type.WORK }
                        ?.let { selectTab(it, fromPager = true) }
                } else if (page == 0 && selected?.type == DrawerTab.Type.WORK) {
                    val fallback = visibleTabs().firstOrNull { it.id == lastPersonalTabId }
                        ?: visibleTabs().firstOrNull { it.type != DrawerTab.Type.WORK }
                    fallback?.let { selectTab(it, fromPager = true) }
                }
            }

        containerClass
            .hookMethod("onInterceptTouchEvent")
            .suppressError()
            .runBefore { param ->
                val event = param.args.getOrNull(0) as? MotionEvent ?: return@runBefore
                handleSwipe(param.thisObject as ViewGroup, event)
            }

        findClass("com.android.launcher3.allapps.AllAppsStore", suppressError = true)
            .hookMethod("setApps", "notifyUpdate")
            .suppressError()
            .runAfter {
                applicationInfoCache.clear()
                mainHandler.post { tabBar?.let { refreshBar() } }
            }

        findClass("com.android.launcher3.allapps.AlphabeticalAppsList", suppressError = true)
            .hookMethod("onAppsUpdated")
            .suppressError()
            .runBefore { param ->
                val list = param.thisObject
                if (!barActive || list.getFieldSilently("mAllAppsStore") == null) return@runBefore

                val tab = selectedTab()?.takeIf { it.filtersApps } ?: return@runBefore

                @Suppress("UNCHECKED_CAST")
                val original = list.getFieldSilently("mItemFilter") as? Predicate<Any?>
                val tabFilter = Predicate<Any?> { info -> info.matchesTab(tab) }

                list.stashOriginalFilter(original ?: NO_FILTER)
                list.setField("mItemFilter", original?.and(tabFilter) ?: tabFilter)
            }
            .runAfter { param ->
                val list = param.thisObject
                val original = list.takeOriginalFilter() ?: return@runAfter
                list.setField("mItemFilter", original.takeIf { it !== NO_FILTER })
            }
    }

    private fun Any.tabsState(): Any =
        if (paneClass != null) getFieldSilently("mPane") ?: this else this

    private fun isWorkTakeover(state: Any): Boolean {
        val hasWorkProfile = if (overridingUsingTabs) {
            savedUsingTabs
        } else {
            state.getFieldSilently("mUsingTabs") == true
        }

        return barActive && hasWorkProfile &&
                tabs.any { it.type == DrawerTab.Type.WORK && !it.hidden }
    }

    private fun hasWorkProfile(): Boolean {
        val container = containerRef?.get() ?: return false
        return if (overridingUsingTabs) savedUsingTabs else container.tabsState().getFieldSilently("mUsingTabs") == true
    }

    private fun applyLive() {
        val container = containerRef?.get() ?: return

        if (hasWorkProfile()) {
            restartLauncher(mContext)
            return
        }

        tabBar?.let { (it.parent as? ViewGroup)?.removeView(it) }
        tabBar = null
        appsSourceRef = null

        container.callMethodSilently("rebindAdapters", true)
        (container.getFieldSilently("mAH") as? List<*>)?.forEach { it.callMethodSilently("applyPadding") }
        refreshLists(container)
        container.requestLayout()
    }

    private fun onTabsChanged() {
        val container = containerRef?.get() ?: return
        if (!barActive) return

        if (hasWorkProfile() && isWorkTakeover(container.tabsState()) != bindingTakeover) {
            restartLauncher(mContext)
            return
        }

        refreshBar()
        refreshLists(container)
    }

    private fun visibleTabs(): List<DrawerTab> {
        val apps = personalApps()

        return tabs.filter { tab ->
            when {
                tab.hidden -> false
                tab.type == DrawerTab.Type.WORK -> hasWorkProfile()
                tab.filtersApps -> apps.any { it.matchesTab(tab) }
                else -> true
            }
        }
    }

    private fun selectedTab(): DrawerTab? {
        val visible = visibleTabs()
        return visible.firstOrNull { it.id == selectedTabId } ?: visible.firstOrNull()
    }

    private fun personalApps(): List<Any> {
        val store = containerRef?.get()?.getFieldSilently("mAllAppsStore") ?: return emptyList()
        val apps = (store.getFieldSilently("mApps") ?: store.callMethodSilently("getApps")) as? Array<*>
            ?: return emptyList()
        val myUser = Process.myUserHandle()

        return apps.filterNotNull().filter { (it.getFieldSilently("user") as? UserHandle ?: myUser) == myUser }
    }

    private fun Any?.matchesTab(tab: DrawerTab): Boolean {
        val component = this.getFieldSilently("componentName") as? ComponentName
            ?: this.callMethodSilently("getTargetComponent") as? ComponentName
            ?: return false

        return tab.matches(component.packageName, applicationInfo(component.packageName))
    }

    private fun applicationInfo(packageName: String): ApplicationInfo? {
        val cached = applicationInfoCache.getOrPut(packageName) {
            runCatching { mContext.packageManager.getApplicationInfo(packageName, 0) }
                .getOrNull() ?: noApplicationInfo
        }
        return cached as? ApplicationInfo
    }

    private fun selectTab(tab: DrawerTab, fromPager: Boolean = false) {
        val container = containerRef?.get() ?: return
        val changed = tab.id != selectedTab()?.id

        selectedTabId = tab.id
        if (tab.type != DrawerTab.Type.WORK) lastPersonalTabId = tab.id

        tabBar?.setTabs(visibleTabs(), tab.id)

        if (!fromPager && isWorkTakeover(container.tabsState())) {
            val pager = container.tabsState().getFieldSilently("mViewPager")
            val targetPage = if (tab.type == DrawerTab.Type.WORK) 1 else 0
            if (pager.callMethodSilently("getCurrentPage") != targetPage) {
                pager.callMethodSilently("snapToPage", targetPage)
            }
        }

        if (changed) refreshLists(container)
    }

    private fun refreshLists(container: Any) {
        (container.getFieldSilently("mAH") as? List<*>)?.forEach { holder ->
            holder.getFieldSilently("mAppsList").callMethodSilently("onAppsUpdated")
            holder.getFieldSilently("mRecyclerView")?.callMethodSilently("scrollToTop")
        }
    }

    private fun attachTabBar(container: ViewGroup, headerParams: RelativeLayout.LayoutParams) {
        val header = container.tabsState().getFieldSilently("mHeader") as? View
        val nativeStrip = header.getFieldSilently("mTabLayout") as? ViewGroup

        val bar = tabBar?.takeIf { it.parent === container } ?: TabBar(container.context, nativeStrip).also { bar ->
            (tabBar?.parent as? ViewGroup)?.removeView(tabBar)
            tabBar = bar
            container.addView(bar)
            header?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                alignWithNativeTabs(container, bar)
            }
            container.viewTreeObserver.addOnPreDrawListener {
                if (tabBar === bar && container.isShown) syncBar(container, bar)
                true
            }
        }

        bar.layoutParams = if (tabsAtBottom) {
            RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeight(container)).apply {
                addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
                bottomMargin = bottomMargin(container)
            }
        } else {
            RelativeLayout.LayoutParams(headerParams).apply {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = barHeight(container)
                leftMargin = 0
                rightMargin = 0
            }
        }

        appsSourceRef = null
        alignWithNativeTabs(container, bar)
        refreshBar()
    }

    private fun bottomMargin(container: ViewGroup): Int {
        val insets = container.getFieldSilently("mInsets") as? Rect
        return (insets?.bottom ?: 0) + container.context.dp(BAR_BOTTOM_GAP_DP)
    }

    private fun updateBottomMargin(container: ViewGroup) {
        val bar = tabBar?.takeIf { it.parent === container } ?: return
        val params = bar.layoutParams as? RelativeLayout.LayoutParams ?: return
        val margin = bottomMargin(container)
        if (params.bottomMargin == margin) return

        params.bottomMargin = margin
        bar.layoutParams = params
    }

    private fun appsSource(container: ViewGroup): View? {
        appsSourceRef?.get()?.takeIf { it.parent != null }?.let { return it }

        val source = container.callMethodSilently("getAppsRecyclerViewContainer") as? View
            ?: container.tabsState().getFieldSilently("mViewPager") as? View
            ?: (container.getFieldSilently("mAH") as? List<*>)?.firstOrNull()?.getFieldSilently("mRecyclerView") as? View
        appsSourceRef = source?.let { WeakReference(it) }
        return source
    }

    private var searchShown = 1f
    private var lastSearching = false
    private var searchAnimator: ValueAnimator? = null

    private fun updateSearchFade(container: ViewGroup) {
        val searching = container.getFieldSilently("mIsSearching") == true
        if (searching == lastSearching) return
        lastSearching = searching

        searchAnimator?.cancel()
        searchAnimator = ValueAnimator.ofFloat(searchShown, if (searching) 0f else 1f).apply {
            duration = SEARCH_FADE_MS
            addUpdateListener {
                searchShown = it.animatedValue as Float
                container.invalidate()
            }
            start()
        }
    }

    private fun syncBar(container: ViewGroup, bar: TabBar) {
        if (visibleTabs().size <= 1) {
            if (bar.visibility != View.GONE) bar.visibility = View.GONE
            return
        }

        val source = appsSource(container)
        updateSearchFade(container)
        val sourceAlpha = if (source == null || source.visibility == View.VISIBLE) source?.alpha ?: 1f else 0f
        val alpha = sourceAlpha * searchShown
        val visibility = if (alpha > 0f) View.VISIBLE else View.INVISIBLE

        if (bar.alpha != alpha) bar.alpha = alpha
        if (bar.visibility != visibility) bar.visibility = visibility

        if (!tabsAtBottom) {
            val header = container.tabsState().getFieldSilently("mHeader") as? View
            val translation = (header?.paddingTop ?: 0) + (header?.translationY ?: 0f)
            if (bar.translationY != translation) bar.translationY = translation
        }
    }

    private fun alignWithNativeTabs(container: ViewGroup, bar: TabBar) {
        val header = container.tabsState().getFieldSilently("mHeader") as? ViewGroup
        val nativeStrip = header.getFieldSilently("mTabLayout") as? View
        val fallback = container.context.dp(16)

        if (header == null || nativeStrip == null || header.width == 0) {
            bar.setContentPadding(fallback, fallback)
            return
        }

        val margins = nativeStrip.layoutParams as? ViewGroup.MarginLayoutParams
        val available = header.width - header.paddingLeft - header.paddingRight -
                (margins?.leftMargin ?: 0) - (margins?.rightMargin ?: 0)

        nativeStrip.measure(
            View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(nativeStrip.layoutParams?.height?.coerceAtLeast(0) ?: 0, View.MeasureSpec.EXACTLY)
        )

        val inset = ((available - nativeStrip.measuredWidth) / 2).coerceAtLeast(0)
        val headerLocation = IntArray(2).also { header.getLocationInWindow(it) }
        val containerLocation = IntArray(2).also { container.getLocationInWindow(it) }
        val headerLeft = headerLocation[0] - containerLocation[0]
        val headerRight = containerLocation[0] + container.width - (headerLocation[0] + header.width)

        bar.setContentPadding(
            headerLeft + header.paddingLeft + (margins?.leftMargin ?: 0) + inset,
            headerRight + header.paddingRight + (margins?.rightMargin ?: 0) + inset
        )
    }

    private fun refreshBar() {
        val bar = tabBar ?: return
        val visible = visibleTabs()
        bar.setTabs(visible, selectedTab()?.id)
        containerRef?.get()?.let { syncBar(it, bar) }
    }

    private fun handleSwipe(container: ViewGroup, event: MotionEvent) {
        if (!barActive || tabBar == null || hasWorkProfile()) return

        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val bar = tabBar!!
            swipeStartedOnBar = event.y >= bar.top && event.y <= bar.bottom
        }
        if (swipeStartedOnBar) return

        val detector = gestureDetector ?: GestureDetector(
            container.context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    if (abs(velocityX) < container.context.dp(800) || abs(velocityX) < abs(velocityY) * 2) {
                        return false
                    }
                    if (tabBar?.visibility != View.VISIBLE) return false

                    val rtl = container.layoutDirection == View.LAYOUT_DIRECTION_RTL
                    val step = if ((velocityX < 0) != rtl) 1 else -1
                    val visible = visibleTabs()
                    val index = visible.indexOfFirst { it.id == selectedTab()?.id }
                    val target = visible.getOrNull(index + step) ?: return false

                    container.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    selectTab(target)
                    return true
                }
            }
        ).also { gestureDetector = it }

        detector.onTouchEvent(event)
    }

    private fun Any.stashOriginalFilter(value: Any) {
        setExtraField(ORIGINAL_FILTER_KEY, value)
    }

    private fun Any.takeOriginalFilter(): Any? = removeExtraField(ORIGINAL_FILTER_KEY)

    private fun barHeight(container: ViewGroup): Int {
        val nativeStrip = container.tabsState().getFieldSilently("mHeader").getFieldSilently("mTabLayout") as? View
        val tabHeight = nativeStrip?.layoutParams?.height?.takeIf { it > 0 }
            ?: container.context.dp(CHIP_HEIGHT_DP + 8)
        return tabHeight + container.context.dp(BAR_BOTTOM_GAP_DP)
    }

    @SuppressLint("ViewConstructor")
    private inner class TabBar(context: Context, nativeStrip: ViewGroup?) : FrameLayout(context) {

        private val template = nativeStrip?.getChildAt(0) as? TextView
        private val track = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        private val scroller = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            isFillViewport = true
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(context.dp(16))
            addView(track, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
        private val trackFrame = FrameLayout(context).apply {
            background = nativeStrip?.background?.constantState?.newDrawable(context.resources, context.theme)?.mutate()
                ?: GradientDrawable().apply {
                    cornerRadius = context.dp(CHIP_HEIGHT_DP).toFloat()
                    setColor(
                        themeColor(
                            android.R.color.system_neutral2_800,
                            android.R.color.system_neutral2_100
                        )
                    )
                }

            if (nativeStrip?.background != null) {
                setPadding(nativeStrip.paddingLeft, nativeStrip.paddingTop, nativeStrip.paddingRight, nativeStrip.paddingBottom)
            } else {
                val inset = context.dp(4)
                setPadding(inset, inset, inset, inset)
            }

            clipToOutline = true
            addView(scroller, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> matchTabRadius() }
        }
        private var currentIds: List<String> = emptyList()
        private var currentSelected: String? = null

        init {
            addView(trackFrame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        fun setContentPadding(left: Int, right: Int) {
            if (paddingLeft != left || paddingRight != right) {
                setPadding(left, 0, right, context.dp(BAR_BOTTOM_GAP_DP))
            }
        }

        fun setTabs(visible: List<DrawerTab>, selectedId: String?) {
            val ids = visible.map { it.id + "|" + it.displayName(modRes) }
            val rebuild = ids != currentIds

            if (rebuild) {
                track.removeAllViews()
                visible.forEach { tab ->
                    track.addView(
                        createTab(tab),
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            1f
                        )
                    )
                }
                currentIds = ids
                trackFrame.post { matchTabRadius() }
            }

            if (rebuild || selectedId != currentSelected) {
                currentSelected = selectedId

                for (i in 0 until track.childCount) {
                    val tab = track.getChildAt(i) as TextView
                    tab.isSelected = tab.tag == selectedId
                    if (template == null) styleFallback(tab, tab.isSelected)
                }

                (0 until track.childCount).map { track.getChildAt(it) }
                    .firstOrNull { it.tag == selectedId }
                    ?.let { tab ->
                        scroller.post {
                            scroller.smoothScrollTo(tab.left - (scroller.width - tab.width) / 2, 0)
                        }
                    }
            }

        }

        private fun matchTabRadius() {
            val height = trackFrame.height
            if (height == 0) return

            var outerRadius = height / 2f
            trackFrame.background?.forEachGradient { gradient ->
                val radius = gradient.cornerRadii?.firstOrNull() ?: gradient.cornerRadius
                outerRadius = minOf(radius, height / 2f)
            }

            val innerHeight = height - trackFrame.paddingTop - trackFrame.paddingBottom
            val innerRadius = (outerRadius - trackFrame.paddingTop)
                .coerceAtLeast(context.dp(MIN_TAB_RADIUS_DP).toFloat())
                .coerceAtMost(innerHeight / 2f)

            for (i in 0 until track.childCount) {
                track.getChildAt(i).background?.forEachGradient { it.cornerRadius = innerRadius }
            }
        }

        private fun createTab(tab: DrawerTab): TextView {
            return TextView(context).apply {
                tag = tab.id
                text = tab.displayName(modRes)
                gravity = Gravity.CENTER
                maxLines = 1
                isClickable = true
                isFocusable = true

                if (template != null) {
                    background = template.background?.constantState?.newDrawable(context.resources, context.theme)?.mutate()
                    setTextColor(template.textColors)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, template.textSize)
                    typeface = template.typeface
                    letterSpacing = template.letterSpacing
                    isAllCaps = template.transformationMethod != null
                    setPadding(
                        maxOf(template.paddingLeft, context.dp(16)),
                        template.paddingTop,
                        maxOf(template.paddingRight, context.dp(16)),
                        template.paddingBottom
                    )
                } else {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setPadding(context.dp(16), 0, context.dp(16), 0)
                }

                setOnClickListener {
                    if (tab.id != selectedTab()?.id) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        selectTab(tab)
                    }
                }
            }
        }

        private fun styleFallback(tab: TextView, selected: Boolean) {
            tab.background = if (selected) {
                GradientDrawable().apply {
                    cornerRadius = context.dp(CHIP_HEIGHT_DP).toFloat()
                    setColor(
                        themeColor(
                            android.R.color.system_accent1_200,
                            android.R.color.system_accent1_600
                        )
                    )
                }
            } else {
                null
            }

            tab.setTextColor(
                if (selected) {
                    themeColor(
                        android.R.color.system_accent1_800,
                        android.R.color.system_accent1_0
                    )
                } else {
                    themeColor(
                        android.R.color.system_neutral1_100,
                        android.R.color.system_neutral1_800
                    )
                }
            )
        }

        private fun themeColor(nightRes: Int, dayRes: Int): Int {
            val night = context.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

            return context.getColor(if (night) nightRes else dayRes)
        }
    }

    private fun Drawable.forEachGradient(action: (GradientDrawable) -> Unit) {
        when (this) {
            is GradientDrawable -> action(this)
            is LayerDrawable -> for (i in 0 until numberOfLayers) getDrawable(i)?.forEachGradient(action)
            is DrawableWrapper -> drawable?.forEachGradient(action)
            is DrawableContainer -> (constantState as? DrawableContainer.DrawableContainerState)
                ?.children
                ?.forEach { it?.forEachGradient(action) }
        }
    }

    private fun Context.dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    companion object {
        private var instance: WeakReference<AppDrawerTabs>? = null

        fun activeTabId(): String? = instance?.get()?.takeIf { it.barActive }?.selectedTab()
            ?.takeIf { it.type != DrawerTab.Type.ALL }?.id

        fun shownTabBar(): View? = instance?.get()?.takeIf { it.barActive }?.tabBar
            ?.takeIf { it.isShown && it.alpha > 0f && it.height > 0 }

        private const val SEARCH_FADE_MS = 200L
        private const val BAR_BOTTOM_GAP_DP = 8
        private const val CHIP_HEIGHT_DP = 36
        private const val MIN_TAB_RADIUS_DP = 4
        private const val ORIGINAL_FILTER_KEY = "plenhanced_drawer_tab_filter"
        private val NO_FILTER = Any()
    }
}
