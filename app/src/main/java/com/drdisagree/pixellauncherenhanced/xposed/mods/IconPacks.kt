package com.drdisagree.pixellauncherenhanced.xposed.mods

import java.util.function.Predicate
import com.drdisagree.pixellauncherenhanced.xposed.utils.DebugRecorder
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.app.Activity
import android.os.Process
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.content.pm.PackageItemInfo
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import com.drdisagree.pixellauncherenhanced.data.common.Constants.HOME_THEMED_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_FOLLOW_HOME_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_OVERRIDES
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_OVERRIDES_HOME
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_THEMED_OVERRIDES
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_THEMED_OVERRIDES_HOME
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LABEL_OVERRIDES
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_PACKS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_PACKS_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_PACK_APPLIED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_PACK_APPLY
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_PACK_MASK
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ICON_REFRESH_ON_THEME
import com.drdisagree.pixellauncherenhanced.data.common.Constants.PINNED_SHORTCUTS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.PINNED_SHORTCUTS_REQUEST
import com.drdisagree.pixellauncherenhanced.data.common.Constants.THEMED_ICON_PACKS
import com.drdisagree.pixellauncherenhanced.data.enums.IconSlot
import com.drdisagree.pixellauncherenhanced.data.iconpack.IconPackManager
import android.graphics.BitmapFactory
import com.drdisagree.pixellauncherenhanced.data.prefs.PrefsBridge
import com.drdisagree.pixellauncherenhanced.data.iconpack.CustomIconStore
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.data.iconpack.PackAdaptiveIconDrawable
import com.drdisagree.pixellauncherenhanced.data.iconpack.PackIconDrawable
import com.drdisagree.pixellauncherenhanced.data.iconpack.ThemedPackIconDrawable
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.restartLauncher
import com.drdisagree.pixellauncherenhanced.xposed.hook.MethodHookHelper
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethod
import com.drdisagree.pixellauncherenhanced.xposed.hook.createInstance
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callStaticMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.hasMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap

class IconPacks(context: Context) : ModPack(context) {

    private var config = IconPackManager.Config()
    private var pendingApply = 0L
    private var refreshOnTheme = false
    private var themedMode = false
    private var smartDrawerFollowHome = false
    private var signature = ""
    private val customIcons = ConcurrentHashMap<String, Bitmap>()
    private val storedIcons = ConcurrentHashMap<String, Pair<String, Bitmap>>()
    private val customHashes = ConcurrentHashMap<String, Int>()
    private var packageStamps: Map<String, String> = emptyMap()
    private var itemStamps: Map<String, String> = emptyMap()
    private val homeBitmaps = ConcurrentHashMap<String, Any>()
    private val iconSources = ConcurrentHashMap<String, MutableSet<String>>()
    private var launcherModelRef: WeakReference<Any>? = null
    private var modelCallbacksRef: WeakReference<Any>? = null
    private var drawerRef: WeakReference<Any>? = null
    private var savedScroll: Map<Any, ScrollAnchor>? = null
    private var restoreScrollUntil = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val taskComponent = ThreadLocal<ComponentName?>()
    private val exportingShortcuts = ThreadLocal<Boolean>()
    private var bgDataModelRef: WeakReference<Any>? = null
    private val skippedWrap = ThreadLocal<Any?>()
    private val fullDrawableBitmap = ThreadLocal<Bitmap?>()
    private val badgingDepth = ThreadLocal<Int>()
    private val badgingFactory = ThreadLocal<Any?>()
    private val badgingFill = ThreadLocal<Float>()
    private val shadowMatrix = Matrix()

    private fun loadCustomIcon(prefKey: String, value: String): Bitmap? {
        if (!CustomIconStore.isStamp(value)) return IconPackManager.decodeBitmap(value)
        storedIcons[prefKey]?.takeIf { it.first == value }?.let { return it.second }
        val bitmap = runCatching {
            mContext.contentResolver.openInputStream(PrefsBridge.customIconUri(prefKey))?.use { BitmapFactory.decodeStream(it) }
        }.onFailure { log(this, it) }.getOrNull() ?: return null
        storedIcons[prefKey] = value to bitmap
        return bitmap
    }

