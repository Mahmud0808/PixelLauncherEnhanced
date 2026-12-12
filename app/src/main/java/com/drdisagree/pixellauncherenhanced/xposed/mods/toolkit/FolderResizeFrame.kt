package com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.drdisagree.pixellauncherenhanced.xposed.mods.FolderResize.Companion.MAX_SPAN
import com.drdisagree.pixellauncherenhanced.xposed.mods.FolderResize.Companion.canUseSpans
import com.drdisagree.pixellauncherenhanced.xposed.mods.FolderResize.Companion.drawnCorner
import com.drdisagree.pixellauncherenhanced.xposed.mods.FolderResize.Companion.outlinePath
import com.drdisagree.pixellauncherenhanced.xposed.mods.FolderResize.Companion.refreshPreview
import com.drdisagree.pixellauncherenhanced.xposed.mods.FolderResize.Companion.resizeThreshold
import com.drdisagree.pixellauncherenhanced.xposed.mods.FolderResize.Companion.scaledBackgroundBounds
import com.drdisagree.pixellauncherenhanced.xposed.mods.FolderResize.Companion.setSpans
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.min

@SuppressLint("ViewConstructor")
class FolderResizeFrame private constructor(
    private val icon: View,
    private val dragLayer: ViewGroup,
    private var popup: View?
) : View(icon.context) {

    private val density = resources.displayMetrics.density
    private val handleLength = 32f * density
    private val handleTouch = 24f * density
    private val color = context.getColor(
        if (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) {
            android.R.color.system_accent1_200
        } else {
            android.R.color.system_accent1_600
        }
    )
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = this@FolderResizeFrame.color
    }
    private val handlePaint = Paint(outlinePaint).apply { strokeWidth = 8f * density }
    private val outline = RectF()
    private val handlePath = Path()
    private val handleRect = RectF()
    private var corner = 0f
    private val shapePath = Path()
    private var hasShapePath = false
    private val shapeMatrix = Matrix()
    private var dragX = 0f
    private var dragY = 0f
    private var startRight = 0f
    private var startBottom = 0f
    private var stepWidth = 0f
    private var stepHeight = 0f
    private var releaseRight = 0f
    private var releaseBottom = 0f
    private var snapFraction = 0f
    private var snapAnimator: ValueAnimator? = null

    private var touching = true
    private var shown = false
    private var resizing = false
    private var downX = 0f
    private var downY = 0f
    private var startSpanX = 1
    private var startSpanY = 1

    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        update()
        true
    }

    init {
        alpha = 0f
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val cellLayout: Any?
        get() = (icon.parent as? View)?.parent

    private fun update() {
        if (!icon.isAttachedToWindow || icon.parent == null) {
            dismiss()
            return
        }
        val popupView = popup
        if (!shown && !resizing && popupView != null && !popupView.isAttachedToWindow) {
            dismiss()
            return
        }
        if (!shown && !touching && icon.visibility == VISIBLE && icon.isShown) {
            shown = true
            animate().alpha(1f).setDuration(150L).start()
        }
        if (measureOutline()) invalidate()
    }

    private fun map(x: Float, y: Float): FloatArray {
        val point = floatArrayOf(x, y)
        val scale = dragLayer.callMethodSilently("getDescendantCoordRelativeToSelf", icon, point) as? Float ?: 1f
        return floatArrayOf(point[0] - left, point[1] - top, scale)
    }

    private fun measureOutline(): Boolean {
        val bounds = icon.scaledBackgroundBounds() ?: return false
        val start = map(bounds.left, bounds.top)
        val end = map(bounds.right, bounds.bottom)
        val scale = start[2]
        val left = start[0]
        val top = start[1]
        var right = end[0]
        var bottom = end[1]
        if (resizing) {
            val edge = icon.scaledBackgroundBounds(false)?.let { map(it.right, it.bottom) } ?: end
            right = (startRight + dragX).coerceIn(edge[0] - stepWidth, edge[0] + stepWidth)
            bottom = (startBottom + dragY).coerceIn(edge[1] - stepHeight, edge[1] + stepHeight)
        } else if (snapFraction > 0f) {
            right += (releaseRight - right) * snapFraction
            bottom += (releaseBottom - bottom) * snapFraction
        }
        val baseWidth = end[0] - left
        val baseHeight = end[1] - top
        val minSize = min(baseWidth, baseHeight) * 0.75f
        right = right.coerceAtLeast(left + minSize)
        bottom = bottom.coerceAtLeast(top + minSize)
        val baseCorner = icon.drawnCorner(bounds) * scale
        val baseHalf = min(baseWidth, baseHeight) / 2f
        val half = min(right - left, bottom - top) / 2f
        val radius = if (baseCorner >= baseHalf - 0.5f) half else min(baseCorner, half)
        val path = if (resizing || snapFraction > 0f) null else icon.outlinePath(bounds)
        if (outline.left == left && outline.top == top && outline.right == right &&
            outline.bottom == bottom && corner == radius && hasShapePath == (path != null)
        ) {
            return false
        }
        outline.set(left, top, right, bottom)
        corner = radius
        hasShapePath = path != null
        if (path != null) {
            shapeMatrix.setScale(scale, scale)
            shapeMatrix.postTranslate(left - bounds.left * scale, top - bounds.top * scale)
            path.transform(shapeMatrix, shapePath)
        }
        buildHandle()
        return true
    }

    private fun buildHandle() {
        val right = outline.right
        val bottom = outline.bottom
        val radius = corner
        val half = handleLength / 2f
        handlePath.reset()
        val inset = radius * CORNER_INSET
        val centerX = right - inset
        val centerY = bottom - inset
        handleRect.set(centerX - handleTouch, centerY - handleTouch, centerX + handleTouch, centerY + handleTouch)
        if (radius == 0f) {
            handlePath.moveTo(right, bottom - half)
            handlePath.lineTo(right, bottom)
            handlePath.lineTo(right - half, bottom)
            return
        }
        val quarterArc = PI.toFloat() * radius / 2f
        val cornerBounds = RectF(right - 2f * radius, bottom - 2f * radius, right, bottom)
        if (handleLength <= quarterArc) {
            val halfSweep = Math.toDegrees((half / radius).toDouble()).toFloat()
            handlePath.arcTo(cornerBounds, 45f - halfSweep, 2f * halfSweep)
        } else {
            val straight = (handleLength - quarterArc) / 2f
            handlePath.moveTo(right, bottom - radius - straight)
            handlePath.lineTo(right, bottom - radius)
            handlePath.arcTo(cornerBounds, 0f, 90f)
            handlePath.lineTo(right - radius - straight, bottom)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (outline.isEmpty) return
        if (hasShapePath) {
            canvas.drawPath(shapePath, outlinePaint)
        } else {
            canvas.drawRoundRect(outline, corner, corner, outlinePaint)
        }
        canvas.drawPath(handlePath, handlePaint)
    }

    private fun onEvent(event: MotionEvent): Boolean {
        val x = event.x - left
        val y = event.y - top
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!shown) {
                    touching = true
                    return false
                }
                measureOutline()
                if (handleRect.contains(x, y)) {
                    beginResize(x, y)
                    return true
                }
                dismiss()
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!resizing) return false
                drag(x, y)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (resizing) {
                    finishResize()
                    return true
                }
                touching = false
                return false
            }
        }
        return resizing
    }

    private fun beginResize(x: Float, y: Float) {
        val layout = cellLayout ?: return
        val params = icon.layoutParams ?: return
        popup?.callMethodSilently("close", true)
        popup = null
        params.setFieldSilently("mTmpCellX", params.getFieldSilently("mCellX"))
        params.setFieldSilently("mTmpCellY", params.getFieldSilently("mCellY"))
        params.setFieldSilently("isLockedToGrid", true)
        startSpanX = params.getFieldSilently("cellHSpan") as? Int ?: 1
        startSpanY = params.getFieldSilently("cellVSpan") as? Int ?: 1
        layout.callMethodSilently("markCellsAsUnoccupiedForView", icon)
        snapAnimator?.cancel()
        snapFraction = 0f
        dragX = 0f
        dragY = 0f
        measureOutline()
        startRight = outline.right
        startBottom = outline.bottom
        val border = layout.getFieldSilently("mBorderSpace") as? Point ?: Point()
        val scale = map(0f, 0f)[2]
        stepWidth = ((layout.getFieldSilently("mCellWidth") as? Int ?: 0) + border.x) * scale
        stepHeight = ((layout.getFieldSilently("mCellHeight") as? Int ?: 0) + border.y) * scale
        downX = x
        downY = y
        resizing = true
    }

    private fun drag(x: Float, y: Float) {
        val layout = cellLayout ?: return
        val params = icon.layoutParams ?: return
        val cellX = params.getFieldSilently("mCellX") as? Int ?: return
        val cellY = params.getFieldSilently("mCellY") as? Int ?: return
        val spanX = params.getFieldSilently("cellHSpan") as? Int ?: return
        val spanY = params.getFieldSilently("cellVSpan") as? Int ?: return
        val border = layout.getFieldSilently("mBorderSpace") as? Point ?: Point()
        val cellWidth = (layout.getFieldSilently("mCellWidth") as? Int ?: return) + border.x
        val cellHeight = (layout.getFieldSilently("mCellHeight") as? Int ?: return) + border.y
        val scale = dragLayer.callMethodSilently("getDescendantCoordRelativeToSelf", icon, floatArrayOf(0f, 0f))
            as? Float ?: 1f
        val stepX = resizeThreshold((x - downX) / (cellWidth * scale) - (spanX - startSpanX))
        val stepY = resizeThreshold((y - downY) / (cellHeight * scale) - (spanY - startSpanY))
        val accepted = applySteps(layout, params, cellX, cellY, spanX, spanY, stepX, stepY)
        dragX = x - downX
        dragY = y - downY
        if (accepted) performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        measureOutline()
        invalidate()
    }

    private fun applySteps(
        layout: Any,
        params: Any,
        cellX: Int,
        cellY: Int,
        spanX: Int,
        spanY: Int,
        stepX: Int,
        stepY: Int
    ): Boolean {
        if (stepX == 0 && stepY == 0) return false
        var columns = layout.getFieldSilently("mCountX") as? Int ?: return false
        val rows = layout.getFieldSilently("mCountY") as? Int ?: return false
        var panelStart = 0
        if (layout.javaClass.name.endsWith("MultipageCellLayout")) {
            columns /= 2
            if (cellX >= columns) panelStart = columns
        }
        val maxX = min(MAX_SPAN, panelStart + columns - cellX)
        val maxY = min(MAX_SPAN, rows - cellY)
        val newX = (spanX + stepX).coerceIn(1, maxOf(1, maxX))
        val newY = (spanY + stepY).coerceIn(1, maxOf(1, maxY))
        if (newX == spanX && newY == spanY) return false
        if (!canUseSpans(icon, newX, newY)) return false
        val direction = intArrayOf(if (newX != spanX) 1 else 0, if (newY != spanY) 1 else 0)
        val fits = layout.callMethodSilently(
            "createAreaForResize", cellX, cellY, newX, newY, icon, direction, false
        ) == true
        if (!fits) return false
        params.setFieldSilently("cellHSpan", newX)
        params.setFieldSilently("cellVSpan", newY)
        icon.tag.setSpans(newX, newY)
        icon.refreshPreview()
        return true
    }

    private fun finishResize() {
        releaseRight = outline.right
        releaseBottom = outline.bottom
        resizing = false
        snapBack()
        val layout = cellLayout ?: return
        val params = icon.layoutParams ?: return
        val info = icon.tag ?: return
        val cellX = params.getFieldSilently("mCellX") as? Int ?: return
        val cellY = params.getFieldSilently("mCellY") as? Int ?: return
        var spanX = params.getFieldSilently("cellHSpan") as? Int ?: return
        var spanY = params.getFieldSilently("cellVSpan") as? Int ?: return
        val committed = layout.callMethodSilently(
            "createAreaForResize", cellX, cellY, spanX, spanY, icon, intArrayOf(1, 1), true
        ) == true
        if (!committed) {
            layout.callMethodSilently("revertTempState")
            spanX = startSpanX
            spanY = startSpanY
            params.setFieldSilently("cellHSpan", spanX)
            params.setFieldSilently("cellVSpan", spanY)
        }
        layout.callMethodSilently("markCellsAsOccupiedForView", icon)
        info.setSpans(spanX, spanY)
        icon.getFieldSilently("mActivity").callMethodSilently("getModelWriter").callMethodSilently(
            "modifyItemInDatabase",
            info,
            info.getFieldSilently("container"),
            info.getFieldSilently("screenId"),
            cellX,
            cellY,
            spanX,
            spanY
        )
        icon.refreshPreview()
    }

    private fun snapBack() {
        snapFraction = 1f
        snapAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 150L
            addUpdateListener {
                snapFraction = it.animatedValue as Float
                measureOutline()
                invalidate()
            }
            start()
        }
    }

    private fun attach() {
        dragLayer.addView(this, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    fun dismiss() {
        if (current?.get() === this) current = null
        if (resizing) finishResize()
        viewTreeObserver.removeOnPreDrawListener(preDraw)
        snapAnimator?.cancel()
        animate().cancel()
        dragLayer.removeView(this)
    }

    companion object {
        private const val CORNER_INSET = 0.29289f
        private var current: WeakReference<FolderResizeFrame>? = null

        fun show(icon: View, popup: View?) {
            dismissAll()
            val activity = icon.getFieldSilently("mActivity")
            val dragLayer = activity.callMethodSilently("getDragLayer") as? ViewGroup ?: return
            val frame = FolderResizeFrame(icon, dragLayer, popup)
            current = WeakReference(frame)
            frame.attach()
        }

        fun dispatch(dragLayer: ViewGroup, event: MotionEvent): Boolean {
            val frame = current?.get() ?: return false
            if (frame.dragLayer !== dragLayer) return false
            return frame.onEvent(event)
        }

        fun dismissAll() {
            current?.get()?.dismiss()
            current = null
        }
    }
}
