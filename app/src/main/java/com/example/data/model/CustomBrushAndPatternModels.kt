package com.example.data.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.max

/**
 * Tip source for a user-authored Custom Brush preset.
 */
enum class CustomBrushTipType(val label: String) {
    BUILT_IN_MOTIF("Vector Motif"),
    PNG_STAMP("PNG Stamp")
}

/**
 * Seamless repeating tile geometry layouts supported by Pattern Maker.
 */
enum class SeamlessPatternLayout(val label: String) {
    GRID("Grid"),
    BRICK("Brick"),
    HALF_DROP("Half-Drop"),
    HEX("Hex"),
    MIRROR("Mirror 2x2")
}

/**
 * Reusable Custom Brush preset saved across all projects in Room.
 */
@Immutable
data class CustomBrushPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Custom Brush",
    val tipType: CustomBrushTipType = CustomBrushTipType.BUILT_IN_MOTIF,
    val brushMode: VectorBrushMode = VectorBrushMode.PATTERN_REPEAT,
    val motif: VectorBrushMotif = VectorBrushMotif.LAUREL_LEAF,
    val stampImagePath: String? = null,
    val spacingPx: Float = 24f,
    val scatterJitterPx: Float = 0f,
    val scaleJitter: Float = 0f,
    val baseRotationDeg: Float = 0f,
    val angleJitterDeg: Float = 0f,
    val followTangent: Boolean = true,
    val taperStart: Float = 0f,
    val taperEnd: Float = 0f,
    val tintWithStrokeColor: Boolean = true,
    val opacity: Float = 1f,
    val strokeWidth: Float = 16f,
    val pressureSizeSensitivity: Float = 0.65f,
    val pressureOpacitySensitivity: Float = 0f,
    val strokeSmoothing: Float = 0.55f,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun applyToLayer(layer: DesignLayer, overrideStrokeWidth: Boolean = false): DesignLayer {
        val resolvedMotif = if (tipType == CustomBrushTipType.PNG_STAMP && !stampImagePath.isNullOrBlank()) {
            VectorBrushMotif.PNG_STAMP
        } else {
            motif
        }
        val effectiveMode = if (brushMode == VectorBrushMode.NONE) VectorBrushMode.PATTERN_REPEAT else brushMode
        val nextStrokeWidth = if (overrideStrokeWidth || layer.strokeWidth < 2f) strokeWidth.coerceIn(4f, 96f) else layer.strokeWidth
        val nextStrokeColor = if (layer.strokeColor == 0) {
            if (layer.fillColor != 0) layer.fillColor else 0xFF1E293B.toInt()
        } else {
            layer.strokeColor
        }
        return layer
            .copy(
                strokeWidth = nextStrokeWidth,
                strokeColor = nextStrokeColor
            )
            .updateProStyle {
                copy(
                    vectorBrushMode = effectiveMode,
                    vectorBrushMotif = resolvedMotif,
                    vectorBrushSpacing = spacingPx.coerceIn(6f, 120f),
                    vectorBrushScatterJitter = scatterJitterPx.coerceIn(0f, 80f),
                    vectorBrushAngleJitter = angleJitterDeg.coerceIn(0f, 180f),
                    vectorBrushScaleJitter = scaleJitter.coerceIn(0f, 0.85f),
                    vectorBrushFollowTangent = followTangent,
                    vectorBrushTaperStart = taperStart.coerceIn(0f, 1f),
                    vectorBrushTaperEnd = taperEnd.coerceIn(0f, 1f),
                    vectorBrushBaseRotation = baseRotationDeg.coerceIn(0f, 360f),
                    vectorBrushStampPath = if (tipType == CustomBrushTipType.PNG_STAMP) stampImagePath else null,
                    vectorBrushTintStamp = tintWithStrokeColor,
                    vectorBrushOpacity = opacity.coerceIn(0.1f, 1f),
                    vectorBrushPressureSize = pressureSizeSensitivity.coerceIn(0f, 1f),
                    vectorBrushPressureOpacity = pressureOpacitySensitivity.coerceIn(0f, 1f),
                    customBrushId = this@CustomBrushPreset.id
                )
            }
    }

    fun toJson(embeddedStampBase64: String? = null): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("tipType", tipType.name)
        put("brushMode", brushMode.name)
        put("motif", motif.name)
        if (!stampImagePath.isNullOrBlank()) put("stampImagePath", stampImagePath)
        if (!embeddedStampBase64.isNullOrBlank()) put("embeddedStampBase64", embeddedStampBase64)
        put("spacingPx", spacingPx.toDouble())
        put("scatterJitterPx", scatterJitterPx.toDouble())
        put("scaleJitter", scaleJitter.toDouble())
        put("baseRotationDeg", baseRotationDeg.toDouble())
        put("angleJitterDeg", angleJitterDeg.toDouble())
        put("followTangent", followTangent)
        put("taperStart", taperStart.toDouble())
        put("taperEnd", taperEnd.toDouble())
        put("tintWithStrokeColor", tintWithStrokeColor)
        put("opacity", opacity.toDouble())
        put("strokeWidth", strokeWidth.toDouble())
        put("pressureSizeSensitivity", pressureSizeSensitivity.toDouble())
        put("pressureOpacitySensitivity", pressureOpacitySensitivity.toDouble())
        put("strokeSmoothing", strokeSmoothing.coerceIn(0f, 1f).toDouble())
        put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(obj: JSONObject, resolvedStampPath: String? = null): CustomBrushPreset {
            val rawPath = resolvedStampPath ?: obj.optString("stampImagePath", "").takeIf { it.isNotBlank() }
            return CustomBrushPreset(
                id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                name = obj.optString("name", "Imported Brush").ifBlank { "Imported Brush" }.take(36),
                tipType = runCatching {
                    CustomBrushTipType.valueOf(obj.optString("tipType", CustomBrushTipType.BUILT_IN_MOTIF.name))
                }.getOrDefault(CustomBrushTipType.BUILT_IN_MOTIF),
                brushMode = runCatching {
                    VectorBrushMode.valueOf(obj.optString("brushMode", VectorBrushMode.PATTERN_REPEAT.name))
                }.getOrDefault(VectorBrushMode.PATTERN_REPEAT),
                motif = runCatching {
                    VectorBrushMotif.valueOf(obj.optString("motif", VectorBrushMotif.LAUREL_LEAF.name))
                }.getOrDefault(VectorBrushMotif.LAUREL_LEAF),
                stampImagePath = rawPath,
                spacingPx = obj.optDouble("spacingPx", 24.0).toFloat().coerceIn(6f, 120f),
                scatterJitterPx = obj.optDouble("scatterJitterPx", 0.0).toFloat().coerceIn(0f, 80f),
                scaleJitter = obj.optDouble("scaleJitter", 0.0).toFloat().coerceIn(0f, 0.85f),
                baseRotationDeg = obj.optDouble("baseRotationDeg", 0.0).toFloat().coerceIn(0f, 360f),
                angleJitterDeg = obj.optDouble("angleJitterDeg", 0.0).toFloat().coerceIn(0f, 180f),
                followTangent = obj.optBoolean("followTangent", true),
                taperStart = obj.optDouble("taperStart", 0.0).toFloat().coerceIn(0f, 1f),
                taperEnd = obj.optDouble("taperEnd", 0.0).toFloat().coerceIn(0f, 1f),
                tintWithStrokeColor = obj.optBoolean("tintWithStrokeColor", true),
                opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0.1f, 1f),
                strokeWidth = obj.optDouble("strokeWidth", 16.0).toFloat().coerceIn(4f, 96f),
                pressureSizeSensitivity = obj.optDouble("pressureSizeSensitivity", 0.65).toFloat().coerceIn(0f, 1f),
                pressureOpacitySensitivity = obj.optDouble("pressureOpacitySensitivity", 0.0).toFloat().coerceIn(0f, 1f),
                strokeSmoothing = obj.optDouble("strokeSmoothing", 0.55).toFloat().coerceIn(0f, 1f),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }

        fun fromLayer(layer: DesignLayer, name: String = "Brush from ${layer.name}"): CustomBrushPreset {
            val isStamp = layer.vectorBrushMotif == VectorBrushMotif.PNG_STAMP && !layer.vectorBrushStampPath.isNullOrBlank()
            return CustomBrushPreset(
                name = name.take(36),
                tipType = if (isStamp) CustomBrushTipType.PNG_STAMP else CustomBrushTipType.BUILT_IN_MOTIF,
                brushMode = if (layer.vectorBrushMode == VectorBrushMode.NONE) VectorBrushMode.PATTERN_REPEAT else layer.vectorBrushMode,
                motif = if (isStamp) VectorBrushMotif.PNG_STAMP else layer.vectorBrushMotif,
                stampImagePath = layer.vectorBrushStampPath,
                spacingPx = layer.vectorBrushSpacing,
                scatterJitterPx = layer.vectorBrushScatterJitter,
                scaleJitter = layer.vectorBrushScaleJitter,
                baseRotationDeg = layer.vectorBrushBaseRotation,
                angleJitterDeg = layer.vectorBrushAngleJitter,
                followTangent = layer.vectorBrushFollowTangent,
                taperStart = layer.vectorBrushTaperStart,
                taperEnd = layer.vectorBrushTaperEnd,
                tintWithStrokeColor = layer.vectorBrushTintStamp,
                opacity = layer.vectorBrushOpacity,
                strokeWidth = layer.strokeWidth.takeIf { it >= 2f } ?: 16f,
                pressureSizeSensitivity = layer.vectorBrushPressureSize,
                pressureOpacitySensitivity = layer.vectorBrushPressureOpacity
            )
        }
    }
}

