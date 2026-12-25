package com.drdisagree.pixellauncherenhanced.xposed.mods

import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_DRAWER_THEMED_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.FORCE_THEMED_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.HOME_THEMED_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LAUNCHER3_PACKAGE
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.reloadIcons
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.MonochromeIconFactory
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.ResourceIds
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callStaticMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getAnyField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getStaticField
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.hasMethod
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setAnyField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class ThemedIcons(context: Context) : ModPack(context) {

    private var forceThemedIcons: Boolean = false
    private var appDrawerThemedIcons: Boolean = false
    private var homeThemedIcons: Boolean = false
    private var taskIconCacheRef: WeakReference<Any>? = null

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            homeThemedIcons = getBoolean(HOME_THEMED_ICONS, false)
            forceThemedIcons = homeThemedIcons && getBoolean(FORCE_THEMED_ICONS, false)
            appDrawerThemedIcons = homeThemedIcons && getBoolean(APP_DRAWER_THEMED_ICONS, false)
        }

        when (key.firstOrNull()) {
            FORCE_THEMED_ICONS -> {
                reloadIcons()
                taskIconCacheRef?.get().callMethodSilently("clearCache")
            }

            APP_DRAWER_THEMED_ICONS -> reloadIcons()

            HOME_THEMED_ICONS -> {
                if (Xprefs.contains(HOME_THEMED_ICONS) && systemThemedIcons() != homeThemedIcons) {
                    setSystemThemedIcons(homeThemedIcons)
                }
                reloadIcons()
            }
        }
    }

    private fun themedIconsUri(path: String) = Uri.parse("content://${mContext.packageName}.grid_control/$path")

    private fun gridProxy(): Any? = runCatching {
        findClass("com.android.launcher3.dagger.LauncherComponentProvider", suppressError = true)
            .callStaticMethod("get", mContext)
            .callMethod("getGridCustomizationsProxy")
    }.getOrNull()

    private fun systemThemedIcons(): Boolean? {
        val uri = themedIconsUri("get_icon_themed")
        val proxy = gridProxy()
        val query = proxy?.javaClass?.methods?.firstOrNull {
            it.name == "query" && it.parameterTypes.size == 5 && it.parameterTypes[0] == Uri::class.java
        }

        return runCatching {
            val cursor = if (proxy != null && query != null) {
                query.invoke(proxy, uri, null, null, null, null) as? Cursor
            } else {
                mContext.contentResolver.query(uri, null, null, null, null)
            }

            cursor?.use { if (it.moveToFirst()) it.getInt(it.getColumnIndexOrThrow("boolean_value")) == 1 else null }
        }.getOrNull()
    }

    private fun setSystemThemedIcons(enabled: Boolean) {
        val uri = themedIconsUri("icon_themed")
        val values = ContentValues().apply { put("boolean_value", enabled) }
        val proxy = gridProxy()
        val update = proxy?.javaClass?.methods
            ?.filter { it.name == "update" && it.parameterTypes.firstOrNull() == Uri::class.java }
            ?.maxByOrNull { it.parameterTypes.size }

        runCatching {
            if (proxy != null && update != null) {
                val args = arrayOfNulls<Any>(update.parameterTypes.size)
                args[0] = uri
                args[1] = values
                update.invoke(proxy, *args)
            } else {
                mContext.contentResolver.update(uri, values, null, null)
            }
        }.onFailure { log(this@ThemedIcons, it) }
    }

    private fun syncThemedIconsPref() {
        val system = systemThemedIcons() ?: return
        if (!Xprefs.contains(HOME_THEMED_ICONS) || Xprefs.getBoolean(HOME_THEMED_ICONS, false) != system) {
            runCatching { Xprefs.edit().putBoolean(HOME_THEMED_ICONS, system).apply() }
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        findClass("com.android.launcher3.model.LoaderTask", suppressError = true)
            .hookMethod("run")
            .suppressError()
            .runAfter { syncThemedIconsPref() }

        try {
            // Only for modified Launcher3
            if (mContext.packageName != LAUNCHER3_PACKAGE) throw Throwable()

            val launcherIconsClass = findClass("com.android.launcher3.icons.LauncherIcons")

            launcherIconsClass
                .hookMethod("getMonochromeDrawable")
                .throwError() // Available only in modified launcher3
                .runAfter { param ->
                    if (param.result == null && forceThemedIcons && !param.args[0].isFolderIcon()) {
                        val mIconBitmapSize = param.thisObject.getField("mIconBitmapSize") as Int

                        param.result = MonochromeIconFactory(mIconBitmapSize, true)
                            .wrap(mContext, param.args[0] as Drawable)
                    }
                }
        } catch (_: Throwable) {
            val baseIconFactoryClass = findClass("com.android.launcher3.icons.BaseIconFactory")

            val monochromeHookInstalled = AtomicBoolean(false)

            baseIconFactoryClass
                .hookConstructor()
                .runAfter { param ->
                    if (!monochromeHookInstalled.compareAndSet(false, true)) return@runAfter

                    val mIconBitmapSize = param.thisObject.getAnyField(
                        "mIconBitmapSize",
                        "iconBitmapSize"
                    ) as Int
                    val monochromeIconFactory = MonochromeIconFactory(mIconBitmapSize, false)

                    AdaptiveIconDrawable::class.java
                        .hookMethod("getMonochrome")
                        .runAfter runAfter2@{ param2 ->
                            if (param2.result == null && forceThemedIcons && !param2.thisObject.isFolderIcon()) {
                                // If it's from com.android.launcher3.icons.IconProvider class and
                                // mentioned methods, monochrome is already included
                                Thread.currentThread().stackTrace.firstOrNull {
                                    it.className.contains("IconProvider") && it.methodName in listOf(
                                        "getIconWithOverrides",
                                        "getIcon"
                                    )
                                }?.let { return@runAfter2 }

                                var monochromeIcon = param2.thisObject
                                    .getExtraFieldSilently("mMonochromeIcon") as? Drawable

                                if (monochromeIcon == null) {
                                    monochromeIcon = monochromeIconFactory.wrap(
                                        mContext,
                                        param2.thisObject as Drawable
                                    )
                                    param2.thisObject.setExtraField("mMonochromeIcon",
                                        monochromeIcon
                                    )
                                }

                                param2.result = monochromeIcon
                            }
                        }
                }
        }

        val bubbleTextViewClass = findClass("com.android.launcher3.BubbleTextView")
        val themesClass = findClass("com.android.launcher3.util.Themes")
        val themeManagerClass = findClass(
            "com.android.launcher3.graphics.ThemeManager",
            suppressError = true
        )
        val themePreferenceClass = findClass(
            "com.android.launcher3.graphics.theme.ThemePreference",
            suppressError = true
        )
        val intArrayClass = findClass(
            "com.android.launcher3.util.IntArray",
            suppressError = true
        )

        bubbleTextViewClass
            .hookMethod("shouldUseTheme")
            .also { if (Build.VERSION.SDK_INT >= 37) it.suppressError() }
            .runAfter { param ->
                if (!appDrawerThemedIcons) {
                    val mDisplay = param.thisObject.getField("mDisplay") as Int
                    if (param.result == true && mDisplay in DRAWER_DISPLAYS) param.result = false
                } else if (param.result == false) {
                    val context = param.thisObject.callMethod("getContext") as Context
                    val mDisplay = param.thisObject.getField("mDisplay") as Int

                    param.result = param.thisObject.canThemeItem(mDisplay, param.thisObject.callMethod("getTag")) &&
                            mDisplay.shouldUseTheme(
                                context,
                                themesClass,
                                themeManagerClass,
                                themePreferenceClass
                            )
                }
            }

        val cacheLookupFlagClass = findClass(
            "com.android.launcher3.icons.cache.CacheLookupFlag",
            suppressError = true
        )

        preloadThemedLayer(cacheLookupFlagClass)

        if (Build.VERSION.SDK_INT >= 37) {
            bubbleTextViewClass
                .hookMethod("getIconCreationFlagsForInfo")
                .runBefore { param ->
                    if (!appDrawerThemedIcons) return@runBefore

                    val context = param.thisObject.callMethod("getContext") as Context
                    val mDisplay = param.thisObject.getField("mDisplay") as Int
                    val mHideBadge = param.thisObject.getField("mHideBadge") as Boolean
                    val mSkipUserBadge = param.thisObject.getField("mSkipUserBadge") as Boolean

                    val itemInfo = param.args.firstOrNull() ?: param.thisObject.callMethod("getTag")
                    val shouldUseTheme = param.thisObject.canThemeItem(mDisplay, itemInfo) && mDisplay.shouldUseTheme(
                        context,
                        themesClass,
                        themeManagerClass,
                        themePreferenceClass
                    )

                    var flags = if (shouldUseTheme) FLAG_THEMED else 0

                    if (mHideBadge || mDisplay == DISPLAY_SEARCH_RESULT_SMALL) {
                        flags = flags or FLAG_NO_BADGE
                    }
                    if (mSkipUserBadge) {
                        flags = flags or FLAG_SKIP_USER_BADGE
                    }

                    param.result = flags
                }

            bubbleTextViewClass
                .hookMethod("verifyHighRes")
                .runBefore { param ->
                    if (!appDrawerThemedIcons) return@runBefore

                    val context = param.thisObject.callMethod("getContext") as Context
                    val mDisplay = param.thisObject.getField("mDisplay") as Int

                    verifyHighResThemeOverride.set(
                        param.thisObject.canThemeItem(mDisplay, param.thisObject.callMethod("getTag")) && mDisplay.shouldUseTheme(
                            context,
                            themesClass,
                            themeManagerClass,
                            themePreferenceClass
                        )
                    )
                }
                .runAfter {
                    verifyHighResThemeOverride.remove()
                }

            cacheLookupFlagClass
                .hookMethod("updateMask")
                .runBefore { param ->
                    if (!appDrawerThemedIcons || param.args[0] != LOOKUP_THEMED) return@runBefore

                    val addMask = verifyHighResThemeOverride.get() ?: return@runBefore
                    verifyHighResThemeOverride.remove()
                    param.args[1] = addMask
                }

            bubbleTextViewClass
                .hookMethod("applyFromWorkspaceItem")
                .parameters("com.android.launcher3.model.data.WorkspaceItemInfo")
                .runAfter { param ->
                    if (!appDrawerThemedIcons) return@runAfter

                    val context = param.thisObject.callMethod("getContext") as Context
                    val mDisplay = param.thisObject.getField("mDisplay") as Int

                    if (param.thisObject.canThemeItem(mDisplay, param.args[0]) && mDisplay.shouldUseTheme(
                            context,
                            themesClass,
                            themeManagerClass,
                            themePreferenceClass
                        )
                    ) {
                        param.thisObject.callMethod("verifyHighRes")
                    }
                }
        }

        bubbleTextViewClass
            .hookMethod("applyIconAndLabel")
            .parameters("com.android.launcher3.model.data.ItemInfoWithIcon")
            .runBefore { param ->
                if (!appDrawerThemedIcons) return@runBefore

                val info = param.args[0]
                val context = param.thisObject.callMethod("getContext") as Context
                val mDisplay = param.thisObject.getField("mDisplay") as Int
                val mHideBadge = param.thisObject.getField("mHideBadge") as Boolean
                val mSkipUserBadge = param.thisObject.getField("mSkipUserBadge") as Boolean
                val shouldUseTheme = param.thisObject.canThemeItem(mDisplay, info) && mDisplay.shouldUseTheme(
                    context,
                    themesClass,
                    themeManagerClass,
                    themePreferenceClass
                )

                var flags = if (shouldUseTheme) FLAG_THEMED else 0

                // Remove badge on icons smaller than 48dp.
                if (mHideBadge || mDisplay == DISPLAY_SEARCH_RESULT_SMALL) {
                    flags = flags or FLAG_NO_BADGE
                }
                if (mSkipUserBadge) {
                    flags = flags or FLAG_SKIP_USER_BADGE
                }

                val hasNewIconWithContextFirst = info.hasMethod(
                    "newIcon",
                    Context::class.java,
                    Int::class.javaPrimitiveType
                )
                val iconDrawable = if (hasNewIconWithContextFirst) {
                    info.callMethod("newIcon", context, flags)
                } else {
                    info.callMethod("newIcon", flags, context)
                }
                val mDotParams = param.thisObject.getField("mDotParams")

                mDotParams.setFieldSilently(
                    "appColor",
                    iconDrawable.callMethodSilently("getIconColor")
                )
                val notificationDotColorAttr = ResourceIds.find(
                    context.resources,
                    "notificationDotColor",
                    "attr",
                    context.packageName
                )
                mDotParams.setAnyField(
                    if (notificationDotColorAttr != 0) {
                        LauncherUtils.getAttrColor(context, notificationDotColorAttr)
                    } else {
                        context.resources.getColor(
                            ResourceIds.find(
                                context.resources,
                                "system_accent3_200",
                                "color",
                                context.packageName
                            ),
                            context.theme
                        )
                    },
                    "dotColor",
                    "mDotColor"
                )

                param.thisObject.callMethod("setIcon", iconDrawable)

                try {
                    param.thisObject.callMethod("applyLabel", info)
                } catch (_: Throwable) { // method is nuked by R8 :)
                    val label = info.getFieldSilently("title") as? CharSequence

                    if (label != null) {
                        param.thisObject.setField("mLastOriginalText", label)
                        param.thisObject.setField("mLastModifiedText", label)

                        val stringMatcher = bubbleTextViewClass.getStaticField("MATCHER")
                        val inputLength = label.length
                        val listOfBreakPoints = intArrayClass!!
                            .getDeclaredConstructor()
                            .newInstance()

                        val mBreakPointsIntArray = if (inputLength > 2 &&
                            TextUtils.indexOf(label, ' ') == -1
                        ) {
                            var prevType =
                                Character.getType(Character.codePointAt(label, 0))
                            var thisType =
                                Character.getType(Character.codePointAt(label, 1))

                            for (i in 1 until inputLength) {
                                val nextType = if (i < inputLength - 1) {
                                    Character.getType(Character.codePointAt(label, i + 1))
                                } else {
                                    0
                                }

                                if (stringMatcher.callMethod(
                                        "isBreak",
                                        thisType,
                                        prevType,
                                        nextType
                                    ) as Boolean
                                ) {
                                    listOfBreakPoints.callMethod("add", i - 1)
                                }

                                prevType = thisType
                                thisType = nextType
                            }

                            listOfBreakPoints
                        } else {
                            val spaceIndices = IntArray(inputLength) { it }
                                .filter { label[it] == ' ' }

                            for (index in spaceIndices) {
                                listOfBreakPoints.callMethod("add", index)
                            }

                            listOfBreakPoints
                        }

                        param.thisObject.setField("mBreakPointsIntArray", mBreakPointsIntArray)
                        param.thisObject.callMethod("setText", label)
                    }

                    if (info.getFieldSilently("contentDescription") != null) {
                        val charSequence = if (info.callMethod("isDisabled") as Boolean) {
                            context.getString(
                                ResourceIds.find(
                                    context.resources,
                                    "disabled_app_label",
                                    "string",
                                    mContext.packageName
                                ),
                                info.getField("contentDescription")
                            )
                        } else {
                            info.getField("contentDescription")
                        }

                        param.thisObject.callMethod("setContentDescription", charSequence)
                    }
                }

                param.result = null
            }

        val taskIconCache = "com.android.quickstep.TaskIconCache"
        val taskIconCallers = listOf(
            $$"$$taskIconCache$TaskBitmapInfoCacheEntry" to "toTaskCacheEntry",
            $$"$$taskIconCache$getIconInBackground$2" to "onBitmapInfoReceived"
        ) + (1..MAX_TASK_ICON_LAMBDA).map { $$"$$taskIconCache$getIcon$$$it" to "invokeSuspend" }

        findClass(taskIconCache, suppressError = true)
            .hookConstructor()
            .suppressError()
            .runAfter { param -> taskIconCacheRef = WeakReference(param.thisObject) }

        taskIconCallers.forEach { (className, methodName) ->
            findClass(className, suppressError = true)
                .hookMethod(methodName)
                .suppressError()
                .runAround(
                    before = { param ->
                        param.setObjectExtra(TASK_ICON_OUTER, inTaskIcon.get())
                        inTaskIcon.set(true)
                    },
                    after = { param ->
                        if (param.getObjectExtra(TASK_ICON_OUTER) == null) inTaskIcon.remove()
                    }
                )
        }

        findClass("com.android.launcher3.icons.BitmapInfo", suppressError = true)
            .hookMethod("newIcon")
            .suppressError()
            .runBefore { param ->
                if (inTaskIcon.get() != true) return@runBefore
                val index = param.args.indexOfFirst { it is Int }
                if (index < 0) return@runBefore

                val themed = runCatching {
                    DISPLAY_WORKSPACE.shouldUseTheme(
                        mContext,
                        themesClass,
                        themeManagerClass,
                        themePreferenceClass
                    )
                }.getOrDefault(false)

                if (themed) param.args[index] = (param.args[index] as Int) or FLAG_THEMED
            }
    }

    private fun preloadThemedLayer(cacheLookupFlagClass: Class<*>?) {
        if (cacheLookupFlagClass == null) return

        val supportsThemedLookup = runCatching {
            cacheLookupFlagClass.getStaticField("DEFAULT_LOOKUP_FLAG").callMethod("updateMask", LOOKUP_THEMED, true)
        }.getOrNull() != null

        if (!supportsThemedLookup) return

        findClass("com.android.launcher3.model.LoaderTask", suppressError = true)
            .hookMethod("getAppInfoIconRequestInfo")
            .suppressError()
            .runAfter { param ->
                if (!appDrawerThemedIcons) return@runAfter

                val request = param.result ?: return@runAfter
                val lookupFlag = request.getFieldSilently("lookupFlag") ?: return@runAfter
                request.setField("lookupFlag", lookupFlag.withThemedLayer())
            }

        findClass("com.android.launcher3.icons.IconCache", suppressError = true)
            .hookMethod("getTitleAndIcon", "getTitleAndIconForApp")
            .suppressError()
            .runBefore { param ->
                if (!appDrawerThemedIcons) return@runBefore

                val index = param.args.indexOfFirst { cacheLookupFlagClass.isInstance(it) }
                if (index < 0) return@runBefore

                param.args[index] = param.args[index]?.withThemedLayer()
            }
    }

    private fun Any.withThemedLayer(): Any {
        val flags = getFieldSilently("flag") as? Int ?: return this
        if (flags and (LOOKUP_LOW_RES or LOOKUP_THEMED) != 0) return this

        return callMethod("updateMask", LOOKUP_THEMED, true) ?: this
    }

    private fun Any?.isFolderIcon(): Boolean = this?.javaClass?.name?.endsWith(".FolderAdaptiveIcon") == true

    private fun Any?.canThemeItem(display: Int, itemInfo: Any?): Boolean {
        if (display !in SEARCH_DISPLAYS) return true
        if (itemInfo.getFieldSilently("itemType") == ITEM_TYPE_APPLICATION) return true

        val target = this?.searchTarget() ?: return false
        val shortcut = target.callMethodSilently("getShortcutInfo")
        if (shortcut != null) return shortcut.callMethodSilently("hasIconResource") == true

        val action = target.callMethodSilently("getSearchAction") ?: return false
        val icon = action.callMethodSilently("getIcon") as? Icon
        if (icon != null) return icon.type == Icon.TYPE_RESOURCE

        val extras = action.callMethodSilently("getExtras") as? Bundle
        return extras?.getString(EXTRA_ICON_CONTENT_URI).isNullOrEmpty()
    }

    private fun Any.searchTarget(): Any? = searchTargetFields.getOrPut(javaClass) {
        Optional.ofNullable(
            generateSequence<Class<*>>(javaClass) { it.superclass }
                .flatMap { it.declaredFields.asSequence() }
                .firstOrNull { it.type.name == SEARCH_TARGET_CLASS }
                ?.apply { isAccessible = true }
        )
    }.orElse(null)?.get(this)

    private fun Int.shouldUseTheme(
        context: Context,
        themesClass: Class<*>?,
        themeManagerClass: Class<*>?,
        themePreferenceClass: Class<*>?
    ) = this in THEMED_DISPLAYS && runCatching {
        themesClass.callStaticMethod("isThemedIconEnabled", context)
    }.getOrElse {
        runCatching {
            themeManagerClass
                .getStaticField("INSTANCE")
                .callMethod("get", context)
                .callMethod("isMonoThemeEnabled")
        }.getOrElse {
            themePreferenceClass.getStaticField("MONO_THEME_VALUE") == themeManagerClass
                .getStaticField("INSTANCE")
                .callMethod("get", context)
                .getField("themePreference")
                .callMethod("getValue")
        }
    } as Boolean

    companion object {
        private const val FLAG_THEMED: Int = 1 shl 0
        private const val FLAG_NO_BADGE: Int = 1 shl 1
        private const val FLAG_SKIP_USER_BADGE: Int = 1 shl 2

        private const val LOOKUP_LOW_RES: Int = 1 shl 0
        private const val LOOKUP_THEMED: Int = 1 shl 3

        private const val ITEM_TYPE_APPLICATION: Int = 0

        private const val DISPLAY_WORKSPACE: Int = 0
        private const val DISPLAY_ALL_APPS: Int = 1
        private const val DISPLAY_FOLDER: Int = 2
        private const val DISPLAY_TASKBAR: Int = 5
        private const val DISPLAY_SEARCH_RESULT: Int = 6
        private const val DISPLAY_SEARCH_RESULT_SMALL: Int = 7
        private const val DISPLAY_PREDICTION_ROW: Int = 8
        private const val DISPLAY_SEARCH_RESULT_APP_ROW: Int = 9

        private val DRAWER_DISPLAYS = setOf(
            DISPLAY_ALL_APPS,
            DISPLAY_PREDICTION_ROW,
            DISPLAY_SEARCH_RESULT_APP_ROW
        )

        private val SEARCH_DISPLAYS = setOf(
            DISPLAY_SEARCH_RESULT,
            DISPLAY_SEARCH_RESULT_SMALL,
            DISPLAY_SEARCH_RESULT_APP_ROW
        )

        private val THEMED_DISPLAYS = setOf(
            DISPLAY_WORKSPACE,
            DISPLAY_ALL_APPS,
            DISPLAY_FOLDER,
            DISPLAY_TASKBAR,
            DISPLAY_SEARCH_RESULT,
            DISPLAY_SEARCH_RESULT_SMALL,
            DISPLAY_PREDICTION_ROW,
            DISPLAY_SEARCH_RESULT_APP_ROW
        )

        private const val SEARCH_TARGET_CLASS = "android.app.search.SearchTarget"
        private const val EXTRA_ICON_CONTENT_URI = "icon_content_uri"
        private val searchTargetFields = ConcurrentHashMap<Class<*>, Optional<Field>>()

        private val verifyHighResThemeOverride = ThreadLocal<Boolean?>()
        private val inTaskIcon = ThreadLocal<Boolean?>()

        private const val TASK_ICON_OUTER = "pleTaskIconOuter"
        private const val MAX_TASK_ICON_LAMBDA = 9
    }
}