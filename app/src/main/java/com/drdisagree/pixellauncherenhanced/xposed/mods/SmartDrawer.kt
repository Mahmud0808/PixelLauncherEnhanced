package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo.CATEGORY_AUDIO
import android.content.pm.ApplicationInfo.CATEGORY_GAME
import android.content.pm.ApplicationInfo.CATEGORY_IMAGE
import android.content.pm.ApplicationInfo.CATEGORY_MAPS
import android.content.pm.ApplicationInfo.CATEGORY_NEWS
import android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY
import android.content.pm.ApplicationInfo.CATEGORY_SOCIAL
import android.content.pm.ApplicationInfo.CATEGORY_UNDEFINED
import android.content.pm.ApplicationInfo.CATEGORY_VIDEO
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.window.OnBackAnimationCallback
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_FOLDERS_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_BOX_ICON_SIZE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_BOX_SIZE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_EXCLUDED_APPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_GROUPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_PINNED_APPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_PINNED_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_RESET_ON_CLOSE
import com.drdisagree.pixellauncherenhanced.data.model.DrawerFolder
import com.drdisagree.pixellauncherenhanced.utils.SmartDrawerStore
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime.modRes
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.liveItems
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getStaticFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.text.Collator
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap

class SmartDrawer(context: Context) : ModPack(context) {