    override fun updatePrefs(vararg key: String) {
        if (key.firstOrNull() == PINNED_SHORTCUTS_REQUEST) {
            Thread { exportPinnedShortcuts() }.start()
            return
        }
        if (key.firstOrNull() == PINNED_SHORTCUTS) return

        val changedKey = key.firstOrNull()
        val previousStamps = itemStamps

        Xprefs.apply {
            pendingApply = getLong(ICON_PACK_APPLY, 0L).takeIf { it != getLong(ICON_PACK_APPLIED, 0L) } ?: 0L
            refreshOnTheme = getBoolean(ICON_REFRESH_ON_THEME, false)
            themedMode = getBoolean(HOME_THEMED_ICONS, false)
            smartDrawerFollowHome = getBoolean(SMART_DRAWER_ENABLED, false) &&
                getBoolean(SMART_DRAWER_FOLLOW_HOME_ICONS, false)
            val labels = IconPackManager.parseOverrides(getString(LABEL_OVERRIDES, null))

            customIcons.clear()
            customHashes.clear()
            homeBitmaps.clear()

            if (!getBoolean(ICON_PACKS_ENABLED, false)) {
                config = IconPackManager.Config(labels = labels)
                signature = ""
                packageStamps = emptyMap()
                itemStamps = computeItemStamps()
                if (changedKey == ICON_PACKS_ENABLED || changedKey == SMART_DRAWER_FOLLOW_HOME_ICONS) applyIcons()
                else if (changedKey == LABEL_OVERRIDES) refreshEdited(previousStamps, itemStamps)
                return
            }

            config = IconPackManager.Config(
                iconPacks = IconPackManager.parseList(getString(ICON_PACKS, null)),
                themedIconPacks = IconPackManager.parseList(getString(THEMED_ICON_PACKS, null)),
                maskUnsupported = getBoolean(ICON_PACK_MASK, false),
                overrides = IconPackManager.parseOverrides(getString(ICON_OVERRIDES, null)),
                homeOverrides = IconPackManager.parseOverrides(getString(ICON_OVERRIDES_HOME, null)),
                themedOverrides = IconPackManager.parseOverrides(getString(ICON_THEMED_OVERRIDES, null)),
                homeThemedOverrides = IconPackManager.parseOverrides(getString(ICON_THEMED_OVERRIDES_HOME, null)),
                labels = labels
            )

            IconSlot.entries.forEach { slot ->
                config.overridesFor(slot)
                    .filterValues { it == IconPackManager.OVERRIDE_CUSTOM }
                    .keys
                    .forEach { component ->
                        val customKey = slot.customKey(component)
                        val prefKey = IconPackManager.customIconKey(customKey)
                        val encoded = getString(prefKey, null) ?: return@forEach
                        loadCustomIcon(prefKey, encoded)?.let {
                            customIcons[customKey] = it
                            customHashes[customKey] = encoded.hashCode()
                        }
                    }
            }
        }

        signature = IconPackManager.signature(config, themedMode)
        packageStamps = IconPackManager.packageStamps(config, customHashes, listOf(IconSlot.DRAWER, IconSlot.THEMED))
        itemStamps = computeItemStamps()

        when {
            changedKey == ICON_PACKS_ENABLED || changedKey == ICON_PACK_APPLY -> applyIcons()
            changedKey != null && isPerAppKey(changedKey) -> refreshEdited(previousStamps, itemStamps)
        }
    }

    private fun isPerAppKey(key: String) =
        key == LABEL_OVERRIDES || IconPackManager.isCustomIconKey(key) || IconSlot.entries.any { it.prefKey == key }

    private fun computeItemStamps(): Map<String, String> {
        val stamps = HashMap<String, StringBuilder>()

        IconSlot.entries.forEach { slot ->
            config.overridesFor(slot).forEach { (component, value) ->
                stamps.getOrPut(component) { StringBuilder() }
                    .append(slot.name).append('=').append(value).append(':')
                    .append(customHashes[slot.customKey(component)] ?: 0).append(';')
            }
        }
        config.labels.forEach { (component, label) ->
            stamps.getOrPut(component) { StringBuilder() }.append("label=").append(label)
        }

        return stamps.mapValues { it.value.toString() }
    }

