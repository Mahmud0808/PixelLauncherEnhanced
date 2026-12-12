package com.drdisagree.pixellauncherenhanced.utils

import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.enums.TilePalette
import com.drdisagree.pixellauncherenhanced.data.model.ScreenStyle
import com.google.android.material.shape.MaterialShapes

object ScreenStyles {

    val HOME_SCREEN = ScreenStyle(
        R.string.fragment_home_screen_title, R.drawable.ic_home_screen,
        TilePalette.PRIMARY, MaterialShapes.COOKIE_9, MaterialShapes.CLOVER_8
    )
    val DOCK = ScreenStyle(
        R.string.fragment_dock_title, R.drawable.ic_dock,
        TilePalette.SECONDARY, MaterialShapes.SLANTED_SQUARE, MaterialShapes.ARCH
    )
    val FOLDERS = ScreenStyle(
        R.string.fragment_folders_title, R.drawable.ic_folder,
        TilePalette.TERTIARY, MaterialShapes.COOKIE_4, MaterialShapes.CLOVER_4
    )
    val WIDGETS = ScreenStyle(
        R.string.fragment_widgets_title, R.drawable.ic_widgets,
        TilePalette.TERTIARY, MaterialShapes.PILL, MaterialShapes.OVAL
    )
    val APP_DRAWER = ScreenStyle(
        R.string.fragment_app_drawer_title, R.drawable.ic_app_drawer,
        TilePalette.SECONDARY, MaterialShapes.SUNNY, MaterialShapes.VERY_SUNNY
    )
    val ICONS = ScreenStyle(
        R.string.fragment_icons_title, R.drawable.ic_icons,
        TilePalette.SECONDARY, MaterialShapes.COOKIE_6, MaterialShapes.FLOWER
    )
    val GESTURES = ScreenStyle(
        R.string.fragment_gestures_title, R.drawable.ic_gestures,
        TilePalette.TERTIARY, MaterialShapes.SOFT_BURST, MaterialShapes.BURST
    )
    val RECENTS = ScreenStyle(
        R.string.fragment_recents_title, R.drawable.ic_recents,
        TilePalette.TERTIARY, MaterialShapes.GEM, MaterialShapes.PENTAGON
    )
    val BACKUP = ScreenStyle(
        R.string.fragment_backup_title, R.drawable.ic_backup_restore,
        TilePalette.NEUTRAL, MaterialShapes.CLOVER_4, MaterialShapes.PUFFY
    )
    val ADVANCED = ScreenStyle(
        R.string.fragment_advanced_title, R.drawable.ic_advanced,
        TilePalette.NEUTRAL, MaterialShapes.PUFFY_DIAMOND, MaterialShapes.SOFT_BOOM
    )
    val ABOUT = ScreenStyle(
        R.string.fragment_about_title, R.drawable.ic_about,
        TilePalette.NEUTRAL, MaterialShapes.PIXEL_CIRCLE, MaterialShapes.COOKIE_12
    )
    val BATTERY_SAVER = ScreenStyle(
        R.string.fragment_battery_saver_title, R.drawable.ic_battery_saver,
        TilePalette.PRIMARY, MaterialShapes.PILL, MaterialShapes.COOKIE_6
    )
}