/**
 * Reusable Seamless Pattern preset saved across all projects in Room.
 */
@Immutable
data class CustomPatternPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Seamless Pattern",
    val layout: SeamlessPatternLayout = SeamlessPatternLayout.GRID,
    val tileWidth: Float = 240f,
    val tileHeight: Float = 240f,
    val spacingX: Float = 0f,
    val spacingY: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val backgroundColor: Int = 0,
    val opacity: Float = 1f,
    val tileLayersJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis()
) {
    fun decodeTileLayers(): List<DesignLayer> = decodePatternTileLayersJson(tileLayersJson)

    fun applyAsFillToLayer(layer: DesignLayer): DesignLayer {
        return layer.updateProStyle {
            copy(
                customPatternEnabled = true,
                customPatternId = this@CustomPatternPreset.id,
                customPatternLayout = this@CustomPatternPreset.layout,
                customPatternTileLayersJson = this@CustomPatternPreset.tileLayersJson,
                customPatternTileWidth = this@CustomPatternPreset.tileWidth.coerceIn(64f, 640f),
                customPatternTileHeight = this@CustomPatternPreset.tileHeight.coerceIn(64f, 640f),
                customPatternSpacingX = this@CustomPatternPreset.spacingX.coerceIn(0f, 160f),
                customPatternSpacingY = this@CustomPatternPreset.spacingY.coerceIn(0f, 160f),
                customPatternScale = this@CustomPatternPreset.scale.coerceIn(0.25f, 3.5f),
                customPatternRotation = this@CustomPatternPreset.rotationDeg.coerceIn(-180f, 180f),
                customPatternBackgroundColor = this@CustomPatternPreset.backgroundColor,
                customPatternOpacity = this@CustomPatternPreset.opacity.coerceIn(0.05f, 1f)
            )
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("layout", layout.name)
        put("tileWidth", tileWidth.toDouble())
        put("tileHeight", tileHeight.toDouble())
        put("spacingX", spacingX.toDouble())
        put("spacingY", spacingY.toDouble())
        put("scale", scale.toDouble())
        put("rotationDeg", rotationDeg.toDouble())
        put("backgroundColor", backgroundColor)
        put("opacity", opacity.toDouble())
        put("tileLayersJson", tileLayersJson)
        put("createdAt", createdAt)
    }

    /**
     * Direct Tile Composer: adds a centered decorative vector motif directly into the seamless tile.
     */
    fun addQuickMotifToTile(layerType: LayerType, fillColor: Int): CustomPatternPreset {
        val existing = decodeTileLayers()
        val idx = existing.size
        val cx = tileWidth * (0.28f + ((idx * 37) % 44) / 100f)
        val cy = tileHeight * (0.26f + ((idx * 53) % 44) / 100f)
        val size = (minOf(tileWidth, tileHeight) * 0.26f).coerceIn(28f, 92f)
        val motifLayer = DesignLayer(
            id = UUID.randomUUID().toString(),
            name = "Tile ${layerType.name.lowercase().replaceFirstChar { it.uppercase() }}",
            type = layerType,
            x = (cx - size * 0.5f).coerceIn(8f, (tileWidth - size - 8f).coerceAtLeast(8f)),
            y = (cy - size * 0.5f).coerceIn(8f, (tileHeight - size - 8f).coerceAtLeast(8f)),
            width = size,
            height = size,
            fillColor = fillColor,
            strokeWidth = 0f
        )
        return copy(tileLayersJson = encodePatternTileLayersJson(existing + motifLayer))
    }

    /**
     * Direct Tile Composer: mirrors all tile elements horizontally or vertically across tile center.
     */
    fun mirrorTileLayers(horizontal: Boolean): CustomPatternPreset {
        val existing = decodeTileLayers()
        if (existing.isEmpty()) return this
        val mirrored = existing.map { layer ->
            if (horizontal) {
                layer.copy(
                    x = (tileWidth - (layer.x + layer.width)),
                    scaleX = -layer.scaleX
                )
            } else {
                layer.copy(
                    y = (tileHeight - (layer.y + layer.height)),
                    scaleY = -layer.scaleY
                )
            }
        }
        return copy(tileLayersJson = encodePatternTileLayersJson(mirrored))
    }

    /**
     * Direct Tile Composer: rotates all tile elements around the tile center by [deltaDeg].
     */
    fun rotateTileLayers(deltaDeg: Float): CustomPatternPreset {
        val existing = decodeTileLayers()
        if (existing.isEmpty()) return this
        val rad = Math.toRadians(deltaDeg.toDouble())
        val cosA = kotlin.math.cos(rad).toFloat()
        val sinA = kotlin.math.sin(rad).toFloat()
        val cx = tileWidth * 0.5f
        val cy = tileHeight * 0.5f
        val rotated = existing.map { layer ->
            val lcx = layer.x + layer.width * 0.5f - cx
            val lcy = layer.y + layer.height * 0.5f - cy
            val rx = lcx * cosA - lcy * sinA + cx
            val ry = lcx * sinA + lcy * cosA + cy
            layer.copy(
                x = rx - layer.width * 0.5f,
                y = ry - layer.height * 0.5f,
                rotation = (layer.rotation + deltaDeg) % 360f
            )
        }
        return copy(tileLayersJson = encodePatternTileLayersJson(rotated))
    }

    /**
     * Clears all layers inside the pattern tile so users can start fresh.
     */
    fun clearTileLayers(): CustomPatternPreset = copy(tileLayersJson = "[]")

    companion object {
        fun fromJson(obj: JSONObject): CustomPatternPreset = CustomPatternPreset(
            id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() },
            name = obj.optString("name", "Imported Pattern").ifBlank { "Imported Pattern" }.take(36),
            layout = runCatching {
                SeamlessPatternLayout.valueOf(obj.optString("layout", SeamlessPatternLayout.GRID.name))
            }.getOrDefault(SeamlessPatternLayout.GRID),
            tileWidth = obj.optDouble("tileWidth", 240.0).toFloat().coerceIn(64f, 640f),
            tileHeight = obj.optDouble("tileHeight", 240.0).toFloat().coerceIn(64f, 640f),
            spacingX = obj.optDouble("spacingX", 0.0).toFloat().coerceIn(0f, 160f),
            spacingY = obj.optDouble("spacingY", 0.0).toFloat().coerceIn(0f, 160f),
            scale = obj.optDouble("scale", 1.0).toFloat().coerceIn(0.25f, 3.5f),
            rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat().coerceIn(-180f, 180f),
            backgroundColor = obj.optInt("backgroundColor", 0),
            opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0.05f, 1f),
            tileLayersJson = obj.optString("tileLayersJson", "[]"),
            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
        )

        /**
         * Captures one or more selected canvas layers, normalizes their combined bounding box
         * centered inside a clean square tile, and serializes them into a reusable pattern preset.
         */
        fun captureFromLayers(
            sourceLayers: List<DesignLayer>,
            name: String = "Canvas Pattern",
            layout: SeamlessPatternLayout = SeamlessPatternLayout.GRID,
            tileSize: Float = 240f,
            backgroundColor: Int = 0
        ): CustomPatternPreset {
            val valid = sourceLayers.filter { it.visible && !it.isGroup }
            if (valid.isEmpty()) {
                return defaultCustomPatternPresets().first().copy(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    layout = layout,
                    backgroundColor = backgroundColor
                )
            }
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            valid.forEach { layer ->
                val lw = (layer.width * kotlin.math.abs(layer.scaleX)).coerceAtLeast(12f)
                val lh = (layer.height * kotlin.math.abs(layer.scaleY)).coerceAtLeast(12f)
                minX = minOf(minX, layer.x)
                minY = minOf(minY, layer.y)
                maxX = maxOf(maxX, layer.x + lw)
                maxY = maxOf(maxY, layer.y + lh)
            }
            val spanW = (maxX - minX).coerceAtLeast(16f)
            val spanH = (maxY - minY).coerceAtLeast(16f)
            val targetContent = tileSize * 0.68f
            val fitScale = (targetContent / max(spanW, spanH)).coerceIn(0.08f, 4f)
            val offsetX = (tileSize - spanW * fitScale) / 2f
            val offsetY = (tileSize - spanH * fitScale) / 2f

            val normalized = valid.map { layer ->
                val relX = (layer.x - minX) * fitScale + offsetX
                val relY = (layer.y - minY) * fitScale + offsetY
                val scaledNodes = if (layer.pathNodes.isNotEmpty()) {
                    layer.pathNodes.map { node ->
                        node.copy(
                            x = node.x * fitScale,
                            y = node.y * fitScale,
                            cp1x = node.cp1x * fitScale,
                            cp1y = node.cp1y * fitScale,
                            cp2x = node.cp2x * fitScale,
                            cp2y = node.cp2y * fitScale
                        )
                    }
                } else emptyList()
                layer.copy(
                    id = UUID.randomUUID().toString(),
                    groupId = null,
                    x = relX,
                    y = relY,
                    width = (layer.width * fitScale).coerceAtLeast(8f),
                    height = (layer.height * fitScale).coerceAtLeast(8f),
                    strokeWidth = (layer.strokeWidth * fitScale).coerceAtLeast(if (layer.strokeWidth > 0f) 1f else 0f),
                    textSize = (layer.textSize * fitScale).coerceAtLeast(1f),
                    pathNodes = scaledNodes
                ).updateProStyle {
                    // Prevent recursive nested pattern fills inside pattern tiles
                    copy(customPatternEnabled = false, customPatternTileLayersJson = "[]")
                }
            }
            return CustomPatternPreset(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "Canvas Pattern" }.take(36),
                layout = layout,
                tileWidth = tileSize,
                tileHeight = tileSize,
                backgroundColor = backgroundColor,
                tileLayersJson = encodePatternTileLayersJson(normalized),
                createdAt = System.currentTimeMillis()
            )
        }
    }
}

