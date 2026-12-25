package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.app.Activity
import android.app.Dialog
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableContainer
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ScaleDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.VectorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewParent
import android.view.ViewTreeObserver
import android.widget.AdapterView
import android.widget.AnalogClock
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_CORNER
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_MARGIN
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_PADDING_BOTTOM
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_PADDING_TOP
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_STYLE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_POPUP_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_POPUP_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_POPUP_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_TINT_COLOR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_SEARCH_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_SEARCH_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_SEARCH_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LAUNCHER_HIDE_PAGE_INDICATOR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.OPTIONS_POPUP_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.OPTIONS_POPUP_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.OPTIONS_POPUP_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SEARCH_BAR_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SEARCH_BAR_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SEARCH_BAR_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SEARCH_PILL_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SEARCH_PILL_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SEARCH_PILL_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMARTSPACE_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMARTSPACE_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMARTSPACE_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.WIDGET_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.WIDGET_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.WIDGET_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.WIDGET_CLEAR_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.PanelBackground
import com.drdisagree.pixellauncherenhanced.data.glass.GlassShader
import com.drdisagree.pixellauncherenhanced.data.glass.GlassStyle
import com.drdisagree.pixellauncherenhanced.data.glass.GlassTarget
import com.drdisagree.pixellauncherenhanced.data.glass.PerThread
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.reloadLauncher
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.BatterySaverHelper
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.BlurPanel
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.BlurPanelDrawable
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.FolderFrost
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.ResourceIds
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.WallpaperGlass
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.removeExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getStaticFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.liveItems
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs

class BlurPanels(context: Context) : ModPack(context) {

    private var dockBlurRadius = 0
    private var batterySaver = BatterySaverHelper.Config()
    private class Scratch {
        val batterySaverPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val batterySaverPath = Path()
        val windowLocation = IntArray(2)
        val maskBounds = Rect()
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val popupFrostBounds = Rect()
        val popupFrostRect = RectF()
        val popupFrostPath = Path()
        val popupFrostPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val popupJoinArrowPath = Path()
        val pillAnchor = RectF()
        val rect = RectF()
        val panelRadii = FloatArray(8)
        val shadowRect = RectF()
        val shadowRadii = FloatArray(8)
        val shadowPath = Path()
        val panelFrame = RectF()
        val frameBounds = RectF()
        val sourceBounds = RectF()
        val imageRect = RectF()
        val contentRect = RectF()
        val dockMembership = WeakHashMap<View, Pair<WeakReference<ViewParent>, Boolean>>()
    }

