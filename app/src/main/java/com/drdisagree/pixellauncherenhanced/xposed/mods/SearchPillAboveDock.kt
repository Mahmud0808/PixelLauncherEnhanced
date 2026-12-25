package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.BuildConfig
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DESKTOP_SEARCH_BAR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DISABLE_DOCK
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_SEARCH_PILL_ABOVE
import com.drdisagree.pixellauncherenhanced.data.common.Constants.LAUNCHER_HIDE_PAGE_INDICATOR
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.core.ModuleRuntime.modRes
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookConstructor
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.Helpers.toPx
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.liveItems
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getExtraFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getStaticFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setExtraField
import com.drdisagree.pixellauncherenhanced.xposed.reflection.setFieldSilently
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.WeakHashMap

class SearchPillAboveDock(context: Context) : ModPack(context) {

    private var enabled = false
    private var hidePageIndicator = false
    private var allAppsState: Any? = null
    private var stateListenerClass: Class<*>? = null
    private val hotseats: MutableSet<ViewGroup> = Collections.newSetFromMap(WeakHashMap())
    private val center = FloatArray(2)

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            enabled = getBoolean(DOCK_SEARCH_PILL_ABOVE, false) &&
                    !getBoolean(DISABLE_DOCK, false) &&
                    getBoolean(DESKTOP_SEARCH_BAR, false)
            hidePageIndicator = getBoolean(LAUNCHER_HIDE_PAGE_INDICATOR, false)
        }

        hotseats.liveItems().forEach { hotseat -> hotseat.post { hotseat.syncPill() } }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        allAppsState = findClass("com.android.launcher3.LauncherState", suppressError = true)
            ?.getStaticFieldSilently("ALL_APPS")
        stateListenerClass = findClass(
            $$"com.android.launcher3.statemanager.StateManager$StateListener",
            suppressError = true
        )

        findClass("com.android.launcher3.Hotseat", suppressError = true)
            .hookConstructor()
            .suppressError()
            .runAfter { param ->
                val hotseat = param.thisObject as ViewGroup
                hotseats.add(hotseat)
                val listener = ViewTreeObserver.OnPreDrawListener {
                    hotseat.syncPill()
                    true
                }
                hotseat.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(view: View) {
                        hotseat.viewTreeObserver.addOnPreDrawListener(listener)
                    }

                    override fun onViewDetachedFromWindow(view: View) {
                        hotseat.viewTreeObserver.removeOnPreDrawListener(listener)
                    }
                })
                if (hotseat.isAttachedToWindow) hotseat.viewTreeObserver.addOnPreDrawListener(listener)
            }
    }

    private fun ViewGroup.syncPill() {
        val parent = parent as? ViewGroup ?: return
        val workspace = (getFieldSilently("mWorkspace") as? ViewGroup)?.takeIf { it.parent === parent }
        val existing = (getExtraFieldSilently(PILL) as? View)?.takeIf { it.parent === parent }

        if (!enabled) {
            existing?.let { parent.removeView(it) }
            setExtraField(PILL, null)
            return
        }

        val pill = existing ?: addPill(parent)
        val dockTop = BlurPanels.dockVisualTop(this) ?: return
        val gap = mContext.toPx(PILL_GAP_DP)
        val pillHeight = mContext.toPx(PILL_HEIGHT_DP)
        val dots = workspace?.pageDots()
        val dotsTop = dots?.topIn(parent)?.minus(top)
        val dotsRadius = dots?.getFieldSilently("mDotRadius") as? Float
        val autoHide = dots?.getFieldSilently("mShouldAutoHide") == true
        val pillBottom = when {
            dots == null || dotsTop == null -> dockTop - gap
            autoHide -> minOf(dockTop - gap, dotsTop + dots.height / 2f + pillHeight / 2f)
            else -> minOf(dockTop, dotsTop + dots.height / 2f - (dotsRadius ?: dots.height / 2f)) - gap
        }

        if (pill.width == 0 || pill.height == 0) return
        center[0] = width / 2f
        center[1] = pillBottom - pill.height / 2f
        matrix.mapPoints(center)
        pill.translationX = left + center[0] - pill.left - pill.width / 2f
        pill.translationY = top + center[1] - pill.top - pill.height / 2f
        pill.scaleX = scaleX
        pill.scaleY = scaleY

        val alpha = BlurPanels.hotseatVisibility(this) * (if (autoHide) dots.hiddenFraction() else 1f)
        pill.alpha = alpha.coerceIn(0f, 1f)
        pill.visibility = if (alpha > 0.01f) View.VISIBLE else View.INVISIBLE
    }

    private fun ViewGroup.addPill(parent: ViewGroup): View {
        val pill = createPill(parent.context)
        parent.addView(
            pill,
            parent.indexOfChild(this) + 1,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, mContext.toPx(PILL_HEIGHT_DP))
        )
        (pill.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
            params.setFieldSilently("ignoreInsets", true)
            params.setMargins(0, 0, 0, 0)
            pill.layoutParams = params
        }
        BlurPanels.installSearchPill(pill)
        setExtraField(PILL, pill)
        return pill
    }

    private fun createPill(context: Context): View {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
        val fillColor = context.getColor(
            if (night) android.R.color.system_neutral1_800 else android.R.color.system_neutral1_50
        )
        val contentColor = context.getColor(
            if (night) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900
        )
        val labelId = modRes.getIdentifier("search_pill_label", "string", BuildConfig.APPLICATION_ID)
        val label = if (labelId != 0) modRes.getString(labelId) else "Search"

        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            val padding = mContext.toPx(PILL_PADDING_DP)
            setPadding(padding, 0, padding, 0)
            background = GradientDrawable().apply {
                cornerRadius = mContext.toPx(PILL_HEIGHT_DP).toFloat()
                setColor(ColorUtils.setAlphaComponent(fillColor, PILL_ALPHA))
            }
            contentDescription = label
            isClickable = true
            isFocusable = true
            setOnClickListener { it.openDrawerSearch() }

            addView(ImageView(context).apply {
                val searchIconId = modRes.getIdentifier("ic_search", "drawable", BuildConfig.APPLICATION_ID)
                    .takeIf { it != 0 } ?: R.drawable.ic_search
                setImageDrawable(ResourcesCompat.getDrawable(modRes, searchIconId, null)?.mutate())
                setColorFilter(contentColor)
            }, LinearLayout.LayoutParams(mContext.toPx(ICON_SIZE_DP), mContext.toPx(ICON_SIZE_DP)).apply {
                marginEnd = mContext.toPx(ICON_GAP_DP)
            })

            addView(TextView(context).apply {
                text = label
                setTextColor(contentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SIZE_SP)
                includeFontPadding = false
                maxLines = 1
            })
        }
    }

    private fun View.pageDots(): View? {
        if (hidePageIndicator) return null
        val indicator = getFieldSilently("mPageIndicator") as? View ?: return null
        if (indicator.visibility == View.GONE || indicator.height == 0) return null
        return indicator.dotsView()
    }

    private fun View.topIn(ancestor: ViewGroup): Float? {
        var offset = 0f
        var current: View = this
        while (current !== ancestor) {
            offset += current.top
            current = current.parent as? View ?: return null
        }
        return offset
    }

    private fun View?.hiddenFraction(): Float {
        val paint = this?.getFieldSilently("mPaginationPaint") as? Paint ?: return 1f
        return 1f - paint.alpha / 255f * alpha
    }

    private fun View.dotsView(): View {
        (getExtraFieldSilently(PAGE_DOTS) as? View)?.let { return it }
        val dots = findDots() ?: this
        setExtraField(PAGE_DOTS, dots)
        return dots
    }

    private fun View.findDots(): View? {
        if (getFieldSilently("mDotRadius") is Float) return this
        if (this !is ViewGroup) return null
        for (i in 0 until childCount) {
            getChildAt(i).findDots()?.let { return it }
        }
        return null
    }

    private fun View.openDrawerSearch() {
        val launcher = context.activity() ?: return
        val allApps = allAppsState ?: return
        val stateManager = launcher.callMethodSilently("getStateManager") ?: return
        val appsView = launcher.callMethodSilently("getAppsView")
        val searchField = appsView?.getFieldSilently("mSearchUiManager")?.callMethodSilently("getEditText") as? EditText
            ?: (appsView?.getFieldSilently("mSearchContainer") as? View)?.findEditText()
        val listenerClass = stateListenerClass

        if (searchField != null && listenerClass != null) {
            lateinit var listener: Any
            listener = Proxy.newProxyInstance(
                listenerClass.classLoader,
                arrayOf(listenerClass),
                InvocationHandler { proxy, method, args ->
                    when (method.name) {
                        "onStateTransitionComplete" -> {
                            post { stateManager.callMethodSilently("removeStateListener", listener) }
                            if (args?.getOrNull(0) === allApps) searchField.showKeyboard()
                        }

                        "equals" -> return@InvocationHandler proxy === args?.getOrNull(0)
                        "hashCode" -> return@InvocationHandler System.identityHashCode(proxy)
                    }
                    null
                }
            )
            stateManager.callMethodSilently("addStateListener", listener)
        }

        stateManager.callMethodSilently("goToState", allApps)
    }

    private fun EditText.showKeyboard() {
        requestFocus()
        context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun View.findEditText(): EditText? {
        if (this is EditText) return this
        if (this !is ViewGroup) return null
        for (i in 0 until childCount) {
            getChildAt(i).findEditText()?.let { return it }
        }
        return null
    }

    private fun Context.activity(): Activity? {
        var current: Context? = this
        while (current != null) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
        }
        return null
    }

    companion object {
        private const val PILL = "pleSearchPill"
        private const val PAGE_DOTS = "pleSearchPillPageDots"
        private const val PILL_HEIGHT_DP = 32
        private const val PILL_GAP_DP = 8
        private const val PILL_PADDING_DP = 14
        private const val PILL_ALPHA = 230
        private const val ICON_SIZE_DP = 14
        private const val ICON_GAP_DP = 6
        private const val LABEL_SIZE_SP = 12f
    }
}
