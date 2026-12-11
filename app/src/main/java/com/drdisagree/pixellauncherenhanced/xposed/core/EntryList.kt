package com.drdisagree.pixellauncherenhanced.xposed.core

import com.drdisagree.pixellauncherenhanced.data.common.Constants.LAUNCHER3_PACKAGE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.PIXEL_LAUNCHER_PACKAGE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SYSTEMUI_PACKAGE
import com.drdisagree.pixellauncherenhanced.xposed.mods.AppDrawerMode
import com.drdisagree.pixellauncherenhanced.xposed.mods.AppDrawerTabs
import com.drdisagree.pixellauncherenhanced.xposed.mods.AppLaunchBlur
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerFolders
import com.drdisagree.pixellauncherenhanced.xposed.mods.SmartDrawer
import com.drdisagree.pixellauncherenhanced.xposed.mods.AppSearchAlias
import com.drdisagree.pixellauncherenhanced.xposed.mods.DisableDock
import com.drdisagree.pixellauncherenhanced.xposed.mods.EndlessPages
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconPacks
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconShapes
import com.drdisagree.pixellauncherenhanced.xposed.mods.AppShortcuts
import com.drdisagree.pixellauncherenhanced.xposed.mods.BlurPanels
import com.drdisagree.pixellauncherenhanced.xposed.mods.RecentsAppLock
import com.drdisagree.pixellauncherenhanced.xposed.mods.RecentsMemInfo
import com.drdisagree.pixellauncherenhanced.xposed.mods.RecentsStyles
import com.drdisagree.pixellauncherenhanced.xposed.mods.WallpaperDim
import com.drdisagree.pixellauncherenhanced.xposed.mods.WidgetResize
import com.drdisagree.pixellauncherenhanced.xposed.mods.ClearAllButton
import com.drdisagree.pixellauncherenhanced.xposed.mods.PageIndicator
import com.drdisagree.pixellauncherenhanced.xposed.mods.DarkStatusbar
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerScrollFade
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerHandle
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerScrollbar
import com.drdisagree.pixellauncherenhanced.xposed.mods.DrawerSearchbar
import com.drdisagree.pixellauncherenhanced.xposed.mods.FreeformMod
import com.drdisagree.pixellauncherenhanced.xposed.mods.GestureMod
import com.drdisagree.pixellauncherenhanced.xposed.mods.GridOptions
import com.drdisagree.pixellauncherenhanced.xposed.mods.HideApps
import com.drdisagree.pixellauncherenhanced.xposed.mods.HideStatusbar
import com.drdisagree.pixellauncherenhanced.xposed.mods.HomePreviewAccess
import com.drdisagree.pixellauncherenhanced.xposed.mods.HotseatMod
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconGlass
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconLabels
import com.drdisagree.pixellauncherenhanced.xposed.mods.IconTextSize
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherSettings
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils
import com.drdisagree.pixellauncherenhanced.xposed.mods.LockLayout
import com.drdisagree.pixellauncherenhanced.xposed.mods.NotificationDots
import com.drdisagree.pixellauncherenhanced.xposed.mods.OpacityModifier
import com.drdisagree.pixellauncherenhanced.xposed.mods.PageTransitions
import com.drdisagree.pixellauncherenhanced.xposed.mods.QuickLaunch
import com.drdisagree.pixellauncherenhanced.xposed.mods.SearchPillAboveDock
import com.drdisagree.pixellauncherenhanced.xposed.mods.ShortcutBadge
import com.drdisagree.pixellauncherenhanced.xposed.mods.SmartSpace
import com.drdisagree.pixellauncherenhanced.xposed.mods.SystemUIBackArrow
import com.drdisagree.pixellauncherenhanced.xposed.mods.SystemUILockscreenNotificationBlur
import com.drdisagree.pixellauncherenhanced.xposed.mods.SystemUILockscreenShortcutBlur
import com.drdisagree.pixellauncherenhanced.xposed.mods.SystemUIUnlockRipple
import com.drdisagree.pixellauncherenhanced.xposed.mods.TaskbarHandle
import com.drdisagree.pixellauncherenhanced.xposed.mods.ThemedIcons
import com.drdisagree.pixellauncherenhanced.xposed.mods.ThemedIconsColor
import com.drdisagree.pixellauncherenhanced.xposed.mods.TopShadow
import com.drdisagree.pixellauncherenhanced.xposed.mods.UnlockHomeAnimation
import com.drdisagree.pixellauncherenhanced.xposed.mods.WallpaperZoom
import com.drdisagree.pixellauncherenhanced.xposed.mods.BroadcastHook

object EntryList {

    private val launcherModPacks: List<Class<out ModPack>> = listOf(
        BroadcastHook::class.java,
        LauncherUtils::class.java,
        HomePreviewAccess::class.java,
        IconLabels::class.java,
        IconGlass::class.java,
        ThemedIcons::class.java,
        ThemedIconsColor::class.java,
        OpacityModifier::class.java,
        BlurPanels::class.java,
        GestureMod::class.java,
        HotseatMod::class.java,
        SearchPillAboveDock::class.java,
        FreeformMod::class.java,
        IconTextSize::class.java,
        SmartSpace::class.java,
        HideStatusbar::class.java,
        TopShadow::class.java,
        LauncherSettings::class.java,
        AppSearchAlias::class.java,
        LockLayout::class.java,
        EndlessPages::class.java,
        PageTransitions::class.java,
        WidgetResize::class.java,
        DrawerSearchbar::class.java,
        DrawerScrollbar::class.java,
        DrawerHandle::class.java,
        DrawerScrollFade::class.java,
        ClearAllButton::class.java,
        RecentsMemInfo::class.java,
        RecentsStyles::class.java,
        RecentsAppLock::class.java,
        GridOptions::class.java,
        HideApps::class.java,
        ShortcutBadge::class.java,
        NotificationDots::class.java,
        WallpaperZoom::class.java,
        AppLaunchBlur::class.java,
        UnlockHomeAnimation::class.java,
        QuickLaunch::class.java,
        TaskbarHandle::class.java,
        DarkStatusbar::class.java,
        PageIndicator::class.java,
        WallpaperDim::class.java,
        AppShortcuts::class.java,
        AppDrawerMode::class.java,
        AppDrawerTabs::class.java,
        DrawerFolders::class.java,
        SmartDrawer::class.java,
        DisableDock::class.java,
        IconPacks::class.java,
        IconShapes::class.java,
    )

    fun getEntries(packageName: String): ArrayList<Class<out ModPack>> {
        val modPacks = ArrayList<Class<out ModPack>>()

        when (packageName) {
            PIXEL_LAUNCHER_PACKAGE,
            LAUNCHER3_PACKAGE -> {
                modPacks.addAll(launcherModPacks)
            }

            SYSTEMUI_PACKAGE -> {
                modPacks.add(SystemUIBackArrow::class.java)
                modPacks.add(SystemUILockscreenNotificationBlur::class.java)
                modPacks.add(SystemUILockscreenShortcutBlur::class.java)
                modPacks.add(SystemUIUnlockRipple::class.java)
            }
        }

        return modPacks
    }
}
