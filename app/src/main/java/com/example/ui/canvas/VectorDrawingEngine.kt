package com.example.ui.canvas

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import com.example.data.model.*
import java.io.File
import kotlin.math.*

class VectorDrawingEngine(
    private val context: Context,
    var isHighResExportPass: Boolean = false
) {

    companion object {
        const val CANVAS_PREVIEW_MAX_DIM = 1536
        const val EXPORT_FULL_MAX_DIM = 4096
        const val MAX_PATH_CACHE_ENTRIES = 128

        // Process-wide Typeface cache so preview/thumbnail/export instances share loaded fonts
        private val sharedTypefaceCache = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

        // Process-wide memory-bounded Bitmap LruCache (1/6th of JVM max heap, size in KB)
        private val maxCacheKb: Int = ((Runtime.getRuntime().maxMemory() / 1024L) / 6L)
            .coerceIn(16 * 1024L, 192 * 1024L)
            .toInt()

        private val sharedBitmapCache = object : android.util.LruCache<String, Bitmap>(maxCacheKb) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int {
                return (bitmap.AllocationByteCountSafe() / 1024).coerceAtLeast(1)
            }
        }

        // Negative cache for broken/unreadable URIs so missing files never stall 60-120fps draw loops
        private val failedBitmapTimestamps = java.util.concurrent.ConcurrentHashMap<String, Long>()
        private const val FAILED_URI_COOLDOWN_MS = 10_000L

        private fun Bitmap.AllocationByteCountSafe(): Int {
            return try {
                allocationByteCount
            } catch (_: Exception) {
                rowBytes * height
            }
        }

        fun sharedBitmapCacheSizeKb(): Int = sharedBitmapCache.size()

        fun sharedBitmapCacheMaxKb(): Int = sharedBitmapCache.maxSize()

        fun clearSharedBitmapCache() {
            sharedBitmapCache.evictAll()
            failedBitmapTimestamps.clear()
        }

        fun computeAdaptiveInSampleSize(outWidth: Int, outHeight: Int, reqMaxDim: Int): Int {
            var inSampleSize = 1
            if (outWidth <= 0 || outHeight <= 0 || reqMaxDim <= 0) return 1
            val maxSide = maxOf(outWidth, outHeight)
            if (maxSide > reqMaxDim) {
                val halfMax = maxSide / 2
                while ((halfMax / inSampleSize) >= reqMaxDim) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize.coerceAtLeast(1)
        }
    }

    fun getCachedTypeface(fontName: String, isBold: Boolean, isItalic: Boolean): Typeface {
        val cacheKey = "$fontName-$isBold-$isItalic"
        sharedTypefaceCache[cacheKey]?.let { return it }

        val style = when {
            isBold && isItalic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }

        // 1. Try to load custom imported font (.ttf or .otf) from confined local folder if exists
        try {
            val customFontFile = listOfNotNull(
                com.example.data.security.SafeFileUtils.resolveConfinedFontFile(context, fontName, "ttf"),
                com.example.data.security.SafeFileUtils.resolveConfinedFontFile(context, fontName, "otf")
            ).firstOrNull { it.exists() }
            if (customFontFile != null) {
                val tf = Typeface.createFromFile(customFontFile)
                val styledTf = Typeface.create(tf, style)
                sharedTypefaceCache[cacheKey] = styledTf
                return styledTf
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // 2. Try bundled Google Font resources in res/font/
        val bundledFontResId: Int? = when (fontName.lowercase().trim()) {
            "inter" -> com.example.R.font.inter
            "plus jakarta sans" -> com.example.R.font.plus_jakarta_sans
            "jetbrains mono" -> com.example.R.font.jetbrains_mono
            "playfair display" -> com.example.R.font.playfair_display
            "montserrat" -> com.example.R.font.montserrat
            "oswald" -> com.example.R.font.oswald
            "bebas neue" -> com.example.R.font.bebas_neue
            "pacifico" -> com.example.R.font.pacifico
            "lobster" -> com.example.R.font.lobster
            "abril fatface" -> com.example.R.font.abril_fatface
            "space grotesk" -> com.example.R.font.space_grotesk
            "merriweather" -> com.example.R.font.merriweather
            "lora" -> com.example.R.font.lora
            "dancing script" -> com.example.R.font.dancing_script
            "cinzel" -> com.example.R.font.cinzel
            "righteous" -> com.example.R.font.righteous
            "caveat" -> com.example.R.font.caveat
            else -> null
        }

        if (bundledFontResId != null) {
            try {
                val resTf = androidx.core.content.res.ResourcesCompat.getFont(context, bundledFontResId)
                if (resTf != null) {
                    val styled = Typeface.create(resTf, style)
                    sharedTypefaceCache[cacheKey] = styled
                    return styled
                }
            } catch (_: Exception) {
            }
        }

        // 3. Standard Android system fallback fonts
        val baseTypeface = when (fontName.lowercase()) {
            "serif", "lora", "playfair display", "merriweather", "cinzel", "abril fatface" -> Typeface.SERIF
            "monospace", "jetbrains mono" -> Typeface.MONOSPACE
            "sans", "inter", "nunito", "montserrat", "plus jakarta sans", "space grotesk", "oswald", "bebas neue", "righteous" -> Typeface.SANS_SERIF
            "dancing script", "pacifico", "lobster", "caveat", "script" -> Typeface.create("cursive", Typeface.NORMAL)
            else -> Typeface.DEFAULT
        }
        val tf = Typeface.create(baseTypeface, style)
        sharedTypefaceCache[cacheKey] = tf
        return tf
    }

    internal fun getCachedBitmap(uriString: String?, highRes: Boolean = isHighResExportPass): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        val tierSuffix = if (highRes) "@full" else "@preview"
        val cacheKey = "$uriString$tierSuffix"
        synchronized(sharedBitmapCache) {
            sharedBitmapCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return cached
                sharedBitmapCache.remove(cacheKey)
            }
        }
        val failedAt = failedBitmapTimestamps[cacheKey]
        if (failedAt != null && (System.currentTimeMillis() - failedAt) < FAILED_URI_COOLDOWN_MS) {
            return null
        }

        val targetMaxDim = if (highRes) EXPORT_FULL_MAX_DIM else CANVAS_PREVIEW_MAX_DIM
        try {
            val isDataImageUri = uriString.trimStart().startsWith("data:image/", ignoreCase = true)
            val isLocalFileRef = !isDataImageUri && (uriString.startsWith("/") || uriString.startsWith("file://", ignoreCase = true))
            val localFile = if (isLocalFileRef) {
                com.example.data.security.SafeFileUtils.resolveAllowedLocalAssetFile(context, uriString)
            } else {
                null
            }

            val bmp: Bitmap? = if (isDataImageUri) {
                val rawBytes = com.example.data.security.SafeFileUtils.decodeBoundedBase64DataImage(uriString)
                if (rawBytes != null) {
                    val boundsOpt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpt)
                    val decodeOpt = BitmapFactory.Options().apply {
                        inSampleSize = computeAdaptiveInSampleSize(boundsOpt.outWidth, boundsOpt.outHeight, targetMaxDim)
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpt)
                } else {
                    null
                }
            } else if (localFile != null) {
                val boundsOpt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(localFile.absolutePath, boundsOpt)
                val decodeOpt = BitmapFactory.Options().apply {
                    inSampleSize = computeAdaptiveInSampleSize(boundsOpt.outWidth, boundsOpt.outHeight, targetMaxDim)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeFile(localFile.absolutePath, decodeOpt)
            } else if (!isLocalFileRef) {
                val uri = Uri.parse(uriString)
                val boundsOpt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpt)
                }
                val decodeOpt = BitmapFactory.Options().apply {
                    inSampleSize = computeAdaptiveInSampleSize(boundsOpt.outWidth, boundsOpt.outHeight, targetMaxDim)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpt)
                }
            } else {
                null
            }

            if (bmp != null) {
                failedBitmapTimestamps.remove(cacheKey)
                synchronized(sharedBitmapCache) {
                    sharedBitmapCache.put(cacheKey, bmp)
                }
                return bmp
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (failedBitmapTimestamps.size > 256) failedBitmapTimestamps.clear()
        failedBitmapTimestamps[cacheKey] = System.currentTimeMillis()
        return null
    }

    /**
     * Pre-warms preview bitmaps for all image/texture layers off the UI thread so the first draw is instant.
     */
    fun prefetchLayerBitmaps(layers: List<DesignLayer>, artboardImageUri: String? = null) {
        if (!artboardImageUri.isNullOrBlank()) {
            getCachedBitmap(artboardImageUri, highRes = false)
        }
        for (layer in layers) {
            if (!layer.visible) continue
            layer.imageAssetUri?.let { getCachedBitmap(it, highRes = false) }
            layer.textureImageUri?.let { getCachedBitmap(it, highRes = false) }
        }
    }

    data class RenderFrameStats(
        val totalLayers: Int = 0,
        val cachedHits: Int = 0,
        val recordedCount: Int = 0,
        val culledCount: Int = 0,
        val gpuRenderNodeActive: Boolean = false,
        val gpuRenderEffectActive: Boolean = false
    )

    @Volatile
    var lastFrameStats: RenderFrameStats = RenderFrameStats()
        private set

    // Reusable zero-allocation scratch objects for hot frame paths
    private val scratchMatrix = Matrix()
    private val scratchMatrix3D = Matrix()
    private val scratchWarpMatrix = Matrix()
    private val scratchRectF = RectF()
    private val scratchSrcRect = Rect()
    private val scratchDestRectF = RectF()
    private val scratchCamera = android.graphics.Camera()
    private val scratchCombinedColorMatrix = ColorMatrix()
    private val scratchStepColorMatrix = ColorMatrix()
    private val scratchMatrixArray = FloatArray(20)
    private val pooledLayerCompositePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        isDither = true
    }
    private val pooledArtboardLightPaint = Paint().apply { color = 0xFFFFFFFF.toInt(); style = Paint.Style.FILL }
    private val pooledArtboardDarkPaint = Paint().apply { color = 0xFFD9DCE6.toInt(); style = Paint.Style.FILL }
    private val pooledArtboardSolidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pooledArtboardBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pooledImageDrawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pooledImageShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pooledImageStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val pooledImageClipPath = Path()
    private val pooledCubeTopPath = Path()
    private val pooledCubeLeftPath = Path()
    private val pooledCubeRightPath = Path()
    private val pooledCubeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pooledCubeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var activeAllLayersRef: List<DesignLayer> = emptyList()

    // Per-Layer GPU RenderNode Cache (API 29+, LRU capped at 64 entries) with O(1) reference-identity hit
    private class CachedLayerRenderNode(
        var lastLayerRef: DesignLayer,
        var lastContrastLevel: String,
        var lastMaximizeTextContrast: Boolean,
        val contentHash: Int,
        val pad: Float,
        val node: android.graphics.RenderNode
    )
    private val layerRenderNodeCache = object : LinkedHashMap<String, CachedLayerRenderNode>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedLayerRenderNode>?): Boolean {
            if (size > 64) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    eldest?.value?.node?.discardDisplayList()
                }
                return true
            }
            return false
        }
    }

    // Bounded LRU cache for ColorMatrixColorFilter so adjusted layers never reallocate native filters per frame
    private class CachedColorFilterEntry(
        var lastLayerRef: DesignLayer,
        val filterHash: Int,
        val filter: ColorMatrixColorFilter?
    )
    private val colorFilterCache = object : LinkedHashMap<String, CachedColorFilterEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedColorFilterEntry>?): Boolean {
            return size > 64
        }
    }

    // LRU Cache for expensive CPU pixel-pass layers (Erase Color / Gamma / Posterize / Threshold / Duotone / Software Blur)
    private data class CachedPixelBitmap(val hash: Int, val pad: Float, val bitmap: Bitmap)
    private val pixelPassBitmapCache = object : LinkedHashMap<String, CachedPixelBitmap>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedPixelBitmap>?): Boolean {
            if (size > 24) {
                eldest?.value?.bitmap?.recycle()
                return true
            }
            return false
        }
    }

    fun clearGpuCaches() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            layerRenderNodeCache.values.forEach { it.node.discardDisplayList() }
        }
        layerRenderNodeCache.clear()
        colorFilterCache.clear()
        pixelPassBitmapCache.values.forEach { it.bitmap.recycle() }
        pixelPassBitmapCache.clear()
        StudioMemoryPool.trimAll()
    }

    // High performance Path caching based on all geometry & envelope-warp parameters of a layer (bounded LRU at 128)
    private data class PathCacheKey(
        val layerId: String,
        val type: LayerType,
        val width: Float,
        val height: Float,
        val cornerRadius: Float,
        val unlinkCorners: Boolean,
        val cornerRadiusTL: Float,
        val cornerRadiusTR: Float,
        val cornerRadiusBR: Float,
        val cornerRadiusBL: Float,
        val cornerStyle: CornerStyle,
        val startAngle: Float,
        val sweepAngle: Float,
        val pieClosed: Boolean,
        val vertexRounding: Float,
        val polygonSides: Int,
        val innerRadiusRatio: Float,
        val teethCount: Int,
        val toothDepthRatio: Float,
        val holeRadiusRatio: Float,
        val scallopCount: Int,
        val puffiness: Float,
        val pathClosed: Boolean,
        val pathFillRule: PathFillRule,
        val pathNodesHash: Int,
        val envelopeWarpType: EnvelopeWarpType,
        val envelopeBend: Float,
        val envelopeDistortH: Float,
        val envelopeDistortV: Float,
        val puppetPinsHash: Int,
        val livePathEffectHash: Int,
        val shapeParamsHash: Int
    )

    private class CachedPathEntry(
        var lastLayerRef: DesignLayer,
        val key: PathCacheKey,
        val path: Path
    )

    private val pathCache = object : LinkedHashMap<String, CachedPathEntry>(MAX_PATH_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedPathEntry>?): Boolean {
            return size > MAX_PATH_CACHE_ENTRIES
        }
    }

    fun getPathCacheSize(): Int = pathCache.size

    fun buildShapePath(layer: DesignLayer): Path = getCachedPath(layer)

    fun getCachedPath(layer: DesignLayer): Path {
        val cached = pathCache[layer.id]
        // O(1) fast path: immutable DesignLayer reference match skips PathCacheKey allocation & pathNodes.hashCode()!
        if (cached != null && cached.lastLayerRef === layer) {
            return cached.path
        }
        val key = PathCacheKey(
            layerId = layer.id,
            type = layer.type,
            width = layer.width,
            height = layer.height,
            cornerRadius = layer.cornerRadius,
            unlinkCorners = layer.unlinkCorners,
            cornerRadiusTL = layer.cornerRadiusTL,
            cornerRadiusTR = layer.cornerRadiusTR,
            cornerRadiusBR = layer.cornerRadiusBR,
            cornerRadiusBL = layer.cornerRadiusBL,
            cornerStyle = layer.cornerStyle,
            startAngle = layer.startAngle,
            sweepAngle = layer.sweepAngle,
            pieClosed = layer.pieClosed,
            vertexRounding = layer.vertexRounding,
            polygonSides = layer.polygonSides,
            innerRadiusRatio = layer.innerRadiusRatio,
            teethCount = layer.teethCount,
            toothDepthRatio = layer.toothDepthRatio,
            holeRadiusRatio = layer.holeRadiusRatio,
            scallopCount = layer.scallopCount,
            puffiness = layer.puffiness,
            pathClosed = layer.pathClosed,
            pathFillRule = layer.pathFillRule,
            pathNodesHash = layer.pathNodes.hashCode(),
            envelopeWarpType = layer.envelopeWarpType,
            envelopeBend = layer.envelopeBend,
            envelopeDistortH = layer.envelopeDistortH,
            envelopeDistortV = layer.envelopeDistortV,
            puppetPinsHash = layer.puppetPins.hashCode(),
            livePathEffectHash = layer.livePathEffect.hashCode(),
            shapeParamsHash = layer.shapeParams.hashCode()
        )
        if (cached != null && cached.key == key) {
            cached.lastLayerRef = layer
            return cached.path
        }
        val basePath = ShapeMath.createPathForLayer(layer)
        val envelopePath = if (layer.envelopeWarpType != EnvelopeWarpType.NONE) {
            com.example.ui.editor.IllustratorGeometryEngine.applyEnvelopeWarpToPath(
                source = basePath,
                w = layer.width,
                h = layer.height,
                warpType = layer.envelopeWarpType,
                bend = layer.envelopeBend,
                distortH = layer.envelopeDistortH,
                distortV = layer.envelopeDistortV
            )
        } else basePath
        val deformedPath = if (layer.puppetPins.isNotEmpty()) {
            PuppetWarpAndMockupStudioEngine.deformPathByPuppetPins(
                sourcePath = envelopePath,
                w = layer.width,
                h = layer.height,
                pins = layer.puppetPins
            )
        } else envelopePath
        val finalPath = if (layer.livePathEffect.isActive()) {
            LiveAdjustmentStackEngine.applyLivePathEffect(deformedPath, layer.livePathEffect)
        } else deformedPath
        pathCache[layer.id] = CachedPathEntry(layer, key, finalPath)
        return finalPath
    }

    private var cachedNoiseBitmap: Bitmap? = null
    private var cachedNoiseShader: BitmapShader? = null
    private var cachedNoiseAlpha: Int = -1

    private fun getNoiseShader(intensity: Float): BitmapShader {
        val noiseAlpha = (intensity * 180).coerceIn(0f, 255f).toInt()
        val currentShader = cachedNoiseShader
        if (cachedNoiseBitmap != null && currentShader != null && cachedNoiseAlpha == noiseAlpha) {
            return currentShader
        }

        val noiseBmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(128 * 128)
        val random = java.util.Random()
        for (i in pixels.indices) {
            val g = random.nextInt(256)
            pixels[i] = Color.argb(noiseAlpha, g, g, g)
        }
        noiseBmp.setPixels(pixels, 0, 128, 0, 0, 128, 128)

        val shader = BitmapShader(noiseBmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        cachedNoiseBitmap?.recycle()
        cachedNoiseBitmap = noiseBmp
        cachedNoiseShader = shader
        cachedNoiseAlpha = noiseAlpha
        return shader
    }

    /**
     * Shared artboard backdrop renderer supporting Solid, Linear Gradient, Photo, and Transparent Checkerboard.
     */
    fun drawArtboardBackground(
        canvas: Canvas,
        width: Float,
        height: Float,
        bgType: ArtboardBackgroundType,
        color: Int,
        colorEnd: Int = 0xFF3D5AFE.toInt(),
        gradientAngle: Float = 135f,
        imageUri: String? = null,
        drawCheckerboard: Boolean = true
    ) {
        scratchRectF.set(0f, 0f, width, height)
        when (bgType) {
            ArtboardBackgroundType.TRANSPARENT -> {
                if (drawCheckerboard) {
                    canvas.save()
                    canvas.clipRect(scratchRectF)
                    canvas.drawRect(scratchRectF, pooledArtboardLightPaint)
                    val tile = (minOf(width, height) / 28f).coerceIn(14f, 36f)
                    var y = 0f
                    var row = 0
                    while (y < height) {
                        var x = if (row % 2 == 0) 0f else tile
                        while (x < width) {
                            canvas.drawRect(x, y, minOf(x + tile, width), minOf(y + tile, height), pooledArtboardDarkPaint)
                            x += tile * 2f
                        }
                        y += tile
                        row++
                    }
                    canvas.restore()
                }
            }
            ArtboardBackgroundType.GRADIENT -> {
                val rad = Math.toRadians(gradientAngle.toDouble())
                val cx = width / 2f
                val cy = height / 2f
                val halfDiag = hypot(width.toDouble(), height.toDouble()).toFloat() / 2f
                val dx = cos(rad).toFloat() * halfDiag
                val dy = sin(rad).toFloat() * halfDiag
                pooledArtboardSolidPaint.shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, color, colorEnd, Shader.TileMode.CLAMP)
                canvas.drawRect(scratchRectF, pooledArtboardSolidPaint)
                pooledArtboardSolidPaint.shader = null
            }
            ArtboardBackgroundType.IMAGE -> {
                val bmp = getCachedBitmap(imageUri)
                if (bmp != null) {
                    canvas.save()
                    canvas.clipRect(scratchRectF)
                    val scale = maxOf(width / bmp.width.toFloat(), height / bmp.height.toFloat())
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val left = (width - drawW) / 2f
                    val top = (height - drawH) / 2f
                    scratchDestRectF.set(left, top, left + drawW, top + drawH)
                    canvas.drawBitmap(bmp, null, scratchDestRectF, pooledArtboardBitmapPaint)
                    canvas.restore()
                } else {
                    pooledArtboardSolidPaint.shader = null
                    pooledArtboardSolidPaint.color = color
                    canvas.drawRect(scratchRectF, pooledArtboardSolidPaint)
                }
            }
            ArtboardBackgroundType.SOLID -> {
                pooledArtboardSolidPaint.shader = null
                pooledArtboardSolidPaint.color = color
                canvas.drawRect(scratchRectF, pooledArtboardSolidPaint)
            }
        }
    }

    private fun setColorMatrixArray(
        m0: Float, m1: Float, m2: Float, m3: Float, m4: Float,
        m5: Float, m6: Float, m7: Float, m8: Float, m9: Float,
        m10: Float, m11: Float, m12: Float, m13: Float, m14: Float,
        m15: Float, m16: Float, m17: Float, m18: Float, m19: Float
    ): ColorMatrix {
        val a = scratchMatrixArray
        a[0] = m0; a[1] = m1; a[2] = m2; a[3] = m3; a[4] = m4
        a[5] = m5; a[6] = m6; a[7] = m7; a[8] = m8; a[9] = m9
        a[10] = m10; a[11] = m11; a[12] = m12; a[13] = m13; a[14] = m14
        a[15] = m15; a[16] = m16; a[17] = m17; a[18] = m18; a[19] = m19
        scratchStepColorMatrix.set(a)
        return scratchStepColorMatrix
    }

    private fun buildColorFilter(layer: DesignLayer): ColorMatrixColorFilter? {
        val cachedEntry = colorFilterCache[layer.id]
        if (cachedEntry != null && cachedEntry.lastLayerRef === layer) {
            return cachedEntry.filter
        }

        val hasHue = abs(layer.filterHue) > 0.5f
        val effectiveSat = (layer.filterSaturation + layer.adjVibrance * 0.65f).coerceIn(0f, 2.5f)
        val hasSat = abs(effectiveSat - 1f) > 0.01f
        val hasBright = abs(layer.filterBrightness) > 0.5f
        val hasContrast = abs(layer.filterContrast - 1f) > 0.01f
        val hasExposure = abs(layer.adjExposure) > 0.01f
        val hasTempTint = abs(layer.adjTemperature) > 0.5f || abs(layer.adjTint) > 0.5f
        val hasLevels = layer.levelsBlack > 0.5f || layer.levelsWhite < 254.5f
        val hasLinearCreative = layer.creativeFilterType == CreativeFilterType.INVERT ||
            layer.creativeFilterType == CreativeFilterType.SEPIA ||
            layer.creativeFilterType == CreativeFilterType.BLACK_AND_WHITE

        if (!hasHue && !hasSat && !hasBright && !hasContrast && !hasExposure && !hasTempTint && !hasLevels && !hasLinearCreative) {
            colorFilterCache[layer.id] = CachedColorFilterEntry(layer, 0, null)
            return null
        }

        var fh = java.lang.Float.floatToIntBits(layer.filterHue)
        fh = 31 * fh + java.lang.Float.floatToIntBits(effectiveSat)
        fh = 31 * fh + java.lang.Float.floatToIntBits(layer.filterBrightness)
        fh = 31 * fh + java.lang.Float.floatToIntBits(layer.filterContrast)
        fh = 31 * fh + java.lang.Float.floatToIntBits(layer.adjExposure)
        fh = 31 * fh + java.lang.Float.floatToIntBits(layer.adjTemperature)
        fh = 31 * fh + java.lang.Float.floatToIntBits(layer.adjTint)
        fh = 31 * fh + java.lang.Float.floatToIntBits(layer.levelsBlack)
        fh = 31 * fh + java.lang.Float.floatToIntBits(layer.levelsWhite)
        fh = 31 * fh + layer.creativeFilterType.ordinal
        if (cachedEntry != null && cachedEntry.filterHash == fh && cachedEntry.filter != null) {
            cachedEntry.lastLayerRef = layer
            return cachedEntry.filter
        }

        val combined = scratchCombinedColorMatrix
        combined.reset()

        if (hasExposure) {
            val gain = 2.0.pow(layer.adjExposure.coerceIn(-2f, 2f).toDouble()).toFloat()
            combined.postConcat(
                setColorMatrixArray(
                    gain, 0f, 0f, 0f, 0f,
                    0f, gain, 0f, 0f, 0f,
                    0f, 0f, gain, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }

        if (hasTempTint) {
            val temp = (layer.adjTemperature / 100f).coerceIn(-1f, 1f)
            val tint = (layer.adjTint / 100f).coerceIn(-1f, 1f)
            val rScale = (1f + temp * 0.25f + tint * 0.12f).coerceIn(0.4f, 1.8f)
            val gScale = (1f - tint * 0.22f).coerceIn(0.4f, 1.8f)
            val bScale = (1f - temp * 0.25f + tint * 0.12f).coerceIn(0.4f, 1.8f)
            combined.postConcat(
                setColorMatrixArray(
                    rScale, 0f, 0f, 0f, temp * 12f,
                    0f, gScale, 0f, 0f, -tint * 10f,
                    0f, 0f, bScale, 0f, -temp * 12f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }

        if (hasLevels) {
            val blk = layer.levelsBlack.coerceIn(0f, 240f)
            val wht = layer.levelsWhite.coerceIn(blk + 5f, 255f)
            val scale = 255f / (wht - blk)
            val off = -blk * scale
            combined.postConcat(
                setColorMatrixArray(
                    scale, 0f, 0f, 0f, off,
                    0f, scale, 0f, 0f, off,
                    0f, 0f, scale, 0f, off,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }

        if (hasSat) {
            scratchStepColorMatrix.setSaturation(effectiveSat)
            combined.postConcat(scratchStepColorMatrix)
        }

        if (hasHue) {
            val angle = Math.toRadians(layer.filterHue.toDouble())
            val cosVal = cos(angle).toFloat()
            val sinVal = sin(angle).toFloat()
            val lumR = 0.213f
            val lumG = 0.715f
            val lumB = 0.072f
            combined.postConcat(
                setColorMatrixArray(
                    lumR + cosVal * (1 - lumR) + sinVal * (-lumR), lumG + cosVal * (-lumG) + sinVal * (-lumG), lumB + cosVal * (-lumB) + sinVal * (1 - lumB), 0f, 0f,
                    lumR + cosVal * (-lumR) + sinVal * (0.143f), lumG + cosVal * (1 - lumG) + sinVal * (0.140f), lumB + cosVal * (-lumB) + sinVal * (-0.283f), 0f, 0f,
                    lumR + cosVal * (-lumR) + sinVal * (-(1 - lumR)), lumG + cosVal * (-lumG) + sinVal * (lumG), lumB + cosVal * (1 - lumB) + sinVal * (lumB), 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }

        if (hasContrast || hasBright) {
            val c = layer.filterContrast.coerceIn(0.2f, 2.5f)
            val translate = (-0.5f * c + 0.5f) * 255f + (layer.filterBrightness * 2.55f)
            combined.postConcat(
                setColorMatrixArray(
                    c, 0f, 0f, 0f, translate,
                    0f, c, 0f, 0f, translate,
                    0f, 0f, c, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }

        when (layer.creativeFilterType) {
            CreativeFilterType.INVERT -> {
                combined.postConcat(
                    setColorMatrixArray(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            CreativeFilterType.SEPIA -> {
                combined.postConcat(
                    setColorMatrixArray(
                        0.393f, 0.769f, 0.189f, 0f, 0f,
                        0.349f, 0.686f, 0.168f, 0f, 0f,
                        0.272f, 0.534f, 0.131f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            CreativeFilterType.BLACK_AND_WHITE -> {
                scratchStepColorMatrix.setSaturation(0f)
                combined.postConcat(scratchStepColorMatrix)
            }
            else -> Unit
        }

        val built = ColorMatrixColorFilter(combined)
        colorFilterCache[layer.id] = CachedColorFilterEntry(layer, fh, built)
        return built
    }

    private var frameTotalLayers = 0
    private var frameCachedHits = 0
    private var frameRecordedCount = 0
    private var frameCulledCount = 0
    private var frameGpuNodeUsed = false
    private var frameGpuEffectUsed = false

    private fun computeLayerVisualContentHash(
        layer: DesignLayer,
        contrastLevel: String,
        maximizeTextContrast: Boolean
    ): Int {
        // Excludes x, y, rotation, scaleX, scaleY, opacity so transforming a layer hits the GPU cache!
        val canonical = layer.copy(
            x = 0f, y = 0f, rotation = 0f, scaleX = 1f, scaleY = 1f, opacity = 1f
        )
        var h = canonical.hashCode()
        h = 31 * h + contrastLevel.hashCode()
        h = 31 * h + maximizeTextContrast.hashCode()
        return h
    }

    private fun isLayerOutsideViewport(layer: DesignLayer, viewport: RectF?): Boolean {
        if (viewport == null) return false
        val margin = maxOf(
            layer.width,
            layer.height,
            layer.depth3D * 2f,
            layer.shadowBlur * 2.5f + maxOf(abs(layer.shadowOffsetX), abs(layer.shadowOffsetY)),
            layer.gaussianBlurRadius * 3f,
            layer.strokeWidth * 2f,
            120f
        ) * maxOf(abs(layer.scaleX), abs(layer.scaleY), 1f)
        scratchRectF.set(
            layer.x - margin,
            layer.y - margin,
            layer.x + layer.width + margin,
            layer.y + layer.height + margin
        )
        return !RectF.intersects(scratchRectF, viewport)
    }

    private fun stripGradingForBeforeView(layers: List<DesignLayer>): List<DesignLayer> {
        return layers.mapNotNull { layer ->
            if (layer.type == LayerType.ADJUSTMENT) {
                null
            } else {
                layer.copy(
                    adjExposure = 0f,
                    adjTemperature = 0f,
                    adjTint = 0f,
                    adjVibrance = 0f,
                    levelsBlack = 0f,
                    levelsGamma = 1f,
                    levelsWhite = 255f,
                    toneCurveRgb = emptyList(),
                    toneCurveR = emptyList(),
                    toneCurveG = emptyList(),
                    toneCurveB = emptyList(),
                    colorBalanceShadows = ColorBalanceTriple(),
                    colorBalanceMidtones = ColorBalanceTriple(),
                    colorBalanceHighlights = ColorBalanceTriple(),
                    filterHue = 0f,
                    filterSaturation = 1f,
                    filterBrightness = 0f,
                    filterContrast = 1f,
                    creativeFilterType = CreativeFilterType.NONE,
                    vignetteStrength = 0f,
                    grainAmount = 0f,
                    sharpenAmount = 0f,
                    motionBlurRadius = 0f,
                    radialBlurAmount = 0f,
                    gaussianBlurRadius = 0f,
                    colorOverlayEnabled = false
                ).copy(
                    gradientOverlayEnabled = false,
                    patternOverlayEnabled = false
                ).withSnapseed(SnapseedLayerConfig()).updateProStyle {
                    copy(
                        liveHslTone = LiveHslAndToneConfig(),
                        noiseType = NoiseType.FILM_GRAIN,
                        noiseScale = 1f,
                        noiseMonochrome = true
                    )
                }
            }
        }
    }

    fun render(
        canvas: Canvas,
        layers: List<DesignLayer>,
        selectedIds: Set<String>,
        canvasZoom: Float,
        activeToolType: Any,
        gpuShadersEnabled: Boolean = true,
        contrastLevel: String = "default",
        maximizeTextContrast: Boolean = false,
        wireframeMode: Boolean = false,
        viewportRectCanvas: RectF? = null,
        beforeAfterSplitX: Float? = null
    ) {
        if (beforeAfterSplitX != null && !wireframeMode) {
            val split = beforeAfterSplitX
            canvas.save()
            canvas.clipRect(-100000f, -100000f, split, 100000f)
            render(
                canvas = canvas,
                layers = stripGradingForBeforeView(layers),
                selectedIds = selectedIds,
                canvasZoom = canvasZoom,
                activeToolType = activeToolType,
                gpuShadersEnabled = gpuShadersEnabled,
                contrastLevel = contrastLevel,
                maximizeTextContrast = maximizeTextContrast,
                wireframeMode = false,
                viewportRectCanvas = viewportRectCanvas,
                beforeAfterSplitX = null
            )
            canvas.restore()

            canvas.save()
            canvas.clipRect(split, -100000f, 100000f, 100000f)
            render(
                canvas = canvas,
                layers = layers,
                selectedIds = selectedIds,
                canvasZoom = canvasZoom,
                activeToolType = activeToolType,
                gpuShadersEnabled = gpuShadersEnabled,
                contrastLevel = contrastLevel,
                maximizeTextContrast = maximizeTextContrast,
                wireframeMode = false,
                viewportRectCanvas = viewportRectCanvas,
                beforeAfterSplitX = null
            )
            canvas.restore()
            return
        }

        activeAllLayersRef = layers
        frameTotalLayers = 0
        frameCachedHits = 0
        frameRecordedCount = 0
        frameCulledCount = 0
        frameGpuNodeUsed = false
        frameGpuEffectUsed = false

        // Draw layers from bottom to top (index 0 is bottom-most, or group order)
        val topColors = layers.filter { it.groupId == null }
        val hasAdjustmentLayers = !wireframeMode && topColors.any { it.type == LayerType.ADJUSTMENT && it.visible }

        if (hasAdjustmentLayers) {
            // Render through an offscreen canvas buffer when Photoshop Adjustment Layers exist
            // so each Adjustment Layer grades ALL visible artwork rendered underneath it!
            val bounds = canvas.clipBounds
            val bw = bounds.width().coerceIn(64, 1600)
            val bh = bounds.height().coerceIn(64, 1600)
            val compBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val compCanvas = Canvas(compBmp)
            compCanvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
            // Seed with existing canvas background via transparent pass; adjustment applies to composite layers below
            var idx = 0
            while (idx < topColors.size) {
                val layer = topColors[idx]
                if (layer.type == LayerType.ADJUSTMENT && layer.visible) {
                    applyAdjustmentLayerToBitmap(compBmp, layer)
                    frameTotalLayers++
                    idx++
                    continue
                }
                val chainEnd = findClippingChainEnd(topColors, idx)
                if (chainEnd > idx) {
                    val clippedList = topColors.subList(idx + 1, chainEnd + 1)
                    renderClippingChain(
                        targetCanvas = compCanvas,
                        baseLayer = layer,
                        clippedLayers = clippedList,
                        allLayers = layers,
                        canvasZoom = canvasZoom,
                        gpuShadersEnabled = gpuShadersEnabled,
                        contrastLevel = contrastLevel,
                        maximizeTextContrast = maximizeTextContrast,
                        viewportRectCanvas = viewportRectCanvas
                    )
                    renderIntertwineOverPassForUpperLayer(
                        targetCanvas = compCanvas,
                        siblings = topColors,
                        upperIndex = idx,
                        allLayers = layers,
                        canvasZoom = canvasZoom,
                        gpuShadersEnabled = gpuShadersEnabled,
                        contrastLevel = contrastLevel,
                        maximizeTextContrast = maximizeTextContrast,
                        viewportRectCanvas = viewportRectCanvas
                    )
                    idx = chainEnd + 1
                } else {
                    renderLayerInternal(compCanvas, layer, layers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, false, viewportRectCanvas)
                    renderIntertwineOverPassForUpperLayer(
                        targetCanvas = compCanvas,
                        siblings = topColors,
                        upperIndex = idx,
                        allLayers = layers,
                        canvasZoom = canvasZoom,
                        gpuShadersEnabled = gpuShadersEnabled,
                        contrastLevel = contrastLevel,
                        maximizeTextContrast = maximizeTextContrast,
                        viewportRectCanvas = viewportRectCanvas
                    )
                    idx++
                }
            }
            val blitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(compBmp, bounds.left.toFloat(), bounds.top.toFloat(), blitPaint)
            compBmp.recycle()
        } else {
            var i = 0
            while (i < topColors.size) {
                val layer = topColors[i]
                if (layer.type == LayerType.ADJUSTMENT) {
                    if (wireframeMode && layer.visible) {
                        val wireP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = 0xFFAB47BC.toInt()
                            style = Paint.Style.STROKE
                            strokeWidth = 2f
                            pathEffect = DashPathEffect(floatArrayOf(10f, 6f), 0f)
                        }
                        canvas.drawRect(layer.x, layer.y, layer.x + layer.width, layer.y + layer.height, wireP)
                    }
                    i++
                    continue
                }
                val chainEnd = if (!wireframeMode) findClippingChainEnd(topColors, i) else i

                if (chainEnd == i && !layer.isGroup && isLayerOutsideViewport(layer, viewportRectCanvas)) {
                    frameTotalLayers++
                    frameCulledCount++
                    i++
                    continue
                }

                if (chainEnd > i) {
                    val clippedList = topColors.subList(i + 1, chainEnd + 1)
                    renderClippingChain(
                        targetCanvas = canvas,
                        baseLayer = layer,
                        clippedLayers = clippedList,
                        allLayers = layers,
                        canvasZoom = canvasZoom,
                        gpuShadersEnabled = gpuShadersEnabled,
                        contrastLevel = contrastLevel,
                        maximizeTextContrast = maximizeTextContrast,
                        viewportRectCanvas = viewportRectCanvas
                    )
                    if (!wireframeMode) {
                        renderIntertwineOverPassForUpperLayer(
                            targetCanvas = canvas,
                            siblings = topColors,
                            upperIndex = i,
                            allLayers = layers,
                            canvasZoom = canvasZoom,
                            gpuShadersEnabled = gpuShadersEnabled,
                            contrastLevel = contrastLevel,
                            maximizeTextContrast = maximizeTextContrast,
                            viewportRectCanvas = viewportRectCanvas
                        )
                    }
                    i = chainEnd + 1
                } else {
                    renderLayerInternal(canvas, layer, layers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, wireframeMode, viewportRectCanvas)
                    if (!wireframeMode) {
                        renderIntertwineOverPassForUpperLayer(
                            targetCanvas = canvas,
                            siblings = topColors,
                            upperIndex = i,
                            allLayers = layers,
                            canvasZoom = canvasZoom,
                            gpuShadersEnabled = gpuShadersEnabled,
                            contrastLevel = contrastLevel,
                            maximizeTextContrast = maximizeTextContrast,
                            viewportRectCanvas = viewportRectCanvas
                        )
                    }
                    i++
                }
            }
        }

        lastFrameStats = RenderFrameStats(
            totalLayers = frameTotalLayers,
            cachedHits = frameCachedHits,
            recordedCount = frameRecordedCount,
            culledCount = frameCulledCount,
            gpuRenderNodeActive = frameGpuNodeUsed,
            gpuRenderEffectActive = frameGpuEffectUsed
        )
    }

    /**
     * Live Intertwine & Overlap Weaving Over-Pass:
     * After [siblings] at [upperIndex] finishes rendering, checks if any lower layer (`lowerIdx < upperIndex`)
     * or the upper layer itself defines active [com.example.data.model.IntertwineWeaveZone] regions that overlap both layers.
     * For each matching weave zone, clips the canvas to the circular tap zone or freehand lasso polygon,
     * draws an optional 3D crossing contact shadow, and re-renders the lower layer OVER the upper layer non-destructively.
     */
    private fun renderIntertwineOverPassForUpperLayer(
        targetCanvas: Canvas,
        siblings: List<DesignLayer>,
        upperIndex: Int,
        allLayers: List<DesignLayer>,
        canvasZoom: Float,
        gpuShadersEnabled: Boolean,
        contrastLevel: String,
        maximizeTextContrast: Boolean,
        viewportRectCanvas: RectF?
    ) {
        if (upperIndex <= 0 || upperIndex >= siblings.size) return
        val upperLayer = siblings[upperIndex]
        if (!upperLayer.visible || upperLayer.type == LayerType.ADJUSTMENT) return
        val upperRect = EnvelopeWarpAndPerspectiveEngine.computeLayerExpandedArtboardRect(upperLayer)

        for (lowerIdx in 0 until upperIndex) {
            val lowerLayer = siblings[lowerIdx]
            if (!lowerLayer.visible || lowerLayer.type == LayerType.ADJUSTMENT) continue
            val lowerRect = EnvelopeWarpAndPerspectiveEngine.computeLayerExpandedArtboardRect(lowerLayer)
            if (!RectF.intersects(lowerRect, upperRect)) continue

            val isLikelyBackground = lowerLayer.type == LayerType.RECTANGLE &&
                lowerLayer.groupId == null &&
                lowerIdx == 0 &&
                lowerLayer.width * lowerLayer.height >= (upperRect.width() * upperRect.height() * 2.5f) &&
                lowerLayer.width >= 600f && lowerLayer.height >= 600f

            // Collect active weave zones from either the lower layer (targeting upperLayer or any upper layer)
            // or from upperLayer (so tapping/lassoing while either overlapping layer is selected works seamlessly!)
            // Guard: when targetOverLayerId is null on upperLayer (e.g., tapping a Text layer over a background),
            // never paint a full-canvas background rect on top of the text!
            val matchingZones = buildList {
                for (z in lowerLayer.intertwineZones) {
                    if (z.invertOrder && (z.targetOverLayerId == null || z.targetOverLayerId == upperLayer.id)) {
                        add(z to lowerLayer.intertwineContactShadow)
                    }
                }
                for (z in upperLayer.intertwineZones) {
                    val targetsLowerExplicitly = z.targetOverLayerId == lowerLayer.id
                    val targetsLowerImplicitly = z.targetOverLayerId == null && !isLikelyBackground
                    if (z.invertOrder && (targetsLowerExplicitly || targetsLowerImplicitly)) {
                        add(z to upperLayer.intertwineContactShadow)
                    }
                }
            }
            if (matchingZones.isEmpty()) continue

            for ((zone, shadowStrength) in matchingZones) {
                val zoneBounds = EnvelopeWarpAndPerspectiveEngine.computeIntertwineZoneBounds(zone)
                if (!RectF.intersects(zoneBounds, upperRect) || !RectF.intersects(zoneBounds, lowerRect)) continue

                val zonePath = EnvelopeWarpAndPerspectiveEngine.buildIntertwineZoneClipPath(zone)
                val layerAlpha = (lowerLayer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
                if (shadowStrength > 0.01f) {
                    EnvelopeWarpAndPerspectiveEngine.drawIntertwineContactShadow(
                        canvas = targetCanvas,
                        zone = zone,
                        zonePath = zonePath,
                        intensity = shadowStrength,
                        alpha = layerAlpha
                    )
                }
                targetCanvas.save()
                targetCanvas.clipPath(zonePath)
                renderLayerInternal(
                    canvas = targetCanvas,
                    layer = lowerLayer,
                    allLayers = allLayers,
                    canvasZoom = canvasZoom,
                    gpuShadersEnabled = gpuShadersEnabled,
                    contrastLevel = contrastLevel,
                    maximizeTextContrast = maximizeTextContrast,
                    wireframeMode = false,
                    viewportRectCanvas = viewportRectCanvas
                )
                targetCanvas.restore()
            }
        }
    }

    /**
     * Returns the last sibling index in a consecutive clipping chain anchored at [baseIndex],
     * or [baseIndex] if no upper sibling clips to `siblings[baseIndex]`.
     */
    private fun findClippingChainEnd(siblings: List<DesignLayer>, baseIndex: Int): Int {
        val base = siblings[baseIndex]
        if (!base.visible || base.type == LayerType.ADJUSTMENT) return baseIndex
        var end = baseIndex
        var j = baseIndex + 1
        while (j < siblings.size) {
            val candidate = siblings[j]
            if (candidate.type == LayerType.ADJUSTMENT) break
            val clipsToBase = candidate.clipToBelow || (j == baseIndex + 1 && base.isClippingMask)
            if (clipsToBase) {
                end = j
                j++
            } else {
                break
            }
        }
        return end
    }

    /**
     * Renders a Photoshop/Illustrator multi-layer clipping chain (`baseLayer` + 1..N `clippedLayers`)
     * supporting Vector Path Contour, Alpha Matte, Inverted Alpha Matte, Luma Matte, and Inverted Luma Matte.
     */
    private fun renderClippingChain(
        targetCanvas: Canvas,
        baseLayer: DesignLayer,
        clippedLayers: List<DesignLayer>,
        allLayers: List<DesignLayer>,
        canvasZoom: Float,
        gpuShadersEnabled: Boolean,
        contrastLevel: String,
        maximizeTextContrast: Boolean,
        viewportRectCanvas: RectF? = null
    ) {
        val visibleClipped = clippedLayers.filter { it.visible && it.type != LayerType.ADJUSTMENT }
        if (visibleClipped.isEmpty()) {
            renderLayerInternal(targetCanvas, baseLayer, allLayers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, false, viewportRectCanvas)
            return
        }

        // Fast vector contour clipping path when all clipped layers explicitly use VECTOR_CONTOUR on a vector shape base
        val canUseFastVectorClip = visibleClipped.all { it.clippingMatteMode == ClippingMatteMode.VECTOR_CONTOUR } &&
            baseLayer.type != LayerType.TEXT &&
            baseLayer.type != LayerType.IMAGE &&
            !baseLayer.isGroup

        if (canUseFastVectorClip) {
            renderLayerInternal(targetCanvas, baseLayer, allLayers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, false, viewportRectCanvas)
            val prevPath = getCachedPath(baseLayer)
            val m = Matrix()
            val prevPivotX = baseLayer.x + baseLayer.width * baseLayer.pivotX
            val prevPivotY = baseLayer.y + baseLayer.height * baseLayer.pivotY
            m.postTranslate(-baseLayer.width * baseLayer.pivotX, -baseLayer.height * baseLayer.pivotY)
            m.postScale(baseLayer.scaleX, baseLayer.scaleY)
            m.postRotate(baseLayer.rotation)
            m.postTranslate(prevPivotX, prevPivotY)
            val transformPath = Path(prevPath)
            transformPath.transform(m)

            for (clipped in visibleClipped) {
                targetCanvas.save()
                targetCanvas.clipPath(transformPath)
                renderLayerInternal(targetCanvas, clipped, allLayers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, false, viewportRectCanvas)
                targetCanvas.restore()
            }
            return
        }

        // Pixel-accurate Alpha / Inverted Alpha / Luma / Inverted Luma Track Matte Compositor
        // Works for live styled Text, transparent PNG cutouts, AND vector shapes/gradients
        val chainLayers = listOf(baseLayer) + visibleClipped
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (l in chainLayers) {
            val pad = maxOf(l.strokeWidth * 2f, l.depth3D * 1.5f, l.shadowBlur * 2f, 48f)
            val halfW = l.width * maxOf(abs(l.scaleX), 1f) * 0.75f + pad
            val halfH = l.height * maxOf(abs(l.scaleY), 1f) * 0.75f + pad
            val cx = l.x + l.width * 0.5f
            val cy = l.y + l.height * 0.5f
            minX = minOf(minX, cx - halfW)
            minY = minOf(minY, cy - halfH)
            maxX = maxOf(maxX, cx + halfW)
            maxY = maxOf(maxY, cy + halfH)
        }
        val rawW = (maxX - minX).coerceAtLeast(16f)
        val rawH = (maxY - minY).coerceAtLeast(16f)
        val maxBuf = 1400f
        val bufScale = minOf(1f, maxBuf / maxOf(rawW, rawH))
        val bw = (rawW * bufScale).roundToInt().coerceIn(16, 1400)
        val bh = (rawH * bufScale).roundToInt().coerceIn(16, 1400)

        try {
            val baseBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val baseCan = Canvas(baseBmp)
            baseCan.scale(bufScale, bufScale)
            baseCan.translate(-minX, -minY)
            renderLayerInternal(baseCan, baseLayer, allLayers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, false, null)

            // Start composite with base layer pixels when standard ALPHA_MATTE / VECTOR_CONTOUR is used;
            // for inverted or luma track mattes, the base layer acts purely as the matte template.
            val primaryMode = visibleClipped.first().clippingMatteMode
            val keepBaseUnderneath = primaryMode == ClippingMatteMode.ALPHA_MATTE || primaryMode == ClippingMatteMode.VECTOR_CONTOUR
            val clipBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val clipCan = Canvas(clipBmp)

            val useZeroCopyMatte = com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap
            if (useZeroCopyMatte) {
                val outBmp = if (keepBaseUnderneath) {
                    baseBmp.copy(Bitmap.Config.ARGB_8888, true)
                } else {
                    Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                }
                var allNativeOk = true
                for (clipped in visibleClipped) {
                    clipBmp.eraseColor(Color.TRANSPARENT)
                    val sc = clipCan.save()
                    clipCan.scale(bufScale, bufScale)
                    clipCan.translate(-minX, -minY)
                    renderLayerInternal(clipCan, clipped, allLayers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, false, null)
                    clipCan.restoreToCount(sc)

                    val modeOrd = when (clipped.clippingMatteMode) {
                        ClippingMatteMode.ALPHA_MATTE, ClippingMatteMode.VECTOR_CONTOUR ->
                            com.example.nativecore.NativePixelVectBridge.MATTE_ALPHA
                        ClippingMatteMode.INVERTED_ALPHA_MATTE ->
                            com.example.nativecore.NativePixelVectBridge.MATTE_INVERTED_ALPHA
                        ClippingMatteMode.LUMA_MATTE ->
                            com.example.nativecore.NativePixelVectBridge.MATTE_LUMA
                        ClippingMatteMode.INVERTED_LUMA_MATTE ->
                            com.example.nativecore.NativePixelVectBridge.MATTE_INVERTED_LUMA
                    }
                    if (!com.example.nativecore.NativePixelVectBridge.tryCompositeMatteBitmaps(
                            baseBitmap = baseBmp,
                            clipBitmap = clipBmp,
                            outMutableBitmap = outBmp,
                            modeOrd = modeOrd
                        )
                    ) {
                        allNativeOk = false
                        break
                    }
                }
                if (allNativeOk) {
                    clipBmp.recycle()
                    val blitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    targetCanvas.drawBitmap(
                        outBmp,
                        Rect(0, 0, bw, bh),
                        RectF(minX, minY, minX + rawW, minY + rawH),
                        blitPaint
                    )
                    outBmp.recycle()
                    baseBmp.recycle()
                    return
                }
                outBmp.recycle()
            }

            val basePixels = IntArray(bw * bh)
            baseBmp.getPixels(basePixels, 0, bw, 0, 0, bw, bh)
            val outPixels = if (keepBaseUnderneath) basePixels.clone() else IntArray(bw * bh)
            val clipPixels = IntArray(bw * bh)

            for (clipped in visibleClipped) {
                clipBmp.eraseColor(Color.TRANSPARENT)
                val sc = clipCan.save()
                clipCan.scale(bufScale, bufScale)
                clipCan.translate(-minX, -minY)
                renderLayerInternal(clipCan, clipped, allLayers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, false, null)
                clipCan.restoreToCount(sc)

                clipBmp.getPixels(clipPixels, 0, bw, 0, 0, bw, bh)
                val mode = clipped.clippingMatteMode
                val modeOrd = when (mode) {
                    ClippingMatteMode.ALPHA_MATTE, ClippingMatteMode.VECTOR_CONTOUR ->
                        com.example.nativecore.NativePixelVectBridge.MATTE_ALPHA
                    ClippingMatteMode.INVERTED_ALPHA_MATTE ->
                        com.example.nativecore.NativePixelVectBridge.MATTE_INVERTED_ALPHA
                    ClippingMatteMode.LUMA_MATTE ->
                        com.example.nativecore.NativePixelVectBridge.MATTE_LUMA
                    ClippingMatteMode.INVERTED_LUMA_MATTE ->
                        com.example.nativecore.NativePixelVectBridge.MATTE_INVERTED_LUMA
                }
                if (com.example.nativecore.NativePixelVectBridge.tryCompositeMatte(
                        basePixels = basePixels,
                        clipPixels = clipPixels,
                        modeOrd = modeOrd,
                        outPixels = outPixels
                    )
                ) {
                    continue
                }

                for (k in outPixels.indices) {
                    val cPx = clipPixels[k]
                    val ca = (cPx ushr 24) and 0xFF
                    if (ca == 0) continue

                    val bPx = basePixels[k]
                    val ba = (bPx ushr 24) and 0xFF
                    val matteFactor: Float = when (mode) {
                        ClippingMatteMode.ALPHA_MATTE, ClippingMatteMode.VECTOR_CONTOUR -> ba / 255f
                        ClippingMatteMode.INVERTED_ALPHA_MATTE -> 1f - (ba / 255f)
                        ClippingMatteMode.LUMA_MATTE -> {
                            val br = (bPx ushr 16) and 0xFF
                            val bg = (bPx ushr 8) and 0xFF
                            val bb = bPx and 0xFF
                            ((0.299f * br + 0.587f * bg + 0.114f * bb) / 255f) * (ba / 255f)
                        }
                        ClippingMatteMode.INVERTED_LUMA_MATTE -> {
                            val br = (bPx ushr 16) and 0xFF
                            val bg = (bPx ushr 8) and 0xFF
                            val bb = bPx and 0xFF
                            val luma = ((0.299f * br + 0.587f * bg + 0.114f * bb) / 255f) * (ba / 255f)
                            1f - luma
                        }
                    }
                    val srcA = ((ca * matteFactor).roundToInt()).coerceIn(0, 255)
                    if (srcA == 0) continue

                    val dstPx = outPixels[k]
                    val dstA = (dstPx ushr 24) and 0xFF
                    if (dstA == 0 || srcA == 255) {
                        outPixels[k] = (srcA shl 24) or (cPx and 0x00FFFFFF)
                    } else {
                        // Standard Porter-Duff SRC_OVER alpha compositing
                        val sa = srcA / 255f
                        val da = dstA / 255f
                        val outA = sa + da * (1f - sa)
                        if (outA > 1e-4f) {
                            val sr = (cPx ushr 16) and 0xFF
                            val sg = (cPx ushr 8) and 0xFF
                            val sb = cPx and 0xFF
                            val dr = (dstPx ushr 16) and 0xFF
                            val dg = (dstPx ushr 8) and 0xFF
                            val db = dstPx and 0xFF
                            val r = ((sr * sa + dr * da * (1f - sa)) / outA).roundToInt().coerceIn(0, 255)
                            val g = ((sg * sa + dg * da * (1f - sa)) / outA).roundToInt().coerceIn(0, 255)
                            val b = ((sb * sa + db * da * (1f - sa)) / outA).roundToInt().coerceIn(0, 255)
                            outPixels[k] = ((outA * 255f).roundToInt().coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }
                }
            }

            clipBmp.recycle()
            baseBmp.setPixels(outPixels, 0, bw, 0, 0, bw, bh)
            val blitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            targetCanvas.drawBitmap(
                baseBmp,
                Rect(0, 0, bw, bh),
                RectF(minX, minY, minX + rawW, minY + rawH),
                blitPaint
            )
            baseBmp.recycle()
        } catch (_: OutOfMemoryError) {
            renderLayerInternal(targetCanvas, baseLayer, allLayers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, false, viewportRectCanvas)
            for (clipped in visibleClipped) {
                renderLayerInternal(targetCanvas, clipped, allLayers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, false, viewportRectCanvas)
            }
        }
    }

    /**
     * Applies a Photoshop-style Adjustment Layer non-destructively onto the accumulated
     * lower-layer composite bitmap, blending back by [layer.opacity].
     */
    private fun applyAdjustmentLayerToBitmap(targetBmp: Bitmap, layer: DesignLayer) {
        val op = layer.opacity.coerceIn(0f, 1f)
        if (op <= 0.01f) return
        val w = targetBmp.width
        val h = targetBmp.height
        val n = w * h
        val origPixels = StudioMemoryPool.obtainIntArray(n)
        val pixels = StudioMemoryPool.obtainIntArray(n)
        try {
        targetBmp.getPixels(origPixels, 0, w, 0, 0, w, h)

        var workingBmp = targetBmp.copy(Bitmap.Config.ARGB_8888, true)
        val cmFilter = buildColorFilter(layer)
        if (cmFilter != null) {
            val filtered = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(filtered)
            val p = Paint().apply { colorFilter = cmFilter }
            c.drawBitmap(workingBmp, 0f, 0f, p)
            workingBmp.recycle()
            workingBmp = filtered
        }

        val needsGamma = abs(layer.levelsGamma - 1f) > 0.02f
        val gradedOnBitmap = if (!needsGamma && ColorGradingEngine.hasAnyColorGrading(layer) &&
            com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap
        ) {
            ColorGradingEngine.applyGradingBitmapInPlace(workingBmp, layer)
            true
        } else false

        workingBmp.getPixels(pixels, 0, w, 0, 0, w, h)
        if (needsGamma) {
            val invGamma = 1.0 / layer.levelsGamma.coerceIn(0.25f, 3.0f).toDouble()
            val lut = IntArray(256) { v -> (255.0 * (v / 255.0).pow(invGamma)).roundToInt().coerceIn(0, 255) }
            for (i in 0 until n) {
                val c = pixels[i]; val a = c ushr 24
                if (a > 0) pixels[i] = (a shl 24) or (lut[(c ushr 16) and 0xFF] shl 16) or (lut[(c ushr 8) and 0xFF] shl 8) or lut[c and 0xFF]
            }
        }
        if (!gradedOnBitmap && ColorGradingEngine.hasAnyColorGrading(layer)) {
            ColorGradingEngine.applyGradingInPlace(pixels, layer, n)
        }
        when (layer.creativeFilterType) {
            CreativeFilterType.POSTERIZE -> {
                val levels = layer.posterizeLevels.coerceIn(2, 16)
                val step = 255f / (levels - 1)
                for (i in 0 until n) {
                    val c = pixels[i]; val a = c ushr 24
                    if (a > 0) {
                        val r = (((((c ushr 16) and 0xFF) / 255f) * (levels - 1)).roundToInt() * step).toInt().coerceIn(0, 255)
                        val g = (((((c ushr 8) and 0xFF) / 255f) * (levels - 1)).roundToInt() * step).toInt().coerceIn(0, 255)
                        val b = ((((c and 0xFF) / 255f) * (levels - 1)).roundToInt() * step).toInt().coerceIn(0, 255)
                        pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
            CreativeFilterType.THRESHOLD -> {
                val cutoff = layer.thresholdValue.coerceIn(0, 255)
                for (i in 0 until n) {
                    val c = pixels[i]; val a = c ushr 24
                    if (a > 0) {
                        val lum = (((c ushr 16) and 0xFF) * 299 + ((c ushr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                        val v = if (lum >= cutoff) 255 else 0
                        pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
                    }
                }
            }
            CreativeFilterType.DUOTONE -> {
                val sr = Color.red(layer.duotoneShadowColor); val sg = Color.green(layer.duotoneShadowColor); val sb = Color.blue(layer.duotoneShadowColor)
                val hr = Color.red(layer.duotoneHighlightColor); val hg = Color.green(layer.duotoneHighlightColor); val hb = Color.blue(layer.duotoneHighlightColor)
                for (i in 0 until n) {
                    val c = pixels[i]; val a = c ushr 24
                    if (a > 0) {
                        val t = ((((c ushr 16) and 0xFF) * 0.299f + ((c ushr 8) and 0xFF) * 0.587f + (c and 0xFF) * 0.114f) / 255f).coerceIn(0f, 1f)
                        pixels[i] = (a shl 24) or ((sr + (hr - sr) * t).toInt().coerceIn(0, 255) shl 16) or ((sg + (hg - sg) * t).toInt().coerceIn(0, 255) shl 8) or (sb + (hb - sb) * t).toInt().coerceIn(0, 255)
                    }
                }
            }
            else -> Unit
        }
        workingBmp.setPixels(pixels, 0, w, 0, 0, w, h)
        val filteredCreativeBmp = when (layer.creativeFilterType) {
            CreativeFilterType.HALFTONE -> PhotoCompositingEngine.applyHalftoneFilter(
                source = workingBmp,
                cellSize = layer.filterCellSize,
                angleDeg = layer.filterAngle,
                dotColor = layer.duotoneShadowColor,
                paperColor = layer.duotoneHighlightColor
            )
            CreativeFilterType.PIXELATE -> PhotoCompositingEngine.applyPixelateFilter(workingBmp, layer.filterCellSize)
            CreativeFilterType.CRYSTALLIZE -> PhotoCompositingEngine.applyCrystallizeFilter(workingBmp, layer.filterCellSize)
            CreativeFilterType.CHROMATIC_ABERRATION -> PhotoCompositingEngine.applyChromaticAberrationFilter(
                source = workingBmp,
                shiftPx = layer.aberrationShiftPx,
                angleDeg = layer.filterAngle
            )
            else -> workingBmp
        }
        if (filteredCreativeBmp !== workingBmp) {
            workingBmp.recycle()
            workingBmp = filteredCreativeBmp
        }
        if (ColorGradingEngine.hasExtraPhotoFilters(layer)) {
            val fxBmp = ColorGradingEngine.applyExtraPhotoFilters(workingBmp, layer)
            if (fxBmp !== workingBmp) {
                workingBmp.recycle()
                workingBmp = fxBmp
            }
        }
        if (layer.liveHslTone.isActive()) {
            LiveAdjustmentStackEngine.applyLiveHslAndSplitToneInPlace(workingBmp, layer.liveHslTone)
        }
        if (SnapseedPhotoEngine.hasActiveEffects(layer.snapseed)) {
            val deOverlay = layer.snapseed.doubleExposure.overlayImageUri?.let { getCachedBitmap(it) }
            val snapBmp = SnapseedPhotoEngine.applyEffects(workingBmp, layer.snapseed, deOverlay)
            if (snapBmp !== workingBmp) {
                workingBmp.recycle()
                workingBmp = snapBmp
            }
        }
        workingBmp.getPixels(pixels, 0, w, 0, 0, w, h)
        workingBmp.recycle()

        // Blend adjusted result back with layer.opacity
        if (op < 0.99f) {
            for (i in 0 until n) {
                val o = origPixels[i]; val nPx = pixels[i]
                val a = o ushr 24
                if (a == 0) { pixels[i] = o; continue }
                val r = (((o ushr 16) and 0xFF) + (((nPx ushr 16) and 0xFF) - ((o ushr 16) and 0xFF)) * op).toInt().coerceIn(0, 255)
                val g = (((o ushr 8) and 0xFF) + (((nPx ushr 8) and 0xFF) - ((o ushr 8) and 0xFF)) * op).toInt().coerceIn(0, 255)
                val b = ((o and 0xFF) + ((nPx and 0xFF) - (o and 0xFF)) * op).toInt().coerceIn(0, 255)
                pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        targetBmp.setPixels(pixels, 0, w, 0, 0, w, h)
        } finally {
            StudioMemoryPool.recycleIntArray(origPixels)
            StudioMemoryPool.recycleIntArray(pixels)
        }
    }

    private fun renderLayerInternal(
        canvas: Canvas,
        layer: DesignLayer,
        allLayers: List<DesignLayer>,
        canvasZoom: Float,
        gpuShadersEnabled: Boolean,
        contrastLevel: String,
        maximizeTextContrast: Boolean,
        wireframeMode: Boolean = false,
        viewportRectCanvas: RectF? = null
    ) {
        if (!layer.visible) return
        frameTotalLayers++

        canvas.save()

        // Apply Pivot transform
        val pivotXAbsolute = layer.x + layer.width * layer.pivotX
        val pivotYAbsolute = layer.y + layer.height * layer.pivotY

        canvas.translate(pivotXAbsolute, pivotYAbsolute)
        canvas.rotate(layer.rotation)
        canvas.scale(layer.scaleX, layer.scaleY)
        if (abs(layer.skewX) > 0.05f || abs(layer.skewY) > 0.05f) {
            val kx = tan(Math.toRadians(layer.skewX.coerceIn(-65f, 65f).toDouble())).toFloat()
            val ky = tan(Math.toRadians(layer.skewY.coerceIn(-65f, 65f).toDouble())).toFloat()
            canvas.skew(kx, ky)
        }
        canvas.translate(-layer.width * layer.pivotX, -layer.height * layer.pivotY)

        // Apply 2D Camera 3D Rotate card tilt only when NOT using True 3D Studio Engine
        // (True3DStudioEngine performs full 360° XYZ 3D mesh/SDF projection natively)
        if (!(layer.is3DEnabled && layer.supportsTrue3D) &&
            (layer.rotation3dX != 0f || layer.rotation3dY != 0f || layer.rotation3dZ != 0f)
        ) {
            scratchCamera.save()
            scratchCamera.rotateX(layer.rotation3dX)
            scratchCamera.rotateY(layer.rotation3dY)
            scratchCamera.rotateZ(layer.rotation3dZ)
            scratchMatrix3D.reset()
            scratchCamera.getMatrix(scratchMatrix3D)
            scratchCamera.restore()

            val cx = layer.width / 2f
            val cy = layer.height / 2f
            scratchMatrix.reset()
            scratchMatrix.preTranslate(-cx, -cy)
            scratchMatrix.postConcat(scratchMatrix3D)
            scratchMatrix.postTranslate(cx, cy)

            canvas.concat(scratchMatrix)
        }

        // Apply Perspective/Quad Warp if enabled / non-zero
        val hasQuadWarp = layer.quadTopLeftX != 0f || layer.quadTopLeftY != 0f ||
            layer.quadTopRightX != 0f || layer.quadTopRightY != 0f ||
            layer.quadBottomRightX != 0f || layer.quadBottomRightY != 0f ||
            layer.quadBottomLeftX != 0f || layer.quadBottomLeftY != 0f
        if (hasQuadWarp) {

            val w = layer.width
            val h = layer.height

            val src = floatArrayOf(
                0f, 0f,
                w, 0f,
                w, h,
                0f, h
            )
            val dst = floatArrayOf(
                layer.quadTopLeftX, layer.quadTopLeftY,
                w + layer.quadTopRightX, layer.quadTopRightY,
                w + layer.quadBottomRightX, h + layer.quadBottomRightY,
                layer.quadBottomLeftX, h + layer.quadBottomLeftY
            )

            scratchWarpMatrix.reset()
            scratchWarpMatrix.setPolyToPoly(src, 0, dst, 0, 4)
            canvas.concat(scratchWarpMatrix)
        }

        // Setup common drawing paints (zero-allocation pooled instance)
        val rawPaint = pooledLayerCompositePaint
        rawPaint.colorFilter = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            rawPaint.blendMode = null
        } else {
            rawPaint.xfermode = null
        }

        // Apply Layer Opacity
        val layerAlpha = (layer.opacity * 255).coerceIn(0f, 255f).toInt()

        // Apply BlendMode and/or Color Filters via an offscreen compositing layer when active
        val colorFilter = if (!wireframeMode) buildColorFilter(layer) else null
        val legacyPorterDuffMode = when (layer.blendMode) {
            CustomBlendMode.MULTIPLY -> PorterDuff.Mode.MULTIPLY
            CustomBlendMode.SCREEN -> PorterDuff.Mode.SCREEN
            CustomBlendMode.OVERLAY -> PorterDuff.Mode.OVERLAY
            CustomBlendMode.DARKEN -> PorterDuff.Mode.DARKEN
            CustomBlendMode.LIGHTEN -> PorterDuff.Mode.LIGHTEN
            else -> null
        }
        val useBlendSaveLayer = layer.blendMode != CustomBlendMode.NORMAL &&
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || legacyPorterDuffMode != null)
        var compositeSaveCount = -1
        if (useBlendSaveLayer || colorFilter != null) {
            if (useBlendSaveLayer) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    rawPaint.blendMode = when (layer.blendMode) {
                        CustomBlendMode.MULTIPLY -> BlendMode.MULTIPLY
                        CustomBlendMode.SCREEN -> BlendMode.SCREEN
                        CustomBlendMode.OVERLAY -> BlendMode.OVERLAY
                        CustomBlendMode.DARKEN -> BlendMode.DARKEN
                        CustomBlendMode.LIGHTEN -> BlendMode.LIGHTEN
                        CustomBlendMode.DIFFERENCE -> BlendMode.DIFFERENCE
                        CustomBlendMode.COLOR_DODGE -> BlendMode.COLOR_DODGE
                        CustomBlendMode.COLOR_BURN -> BlendMode.COLOR_BURN
                        CustomBlendMode.HARD_LIGHT -> BlendMode.HARD_LIGHT
                        CustomBlendMode.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
                        CustomBlendMode.EXCLUSION -> BlendMode.EXCLUSION
                        CustomBlendMode.HUE -> BlendMode.HUE
                        CustomBlendMode.SATURATION -> BlendMode.SATURATION
                        CustomBlendMode.COLOR -> BlendMode.COLOR
                        CustomBlendMode.LUMINOSITY -> BlendMode.LUMINOSITY
                        else -> BlendMode.SRC_OVER
                    }
                } else if (legacyPorterDuffMode != null) {
                    rawPaint.xfermode = PorterDuffXfermode(legacyPorterDuffMode)
                }
            }
            if (colorFilter != null) {
                rawPaint.colorFilter = colorFilter
            }
            val extraReflection = if (layer.reflectionEnabled) layer.height + layer.reflectionOffset + 40f else 0f
            val pad = maxOf(
                layer.strokeWidth + if (layer.outerStrokeEnabled) layer.outerStrokeWidth * 2f else 0f,
                layer.depth3D,
                layer.chromaTrailDepth,
                layer.gaussianBlurRadius * 2.5f,
                layer.shadowBlur * 2f + maxOf(abs(layer.shadowOffsetX), abs(layer.shadowOffsetY)),
                if (layer.shadow3DEnabled) layer.shadow3DOffsetY + layer.shadow3DBlur * 2f + 40f else 0f,
                60f
            )
            scratchRectF.set(-pad, -pad, layer.width + pad, layer.height + pad + extraReflection)
            compositeSaveCount = canvas.saveLayer(scratchRectF, rawPaint)
        }

        // If Group, draw its children within clipped bounds if enabled (or Live Non-Destructive Boolean Compound Shape)
        if (layer.isGroup || layer.type == LayerType.GROUP) {
            if (layer.liveBooleanOp != LiveBooleanOperation.NONE) {
                val liveCombined = PuppetWarpAndMockupStudioEngine.computeLiveBooleanGroupPath(
                    groupLayer = layer,
                    allLayers = allLayers,
                    buildLayerLocalPath = { child ->
                        if (child.envelopeWarpType != com.example.data.model.EnvelopeWarpType.NONE ||
                            com.example.ui.editor.IllustratorGeometryEngine.hasActiveQuadPerspective(child) ||
                            com.example.ui.editor.IllustratorGeometryEngine.hasActivePuppetWarp(child)
                        ) {
                            com.example.ui.editor.IllustratorGeometryEngine.buildUnifiedWarpedLocalPath(child)
                        } else {
                            getCachedPath(child)
                        }
                    }
                )
                if (liveCombined != null) {
                    if (wireframeMode) {
                        drawWireframePath(canvas, liveCombined, canvasZoom, isMask = layer.isClippingMask)
                    } else {
                        drawLayerContentDirectWithPath(canvas, layer, liveCombined, layerAlpha, gpuShadersEnabled, contrastLevel, maximizeTextContrast)
                    }
                }
            } else if (layer.booleanOp != null) {
                val children = allLayers.filter { it.groupId == layer.id && it.visible }
                if (children.isNotEmpty()) {
                    val firstChild = children.first()
                    
                    val m0 = Matrix()
                    val px0 = firstChild.x + firstChild.width * firstChild.pivotX
                    val py0 = firstChild.y + firstChild.height * firstChild.pivotY
                    m0.postTranslate(-firstChild.width * firstChild.pivotX, -firstChild.height * firstChild.pivotY)
                    m0.postScale(firstChild.scaleX, firstChild.scaleY)
                    m0.postRotate(firstChild.rotation)
                    m0.postTranslate(px0, py0)
                    
                    val combinedPath = Path()
                    combinedPath.addPath(getCachedPath(firstChild), m0)
                    
                    val op = when (layer.booleanOp) {
                        "INTERSECT" -> Path.Op.INTERSECT
                        "DIFFERENCE" -> Path.Op.DIFFERENCE
                        "XOR" -> Path.Op.XOR
                        else -> Path.Op.UNION
                    }
                    
                    for (idx in 1 until children.size) {
                        val child = children[idx]
                        val mc = Matrix()
                        val pxc = child.x + child.width * child.pivotX
                        val pyc = child.y + child.height * child.pivotY
                        mc.postTranslate(-child.width * child.pivotX, -child.height * child.pivotY)
                        mc.postScale(child.scaleX, child.scaleY)
                        mc.postRotate(child.rotation)
                        mc.postTranslate(pxc, pyc)
                        
                        val pChild = Path()
                        pChild.addPath(getCachedPath(child), mc)
                        
                        val result = Path()
                        if (result.op(combinedPath, pChild, op)) {
                            combinedPath.set(result)
                        }
                    }
                    
                    if (wireframeMode) {
                        drawWireframePath(canvas, combinedPath, canvasZoom, isMask = layer.isClippingMask)
                    } else {
                        drawLayerContentDirectWithPath(canvas, layer, combinedPath, layerAlpha, gpuShadersEnabled, contrastLevel, maximizeTextContrast)
                    }
                }
            } else {
                val children = allLayers.filter { it.groupId == layer.id }
                if (wireframeMode) {
                    val groupFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0x99263CD9.toInt()
                        style = Paint.Style.STROKE
                        strokeWidth = 1.2f / canvasZoom.coerceAtLeast(0.25f)
                        pathEffect = DashPathEffect(floatArrayOf(8f / canvasZoom.coerceAtLeast(0.25f), 6f / canvasZoom.coerceAtLeast(0.25f)), 0f)
                    }
                    canvas.drawRect(0f, 0f, layer.width, layer.height, groupFramePaint)
                } else if (layer.clipToGroup) {
                    val clipPath = Path().apply {
                        addRect(0f, 0f, layer.width, layer.height, Path.Direction.CW)
                    }
                    canvas.clipPath(clipPath)
                }
                
                var index = 0
                while (index < children.size) {
                    val child = children[index]
                    val chainEnd = if (!wireframeMode) findClippingChainEnd(children, index) else index
                    if (chainEnd > index) {
                        val clippedList = children.subList(index + 1, chainEnd + 1)
                        renderClippingChain(
                            targetCanvas = canvas,
                            baseLayer = child,
                            clippedLayers = clippedList,
                            allLayers = allLayers,
                            canvasZoom = canvasZoom,
                            gpuShadersEnabled = gpuShadersEnabled,
                            contrastLevel = contrastLevel,
                            maximizeTextContrast = maximizeTextContrast,
                            viewportRectCanvas = null
                        )
                        if (!wireframeMode) {
                            renderIntertwineOverPassForUpperLayer(
                                targetCanvas = canvas,
                                siblings = children,
                                upperIndex = index,
                                allLayers = allLayers,
                                canvasZoom = canvasZoom,
                                gpuShadersEnabled = gpuShadersEnabled,
                                contrastLevel = contrastLevel,
                                maximizeTextContrast = maximizeTextContrast,
                                viewportRectCanvas = null
                            )
                        }
                        index = chainEnd + 1
                    } else {
                        renderLayerInternal(canvas, child, allLayers, canvasZoom, gpuShadersEnabled, contrastLevel, maximizeTextContrast, wireframeMode)
                        if (!wireframeMode) {
                            renderIntertwineOverPassForUpperLayer(
                                targetCanvas = canvas,
                                siblings = children,
                                upperIndex = index,
                                allLayers = allLayers,
                                canvasZoom = canvasZoom,
                                gpuShadersEnabled = gpuShadersEnabled,
                                contrastLevel = contrastLevel,
                                maximizeTextContrast = maximizeTextContrast,
                                viewportRectCanvas = null
                            )
                        }
                        index++
                    }
                }
            }
        } else if (wireframeMode) {
            drawWireframeLayer(canvas, layer, canvasZoom)
        } else {
            // Draw regular vector shape or text
            drawLayerContent(canvas, layer, layerAlpha, rawPaint, gpuShadersEnabled, canvasZoom, contrastLevel, maximizeTextContrast)
            if (hasQuadWarp && layer.mockupSurfaceShading > 0.01f &&
                layer.type != LayerType.GROUP && layer.type != LayerType.ADJUSTMENT
            ) {
                val shadeClip = if (
                    layer.type != LayerType.IMAGE && layer.type != LayerType.TEXT &&
                    layer.envelopeWarpType == EnvelopeWarpType.NONE
                ) {
                    buildShapePath(layer)
                } else {
                    null
                }
                EnvelopeWarpAndPerspectiveEngine.drawMockupSurfaceShading(
                    canvas = canvas,
                    layer = layer,
                    clipPath = shadeClip,
                    w = layer.width,
                    h = layer.height,
                    layerAlpha = layerAlpha
                )
            }
        }

        if (compositeSaveCount != -1) {
            canvas.restoreToCount(compositeSaveCount)
        }

        canvas.restore()
    }

    private fun drawWireframePath(canvas: Canvas, path: Path, canvasZoom: Float, isMask: Boolean = false) {
        val wirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isMask) 0xFFE91E63.toInt() else 0xFF263CD9.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.5f / canvasZoom.coerceAtLeast(0.25f)
            if (isMask) {
                pathEffect = DashPathEffect(floatArrayOf(10f / canvasZoom.coerceAtLeast(0.25f), 5f / canvasZoom.coerceAtLeast(0.25f)), 0f)
            }
        }
        canvas.drawPath(path, wirePaint)
    }

    private fun drawWireframeLayer(canvas: Canvas, layer: DesignLayer, canvasZoom: Float) {
        val strokeW = 1.5f / canvasZoom.coerceAtLeast(0.25f)
        val wirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (layer.isClippingMask) 0xFFE91E63.toInt() else 0xFF263CD9.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            if (layer.isClippingMask) {
                pathEffect = DashPathEffect(floatArrayOf(10f / canvasZoom.coerceAtLeast(0.25f), 5f / canvasZoom.coerceAtLeast(0.25f)), 0f)
            }
        }
        val w = layer.width
        val h = layer.height
        when (layer.type) {
            LayerType.IMAGE -> {
                canvas.drawRect(0f, 0f, w, h, wirePaint)
                canvas.drawLine(0f, 0f, w, h, wirePaint)
                canvas.drawLine(w, 0f, 0f, h, wirePaint)
            }
            LayerType.TEXT -> {
                val framePaint = Paint(wirePaint).apply {
                    alpha = 110
                    pathEffect = DashPathEffect(floatArrayOf(6f / canvasZoom.coerceAtLeast(0.25f), 4f / canvasZoom.coerceAtLeast(0.25f)), 0f)
                }
                canvas.drawRect(0f, 0f, w, h, framePaint)
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = wirePaint.color
                    style = Paint.Style.STROKE
                    strokeWidth = strokeW * 0.85f
                    textSize = layer.textSize
                    typeface = getCachedTypeface(layer.fontName, layer.isBold, layer.isItalic)
                    letterSpacing = layer.letterSpacing
                }
                val lines = layer.text.split("\n")
                val lineHeight = layer.textSize * 1.2f
                val startY = (h / 2f) - ((lines.size - 1) * lineHeight / 2f) + (layer.textSize * 0.35f)
                lines.forEachIndexed { idx, line ->
                    val tw = textPaint.measureText(line)
                    val tx = when (layer.textAlignment) {
                        TextAlignment.LEFT -> 0f
                        TextAlignment.CENTER -> (w - tw) / 2f
                        TextAlignment.RIGHT -> w - tw
                    }
                    canvas.drawText(line, tx, startY + idx * lineHeight, textPaint)
                }
            }
            LayerType.ISOMETRIC_CUBE -> {
                val top = Path().apply {
                    moveTo(w / 2f, 0f); lineTo(0f, h / 4f); lineTo(w / 2f, h / 2f); lineTo(w, h / 4f); close()
                }
                val left = Path().apply {
                    moveTo(0f, h / 4f); lineTo(w / 2f, h / 2f); lineTo(w / 2f, h); lineTo(0f, 3f * h / 4f); close()
                }
                val right = Path().apply {
                    moveTo(w / 2f, h / 2f); lineTo(w, h / 4f); lineTo(w, 3f * h / 4f); lineTo(w / 2f, h); close()
                }
                canvas.drawPath(top, wirePaint)
                canvas.drawPath(left, wirePaint)
                canvas.drawPath(right, wirePaint)
            }
            else -> {
                canvas.drawPath(getCachedPath(layer), wirePaint)
            }
        }
    }

    private fun drawLayerContent(
        canvas: Canvas,
        layer: DesignLayer,
        alpha: Int,
        basePaint: Paint,
        gpuShadersEnabled: Boolean,
        canvasZoom: Float = 1f,
        contrastLevel: String = "default",
        maximizeTextContrast: Boolean = false
    ) {
        val w = layer.width
        val h = layer.height
        if (w <= 0f || h <= 0f) return

        val hasActiveMask = layer.eraserPaths.isNotEmpty() && layer.maskEnabled
        val hasBezierMask = layer.bezierMaskEnabled && layer.bezierMaskNodes.size >= 3
        val hasOverlayOrVignette = (layer.colorOverlayEnabled && layer.colorOverlayOpacity > 0.01f) ||
            (layer.gradientOverlayEnabled && layer.gradientOverlayOpacity > 0.01f) ||
            (layer.patternOverlayEnabled && layer.patternOverlayOpacity > 0.01f) ||
            (layer.customPatternEnabled && layer.customPatternOpacity > 0.01f) ||
            layer.vignetteStrength > 0.01f

        // Per-Layer Hardware GPU RenderNode Fast Path (API 29+) + Adreno/Mali AGSL RuntimeShader & RenderEffect (API 31+/33+)
        val canAccelerateFilterOnGpu = GpuHardwareAccelerator.canAccelerateCreativeFilterOnGpu(layer, gpuShadersEnabled)
        val canUseHardwareGpuEffect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            canvas.isHardwareAccelerated &&
            GpuHardwareAccelerator.canAccelerateLayerEffectsOnGpu(layer, gpuShadersEnabled)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            canvas.isHardwareAccelerated &&
            gpuShadersEnabled &&
            layer.blendMode == CustomBlendMode.NORMAL
        ) {
            val extraAppearancePad = (layer.appearanceStack.maxOfOrNull {
                if (it.enabled) it.strokeWidth + abs(it.offsetX) + abs(it.offsetY) else 0f
            } ?: 0f) + if (layer.livePathEffect.isActive()) {
                maxOf(abs(layer.livePathEffect.amplitudePx), abs(layer.livePathEffect.offsetPx)) * 2f
            } else 0f
            val pad = maxOf(
                layer.strokeWidth + if (layer.outerStrokeEnabled) (layer.outerStrokeWidth + layer.outerStrokeGap) * 2f else 0f,
                extraAppearancePad + 12f,
                if (layer.is3DEnabled && layer.supportsTrue3D) maxOf(w, h) * 0.55f + layer.depth3D + 48f else layer.depth3D + 12f,
                layer.chromaTrailDepth + 12f,
                layer.shadowBlur * 2.2f + maxOf(abs(layer.shadowOffsetX), abs(layer.shadowOffsetY)) + 16f,
                layer.gaussianBlurRadius * 2.5f + 16f,
                layer.motionBlurRadius * 1.4f + 16f,
                if (layer.reflectionEnabled) h + layer.reflectionOffset + 32f else 0f,
                if (layer.shadow3DEnabled) layer.shadow3DOffsetY + layer.shadow3DBlur * 2f + 32f else 0f,
                if (layer.puppetPins.isNotEmpty()) maxOf(w, h) * 0.35f else 0f,
                maxOf(layer.textPaddingLeft, layer.textPaddingRight) + 24f,
                64f
            )
            val cached = layerRenderNodeCache[layer.id]
            // O(1) reference-identity fast path avoids allocating a 100-field layer.copy() & deep hashCode() every frame!
            val node = if (cached != null &&
                cached.lastLayerRef === layer &&
                cached.lastContrastLevel == contrastLevel &&
                cached.lastMaximizeTextContrast == maximizeTextContrast &&
                cached.node.hasDisplayList()
            ) {
                frameCachedHits++
                cached.node
            } else {
                val contentHash = computeLayerVisualContentHash(layer, contrastLevel, maximizeTextContrast)
                if (cached != null && cached.contentHash == contentHash && cached.node.hasDisplayList()) {
                    cached.lastLayerRef = layer
                    cached.lastContrastLevel = contrastLevel
                    cached.lastMaximizeTextContrast = maximizeTextContrast
                    frameCachedHits++
                    cached.node
                } else {
                    frameRecordedCount++
                    val rn = cached?.node ?: android.graphics.RenderNode("Layer_${layer.id}")
                    val tileSize = GpuHardwareAccelerator.detectHardwareProfile().architecture.preferredTileAlignmentPx
                    val rawW = (w + pad * 2f).roundToInt().coerceIn(1, 4096)
                    val rawH = (h + pad * 2f).roundToInt().coerceIn(1, 4096)
                    val nodeW = (((rawW + tileSize - 1) / tileSize) * tileSize).coerceIn(1, 4096)
                    val nodeH = (((rawH + tileSize - 1) / tileSize) * tileSize).coerceIn(1, 4096)
                    rn.setPosition(0, 0, nodeW, nodeH)
                    val rec = rn.beginRecording()
                    rec.translate(pad, pad)
                    val effectiveLayer = if (canUseHardwareGpuEffect) {
                        val agslAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        layer.copy(
                            gaussianBlurRadius = 0f,
                            levelsGamma = if (agslAvailable) 1f else layer.levelsGamma,
                            colorBalanceShadows = if (agslAvailable) ColorBalanceTriple() else layer.colorBalanceShadows,
                            colorBalanceMidtones = if (agslAvailable) ColorBalanceTriple() else layer.colorBalanceMidtones,
                            colorBalanceHighlights = if (agslAvailable) ColorBalanceTriple() else layer.colorBalanceHighlights,
                            creativeFilterType = if (canAccelerateFilterOnGpu) CreativeFilterType.NONE else layer.creativeFilterType,
                            sharpenAmount = if (agslAvailable) 0f else layer.sharpenAmount,
                            motionBlurRadius = if (agslAvailable) 0f else layer.motionBlurRadius,
                            radialBlurAmount = if (agslAvailable) 0f else layer.radialBlurAmount,
                            grainAmount = if (agslAvailable) 0f else layer.grainAmount
                        )
                    } else layer
                    drawLayerContentUncached(
                        canvas = rec,
                        layer = effectiveLayer,
                        alpha = 255,
                        gpuShadersEnabled = true,
                        canvasZoom = 1f,
                        contrastLevel = contrastLevel,
                        maximizeTextContrast = maximizeTextContrast
                    )
                    rn.endRecording()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val gpuEffect = if (canUseHardwareGpuEffect) {
                            GpuHardwareAccelerator.buildHardwareRenderEffectForLayer(
                                layer = layer,
                                gpuShadersEnabled = gpuShadersEnabled,
                                layerWidthPx = w,
                                layerHeightPx = h,
                                nodePadPx = pad
                            )
                        } else null
                        if (gpuEffect != null) {
                            rn.setRenderEffect(gpuEffect)
                            frameGpuEffectUsed = true
                        } else {
                            rn.setRenderEffect(null)
                        }
                    }
                    layerRenderNodeCache[layer.id] = CachedLayerRenderNode(
                        lastLayerRef = layer,
                        lastContrastLevel = contrastLevel,
                        lastMaximizeTextContrast = maximizeTextContrast,
                        contentHash = contentHash,
                        pad = pad,
                        node = rn
                    )
                    rn
                }
            }
            node.alpha = (alpha / 255f).coerceIn(0f, 1f)
            frameGpuNodeUsed = true
            canvas.save()
            canvas.translate(-pad, -pad)
            canvas.drawRenderNode(node)
            canvas.restore()
            return
        }

        frameRecordedCount++
        drawLayerContentUncached(
            canvas = canvas,
            layer = layer,
            alpha = alpha,
            gpuShadersEnabled = gpuShadersEnabled,
            canvasZoom = canvasZoom,
            contrastLevel = contrastLevel,
            maximizeTextContrast = maximizeTextContrast
        )
    }

    private fun drawLayerContentUncached(
        canvas: Canvas,
        layer: DesignLayer,
        alpha: Int,
        gpuShadersEnabled: Boolean,
        canvasZoom: Float = 1f,
        contrastLevel: String = "default",
        maximizeTextContrast: Boolean = false
    ) {
        val w = layer.width
        val h = layer.height
        val hasActiveMask = layer.eraserPaths.isNotEmpty() && layer.maskEnabled
        val hasBezierMask = layer.bezierMaskEnabled && layer.bezierMaskNodes.size >= 3
        val hasChromaKey = layer.eraseColorEnabled
        val hasGamma = abs(layer.levelsGamma - 1f) > 0.02f
        val hasPixelCreativeFilter = layer.creativeFilterType == CreativeFilterType.POSTERIZE ||
            layer.creativeFilterType == CreativeFilterType.THRESHOLD ||
            layer.creativeFilterType == CreativeFilterType.DUOTONE ||
            layer.creativeFilterType == CreativeFilterType.HALFTONE ||
            layer.creativeFilterType == CreativeFilterType.PIXELATE ||
            layer.creativeFilterType == CreativeFilterType.CRYSTALLIZE ||
            layer.creativeFilterType == CreativeFilterType.CHROMATIC_ABERRATION
        val hasBlur = layer.gaussianBlurRadius > 0.5f
        val hasColorGrading = ColorGradingEngine.hasAnyColorGrading(layer)
        val hasExtraPhotoFilters = ColorGradingEngine.hasExtraPhotoFilters(layer)
        val hasLiveHslTone = layer.liveHslTone.isActive()
        val hasSnapseedFx = SnapseedPhotoEngine.hasActiveEffects(layer.snapseed)
        val hasOverlayOrVignette = (layer.colorOverlayEnabled && layer.colorOverlayOpacity > 0.01f) ||
            (layer.gradientOverlayEnabled && layer.gradientOverlayOpacity > 0.01f) ||
            (layer.patternOverlayEnabled && layer.patternOverlayOpacity > 0.01f) ||
            (layer.customPatternEnabled && layer.customPatternOpacity > 0.01f) ||
            layer.vignetteStrength > 0.01f
        val needsPixelPass = hasChromaKey || hasGamma || hasPixelCreativeFilter || hasBlur || hasColorGrading || hasExtraPhotoFilters || hasLiveHslTone || hasSnapseedFx

        // Draw Glossy Floor Reflection underneath the main layer (PixelLab Reflection)
        if (layer.reflectionEnabled && layer.reflectionOpacity > 0.01f) {
            drawLayerReflection(canvas, layer, alpha, gpuShadersEnabled, contrastLevel, maximizeTextContrast)
        }

        // Draw 3D Floor Shadow underneath the main layer (PixelLab 3D Shadow)
        if (layer.shadow3DEnabled) {
            draw3DFloorShadow(canvas, layer, alpha)
        }

        val strokeAndEffectPad = maxOf(
            layer.strokeWidth + if (layer.outerStrokeEnabled) layer.outerStrokeWidth * 2f else 0f,
            layer.depth3D,
            layer.shadowBlur * 2f + maxOf(abs(layer.shadowOffsetX), abs(layer.shadowOffsetY)),
            layer.gaussianBlurRadius * 2f,
            maxOf(layer.textPaddingLeft, layer.textPaddingRight) + 16f,
            40f
        )

        if (needsPixelPass) {
            // LRU-cached unified offscreen pixel pipeline: Chroma Key (Erase Color), Gamma LUT, Posterize, Threshold, Duotone, Smooth 3-Pass Gaussian Blur, Motion/Radial Blur, Multi-Type Noise
            val extraAppearancePad = (layer.appearanceStack.maxOfOrNull {
                if (it.enabled) it.strokeWidth + abs(it.offsetX) + abs(it.offsetY) else 0f
            } ?: 0f)
            val filterPad = maxOf(
                if (hasBlur) layer.gaussianBlurRadius * 2.2f + 12f else 0f,
                if (layer.motionBlurRadius > 0.5f) layer.motionBlurRadius * 1.25f + 8f else 0f,
                if (layer.creativeFilterType == CreativeFilterType.CHROMATIC_ABERRATION) layer.aberrationShiftPx + 8f else 0f,
                if (layer.strokeWidth > 0f || layer.outerStrokeEnabled || layer.shadowEnabled || extraAppearancePad > 0f) {
                    maxOf(
                        layer.strokeWidth + if (layer.outerStrokeEnabled) (layer.outerStrokeWidth + layer.outerStrokeGap) * 2f else 0f,
                        layer.shadowBlur * 2f + maxOf(abs(layer.shadowOffsetX), abs(layer.shadowOffsetY)),
                        extraAppearancePad + 8f
                    )
                } else 0f
            ).coerceAtMost(220f)
            val pad = filterPad
            val maxDimPx = if (isHighResExportPass) 2400 else 1600
            val scale = if (isHighResExportPass) {
                canvasZoom.coerceIn(1.0f, 2.5f)
            } else {
                canvasZoom.coerceIn(0.75f, 1.5f)
            }
            val cacheHash = computeLayerVisualContentHash(layer, contrastLevel, maximizeTextContrast) * 31 + (scale * 10f).roundToInt()
            val cachedBmp = pixelPassBitmapCache[layer.id]
            if (cachedBmp != null && cachedBmp.hash == cacheHash && !cachedBmp.bitmap.isRecycled) {
                val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply { this.alpha = alpha }
                canvas.drawBitmap(
                    cachedBmp.bitmap,
                    Rect(0, 0, cachedBmp.bitmap.width, cachedBmp.bitmap.height),
                    RectF(-cachedBmp.pad, -cachedBmp.pad, w + cachedBmp.pad, h + cachedBmp.pad),
                    drawPaint
                )
                return
            }

            val totalW = w + pad * 2f
            val totalH = h + pad * 2f
            val bmpW = (totalW * scale).toInt().coerceIn(1, maxDimPx)
            val bmpH = (totalH * scale).toInt().coerceIn(1, maxDimPx)
            try {
                val tempBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                val tempCanvas = Canvas(tempBmp)
                tempCanvas.scale(bmpW / totalW, bmpH / totalH)
                tempCanvas.translate(pad, pad)

                drawLayerContentDirect(tempCanvas, layer, 255, gpuShadersEnabled, contrastLevel, maximizeTextContrast)
                if (hasOverlayOrVignette) {
                    applyOverlayAndVignette(tempCanvas, layer, w, h, 255, pad.coerceAtLeast(strokeAndEffectPad))
                }
                if (hasActiveMask) {
                    applyNonDestructiveMask(tempCanvas, layer, RectF(-pad, -pad, w + pad, h + pad))
                }
                if (hasBezierMask) {
                    applyBezierPolygonMask(tempCanvas, layer, RectF(-pad, -pad, w + pad, h + pad))
                }

                val pixels = IntArray(bmpW * bmpH)
                tempBmp.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)

                // 1. Midtone Gamma LUT (Levels)
                if (hasGamma) {
                    val invGamma = 1.0 / layer.levelsGamma.coerceIn(0.25f, 3.0f).toDouble()
                    val lut = IntArray(256) { v ->
                        (255.0 * (v / 255.0).pow(invGamma)).roundToInt().coerceIn(0, 255)
                    }
                    for (i in pixels.indices) {
                        val c = pixels[i]
                        val a = (c ushr 24) and 0xFF
                        if (a > 0) {
                            val r = lut[(c ushr 16) and 0xFF]
                            val g = lut[(c ushr 8) and 0xFF]
                            val b = lut[c and 0xFF]
                            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }
                }

                // 1b. Photoshop RGB Tone Curves & Color Balance (Shadows / Midtones / Highlights)
                if (hasColorGrading) {
                    ColorGradingEngine.applyGradingInPlace(pixels, layer)
                }

                // 2. Non-Linear Creative Filters (Posterize, Threshold, Duotone)
                when (layer.creativeFilterType) {
                    CreativeFilterType.POSTERIZE -> {
                        val levels = layer.posterizeLevels.coerceIn(2, 16)
                        val step = 255f / (levels - 1)
                        for (i in pixels.indices) {
                            val c = pixels[i]
                            val a = (c ushr 24) and 0xFF
                            if (a > 0) {
                                val r = (((((c ushr 16) and 0xFF) / 255f) * (levels - 1)).roundToInt() * step).toInt().coerceIn(0, 255)
                                val g = (((((c ushr 8) and 0xFF) / 255f) * (levels - 1)).roundToInt() * step).toInt().coerceIn(0, 255)
                                val b = ((((c and 0xFF) / 255f) * (levels - 1)).roundToInt() * step).toInt().coerceIn(0, 255)
                                pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                            }
                        }
                    }
                    CreativeFilterType.THRESHOLD -> {
                        val cutoff = layer.thresholdValue.coerceIn(0, 255)
                        for (i in pixels.indices) {
                            val c = pixels[i]
                            val a = (c ushr 24) and 0xFF
                            if (a > 0) {
                                val lum = (((c ushr 16) and 0xFF) * 299 + ((c ushr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                                val v = if (lum >= cutoff) 255 else 0
                                pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
                            }
                        }
                    }
                    CreativeFilterType.DUOTONE -> {
                        val sr = Color.red(layer.duotoneShadowColor)
                        val sg = Color.green(layer.duotoneShadowColor)
                        val sb = Color.blue(layer.duotoneShadowColor)
                        val hr = Color.red(layer.duotoneHighlightColor)
                        val hg = Color.green(layer.duotoneHighlightColor)
                        val hb = Color.blue(layer.duotoneHighlightColor)
                        for (i in pixels.indices) {
                            val c = pixels[i]
                            val a = (c ushr 24) and 0xFF
                            if (a > 0) {
                                val t = ((((c ushr 16) and 0xFF) * 0.299f + ((c ushr 8) and 0xFF) * 0.587f + (c and 0xFF) * 0.114f) / 255f).coerceIn(0f, 1f)
                                val r = (sr + (hr - sr) * t).toInt().coerceIn(0, 255)
                                val g = (sg + (hg - sg) * t).toInt().coerceIn(0, 255)
                                val b = (sb + (hb - sb) * t).toInt().coerceIn(0, 255)
                                pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                            }
                        }
                    }
                    else -> Unit
                }

                // 2b. Offline Procedural Creative Filters (Halftone, Pixelate, Crystallize, Chromatic Aberration)
                if (layer.creativeFilterType == CreativeFilterType.HALFTONE ||
                    layer.creativeFilterType == CreativeFilterType.PIXELATE ||
                    layer.creativeFilterType == CreativeFilterType.CRYSTALLIZE ||
                    layer.creativeFilterType == CreativeFilterType.CHROMATIC_ABERRATION
                ) {
                    tempBmp.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
                    val procBmp = when (layer.creativeFilterType) {
                        CreativeFilterType.HALFTONE -> PhotoCompositingEngine.applyHalftoneFilter(
                            source = tempBmp,
                            cellSize = layer.filterCellSize,
                            angleDeg = layer.filterAngle,
                            dotColor = layer.duotoneShadowColor,
                            paperColor = layer.duotoneHighlightColor
                        )
                        CreativeFilterType.PIXELATE -> PhotoCompositingEngine.applyPixelateFilter(tempBmp, layer.filterCellSize)
                        CreativeFilterType.CRYSTALLIZE -> PhotoCompositingEngine.applyCrystallizeFilter(tempBmp, layer.filterCellSize)
                        CreativeFilterType.CHROMATIC_ABERRATION -> PhotoCompositingEngine.applyChromaticAberrationFilter(
                            source = tempBmp,
                            shiftPx = layer.aberrationShiftPx,
                            angleDeg = layer.filterAngle
                        )
                        else -> tempBmp
                    }
                    procBmp.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
                    if (procBmp !== tempBmp) procBmp.recycle()
                }

                // 3. Upgraded PixelLab Erase Color (Perceptual RGB Distance + Contiguous Flood + Spill Suppression)
                if (hasChromaKey) {
                    val keyColor = layer.eraseColor
                    val tolerance = layer.eraseColorTolerance.coerceIn(0f, 100f) * 2.55f
                    val smoothness = layer.eraseColorSmoothness.coerceIn(0f, 50f) * 2.55f
                    val spillAmount = layer.eraseColorSpillSuppression.coerceIn(0f, 1f)
                    val kr = Color.red(keyColor)
                    val kg = Color.green(keyColor)
                    val kb = Color.blue(keyColor)
                    val outerDist = tolerance + smoothness

                    val dists = FloatArray(pixels.size)
                    for (i in pixels.indices) {
                        val color = pixels[i]
                        if (Color.alpha(color) > 0) {
                            val dr = Color.red(color) - kr
                            val dg = Color.green(color) - kg
                            val db = Color.blue(color) - kb
                            dists[i] = sqrt((0.30 * dr * dr + 0.59 * dg * dg + 0.11 * db * db)).toFloat()
                        } else {
                            dists[i] = 0f
                        }
                    }

                    // If Contiguous Mode is enabled, flood-fill from image borders across matching/transparent pixels
                    val eligibleMask: BooleanArray? = if (layer.eraseColorContiguous) {
                        val reached = BooleanArray(pixels.size)
                        val queue = IntArray(pixels.size)
                        var head = 0
                        var tail = 0
                        fun enqueue(idx: Int) {
                            if (!reached[idx] && (Color.alpha(pixels[idx]) < 16 || dists[idx] <= outerDist)) {
                                reached[idx] = true
                                queue[tail++] = idx
                            }
                        }
                        for (x in 0 until bmpW) {
                            enqueue(x)
                            enqueue((bmpH - 1) * bmpW + x)
                        }
                        for (y in 0 until bmpH) {
                            enqueue(y * bmpW)
                            enqueue(y * bmpW + (bmpW - 1))
                        }
                        while (head < tail) {
                            val idx = queue[head++]
                            val x = idx % bmpW
                            val y = idx / bmpW
                            if (x > 0) enqueue(idx - 1)
                            if (x + 1 < bmpW) enqueue(idx + 1)
                            if (y > 0) enqueue(idx - bmpW)
                            if (y + 1 < bmpH) enqueue(idx + bmpW)
                        }
                        reached
                    } else null

                    val spillRange = (smoothness + 65f).coerceAtLeast(16f)
                    for (i in pixels.indices) {
                        val color = pixels[i]
                        val a = Color.alpha(color)
                        if (a == 0) continue
                        if (eligibleMask != null && !eligibleMask[i]) continue

                        val dist = dists[i]
                        if (dist <= tolerance) {
                            pixels[i] = 0
                        } else {
                            var newAlpha = a
                            if (smoothness > 0.5f && dist < outerDist) {
                                val t = ((dist - tolerance) / smoothness).coerceIn(0f, 1f)
                                val smoothT = t * t * (3f - 2f * t)
                                newAlpha = (a * smoothT).toInt().coerceIn(0, 255)
                            }
                            var r = (color ushr 16) and 0xFF
                            var g = (color ushr 8) and 0xFF
                            var b = color and 0xFF
                            if (spillAmount > 0.01f && dist < tolerance + spillRange) {
                                val spillWeight = (1f - ((dist - tolerance).coerceAtLeast(0f) / spillRange)).coerceIn(0f, 1f) * spillAmount
                                val neutralLuma = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
                                r = (r + (neutralLuma - r) * spillWeight).roundToInt().coerceIn(0, 255)
                                g = (g + (neutralLuma - g) * spillWeight).roundToInt().coerceIn(0, 255)
                                b = (b + (neutralLuma - b) * spillWeight).roundToInt().coerceIn(0, 255)
                            }
                            pixels[i] = (newAlpha shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }
                }

                // 4. Hardware-Independent Gaussian Blur (3-pass separable box blur ≈ true smooth Gaussian for export / API < 31)
                if (hasBlur) {
                    val radiusPx = (layer.gaussianBlurRadius * (bmpW / totalW) * 0.48f).roundToInt().coerceIn(1, 36)
                    applyFastBoxBlur(pixels, bmpW, bmpH, radiusPx)
                    applyFastBoxBlur(pixels, bmpW, bmpH, radiusPx)
                    applyFastBoxBlur(pixels, bmpW, bmpH, radiusPx)
                }

                tempBmp.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
                if (hasLiveHslTone) {
                    LiveAdjustmentStackEngine.applyLiveHslAndSplitToneInPlace(tempBmp, layer.liveHslTone)
                }
                val fxBmp = if (hasExtraPhotoFilters) {
                    val fx = ColorGradingEngine.applyExtraPhotoFilters(tempBmp, layer)
                    if (fx !== tempBmp) tempBmp.recycle()
                    fx
                } else tempBmp
                val finalBmp = if (hasSnapseedFx) {
                    val deOverlay = layer.snapseed.doubleExposure.overlayImageUri?.let { getCachedBitmap(it) }
                    val snapBmp = SnapseedPhotoEngine.applyEffects(fxBmp, layer.snapseed, deOverlay)
                    if (snapBmp !== fxBmp) fxBmp.recycle()
                    snapBmp
                } else fxBmp
                pixelPassBitmapCache.put(layer.id, CachedPixelBitmap(cacheHash, pad, finalBmp))?.bitmap?.recycle()
                val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    this.alpha = alpha
                }
                canvas.drawBitmap(finalBmp, Rect(0, 0, finalBmp.width, finalBmp.height), RectF(-pad, -pad, w + pad, h + pad), drawPaint)
            } catch (_: OutOfMemoryError) {
                drawLayerContentDirect(canvas, layer, alpha, gpuShadersEnabled, contrastLevel, maximizeTextContrast)
            }
        } else if (hasActiveMask || hasBezierMask || hasOverlayOrVignette) {
            val rawBounds = RectF(-strokeAndEffectPad, -strokeAndEffectPad, w + strokeAndEffectPad, h + strokeAndEffectPad)
            val bounds = if (gpuShadersEnabled && canvas.isHardwareAccelerated) {
                GpuHardwareAccelerator.alignBoundsToGpuTileGrid(rawBounds)
            } else {
                rawBounds
            }
            val layerAlphaPaint = if (alpha < 255) Paint().apply { this.alpha = alpha } else null
            val saveCount = canvas.saveLayer(bounds, layerAlphaPaint)
            // Draw content & SRC_ATOP overlays at full 255 inside isolated layer, then apply layer alpha once!
            drawLayerContentDirect(canvas, layer, 255, gpuShadersEnabled, contrastLevel, maximizeTextContrast)
            if (hasOverlayOrVignette) {
                applyOverlayAndVignette(canvas, layer, w, h, 255, strokeAndEffectPad)
            }
            if (hasActiveMask) {
                applyNonDestructiveMask(canvas, layer, bounds)
            }
            if (hasBezierMask) {
                applyBezierPolygonMask(canvas, layer, bounds)
            }
            canvas.restoreToCount(saveCount)
        } else {
            drawLayerContentDirect(canvas, layer, alpha, gpuShadersEnabled, contrastLevel, maximizeTextContrast)
        }
    }

    /**
     * PixelLab 1:1 Bezier Polygon In / Out Mask:
     * - bezierMaskInvert == false ("In"): hides pixels INSIDE the Bezier curve
     * - bezierMaskInvert == true ("Out"): hides pixels OUTSIDE the Bezier curve
     */
    private fun applyBezierPolygonMask(canvas: Canvas, layer: DesignLayer, bounds: RectF) {
        val nodes = layer.bezierMaskNodes
        if (nodes.size < 3) return
        val maskPath = Path().apply {
            moveTo(nodes[0].x, nodes[0].y)
            for (i in 1 until nodes.size) {
                val prev = nodes[i - 1]
                val curr = nodes[i]
                cubicTo(prev.cp2x, prev.cp2y, curr.cp1x, curr.cp1y, curr.x, curr.y)
            }
            val last = nodes.last()
            val first = nodes.first()
            cubicTo(last.cp2x, last.cp2y, first.cp1x, first.cp1y, first.x, first.y)
            close()
        }
        val mode = if (layer.bezierMaskInvert) PorterDuff.Mode.DST_IN else PorterDuff.Mode.DST_OUT
        val maskSave = canvas.saveLayer(bounds, Paint().apply {
            xfermode = PorterDuffXfermode(mode)
        })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.BLACK
            if (layer.bezierMaskFeather > 0.5f) {
                maskFilter = BlurMaskFilter(layer.bezierMaskFeather.coerceIn(1f, 45f), BlurMaskFilter.Blur.NORMAL)
            }
        }
        canvas.drawPath(maskPath, p)
        canvas.restoreToCount(maskSave)
    }

    private fun applyOverlayAndVignette(
        canvas: Canvas,
        layer: DesignLayer,
        w: Float,
        h: Float,
        alpha: Int,
        extraPad: Float = 40f
    ) {
        val pad = maxOf(
            layer.strokeWidth + if (layer.outerStrokeEnabled) (layer.outerStrokeWidth + layer.outerStrokeGap) * 2f else 0f,
            layer.depth3D,
            layer.shadowBlur * 2f + maxOf(abs(layer.shadowOffsetX), abs(layer.shadowOffsetY)),
            extraPad,
            40f
        )
        val rect = RectF(-pad, -pad, w + pad, h + pad)
        if (layer.colorOverlayEnabled && layer.colorOverlayOpacity > 0.01f) {
            val colA = Color.alpha(layer.colorOverlayColor).coerceAtLeast(1) / 255f
            val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                color = layer.colorOverlayColor
                this.alpha = (layer.colorOverlayOpacity.coerceIn(0f, 1f) * colA * alpha).toInt().coerceIn(0, 255)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            canvas.drawRect(rect, overlayPaint)
        }
        if (layer.gradientOverlayEnabled && layer.gradientOverlayOpacity > 0.01f) {
            val gradAlpha = (layer.gradientOverlayOpacity.coerceIn(0f, 1f) * alpha).toInt().coerceIn(0, 255)
            val startCol = (gradAlpha shl 24) or (layer.gradientOverlayStartColor and 0x00FFFFFF)
            val endCol = (gradAlpha shl 24) or (layer.gradientOverlayEndColor and 0x00FFFFFF)
            val cx = w / 2f
            val cy = h / 2f
            val gradShader: Shader = when (layer.gradientOverlayType) {
                FillType.RADIAL_GRADIENT -> {
                    val rad = (maxOf(w, h) * 0.65f).coerceAtLeast(1f)
                    RadialGradient(cx, cy, rad, startCol, endCol, Shader.TileMode.CLAMP)
                }
                FillType.SWEEP_GRADIENT -> {
                    val sw = SweepGradient(cx, cy, intArrayOf(startCol, endCol, startCol), floatArrayOf(0f, 0.5f, 1f))
                    if (abs(layer.gradientOverlayAngle) > 0.1f) {
                        val m = Matrix()
                        m.setRotate(layer.gradientOverlayAngle, cx, cy)
                        sw.setLocalMatrix(m)
                    }
                    sw
                }
                else -> {
                    val angleRad = Math.toRadians(layer.gradientOverlayAngle.toDouble())
                    val halfDiag = hypot(w.toDouble(), h.toDouble()).toFloat() / 2f
                    val dx = (cos(angleRad) * halfDiag).toFloat()
                    val dy = (sin(angleRad) * halfDiag).toFloat()
                    LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, startCol, endCol, Shader.TileMode.CLAMP)
                }
            }
            val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = gradShader
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            canvas.drawRect(rect, gradPaint)
        }
        if (layer.patternOverlayEnabled && layer.patternOverlayOpacity > 0.01f) {
            val patAlpha = (layer.patternOverlayOpacity.coerceIn(0f, 1f) * alpha).toInt().coerceIn(0, 255)
            val fgCol = (patAlpha shl 24) or (layer.patternOverlayColor and 0x00FFFFFF)
            val patData = PatternFillData(
                motif = layer.patternOverlayMotif,
                tileMode = PatternTileMode.GRID,
                scale = layer.patternOverlayScale.coerceIn(0.25f, 4f),
                spacing = 0.25f,
                rotation = 0f,
                foregroundColor = fgCol,
                backgroundColor = Color.TRANSPARENT
            )
            val patPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = ProFillAndStrokeShaders.buildPatternFillShader(patData)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            canvas.drawRect(rect, patPaint)
        }
        if (layer.customPatternEnabled && layer.customPatternOpacity > 0.01f) {
            val customShader = CustomBrushAndPatternEngine.buildCustomPatternShader(context, layer)
            if (customShader != null) {
                val customPatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = customShader
                    this.alpha = (layer.customPatternOpacity.coerceIn(0.05f, 1f) * alpha).toInt().coerceIn(0, 255)
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                canvas.drawRect(rect, customPatPaint)
            }
        }
        if (layer.vignetteStrength > 0.01f) {
            val cx = w / 2f
            val cy = h / 2f
            val maxR = (hypot(w.toDouble(), h.toDouble()).toFloat() * 0.55f).coerceAtLeast(10f)
            val innerStop = (1f - layer.vignetteRadius.coerceIn(0.2f, 1f) * 0.7f).coerceIn(0.1f, 0.85f)
            val edgeAlpha = (layer.vignetteStrength.coerceIn(0f, 1f) * 235f * (alpha / 255f)).toInt().coerceIn(0, 255)
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                shader = RadialGradient(
                    cx, cy, maxR,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(edgeAlpha, 0, 0, 0)),
                    floatArrayOf(0f, innerStop, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(rect, vigPaint)
        }
    }

    private fun applyNonDestructiveMask(canvas: Canvas, layer: DesignLayer, bounds: RectF) {
        val compositeMode = if (layer.maskInverted) PorterDuff.Mode.DST_IN else PorterDuff.Mode.DST_OUT
        val maskSave = canvas.saveLayer(bounds, Paint().apply {
            xfermode = PorterDuffXfermode(compositeMode)
        })

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.BLACK
        }

        for (stroke in layer.eraserPaths) {
            if (stroke.points.isEmpty()) continue
            strokePaint.strokeWidth = stroke.width.coerceAtLeast(1f)
            strokePaint.xfermode = if (stroke.isRestore) PorterDuffXfermode(PorterDuff.Mode.CLEAR) else null
            val softBlur = ((1f - stroke.hardness.coerceIn(0f, 1f)) * stroke.width * 0.45f) + layer.maskFeather
            strokePaint.maskFilter = if (softBlur > 0.5f) {
                BlurMaskFilter(softBlur.coerceAtMost(60f), BlurMaskFilter.Blur.NORMAL)
            } else null

            val path = Path()
            path.moveTo(stroke.points[0].first, stroke.points[0].second)
            if (stroke.points.size == 1) {
                path.lineTo(stroke.points[0].first + 0.1f, stroke.points[0].second + 0.1f)
            } else {
                for (i in 1 until stroke.points.size) {
                    path.lineTo(stroke.points[i].first, stroke.points[i].second)
                }
            }
            canvas.drawPath(path, strokePaint)
        }

        canvas.restoreToCount(maskSave)
    }

    private fun applyFastBoxBlur(pixels: IntArray, w: Int, h: Int, radius: Int) {
        if (radius <= 0 || w <= 1 || h <= 1) return
        val temp = IntArray(pixels.size)
        val div = radius * 2 + 1

        // Horizontal pass
        for (y in 0 until h) {
            var aSum = 0; var rSum = 0; var gSum = 0; var bSum = 0
            val rowOff = y * w
            for (k in -radius..radius) {
                val p = pixels[rowOff + k.coerceIn(0, w - 1)]
                aSum += (p ushr 24) and 0xFF
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (x in 0 until w) {
                temp[rowOff + x] = ((aSum / div) shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outP = pixels[rowOff + (x - radius).coerceIn(0, w - 1)]
                val inP = pixels[rowOff + (x + radius + 1).coerceIn(0, w - 1)]
                aSum += ((inP ushr 24) and 0xFF) - ((outP ushr 24) and 0xFF)
                rSum += ((inP ushr 16) and 0xFF) - ((outP ushr 16) and 0xFF)
                gSum += ((inP ushr 8) and 0xFF) - ((outP ushr 8) and 0xFF)
                bSum += (inP and 0xFF) - (outP and 0xFF)
            }
        }

        // Vertical pass
        for (x in 0 until w) {
            var aSum = 0; var rSum = 0; var gSum = 0; var bSum = 0
            for (k in -radius..radius) {
                val p = temp[k.coerceIn(0, h - 1) * w + x]
                aSum += (p ushr 24) and 0xFF
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (y in 0 until h) {
                pixels[y * w + x] = ((aSum / div) shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outP = temp[(y - radius).coerceIn(0, h - 1) * w + x]
                val inP = temp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                aSum += ((inP ushr 24) and 0xFF) - ((outP ushr 24) and 0xFF)
                rSum += ((inP ushr 16) and 0xFF) - ((outP ushr 16) and 0xFF)
                gSum += ((inP ushr 8) and 0xFF) - ((outP ushr 8) and 0xFF)
                bSum += (inP and 0xFF) - (outP and 0xFF)
            }
        }
    }

    private fun drawLayerReflection(
        canvas: Canvas,
        layer: DesignLayer,
        alpha: Int,
        gpuShadersEnabled: Boolean,
        contrastLevel: String,
        maximizeTextContrast: Boolean
    ) {
        val w = layer.width
        val h = layer.height
        val pad = maxOf(layer.strokeWidth, layer.depth3D, 32f)
        val reflectTop = h + layer.reflectionOffset
        val reflectBounds = RectF(-pad, reflectTop - pad, w + pad, reflectTop + h + pad)
        val saveCount = canvas.saveLayer(reflectBounds, null)

        canvas.save()
        canvas.translate(0f, h * 2f + layer.reflectionOffset)
        canvas.scale(1f, -1f)
        // Draw mirrored layer without nested reflection or 3D floor shadow
        val mirroredLayer = layer.copy(reflectionEnabled = false, shadow3DEnabled = false)
        drawLayerContentDirect(canvas, mirroredLayer, alpha, gpuShadersEnabled, contrastLevel, maximizeTextContrast)
        canvas.restore()

        val fadeAlpha = (layer.reflectionOpacity.coerceIn(0f, 1f) * 255f).toInt()
        val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            shader = LinearGradient(
                0f, reflectTop,
                0f, reflectTop + h * 0.85f,
                Color.argb(fadeAlpha, 0, 0, 0),
                Color.argb(0, 0, 0, 0),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(reflectBounds, fadePaint)
        canvas.restoreToCount(saveCount)
    }

    private fun draw3DFloorShadow(canvas: Canvas, layer: DesignLayer, alpha: Int) {
        val w = layer.width
        val h = layer.height
        val expand = layer.shadow3DExpand.coerceIn(0.4f, 1.8f)
        val sw = w * expand
        val sh = (h * 0.18f * expand).coerceIn(10f, 80f)
        val cx = w / 2f
        val cy = h + layer.shadow3DOffsetY + sh * 0.5f
        val finalAlpha = (layer.shadow3DOpacity.coerceIn(0f, 1f) * alpha).toInt().coerceIn(0, 255)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(finalAlpha, 12, 14, 24)
            style = Paint.Style.FILL
            if (layer.shadow3DBlur > 0.5f) {
                maskFilter = BlurMaskFilter(layer.shadow3DBlur.coerceIn(1f, 80f), BlurMaskFilter.Blur.NORMAL)
            }
        }
        canvas.drawOval(RectF(cx - sw / 2f, cy - sh / 2f, cx + sw / 2f, cy + sh / 2f), shadowPaint)
    }

    private fun applyFillShader(paint: Paint, layer: DesignLayer, w: Float, h: Float, alpha: Int) {
        paint.shader = null
        if (layer.freeformGradientEnabled && layer.freeformPins.isNotEmpty()) {
            val freeformShader = PuppetWarpAndMockupStudioEngine.createFreeformGradientShader(
                w = w,
                h = h,
                pins = layer.freeformPins,
                alpha = alpha
            )
            if (freeformShader != null) {
                paint.shader = freeformShader
                paint.alpha = alpha
                return
            }
        }
        val baseStops = if (layer.gradientStops.size >= 2) {
            layer.gradientStops.sortedBy { it.offset }
        } else {
            listOf(GradientStop(0f, layer.fillColor, 0.5f), GradientStop(1f, layer.fillColorEnd, 0.5f))
        }
        val expanded = com.example.ui.editor.expandGradientStopsWithMidpoints(baseStops)
        val stopColors = IntArray(expanded.size) { expanded[it].second }
        val stopPositions = FloatArray(expanded.size) { expanded[it].first.coerceIn(0f, 1f) }

        val focalX = w * layer.gradientCenterX.coerceIn(0f, 1f)
        val focalY = h * layer.gradientCenterY.coerceIn(0f, 1f)

        when (layer.fillType) {
            FillType.SOLID -> {
                paint.color = layer.fillColor
                paint.alpha = alpha
            }
            FillType.LINEAR_GRADIENT -> {
                val angleRad = Math.toRadians(layer.fillGradientAngle.toDouble())
                val cx = w / 2f
                val cy = h / 2f
                val halfDiag = hypot(w.toDouble(), h.toDouble()).toFloat() / 2f
                val dx = (cos(angleRad) * halfDiag).toFloat()
                val dy = (sin(angleRad) * halfDiag).toFloat()
                paint.shader = LinearGradient(
                    cx - dx, cy - dy, cx + dx, cy + dy,
                    stopColors, stopPositions, Shader.TileMode.CLAMP
                )
                paint.alpha = alpha
            }
            FillType.RADIAL_GRADIENT -> {
                val radius = (maxOf(w, h) * layer.gradientRadiusScale.coerceIn(0.15f, 1.6f)).coerceAtLeast(1f)
                paint.shader = RadialGradient(
                    focalX, focalY, radius,
                    stopColors, stopPositions, Shader.TileMode.CLAMP
                )
                paint.alpha = alpha
            }
            FillType.SWEEP_GRADIENT -> {
                val sweep = SweepGradient(focalX, focalY, stopColors, stopPositions)
                if (abs(layer.fillGradientAngle) > 0.1f) {
                    val m = Matrix()
                    m.setRotate(layer.fillGradientAngle, focalX, focalY)
                    sweep.setLocalMatrix(m)
                }
                paint.shader = sweep
                paint.alpha = alpha
            }
            FillType.TEXTURE -> {
                if (layer.textureType == "image" && !layer.textureImageUri.isNullOrBlank()) {
                    val bmp = getCachedBitmap(layer.textureImageUri)
                    if (bmp != null) {
                        val shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                        val m = Matrix()
                        val baseScale = maxOf(w / bmp.width.toFloat(), h / bmp.height.toFloat()) * layer.textureScale.coerceIn(0.2f, 4f)
                        m.setScale(baseScale, baseScale)
                        shader.setLocalMatrix(m)
                        paint.shader = shader
                        paint.alpha = alpha
                        return
                    }
                }
                paint.shader = createTextureShader(layer.textureType, layer.fillColor, layer.textureScale)
                paint.alpha = alpha
            }
            FillType.MESH_GRADIENT -> {
                val mesh = layer.meshGradient ?: MeshGradientData()
                paint.shader = ProFillAndStrokeShaders.buildMeshGradientShader(mesh, w, h)
                paint.alpha = alpha
            }
            FillType.PATTERN -> {
                val pattern = layer.patternFill ?: PatternFillData(foregroundColor = layer.fillColor)
                paint.shader = ProFillAndStrokeShaders.buildPatternFillShader(pattern)
                paint.alpha = alpha
            }
        }
    }

    private fun configureProStroke(paint: Paint, layer: DesignLayer, starCornerRadius: Float = 0f) {
        paint.strokeCap = when (layer.strokeCap) {
            StrokeCapStyle.BUTT -> Paint.Cap.BUTT
            StrokeCapStyle.SQUARE -> Paint.Cap.SQUARE
            StrokeCapStyle.ROUND -> Paint.Cap.ROUND
        }
        paint.strokeJoin = when (layer.strokeJoin) {
            StrokeJoinStyle.MITER -> Paint.Join.MITER
            StrokeJoinStyle.BEVEL -> Paint.Join.BEVEL
            StrokeJoinStyle.ROUND -> Paint.Join.ROUND
        }
        val dashEffect = if (layer.strokeDashLength > 0.5f) {
            val gap = if (layer.strokeDashGap > 0.5f) layer.strokeDashGap else layer.strokeDashLength
            DashPathEffect(floatArrayOf(layer.strokeDashLength, gap), layer.strokeDashOffset)
        } else null

        paint.pathEffect = when {
            dashEffect != null && starCornerRadius > 0f -> ComposePathEffect(dashEffect, CornerPathEffect(starCornerRadius))
            dashEffect != null -> dashEffect
            starCornerRadius > 0f -> CornerPathEffect(starCornerRadius)
            else -> null
        }
    }

    private fun drawLayerContentDirect(
        canvas: Canvas,
        layer: DesignLayer,
        alpha: Int,
        gpuShadersEnabled: Boolean,
        contrastLevel: String = "default",
        maximizeTextContrast: Boolean = false
    ) {
        val w = layer.width
        val h = layer.height
        if (w <= 0f || h <= 0f) return

        // 1. Image specific drawing
        if (layer.type == LayerType.IMAGE) {
            val clipLeft = layer.cropLeft * w
            val clipTop = layer.cropTop * h
            val clipRight = layer.cropRight * w
            val clipBottom = layer.cropBottom * h
            scratchRectF.set(clipLeft, clipTop, clipRight, clipBottom)
            val maxCropRadius = minOf(scratchRectF.width(), scratchRectF.height()) * 0.5f
            val cornerR = layer.cornerRadius.coerceIn(0f, maxCropRadius)
            val clipPath = if (cornerR > 0.5f) {
                pooledImageClipPath.apply {
                    reset()
                    addRoundRect(scratchRectF, cornerR, cornerR, Path.Direction.CW)
                }
            } else null

            if (layer.shadowEnabled) {
                val glowFactor = if (layer.shadowOuterGlow) 1.5f else 1f
                val sOffX = if (layer.shadowOuterGlow) 0f else layer.shadowOffsetX
                val sOffY = if (layer.shadowOuterGlow) 0f else layer.shadowOffsetY
                val blurR = (layer.shadowBlur * glowFactor).coerceIn(0.5f, 80f)
                pooledImageShadowPaint.color = layer.shadowColor
                pooledImageShadowPaint.alpha = ((Color.alpha(layer.shadowColor) / 255f) * alpha).toInt().coerceIn(0, 255)
                pooledImageShadowPaint.maskFilter = if (blurR > 0.5f) BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL) else null
                canvas.save()
                canvas.translate(sOffX, sOffY)
                if (clipPath != null) canvas.drawPath(clipPath, pooledImageShadowPaint) else canvas.drawRect(scratchRectF, pooledImageShadowPaint)
                canvas.restore()
            }

            val bmp = getCachedBitmap(layer.imageAssetUri)
            if (bmp != null) {
                canvas.save()
                if (clipPath != null) canvas.clipPath(clipPath) else canvas.clipRect(scratchRectF)

                pooledImageDrawPaint.alpha = alpha
                if (layer.puppetPins.isNotEmpty()) {
                    PuppetWarpAndMockupStudioEngine.drawPuppetWarpedBitmap(
                        canvas = canvas,
                        bitmap = bmp,
                        w = w,
                        h = h,
                        pins = layer.puppetPins,
                        paint = pooledImageDrawPaint
                    )
                } else if (layer.envelopeWarpType != EnvelopeWarpType.NONE) {
                    EnvelopeWarpAndPerspectiveEngine.drawEnvelopeWarpedBitmap(
                        canvas = canvas,
                        bitmap = bmp,
                        w = w,
                        h = h,
                        warpType = layer.envelopeWarpType,
                        bend = layer.envelopeBend,
                        distortH = layer.envelopeDistortH,
                        distortV = layer.envelopeDistortV,
                        paint = pooledImageDrawPaint
                    )
                } else {
                    scratchSrcRect.set(0, 0, bmp.width, bmp.height)
                    scratchDestRectF.set(0f, 0f, w, h)
                    canvas.drawBitmap(bmp, scratchSrcRect, scratchDestRectF, pooledImageDrawPaint)
                }
                canvas.restore()
            } else {
                val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF2A2B3D.toInt()
                    style = Paint.Style.FILL
                }
                if (clipPath != null) canvas.drawPath(clipPath, placeholderPaint) else canvas.drawRect(scratchRectF, placeholderPaint)
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF263CD9.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }
                if (clipPath != null) canvas.drawPath(clipPath, borderPaint) else canvas.drawRect(scratchRectF, borderPaint)
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 24f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("Image Layer", scratchRectF.centerX(), scratchRectF.centerY() + 8f, textPaint)
            }

            if (layer.strokeWidth > 0f) {
                pooledImageStrokePaint.color = layer.strokeColor
                pooledImageStrokePaint.strokeWidth = layer.strokeWidth
                pooledImageStrokePaint.alpha = alpha
                if (clipPath != null) canvas.drawPath(clipPath, pooledImageStrokePaint) else canvas.drawRect(scratchRectF, pooledImageStrokePaint)
            }

            if (layer.showPerspectiveGrid) {
                drawPerspectiveGridOverlay(canvas, w, h)
            }
            return
        }

        // 1.5 ISOMETRIC_CUBE Drawing style
        if (layer.type == LayerType.ISOMETRIC_CUBE) {
            val topPath = pooledCubeTopPath.apply {
                reset()
                moveTo(w / 2f, 0f)
                lineTo(0f, h / 4f)
                lineTo(w / 2f, h / 2f)
                lineTo(w, h / 4f)
                close()
            }
            val leftPath = pooledCubeLeftPath.apply {
                reset()
                moveTo(0f, h / 4f)
                lineTo(w / 2f, h / 2f)
                lineTo(w / 2f, h)
                lineTo(0f, 3f * h / 4f)
                close()
            }
            val rightPath = pooledCubeRightPath.apply {
                reset()
                moveTo(w / 2f, h / 2f)
                lineTo(w, h / 4f)
                lineTo(w, 3f * h / 4f)
                lineTo(w / 2f, h)
                close()
            }

            val baseColor = layer.fillColor
            val topColor = baseColor
            val leftColor = blendWithShade(baseColor, 0.7f)
            val rightColor = blendWithShade(baseColor, 0.85f)

            val pPaint = pooledCubeFillPaint
            pPaint.color = leftColor
            pPaint.alpha = alpha
            canvas.drawPath(leftPath, pPaint)

            pPaint.color = rightColor
            pPaint.alpha = alpha
            canvas.drawPath(rightPath, pPaint)

            pPaint.color = topColor
            pPaint.alpha = alpha
            canvas.drawPath(topPath, pPaint)

            if (layer.strokeWidth > 0f) {
                val sPaint = pooledCubeStrokePaint
                sPaint.color = layer.strokeColor
                sPaint.strokeWidth = layer.strokeWidth
                sPaint.alpha = alpha
                canvas.drawPath(leftPath, sPaint)
                canvas.drawPath(rightPath, sPaint)
                canvas.drawPath(topPath, sPaint)
            }
            if (layer.showPerspectiveGrid) {
                drawPerspectiveGridOverlay(canvas, w, h)
            }
            return
        }

        // 2. TEXT Drawing — Full PixelLab & Illustrator Character Feature Parity
        if (layer.type == LayerType.TEXT) {
            drawTextLayerFull(canvas, layer, alpha, contrastLevel, maximizeTextContrast)
            return
        }

        // 3. Regular procedural vector paths
        val path = getCachedPath(layer)
        drawLayerContentDirectWithPath(canvas, layer, path, alpha, gpuShadersEnabled, contrastLevel, maximizeTextContrast)
    }

    private fun drawTextLayerFull(
        canvas: Canvas,
        layer: DesignLayer,
        alpha: Int,
        contrastLevel: String,
        maximizeTextContrast: Boolean
    ) {
        val w = layer.width
        val h = layer.height
        val lineMult = layer.lineSpacing.coerceIn(0.7f, 3.0f)
        val displayText = layer.formattedDisplayText()
        val lines = displayText.split("\n")
        val smallCapFactor = if (layer.textCase == TextCaseMode.SMALL_CAPS) 0.85f else 1f
        val effectiveTextSize = (layer.textSize * layer.textScaleY.coerceIn(0.4f, 2.5f) * smallCapFactor).coerceAtLeast(1f)
        val lineHeight = effectiveTextSize * lineMult
        val startY = h / 2f - (lines.size - 1) * lineHeight * 0.5f + effectiveTextSize * 0.32f + layer.baselineShift
        val padL = layer.textPaddingLeft.coerceIn(0f, 120f)
        val padR = layer.textPaddingRight.coerceIn(0f, 120f)
        val startX = when (layer.textAlignment) {
            TextAlignment.LEFT -> padL
            TextAlignment.CENTER -> (w + padL - padR) / 2f
            TextAlignment.RIGHT -> w - padR
        }

        val baseTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.alpha = alpha
            textSize = effectiveTextSize
            textScaleX = (layer.textScaleX / layer.textScaleY.coerceAtLeast(0.1f)).coerceIn(0.25f, 4f)
            typeface = getCachedTypeface(layer.fontName, layer.isBold, layer.isItalic)
            textAlign = when (layer.textAlignment) {
                TextAlignment.LEFT -> Paint.Align.LEFT
                TextAlignment.CENTER -> Paint.Align.CENTER
                TextAlignment.RIGHT -> Paint.Align.RIGHT
            }
            letterSpacing = layer.letterSpacing
            isUnderlineText = layer.isUnderline
            isStrikeThruText = layer.isStrikethrough
        }

        // Compute tight text block bounds for Text Background Box or High-Contrast Backing
        var maxLineWidth = 0f
        for (ln in lines) {
            val lw = baseTextPaint.measureText(ln)
            if (lw > maxLineWidth) maxLineWidth = lw
        }
        val blockTop = startY - effectiveTextSize * 0.85f
        val blockBottom = startY + (lines.size - 1) * lineHeight + effectiveTextSize * 0.25f
        val blockLeft = when (layer.textAlignment) {
            TextAlignment.LEFT -> padL
            TextAlignment.CENTER -> (w + padL - padR - maxLineWidth) / 2f
            TextAlignment.RIGHT -> w - padR - maxLineWidth
        }
        val blockRight = blockLeft + maxLineWidth

        // PixelLab Text Background Box
        if (layer.textBgEnabled) {
            val bgRect = RectF(
                blockLeft - layer.textBgPaddingLeft - padL * 0.5f,
                blockTop - layer.textBgPaddingTop,
                blockRight + layer.textBgPaddingRight + padR * 0.5f,
                blockBottom + layer.textBgPaddingBottom
            )
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.textBgColor
                style = Paint.Style.FILL
                this.alpha = ((Color.alpha(layer.textBgColor) / 255f) * alpha).toInt().coerceIn(0, 255)
            }
            val cr = layer.textBgCornerRadius.coerceIn(0f, minOf(bgRect.width(), bgRect.height()) / 2f)
            canvas.drawRoundRect(bgRect, cr, cr, bgPaint)
        } else if (maximizeTextContrast) {
            val fc = layer.fillColor
            val isLightText = (((fc shr 16) and 0xFF) + ((fc shr 8) and 0xFF) + (fc and 0xFF)) > 380
            val bgCol = if (isLightText) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = bgCol
                style = Paint.Style.FILL
                this.alpha = (alpha * 0.9f).toInt()
            }
            val bgRect = RectF(blockLeft - 14f, blockTop - 10f, blockRight + 14f, blockBottom + 10f)
            canvas.drawRoundRect(bgRect, 10f, 10f, bgPaint)
            val boPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLightText) 0xFF35354F.toInt() else 0xFFD8D8DF.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1f
                this.alpha = alpha
            }
            canvas.drawRoundRect(bgRect, 10f, 10f, boPaint)
        }

        // Special ASCII color-per-character mode
        val colorList = if (layer.imageAssetUri?.startsWith("ascii_colors:") == true) {
            try {
                layer.imageAssetUri.substringAfter("ascii_colors:").split(",").map { it.toInt() }
            } catch (e: Exception) {
                null
            }
        } else null

        if (colorList != null && layer.warpType == WarpType.NONE && layer.curveValue == 0f &&
            layer.textPathPreset == TextPathPreset.NONE && layer.envelopeWarpType == EnvelopeWarpType.NONE
        ) {
            var charIndex = 0
            val charW = baseTextPaint.measureText(" ")
            for (yIdx in lines.indices) {
                val line = lines[yIdx]
                val lx = when (layer.textAlignment) {
                    TextAlignment.LEFT -> padL
                    TextAlignment.CENTER -> (w + padL - padR) / 2f - (line.length * charW) / 2f
                    TextAlignment.RIGHT -> w - padR - (line.length * charW)
                }
                for (xIdx in line.indices) {
                    val ch = line[xIdx].toString()
                    baseTextPaint.color = if (charIndex < colorList.size) colorList[charIndex] else layer.fillColor
                    baseTextPaint.alpha = alpha
                    canvas.drawText(ch, lx + xIdx * charW, startY + yIdx * lineHeight, baseTextPaint)
                    charIndex++
                }
                charIndex++
            }
            if (layer.showPerspectiveGrid) drawPerspectiveGridOverlay(canvas, w, h)
            return
        }

        // Precompute Envelope-Warped and/or Puppet-Warped Glyph Path once if Illustrator Envelope Warp or Puppet Warp is enabled
        val hasEnvelope = layer.envelopeWarpType != EnvelopeWarpType.NONE &&
            (abs(layer.envelopeBend) > 0.005f || abs(layer.envelopeDistortH) > 0.005f || abs(layer.envelopeDistortV) > 0.005f)
        val hasPuppet = layer.puppetPins.isNotEmpty()
        val envelopeTextPath: Path? = if (hasEnvelope || hasPuppet) {
            val rawGlyphPath = Path()
            val glyphSamplePaint = Paint(baseTextPaint).apply { textAlign = Paint.Align.LEFT }
            lines.forEachIndexed { i, ln ->
                val linePath = Path()
                val lw = glyphSamplePaint.measureText(ln)
                val lx = when (layer.textAlignment) {
                    TextAlignment.LEFT -> padL
                    TextAlignment.CENTER -> (w + padL - padR - lw) / 2f
                    TextAlignment.RIGHT -> w - padR - lw
                }
                glyphSamplePaint.getTextPath(ln, 0, ln.length, lx, startY + i * lineHeight, linePath)
                rawGlyphPath.addPath(linePath)
            }
            val envPath = if (hasEnvelope) {
                com.example.ui.editor.IllustratorGeometryEngine.applyEnvelopeWarpToPath(
                    source = rawGlyphPath,
                    w = w,
                    h = h,
                    warpType = layer.envelopeWarpType,
                    bend = layer.envelopeBend,
                    distortH = layer.envelopeDistortH,
                    distortV = layer.envelopeDistortV
                )
            } else rawGlyphPath
            if (hasPuppet) {
                PuppetWarpAndMockupStudioEngine.deformPathByPuppetPins(envPath, w, h, layer.puppetPins)
            } else envPath
        } else null

        // Precompute Illustrator Type-on-Path curve if active
        val boundTextPath: Path? = when {
            layer.textPathLayerId != null -> {
                val target = activeAllLayersRef.firstOrNull { it.id == layer.textPathLayerId }
                if (target != null) {
                    val p = Path(getCachedPath(target))
                    p.offset(target.x - layer.x, target.y - layer.y)
                    p
                } else null
            }
            layer.textPathPreset != TextPathPreset.NONE -> {
                com.example.ui.editor.IllustratorGeometryEngine.buildPresetTextPath(
                    preset = layer.textPathPreset,
                    w = w,
                    h = h,
                    flipSide = layer.textPathFlipSide
                )
            }
            else -> null
        }

        // Helper lambda that renders text with any Paint (straight, PixelLab 1:1 Curved, Type-on-Path, Envelope Warp, and Legacy Warp!)
        val drawTextWithPaint: (Canvas, Paint) -> Unit = { targetCanvas, paint ->
            val isFillPass = paint.style == Paint.Style.FILL && paint.maskFilter == null && paint.xfermode == null
            when {
                envelopeTextPath != null -> {
                    if (layer.textSpans.isEmpty() || !isFillPass) {
                        targetCanvas.drawPath(envelopeTextPath, paint)
                    } else {
                        // Render per-span colored glyph paths warped through the exact same Envelope Warp!
                        var globalOff = 0
                        for (lineIdx in lines.indices) {
                            val ln = lines[lineIdx]
                            val lw = baseTextPaint.measureText(ln)
                            var curX = when (layer.textAlignment) {
                                TextAlignment.LEFT -> padL
                                TextAlignment.CENTER -> (w + padL - padR - lw) / 2f
                                TextAlignment.RIGHT -> w - padR - lw
                            }
                            for (ci in ln.indices) {
                                val gIdx = globalOff + ci
                                val span = layer.textSpans.lastOrNull { gIdx in it.start until it.end }
                                val charPaint = Paint(paint).apply {
                                    if (span != null) {
                                        typeface = getCachedTypeface(span.fontName ?: layer.fontName, span.isBold ?: layer.isBold, span.isItalic ?: layer.isItalic)
                                        if (span.color != null) {
                                            shader = null
                                            color = span.color
                                            this.alpha = ((Color.alpha(span.color) / 255f) * alpha).toInt().coerceIn(0, 255)
                                        }
                                    }
                                }
                                val chStr = ln[ci].toString()
                                val chPath = Path()
                                charPaint.getTextPath(chStr, 0, 1, curX, startY + lineIdx * lineHeight, chPath)
                                val warpedChar = com.example.ui.editor.IllustratorGeometryEngine.applyEnvelopeWarpToPath(
                                    source = chPath, w = w, h = h,
                                    warpType = layer.envelopeWarpType,
                                    bend = layer.envelopeBend,
                                    distortH = layer.envelopeDistortH,
                                    distortV = layer.envelopeDistortV
                                )
                                targetCanvas.drawPath(warpedChar, charPaint)
                                curX += charPaint.measureText(chStr)
                            }
                            globalOff += ln.length + 1
                        }
                    }
                }
                boundTextPath != null -> {
                    val pm = PathMeasure(boundTextPath, false)
                    val pathLen = pm.length.coerceAtLeast(1f)
                    val hOff = layer.textPathOffset * pathLen
                    val vOff = if (layer.textPathFlipSide) layer.textSize * 0.65f else -layer.textSize * 0.15f
                    val singleText = layer.text.replace("\n", " ")
                    if (layer.textSpans.isEmpty()) {
                        targetCanvas.drawTextOnPath(singleText, boundTextPath, hOff, vOff, paint)
                    } else {
                        drawRichTextOnPath(targetCanvas, layer, singleText, boundTextPath, hOff, vOff, paint, alpha, isFillPass, centerOnPath = false)
                    }
                }
                layer.warpType != WarpType.NONE && layer.warpValue != 0f -> {
                    drawWarpedText(targetCanvas, layer, alpha, paint)
                }
                abs(layer.curveValue) > 0.5f -> {
                    // PixelLab 1:1 Centered Circular Arc Curve (-100..+100):
                    val singleText = layer.text.replace("\n", " ")
                    val measuredW = paint.measureText(singleText).coerceAtLeast(w * 0.45f)
                    val sweepDeg = (abs(layer.curveValue).coerceIn(1f, 100f) / 100f) * 320f
                    val sweepRad = Math.toRadians(sweepDeg.toDouble()).toFloat().coerceAtLeast(0.05f)
                    val radius = (measuredW / sweepRad).coerceIn(layer.textSize * 0.9f, 6000f)
                    val cx = w / 2f
                    val curvePath = Path()
                    val arcPaint = Paint(paint).apply { textAlign = Paint.Align.CENTER }
                    if (layer.curveValue > 0f) {
                        val cy = h / 2f + radius - layer.textSize * 0.15f
                        val startAngle = 270f - sweepDeg / 2f
                        curvePath.addArc(RectF(cx - radius, cy - radius, cx + radius, cy + radius), startAngle, sweepDeg)
                    } else {
                        val cy = h / 2f - radius + layer.textSize * 0.35f
                        val startAngle = 90f + sweepDeg / 2f
                        curvePath.addArc(RectF(cx - radius, cy - radius, cx + radius, cy + radius), startAngle, -sweepDeg)
                    }
                    if (layer.textSpans.isEmpty()) {
                        targetCanvas.drawTextOnPath(singleText, curvePath, 0f, 0f, arcPaint)
                    } else {
                        drawRichTextOnPath(targetCanvas, layer, singleText, curvePath, 0f, 0f, paint, alpha, isFillPass, centerOnPath = true)
                    }
                }
                else -> {
                    if (layer.textSpans.isEmpty()) {
                        for (i in lines.indices) {
                            targetCanvas.drawText(lines[i], startX, startY + i * lineHeight, paint)
                        }
                    } else {
                        drawRichTextSpans(
                            targetCanvas = targetCanvas,
                            layer = layer,
                            lines = lines,
                            basePaint = paint,
                            w = w,
                            padL = padL,
                            padR = padR,
                            startY = startY,
                            lineHeight = lineHeight,
                            alpha = alpha,
                            isFillPass = isFillPass
                        )
                    }
                }
            }
        }

        // 2a. Drop Shadow / Outer Glow for Text
        if (layer.shadowEnabled) {
            val glowMult = if (layer.shadowOuterGlow) 1.5f else 1f
            val offX = if (layer.shadowOuterGlow) 0f else layer.shadowOffsetX
            val offY = if (layer.shadowOuterGlow) 0f else layer.shadowOffsetY
            val blurR = (layer.shadowBlur * glowMult).coerceIn(0f, 80f)
            val shadowPaint = Paint(baseTextPaint).apply {
                style = Paint.Style.FILL
                color = layer.shadowColor
                this.alpha = ((Color.alpha(layer.shadowColor) / 255f) * alpha).toInt().coerceIn(0, 255)
                if (blurR > 0.5f) maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.save()
            canvas.translate(offX, offY)
            drawTextWithPaint(canvas, shadowPaint)
            canvas.restore()
        }

        // 2b. True 3D Studio Engine for Typography (3D Extrude & Bevel, SDF Balloon Inflate, 360° Lathe Revolve)
        if (layer.is3DEnabled && layer.supportsTrue3D) {
            val glyphPath3D: Path = envelopeTextPath ?: Path().also { outPath ->
                val glyphSamplePaint = Paint(baseTextPaint).apply { textAlign = Paint.Align.LEFT }
                lines.forEachIndexed { i, ln ->
                    if (ln.isNotEmpty()) {
                        val linePath = Path()
                        val lw = glyphSamplePaint.measureText(ln)
                        val lx = when (layer.textAlignment) {
                            TextAlignment.LEFT -> padL
                            TextAlignment.CENTER -> (w + padL - padR - lw) / 2f
                            TextAlignment.RIGHT -> w - padR - lw
                        }
                        glyphSamplePaint.getTextPath(ln, 0, ln.length, lx, startY + i * lineHeight, linePath)
                        outPath.addPath(linePath)
                    }
                }
            }
            True3DStudioEngine.drawTrue3DObject(
                canvas = canvas,
                layer = layer,
                basePath = glyphPath3D,
                alpha = alpha,
                highRes = isHighResExportPass
            )
            if (layer.showPerspectiveGrid) drawPerspectiveGridOverlay(canvas, w, h)
            return
        }

        // 2c. Chroma Trail for Text
        if (layer.chromaTrailEnabled && layer.chromaTrailDepth > 0f) {
            val pointsCount = layer.chromaTrailPoints.coerceIn(1, 10)
            val angleRad = Math.toRadians(layer.chromaTrailAngle.toDouble())
            val cosA = cos(angleRad).toFloat()
            val sinA = sin(angleRad).toFloat()
            val trailPaint = Paint(baseTextPaint).apply { style = Paint.Style.FILL }
            if (layer.chromaTrailSmooth) {
                val totalSteps = (pointsCount * 10).coerceIn(12, 90)
                for (s in totalSteps downTo 1) {
                    val t = s.toFloat() / totalSteps.toFloat()
                    trailPaint.color = interpolate3(layer.chromaColor1, layer.chromaColor2, layer.chromaColor3, t)
                    trailPaint.alpha = alpha
                    val dist = t * layer.chromaTrailDepth
                    canvas.save()
                    canvas.translate(dist * cosA, dist * sinA)
                    drawTextWithPaint(canvas, trailPaint)
                    canvas.restore()
                }
            } else {
                for (p in pointsCount downTo 1) {
                    val t = if (pointsCount <= 1) 1f else (p - 1).toFloat() / (pointsCount - 1).toFloat()
                    trailPaint.color = interpolate3(layer.chromaColor1, layer.chromaColor2, layer.chromaColor3, t)
                    trailPaint.alpha = alpha
                    val dist = (p.toFloat() / pointsCount.toFloat()) * layer.chromaTrailDepth
                    canvas.save()
                    canvas.translate(dist * cosA, dist * sinA)
                    drawTextWithPaint(canvas, trailPaint)
                    canvas.restore()
                }
            }
        }

        // 2d. Double Outer Outline + Primary Stroke Outline (Illustrator Appearance Stack)
        val adjustedStrokeW = when (contrastLevel) {
            "high" -> (layer.strokeWidth * 1.6f).coerceAtLeast(3f)
            "medium" -> (layer.strokeWidth * 1.3f).coerceAtLeast(1.8f)
            else -> layer.strokeWidth
        }
        if (layer.outerStrokeEnabled && layer.outerStrokeWidth > 0f) {
            val gapW = layer.outerStrokeGap.coerceAtLeast(0f) * 2f
            val outerTextPaint = Paint(baseTextPaint).apply {
                style = Paint.Style.STROKE
                color = layer.outerStrokeColor
                strokeWidth = (adjustedStrokeW * 2f) + gapW + (layer.outerStrokeWidth * 2f)
                this.alpha = (alpha * layer.outerStrokeOpacity).roundToInt().coerceIn(0, 255)
            }
            configureProStroke(outerTextPaint, layer)
            if (gapW > 0.5f) {
                val pad = outerTextPaint.strokeWidth + 24f
                val bounds = RectF(-pad, -pad, w + pad, h + pad)
                val sc = canvas.saveLayer(bounds, null)
                drawTextWithPaint(canvas, outerTextPaint)
                val gapCutPaint = Paint(baseTextPaint).apply {
                    style = Paint.Style.STROKE
                    color = Color.BLACK
                    strokeWidth = (adjustedStrokeW * 2f) + gapW
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                }
                configureProStroke(gapCutPaint, layer)
                drawTextWithPaint(canvas, gapCutPaint)
                canvas.restoreToCount(sc)
            } else {
                drawTextWithPaint(canvas, outerTextPaint)
            }
        }
        if (layer.strokeWidth > 0f) {
            val strokeTextPaint = Paint(baseTextPaint).apply {
                style = Paint.Style.STROKE
                color = layer.strokeColor
                strokeWidth = adjustedStrokeW * 2f
                this.alpha = alpha
            }
            configureProStroke(strokeTextPaint, layer)
            drawTextWithPaint(canvas, strokeTextPaint)
        }

        // 2e. Main Fill (Solid / Linear Gradient / Radial Gradient / Procedural or Photo Texture!)
        if (layer.fillEnabled) {
            val fillTextPaint = Paint(baseTextPaint).apply { style = Paint.Style.FILL }
            applyFillShader(fillTextPaint, layer, w, h, alpha)
            drawTextWithPaint(canvas, fillTextPaint)
        }

        // 2f. Inner Shadow for Text (clipped inside glyphs via offscreen SRC_ATOP mask)
        if (layer.innerShadowEnabled) {
            val pad = (layer.innerShadowBlur * 2f + maxOf(abs(layer.innerShadowOffsetX), abs(layer.innerShadowOffsetY)) + 24f)
            val bounds = RectF(-pad, -pad, w + pad, h + pad)
            val saveOuter = canvas.saveLayer(bounds, null)
            val maskPaint = Paint(baseTextPaint).apply {
                style = Paint.Style.FILL
                color = Color.BLACK
                this.alpha = 255
            }
            drawTextWithPaint(canvas, maskPaint)

            val innerLayer = canvas.saveLayer(bounds, Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            })
            val shadowFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.innerShadowColor
                this.alpha = ((Color.alpha(layer.innerShadowColor) / 255f) * alpha).toInt().coerceIn(0, 255)
            }
            canvas.drawRect(bounds, shadowFillPaint)

            val cutPaint = Paint(baseTextPaint).apply {
                style = Paint.Style.FILL
                color = Color.BLACK
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                if (layer.innerShadowBlur > 0.5f) {
                    maskFilter = BlurMaskFilter(layer.innerShadowBlur.coerceIn(1f, 50f), BlurMaskFilter.Blur.NORMAL)
                }
            }
            canvas.save()
            canvas.translate(layer.innerShadowOffsetX, layer.innerShadowOffsetY)
            drawTextWithPaint(canvas, cutPaint)
            canvas.restore()

            canvas.restoreToCount(innerLayer)
            canvas.restoreToCount(saveOuter)
        }

        // 2f-bis. Photoshop Inner Glow & Satin Sheen for Text
        if (layer.innerGlowEnabled || layer.satinEnabled) {
            EnvelopeWarpAndPerspectiveEngine.drawTextInnerGlowAndSatin(
                canvas = canvas,
                layer = layer,
                baseTextPaint = baseTextPaint,
                w = w,
                h = h,
                layerAlpha = alpha,
                drawTextWithPaint = drawTextWithPaint
            )
        }

        // 2g. Hardware-Safe Directional Emboss Lighting Relief for Text
        if (layer.embossEnabled) {
            drawDirectionalTextEmboss(canvas, layer, baseTextPaint, alpha, w, h, drawTextWithPaint)
        }

        if (layer.showPerspectiveGrid) {
            drawPerspectiveGridOverlay(canvas, w, h)
        }
    }

    /**
     * PixelLab Per-Word / Per-Range Rich Text Renderer.
     * Splits each line into contiguous styled runs, aligns the full line accurately,
     * and applies per-range color, font family, bold/italic/underline, and highlight background.
     */
    private fun drawRichTextSpans(
        targetCanvas: Canvas,
        layer: DesignLayer,
        lines: List<String>,
        basePaint: Paint,
        w: Float,
        padL: Float,
        padR: Float,
        startY: Float,
        lineHeight: Float,
        alpha: Int,
        isFillPass: Boolean
    ) {
        data class ResolvedStyle(
            val color: Int?,
            val fontName: String,
            val isBold: Boolean,
            val isItalic: Boolean,
            val isUnderline: Boolean,
            val bgColor: Int?
        )

        fun resolveCharStyle(globalIdx: Int): ResolvedStyle {
            var color: Int? = null
            var fontName = layer.fontName
            var isBold = layer.isBold
            var isItalic = layer.isItalic
            var isUnderline = layer.isUnderline
            var bgColor: Int? = null
            for (span in layer.textSpans) {
                if (globalIdx >= span.start && globalIdx < span.end) {
                    if (span.color != null) color = span.color
                    if (span.fontName != null) fontName = span.fontName
                    if (span.isBold != null) isBold = span.isBold
                    if (span.isItalic != null) isItalic = span.isItalic
                    if (span.isUnderline != null) isUnderline = span.isUnderline
                    if (span.bgColor != null) bgColor = span.bgColor
                }
            }
            return ResolvedStyle(color, fontName, isBold, isItalic, isUnderline, bgColor)
        }

        fun paintForStyle(st: ResolvedStyle): Paint {
            val p = Paint(basePaint)
            p.textAlign = Paint.Align.LEFT
            p.typeface = getCachedTypeface(st.fontName, st.isBold, st.isItalic)
            p.isUnderlineText = st.isUnderline
            if (isFillPass && st.color != null) {
                p.shader = null
                p.color = st.color
                p.alpha = ((Color.alpha(st.color) / 255f) * alpha).toInt().coerceIn(0, 255)
            }
            return p
        }

        var globalOffset = 0
        val fm = basePaint.fontMetrics
        for (lineIdx in lines.indices) {
            val line = lines[lineIdx]
            if (line.isEmpty()) {
                globalOffset += 1
                continue
            }
            val runs = ArrayList<Pair<String, ResolvedStyle>>()
            var runStart = 0
            var currentStyle = resolveCharStyle(globalOffset)
            for (i in 1 until line.length) {
                val nextStyle = resolveCharStyle(globalOffset + i)
                if (nextStyle != currentStyle) {
                    runs.add(line.substring(runStart, i) to currentStyle)
                    runStart = i
                    currentStyle = nextStyle
                }
            }
            runs.add(line.substring(runStart) to currentStyle)

            val runPaints = runs.map { paintForStyle(it.second) }
            val runWidths = runs.mapIndexed { idx, (txt, _) -> runPaints[idx].measureText(txt) }
            val totalLineW = runWidths.sum()
            var cursorX = when (layer.textAlignment) {
                TextAlignment.LEFT -> padL
                TextAlignment.CENTER -> (w + padL - padR - totalLineW) / 2f
                TextAlignment.RIGHT -> w - padR - totalLineW
            }
            val baselineY = startY + lineIdx * lineHeight

            for (idx in runs.indices) {
                val (txt, st) = runs[idx]
                val rw = runWidths[idx]
                if (isFillPass && st.bgColor != null && Color.alpha(st.bgColor) > 0) {
                    val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = st.bgColor
                        this.alpha = ((Color.alpha(st.bgColor) / 255f) * alpha).toInt().coerceIn(0, 255)
                    }
                    targetCanvas.drawRoundRect(
                        RectF(cursorX - 3f, baselineY + fm.ascent - 2f, cursorX + rw + 3f, baselineY + fm.descent + 2f),
                        6f, 6f, bgP
                    )
                }
                targetCanvas.drawText(txt, cursorX, baselineY, runPaints[idx])
                cursorX += rw
            }
            globalOffset += line.length + 1
        }
    }

    /**
     * Renders per-word / per-range [TextStyleSpan] styling along any Path (Curved Text or Type-on-a-Path).
     */
    private fun drawRichTextOnPath(
        targetCanvas: Canvas,
        layer: DesignLayer,
        singleText: String,
        path: Path,
        baseHOff: Float,
        vOff: Float,
        basePaint: Paint,
        alpha: Int,
        isFillPass: Boolean,
        centerOnPath: Boolean
    ) {
        if (singleText.isEmpty()) return
        val pm = PathMeasure(path, false)
        val pathLen = pm.length.coerceAtLeast(1f)

        val charPaints = ArrayList<Paint>(singleText.length)
        var totalAdv = 0f
        for (i in singleText.indices) {
            val span = layer.textSpans.lastOrNull { i in it.start until it.end }
            val p = Paint(basePaint).apply {
                textAlign = Paint.Align.LEFT
                if (span != null) {
                    typeface = getCachedTypeface(span.fontName ?: layer.fontName, span.isBold ?: layer.isBold, span.isItalic ?: layer.isItalic)
                    isUnderlineText = span.isUnderline ?: layer.isUnderline
                    if (isFillPass && span.color != null) {
                        shader = null
                        color = span.color
                        this.alpha = ((Color.alpha(span.color) / 255f) * alpha).toInt().coerceIn(0, 255)
                    }
                }
            }
            charPaints.add(p)
            totalAdv += p.measureText(singleText, i, i + 1)
        }
        var cursorH = if (centerOnPath) ((pathLen - totalAdv) * 0.5f).coerceAtLeast(0f) else baseHOff
        for (i in singleText.indices) {
            val ch = singleText.substring(i, i + 1)
            val p = charPaints[i]
            targetCanvas.drawTextOnPath(ch, path, cursorH, vOff, p)
            cursorH += p.measureText(ch)
        }
    }

    private fun drawDirectionalTextEmboss(
        canvas: Canvas,
        layer: DesignLayer,
        baseTextPaint: Paint,
        alpha: Int,
        w: Float,
        h: Float,
        drawTextWithPaint: (Canvas, Paint) -> Unit
    ) {
        val rad = Math.toRadians(layer.embossAngle.toDouble())
        val dist = (layer.embossBevel * 0.35f).coerceIn(1f, if (isHighResExportPass) 24f else 12f)
        val dx = cos(rad).toFloat() * dist
        val dy = sin(rad).toFloat() * dist
        val intensity = (layer.embossIntensity / 100f).coerceIn(0.05f, 1f)
        val specular = (layer.embossSpecular / 100f).coerceIn(0.05f, 1f)
        val ambientDark = (1f - (layer.embossAmbient / 100f).coerceIn(0f, 0.9f)) * intensity
        val blurR = (layer.embossBevel * (if (isHighResExportPass) 0.42f else 0.30f)).coerceIn(0.8f, if (isHighResExportPass) 20f else 12f)

        val pad = dist * 2.5f + blurR * 2.5f + 24f
        val bounds = RectF(-pad, -pad, w + pad, h + pad)
        val saveMask = canvas.saveLayer(bounds, null)
        // Base alpha silhouette of text
        val maskPaint = Paint(baseTextPaint).apply {
            isAntiAlias = true
            isDither = true
            style = Paint.Style.FILL
            color = Color.BLACK
            this.alpha = 255
        }
        drawTextWithPaint(canvas, maskPaint)

        // Clip emboss highlights & shadows strictly inside glyphs
        val saveInside = canvas.saveLayer(bounds, Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        })
        // Directional interior lighting sheen across glyph face (PixelLab 1:1 glossy emboss)
        val sheenGrad = LinearGradient(
            w * 0.5f - dx * 6f, h * 0.5f - dy * 6f,
            w * 0.5f + dx * 6f, h * 0.5f + dy * 6f,
            intArrayOf(
                Color.argb((alpha * intensity * specular * 0.42f).toInt().coerceIn(0, 180), 255, 255, 255),
                Color.TRANSPARENT,
                Color.argb((alpha * ambientDark * 0.36f).toInt().coerceIn(0, 160), 0, 0, 0)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(bounds, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { shader = sheenGrad })

        // Broad soft bevel highlight + smooth outer-soft specular rim
        val lightPaint = Paint(baseTextPaint).apply {
            isAntiAlias = true
            isDither = true
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (layer.embossBevel * 0.65f).coerceIn(1.5f, if (isHighResExportPass) 28f else 18f)
            color = Color.WHITE
            this.alpha = (alpha * intensity * (0.45f + 0.55f * specular)).toInt().coerceIn(0, 255)
            maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.save()
        canvas.translate(-dx, -dy)
        drawTextWithPaint(canvas, lightPaint)
        canvas.restore()

        val crispSpecPaint = Paint(baseTextPaint).apply {
            isAntiAlias = true
            isDither = true
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (layer.embossBevel * 0.24f).coerceIn(1f, if (isHighResExportPass) 12f else 6f)
            color = Color.WHITE
            this.alpha = (alpha * specular * intensity * 0.68f).toInt().coerceIn(0, 220)
            maskFilter = BlurMaskFilter((blurR * 0.38f).coerceAtLeast(0.6f), BlurMaskFilter.Blur.NORMAL)
        }
        canvas.save()
        canvas.translate(-dx * 0.52f, -dy * 0.52f)
        drawTextWithPaint(canvas, crispSpecPaint)
        canvas.restore()

        // Opposite smooth dark bevel rim
        val darkPaint = Paint(baseTextPaint).apply {
            isAntiAlias = true
            isDither = true
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (layer.embossBevel * 0.65f).coerceIn(1.5f, if (isHighResExportPass) 28f else 18f)
            color = Color.BLACK
            this.alpha = (alpha * ambientDark * 0.88f).toInt().coerceIn(0, 255)
            maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.save()
        canvas.translate(dx, dy)
        drawTextWithPaint(canvas, darkPaint)
        canvas.restore()

        canvas.restoreToCount(saveInside)
        canvas.restoreToCount(saveMask)
    }

    private fun drawLayerContentDirectWithPath(
        canvas: Canvas,
        layer: DesignLayer,
        path: Path,
        alpha: Int,
        gpuShadersEnabled: Boolean,
        contrastLevel: String = "default",
        maximizeTextContrast: Boolean = false
    ) {
        val w = layer.width
        val h = layer.height

        // Paints for fills (unified Solid, Linear/Radial Gradient, Procedural & Photo Texture)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        applyFillShader(fillPaint, layer, w, h, alpha)

        val adjustedStrokeWidth = when (contrastLevel) {
            "high" -> (layer.strokeWidth * 1.6f).coerceAtLeast(3f)
            "medium" -> (layer.strokeWidth * 1.3f).coerceAtLeast(1.8f)
            else -> layer.strokeWidth
        }

        val starR = if (layer.type == LayerType.STAR) layer.cornerRadius.coerceIn(0f, minOf(w, h) / 2f) else 0f
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = layer.strokeColor
            strokeWidth = adjustedStrokeWidth
            this.alpha = alpha
        }
        configureProStroke(strokePaint, layer, starCornerRadius = starR)

        // Apply CornerPathEffect for rounded Stars if specified & enabled
        val r = layer.cornerRadius.coerceIn(0f, minOf(w, h) / 2f)
        if (r > 0f && layer.type == LayerType.STAR) {
            fillPaint.pathEffect = CornerPathEffect(r)
        }

        // Drop Shadow & Outer Glow for Vector Shapes
        if (layer.shadowEnabled) {
            val glowMult = if (layer.shadowOuterGlow) 1.5f else 1f
            val offX = if (layer.shadowOuterGlow) 0f else layer.shadowOffsetX
            val offY = if (layer.shadowOuterGlow) 0f else layer.shadowOffsetY
            val blurR = (layer.shadowBlur * glowMult).coerceIn(0f, 80f)
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = if (layer.fillEnabled) Paint.Style.FILL else Paint.Style.STROKE
                strokeWidth = adjustedStrokeWidth.coerceAtLeast(4f)
                color = layer.shadowColor
                this.alpha = ((Color.alpha(layer.shadowColor) / 255f) * alpha).toInt().coerceIn(0, 255)
                if (blurR > 0.5f) maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
                if (r > 0f && layer.type == LayerType.STAR) pathEffect = CornerPathEffect(r)
            }
            canvas.save()
            canvas.translate(offX, offY)
            canvas.drawPath(path, shadowPaint)
            canvas.restore()
        }

        // True 3D Studio Engine for Vector Shapes & Paths (Extrude & Bevel, SDF Balloon Inflate, 360° Lathe Revolve)
        val useTrue3D = layer.is3DEnabled && layer.supportsTrue3D
        if (useTrue3D) {
            True3DStudioEngine.drawTrue3DObject(
                canvas = canvas,
                layer = layer,
                basePath = path,
                alpha = alpha,
                highRes = isHighResExportPass
            )
            if (layer.showPerspectiveGrid) {
                drawPerspectiveGridOverlay(canvas, w, h)
            }
            return
        }

        // Apply Chroma Trail / Extrude Multi-Color Shadow Effect if enabled
        if (layer.chromaTrailEnabled && layer.chromaTrailDepth > 0f) {
            val pointsCount = layer.chromaTrailPoints.coerceIn(1, 10)
            val angleRad = Math.toRadians(layer.chromaTrailAngle.toDouble())
            val cosA = cos(angleRad).toFloat()
            val sinA = sin(angleRad).toFloat()
            val extPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                if (r > 0f && layer.type == LayerType.STAR) {
                    pathEffect = CornerPathEffect(r)
                }
            }

            if (layer.chromaTrailSmooth) {
                val totalSteps = (pointsCount * 12).coerceIn(15, 110)
                for (step in totalSteps downTo 1) {
                    val t = step.toFloat() / totalSteps.toFloat()
                    extPaint.color = interpolate3(layer.chromaColor1, layer.chromaColor2, layer.chromaColor3, t)
                    extPaint.alpha = alpha
                    val dist = t * layer.chromaTrailDepth
                    canvas.save()
                    canvas.translate(dist * cosA, dist * sinA)
                    canvas.drawPath(path, extPaint)
                    canvas.restore()
                }
            } else {
                for (p in pointsCount downTo 1) {
                    val t = if (pointsCount <= 1) 1f else (p - 1).toFloat() / (pointsCount - 1).toFloat()
                    extPaint.color = interpolate3(layer.chromaColor1, layer.chromaColor2, layer.chromaColor3, t)
                    extPaint.alpha = alpha
                    val dist = (p.toFloat() / pointsCount.toFloat()) * layer.chromaTrailDepth
                    canvas.save()
                    canvas.translate(dist * cosA, dist * sinA)
                    canvas.drawPath(path, extPaint)
                    canvas.restore()
                }
            }
        }

        // Illustrator Double Outer Outline (drawn cleanly underneath fill & primary stroke, supporting outerStrokeGap & opacity)
        if (layer.outerStrokeEnabled && layer.outerStrokeWidth > 0f) {
            val basePrimaryOut = when {
                layer.strokeWidth <= 0f -> 0f
                layer.strokeAlignment == StrokeAlignMode.OUTSIDE -> adjustedStrokeWidth * 2f
                layer.strokeAlignment == StrokeAlignMode.CENTER -> adjustedStrokeWidth
                else -> 0f
            }
            val gapW = layer.outerStrokeGap.coerceAtLeast(0f) * 2f
            val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = layer.outerStrokeColor
                strokeWidth = basePrimaryOut + gapW + layer.outerStrokeWidth * 2f
                this.alpha = (alpha * layer.outerStrokeOpacity).roundToInt().coerceIn(0, 255)
            }
            configureProStroke(outerPaint, layer, starCornerRadius = starR)
            if (gapW > 0.5f) {
                val pad = outerPaint.strokeWidth + 24f
                val sc = canvas.saveLayer(RectF(-pad, -pad, w + pad, h + pad), null)
                canvas.drawPath(path, outerPaint)
                val gapCutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = Color.BLACK
                    strokeWidth = basePrimaryOut + gapW
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                }
                configureProStroke(gapCutPaint, layer, starCornerRadius = starR)
                canvas.drawPath(path, gapCutPaint)
                canvas.restoreToCount(sc)
            } else {
                canvas.drawPath(path, outerPaint)
            }
        }

        // Outside-aligned primary stroke drawn cleanly behind fill (replaced by Custom Brush when active)
        if (layer.strokeWidth > 0f && layer.strokeAlignment == StrokeAlignMode.OUTSIDE && layer.vectorBrushMode == VectorBrushMode.NONE) {
            val outsidePaint = Paint(strokePaint).apply { strokeWidth = adjustedStrokeWidth * 2f }
            if (layer.fillEnabled) {
                canvas.drawPath(path, outsidePaint)
            } else {
                val pad = adjustedStrokeWidth * 2f + 16f
                val sc = canvas.saveLayer(RectF(-pad, -pad, w + pad, h + pad), null)
                canvas.drawPath(path, outsidePaint)
                canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                })
                canvas.restoreToCount(sc)
            }
        }

        // Draw general fill
        if (layer.fillEnabled && (!layer.is3DEnabled || layer.mode3DType == Pro3DGeometryMode.EXTRUDE)) {
            canvas.drawPath(path, fillPaint)
        }
        if (layer.is3DEnabled && layer.fillEnabled && layer.material3DType != Pro3DMaterialPreset.MATTE_CLAY) {
            ProVectorBrushAnd3DEngine.draw3DMaterialSurfaceOverlay(canvas, layer, path, alpha)
        }

        // Inner Shadow for Vector Shapes (clipped cleanly inside path)
        if (layer.innerShadowEnabled && layer.fillEnabled) {
            canvas.save()
            canvas.clipPath(path)
            val pad = (layer.innerShadowBlur * 2f + maxOf(abs(layer.innerShadowOffsetX), abs(layer.innerShadowOffsetY)) + 24f)
            val bounds = RectF(-pad, -pad, w + pad, h + pad)
            val innerSave = canvas.saveLayer(bounds, null)

            val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.innerShadowColor
                this.alpha = ((Color.alpha(layer.innerShadowColor) / 255f) * alpha).toInt().coerceIn(0, 255)
                style = Paint.Style.FILL
            }
            canvas.drawRect(bounds, shadePaint)

            val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.BLACK
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                if (layer.innerShadowBlur > 0.5f) {
                    maskFilter = BlurMaskFilter(layer.innerShadowBlur.coerceIn(1f, 50f), BlurMaskFilter.Blur.NORMAL)
                }
                if (r > 0f && layer.type == LayerType.STAR) pathEffect = CornerPathEffect(r)
            }
            canvas.save()
            canvas.translate(layer.innerShadowOffsetX, layer.innerShadowOffsetY)
            canvas.drawPath(path, cutPaint)
            canvas.restore()

            canvas.restoreToCount(innerSave)
            canvas.restore()
        }

        // Photoshop Inner Glow and Satin Sheen for Vector Shapes
        if (layer.fillEnabled && (layer.innerGlowEnabled || layer.satinEnabled)) {
            EnvelopeWarpAndPerspectiveEngine.drawVectorInnerGlowAndSatin(
                canvas = canvas,
                layer = layer,
                path = path,
                w = w,
                h = h,
                layerAlpha = alpha
            )
        }

        // Hardware-Safe Directional Bevel / Emboss (works reliably on GPU hardware Canvas & smooth on export!)
        if (layer.embossEnabled) {
            val rad = Math.toRadians(layer.embossAngle.toDouble())
            val dist = (layer.embossBevel * 0.45f).coerceIn(1f, if (isHighResExportPass) 26f else 16f)
            val dx = cos(rad).toFloat() * dist
            val dy = sin(rad).toFloat() * dist
            val intensity = (layer.embossIntensity / 100f).coerceIn(0.05f, 1f)
            val specular = (layer.embossSpecular / 100f).coerceIn(0.05f, 1f)
            val ambientDark = (1f - (layer.embossAmbient / 100f).coerceIn(0f, 0.9f)) * intensity
            val blurR = (layer.embossBevel * (if (isHighResExportPass) 0.48f else 0.38f)).coerceIn(0.8f, if (isHighResExportPass) 24f else 14f)

            canvas.save()
            canvas.clipPath(path)

            // Directional interior specular sheen across shape surface
            val sheenGrad = LinearGradient(
                w * 0.5f - dx * 5f, h * 0.5f - dy * 5f,
                w * 0.5f + dx * 5f, h * 0.5f + dy * 5f,
                intArrayOf(
                    Color.argb((alpha * intensity * specular * 0.40f).toInt().coerceIn(0, 180), 255, 255, 255),
                    Color.TRANSPARENT,
                    Color.argb((alpha * ambientDark * 0.35f).toInt().coerceIn(0, 160), 0, 0, 0)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { shader = sheenGrad })

            val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = layer.embossBevel.coerceIn(2f, if (isHighResExportPass) 44f else 32f)
                color = Color.WHITE
                this.alpha = (alpha * intensity * (0.4f + 0.6f * specular)).toInt().coerceIn(0, 255)
                maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
                if (r > 0f && layer.type == LayerType.STAR) pathEffect = CornerPathEffect(r)
            }
            canvas.save()
            canvas.translate(-dx, -dy)
            canvas.drawPath(path, highlightPaint)
            canvas.restore()

            val specRimPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = (layer.embossBevel * 0.34f).coerceIn(1f, if (isHighResExportPass) 18f else 10f)
                color = Color.WHITE
                this.alpha = (alpha * specular * intensity * 0.55f).toInt().coerceIn(0, 200)
                maskFilter = BlurMaskFilter((blurR * 0.4f).coerceAtLeast(0.6f), BlurMaskFilter.Blur.NORMAL)
                if (r > 0f && layer.type == LayerType.STAR) pathEffect = CornerPathEffect(r)
            }
            canvas.save()
            canvas.translate(-dx * 0.48f, -dy * 0.48f)
            canvas.drawPath(path, specRimPaint)
            canvas.restore()

            val lowlightPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = layer.embossBevel.coerceIn(2f, if (isHighResExportPass) 44f else 32f)
                color = Color.BLACK
                this.alpha = (alpha * ambientDark * 0.85f).toInt().coerceIn(0, 255)
                maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
                if (r > 0f && layer.type == LayerType.STAR) pathEffect = CornerPathEffect(r)
            }
            canvas.save()
            canvas.translate(dx, dy)
            canvas.drawPath(path, lowlightPaint)
            canvas.restore()

            canvas.restore()
        }

        // Draw general stroke (Textured Natural Brush / Center / Inside / Calligraphic / Variable-Width / Stylus Pressure Ribbon)
        // Suppressed when an Illustrator/Custom Vector Brush is active so the custom brush cleanly replaces the base stroke.
        if (layer.strokeWidth > 0f && layer.strokeAlignment != StrokeAlignMode.OUTSIDE && layer.vectorBrushMode == VectorBrushMode.NONE) {
            val isTexturedBrush = layer.brushNibType == BrushNibType.CHARCOAL_TEXTURE ||
                layer.brushNibType == BrushNibType.SPRAY_MIST ||
                layer.brushNibType == BrushNibType.WATERCOLOR_WASH
            val hasCustomWidths = layer.customWidthStops.isNotEmpty()
            val hasStylusPressure = layer.type == LayerType.PATH &&
                layer.pathNodes.size >= 2 &&
                layer.pathNodes.any { abs(it.pressure - 1f) > 0.04f }
            val useVariableRibbon = hasCustomWidths || hasStylusPressure ||
                layer.strokeWidthProfile != StrokeWidthProfile.UNIFORM ||
                layer.brushNibType != BrushNibType.STANDARD
            if (isTexturedBrush) {
                if (layer.strokeAlignment == StrokeAlignMode.INSIDE) {
                    canvas.save()
                    canvas.clipPath(path)
                    drawTexturedBrushStroke(canvas, path, layer, adjustedStrokeWidth, alpha)
                    canvas.restore()
                } else {
                    drawTexturedBrushStroke(canvas, path, layer, adjustedStrokeWidth, alpha)
                }
            } else if (useVariableRibbon) {
                val ribbon = if (hasCustomWidths || hasStylusPressure) {
                    ProFillAndStrokeShaders.buildCustomWidthRibbonPath(
                        sourcePath = path,
                        baseStrokeWidth = adjustedStrokeWidth,
                        widthStops = layer.customWidthStops,
                        nodePressures = if (hasStylusPressure) layer.pathNodes.map { it.pressure } else emptyList()
                    )
                } else {
                    com.example.ui.editor.IllustratorGeometryEngine.buildVariableWidthStrokePath(
                        sourcePath = path,
                        baseStrokeWidth = adjustedStrokeWidth,
                        profile = layer.strokeWidthProfile,
                        nibType = layer.brushNibType,
                        brushAngleDeg = layer.brushAngle,
                        brushRoundness = layer.brushRoundness
                    )
                }
                val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = layer.strokeColor
                    this.alpha = alpha
                }
                if (layer.strokeAlignment == StrokeAlignMode.INSIDE) {
                    canvas.save()
                    canvas.clipPath(path)
                    canvas.drawPath(ribbon, ribbonPaint)
                    canvas.restore()
                } else {
                    canvas.drawPath(ribbon, ribbonPaint)
                }
            } else if (layer.strokeAlignment == StrokeAlignMode.INSIDE) {
                canvas.save()
                canvas.clipPath(path)
                val insidePaint = Paint(strokePaint).apply { strokeWidth = adjustedStrokeWidth * 2f }
                canvas.drawPath(path, insidePaint)
                canvas.restore()
            } else {
                canvas.drawPath(path, strokePaint)
            }
        }

        // Illustrator Vector Brush Studio (Pattern Repeat, Scatter, Art Brush & Custom Layer Brush along path)
        if (layer.vectorBrushMode != VectorBrushMode.NONE) {
            ProVectorBrushAnd3DEngine.drawVectorBrushAlongPath(
                canvas = canvas,
                layer = layer,
                path = path,
                allLayers = activeAllLayersRef,
                alpha = alpha,
                buildLayerLocalPath = { src -> getCachedPath(src) }
            )
        }

        // Stage 5: Non-Destructive Multi-Fill & Multi-Stroke Appearance Stack
        if (layer.appearanceStack.isNotEmpty()) {
            LiveAdjustmentStackEngine.renderAppearanceStack(
                canvas = canvas,
                basePath = path,
                entries = layer.appearanceStack,
                layerOpacity = alpha / 255f
            )
        }

        // Apply Shader VFX Overlays based on configuration
        if (layer.shaderFXType != ShaderFXType.NONE) {
            applyShaderOverlay(canvas, layer, path, alpha, gpuShadersEnabled)
        }

        // Draw Perspective/Quad Warp Grid overlay if specified & enabled
        if (layer.showPerspectiveGrid) {
            drawPerspectiveGridOverlay(canvas, w, h)
        }
    }

    private fun drawTexturedBrushStroke(
        canvas: Canvas,
        path: Path,
        layer: DesignLayer,
        baseWidth: Float,
        alpha: Int
    ) {
        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        val pressures = if (layer.type == LayerType.PATH && layer.pathNodes.size >= 2) {
            layer.pathNodes.map { it.pressure }
        } else emptyList()
        val rng = java.util.Random(layer.id.hashCode().toLong() * 31L + layer.brushNibType.ordinal)
        val dabPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = layer.strokeColor
        }
        val stepPx = when (layer.brushNibType) {
            BrushNibType.CHARCOAL_TEXTURE -> (baseWidth * 0.22f).coerceIn(2f, 12f)
            BrushNibType.SPRAY_MIST -> (baseWidth * 0.30f).coerceIn(3f, 16f)
            BrushNibType.WATERCOLOR_WASH -> (baseWidth * 0.28f).coerceIn(2.5f, 14f)
            else -> 4f
        }
        val angleRad = Math.toRadians(layer.brushAngle.toDouble())
        val angleCos = cos(angleRad).toFloat()
        val angleSin = sin(angleRad).toFloat()

        do {
            val len = pm.length
            if (len < 0.5f) continue
            val steps = (len / stepPx).toInt().coerceIn(8, 320)
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                pm.getPosTan(t * len, pos, tan)
                val pressure = if (pressures.size >= 2) {
                    val idxF = t * (pressures.size - 1)
                    val lo = idxF.toInt().coerceIn(0, pressures.lastIndex)
                    val hi = (lo + 1).coerceIn(0, pressures.lastIndex)
                    val frac = idxF - lo
                    (pressures[lo] * (1f - frac) + pressures[hi] * frac).coerceIn(0.25f, 2.0f)
                } else 1f
                val radius = (baseWidth * 0.5f * pressure).coerceAtLeast(1.2f)

                when (layer.brushNibType) {
                    BrushNibType.CHARCOAL_TEXTURE -> {
                        val bristles = 7
                        for (b in 0 until bristles) {
                            val jx = (rng.nextFloat() * 2f - 1f) * radius * 0.95f
                            val jy = (rng.nextFloat() * 2f - 1f) * radius * 0.95f
                            val rx = jx * angleCos - jy * angleSin
                            val ry = jx * angleSin + jy * angleCos
                            val grainR = radius * (0.14f + rng.nextFloat() * 0.28f)
                            dabPaint.alpha = (alpha * (0.28f + rng.nextFloat() * 0.52f)).toInt().coerceIn(8, 255)
                            canvas.drawOval(
                                pos[0] + rx - grainR * 1.3f,
                                pos[1] + ry - grainR * 0.7f,
                                pos[0] + rx + grainR * 1.3f,
                                pos[1] + ry + grainR * 0.7f,
                                dabPaint
                            )
                        }
                    }
                    BrushNibType.SPRAY_MIST -> {
                        val droplets = 14
                        val spread = radius * 1.95f
                        for (d in 0 until droplets) {
                            val a = rng.nextFloat() * (Math.PI * 2.0)
                            val dist = sqrt(rng.nextFloat().toDouble()).toFloat() * spread
                            val dx = cos(a).toFloat() * dist
                            val dy = sin(a).toFloat() * dist
                            val falloff = (1f - dist / spread).coerceIn(0.15f, 1f)
                            val dotR = (radius * 0.08f + rng.nextFloat() * radius * 0.12f).coerceAtLeast(0.8f)
                            dabPaint.alpha = (alpha * falloff * (0.25f + rng.nextFloat() * 0.45f)).toInt().coerceIn(6, 255)
                            canvas.drawCircle(pos[0] + dx, pos[1] + dy, dotR, dabPaint)
                        }
                    }
                    BrushNibType.WATERCOLOR_WASH -> {
                        val blurR = (radius * 0.35f).coerceIn(1.5f, 16f)
                        dabPaint.maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
                        val jx = (rng.nextFloat() * 2f - 1f) * radius * 0.22f
                        val jy = (rng.nextFloat() * 2f - 1f) * radius * 0.22f
                        val washR = radius * (0.85f + rng.nextFloat() * 0.35f)
                        dabPaint.alpha = (alpha * 0.22f).toInt().coerceIn(10, 120)
                        canvas.drawCircle(pos[0] + jx, pos[1] + jy, washR, dabPaint)
                        // Subtle pigment pooling edge ring
                        dabPaint.maskFilter = null
                        dabPaint.style = Paint.Style.STROKE
                        dabPaint.strokeWidth = (radius * 0.14f).coerceIn(0.8f, 3.5f)
                        dabPaint.alpha = (alpha * 0.18f).toInt().coerceIn(8, 95)
                        canvas.drawCircle(pos[0] + jx, pos[1] + jy, washR * 0.96f, dabPaint)
                        dabPaint.style = Paint.Style.FILL
                    }
                    else -> Unit
                }
            }
        } while (pm.nextContour())
    }

    private fun drawPerspectiveGridOverlay(canvas: Canvas, w: Float, h: Float) {
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xAA03A9F4.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRect(0f, 0f, w, h, gridPaint)
        canvas.drawLine(w / 3f, 0f, w / 3f, h, gridPaint)
        canvas.drawLine(2f * w / 3f, 0f, 2f * w / 3f, h, gridPaint)
        canvas.drawLine(0f, h / 3f, w, h / 3f, gridPaint)
        canvas.drawLine(0f, 2f * h / 3f, w, 2f * h / 3f, gridPaint)
    }

    private fun blendWithShade(color: Int, factor: Float): Int {
        val a = Color.alpha(color)
        val r = (Color.red(color) * factor).coerceIn(0f, 255f).toInt()
        val g = (Color.green(color) * factor).coerceIn(0f, 255f).toInt()
        val b = (Color.blue(color) * factor).coerceIn(0f, 255f).toInt()
        return Color.argb(a, r, g, b)
    }

    private fun blendColors(color1: Int, color2: Int, t: Float): Int {
        val a = (Color.alpha(color1) + t * (Color.alpha(color2) - Color.alpha(color1))).toInt().coerceIn(0, 255)
        val r = (Color.red(color1) + t * (Color.red(color2) - Color.red(color1))).toInt().coerceIn(0, 255)
        val g = (Color.green(color1) + t * (Color.green(color2) - Color.green(color1))).toInt().coerceIn(0, 255)
        val b = (Color.blue(color1) + t * (Color.blue(color2) - Color.blue(color1))).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun interpolate3(c1: Int, c2: Int, c3: Int, t: Float): Int {
        return if (t < 0.5f) {
            val nt = t * 2f
            blendColors(c1, c2, nt)
        } else {
            val nt = (t - 0.5f) * 2f
            blendColors(c2, c3, nt)
        }
    }

    private fun applyShaderOverlay(canvas: Canvas, layer: DesignLayer, path: Path, alpha: Int, gpuShadersEnabled: Boolean) {
        val w = layer.width
        val h = layer.height
        val rect = RectF(0f, 0f, w, h)

        // Try high-quality GPU rendering on Android 13+ (API 33+)
        if (gpuShadersEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val success = GpuShaderCompiler.applyGpuShader(canvas, layer, path, alpha)
            if (success) return
        }

        // --- Raster & Custom Vector Fallback Engine ---
        canvas.save()
        canvas.clipPath(path)

        val vfxPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (layer.shaderFXType) {
            ShaderFXType.PERLIN_NOISE -> {
                // High-performance tiled sharp noise shader (Optimized & Cached!)
                vfxPaint.shader = getNoiseShader(layer.shaderFXIntensity)
                canvas.drawPath(path, vfxPaint)
            }
            ShaderFXType.HALFTONE_CIRCLE -> {
                // Visual halftone circle dots overlay
                val dotSpacing = 15f
                val maxDotRadius = dotSpacing / 1.5f
                val columns = (w / dotSpacing).toInt()
                val rows = (h / dotSpacing).toInt()
                vfxPaint.apply {
                    color = Color.BLACK
                    this.alpha = (layer.shaderFXIntensity * 200).toInt()
                }

                for (r in 0..rows) {
                    for (c in 0..columns) {
                        val cx = c * dotSpacing + dotSpacing / 2
                        val cy = r * dotSpacing + dotSpacing / 2
                        // Visual distortion based on distance to center
                        val dc = sqrt((cx - w / 2).pow(2) + (cy - h / 2).pow(2))
                        val factor = (1f - (dc / maxOf(w, h))).coerceIn(0f, 1f)
                        val currentRadius = maxDotRadius * factor * layer.shaderFXIntensity
                        if (currentRadius > 0.5f) {
                            canvas.drawCircle(cx, cy, currentRadius, vfxPaint)
                        }
                    }
                }
            }
            ShaderFXType.DUOTONE -> {
                // Visual duotone gradient shade overlay
                vfxPaint.shader = LinearGradient(0f, 0f, w, h, layer.fillColorEnd, layer.fillColor, Shader.TileMode.CLAMP)
                vfxPaint.alpha = (layer.shaderFXIntensity * 150).coerceIn(0f, 255f).toInt()
                canvas.drawRect(rect, vfxPaint)
            }
            ShaderFXType.CHROMATIC_ABERRATION -> {
                val offset = 5f * layer.shaderFXIntensity
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Create paint for Red shift
                    val redMatrix = ColorMatrix(floatArrayOf(
                        1f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0.7f, 0f
                    ))
                    val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        colorFilter = ColorMatrixColorFilter(redMatrix)
                        blendMode = BlendMode.SCREEN
                    }

                    // Create paint for Cyan shift (Green + Blue)
                    val cyanMatrix = ColorMatrix(floatArrayOf(
                        0f, 0f, 0f, 0f, 0f,
                        0f, 1f, 0f, 0f, 0f,
                        0f, 0f, 1f, 0f, 0f,
                        0f, 0f, 0f, 0.7f, 0f
                    ))
                    val cyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        colorFilter = ColorMatrixColorFilter(cyanMatrix)
                        blendMode = BlendMode.SCREEN
                    }

                    canvas.save()
                    canvas.translate(-offset, 0f)
                    canvas.drawPath(path, redPaint)
                    canvas.restore()

                    canvas.save()
                    canvas.translate(offset, 0f)
                    canvas.drawPath(path, cyanPaint)
                    canvas.restore()
                } else {
                    // Traditional border offsets fallback
                    val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 3f
                        color = Color.RED
                        this.alpha = 150
                    }
                    canvas.save()
                    canvas.translate(offset, 0f)
                    canvas.drawPath(path, edgePaint)
                    canvas.restore()

                    edgePaint.color = Color.BLUE
                    canvas.save()
                    canvas.translate(-offset, 0f)
                    canvas.drawPath(path, edgePaint)
                    canvas.restore()
                }
            }
            ShaderFXType.HALFTONE_DOTS -> {
                val dotSpacing = 16f
                val maxDotRadius = 6f * layer.shaderFXIntensity
                val columns = (w / dotSpacing).toInt()
                val rows = (h / dotSpacing).toInt()
                vfxPaint.apply {
                    color = Color.BLACK
                    this.alpha = 180
                }
                for (r in 0..rows) {
                    for (c in 0..columns) {
                        val cx = c * dotSpacing + dotSpacing / 2f
                        val cy = r * dotSpacing + dotSpacing / 2f
                        val factor = (0.3f + 0.7f * sin(cx * 0.05f) * cos(cy * 0.05f)).absoluteValue
                        val rad = maxDotRadius * factor
                        if (rad > 0.5f) {
                            canvas.drawCircle(cx, cy, rad, vfxPaint)
                        }
                    }
                }
            }
            ShaderFXType.HALFTONE_LINES -> {
                val lineSpacing = 16f
                val maxStrength = (lineSpacing / 2f) * layer.shaderFXIntensity
                val linesCount = (w / lineSpacing).toInt()
                vfxPaint.apply {
                    color = Color.BLACK
                    style = Paint.Style.STROKE
                    this.alpha = 180
                }
                for (i in 0..linesCount) {
                    val cx = i * lineSpacing + lineSpacing / 2f
                    val factor = (0.5f + 0.5f * sin(cx * 0.04f)).absoluteValue
                    vfxPaint.strokeWidth = maxStrength * factor + 1f
                    canvas.drawLine(cx, 0f, cx, h, vfxPaint)
                }
            }
            ShaderFXType.HALFTONE_CMYK -> {
                val dotSpacing = 18f
                val maxDotRadius = 5f * layer.shaderFXIntensity
                val columns = (w / dotSpacing).toInt()
                val rows = (h / dotSpacing).toInt()
                
                val colors = intArrayOf(
                    0xFF00FFFF.toInt(), // Cyan
                    0xFFFF00FF.toInt(), // Magenta
                    0xFFFFFF00.toInt(), // Yellow
                    0xFF000000.toInt()  // Key (Black)
                )
                val angles = floatArrayOf(15f, 75f, 0f, 45f)
                
                for (i in 0 until 4) {
                    canvas.save()
                    canvas.rotate(angles[i], w / 2f, h / 2f)
                    vfxPaint.apply {
                        color = colors[i]
                        this.alpha = 140
                        style = Paint.Style.FILL
                    }
                    for (r in -5..rows + 5) {
                        for (c in -5..columns + 5) {
                            val cx = c * dotSpacing + dotSpacing / 2f
                            val cy = r * dotSpacing + dotSpacing / 2f
                            val factor = (0.4f + 0.6f * sin(cx * 0.03f + i) * cos(cy * 0.03f - i)).absoluteValue
                            val rad = maxDotRadius * factor
                            if (rad > 0.5f) {
                                canvas.drawCircle(cx, cy, rad, vfxPaint)
                            }
                        }
                    }
                    canvas.restore()
                }
            }
            ShaderFXType.GRUNGE_CONCRETE -> {
                val random = java.util.Random(layer.id.hashCode().toLong())
                vfxPaint.style = Paint.Style.FILL
                
                for (i in 0..150) {
                    val rx = random.nextFloat() * w
                    val ry = random.nextFloat() * h
                    val size = (2f + random.nextFloat() * 24f) * layer.shaderFXIntensity
                    val shade = 50 + random.nextInt(80)
                    vfxPaint.color = Color.rgb(shade, shade, shade)
                    vfxPaint.alpha = 25 + random.nextInt(35)
                    canvas.drawCircle(rx, ry, size, vfxPaint)
                }
                
                vfxPaint.style = Paint.Style.STROKE
                vfxPaint.strokeWidth = 1.2f
                vfxPaint.color = Color.rgb(35, 35, 35)
                vfxPaint.alpha = 140
                
                val crackPath = Path()
                for (j in 0..(2 + (layer.shaderFXIntensity * 4).toInt())) {
                    var startX = random.nextFloat() * w
                    var startY = random.nextFloat() * h
                    crackPath.reset()
                    crackPath.moveTo(startX, startY)
                    for (segment in 0..10) {
                        startX += (random.nextFloat() - 0.5f) * 40f
                        startY += (random.nextFloat() - 0.5f) * 40f
                        crackPath.lineTo(startX, startY)
                    }
                    canvas.drawPath(crackPath, vfxPaint)
                }
            }
            else -> {}
        }
        canvas.restore()
    }

    private fun createTextureShader(type: String, color: Int, scale: Float = 1f): BitmapShader {
        val size = (32 * scale).toInt().coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 3f * scale
        }
        
        when (type.lowercase()) {
            "stripes" -> {
                canvas.drawLine(0f, size.toFloat(), size.toFloat(), 0f, paint)
            }
            "grid" -> {
                canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
            }
            "dots" -> {
                paint.style = Paint.Style.FILL
                canvas.drawCircle(size / 2f, size / 2f, size / 5f, paint)
            }
            "chevron" -> {
                val p = Path().apply {
                    moveTo(0f, size / 4f)
                    lineTo(size / 2f, size / 2f)
                    lineTo(size.toFloat(), size / 4f)
                }
                canvas.drawPath(p, paint)
            }
            "carbon_fiber" -> {
                paint.style = Paint.Style.FILL
                paint.color = color
                canvas.drawRect(0f, 0f, size / 2f, size / 2f, paint)
                paint.color = Color.argb(120, Color.red(color), Color.green(color), Color.blue(color))
                canvas.drawRect(size / 2f, size / 2f, size.toFloat(), size.toFloat(), paint)
            }
            else -> {
                canvas.drawLine(0f, size.toFloat(), size.toFloat(), 0f, paint)
            }
        }
        
        return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    // High Quality GPU Runtime Shaders Compiler (AGSL) for Android 13+
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object GpuShaderCompiler {
        private val shaderCache = HashMap<String, android.graphics.RuntimeShader>()

        private const val AGSL_PERLIN_NOISE = """
            uniform float2 uSize;
            uniform float uIntensity;

            float rand(float2 co) {
                return fract(sin(dot(co, float2(12.9898, 78.233))) * 43758.5453);
            }

            half4 main(float2 fragCoord) {
                float n = rand(fragCoord);
                float noiseVal = n * uIntensity;
                return half4(noiseVal, noiseVal, noiseVal, uIntensity * 0.72);
            }
        """

        private const val AGSL_HALFTONE_CIRCLE = """
            uniform float2 uSize;
            uniform float uIntensity;

            half4 main(float2 fragCoord) {
                float dotSpacing = 16.0;
                float2 center = uSize / 2.0;
                float d = distance(fragCoord, center);
                float factor = clamp(1.0 - (d / max(uSize.x, uSize.y)), 0.0, 1.0);
                float2 cell = floor(fragCoord / dotSpacing) * dotSpacing + (dotSpacing / 2.0);
                float distToCellCenter = distance(fragCoord, cell);
                float targetRadius = (dotSpacing / 2.0 - 0.5) * factor * uIntensity;
                float alpha = smoothstep(targetRadius + 0.5, targetRadius - 0.5, distToCellCenter);
                return half4(0.0, 0.0, 0.0, alpha * uIntensity);
            }
        """

        private const val AGSL_DUOTONE = """
            uniform float2 uSize;
            uniform float uIntensity;
            layout(color) uniform half4 uColorStart;
            layout(color) uniform half4 uColorEnd;

            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / uSize;
                float t = clamp((uv.x + uv.y) * 0.5, 0.0, 1.0);
                half4 mixedColor = mix(uColorStart, uColorEnd, t);
                mixedColor.a = uIntensity * 0.75;
                return mixedColor;
            }
        """

        fun applyGpuShader(canvas: Canvas, layer: DesignLayer, path: Path, alpha: Int): Boolean {
            return try {
                val agslCode = when (layer.shaderFXType) {
                    ShaderFXType.PERLIN_NOISE -> AGSL_PERLIN_NOISE
                    ShaderFXType.HALFTONE_CIRCLE -> AGSL_HALFTONE_CIRCLE
                    ShaderFXType.DUOTONE -> AGSL_DUOTONE
                    else -> return false // CHROMATIC_ABERRATION, NONE managed separately
                }

                val shader = shaderCache.getOrPut(layer.shaderFXType.name) {
                    android.graphics.RuntimeShader(agslCode)
                }

                shader.setFloatUniform("uSize", layer.width, layer.height)
                shader.setFloatUniform("uIntensity", layer.shaderFXIntensity)

                if (layer.shaderFXType == ShaderFXType.DUOTONE) {
                    shader.setColorUniform("uColorStart", layer.fillColor)
                    shader.setColorUniform("uColorEnd", layer.fillColorEnd)
                }

                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.shader = shader
                    this.alpha = alpha
                }

                canvas.save()
                canvas.clipPath(path)
                canvas.drawRect(0f, 0f, layer.width, layer.height, paint)
                canvas.restore()
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
    }

    private fun drawWarpedText(canvas: Canvas, layer: DesignLayer, alpha: Int, paint: Paint) {
        val text = layer.text
        if (text.isEmpty()) return

        val w = layer.width
        val h = layer.height
        val textSize = layer.textSize
        val warpVal = layer.warpValue

        val len = text.length
        val widths = FloatArray(len)
        paint.getTextWidths(text, widths)
        val totalTextWidth = widths.sum()

        var currentX = when (layer.textAlignment) {
            TextAlignment.LEFT -> 0f
            TextAlignment.CENTER -> (w - totalTextWidth) / 2f
            TextAlignment.RIGHT -> w - totalTextWidth
        }

        val startY = h / 2f + textSize * 0.3f

        for (i in 0 until len) {
            val charStr = text[i].toString()
            val charW = widths[i]
            if (charStr.isBlank()) {
                currentX += charW
                continue
            }

            val charMidX = currentX + charW / 2f
            val u = if (totalTextWidth > 0f) (charMidX / w).coerceIn(0f, 1f) else 0.5f

            var tx = charMidX
            var ty = startY
            var sx = 1f
            var sy = 1f
            var rot = 0f

             when (layer.warpType) {
                WarpType.WAVE -> {
                    val waveOffset = java.lang.Math.sin(u * 2 * java.lang.Math.PI).toFloat() * warpVal * (textSize * 0.8f)
                    ty += waveOffset
                }
                WarpType.ARCH -> {
                    val archOffset = -java.lang.Math.sin(u * java.lang.Math.PI).toFloat() * warpVal * (textSize * 1.2f)
                    ty += archOffset
                }
                WarpType.BULGE -> {
                    val factor = java.lang.Math.sin(u * java.lang.Math.PI).toFloat()
                    sy = 1f + (factor * warpVal * 0.8f)
                    sx = 1f + (factor * warpVal * 0.4f)
                }
                WarpType.SHEAR -> {
                    tx += (u - 0.5f) * warpVal * (textSize * 1.5f)
                }
                WarpType.TAPER -> {
                    val factor = (u - 0.5f) * warpVal
                    sy = 1f + factor
                }
                WarpType.TWIST -> {
                    rot = (u - 0.5f) * warpVal * 90f
                }
                WarpType.LIQUIFY -> {
                    // Fluid coordinate push & drag wave swirl displacement
                    val freq = u * 4.0 * java.lang.Math.PI
                    val wobbleX = java.lang.Math.sin(freq).toFloat() * warpVal * (textSize * 0.9f)
                    val wobbleY = java.lang.Math.cos(freq).toFloat() * warpVal * (textSize * 0.9f)
                    tx += wobbleX
                    ty += wobbleY
                    rot = java.lang.Math.sin(u * java.lang.Math.PI).toFloat() * warpVal * 45f
                    sy = 1f + (java.lang.Math.cos(u * java.lang.Math.PI).toFloat() * warpVal * 0.4f)
                }
                else -> {}
            }

            canvas.save()
            canvas.translate(tx, ty)
            canvas.scale(sx, sy)
            canvas.rotate(rot)

            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(charStr, 0f, 0f, paint)
            canvas.restore()

            currentX += charW
        }
    }
}
