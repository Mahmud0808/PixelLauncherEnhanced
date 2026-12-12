package com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.PowerManager
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_APP_POPUP
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_DOCK
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_DRAWER_SEARCH
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_FOLDERS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_OPTIONS_POPUP
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_SEARCH_BAR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_SEARCH_PILL
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_SMARTSPACE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.BATTERY_SAVER_WIDGETS
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime
import java.util.concurrent.CopyOnWriteArrayList

object BatterySaverHelper {

    data class Config(
        val enabled: Boolean = false,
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
    )

    @Volatile
    private var powerSave = false
    private var registered = false
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun readConfig(prefs: SharedPreferences): Config = Config(
        enabled = powerSave && prefs.getBoolean(BATTERY_SAVER_ENABLED, false),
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
    )

    fun isBatterySaverKey(key: String?): Boolean = key != null && key.startsWith(BATTERY_SAVER_ENABLED)

    fun register(context: Context, onChange: () -> Unit) {
        listeners.add(onChange)
        if (!registered) {
            registered = true
            val power = context.getSystemService(PowerManager::class.java)
            powerSave = power?.isPowerSaveMode == true
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val now = power?.isPowerSaveMode == true
                    if (now == powerSave) return
                    powerSave = now
                    listeners.forEach { it() }
                }
            }
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    context.registerReceiver(receiver, filter)
                }
                ModuleRuntime.onDispose {
                    runCatching { context.unregisterReceiver(receiver) }
                    listeners.clear()
                    registered = false
                }
            }
        }
        if (powerSave) onChange()
    }

    fun plainColor(tint: Int, alphaScale: Float = 1f): Int {
        val alpha = (PLAIN_ALPHA * alphaScale.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return ColorUtils.setAlphaComponent(tint, alpha)
    }

    fun plainAlpha(alpha: Int): Int = alpha.coerceIn(0, 255) * PLAIN_ALPHA / 255

    fun drawPlainRect(
        canvas: Canvas,
        rect: RectF,
        cornerRadius: Float,
        radii: FloatArray?,
        paint: Paint,
        path: Path,
        tint: Int,
        alphaScale: Float = 1f
    ) {
        val color = plainColor(tint, alphaScale)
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

    private const val PLAIN_ALPHA = 230
}