fun encodePatternTileLayersJson(layers: List<DesignLayer>): String {
    val arr = JSONArray()
    layers.forEach { arr.put(it.toJson()) }
    return arr.toString()
}

fun decodePatternTileLayersJson(rawJson: String): List<DesignLayer> {
    if (rawJson.isBlank() || rawJson == "[]") return emptyList()
    return runCatching {
        val arr = JSONArray(rawJson)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(DesignLayer.fromJson(obj))
            }
        }
    }.getOrDefault(emptyList())
}

fun encodeCustomBrushPackJson(
    brushes: List<CustomBrushPreset>,
    stampBase64Resolver: (String?) -> String? = { null }
): String {
    val root = JSONObject()
    root.put("format", "pixelvect-brush-pack")
    root.put("version", 1)
    val arr = JSONArray()
    brushes.forEach { preset ->
        arr.put(preset.toJson(embeddedStampBase64 = stampBase64Resolver(preset.stampImagePath)))
    }
    root.put("brushes", arr)
    return root.toString(2)
}

fun decodeCustomBrushPackJson(
    rawJson: String,
    stampRestorer: (String) -> String? = { null }
): List<CustomBrushPreset> {
    if (rawJson.isBlank()) return emptyList()
    return runCatching {
        val trimmed = rawJson.trim()
        val arr = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            root.optJSONArray("brushes") ?: JSONArray().apply {
                if (root.has("name")) put(root)
            }
        }
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val b64 = obj.optString("embeddedStampBase64", "").takeIf { it.isNotBlank() }
                val restoredPath = b64?.let { stampRestorer(it) }
                add(CustomBrushPreset.fromJson(obj, resolvedStampPath = restoredPath))
            }
        }
    }.getOrDefault(emptyList())
}

