package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.view.View
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently

class SystemUIBackArrow(context: Context) : ModPack(context) {

    override fun updatePrefs(vararg key: String) {}

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        findClass("com.android.systemui.navigationbar.gestural.BackPanel", suppressError = true)
            .hookMethod("onDraw")
            .parameters(Canvas::class.java)
            .suppressError()
            .runBefore { param ->
                val view = param.thisObject as? View ?: return@runBefore
                val isLight = (view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_NO
                if (!isLight) return@runBefore

                val ctx = view.context
                val (bgRes, arrowRes) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    android.R.color.system_primary_container_light to android.R.color.system_on_primary_container_light
                } else {
                    android.R.color.system_accent1_100 to android.R.color.system_accent1_900
                }

                val bgColor = runCatching { ctx.getColor(bgRes) }.getOrNull()
                val arrowColor = runCatching { ctx.getColor(arrowRes) }.getOrNull()

                if (bgColor != null) {
                    (param.thisObject.getFieldSilently("arrowBackgroundPaint") as? Paint)?.let { paint ->
                        paint.color = ColorUtils.setAlphaComponent(bgColor, paint.alpha)
                    }
                }
                if (arrowColor != null) {
                    (param.thisObject.getFieldSilently("arrowPaint") as? Paint)?.let { paint ->
                        paint.color = ColorUtils.setAlphaComponent(arrowColor, paint.alpha)
                    }
                }
            }
    }
}
