package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.Rect
import android.graphics.PixelFormat
import android.graphics.ColorFilter
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_DRAWER_BACKGROUND_OPACITY
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DISABLE_RECENTS_LIVE_TILE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FOLDER_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FOLDER_BACKGROUND_BLUR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FOLDER_BACKGROUND_OPACITY
import com.drdisagree.pixellauncherenhanced.data.common.Constants.RECENTS_BACKGROUND_OPACITY
import com.drdisagree.pixellauncherenhanced.data.common.PanelBackground
import com.drdisagree.pixellauncherenhanced.data.glass.GlassShader
import com.drdisagree.pixellauncherenhanced.data.glass.GlassStyle
import com.drdisagree.pixellauncherenhanced.data.glass.GlassTarget
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.reloadLauncher
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.BatterySaverHelper
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.BlurPanel
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.DragPreviewGlass
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.FolderFrost
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.FolderShape
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.ResourceIds
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.WallpaperGlass
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getAnyFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getField
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.folderPreviewBounds
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getStaticFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.hook.HookParam
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap

class OpacityModifier(context: Context) : ModPack(context) {

    private var appDrawerBackgroundOpacity: Int = -1
    private val sheetLayer = ThreadLocal<Int>()
    private var recentsBackgroundOpacity: Int = -1
    private var disableRecentsLiveTile: Boolean = false
    private var folderBackgroundOpacity: Int = -1
    private val shapeCorners = WeakHashMap<Any, Pair<Float, Float>>()
    private val addToPathMethods = HashMap<Class<*>, Method?>()
    private val folderPaths = WeakHashMap<Any, Pair<Float, Path>>()
    private var folderColorKey: Int? = null
    private var folderColor: Int? = null
    private val folderGlassRect = RectF()
    private val folderOutlinePath = Path()
    private var pendingFolderOutline: Any? = null
    private var outlinedFolderBackground: GradientDrawable? = null
    private var outlinedFolderFrost: FolderFrost? = null
    private var outlinedFolderClip: Path? = null
    private var folderBackgroundBlur: Int = 0
    private var folderLiquid = false
    private var folderStyle = GlassStyle.DEFAULT
    private var folderPanelStyle = GlassStyle.DEFAULT
    private var batterySaver = BatterySaverHelper.Config()
    private var folderBlurAnimator: ValueAnimator? = null
    private var folderFrost: FolderFrost? = null
    private val previewRect = RectF()
    private val previewBounds = Rect()

