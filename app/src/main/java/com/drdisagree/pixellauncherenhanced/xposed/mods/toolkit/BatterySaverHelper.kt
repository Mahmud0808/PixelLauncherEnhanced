package com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_APP_POPUP
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_COLOR_SCHEME
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_CUSTOM_COLOR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_DOCK
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_DRAWER_SEARCH
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_FILL_STYLE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_FOLDERS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_LOCKSCREEN_NOTIF
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_LOCKSCREEN_SHORTCUT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_OPACITY
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_OPTIONS_POPUP
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_SEARCH_BAR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_SEARCH_PILL
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_SMARTSPACE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_WIDGETS
import com.drdisagree.pixellauncherenhanced.ui.preferences.SliderPreference
import kotlin.math.min

object BatterySaverHelper {

    data class Config(
        val enabled: Boolean = false,
        val colorScheme: String = SCHEME_SYSTEM,
        val customColor: Int = DEFAULT_CUSTOM_COLOR,
        val fillStyle: String = STYLE_TRANSLUCENT,
        val opacity: Int = DEFAULT_OPACITY,
        val icons: Boolean = true,
        val folders: Boolean = true,
        val dock: Boolean = true,
        val searchBar: Boolean = true,
        val searchPill: Boolean = true,
        val widgets: Boolean = true,
        val drawerSearch: Boolean = true,
        val smartspace: Boolean = true,
        val appPopup: Boolean = true,
        val optionsPopup: Boolean = true,
        val lockscreenShortcut: Boolean = true,
        val lockscreenNotif: Boolean = true
    )

    fun readConfig(prefs: SharedPreferences): Config = Config(
        enabled = prefs.getBoolean(BATTERY_SAVER_ENABLED, false),
        colorScheme = prefs.getString(BATTERY_SAVER_COLOR_SCHEME, SCHEME_SYSTEM) ?: SCHEME_SYSTEM,
        customColor = prefs.getInt(BATTERY_SAVER_CUSTOM_COLOR, DEFAULT_CUSTOM_COLOR),
        fillStyle = prefs.getString(BATTERY_SAVER_FILL_STYLE, STYLE_TRANSLUCENT) ?: STYLE_TRANSLUCENT,
        opacity = SliderPreference.getSingleIntValue(prefs, BATTERY_SAVER_OPACITY, DEFAULT_OPACITY),
        icons = prefs.getBoolean(BATTERY_SAVER_ICONS, true),
        folders = prefs.getBoolean(BATTERY_SAVER_FOLDERS, true),
        dock = prefs.getBoolean(BATTERY_SAVER_DOCK, true),
        searchBar = prefs.getBoolean(BATTERY_SAVER_SEARCH_BAR, true),
        searchPill = prefs.getBoolean(BATTERY_SAVER_SEARCH_PILL, true),
        widgets = prefs.getBoolean(BATTERY_SAVER_WIDGETS, true),
        drawerSearch = prefs.getBoolean(BATTERY_SAVER_DRAWER_SEARCH, true),
        smartspace = prefs.getBoolean(BATTERY_SAVER_SMARTSPACE, true),
        appPopup = prefs.getBoolean(BATTERY_SAVER_APP_POPUP, true),
        optionsPopup = prefs.getBoolean(BATTERY_SAVER_OPTIONS_POPUP, true),
        lockscreenShortcut = prefs.getBoolean(BATTERY_SAVER_LOCKSCREEN_SHORTCUT, true),
        lockscreenNotif = prefs.getBoolean(BATTERY_SAVER_LOCKSCREEN_NOTIF, true)
    )

    fun isBatterySaverKey(key: String?): Boolean = key != null && key.startsWith("xposed_batterysaver")

    fun resolveFillColor(context: Context, config: Config, alphaScale: Float = 1f): Int {
        val baseAlpha = when (config.fillStyle) {
            STYLE_SOLID -> 255
            STYLE_TRANSPARENT -> 0
            else -> config.opacity.coerceIn(0, 100) * 255 / 100
        }
        val finalAlpha = (baseAlpha * alphaScale.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        if (finalAlpha == 0) return Color.TRANSPARENT

        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        val baseRgb = when (config.colorScheme) {
            SCHEME_DARK -> DEFAULT_DARK_COLOR
            SCHEME_LIGHT -> DEFAULT_LIGHT_COLOR
            SCHEME_CUSTOM -> config.customColor
            else -> systemSurfaceColor(context, isNight)
        }
        return ColorUtils.setAlphaComponent(baseRgb, finalAlpha)
    }

    fun drawStaticRect(
        canvas: Canvas,
        rect: RectF,
        cornerRadius: Float,
        radii: FloatArray?,
        paint: Paint,
        path: Path,
        context: Context,
        config: Config,
        alphaScale: Float = 1f
    ) {
        val color = resolveFillColor(context, config, alphaScale)
        if (Color.alpha(color) == 0) return
        paint.color = color
        if (radii != null && radii.size == 8) {
            path.reset()
            path.addRoundRect(rect, radii, Path.Direction.CW)
            canvas.drawPath(path, paint)
        } else {
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint)
        }
    }

    fun drawStaticCircle(
        canvas: Canvas,
        bounds: Rect,
        paint: Paint,
        context: Context,
        config: Config,
        alphaScale: Float = 1f
    ) {
        val color = resolveFillColor(context, config, alphaScale)
        if (Color.alpha(color) == 0) return
        paint.color = color
        val radius = min(bounds.width(), bounds.height()) / 2f
        canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), radius, paint)
    }

    private fun systemSurfaceColor(context: Context, isNight: Boolean): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val resId = if (isNight) android.R.color.system_surface_container_dark
            else android.R.color.system_surface_container_light
            runCatching { return context.getColor(resId) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val resId = if (isNight) android.R.color.system_neutral1_900
            else android.R.color.system_neutral1_50
            runCatching { return context.getColor(resId) }
        }
        return if (isNight) DEFAULT_DARK_COLOR else DEFAULT_LIGHT_COLOR
    }

    const val SCHEME_SYSTEM = "system"
    const val SCHEME_DARK = "dark"
    const val SCHEME_LIGHT = "light"
    const val SCHEME_CUSTOM = "custom"
    const val STYLE_SOLID = "solid"
    const val STYLE_TRANSLUCENT = "translucent"
    const val STYLE_TRANSPARENT = "transparent"
    const val DEFAULT_OPACITY = 75
    private const val DEFAULT_DARK_COLOR = 0xFF1C1C1E.toInt()
    private const val DEFAULT_LIGHT_COLOR = 0xFFF5F5F7.toInt()
    private const val DEFAULT_CUSTOM_COLOR = 0xFF1E1E1E.toInt()
}
