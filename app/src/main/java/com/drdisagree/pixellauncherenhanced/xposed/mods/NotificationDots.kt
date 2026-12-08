package com.drdisagree.pixellauncherenhanced.xposed.mods

import android.app.Notification
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import com.drdisagree.pixellauncherenhanced.data.common.Constants.NOTIFICATION_DOT_AVATAR
import com.drdisagree.pixellauncherenhanced.data.common.Constants.NOTIFICATION_DOT_BLOCK_LIST
import com.drdisagree.pixellauncherenhanced.data.common.Constants.NOTIFICATION_DOT_BLOCK_LIST_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.NOTIFICATION_DOT_COUNT
import com.drdisagree.pixellauncherenhanced.xposed.core.ModPack
import com.drdisagree.pixellauncherenhanced.xposed.mods.LauncherUtils.Companion.reloadLauncher
import com.drdisagree.pixellauncherenhanced.xposed.hook.findClass
import com.drdisagree.pixellauncherenhanced.xposed.reflection.callMethodSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getAnyFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.reflection.getFieldSilently
import com.drdisagree.pixellauncherenhanced.xposed.hook.hookMethod
import com.drdisagree.pixellauncherenhanced.xposed.prefs.XPrefs.Xprefs
import com.drdisagree.pixellauncherenhanced.xposed.core.LoadedPackage
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

class NotificationDots(context: Context) : ModPack(context) {