fun encodeCustomPatternPackJson(patterns: List<CustomPatternPreset>): String {
    val root = JSONObject()
    root.put("format", "pixelvect-pattern-pack")
    root.put("version", 1)
    val arr = JSONArray()
    patterns.forEach { arr.put(it.toJson()) }
    root.put("patterns", arr)
    return root.toString(2)
}

fun decodeCustomPatternPackJson(rawJson: String): List<CustomPatternPreset> {
    if (rawJson.isBlank()) return emptyList()
    return runCatching {
        val trimmed = rawJson.trim()
        val arr = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            root.optJSONArray("patterns") ?: JSONArray().apply {
                if (root.has("tileLayersJson") || root.has("layout")) put(root)
            }
        }
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(CustomPatternPreset.fromJson(obj))
            }
        }
    }.getOrDefault(emptyList())
}

fun defaultCustomBrushPresets(): List<CustomBrushPreset> = listOf(
    CustomBrushPreset(
        id = "preset_brush_ink_taper",
        name = "Tapered Ink Ribbon",
        tipType = CustomBrushTipType.BUILT_IN_MOTIF,
        brushMode = VectorBrushMode.ART_STRETCH,
        motif = VectorBrushMotif.RIBBON_BANNER,
        spacingPx = 14f,
        taperStart = 0.65f,
        taperEnd = 0.75f,
        strokeWidth = 18f,
        createdAt = 1L
    ),
    CustomBrushPreset(
        id = "preset_brush_botanical_laurel",
        name = "Botanical Laurel",
        tipType = CustomBrushTipType.BUILT_IN_MOTIF,
        brushMode = VectorBrushMode.PATTERN_REPEAT,
        motif = VectorBrushMotif.LAUREL_LEAF,
        spacingPx = 22f,
        scaleJitter = 0.18f,
        angleJitterDeg = 12f,
        taperStart = 0.35f,
        taperEnd = 0.35f,
        strokeWidth = 16f,
        createdAt = 2L
    ),
    CustomBrushPreset(
        id = "preset_brush_sparkle_confetti",
        name = "Sparkle Scatter",
        tipType = CustomBrushTipType.BUILT_IN_MOTIF,
        brushMode = VectorBrushMode.SCATTER,
        motif = VectorBrushMotif.SPARKLE_TRAIL,
        spacingPx = 26f,
        scatterJitterPx = 22f,
        scaleJitter = 0.45f,
        angleJitterDeg = 90f,
        followTangent = false,
        taperStart = 0.2f,
        taperEnd = 0.2f,
        strokeWidth = 18f,
        createdAt = 3L
    ),
    CustomBrushPreset(
        id = "preset_brush_neon_pulse",
        name = "Neon Glow Tube",
        tipType = CustomBrushTipType.BUILT_IN_MOTIF,
        brushMode = VectorBrushMode.ART_STRETCH,
        motif = VectorBrushMotif.NEON_TUBE,
        spacingPx = 16f,
        taperStart = 0.25f,
        taperEnd = 0.25f,
        strokeWidth = 16f,
        createdAt = 4L
    )
)

