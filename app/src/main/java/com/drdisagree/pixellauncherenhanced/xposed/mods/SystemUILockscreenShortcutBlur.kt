package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LOCKSCREEN_SHORTCUT_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LOCKSCREEN_SHORTCUT_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LOCKSCREEN_SHORTCUT_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.PanelBackground
import com.drdisagree.pixellauncherenhanced.data.glass.GlassShader
import com.drdisagree.pixellauncherenhanced.data.glass.GlassStyle
import com.drdisagree.pixellauncherenhanced.data.glass.GlassTarget
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.min
import kotlin.math.roundToInt

class SystemUILockscreenShortcutBlur(context: Context) : ModPack(context) {

    private var enabled = false
    private var liquid = false
    private var blurDp = DEFAULT_BLUR
    private var tintPercent = DEFAULT_TINT
    private var style = GlassStyle.DEFAULT
    private var installing = false
    private val trackedButtons: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())
    private var startButtonId = 0
    private var endButtonId = 0

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            val background = PanelBackground.supported(getString(LOCKSCREEN_SHORTCUT_BACKGROUND, PanelBackground.OFF))
            enabled = background != PanelBackground.OFF
            liquid = background == PanelBackground.LIQUID
            blurDp = getSliderInt(LOCKSCREEN_SHORTCUT_BLUR_RADIUS, DEFAULT_BLUR)
            tintPercent = getSliderInt(LOCKSCREEN_SHORTCUT_BLUR_TINT, DEFAULT_TINT)
            style = GlassTarget.LOCKSCREEN_SHORTCUT.readStyle(this::getSliderInt, this::getInt)
        }
        trackedButtons.toList().forEach { button ->
            button.post {
                if (enabled) installBlurBackground(button)
                button.background?.invalidateSelf()
                button.invalidate()
            }
        }
    }

    @SuppressLint("DiscouragedApi")
    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

        val launchableImageViewClass = findClass(
            "com.android.systemui.animation.view.LaunchableImageView",
            suppressError = true
        ) ?: return

        launchableImageViewClass
            .hookMethod("onAttachedToWindow")
            .suppressError()
            .runAfter { param ->
                val view = param.thisObject as? View ?: return@runAfter
                if (!view.isLockscreenShortcut()) return@runAfter
                trackedButtons.add(view)
                if (enabled) installBlurBackground(view)
            }

        View::class.java
            .hookMethod("setBackgroundDrawable")
            .parameters(Drawable::class.java)
            .suppressError()
            .runAfter { param ->
                if (installing) return@runAfter
                val view = param.thisObject as? View ?: return@runAfter
                if (!launchableImageViewClass.isInstance(view)) return@runAfter
                if (!view.isLockscreenShortcut()) return@runAfter
                trackedButtons.add(view)
                if (enabled) installBlurBackground(view)
            }
    }

    @SuppressLint("DiscouragedApi")
    private fun View.isLockscreenShortcut(): Boolean {
        if (id == View.NO_ID) return false
        if (startButtonId == 0) {
            startButtonId = resources.getIdentifier("start_button", "id", context.packageName)
        }
        if (endButtonId == 0) {
            endButtonId = resources.getIdentifier("end_button", "id", context.packageName)
        }
        return (startButtonId != 0 && id == startButtonId) || (endButtonId != 0 && id == endButtonId)
    }

    private fun installBlurBackground(view: View) {
        val current = view.background
        if (current is LockscreenBlurDrawable) return

        installing = true
        try {
            view.background = LockscreenBlurDrawable(view, current)
        } finally {
            installing = false
        }
    }

    private inner class LockscreenBlurDrawable(
        private val host: View,
        private val original: Drawable?
    ) : Drawable() {

        private var blurDrawable: Drawable? = null
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val circleRect = RectF()
        private var currentAlpha = 255

        override fun draw(canvas: Canvas) {
            if (!enabled) {
                original?.bounds = bounds
                original?.alpha = currentAlpha
                original?.draw(canvas)
                return
            }

            if (bounds.isEmpty || !host.isAttachedToWindow) return

            val opacity = currentAlpha / 255f
            val density = host.resources.displayMetrics.density
            val radius = min(bounds.width(), bounds.height()) / 2f
            val effectiveBlurDp = if (liquid) (blurDp * 0.6f).coerceAtLeast(4f) else blurDp.toFloat()
            val blurRadius = (effectiveBlurDp * density).roundToInt()

            val blur = blurDrawable ?: (host.callMethodSilently("getViewRootImpl")
                ?.callMethodSilently("createBackgroundBlurDrawable") as? Drawable)
                ?.also { blurDrawable = it }

            if (blur != null && blurRadius > 0) {
                blur.bounds = bounds
                blur.callMethodSilently("setCornerRadius", radius)
                blur.callMethodSilently("setBlurRadius", blurRadius)
                blur.callMethodSilently("setColor", Color.TRANSPARENT)
                blur.alpha = currentAlpha
                blur.draw(canvas)
            }

            val cx = bounds.exactCenterX()
            val cy = bounds.exactCenterY()
            val isNight = (host.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

            val activated = host.isActivated || host.isSelected
            val tintAlpha = (tintPercent.coerceIn(0, 100) * 255 / 100)
            val fillColor = when {
                activated -> ColorUtils.setAlphaComponent(
                    if (isNight) Color.WHITE else Color.BLACK,
                    (maxOf(130, tintAlpha) * opacity).roundToInt().coerceIn(0, 255)
                )

                tintAlpha <= 0 -> Color.TRANSPARENT

                isNight -> ColorUtils.setAlphaComponent(
                    Color.BLACK,
                    (tintAlpha * opacity).roundToInt().coerceIn(0, 255)
                )

                else -> ColorUtils.setAlphaComponent(
                    Color.WHITE,
                    (tintAlpha * opacity).roundToInt().coerceIn(0, 255)
                )
            }
            if (Color.alpha(fillColor) > 0) {
                fillPaint.color = fillColor
                canvas.drawCircle(cx, cy, radius, fillPaint)
            }

            circleRect.set(
                bounds.left.toFloat(),
                bounds.top.toFloat(),
                bounds.right.toFloat(),
                bounds.bottom.toFloat()
            )
            if (liquid) {
                val rimStrength = style.rim.coerceIn(0f, 2f)
                if (rimStrength > 0f) {
                    val strokeWidth = (1.1f * density * rimStrength).coerceAtLeast(0.5f)
                    val rimAlpha = ((if (isNight) 68 else 92) * rimStrength * opacity).roundToInt().coerceIn(0, 255)
                    rimPaint.strokeWidth = strokeWidth
                    rimPaint.color = ColorUtils.setAlphaComponent(style.outlineColor, rimAlpha)
                    val inset = strokeWidth / 2f
                    circleRect.inset(inset, inset)
                    canvas.drawOval(circleRect, rimPaint)
                }
            } else {
                GlassShader.drawOutline(
                    canvas = canvas,
                    rect = circleRect,
                    corner = radius,
                    bottomCorner = radius,
                    style = style,
                    alpha = opacity,
                    density = density
                )
            }
        }

        override fun setAlpha(alpha: Int) {
            currentAlpha = alpha
            original?.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.colorFilter = colorFilter
            rimPaint.colorFilter = colorFilter
            original?.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            original?.bounds = bounds
            blurDrawable?.bounds = bounds
        }

        override fun isStateful(): Boolean = original?.isStateful == true

        override fun onStateChange(state: IntArray): Boolean {
            val changed = original?.setState(state) ?: false
            invalidateSelf()
            return changed || true
        }
    }

    companion object {
        private const val DEFAULT_BLUR = 24
        private const val DEFAULT_TINT = 35
    }
}
