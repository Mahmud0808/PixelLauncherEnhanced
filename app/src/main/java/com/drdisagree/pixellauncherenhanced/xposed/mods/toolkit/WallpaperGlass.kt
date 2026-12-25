package com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit

import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.wallpaper.WallpaperDisplayInfo
import com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit.wallpaper.WallpaperCropper
import android.content.res.Configuration
import android.view.WindowManager
import android.graphics.Point
import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.Region
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.View
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import com.drdisagree.pixellauncherenhanced.data.glass.GlassShader
import com.drdisagree.pixellauncherenhanced.data.glass.GlassStyle
import com.drdisagree.pixellauncherenhanced.data.glass.PerThread
import com.drdisagree.pixellauncherenhanced.xposed.core.RootProxyClient.enqueueProxyCommand
import java.io.File
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object WallpaperGlass {

    private const val SAMPLE_WIDTH = 160
    private const val DEFAULT_MAX_ZOOM_SCALE = 1.1f
    private const val DEFAULT_MIN_ZOOM_SCALE = 1f
    private const val UNSET_CONFIG = Long.MIN_VALUE
    private const val HOME_SCALE = 0.25f
    private const val HOME_NODE = "pleHomeBackdrop"
    private const val WALLPAPER_COPY = "ple_wallpaper"
    private const val SHARP_WIDTH = 720
    private const val SQRT_HALF = 0.70710677f
    private const val MASK_BLUR = 0.3f
    private const val MASK_RAMP = 1.7f
    private const val MASK_EDGE_MAX_DP = 4f
    private const val SHADOW_BLUR_DP = 4f
    private const val SHADOW_SIZE_RATIO = 0.08f
    private const val SHADOW_DX_RATIO = 0.25f
    private const val SHADOW_DY_RATIO = 0.375f
    private const val SHADOW_ALPHA = 32
    private const val MASK_PADDING = 8
    private const val MASK_CACHE_SIZE = 24
    private const val BLUR_SIGMA_SCALE = 0.57735f
    private const val MASK_SIZE_STEP = 8
    private const val SETTLE_DELAY_MS = 90L
    private const val SHADOW_CACHE_SIZE = 32
    private const val SHADOW_SCALE_STEPS = 4f
    private const val VOLATILE_SHADOW_CHANGES = 3
    private const val BLUR_CACHE_SIZE = 10
    private const val LIQUID_BLUR_RATIO = 3f
    private const val DEPTH_LEVELS = 3

    private class Scratch {
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        val shadowBounds = RectF()
        val shadowDrawPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { color = Color.BLACK }
        val shadowMatrix = Matrix()
        val shadowValues = FloatArray(9)
        val clipPath = Path()
        val radii = FloatArray(8)
        val source = Rect()
        val target = RectF()
        val location = IntArray(2)
        val liquidMatrix = Matrix()
        val liquidPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val measureRegion = Region()
        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val canvasInverse = Matrix()
        val canvasShaderMatrix = Matrix()
        val canvasMatrix = Matrix()
        val viewMatrix = Matrix()
        val shaderSource = RectF()
        val shaderTarget = RectF()
        val trackLocation = IntArray(2)
        val trackBuffer = ArrayList<View>()
        var iconLiquidShader: RuntimeShader? = null
        var liquidShader: RuntimeShader? = null
    }

    private val scratches = PerThread { Scratch() }
    private val scratch: Scratch get() = scratches.get()
    private val lock = Any()
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bitmapPaint get() = scratch.bitmapPaint
    private val tintPaint get() = scratch.tintPaint
    private val shadowPaint get() = scratch.shadowPaint
    private val shadowBounds get() = scratch.shadowBounds
    private val shadowCache = LinkedHashMap<Any, Bitmap>(SHADOW_CACHE_SIZE, 0.75f, true)
    private val shadowDrawPaint get() = scratch.shadowDrawPaint
    private val shadowMatrix get() = scratch.shadowMatrix
    private val shadowValues get() = scratch.shadowValues
    private val shadowGenerations = WeakHashMap<Path, IntArray>()
    private val clipPath get() = scratch.clipPath
    private val radii get() = scratch.radii
    private val source get() = scratch.source
    private val target get() = scratch.target
    private val location get() = scratch.location
    private val liquidMatrix get() = scratch.liquidMatrix
    private val liquidPaint get() = scratch.liquidPaint
    private val shapePaint get() = scratch.shapePaint
    private val measureRegion get() = scratch.measureRegion
    private val iconPaint get() = scratch.iconPaint
    private val canvasInverse get() = scratch.canvasInverse
    private val canvasShaderMatrix get() = scratch.canvasShaderMatrix
    private val canvasMatrix get() = scratch.canvasMatrix
    private val viewMatrix get() = scratch.viewMatrix
    private val shaderSource get() = scratch.shaderSource
    private val shaderTarget get() = scratch.shaderTarget
    private var iconLiquidShader: RuntimeShader?
        get() = scratch.iconLiquidShader
        set(value) {
            scratch.iconLiquidShader = value
        }
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val maskCache = LinkedHashMap<Any, MaskEntry>(MASK_CACHE_SIZE, 0.75f, true)
    private val emptyMaskShader by lazy {
        BitmapShader(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    private var liquidShader: RuntimeShader?
        get() = scratch.liquidShader
        set(value) {
            scratch.liquidShader = value
        }

    @Volatile
    private var smallBase: Bitmap? = null

    @Volatile
    private var sharpBase: Bitmap? = null
    private val blurCache = LinkedHashMap<Pair<Int, Int>, Bitmap>(BLUR_CACHE_SIZE, 0.75f, true)
    private val pendingBlurs = HashSet<Pair<Int, Int>>()

    @Volatile
    private var loading = false
    private var lastCopyOutput: String? = null
    private var lastDecode: String? = null
    private var lastCopyPath: String? = null

    @Volatile
    private var liveWallpaper = false

    @Volatile
    private var wallpaperChecked = false
    private val listeners: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())
    private val lastPositions = WeakHashMap<View, Long>()
    private val lastScales = WeakHashMap<View, Float>()
    private val lastScrims = WeakHashMap<View, Int>()
    private val rootListeners = WeakHashMap<View, MutableSet<View>>()
    private val refreshers = WeakHashMap<View, () -> Boolean>()
    private val trackLocation get() = scratch.trackLocation
    private val trackBuffer get() = scratch.trackBuffer
    private val dirtyRoots: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())
    private val settleRunners = WeakHashMap<View, Runnable>()
    private val settledRoots: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())
    var performanceMode = false

    private fun track(host: View) {
        if (synchronized(lock) { host in listeners } || !host.isAttachedToWindow) return
        val root = host.rootView ?: return
        host.getLocationInWindow(trackLocation)
        val position = packPosition(trackLocation)
        val scale = host.cumulativeScale()
        val scrim = host.cellScrim()

        val newRoot = synchronized(lock) {
            listeners.add(host)
            lastPositions[host] = position
            lastScales[host] = scale
            lastScrims[host] = scrim
            val isNew = root !in rootListeners
            rootListeners.getOrPut(root) { Collections.newSetFromMap(WeakHashMap()) }.add(host)
            isNew
        }
        if (newRoot) root.viewTreeObserver.addOnPreDrawListener { checkMoved(root) }
    }

    fun setRefresher(host: View, refresher: () -> Boolean) {
        synchronized(lock) { refreshers[host] = refresher }
    }

    private fun refresh(view: View): Boolean {
        val refresher = synchronized(lock) { refreshers[view] }
        if (refresher?.invoke() == true) return true
        view.background?.invalidateSelf()
        view.invalidate()
        return false
    }

    private fun checkMoved(root: View): Boolean {
        val views = trackBuffer
        val settled: Boolean
        val dirty: Boolean
        synchronized(lock) {
            val tracked = rootListeners[root] ?: return true
            settled = settledRoots.remove(root)
            dirty = dirtyRoots.remove(root)
            views.clear()
            views.addAll(tracked)
        }
        if (performanceMode && dirty && !settled) settleLater(root)
        val all = settled || (dirty && !performanceMode)
        var refreshed = false
        var deferred = false
        for (view in views) {
            if (!view.isAttachedToWindow || view.windowVisibility != View.VISIBLE) continue
            view.getLocationInWindow(trackLocation)
            val position = packPosition(trackLocation)
            val scale = view.cumulativeScale()
            val scrim = view.cellScrim()
            val changed = synchronized(lock) {
                val moved = lastPositions[view] != position || lastScales[view] != scale || lastScrims[view] != scrim
                if (moved) {
                    lastPositions[view] = position
                    lastScales[view] = scale
                    lastScrims[view] = scrim
                }
                all || moved
            }
            if (changed) {
                if (performanceMode && !all) {
                    deferred = true
                } else if (refresh(view)) {
                    refreshed = true
                }
            }
        }
        views.clear()
        if (deferred) settleLater(root)
        if (refreshed) root.invalidate()
        return true
    }

    private fun settleLater(root: View) {
        val settle = synchronized(lock) {
            settleRunners.getOrPut(root) {
                val rootRef = WeakReference(root)
                Runnable {
                    val target = rootRef.get() ?: return@Runnable
                    synchronized(lock) { settledRoots.add(target) }
                    target.invalidate()
                }
            }
        }
        root.removeCallbacks(settle)
        root.postDelayed(settle, SETTLE_DELAY_MS)
    }

    @Volatile
    var generation = 0
        private set

    private fun invalidateTracked() {
        generation++
        val roots = synchronized(lock) {
            rootListeners.keys.filter { root: View? -> root != null && dirtyRoots.add(root) }
        }
        roots.forEach { it.invalidateOnOwnThread() }
    }

    private fun View.invalidateOnOwnThread() {
        val owner = handler?.looper
        if (owner == null || owner === Looper.myLooper()) invalidate() else postInvalidate()
    }

    private var cellLayoutClass: Class<*>? = null
    private var cellBackgroundField: Field? = null

    private fun View.cellScrim(): Int {
        var current: View? = this
        while (current != null) {
            val type = current.javaClass
            if (type === cellLayoutClass || (cellLayoutClass == null && type.name.endsWith(".CellLayout"))) {
                if (cellLayoutClass == null) {
                    cellLayoutClass = type
                    cellBackgroundField = generateSequence<Class<*>>(type) { it.superclass }
                        .firstNotNullOfOrNull { runCatching { it.getDeclaredField("mBackground") }.getOrNull() }
                        ?.apply { isAccessible = true }
                }
                val background = cellBackgroundField?.get(current) as? Drawable ?: return 0
                if (background.alpha == 0) return 0
                val color = (background.current as? GradientDrawable)?.color?.defaultColor ?: return 0
                return ColorUtils.setAlphaComponent(color, Color.alpha(color) * background.alpha / 255)
            }
            current = current.parent as? View
        }
        return 0
    }

    private fun backdropDim(host: View, dimColor: Int): Int {
        val scrim = host.cellScrim()
        if (Color.alpha(scrim) == 0) return dimColor
        if (Color.alpha(dimColor) == 0) return scrim
        return ColorUtils.compositeColors(dimColor, scrim)
    }

    private fun packPosition(location: IntArray): Long {
        return (location[0].toLong() shl 32) or (location[1].toLong() and 0xFFFFFFFFL)
    }

    @Volatile
    var offsetX = 0.5f
        set(value) {
            field = value
            offsetUpdates++
        }

    @Volatile
    var zoom = 0f
        set(value) {
            field = value
            zoomUpdates++
        }

    var zoomEnabled = true

    private var offsetUpdates = 0L
    private var zoomUpdates = 0L
    private var lastCropInfo: String? = null
    private var lastCrop: Rect? = null

    @Volatile
    private var decodedConfig = UNSET_CONFIG
    private var lastSource: String? = null
    private val lastBoundsInput = IntArray(4)
    private var lastZoomScale = 1f
    private val lastBounds = RectF()

    @Volatile
    private var depthBlur = 0f

    @Volatile
    private var homeBitmap: Bitmap? = null
    private var homeWidth = 0f
    private var homeHeight = 0f
    private var homeToken = 0

    private val maxZoomScale by lazy { systemFloat("config_wallpaperMaxScale") ?: DEFAULT_MAX_ZOOM_SCALE }

    private val minZoomScale by lazy { systemFloat("config_wallpaperMinScale") ?: DEFAULT_MIN_ZOOM_SCALE }

    @SuppressLint("DiscouragedApi")
    private fun systemFloat(name: String): Float? {
        val system = Resources.getSystem()
        val id = system.getIdentifier(name, "dimen", "android").takeIf { it != 0 } ?: return null
        return runCatching { system.getFloat(id) }.getOrNull()?.takeIf { it > 0f }
    }

    private fun wallpaperBounds(bitmapWidth: Int, bitmapHeight: Int, screenWidth: Int, screenHeight: Int, out: RectF) {
        val scale = max(screenWidth.toFloat() / bitmapWidth, screenHeight.toFloat() / bitmapHeight)
        val drawnWidth = bitmapWidth * scale
        val drawnHeight = bitmapHeight * scale
        val left = -(drawnWidth - screenWidth) * offsetX.coerceIn(0f, 1f)
        val top = -(drawnHeight - screenHeight) / 2f
        val zoomOut = if (zoomEnabled) zoom.coerceIn(0f, 1f) else 1f
        val zoomScale = minZoomScale + (maxZoomScale - minZoomScale) * (1f - zoomOut)
        val centerX = screenWidth / 2f
        val centerY = screenHeight / 2f
        out.set(
            centerX + (left - centerX) * zoomScale,
            centerY + (top - centerY) * zoomScale,
            centerX + (left + drawnWidth - centerX) * zoomScale,
            centerY + (top + drawnHeight - centerY) * zoomScale
        )
        lastBoundsInput[0] = bitmapWidth
        lastBoundsInput[1] = bitmapHeight
        lastBoundsInput[2] = screenWidth
        lastBoundsInput[3] = screenHeight
        lastZoomScale = zoomScale
        lastBounds.set(out)
    }

    fun captureHome(targets: List<View>, blurRadius: Float) {
        val root = targets.firstOrNull()?.rootView ?: return
        checkWallpaper(root.context)
        if (liveWallpaper) return
        val base = sharpBase ?: smallBase ?: return
        val width = root.width
        val height = root.height
        if (width <= 0 || height <= 0) return

        val screenWidth = root.resources.displayMetrics.widthPixels
        val wallpaperRect = RectF().also { wallpaperBounds(base.width, base.height, screenWidth, height, it) }

        val bitmapWidth = max(1, (width * HOME_SCALE).roundToInt())
        val bitmapHeight = max(1, (height * HOME_SCALE).roundToInt())
        val node = RenderNode(HOME_NODE).apply {
            setPosition(0, 0, bitmapWidth, bitmapHeight)
            val canvas = beginRecording(bitmapWidth, bitmapHeight)
            canvas.scale(HOME_SCALE, HOME_SCALE)
            canvas.drawBitmap(base, null, wallpaperRect, Paint(Paint.FILTER_BITMAP_FLAG))
            val targetLocation = IntArray(2)
            targets.filter { it.isShown && it.alpha > 0f }.forEach { target ->
                target.getLocationInWindow(targetLocation)
                canvas.save()
                canvas.translate(targetLocation[0].toFloat(), targetLocation[1].toFloat())
                canvas.scale(target.scaleX, target.scaleY)
                canvas.translate(-target.scrollX.toFloat(), -target.scrollY.toFloat())
                target.draw(canvas)
                canvas.restore()
            }
            endRecording()
        }

        val token = ++homeToken
        val rendered = runCatching { renderNode(node, bitmapWidth, bitmapHeight) }
            .onFailure { log(this, it) }
            .getOrNull()
        node.discardDisplayList()
        rendered ?: return
        val radius = max(1, (blurRadius * HOME_SCALE).roundToInt())
        executor.execute {
            val blurred = runCatching { GlassShader.boxBlur(rendered, radius) }.onFailure { log(this, it) }.getOrNull()
            mainHandler.post {
                if (token != homeToken || blurred == null) return@post
                homeWidth = width.toFloat()
                homeHeight = height.toFloat()
                homeBitmap = blurred
                invalidateTracked()
            }
        }
    }

    private fun renderNode(node: RenderNode, width: Int, height: Int): Bitmap? {
        val reader = ImageReader.newInstance(
            width,
            height,
            PixelFormat.RGBA_8888,
            1,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT
        )
        val renderer = HardwareRenderer()
        try {
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            reader.acquireNextImage()?.use { image ->
                image.hardwareBuffer?.use { buffer ->
                    return Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB))
                        ?.copy(Bitmap.Config.ARGB_8888, true)
                }
            }
            return null
        } finally {
            renderer.destroy()
            reader.close()
        }
    }

    fun clearHome() {
        homeToken++
        if (homeBitmap == null) return
        homeBitmap = null
        invalidateTracked()
    }

    fun setDepthBlur(radius: Float, maxRadius: Float) {
        val step = maxRadius / DEPTH_LEVELS
        val level = if (step > 0f) (radius / step).roundToInt() * step else radius
        if (level == depthBlur) return
        depthBlur = level
        onOffsetsChanged()
    }

    fun isAvailable(): Boolean = !liveWallpaper && smallBase != null

    val isDepthBlurred: Boolean
        get() = depthBlur > 0f

    fun debugState(): String = listOf(
        "available=${isAvailable()}",
        "checked=$wallpaperChecked",
        "liveWallpaper=$liveWallpaper",
        "loading=$loading",
        "copyPath=$lastCopyPath",
        "decode=$lastDecode",
        "blurSamples=${synchronized(lock) { blurCache.keys.toList() }.joinToString { "${it.first}/${it.second}" }}",
        "trackedViews=${synchronized(lock) { listeners.size }}",
        "offsetX=$offsetX",
        "offsetUpdates=$offsetUpdates",
        "zoom=$zoom",
        "zoomUpdates=$zoomUpdates",
        "zoomEnabled=$zoomEnabled",
        "zoomScaleRange=$minZoomScale..$maxZoomScale",
        "depthBlur=$depthBlur",
        "source=$lastSource",
        "crop=${lastCrop?.toShortString()}",
        "cropInfo=$lastCropInfo",
        "bounds=bitmap ${lastBoundsInput[0]}x${lastBoundsInput[1]} screen ${lastBoundsInput[2]}x${lastBoundsInput[3]} " +
                "scale $lastZoomScale rect ${lastBounds.toShortString()}",
        "copyOutput=$lastCopyOutput"
    ).joinToString("; ")

    fun invalidateWallpaper(context: Context) {
        smallBase = null
        sharpBase = null
        synchronized(lock) { blurCache.clear() }
        wallpaperChecked = false
        onOffsetsChanged()
    }

    fun onOffsetsChanged() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { onOffsetsChanged() }
            return
        }
        invalidateTracked()
    }

    private fun checkWallpaper(context: Context) {
        if (wallpaperChecked) return
        synchronized(lock) {
            if (wallpaperChecked) return
            wallpaperChecked = true
        }
        liveWallpaper = runCatching { WallpaperManager.getInstance(context).wallpaperInfo != null }
            .getOrDefault(false)
        if (!liveWallpaper) load(context)
    }

    private fun load(context: Context) {
        synchronized(lock) {
            if (loading) return
            loading = true
        }

        val copy = File(context.cacheDir, WALLPAPER_COPY)
        val userId = Process.myUserHandle().hashCode()
        val uid = Process.myUid()

        val path = copy.absolutePath
        val script = "rm -f $path; cp /data/system/users/$userId/wallpaper $path && chown $uid:$uid $path && " +
                "chmod 600 $path && chcon \"\$(stat -c %C ${copy.parent})\" $path"

        val info = "/data/system/users/$userId/wallpaper_info.xml"

        lastCopyPath = path
        enqueueProxyCommand { proxy ->
            lastCopyOutput = proxy.runCommand(
                "sh -c '$script' 2>&1; [ -f $path ] || nsenter -t 1 -m -- sh -c '$script' 2>&1; ls -lZ $path 2>&1"
            ).joinToString(" / ")
            val hints = runCatching {
                cropHints(proxy.runCommand("abx2xml $info - 2>/dev/null || cat $info").joinToString(" "))
            }.getOrNull().orEmpty()
            decode(copy, context.applicationContext, hints)
        }
    }

    private fun cropHints(info: String): Map<Int, Rect> {
        lastCropInfo = Regex("""\b(\w*(?:[Cc]rop|[Ss]ample)\w*)="([^"]*)"""")
            .findAll(info)
            .joinToString(" ") { "${it.groupValues[1]}=${it.groupValues[2]}" }
            .ifEmpty { "none (${info.length} chars)" }
        return WallpaperCropper.relativeHints(info)
    }

    private fun builtInWallpaper(context: Context): Bitmap? {
        val drawable = runCatching {
            WallpaperManager.getInstance(context).getBuiltInDrawable(WallpaperManager.FLAG_SYSTEM)
        }.getOrNull() ?: return null
        (drawable as? BitmapDrawable)?.bitmap?.let { return it }

        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: return null
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: return null
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            drawable.setBounds(0, 0, width, height)
            drawable.draw(Canvas(it))
        }
    }

    private fun decode(copy: File, context: Context, hints: Map<Int, Rect>) {
        executor.execute {
            decodedConfig = configKey(context.resources.configuration)
            val result = runCatching {
                val decoded = BitmapFactory.decodeFile(copy.absolutePath)
                val crop = decoded?.takeIf { hints.isNotEmpty() }?.let { displayCrop(context, it, hints) }
                lastCrop = crop
                lastSource = decoded?.let { "file=${it.width}x${it.height} hints=${hints.size}" } ?: "builtIn"
                val bitmap = decoded?.cropTo(crop)
                    ?: builtInWallpaper(context)
                    ?: return@runCatching null
                lastSource += " used=${bitmap.width}x${bitmap.height}"
                val aspect = bitmap.width.toFloat() / bitmap.height
                val small = Bitmap.createScaledBitmap(
                    bitmap, SAMPLE_WIDTH, max(1, (SAMPLE_WIDTH / aspect).roundToInt()), true
                ).copy(Bitmap.Config.ARGB_8888, false)
                val sharp = Bitmap.createScaledBitmap(
                    bitmap, SHARP_WIDTH, max(1, (SHARP_WIDTH / aspect).roundToInt()), true
                ).copy(Bitmap.Config.ARGB_8888, false)
                small to sharp
            }.onFailure { log(this, it) }.getOrNull()
            lastDecode = result?.let { "small=${it.first.width}x${it.first.height} sharp=${it.second.width}x${it.second.height}" }
                ?: "failed (copy exists=${copy.exists()} size=${copy.length()} readable=${copy.canRead()})"

            mainHandler.post {
                loading = false
                smallBase = result?.first
                sharpBase = result?.second
                synchronized(lock) { blurCache.clear() }
                invalidateTracked()
            }
        }
    }

    private fun displayCrop(context: Context, bitmap: Bitmap, hints: Map<Int, Rect>): Rect? = runCatching {
        val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val rtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        WallpaperCropper.getCrop(
            Point(bounds.width(), bounds.height()),
            WallpaperDisplayInfo.from(context),
            Point(bitmap.width, bitmap.height),
            hints,
            rtl
        ).takeUnless { it.isEmpty }
    }.onFailure { log(this, it) }.getOrNull()

    private fun configKey(configuration: Configuration): Long =
        (configuration.orientation.toLong() shl 32) or configuration.screenWidthDp.toLong()

    fun ensureDisplay(host: View) {
        val key = configKey(host.resources.configuration)
        synchronized(lock) {
            if (decodedConfig == key || decodedConfig == UNSET_CONFIG || loading || liveWallpaper) return
            decodedConfig = UNSET_CONFIG
        }
        invalidateWallpaper(host.context)
        checkWallpaper(host.context)
    }

    private fun Bitmap.cropTo(crop: Rect?): Bitmap {
        crop ?: return this
        val left = crop.left.coerceIn(0, width - 1)
        val top = crop.top.coerceIn(0, height - 1)
        val right = crop.right.coerceIn(left + 1, width)
        val bottom = crop.bottom.coerceIn(top + 1, height)
        if (left == 0 && top == 0 && right == width && bottom == height) return this
        return Bitmap.createBitmap(this, left, top, right - left, bottom - top)
    }

    private fun frostedBitmap(radius: Float, screenWidth: Int, screenHeight: Int): Bitmap? {
        val base = sharpBase ?: return null
        val coverWidth = base.width * max(screenWidth.toFloat() / base.width, screenHeight.toFloat() / base.height)
        val (width, sampleRadius) = GlassShader.frostedSample(radius, coverWidth, base.width)
        return blurredBitmap(width, sampleRadius)
    }

    fun liquidBlur(radius: Float): Float = radius / LIQUID_BLUR_RATIO

    private fun clearBitmap(radius: Float, screenWidth: Int): Bitmap? =
        blurredBitmap(SHARP_WIDTH, (liquidBlur(radius) * SHARP_WIDTH / screenWidth).roundToInt())

    private fun blurredBitmap(width: Int, radius: Int): Bitmap? {
        val base = sharpBase ?: return null
        if (radius <= 0 && width >= base.width) return base
        val key = width to radius
        synchronized(lock) {
            blurCache[key]?.let { return it }

            if (pendingBlurs.add(key)) {
                executor.execute {
                    val blurred = runCatching { GlassShader.sampleBlur(base, min(width, base.width), radius) }
                        .onFailure { log(this, it) }.getOrNull()
                    mainHandler.post {
                        val added = synchronized(lock) {
                            pendingBlurs.remove(key)
                            if (blurred != null && base === sharpBase) {
                                blurCache[key] = blurred
                                while (blurCache.size > BLUR_CACHE_SIZE) blurCache.remove(blurCache.keys.first())
                                true
                            } else {
                                false
                            }
                        }
                        if (added) invalidateTracked()
                    }
                }
            }
            val target = GlassShader.sampleSigma(width, radius)
            var softer: Bitmap? = null
            var softerSigma = Float.MAX_VALUE
            var softest: Bitmap? = null
            var softestSigma = -1f
            for ((key, bitmap) in blurCache) {
                val sigma = GlassShader.sampleSigma(key.first, key.second)
                if (sigma >= target && sigma < softerSigma) {
                    softer = bitmap
                    softerSigma = sigma
                }
                if (sigma > softestSigma) {
                    softest = bitmap
                    softestSigma = sigma
                }
            }
            return softer ?: softest ?: base
        }
    }

    fun draw(
        host: View,
        canvas: Canvas,
        rect: RectF,
        corner: Float,
        bottomCorner: Float,
        blurRadius: Float,
        tintColor: Int,
        alpha: Float = 1f,
        liquid: Boolean = false,
        shapeDrawer: ((Paint) -> Unit)? = null,
        dimColor: Int = 0,
        home: Boolean = false,
        frostedBackdrop: Float = 0f,
        style: GlassStyle = GlassStyle.DEFAULT,
        cornerRadii: FloatArray? = null,
        deferShadow: ((RectF, FloatArray) -> Unit)? = null
    ): Boolean {
        track(host)
        checkWallpaper(host.context)
        ensureDisplay(host)
        if (!isAvailable()) return false

        val screenWidth = host.resources.displayMetrics.widthPixels
        val screenHeight = host.rootView.height.takeIf { it > 0 } ?: host.resources.displayMetrics.heightPixels
        val radius = max(blurRadius, depthBlur)
        val useLiquid = liquid && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val homeLayer = homeBitmap?.takeIf { home }
        val bitmap = homeLayer ?: when {
            useLiquid && frostedBackdrop > 0f ->
                frostedBitmap(maxOf(frostedBackdrop, depthBlur, liquidBlur(blurRadius)), screenWidth, screenHeight)

            useLiquid -> clearBitmap(radius, screenWidth)
            else -> frostedBitmap(max(radius, frostedBackdrop), screenWidth, screenHeight)
        } ?: return false

        val dim = backdropDim(host, dimColor)

        host.getLocationInWindow(location)
        val hostScale = host.cumulativeScale()

        if (cornerRadii != null) cornerRadii.copyInto(radii) else GlassShader.cornerRadii(corner, bottomCorner, radii)
        clipPath.reset()
        clipPath.addRoundRect(rect, radii, Path.Direction.CW)

        source.set(0, 0, bitmap.width, bitmap.height)
        if (homeLayer != null) {
            target.set(0f, 0f, homeWidth, homeHeight)
        } else {
            wallpaperBounds(bitmap.width, bitmap.height, screenWidth, screenHeight, target)
        }

        if (shapeDrawer != null) {
            if (useLiquid && prepareShadow(shadowBlur(host.resources.displayMetrics.density, rect), alpha, style.shadow)) shapeDrawer(shadowPaint)
            val paint = if (useLiquid) {
                liquidPaint(bitmap, rect, radii, hostScale, alpha, dim, style)
            } else {
                shapePaint.shader = wallpaperShader(bitmap, hostScale)
                shapePaint.colorFilter = GlassShader.backdropFilter(dim, style.saturation)
                shapePaint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
                shapePaint
            }
            shapeDrawer(paint)
            return true
        }

        if (useLiquid) {
            if (deferShadow != null) {
                deferShadow(rect, radii)
            } else {
                drawLiquidShadow(
                    canvas, clipPath, host.resources.displayMetrics.density, alpha, strength = style.shadow,
                    shapeKey = listOf(rect.width(), rect.height(), radii.toList())
                )
            }
            canvas.drawPath(clipPath, liquidPaint(bitmap, rect, radii, hostScale, alpha, dim, style))
            drawTint(canvas, tintColor, alpha)
            return true
        }

        canvas.save()
        canvas.clipPath(clipPath)

        canvas.scale(1f / hostScale, 1f / hostScale)
        canvas.translate(-location[0].toFloat(), -location[1].toFloat())

        bitmapPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        bitmapPaint.colorFilter = GlassShader.backdropFilter(Color.TRANSPARENT, style.saturation)
        canvas.drawBitmap(bitmap, source, target, bitmapPaint)
        canvas.restore()

        drawTint(canvas, dim, alpha)
        drawTint(canvas, tintColor, alpha)
        GlassShader.drawOutline(
            canvas, rect, radii, style.takeUnless { liquid }, alpha, host.resources.displayMetrics.density
        )
        return true
    }

    @Suppress("DEPRECATION")
    fun canvasPaint(
        host: View,
        canvas: Canvas,
        localRect: RectF,
        corner: Float,
        blurRadius: Float,
        alpha: Float,
        liquid: Boolean,
        shapePath: Path? = null,
        maskKey: Any? = null,
        maskDrawer: ((Canvas) -> Unit)? = null,
        home: Boolean = false,
        frostedBackdrop: Float = 0f,
        dimColor: Int = 0,
        style: GlassStyle = GlassStyle.DEFAULT
    ): Paint? {
        canvas.getMatrix(canvasMatrix)
        return matrixPaint(
            host, canvasMatrix, localRect, corner, blurRadius, alpha, liquid,
            shapePath, maskKey, maskDrawer, home, frostedBackdrop, dimColor, style
        )
    }

    fun matrixPaint(
        host: View,
        matrix: Matrix,
        localRect: RectF,
        corner: Float,
        blurRadius: Float,
        alpha: Float,
        liquid: Boolean,
        shapePath: Path? = null,
        maskKey: Any? = null,
        maskDrawer: ((Canvas) -> Unit)? = null,
        home: Boolean = false,
        frostedBackdrop: Float = 0f,
        dimColor: Int = 0,
        style: GlassStyle = GlassStyle.DEFAULT
    ): Paint? {
        val useLiquid = liquid && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val image = imageShader(host, matrix, blurRadius, useLiquid, home, frostedBackdrop) ?: return null

        val paint = if (useLiquid) {
            val shader = iconLiquidShader ?: RuntimeShader(GlassShader.LIQUID).also { iconLiquidShader = it }
            shader.setInputShader("image", image)
            shader.setFloatUniform("origin", localRect.left, localRect.top)
            shader.setFloatUniform("size", localRect.width(), localRect.height())
            GlassShader.setRadii(shader, corner)
            GlassShader.applyStyle(shader, localRect.width(), localRect.height(), style)
            GlassShader.setDim(shader, backdropDim(host, dimColor))
            val edge = GlassShader.edgeWidth(localRect.width(), localRect.height(), style)
            val maskEdge = min(edge, MASK_EDGE_MAX_DP * host.resources.displayMetrics.density)
            val mask = shapePath?.let { path -> shapeMask(path, localRect, edge) { it.drawPath(path, maskPaint) } }
                ?: maskDrawer?.let { shapeMask(maskKey ?: it, localRect, maskEdge, it) }
            if (mask != null) {
                shader.setInputShader("mask", mask.shader)
                shader.setFloatUniform("useMask", 1f)
                shader.setFloatUniform(
                    "maskOrigin",
                    localRect.left + mask.originX / mask.scale,
                    localRect.top + mask.originY / mask.scale
                )
                shader.setFloatUniform("maskScale", mask.scale)
                shader.setFloatUniform("maskRange", mask.range / mask.scale)
            } else {
                disableMask(shader)
            }
            iconPaint.apply {
                this.shader = shader
                colorFilter = null
            }
        } else {
            iconPaint.apply {
                this.shader = image
                colorFilter = GlassShader.backdropFilter(backdropDim(host, dimColor), style.saturation)
            }
        }
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        return paint
    }

    fun viewShader(host: View, blurRadius: Float, liquid: Boolean, home: Boolean = false): Shader? {
        viewMatrix.reset()
        return imageShader(host, viewMatrix, blurRadius, liquid, home, 0f)
    }

    fun backdropTint(host: View, dimColor: Int): Int = backdropDim(host, dimColor)

    private fun imageShader(
        host: View,
        matrix: Matrix,
        blurRadius: Float,
        useLiquid: Boolean,
        home: Boolean,
        frostedBackdrop: Float
    ): BitmapShader? {
        track(host)
        checkWallpaper(host.context)
        ensureDisplay(host)
        if (!isAvailable()) return null

        val screenWidth = host.resources.displayMetrics.widthPixels
        val screenHeight = host.rootView.height.takeIf { it > 0 } ?: host.resources.displayMetrics.heightPixels
        val radius = max(blurRadius, depthBlur)
        val homeLayer = homeBitmap?.takeIf { home }
        val bitmap = homeLayer ?: when {
            useLiquid && frostedBackdrop > 0f ->
                frostedBitmap(maxOf(frostedBackdrop, depthBlur, liquidBlur(blurRadius)), screenWidth, screenHeight)

            useLiquid -> clearBitmap(radius, screenWidth)
            else -> frostedBitmap(max(radius, frostedBackdrop), screenWidth, screenHeight)
        } ?: return null

        host.getLocationInWindow(location)
        if (!matrix.invert(canvasInverse)) return null

        shaderSource.set(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        if (homeLayer != null) {
            shaderTarget.set(0f, 0f, homeWidth, homeHeight)
        } else {
            wallpaperBounds(bitmap.width, bitmap.height, screenWidth, screenHeight, shaderTarget)
        }
        canvasShaderMatrix.setRectToRect(shaderSource, shaderTarget, Matrix.ScaleToFit.FILL)
        canvasShaderMatrix.postTranslate(-location[0].toFloat(), -location[1].toFloat())
        val hostScale = host.cumulativeScale()
        canvasShaderMatrix.postScale(1f / hostScale, 1f / hostScale)
        canvasShaderMatrix.postConcat(canvasInverse)

        return BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(canvasShaderMatrix)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun disableMask(shader: RuntimeShader) {
        shader.setInputShader("mask", emptyMaskShader)
        shader.setFloatUniform("useMask", 0f)
        shader.setFloatUniform("maskOrigin", 0f, 0f)
        shader.setFloatUniform("maskScale", 1f)
        shader.setFloatUniform("maskRange", 1f)
    }

    private fun maskBlurRadius(edge: Float): Int = max(1, (edge * MASK_BLUR).roundToInt())

    private fun maskPadding(edge: Float): Int = MASK_PADDING + maskBlurRadius(edge) * 3

    private class MaskEntry(
        val shader: BitmapShader,
        val originX: Float,
        val originY: Float,
        val scale: Float,
        val range: Float
    )

    private fun shapeMask(source: Any, bounds: RectF, edge: Float, drawer: (Canvas) -> Unit): MaskEntry {
        val bucketWidth = max(MASK_SIZE_STEP, (bounds.width() / MASK_SIZE_STEP).roundToInt() * MASK_SIZE_STEP)
        val scale = bucketWidth / max(1f, bounds.width())
        val bucketHeight = max(1, (bounds.height() * scale).roundToInt())
        val blurRadius = maskBlurRadius(edge * scale)
        val key = listOf(source, bucketWidth, bucketHeight, blurRadius)
        synchronized(lock) { maskCache[key] }?.let { return it }

        val padding = maskPadding(edge * scale)
        val sharp = Bitmap.createBitmap(bucketWidth + padding * 2, bucketHeight + padding * 2, Bitmap.Config.ALPHA_8)
        Canvas(sharp).apply {
            translate(padding.toFloat(), padding.toFloat())
            scale(scale, scale)
            translate(-bounds.left, -bounds.top)
            drawer(this)
        }
        val sigma = sqrt(blurRadius * (blurRadius + 1f))
        val blurPaint = Paint().apply {
            maskFilter = BlurMaskFilter(max(0.5f, (sigma - 0.5f) / BLUR_SIGMA_SCALE), BlurMaskFilter.Blur.NORMAL)
        }
        val offset = IntArray(2)
        val blurred = sharp.extractAlpha(blurPaint, offset)
        sharp.recycle()
        val entry = MaskEntry(
            BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                .apply { filterMode = BitmapShader.FILTER_MODE_LINEAR },
            offset[0] - padding.toFloat(),
            offset[1] - padding.toFloat(),
            scale,
            blurRadius * MASK_RAMP
        )
        synchronized(lock) {
            if (maskCache.size >= MASK_CACHE_SIZE) maskCache.remove(maskCache.keys.first())
            maskCache[key] = entry
        }
        return entry
    }

    fun pathCorner(path: Path, bounds: RectF): Float {
        if (bounds.isEmpty) return 0f
        val half = min(bounds.width(), bounds.height()) / 2f
        measureRegion.setPath(
            path,
            Region(
                bounds.left.toInt() - 1, bounds.top.toInt() - 1,
                bounds.right.toInt() + 1, bounds.bottom.toInt() + 1
            )
        )
        var inset = 0f
        while (inset < half) {
            if (measureRegion.contains((bounds.left + inset).toInt(), (bounds.top + inset).toInt())) break
            inset += 1f
        }
        return (inset / (1f - SQRT_HALF)).coerceIn(0f, half)
    }

    fun drawLiquidShadow(
        canvas: Canvas,
        path: Path,
        density: Float,
        alpha: Float = 1f,
        unitScale: Float = 1f,
        strength: Float = 1f,
        cached: Boolean = true,
        shapeKey: Any? = null
    ) {
        path.computeBounds(shadowBounds, true)
        if (shadowBounds.isEmpty) return
        val generation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) path.generationId else 0
        if (!cached || (shapeKey == null && path.isVolatile(generation))) {
            if (!prepareShadow(shadowBlur(density / unitScale, shadowBounds), alpha, strength)) return
            canvas.save()
            canvas.clipOutPath(path)
            canvas.drawPath(path, shadowPaint)
            canvas.restore()
            return
        }
        val blur = shadowBlur(density / unitScale, shadowBounds)
        val shadowAlpha = (SHADOW_ALPHA * alpha.coerceIn(0f, 1f) * strength).roundToInt().coerceIn(0, 255)
        if (shadowAlpha <= 0 || blur <= 0f) return

        @Suppress("DEPRECATION")
        canvas.getMatrix(shadowMatrix)
        shadowMatrix.getValues(shadowValues)
        val deviceScale = hypot(shadowValues[Matrix.MSCALE_X], shadowValues[Matrix.MSKEW_Y])
        val scale = (ceil(deviceScale * SHADOW_SCALE_STEPS) / SHADOW_SCALE_STEPS).coerceIn(0.25f, 4f)
        val key = listOf(
            shapeKey ?: System.identityHashCode(path), if (shapeKey == null) generation else 0,
            shadowBounds.width(), shadowBounds.height(), (blur * 8f).roundToInt(), scale
        )
        val bitmap = synchronized(lock) { shadowCache[key] } ?: renderShadow(path, blur, scale).also {
            synchronized(lock) {
                shadowCache[key] = it
                while (shadowCache.size > SHADOW_CACHE_SIZE) shadowCache.remove(shadowCache.keys.first())
            }
        }
        val padding = shadowPadding(blur)
        shadowDrawPaint.alpha = shadowAlpha
        canvas.save()
        canvas.translate(shadowBounds.left - padding, shadowBounds.top - padding)
        canvas.scale(1f / scale, 1f / scale)
        canvas.drawBitmap(bitmap, 0f, 0f, shadowDrawPaint)
        canvas.restore()
    }

    private fun Path.isVolatile(generation: Int): Boolean = synchronized(lock) {
        val state = shadowGenerations.getOrPut(this) { intArrayOf(generation, 0) }
        if (state[0] == generation) {
            state[1] = 0
        } else {
            state[0] = generation
            state[1]++
        }
        state[1] >= VOLATILE_SHADOW_CHANGES
    }

    private fun shadowPadding(blur: Float): Float = ceil(blur * (2f + SHADOW_DY_RATIO) + 2f)

    private fun renderShadow(path: Path, blur: Float, scale: Float): Bitmap {
        val padding = shadowPadding(blur)
        val width = max(1, ceil((shadowBounds.width() + padding * 2) * scale).toInt())
        val height = max(1, ceil((shadowBounds.height() + padding * 2) * scale).toInt())
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            setShadowLayer(blur, blur * SHADOW_DX_RATIO, blur * SHADOW_DY_RATIO, Color.BLACK)
        }
        Canvas(bitmap).apply {
            scale(scale, scale)
            translate(padding - shadowBounds.left, padding - shadowBounds.top)
            drawPath(path, paint)
            drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        }
        return bitmap
    }

    private fun shadowBlur(unit: Float, bounds: RectF): Float =
        max(SHADOW_BLUR_DP * unit, min(bounds.width(), bounds.height()) * SHADOW_SIZE_RATIO)

    private fun prepareShadow(blur: Float, alpha: Float, strength: Float): Boolean {
        val shadowAlpha = (SHADOW_ALPHA * alpha.coerceIn(0f, 1f) * strength).roundToInt().coerceIn(0, 255)
        if (shadowAlpha <= 0 || blur <= 0f) return false
        shadowPaint.setShadowLayer(
            blur,
            blur * SHADOW_DX_RATIO,
            blur * SHADOW_DY_RATIO,
            Color.argb(shadowAlpha, 0, 0, 0)
        )
        return true
    }

    private fun drawTint(canvas: Canvas, tintColor: Int, alpha: Float) {
        if (tintColor ushr 24 == 0) return
        tintPaint.color = tintColor
        tintPaint.alpha = ((tintColor ushr 24) * alpha.coerceIn(0f, 1f)).roundToInt()
        canvas.drawPath(clipPath, tintPaint)
    }

    private fun wallpaperShader(bitmap: Bitmap, hostScale: Float): BitmapShader {
        shaderSource.set(source)
        liquidMatrix.setRectToRect(shaderSource, target, Matrix.ScaleToFit.FILL)
        liquidMatrix.postTranslate(-location[0].toFloat(), -location[1].toFloat())
        liquidMatrix.postScale(1f / hostScale, 1f / hostScale)

        return BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(liquidMatrix)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun liquidPaint(
        bitmap: Bitmap,
        rect: RectF,
        cornerRadii: FloatArray,
        hostScale: Float,
        alpha: Float,
        dimColor: Int,
        style: GlassStyle
    ): Paint {
        val image = wallpaperShader(bitmap, hostScale)

        val shader = liquidShader ?: RuntimeShader(GlassShader.LIQUID).also { liquidShader = it }
        shader.setInputShader("image", image)
        shader.setFloatUniform("origin", rect.left, rect.top)
        shader.setFloatUniform("size", rect.width(), rect.height())
        GlassShader.setRadii(shader, cornerRadii)
        GlassShader.applyStyle(shader, rect.width(), rect.height(), style)
        GlassShader.setDim(shader, dimColor)
        disableMask(shader)

        liquidPaint.shader = shader
        liquidPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        return liquidPaint
    }

    private fun View.cumulativeScale(): Float {
        var result = scaleX
        var current = parent
        while (current is View) {
            result *= current.scaleX
            current = current.parent
        }
        return result.takeIf { it > 0f } ?: 1f
    }
}