fun defaultCustomPatternPresets(): List<CustomPatternPreset> {
    val starTile = listOf(
        DesignLayer(
            id = "starter_star_1",
            name = "Star Motif",
            type = LayerType.STAR,
            x = 58f,
            y = 58f,
            width = 124f,
            height = 124f,
            fillColor = 0xFFFFB300.toInt(),
            strokeColor = 0xFF5D4037.toInt(),
            strokeWidth = 4f
        ),
        DesignLayer(
            id = "starter_star_dot",
            name = "Accent Dot",
            type = LayerType.CIRCLE,
            x = 184f,
            y = 32f,
            width = 24f,
            height = 24f,
            fillColor = 0xFFFF7043.toInt()
        )
    )
    val geoHexTile = listOf(
        DesignLayer(
            id = "starter_hex_1",
            name = "Hex Tile",
            type = LayerType.POLYGON,
            x = 46f,
            y = 46f,
            width = 148f,
            height = 148f,
            polygonSides = 6,
            fillColor = 0xFF26A69A.toInt(),
            strokeColor = 0xFFE0F2F1.toInt(),
            strokeWidth = 5f
        ),
        DesignLayer(
            id = "starter_hex_inner",
            name = "Hex Center",
            type = LayerType.CIRCLE,
            x = 96f,
            y = 96f,
            width = 48f,
            height = 48f,
            fillColor = 0xFF80CBC4.toInt()
        )
    )
    val terrazzoTile = listOf(
        DesignLayer(
            id = "starter_terrazzo_1",
            name = "Chip A",
            type = LayerType.TRIANGLE,
            x = 32f,
            y = 36f,
            width = 68f,
            height = 58f,
            rotation = 22f,
            fillColor = 0xFFEF5350.toInt()
        ),
        DesignLayer(
            id = "starter_terrazzo_2",
            name = "Chip B",
            type = LayerType.RECTANGLE,
            x = 132f,
            y = 48f,
            width = 64f,
            height = 44f,
            rotation = -18f,
            cornerRadius = 14f,
            fillColor = 0xFF5C6BC0.toInt()
        ),
        DesignLayer(
            id = "starter_terrazzo_3",
            name = "Chip C",
            type = LayerType.CIRCLE,
            x = 68f,
            y = 136f,
            width = 56f,
            height = 56f,
            fillColor = 0xFFFFCA28.toInt()
        ),
        DesignLayer(
            id = "starter_terrazzo_4",
            name = "Chip D",
            type = LayerType.POLYGON,
            x = 152f,
            y = 144f,
            width = 52f,
            height = 52f,
            polygonSides = 5,
            rotation = 34f,
            fillColor = 0xFF26A69A.toInt()
        )
    )
    return listOf(
        CustomPatternPreset(
            id = "preset_pattern_celestial_drop",
            name = "Celestial Half-Drop",
            layout = SeamlessPatternLayout.HALF_DROP,
            tileWidth = 240f,
            tileHeight = 240f,
            scale = 0.7f,
            backgroundColor = 0xFF1A237E.toInt(),
            tileLayersJson = encodePatternTileLayersJson(starTile),
            createdAt = 1L
        ),
        CustomPatternPreset(
            id = "preset_pattern_teal_hex",
            name = "Teal Honeycomb",
            layout = SeamlessPatternLayout.HEX,
            tileWidth = 240f,
            tileHeight = 240f,
            scale = 0.65f,
            backgroundColor = 0xFF004D40.toInt(),
            tileLayersJson = encodePatternTileLayersJson(geoHexTile),
            createdAt = 2L
        ),
        CustomPatternPreset(
            id = "preset_pattern_terrazzo_brick",
            name = "Modern Terrazzo",
            layout = SeamlessPatternLayout.BRICK,
            tileWidth = 240f,
            tileHeight = 240f,
            scale = 0.75f,
            backgroundColor = 0xFFFDF8F0.toInt(),
            tileLayersJson = encodePatternTileLayersJson(terrazzoTile),
            createdAt = 3L
        )
    )
}
