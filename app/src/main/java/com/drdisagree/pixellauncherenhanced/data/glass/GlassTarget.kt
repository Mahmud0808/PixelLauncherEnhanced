package com.drdisagree.pixellauncherenhanced.data.glass

import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_POPUP_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_POPUP_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_POPUP_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_SEARCH_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_SEARCH_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_SEARCH_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FOLDER_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FOLDER_BACKGROUND_BLUR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FOLDER_BACKGROUND_OPACITY
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_BACKGROUND_BLUR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_BACKGROUND_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LOCKSCREEN_NOTIF_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LOCKSCREEN_NOTIF_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LOCKSCREEN_NOTIF_BLUR_TINT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LOCKSCREEN_SHORTCUT_BACKGROUND
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LOCKSCREEN_SHORTCUT_BLUR_RADIUS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LOCKSCREEN_SHORTCUT_BLUR_TINT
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

enum class GlassTarget(
    val id: String,
    val styleKey: String,
    val blurKey: String,
    val tintKey: String
) {
    ICONS("icon", ICON_BACKGROUND, ICON_BACKGROUND_BLUR, ICON_BACKGROUND_TINT),
    FOLDERS("folder", FOLDER_BACKGROUND, FOLDER_BACKGROUND_BLUR, FOLDER_BACKGROUND_OPACITY),
    DOCK("dock", DOCK_BACKGROUND, DOCK_BLUR_RADIUS, DOCK_BLUR_TINT),
    SEARCH_BAR("searchbar", SEARCH_BAR_BACKGROUND, SEARCH_BAR_BLUR_RADIUS, SEARCH_BAR_BLUR_TINT),
    SEARCH_PILL("searchpill", SEARCH_PILL_BACKGROUND, SEARCH_PILL_BLUR_RADIUS, SEARCH_PILL_BLUR_TINT),
    WIDGETS("widget", WIDGET_BACKGROUND, WIDGET_BLUR_RADIUS, WIDGET_BLUR_TINT),
    DRAWER_SEARCH("drawersearch", DRAWER_SEARCH_BACKGROUND, DRAWER_SEARCH_BLUR_RADIUS, DRAWER_SEARCH_BLUR_TINT),
    SMARTSPACE("smartspace", SMARTSPACE_BACKGROUND, SMARTSPACE_BLUR_RADIUS, SMARTSPACE_BLUR_TINT),
    APP_POPUP("apppopup", APP_POPUP_BACKGROUND, APP_POPUP_BLUR_RADIUS, APP_POPUP_BLUR_TINT),
    OPTIONS_POPUP("optionspopup", OPTIONS_POPUP_BACKGROUND, OPTIONS_POPUP_BLUR_RADIUS, OPTIONS_POPUP_BLUR_TINT),
    LOCKSCREEN_SHORTCUT("lockscreenshortcut", LOCKSCREEN_SHORTCUT_BACKGROUND, LOCKSCREEN_SHORTCUT_BLUR_RADIUS, LOCKSCREEN_SHORTCUT_BLUR_TINT),
    LOCKSCREEN_NOTIFICATION("lockscreennotif", LOCKSCREEN_NOTIF_BACKGROUND, LOCKSCREEN_NOTIF_BLUR_RADIUS, LOCKSCREEN_NOTIF_BLUR_TINT);

    val refractionKey = "xposed_${id}glassrefraction"
    val depthKey = "xposed_${id}glassdepth"
    val dispersionKey = "xposed_${id}glassdispersion"
    val vibrancyKey = "xposed_${id}glassvibrancy"
    val rimKey = "xposed_${id}glassrim"
    val shadowKey = "xposed_${id}glassshadow"
    val outlineWidthKey = "xposed_${id}glassoutlinewidth"
    val outlineOpacityKey = "xposed_${id}glassoutlineopacity"
    val outlineColorKey = "xposed_${id}glassoutlinecolor"

    val liquidKeys = listOf(refractionKey, depthKey, dispersionKey, rimKey, shadowKey)
    val frostedKeys = listOf(outlineWidthKey, outlineOpacityKey, outlineColorKey)
    val styleKeys = liquidKeys + vibrancyKey + frostedKeys

    fun readStyle(readSlider: (String, Int) -> Int, readInt: (String, Int) -> Int) = GlassStyle(
        refraction = readSlider(refractionKey, GlassStyle.DEFAULT_REFRACTION) / 100f,
        depth = readSlider(depthKey, GlassStyle.DEFAULT_DEPTH) / 100f,
        dispersion = readSlider(dispersionKey, GlassStyle.DEFAULT_DISPERSION) / 100f,
        vibrancy = readSlider(vibrancyKey, GlassStyle.DEFAULT_VIBRANCY) / 100f,
        rim = readSlider(rimKey, GlassStyle.DEFAULT_RIM) / 100f,
        shadow = readSlider(shadowKey, GlassStyle.DEFAULT_SHADOW) / 100f,
        outlineWidth = readSlider(outlineWidthKey, GlassStyle.DEFAULT_OUTLINE_WIDTH).toFloat(),
        outlineOpacity = readSlider(outlineOpacityKey, GlassStyle.DEFAULT_OUTLINE_OPACITY) / 100f,
        outlineColor = readInt(outlineColorKey, GlassStyle.DEFAULT_OUTLINE_COLOR)
    )

    companion object {
        fun forId(id: String?) = entries.firstOrNull { it.id == id }

        fun forStyleKey(key: String?) = entries.firstOrNull { key in it.styleKeys }
    }
}