    private val scratches = PerThread { Scratch() }
    private val scratch: Scratch get() = scratches.get()
    private val batterySaverPaint get() = scratch.batterySaverPaint
    private val batterySaverPath get() = scratch.batterySaverPath
    private var dockBlurTint = 0
    private var dockTintWidgetColor = false
    private var dockLiquid = false
    private var dockStyle = GlassStyle.DEFAULT
    private var widgetStyle = GlassStyle.DEFAULT
    private var searchStyle = GlassStyle.DEFAULT
    private var drawerSearchStyle = GlassStyle.DEFAULT
    private var widgetLiquid = false
    private var dockBlurCorner = DEFAULT_DOCK_CORNER
    private var dockAttached = false
    private var dockBlurMargin = DEFAULT_DOCK_MARGIN
    private var dockPaddingTop = DOCK_PADDING
    private var dockPaddingBottom = DOCK_PADDING
    private var customPaddingTop = false
    private var customPaddingBottom = false
    private var hidePageIndicator = false
    private val windowLocation get() = scratch.windowLocation
    private val maskBounds get() = scratch.maskBounds
    private val tintPaint get() = scratch.tintPaint
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val popupFrostBounds get() = scratch.popupFrostBounds
    private val popupFrostRect get() = scratch.popupFrostRect
    private val popupFrostPath get() = scratch.popupFrostPath
    private val popupFrostPaint get() = scratch.popupFrostPaint
    private val popupJoinMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val popupJoinArrowPath get() = scratch.popupJoinArrowPath
    private var widgetBlurRadius = 0
    private var widgetBlurTint = 0
    private var widgetClearBackground = false
    private var searchBlurRadius = 0
    private var searchBlurTint = 0
    private var searchLiquid = false
    private var searchGlass = false
    private var pillGlass = false
    private var pillLiquid = false
    private var pillBlurRadius = 0
    private var pillBlurTint = 0
    private var pillStyle = GlassStyle.DEFAULT
    private val pillAnchor get() = scratch.pillAnchor
    private var drawerSearchGlass = false
    private var drawerSearchLiquid = false
    private var drawerSearchBlurRadius = 0
    private var drawerSearchBlurTint = 0
    private var smartspaceGlass = false
    private var smartspaceLiquid = false
    private var smartspaceBlurRadius = 0
    private var smartspaceBlurTint = 0
    private var smartspaceStyle = GlassStyle.DEFAULT
    private var appPopupGlass = false
    private var appPopupLiquid = false
    private var appPopupBlurRadius = 0
    private var appPopupBlurTint = 0
    private var appPopupStyle = GlassStyle.DEFAULT
    private var optionsPopupGlass = false
    private var optionsPopupLiquid = false
    private var optionsPopupBlurRadius = 0
    private var optionsPopupBlurTint = 0
    private var optionsPopupStyle = GlassStyle.DEFAULT
    private val popupContainerClass: Class<*>? by lazy {
        findClass("com.android.launcher3.popup.PopupContainer", suppressError = true)
    }
    private val optionsPopupClass: Class<*>? by lazy {
        findClass("com.android.launcher3.views.OptionsPopupView", suppressError = true)
    }
    private val composeViewClass: Class<*>? by lazy {
        findClass("androidx.compose.ui.platform.ComposeView", suppressError = true)
    }
    private val optionsDialogPopupClass: Class<*>? by lazy {
        findClass("com.google.android.apps.nexuslauncher.customize.OptionsPopupDialog\$PopupView", suppressError = true)
    }
    private val composeCornerDp: Float? by lazy {
        findClass("com.android.launcher3.popup.ui.ComposePopupStyles", suppressError = true)
            .getStaticFieldSilently("popupCornerRadius") as? Float
    }
    private val smartspaceCardClasses: List<Class<*>> by lazy {
        listOfNotNull(
            findClass("com.google.android.systemui.smartspace.BcSmartspaceCard", suppressError = true),
            findClass("com.google.android.systemui.smartspace.uitemplate.BaseTemplateCard", suppressError = true)
        )
    }
    private var installingSearchPanel = false
    private var widgetGlass = false
    private var widgetHostClass: Class<*>? = null
    private val qsbHostClass: Class<*>? by lazy {
        findClass("com.android.launcher3.qsb.QsbWidgetHostView", suppressError = true)
    }
    private val hotseatClass: Class<*>? by lazy { findClass("com.android.launcher3.Hotseat", suppressError = true) }
    private val hosts: MutableSet<View> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val rect get() = scratch.rect
    private val panelRadii get() = scratch.panelRadii
    private val shadowRect get() = scratch.shadowRect
    private val shadowRadii get() = scratch.shadowRadii
    private val shadowPath get() = scratch.shadowPath
    private val panelFrame get() = scratch.panelFrame
    private val frameBounds get() = scratch.frameBounds
    private val sourceBounds get() = scratch.sourceBounds
    private val imageRect get() = scratch.imageRect
    private val contentRect get() = scratch.contentRect
    private var dockPanelOn = false
    private var wallpaperIsLight: Boolean? = null
    private var wallpaperListenerRegistered = false
    private var wallpaperChecked = false

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            val dockBackground = PanelBackground.supported(getString(DOCK_BACKGROUND, BACKGROUND_OFF))
            val dockEnabled = dockBackground != BACKGROUND_OFF
            dockPanelOn = dockEnabled
            dockBlurRadius = if (dockEnabled) getSliderInt(DOCK_BLUR_RADIUS, DEFAULT_BLUR) else 0
            dockBlurTint = if (dockEnabled) getSliderInt(DOCK_BLUR_TINT, DEFAULT_TINT) else 0
            dockLiquid = dockBackground == BACKGROUND_LIQUID
            dockStyle = GlassTarget.DOCK.readStyle(this::getSliderInt, this::getInt)
            dockTintWidgetColor = getString(DOCK_BLUR_TINT_COLOR, TINT_FOLDER) == TINT_WIDGET
            dockBlurCorner = getSliderInt(DOCK_BLUR_CORNER, DEFAULT_DOCK_CORNER)
            dockAttached = getString(DOCK_BLUR_STYLE, STYLE_FLOATING) == STYLE_ATTACHED
            dockBlurMargin = getSliderInt(DOCK_BLUR_MARGIN, DEFAULT_DOCK_MARGIN)
            dockPaddingTop = getSliderInt(DOCK_BLUR_PADDING_TOP, DOCK_PADDING)
            dockPaddingBottom = getSliderInt(DOCK_BLUR_PADDING_BOTTOM, DOCK_PADDING)
            customPaddingTop = dockPaddingTop != DOCK_PADDING
            customPaddingBottom = dockPaddingBottom != DOCK_PADDING
            hidePageIndicator = getBoolean(LAUNCHER_HIDE_PAGE_INDICATOR, false)
            val widgetBackground = PanelBackground.supported(getString(WIDGET_BACKGROUND, BACKGROUND_OFF))
            val widgetEnabled = widgetBackground != BACKGROUND_OFF
            widgetBlurRadius = if (widgetEnabled) getSliderInt(WIDGET_BLUR_RADIUS, DEFAULT_BLUR) else 0
            widgetBlurTint = if (widgetEnabled) getSliderInt(WIDGET_BLUR_TINT, DEFAULT_TINT) else 0
            widgetLiquid = widgetBackground == BACKGROUND_LIQUID
            widgetStyle = GlassTarget.WIDGETS.readStyle(this::getSliderInt, this::getInt)
            widgetGlass = widgetEnabled
            widgetClearBackground = widgetEnabled || getBoolean(WIDGET_CLEAR_BACKGROUND, false)
            val searchBackground = PanelBackground.supported(getString(SEARCH_BAR_BACKGROUND, BACKGROUND_OFF))
            val searchEnabled = searchBackground != BACKGROUND_OFF
            searchBlurRadius = if (searchEnabled) getSliderInt(SEARCH_BAR_BLUR_RADIUS, DEFAULT_BLUR) else 0
            searchBlurTint = if (searchEnabled) getSliderInt(SEARCH_BAR_BLUR_TINT, DEFAULT_TINT) else 0
            searchLiquid = searchBackground == BACKGROUND_LIQUID
            searchStyle = GlassTarget.SEARCH_BAR.readStyle(this::getSliderInt, this::getInt)
            searchGlass = searchEnabled
            val pillBackground = PanelBackground.supported(getString(SEARCH_PILL_BACKGROUND, BACKGROUND_OFF))
            pillGlass = pillBackground != BACKGROUND_OFF
            pillLiquid = pillBackground == BACKGROUND_LIQUID
            pillStyle = GlassTarget.SEARCH_PILL.readStyle(this::getSliderInt, this::getInt)
            pillBlurRadius = getSliderInt(SEARCH_PILL_BLUR_RADIUS, DEFAULT_BLUR)
            pillBlurTint = getSliderInt(SEARCH_PILL_BLUR_TINT, DEFAULT_TINT)
            val drawerSearchBackground = PanelBackground.supported(getString(DRAWER_SEARCH_BACKGROUND, BACKGROUND_OFF))
            drawerSearchGlass = drawerSearchBackground != BACKGROUND_OFF
            drawerSearchLiquid = drawerSearchBackground == BACKGROUND_LIQUID
            drawerSearchStyle = GlassTarget.DRAWER_SEARCH.readStyle(this::getSliderInt, this::getInt)
            drawerSearchBlurRadius = getSliderInt(DRAWER_SEARCH_BLUR_RADIUS, DEFAULT_BLUR)
            drawerSearchBlurTint = getSliderInt(DRAWER_SEARCH_BLUR_TINT, DEFAULT_TINT)
            val smartspaceBackground = PanelBackground.supported(getString(SMARTSPACE_BACKGROUND, BACKGROUND_OFF))
            smartspaceGlass = smartspaceBackground != BACKGROUND_OFF
            smartspaceLiquid = smartspaceBackground == BACKGROUND_LIQUID
            smartspaceStyle = GlassTarget.SMARTSPACE.readStyle(this::getSliderInt, this::getInt)
            smartspaceBlurRadius = getSliderInt(SMARTSPACE_BLUR_RADIUS, DEFAULT_BLUR)
            smartspaceBlurTint = getSliderInt(SMARTSPACE_BLUR_TINT, DEFAULT_TINT)
            val appPopupBackground = PanelBackground.supported(getString(APP_POPUP_BACKGROUND, BACKGROUND_OFF))
            appPopupGlass = appPopupBackground != BACKGROUND_OFF
            appPopupLiquid = appPopupBackground == BACKGROUND_LIQUID
            appPopupStyle = GlassTarget.APP_POPUP.readStyle(this::getSliderInt, this::getInt)
            appPopupBlurRadius = getSliderInt(APP_POPUP_BLUR_RADIUS, DEFAULT_BLUR)
            appPopupBlurTint = getSliderInt(APP_POPUP_BLUR_TINT, DEFAULT_TINT)
            val optionsPopupBackground = PanelBackground.supported(getString(OPTIONS_POPUP_BACKGROUND, BACKGROUND_OFF))
            optionsPopupGlass = optionsPopupBackground != BACKGROUND_OFF
            optionsPopupLiquid = optionsPopupBackground == BACKGROUND_LIQUID
            optionsPopupStyle = GlassTarget.OPTIONS_POPUP.readStyle(this::getSliderInt, this::getInt)
            optionsPopupBlurRadius = getSliderInt(OPTIONS_POPUP_BLUR_RADIUS, DEFAULT_BLUR)
            optionsPopupBlurTint = getSliderInt(OPTIONS_POPUP_BLUR_TINT, DEFAULT_TINT)
            batterySaver = BatterySaverHelper.readConfig(this)
        }

        if (BatterySaverHelper.isBatterySaverKey(key.firstOrNull())) {
            hostSnapshot().forEach { it.post { it.refreshPanelHost() } }
            return
        }

        when (key.firstOrNull()) {
            DOCK_BLUR_RADIUS,
            DOCK_BLUR_TINT,
            DOCK_BLUR_TINT_COLOR,
            DOCK_BLUR_CORNER,
            DOCK_BLUR_STYLE,
            DOCK_BACKGROUND,
            DOCK_BLUR_MARGIN,
            DOCK_BLUR_PADDING_TOP,
            DOCK_BLUR_PADDING_BOTTOM,
            LAUNCHER_HIDE_PAGE_INDICATOR,
            WIDGET_BLUR_RADIUS,
            WIDGET_BLUR_TINT,
            SEARCH_BAR_BLUR_RADIUS,
            SEARCH_BAR_BLUR_TINT,
            SEARCH_PILL_BACKGROUND,
            SEARCH_PILL_BLUR_RADIUS,
            SEARCH_PILL_BLUR_TINT,
            DRAWER_SEARCH_BACKGROUND,
            DRAWER_SEARCH_BLUR_RADIUS,
            DRAWER_SEARCH_BLUR_TINT,
            SMARTSPACE_BACKGROUND,
            SMARTSPACE_BLUR_RADIUS,
            SMARTSPACE_BLUR_TINT,
            APP_POPUP_BACKGROUND,
            APP_POPUP_BLUR_RADIUS,
            APP_POPUP_BLUR_TINT,
            OPTIONS_POPUP_BACKGROUND,
            OPTIONS_POPUP_BLUR_RADIUS,
            OPTIONS_POPUP_BLUR_TINT,
            in PANEL_STYLE_KEYS -> hostSnapshot().forEach { it.post { it.refreshPanelHost() } }

            WIDGET_BACKGROUND,
            SEARCH_BAR_BACKGROUND,
            WIDGET_CLEAR_BACKGROUND -> {
                hostSnapshot().forEach { host ->
                    host.post {
                        if (host is ViewGroup && host.isWidgetHost() && !host.isSkippedSearchBar()) {
                            if (host.panelClear()) {
                                host.clearLargeBackgrounds(host.contentArea())
                            } else {
                                host.restoreClearedBackgrounds()
                            }
                            host.setExtraField(PANEL_TARGET, host.findPanelTargets())
                        }
                        host.background?.invalidateSelf()
                        host.invalidate()
                    }
                }
                reloadLauncher(mContext)
            }
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        BatterySaverHelper.register(mContext) { updatePrefs(BATTERY_SAVER_ENABLED) }

        findClass("com.android.launcher3.CellLayout", suppressError = true)
            .hookMethod("onDraw")
            .suppressError()
            .runAfter { param ->
                val canvas = param.args.getOrNull(0) as? Canvas ?: return@runAfter
                drawWidgetShadows(param.thisObject as ViewGroup, canvas)
            }

        listOf(
            "com.android.quickstep.util.BaseDepthControllerImpl",
            "com.android.quickstep.util.BaseDepthController",
            "com.android.launcher3.statehandlers.DepthController"
        ).forEach { className ->
            findClass(className, suppressError = true)
                .hookMethod("applyDepthAndBlur")
                .suppressError()
                .runAfter { param ->
                    val current = param.thisObject.getFieldSilently("mCurrentBlur") as? Int ?: return@runAfter
                    val max = param.thisObject.getFieldSilently("mMaxBlurRadius") as? Int ?: return@runAfter
                    BlurPanel.setLauncherBlur(if (max > 0) current.toFloat() / max else 0f)
                    WallpaperGlass.setDepthBlur(current.toFloat(), max.toFloat())
                }
        }

        findClass("com.android.launcher3.Launcher", suppressError = true)
            .hookMethod("onResume")
            .suppressError()
            .runAfter { param ->
                (param.thisObject as? Activity)?.window?.decorView?.apply {
                    post { BlurPanel.refreshAll() }
                    postDelayed({ BlurPanel.refreshAll() }, RESUME_REFRESH_DELAY)
                }
                registerWallpaperColorsListener()
            }

        findClass("com.android.launcher3.Workspace", suppressError = true)
            .hookMethod("onPageEndTransition")
            .suppressError()
            .runAfter {
                BlurPanel.refreshAllSoon()
            }

        findClass("android.view.View")
            .hookMethod("setLayerType")
            .suppressError()
            .runBefore { param ->
                if (param.args.getOrNull(0) != View.LAYER_TYPE_HARDWARE) return@runBefore
                val blurred = dockBlurRadius > 0 || widgetBlurRadius > 0 || searchBlurRadius > 0
                if (!blurred && !WallpaperGlass.isAvailable()) return@runBefore

                val name = param.thisObject.javaClass.name
                if (LAYERED_CONTAINERS.any { name.endsWith(it) }) {
                    param.args[0] = View.LAYER_TYPE_NONE
                }
            }

        findClass(WallpaperManager::class.java.name)
            .hookMethod("setWallpaperOffsets")
            .suppressError()
            .runAfter { param ->
                (param.args.getOrNull(1) as? Number)?.let { WallpaperGlass.offsetX = it.toFloat() }
                WallpaperGlass.onOffsetsChanged()
            }

        findClass(WallpaperManager::class.java.name)
            .hookMethod("setWallpaperZoomOut")
            .suppressError()
            .runAfter { param ->
                (param.args.getOrNull(1) as? Number)?.let { WallpaperGlass.zoom = it.toFloat() }
                WallpaperGlass.onOffsetsChanged()
            }

        findClass("com.android.launcher3.Hotseat", suppressError = true)
            .hookConstructor()
            .suppressError()
            .runAfter { param ->
                val hotseat = param.thisObject as ViewGroup
                (hotseat.getFieldSilently("mQsb") as? View)?.installSearchPanel()
                hotseat.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(view: View) {
                        hotseat.post { hotseat.installGlassOverlay() }
                    }

                    override fun onViewDetachedFromWindow(view: View) {}
                })
                if (hotseat.isAttachedToWindow) hotseat.post { hotseat.installGlassOverlay() }
            }

        val drawerSearchClass = findClass("com.android.launcher3.allapps.search.AppsSearchContainerLayout", suppressError = true)
        drawerSearchClass
            .hookConstructor()
            .suppressError()
            .runAfter { param -> (param.thisObject as? View)?.installDrawerSearchPanel() }

        if (drawerSearchClass != null) {
            findClass("android.view.View")
                .hookMethod("setBackgroundDrawable")
                .suppressError()
                .runAfter { param ->
                    if (!drawerSearchClass.isInstance(param.thisObject)) return@runAfter
                    (param.thisObject as View).installDrawerSearchPanel()
                }
        }

        if (smartspaceCardClasses.isNotEmpty()) {
            findClass("android.view.View")
                .hookMethod("setBackgroundDrawable")
                .suppressError()
                .runAfter { param ->
                    val view = param.thisObject as View
                    if (view.isSmartspaceBackground()) view.installSmartspacePanel()
                }
        }

        val searchDelegateClass = findClass("com.google.android.apps.nexuslauncher.qsb.SearchDelegateView", suppressError = true)
        searchDelegateClass
            .hookMethod("onAttachedToWindow", "onLayout", "onThemeChanged")
            .suppressError()
            .runAfter { param -> (param.thisObject as? View)?.installSearchPanel() }

        findClass("com.android.launcher3.qsb.QsbLayout", suppressError = true)
            .hookMethod("setUpBackground")
            .suppressError()
            .runAfter { param ->
                val inner = param.thisObject.getFieldSilently("inner") as? View ?: return@runAfter
                (param.thisObject.callMethodSilently("getCornerRadius") as? Float)?.let { inner.setExtraField(SEARCH_CORNER, it) }
                inner.installSearchPanel()
            }

        val qsbOuterClass = findClass("com.android.launcher3.qsb.QsbOuterDrawable", suppressError = true)
        if (qsbOuterClass != null) {
            findClass("android.view.View")
                .hookMethod("setBackgroundDrawable")
                .suppressError()
                .runAfter { param ->
                    if (!qsbOuterClass.isInstance(param.args.getOrNull(0))) return@runAfter
                    (param.thisObject as View).installSearchPanel()
                }
        }

        if (searchDelegateClass != null) {
            findClass("android.view.View")
                .hookMethod("setBackgroundDrawable")
                .suppressError()
                .runAfter { param ->
                    if (param.thisObject.javaClass !== searchDelegateClass) return@runAfter
                    (param.thisObject as View).installSearchPanel()
                }
        }

        findClass("com.android.quickstep.views.FloatingWidgetBackgroundView", suppressError = true)
            .hookMethod("init")
            .suppressError()
            .runAfter { param ->
                val view = param.thisObject as View
                view.installFloatingWidgetPanel()
                if (widgetClearBackground || widgetUsesGlass()) {
                    (view.getFieldSilently("mFallbackDrawable") as? Drawable)?.alpha = 0
                }
            }

        widgetHostClass = findClass(
            "com.android.launcher3.widget.LauncherAppWidgetHostView",
            suppressError = true
        )

        widgetHostClass
            .hookConstructor()
            .suppressError()
            .runAfter { param -> (param.thisObject as ViewGroup).installWidgetPanel() }

        findClass("android.appwidget.AppWidgetHostView")
            .hookMethod("updateAppWidget")
            .suppressError()
            .runAfter { param ->
                val widget = param.thisObject as? ViewGroup ?: return@runAfter
                if (!widget.isWidgetHost() || widget.isSkippedSearchBar()) return@runAfter
                if (!widget.panelClear()) return@runAfter
                widget.post { widget.clearLargeBackgrounds(widget.contentArea()) }
            }

        widgetHostClass
            .hookMethod("onLayout")
            .suppressError()
            .runAfter { param -> (param.thisObject as ViewGroup).onWidgetLayout() }

        qsbHostClass
            .hookMethod("onLayout")
            .suppressError()
            .runAfter { param ->
                val widget = param.thisObject as ViewGroup
                if (widget.isWidgetHost()) widget.onWidgetLayout()
            }

        findClass("com.android.launcher3.popup.ArrowPopup", suppressError = true)
            .hookMethod("assignMarginsAndBackgrounds")
            .suppressError()
            .runAfter { param ->
                val popup = param.thisObject as? ViewGroup ?: return@runAfter
                val isOptions = optionsPopupClass?.isInstance(popup) == true
                val isAppPopup = !isOptions && popupContainerClass?.isInstance(popup) == true
                if (!isOptions && !isAppPopup) return@runAfter

                val container = param.args.getOrNull(0) as? ViewGroup ?: return@runAfter
                if (isAppPopup) popup.startPopupFrost()
                val arrow = popup.getFieldSilently("mArrow") as? View
                arrow?.installPopupArrowPanel(popup, isOptions)

                if (!isOptions && container !== popup) return@runAfter

                for (i in 0 until container.childCount) {
                    val child = container.getChildAt(i) ?: continue
                    if (child === arrow || child.visibility != View.VISIBLE) continue
                    if (child.background != null) {
                        child.installPopupItemPanel(popup, isOptions)
                    }
                }
            }

        Dialog::class.java
            .hookMethod("show")
            .suppressError()
            .runAfter { param -> (param.thisObject as? Dialog)?.installOptionsGlass() }

        popupContainerClass
            .hookMethod("showComposePopup")
            .suppressError()
            .runAfter { param -> (param.thisObject as? ViewGroup)?.installComposeGlass() }

        findClass("com.android.launcher3.popup.ArrowPopup", suppressError = true)
            .hookMethod("updateArrowColor")
            .suppressError()
            .runAfter { param ->
                val popup = param.thisObject as? ViewGroup ?: return@runAfter
                val isOptions = optionsPopupClass?.isInstance(popup) == true
                if (!isOptions && popupContainerClass?.isInstance(popup) != true) return@runAfter
                (popup.getFieldSilently("mArrow") as? View)?.installPopupArrowPanel(popup, isOptions)
            }

        findClass("com.android.launcher3.popup.ArrowPopup", suppressError = true)
            .hookMethod("animateOpen")
            .suppressError()
            .runBefore { param ->
                val popup = param.thisObject as? ViewGroup ?: return@runBefore
                if (optionsPopupClass?.isInstance(popup) == true) return@runBefore
                if (popupContainerClass?.isInstance(popup) == true) popup.startPopupFrost()
            }

        findClass("com.android.launcher3.popup.ArrowPopup", suppressError = true)
            .hookMethod("closeComplete")
            .suppressError()
            .runAfter { param -> (param.thisObject as? View)?.stopPopupFrost() }
    }

    private fun ViewGroup.onWidgetLayout() {
        installWidgetPanel()
        if (isSkippedSearchBar()) return

        val targets = findPanelTargets()
        if (targets != getExtraFieldSilently(PANEL_TARGET)) {
            setExtraField(PANEL_TARGET, targets)
            invalidate()
        }
        if (!panelClear()) return

        clearLargeBackgrounds(contentArea())
    }

    private fun View.isWidgetHost(): Boolean =
        widgetHostClass?.isInstance(this) == true || (qsbHostClass?.isInstance(this) == true && isHotseatSearchBar())

    private fun View.installSearchPanel() {
        if (installingSearchPanel || isWidgetHost()) return
        val current = background ?: return
        if (current.hasBlurPanel()) return
        val holder = current as? DrawableWrapper
        val original = if (holder != null) holder.drawable ?: return else current
        val pill = original.pillLayer() ?: original
        hosts.add(this)
        (backgroundTintList?.defaultColor ?: pill.fillColor())?.let { setExtraField(PANEL_COLOR, it) }

        val hidden = if (original is RippleDrawable) pill else original
        val shown = if (original.javaClass.name.endsWith(QSB_OUTER_DRAWABLE)) GlassHidden(original, this) else original
        val glass = BlurPanelDrawable(shown, onShown = { panel().refreshSoon() }) { canvas ->
            hidden.alpha = if (searchGlass) 0 else 255
            if (!searchGlass || width <= 0 || height <= 0) return@BlurPanelDrawable

            if (pill.bounds.isEmpty) rect.set(0f, 0f, width.toFloat(), height.toFloat()) else rect.set(pill.bounds)
            if (rect.isEmpty) return@BlurPanelDrawable
            val corner = ((pill as? GradientDrawable)?.cornerRadius ?: getExtraFieldSilently(SEARCH_CORNER) as? Float)
                ?.takeIf { it > 0f }
                ?.let { minOf(it, rect.height() / 2f) }
                ?: (rect.height() / 2f)

            if (drawBatterySaverIfEnabled(batterySaver.enabled && batterySaver.searchBar, panelTintColor(searchBlurTint), canvas, rect, corner)) {
                return@BlurPanelDrawable
            }

            if (WallpaperGlass.draw(
                    host = this,
                    canvas = canvas,
                    rect = rect,
                    corner = corner,
                    bottomCorner = corner,
                    blurRadius = searchBlurRadius.dp(this),
                    tintColor = panelTintColor(searchBlurTint),
                    liquid = searchLiquid,
                    style = searchStyle,
                    dimColor = dockBackdropTint(),
                    frostedBackdrop = dockBackdropRadius()
                )
            ) return@BlurPanelDrawable

            panel().draw(
                canvas = canvas,
                rect = rect,
                cornerRadius = corner,
                blurRadius = searchBlurRadius.dp(this),
                tintColor = panelTintColor(searchBlurTint),
                outline = searchStyle.takeUnless { searchLiquid }
            )
        }

        installingSearchPanel = true
        try {
            if (holder != null) {
                holder.drawable = glass
                invalidate()
            } else {
                background = glass
            }
        } finally {
            installingSearchPanel = false
        }
    }

    private fun View.installSearchPillPanel() {
        val original = background ?: return
        if (original.hasBlurPanel()) return
        hosts.add(this)

        background = BlurPanelDrawable(original, onShown = { panel().refreshSoon() }) { canvas ->
            original.alpha = if (pillGlass) 0 else 255
            if (!pillGlass || width <= 0 || height <= 0) return@BlurPanelDrawable

            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            val corner = rect.height() / 2f
            if (drawBatterySaverIfEnabled(batterySaver.enabled && batterySaver.searchPill, tint(pillBlurTint), canvas, rect, corner)) {
                return@BlurPanelDrawable
            }
            if (WallpaperGlass.draw(
                    host = this,
                    canvas = canvas,
                    rect = rect,
                    corner = corner,
                    bottomCorner = corner,
                    blurRadius = pillBlurRadius.dp(this),
                    tintColor = tint(pillBlurTint),
                    liquid = pillLiquid,
                    style = pillStyle
                )
            ) return@BlurPanelDrawable

            panel().draw(
                canvas = canvas,
                rect = rect,
                cornerRadius = corner,
                blurRadius = pillBlurRadius.dp(this),
                tintColor = tint(pillBlurTint),
                outline = pillStyle.takeUnless { pillLiquid }
            )
        }
    }

    private fun ViewGroup.dockVisualTop(): Float? {
        if (dockPanelOn && dockBounds(pillAnchor)) return pillAnchor.top
        val qsb = getFieldSilently("mQsb") as? View
        var top = Float.MAX_VALUE
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child === qsb || child.visibility != View.VISIBLE || child.height == 0) continue
            top = minOf(top, child.top + child.translationY)
        }
        return top.takeIf { it != Float.MAX_VALUE }
    }

    private fun View.installDrawerSearchPanel() {
        if (installingSearchPanel) return
        val original = background ?: return
        if (original.hasBlurPanel()) return
        val pill = original.pillLayer() ?: original
        val hidden = if (original is RippleDrawable) pill else original
        val color = backgroundTintList?.defaultColor ?: pill.fillColor()
        hosts.add(this)

        val glass = BlurPanelDrawable(original, onShown = { panel().refreshSoon() }) { canvas ->
            hidden.alpha = if (drawerSearchGlass) 0 else 255
            if (!drawerSearchGlass || width <= 0 || height <= 0) return@BlurPanelDrawable

            if (pill.bounds.isEmpty) rect.set(0f, 0f, width.toFloat(), height.toFloat()) else rect.set(pill.bounds)
            if (rect.isEmpty) return@BlurPanelDrawable
            val corner = (pill as? GradientDrawable)?.cornerRadius?.takeIf { it > 0f }
                ?.let { minOf(it, rect.height() / 2f) }
                ?: (rect.height() / 2f)
            val tintColor = color?.let {
                ColorUtils.setAlphaComponent(it, drawerSearchBlurTint.coerceIn(0, 100) * 255 / 100)
            } ?: tint(drawerSearchBlurTint)
            val blurRadius = IconGlass.drawerGlassBlur(this, drawerSearchBlurRadius.dp(this))

            if (drawBatterySaverIfEnabled(batterySaver.enabled && batterySaver.drawerSearch, tintColor, canvas, rect, corner)) {
                return@BlurPanelDrawable
            }

            if (WallpaperGlass.draw(
                    host = this,
                    canvas = canvas,
                    rect = rect,
                    corner = corner,
                    bottomCorner = corner,
                    blurRadius = blurRadius,
                    tintColor = tintColor,
                    liquid = drawerSearchLiquid,
                    style = drawerSearchStyle,
                    dimColor = IconGlass.drawerGlassTint(this) ?: 0,
                    home = true
                )
            ) return@BlurPanelDrawable

            panel().draw(
                canvas = canvas,
                rect = rect,
                cornerRadius = corner,
                blurRadius = blurRadius,
                tintColor = tintColor,
                outline = drawerSearchStyle.takeUnless { drawerSearchLiquid }
            )
        }

        installingSearchPanel = true
        try {
            background = glass
        } finally {
            installingSearchPanel = false
        }
    }

    private fun ViewGroup.hasVisibleChildBackground(): Boolean {
        for (i in 0 until childCount) {
            val child = getChildAt(i) ?: continue
            if (child.visibility == View.VISIBLE && child.background != null) return true
        }
        return false
    }

    private fun Drawable.findGradientDrawable(): GradientDrawable? {
        if (this is GradientDrawable) return this
        if (this is DrawableWrapper) return drawable?.findGradientDrawable()
        if (this is LayerDrawable) {
            for (i in 0 until numberOfLayers) {
                getDrawable(i)?.findGradientDrawable()?.let { return it }
            }
        }
        return null
    }

    private fun popupGlass(isOptions: Boolean) = if (isOptions) optionsPopupGlass else appPopupGlass

    private fun popupTint(isOptions: Boolean) = if (isOptions) optionsPopupBlurTint else appPopupBlurTint

    private fun View.installPopupItemPanel(popup: View, isOptions: Boolean) {
        val original = background ?: return
        if (original.hasBlurPanel()) return
        val color = original.blendedFill()
        hosts.add(this)

        val shown = object : DrawableWrapper(original) {
            override fun draw(canvas: Canvas) {
                if (!popupGlass(isOptions)) super.draw(canvas)
            }
        }
        val glass = BlurPanelDrawable(shown, onShown = { panel().refreshSoon() }) { canvas ->
            if (!popupGlass(isOptions) || width <= 0 || height <= 0) return@BlurPanelDrawable
            val alpha = original.alpha / 255f
            if (alpha <= 0f) return@BlurPanelDrawable

            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            val gd = original.findGradientDrawable()
            val radii = gd?.let {
                runCatching { it.cornerRadii }.getOrNull()?.takeIf { r -> r.size == 8 }
            }
            val gdRadius = gd?.let { runCatching { it.cornerRadius }.getOrNull()?.takeIf { r -> r > 0f } }
            val defaultCorner = 16.dp(this)
            val topCorner = radii?.get(0) ?: gdRadius ?: original.outlineRadius() ?: defaultCorner
            val bottomCorner = radii?.get(4) ?: topCorner
            val tintPercent = popupTint(isOptions)
            val tintColor = color?.let {
                ColorUtils.setAlphaComponent(it, tintPercent.coerceIn(0, 100) * 255 / 100)
            } ?: tint(tintPercent)

            val join = updatePopupJoin(popup, topCorner, bottomCorner, radii, tintColor)
            if (!isOptions && drawPopupFrost(popup, canvas, topCorner, radii, tintColor, alpha, join?.path)) {
                return@BlurPanelDrawable
            }
            if (join != null && drawJoinedPopupGlass(popup, canvas, isOptions, join, join.panelPath, topCorner, tintColor, alpha)) {
                return@BlurPanelDrawable
            }
            drawPopupGlass(popup, canvas, isOptions, topCorner, bottomCorner, radii, tintColor, alpha)
        }
        background = glass
    }

    private fun View.updatePopupJoin(
        popup: View,
        topCorner: Float,
        bottomCorner: Float,
        radii: FloatArray?,
        tintColor: Int
    ): PopupJoin? {
        val current = popup.getExtraFieldSilently(POPUP_JOIN) as? PopupJoin
        val arrow = popup.getFieldSilently("mArrow") as? View
        if (arrow == null || arrow.visibility != View.VISIBLE || arrow.width <= 0 || arrow.height <= 0 || parent !== popup) {
            if (current?.panel?.get() === this) popup.removeExtraField(POPUP_JOIN)
            return null
        }

        val panelX = popup.left + popup.translationX + left + translationX
        val panelY = popup.top + popup.translationY + top + translationY
        val ax = arrow.left + arrow.translationX - panelX
        val ay = arrow.top + arrow.translationY - panelY
        val aw = arrow.width.toFloat()
        val ah = arrow.height.toFloat()
        val slack = 4.dp(this)
        val down = ay >= height - ah && ay <= height + slack
        val up = !down && ay + ah >= -slack && ay + ah <= ah
        if (ax < -slack || ax + aw > width + slack || (!down && !up)) {
            if (current?.panel?.get() === this) popup.removeExtraField(POPUP_JOIN)
            return null
        }

        val join = current ?: PopupJoin().also { popup.setExtraField(POPUP_JOIN, it) }
        join.panel = WeakReference(this)
        join.arrowX = ax
        join.arrowY = ay
        join.arrowWidth = aw
        join.arrowDown = down
        join.tint = tintColor

        val inset = 1.dp(this)
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        join.panelPath.reset()
        if (radii != null) {
            join.panelPath.addRoundRect(rect, radii, Path.Direction.CW)
        } else {
            join.panelPath.addRoundRect(rect, GlassShader.cornerRadii(topCorner, bottomCorner, join.radii), Path.Direction.CW)
        }
        join.arrowPath.reset()
        if (down) {
            join.arrowPath.moveTo(ax, height - inset)
            join.arrowPath.lineTo(ax + aw, height - inset)
            join.arrowPath.lineTo(ax + aw, ay)
            join.arrowPath.lineTo(ax + aw / 2f, ay + ah)
            join.arrowPath.lineTo(ax, ay)
        } else {
            join.arrowPath.moveTo(ax, inset)
            join.arrowPath.lineTo(ax, ay + ah)
            join.arrowPath.lineTo(ax + aw / 2f, ay)
            join.arrowPath.lineTo(ax + aw, ay + ah)
            join.arrowPath.lineTo(ax + aw, inset)
        }
        join.arrowPath.close()
        join.path.set(join.panelPath)
        join.path.op(join.arrowPath, Path.Op.UNION)
        join.path.computeBounds(join.bounds, true)
        join.key = listOf(POPUP_JOIN, width, height, ax, ay, aw, ah, down, radii?.toList() ?: listOf(topCorner, bottomCorner))
        return join
    }

    private fun View.drawJoinedPopupGlass(
        popup: View,
        canvas: Canvas,
        isOptions: Boolean,
        join: PopupJoin,
        own: Path,
        corner: Float,
        tintColor: Int,
        alpha: Float
    ): Boolean {
        val plain = batterySaver.enabled && (if (isOptions) batterySaver.optionsPopup else batterySaver.appPopup)
        if (plain) return false

        val liquid = if (isOptions) optionsPopupLiquid else appPopupLiquid
        val style = if (isOptions) optionsPopupStyle else appPopupStyle
        val ownBlur = (if (isOptions) optionsPopupBlurRadius else appPopupBlurRadius).dp(this)
        val inDrawer = (popup.getFieldSilently("originalView") as? View)?.let { IconGlass.isDrawerView(it) } == true
        val blurRadius = if (inDrawer) IconGlass.drawerBlur(this, ownBlur) else ownBlur
        val density = resources.displayMetrics.density

        val paint = WallpaperGlass.canvasPaint(
            host = this,
            canvas = canvas,
            localRect = join.bounds,
            corner = corner,
            blurRadius = blurRadius,
            alpha = alpha,
            liquid = liquid,
            maskKey = join.key,
            maskDrawer = { it.drawPath(join.path, popupJoinMaskPaint) },
            home = inDrawer,
            dimColor = if (inDrawer) IconGlass.drawerBackdropTint(this) ?: 0 else 0,
            style = style
        ) ?: return false

        if (liquid && own === join.panelPath) {
            WallpaperGlass.drawLiquidShadow(canvas, join.path, density, alpha, strength = style.shadow, shapeKey = join.key)
        }
        canvas.drawPath(own, paint)
        if (Color.alpha(tintColor) != 0) {
            popupFrostPaint.color = tintColor
            popupFrostPaint.alpha = (Color.alpha(tintColor) * alpha).toInt()
            canvas.drawPath(own, popupFrostPaint)
        }
        if (!liquid) {
            val save = canvas.save()
            canvas.clipPath(own)
            GlassShader.drawOutline(canvas, join.path, style, alpha, density)
            canvas.restoreToCount(save)
        }
        return true
    }

    private class PopupJoin {
        var panel: WeakReference<View>? = null
        val path = Path()
        val panelPath = Path()
        val arrowPath = Path()
        val bounds = RectF()
        val radii = FloatArray(8)
        var arrowX = 0f
        var arrowY = 0f
        var arrowWidth = 0f
        var arrowDown = false
        var tint = 0
        var key: Any = Unit
    }

    private fun View.refreshPanelHost() {
        (getExtraFieldSilently(COMPOSE_POPUP) as? View)?.let { applyComposeGlass(it) }
        (getExtraFieldSilently(COMPOSE_DIALOG) as? View)?.let { applyComposeGlass(it, options = true) }
        background?.invalidateSelf()
        invalidate()
    }

    private fun ViewGroup.installComposeGlass() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val compose = (0 until childCount).map { getChildAt(it) }
            .firstOrNull { composeViewClass?.isInstance(it) == true } ?: return
        if (compose.getExtraFieldSilently(COMPOSE_POPUP) != null) return
        setExtraField(COMPOSE_GLASS, compose)
        compose.setExtraField(COMPOSE_POPUP, this)
        hosts.add(compose)
        WallpaperGlass.setRefresher(compose) {
            compose.applyComposeGlass(this)
            true
        }
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> compose.applyComposeGlass(this) }
        compose.applyComposeGlass(this)
    }

    private fun Dialog.installOptionsGlass() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val popupType = optionsDialogPopupClass ?: return
        if (!holdsField(popupType)) return
        val decor = window?.decorView as? ViewGroup ?: return
        val compose = decor.findView { composeViewClass?.isInstance(it) == true }
        if (compose == null) {
            decor.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    val found = decor.findView { composeViewClass?.isInstance(it) == true } ?: return
                    decor.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    found.installDialogGlass(decor)
                }
            })
            return
        }
        compose.installDialogGlass(decor)
    }

    private fun View.installDialogGlass(decor: View) {
        val compose = this
        if (compose.getExtraFieldSilently(COMPOSE_DIALOG) != null) return
        compose.setExtraField(COMPOSE_DIALOG, decor)
        hosts.add(compose)
        WallpaperGlass.setRefresher(compose) {
            compose.applyComposeGlass(decor, options = true)
            true
        }
        compose.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> view.applyComposeGlass(decor, options = true) }
        compose.applyComposeGlass(decor, options = true)
    }

    private fun Any.holdsField(type: Class<*>): Boolean = javaClass.declaredFields.any { field ->
        if (field.type == type) return@any true
        if (field.type.isPrimitive || field.type.name.startsWith("java.") || field.type.name.startsWith("android.")) {
            return@any false
        }
        val value = runCatching { field.isAccessible = true; field.get(this) }.getOrNull() ?: return@any false
        value.javaClass.declaredFields.any { it.type == type }
    }

    private fun View.findView(predicate: (View) -> Boolean): View? {
        if (predicate(this)) return this
        if (this !is ViewGroup) return null
        for (i in 0 until childCount) getChildAt(i)?.findView(predicate)?.let { return it }
        return null
    }

    private val emptyShader: BitmapShader by lazy {
        BitmapShader(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    private fun View.composeAppsShader(popup: View, radius: Float): Shader? {
        if (popup.getExtraFieldSilently(POPUP_FROST) == null) (popup as? ViewGroup)?.startPopupFrost()
        val frost = (popup.getExtraFieldSilently(POPUP_FROST) as? PopupFrostTracker)?.frost ?: return null
        val bitmap = frost.blurredSnapshot(radius) ?: return null
        val layer = popup.parent as? View ?: return null
        val own = IntArray(2).also { getLocationInWindow(it) }
        val origin = IntArray(2).also { layer.getLocationInWindow(it) }
        val scale = frost.snapshotScale
        val matrix = Matrix().apply {
            setScale(1f / scale, 1f / scale)
            postTranslate((origin[0] - own[0]).toFloat(), (origin[1] - own[1]).toFloat())
        }
        return BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
    }

    private fun View.composeFill(popup: View): Int =
        (popup.getFieldSilently("mArrowColor") as? Int)?.let { ColorUtils.setAlphaComponent(it, 255) } ?: Color.WHITE

    private fun View.composeCorner(): Float =
        composeCornerDp?.let { it * resources.displayMetrics.density } ?: 28.dp(this)

    private fun View.composeTint(popup: View): Int =
        ColorUtils.setAlphaComponent(composeFill(popup), appPopupBlurTint.coerceIn(0, 100) * 255 / 100)

    private fun View.composeJoin(popup: View): PopupJoin? {
        val corner = minOf(composeCorner(), minOf(width, height) / 2f)
        val join = updatePopupJoin(popup, corner, corner, null, composeTint(popup))
        val arrowKey = join?.let { listOf(it.arrowX, it.arrowWidth, it.arrowDown) }
        if (arrowKey != getExtraFieldSilently(COMPOSE_ARROW)) post { applyComposeGlass(popup) }
        return join
    }

    private fun View.applyComposeGlass(popup: View, options: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val glass = if (options) optionsPopupGlass else appPopupGlass
        val liquid = if (options) optionsPopupLiquid else appPopupLiquid
        val style = if (options) optionsPopupStyle else appPopupStyle
        val tintPercent = if (options) optionsPopupBlurTint else appPopupBlurTint
        val plain = batterySaver.enabled && (if (options) batterySaver.optionsPopup else batterySaver.appPopup)
        if (!glass || plain || width <= 0 || height <= 0 || !isAttachedToWindow) {
            setRenderEffect(null)
            return
        }

        val inDrawer = !options &&
                (popup.getFieldSilently("originalView") as? View)?.let { IconGlass.isDrawerView(it) } == true
        val own = (if (options) optionsPopupBlurRadius else appPopupBlurRadius).dp(this)
        val blurRadius = if (inDrawer) IconGlass.drawerBlur(this, own) else own
        val image = WallpaperGlass.viewShader(this, blurRadius, liquid, inDrawer)
        if (image == null) {
            setRenderEffect(null)
            return
        }

        val shader = getExtraFieldSilently(COMPOSE_SHADER) as? RuntimeShader
            ?: RuntimeShader(GlassShader.KEYED).also { setExtraField(COMPOSE_SHADER, it) }
        val w = width.toFloat()
        val h = height.toFloat()
        val density = resources.displayMetrics.density
        val fill = composeFill(popup)
        val reach = minOf(w, h, composeCorner() * 4f)
        val corner = minOf(composeCorner(), minOf(w, h) / 2f)
        val join = if (options) null else updatePopupJoin(popup, corner, corner, null, composeTint(popup))
        setExtraField(COMPOSE_ARROW, join?.let { listOf(it.arrowX, it.arrowWidth, it.arrowDown) })

        val apps = if (inDrawer) composeAppsShader(popup, own) else null
        shader.setInputShader("image", image)
        shader.setInputShader("apps", apps ?: emptyShader)
        shader.setFloatUniform("useApps", if (apps != null) 1f else 0f)
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("fillColor", Color.red(fill) / 255f, Color.green(fill) / 255f, Color.blue(fill) / 255f)
        shader.setFloatUniform("rowFill", if (options) 1f else 0f)
        shader.setFloatUniform("fillProbe", 8f * density, composeCorner())
        shader.setFloatUniform(
            "tint",
            Color.red(fill) / 255f,
            Color.green(fill) / 255f,
            Color.blue(fill) / 255f,
            tintPercent.coerceIn(0, 100) / 100f
        )
        shader.setFloatUniform("liquid", if (liquid) 1f else 0f)
        GlassShader.applyStyle(shader, reach, reach, style)
        GlassShader.setDim(
            shader,
            WallpaperGlass.backdropTint(this, if (inDrawer) IconGlass.drawerBackdropTint(this) ?: 0 else 0)
        )
        val outlineAlpha = if (liquid) 0f else style.outlineOpacity.coerceIn(0f, 1f)
        shader.setFloatUniform(
            "outline",
            Color.red(style.outlineColor) / 255f,
            Color.green(style.outlineColor) / 255f,
            Color.blue(style.outlineColor) / 255f,
            if (style.outlineWidth > 0f) outlineAlpha else 0f
        )
        shader.setFloatUniform("outlineWidth", style.outlineWidth * density)
        if (join != null) {
            val inset = minOf(join.arrowWidth / 4f, 2f * density)
            shader.setFloatUniform(
                "arrow",
                join.arrowX + inset,
                join.arrowX + join.arrowWidth - inset,
                if (join.arrowDown) 1f else -1f
            )
        } else {
            shader.setFloatUniform("arrow", 0f, 0f, 0f)
        }
        setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
    }

    private fun View.installPopupArrowPanel(popup: View, isOptions: Boolean) {
        val original = background ?: return
        if (original.hasBlurPanel()) return
        hosts.add(this)

        val shown = object : DrawableWrapper(original) {
            override fun draw(canvas: Canvas) {
                if (!popupGlass(isOptions)) super.draw(canvas)
            }
        }
        val glass = BlurPanelDrawable(shown, onShown = { panel().refreshSoon() }) { canvas ->
            if (!popupGlass(isOptions) || width <= 0 || height <= 0) return@BlurPanelDrawable

            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            val compose = popup.getExtraFieldSilently(COMPOSE_GLASS) as? View
            val join = (compose?.composeJoin(popup) ?: popup.getExtraFieldSilently(POPUP_JOIN) as? PopupJoin)
                ?.takeIf { it.panel?.get()?.isAttachedToWindow == true }
            val tintPercent = popupTint(isOptions)
            val tintColor = join?.tint ?: (popup.getFieldSilently("mArrowColor") as? Int)?.let {
                ColorUtils.setAlphaComponent(it, tintPercent.coerceIn(0, 100) * 255 / 100)
            } ?: tint(tintPercent)

            val layer = canvas.saveLayer(rect, null)
            val joinPath = join?.let {
                popupJoinArrowPath.set(it.path)
                popupJoinArrowPath.offset(-it.arrowX, -it.arrowY)
                popupJoinArrowPath
            }
            if (isOptions || compose != null || !drawPopupFrost(popup, canvas, 0f, null, tintColor, 1f, joinPath)) {
                val joined = join != null && run {
                    val save = canvas.save()
                    canvas.translate(-join.arrowX, -join.arrowY)
                    popupFrostRect.set(join.arrowX, join.arrowY, join.arrowX + width, join.arrowY + height)
                    popupFrostPath.reset()
                    popupFrostPath.addRect(popupFrostRect, Path.Direction.CW)
                    val drawn = drawJoinedPopupGlass(popup, canvas, isOptions, join, popupFrostPath, 0f, tintColor, 1f)
                    canvas.restoreToCount(save)
                    drawn
                }
                if (!joined) drawPopupGlass(popup, canvas, isOptions, 0f, 0f, null, tintColor, 1f, arrow = true)
            }
            val mask = canvas.saveLayer(rect, maskPaint)
            original.draw(canvas)
            canvas.restoreToCount(mask)
            canvas.restoreToCount(layer)
        }
        background = glass
    }

    private fun View.drawPopupFrost(
        popup: View,
        canvas: Canvas,
        corner: Float,
        radii: FloatArray?,
        tintColor: Int,
        alpha: Float,
        joinPath: Path? = null
    ): Boolean {
        if (batterySaver.enabled && batterySaver.appPopup) return false
        val frost = popupFrostPart(popup) ?: return false

        var dx = 0f
        var dy = 0f
        if (parent !== popup.parent) {
            var view: View = this
            while (view !== popup) {
                val next = view.parent as? View ?: return false
                dx += view.left + view.translationX - next.scrollX
                dy += view.top + view.translationY - next.scrollY
                view = next
            }
        }
        val save = canvas.save()
        canvas.translate(-dx, -dy)

        popupFrostBounds.set(dx.toInt(), dy.toInt(), (dx + width).toInt(), (dy + height).toInt())
        popupFrostRect.set(popupFrostBounds)
        val clip = joinPath?.let {
            popupFrostPath.set(it)
            popupFrostPath.offset(dx, dy)
            popupFrostPath
        } ?: radii?.let {
            popupFrostPath.reset()
            popupFrostPath.addRoundRect(popupFrostRect, it, Path.Direction.CW)
            popupFrostPath
        }
        if (frost.progress != alpha) frost.progress = alpha
        frost.draw(canvas, clip, popupFrostBounds, corner)
        if (Color.alpha(tintColor) != 0) {
            popupFrostPaint.color = tintColor
            popupFrostPaint.alpha = (Color.alpha(tintColor) * alpha).toInt()
            if (clip != null) canvas.drawPath(clip, popupFrostPaint)
            else canvas.drawRoundRect(popupFrostRect, corner, corner, popupFrostPaint)
        }
        frost.drawOutline(canvas, clip, popupFrostBounds, corner)
        canvas.restoreToCount(save)
        return true
    }

    private fun View.popupFrostPart(popup: View): FolderFrost? {
        if (!appPopupGlass) return null
        val tracker = popup.getExtraFieldSilently(POPUP_FROST) as? PopupFrostTracker ?: return null
        tracker.parts[this]?.let { return it }
        val host = if (parent === popup.parent) this else popup
        return tracker.frost.branch(host)?.also { tracker.parts[this] = it }
    }

    private fun ViewGroup.startPopupFrost() {
        if (!appPopupGlass || getExtraFieldSilently(POPUP_FROST) != null) return
        val source = getFieldSilently("originalView") as? View ?: return
        if (!IconGlass.isDrawerView(source)) return
        val dragLayer = parent as? ViewGroup ?: return
        if (dragLayer.width <= 0 || dragLayer.height <= 0) return
        var activity: Context? = context
        while (activity is ContextWrapper && activity !is Activity) activity = activity.baseContext
        val apps = activity.getFieldSilently("mAppsView") as? View ?: return

        val own = appPopupBlurRadius.dp(this)
        val frost = FolderFrost(this)
        frost.maxRadius = own
        frost.backdropRadius = IconGlass.drawerBlur(this, own)
        frost.backdropTint = IconGlass.drawerBackdropTint(this) ?: 0
        frost.liquid = appPopupLiquid
        frost.style = appPopupStyle
        frost.home = true
        frost.start(listOf(apps), dragLayer.width, dragLayer.height)
        val tracker = PopupFrostTracker(this, frost, viewTreeObserver)
        tracker.observer.addOnPreDrawListener(tracker)
        setExtraField(POPUP_FROST, tracker)
    }

    private fun View.stopPopupFrost() {
        val tracker = removeExtraField(POPUP_FROST) as? PopupFrostTracker ?: return
        if (tracker.observer.isAlive) tracker.observer.removeOnPreDrawListener(tracker)
        tracker.parts.values.forEach { it.stop() }
        tracker.parts.clear()
        tracker.frost.stop()
    }

    private class PopupFrostTracker(
        private val popup: View,
        val frost: FolderFrost,
        val observer: ViewTreeObserver
    ) : ViewTreeObserver.OnPreDrawListener {
        val parts = HashMap<View, FolderFrost>()
        private val last = FloatArray(9)
        private val current = FloatArray(9)
        private var lastLeft = Int.MIN_VALUE
        private var lastTop = Int.MIN_VALUE

        override fun onPreDraw(): Boolean {
            popup.matrix.getValues(current)
            if (popup.left != lastLeft || popup.top != lastTop || !current.contentEquals(last)) {
                current.copyInto(last)
                lastLeft = popup.left
                lastTop = popup.top
                parts.keys.forEach { it.invalidate() }
            }
            return true
        }
    }

    private fun View.drawPopupGlass(
        popup: View,
        canvas: Canvas,
        isOptions: Boolean,
        topCorner: Float,
        bottomCorner: Float,
        radii: FloatArray?,
        tintColor: Int,
        alpha: Float,
        arrow: Boolean = false
    ) {
        val plain = batterySaver.enabled && (if (isOptions) batterySaver.optionsPopup else batterySaver.appPopup)
        if (drawBatterySaverIfEnabled(plain, tintColor, canvas, rect, topCorner, radii, alpha)) return

        val liquid = !arrow && (if (isOptions) optionsPopupLiquid else appPopupLiquid)
        val baseStyle = if (isOptions) optionsPopupStyle else appPopupStyle
        val style = if (arrow) baseStyle.copy(outlineWidth = 0f) else baseStyle
        val own = (if (isOptions) optionsPopupBlurRadius else appPopupBlurRadius).dp(this)
        val inDrawer = (popup.getFieldSilently("originalView") as? View)?.let { IconGlass.isDrawerView(it) } == true
        val blurRadius = if (inDrawer) IconGlass.drawerBlur(this, own) else own

        if (WallpaperGlass.draw(
                host = this,
                canvas = canvas,
                rect = rect,
                corner = topCorner,
                bottomCorner = bottomCorner,
                blurRadius = blurRadius,
                tintColor = tintColor,
                alpha = alpha,
                liquid = liquid,
                style = style,
                dimColor = if (inDrawer) IconGlass.drawerBackdropTint(this) ?: 0 else 0,
                home = inDrawer
            )
        ) return

        panel().draw(
            canvas = canvas,
            rect = rect,
            cornerRadius = topCorner,
            blurRadius = blurRadius,
            tintColor = tintColor,
            outline = style.takeUnless { liquid },
            cornerRadii = radii,
            opacity = alpha
        )
    }

    private fun View.isSmartspaceBackground(): Boolean {
        if (javaClass !== View::class.java || background == null) return false
        val parent = parent as? ViewGroup ?: return false
        if (parent.getChildAt(0) !== this) return false
        return (1 until parent.childCount).any { index ->
            val sibling = parent.getChildAt(index)
            smartspaceCardClasses.any { it.isInstance(sibling) }
        }
    }

    private fun View.installSmartspacePanel() {
        if (installingSearchPanel) return
        val original = background ?: return
        if (original.hasBlurPanel()) return
        val color = original.blendedFill()
        hosts.add(this)

        val shown = object : DrawableWrapper(original) {
            override fun draw(canvas: Canvas) {
                if (!smartspaceGlass) super.draw(canvas)
            }
        }
        val glass = BlurPanelDrawable(shown, onShown = { panel().refreshSoon() }) { canvas ->
            if (!smartspaceGlass || !smartspaceLiquid) updateSmartspaceShadow(null, null)
            if (!smartspaceGlass || width <= 0 || height <= 0) return@BlurPanelDrawable
            val alpha = original.alpha / 255f
            if (alpha <= 0f) return@BlurPanelDrawable

            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            val corner = original.outlineRadius()?.let { minOf(it, rect.height() / 2f) } ?: (rect.height() / 2f)
            val tintColor = color?.let {
                ColorUtils.setAlphaComponent(it, smartspaceBlurTint.coerceIn(0, 100) * 255 / 100)
            } ?: tint(smartspaceBlurTint)
            val blurRadius = smartspaceBlurRadius.dp(this)

            if (drawBatterySaverIfEnabled(batterySaver.enabled && batterySaver.smartspace, tintColor, canvas, rect, corner, alphaScale = alpha)) {
                return@BlurPanelDrawable
            }

            if (WallpaperGlass.draw(
                    host = this,
                    canvas = canvas,
                    rect = rect,
                    corner = corner,
                    bottomCorner = corner,
                    blurRadius = blurRadius,
                    tintColor = tintColor,
                    alpha = alpha,
                    liquid = smartspaceLiquid,
                    style = smartspaceStyle,
                    deferShadow = { bounds, radii -> updateSmartspaceShadow(bounds, radii) }
                )
            ) return@BlurPanelDrawable

            panel().draw(
                canvas = canvas,
                rect = rect,
                cornerRadius = corner,
                blurRadius = blurRadius,
                tintColor = tintColor,
                outline = smartspaceStyle.takeUnless { smartspaceLiquid }
            )
        }

        installingSearchPanel = true
        try {
            background = glass
        } finally {
            installingSearchPanel = false
        }
    }

    private fun View.updateSmartspaceShadow(bounds: RectF?, radii: FloatArray?) {
        val host = smartspaceHost() ?: return
        @Suppress("UNCHECKED_CAST")
        val shadows = host.getExtraFieldSilently(SMARTSPACE_SHADOWS) as? WeakHashMap<View, WidgetShadow>
            ?: WeakHashMap<View, WidgetShadow>().also { host.setExtraField(SMARTSPACE_SHADOWS, it) }

        val mapped = if (bounds != null && radii != null && isShown) RectF(bounds) else null
        val scale = mapped?.let { mapInto(host, it) }
        if (mapped == null || scale == null || radii == null) {
            shadows.remove(this)
        } else {
            shadows[this] = WidgetShadow(
                mapped.left,
                mapped.top,
                mapped.right,
                mapped.bottom,
                radii.map { it * scale },
                smartspaceStyle.shadow
            )
        }
        shadows.keys.removeAll { !it.isAttachedToWindow || !it.isShown }
        host.updateWidgetShadows(shadows.values.liveItems())
    }

    private fun View.smartspaceHost(): ViewGroup? {
        var view: View = this
        while (true) {
            val parent = view.parent as? ViewGroup ?: return null
            if (parent.javaClass.name.endsWith(SHORTCUT_CONTAINER)) return view as? ViewGroup
            view = parent
        }
    }

    private fun View.mapInto(ancestor: View, rect: RectF): Float? {
        var scale = 1f
        var view: View = this
        while (view !== ancestor) {
            val parent = view.parent as? View ?: return null
            if (!view.matrix.isIdentity) view.matrix.mapRect(rect)
            rect.offset((view.left - parent.scrollX).toFloat(), (view.top - parent.scrollY).toFloat())
            scale *= view.scaleX
            view = parent
        }
        return scale
    }

    private fun Drawable.blendedFill(): Int? {
        val layers = this as? LayerDrawable ?: return fillColor()
        var blended: Int? = null
        for (index in 0 until layers.numberOfLayers) {
            val layer = layers.getDrawable(index) ?: continue
            if (!layer.isVisible || layer.alpha == 0) continue
            val fill = layer.blendedFill() ?: continue
            val color = ColorUtils.setAlphaComponent(fill, Color.alpha(fill) * layer.alpha / 255)
            blended = blended?.let { ColorUtils.compositeColors(color, it) } ?: color
        }
        return blended
    }

    private fun Drawable.outlineRadius(): Float? {
        if (bounds.isEmpty) return null
        val outline = Outline()
        getOutline(outline)
        return outline.radius.takeIf { it > 0f }
    }

    private inner class GlassHidden(inner: Drawable, host: View) : DrawableWrapper(inner) {
        private val host = WeakReference(host)

        override fun draw(canvas: Canvas) {
            host.get()?.aiButtonShape()?.alpha = if (searchGlass) INNER_PILL_ALPHA else 255
            val inner = drawable ?: return
            val opacity = if (searchGlass) inner.getFieldSilently(OUTER_OPACITY) else null
            if (opacity == null) {
                super.draw(canvas)
                return
            }
            inner.setFieldSilently(OUTER_OPACITY, 0)
            val save = canvas.saveLayerAlpha(RectF(bounds), INNER_PILL_ALPHA)
            try {
                super.draw(canvas)
            } finally {
                canvas.restoreToCount(save)
                inner.setFieldSilently(OUTER_OPACITY, opacity)
            }
        }
    }

    private fun View.aiButtonShape(): Drawable? {
        val id = ResourceIds.find(resources, AI_MODE_BUTTON, "id", context.packageName).takeIf { it != 0 } ?: return null
        val ripple = findViewById<View>(id)?.background as? RippleDrawable ?: return null
        return if (ripple.numberOfLayers > 0) ripple.getDrawable(0) else null
    }

    private fun Drawable.hasBlurPanel(): Boolean = when (this) {
        is BlurPanelDrawable -> true
        is DrawableWrapper -> drawable?.hasBlurPanel() == true
        else -> false
    }

    private fun Drawable.pillLayer(): Drawable? = when (this) {
        is LayerDrawable -> (0 until numberOfLayers)
            .filter { getId(it) != android.R.id.mask }
            .firstNotNullOfOrNull { getDrawable(it)?.pillLayer() }
        is DrawableWrapper -> drawable?.pillLayer()
        else -> this
    }

    private fun dockUsesGlass(): Boolean = dockBlurRadius > 0 || dockLiquid

    private fun widgetUsesGlass(): Boolean = widgetGlass

    private fun ViewGroup.installGlassOverlay() {
        val parent = parent as? ViewGroup ?: return
        for (i in 0 until parent.childCount) {
            if (parent.getChildAt(i).getExtraFieldSilently(GLASS_OVERLAY) == true) return
        }

        val hotseat = this
        val dragLayer = parent
        val overlay = object : View(context) {
            private val dockRect = RectF()
            private val points = FloatArray(4)
            private var lastState = 0
            private var lastHotseatAlpha = 1f
            private var glassAlpha = 1f

            init {
                setExtraField(GLASS_OVERLAY, true)
                setWillNotDraw(false)
                viewTreeObserver.addOnPreDrawListener {
                    val state = listOf(
                        hotseat.left, hotseat.top, hotseat.width, hotseat.height,
                        hotseat.translationX, hotseat.translationY,
                        hotseat.scaleX, hotseat.scaleY, hotseat.visibleAlpha(), hotseat.isShown,
                        WallpaperGlass.offsetX, WallpaperGlass.zoom, WallpaperGlass.isAvailable(),
                        drawerCover(dragLayer)
                    ).hashCode()
                    if (state != lastState) {
                        lastState = state
                        invalidate()
                    }
                    true
                }
            }

            override fun onDraw(canvas: Canvas) {
                val hotseatAlpha = hotseat.visibleAlpha() * (1f - drawerCover(dragLayer))
                glassAlpha = when {
                    hotseatAlpha >= 1f -> 1f
                    hotseatAlpha < lastHotseatAlpha -> minOf(glassAlpha, hotseatAlpha)
                    else -> maxOf(glassAlpha, (hotseatAlpha * GLASS_APPEAR_SPEED).coerceAtMost(1f))
                }
                lastHotseatAlpha = hotseatAlpha
                if (!dockPanelOn || !hotseat.isShown || hotseatAlpha <= 0f) return
                if (!hotseat.dockBounds(dockRect)) return

                points[0] = dockRect.left
                points[1] = dockRect.top
                points[2] = dockRect.right
                points[3] = dockRect.bottom
                hotseat.matrix.mapPoints(points)
                val offsetX = hotseat.left - left
                val offsetY = hotseat.top - top
                dockRect.set(
                    points[0] + offsetX,
                    points[1] + offsetY,
                    points[2] + offsetX,
                    points[3] + offsetY
                )

                val corner = minOf(
                    dockBlurCorner.dp(hotseat) * hotseat.scaleX,
                    minOf(dockRect.width(), dockRect.height()) / 2f
                )
                val blur = dockBlurRadius.dp(hotseat)
                val tint = hotseat.dockTint(dockBlurTint)
                if (drawBatterySaverIfEnabled(batterySaver.enabled && batterySaver.dock, tint, canvas, dockRect, corner, alphaScale = glassAlpha)) {
                    return
                }
                if (dockUsesGlass() && WallpaperGlass.draw(
                        host = this,
                        canvas = canvas,
                        rect = dockRect,
                        corner = corner,
                        bottomCorner = if (dockAttached) 0f else corner,
                        blurRadius = blur,
                        tintColor = tint,
                        alpha = glassAlpha,
                        liquid = dockLiquid,
                        style = dockStyle
                    )
                ) return

                // The fallback for live wallpapers and tint also needs the full-size canvas.
                if (dockBlurRadius > 0 || dockBlurTint > 0) {
                    panel().draw(
                        canvas = canvas,
                        rect = dockRect,
                        cornerRadius = corner,
                        blurRadius = blur,
                        tintColor = tint,
                        roundBottom = !dockAttached,
                        outline = dockStyle.takeUnless { dockLiquid },
                        opacity = glassAlpha
                    )
                }
            }
        }

        parent.addView(
            overlay,
            parent.indexOfChild(this).coerceAtLeast(0),
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        hosts.add(overlay)
        (overlay.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
            params.setFieldSilently("ignoreInsets", true)
            params.setMargins(0, 0, 0, 0)
            overlay.layoutParams = params
        }
    }

    private fun drawerCover(parent: ViewGroup): Float {
        var cover = 0f
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val name = child.javaClass.name
            if (!name.endsWith("SearchContainerView") && !name.endsWith("AllAppsContainerView")) continue
            if (child.visibility != View.VISIBLE || child.height <= 0) continue
            val shown = 1f - (child.translationY / child.height).coerceIn(0f, 1f)
            cover = maxOf(cover, shown * child.alpha)
        }
        return cover.coerceIn(0f, 1f)
    }

    private fun ViewGroup.visibleAlpha(): Float {
        var childAlpha = if (childCount == 0) 1f else 0f
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.VISIBLE) childAlpha = maxOf(childAlpha, child.alpha)
        }
        return alpha * childAlpha
    }

    private fun View.shapeMask(): Drawable? {
        val source = clockDial()
            ?: (this as? ImageView)?.drawable?.takeIf { it.isPlainShape() || isShapeImage() }
            ?: background?.takeIf { it.isPlainShape() }
            ?: return null
        if (source.isRoundedRect()) return null

        (getExtraFieldSilently(SHAPE_MASK) as? Pair<*, *>)?.let { (cachedSource, mask) ->
            if (cachedSource === source) return mask as? Drawable
        }
        val mask = source.constantState?.newDrawable(resources)?.mutate()?.apply {
            alpha = 255
            colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
        }
        setExtraField(SHAPE_MASK, source to mask)
        return mask
    }

    private fun ViewGroup.drawMaskedLiquid(canvas: Canvas, target: View, mask: Drawable): Boolean {
        val paint = WallpaperGlass.canvasPaint(
            host = this,
            canvas = canvas,
            localRect = rect,
            corner = 0f,
            blurRadius = panelBlur().dp(this),
            alpha = 1f,
            liquid = true,
            style = panelStyle(),
            maskKey = mask,
            maskDrawer = { drawMask(it, target, mask) },
            frostedBackdrop = dockBackdropRadius(),
            dimColor = dockBackdropTint()
        ) ?: return false

        canvas.drawRect(rect, paint)
        val tintColor = panelTintColor(panelTint())
        if (Color.alpha(tintColor) != 0) {
            tintPaint.color = tintColor
            canvas.drawRect(rect, tintPaint)
        }
        return true
    }

    private fun drawMask(canvas: Canvas, target: View, mask: Drawable) {
        val save = canvas.save()
        val dial = target.clockDial()
        if (dial != null) {
            val scale = target.dialScale(dial)
            target.dialRect(dial, imageRect)
            canvas.translate(rect.left - imageRect.left, rect.top - imageRect.top)
            canvas.scale(scale, scale, target.width / 2f, target.height / 2f)
            mask.bounds = dial.bounds
        } else if (target is ImageView) {
            canvas.translate(rect.left + target.paddingLeft, rect.top + target.paddingTop)
            canvas.concat(target.imageMatrix)
            target.drawable?.bounds?.let { mask.bounds = it }
        } else {
            rect.roundOut(maskBounds)
            mask.bounds = maskBounds
        }
        mask.draw(canvas)
        canvas.restoreToCount(save)
    }

    private fun View.setShapeShown(shown: Boolean) {
        val alpha = if (shown) 255 else 0
        val dial = clockDial()
        if (dial != null) {
            if (dial.alpha != alpha) {
                dial.mutate().alpha = alpha
                invalidate()
            }
        } else if (this is ImageView && (isShapeImage() || drawable?.isPlainShape() == true)) {
            if (imageAlpha != alpha) imageAlpha = alpha
        } else {
            background?.takeIf { it.alpha != alpha }?.let { background = it.mutate().apply { this.alpha = alpha } }
        }
    }

    private fun Drawable.isRoundedRect(): Boolean {
        return when (this) {
            is ColorDrawable -> true
            is GradientDrawable -> shape == GradientDrawable.RECTANGLE
            is DrawableWrapper -> drawable?.isRoundedRect() != false
            is DrawableContainer -> currentOrNull?.isRoundedRect() != false
            is LayerDrawable -> (0 until numberOfLayers).all { getDrawable(it)?.isRoundedRect() != false }
            else -> false
        }
    }

    private fun ViewGroup.installWidgetPanel() {
        if (background is BlurPanelDrawable) return
        hosts.add(this)

        background = BlurPanelDrawable(background, onShown = { panel().refreshSoon() }) { canvas ->
            val shadows = ArrayList<WidgetShadow>()
            drawWidgetPanel(canvas, shadows)
            updateWidgetShadows(shadows)
        }
    }

    private fun ViewGroup.drawWidgetPanel(canvas: Canvas, shadows: MutableList<WidgetShadow>) {
        if (isSkippedSearchBar()) return
        val blurRadius = panelBlur()
        val blurTint = panelTint()
        val liquid = panelLiquid()
        if (!panelGlass()) return

        val targets = panelTargets()
        if (targets.isEmpty()) {
            if ((getExtraFieldSilently(PANEL_TARGET) as? List<*>)?.isNotEmpty() == true) panel().waitForContent()
            return
        }
        computePanelFrame(targets)
        targets.forEach { drawPanelTarget(canvas, it, blurRadius, blurTint, liquid, shadows) }
    }

    private fun ViewGroup.updateWidgetShadows(shadows: List<WidgetShadow>) {
        val previous = getExtraFieldSilently(WIDGET_SHADOWS) as? List<*> ?: emptyList<WidgetShadow>()
        if (previous == shadows) return
        setExtraField(WIDGET_SHADOWS, shadows)
        (parent?.parent as? View)?.postInvalidateOnAnimation()
    }

    private fun drawWidgetShadows(cellLayout: ViewGroup, canvas: Canvas) {
        val container = cellLayout.getFieldSilently("mShortcutsAndWidgets") as? ViewGroup ?: return
        if (container.visibility != View.VISIBLE) return
        val density = cellLayout.resources.displayMetrics.density

        for (index in 0 until container.childCount) {
            val child = container.getChildAt(index)
            if (child.visibility != View.VISIBLE || child.alpha <= 0f) continue
            val shadows = child.getExtraFieldSilently(WIDGET_SHADOWS) as? List<*> ?: continue
            if (shadows.isEmpty()) continue

            val save = canvas.save()
            canvas.translate(container.left + container.translationX, container.top + container.translationY)
            canvas.translate(child.left.toFloat(), child.top.toFloat())
            canvas.concat(child.matrix)
            shadows.filterIsInstance<WidgetShadow>().forEach { shadow ->
                shadowRect.set(shadow.left, shadow.top, shadow.right, shadow.bottom)
                shadow.radii.forEachIndexed { i, radius -> shadowRadii[i] = radius }
                shadowPath.reset()
                shadowPath.addRoundRect(shadowRect, shadowRadii, Path.Direction.CW)
                WallpaperGlass.drawLiquidShadow(
                    canvas, shadowPath, density, child.alpha * container.alpha, strength = shadow.strength,
                    shapeKey = listOf(shadowRect.width(), shadowRect.height(), shadow.radii)
                )
            }
            canvas.restoreToCount(save)
        }
    }

    private data class WidgetShadow(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val radii: List<Float>,
        val strength: Float
    )

    private fun ViewGroup.drawPanelTarget(
        canvas: Canvas,
        target: View,
        blurRadius: Int,
        blurTint: Int,
        liquid: Boolean,
        shadows: MutableList<WidgetShadow>
    ) {
        val mask = target.shapeMask()
        if (!targetBounds(target, rect, narrow = mask == null || target is AnalogClock)) return

        val shape = target.panelShape()
        val ownRadius = shape?.cornerRadius?.takeIf { it > 0f }
        val enforced = enforcedCorner(rect)
        val cornerRadius = maxOf(ownRadius ?: widgetCornerRadius(), enforced ?: 0f)
        val corner = minOf(cornerRadius, minOf(rect.width(), rect.height()) / 2f)
        val cornerRadii = (shape?.perCornerRadii(rect)
            ?: if (ownRadius == null) frameRadii(rect, corner) ?: target.joinedRadii(corner) else null)
            ?.also { radii -> if (enforced != null) for (i in radii.indices) radii[i] = maxOf(radii[i], corner) }

        val layer = if (mask != null) canvas.saveLayer(rect, null) else -1

        val drawn = if (drawBatterySaverIfEnabled(batterySaver.enabled && batterySaver.widgets, panelTintColor(blurTint), canvas, rect, corner, cornerRadii)) {
            true
        } else if (mask != null && liquid) {
            drawMaskedLiquid(canvas, target, mask)
        } else WallpaperGlass.draw(
            host = this,
            canvas = canvas,
            rect = rect,
            corner = corner,
            bottomCorner = corner,
            blurRadius = blurRadius.dp(this),
            tintColor = panelTintColor(blurTint),
            liquid = liquid,
            style = panelStyle(),
            dimColor = dockBackdropTint(),
            frostedBackdrop = dockBackdropRadius(),
            cornerRadii = cornerRadii,
            deferShadow = { bounds, radii ->
                shadows.add(
                    WidgetShadow(bounds.left, bounds.top, bounds.right, bounds.bottom, radii.toList(), panelStyle().shadow)
                )
            }
        )

        if (mask != null) {
            if (drawn) {
                canvas.saveLayer(rect, maskPaint)
                drawMask(canvas, target, mask)
                canvas.restore()
            }
            canvas.restoreToCount(layer)
            target.post { target.setShapeShown(!drawn) }
            return
        }
        if (drawn) return

        panel().draw(
            canvas = canvas,
            rect = rect,
            cornerRadius = cornerRadius,
            blurRadius = blurRadius.dp(this),
            tintColor = panelTintColor(blurTint),
            outline = panelStyle().takeUnless { liquid },
            cornerRadii = cornerRadii
        )
    }

    private fun View.enforcedCorner(bounds: RectF): Float? {
        if (!clipToOutline) return null
        val enforced = (getFieldSilently("isCornerRadiusEnforced") ?: getFieldSilently("mIsCornerRadiusEnforced")) as? Boolean
        if (enforced != true) return null
        val radius = (getFieldSilently("enforcedCornerRadius") ?: getFieldSilently("mEnforcedCornerRadius")) as? Float
        if (radius == null || radius <= 0f) return null
        val area = (getFieldSilently("enforcedRectangle") ?: getFieldSilently("mEnforcedRectangle")) as? Rect ?: return null
        if (abs(area.left - bounds.left) > FRAME_EDGE_SLACK || abs(area.top - bounds.top) > FRAME_EDGE_SLACK ||
            abs(area.right - bounds.right) > FRAME_EDGE_SLACK || abs(area.bottom - bounds.bottom) > FRAME_EDGE_SLACK
        ) return null
        return radius
    }

    private fun Drawable.gradientShape(): GradientDrawable? = when (this) {
        is GradientDrawable -> this
        is DrawableWrapper -> drawable?.gradientShape()
        is DrawableContainer -> currentOrNull?.gradientShape()
        is LayerDrawable -> (0 until numberOfLayers).firstNotNullOfOrNull { getDrawable(it)?.gradientShape() }
        else -> null
    }

    private fun View.panelShape(): GradientDrawable? =
        (this as? ImageView)?.drawable?.gradientShape() ?: background?.gradientShape()

    private fun ViewGroup.computePanelFrame(targets: List<View>) {
        panelFrame.setEmpty()
        targets.forEach { target -> if (targetBounds(target, frameBounds)) panelFrame.union(frameBounds) }
    }

    private fun frameRadii(bounds: RectF, corner: Float): FloatArray? {
        if (panelFrame.isEmpty) return null

        val left = bounds.left - panelFrame.left <= FRAME_EDGE_SLACK
        val top = bounds.top - panelFrame.top <= FRAME_EDGE_SLACK
        val right = panelFrame.right - bounds.right <= FRAME_EDGE_SLACK
        val bottom = panelFrame.bottom - bounds.bottom <= FRAME_EDGE_SLACK
        if (left && top && right && bottom) return null

        panelRadii.fill(if (left && top) corner else 0f, 0, 2)
        panelRadii.fill(if (top && right) corner else 0f, 2, 4)
        panelRadii.fill(if (right && bottom) corner else 0f, 4, 6)
        panelRadii.fill(if (bottom && left) corner else 0f, 6, 8)
        return panelRadii
    }

    private fun View.joinedRadii(corner: Float): FloatArray? {
        val group = parent as? ViewGroup ?: return null
        var joinedLeft = false
        var joinedTop = false
        var joinedRight = false
        var joinedBottom = false
        for (i in 0 until group.childCount) {
            val other = group.getChildAt(i)
            if (other === this || other.visibility != View.VISIBLE || other.width == 0 || other.height == 0) continue
            if (other !is ImageView && !other.hasPanel()) continue
            val rows = other.top < bottom && other.bottom > top
            val columns = other.left < right && other.right > left
            if (rows && abs(other.right - left) <= FRAME_EDGE_SLACK) joinedLeft = true
            if (rows && abs(other.left - right) <= FRAME_EDGE_SLACK) joinedRight = true
            if (columns && abs(other.bottom - top) <= FRAME_EDGE_SLACK) joinedTop = true
            if (columns && abs(other.top - bottom) <= FRAME_EDGE_SLACK) joinedBottom = true
        }
        if (!joinedLeft && !joinedTop && !joinedRight && !joinedBottom) return null

        panelRadii.fill(if (joinedLeft || joinedTop) 0f else corner, 0, 2)
        panelRadii.fill(if (joinedTop || joinedRight) 0f else corner, 2, 4)
        panelRadii.fill(if (joinedRight || joinedBottom) 0f else corner, 4, 6)
        panelRadii.fill(if (joinedBottom || joinedLeft) 0f else corner, 6, 8)
        return panelRadii
    }

    private fun GradientDrawable.perCornerRadii(bounds: RectF): FloatArray? {
        val radii = runCatching { cornerRadii }.getOrNull()?.takeIf { it.size == 8 } ?: return null
        val limit = minOf(bounds.width(), bounds.height()) / 2f
        for (i in 0 until 8) panelRadii[i] = minOf(radii[i], limit)
        return panelRadii
    }

    private fun View.sourcePanel(out: RectF): Float? {
        val host = getFieldSilently("mSourceView") as? ViewGroup ?: return null
        if (host.width <= 0 || host.height <= 0) return null

        val target = host.panelTargets().singleOrNull() ?: return null
        if (!host.targetBounds(target, sourceBounds)) return null

        val scaleX = width / host.width.toFloat()
        val scaleY = height / host.height.toFloat()
        val shape = target.panelShape()?.cornerRadius?.takeIf { it > 0f } ?: widgetCornerRadius()
        val corner = minOf(shape, minOf(sourceBounds.width(), sourceBounds.height()) / 2f)

        out.set(
            sourceBounds.left * scaleX,
            sourceBounds.top * scaleY,
            sourceBounds.right * scaleX,
            sourceBounds.bottom * scaleY
        )
        return minOf(corner * minOf(scaleX, scaleY), minOf(out.width(), out.height()) / 2f)
    }

    private fun View.installFloatingWidgetPanel() {
        if (background is BlurPanelDrawable) return
        hosts.add(this)

        background = BlurPanelDrawable(background, onShown = { panel().refreshSoon() }) { canvas ->
            if (!widgetGlass) return@BlurPanelDrawable
            if (width <= 0 || height <= 0) return@BlurPanelDrawable

            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            val cornerRadius = sourcePanel(rect)
                ?: (getFieldSilently("mOutlineRadius") as? Float)?.takeIf { it > 0f }
                ?: widgetCornerRadius()
            val corner = minOf(cornerRadius, minOf(rect.width(), rect.height()) / 2f)

            if (drawBatterySaverIfEnabled(batterySaver.enabled && batterySaver.widgets, tint(widgetBlurTint), canvas, rect, corner)) {
                return@BlurPanelDrawable
            }

            if (widgetUsesGlass() && WallpaperGlass.draw(
                    host = this,
                    canvas = canvas,
                    rect = rect,
                    corner = corner,
                    bottomCorner = corner,
                    blurRadius = widgetBlurRadius.dp(this),
                    tintColor = tint(widgetBlurTint),
                    liquid = widgetLiquid,
                    style = widgetStyle
                )
            ) return@BlurPanelDrawable

            panel().draw(
                canvas = canvas,
                rect = rect,
                cornerRadius = cornerRadius,
                blurRadius = widgetBlurRadius.dp(this),
                tintColor = tint(widgetBlurTint),
                outline = widgetStyle.takeUnless { widgetLiquid }
            )
        }
    }

    private fun View.drawBatterySaverIfEnabled(
        active: Boolean,
        tint: Int,
        canvas: Canvas,
        rect: RectF,
        corner: Float,
        radii: FloatArray? = null,
        alphaScale: Float = 1f
    ): Boolean {
        if (!active) return false
        BatterySaverHelper.drawPlainRect(
            canvas, rect, corner, radii, batterySaverPaint, batterySaverPath, tint, alphaScale
        )
        return true
    }

    private fun ViewGroup.dockBounds(out: RectF): Boolean {
        var top = Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        val qsb = getFieldSilently("mQsb") as? View

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility != View.VISIBLE || child.height == 0) continue
            if (child === qsb && !child.hasVisibleContent()) continue

            top = minOf(top, child.top + child.translationY)
            bottom = maxOf(bottom, child.bottom + child.translationY)
        }
        if (top == Float.MAX_VALUE) return false

        val margin = dockBlurMargin.dp(this)
        val autoPadding = (top - pageIndicatorBottom() - PAGE_INDICATOR_GAP.dp(this))
            .coerceIn(0f, DOCK_PADDING.dp(this))
        val paddingTop = if (customPaddingTop) dockPaddingTop.dp(this) else autoPadding
        val paddingBottom = if (customPaddingBottom) dockPaddingBottom.dp(this) else autoPadding
        val panelTop = top - paddingTop
        val panelBottom = if (dockAttached) {
            height.toFloat() + windowGapBelow()
        } else {
            maxOf(bottom + paddingBottom, panelTop)
        }
        out.set(margin, panelTop, width - margin, panelBottom)
        return !out.isEmpty
    }

    private fun View.hasVisibleContent(): Boolean {
        if (visibility != View.VISIBLE || alpha <= 0f || width == 0 || height == 0) return false
        background?.let { if ((it as? ColorDrawable)?.alpha != 0) return true }
        if (this !is ViewGroup) return javaClass != View::class.java
        for (i in 0 until childCount) {
            if (getChildAt(i).hasVisibleContent()) return true
        }
        return false
    }

    private fun View.pageIndicatorBottom(): Float {
        if (hidePageIndicator) return -Float.MAX_VALUE
        val workspace = context.launcherActivity()
            ?.let { it.getFieldSilently("mWorkspace") ?: it.callMethodSilently("getWorkspace") } as? View
            ?: return -Float.MAX_VALUE
        val indicator = workspace.getFieldSilently("mPageIndicator") as? View
            ?: return -Float.MAX_VALUE
        if (indicator.visibility != View.VISIBLE || indicator.height == 0) return -Float.MAX_VALUE

        val indicatorCenter = indicator.layoutTopInRoot() + indicator.height / 2
        return (indicatorCenter - layoutTopInRoot()).toFloat()
    }

    private fun Context.launcherActivity(): Activity? {
        var current: Context? = this
        while (current != null) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
        }
        return null
    }

    private fun View.layoutTopInRoot(): Int {
        var top = 0
        var current: View? = this
        while (current != null) {
            top += current.top
            current = current.parent as? View
        }
        return top
    }

    private fun View.windowGapBelow(): Float {
        getLocationInWindow(windowLocation)
        return (rootView.height - windowLocation[1] - height).coerceAtLeast(0).toFloat()
    }

    private fun View.panel(): BlurPanel {
        return getExtraFieldSilently(BLUR_PANEL) as? BlurPanel
            ?: BlurPanel(this).also { setExtraField(BLUR_PANEL, it) }
    }

    private fun View.tint(opacity: Int): Int {
        return tint(opacity, materialWidgetColor())
    }

    private fun View.dockTint(opacity: Int): Int {
        return tint(opacity, if (dockTintWidgetColor) materialWidgetColor() else folderBackgroundColor())
    }

    private fun View.tint(opacity: Int, materialColor: Int?): Int {
        val base = materialColor ?: run {
            if (!wallpaperChecked) {
                wallpaperChecked = true
                wallpaperIsLight = wallpaperIsLight(context)
            }
            val light = wallpaperIsLight ?: !isNightMode()
            if (light) Color.WHITE else Color.BLACK
        }
        return ColorUtils.setAlphaComponent(base, opacity.coerceIn(0, 100) * 255 / 100)
    }

    private fun View.isNightMode(): Boolean {
        return resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
    }

    private fun View.folderBackgroundColor(): Int? {
        val name = if (isNightMode()) "folder_background_dark" else "folder_background_light"
        val id = ResourceIds.find(resources, name, "color", context.packageName).takeIf { it != 0 }
            ?: return null
        return runCatching { context.getColor(id) }.getOrNull()
    }

    private fun View.materialWidgetColor(): Int? {
        val name = if (isNightMode()) "system_widget_background_dark" else "system_widget_background_light"
        val id = ResourceIds.find(resources, name, "color", "android").takeIf { it != 0 } ?: return null
        return runCatching { context.getColor(id) }.getOrNull()
    }

    private fun wallpaperIsLight(context: Context): Boolean? {
        return runCatching {
            WallpaperManager.getInstance(context)
                .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                ?.colorHints
                ?.let { it and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0 }
        }.getOrNull()
    }

    private fun registerWallpaperColorsListener() {
        if (wallpaperListenerRegistered) return
        wallpaperListenerRegistered = true

        runCatching {
            WallpaperManager.getInstance(mContext).addOnColorsChangedListener(
                { colors, which ->
                    if (which and WallpaperManager.FLAG_SYSTEM == 0) return@addOnColorsChangedListener
                    WallpaperGlass.invalidateWallpaper(mContext)
                    wallpaperIsLight = colors?.let {
                        it.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
                    }
                    hostSnapshot().forEach { it.postInvalidate() }
                },
                Handler(Looper.getMainLooper())
            )
        }
    }

    private fun View.isHotseatSearchBar(): Boolean {
        if (ResourceIds.entryName(resources, id) == HOTSEAT_SEARCH_ID) return true
        val hotseat = hotseatClass ?: return false
        var current = parent
        while (current is View) {
            if (hotseat.isInstance(current)) return true
            current = current.parent
        }
        return false
    }

    private fun View.onDock(): Boolean {
        if (!dockPanelOn) return false
        val parent = parent ?: return false
        dockMembership[this]?.takeIf { it.first.get() === parent }?.let { return it.second }
        val member = isHotseatSearchBar()
        dockMembership[this] = WeakReference(parent) to member
        return member
    }

    private fun View.dockBackdropRadius(): Float =
        when {
            dockBlurRadius <= 0 || !onDock() -> 0f
            dockLiquid -> WallpaperGlass.liquidBlur(dockBlurRadius.dp(this))
            else -> dockBlurRadius.dp(this)
        }

    private fun View.dockBackdropTint(): Int = if (onDock()) dockTint(dockBlurTint) else 0

    private fun View.isSkippedSearchBar(): Boolean = isSearchBar() && !isHotseatSearchBar()

    private fun View.panelBlur(): Int = if (isHotseatSearchBar()) searchBlurRadius else widgetBlurRadius

    private fun View.panelTint(): Int = if (isHotseatSearchBar()) searchBlurTint else widgetBlurTint

    private fun View.panelLiquid(): Boolean = if (isHotseatSearchBar()) searchLiquid else widgetLiquid

    private fun View.panelStyle(): GlassStyle = if (isHotseatSearchBar()) searchStyle else widgetStyle

    private fun View.panelTintColor(opacity: Int): Int {
        val original = (getExtraFieldSilently(PANEL_COLOR) as? Int)?.takeIf { isHotseatSearchBar() }
            ?: return tint(opacity)
        return ColorUtils.setAlphaComponent(original, opacity.coerceIn(0, 100) * 255 / 100)
    }

    private fun View.panelGlass(): Boolean = if (isHotseatSearchBar()) searchGlass else widgetGlass

    private fun View.panelClear(): Boolean = if (isHotseatSearchBar()) searchGlass else widgetClearBackground

    private fun View.isSearchBar(): Boolean {
        return ResourceIds.entryName(resources, id)?.startsWith("search_container") == true
    }

    private fun View.widgetCornerRadius(): Float {
        return runCatching {
            Resources.getSystem().getDimension(android.R.dimen.system_app_widget_background_radius)
        }.getOrDefault(DEFAULT_WIDGET_CORNER.dp(this))
    }

    private fun ViewGroup.clearLargeBackgrounds(hostArea: Int) {
        if (hostArea <= 0) return

        val colors = linkedSetOf<Int>()
        clearLargeBackgrounds(hostArea, colors, sectionPanels().toSet())
        if (colors.isNotEmpty()) {
            colors.maxByOrNull { Color.alpha(it) }?.let { setExtraField(PANEL_COLOR, it) }
            clearMatchingBackgrounds(colors)
        }
    }

    private fun ViewGroup.clearLargeBackgrounds(hostArea: Int, colors: MutableSet<Int>, sections: Set<View>) {
        if (this is AdapterView<*>) return
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val isLargeArea = child.width * child.height >= hostArea * LARGE_BACKGROUND_RATIO
            val isLarge = isLargeArea || child in sections

            if (isLarge && child.shapeMask() != null && !WallpaperGlass.isAvailable()) {
                if (child is ViewGroup) child.clearLargeBackgrounds(hostArea, colors, sections)
                continue
            }

            if (isLarge) {
                child.background?.takeIf { it.isFilled() }?.let { background ->
                    if (isLargeArea) {
                        (child.backgroundTintList?.defaultColor ?: background.fillColor())?.let { colors.add(it) }
                    }
                    child.setExtraField(ORIGINAL_BACKGROUND_ALPHA, background.alpha)
                    child.background = background.mutate().apply { alpha = 0 }
                    child.setExtraField(CLEARED, true)
                }

                if (child.isShapeImage() && (child as ImageView).imageAlpha != 0) {
                    child.imageTintList?.defaultColor?.let { colors.add(it) }
                    child.setExtraField(ORIGINAL_IMAGE_ALPHA, child.imageAlpha)
                    child.imageAlpha = 0
                    child.setExtraField(CLEARED, true)
                } else if (child is ImageView && child.imageAlpha != 0 && child.drawable?.isPlainShape() == true &&
                    child.drawable?.isFilled() == true && child.drawable?.isLevelBased() != true
                ) {
                    (child.imageTintList?.defaultColor ?: child.drawable?.fillColor())?.let { colors.add(it) }
                    child.setExtraField(ORIGINAL_IMAGE_ALPHA, child.imageAlpha)
                    child.imageAlpha = 0
                    child.setExtraField(CLEARED, true)
                }
            }

            if (child is ViewGroup) child.clearLargeBackgrounds(hostArea, colors, sections)
        }
    }

    private fun ViewGroup.restoreClearedBackgrounds() {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            (child.getExtraFieldSilently(ORIGINAL_BACKGROUND_ALPHA) as? Int)?.let { alpha ->
                child.background?.alpha = alpha
                child.setExtraField(ORIGINAL_BACKGROUND_ALPHA, null)
            }
            (child.getExtraFieldSilently(ORIGINAL_IMAGE_ALPHA) as? Int)?.let { alpha ->
                (child as? ImageView)?.imageAlpha = alpha
                child.setExtraField(ORIGINAL_IMAGE_ALPHA, null)
            }
            if (child.getExtraFieldSilently(CLEARED) == true) child.setExtraField(CLEARED, null)
            if (child is ViewGroup) child.restoreClearedBackgrounds()
        }
        setExtraField(PANEL_COLOR, null)
        setExtraField(PANEL_TARGET, null)
    }

    private fun ViewGroup.clearMatchingBackgrounds(colors: Set<Int>) {
        if (this is AdapterView<*>) return
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child is TextView || child is ViewGroup) {
                child.background?.takeIf { it.isFilled() && it.alpha != 0 }?.let { background ->
                    val color = background.fillColor() ?: return@let
                    if (colors.any { it.matches(color) }) {
                        child.setExtraField(ORIGINAL_BACKGROUND_ALPHA, background.alpha)
                        child.background = background.mutate().apply { alpha = 0 }
                    }
                }
            }
            if (child is ViewGroup) child.clearMatchingBackgrounds(colors)
        }
    }

    private fun Int.matches(other: Int): Boolean {
        return abs(Color.red(this) - Color.red(other)) <= COLOR_TOLERANCE &&
                abs(Color.green(this) - Color.green(other)) <= COLOR_TOLERANCE &&
                abs(Color.blue(this) - Color.blue(other)) <= COLOR_TOLERANCE
    }

    private fun Drawable.fillColor(): Int? {
        return when (this) {
            is ColorDrawable -> color
            is GradientDrawable -> color?.defaultColor ?: colors?.firstOrNull()
            is ShapeDrawable -> paint.color
            is DrawableWrapper -> drawable?.fillColor()
            is DrawableContainer -> currentOrNull?.fillColor()
            is LayerDrawable -> (numberOfLayers - 1 downTo 0).firstNotNullOfOrNull { layer(it)?.fillColor() }
            else -> null
        }
    }

    private fun Drawable.isFilled(): Boolean {
        if (alpha == 0) return false
        return when (this) {
            is ColorDrawable -> Color.alpha(color) != 0
            is GradientDrawable -> colors?.any { Color.alpha(it) != 0 }
                ?: color?.let { Color.alpha(it.defaultColor) != 0 || it.isStateful }
                ?: false
            is ShapeDrawable -> Color.alpha(paint.color) != 0 || paint.shader != null
            is DrawableWrapper -> drawable?.isFilled() == true
            is DrawableContainer -> currentOrNull?.isFilled() == true
            is LayerDrawable -> (0 until numberOfLayers).any { layer(it)?.isFilled() == true }
            else -> true
        }
    }

    private fun LayerDrawable.layer(index: Int): Drawable? {
        return if (getId(index) == android.R.id.mask) null else getDrawable(index)
    }

    private fun View.isShapeImage(): Boolean {
        if (this !is ImageView) return false
        val group = parent as? ViewGroup ?: return false
        if (group.childCount < 2 || group.getChildAt(0) !== this) return false
        if (drawable?.isLevelBased() == true) return false
        var source = drawable
        while (source is DrawableWrapper) source = source.drawable
        return source is VectorDrawable
    }

    private fun View.hasPanel(): Boolean {
        if (getExtraFieldSilently(CLEARED) == true) return true
        if (clockDial() != null) return true
        if (isShapeImage()) return true
        if (background?.isFilled() == true) return true
        return this is ImageView && imageAlpha != 0 &&
                drawable?.let { it.isPlainShape() && it.isFilled() && !it.isLevelBased() } == true
    }

    private fun Drawable.isLevelBased(): Boolean {
        return when (this) {
            is ClipDrawable, is ScaleDrawable -> true
            is DrawableWrapper -> drawable?.isLevelBased() == true
            is DrawableContainer -> currentOrNull?.isLevelBased() == true
            is LayerDrawable -> (0 until numberOfLayers).any { getDrawable(it)?.isLevelBased() == true }
            else -> false
        }
    }

    private fun ViewGroup.panelTargets(): List<View> {
        val cached = (getExtraFieldSilently(PANEL_TARGET) as? List<*>)?.filterIsInstance<View>()
        if (!cached.isNullOrEmpty() && cached.all { it.isAttachedToWindow && it.isInside(this) }) return cached

        return findPanelTargets().also { setExtraField(PANEL_TARGET, it) }
    }

    private fun View.isInside(ancestor: View): Boolean {
        var current = parent
        while (current is View) {
            if (current === ancestor) return true
            current = current.parent
        }
        return false
    }

    private fun ViewGroup.findPanelTargets(): List<View> {
        val single = findPanelTarget()
        val sections = withoutStacked(sectionPanels())
        if (sections.isEmpty() || single == null) return sections.ifEmpty { listOfNotNull(single) }
        if (single in sections) return sections
        return if (single.area() > sections.sumOf { it.area() }) listOf(single) else sections
    }

    private fun View.area(): Int = width * height

    private fun ViewGroup.contentArea(): Int {
        contentRect.setEmpty()
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility != View.VISIBLE || child.width == 0 || child.height == 0) continue
            contentRect.union(
                child.left + child.translationX,
                child.top + child.translationY,
                child.right + child.translationX,
                child.bottom + child.translationY
            )
        }
        if (!contentRect.intersect(0f, 0f, width.toFloat(), height.toFloat())) return width * height
        return (contentRect.width() * contentRect.height()).toInt()
    }

    private fun ViewGroup.withoutStacked(sections: List<View>): List<View> {
        if (sections.size < 2) return sections
        val bounds = sections.map { target -> RectF().also { targetBounds(target, it) } }
        return sections.filterIndexed { index, _ ->
            bounds.indices.none { other ->
                other != index && bounds[other].covers(bounds[index]) &&
                        (other < index || !bounds[index].covers(bounds[other]))
            }
        }
    }

    private fun RectF.covers(other: RectF): Boolean {
        return left - other.left <= FRAME_EDGE_SLACK && top - other.top <= FRAME_EDGE_SLACK &&
                other.right - right <= FRAME_EDGE_SLACK && other.bottom - bottom <= FRAME_EDGE_SLACK
    }

    private fun ViewGroup.sectionPanels(): List<View> {
        val hostArea = contentArea()
        if (hostArea <= 0) return emptyList()

        fun visit(group: ViewGroup): List<View>? {
            if (group is AdapterView<*>) return null
            val sections = (0 until group.childCount).map { group.getChildAt(it) }.filter {
                it.visibility == View.VISIBLE && it.area() > 0 && it.hasPanel() &&
                        (it.width >= group.width * SECTION_SPAN || it.height >= group.height * SECTION_SPAN)
            }
            if (sections.size >= 2 && sections.sumOf { it.area() } >= hostArea * LARGE_BACKGROUND_RATIO) return sections
            for (i in 0 until group.childCount) {
                (group.getChildAt(i) as? ViewGroup)?.let { child -> visit(child)?.let { return it } }
            }
            return null
        }

        return visit(this).orEmpty()
    }

    private fun ViewGroup.findPanelTarget(): View? {
        val hostArea = contentArea()
        if (hostArea <= 0) return null

        var best: View? = null
        var bestArea = 0

        fun visit(group: ViewGroup) {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child.visibility != View.VISIBLE) continue

                val area = child.width * child.height
                val isPanel = child.hasPanel()
                if (isPanel && area >= hostArea * LARGE_BACKGROUND_RATIO && area >= bestArea) {
                    best = child
                    bestArea = area
                }
                if (child is ViewGroup) visit(child)
            }
        }

        visit(this)
        return best
    }

    private fun ViewGroup.targetBounds(target: View, out: RectF, narrow: Boolean = true): Boolean {
        var left = 0f
        var top = 0f
        var current: View? = target
        while (current != null && current !== this) {
            left += current.left + current.translationX
            top += current.top + current.translationY
            current = current.parent as? View
        }
        if (current !== this) return false

        out.set(left, top, left + target.width, top + target.height)
        if (narrow) target.narrowToImage(out)
        return !out.isEmpty
    }

    private fun View.clockDial(): Drawable? {
        if (this !is AnalogClock) return null
        val dial = getFieldSilently("mDial") as? Drawable ?: return null
        if (dial.intrinsicWidth <= 0 || dial.intrinsicHeight <= 0) return null
        var source: Drawable? = dial
        while (source is DrawableWrapper) source = source.drawable
        return dial.takeIf { source is VectorDrawable || (dial.isPlainShape() && dial.isFilled()) }
    }

    private fun View.dialScale(dial: Drawable): Float {
        val scale = minOf(width.toFloat() / dial.intrinsicWidth, height.toFloat() / dial.intrinsicHeight)
        return scale.coerceAtMost(1f)
    }

    private fun View.dialRect(dial: Drawable, out: RectF) {
        val scale = dialScale(dial)
        val centerX = width / 2f
        val centerY = height / 2f
        val halfWidth = dial.intrinsicWidth * scale / 2f
        val halfHeight = dial.intrinsicHeight * scale / 2f
        out.set(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight)
    }

    private fun View.narrowToImage(out: RectF) {
        clockDial()?.let { dial ->
            dialRect(dial, imageRect)
            imageRect.offset(out.left, out.top)
            if (!imageRect.isEmpty) out.intersect(imageRect)
            return
        }
        val image = (this as? ImageView)?.drawable ?: return
        if (image.intrinsicWidth <= 0 || image.intrinsicHeight <= 0) return

        imageRect.set(image.bounds)
        imageMatrix.mapRect(imageRect)
        imageRect.offset(out.left + paddingLeft, out.top + paddingTop)
        if (!imageRect.isEmpty) out.intersect(imageRect)
    }

    private fun Drawable.isPlainShape(): Boolean {
        return when (this) {
            is ColorDrawable, is GradientDrawable, is ShapeDrawable -> true
            is LayerDrawable -> (0 until numberOfLayers).all { getDrawable(it)?.isPlainShape() != false }
            is DrawableWrapper -> drawable?.isPlainShape() != false
            is DrawableContainer -> currentOrNull?.isPlainShape() != false
            else -> false
        }
    }

    private fun Int.dp(view: View): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            toFloat(),
            view.resources.displayMetrics
        )
    }

    private val dockMembership get() = scratch.dockMembership

    init {
        instance = WeakReference(this)
    }

    private fun hostSnapshot(): List<View> = synchronized(hosts) { hosts.liveItems() }

    private val DrawableContainer.currentOrNull: Drawable?
        get() = current

    companion object {
        private var instance: WeakReference<BlurPanels>? = null

        fun dockBackdropRadius(view: View): Float = instance?.get()?.run { view.dockBackdropRadius() } ?: 0f

        fun dockBackdropTint(view: View): Int = instance?.get()?.run { view.dockBackdropTint() } ?: 0

        fun installSearchPill(view: View) {
            instance?.get()?.run { view.installSearchPillPanel() }
        }

        fun dockVisualTop(hotseat: ViewGroup): Float? = instance?.get()?.run { hotseat.dockVisualTop() }

        fun hotseatVisibility(hotseat: ViewGroup): Float = instance?.get()?.run {
            val cover = (hotseat.parent as? ViewGroup)?.let { drawerCover(it) } ?: 0f
            hotseat.visibleAlpha() * (1f - cover)
        } ?: hotseat.alpha

        private const val BLUR_PANEL = "pleBlurPanel"
        private const val PANEL_TARGET = "plePanelTarget"
        private const val WIDGET_SHADOWS = "pleWidgetShadows"
        private const val SMARTSPACE_SHADOWS = "pleSmartspaceShadows"
        private const val SHORTCUT_CONTAINER = ".ShortcutAndWidgetContainer"
        private const val DEFAULT_BLUR = 5
        private const val DEFAULT_TINT = 40
        private const val HOTSEAT_SEARCH_ID = "search_container_hotseat"
        private const val QSB_OUTER_DRAWABLE = ".QsbOuterDrawable"
        private const val OUTER_OPACITY = "mOpacity"
        private const val AI_MODE_BUTTON = "ai_mode_button"
        private const val INNER_PILL_ALPHA = 128
        private const val PANEL_COLOR = "plePanelColor"
        private const val SEARCH_CORNER = "pleSearchCorner"
        private const val POPUP_FROST = "plePopupFrost"
        private const val POPUP_JOIN = "plePopupJoin"
        private const val COMPOSE_GLASS = "pleComposeGlass"
        private const val COMPOSE_POPUP = "pleComposePopup"
        private const val COMPOSE_SHADER = "pleComposeShader"
        private const val COMPOSE_ARROW = "pleComposeArrow"
        private const val COMPOSE_DIALOG = "pleComposeDialog"
        private const val ORIGINAL_BACKGROUND_ALPHA = "pleOriginalBackgroundAlpha"
        private const val ORIGINAL_IMAGE_ALPHA = "pleOriginalImageAlpha"
        private const val SHAPE_MASK = "pleShapeMask"
        private const val CLEARED = "pleCleared"
        private const val COLOR_TOLERANCE = 6
        private const val GLASS_OVERLAY = "pleGlassOverlay"
        private const val GLASS_APPEAR_SPEED = 2.5f
        private const val RESUME_REFRESH_DELAY = 300L
        private const val DEFAULT_DOCK_CORNER = 28
        private const val DEFAULT_WIDGET_CORNER = 24
        private const val FRAME_EDGE_SLACK = 1f
        private const val DEFAULT_DOCK_MARGIN = 12
        private val LAYERED_CONTAINERS = listOf(".Workspace", ".Hotseat", ".ShortcutAndWidgetContainer")
        private const val BACKGROUND_OFF = "off"
        private const val BACKGROUND_LIQUID = "liquid"
        private const val TINT_FOLDER = "folder"
        private const val TINT_WIDGET = "widget"
        private const val STYLE_FLOATING = "floating"
        private const val STYLE_ATTACHED = "attached"
        private const val DOCK_PADDING = 12
        private const val PAGE_INDICATOR_GAP = 8
        private const val LARGE_BACKGROUND_RATIO = 0.5f
        private const val SECTION_SPAN = 0.9f
        private val PANEL_STYLE_KEYS = listOf(
            GlassTarget.DOCK,
            GlassTarget.WIDGETS,
            GlassTarget.SEARCH_BAR,
            GlassTarget.SEARCH_PILL,
            GlassTarget.DRAWER_SEARCH,
            GlassTarget.SMARTSPACE,
            GlassTarget.APP_POPUP,
            GlassTarget.OPTIONS_POPUP
        ).flatMap { it.styleKeys }
    }
}
