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
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_ENABLED
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime.modRes
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.log
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getStaticFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import java.lang.reflect.Modifier
import java.text.Collator
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap

class SmartDrawer(context: Context) : ModPack(context) {

    private data class SmartCategory(
        val category: Int,
        val title: String,
        val apps: List<Any>,
        val isHeader: Boolean = false
    ) {
        val components: List<ComponentName?> = apps.map { it.getFieldSilently("componentName") as? ComponentName }

        fun sameContent(other: SmartCategory): Boolean =
            category == other.category &&
                isHeader == other.isHeader &&
                title == other.title &&
                components == other.components
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var enabled = false
    private var expandedCategory: Int? = null
    private val appLists: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())
    private val cardHolders: MutableMap<Any, LinearLayout> = Collections.synchronizedMap(WeakHashMap())
    private val headerHolders: MutableMap<Any, LinearLayout> = Collections.synchronizedMap(WeakHashMap())
    private var iconViewType = DEFAULT_ICON_VIEW_TYPE
    private var adapterItemClass: Class<*>? = null
    private val labelOrder = Comparator<Any> { first, second ->
        val left = first.getFieldSilently("title")?.toString().orEmpty()
        val right = second.getFieldSilently("title")?.toString().orEmpty()
        Collator.getInstance().compare(left, right)
    }

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            enabled = getBoolean(SMART_DRAWER_ENABLED, false)
        }
        if (!enabled) expandedCategory = null

        if (key.firstOrNull() == SMART_DRAWER_ENABLED) {
            mainHandler.post { refreshLists() }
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
                if (!enabled || param.thisObject.isSearching()) return@runAfter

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
                    val category = categories.firstOrNull { it.category == expanded }
                    if (category != null) {
                        val allowed = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>()).apply {
                            addAll(category.apps)
                        }
                        val sub = items.subList(start, end)
                        val matched = sub.filter { item ->
                            val info = item?.getFieldSilently("itemInfo")
                            info != null && info in allowed
                        }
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

                val cardItems = categories.mapNotNull { category ->
                    createAdapterItem(SMART_CARD_VIEW_TYPE, category)
                }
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
                if (!enabled || param.thisObject.isSearching()) return@runAfter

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
                    val category = categories.firstOrNull { it.category == expanded }
                    if (category != null) {
                        val allowed = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>()).apply {
                            addAll(category.apps)
                        }
                        val tail = items.subList(firstAppIndex, items.size)
                        val matched = tail.filter { item ->
                            val info = item?.getFieldSilently("itemInfo")
                            info != null && info in allowed
                        }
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

                val cardItems = categories.mapNotNull { category ->
                    createAdapterItem(SMART_CARD_VIEW_TYPE, category)
                }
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
                val isCard = viewType and SMART_CARD_VIEW_TYPE != 0
                val isHeader = viewType and SMART_HEADER_VIEW_TYPE != 0
                if (!isCard && !isHeader) return@runBefore

                val parent = param.args[0] as? ViewGroup ?: return@runBefore
                val view = if (isHeader) createHeaderView(parent) else createCardView(parent)
                val holder = runCatching {
                    param.invokeOriginal(param.thisObject, parent, iconViewType)
                        ?.takeIf { it.replaceItemView(view) }
                }.onFailure { log(this, it) }.getOrNull()

                if (holder == null) {
                    param.args[1] = iconViewType
                    return@runBefore
                }
                if (isHeader) {
                    headerHolders[holder] = view
                } else {
                    cardHolders[holder] = view
                }
                param.result = holder
            }

        adapterClass
            .hookMethod("onBindViewHolder")
            .capability("Smart drawer")
            .runBefore { param ->
                val holder = param.args.getOrNull(0) ?: return@runBefore
                val cardView = cardHolders[holder]
                val headerView = headerHolders[holder]
                if (cardView == null && headerView == null) return@runBefore

                val position = param.args.getOrNull(1) as? Int ?: return@runBefore
                param.result = null

                val apps = param.thisObject.getFieldSilently("mApps")
                val item = (apps.getFieldSilently("mAdapterItems") as? List<*>)?.getOrNull(position)
                val category = item.getExtraFieldSilently(SMART_CATEGORY) as? SmartCategory ?: return@runBefore
                val activity = param.thisObject.getFieldSilently("mActivityContext") as? Context
                    ?: (cardView ?: headerView)!!.context
                val focusListener = param.thisObject.getFieldSilently("mIconFocusListener") as? View.OnFocusChangeListener

                if (headerView != null) {
                    bindHeaderView(headerView, category)
                } else if (cardView != null) {
                    bindCardView(cardView, activity, category, focusListener)
                }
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
                val items = apps.getFieldSilently("mAdapterItems") as? List<*> ?: return@runBefore
                val item = items.getOrNull(position) ?: return@runBefore
                val viewType = item.getFieldSilently("viewType") as? Int ?: return@runBefore

                when {
                    viewType and SMART_HEADER_VIEW_TYPE != 0 -> param.result = totalSpans
                    viewType and SMART_CARD_VIEW_TYPE != 0 -> param.result = (totalSpans / 2).coerceAtLeast(1)
                }
            }

        adapterItemClass
            .hookMethod("isSameAs")
            .runBefore { param ->
                val mine = param.thisObject.getExtraFieldSilently(SMART_CATEGORY) as? SmartCategory
                val other = param.args.getOrNull(0).getExtraFieldSilently(SMART_CATEGORY) as? SmartCategory
                if (mine == null && other == null) return@runBefore
                param.result = mine != null && other != null &&
                    mine.category == other.category && mine.isHeader == other.isHeader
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
        val stateManagerClass = findClass("com.android.launcher3.statemanager.StateManager", suppressError = true) ?: return
        val allAppsState = findClass("com.android.launcher3.LauncherState", suppressError = true)
            ?.getStaticFieldSilently("ALL_APPS")

        stateManagerClass
            .hookMethod("onStateTransitionComplete")
            .suppressError()
            .runAfter { param ->
                if (!enabled || expandedCategory == null) return@runAfter
                val targetState = param.args.getOrNull(0)
                if (allAppsState != null && targetState !== allAppsState) {
                    expandedCategory = null
                    refreshLists()
                }
            }
    }

    private fun groupApps(apps: List<Any>): List<SmartCategory> {
        val pm = mContext.packageManager
        val buckets = LinkedHashMap<Int, MutableList<Any>>().apply {
            CATEGORY_ORDER.forEach { put(it, mutableListOf()) }
        }
        apps.forEach { app ->
            val pkg = (app.getFieldSilently("componentName") as? ComponentName)?.packageName
            val cat = resolveCategory(pm, pkg)
            buckets.getOrPut(cat) { mutableListOf() }.add(app)
        }
        return buckets.entries.mapNotNull { (cat, list) ->
            if (list.isEmpty()) null else SmartCategory(cat, categoryTitle(cat), list.sortedWith(labelOrder))
        }
    }

    private fun resolveCategory(pm: PackageManager, packageName: String?): Int {
        if (packageName.isNullOrEmpty()) return CATEGORY_UNDEFINED
        return runCatching {
            when (pm.getApplicationInfo(packageName, 0).category) {
                CATEGORY_AUDIO, CATEGORY_VIDEO, CATEGORY_IMAGE -> CATEGORY_VIDEO
                CATEGORY_GAME, CATEGORY_MAPS, CATEGORY_NEWS, CATEGORY_PRODUCTIVITY, CATEGORY_SOCIAL ->
                    pm.getApplicationInfo(packageName, 0).category
                else -> CATEGORY_UNDEFINED
            }
        }.getOrDefault(CATEGORY_UNDEFINED)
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

            val backId = ctx.resources.getIdentifier("ic_arrow_back", "drawable", ctx.packageName)
            val back = ImageButton(ctx).apply {
                setImageResource(if (backId != 0) backId else android.R.drawable.ic_menu_revert)
                setColorFilter(textColor)
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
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
            modRes.getString(R.string.smart_drawer_app_count, category.apps.size)
        header.setOnClickListener { collapseCategory() }
        animateIn(header, 0L)
    }

    private fun createCardView(parent: ViewGroup): LinearLayout {
        val ctx = parent.context
        val margin = dp(parent, 6)
        val padding = dp(parent, CARD_PADDING_DP)
        val textColor = resolveAttrColor(ctx, android.R.attr.textColorPrimary, Color.WHITE)
        val cardColor = resolveAttrColor(
            ctx,
            ctx.resources.getIdentifier("allappsHeaderProtectionColor", "attr", ctx.packageName),
            Color.argb(48, 255, 255, 255)
        )

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(parent, CARD_RADIUS_DP).toFloat()
            }
            clipToOutline = true
            minimumHeight = dp(parent, 196)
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
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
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
        if (bound != null && bound.sameContent(category)) return

        card.setExtraField(SMART_CATEGORY, category)
        titleView.text = category.title
        card.contentDescription = category.title
        preview.removeAllViews()

        val expandClick = View.OnClickListener { expandCategory(category.category) }
        titleView.setOnClickListener(expandClick)
        preview.setOnClickListener(expandClick)
        card.setOnClickListener(expandClick)

        val apps = category.apps
        val gap = dp(card, CARD_GAP_DP)
        val cell = dp(card, BIG_ICON_DP)
        val stride = cell + gap
        val grid = FrameLayout(card.context).apply {
            setOnClickListener(expandClick)
        }
        preview.addView(grid, LinearLayout.LayoutParams(cell * 2 + gap, cell * 2 + gap))

        val count = minOf(apps.size, 4)
        for (i in 0 until count) {
            val child: View = if (apps.size > 4 && i == 3) {
                createMiniCluster(card, activityContext, apps.subList(3, minOf(apps.size, 7)), expandClick)
            } else {
                createAppIcon(activityContext, card, apps[i], cell, focusListener, interactive = true)
                    ?: continue
            }
            val lp = FrameLayout.LayoutParams(cell, cell).apply {
                leftMargin = (i % 2) * stride
                topMargin = (i / 2) * stride
            }
            grid.addView(child, lp)
        }
        if (bound == null) animateIn(card, 0L)
    }

    private fun createMiniCluster(
        parent: ViewGroup,
        activityContext: Context,
        apps: List<Any>,
        expandClick: View.OnClickListener
    ): View {
        val container = FrameLayout(parent.context).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener(expandClick)
        }
        val gap = dp(parent, 4)
        val smallSize = dp(parent, SMALL_ICON_DP)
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
        val drawable = btv.compoundDrawablesRelative.getOrNull(1)
            ?: btv.compoundDrawables.getOrNull(1)
            ?: return null

        return ImageView(parent.context).apply {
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
        focusListener: View.OnFocusChangeListener?,
        interactive: Boolean
    ): View? {
        val layoutId = activityContext.resources.getIdentifier("all_apps_icon", "layout", activityContext.packageName)
        if (layoutId == 0) return null
        val icon = runCatching {
            LayoutInflater.from(activityContext).inflate(layoutId, parent, false)
        }.getOrNull() ?: return null

        icon.callMethodSilently("reset")
        icon.callMethodSilently("applyFromApplicationInfo", appInfo)
        icon.callMethodSilently("setTextVisibility", false)
        icon.callMethodSilently("setCenterVertically", false)
        (icon as? TextView)?.apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 0f)
            compoundDrawablePadding = 0
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
        }
        icon.setPadding(0, 0, 0, 0)

        if (interactive) {
            (activityContext.callMethodSilently("getItemOnClickListener") as? View.OnClickListener)?.let {
                icon.setOnClickListener(it)
            }
            (activityContext.callMethodSilently("getAllAppsItemLongClickListener") as? View.OnLongClickListener)?.let {
                icon.setOnLongClickListener(it)
            }
            focusListener?.let { icon.setOnFocusChangeListener(it) }
        } else {
            icon.isClickable = false
            icon.isLongClickable = false
            icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        val topDrawable = (icon as? TextView)?.let {
            it.compoundDrawablesRelative.getOrNull(1) ?: it.compoundDrawables.getOrNull(1)
        }
        val iconSize = topDrawable?.bounds?.width()?.takeIf { it > 0 }
            ?: topDrawable?.intrinsicWidth?.takeIf { it > 0 }
            ?: icon.findFieldInHierarchy("mIconSize")?.takeIf { it > 0 }
            ?: size

        val wrapper = FrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
        }
        if (iconSize != size) {
            val scale = size.toFloat() / iconSize.toFloat()
            icon.pivotX = iconSize / 2f
            icon.pivotY = iconSize / 2f
            icon.scaleX = scale
            icon.scaleY = scale
        }
        wrapper.addView(icon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        return wrapper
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

    private fun expandCategory(category: Int) {
        expandedCategory = category
        refreshLists()
    }

    private fun collapseCategory() {
        expandedCategory = null
        refreshLists()
    }

    private fun refreshLists() {
        appLists.toList().forEach { list ->
            list.callMethodSilently("updateAdapterItems") ?: list.callMethodSilently("onAppsUpdated")
        }
    }

    private fun Any.isSearching(): Boolean =
        (getFieldSilently("mSearchResults") as? List<*>)?.isNotEmpty() == true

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
        Math.round(value * view.resources.displayMetrics.density)

    companion object {
        private const val DEFAULT_ICON_VIEW_TYPE = 1 shl 1
        private const val SMART_CARD_VIEW_TYPE = 1 shl 28
        private const val SMART_HEADER_VIEW_TYPE = 1 shl 27
        private const val SMART_VIEW_TYPE_MASK = SMART_CARD_VIEW_TYPE or SMART_HEADER_VIEW_TYPE
        private const val SMART_CATEGORY = "pleSmartCategory"
        private const val HEADER_TITLE_VIEW = "pleSmartHeaderTitle"
        private const val HEADER_COUNT_VIEW = "pleSmartHeaderCount"
        private const val CARD_TITLE_VIEW = "pleSmartCardTitle"
        private const val CARD_PREVIEW_VIEW = "pleSmartCardPreview"
        private const val CARD_RADIUS_DP = 28
        private const val CARD_PADDING_DP = 16
        private const val CARD_GAP_DP = 12
        private const val BIG_ICON_DP = 60
        private const val SMALL_ICON_DP = 28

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
