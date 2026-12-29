package com.example.ui.canvas

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.LruCache
import com.example.data.model.CustomBrushPreset
import com.example.data.model.CustomPatternPreset
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.SeamlessPatternLayout
import com.example.data.model.decodePatternTileLayersJson
import com.example.ui.editor.ToolType
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Unified rendering & asset engine for Custom Brushes (PNG stamp caching, taper curves, live stroke preview)
 * and Seamless Pattern Maker (Grid, Brick, Half-Drop, and Hex wrapped super-tiles + BitmapShader caching).
 */
object CustomBrushAndPatternEngine {

    private val stampCache = object : LruCache<String, Bitmap>(24) {}
    private val patternTileCache = object : LruCache<String, Bitmap>(16) {}

    /**
     * Copies and normalizes a user-selected image URI (from Android's zero-permission Photo Picker)
     * into app-private storage as an alpha-preserving PNG (max 512px) for reliable offline brush stamping.
     */
    fun importPngBrushStamp(context: Context, uri: Uri): String? {
        return try {
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null

            val maxDim = 512f
            val scale = (maxDim / max(rawBitmap.width, rawBitmap.height).coerceAtLeast(1)).coerceAtMost(1f)
            val targetW = (rawBitmap.width * scale).roundToInt().coerceAtLeast(16)
            val targetH = (rawBitmap.height * scale).roundToInt().coerceAtLeast(16)

            val normalized = if (targetW != rawBitmap.width || targetH != rawBitmap.height) {
                Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            val dir = File(context.filesDir, "custom_brushes")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, "stamp_${UUID.randomUUID()}.png")
            FileOutputStream(outFile).use { fos ->
                normalized.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            stampCache.put(outFile.absolutePath, normalized)
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Loads and caches a PNG brush stamp bitmap from local storage.
     */
    fun loadStampBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        if (path.contains("..") || path.contains('\u0000')) return null
        val cached = stampCache.get(path)
        if (cached != null && !cached.isRecycled) return cached
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return null
        stampCache.put(path, decoded)
        return decoded
    }

    /**
     * Smooth start/end taper multiplier along normalized path progress [t] in `0f..1f`.
     */
    fun computeTaperMultiplier(t: Float, taperStart: Float, taperEnd: Float): Float {
        val clampedT = t.coerceIn(0f, 1f)
        val startSpan = (taperStart.coerceIn(0f, 1f) * 0.48f)
        val endSpan = (taperEnd.coerceIn(0f, 1f) * 0.48f)
        var mult = 1f
        if (startSpan > 0.005f && clampedT < startSpan) {
            val u = (clampedT / startSpan).coerceIn(0f, 1f)
            mult *= (0.14f + 0.86f * sin(u * PI * 0.5).toFloat())
        }
        if (endSpan > 0.005f && clampedT > 1f - endSpan) {
            val u = ((1f - clampedT) / endSpan).coerceIn(0f, 1f)
            mult *= (0.14f + 0.86f * sin(u * PI * 0.5).toFloat())
        }
        return mult.coerceIn(0.14f, 1f)
    }

    /**
     * Stylus pressure-to-size multiplier. Neutral pressure (`1f`) returns `1f`;
     * light pressure shrinks smoothly according to [sensitivity] (`0f..1f`), heavy pressure expands slightly.
     */
    fun computePressureSizeMultiplier(pressure: Float, sensitivity: Float): Float {
        val sens = sensitivity.coerceIn(0f, 1f)
        if (sens <= 0.005f) return 1f
        val p = pressure.coerceIn(0.15f, 2.2f)
        return (1f + (p - 1f) * sens).coerceIn(0.22f, 2.2f)
    }

    /**
     * Stylus pressure-to-opacity multiplier (`0.18f..1f`).
     */
    fun computePressureOpacityMultiplier(pressure: Float, sensitivity: Float): Float {
        val sens = sensitivity.coerceIn(0f, 1f)
        if (sens <= 0.005f) return 1f
        val normP = pressure.coerceIn(0.1f, 1.3f).coerceAtMost(1f)
        return (1f - sens + normP * sens).coerceIn(0.18f, 1f)
    }

    /**
     * Encodes an on-disk PNG brush stamp file into a Base64 PNG string for `.pvect` / `.pvbrush.json` portability.
     */
    fun encodeStampToBase64(path: String?): String? {
        if (path.isNullOrBlank()) return null
        val bmp = loadStampBitmap(path) ?: return null
        return runCatching {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    /**
     * Restores a Base64-encoded PNG brush stamp into app-private `custom_brushes/` storage and caches it.
     */
    fun restoreStampFromBase64(context: Context, base64: String): String? {
        if (base64.isBlank()) return null
        return runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val dir = File(context.filesDir, "custom_brushes")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, "stamp_restored_${UUID.randomUUID()}.png")
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            stampCache.put(outFile.absolutePath, bmp)
            outFile.absolutePath
        }.getOrNull()
    }

    /**
     * Draws a PNG stamp tip centered at `(0, 0)` with optional stroke color tinting.
     */
    fun drawPngStampAtOrigin(
        canvas: Canvas,
        stamp: Bitmap,
        size: Float,
        tintColor: Int,
        tintEnabled: Boolean,
        alpha: Int,
        paint: Paint
    ) {
        if (stamp.isRecycled || stamp.width <= 0 || stamp.height <= 0) return
        val aspect = stamp.width.toFloat() / stamp.height.toFloat()
        val drawW = if (aspect >= 1f) size * 1.45f else size * 1.45f * aspect
        val drawH = if (aspect >= 1f) size * 1.45f / aspect else size * 1.45f
        val dst = RectF(-drawW * 0.5f, -drawH * 0.5f, drawW * 0.5f, drawH * 0.5f)
        paint.reset()
        paint.isAntiAlias = true
        paint.isFilterBitmap = true
        paint.alpha = alpha.coerceIn(0, 255)
        if (tintEnabled) {
            val opaqueTint = tintColor or (0xFF shl 24)
            paint.colorFilter = PorterDuffColorFilter(opaqueTint, PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(stamp, null, dst, paint)
        paint.colorFilter = null
    }

    /**
     * Renders a crisp S-curve or user-drawn test stroke preview bitmap for Brush Studio.
     */
    fun renderBrushPreviewBitmap(
        preset: CustomBrushPreset,
        widthPx: Int,
        heightPx: Int,
        strokeColor: Int = 0xFF3D5AFE.toInt(),
        customTestPath: Path? = null
    ): Bitmap {
        val w = widthPx.coerceIn(120, 960)
        val h = heightPx.coerceIn(64, 420)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val previewPath = customTestPath ?: Path().apply {
            val padX = w * 0.08f
            val midY = h * 0.5f
            val amp = h * 0.28f
            moveTo(padX, midY + amp * 0.45f)
            cubicTo(
                w * 0.30f, midY - amp * 1.35f,
                w * 0.68f, midY + amp * 1.35f,
                w - padX, midY - amp * 0.35f
            )
        }

        val dummyLayer = preset.applyToLayer(
            DesignLayer(
                id = "brush_preview_${preset.id}",
                name = preset.name,
                type = LayerType.PATH,
                width = w.toFloat(),
                height = h.toFloat(),
                strokeColor = strokeColor,
                strokeWidth = preset.strokeWidth.coerceIn(6f, 44f),
                fillColor = strokeColor
            )
        )

        ProVectorBrushAnd3DEngine.drawVectorBrushAlongPath(
            canvas = canvas,
            layer = dummyLayer,
            path = previewPath,
            allLayers = emptyList(),
            alpha = (preset.opacity.coerceIn(0.1f, 1f) * 255f).roundToInt(),
            buildLayerLocalPath = { null }
        )
        return bmp
    }

    /**
     * Renders a seamless repeating super-tile bitmap with true boundary wrap-around
     * for Grid, Brick (row offset), Half-Drop (column offset), and Hex (honeycomb) layouts.
     */
    fun renderSeamlessSuperTileBitmap(
        context: Context,
        layout: SeamlessPatternLayout,
        tileLayers: List<DesignLayer>,
        tileWidth: Float,
        tileHeight: Float,
        spacingX: Float,
        spacingY: Float,
        backgroundColor: Int
    ): Bitmap {
        val baseW = tileWidth.coerceIn(64f, 420f)
        val baseH = tileHeight.coerceIn(64f, 420f)
        val stepX = (baseW + spacingX.coerceIn(0f, 160f)).coerceAtLeast(48f)
        val stepY = (baseH + spacingY.coerceIn(0f, 160f)).coerceAtLeast(48f)

        val superW: Int
        val superH: Int
        val cellOrigins: List<Pair<Float, Float>>

        when (layout) {
            SeamlessPatternLayout.GRID -> {
                superW = stepX.roundToInt().coerceIn(48, 768)
                superH = stepY.roundToInt().coerceIn(48, 768)
                cellOrigins = listOf(0f to 0f)
            }
            SeamlessPatternLayout.BRICK -> {
                superW = stepX.roundToInt().coerceIn(48, 768)
                superH = (stepY * 2f).roundToInt().coerceIn(96, 1024)
                cellOrigins = listOf(
                    0f to 0f,
                    (stepX * 0.5f) to stepY
                )
            }
            SeamlessPatternLayout.HALF_DROP -> {
                superW = (stepX * 2f).roundToInt().coerceIn(96, 1024)
                superH = stepY.roundToInt().coerceIn(48, 768)
                cellOrigins = listOf(
                    0f to 0f,
                    stepX to (stepY * 0.5f)
                )
            }
            SeamlessPatternLayout.HEX -> {
                val hexRowStep = (stepY * 0.866f).coerceAtLeast(42f)
                superW = stepX.roundToInt().coerceIn(48, 768)
                superH = (hexRowStep * 2f).roundToInt().coerceIn(84, 1024)
                cellOrigins = listOf(
                    0f to 0f,
                    (stepX * 0.5f) to hexRowStep
                )
            }
        }

        // Render single motif unit once into a reusable unit bitmap (avoids re-running vector engine 9x)
        val unitW = baseW.roundToInt().coerceIn(48, 512)
        val unitH = baseH.roundToInt().coerceIn(48, 512)
        val unitBmp = Bitmap.createBitmap(unitW, unitH, Bitmap.Config.ARGB_8888)
        val unitCanvas = Canvas(unitBmp)
        if (tileLayers.isNotEmpty()) {
            val engine = VectorDrawingEngine(context)
            val safeTileLayers = tileLayers.map { layer ->
                if (layer.customPatternEnabled) {
                    layer.updateProStyle { copy(customPatternEnabled = false) }
                } else layer
            }
            engine.render(unitCanvas, safeTileLayers, emptySet(), 1f, ToolType.SELECT)
        }

        val superBmp = Bitmap.createBitmap(superW, superH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(superBmp)
        if (backgroundColor != 0) {
            canvas.drawColor(backgroundColor)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // Stamp each cell and its 3x3 wrap-around ghosts across super-tile edges for 100% seamless tiling
        val padX = (stepX - baseW) * 0.5f
        val padY = (stepY - baseH) * 0.5f
        for ((cx, cy) in cellOrigins) {
            for (wrapX in -1..1) {
                for (wrapY in -1..1) {
                    val drawX = cx + padX + wrapX * superW
                    val drawY = cy + padY + wrapY * superH
                    if (drawX + unitW > -2f && drawX < superW + 2f && drawY + unitH > -2f && drawY < superH + 2f) {
                        canvas.drawBitmap(unitBmp, drawX, drawY, paint)
                    }
                }
            }
        }
        unitBmp.recycle()
        return superBmp
    }

    /**
     * Builds (and caches) a seamless repeating BitmapShader for any DesignLayer with `customPatternEnabled = true`.
     */
    fun buildCustomPatternShader(context: Context, layer: DesignLayer): BitmapShader? {
        if (!layer.customPatternEnabled) return null
        val cacheKey = buildString {
            append(layer.customPatternId ?: "inline")
            append('|').append(layer.customPatternLayout.name)
            append('|').append(layer.customPatternTileWidth.roundToInt())
            append('|').append(layer.customPatternTileHeight.roundToInt())
            append('|').append(layer.customPatternSpacingX.roundToInt())
            append('|').append(layer.customPatternSpacingY.roundToInt())
            append('|').append(layer.customPatternBackgroundColor)
            append('|').append(layer.customPatternTileLayersJson.hashCode())
        }
        val superTile = patternTileCache.get(cacheKey)?.takeUnless { it.isRecycled } ?: run {
            val tileLayers = decodePatternTileLayersJson(layer.customPatternTileLayersJson)
            if (tileLayers.isEmpty() && layer.customPatternBackgroundColor == 0) return null
            val rendered = renderSeamlessSuperTileBitmap(
                context = context,
                layout = layer.customPatternLayout,
                tileLayers = tileLayers,
                tileWidth = layer.customPatternTileWidth,
                tileHeight = layer.customPatternTileHeight,
                spacingX = layer.customPatternSpacingX,
                spacingY = layer.customPatternSpacingY,
                backgroundColor = layer.customPatternBackgroundColor
            )
            patternTileCache.put(cacheKey, rendered)
            rendered
        }

        return BitmapShader(superTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            val mat = Matrix()
            val s = layer.customPatternScale.coerceIn(0.25f, 3.5f)
            mat.postScale(s, s)
            if (kotlin.math.abs(layer.customPatternRotation) > 0.1f) {
                mat.postRotate(layer.customPatternRotation)
            }
            setLocalMatrix(mat)
        }
    }

    /**
     * Renders a live seamless repeat preview bitmap for the Pattern Maker sheet (with transparency checkerboard).
     */
    fun renderPatternPreviewBitmap(
        context: Context,
        preset: CustomPatternPreset,
        previewWidthPx: Int,
        previewHeightPx: Int
    ): Bitmap {
        val w = previewWidthPx.coerceIn(120, 800)
        val h = previewHeightPx.coerceIn(96, 600)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Subtle transparency checkerboard behind transparent patterns
        val cell = 14f
        val lightPaint = Paint().apply { color = 0xFFE8ECF2.toInt() }
        val darkPaint = Paint().apply { color = 0xFFD2D8E2.toInt() }
        var y = 0f
        var row = 0
        while (y < h) {
            var x = 0f
            var col = 0
            while (x < w) {
                canvas.drawRect(x, y, x + cell, y + cell, if ((row + col) % 2 == 0) lightPaint else darkPaint)
                x += cell
                col++
            }
            y += cell
            row++
        }

        val superTile = renderSeamlessSuperTileBitmap(
            context = context,
            layout = preset.layout,
            tileLayers = preset.decodeTileLayers(),
            tileWidth = preset.tileWidth,
            tileHeight = preset.tileHeight,
            spacingX = preset.spacingX,
            spacingY = preset.spacingY,
            backgroundColor = preset.backgroundColor
        )

        val shader = BitmapShader(superTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            val mat = Matrix()
            // Scale slightly down in preview so at least 3x3 repeats are visible at a glance
            val s = (preset.scale.coerceIn(0.25f, 3.5f) * 0.42f).coerceIn(0.12f, 1.8f)
            mat.postScale(s, s)
            if (kotlin.math.abs(preset.rotationDeg) > 0.1f) {
                mat.postRotate(preset.rotationDeg, w * 0.5f, h * 0.5f)
            }
            setLocalMatrix(mat)
        }

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            alpha = (preset.opacity.coerceIn(0.05f, 1f) * 255f).roundToInt()
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fillPaint)
        superTile.recycle()
        return out
    }

    /**
     * Renders a standalone seamless super-tile as a Base64 PNG data URI + dimensions (used by SVG `<pattern>` and standalone tile SVG export).
     */
    fun renderSuperTileDataUri(
        context: Context,
        layout: SeamlessPatternLayout,
        tileLayers: List<DesignLayer>,
        tileWidth: Float,
        tileHeight: Float,
        spacingX: Float,
        spacingY: Float,
        backgroundColor: Int
    ): Triple<String, Int, Int>? {
        if (tileLayers.isEmpty() && backgroundColor == 0) return null
        val superTile = renderSeamlessSuperTileBitmap(
            context = context,
            layout = layout,
            tileLayers = tileLayers,
            tileWidth = tileWidth,
            tileHeight = tileHeight,
            spacingX = spacingX,
            spacingY = spacingY,
            backgroundColor = backgroundColor
        )
        return try {
            val baos = ByteArrayOutputStream()
            superTile.compress(Bitmap.CompressFormat.PNG, 95, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            Triple("data:image/png;base64,$b64", superTile.width, superTile.height)
        } finally {
            superTile.recycle()
        }
    }

    /**
     * Builds a standalone seamless tile SVG document (ready for CSS backgrounds, Figma, Illustrator, or print).
     */
    fun buildStandalonePatternTileSvg(context: Context, preset: CustomPatternPreset): String {
        val tileData = renderSuperTileDataUri(
            context = context,
            layout = preset.layout,
            tileLayers = preset.decodeTileLayers(),
            tileWidth = preset.tileWidth,
            tileHeight = preset.tileHeight,
            spacingX = preset.spacingX,
            spacingY = preset.spacingY,
            backgroundColor = preset.backgroundColor
        )
        val w = tileData?.second ?: preset.tileWidth.roundToInt().coerceAtLeast(64)
        val h = tileData?.third ?: preset.tileHeight.roundToInt().coerceAtLeast(64)
        val uri = tileData?.first ?: ""
        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<svg xmlns="http://www.w3.org/2000/svg" width="$w" height="$h" viewBox="0 0 $w $h">""")
            appendLine("  <defs>")
            appendLine("""    <pattern id="pixelvect_tile" patternUnits="userSpaceOnUse" width="$w" height="$h">""")
            if (uri.isNotEmpty()) {
                appendLine("""      <image href="$uri" width="$w" height="$h" preserveAspectRatio="none"/>""")
            }
            appendLine("    </pattern>")
            appendLine("  </defs>")
            appendLine("""  <rect width="$w" height="$h" fill="url(#pixelvect_tile)" opacity="${preset.opacity.coerceIn(0.05f, 1f)}"/>""")
            appendLine("</svg>")
        }
    }

    /**
     * Exports a standalone seamless tile as PNG or SVG to Downloads/PixelVectStudio via zero-permission MediaStore.
     */
    fun exportStandalonePatternTile(
        context: Context,
        preset: CustomPatternPreset,
        asSvg: Boolean
    ): Uri? {
        val safeName = preset.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "seamless_tile" }
        val ext = if (asSvg) "svg" else "png"
        val mime = if (asSvg) "image/svg+xml" else "image/png"
        val fileName = "${safeName}_${preset.layout.name.lowercase()}_${System.currentTimeMillis() % 10000}.$ext"
        val bytes = if (asSvg) {
            buildStandalonePatternTileSvg(context, preset).toByteArray(Charsets.UTF_8)
        } else {
            val bmp = renderSeamlessSuperTileBitmap(
                context = context,
                layout = preset.layout,
                tileLayers = preset.decodeTileLayers(),
                tileWidth = preset.tileWidth,
                tileHeight = preset.tileHeight,
                spacingX = preset.spacingX,
                spacingY = preset.spacingY,
                backgroundColor = preset.backgroundColor
            )
            try {
                ByteArrayOutputStream().use { baos ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
                    baos.toByteArray()
                }
            } finally {
                bmp.recycle()
            }
        }
        val safeFileName = com.example.data.security.SafeFileUtils.sanitizeFileName(fileName, fallback = "pattern_tile.png")
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeFileName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PixelVectStudio")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                uri
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "PixelVectStudio")
                if (!dir.exists()) dir.mkdirs()
                val outFile = com.example.data.security.SafeFileUtils.resolveConfinedFile(dir, safeFileName) ?: return null
                FileOutputStream(outFile).use { it.write(bytes) }
                Uri.fromFile(outFile)
            }
        }.getOrNull()
    }

    /**
     * Stage 4 Procedural Brush / Smudge Dab Engine with zero-copy Rust `libjnigraphics` fast path
     * and pooled Kotlin fallback.
     *
     * @param samplesXypt flat `[x, y, pressure, tilt]` quadruples (4 floats per stroke sample)
     */
    fun applyProceduralBrushOrSmudgeStroke(
        targetBitmap: Bitmap,
        samplesXypt: FloatArray,
        argbColor: Int,
        baseRadius: Float,
        hardness: Float = 0.75f,
        opacity: Float = 1f,
        smudgeStrength: Float = 0f,
        grainAmount: Float = 0f
    ): Bitmap {
        val work = if (targetBitmap.isMutable && targetBitmap.config == Bitmap.Config.ARGB_8888) {
            targetBitmap
        } else {
            targetBitmap.copy(Bitmap.Config.ARGB_8888, true)
        }
        if (samplesXypt.size < 4 || baseRadius <= 0.25f) return work

        if (com.example.nativecore.NativePixelVectBridge.tryApplyBrushDabStrokeBitmap(
                mutableArgb8888Bitmap = work,
                samplesXypt = samplesXypt,
                argbColor = argbColor,
                baseRadius = baseRadius,
                hardness = hardness,
                opacity = opacity,
                smudgeStrength = smudgeStrength,
                grainAmount = grainAmount
            )
        ) {
            return work
        }

        // Pooled Kotlin fallback with matching pressure/tilt + smudge physics
        val w = work.width
        val h = work.height
        val n = w * h
        val pixels = StudioMemoryPool.obtainIntArray(n)
        try {
            work.getPixels(pixels, 0, w, 0, 0, w, h)
            val sampleCount = samplesXypt.size / 4
            val brA = (Color.alpha(argbColor) / 255f) * opacity.coerceIn(0.02f, 1f)
            val brR = Color.red(argbColor).toFloat()
            val brG = Color.green(argbColor).toFloat()
            val brB = Color.blue(argbColor).toFloat()
            val hard = hardness.coerceIn(0.05f, 0.99f)
            val smudge = smudgeStrength.coerceIn(0f, 0.95f)

            val initX = samplesXypt[0].roundToInt().coerceIn(0, w - 1)
            val initY = samplesXypt[1].roundToInt().coerceIn(0, h - 1)
            val initPx = pixels[initY * w + initX]
            var pickR = Color.red(initPx).toFloat()
            var pickG = Color.green(initPx).toFloat()
            var pickB = Color.blue(initPx).toFloat()

            fun stamp(cx: Float, cy: Float, pressure: Float, tilt: Float) {
                val p = pressure.coerceIn(0.15f, 1.5f)
                val rad = (baseRadius * p * (1f + tilt.coerceIn(0f, 1f) * 0.45f)).coerceIn(1f, 256f)
                val radSq = rad * rad
                val x0 = (cx - rad).toInt().coerceAtLeast(0)
                val x1 = (cx + rad + 1f).toInt().coerceAtMost(w - 1)
                val y0 = (cy - rad).toInt().coerceAtLeast(0)
                val y1 = (cy + rad + 1f).toInt().coerceAtMost(h - 1)
                if (x0 > x1 || y0 > y1) return

                val dabA = (brA * (0.35f + 0.65f * p.coerceAtMost(1f))).coerceIn(0.01f, 1f)
                val srcR = if (smudge > 0.01f) brR * (1f - smudge) + pickR * smudge else brR
                val srcG = if (smudge > 0.01f) brG * (1f - smudge) + pickG * smudge else brG
                val srcB = if (smudge > 0.01f) brB * (1f - smudge) + pickB * smudge else brB

                for (py in y0..y1) {
                    val dy = py - cy
                    val rowOff = py * w
                    for (px in x0..x1) {
                        val dx = px - cx
                        val d2 = dx * dx + dy * dy
                        if (d2 > radSq) continue
                        val nd = kotlin.math.sqrt(d2 / radSq)
                        val falloff = if (nd <= hard) 1f else {
                            val u = ((nd - hard) / (1f - hard).coerceAtLeast(1e-3f)).coerceIn(0f, 1f)
                            val s = 1f - u
                            s * s * (3f - 2f * s)
                        }
                        val a = (dabA * falloff).coerceIn(0f, 1f)
                        if (a <= 0.002f) continue
                        val dst = pixels[rowOff + px]
                        val da = Color.alpha(dst) / 255f
                        val outA = a + da * (1f - a)
                        if (outA > 1e-4f) {
                            val inv = 1f / outA
                            val nr = ((srcR * a + Color.red(dst) * da * (1f - a)) * inv).toInt().coerceIn(0, 255)
                            val ng = ((srcG * a + Color.green(dst) * da * (1f - a)) * inv).toInt().coerceIn(0, 255)
                            val nb = ((srcB * a + Color.blue(dst) * da * (1f - a)) * inv).toInt().coerceIn(0, 255)
                            val na = (outA * 255f).roundToInt().coerceIn(0, 255)
                            pixels[rowOff + px] = Color.argb(na, nr, ng, nb)
                        }
                    }
                }
                if (smudge > 0.01f) {
                    val sx = cx.roundToInt().coerceIn(0, w - 1)
                    val sy = cy.roundToInt().coerceIn(0, h - 1)
                    val cpx = pixels[sy * w + sx]
                    pickR = pickR * 0.72f + Color.red(cpx) * 0.28f
                    pickG = pickG * 0.72f + Color.green(cpx) * 0.28f
                    pickB = pickB * 0.72f + Color.blue(cpx) * 0.28f
                }
            }

            if (sampleCount == 1) {
                stamp(samplesXypt[0], samplesXypt[1], samplesXypt[2], samplesXypt[3])
            } else {
                val spacing = (baseRadius * 0.25f).coerceIn(1f, 16f)
                for (i in 0 until sampleCount - 1) {
                    val x0 = samplesXypt[i * 4]; val y0 = samplesXypt[i * 4 + 1]
                    val p0 = samplesXypt[i * 4 + 2]; val t0 = samplesXypt[i * 4 + 3]
                    val x1 = samplesXypt[(i + 1) * 4]; val y1 = samplesXypt[(i + 1) * 4 + 1]
                    val p1 = samplesXypt[(i + 1) * 4 + 2]; val t1 = samplesXypt[(i + 1) * 4 + 3]
                    val dist = kotlin.math.hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat()
                    val steps = kotlin.math.ceil(dist / spacing).toInt().coerceAtLeast(1)
                    for (s in 0..steps) {
                        if (i > 0 && s == 0) continue
                        val f = s.toFloat() / steps
                        stamp(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f, p0 + (p1 - p0) * f, t0 + (t1 - t0) * f)
                    }
                }
            }
            work.setPixels(pixels, 0, w, 0, 0, w, h)
        } finally {
            StudioMemoryPool.recycleIntArray(pixels)
        }
        return work
    }

    /**
     * Generates a tileable procedural paper/canvas grain Bitmap via Rust Rayon value-noise
     * or pooled Kotlin fallback.
     */
    fun generateProceduralGrainBitmap(
        width: Int,
        height: Int,
        scale: Float = 12f,
        octaves: Int = 3,
        seed: Int = 1337
    ): Bitmap {
        val w = width.coerceIn(8, 1024)
        val h = height.coerceIn(8, 1024)
        val n = w * h
        val pixels = StudioMemoryPool.obtainIntArray(n)
        try {
            val nativeOk = com.example.nativecore.NativePixelVectBridge.trySynthesizeProceduralGrain(
                w = w,
                h = h,
                scale = scale,
                octaves = octaves,
                seed = seed,
                outPixels = pixels
            )
            if (!nativeOk) {
                val baseFreq = (1f / scale.coerceIn(2f, 256f)).coerceAtLeast(1e-4f)
                val octCount = octaves.coerceIn(1, 5)
                for (y in 0 until h) {
                    val rowOff = y * w
                    for (x in 0 until w) {
                        var amp = 0.5f
                        var freq = baseFreq
                        var sum = 0f
                        var norm = 0f
                        for (o in 0 until octCount) {
                            sum += kotlinValueNoise2d(x * freq, y * freq, seed + o * 97) * amp
                            norm += amp
                            amp *= 0.5f
                            freq *= 2f
                        }
                        val v = ((sum / norm.coerceAtLeast(1e-4f)) * 255f).roundToInt().coerceIn(0, 255)
                        pixels[rowOff + x] = Color.argb(255, v, v, v)
                    }
                }
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, w, 0, 0, w, h)
            return bmp
        } finally {
            StudioMemoryPool.recycleIntArray(pixels)
        }
    }

    private fun hash2dFloat(ix: Int, iy: Int, seed: Int): Float {
        var h = (ix * 374761393) xor (iy * 668265263) xor (seed * 2246822519L.toInt())
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0x00FFFFFF) / 16777215f
    }

    private fun kotlinValueNoise2d(x: Float, y: Float, seed: Int): Float {
        val ix = kotlin.math.floor(x).toInt()
        val iy = kotlin.math.floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)
        val a = hash2dFloat(ix, iy, seed)
        val b = hash2dFloat(ix + 1, iy, seed)
        val c = hash2dFloat(ix, iy + 1, seed)
        val d = hash2dFloat(ix + 1, iy + 1, seed)
        val top = a + (b - a) * ux
        val bot = c + (d - c) * ux
        return top + (bot - top) * uy
    }
}