    private var showCount = false
    private var blockListEnabled = false
    private var blockList: Set<String> = emptySet()
    private val pendingCount = ThreadLocal<Int?>()
    private var showAvatar = false
    private val avatars = ConcurrentHashMap<String, Avatar>()
    private val pendingAvatar = ThreadLocal<Avatar?>()
    private val avatarExecutor = Executors.newSingleThreadExecutor()
    private var listenerRef: WeakReference<NotificationListenerService>? = null
    private val avatarPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val avatarMatrix = Matrix()

    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            showCount = getBoolean(NOTIFICATION_DOT_COUNT, false)
            showAvatar = getBoolean(NOTIFICATION_DOT_AVATAR, false)
            blockListEnabled = getBoolean(NOTIFICATION_DOT_BLOCK_LIST_ENABLED, false)
            blockList = getStringSet(NOTIFICATION_DOT_BLOCK_LIST, emptySet()).orEmpty().toSet()
        }

        when (key.firstOrNull()) {
            NOTIFICATION_DOT_AVATAR -> {
                if (showAvatar) loadActiveAvatars() else avatars.clear()
                reloadLauncher(mContext)
            }

            NOTIFICATION_DOT_COUNT,
            NOTIFICATION_DOT_BLOCK_LIST_ENABLED,
            NOTIFICATION_DOT_BLOCK_LIST -> reloadLauncher(mContext)
        }
    }

    override fun handleLoadPackage(loadedPackage: LoadedPackage) {
        val listenerClass = findClass("com.android.launcher3.notification.NotificationListener", suppressError = true)

        listenerClass
            .hookMethod("onListenerConnected")
            .suppressError()
            .runAfter { param ->
                listenerRef = WeakReference(param.thisObject as? NotificationListenerService ?: return@runAfter)
                if (showAvatar) loadActiveAvatars()
            }

        listenerClass
            .hookMethod("onNotificationPosted")
            .suppressError()
            .runBefore { param ->
                if (!showAvatar) return@runBefore
                (param.args.firstOrNull() as? StatusBarNotification)?.let { cacheAvatar(it) }
            }

        listenerClass
            .hookMethod("onNotificationRemoved")
            .suppressError()
            .runAfter { param ->
                (param.args.firstOrNull() as? StatusBarNotification)?.let { avatars.remove(it.key) }
            }

        findClass("com.android.launcher3.BubbleTextView")
            .hookMethod("drawDotIfNecessary")
            .suppressError()
            .runBefore { param ->
                val view = param.thisObject as View
                if (view.isDotBlocked()) {
                    param.result = null
                    return@runBefore
                }
                if (showAvatar) pendingAvatar.set(view.latestAvatar())
                if (showCount) pendingCount.set(view.dotCount())
            }
            .runAfter {
                pendingAvatar.remove()
                pendingCount.remove()
            }

        findClass("com.android.launcher3.folder.FolderIcon")
            .hookMethod("drawDot")
            .suppressError()
            .runBefore { param ->
                if (!showCount && !blockListEnabled) return@runBefore

                val icons = (param.thisObject.getFieldSilently("mFolder")
                    .callMethodSilently("getIconsInReadingOrder") as? List<*>)
                    .orEmpty()
                    .filterIsInstance<View>()
                    .filter { it.dotCount() > 0 }

                val visibleCount = if (icons.isEmpty()) {
                    param.thisObject.getFieldSilently("mDotInfo").notificationCount()
                } else {
                    icons.filterNot { it.isDotBlocked() }.sumOf { it.dotCount() }
                }

                if (visibleCount <= 0 && icons.isNotEmpty()) {
                    param.result = null
                    return@runBefore
                }
                if (showCount) pendingCount.set(visibleCount)
            }
            .runAfter { pendingCount.remove() }

        findClass("com.android.launcher3.icons.DotRenderer")
            .hookMethod("draw")
            .suppressError()
            .runBefore { param ->
                val canvas = param.args.getOrNull(0) as? Canvas ?: return@runBefore
                val params = param.args.getOrNull(1) ?: return@runBefore
                pendingAvatar.get()?.let { avatar ->
                    if (drawAvatar(canvas, param.thisObject, params, avatar)) {
                        param.result = null
                        return@runBefore
                    }
                }
                val count = pendingCount.get()?.takeIf { it > 0 } ?: return@runBefore
                if (drawCount(canvas, param.thisObject, params, count)) param.result = null
            }
    }

    private fun drawCount(canvas: Canvas, renderer: Any, params: Any, count: Int): Boolean {
        val iconBounds = params.getFieldSilently("iconBounds") as? Rect ?: return false
        val scale = params.getFieldSilently("scale") as? Float ?: 1f
        if (scale <= 0f) return true

        val leftAlign = params.getFieldSilently("leftAlign") as? Boolean == true
        val position = dotPosition(renderer, params, leftAlign)
        val baseRadius = renderer.getFieldSilently("mCircleRadius") as? Float
            ?: (iconBounds.width() * 0.1f)
        val color = params.getAnyFieldSilently("mDotColor", "dotColor") as? Int ?: DEFAULT_DOT_COLOR
        val text = if (count > MAX_COUNT) "$MAX_COUNT+" else count.toString()

        textPaint.textSize = baseRadius * 1.45f
        val radius = max(baseRadius * 1.3f, textPaint.measureText(text) / 2f + baseRadius * 0.45f)
        val clip = canvas.clipBounds

        val center = badgeCenter(iconBounds, position, leftAlign, radius, clip)

        circlePaint.color = color
        textPaint.color = contrastingTextColor(color)

        canvas.save()
        canvas.translate(center.x, center.y)
        canvas.scale(scale, scale)
        canvas.drawCircle(0f, 0f, radius, circlePaint)
        canvas.drawText(text, 0f, -(textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
        canvas.restore()

        return true
    }

    private fun drawAvatar(canvas: Canvas, renderer: Any, params: Any, avatar: Avatar): Boolean {
        val iconBounds = params.getFieldSilently("iconBounds") as? Rect ?: return false
        val scale = params.getFieldSilently("scale") as? Float ?: 1f
        if (scale <= 0f) return true

        val leftAlign = params.getFieldSilently("leftAlign") as? Boolean == true
        val radius = iconBounds.width() * AVATAR_RADIUS_RATIO
        val center = badgeCenter(iconBounds, dotPosition(renderer, params, leftAlign), leftAlign, radius, canvas.clipBounds)

        avatarMatrix.setScale(radius * 2f / avatar.bitmap.width, radius * 2f / avatar.bitmap.height)
        avatarMatrix.postTranslate(-radius, -radius)
        avatar.shader.setLocalMatrix(avatarMatrix)
        avatarPaint.shader = avatar.shader

        canvas.save()
        canvas.translate(center.x, center.y)
        canvas.scale(scale, scale)
        canvas.drawCircle(0f, 0f, radius, avatarPaint)
        canvas.restore()

        return true
    }

    private fun badgeCenter(iconBounds: Rect, position: PointF, leftAlign: Boolean, radius: Float, clip: Rect): PointF {
        val centerX = iconBounds.left + iconBounds.width() * position.x
        val centerY = iconBounds.top + iconBounds.height() * position.y
        return PointF(
            if (leftAlign) max(centerX, clip.left + radius) else min(centerX, clip.right - radius),
            max(centerY, clip.top + radius)
        )
    }

    private fun View.latestAvatar(): Avatar? {
        if (avatars.isEmpty()) return null
        return getFieldSilently("mDotInfo").notificationKeys()
            .mapNotNull { avatars[it.getFieldSilently("notificationKey") as? String ?: return@mapNotNull null] }
            .maxByOrNull { it.time }
    }

    private fun Any?.notificationKeys(): List<*> {
        if (this == null) return emptyList<Any>()
        return getAnyFieldSilently("mNotificationKeys", "notificationKeys") as? List<*>
            ?: declaredListField()
            ?: emptyList<Any>()
    }

    private fun loadActiveAvatars() {
        val listener = listenerRef?.get() ?: return
        avatarExecutor.execute {
            runCatching { listener.activeNotifications }.getOrNull()?.forEach { cacheAvatar(it) }
        }
    }

    private fun cacheAvatar(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val bitmap = runCatching { sbn.senderPicture()?.toBitmap(AVATAR_SIZE, AVATAR_SIZE) }.getOrNull()
        if (bitmap == null) {
            avatars.remove(sbn.key)
            return
        }
        avatars[sbn.key] = Avatar(sbn.postTime, bitmap)
    }

    private fun StatusBarNotification.senderPicture(): Drawable? {
        @Suppress("DEPRECATION")
        notification.extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.reversed()?.forEach { message ->
            @Suppress("DEPRECATION")
            val sender = (message as? Bundle)?.getParcelable<Person>(KEY_SENDER_PERSON)
            runCatching { sender?.icon?.loadDrawable(mContext) }.getOrNull()?.let { return it }
        }
        runCatching { shortcutPicture() }.getOrNull()?.let { return it }
        return runCatching { notification.getLargeIcon()?.loadDrawable(mContext) }.getOrNull()
    }

    private fun StatusBarNotification.shortcutPicture(): Drawable? {
        val shortcutId = notification.shortcutId ?: return null
        val launcherApps = mContext.getSystemService(LauncherApps::class.java) ?: return null
        val query = LauncherApps.ShortcutQuery()
            .setPackage(packageName)
            .setShortcutIds(listOf(shortcutId))
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_CACHED
            )
        val shortcut = launcherApps.getShortcuts(query, user)?.firstOrNull() ?: return null
        return launcherApps.getShortcutIconDrawable(shortcut, mContext.resources.displayMetrics.densityDpi)
    }

    private fun dotPosition(renderer: Any, params: Any, leftAlign: Boolean): PointF {
        val legacy = renderer.getFieldSilently(
            if (leftAlign) "mLeftDotPosition" else "mRightDotPosition"
        ) as? FloatArray
        if (legacy != null && legacy.size >= 2) return PointF(legacy[0], legacy[1])

        val shapePosition = params.getFieldSilently("shapeInfo").getFieldSilently(
            if (leftAlign) "leftCornerPosition" else "rightCornerPosition"
        ) as? PointF
        if (shapePosition != null) return shapePosition

        return if (leftAlign) PointF(0.15f, 0.15f) else PointF(0.85f, 0.15f)
    }

    private fun contrastingTextColor(background: Int): Int {
        return if (ColorUtils.calculateLuminance(background or 0xFF000000.toInt()) > 0.5) {
            Color.BLACK
        } else {
            Color.WHITE
        }
    }

    private fun View.isDotBlocked(): Boolean {
        if (!blockListEnabled || blockList.isEmpty()) return false

        val info = tag ?: return false
        val packageName = info.callMethodSilently("getTargetPackage") as? String
            ?: (info.callMethodSilently("getTargetComponent") as? ComponentName)?.packageName
            ?: return false

        return packageName in blockList
    }

    private fun View.dotCount(): Int = getFieldSilently("mDotInfo").notificationCount()

    private fun Any?.notificationCount(): Int {
        if (this == null) return 0
        val total = callMethodSilently("getNotificationCount") as? Int
            ?: getAnyFieldSilently("mTotalCount", "totalCount") as? Int
            ?: 0
        val keys = (getAnyFieldSilently("mNotificationKeys", "notificationKeys") as? List<*>
            ?: declaredListField())?.size ?: 0
        return maxOf(total, keys, 1)
    }

    private fun Any.declaredListField(): List<*>? {
        var type: Class<*>? = javaClass
        while (type != null && type != Any::class.java) {
            type.declaredFields.firstOrNull { List::class.java.isAssignableFrom(it.type) }?.let { field ->
                return runCatching { field.isAccessible = true; field.get(this) as? List<*> }.getOrNull()
            }
            type = type.superclass
        }
        return null
    }

    private class Avatar(val time: Long, val bitmap: Bitmap) {
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    companion object {
        private const val DEFAULT_DOT_COLOR = 0xFFE53935.toInt()
        private const val MAX_COUNT = 99
        private const val AVATAR_SIZE = 160
        private const val AVATAR_RADIUS_RATIO = 0.17f
        private const val KEY_SENDER_PERSON = "sender_person"
    }
}