    private data class SmartCategory(
        val id: String,
        val title: String,
        val apps: List<Any>,
        val isHeader: Boolean = false,
        val isRow: Boolean = false,
        val partner: SmartCategory? = null
    ) {
        val components: List<ComponentName?> = apps.map { it.getFieldSilently("componentName") as? ComponentName }
        private val icons: List<Any?> = apps.map { it.getFieldSilently("bitmap") }

        fun sameContent(other: SmartCategory): Boolean =
            id == other.id &&
                isHeader == other.isHeader &&
                isRow == other.isRow &&
                title == other.title &&
                components == other.components &&
                icons.size == other.icons.size &&
                icons.indices.all { icons[it] === other.icons[it] } &&
                samePartner(other.partner)

        private fun samePartner(otherPartner: SmartCategory?): Boolean =
            if (partner == null || otherPartner == null) partner == otherPartner else partner.sameContent(otherPartner)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var enabled = false
    private var resetOnClose = true
    private var boxScale = 1f
    private var boxIconScale = 1f
    private var pinnedEnabled = false
    private var pinnedPackages: Set<String> = emptySet()
    private var customGroups: List<DrawerFolder> = emptyList()
    private var excludedPackages: Set<String> = emptySet()
    private var expandedCategory: String? = null
    private var expandAnimUntilMs = 0L
    private var layoutVersion = 0
    private var appsPerRow = DEFAULT_APPS_PER_ROW
    private val appLists: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())
    private val categoryCache = HashMap<String, Int>()
    private var iconViewType = DEFAULT_ICON_VIEW_TYPE
    private var adapterItemClass: Class<*>? = null
    private val labelOrder = Comparator<Any> { first, second ->
        val left = first.getFieldSilently("title")?.toString().orEmpty()
        val right = second.getFieldSilently("title")?.toString().orEmpty()
        Collator.getInstance().compare(left, right)
    }

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            enabled = getBoolean(SMART_DRAWER_ENABLED, false) && !getBoolean(DRAWER_FOLDERS_ENABLED, false)
            resetOnClose = getBoolean(SMART_DRAWER_RESET_ON_CLOSE, true)
            boxScale = (getSliderInt(SMART_DRAWER_BOX_SIZE, 100) / 100f).coerceIn(0.75f, 1.3f)
            boxIconScale = (getSliderInt(SMART_DRAWER_BOX_ICON_SIZE, 100) / 100f).coerceIn(0.6f, 1f)
            pinnedEnabled = getBoolean(SMART_DRAWER_PINNED_ENABLED, false)
            pinnedPackages = getStringSet(SMART_DRAWER_PINNED_APPS, emptySet()).orEmpty().toSet()
            customGroups = DrawerFolder.parse(getString(SMART_DRAWER_GROUPS, null))
            excludedPackages = SmartDrawerStore.parsePackageSet(getString(SMART_DRAWER_EXCLUDED_APPS, null))
        }
        if (!enabled) expandedCategory = null

        when (key.firstOrNull()) {
            SMART_DRAWER_ENABLED,
            DRAWER_FOLDERS_ENABLED,
            SMART_DRAWER_PINNED_ENABLED,
            SMART_DRAWER_PINNED_APPS,
            SMART_DRAWER_GROUPS,
            SMART_DRAWER_EXCLUDED_APPS -> mainHandler.post { refreshLists() }

            SMART_DRAWER_BOX_SIZE,
            SMART_DRAWER_BOX_ICON_SIZE -> {
                layoutVersion++
                mainHandler.post { refreshLists() }
            }
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        adapterItemClass = findClass(
            "com.android.launcher3.allapps.BaseAllAppsAdapter\$AdapterItem",
            suppressError = true
        )
        hookAppsList()
        hookAdapter()
        hookStateReset()
        hookIconUpdates()
    }

    private val iconRefreshRunnable = Runnable { if (enabled) refreshLists() }

    private fun hookIconUpdates() {
        findClass("com.android.launcher3.BubbleTextView", suppressError = true)
            .hookMethod("reapplyItemInfo")
            .suppressError()
            .runAfter { param ->
                val btv = param.thisObject as? TextView ?: return@runAfter
                @Suppress("UNCHECKED_CAST")
                val miniRef = btv.getExtraFieldSilently(MINI_IMAGE_VIEW) as? WeakReference<ImageView>
                miniRef?.get()?.let { imageView ->
                    val drawable = btv.compoundDrawablesRelative.getOrNull(1)
                        ?: btv.compoundDrawables.getOrNull(1)
                    if (drawable != null) {
                        imageView.setImageDrawable(drawable)
                    }
                }
                if (btv.getExtraFieldSilently(SMART_APP_ICON) == true) styleSmartAppIcon(btv)
            }

        listOf("com.android.launcher3.Launcher", "com.android.launcher3.ModelCallbacks").forEach { className ->
            findClass(className, suppressError = true)
                .hookMethod("bindAppsAdded", "bindItemsUpdated")
                .suppressError()
                .runAfter {
                    if (!enabled) return@runAfter
                    mainHandler.removeCallbacks(iconRefreshRunnable)
                    mainHandler.postDelayed(iconRefreshRunnable, 150L)
                }
        }
    }

    private fun hookAppsList() {
        val listClass = findClass("com.android.launcher3.allapps.AlphabeticalAppsList", suppressError = true) ?: return

        if (listClass.declaredMethods.any { it.name == "addAppsWithSections" }) {
            hookAddAppsWithSections(listClass)
        } else {
            hookUpdateAdapterItems(listClass)
        }
    }

    private fun hookAddAppsWithSections(listClass: Class<*>) {
        listClass
            .hookMethod("addAppsWithSections")
            .capability("Smart drawer")
            .runAfter { param ->
                appLists.add(param.thisObject)
                if (!enabled) return@runAfter
                if (param.thisObject.isSearching()) {
                    stripSmartItems(param.thisObject)
                    return@runAfter
                }

                val start = param.args.firstOrNull { it is Int } as? Int ?: return@runAfter
                val end = param.result as? Int ?: return@runAfter
                val apps = (param.args.firstOrNull { it is List<*> } as? List<*>)?.filterNotNull() ?: return@runAfter
                if (apps.isEmpty()) return@runAfter

                @Suppress("UNCHECKED_CAST")
                val items = param.thisObject.getFieldSilently("mAdapterItems") as? MutableList<Any?> ?: return@runAfter
                if (start !in 0..items.size || end !in start..items.size) return@runAfter

                (items.getOrNull(start)?.getFieldSilently("viewType") as? Int)
                    ?.takeIf { it and SMART_VIEW_TYPE_MASK == 0 }
                    ?.let { iconViewType = it }

                val categories = groupApps(apps)
                if (categories.isEmpty()) return@runAfter

                val expanded = expandedCategory
                if (expanded != null) {
                    val category = categories.firstOrNull { it.id == expanded }
                    if (category != null) {
                        val sub = items.subList(start, end)
                        val byInfo = IdentityHashMap<Any, Any?>()
                        sub.forEach { item ->
                            item?.getFieldSilently("itemInfo")?.let { info -> byInfo[info] = item }
                        }
                        val matched = category.apps.mapNotNull { byInfo[it] }
                        val headerItem = createAdapterItem(
                            SMART_HEADER_VIEW_TYPE,
                            category.copy(isHeader = true)
                        ) ?: return@runAfter
                        sub.clear()
                        sub.add(headerItem)
                        sub.addAll(matched)
                        clearFastScrollerSectionsFrom(param.thisObject, start)
                        param.result = start + 1 + matched.size
                        return@runAfter
                    }
                    expandedCategory = null
                }

                val cardItems = buildCardItems(categories)
                if (cardItems.isEmpty()) return@runAfter

                val sub = items.subList(start, end)
                sub.clear()
                sub.addAll(cardItems)
                clearFastScrollerSectionsFrom(param.thisObject, start)
                param.result = start + cardItems.size
            }
    }

    private fun hookUpdateAdapterItems(listClass: Class<*>) {
        listClass
            .hookMethod("updateAdapterItems")
            .capability("Smart drawer")
            .runAfter { param ->
                appLists.add(param.thisObject)
                if (!enabled) return@runAfter
                if (param.thisObject.isSearching()) {
                    stripSmartItems(param.thisObject)
                    return@runAfter
                }

                @Suppress("UNCHECKED_CAST")
                val apps = (param.thisObject.getFieldSilently("mApps") as? List<*>)?.filterNotNull() ?: return@runAfter
                if (apps.isEmpty()) return@runAfter

                @Suppress("UNCHECKED_CAST")
                val items = param.thisObject.getFieldSilently("mAdapterItems") as? MutableList<Any?> ?: return@runAfter
                val firstAppIndex = items.indexOfFirst { item ->
                    val vt = item?.getFieldSilently("viewType") as? Int ?: 0
                    vt and SMART_VIEW_TYPE_MASK == 0 && item?.getFieldSilently("itemInfo") != null
                }
                if (firstAppIndex < 0) return@runAfter
                (items[firstAppIndex]?.getFieldSilently("viewType") as? Int)?.let { iconViewType = it }

                val categories = groupApps(apps)
                if (categories.isEmpty()) return@runAfter

                val expanded = expandedCategory
                if (expanded != null) {
                    val category = categories.firstOrNull { it.id == expanded }
                    if (category != null) {
                        val tail = items.subList(firstAppIndex, items.size)
                        val byInfo = IdentityHashMap<Any, Any?>()
                        tail.forEach { item ->
                            item?.getFieldSilently("itemInfo")?.let { info -> byInfo[info] = item }
                        }
                        val matched = category.apps.mapNotNull { byInfo[it] }
                        val headerItem = createAdapterItem(
                            SMART_HEADER_VIEW_TYPE,
                            category.copy(isHeader = true)
                        ) ?: return@runAfter
                        tail.clear()
                        tail.add(headerItem)
                        tail.addAll(matched)
                        clearFastScrollerSectionsFrom(param.thisObject, firstAppIndex)
                        return@runAfter
                    }
                    expandedCategory = null
                }

                val cardItems = buildCardItems(categories)
                if (cardItems.isEmpty()) return@runAfter

                val tail = items.subList(firstAppIndex, items.size)
                tail.clear()
                tail.addAll(cardItems)
                clearFastScrollerSectionsFrom(param.thisObject, firstAppIndex)
            }
    }

    private fun hookAdapter() {
        val adapterClass = findClass("com.android.launcher3.allapps.BaseAllAppsAdapter", suppressError = true) ?: return

        adapterClass
            .hookMethod("onCreateViewHolder")
            .capability("Smart drawer")
            .runBefore { param ->
                val viewType = param.args.getOrNull(1) as? Int ?: return@runBefore
                val isCard = viewType == SMART_CARD_VIEW_TYPE
                val isRow = viewType == SMART_ROW_VIEW_TYPE
                val isHeader = viewType == SMART_HEADER_VIEW_TYPE
                if (!isCard && !isRow && !isHeader) return@runBefore

                val parent = param.args[0] as? ViewGroup ?: return@runBefore
                if (parent.javaClass.name.contains("Search", ignoreCase = true)) return@runBefore
                if (param.thisObject.getFieldSilently("mApps")?.isSearching() == true) return@runBefore
                val view = when {
                    isHeader -> createHeaderView(parent)
                    isRow -> createCardView(parent, rowCard = true)
                    else -> createCardPair(parent)
                }
                val holder = runCatching {
                    param.invokeOriginal(param.thisObject, parent, iconViewType)
                        ?.takeIf { it.replaceItemView(view) }
                }.onFailure { log(this, it) }.getOrNull()

                if (holder == null) {
                    param.args[1] = iconViewType
                    return@runBefore
                }
                param.result = holder
            }

        adapterClass
            .hookMethod("onBindViewHolder")
            .capability("Smart drawer")
            .runBefore { param ->
                val itemView = param.args.getOrNull(0)?.getFieldSilently("itemView") as? LinearLayout
                    ?: return@runBefore
                val cardSlots = itemView.getExtraFieldSilently(CARD_SLOTS) as? List<*>
                val cardView = itemView.takeIf { it.getExtraFieldSilently(CARD_TITLE_VIEW) != null }
                val headerView = itemView.takeIf { it.getExtraFieldSilently(HEADER_TITLE_VIEW) != null }
                if (cardSlots == null && cardView == null && headerView == null) return@runBefore

                val position = param.args.getOrNull(1) as? Int ?: return@runBefore
                param.result = null

                val apps = param.thisObject.getFieldSilently("mApps")
                val item = (apps.getFieldSilently("mAdapterItems") as? List<*>)?.getOrNull(position)
                val category = item.getExtraFieldSilently(SMART_CATEGORY) as? SmartCategory ?: return@runBefore
                val activity = param.thisObject.getFieldSilently("mActivityContext") as? Context
                    ?: itemView.context
                val focusListener = param.thisObject.getFieldSilently("mIconFocusListener") as? View.OnFocusChangeListener
                (param.thisObject.getFieldSilently("mAppsPerRow") as? Int)?.takeIf { it > 0 }?.let { appsPerRow = it }

                when {
                    headerView != null -> bindHeaderView(headerView, category)
                    cardSlots != null -> {
                        val slots = cardSlots.filterIsInstance<LinearLayout>()
                        listOf(category.copy(partner = null), category.partner).forEachIndexed { index, slotCategory ->
                            val slot = slots.getOrNull(index) ?: return@forEachIndexed
                            if (slotCategory == null) {
                                slot.visibility = View.INVISIBLE
                            } else {
                                slot.visibility = View.VISIBLE
                                bindCardView(slot, activity, slotCategory, focusListener)
                            }
                        }
                    }
                    cardView != null -> bindCardView(cardView, activity, category, focusListener)
                }
            }

        adapterClass
            .hookMethod("onBindViewHolder")
            .suppressError()
            .runAfter { param ->
                val itemView = param.args.getOrNull(0)?.getFieldSilently("itemView") as? View ?: return@runAfter
                if (itemView.isSmartView()) return@runAfter

                val isExpanding = enabled && expandedCategory != null
                if (isExpanding) {
                    applySubmenuIconScale(itemView, boxIconScale)
                } else if (itemView.getExtraFieldSilently(ORIG_SUBMENU_ICON_SIZE) != null) {
                    applySubmenuIconScale(itemView, 1f)
                }

                if (!isExpanding || SystemClock.uptimeMillis() > expandAnimUntilMs) return@runAfter

                val position = param.args.getOrNull(1) as? Int ?: return@runAfter
                val apps = param.thisObject.getFieldSilently("mApps") ?: return@runAfter
                val item = (apps.getFieldSilently("mAdapterItems") as? List<*>)?.getOrNull(position) ?: return@runAfter
                val viewType = item.getFieldSilently("viewType") as? Int ?: return@runAfter
                if (viewType and SMART_VIEW_TYPE_MASK != 0) return@runAfter

                if (itemView.visibility != View.VISIBLE) return@runAfter
                val rowIndex = (item.getFieldSilently("rowIndex") as? Int ?: 0).coerceIn(0, 4)
                itemView.animate().cancel()
                itemView.alpha = 0f
                itemView.scaleX = 0.92f
                itemView.scaleY = 0.92f
                itemView.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(180L)
                    .setStartDelay(rowIndex * 25L)
                    .start()
            }

        val spanSizerClass = findClass(
            "com.android.launcher3.allapps.AllAppsGridAdapter\$GridSpanSizer",
            suppressError = true
        )
        spanSizerClass
            .hookMethod("getSpanSize")
            .parameters(Int::class.javaPrimitiveType!!)
            .suppressError()
            .runBefore { param ->
                if (!enabled) return@runBefore
                val position = param.args[0] as? Int ?: return@runBefore
                val adapter = param.thisObject.getFieldSilently("this$0") ?: return@runBefore
                val layoutMgr = adapter.getFieldSilently("mGridLayoutMgr")
                val totalSpans = (layoutMgr?.getFieldSilently("mSpanCount") as? Int)
                    ?: (layoutMgr?.callMethodSilently("getSpanCount") as? Int)
                    ?: (adapter.getFieldSilently("mAppsPerRow") as? Int)
                    ?: return@runBefore
                val apps = adapter.getFieldSilently("mApps") ?: return@runBefore
                if (apps.isSearching()) return@runBefore
                val items = apps.getFieldSilently("mAdapterItems") as? List<*> ?: return@runBefore
                val item = items.getOrNull(position) ?: return@runBefore
                if (item.getExtraFieldSilently(SMART_CATEGORY) == null) return@runBefore
                val viewType = item.getFieldSilently("viewType") as? Int ?: return@runBefore

                when (viewType) {
                    SMART_HEADER_VIEW_TYPE -> param.result = totalSpans
                    SMART_ROW_VIEW_TYPE -> param.result = totalSpans
                    SMART_CARD_VIEW_TYPE -> param.result = totalSpans
                }
            }

        adapterItemClass
            .hookMethod("isSameAs")
            .runBefore { param ->
                val mine = param.thisObject.getExtraFieldSilently(SMART_CATEGORY) as? SmartCategory
                val other = param.args.getOrNull(0).getExtraFieldSilently(SMART_CATEGORY) as? SmartCategory
                if (mine == null && other == null) return@runBefore
                param.result = mine != null && other != null &&
                    mine.id == other.id && mine.isHeader == other.isHeader &&
                    mine.partner?.id == other.partner?.id
            }

        adapterItemClass
            .hookMethod("isContentSame")
            .runBefore { param ->
                val mine = param.thisObject.getExtraFieldSilently(SMART_CATEGORY) as? SmartCategory
                val other = param.args.getOrNull(0).getExtraFieldSilently(SMART_CATEGORY) as? SmartCategory
                if (mine == null && other == null) return@runBefore
                param.result = mine != null && other != null && mine.sameContent(other)
            }
    }

    private fun hookStateReset() {
        val stateManagerClass = findClass("com.android.launcher3.statemanager.StateManager", suppressError = true)
        val allAppsState = findClass("com.android.launcher3.LauncherState", suppressError = true)
            ?.getStaticFieldSilently("ALL_APPS")

        stateManagerClass
            .hookMethod("onStateTransitionComplete")
            .suppressError()
            .runAfter { param ->
                if (!enabled || !resetOnClose || expandedCategory == null) return@runAfter
                val targetState = param.args.getOrNull(0)
                if (allAppsState != null && targetState !== allAppsState) {
                    expandedCategory = null
                    refreshLists()
                }
            }

        findClass("com.android.launcher3.allapps.ActivityAllAppsContainerView", suppressError = true)
            .hookMethod("reset")
            .suppressError()
            .runBefore {
                if (!enabled || !resetOnClose || expandedCategory == null) return@runBefore
                expandedCategory = null
                refreshLists()
            }

        val launcherClass = findClass("com.android.launcher3.Launcher", suppressError = true)

        launcherClass
            .hookMethod("getOnBackAnimationCallback")
            .suppressError()
            .runBefore { param ->
                if (enabled && expandedCategory != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    param.result = collapseBackCallback()
                }
            }

        launcherClass
            .hookMethod("onBackPressed")
            .suppressError()
            .runBefore { param ->
                if (enabled && expandedCategory != null) {
                    collapseCategory()
                    param.result = null
                }
            }

        findClass("com.android.launcher3.allapps.ActivityAllAppsContainerView", suppressError = true)
            .hookMethod("shouldContainerScroll")
            .suppressError()
            .runAfter { param ->
                if (!enabled || param.result == true) return@runAfter
                val rv = param.thisObject.callMethodSilently("getActiveRecyclerView") as? View ?: return@runAfter
                if (!rv.canScrollVertically(-1)) {
                    param.result = true
                }
            }
    }

    private fun groupApps(apps: List<Any>): List<SmartCategory> {
        val result = mutableListOf<SmartCategory>()
        val excluded = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        val byPkg = apps.groupBy { (it.getFieldSilently("componentName") as? ComponentName)?.packageName }

        if (pinnedEnabled && pinnedPackages.isNotEmpty()) {
            val pinnedMembers = pinnedPackages
                .flatMap { pkg -> byPkg[pkg].orEmpty() }
                .sortedWith(labelOrder)
                .filter { excluded.add(it) }
            if (pinnedMembers.isNotEmpty()) {
                result.add(
                    SmartCategory(
                        id = "pinned",
                        title = modRes.getString(R.string.smart_drawer_pinned_title),
                        apps = pinnedMembers,
                        isRow = true
                    )
                )
            }
        }

        if (customGroups.isNotEmpty()) {
            customGroups.forEach { folder ->
                val members = folder.apps
                    .flatMap { pkg -> byPkg[pkg].orEmpty() }
                    .filter { excluded.add(it) }
                if (members.isNotEmpty()) {
                    result.add(
                        SmartCategory(
                            id = "folder:${folder.id}",
                            title = folder.title,
                            apps = members
                        )
                    )
                }
            }
        }

        val pm = mContext.packageManager
        val buckets = LinkedHashMap<Int, MutableList<Any>>().apply {
            CATEGORY_ORDER.forEach { put(it, mutableListOf()) }
        }
        apps.forEach { app ->
            if (app in excluded) return@forEach
            val pkg = (app.getFieldSilently("componentName") as? ComponentName)?.packageName
            val cat = if (customGroups.isNotEmpty() && pkg in excludedPackages) {
                CATEGORY_UNDEFINED
            } else {
                resolveCategory(pm, pkg)
            }
            buckets.getOrPut(cat) { mutableListOf() }.add(app)
        }
        buckets.entries.forEach { (cat, list) ->
            if (list.isEmpty()) return@forEach
            val title = categoryTitle(cat)
            val existingIdx = if (customGroups.isNotEmpty()) {
                result.indexOfFirst { !it.isRow && it.title.equals(title, ignoreCase = true) }
            } else -1
            if (existingIdx >= 0) {
                val existing = result[existingIdx]
                result[existingIdx] = existing.copy(apps = existing.apps + list.sortedWith(labelOrder))
            } else {
                result.add(
                    SmartCategory(
                        id = "cat:$cat",
                        title = title,
                        apps = list.sortedWith(labelOrder)
                    )
                )
            }
        }
        return result
    }

    private fun resolveCategory(pm: PackageManager, packageName: String?): Int {
        if (packageName.isNullOrEmpty()) return CATEGORY_UNDEFINED
        return categoryCache.getOrPut(packageName) {
            when (val category = runCatching { pm.getApplicationInfo(packageName, 0).category }.getOrNull()) {
                CATEGORY_AUDIO, CATEGORY_VIDEO, CATEGORY_IMAGE -> CATEGORY_VIDEO
                CATEGORY_GAME, CATEGORY_MAPS, CATEGORY_NEWS, CATEGORY_PRODUCTIVITY, CATEGORY_SOCIAL -> category
                else -> CATEGORY_UNDEFINED
            }
        }
    }

    private fun categoryTitle(category: Int): String = modRes.getString(
        when (category) {
            CATEGORY_GAME -> R.string.smart_drawer_category_games
            CATEGORY_SOCIAL -> R.string.smart_drawer_category_social
            CATEGORY_VIDEO -> R.string.smart_drawer_category_media
            CATEGORY_NEWS -> R.string.smart_drawer_category_news
            CATEGORY_MAPS -> R.string.smart_drawer_category_travel
            CATEGORY_PRODUCTIVITY -> R.string.smart_drawer_category_productivity
            else -> R.string.smart_drawer_category_other
        }
    )

    private fun buildCardItems(categories: List<SmartCategory>): List<Any> {
        val items = mutableListOf<Any>()
        var pending: SmartCategory? = null
        categories.forEach { category ->
            if (category.isRow) {
                createAdapterItem(SMART_ROW_VIEW_TYPE, category)?.let(items::add)
                return@forEach
            }
            val first = pending
            if (first == null) {
                pending = category
            } else {
                createAdapterItem(SMART_CARD_VIEW_TYPE, first.copy(partner = category))?.let(items::add)
                pending = null
            }
        }
        pending?.let { createAdapterItem(SMART_CARD_VIEW_TYPE, it)?.let(items::add) }
        return items
    }

    private fun createCardPair(parent: ViewGroup): LinearLayout {
        val slots = List(2) { createCardView(parent, rowCard = false) }
        return LinearLayout(parent.context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            slots.forEach { card ->
                val margin = (card.layoutParams as? ViewGroup.MarginLayoutParams)?.leftMargin ?: 0
                addView(card, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    setMargins(margin, margin, margin, margin)
                })
            }
            setExtraField(CARD_SLOTS, slots)
        }
    }

    private fun createAdapterItem(viewType: Int, category: SmartCategory): Any? = runCatching {
        adapterItemClass!!.getConstructor(Int::class.javaPrimitiveType).newInstance(viewType).apply {
            setExtraField(SMART_CATEGORY, category)
        }
    }.onFailure { log(this, it) }.getOrNull()

    private fun createHeaderView(parent: ViewGroup): LinearLayout {
        val ctx = parent.context
        val margin = dp(parent, 6)
        val padH = dp(parent, 10)
        val padV = dp(parent, 8)
        val textColor = resolveAttrColor(ctx, android.R.attr.textColorPrimary, Color.WHITE)
        val subColor = resolveAttrColor(ctx, android.R.attr.textColorSecondary, Color.LTGRAY)
        val chipColor = resolveAttrColor(
            ctx,
            ctx.resources.getIdentifier("allappsHeaderProtectionColor", "attr", ctx.packageName),
            Color.argb(48, 255, 255, 255)
        )

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padH, padV, padH, padV)
            layoutParams = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(margin, margin, margin, margin)
            }

            val back = ImageButton(ctx).apply {
                val arrow = ResourcesCompat.getDrawable(modRes, R.drawable.ic_arrow_back, null)?.mutate()
                if (arrow != null) {
                    setImageDrawable(arrow)
                } else {
                    val backId = ctx.resources.getIdentifier("ic_arrow_back", "drawable", ctx.packageName)
                    setImageResource(if (backId != 0) backId else android.R.drawable.ic_menu_revert)
                }
                setColorFilter(textColor)
                background = GradientDrawable().apply {
                    setColor(chipColor)
                    cornerRadius = dp(parent, 20).toFloat()
                }
                setOnClickListener { collapseCategory() }
            }
            addView(back, LinearLayout.LayoutParams(dp(parent, 40), dp(parent, 40)))

            val textContainer = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
            }
            val titleView = TextView(ctx).apply {
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            }
            val countView = TextView(ctx).apply {
                setTextColor(subColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            }
            textContainer.addView(titleView)
            textContainer.addView(countView)
            addView(
                textContainer,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(parent, 8)
                }
            )
            setExtraField(HEADER_TITLE_VIEW, titleView)
            setExtraField(HEADER_COUNT_VIEW, countView)
        }
    }

    private fun bindHeaderView(header: LinearLayout, category: SmartCategory) {
        (header.getExtraFieldSilently(HEADER_TITLE_VIEW) as? TextView)?.text = category.title
        (header.getExtraFieldSilently(HEADER_COUNT_VIEW) as? TextView)?.text =
            modRes.getQuantityString(R.plurals.smart_drawer_app_count, category.apps.size, category.apps.size)
        header.setOnClickListener { collapseCategory() }
        animateIn(header, 0L)
    }

    private fun applyCardBackground(card: LinearLayout) {
        val ctx = card.context
        val baseColor = resolveAttrColor(
            ctx,
            ctx.resources.getIdentifier("allappsHeaderProtectionColor", "attr", ctx.packageName),
            Color.argb(48, 255, 255, 255)
        )
        val windowBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ctx.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
        val bgColor = if (windowBlur) ColorUtils.setAlphaComponent(baseColor, 85) else baseColor
        card.background = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(ctx, CARD_RADIUS_DP).toFloat()
        }
    }

    private fun createCardView(parent: ViewGroup, rowCard: Boolean = false): LinearLayout {
        val ctx = parent.context
        val margin = dp(parent, 6)
        val padding = dp(parent, CARD_PADDING_DP)
        val textColor = resolveAttrColor(ctx, android.R.attr.textColorPrimary, Color.WHITE)

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            applyCardBackground(this)
            clipToOutline = true
            minimumHeight = dp(parent, if (rowCard) 132 else 196)
            layoutParams = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(margin, margin, margin, margin)
            }

            val titleView = TextView(ctx).apply {
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                maxLines = 1
            }
            addView(
                titleView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )

            val previewContainer = LinearLayout(ctx).apply {
                orientation = if (rowCard) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                gravity = if (rowCard) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
                clipChildren = false
                clipToPadding = false
            }
            addView(
                previewContainer,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(parent, 12)
                }
            )
            setExtraField(CARD_TITLE_VIEW, titleView)
            setExtraField(CARD_PREVIEW_VIEW, previewContainer)
        }
    }

    private fun bindCardView(
        card: LinearLayout,
        activityContext: Context,
        category: SmartCategory,
        focusListener: View.OnFocusChangeListener?
    ) {
        val titleView = card.getExtraFieldSilently(CARD_TITLE_VIEW) as? TextView ?: return
        val preview = card.getExtraFieldSilently(CARD_PREVIEW_VIEW) as? LinearLayout ?: return
        val bound = card.getExtraFieldSilently(SMART_CATEGORY) as? SmartCategory
        val version = "$layoutVersion:$appsPerRow"
        if (bound != null && card.getExtraFieldSilently(CARD_LAYOUT_VERSION) == version && bound.sameContent(category)) return

        card.setExtraField(SMART_CATEGORY, category)
        card.setExtraField(CARD_LAYOUT_VERSION, version)
        applyCardBackground(card)
        titleView.text = category.title
        card.contentDescription = category.title
        preview.removeAllViews()

        val apps = category.apps
        val pad = dp(card, Math.round(CARD_PADDING_DP * boxScale).coerceAtLeast(8))
        val gap = dp(card, Math.round(CARD_GAP_DP * boxScale).coerceAtLeast(4))
        val margin = if (boxScale < 1f) {
            dp(card, 6) + Math.round((1f - boxScale) * dp(card, 32))
        } else {
            Math.round(dp(card, 6) / boxScale).coerceAtLeast(dp(card, 3))
        }
        (card.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            if (lp.leftMargin != margin || lp.topMargin != margin) {
                lp.setMargins(margin, margin, margin, margin)
                card.layoutParams = lp
            }
        }
        card.setPadding(pad, pad, pad, pad)
        val screenWidth = card.resources.displayMetrics.widthPixels

        if (category.isRow) {
            titleView.setOnClickListener(null)
            preview.setOnClickListener(null)
            card.setOnClickListener(null)
            card.isClickable = false
            val rowInnerWidth = (screenWidth - dp(card, 24) - margin * 2 - pad * 2)
                .coerceAtLeast(dp(card, 120))
            val columns = appsPerRow.coerceAtLeast(1)
            val maxRowCell = ((rowInnerWidth - gap * (columns - 1)) / columns).coerceAtLeast(dp(card, 24))
            val sampleIconSize = apps.firstOrNull()?.let { resolveAppIconSize(activityContext, card, it) } ?: maxRowCell
            val cell = Math.round(minOf(sampleIconSize, maxRowCell) * boxIconScale)
                .coerceIn(dp(card, 20), maxRowCell)
            val rows = apps.chunked(columns)
            val desiredMinHeight = dp(card, Math.round(132 * boxScale))
            card.minimumHeight = (pad * 2 + dp(card, 20) + dp(card, 12) + cell * rows.size + gap * (rows.size - 1))
                .coerceAtLeast(desiredMinHeight)
            preview.orientation = LinearLayout.VERTICAL
            rows.forEachIndexed { rowIndex, rowApps ->
                val line = LinearLayout(card.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    clipChildren = false
                    clipToPadding = false
                }
                for (i in 0 until columns) {
                    val child = rowApps.getOrNull(i)?.let {
                        createAppIcon(activityContext, line, it, cell, focusListener)
                    } ?: View(card.context)
                    line.addView(child, LinearLayout.LayoutParams(0, cell, 1f))
                }
                preview.addView(
                    line,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cell).apply {
                        if (rowIndex != 0) topMargin = gap
                    }
                )
            }
            if (bound == null) animateIn(card, 0L)
            return
        }

        val expandClick = View.OnClickListener { expandCategory(category.id) }
        titleView.setOnClickListener(expandClick)
        preview.setOnClickListener(expandClick)
        card.setOnClickListener(null)
        card.isClickable = false

        val cardWidth = (screenWidth - dp(card, 24)) / 2 - margin * 2
        val cardInnerWidth = (cardWidth - pad * 2).coerceAtLeast(dp(card, 80))
        val desiredMinHeight = dp(card, Math.round(196 * boxScale))
        val maxCellByWidth = ((cardInnerWidth - gap) / 2).coerceAtLeast(dp(card, 24))
        val maxCellByHeight = ((desiredMinHeight - pad * 2 - dp(card, 32) - gap) / 2).coerceAtLeast(dp(card, 24))
        val maxCell = if (boxScale < 1f) minOf(maxCellByWidth, maxCellByHeight) else maxCellByWidth
        val sampleIconSize = apps.firstOrNull()?.let { resolveAppIconSize(activityContext, card, it) } ?: maxCell
        val cell = Math.round(minOf(sampleIconSize, maxCell) * boxIconScale)
            .coerceIn(dp(card, 20), maxCell)
        val miniGap = Math.round(cell * 0.14f).coerceAtLeast(dp(card, 2))
        val smallSize = ((cell - miniGap) / 2).coerceAtLeast(dp(card, 10))
        card.minimumHeight = (pad * 2 + dp(card, 20) + dp(card, 12) + cell * 2 + gap)
            .coerceAtLeast(desiredMinHeight)
        val stride = cell + gap
        val grid = FrameLayout(card.context).apply {
            clipChildren = false
            clipToPadding = false
            setOnClickListener(expandClick)
        }
        preview.addView(grid, LinearLayout.LayoutParams(cell * 2 + gap, cell * 2 + gap))

        val count = minOf(apps.size, 4)
        for (i in 0 until count) {
            val child: View = if (apps.size > 4 && i == 3) {
                createMiniCluster(card, activityContext, apps.subList(3, minOf(apps.size, 7)), smallSize, miniGap, expandClick)
            } else {
                createAppIcon(activityContext, card, apps[i], cell, focusListener)
                    ?: continue
            }
            val lp = FrameLayout.LayoutParams(cell, cell).apply {
                leftMargin = (i % 2) * stride
                topMargin = (i / 2) * stride
            }
            grid.addView(child, lp)
        }
        card.animate().cancel()
        card.alpha = 1f
        card.translationY = 0f
    }

    private fun createMiniCluster(
        parent: ViewGroup,
        activityContext: Context,
        apps: List<Any>,
        smallSize: Int,
        gap: Int,
        expandClick: View.OnClickListener
    ): View {
        val container = FrameLayout(parent.context).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener(expandClick)
        }
        val gridSize = smallSize * 2 + gap
        val grid = FrameLayout(parent.context)
        container.addView(grid, FrameLayout.LayoutParams(gridSize, gridSize, Gravity.CENTER))

        for (i in 0 until minOf(apps.size, 4)) {
            val icon = createMiniIcon(activityContext, grid, apps[i], smallSize) ?: continue
            val lp = FrameLayout.LayoutParams(smallSize, smallSize).apply {
                leftMargin = (i % 2) * (smallSize + gap)
                topMargin = (i / 2) * (smallSize + gap)
            }
            grid.addView(icon, lp)
        }
        return container
    }

    @SuppressLint("DiscouragedApi")
    private fun createMiniIcon(
        activityContext: Context,
        parent: ViewGroup,
        appInfo: Any,
        size: Int
    ): View? {
        val layoutId = activityContext.resources.getIdentifier("all_apps_icon", "layout", activityContext.packageName)
        if (layoutId == 0) return null
        val btv = runCatching {
            LayoutInflater.from(activityContext).inflate(layoutId, parent, false)
        }.getOrNull() as? TextView ?: return null

        btv.callMethodSilently("reset")
        btv.callMethodSilently("applyFromApplicationInfo", appInfo)
        btv.callMethodSilently("verifyHighRes")
        val drawable = btv.compoundDrawablesRelative.getOrNull(1)
            ?: btv.compoundDrawables.getOrNull(1)
            ?: return null

        return ImageView(parent.context).apply {
            btv.setExtraField(MINI_IMAGE_VIEW, WeakReference(this))
            setImageDrawable(drawable)
            scaleType = ImageView.ScaleType.FIT_CENTER
            isClickable = false
            isLongClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = ViewGroup.LayoutParams(size, size)
        }
    }

    @SuppressLint("DiscouragedApi")
    private fun createAppIcon(
        activityContext: Context,
        parent: ViewGroup,
        appInfo: Any,
        size: Int,
        focusListener: View.OnFocusChangeListener?
    ): View? {
        val layoutId = activityContext.resources.getIdentifier("all_apps_icon", "layout", activityContext.packageName)
        if (layoutId == 0) return null
        val btv = runCatching {
            LayoutInflater.from(activityContext).inflate(layoutId, parent, false)
        }.getOrNull() as? TextView ?: return null

        btv.callMethodSilently("reset")
        btv.callMethodSilently("applyFromApplicationInfo", appInfo)
        btv.callMethodSilently("verifyHighRes")
        btv.setExtraField(SMART_APP_ICON, true)
        styleSmartAppIcon(btv)

        (activityContext.callMethodSilently("getItemOnClickListener") as? View.OnClickListener)?.let {
            btv.setOnClickListener(it)
        }
        (activityContext.callMethodSilently("getAllAppsItemLongClickListener") as? View.OnLongClickListener)?.let {
            btv.setOnLongClickListener(it)
        }
        focusListener?.let { btv.setOnFocusChangeListener(it) }

        val topDrawable = btv.compoundDrawablesRelative.getOrNull(1) ?: btv.compoundDrawables.getOrNull(1)
        val iconSize = topDrawable?.bounds?.width()?.takeIf { it > 0 }
            ?: topDrawable?.intrinsicWidth?.takeIf { it > 0 }
            ?: btv.findFieldInHierarchy("mIconSize")?.takeIf { it > 0 }
            ?: size

        val container = FrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            if (iconSize != size) {
                val scale = size.toFloat() / iconSize.toFloat()
                scaleX = scale
                scaleY = scale
            }
        }
        container.addView(btv, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        return container
    }

    private fun styleSmartAppIcon(btv: TextView) {
        btv.callMethodSilently("setTextVisibility", false)
        btv.callMethodSilently("setCenterVertically", false)
        btv.apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 0f)
            includeFontPadding = false
            compoundDrawablePadding = 0
            gravity = Gravity.CENTER
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(0, 0, 0, 0)
        }
    }

    @SuppressLint("DiscouragedApi")
    private fun resolveAppIconSize(activityContext: Context, parent: ViewGroup, appInfo: Any): Int? {
        val layoutId = activityContext.resources.getIdentifier("all_apps_icon", "layout", activityContext.packageName)
        if (layoutId == 0) return null
        val btv = runCatching {
            LayoutInflater.from(activityContext).inflate(layoutId, parent, false)
        }.getOrNull() ?: return null
        return btv.findFieldInHierarchy("mIconSize")?.takeIf { it > 0 }
    }

    private fun Any.findFieldInHierarchy(name: String): Int? {
        var cls: Class<*>? = javaClass
        while (cls != null) {
            val field = runCatching { cls.getDeclaredField(name) }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                return field.get(this) as? Int
            }
            cls = cls.superclass
        }
        return null
    }

    private fun animateIn(view: View, delay: Long) {
        view.animate().cancel()
        view.alpha = 0f
        view.translationY = dp(view, 8).toFloat()
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(180L)
            .setStartDelay(delay)
            .start()
    }

    private fun expandCategory(categoryId: String) {
        expandAnimUntilMs = SystemClock.uptimeMillis() + EXPAND_ANIM_WINDOW_MS
        expandedCategory = categoryId
        refreshLists()
    }

    private fun collapseCategory() {
        expandedCategory = null
        refreshLists()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun collapseBackCallback(): OnBackAnimationCallback = object : OnBackAnimationCallback {
        override fun onBackInvoked() {
            collapseCategory()
        }
    }

    private fun View.isSmartView(): Boolean =
        getExtraFieldSilently(CARD_TITLE_VIEW) != null ||
            getExtraFieldSilently(HEADER_TITLE_VIEW) != null ||
            getExtraFieldSilently(CARD_SLOTS) != null

    private fun refreshLists() {
        appLists.liveItems().forEach { it.callMethodSilently("onAppsUpdated") }
    }

    private fun Any.isSearching(): Boolean {
        if ((getFieldSilently("mSearchResults") as? List<*>)?.isNotEmpty() == true) return true
        if (callMethodSilently("hasSearchResults") == true) return true
        val allApps = getFieldSilently("mAllApps")
        if (allApps != null) {
            if (allApps.callMethodSilently("isSearching") == true) return true
            if (allApps.callMethodSilently("getSearchResultList") === this) return true
        }
        return false
    }

    private fun stripSmartItems(appsList: Any) {
        @Suppress("UNCHECKED_CAST")
        val items = appsList.getFieldSilently("mAdapterItems") as? MutableList<Any?> ?: return
        items.removeAll { item ->
            item?.getExtraFieldSilently(SMART_CATEGORY) != null
        }
    }

    private fun clearFastScrollerSectionsFrom(appsList: Any, fromIndex: Int) {
        @Suppress("UNCHECKED_CAST")
        val sections = appsList.getFieldSilently("mFastScrollerSections") as? MutableList<Any?> ?: return
        sections.removeAll { section ->
            val pos = section.getFieldSilently("position") as? Int ?: return@removeAll false
            pos >= fromIndex
        }
    }

    private fun Any.replaceItemView(view: View): Boolean {
        val fields = generateSequence<Class<*>>(javaClass) { it.superclass }
            .flatMap { it.declaredFields.asSequence() }
            .filter { !Modifier.isStatic(it.modifiers) && View::class.java.isAssignableFrom(it.type) }
            .onEach { it.isAccessible = true }
            .filter { field -> field.get(this).let { it is View && it !is ViewGroup } }
            .toList()
        if (fields.isEmpty()) return false
        fields.forEach { it.set(this, view) }
        return true
    }

    private fun resolveAttrColor(context: Context, attr: Int, fallback: Int): Int {
        if (attr == 0) return fallback
        val tv = TypedValue()
        if (!context.theme.resolveAttribute(attr, tv, true)) return fallback
        return if (tv.resourceId != 0) context.getColor(tv.resourceId) else tv.data
    }

    private fun dp(view: View, value: Int): Int =
        dp(view.context, value)

    private fun applySubmenuIconScale(view: View, scale: Float) {
        val btv = view as? TextView ?: return
        val iconDrawable = btv.compoundDrawablesRelative.getOrNull(1)
            ?: btv.compoundDrawables.getOrNull(1)
            ?: return
        val orig = (btv.getExtraFieldSilently(ORIG_SUBMENU_ICON_SIZE) as? Int)
            ?: (btv.getFieldSilently("mIconSize") as? Int)
            ?: iconDrawable.bounds.width().takeIf { it > 0 }
            ?: return
        btv.setExtraField(ORIG_SUBMENU_ICON_SIZE, orig)

        val targetSize = Math.round(orig * scale).coerceAtLeast(dp(btv, 24))
        btv.setFieldSilently("mIconSize", targetSize)
        if (iconDrawable.bounds.width() != targetSize || iconDrawable.bounds.height() != targetSize) {
            iconDrawable.setBounds(0, 0, targetSize, targetSize)
            btv.setCompoundDrawablesRelative(null, iconDrawable, null, null)
        }
    }

    private fun dp(context: Context, value: Int): Int =
        Math.round(value * context.resources.displayMetrics.density)

    companion object {
        private const val DEFAULT_ICON_VIEW_TYPE = 1 shl 1
        private const val SMART_CARD_VIEW_TYPE = 1 shl 28
        private const val SMART_HEADER_VIEW_TYPE = 1 shl 27
        private const val SMART_ROW_VIEW_TYPE = 1 shl 26
        private const val SMART_VIEW_TYPE_MASK =
            SMART_CARD_VIEW_TYPE or SMART_HEADER_VIEW_TYPE or SMART_ROW_VIEW_TYPE
        private const val SMART_CATEGORY = "pleSmartCategory"
        private const val HEADER_TITLE_VIEW = "pleSmartHeaderTitle"
        private const val HEADER_COUNT_VIEW = "pleSmartHeaderCount"
        private const val CARD_TITLE_VIEW = "pleSmartCardTitle"
        private const val CARD_PREVIEW_VIEW = "pleSmartCardPreview"
        private const val ORIG_SUBMENU_ICON_SIZE = "pleSmartOrigIconSize"
        private const val MINI_IMAGE_VIEW = "pleSmartMiniImageView"
        private const val SMART_APP_ICON = "pleSmartAppIcon"
        private const val CARD_LAYOUT_VERSION = "pleSmartCardLayoutVersion"
        private const val CARD_SLOTS = "pleSmartCardSlots"
        private const val DEFAULT_APPS_PER_ROW = 4
        private const val EXPAND_ANIM_WINDOW_MS = 450L
        private const val CARD_RADIUS_DP = 28
        private const val CARD_PADDING_DP = 16
        private const val CARD_GAP_DP = 12

        private val CATEGORY_ORDER = intArrayOf(
            CATEGORY_GAME,
            CATEGORY_SOCIAL,
            CATEGORY_VIDEO,
            CATEGORY_PRODUCTIVITY,
            CATEGORY_NEWS,
            CATEGORY_MAPS,
            CATEGORY_UNDEFINED
        )
    }
}