    private fun refreshEdited(previous: Map<String, String>, current: Map<String, String>) {
        val changed = (previous.keys + current.keys).filter { previous[it] != current[it] }
        if (changed.isEmpty()) return

        val components = changed.mapNotNull { ComponentName.unflattenFromString(it) }
        val shortcutPackages = components.filter { IconPackManager.isShortcut(it) }.map { it.packageName }.toSet()
        val shortcutChanged = shortcutPackages.isNotEmpty()
        val packages = components.filterNot { IconPackManager.isShortcut(it) }.map { it.packageName }.toSet()

        mainHandler.post {
            val model = launcherModelRef?.get()

            when {
                model == null && modelCallbacksRef?.get() == null -> restartLauncher(mContext)
                shortcutChanged && model != null -> {
                    userProfiles().forEach { user ->
                        shortcutPackages.forEach { LauncherUtils.removeCachedIcons(it, user) }
                    }
                    if (model.hasMethod("forceReload", String::class.java)) {
                        model.callMethodSilently("forceReload", "pleEdit")
                    } else {
                        model.callMethodSilently("forceReload")
                    }
                }

                else -> refreshApps(packages)
            }
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        DebugRecorder.registerCapture("modelCallbacksRef") { launcherModelRef?.get() == null }

        registerPackReceiver()

        findClass("com.android.launcher3.Launcher")
            .hookMethod("onCreate", "onConfigurationChanged")
            .suppressError()
            .runAfter { param -> (param.thisObject as? Activity)?.let { checkThemeChange(it) } }

        findClass("com.android.launcher3.LauncherModel", suppressError = true)
            .hookMethod("enqueueModelUpdateTask")
            .suppressError()
            .runBefore { param -> launcherModelRef = WeakReference(param.thisObject) }

        findClass("com.android.launcher3.allapps.ActivityAllAppsContainerView", suppressError = true)
            .hookConstructor()
            .suppressError()
            .runAfter { param -> drawerRef = WeakReference(param.thisObject) }

        findClass("com.android.launcher3.allapps.AlphabeticalAppsList", suppressError = true)
            .hookMethod("onAppsUpdated")
            .suppressError()
            .runAfter { if (savedScroll != null) restoreDrawerScroll() }

        listOf("com.android.launcher3.ModelCallbacks", "com.android.launcher3.Launcher").forEach { className ->
            findClass(className, suppressError = true)
                .hookMethod("bindItemsUpdated", "bindWorkspaceItemsChanged")
                .suppressError()
                .runAfter {
                    if (SystemClock.uptimeMillis() <= restoreScrollUntil) mainHandler.post { refreshFolderPreviews() }
                }
        }

        findClass("com.android.launcher3.model.ModelLauncherCallbacks", suppressError = true)
            .hookConstructor()
            .suppressError()
            .runAfter { param -> modelCallbacksRef = WeakReference(param.thisObject) }

        findClass("com.android.launcher3.model.LoaderTask", suppressError = true)
            .hookMethod("run")
            .suppressError()
            .runAfter { param ->
                param.thisObject.getFieldSilently("mBgDataModel")?.let { bgDataModelRef = WeakReference(it) }
                exportPinnedShortcuts()
                val token = pendingApply.takeIf { it != 0L } ?: return@runAfter
                pendingApply = 0L
                runCatching { Xprefs.edit().putLong(ICON_PACK_APPLIED, token).apply() }
            }

        findClass("com.android.launcher3.model.LoaderCursor", suppressError = true)
            .hookMethod("checkAndAddItem")
            .suppressError()
            .runBefore { param -> applyLegacyShortcutOverride(param.args[0]) }

        findClass("com.android.launcher3.icons.IconCache", suppressError = true)
            .hookMethod("applyCacheEntry")
            .suppressError()
            .runAfter { param ->
                if (config.labels.isEmpty()) return@runAfter
                val info = param.args.getOrNull(1) ?: return@runAfter
                applyLabelOverride(info, info.callMethodSilently("getTargetComponent") as? ComponentName)
            }

        findClass("com.android.launcher3.model.data.WorkspaceItemInfo", suppressError = true)
            .hookMethod("updateFromDeepShortcutInfo")
            .suppressError()
            .runAfter { param ->
                if (config.labels.isEmpty()) return@runAfter
                val shortcut = param.args.getOrNull(0) as? ShortcutInfo ?: return@runAfter
                applyLabelOverride(param.thisObject, IconPackManager.shortcutComponent(shortcut.`package`, shortcut.id))
            }

        findClass("com.android.launcher3.model.data.ItemInfoWithIcon", suppressError = true)
            ?.declaredMethods
            ?.filter { it.name == "newIcon" }
            ?.forEach { method ->
                MethodHookHelper(method)
                    .runAround(before = { param ->
                        val home = homeBitmapFor(param.thisObject) ?: return@runAround
                        param.setObjectExtra(HOME_ORIGINAL_BITMAP, param.thisObject.getFieldSilently("bitmap"))
                        param.thisObject.setField("bitmap", home)
                    }, after = { param ->
                        val original = param.getObjectExtra(HOME_ORIGINAL_BITMAP) ?: return@runAround
                        param.thisObject.setField("bitmap", original)
                    })
            }

        LauncherApps::class.java
            .hookMethod("getShortcutIconDrawable")
            .suppressError()
            .runAfter { param ->
                if (exportingShortcuts.get() == true || !config.isActive) return@runAfter
                val shortcut = param.args.getOrNull(0) as? ShortcutInfo ?: return@runAfter
                val component = IconPackManager.shortcutComponent(shortcut.`package`, shortcut.id)
                val key = component.flattenToString()
                val home = config.hasHomeOverride(key)
                if (!home && key !in config.overrides) return@runAfter

                val density = param.args.getOrNull(1) as? Int ?: mContext.resources.configuration.densityDpi
                val original = param.result as? Drawable
                param.result = (if (home) homeIcon(component, original, density) else replaceIcon(component, original, density))
                    ?: return@runAfter
            }

        val iconProviderClass = findClass("com.android.launcher3.icons.IconProvider", suppressError = true) ?: return

        iconProviderClass
            .hookMethod("getIcon")
            .suppressError()
            .runAfter { param ->
                if (!config.isActive) return@runAfter

                if (param.result is PackIconDrawable) return@runAfter

                val component = componentOf(param.args.getOrNull(0)) ?: return@runAfter
                val density = param.args.lastOrNull() as? Int ?: mContext.resources.configuration.densityDpi
                val original = param.result as? Drawable

                param.result = replaceIcon(component, original, density) ?: return@runAfter
            }

        iconProviderClass
            .hookMethod("updateSystemState")
            .suppressError()
            .runAfter { param ->
                if (!config.isActive) return@runAfter

                when (val state = param.thisObject.getFieldSilently("mSystemState")) {
                    is String -> param.thisObject.setField("mSystemState", "$state $signature")
                    null -> Unit
                    else -> state.callMethodSilently("withAdditionalValues", arrayOf(signature))
                        ?.let { param.thisObject.setField("mSystemState", it) }
                }
            }

        iconProviderClass
            .hookMethod("getStateForApp")
            .suppressError()
            .runAfter { param ->
                val packageName = (param.args.getOrNull(0) as? ApplicationInfo)?.packageName ?: return@runAfter
                val stamp = packageStamps[packageName] ?: return@runAfter
                param.result.callMethodSilently("withAdditionalValues", arrayOf(stamp))?.let { param.result = it }
            }

        iconProviderClass
            .hookMethod("getSystemStateForPackage")
            .suppressError()
            .runAfter { param ->
                val packageName = param.args.getOrNull(1) as? String ?: return@runAfter
                val stamp = packageStamps[packageName] ?: return@runAfter
                (param.result as? String)?.let { param.result = "$it $stamp" }
            }

        iconProviderClass
            .hookMethod("getSystemIconState")
            .suppressError()
            .runAfter { param ->
                if (!config.isActive) return@runAfter
                (param.result as? String)?.takeIf { !it.endsWith(signature) }
                    ?.let { param.result = "$it $signature" }
            }

        findClass("com.android.launcher3.icons.BaseIconFactory", suppressError = true)
            .hookMethod("createBadgedIconBitmap")
            .suppressError()
            .runBefore { param ->
                if (param.args.getOrNull(0).isPackIcon()) {
                    badgingDepth.set((badgingDepth.get() ?: 0) + 1)
                    badgingFactory.set(param.thisObject)
                    badgingFill.remove()
                }

                val combined = param.args.getOrNull(0) as? ThemedPackIconDrawable
                if (combined != null) {
                    val method = param.method as Method
                    fun create(drawable: Drawable): Any? = method.invoke(
                        param.thisObject,
                        *param.args.copyOf().also { it[0] = drawable }
                    )

                    val normal = create(combined.regular) ?: return@runBefore
                    create(combined.themed)?.let { copyThemedLayers(it, normal) }
                    param.result = normal
                    return@runBefore
                }

                if (param.args.getOrNull(0) !is PackIconDrawable) return@runBefore

                val options = param.args.getOrNull(1) ?: return@runBefore
                val fields = OPTION_FIELDS.filter { options.javaClass.hasField(it) }
                val previous = fields.associateWith { options.getFieldSilently(it) }
                fields.forEach { field -> options.setField(field, false) }
                skippedWrap.set(options to previous)
            }
            .runAfter { param ->
                if (param.args.getOrNull(0).isPackIcon()) {
                    val depth = (badgingDepth.get() ?: 1) - 1
                    if (depth > 0) {
                        badgingDepth.set(depth)
                    } else {
                        badgingDepth.remove()
                        badgingFactory.remove()
                        badgingFill.remove()
                    }
                }

                @Suppress("UNCHECKED_CAST")
                (skippedWrap.get() as? Pair<Any, Map<String, Any?>>)?.let { (options, previous) ->
                    previous.forEach { (field, value) ->
                        if (options.javaClass.hasField(field)) options.setField(field, value)
                    }
                }
                skippedWrap.remove()
            }

        findClass("com.android.launcher3.icons.ShadowGenerator", suppressError = true)
            .hookMethod("addPathShadow")
            .suppressError()
            .runBefore { param ->
                val fill = badgingFill.get()?.takeIf { it != 1f } ?: return@runBefore
                val path = param.args.getOrNull(0) as? Path ?: return@runBefore
                val bounds = RectF().also { path.computeBounds(it, true) }
                shadowMatrix.setScale(fill, fill, bounds.centerX(), bounds.centerY())
                param.args[0] = Path(path).apply { transform(shadowMatrix) }
            }

        findClass("com.android.launcher3.icons.BaseIconFactory", suppressError = true)
            .hookMethod("normalizeAndWrapToAdaptiveIcon")
            .suppressError()
            .runBefore { param ->
                if (param.args.getOrNull(0) is PackIconDrawable) param.args[1] = false
            }

        findClass("com.android.launcher3.icons.BaseIconFactory", suppressError = true)
            .hookMethod("wrapToAdaptiveIcon")
            .suppressError()
            .runBefore { param ->
                if (param.args.getOrNull(1) != null) return@runBefore
                param.result = transparentAdaptiveIcon(param.args.getOrNull(0) as? Drawable) ?: return@runBefore
            }

        val itemInfoWithIconClass = findClass("com.android.launcher3.model.data.ItemInfoWithIcon", suppressError = true)

        listOf("com.android.launcher3.graphics.IconLoader", "com.android.launcher3.Utilities").forEach { className ->
            findClass(className, suppressError = true)
                .hookMethod("getFullDrawable")
                .suppressError()
                .runBefore { param ->
                    val bitmap = param.args.firstNotNullOfOrNull { arg ->
                        if (arg == null || itemInfoWithIconClass?.isInstance(arg) == false) return@firstNotNullOfOrNull null
                        arg.getFieldSilently("bitmap").getFieldSilently("icon") as? Bitmap
                    }
                    fullDrawableBitmap.set(bitmap)
                }
                .runAfter { fullDrawableBitmap.remove() }
        }

        findClass("com.android.launcher3.views.FloatingIconView", suppressError = true)
            .hookMethod("setIcon")
            .suppressError()
            .runBefore { param ->
                val icon = param.args.getOrNull(0) as? AdaptiveIconDrawable ?: return@runBefore
                if (!icon.isPackAdaptiveIcon()) return@runBefore
                if (param.thisObject.getFieldSilently("mIsOpening") != false) return@runBefore

                param.args[0] = PackAdaptiveIconDrawable(
                    ColorDrawable(Color.TRANSPARENT),
                    ColorDrawable(Color.TRANSPARENT)
                ).apply { setBounds(0, 0, 1, 1) }
            }

        findClass("com.android.quickstep.TaskIconCache", suppressError = true)
            .hookMethod("getBitmapInfo", "getCacheEntry", "getBitmapInfoCacheEntry")
            .suppressError()
            .runBefore { param ->
                val task = param.args.firstOrNull { it?.javaClass?.name?.endsWith(".Task") == true } ?: return@runBefore
                taskComponent.set(task.getFieldSilently("key").callMethodSilently("getComponent") as? ComponentName)
            }
            .runAfter { param ->
                if (param.args.any { it?.javaClass?.name?.endsWith(".Task") == true }) taskComponent.remove()
            }

        findClass("com.android.quickstep.TaskIconCache", suppressError = true)
            .hookMethod("getIcon")
            .suppressError()
            .runBefore { param ->
                if (param.args.firstOrNull() !is ActivityManager.TaskDescription) return@runBefore

                val component = taskComponent.get() ?: return@runBefore
                if (config.isActive && isCovered(component)) param.result = null
            }
    }

    private fun registerPackReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val packageName = intent.data?.schemeSpecificPart ?: return
                if (intent.action != Intent.ACTION_PACKAGE_REPLACED &&
                    intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                ) return
                if (packageName !in usedPackPackages()) return

                IconPackManager.invalidate(packageName)

                if (intent.action == Intent.ACTION_PACKAGE_ADDED) {
                    refreshAllApps()
                } else {
                    if (intent.action == Intent.ACTION_PACKAGE_REMOVED) forgetPack(packageName)
                    val affected = iconSources.remove(packageName)
                    if (affected.isNullOrEmpty()) refreshAllApps() else refreshApps(affected)
                }
            }
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                mContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                mContext.registerReceiver(receiver, filter)
            }
        }
    }

    private fun userProfiles(): List<UserHandle> = runCatching {
        mContext.getSystemService(UserManager::class.java).userProfiles
    }.getOrNull() ?: listOf(Process.myUserHandle())

    private fun refreshApps(appPackages: Collection<String>) {
        if (appPackages.isEmpty()) return

        val model = launcherModelRef?.get()
        val target = modelCallbacksRef?.get()
            ?: model?.takeIf { it.javaClass.methods.any { method -> method.name == "onPackageChanged" } }
            ?: model?.callMethodSilently("newModelCallbacks")
            ?: return
        val launcherApps = mContext.getSystemService(LauncherApps::class.java)
        val users = runCatching {
            mContext.getSystemService(UserManager::class.java).userProfiles
        }.getOrNull() ?: listOf(Process.myUserHandle())
        val wanted = appPackages.toSet()
        val batched = target.javaClass.methods.any { it.name == "onPackagesAvailable" && it.parameterTypes.size == 3 }

        saveDrawerScroll()
        mainHandler.postDelayed({ refreshFolderPreviews() }, FOLDER_REFRESH_DELAY_MS)

        users.forEach { user ->
            val packages = runCatching {
                launcherApps.getActivityList(null, user)
                    .map { it.componentName.packageName }
                    .filter { it in wanted }
                    .distinct()
            }.getOrDefault(emptyList())
            if (packages.isEmpty()) return@forEach

            if (batched) {
                target.callMethodSilently("onPackagesAvailable", packages.toTypedArray(), user, true)
            } else {
                packages.forEach { target.callMethodSilently("onPackageChanged", it, user) }
            }
        }
    }

    private fun saveDrawerScroll() {
        val container = drawerRef?.get() ?: return
        val anchors = IdentityHashMap<Any, ScrollAnchor>()

        (container.getFieldSilently("mAH") as? List<*>)?.forEach { holder ->
            val recyclerView = holder.getFieldSilently("mRecyclerView") as? ViewGroup ?: return@forEach
            val layoutManager = recyclerView.callMethodSilently("getLayoutManager")
            val position = layoutManager.callMethodSilently("findFirstVisibleItemPosition") as? Int ?: -1
            val anchorView = (layoutManager.callMethodSilently("findViewByPosition", position) as? View)
                ?: recyclerView.getChildAt(0)

            anchors[recyclerView] = ScrollAnchor(
                position = position,
                offset = (anchorView?.top ?: recyclerView.paddingTop) - recyclerView.paddingTop,
                state = recyclerView.callMethodSilently("onSaveInstanceState") as? Parcelable
            )
        }

        savedScroll = anchors
        restoreScrollUntil = SystemClock.uptimeMillis() + SCROLL_RESTORE_WINDOW_MS
    }

    private fun restoreDrawerScroll() {
        if (SystemClock.uptimeMillis() > restoreScrollUntil) {
            savedScroll = null
            return
        }

        savedScroll?.forEach { (recyclerView, anchor) ->
            val layoutManager = recyclerView.callMethodSilently("getLayoutManager")
            val itemCount = layoutManager.callMethodSilently("getItemCount") as? Int ?: 0

            if (anchor.position >= 0 && itemCount > 0 && layoutManager.hasField("mPendingScrollPosition")) {
                layoutManager.setField("mPendingScrollPosition", anchor.position.coerceAtMost(itemCount - 1))
                layoutManager.setField("mPendingScrollPositionOffset", anchor.offset)
                if (layoutManager.hasField("mPendingSavedState")) layoutManager.setField("mPendingSavedState", null)
                (recyclerView as? View)?.requestLayout()
            } else if (anchor.state != null) {
                recyclerView.callMethodSilently("onRestoreInstanceState", anchor.state)
            }
        }
    }

    private fun refreshFolderPreviews() {
        val root = (drawerRef?.get() as? View)?.rootView ?: return
        val pending = ArrayDeque<View>().apply { add(root) }

        while (pending.isNotEmpty()) {
            val view = pending.removeFirst()

            if (view.javaClass.name.endsWith(".folder.FolderIcon")) {
                runCatching { view.callMethod("updatePreviewItems", false) }
                    .recoverCatching { view.callMethod("updatePreviewItems", Predicate<Any?> { true }) }
                view.invalidate()
                continue
            }

            if (view is ViewGroup) {
                for (i in 0 until view.childCount) pending.add(view.getChildAt(i))
            }
        }
    }

    private fun Any?.hasField(name: String): Boolean {
        var type: Class<*>? = this?.javaClass
        while (type != null) {
            if (type.declaredFields.any { it.name == name }) return true
            type = type.superclass
        }
        return false
    }

    private class ScrollAnchor(val position: Int, val offset: Int, val state: Parcelable?)

    private fun refreshAllApps() {
        val launcherApps = mContext.getSystemService(LauncherApps::class.java)
        val packages = runCatching {
            mContext.getSystemService(UserManager::class.java).userProfiles.flatMap { user ->
                launcherApps.getActivityList(null, user).map { it.componentName.packageName }
            }
        }.getOrDefault(emptyList())

        refreshApps(packages)
    }

    private fun recordSource(packPackage: String?, appPackage: String) {
        if (packPackage == null) return
        iconSources.getOrPut(packPackage) { ConcurrentHashMap.newKeySet() }.add(appPackage)
    }

    private fun forgetPack(packageName: String) {
        val overrides = IconPackManager.withoutMissingPacks(config.overrides) { it != packageName }
        val iconPacks = config.iconPacks - packageName
        val themedPacks = config.themedIconPacks - packageName

        config = config.copy(iconPacks = iconPacks, themedIconPacks = themedPacks, overrides = overrides)

        runCatching {
            Xprefs.edit()
                .putString(ICON_PACKS, IconPackManager.serializeList(iconPacks))
                .putString(THEMED_ICON_PACKS, IconPackManager.serializeList(themedPacks))
                .putString(ICON_OVERRIDES, IconPackManager.serializeOverrides(overrides))
                .commit()
        }
    }

    private fun usedPackPackages(): Set<String> {
        if (!config.isActive) return emptySet()

        val overridePacks = IconSlot.entries.flatMap { slot ->
            config.overridesFor(slot).values.mapNotNull { IconPackManager.overridePackage(it) }
        }

        return (config.iconPacks + config.themedIconPacks + overridePacks).toSet()
    }

    private fun checkThemeChange(activity: Activity) {
        val key = themeKey(activity)
        val prefs = mContext.getSharedPreferences(THEME_PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getString(THEME_KEY, null)
        if (previous == key) return

        prefs.edit().putString(THEME_KEY, key).commit()
        if (previous == null || !refreshOnTheme) return
        mainHandler.post {
            IconPackManager.clearCache()
            refreshAllApps()
        }
    }

    private fun themeKey(context: Context): String {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val colors = THEME_COLORS.joinToString(",") { runCatching { context.getColor(it) }.getOrDefault(0).toString() }
        return "$night|$colors"
    }

    private fun applyIcons() {
        IconPackManager.clearCache()
        runCatching { mContext.deleteDatabase(ICON_CACHE_DB) }
        restartLauncher(mContext)
    }

    private fun replaceIcon(component: ComponentName, original: Drawable?, density: Int): Drawable? {
        val key = component.flattenToString()
        val resolved = runCatching {
            IconPackManager.resolve(
                context = mContext,
                component = component,
                config = config,
                density = density,
                customIcon = { customIcons[it] },
                original = { original?.constantState?.newDrawable()?.mutate() ?: original }
            )
        }.getOrNull()

        resolved?.packageName?.let { recordSource(it, component.packageName) }
        val regular = resolved?.drawable

        return composeIcon(
            component = component,
            regular = regular,
            hasIconOverride = key in config.overrides,
            themedValue = config.themedOverrides[key],
            themedCustom = customIcons[IconSlot.THEMED.customKey(key)],
            original = original,
            density = density
        )
    }

    private fun composeIcon(
        component: ComponentName,
        regular: Drawable?,
        hasIconOverride: Boolean,
        themedValue: String?,
        themedCustom: Bitmap?,
        original: Drawable?,
        density: Int
    ): Drawable? {
        if (themedValue != null) {
            if (themedValue == IconPackManager.OVERRIDE_NONE) {
                return regular ?: original?.let { IconPackManager.withoutMonochrome(it) }
            }

            val base = regular ?: original ?: return null
            val monochrome = runCatching {
                IconPackManager.themedMonochrome(mContext, component, themedValue, config, density, original, themedCustom)
            }.getOrNull() ?: return regular

            return ThemedPackIconDrawable(base, IconPackManager.withMonochrome(base, monochrome))
        }

        if (themedMode && !hasIconOverride && original != null) {
            themedPackIcon(component, original, density)?.let { themed ->
                return regular?.let { ThemedPackIconDrawable(it, themed) } ?: themed
            }

            if (hasStockMonochrome(original)) {
                return regular?.let { ThemedPackIconDrawable(it, original) }
            }
        }

        return regular
    }

    private fun homeBitmapFor(info: Any?): Any? {
        if (config.homeOverrides.isEmpty() && config.homeThemedOverrides.isEmpty()) return null
        if (info.getFieldSilently("itemType") != ITEM_TYPE_APPLICATION) return null

        val container = info.getFieldSilently("container") as? Int ?: return null
        if (container < 0 && container !in HOME_CONTAINERS && !smartDrawerFollowHome) return null

        val component = info.callMethodSilently("getTargetComponent") as? ComponentName ?: return null
        val key = component.flattenToString()
        if (!config.hasHomeOverride(key)) return null

        homeBitmaps[key]?.let { return it }
        return buildHomeBitmap(component)?.also { homeBitmaps[key] = it }
    }

    private fun buildHomeBitmap(component: ComponentName): Any? {
        val density = mContext.resources.configuration.densityDpi
        val original = runCatching { mContext.packageManager.getActivityIcon(component) }.getOrNull()
        val drawable = homeIcon(component, original, density) ?: return null
        return createBitmapInfo(drawable)
    }

    private fun homeIcon(component: ComponentName, original: Drawable?, density: Int): Drawable? {
        val key = component.flattenToString()
        val homeValue = config.homeOverrides[key]

        val regular = runCatching {
            when (homeValue) {
                null -> IconPackManager.resolve(mContext, component, config, density, { customIcons[it] }) {
                    original?.constantState?.newDrawable()?.mutate() ?: original
                }?.drawable

                IconPackManager.OVERRIDE_ORIGINAL -> null
                else -> IconPackManager.resolveValue(mContext, homeValue, density, customIcons[IconSlot.HOME.customKey(key)])?.drawable
            }
        }.getOrNull()

        val homeThemed = config.homeThemedOverrides[key]
        val themedSlot = if (homeThemed != null) IconSlot.THEMED_HOME else IconSlot.THEMED
        return composeIcon(
            component = component,
            regular = regular,
            hasIconOverride = (homeValue ?: config.overrides[key]) != null,
            themedValue = homeThemed ?: config.themedOverrides[key],
            themedCustom = customIcons[themedSlot.customKey(key)],
            original = original,
            density = density
        ) ?: regular ?: original
    }

    private fun applyLabelOverride(info: Any?, component: ComponentName?) {
        if (info == null || component == null) return
        val label = config.labels[component.flattenToString()] ?: return

        if (info.getExtraFieldSilently(ORIGINAL_TITLE) == null) {
            info.setExtraField(ORIGINAL_TITLE, info.getFieldSilently("title"))
        }
        info.setField("title", label)
        info.setFieldSilently("appTitle", label)
        info.setFieldSilently("contentDescription", label)
    }

    private fun exportPinnedShortcuts() {
        val launcherApps = mContext.getSystemService(LauncherApps::class.java) ?: return
        if (!runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)) return

        val users = runCatching {
            mContext.getSystemService(UserManager::class.java).userProfiles
        }.getOrNull() ?: listOf(Process.myUserHandle())
        val query = LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
        val size = (mContext.resources.displayMetrics.density * SHORTCUT_PREVIEW_DP).toInt()

        exportingShortcuts.set(true)
        val shortcuts = try {
            users.flatMap { user ->
                runCatching { launcherApps.getShortcuts(query, user) }.getOrNull().orEmpty()
            }.map { shortcut ->
                val icon = runCatching {
                    launcherApps.getShortcutIconDrawable(shortcut, mContext.resources.configuration.densityDpi)
                }.getOrNull()?.let { drawable ->
                    IconPackManager.encodeBitmap(IconPackManager.renderShortcutIcon(drawable, size))
                }
                IconPackManager.PinnedShortcut(
                    packageName = shortcut.`package`,
                    id = shortcut.id,
                    label = (shortcut.shortLabel ?: shortcut.longLabel ?: shortcut.id).toString(),
                    icon = icon
                )
            }.plus(legacyShortcuts(size)).distinctBy { it.component }.sortedBy { it.label.lowercase() }
        } finally {
            exportingShortcuts.remove()
        }

        val serialized = IconPackManager.serializeShortcuts(shortcuts)
        if (Xprefs.getString(PINNED_SHORTCUTS, null) == serialized) return
        runCatching { Xprefs.edit().putString(PINNED_SHORTCUTS, serialized).apply() }
    }

    private fun legacyShortcuts(size: Int): List<IconPackManager.PinnedShortcut> {
        val model = bgDataModelRef?.get() ?: return emptyList()
        val itemsIdMap = model.getFieldSilently("itemsIdMap")
        val items = itemsIdMap as? SparseArray<*>
            ?: itemsIdMap.getFieldSilently("itemsIdMap") as? SparseArray<*>
            ?: return emptyList()

        val infos = synchronized(model) { (0 until items.size()).mapNotNull { items.valueAt(it) } }

        return infos.mapNotNull { info ->
            val (packageName, id) = legacyShortcutKey(info) ?: return@mapNotNull null
            val bitmap = (info.getExtraFieldSilently(ORIGINAL_LEGACY_ICON)
                ?: info.getFieldSilently("bitmap").getFieldSilently("icon")) as? Bitmap
            val title = (info.getExtraFieldSilently(ORIGINAL_TITLE) ?: info.getFieldSilently("title")) as? CharSequence

            IconPackManager.PinnedShortcut(
                packageName = packageName,
                id = id,
                label = title?.toString().orEmpty().ifEmpty { packageName },
                icon = bitmap?.let { IconPackManager.encodeBitmap(Bitmap.createScaledBitmap(it, size, size, true)) }
            )
        }
    }

    private fun legacyShortcutKey(info: Any?): Pair<String, String>? {
        if (info.getFieldSilently("itemType") != ITEM_TYPE_SHORTCUT) return null

        val intent = info.getFieldSilently("intent") as? Intent ?: return null
        val packageName = intent.`package` ?: intent.component?.packageName ?: return null

        return packageName to IconPackManager.legacyShortcutId(intent.toUri(0))
    }

    private fun applyLegacyShortcutOverride(info: Any?) {
        val (packageName, id) = legacyShortcutKey(info) ?: return
        val component = IconPackManager.shortcutComponent(packageName, id)
        applyLabelOverride(info, component)
        if (!config.isActive || component.flattenToString() !in config.overrides) return

        val originalBitmap = info.getFieldSilently("bitmap").getFieldSilently("icon") as? Bitmap
        val original = originalBitmap?.let { BitmapDrawable(mContext.resources, it) }
        val density = mContext.resources.configuration.densityDpi
        val replaced = replaceIcon(component, original, density) ?: return
        val bitmapInfo = createBitmapInfo(replaced) ?: return

        info.setExtraField(ORIGINAL_LEGACY_ICON, originalBitmap)
        info.setField("bitmap", bitmapInfo)
    }

    private fun createBitmapInfo(drawable: Drawable): Any? {
        val factory = findClass($$"com.android.launcher3.icons.LauncherIcons$Companion", suppressError = true)
            .callStaticMethodSilently("obtain", mContext)
            ?: findClass("com.android.launcher3.icons.LauncherIcons", suppressError = true)
                .callStaticMethodSilently("obtain", mContext)
            ?: return null

        return try {
            val options = findClass($$"com.android.launcher3.icons.BaseIconFactory$IconOptions", suppressError = true)
                .createInstance()
            runCatching {
                if (options != null) {
                    factory.callMethod("createBadgedIconBitmap", drawable, options)
                } else {
                    factory.callMethod("createBadgedIconBitmap", drawable)
                }
            }.getOrNull()
        } finally {
            if (factory.hasMethod("recycle")) factory.callMethodSilently("recycle") else factory.callMethodSilently("close")
        }
    }

    private fun transparentAdaptiveIcon(drawable: Drawable?): AdaptiveIconDrawable? {
        val regular = when (drawable) {
            is PackIconDrawable -> drawable
            is ThemedPackIconDrawable -> drawable.regular
            else -> return null
        }
        if (regular is AdaptiveIconDrawable) {
            return (drawable as? ThemedPackIconDrawable)?.themed as? AdaptiveIconDrawable ?: regular
        }

        val background = ColorDrawable(Color.TRANSPARENT)
        val source = fullDrawableBitmap.get()?.let { BitmapDrawable(mContext.resources, it) } ?: regular
        val extraInset = AdaptiveIconDrawable.getExtraInsetFraction()
        val factory = badgingFactory.get()
        val inset = if (factory != null) {
            val fill = packFill(factory, source)
            badgingFill.set(fill)
            (1f - fill / (1f + 2 * extraInset)) / 2f
        } else {
            extraInset
        }
        val foreground = InsetDrawable(source, inset)
        val monochrome = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ((drawable as? ThemedPackIconDrawable)?.themed as? AdaptiveIconDrawable)?.monochrome
        } else {
            null
        }

        return if (monochrome != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PackAdaptiveIconDrawable(background, foreground, monochrome)
        } else {
            PackAdaptiveIconDrawable(background, foreground)
        }.apply { setBounds(0, 0, 1, 1) }
    }

    private fun packFill(factory: Any, icon: Drawable): Float {
        val normalizer = factory.callMethodSilently("getNormalizer") ?: return 1f
        val shape = PackAdaptiveIconDrawable(ColorDrawable(Color.TRANSPARENT), ColorDrawable(Color.TRANSPARENT))
        val bounds = Rect(icon.bounds)
        val adaptive = normalizer.callMethodSilently("getScale", shape, null, null, null) as? Float
        val legacy = normalizer.callMethodSilently("getScale", icon, null, null, null) as? Float
        icon.bounds = bounds
        if (adaptive == null || legacy == null || adaptive <= 0f || legacy <= 0f) return 1f
        return (legacy / adaptive).coerceIn(MIN_PACK_FILL, MAX_PACK_FILL)
    }

    private fun Any?.isPackIcon(): Boolean = this is PackIconDrawable || this is ThemedPackIconDrawable

    private fun AdaptiveIconDrawable.isPackAdaptiveIcon(): Boolean {
        return (background as? ColorDrawable)?.color == Color.TRANSPARENT && foreground is InsetDrawable
    }

    private fun hasStockMonochrome(icon: Drawable): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || icon !is AdaptiveIconDrawable) return false
        val monochrome = icon.monochrome ?: return false
        return icon.getExtraFieldSilently("mMonochromeIcon") !== monochrome
    }

    private fun themedPackIcon(component: ComponentName, original: Drawable, density: Int): Drawable? {
        if (config.themedIconPacks.isEmpty()) return null

        val themed = runCatching {
            IconPackManager.withThemedIcon(mContext, component, original, config, density)
        }.getOrNull() ?: return null

        config.themedIconPacks.firstOrNull { pkg ->
            IconPackManager.pack(mContext, pkg)?.covers(component) == true
        }?.let { recordSource(it, component.packageName) }
        return themed
    }

    private fun isCovered(component: ComponentName): Boolean {
        val override = config.overrides[component.flattenToString()]
        if (override != null) return override != IconPackManager.OVERRIDE_ORIGINAL
        if (config.maskUnsupported && config.iconPacks.isNotEmpty()) return true

        return config.iconPacks.any { pkg -> IconPackManager.pack(mContext, pkg)?.covers(component) == true }
    }

    private fun copyThemedLayers(from: Any, to: Any) {
        var type: Class<*>? = from.javaClass
        while (type != null && type != Any::class.java) {
            type.declaredFields
                .filter { !Modifier.isStatic(it.modifiers) && THEMED_FIELD.containsMatchIn(it.name) }
                .forEach { field ->
                    runCatching {
                        field.isAccessible = true
                        field.get(from)?.let { field.set(to, it) }
                    }
                }
            type = type.superclass
        }
    }

    private fun Class<*>.hasField(name: String): Boolean {
        var type: Class<*>? = this
        while (type != null) {
            if (type.declaredFields.any { it.name == name }) return true
            type = type.superclass
        }
        return false
    }

    companion object {
        private const val ICON_CACHE_DB = "app_icons.db"
        private const val THEME_PREFS = "ple_icon_theme"
        private const val THEME_KEY = "theme"
        private val THEME_COLORS = intArrayOf(
            android.R.color.system_accent1_500,
            android.R.color.system_accent2_500,
            android.R.color.system_accent3_500,
            android.R.color.system_neutral1_500,
            android.R.color.system_neutral2_500
        )
        private const val MIN_PACK_FILL = 0.5f
        private const val MAX_PACK_FILL = 1.25f
        private const val SCROLL_RESTORE_WINDOW_MS = 4_000L
        private const val FOLDER_REFRESH_DELAY_MS = 1_500L
        private const val SHORTCUT_PREVIEW_DP = 60
        private const val ITEM_TYPE_SHORTCUT = 1
        private const val ITEM_TYPE_APPLICATION = 0
        private val HOME_CONTAINERS = setOf(-100, -101, -103)
        private const val HOME_ORIGINAL_BITMAP = "pleHomeOriginalBitmap"
        private const val ORIGINAL_TITLE = "pleOriginalTitle"
        private const val ORIGINAL_LEGACY_ICON = "pleOriginalLegacyIcon"
        private val THEMED_FIELD = Regex("mono|whiteshadow|themed", RegexOption.IGNORE_CASE)
        private val OPTION_FIELDS = listOf("wrapNonAdaptiveIcon", "isFullBleed", "drawFullBleed", "addShadows", "mAddShadows")
    }

    private fun componentOf(info: Any?): ComponentName? {
        return when (info) {
            is LauncherActivityInfo -> info.componentName
            is ActivityInfo -> ComponentName(info.packageName, info.name)
            is PackageItemInfo -> info.name?.let { ComponentName(info.packageName, it) }
            else -> null
        }
    }
}
