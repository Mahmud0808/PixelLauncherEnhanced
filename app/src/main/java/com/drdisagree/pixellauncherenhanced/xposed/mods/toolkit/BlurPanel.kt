package com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit

import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.drdisagree.pixellauncherenhanced.data.glass.GlassShader
import com.drdisagree.pixellauncherenhanced.data.glass.GlassStyle
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

class BlurPanel(private val host: View) {

    private val blurBounds = Rect()
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tintPath = Path()
    private val radii = FloatArray(8)
    private var wallpaperBlur: Drawable? = null

    init {
        panels.add(this)
    }

    private var nudge = false
    private var hidden = false
    private var hiddenSince = 0L
    private var recheckPending = false
    private var fade = 1f
    private var fadeOnRestore = true
    private var fadeAnimator: ValueAnimator? = null

    fun markHidden(fadeOnRestore: Boolean = true) {
        if (!hidden) hiddenSince = SystemClock.uptimeMillis()
        hidden = true
        this.fadeOnRestore = fadeOnRestore
    }

    fun waitForContent() {
        markHidden()
        recheckWhenLayerGone()
    }

    fun refresh() {
        nudge = true
        host.background?.invalidateSelf()
        host.invalidate()
    }

    private fun refreshOnOwnThread() {
        val owner = host.handler?.looper
        if (owner == null || owner === Looper.myLooper()) refresh() else host.post { refresh() }
    }

    private fun recheckWhenLayerGone(attempt: Int = 0) {
        if (recheckPending) return
        recheckPending = true
        host.postDelayed({
            recheckPending = false
            if (!host.isAttachedToWindow) return@postDelayed
            if (host.isSettling() || host.effectiveAlpha() <= 0f) {
                if (attempt < MAX_RECHECKS) recheckWhenLayerGone(attempt + 1)
            } else {
                refresh()
            }
        }, LAYER_RECHECK_DELAY)
    }

    private fun fadeIn() {
        fadeAnimator?.cancel()
        fade = 0f
        fadeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FADE_IN_DURATION
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                fade = it.animatedValue as Float
                host.background?.invalidateSelf()
                host.invalidate()
            }
            start()
        }
    }

    fun refreshSoon() {
        host.post { refresh() }
        host.postDelayed({ refresh() }, REFRESH_DELAY)
    }

    fun draw(
        canvas: Canvas,
        rect: RectF,
        cornerRadius: Float,
        blurRadius: Float,
        tintColor: Int,
        roundBottom: Boolean = true,
        outline: GlassStyle? = null,
        cornerRadii: FloatArray? = null,
        opacity: Float = 1f
    ) {
        if (rect.isEmpty) return

        val corner = min(cornerRadius, min(rect.width(), rect.height()) / 2f)
        val bottomCorner = if (roundBottom) corner else 0f
        if (cornerRadii != null) cornerRadii.copyInto(radii) else GlassShader.cornerRadii(corner, bottomCorner, radii)
        val density = host.resources.displayMetrics.density

        if (blurRadius < 0.5f) {
            drawTint(canvas, rect, tintColor, opacity)
            GlassShader.drawOutline(canvas, rect, radii, outline, opacity, density)
            return
        }

        if (!canvas.isHardwareAccelerated) return

        val alpha = host.effectiveAlpha()
        if (alpha <= 0f) {
            markHidden()
            recheckWhenLayerGone()
            return
        }

        if (host.isSettling()) {
            markHidden()
            recheckWhenLayerGone()
            return
        }

        if (hidden) {
            hidden = false
            nudge = true
            if (fadeOnRestore && SystemClock.uptimeMillis() - hiddenSince > LONG_HIDE) fadeIn()
            fadeOnRestore = true
            refreshSoon()
        }

        val visibleAlpha = alpha * fade * opacity
        val visibleBlurRadius = blurRadius * fade

        val regionAlpha = visibleAlpha * (1f - launcherBlur)

        if (visibleBlurRadius >= 0.5f && regionAlpha > 0f) {
            val blur = wallpaperBlur ?: (host.callMethodSilently("getViewRootImpl")
                .callMethodSilently("createBackgroundBlurDrawable") as? Drawable)
                ?.also { wallpaperBlur = it }

            blur?.apply {
                blurBounds.set(
                    rect.left.roundToInt(),
                    rect.top.roundToInt(),
                    rect.right.roundToInt(),
                    rect.bottom.roundToInt()
                )
                if (hasPerCornerRadius()) {
                    callMethodSilently(
                        "setCornerRadius",
                        radii[0],
                        radii[2],
                        radii[6],
                        radii[4]
                    )
                } else {
                    if (!roundBottom) blurBounds.bottom += corner.roundToInt()
                    callMethodSilently("setCornerRadius", corner)
                }
                setBounds(blurBounds)
                callMethodSilently("setBlurRadius", visibleBlurRadius.roundToInt() + if (nudge) 1 else 0)
                if (nudge) {
                    nudge = false
                    host.postInvalidateOnAnimation()
                }
                this.alpha = (regionAlpha * 255).roundToInt()
                draw(canvas)
            }
        }

        val tintOpacity = fade * opacity
        drawTint(canvas, rect, tintColor, tintOpacity)
        GlassShader.drawOutline(canvas, rect, radii, outline, tintOpacity, density)
    }

    private fun drawTint(
        canvas: Canvas,
        rect: RectF,
        tintColor: Int,
        tintFade: Float
    ) {
        if (tintColor ushr 24 == 0) return

        tintPaint.color = tintColor
        tintPaint.alpha = ((tintColor ushr 24) * tintFade).roundToInt()
        tintPath.reset()
        tintPath.addRoundRect(rect, radii, Path.Direction.CW)
        canvas.drawPath(tintPath, tintPaint)
    }

    private fun Drawable.hasPerCornerRadius(): Boolean {
        return javaClass.methods.any { it.name == "setCornerRadius" && it.parameterTypes.size == 4 }
    }

    companion object {
        private val panels: MutableSet<BlurPanel> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

        private const val REFRESH_DELAY = 300L
        private const val LAYER_RECHECK_DELAY = 50L
        private const val MAX_RECHECKS = 100
        private const val FADE_IN_DURATION = 250L
        private const val LONG_HIDE = 1000L
        private const val BLUR_STEP = 0.01f

        @Volatile
        private var launcherBlur = 0f

        fun setLauncherBlur(fraction: Float) {
            val value = fraction.coerceIn(0f, 1f)
            if (abs(value - launcherBlur) < BLUR_STEP && value != 0f && value != 1f) return
            if (value == launcherBlur) return
            launcherBlur = value
            refreshAll()
        }

        fun refreshAll() {
            livePanels().forEach { it.refreshOnOwnThread() }
        }

        fun refreshAllSoon() {
            livePanels().forEach { it.refreshSoon() }
        }

        private fun livePanels(): List<BlurPanel> = synchronized(panels) { panels.liveItems() }
    }

    private fun View.isSettling(): Boolean {
        var current: View? = this
        while (current != null) {
            if (current.layerType != View.LAYER_TYPE_NONE) return true
            current = current.parent as? View
        }
        return false
    }

    private fun View.effectiveAlpha(): Float {
        var result = alpha
        var current = parent
        while (current is View && result > 0f) {
            result *= current.alpha
            current = current.parent
        }
        return result
    }
}