    init {
        instance = WeakReference(this)
    }

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            appDrawerBackgroundOpacity = getSliderInt(APP_DRAWER_BACKGROUND_OPACITY, -1) * 255 / 100
            recentsBackgroundOpacity = getSliderInt(RECENTS_BACKGROUND_OPACITY, -1) * 255 / 100
            disableRecentsLiveTile = getBoolean(DISABLE_RECENTS_LIVE_TILE, false)
            val folderBackground = PanelBackground.supported(getString(FOLDER_BACKGROUND, BACKGROUND_OFF))
            batterySaver = BatterySaverHelper.readConfig(this)
            val bsFolders = batterySaver.enabled && batterySaver.folders
            val folderEnabled = folderBackground != BACKGROUND_OFF && !bsFolders
            folderBackgroundBlur = if (folderEnabled) getSliderInt(FOLDER_BACKGROUND_BLUR, DEFAULT_FOLDER_BLUR) else 0
            folderLiquid = folderBackground == BACKGROUND_LIQUID && !bsFolders
            folderStyle = GlassTarget.FOLDERS.readStyle(this::getSliderInt, this::getInt)
            folderPanelStyle = folderStyle.copy(outlineWidth = 0f)
            folderBackgroundOpacity = if (folderEnabled) {
                getSliderInt(FOLDER_BACKGROUND_OPACITY, DEFAULT_FOLDER_TINT) * 255 / 100
            } else -1
        }

        if (BatterySaverHelper.isBatterySaverKey(key.firstOrNull())) {
            WallpaperGlass.onOffsetsChanged()
            return
        }

        if (key.firstOrNull() in setOf(FOLDER_BACKGROUND_OPACITY, FOLDER_BACKGROUND)) reloadLauncher(mContext)
        if (key.firstOrNull() in GlassTarget.FOLDERS.styleKeys) WallpaperGlass.onOffsetsChanged()
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        BatterySaverHelper.register(mContext) { updatePrefs(BATTERY_SAVER_ENABLED) }

        val allAppsStateClass = findClass("com.android.launcher3.uioverrides.states.AllAppsState")
        val overviewStateClass = findClass("com.android.launcher3.uioverrides.states.OverviewState")
        val quickSwitchStateClass =
            findClass("com.android.launcher3.uioverrides.states.QuickSwitchState")
        val recentsStateClass = findClass("com.android.quickstep.fallback.RecentsState")
        val hintStateClass = findClass(
            "com.android.launcher3.states.HintState",
            "com.android.launcher3.uioverrides.states.HintState"
        )
        val activityAllAppsContainerViewClass =
            findClass("com.android.launcher3.allapps.ActivityAllAppsContainerView")
        val taskbarAllAppsSlideInViewClass = findClass(
            "com.android.launcher3.taskbar.allapps.TaskbarAllAppsSlideInView",
            suppressError = true
        )
        val scrimColorsClass = findClass(
            "com.android.launcher3.views.ScrimColors",
            suppressError = true
        )

        fun HookParam.updateScrimColorVariable() {
            val mScrimColor = thisObject.getFieldSilently("mScrimColor") as? Int

            if (mScrimColor != null) {
                thisObject.setField(
                    "mScrimColor",
                    ColorUtils.setAlphaComponent(
                        mScrimColor,
                        appDrawerBackgroundOpacity
                    )
                )
            }
        }

        activityAllAppsContainerViewClass
            .hookConstructor()
            .runAfter { param ->
                if (appDrawerBackgroundOpacity < 0) return@runAfter

                param.updateScrimColorVariable()
            }

        activityAllAppsContainerViewClass
            .hookMethod("updateHeaderScroll")
            .runAfter { param ->
                if (appDrawerBackgroundOpacity < 0) return@runAfter

                if (appDrawerBackgroundOpacity != 255) {
                    param.thisObject.setFieldSilently("mHeaderColor", Color.TRANSPARENT)
                    param.thisObject.callMethodSilently("invalidateHeader")
                }
            }

        activityAllAppsContainerViewClass
            .hookMethod(
                "getHeaderColor",
                "getScrimColor",
                "getBackgroundColor",
                "getBottomSheetBackgroundColor"
            )
            .suppressError()
            .runBefore { param ->
                if (appDrawerBackgroundOpacity < 0) return@runBefore

                param.updateScrimColorVariable()
            }
            .runAfter { param ->
                if (appDrawerBackgroundOpacity < 0) return@runAfter

                param.result = ColorUtils.setAlphaComponent(
                    param.result as Int,
                    appDrawerBackgroundOpacity
                )
            }

        activityAllAppsContainerViewClass
            .hookMethod("drawOnScrimWithScaleAndBottomOffset", "drawOnScrimWithScale")
            .suppressError()
            .runBefore { param ->
                sheetLayer.remove()
                if (appDrawerBackgroundOpacity !in 0..254) return@runBefore
                if (param.thisObject.getFieldSilently("mScrimColor") is Int) return@runBefore

                if (appDrawerBackgroundOpacity == 0) {
                    param.result = null
                    return@runBefore
                }
                val canvas = param.args.getOrNull(0) as? Canvas ?: return@runBefore
                sheetLayer.set(canvas.saveLayerAlpha(null, appDrawerBackgroundOpacity))
            }
            .runAfter { param ->
                val save = sheetLayer.get() ?: return@runAfter
                sheetLayer.remove()
                (param.args.getOrNull(0) as? Canvas)?.restoreToCount(save)
            }

        allAppsStateClass
            .hookMethod("getWorkspaceScrimColor")
            .runAfter { param ->
                if (appDrawerBackgroundOpacity < 0) return@runAfter

                val deviceProfile = param.args[0].callMethodSilently("getDeviceProfile")
                val isTablet = (deviceProfile.getFieldSilently("isTablet") as? Boolean
                    ?: deviceProfile
                        .getAnyFieldSilently("mDeviceProperties", "deviceProperties")
                        .getAnyFieldSilently("isTablet", "isLargeScreen") as? Boolean) == true

                if (!isTablet) {
                    if (param.result is Int) {
                        param.result = ColorUtils.setAlphaComponent(
                            param.result as Int,
                            appDrawerBackgroundOpacity
                        )
                    } else {
                        param.result = getScrimColors(
                            param.result,
                            scrimColorsClass!!,
                            appDrawerBackgroundOpacity
                        )
                    }
                }
            }

        taskbarAllAppsSlideInViewClass
            .hookMethod("getScrimColor")
            .runAfter { param ->
                if (appDrawerBackgroundOpacity < 0) return@runAfter

                param.result = ColorUtils.setAlphaComponent(
                    param.result as Int,
                    appDrawerBackgroundOpacity
                )
            }

        overviewStateClass
            .hookMethod("getWorkspaceScrimColor")
            .runAfter { param ->
                if (recentsBackgroundOpacity < 0) return@runAfter

                if (param.result is Int) {
                    param.result = ColorUtils.setAlphaComponent(
                        param.result as Int,
                        recentsBackgroundOpacity
                    )
                } else {
                    param.result = getScrimColors(
                        param.result,
                        scrimColorsClass!!,
                        recentsBackgroundOpacity
                    )
                }
            }

        quickSwitchStateClass
            .hookMethod("getWorkspaceScrimColor")
            .runAfter { param ->
                if (recentsBackgroundOpacity < 0) return@runAfter

                val launcher = param.args[0]
                val deviceProfile = launcher.callMethod("getDeviceProfile")
                val isTaskbarPresentInApps =
                    deviceProfile.callMethodSilently("isTaskbarPresentInApps") as? Boolean
                        ?: deviceProfile.getField("isTaskbarPresentInApps") as Boolean
                val currentResult = param.result as Int

                if (currentResult != Color.TRANSPARENT && !isTaskbarPresentInApps) {
                    if (param.result is Int) {
                        param.result = ColorUtils.setAlphaComponent(
                            param.result as Int,
                            recentsBackgroundOpacity
                        )
                    } else {
                        param.result = getScrimColors(
                            param.result,
                            scrimColorsClass!!,
                            recentsBackgroundOpacity
                        )
                    }
                }
            }

        recentsStateClass
            .hookMethod("getScrimColor")
            .runAfter { param ->
                if (recentsBackgroundOpacity < 0) return@runAfter

                if (param.result is Int) {
                    param.result = ColorUtils.setAlphaComponent(
                        param.result as Int,
                        recentsBackgroundOpacity
                    )
                } else {
                    param.result = getScrimColors(
                        param.result,
                        scrimColorsClass!!,
                        recentsBackgroundOpacity
                    )
                }
            }

        hintStateClass
            .hookMethod("getWorkspaceScrimColor")
            .runAfter { param ->
                if (recentsBackgroundOpacity < 0) return@runAfter

                if (param.result is Int) {
                    param.result = ColorUtils.setAlphaComponent(
                        param.result as Int,
                        recentsBackgroundOpacity
                    )
                } else {
                    param.result = getScrimColors(
                        param.result,
                        scrimColorsClass!!,
                        recentsBackgroundOpacity
                    )
                }
            }

        findClass("com.android.launcher3.folder.Folder")
            .hookMethod("onFinishInflate", "animateOpen")
            .suppressError()
            .runAfter { param ->
                (param.thisObject.getFieldSilently("mBackground") as? GradientDrawable)
                    ?.alpha = folderBackgroundOpacity.takeIf { it >= 0 } ?: 255
            }

        findClass("com.android.launcher3.views.ClipIconView", suppressError = true)
            .hookMethod("draw")
            .suppressError()
            .runBefore { param ->
                val view = param.thisObject as? View ?: return@runBefore
                val floating = view.parent as? View ?: return@runBefore
                val original = floating.getFieldSilently("mOriginalIcon") as? View ?: return@runBefore
                if (!original.javaClass.name.endsWith(".FolderIcon")) return@runBefore
                if (GestureMod.coversFolder(original) || !targetsWholeFolder(floating)) return@runBefore
                val background = view.getFieldSilently("mBackground") as? Drawable ?: return@runBefore
                if (background is FloatingFolderGlass) return@runBefore

                val foreground = view.getFieldSilently("mForeground") as? Drawable
                if (foreground != null && foreground !is LiveFolderPreview) {
                    view.setFieldSilently(
                        "mForeground",
                        LiveFolderPreview(foreground, background, view, original).apply { bounds = foreground.bounds }
                    )
                }
                if (folderGlass()) {
                    view.setFieldSilently(
                        "mBackground",
                        FloatingFolderGlass(background, view, original).apply { bounds = background.bounds }
                    )
                }
            }
            .runAfter { param ->
                (param.thisObject.getFieldSilently("mBackground") as? FloatingFolderGlass)?.let {
                    param.thisObject.setFieldSilently("mBackground", it.inner)
                }
                (param.thisObject.getFieldSilently("mForeground") as? LiveFolderPreview)?.let {
                    param.thisObject.setFieldSilently("mForeground", it.inner)
                }
            }

        findClass("com.android.launcher3.folder.PreviewBackground")
            .hookMethod("drawBackground")
            .suppressError()
            .runAround(before = { param ->
                if (FolderShape.isDrawing) return@runAround
                val glass = folderGlass()
                if (folderBackgroundOpacity < 0 && !glass) return@runAround

                val color = param.thisObject.getFieldSilently("mBgColor") as? Int ?: return@runAround
                param.setObjectExtra(PREVIEW_ORIGINAL_COLOR, color)

                val context = param.thisObject.getFieldSilently("mContext") as? Context
                val base = context?.takeIf { glass }?.folderBackgroundColor() ?: color
                val alpha = if (folderBackgroundOpacity >= 0) folderBackgroundOpacity else Color.alpha(base)
                param.thisObject.setFieldSilently("mBgColor", ColorUtils.setAlphaComponent(base, alpha))
            }, after = { param ->
                if (FolderShape.isDrawing) return@runAround
                (param.getObjectExtra(PREVIEW_ORIGINAL_COLOR) as? Int)?.let {
                    param.thisObject.setFieldSilently("mBgColor", it)
                }
                (param.args.getOrNull(0) as? Canvas)?.let { drawQueuedFolderOutline(param.thisObject, it) }
            })

        DragPreviewGlass.install()
        val folderClass = findClass("com.android.launcher3.folder.Folder")

        folderClass
            .hookMethod("animateOpen")
            .suppressError()
            .runAfter { param ->
                if (!folderGlass()) return@runAfter

                val folder = param.thisObject as View
                val dragLayer = folder.parent as? ViewGroup ?: return@runAfter
                val frosted = folder.getExtraFieldSilently(FOLDER_FROST) as? FolderFrost
                    ?: FolderFrost(folder).also { folder.setExtraField(FOLDER_FROST, it) }

                val ownBlur = folderBackgroundBlur * folder.resources.displayMetrics.density
                val inDrawer = folder.getFieldSilently("mInfo").getFieldSilently("container") == CONTAINER_ALL_APPS
                frosted.maxRadius = ownBlur
                frosted.backdropRadius = if (inDrawer) IconGlass.drawerBlur(folder, ownBlur) else null
                frosted.backdropTint = if (inDrawer) IconGlass.drawerBackdropTint(folder) ?: 0 else 0
                frosted.liquid = folderLiquid
                frosted.style = folderStyle
                frosted.home = inDrawer
                frosted.shapeSize = (folder.getFieldSilently("mFolderIcon")?.getFieldSilently("mBackground")
                    ?.getFieldSilently("previewSize") as? Int)?.toFloat() ?: 0f
                frosted.start(folder.blurTargets(dragLayer), dragLayer.width, dragLayer.height)
                folderFrost = frosted
                animateFolderBlur(1f, folder.getFieldSilently("mCurrentAnimator") as? Animator)
            }

        folderClass
            .hookMethod("dispatchDraw")
            .suppressError()
            .runBefore { param ->
                val frost = param.thisObject.getExtraFieldSilently(FOLDER_FROST) as? FolderFrost
                    ?: return@runBefore
                if (frost.progress <= 0f) return@runBefore
                val animatingClosed = param.thisObject.getFieldSilently("mIsAnimatingClosed") == true
                if (!animatingClosed &&
                    param.thisObject.getFieldSilently("mFolderIcon")?.getFieldSilently("mBackgroundIsVisible") == true
                ) {
                    return@runBefore
                }

                val canvas = param.args.getOrNull(0) as? Canvas ?: return@runBefore
                val clip = param.thisObject.getFieldSilently("mClipPath").let {
                    it as? Path ?: it.getFieldSilently("path") as? Path
                }
                val animating = (param.thisObject.getFieldSilently("mCurrentAnimator") as? Animator)
                    ?.isRunning == true
                if (animating && (clip == null || clip.isEmpty)) return@runBefore
                val background = param.thisObject.getFieldSilently("mBackground") as? GradientDrawable
                    ?: return@runBefore

                frost.draw(canvas, clip, background.bounds, background.cornerRadius)
                outlinedFolderBackground = background
                outlinedFolderFrost = frost
                outlinedFolderClip = clip
            }
            .runAfter {
                outlinedFolderBackground = null
                outlinedFolderFrost = null
                outlinedFolderClip = null
            }

        findClass(GradientDrawable::class.java.name)
            .hookMethod("draw")
            .suppressError()
            .runAfter { param ->
                val background = outlinedFolderBackground ?: return@runAfter
                if (param.thisObject !== background) return@runAfter
                val canvas = param.args.getOrNull(0) as? Canvas ?: return@runAfter
                outlinedFolderFrost?.drawOutline(canvas, outlinedFolderClip, background.bounds, background.cornerRadius)
            }

        findClass("com.android.launcher3.util.QuickstepBackgroundBlurHelper", suppressError = true)
            .hookMethod("drawFolderBlur")
            .suppressError()
            .runBefore { param ->
                val folder = param.args.getOrNull(2) ?: return@runBefore
                val frost = folder.getExtraFieldSilently(FOLDER_FROST) as? FolderFrost ?: return@runBefore
                if (folderGlass()) param.result = null
            }

        findClass("com.android.launcher3.folder.FolderIcon")
            .hookMethod("dispatchDraw")
            .suppressError()
            .runBefore { param ->
                pendingFolderOutline = null
                if (!folderGlass()) return@runBefore

                val folderIcon = param.thisObject as View
                if (folderIcon.getFieldSilently("mBackgroundIsVisible") == false || GestureMod.coversFolder(folderIcon)) {
                    (folderIcon.getExtraFieldSilently(PREVIEW_BLUR) as? BlurPanel)?.markHidden(fadeOnRestore = false)
                    return@runBefore
                }

                val canvas = param.args.getOrNull(0) as? Canvas ?: return@runBefore
                val preview = folderIcon.getFieldSilently("mBackground") ?: return@runBefore
                if (!preview.folderPreviewBounds(previewBounds)) return@runBefore
                val previewSize = previewBounds.width()
                val radius = previewSize / 2
                val scaledRadius = preview.callMethodSilently("getScaledRadius") as? Int ?: radius
                val offsetX = previewBounds.left - (scaledRadius - radius)
                val offsetY = previewBounds.top - (scaledRadius - radius)

                previewRect.set(
                    offsetX.toFloat(),
                    offsetY.toFloat(),
                    (offsetX + scaledRadius * 2).toFloat(),
                    (offsetY + scaledRadius * 2).toFloat()
                )

                val inDrawer = folderIcon.tag.getFieldSilently("container") == CONTAINER_ALL_APPS
                val blurRadius = folderIcon.folderIconBlur()
                val drawerTint = if (inDrawer) IconGlass.drawerGlassTint(folderIcon) ?: 0 else 0
                val enlarged = FolderShape.isEnlarged(folderIcon)
                val iconShape = folderIcon.folderShape()
                val shape = iconShape.takeUnless { enlarged }
                val shapeCorner = if (enlarged) {
                    FolderShape.measure(folderIcon, preview, iconShape, previewRect) ?: return@runBefore
                } else {
                    shape?.cornerRadius(scaledRadius.toFloat()) ?: scaledRadius.toFloat()
                }
                if (DragPreviewGlass.isCapturing(canvas)) {
                    DragPreviewGlass.capture(
                        canvas,
                        Path().apply { addRoundRect(previewRect, shapeCorner, shapeCorner, Path.Direction.CW) },
                        previewRect,
                        shapeCorner,
                        blurRadius,
                        1f,
                        folderLiquid,
                        folderStyle
                    )
                    return@runBefore
                }
                val folderPath = shape?.folderPath(scaledRadius.toFloat())
                if (folderPath != null && drawFolderGlass(
                        canvas = canvas,
                        host = folderIcon,
                        path = folderPath,
                        left = offsetX.toFloat(),
                        top = offsetY.toFloat(),
                        size = scaledRadius * 2f,
                        scale = 1f,
                        corner = shapeCorner,
                        blurRadius = blurRadius,
                        alpha = 1f,
                        home = inDrawer,
                        dimColor = drawerTint
                    )
                ) {
                    queueFolderOutline(preview, shape, shapeCorner, scaledRadius.toFloat())
                    return@runBefore
                }
                if (WallpaperGlass.draw(
                        host = folderIcon,
                        canvas = canvas,
                        rect = previewRect,
                        corner = shapeCorner,
                        bottomCorner = shapeCorner,
                        blurRadius = blurRadius,
                        tintColor = Color.TRANSPARENT,
                        liquid = folderLiquid,
                        style = folderPanelStyle,
                        dimColor = drawerTint,
                        home = inDrawer,
                        shapeDrawer = if (enlarged) {
                            { paint: Paint -> FolderShape.draw(preview, canvas, paint) }
                        } else shape?.let { shape ->
                            { paint: Paint ->
                                shape.callMethodSilently(
                                    "drawShape",
                                    canvas,
                                    offsetX.toFloat(),
                                    offsetY.toFloat(),
                                    scaledRadius.toFloat(),
                                    paint
                                )
                            }
                        }
                    )
                ) {
                    queueFolderOutline(preview, shape, shapeCorner, scaledRadius.toFloat())
                    return@runBefore
                }
                if (inDrawer) return@runBefore

                val panel = folderIcon.getExtraFieldSilently(PREVIEW_BLUR) as? BlurPanel
                    ?: BlurPanel(folderIcon).also { folderIcon.setExtraField(PREVIEW_BLUR, it) }

                panel.draw(
                    canvas = canvas,
                    rect = previewRect,
                    cornerRadius = if (enlarged) shapeCorner else scaledRadius.toFloat(),
                    blurRadius = blurRadius,
                    tintColor = Color.TRANSPARENT
                )
                queueFolderOutline(preview, shape, shapeCorner, scaledRadius.toFloat())
            }

        folderClass
            .hookMethod("handleClose")
            .suppressError()
            .runAfter { param ->
                if (folderFrost == null) return@runAfter

                if (param.args.getOrNull(0) == true) {
                    animateFolderBlur(
                        0f,
                        param.thisObject.getFieldSilently("mCurrentAnimator") as? Animator
                    )
                } else {
                    clearFolderBlur()
                }
            }

        folderClass
            .hookMethod("closeComplete")
            .suppressError()
            .runAfter {
                clearFolderBlur()
            }

        folderClass
            .hookMethod("onDetachedFromWindow")
            .suppressError()
            .runAfter {
                if (folderBlurAnimator?.isRunning != true) clearFolderBlur()
            }

        val recentsViewClass = findClass("com.android.quickstep.views.RecentsView", "com.android.quickstep.recents.views.RecentsView")

        recentsViewClass
            .hookMethod("onGestureAnimationEnd")
            .runAfter { param ->
                if (!disableRecentsLiveTile) return@runAfter
                if (param.thisObject.getFieldSilently("mEnableDrawingLiveTile") != true) return@runAfter

                param.thisObject.callMethod(
                    "switchToScreenshot",
                    Runnable {
                        param.thisObject.callMethod(
                            "finishRecentsAnimation",
                            true /* toRecents */,
                            false /* shouldPip */,
                            null
                        )
                    }
                )
            }
    }

    private fun View.folderShape(): Any? {
        val themeManager = findClass("com.android.launcher3.graphics.ThemeManager", suppressError = true)
            ?.getStaticFieldSilently("INSTANCE")
            ?.callMethodSilently("get", context)
            ?: return null
        return themeManager.getFieldSilently("iconState")?.getFieldSilently("folderShape")
    }

    private fun Any.cornerRadius(radius: Float): Float {
        (getFieldSilently("radiusRatio") as? Float)?.let { return radius * it }
        if (javaClass.simpleName.endsWith("Circle")) return radius

        shapeCorners[this]?.takeIf { it.first == radius }?.let { return it.second }
        val path = Path()
        if (!addShapeToPath(path, radius)) return radius
        val bounds = RectF().also { path.computeBounds(it, true) }
        if (bounds.isEmpty) return radius
        return WallpaperGlass.pathCorner(path, bounds).also { shapeCorners[this] = radius to it }
    }

    private fun Any.folderPath(radius: Float): Path? {
        folderPaths[this]?.takeIf { it.first == radius }?.let { return it.second }
        val path = Path()
        if (!addShapeToPath(path, radius)) return null
        folderPaths[this] = radius to path
        return path
    }

    private fun drawFolderGlass(
        canvas: Canvas,
        host: View,
        path: Path,
        left: Float,
        top: Float,
        size: Float,
        scale: Float,
        corner: Float,
        blurRadius: Float,
        alpha: Float,
        home: Boolean,
        dimColor: Int
    ): Boolean {
        val save = canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        if (folderLiquid) {
            WallpaperGlass.drawLiquidShadow(
                canvas, path, host.resources.displayMetrics.density, alpha, scale, folderStyle.shadow
            )
        }
        canvas.clipPath(path)
        folderGlassRect.set(0f, 0f, size, size)
        val glass = WallpaperGlass.canvasPaint(
            host = host,
            canvas = canvas,
            localRect = folderGlassRect,
            corner = corner,
            blurRadius = blurRadius,
            alpha = alpha,
            liquid = folderLiquid,
            shapePath = path,
            home = home,
            dimColor = dimColor,
            style = folderPanelStyle
        )
        if (glass != null) canvas.drawPaint(glass)
        canvas.restoreToCount(save)
        return glass != null
    }

    private fun queueFolderOutline(preview: Any, shape: Any?, corner: Float, radius: Float) {
        if (folderLiquid || folderStyle.outlineWidth <= 0f) return
        folderOutlinePath.reset()
        if (shape != null && shape.addShapeToPath(folderOutlinePath, radius)) {
            folderOutlinePath.offset(previewRect.left, previewRect.top)
        } else {
            folderOutlinePath.addRoundRect(previewRect, corner, corner, Path.Direction.CW)
        }
        pendingFolderOutline = preview
    }

    private fun drawQueuedFolderOutline(preview: Any, canvas: Canvas) {
        if (pendingFolderOutline !== preview) return
        pendingFolderOutline = null
        val context = preview.getFieldSilently("mContext") as? Context ?: return
        GlassShader.drawOutline(
            canvas, folderOutlinePath, folderStyle.takeUnless { folderLiquid }, 1f,
            context.resources.displayMetrics.density
        )
    }

    private fun Any.addShapeToPath(path: Path, radius: Float): Boolean {
        val method = addToPathMethods.getOrPut(javaClass) {
            javaClass.methods.firstOrNull { method ->
                val types = method.parameterTypes
                method.name == "addToPath" && types.size == 4 && types.count { it == Path::class.java } == 1 &&
                        types.count { it == Float::class.javaPrimitiveType } == 3
            }
        } ?: return false
        val floats = arrayOf(0f, 0f, radius).iterator()
        val args = method.parameterTypes.map { if (it == Path::class.java) path else floats.next() }
        return runCatching { method.invoke(this, *args.toTypedArray()) }.isSuccess
    }

    private fun Context.folderBackgroundColor(): Int? {
        val key = System.identityHashCode(resources) * 31 + resources.configuration.hashCode()
        if (key == folderColorKey) return folderColor
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
        val name = if (night) "folder_background_dark" else "folder_background_light"
        val id = ResourceIds.find(resources, name, "color", packageName).takeIf { it != 0 }
        val color = id?.let { runCatching { getColor(it) }.getOrNull() }
        folderColorKey = key
        folderColor = color
        return color
    }

    private inner class LiveFolderPreview(
        val inner: Drawable,
        private val background: Drawable,
        private val host: View,
        private val folderIcon: View
    ) : Drawable() {

        private val rect = RectF()
        private val bounds = Rect()

        override fun draw(canvas: Canvas) {
            val manager = folderIcon.getFieldSilently("mPreviewItemManager")
            val hasBounds = folderIcon.getFieldSilently("mBackground").folderPreviewBounds(bounds)
            val previewSize = bounds.width()
            val offsetX = bounds.left
            val offsetY = bounds.top
            rect.set(background.bounds)
            rect.insetByRatio(folderIcon.previewRatio(rect.width()))
            if (manager == null || !hasBounds || rect.isEmpty) {
                inner.draw(canvas)
                return
            }

            val drawables = listOf("mCurrentPageParams", "mFirstPageParams")
                .flatMap { (manager.getFieldSilently(it) as? List<*>).orEmpty() }
                .mapNotNull { it?.getFieldSilently("drawable") as? Drawable }
                .distinct()
            val callbacks = drawables.map { it.callback }
            drawables.forEach { it.callback = host }

            val scale = rect.width() / previewSize
            val saved = canvas.save()
            canvas.translate(rect.left - offsetX * scale, rect.top - offsetY * scale)
            canvas.scale(scale, scale)
            runCatching { manager.callMethod("draw", canvas) }
            canvas.restoreToCount(saved)

            drawables.forEachIndexed { index, drawable -> drawable.callback = callbacks[index] }
        }

        override fun setAlpha(alpha: Int) {
            inner.alpha = alpha
        }

        override fun getAlpha(): Int = inner.alpha

        override fun setColorFilter(colorFilter: ColorFilter?) {
            inner.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun onBoundsChange(bounds: Rect) {
            inner.bounds = bounds
        }
    }

    private fun RectF.insetByRatio(ratio: Float) {
        if (ratio >= 1f) return
        inset(width() * (1f - ratio) / 2f, height() * (1f - ratio) / 2f)
    }

    private fun View.previewRatio(iconSize: Float): Float {
        val previewSize = getFieldSilently("mBackground")?.getFieldSilently("previewSize") as? Int ?: return 1f
        if (previewSize <= 0 || iconSize <= 0f) return 1f
        return (previewSize / iconSize).coerceIn(0.1f, 1f)
    }

    private inner class FloatingFolderGlass(
        val inner: Drawable,
        private val host: View,
        private val folderIcon: View
    ) : Drawable() {

        private val rect = RectF()
        private val shapePath = Path()

        override fun draw(canvas: Canvas) {
            rect.set(bounds)
            rect.insetByRatio(folderIcon.previewRatio(rect.width()))
            if (rect.isEmpty) {
                inner.draw(canvas)
                return
            }
            val shape = folderIcon.folderShape()
            val corner = shape?.cornerRadius(rect.width() / 2f) ?: (rect.width() / 2f)
            val blurRadius = folderBackgroundBlur * host.resources.displayMetrics.density
            val restRadius = (folderIcon.getFieldSilently("mBackground")?.getFieldSilently("previewSize") as? Int)
                ?.takeIf { it > 0 }?.let { it / 2f }
            val restPath = restRadius?.let { shape?.folderPath(it) }
            val drawn = if (restRadius != null && restPath != null) {
                drawFolderGlass(
                    canvas = canvas,
                    host = host,
                    path = restPath,
                    left = rect.left,
                    top = rect.top,
                    size = restRadius * 2f,
                    scale = rect.width() / (restRadius * 2f),
                    corner = shape?.cornerRadius(restRadius) ?: restRadius,
                    blurRadius = blurRadius,
                    alpha = inner.alpha / 255f,
                    home = false,
                    dimColor = 0
                )
            } else {
                WallpaperGlass.canvasPaint(
                    host = host,
                    canvas = canvas,
                    localRect = rect,
                    corner = corner,
                    blurRadius = blurRadius,
                    alpha = inner.alpha / 255f,
                    liquid = folderLiquid,
                    style = folderStyle
                )?.let { glass ->
                    canvas.save()
                    canvas.clipRect(rect)
                    canvas.drawPaint(glass)
                    canvas.restore()
                    true
                } ?: false
            }
            if (!drawn) {
                inner.draw(canvas)
                return
            }

            shapePath.reset()
            if (shape != null && shape.addShapeToPath(shapePath, rect.width() / 2f)) {
                shapePath.offset(rect.left, rect.top)
            } else {
                shapePath.addRoundRect(rect, corner, corner, Path.Direction.CW)
            }
            val saved = canvas.save()
            canvas.clipPath(shapePath)
            val base = host.context.folderBackgroundColor()
            if (base != null) {
                val tint = if (folderBackgroundOpacity >= 0) folderBackgroundOpacity else Color.alpha(base)
                tintPaint.color = ColorUtils.setAlphaComponent(base, tint * inner.alpha / 255)
                canvas.drawPaint(tintPaint)
            }
            GlassShader.drawOutline(
                canvas, shapePath, folderStyle.takeUnless { folderLiquid }, inner.alpha / 255f,
                host.resources.displayMetrics.density
            )
            canvas.restoreToCount(saved)
        }

        private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun setAlpha(alpha: Int) {
            inner.alpha = alpha
        }

        override fun getAlpha(): Int = inner.alpha

        override fun setColorFilter(colorFilter: ColorFilter?) {
            inner.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun onBoundsChange(bounds: Rect) {
            inner.bounds = bounds
        }
    }

    private fun folderGlass(): Boolean = folderBackgroundBlur > 0 || folderLiquid

    private fun View.showsFolderBackground(requireVisible: Boolean = true): Boolean {
        if (GestureMod.coversFolder(this)) return false
        return !requireVisible || getFieldSilently("mBackgroundIsVisible") != false
    }

    private fun View.folderIconBlur(): Float {
        val own = folderBackgroundBlur * resources.displayMetrics.density
        val inDrawer = tag.getFieldSilently("container") == CONTAINER_ALL_APPS
        return if (inDrawer) IconGlass.drawerGlassBlur(this, own) else own
    }

    private fun View.folderIconTint(): Int? {
        val background = getFieldSilently("mBackground")
        val context = background?.getFieldSilently("mContext") as? Context ?: context
        val base = context.takeIf { folderGlass() }?.folderBackgroundColor()
            ?: background?.getFieldSilently("mBgColor") as? Int
            ?: return null
        if (batterySaver.enabled && batterySaver.folders) return BatterySaverHelper.plainColor(base)
        val alpha = if (folderBackgroundOpacity >= 0) folderBackgroundOpacity else Color.alpha(base)
        return if (alpha == 0) null else ColorUtils.setAlphaComponent(base, alpha)
    }

    private fun View.blurTargets(dragLayer: ViewGroup): List<View> {
        if (getFieldSilently("mInfo").getFieldSilently("container") == CONTAINER_ALL_APPS) {
            var launcher: Context? = context
            while (launcher is ContextWrapper && launcher !is Activity) launcher = launcher.baseContext
            return listOfNotNull(launcher.getFieldSilently("mAppsView") as? View)
        }
        return (0 until dragLayer.childCount)
            .map { dragLayer.getChildAt(it) }
            .filter { it !== this && BLUR_TARGET.containsMatchIn(it.javaClass.name) }
    }

    private fun animateFolderBlur(target: Float, source: Animator?) {
        val frosted = folderFrost ?: return
        val previous = folderBlurAnimator
        folderBlurAnimator = null
        previous?.cancel()

        val duration = ((source as? AnimatorSet)?.totalDuration ?: source?.duration)
            ?.takeIf { it > 0 }
            ?: DEFAULT_FOLDER_ANIMATION_DURATION

        val endProgress = if (target == 0f) 0.01f else target
        folderBlurAnimator = ValueAnimator.ofFloat(frosted.progress, endProgress).apply {
            this.duration = duration
            interpolator = source?.interpolator ?: DecelerateInterpolator()
            addUpdateListener { frosted.progress = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    BlurPanel.refreshAllSoon()
                    if (folderBlurAnimator !== animation) return
                    folderBlurAnimator = null
                    if (target == 0f) {
                        val folder = frosted.let {
                            // Keep frost alive while Folder is still animating closed; closeComplete clears it.
                            instance?.get()?.folderFrost === it
                        }
                        if (!folder) clearFolderBlur()
                    } else if (frosted.home) {
                        WallpaperGlass.onOffsetsChanged()
                    }
                }
            })
            start()
        }
    }

    private fun clearFolderBlur() {
        val previous = folderBlurAnimator
        folderBlurAnimator = null
        previous?.cancel()
        val drawerFrost = folderFrost?.home == true
        folderFrost?.stop()
        folderFrost = null
        BlurPanel.refreshAllSoon()
        if (drawerFrost) WallpaperGlass.onOffsetsChanged()
    }

    private fun getScrimColors(
        scrimColors: Any,
        scrimColorsClass: Class<*>,
        backgroundOpacity: Int
    ): Any {
        val backgroundColor = scrimColors.callMethodSilently("getBackgroundColor") as? Int
            ?: scrimColors.getField("backgroundColor") as Int
        val foregroundColor = scrimColors.callMethodSilently("getForegroundColor") as? Int
            ?: scrimColors.getField("foregroundColor") as Int

        return scrimColorsClass
            .getDeclaredConstructor(
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            .newInstance(
                ColorUtils.setAlphaComponent(backgroundColor, backgroundOpacity),
                foregroundColor
            )
    }

    companion object {
        private var instance: WeakReference<OpacityModifier>? = null

        fun folderFrost(folder: View): FolderFrost? = folder.getExtraFieldSilently(FOLDER_FROST) as? FolderFrost

        fun drawerFrostActive(): Boolean = instance?.get()?.folderFrost?.let { it.home && it.progress > 0f } == true

        fun drawerFrostAnimating(): Boolean = instance?.get()?.let { it.folderFrost?.home == true && it.folderBlurAnimator?.isRunning == true } == true

        fun targetsWholeFolder(floating: View): Boolean {
            val info = floating.getFieldSilently("mIconLoadResult")?.getFieldSilently("itemInfo") ?: return true
            return info.javaClass.name.endsWith("FolderInfo")
        }

        fun folderIconBlur(folderIcon: View, requireVisible: Boolean = true): Float? {
            val modifier = instance?.get() ?: return null
            return with(modifier) {
                folderIcon.takeIf { folderGlass() && it.showsFolderBackground(requireVisible) }?.folderIconBlur()
            }
        }

        fun folderIconTint(folderIcon: View, requireVisible: Boolean = true): Int? {
            val modifier = instance?.get() ?: return null
            return with(modifier) {
                folderIcon.takeIf { it.showsFolderBackground(requireVisible) }?.folderIconTint()
            }
        }

        private const val CONTAINER_ALL_APPS = -104
        private const val PREVIEW_ORIGINAL_COLOR = "plePreviewOriginalColor"
        private const val FOLDER_FROST = "pleFolderFrost"
        private const val DEFAULT_FOLDER_BLUR = 5
        private const val DEFAULT_FOLDER_TINT = 40
        private const val BACKGROUND_OFF = "off"
        private const val BACKGROUND_LIQUID = "liquid"
        private const val PREVIEW_BLUR = "plePreviewBlur"
        private const val DEFAULT_FOLDER_ANIMATION_DURATION = 300L
        private val BLUR_TARGET = Regex("Workspace|Hotseat|PageIndicator|Qsb|SearchContainer")
    }
}
