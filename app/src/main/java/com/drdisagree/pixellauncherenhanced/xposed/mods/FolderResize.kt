package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.database.Cursor
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FOLDER_RESIZE
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.reloadLauncher
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.FolderResizeFrame
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.FolderShape
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.removeExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import io.github.libxposed.api.XposedInterface
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class FolderResize(context: Context) : ModPack(context) {

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            enabled = getBoolean(FOLDER_RESIZE, false)
        }

        when (key.firstOrNull()) {
            FOLDER_RESIZE -> reloadLauncher(mContext)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        paramsClass = findClass("com.android.launcher3.folder.PreviewItemDrawingParams", suppressError = true)
        bubbleTextViewClass = findClass("com.android.launcher3.BubbleTextView", suppressError = true)
        val folderIconClass = findClass("com.android.launcher3.folder.FolderIcon", suppressError = true)

        findClass("com.android.launcher3.model.LoaderCursor", suppressError = true)
            .hookMethod("checkAndAddItem")
            .suppressError()
            .runBefore { param ->
                if (!enabled) return@runBefore
                val item = param.args.getOrNull(0) ?: return@runBefore
                if (!item.javaClass.name.endsWith(".FolderInfo")) return@runBefore
                if (item.getFieldSilently("container") != CONTAINER_DESKTOP) return@runBefore
                val cursor = param.thisObject as? Cursor ?: return@runBefore
                val idp = param.thisObject.getFieldSilently("idp")
                val spanX = cursor.intColumn("spanX").coerceIn(1, MAX_SPAN)
                    .coerceAtMost(idp.getFieldSilently("numColumns") as? Int ?: MAX_SPAN)
                val spanY = cursor.intColumn("spanY").coerceIn(1, MAX_SPAN)
                    .coerceAtMost(idp.getFieldSilently("numRows") as? Int ?: MAX_SPAN)
                item.setSpans(spanX, spanY)
            }

        findClass("com.android.launcher3.folder.PreviewItemManager", suppressError = true).apply {
            hookMethod("buildParamsForPage")
                .suppressError()
                .runAround(before = { param ->
                    if (!enabled || param.args.getOrNull(0) != 0) return@runAround
                    val icon = param.thisObject.getFieldSilently("mIcon") as? View ?: return@runAround
                    @Suppress("UNCHECKED_CAST")
                    val list = param.args.getOrNull(1) as? ArrayList<Any?> ?: return@runAround
                    val spans = icon.spans() ?: return@runAround
                    val last = icon.getExtraFieldSilently(LAST_SPANS) as? Point
                    icon.setExtraField(LAST_SPANS, spans)
                    if (last != null && last != spans && icon.isLaidOut && list.isNotEmpty()) {
                        param.setObjectExtra(OLD_PARAMS, list.mapNotNull { params ->
                            val item = params.getFieldSilently("item") ?: return@mapNotNull null
                            item to floatArrayOf(
                                params.getFieldSilently("transX") as? Float ?: 0f,
                                params.getFieldSilently("transY") as? Float ?: 0f,
                                params.getFieldSilently("scale") as? Float ?: 0f
                            )
                        })
                    }
                    if (folderAnimation?.icon === icon) {
                        param.result = null
                        return@runAround
                    }
                    if (icon.isMultiSpan() && buildParams(param.thisObject, icon, list)) param.result = null
                }, after = { param ->
                    @Suppress("UNCHECKED_CAST")
                    val old = param.getObjectExtra(OLD_PARAMS) as? List<Pair<Any, FloatArray>> ?: return@runAround
                    val icon = param.thisObject.getFieldSilently("mIcon") as View
                    @Suppress("UNCHECKED_CAST")
                    animateResize(icon, param.args[1] as ArrayList<Any?>, old)
                })

            hookMethod("draw")
                .suppressError()
                .runAround(before = { param ->
                    if (!enabled) return@runAround
                    val icon = param.thisObject.getFieldSilently("mIcon") as? View ?: return@runAround
                    if (!icon.isMultiSpan()) return@runAround
                    val canvas = param.args.getOrNull(0) as? Canvas ?: return@runAround
                    val background = icon.getFieldSilently("mBackground") ?: return@runAround
                    val scale = background.getFieldSilently("mScale") as? Float ?: 1f
                    val bounds = icon.drawnBounds() ?: return@runAround
                    param.setObjectExtra(DRAW_SAVE, canvas.save())
                    canvas.scale(scale, scale, bounds.centerX(), bounds.centerY())
                }, after = { param ->
                    val save = param.getObjectExtra(DRAW_SAVE) as? Int ?: return@runAround
                    (param.args[0] as Canvas).restoreToCount(save)
                })
        }

        val previewBackgroundClass = findClass("com.android.launcher3.folder.PreviewBackground", suppressError = true)

        previewBackgroundClass
            .hookMethod("drawBackground")
            .suppressError()
            .priority(XposedInterface.PRIORITY_LOWEST)
            .runBefore { param ->
                if (!enabled) return@runBefore
                val icon = param.thisObject.getFieldSilently("mInvalidateDelegate") as? View ?: return@runBefore
                if (!icon.javaClass.name.endsWith(".FolderIcon") || icon.spans() == null) return@runBefore
                icon.rememberDrawnState()
                if (!icon.isMultiSpan() && !icon.isResizeAnimating()) return@runBefore
                val canvas = param.args.getOrNull(0) as? Canvas ?: return@runBefore
                val paint = param.thisObject.getFieldSilently("mPaint") as? Paint ?: return@runBefore
                val color = param.thisObject.getFieldSilently("mBgColor") as? Int ?: return@runBefore
                val rect = icon.scaledBackgroundBounds() ?: return@runBefore
                val radius = icon.drawnCorner(rect)
                paint.style = Paint.Style.FILL
                paint.color = color
                canvas.drawRoundRect(rect, radius, radius, paint)
                param.result = null
            }

        previewBackgroundClass
            .hookMethod("animateToAccept")
            .suppressError()
            .runAfter { param ->
                if (!enabled) return@runAfter
                val icon = param.thisObject.getFieldSilently("mInvalidateDelegate") as? View ?: return@runAfter
                if (!icon.isMultiSpan()) return@runAfter
                val delegate = param.thisObject.getFieldSilently("mDrawingDelegate") ?: return@runAfter
                (delegate.getFieldSilently("mDelegatedCellDrawings") as? MutableList<*>)?.remove(param.thisObject)
                param.thisObject.setFieldSilently("mDrawingDelegate", null)
                (delegate as? View)?.invalidate()
                icon.invalidate()
            }

        folderIconClass
            .hookMethod("onLayout")
            .suppressError()
            .runAfter { param ->
                if (!enabled) return@runAfter
                val icon = param.thisObject as? ViewGroup ?: return@runAfter
                if (icon.isMultiSpan()) icon.placeLabel()
            }

        folderIconClass
            .hookMethod("onTouchEvent")
            .suppressError()
            .runAround(before = { param ->
                if (!enabled) return@runAround
                val icon = param.thisObject as? View ?: return@runAround
                val event = param.args.getOrNull(0) as? MotionEvent ?: return@runAround
                if (!icon.isMultiSpan()) {
                    icon.removeExtraField(PRESSED_ITEM)
                    return@runAround
                }
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        icon.removeExtraField(PRESSED_ITEM)
                        val bounds = icon.backgroundBounds() ?: return@runAround
                        if (!bounds.contains(event.x, event.y)) {
                            param.result = false
                            return@runAround
                        }
                        icon.findPlacement(event.x, event.y)?.let { icon.setExtraField(PRESSED_ITEM, it) }
                        val left = icon.paddingLeft.toFloat()
                        val top = icon.paddingTop.toFloat()
                        val right = (icon.width - icon.paddingRight).toFloat()
                        val bottom = (icon.height - icon.paddingBottom).toFloat()
                        if (event.x in left..right && event.y in top..bottom) return@runAround
                        val dx = (left + right) / 2f - event.x
                        val dy = (top + bottom) / 2f - event.y
                        event.offsetLocation(dx, dy)
                        param.setObjectExtra(TOUCH_OFFSET, floatArrayOf(dx, dy))
                    }

                    MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                        val pressed = icon.getExtraFieldSilently(PRESSED_ITEM) as? Placement ?: return@runAround
                        if (!pressed.bounds.contains(event.x, event.y)) icon.removeExtraField(PRESSED_ITEM)
                    }

                    MotionEvent.ACTION_CANCEL -> icon.removeExtraField(PRESSED_ITEM)
                }
            }, after = { param ->
                val offset = param.getObjectExtra(TOUCH_OFFSET) as? FloatArray ?: return@runAround
                (param.args[0] as MotionEvent).offsetLocation(-offset[0], -offset[1])
            })

        folderIconClass
            .hookMethod("inflateFolderAndIcon")
            .suppressError()
            .runAfter { param ->
                val icon = param.result as? View ?: return@runAfter
                val activity = icon.getFieldSilently("mActivity") ?: return@runAfter
                val original = activity.callMethodSilently("getItemOnClickListener") as? View.OnClickListener
                    ?: return@runAfter
                icon.setOnClickListener { view ->
                    if (!enabled || !launchPressedItem(view)) original.onClick(view)
                }
            }

        bubbleTextViewClass
            .hookMethod("setIconVisible")
            .suppressError()
            .runBefore { param ->
                val source = param.thisObject as? View ?: return@runBefore
                val icon = source.getExtraFieldSilently(LAUNCH_HOST) as? View ?: return@runBefore
                val item = source.getExtraFieldSilently(LAUNCH_ITEM) ?: return@runBefore
                icon.setPreviewItemHidden(item, param.args.getOrNull(0) == false)
                param.result = null
            }

        findClass("com.android.launcher3.folder.FolderAnimationSpringBuilderManager", suppressError = true)
            .hookMethod("createAnimatorSet")
            .suppressError()
            .runAround(before = { param ->
                folderAnimation = null
                if (!enabled) return@runAround
                val folder = param.thisObject.getFieldSilently("folder") as? View ?: return@runAround
                folderAnimation = FolderAnimation.create(folder, param.args.getOrNull(0) == true)
            }, after = {
                folderAnimation?.restore()
                folderAnimation = null
            })

        findClass("com.android.launcher3.folder.FolderGridOrganizer", suppressError = true)
            .hookMethod("previewItemsForPage")
            .suppressError()
            .runAfter { param ->
                val animation = folderAnimation ?: return@runAfter
                if (param.args.getOrNull(0) != 0) return@runAfter
                param.result = ArrayList(animation.previewViews)
            }

        findClass("com.android.launcher3.folder.ClippedFolderIconLayoutRule", suppressError = true).apply {
            hookMethod("scaleForItem")
                .suppressError()
                .runBefore { param ->
                    val animation = folderAnimation ?: return@runBefore
                    val ruleSize = param.thisObject.getFieldSilently("mIconSize") as? Float ?: return@runBefore
                    if (ruleSize <= 0f) return@runBefore
                    val width = if (animation.scaleCalls++ == 0) {
                        animation.contentWidth
                    } else {
                        animation.boundsAt(animation.positionCalls).width()
                    }
                    param.result = width / ruleSize
                }

            arrayOf("getPosition", "getGridPosition").forEach { name ->
                hookMethod(name)
                    .suppressError()
                    .runBefore { param ->
                        val animation = folderAnimation ?: return@runBefore
                        val out = param.args.getOrNull(2) as? FloatArray ?: return@runBefore
                        if (animation.position(animation.positionCalls++, out)) param.result = null
                    }
            }
        }

        val roundedSquareClass = findClass("com.android.launcher3.graphics.ShapeDelegate\$RoundedSquare", suppressError = true)
        val roundedSquare = runCatching {
            roundedSquareClass?.getDeclaredConstructor(Float::class.javaPrimitiveType)?.apply { isAccessible = true }
        }.getOrNull()

        arrayOf(
            roundedSquareClass,
            findClass("com.android.launcher3.graphics.ShapeDelegate\$GenericPathShape", suppressError = true)
        ).forEach { shapeClass ->
            shapeClass
                .hookMethod("createRevealAnimator")
                .suppressError()
                .runBefore { param ->
                    val animation = folderAnimation ?: return@runBefore
                    if (animation.delegating) return@runBefore
                    val rect = param.args.getOrNull(1) as? Rect ?: return@runBefore
                    val corner = animation.mapReveal(param.args.getOrNull(0), rect) ?: return@runBefore
                    if (rect.width() <= 0) return@runBefore
                    val shape = runCatching { roundedSquare?.newInstance(corner / (rect.width() / 2f)) }.getOrNull()
                        ?: return@runBefore
                    animation.delegating = true
                    val animator = try {
                        shape.callMethodSilently("createRevealAnimator", *param.args)
                    } finally {
                        animation.delegating = false
                    }
                    if (animator != null) param.result = animator
                }
        }

        findClass("com.android.launcher3.popup.PopupControllerForExtraHomeScreenItems", suppressError = true)
            .hookMethod("show")
            .suppressError()
            .runAfter { param ->
                if (!enabled) return@runAfter
                val icon = param.args.getOrNull(0) as? View ?: return@runAfter
                if (!icon.javaClass.name.endsWith(".FolderIcon")) return@runAfter
                if (icon.tag.getFieldSilently("container") != CONTAINER_DESKTOP) return@runAfter
                FolderResizeFrame.show(icon, param.result as? View)
            }

        findClass("com.android.launcher3.views.BaseDragLayer", suppressError = true)
            .hookMethod("dispatchTouchEvent")
            .suppressError()
            .runBefore { param ->
                val dragLayer = param.thisObject as? ViewGroup ?: return@runBefore
                val event = param.args.getOrNull(0) as? MotionEvent ?: return@runBefore
                if (FolderResizeFrame.dispatch(dragLayer, event)) param.result = true
            }

        findClass("com.android.launcher3.Launcher", suppressError = true)
            .hookMethod("onStop", "onNewIntent")
            .suppressError()
            .runBefore { FolderResizeFrame.dismissAll() }

        findClass("com.android.launcher3.Launcher", suppressError = true)
            .hookMethod("getFirstHomeElementForAppClose")
            .suppressError()
            .runAfter { param ->
                if (!enabled) return@runAfter
                val icon = param.result as? View ?: return@runAfter
                if (!icon.javaClass.name.endsWith(".FolderIcon") || !icon.isMultiSpan()) return@runAfter
                if (icon.getFieldSilently("mFolder").callMethodSilently("isOpen") == true) return@runAfter
                param.result = closeTarget(
                    icon,
                    param.args.getOrNull(0),
                    param.args.getOrNull(1) as? String,
                    param.args.getOrNull(2)
                )
            }

        folderIconClass
            .hookMethod("getPreviewBounds")
            .suppressError()
            .runAfter { param ->
                if (!enabled) return@runAfter
                val icon = param.thisObject as? View ?: return@runAfter
                val rect = param.args.getOrNull(0) as? Rect ?: return@runAfter
                if (!icon.isMultiSpan()) return@runAfter
                val animation = folderAnimation
                val bounds = if (animation?.icon === icon) RectF(animation.bounds) else icon.scaledBackgroundBounds()
                if (bounds == null) return@runAfter
                val previewSize = icon.getFieldSilently("mBackground").getFieldSilently("previewSize") as? Int ?: return@runAfter
                val pad = previewSize * PREVIEW_BOUNDS_PAD
                rect.set(
                    (bounds.left - pad).roundToInt(),
                    (bounds.top - pad).roundToInt(),
                    (bounds.right + pad).roundToInt(),
                    (bounds.bottom + pad).roundToInt()
                )
            }

        findClass("com.android.launcher3.graphics.IconLoader", suppressError = true)
            .hookMethod("getFullDrawable")
            .suppressError()
            .runBefore { param ->
                if (!enabled) return@runBefore
                val item = param.args.getOrNull(0) ?: return@runBefore
                if (!item.javaClass.name.endsWith(".FolderInfo")) return@runBefore
                val spanX = item.getFieldSilently("spanX") as? Int ?: 1
                val spanY = item.getFieldSilently("spanY") as? Int ?: 1
                if (spanX > 1 || spanY > 1) param.result = null
            }

        findClass("com.android.launcher3.CellLayout", suppressError = true)
            .hookMethod("getWorkspaceCellVisualCenter")
            .suppressError()
            .runAfter { param ->
                if (!enabled) return@runAfter
                val layout = param.thisObject as? View ?: return@runAfter
                val cellX = param.args.getOrNull(0) as? Int ?: return@runAfter
                val cellY = param.args.getOrNull(1) as? Int ?: return@runAfter
                val out = param.args.getOrNull(2) as? IntArray ?: return@runAfter
                val container = layout.getFieldSilently("mShortcutsAndWidgets") as? View ?: return@runAfter
                val icon = container.callMethodSilently("getChildAt", cellX, cellY) as? View ?: return@runAfter
                if (!icon.javaClass.name.endsWith(".FolderIcon") || !icon.isMultiSpan()) return@runAfter
                val bounds = icon.backgroundBounds() ?: return@runAfter
                bounds.offset((container.left + icon.left).toFloat(), (container.top + icon.top).toFloat())
                val point = IntArray(2)
                layout.callMethodSilently("cellToPoint", cellX, cellY, point)
                val cellWidth = layout.getFieldSilently("mCellWidth") as? Int ?: return@runAfter
                val cellHeight = layout.getFieldSilently("mCellHeight") as? Int ?: return@runAfter
                val cell = RectF(
                    point[0].toFloat(),
                    point[1].toFloat(),
                    (point[0] + cellWidth).toFloat(),
                    (point[1] + cellHeight).toFloat()
                )
                if (!cell.intersect(bounds)) return@runAfter
                out[0] = cell.centerX().roundToInt()
                out[1] = cell.centerY().roundToInt()
            }

        findClass("com.android.launcher3.Workspace", suppressError = true).apply {
            hookMethod("onDragOver")
                .suppressError()
                .runBefore { param ->
                    if (!enabled) return@runBefore
                    val item = param.args.getOrNull(0).getFieldSilently("dragInfo") ?: return@runBefore
                    collapseForHotseat(param.thisObject, item, false)
                }

            hookMethod("onDrop")
                .suppressError()
                .runBefore { param ->
                    if (!enabled) return@runBefore
                    val item = param.args.getOrNull(0).getFieldSilently("dragInfo") ?: return@runBefore
                    collapseForHotseat(param.thisObject, item, true)
                }
        }
    }

    private fun Cursor.intColumn(name: String): Int {
        val index = getColumnIndex(name)
        return if (index >= 0) getInt(index) else 1
    }

    private fun collapseForHotseat(workspace: Any, item: Any, dropping: Boolean) {
        if (!item.javaClass.name.endsWith(".FolderInfo")) return
        val target = workspace.getFieldSilently("mDragTargetLayout")
        val launcher = workspace.getFieldSilently("mLauncher")
        val inHotseat = target != null && launcher.callMethodSilently("isHotseatLayout", target) == true
        val stored = item.getExtraFieldSilently(STORED_SPANS) as? Point
        val spanX = item.getFieldSilently("spanX") as? Int ?: 1
        val spanY = item.getFieldSilently("spanY") as? Int ?: 1
        val dragInfo = workspace.getFieldSilently("mDragInfo")
        if (inHotseat) {
            if (stored == null && (spanX > 1 || spanY > 1)) item.setExtraField(STORED_SPANS, Point(spanX, spanY))
            item.setSpans(1, 1)
            dragInfo?.setFieldSilently("spanX", 1)
            dragInfo?.setFieldSilently("spanY", 1)
            if (dropping) item.removeExtraField(STORED_SPANS)
        } else if (stored != null) {
            item.setSpans(stored.x, stored.y)
            dragInfo?.setFieldSilently("spanX", stored.x)
            dragInfo?.setFieldSilently("spanY", stored.y)
            if (dropping) item.removeExtraField(STORED_SPANS)
        }
    }

    data class Placement(val item: Any, val bounds: RectF, val direct: Boolean)

    class Snapshot(val placements: List<Placement>)

    private class FolderAnimation(
        val folder: View,
        val icon: View,
        val background: Any,
        val originalBase: Point,
        val bounds: RectF,
        val corner: Float,
        val views: List<View>,
        val placements: List<Pair<View, RectF>>,
        val fallback: RectF,
        val base: PointF,
        val stock: PointF,
        val contentWidth: Float,
        val contentScale: Float,
        val dragScale: Float
    ) {
        var scaleCalls = 0
        var delegating = false
        var positionCalls = 0
        private var revealDelta: RectF? = null

        fun restore() {
            background.setFieldSilently("basePreviewOffsetX", originalBase.x)
            background.setFieldSilently("basePreviewOffsetY", originalBase.y)
        }

        val previewViews: List<View>
            get() = placements.map { it.first }

        fun boundsAt(index: Int): RectF {
            val view = views.getOrNull(index) ?: return fallback
            return placements.firstOrNull { it.first === view }?.second ?: fallback
        }

        fun position(index: Int, out: FloatArray): Boolean {
            val view = views.getOrNull(index) ?: return false
            val size = iconSize(view)
            if (size <= 0f || out.size < 2) return false
            val bounds = boundsAt(index)
            val shift = contentScale - bounds.width() / size
            val params = view.layoutParams
            val pivotX = if (view.isPivotSet) view.pivotX else (params?.width ?: view.width) / 2f
            val pivotY = if (view.isPivotSet) view.pivotY else (params?.height ?: view.height) / 2f
            out[0] = bounds.left - base.x - pivotX * shift
            out[1] = bounds.top - base.y - pivotY * shift
            return true
        }

        fun mapReveal(view: Any?, rect: Rect): Float? {
            if (view === folder) {
                val left = rect.left + (bounds.left - stock.x) * dragScale
                val top = rect.top + (bounds.top - stock.y) * dragScale
                val right = left + bounds.width() * dragScale
                val bottom = top + bounds.height() * dragScale
                revealDelta = RectF(left - rect.left, top - rect.top, right - rect.right, bottom - rect.bottom)
                rect.set(left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt())
                return corner * dragScale
            }
            if (view === folder.getFieldSilently("mContent")) {
                val delta = revealDelta ?: return null
                val scale = contentScale * dragScale
                if (scale <= 0f) return null
                rect.set(
                    (rect.left + delta.left / scale).roundToInt(),
                    (rect.top + delta.top / scale).roundToInt(),
                    (rect.right + delta.right / scale).roundToInt(),
                    (rect.bottom + delta.bottom / scale).roundToInt()
                )
                return corner / contentScale
            }
            return null
        }

        companion object {
            private fun iconSize(view: View): Float {
                val size = view.getFieldSilently("mIconSize") as? Int
                    ?: view.getFieldSilently("titleTextView").getFieldSilently("mIconSize") as? Int
                    ?: 0
                return size.toFloat()
            }

            fun create(folder: View, opening: Boolean): FolderAnimation? {
                val icon = folder.getFieldSilently("mFolderIcon") as? View ?: return null
                if (!icon.isMultiSpan()) return null
                val content = folder.getFieldSilently("mContent")
                val page = content.callMethodSilently(if (opening) "getCurrentPage" else "getDestinationPage") as? Int ?: 0
                if (page != 0) return null
                @Suppress("UNCHECKED_CAST")
                val views = folder.callMethodSilently("getIconsInReadingOrder") as? List<View> ?: return null
                val snapshot = icon.snapshot() ?: return null
                val placements = snapshot.placements.mapNotNull { placement ->
                    views.firstOrNull { it.tag === placement.item }?.let { it to placement.bounds }
                }
                val first = placements.firstOrNull() ?: return null
                val size = iconSize(first.first)
                if (size <= 0f) return null
                val background = icon.getFieldSilently("mBackground") ?: return null
                val baseX = background.getFieldSilently("basePreviewOffsetX") as? Int ?: return null
                val baseY = background.getFieldSilently("basePreviewOffsetY") as? Int ?: return null
                val previewSize = background.getFieldSilently("previewSize") as? Int ?: return null
                val radius = background.callMethodSilently("getScaledRadius") as? Int ?: return null
                val offset = radius - previewSize / 2
                val bounds = icon.scaledBackgroundBounds() ?: return null
                val shiftedX = bounds.left.roundToInt() + offset
                val shiftedY = bounds.top.roundToInt() + offset
                val activity = folder.getFieldSilently("mActivityContext")
                val dragLayer = activity.callMethodSilently("getDragLayer")
                val workspace = activity.getFieldSilently("mWorkspace") as? View
                val scaleX = workspace?.scaleX ?: 1f
                val scaleY = workspace?.scaleY ?: 1f
                workspace?.scaleX = 1f
                workspace?.scaleY = 1f
                val dragScale = try {
                    dragLayer.callMethodSilently("getDescendantCoordRelativeToSelf", icon, floatArrayOf(0f, 0f)) as? Float
                } finally {
                    workspace?.scaleX = scaleX
                    workspace?.scaleY = scaleY
                } ?: 1f
                background.setFieldSilently("basePreviewOffsetX", shiftedX)
                background.setFieldSilently("basePreviewOffsetY", shiftedY)
                return FolderAnimation(
                    folder,
                    icon,
                    background,
                    Point(baseX, baseY),
                    bounds,
                    icon.drawnCorner(bounds),
                    views,
                    placements,
                    placements.last().second,
                    PointF(shiftedX.toFloat(), shiftedY.toFloat()),
                    PointF((shiftedX - offset).toFloat(), (shiftedY - offset).toFloat()),
                    first.second.width(),
                    first.second.width() / size,
                    dragScale
                )
            }
        }
    }

    private class ResizeAnimation(val from: RectF, val fromCorner: Float) {
        var fraction = 0f
        var animator: ValueAnimator? = null
    }

    companion object {
        private const val CONTAINER_DESKTOP = -100
        const val MAX_SPAN = 2
        private const val DRAW_SAVE = "pleFolderResizeSave"
        private const val TOUCH_OFFSET = "pleFolderResizeTouchOffset"
        private const val PRESSED_ITEM = "pleFolderResizePressed"
        private const val LAST_SPANS = "pleFolderResizeLastSpans"
        private const val LAST_RECT = "pleFolderResizeLastRect"
        private const val LAST_CORNER = "pleFolderResizeLastCorner"
        private const val LAST_BASE = "pleFolderResizeLastBase"
        private const val OLD_PARAMS = "pleFolderResizeOldParams"
        private const val RESIZE_ANIMATION = "pleFolderResizeAnimation"
        private const val ANIMATION_DURATION = 400L
        private const val LAUNCH_SOURCE = "pleFolderResizeLaunchSource"
        private const val LAUNCH_HOST = "pleFolderResizeLaunchHost"
        private const val LAUNCH_ITEM = "pleFolderResizeLaunchItem"
        private const val STORED_SPANS = "pleFolderResizeStoredSpans"
        private var folderAnimation: FolderAnimation? = null
        private const val PREVIEW_BOUNDS_PAD = 0.0625f

        var enabled = false
            private set
        private var paramsClass: Class<*>? = null
        private var bubbleTextViewClass: Class<*>? = null

        fun Any?.setSpans(spanX: Int, spanY: Int) {
            setFieldSilently("spanX", spanX)
            setFieldSilently("spanY", spanY)
            setFieldSilently("minSpanX", spanX)
            setFieldSilently("minSpanY", spanY)
        }

        fun View.spans(): Point? {
            if (tag.getFieldSilently("container") != CONTAINER_DESKTOP) return null
            val lp = layoutParams
            val spanX = lp.getFieldSilently("cellHSpan") as? Int ?: tag.getFieldSilently("spanX") as? Int ?: 1
            val spanY = lp.getFieldSilently("cellVSpan") as? Int ?: tag.getFieldSilently("spanY") as? Int ?: 1
            return Point(spanX, spanY)
        }

        fun View.isMultiSpan(): Boolean {
            if (!enabled || !javaClass.name.endsWith(".FolderIcon")) return false
            val spans = spans() ?: return false
            return spans.x > 1 || spans.y > 1
        }

        fun View.itemCount(): Int = (tag.getFieldSilently("contents") as? List<*>)?.size ?: 0

        private fun View.borderSpace(): Point = parent.getFieldSilently("mBorderSpace") as? Point
            ?: (parent as? View)?.parent.getFieldSilently("mBorderSpace") as? Point
            ?: Point()

        private fun View.columnCount(): Int = (parent as? View)?.parent.getFieldSilently("mCountX") as? Int ?: 4

        private fun View.cellHeight(spanY: Int): Float =
            if (spanY > 1) (height - (spanY - 1) * borderSpace().y) / spanY.toFloat() else height.toFloat()

        private fun View.cellTop(spanY: Int): Float {
            val shift = (height - cellHeight(spanY)) / 2f
            val top = paddingTop - shift
            return if (spanY > 1 && top >= 0f) top else paddingTop.toFloat()
        }

        fun View.backgroundBounds(): RectF? = backgroundBounds(spans() ?: return null)

        fun View.backgroundBounds(spans: Point): RectF? {
            val background = getFieldSilently("mBackground") ?: return null
            val previewSize = (background.getFieldSilently("previewSize") as? Int)?.toFloat() ?: return null
            val baseTop = background.getFieldSilently("basePreviewOffsetY") as? Int ?: return null
            if (width <= 0 || height <= 0 || previewSize <= 0f) return null
            val offsetY = baseTop - paddingTop
            val border = borderSpace()
            val cellWidth = if (spans.x > 1) (width - (spans.x - 1) * border.x) / spans.x.toFloat() else width.toFloat()
            val cellHeight = cellHeight(spans.y)
            val top = cellTop(spans.y) + offsetY
            val height = (spans.y - 1) * (cellHeight + border.y) + previewSize
            if (spans.x == 1) {
                val left = (width - previewSize) / 2f
                return RectF(left, top, left + previewSize, top + height)
            }
            val columns = columnCount()
            val padDp = when {
                columns <= 3 -> 18f
                columns == 4 -> 10f
                else -> 4.7f
            }
            val pad = min(padDp * resources.displayMetrics.density, max(0f, (cellWidth - previewSize) / 2f))
            val rectWidth = max(previewSize, width - 2 * pad)
            val left = (width - rectWidth) / 2f
            return RectF(left, top, left + rectWidth, top + height)
        }

        private fun View.stockBounds(): RectF? {
            val background = getFieldSilently("mBackground") ?: return null
            val previewSize = (background.getFieldSilently("previewSize") as? Int)?.toFloat() ?: return null
            val left = (background.getFieldSilently("basePreviewOffsetX") as? Int)?.toFloat() ?: return null
            val top = (background.getFieldSilently("basePreviewOffsetY") as? Int)?.toFloat() ?: return null
            return RectF(left, top, left + previewSize, top + previewSize)
        }

        private fun View.targetBounds(): RectF? = if (isMultiSpan()) backgroundBounds() else stockBounds()

        fun View.isResizeAnimating(): Boolean = getExtraFieldSilently(RESIZE_ANIMATION) != null

        fun View.drawnBounds(): RectF? {
            val target = targetBounds() ?: return null
            val animation = getExtraFieldSilently(RESIZE_ANIMATION) as? ResizeAnimation ?: return target
            val from = animation.from
            val fraction = animation.fraction
            return RectF(
                lerp(from.left, target.left, fraction),
                lerp(from.top, target.top, fraction),
                lerp(from.right, target.right, fraction),
                lerp(from.bottom, target.bottom, fraction)
            )
        }

        fun View.scaledBackgroundBounds(animated: Boolean = true): RectF? {
            val bounds = (if (animated) drawnBounds() else targetBounds()) ?: return null
            val scale = getFieldSilently("mBackground").getFieldSilently("mScale") as? Float ?: 1f
            if (scale == 1f) return bounds
            val halfWidth = bounds.width() * scale / 2f
            val halfHeight = bounds.height() * scale / 2f
            return RectF(
                bounds.centerX() - halfWidth,
                bounds.centerY() - halfHeight,
                bounds.centerX() + halfWidth,
                bounds.centerY() + halfHeight
            )
        }

        private fun View.shapeCorner(): Float {
            val background = getFieldSilently("mBackground")
            val radius = (background.getFieldSilently("previewSize") as? Int ?: 0) / 2f
            val scale = background.getFieldSilently("mScale") as? Float ?: 1f
            val shape = FolderShape.themeShape(context) ?: return radius * scale
            return FolderShape.corner(shape, radius) * scale
        }

        fun View.backgroundCorner(rect: RectF): Float = min(shapeCorner(), min(rect.width(), rect.height()) / 2f)

        fun View.drawnCorner(rect: RectF): Float {
            val target = backgroundCorner(rect)
            val animation = getExtraFieldSilently(RESIZE_ANIMATION) as? ResizeAnimation ?: return target
            return min(lerp(animation.fromCorner, target, animation.fraction), min(rect.width(), rect.height()) / 2f)
        }

        fun drawnShape(icon: View, out: RectF): Float? {
            if (!enabled || !icon.javaClass.name.endsWith(".FolderIcon")) return null
            if (!icon.isMultiSpan() && !icon.isResizeAnimating()) return null
            val bounds = icon.scaledBackgroundBounds() ?: return null
            out.set(bounds)
            return icon.drawnCorner(bounds)
        }

        fun View.outlinePath(rect: RectF): Path? {
            if (isMultiSpan() || isResizeAnimating()) return null
            val shape = FolderShape.themeShape(context) ?: return null
            if (shape.getFieldSilently("radiusRatio") != null || shape.javaClass.simpleName.endsWith("Circle")) return null
            val path = FolderShape.path(shape, rect.width() / 2f) ?: return null
            return Path(path).apply { offset(rect.left, rect.top) }
        }

        private fun View.rememberDrawnState() {
            val bounds = drawnBounds() ?: return
            val background = getFieldSilently("mBackground")
            setExtraField(LAST_RECT, bounds)
            setExtraField(LAST_CORNER, drawnCorner(bounds))
            setExtraField(
                LAST_BASE,
                PointF(
                    (background.getFieldSilently("basePreviewOffsetX") as? Int ?: 0).toFloat(),
                    (background.getFieldSilently("basePreviewOffsetY") as? Int ?: 0).toFloat()
                )
            )
        }

        private fun animateResize(icon: View, list: ArrayList<Any?>, old: List<Pair<Any, FloatArray>>) {
            (icon.getExtraFieldSilently(RESIZE_ANIMATION) as? ResizeAnimation)?.animator?.cancel()
            icon.removeExtraField(RESIZE_ANIMATION)
            val from = icon.getExtraFieldSilently(LAST_RECT) as? RectF ?: return
            val fromCorner = icon.getExtraFieldSilently(LAST_CORNER) as? Float ?: return
            val lastBase = icon.getExtraFieldSilently(LAST_BASE) as? PointF ?: return
            val background = icon.getFieldSilently("mBackground") ?: return
            val baseX = (background.getFieldSilently("basePreviewOffsetX") as? Int ?: return).toFloat()
            val baseY = (background.getFieldSilently("basePreviewOffsetY") as? Int ?: return).toFloat()
            val intrinsic = icon.getFieldSilently("mPreviewItemManager")
                .getFieldSilently("mIntrinsicIconSize") as? Float ?: return
            val params = list.filterNotNull()
            val targets = params.map {
                floatArrayOf(
                    it.getFieldSilently("transX") as? Float ?: 0f,
                    it.getFieldSilently("transY") as? Float ?: 0f,
                    it.getFieldSilently("scale") as? Float ?: 0f
                )
            }
            val starts = params.mapIndexed { index, it ->
                val item = it.getFieldSilently("item")
                val previous = old.firstOrNull { entry -> entry.first === item }?.second
                if (previous != null) {
                    floatArrayOf(previous[0] + lastBase.x - baseX, previous[1] + lastBase.y - baseY, previous[2])
                } else {
                    val target = targets[index]
                    val half = target[2] * intrinsic / 2f
                    floatArrayOf(target[0] + half, target[1] + half, 0f)
                }
            }

            fun apply(fraction: Float) {
                params.forEachIndexed { index, it ->
                    val start = starts[index]
                    val end = targets[index]
                    it.setFieldSilently("transX", lerp(start[0], end[0], fraction))
                    it.setFieldSilently("transY", lerp(start[1], end[1], fraction))
                    it.setFieldSilently("scale", lerp(start[2], end[2], fraction))
                }
                icon.invalidate()
            }

            val animation = ResizeAnimation(RectF(from), fromCorner)
            icon.setExtraField(RESIZE_ANIMATION, animation)
            apply(0f)
            animation.animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = ANIMATION_DURATION
                addUpdateListener {
                    animation.fraction = it.animatedValue as Float
                    apply(animation.fraction)
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animator: Animator) {
                        if (icon.getExtraFieldSilently(RESIZE_ANIMATION) !== animation) return
                        icon.removeExtraField(RESIZE_ANIMATION)
                        apply(1f)
                    }
                })
                start()
            }
        }

        private fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction

        fun View.snapshot(): Snapshot? {
            val spans = spans() ?: return null
            val bounds = backgroundBounds(spans) ?: return null
            @Suppress("UNCHECKED_CAST")
            val items = (tag.getFieldSilently("contents") as? List<Any>)?.toList() ?: return null
            val density = resources.displayMetrics.density
            val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
            val slots = ArrayList<RectF>()
            val width = bounds.width()
            val height = bounds.height()
            when {
                spans.x > 1 && spans.y == 1 -> {
                    val item = min(height * 0.70f, (width - 4 * height * 0.08f) / 3f)
                    val gap = (width - 3 * item) / 4f
                    val top = bounds.top + (height - item) / 2f
                    for (i in 0 until 3) {
                        val column = if (rtl) 2 - i else i
                        val left = bounds.left + gap + column * (item + gap)
                        slots += RectF(left, top, left + item, top + item)
                    }
                }

                spans.x == 1 && spans.y > 1 -> {
                    val item = min(width * 0.70f, (height - 4 * width * 0.08f) / 3f)
                    val gap = (height - 3 * item) / 4f
                    val left = bounds.left + (width - item) / 2f
                    for (i in 0 until 3) {
                        val top = bounds.top + gap + i * (item + gap)
                        slots += RectF(left, top, left + item, top + item)
                    }
                }

                else -> {
                    val pad = (if (columnCount() >= 5) 4f else 6f) * density
                    val subWidth = (width - 2 * pad) / 2f
                    val subHeight = (height - 2 * pad) / 2f
                    val item = min(subWidth, subHeight) * 0.80f
                    val startX = bounds.left + pad + (subWidth - item) / 2f
                    val startY = bounds.top + pad + (subHeight - item) / 2f
                    for (i in 0 until 4) {
                        val column = if (rtl) 1 - i % 2 else i % 2
                        val left = startX + column * subWidth
                        val top = startY + (i / 2) * subHeight
                        slots += RectF(left, top, left + item, top + item)
                    }
                }
            }

            val placements = ArrayList<Placement>()
            if (items.size <= slots.size) {
                items.forEachIndexed { index, item -> placements += Placement(item, slots[index], true) }
                return Snapshot(placements)
            }
            val direct = slots.size - 1
            for (i in 0 until direct) placements += Placement(items[i], slots[i], true)
            val tile = slots[direct]
            val size = tile.width()
            val miniGap = size * 0.08f
            val miniPad = size * 0.04f
            val mini = (size - 2 * miniPad - miniGap) / 2f
            val overflow = items.drop(direct).take(4)
            val step = mini + miniGap
            val rows = (overflow.size + 1) / 2
            val offsetY = (2 - rows) * step / 2f
            val shift = overflow.size % 2
            overflow.forEachIndexed { i, item ->
                val alone = shift == 1 && i == 0
                val slot = i + shift
                val column = if (rtl) 1 - slot % 2 else slot % 2
                val left = tile.left + miniPad + if (alone) step / 2f else column * step
                val top = tile.top + miniPad + offsetY + (slot / 2) * step
                placements += Placement(item, RectF(left, top, left + mini, top + mini), false)
            }
            return Snapshot(placements)
        }

        private fun buildParams(manager: Any, icon: View, list: ArrayList<Any?>): Boolean {
            val intrinsic = manager.getFieldSilently("mIntrinsicIconSize") as? Float ?: return false
            if (intrinsic <= 0f) return false
            val background = icon.getFieldSilently("mBackground") ?: return false
            val baseLeft = background.getFieldSilently("basePreviewOffsetX") as? Int ?: return false
            val baseTop = background.getFieldSilently("basePreviewOffsetY") as? Int ?: return false
            val snapshot = icon.snapshot() ?: return false
            val type = paramsClass ?: return false
            val constructor = runCatching {
                type.getDeclaredConstructor(Float::class.java, Float::class.java, Float::class.java)
                    .apply { isAccessible = true }
            }.getOrNull() ?: return false

            list.forEach { params ->
                params.getFieldSilently("anim").getFieldSilently("mAnimator").callMethodSilently("cancel")
            }
            val hidden = list.filter { it.getFieldSilently("hidden") == true }.mapNotNull { it.getFieldSilently("item") }
            list.clear()
            snapshot.placements.forEach { placement ->
                val params = constructor.newInstance(
                    placement.bounds.left - baseLeft,
                    placement.bounds.top - baseTop,
                    placement.bounds.width() / intrinsic
                )
                manager.callMethodSilently("setDrawable", params, placement.item)
                params.setFieldSilently("item", placement.item)
                if (hidden.any { it === placement.item }) params.setFieldSilently("hidden", true)
                list += params
            }
            if (manager.getFieldSilently("mReferenceDrawable") == null) {
                manager.setFieldSilently("mReferenceDrawable", list.firstOrNull().getFieldSilently("drawable") as? Drawable)
            }
            icon.invalidate()
            return true
        }

        private fun View.findPlacement(x: Float, y: Float): Placement? =
            snapshot()?.placements?.firstOrNull { it.direct && it.bounds.contains(x, y) }

        fun View.refreshPreview() {
            val manager = getFieldSilently("mPreviewItemManager") ?: return
            manager.setFieldSilently("mTotalWidth", -1)
            requestLayout()
            invalidate()
        }

        private fun View.setPreviewItemHidden(item: Any, hidden: Boolean) {
            val manager = getFieldSilently("mPreviewItemManager") ?: return
            (manager.getFieldSilently("mFirstPageParams") as? List<*>)?.forEach { params ->
                if (params.getFieldSilently("item") === item) params.setFieldSilently("hidden", hidden)
            }
            invalidate()
        }

        private fun ViewGroup.placeLabel() {
            val label = getFieldSilently("mFolderName") as? TextView ?: return
            if (label.visibility == View.GONE) return
            val spans = spans() ?: return
            val bounds = backgroundBounds(spans) ?: return
            val labelParams = label.layoutParams as? FrameLayout.LayoutParams ?: return
            val border = borderSpace()
            val cellHeight = cellHeight(spans.y)
            val standardTop = (spans.y - 1) * (cellHeight + border.y) + cellTop(spans.y) + labelParams.topMargin
            val gap = max(1f, 2f * resources.displayMetrics.density)
            val top = max(standardTop, bounds.bottom + gap - label.paddingTop).roundToInt()
            val fontMetrics = label.paint.fontMetrics
            val height = label.paddingTop + label.paddingBottom + ceil(fontMetrics.bottom - fontMetrics.top).toInt()
            label.measure(
                View.MeasureSpec.makeMeasureSpec(label.measuredWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            label.layout(label.left, top, label.left + label.measuredWidth, top + height)
        }

        private fun launchPressedItem(view: View): Boolean {
            val placement = view.getExtraFieldSilently(PRESSED_ITEM) as? Placement ?: return false
            view.removeExtraField(PRESSED_ITEM)
            if (!view.isMultiSpan()) return false
            val item = placement.item
            if (!item.javaClass.name.endsWith(".WorkspaceItemInfo")) return false
            val launcher = view.getFieldSilently("mActivity") ?: return false
            if (view.getFieldSilently("mFolder").callMethodSilently("isOpen") == true) return false
            if (launcher.getFieldSilently("mDragController").callMethodSilently("isDragging") == true) return false
            val workspace = launcher.getFieldSilently("mWorkspace")
            if (workspace.callMethodSilently("isFinishedSwitchingState") == false) return false
            val intent = item.callMethodSilently("getIntent") ?: return false
            val source = view.placeLaunchSource(placement) ?: return false
            launcher.callMethodSilently("startActivitySafely", source, intent, item) ?: return false
            return true
        }

        private fun closeTarget(icon: View, info: Any?, packageName: String?, user: Any?): View? {
            val placements = icon.snapshot()?.placements ?: return null
            val placement = info?.let { stable ->
                placements.firstOrNull { stable.callMethodSilently("matches", it.item) == true }
            } ?: placements.firstOrNull {
                packageName != null &&
                        it.item.callMethodSilently("getTargetPackage") == packageName &&
                        (user == null || it.item.getFieldSilently("user") == user)
            } ?: return null
            if (!placement.item.javaClass.name.endsWith(".WorkspaceItemInfo")) return null
            return icon.placeLaunchSource(placement)
        }

        private fun View.placeLaunchSource(placement: Placement): View? {
            val source = launchSource() ?: return null
            source.callMethodSilently("applyFromWorkspaceItem", placement.item)
            source.setWillNotDraw(true)
            source.setExtraField(LAUNCH_ITEM, placement.item)
            source.setPadding(0, 0, 0, 0)
            val bounds = placement.bounds
            val left = bounds.left.roundToInt()
            val top = bounds.top.roundToInt()
            val right = max(left + 1, bounds.right.roundToInt())
            val bottom = max(top + 1, bounds.bottom.roundToInt())
            source.setFieldSilently("mIconSize", right - left)
            (source.layoutParams as? FrameLayout.LayoutParams)?.apply {
                width = right - left
                height = bottom - top
                leftMargin = left - paddingLeft
                topMargin = top - paddingTop
                source.layoutParams = this
            }
            source.layout(left, top, right, bottom)
            source.visibility = View.VISIBLE
            return source
        }

        private fun View.launchSource(): View? {
            (getExtraFieldSilently(LAUNCH_SOURCE) as? View)?.let { return it }
            val group = this as? ViewGroup ?: return null
            val constructor = runCatching {
                bubbleTextViewClass?.getDeclaredConstructor(Context::class.java)
            }.getOrNull() ?: return null
            val source = constructor.newInstance(context) as? View ?: return null
            source.isClickable = false
            source.isFocusable = false
            source.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            source.setWillNotDraw(true)
            source.visibility = View.INVISIBLE
            source.setExtraField(LAUNCH_HOST, this)
            group.addView(source, FrameLayout.LayoutParams(0, 0))
            setExtraField(LAUNCH_SOURCE, source)
            return source
        }

        fun canUseSpans(icon: View, spanX: Int, spanY: Int): Boolean {
            if (spanX < 1 || spanY < 1 || spanX > MAX_SPAN || spanY > MAX_SPAN) return false
            return (spanX == 1 && spanY == 1) || icon.itemCount() >= 2
        }

        fun resizeThreshold(value: Float): Int = if (abs(value) > 0.66f) value.roundToInt() else 0
    }
}
