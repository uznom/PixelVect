package com.example.ui.editor

import com.example.data.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.*

// -----------------------------------------------------------------------------
// 1. MULTI-STOP GRADIENT PRESETS
// -----------------------------------------------------------------------------

data class GradientPreset(
    val id: String,
    val name: String,
    val stops: List<GradientStop>
)

fun studioGradientPresets(): List<GradientPreset> = listOf(
    GradientPreset(
        "sunset",
        "Sunset",
        listOf(
            GradientStop(0f, 0xFFFF512F.toInt()),
            GradientStop(0.5f, 0xFFDD2476.toInt()),
            GradientStop(1f, 0xFFFFB347.toInt())
        )
    ),
    GradientPreset(
        "cyber",
        "Cyber",
        listOf(
            GradientStop(0f, 0xFF00F5D4.toInt()),
            GradientStop(0.5f, 0xFF3A86FF.toInt()),
            GradientStop(1f, 0xFF9B5DE5.toInt())
        )
    ),
    GradientPreset(
        "gold",
        "Liquid Gold",
        listOf(
            GradientStop(0f, 0xFFBF953F.toInt()),
            GradientStop(0.32f, 0xFFFCF6BA.toInt()),
            GradientStop(0.65f, 0xFFB38728.toInt()),
            GradientStop(1f, 0xFFFBF5B7.toInt())
        )
    ),
    GradientPreset(
        "chrome",
        "Chrome",
        listOf(
            GradientStop(0f, 0xFF2B303A.toInt()),
            GradientStop(0.28f, 0xFFE8EEF5.toInt()),
            GradientStop(0.52f, 0xFF5D6B7E.toInt()),
            GradientStop(0.78f, 0xFFFFFFFF.toInt()),
            GradientStop(1f, 0xFF1F242D.toInt())
        )
    ),
    GradientPreset(
        "emerald",
        "Emerald",
        listOf(
            GradientStop(0f, 0xFF0B486B.toInt(), 0.5f),
            GradientStop(0.55f, 0xFF00C9A7.toInt(), 0.5f),
            GradientStop(1f, 0xFF92FE9D.toInt(), 0.5f)
        )
    ),
    GradientPreset(
        "prism",
        "Prism Sweep",
        listOf(
            GradientStop(0f, 0xFFFF007F.toInt(), 0.5f),
            GradientStop(0.25f, 0xFFFFBE0B.toInt(), 0.5f),
            GradientStop(0.5f, 0xFF00F5D4.toInt(), 0.5f),
            GradientStop(0.75f, 0xFF3A86FF.toInt(), 0.5f),
            GradientStop(1f, 0xFFFF007F.toInt(), 0.5f)
        )
    ),
    GradientPreset(
        "velvet",
        "Velvet Glow",
        listOf(
            GradientStop(0f, 0xFFFFD166.toInt(), 0.28f),
            GradientStop(0.45f, 0xFFEF476F.toInt(), 0.65f),
            GradientStop(1f, 0xFF073B4C.toInt(), 0.5f)
        )
    )
)

/**
 * Ensures a layer has at least 2 valid sorted stops when switching into multi-stop editing.
 */
fun effectiveGradientStops(layer: DesignLayer): List<GradientStop> {
    return if (layer.gradientStops.size >= 2) {
        layer.gradientStops.sortedBy { it.offset }
    } else {
        listOf(
            GradientStop(0f, layer.fillColor, 0.5f),
            GradientStop(1f, layer.fillColorEnd, 0.5f)
        )
    }
}

/**
 * Linearly interpolates ARGB color channels between [c1] and [c2] at fraction [t] in [0, 1].
 */
fun lerpArgbColor(c1: Int, c2: Int, t: Float): Int {
    val f = t.coerceIn(0f, 1f)
    val a1 = (c1 ushr 24) and 0xFF
    val r1 = (c1 ushr 16) and 0xFF
    val g1 = (c1 ushr 8) and 0xFF
    val b1 = c1 and 0xFF

    val a2 = (c2 ushr 24) and 0xFF
    val r2 = (c2 ushr 16) and 0xFF
    val g2 = (c2 ushr 8) and 0xFF
    val b2 = c2 and 0xFF

    val a = (a1 + (a2 - a1) * f).roundToInt().coerceIn(0, 255)
    val r = (r1 + (r2 - r1) * f).roundToInt().coerceIn(0, 255)
    val g = (g1 + (g2 - g1) * f).roundToInt().coerceIn(0, 255)
    val b = (b1 + (b2 - b1) * f).roundToInt().coerceIn(0, 255)
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

/**
 * Evaluates the CSS / Adobe Illustrator midpoint easing curve:
 * at t = midpoint, the blend reaches 0.5 (50% between start and end colors).
 */
fun evaluateMidpointCurve(t: Float, midpoint: Float): Float {
    val clampedT = t.coerceIn(0f, 1f)
    if (clampedT <= 0f) return 0f
    if (clampedT >= 1f) return 1f
    val m = midpoint.coerceIn(0.05f, 0.95f)
    if (abs(m - 0.5f) < 0.001f) return clampedT
    val exponent = ln(0.5) / ln(m.toDouble())
    return clampedT.toDouble().pow(exponent).toFloat().coerceIn(0f, 1f)
}

/**
 * Evaluates the exact blended ARGB color at [offset] (0..1) along a multi-stop gradient with mid-points.
 */
fun sampleGradientColorAt(stops: List<GradientStop>, offset: Float): Int {
    if (stops.isEmpty()) return 0xFF263CD9.toInt()
    val sorted = stops.sortedBy { it.offset }
    val pos = offset.coerceIn(0f, 1f)
    if (pos <= sorted.first().offset) return sorted.first().color
    if (pos >= sorted.last().offset) return sorted.last().color
    for (i in 0 until sorted.lastIndex) {
        val a = sorted[i]
        val b = sorted[i + 1]
        if (pos <= b.offset) {
            val span = (b.offset - a.offset)
            if (span <= 0.0001f) return b.color
            val t = ((pos - a.offset) / span).coerceIn(0f, 1f)
            val eased = evaluateMidpointCurve(t, a.midpoint)
            return lerpArgbColor(a.color, b.color, eased)
        }
    }
    return sorted.last().color
}

/**
 * Expands user-defined [GradientStop]s (including per-segment [GradientStop.midpoint] hints) into
 * monotonically sorted (offset, argbColor) pairs suitable for Android Shaders, Compose Brushes, and SVG <stop>s.
 */
fun expandGradientStopsWithMidpoints(
    stops: List<GradientStop>,
    samplesPerAdjustedSegment: Int = 8
): List<Pair<Float, Int>> {
    val sorted = if (stops.size >= 2) {
        stops.sortedBy { it.offset }
    } else if (stops.size == 1) {
        listOf(stops[0].copy(offset = 0f), stops[0].copy(offset = 1f))
    } else {
        listOf(GradientStop(0f, 0xFF263CD9.toInt()), GradientStop(1f, 0xFF3D5AFE.toInt()))
    }

    val out = ArrayList<Pair<Float, Int>>(sorted.size * 4)
    for (i in 0 until sorted.lastIndex) {
        val a = sorted[i]
        val b = sorted[i + 1]
        val aOff = a.offset.coerceIn(0f, 1f)
        val bOff = b.offset.coerceIn(aOff, 1f)
        if (i == 0) {
            out.add(aOff to a.color)
        }
        val span = bOff - aOff
        val m = a.midpoint.coerceIn(0.05f, 0.95f)
        if (span > 0.002f && abs(m - 0.5f) > 0.005f) {
            val steps = samplesPerAdjustedSegment.coerceIn(3, 16)
            for (s in 1 until steps) {
                val t = s.toFloat() / steps.toFloat()
                val sampleOff = (aOff + span * t).coerceIn(aOff, bOff)
                val eased = evaluateMidpointCurve(t, m)
                out.add(sampleOff to lerpArgbColor(a.color, b.color, eased))
            }
        }
        out.add(bOff to b.color)
    }
    return out
}

// -----------------------------------------------------------------------------
// 2. ILLUSTRATOR GRAPHIC STYLES (COPY / PASTE & OFFLINE PRESETS)
// -----------------------------------------------------------------------------

data class GraphicStyleData(
    val fillEnabled: Boolean = true,
    val fillType: FillType = FillType.SOLID,
    val fillColor: Int = 0xFF263CD9.toInt(),
    val fillColorEnd: Int = 0xFF3D5AFE.toInt(),
    val fillGradientAngle: Float = 0f,
    val gradientStops: List<GradientStop> = emptyList(),
    val gradientCenterX: Float = 0.5f,
    val gradientCenterY: Float = 0.5f,
    val gradientRadiusScale: Float = 0.67f,
    val textureType: String = "stripes",
    val textureScale: Float = 1f,
    val textureImageUri: String? = null,
    val strokeColor: Int = 0,
    val strokeWidth: Float = 0f,
    val strokeCap: StrokeCapStyle = StrokeCapStyle.ROUND,
    val strokeJoin: StrokeJoinStyle = StrokeJoinStyle.ROUND,
    val strokeAlignment: StrokeAlignMode = StrokeAlignMode.CENTER,
    val strokeDashLength: Float = 0f,
    val strokeDashGap: Float = 0f,
    val strokeDashOffset: Float = 0f,
    val outerStrokeEnabled: Boolean = false,
    val outerStrokeColor: Int = 0xFFFFFFFF.toInt(),
    val outerStrokeWidth: Float = 8f,
    val opacity: Float = 1f,
    val blendMode: CustomBlendMode = CustomBlendMode.NORMAL,
    val shadowEnabled: Boolean = false,
    val shadowColor: Int = 0xAA000000.toInt(),
    val shadowBlur: Float = 12f,
    val shadowOffsetX: Float = 6f,
    val shadowOffsetY: Float = 8f,
    val shadowOuterGlow: Boolean = false,
    val innerShadowEnabled: Boolean = false,
    val innerShadowColor: Int = 0xAA000000.toInt(),
    val innerShadowBlur: Float = 8f,
    val innerShadowOffsetX: Float = 3f,
    val innerShadowOffsetY: Float = 3f,
    val is3DEnabled: Boolean = false,
    val depth3D: Float = 24f,
    val color3D: Int = 0xFF311B92.toInt(),
    val darkenExtrusion3D: Float = 0.3f,
    val extrusionMode: ExtrusionMode = ExtrusionMode.OBLIQUE,
    val extrusionAngle: Float = 45f,
    val extrusionAutoColor: Boolean = false,
    val embossEnabled: Boolean = false,
    val embossAngle: Float = 135f,
    val embossIntensity: Float = 50f,
    val embossAmbient: Float = 30f,
    val embossSpecular: Float = 50f,
    val embossBevel: Float = 8f,
    val reflectionEnabled: Boolean = false,
    val reflectionOffset: Float = 8f,
    val reflectionOpacity: Float = 0.45f,
    val gaussianBlurRadius: Float = 0f,
    val colorOverlayEnabled: Boolean = false,
    val colorOverlayColor: Int = 0xFF263CD9.toInt(),
    val colorOverlayOpacity: Float = 0.5f,
    val creativeFilterType: CreativeFilterType = CreativeFilterType.NONE,
    val posterizeLevels: Int = 6,
    val thresholdValue: Int = 128,
    val duotoneShadowColor: Int = 0xFF141E46.toInt(),
    val duotoneHighlightColor: Int = 0xFFFFD93D.toInt(),
    val proStyle: com.example.data.model.LayerProWarpAndStyleConfig = com.example.data.model.LayerProWarpAndStyleConfig()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("fillEnabled", fillEnabled)
        put("fillType", fillType.name)
        put("fillColor", fillColor)
        put("fillColorEnd", fillColorEnd)
        put("fillGradientAngle", fillGradientAngle)
        val arr = JSONArray()
        gradientStops.forEach { arr.put(it.toJson()) }
        put("gradientStops", arr)
        put("gradientCenterX", gradientCenterX)
        put("gradientCenterY", gradientCenterY)
        put("gradientRadiusScale", gradientRadiusScale)
        put("textureType", textureType)
        put("textureScale", textureScale)
        put("textureImageUri", textureImageUri ?: JSONObject.NULL)
        put("strokeColor", strokeColor)
        put("strokeWidth", strokeWidth)
        put("strokeCap", strokeCap.name)
        put("strokeJoin", strokeJoin.name)
        put("strokeAlignment", strokeAlignment.name)
        put("strokeDashLength", strokeDashLength)
        put("strokeDashGap", strokeDashGap)
        put("strokeDashOffset", strokeDashOffset)
        put("outerStrokeEnabled", outerStrokeEnabled)
        put("outerStrokeColor", outerStrokeColor)
        put("outerStrokeWidth", outerStrokeWidth)
        put("opacity", opacity)
        put("blendMode", blendMode.name)
        put("shadowEnabled", shadowEnabled)
        put("shadowColor", shadowColor)
        put("shadowBlur", shadowBlur)
        put("shadowOffsetX", shadowOffsetX)
        put("shadowOffsetY", shadowOffsetY)
        put("shadowOuterGlow", shadowOuterGlow)
        put("innerShadowEnabled", innerShadowEnabled)
        put("innerShadowColor", innerShadowColor)
        put("innerShadowBlur", innerShadowBlur)
        put("innerShadowOffsetX", innerShadowOffsetX)
        put("innerShadowOffsetY", innerShadowOffsetY)
        put("is3DEnabled", is3DEnabled)
        put("depth3D", depth3D)
        put("color3D", color3D)
        put("darkenExtrusion3D", darkenExtrusion3D)
        put("extrusionMode", extrusionMode.name)
        put("extrusionAngle", extrusionAngle)
        put("extrusionAutoColor", extrusionAutoColor)
        put("embossEnabled", embossEnabled)
        put("embossAngle", embossAngle)
        put("embossIntensity", embossIntensity)
        put("embossAmbient", embossAmbient)
        put("embossSpecular", embossSpecular)
        put("embossBevel", embossBevel)
        put("reflectionEnabled", reflectionEnabled)
        put("reflectionOffset", reflectionOffset)
        put("reflectionOpacity", reflectionOpacity)
        put("gaussianBlurRadius", gaussianBlurRadius)
        put("colorOverlayEnabled", colorOverlayEnabled)
        put("colorOverlayColor", colorOverlayColor)
        put("colorOverlayOpacity", colorOverlayOpacity)
        put("creativeFilterType", creativeFilterType.name)
        put("posterizeLevels", posterizeLevels)
        put("thresholdValue", thresholdValue)
        put("duotoneShadowColor", duotoneShadowColor)
        put("duotoneHighlightColor", duotoneHighlightColor)
        if (!proStyle.isDefault()) {
            put("proStyle", proStyle.toJson())
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): GraphicStyleData {
            val stops = mutableListOf<GradientStop>()
            val arr = obj.optJSONArray("gradientStops")
            if (arr != null) {
                for (i in 0 until arr.length()) stops.add(GradientStop.fromJson(arr.getJSONObject(i)))
            }
            return GraphicStyleData(
                fillEnabled = obj.optBoolean("fillEnabled", true),
                fillType = runCatching { FillType.valueOf(obj.optString("fillType", "SOLID")) }.getOrDefault(FillType.SOLID),
                fillColor = obj.optInt("fillColor", 0xFF263CD9.toInt()),
                fillColorEnd = obj.optInt("fillColorEnd", 0xFF3D5AFE.toInt()),
                fillGradientAngle = obj.optDouble("fillGradientAngle", 0.0).toFloat(),
                gradientStops = stops,
                gradientCenterX = obj.optDouble("gradientCenterX", 0.5).toFloat().coerceIn(0f, 1f),
                gradientCenterY = obj.optDouble("gradientCenterY", 0.5).toFloat().coerceIn(0f, 1f),
                gradientRadiusScale = obj.optDouble("gradientRadiusScale", 0.67).toFloat().coerceIn(0.15f, 1.6f),
                textureType = obj.optString("textureType", "stripes"),
                textureScale = obj.optDouble("textureScale", 1.0).toFloat(),
                textureImageUri = if (obj.isNull("textureImageUri")) null else obj.optString("textureImageUri"),
                strokeColor = obj.optInt("strokeColor", 0),
                strokeWidth = obj.optDouble("strokeWidth", 0.0).toFloat(),
                strokeCap = runCatching { StrokeCapStyle.valueOf(obj.optString("strokeCap", "ROUND")) }.getOrDefault(StrokeCapStyle.ROUND),
                strokeJoin = runCatching { StrokeJoinStyle.valueOf(obj.optString("strokeJoin", "ROUND")) }.getOrDefault(StrokeJoinStyle.ROUND),
                strokeAlignment = runCatching { StrokeAlignMode.valueOf(obj.optString("strokeAlignment", "CENTER")) }.getOrDefault(StrokeAlignMode.CENTER),
                strokeDashLength = obj.optDouble("strokeDashLength", 0.0).toFloat(),
                strokeDashGap = obj.optDouble("strokeDashGap", 0.0).toFloat(),
                strokeDashOffset = obj.optDouble("strokeDashOffset", 0.0).toFloat(),
                outerStrokeEnabled = obj.optBoolean("outerStrokeEnabled", false),
                outerStrokeColor = obj.optInt("outerStrokeColor", 0xFFFFFFFF.toInt()),
                outerStrokeWidth = obj.optDouble("outerStrokeWidth", 8.0).toFloat(),
                opacity = obj.optDouble("opacity", 1.0).toFloat(),
                blendMode = runCatching { CustomBlendMode.valueOf(obj.optString("blendMode", "NORMAL")) }.getOrDefault(CustomBlendMode.NORMAL),
                shadowEnabled = obj.optBoolean("shadowEnabled", false),
                shadowColor = obj.optInt("shadowColor", 0xAA000000.toInt()),
                shadowBlur = obj.optDouble("shadowBlur", 12.0).toFloat(),
                shadowOffsetX = obj.optDouble("shadowOffsetX", 6.0).toFloat(),
                shadowOffsetY = obj.optDouble("shadowOffsetY", 8.0).toFloat(),
                shadowOuterGlow = obj.optBoolean("shadowOuterGlow", false),
                innerShadowEnabled = obj.optBoolean("innerShadowEnabled", false),
                innerShadowColor = obj.optInt("innerShadowColor", 0xAA000000.toInt()),
                innerShadowBlur = obj.optDouble("innerShadowBlur", 8.0).toFloat(),
                innerShadowOffsetX = obj.optDouble("innerShadowOffsetX", 3.0).toFloat(),
                innerShadowOffsetY = obj.optDouble("innerShadowOffsetY", 3.0).toFloat(),
                is3DEnabled = obj.optBoolean("is3DEnabled", false),
                depth3D = obj.optDouble("depth3D", 24.0).toFloat(),
                color3D = obj.optInt("color3D", 0xFF311B92.toInt()),
                darkenExtrusion3D = obj.optDouble("darkenExtrusion3D", 0.3).toFloat(),
                extrusionMode = runCatching { ExtrusionMode.valueOf(obj.optString("extrusionMode", "OBLIQUE")) }.getOrDefault(ExtrusionMode.OBLIQUE),
                extrusionAngle = obj.optDouble("extrusionAngle", 45.0).toFloat(),
                extrusionAutoColor = obj.optBoolean("extrusionAutoColor", false),
                embossEnabled = obj.optBoolean("embossEnabled", false),
                embossAngle = obj.optDouble("embossAngle", 135.0).toFloat(),
                embossIntensity = obj.optDouble("embossIntensity", 50.0).toFloat(),
                embossAmbient = obj.optDouble("embossAmbient", 30.0).toFloat(),
                embossSpecular = obj.optDouble("embossSpecular", 50.0).toFloat(),
                embossBevel = obj.optDouble("embossBevel", 8.0).toFloat(),
                reflectionEnabled = obj.optBoolean("reflectionEnabled", false),
                reflectionOffset = obj.optDouble("reflectionOffset", 8.0).toFloat(),
                reflectionOpacity = obj.optDouble("reflectionOpacity", 0.45).toFloat(),
                gaussianBlurRadius = obj.optDouble("gaussianBlurRadius", 0.0).toFloat(),
                colorOverlayEnabled = obj.optBoolean("colorOverlayEnabled", false),
                colorOverlayColor = obj.optInt("colorOverlayColor", 0xFF263CD9.toInt()),
                colorOverlayOpacity = obj.optDouble("colorOverlayOpacity", 0.5).toFloat(),
                creativeFilterType = runCatching { CreativeFilterType.valueOf(obj.optString("creativeFilterType", "NONE")) }.getOrDefault(CreativeFilterType.NONE),
                posterizeLevels = obj.optInt("posterizeLevels", 6),
                thresholdValue = obj.optInt("thresholdValue", 128),
                duotoneShadowColor = obj.optInt("duotoneShadowColor", 0xFF141E46.toInt()),
                duotoneHighlightColor = obj.optInt("duotoneHighlightColor", 0xFFFFD93D.toInt()),
                proStyle = com.example.data.model.LayerProWarpAndStyleConfig.fromJson(obj.optJSONObject("proStyle"))
            )
        }
    }
}

data class GraphicStylePreset(
    val id: String,
    val name: String,
    val style: GraphicStyleData,
    val isBuiltIn: Boolean = false
)

fun builtInGraphicStyles(): List<GraphicStylePreset> = listOf(
    GraphicStylePreset(
        id = "preset_sticker_badge",
        name = "Sticker Badge",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFFF6B6B.toInt(),
            fillColorEnd = 0xFFFFD93D.toInt(),
            fillGradientAngle = 45f,
            strokeColor = 0xFF1A1C2E.toInt(),
            strokeWidth = 6f,
            outerStrokeEnabled = true,
            outerStrokeColor = 0xFFFFFFFF.toInt(),
            outerStrokeWidth = 14f,
            shadowEnabled = true,
            shadowColor = 0x99000000.toInt(),
            shadowBlur = 14f,
            shadowOffsetX = 0f,
            shadowOffsetY = 8f
        )
    ),
    GraphicStylePreset(
        id = "preset_neon_cyber",
        name = "Neon Cyber",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFF00F5D4.toInt(),
            fillColorEnd = 0xFF9B5DE5.toInt(),
            fillGradientAngle = 135f,
            gradientStops = studioGradientPresets().first { it.id == "cyber" }.stops,
            strokeColor = 0xFFFFFFFF.toInt(),
            strokeWidth = 3f,
            shadowEnabled = true,
            shadowColor = 0xFF00F5D4.toInt(),
            shadowBlur = 24f,
            shadowOffsetX = 0f,
            shadowOffsetY = 0f,
            shadowOuterGlow = true
        )
    ),
    GraphicStylePreset(
        id = "preset_gold_3d",
        name = "Liquid Gold 3D",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFBF953F.toInt(),
            fillColorEnd = 0xFFFBF5B7.toInt(),
            fillGradientAngle = 90f,
            gradientStops = studioGradientPresets().first { it.id == "gold" }.stops,
            is3DEnabled = true,
            depth3D = 20f,
            color3D = 0xFF6B4F12.toInt(),
            extrusionAngle = 135f,
            embossEnabled = true,
            embossBevel = 6f,
            shadowEnabled = true,
            shadowBlur = 12f
        )
    ),
    GraphicStylePreset(
        id = "preset_blueprint_dash",
        name = "Blueprint Dash",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillEnabled = false,
            strokeColor = 0xFF38BDF8.toInt(),
            strokeWidth = 5f,
            strokeCap = StrokeCapStyle.ROUND,
            strokeDashLength = 16f,
            strokeDashGap = 10f
        )
    ),
    GraphicStylePreset(
        id = "preset_retro_duotone",
        name = "Retro Duotone",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFF141E46.toInt(),
            fillColorEnd = 0xFFFF6969.toInt(),
            creativeFilterType = CreativeFilterType.DUOTONE,
            duotoneShadowColor = 0xFF141E46.toInt(),
            duotoneHighlightColor = 0xFFFFD93D.toInt(),
            shadowEnabled = true,
            shadowOffsetX = 8f,
            shadowOffsetY = 8f,
            shadowBlur = 0f,
            shadowColor = 0xFF000000.toInt()
        )
    ),
    GraphicStylePreset(
        id = "preset_glossy_reflect",
        name = "Chrome Reflect",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFF2B303A.toInt(),
            fillColorEnd = 0xFFFFFFFF.toInt(),
            fillGradientAngle = 90f,
            gradientStops = studioGradientPresets().first { it.id == "chrome" }.stops,
            embossEnabled = true,
            embossSpecular = 85f,
            reflectionEnabled = true,
            reflectionOffset = 6f,
            reflectionOpacity = 0.5f
        )
    ),
    GraphicStylePreset(
        id = "preset_gold_balloon_3d",
        name = "Brushed Gold Balloon",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFFFD54F.toInt(),
            fillColorEnd = 0xFFFF8F00.toInt(),
            fillGradientAngle = 60f,
            is3DEnabled = true,
            depth3D = 22f,
            color3D = 0xFF795548.toInt(),
            shadowEnabled = true,
            shadowBlur = 18f,
            shadowOffsetY = 10f,
            proStyle = LayerProWarpAndStyleConfig(
                mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                inflateVolume = 0.85f,
                material3DType = Pro3DMaterialPreset.BRUSHED_GOLD,
                materialRoughness = 0.22f,
                materialMetallic = 0.90f,
                innerGlowEnabled = true,
                innerGlowColor = 0xFFFFFFFF.toInt(),
                innerGlowOpacity = 0.45f,
                innerGlowRadius = 24f
            )
        )
    ),
    GraphicStylePreset(
        id = "preset_chrome_lathe_3d",
        name = "Chrome 360° Lathe",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFE0E7FF.toInt(),
            fillColorEnd = 0xFF334155.toInt(),
            fillGradientAngle = 90f,
            is3DEnabled = true,
            depth3D = 24f,
            proStyle = LayerProWarpAndStyleConfig(
                mode3DType = Pro3DGeometryMode.REVOLVE_LATHE,
                revolveSweepDeg = 360f,
                material3DType = Pro3DMaterialPreset.METALLIC_CHROME,
                materialRoughness = 0.14f,
                materialMetallic = 0.96f
            )
        )
    ),
    GraphicStylePreset(
        id = "preset_frosted_inner_glow",
        name = "Frosted Glass Glow",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFF38BDF8.toInt(),
            fillColorEnd = 0xFF6366F1.toInt(),
            fillGradientAngle = 125f,
            strokeColor = 0xFFFFFFFF.toInt(),
            strokeWidth = 3f,
            is3DEnabled = true,
            depth3D = 12f,
            proStyle = LayerProWarpAndStyleConfig(
                mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                inflateVolume = 0.6f,
                material3DType = Pro3DMaterialPreset.FROSTED_GLASS,
                innerGlowEnabled = true,
                innerGlowColor = 0xFFE0F2FE.toInt(),
                innerGlowOpacity = 0.72f,
                innerGlowRadius = 32f,
                innerGlowChoke = 0.25f
            )
        )
    ),
    GraphicStylePreset(
        id = "preset_velvet_satin_emblem",
        name = "Velvet Satin Emblem",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillType = FillType.SOLID,
            fillColor = 0xFF881337.toInt(),
            strokeColor = 0xFFFDE047.toInt(),
            strokeWidth = 5f,
            outerStrokeEnabled = true,
            outerStrokeColor = 0xFF4C0519.toInt(),
            outerStrokeWidth = 7f,
            proStyle = LayerProWarpAndStyleConfig(
                satinEnabled = true,
                satinColor = 0xFF1F030B.toInt(),
                satinOpacity = 0.68f,
                satinAngle = 35f,
                satinDistance = 22f,
                satinBlur = 24f,
                outerStrokeGap = 5f,
                outerStrokeOpacity = 0.95f
            )
        )
    ),
    GraphicStylePreset(
        id = "preset_aurora_freeform_laurel",
        name = "Aurora Freeform + Laurel",
        isBuiltIn = true,
        style = GraphicStyleData(
            fillEnabled = true,
            fillColor = 0xFF0035EA.toInt(),
            strokeColor = 0xFFFFD600.toInt(),
            strokeWidth = 14f,
            proStyle = LayerProWarpAndStyleConfig(
                freeformGradientEnabled = true,
                freeformPins = FreeformGradientPin.defaultQuadPins(),
                vectorBrushMode = VectorBrushMode.PATTERN_REPEAT,
                vectorBrushMotif = VectorBrushMotif.LAUREL_LEAF,
                vectorBrushSpacing = 22f,
                vectorBrushFollowTangent = true
            )
        )
    )
)

fun extractGraphicStyle(layer: DesignLayer): GraphicStyleData = GraphicStyleData(
    fillEnabled = layer.fillEnabled,
    fillType = layer.fillType,
    fillColor = layer.fillColor,
    fillColorEnd = layer.fillColorEnd,
    fillGradientAngle = layer.fillGradientAngle,
    gradientStops = layer.gradientStops.toList(),
    gradientCenterX = layer.gradientCenterX,
    gradientCenterY = layer.gradientCenterY,
    gradientRadiusScale = layer.gradientRadiusScale,
    textureType = layer.textureType,
    textureScale = layer.textureScale,
    textureImageUri = layer.textureImageUri,
    strokeColor = layer.strokeColor,
    strokeWidth = layer.strokeWidth,
    strokeCap = layer.strokeCap,
    strokeJoin = layer.strokeJoin,
    strokeAlignment = layer.strokeAlignment,
    strokeDashLength = layer.strokeDashLength,
    strokeDashGap = layer.strokeDashGap,
    strokeDashOffset = layer.strokeDashOffset,
    outerStrokeEnabled = layer.outerStrokeEnabled,
    outerStrokeColor = layer.outerStrokeColor,
    outerStrokeWidth = layer.outerStrokeWidth,
    opacity = layer.opacity,
    blendMode = layer.blendMode,
    shadowEnabled = layer.shadowEnabled,
    shadowColor = layer.shadowColor,
    shadowBlur = layer.shadowBlur,
    shadowOffsetX = layer.shadowOffsetX,
    shadowOffsetY = layer.shadowOffsetY,
    shadowOuterGlow = layer.shadowOuterGlow,
    innerShadowEnabled = layer.innerShadowEnabled,
    innerShadowColor = layer.innerShadowColor,
    innerShadowBlur = layer.innerShadowBlur,
    innerShadowOffsetX = layer.innerShadowOffsetX,
    innerShadowOffsetY = layer.innerShadowOffsetY,
    is3DEnabled = layer.is3DEnabled,
    depth3D = layer.depth3D,
    color3D = layer.color3D,
    darkenExtrusion3D = layer.darkenExtrusion3D,
    extrusionMode = layer.extrusionMode,
    extrusionAngle = layer.extrusionAngle,
    extrusionAutoColor = layer.extrusionAutoColor,
    embossEnabled = layer.embossEnabled,
    embossAngle = layer.embossAngle,
    embossIntensity = layer.embossIntensity,
    embossAmbient = layer.embossAmbient,
    embossSpecular = layer.embossSpecular,
    embossBevel = layer.embossBevel,
    reflectionEnabled = layer.reflectionEnabled,
    reflectionOffset = layer.reflectionOffset,
    reflectionOpacity = layer.reflectionOpacity,
    gaussianBlurRadius = layer.gaussianBlurRadius,
    colorOverlayEnabled = layer.colorOverlayEnabled,
    colorOverlayColor = layer.colorOverlayColor,
    colorOverlayOpacity = layer.colorOverlayOpacity,
    creativeFilterType = layer.creativeFilterType,
    posterizeLevels = layer.posterizeLevels,
    thresholdValue = layer.thresholdValue,
    duotoneShadowColor = layer.duotoneShadowColor,
    duotoneHighlightColor = layer.duotoneHighlightColor,
    proStyle = layer.proStyle.copy(
        intertwineZones = emptyList(),
        puppetPins = emptyList()
    )
)

fun applyGraphicStyle(target: DesignLayer, style: GraphicStyleData): DesignLayer = target.copy(
    fillEnabled = style.fillEnabled,
    fillType = style.fillType,
    fillColor = style.fillColor,
    fillColorEnd = style.fillColorEnd,
    fillGradientAngle = style.fillGradientAngle,
    gradientStops = style.gradientStops.toList(),
    gradientCenterX = style.gradientCenterX,
    gradientCenterY = style.gradientCenterY,
    gradientRadiusScale = style.gradientRadiusScale,
    textureType = style.textureType,
    textureScale = style.textureScale,
    textureImageUri = style.textureImageUri,
    strokeColor = style.strokeColor,
    strokeWidth = style.strokeWidth,
    strokeCap = style.strokeCap,
    strokeJoin = style.strokeJoin,
    strokeAlignment = style.strokeAlignment,
    strokeDashLength = style.strokeDashLength,
    strokeDashGap = style.strokeDashGap,
    strokeDashOffset = style.strokeDashOffset,
    outerStrokeEnabled = style.outerStrokeEnabled,
    outerStrokeColor = style.outerStrokeColor,
    outerStrokeWidth = style.outerStrokeWidth,
    opacity = style.opacity,
    blendMode = style.blendMode,
    shadowEnabled = style.shadowEnabled,
    shadowColor = style.shadowColor,
    shadowBlur = style.shadowBlur,
    shadowOffsetX = style.shadowOffsetX,
    shadowOffsetY = style.shadowOffsetY,
    shadowOuterGlow = style.shadowOuterGlow,
    innerShadowEnabled = style.innerShadowEnabled,
    innerShadowColor = style.innerShadowColor,
    innerShadowBlur = style.innerShadowBlur,
    innerShadowOffsetX = style.innerShadowOffsetX,
    innerShadowOffsetY = style.innerShadowOffsetY,
    is3DEnabled = style.is3DEnabled,
    depth3D = style.depth3D,
    color3D = style.color3D,
    darkenExtrusion3D = style.darkenExtrusion3D,
    extrusionMode = style.extrusionMode,
    extrusionAngle = style.extrusionAngle,
    extrusionAutoColor = style.extrusionAutoColor,
    embossEnabled = style.embossEnabled,
    embossAngle = style.embossAngle,
    embossIntensity = style.embossIntensity,
    embossAmbient = style.embossAmbient,
    embossSpecular = style.embossSpecular,
    embossBevel = style.embossBevel,
    reflectionEnabled = style.reflectionEnabled,
    reflectionOffset = style.reflectionOffset,
    reflectionOpacity = style.reflectionOpacity,
    gaussianBlurRadius = style.gaussianBlurRadius,
    colorOverlayEnabled = style.colorOverlayEnabled,
    colorOverlayColor = style.colorOverlayColor,
    colorOverlayOpacity = style.colorOverlayOpacity,
    creativeFilterType = style.creativeFilterType,
    posterizeLevels = style.posterizeLevels,
    thresholdValue = style.thresholdValue,
    duotoneShadowColor = style.duotoneShadowColor,
    duotoneHighlightColor = style.duotoneHighlightColor
).updateProStyle {
    style.proStyle.copy(
        intertwineZones = this.intertwineZones,
        puppetPins = this.puppetPins,
        perspectivePinModeActive = this.perspectivePinModeActive,
        mockupPreset = this.mockupPreset,
        liveBooleanOp = this.liveBooleanOp
    )
}

fun serializeGraphicStylePresets(presets: List<GraphicStylePreset>): String {
    val arr = JSONArray()
    presets.filter { !it.isBuiltIn }.forEach { preset ->
        arr.put(
            JSONObject().apply {
                put("id", preset.id)
                put("name", preset.name)
                put("style", preset.style.toJson())
            }
        )
    }
    return arr.toString()
}

fun deserializeGraphicStylePresets(json: String?): List<GraphicStylePreset> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                add(
                    GraphicStylePreset(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        style = GraphicStyleData.fromJson(obj.getJSONObject("style")),
                        isBuiltIn = false
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

// -----------------------------------------------------------------------------
// 3. ILLUSTRATOR OBJECT REPEAT GENERATOR (RADIAL / GRID / STEP & BLEND)
// -----------------------------------------------------------------------------

enum class RepeatMode { RADIAL, GRID, STEP_BLEND }

data class RepeatConfig(
    val mode: RepeatMode = RepeatMode.RADIAL,
    // Radial
    val radialCount: Int = 8,
    val radialRadius: Float = 160f,
    val radialStartAngle: Float = 0f,
    val radialAutoRotate: Boolean = true,
    // Grid
    val gridRows: Int = 3,
    val gridCols: Int = 3,
    val gridSpacingX: Float = 24f,
    val gridSpacingY: Float = 24f,
    val gridStaggerX: Float = 0f,
    // Step & Repeat (Transform Blend)
    val stepCopies: Int = 5,
    val stepDeltaX: Float = 28f,
    val stepDeltaY: Float = 20f,
    val stepDeltaRotation: Float = 12f,
    val stepScaleFactor: Float = 0.92f,
    val stepOpacityFactor: Float = 0.88f,
    // Grouping
    val groupResult: Boolean = true
)

/**
 * Generates new repeated DesignLayer instances based on Illustrator's Radial, Grid, or Step & Repeat.
 * Returns the list of newly generated layers (including an optional group wrapper at the end) plus the primary selection id.
 */
fun generateRepeatLayers(source: DesignLayer, config: RepeatConfig): Pair<List<DesignLayer>, String?> {
    val generated = mutableListOf<DesignLayer>()
    val groupId = if (config.groupResult) UUID.randomUUID().toString() else null

    when (config.mode) {
        RepeatMode.RADIAL -> {
            val count = config.radialCount.coerceIn(2, 24)
            val cx = source.x + source.width / 2f
            val cy = source.y + source.height / 2f
            val radius = config.radialRadius.coerceIn(10f, 900f)
            for (i in 0 until count) {
                val deg = config.radialStartAngle + (360f * i / count)
                val rad = Math.toRadians(deg.toDouble() - 90.0)
                val nx = (cx + radius * cos(rad)).toFloat() - source.width / 2f
                val ny = (cy + radius * sin(rad)).toFloat() - source.height / 2f
                generated.add(
                    source.copy(
                        id = UUID.randomUUID().toString(),
                        name = "${source.name} R${i + 1}",
                        groupId = groupId,
                        isGroup = false,
                        childIds = emptyList(),
                        x = nx,
                        y = ny,
                        rotation = if (config.radialAutoRotate) source.rotation + deg else source.rotation
                    )
                )
            }
        }
        RepeatMode.GRID -> {
            val rows = config.gridRows.coerceIn(1, 8)
            val cols = config.gridCols.coerceIn(1, 8)
            val stepX = source.width + config.gridSpacingX
            val stepY = source.height + config.gridSpacingY
            var idx = 1
            for (r in 0 until rows) {
                val stagger = if (r % 2 == 1) config.gridStaggerX else 0f
                for (c in 0 until cols) {
                    generated.add(
                        source.copy(
                            id = UUID.randomUUID().toString(),
                            name = "${source.name} G${idx++}",
                            groupId = groupId,
                            isGroup = false,
                            childIds = emptyList(),
                            x = source.x + c * stepX + stagger,
                            y = source.y + r * stepY
                        )
                    )
                }
            }
        }
        RepeatMode.STEP_BLEND -> {
            val copies = config.stepCopies.coerceIn(1, 20)
            for (i in 1..copies) {
                val scaleMult = config.stepScaleFactor.coerceIn(0.4f, 1.5f).pow(i)
                val newW = (source.width * scaleMult).coerceIn(8f, 4000f)
                val newH = (source.height * scaleMult).coerceIn(8f, 4000f)
                val centerShiftX = (source.width - newW) / 2f
                val centerShiftY = (source.height - newH) / 2f
                val newOpacity = (source.opacity * config.stepOpacityFactor.coerceIn(0.3f, 1f).pow(i)).coerceIn(0.08f, 1f)
                generated.add(
                    source.copy(
                        id = UUID.randomUUID().toString(),
                        name = "${source.name} S$i",
                        groupId = groupId,
                        isGroup = false,
                        childIds = emptyList(),
                        x = source.x + config.stepDeltaX * i + centerShiftX,
                        y = source.y + config.stepDeltaY * i + centerShiftY,
                        width = newW,
                        height = newH,
                        rotation = source.rotation + config.stepDeltaRotation * i,
                        opacity = newOpacity
                    )
                )
            }
        }
    }

    if (generated.isEmpty()) return emptyList<DesignLayer>() to null

    if (groupId != null) {
        val minX = generated.minOf { it.x }
        val minY = generated.minOf { it.y }
        val maxX = generated.maxOf { it.x + it.width }
        val maxY = generated.maxOf { it.y + it.height }
        val label = when (config.mode) {
            RepeatMode.RADIAL -> "Radial Repeat (${generated.size})"
            RepeatMode.GRID -> "Grid Repeat (${config.gridRows}×${config.gridCols})"
            RepeatMode.STEP_BLEND -> "Step Repeat (${generated.size})"
        }
        val groupWrapper = DesignLayer(
            id = groupId,
            name = label,
            type = LayerType.GROUP,
            isGroup = true,
            childIds = generated.map { it.id },
            x = minX,
            y = minY,
            width = (maxX - minX).coerceAtLeast(10f),
            height = (maxY - minY).coerceAtLeast(10f)
        )
        return (generated + groupWrapper) to groupId
    }

    return generated to generated.last().id
}

// -----------------------------------------------------------------------------
// 4. ILLUSTRATOR CONVERT SHAPE TO EDITABLE BEZIER PATH & PATH SIMPLIFY
// -----------------------------------------------------------------------------

private fun cornerNode(x: Float, y: Float, isMoveTo: Boolean = false): PathShapeNode =
    PathShapeNode(x = x, y = y, cp1x = x, cp1y = y, cp2x = x, cp2y = y, isSmooth = false, isMoveTo = isMoveTo)

private fun circleNodes(cx: Float, cy: Float, rx: Float, ry: Float, clockwise: Boolean = true): List<PathShapeNode> {
    val k = 0.5522848f
    val kx = rx * k
    val ky = ry * k
    return if (clockwise) {
        listOf(
            PathShapeNode(cx, cy - ry, cx - kx, cy - ry, cx + kx, cy - ry, isSmooth = true, isMoveTo = true),
            PathShapeNode(cx + rx, cy, cx + rx, cy - ky, cx + rx, cy + ky, isSmooth = true),
            PathShapeNode(cx, cy + ry, cx + kx, cy + ry, cx - kx, cy + ry, isSmooth = true),
            PathShapeNode(cx - rx, cy, cx - rx, cy + ky, cx - rx, cy - ky, isSmooth = true)
        )
    } else {
        listOf(
            PathShapeNode(cx, cy - ry, cx + kx, cy - ry, cx - kx, cy - ry, isSmooth = true, isMoveTo = true),
            PathShapeNode(cx - rx, cy, cx - rx, cy - ky, cx - rx, cy + ky, isSmooth = true),
            PathShapeNode(cx, cy + ry, cx - kx, cy + ry, cx + kx, cy + ry, isSmooth = true),
            PathShapeNode(cx + rx, cy, cx + rx, cy + ky, cx + rx, cy - ky, isSmooth = true)
        )
    }
}

/**
 * Converts a procedural vector shape into an editable LayerType.PATH with cubic Bezier PathShapeNodes.
 */
fun convertShapeToEditablePath(layer: DesignLayer): DesignLayer? {
    val w = layer.width
    val h = layer.height
    if (w <= 0f || h <= 0f) return null

    val nodes: List<PathShapeNode> = when (layer.type) {
        LayerType.RECTANGLE -> {
            val radii = layer.effectiveCornerRadii() // [TL, TR, BR, BL]
            val rTL = radii[0]
            val rTR = radii[1]
            val rBR = radii[2]
            val rBL = radii[3]
            val hasRounded = (rTL > 1f || rTR > 1f || rBR > 1f || rBL > 1f) && layer.cornerStyle != CornerStyle.NONE
            if (hasRounded) {
                val k = 0.5522848f
                buildList {
                    // Top-left to top-right
                    add(PathShapeNode(rTL, 0f, rTL - rTL * k, 0f, rTL, 0f, isSmooth = false, isMoveTo = true))
                    add(PathShapeNode(w - rTR, 0f, w - rTR, 0f, w - rTR + rTR * k, 0f, isSmooth = false))
                    if (rTR > 0.5f) {
                        add(PathShapeNode(w, rTR, w, rTR - rTR * k, w, rTR, isSmooth = false))
                    }
                    // Right edge to bottom-right
                    add(PathShapeNode(w, h - rBR, w, h - rBR, w, h - rBR + rBR * k, isSmooth = false))
                    if (rBR > 0.5f) {
                        add(PathShapeNode(w - rBR, h, w - rBR + rBR * k, h, w - rBR, h, isSmooth = false))
                    }
                    // Bottom edge to bottom-left
                    add(PathShapeNode(rBL, h, rBL, h, rBL - rBL * k, h, isSmooth = false))
                    if (rBL > 0.5f) {
                        add(PathShapeNode(0f, h - rBL, 0f, h - rBL + rBL * k, 0f, h - rBL, isSmooth = false))
                    }
                    // Left edge to top-left
                    if (rTL > 0.5f) {
                        add(PathShapeNode(0f, rTL, 0f, rTL, 0f, rTL - rTL * k, isSmooth = false))
                    }
                }
            } else {
                listOf(
                    cornerNode(0f, 0f, isMoveTo = true),
                    cornerNode(w, 0f),
                    cornerNode(w, h),
                    cornerNode(0f, h)
                )
            }
        }
        LayerType.CIRCLE -> circleNodes(w / 2f, h / 2f, w / 2f, h / 2f, clockwise = true)
        LayerType.DONUT -> {
            val cx = w / 2f
            val cy = h / 2f
            val hole = layer.holeRadiusRatio.coerceIn(0.1f, 0.9f)
            circleNodes(cx, cy, w / 2f, h / 2f, clockwise = true) +
                circleNodes(cx, cy, (w / 2f) * hole, (h / 2f) * hole, clockwise = false)
        }
        LayerType.TRIANGLE -> {
            val apexX = w * layer.shapeParams.triangleApexX.coerceIn(0f, 1f)
            listOf(
                cornerNode(apexX, 0f, isMoveTo = true),
                cornerNode(w, h),
                cornerNode(0f, h)
            )
        }
        LayerType.POLYGON -> {
            val sides = layer.polygonSides.coerceIn(3, 30)
            val cx = w / 2f
            val cy = h / 2f
            val angleOff = Math.toRadians(layer.shapeParams.shapeAngleOffset.toDouble())
            (0 until sides).map { i ->
                val angle = (i * 2.0 * Math.PI / sides) - Math.PI / 2.0 + angleOff
                cornerNode(
                    (cx + cx * cos(angle)).toFloat(),
                    (cy + cy * sin(angle)).toFloat(),
                    isMoveTo = (i == 0)
                )
            }
        }
        LayerType.STAR -> {
            val count = layer.polygonSides.coerceIn(3, 30) * 2
            val cx = w / 2f
            val cy = h / 2f
            val inner = layer.innerRadiusRatio.coerceIn(0.05f, 0.95f)
            val angleOff = Math.toRadians(layer.shapeParams.shapeAngleOffset.toDouble())
            val twistRad = Math.toRadians(layer.shapeParams.starTwistDeg.toDouble())
            (0 until count).map { i ->
                val isInner = (i % 2 == 1)
                val angle = (i * 2.0 * Math.PI / count) - Math.PI / 2.0 + angleOff + (if (isInner) twistRad else 0.0)
                val rx = if (isInner) cx * inner else cx
                val ry = if (isInner) cy * inner else cy
                cornerNode(
                    (cx + rx * cos(angle)).toFloat(),
                    (cy + ry * sin(angle)).toFloat(),
                    isMoveTo = (i == 0)
                )
            }
        }
        LayerType.COG -> {
            val teeth = layer.teethCount.coerceIn(4, 50)
            val cx = w / 2f
            val cy = h / 2f
            val toothRatio = layer.toothDepthRatio.coerceIn(0.05f, 0.7f)
            val rix = cx * (1f - toothRatio)
            val riy = cy * (1f - toothRatio)
            val sp = layer.shapeParams
            val widthFrac = sp.toothWidthRatio.coerceIn(0.2f, 0.8f)
            val taper = sp.toothTaper.coerceIn(0f, 1f)
            val step = 2.0 * Math.PI / teeth
            val outerHalf = step * widthFrac * 0.5 * (1.0 - taper * 0.68)
            val baseHalf = step * widthFrac * 0.5 * (1.0 + taper * 0.28)
            val angleOff = Math.toRadians(sp.shapeAngleOffset.toDouble())
            val outer = buildList {
                for (i in 0 until teeth) {
                    val base = i * step - Math.PI / 2.0 + angleOff
                    val nextBase = (i + 1) * step - Math.PI / 2.0 + angleOff
                    val pts = listOf(
                        Pair((cx + cx * cos(base - outerHalf)).toFloat(), (cy + cy * sin(base - outerHalf)).toFloat()),
                        Pair((cx + cx * cos(base + outerHalf)).toFloat(), (cy + cy * sin(base + outerHalf)).toFloat()),
                        Pair((cx + rix * cos(base + baseHalf)).toFloat(), (cy + riy * sin(base + baseHalf)).toFloat()),
                        Pair((cx + rix * cos(nextBase - baseHalf)).toFloat(), (cy + riy * sin(nextBase - baseHalf)).toFloat())
                    )
                    pts.forEachIndexed { j, (px, py) ->
                        add(cornerNode(px, py, isMoveTo = (i == 0 && j == 0)))
                    }
                }
            }
            val hole = layer.holeRadiusRatio.coerceIn(0f, 0.85f)
            if (hole > 0.01f) {
                outer + circleNodes(cx, cy, cx * hole, cy * hole, clockwise = false)
            } else {
                outer
            }
        }
        LayerType.CLOUD -> {
            val scallops = layer.scallopCount.coerceIn(4, 25)
            val cx = w / 2f
            val cy = h / 2f
            val puff = layer.puffiness.coerceIn(0.2f, 1.2f)
            if (layer.shapeParams.cloudFlatBottom) {
                val baseY = h * 0.88f
                val baseLeft = w * 0.14f
                val baseRight = w * 0.86f
                val topCount = scallops.coerceIn(3, 14)
                val step = Math.PI / topCount
                val arcCy = h * 0.72f
                val arcRx = w * 0.42f
                val arcRy = h * 0.56f
                buildList {
                    add(cornerNode(baseLeft, baseY, isMoveTo = true))
                    add(cornerNode(w * 0.02f, h * 0.68f))
                    for (i in 0..topCount) {
                        val a = Math.PI + i * step
                        val px = (cx + arcRx * cos(a)).toFloat()
                        val py = (arcCy + arcRy * sin(a)).toFloat().coerceAtMost(baseY - h * 0.08f)
                        val prevMid = a - step * 0.5
                        val nextMid = a + step * 0.5
                        val mx = arcRx * (1f + 0.36f * puff)
                        val my = arcRy * (1f + 0.36f * puff)
                        val cp1x = if (i == 0) px else px + (2f / 3f) * ((cx + mx * cos(prevMid)).toFloat() - px)
                        val cp1y = if (i == 0) py else py + (2f / 3f) * ((arcCy + my * sin(prevMid)).toFloat().coerceAtLeast(0f) - py)
                        val cp2x = if (i == topCount) px else px + (2f / 3f) * ((cx + mx * cos(nextMid)).toFloat() - px)
                        val cp2y = if (i == topCount) py else py + (2f / 3f) * ((arcCy + my * sin(nextMid)).toFloat().coerceAtLeast(0f) - py)
                        add(PathShapeNode(px, py, cp1x, cp1y, cp2x, cp2y, isSmooth = false))
                    }
                    add(cornerNode(w * 0.98f, h * 0.68f))
                    add(cornerNode(baseRight, baseY))
                }
            } else {
                val step = 2.0 * Math.PI / scallops
                (0 until scallops).map { i ->
                    val angle = i * step - Math.PI / 2.0
                    val prevMid = angle - step / 2.0
                    val nextMid = angle + step / 2.0
                    val px = (cx + cx * cos(angle)).toFloat()
                    val py = (cy + cy * sin(angle)).toFloat()
                    val mx = cx * (1f + 0.3f * puff)
                    val my = cy * (1f + 0.3f * puff)
                    val cp1x = px + (2f / 3f) * ((cx + mx * cos(prevMid)).toFloat() - px)
                    val cp1y = py + (2f / 3f) * ((cy + my * sin(prevMid)).toFloat() - py)
                    val cp2x = px + (2f / 3f) * ((cx + mx * cos(nextMid)).toFloat() - px)
                    val cp2y = py + (2f / 3f) * ((cy + my * sin(nextMid)).toFloat() - py)
                    PathShapeNode(px, py, cp1x, cp1y, cp2x, cp2y, isSmooth = false, isMoveTo = (i == 0))
                }
            }
        }
        LayerType.ARROW -> {
            com.example.ui.canvas.ShapeMath.buildArrowPoints(w, h, layer.shapeParams).mapIndexed { i, (px, py) ->
                cornerNode(px, py, isMoveTo = (i == 0))
            }
        }
        LayerType.CROSS -> {
            com.example.ui.canvas.ShapeMath.buildCrossPoints(w, h, layer.shapeParams).mapIndexed { i, (px, py) ->
                cornerNode(px, py, isMoveTo = (i == 0))
            }
        }
        LayerType.HEART -> {
            val sp = layer.shapeParams
            val lobeY = h * sp.heartLobeHeight.coerceIn(0.18f, 0.60f)
            val pinchY = h * sp.heartWaistPinch.coerceIn(0.08f, 0.55f)
            listOf(
                PathShapeNode(w * 0.5f, h, w * 0.92f, h * 0.72f, w * 0.08f, h * 0.72f, isSmooth = false, isMoveTo = true),
                PathShapeNode(w * 0.25f, h * 0.04f, 0f, lobeY, w * 0.38f, -h * 0.02f, isSmooth = false),
                PathShapeNode(w * 0.5f, pinchY, w * 0.48f, pinchY * 0.55f, w * 0.52f, pinchY * 0.55f, isSmooth = false),
                PathShapeNode(w * 0.75f, h * 0.04f, w * 0.62f, -h * 0.02f, w, lobeY, isSmooth = false)
            )
        }
        LayerType.CALLOUT -> {
            val sp = layer.shapeParams
            val tailLen = h * sp.calloutTailLength.coerceIn(0.08f, 0.48f)
            val bodyH = (h - tailLen).coerceAtLeast(h * 0.35f)
            val maxR = minOf(w, bodyH) * 0.48f
            val r = sp.calloutCornerRadius.coerceIn(0f, maxR)
            val tailPos = w * sp.calloutTailPos.coerceIn(0.12f, 0.88f)
            val tailHalfW = w * sp.calloutTailWidth.coerceIn(0.08f, 0.40f) * 0.5f
            val tailLeft = (tailPos - tailHalfW).coerceIn(r + 2f, (w - r - 4f).coerceAtLeast(r + 2f))
            val tailRight = (tailPos + tailHalfW).coerceIn(tailLeft + 2f, (w - r).coerceAtLeast(tailLeft + 2f))
            val tailTipX = (tailLeft + tailHalfW * 0.4f).coerceIn(0f, w)
            val k = 0.55228475f
            buildList {
                if (r > 0.5f) {
                    add(PathShapeNode(r, 0f, r - r * k, 0f, r, 0f, isSmooth = false, isMoveTo = true))
                    add(PathShapeNode(w - r, 0f, w - r, 0f, w - r + r * k, 0f, isSmooth = false))
                    add(PathShapeNode(w, r, w, r - r * k, w, r, isSmooth = false))
                    add(PathShapeNode(w, bodyH - r, w, bodyH - r, w, bodyH - r + r * k, isSmooth = false))
                    add(PathShapeNode(w - r, bodyH, w - r + r * k, bodyH, w - r, bodyH, isSmooth = false))
                } else {
                    add(cornerNode(0f, 0f, isMoveTo = true))
                    add(cornerNode(w, 0f))
                    add(cornerNode(w, bodyH))
                }
                add(cornerNode(tailRight, bodyH))
                add(cornerNode(tailTipX, h))
                add(cornerNode(tailLeft, bodyH))
                if (r > 0.5f) {
                    add(PathShapeNode(r, bodyH, r, bodyH, r - r * k, bodyH, isSmooth = false))
                    add(PathShapeNode(0f, bodyH - r, 0f, bodyH - r + r * k, 0f, bodyH - r, isSmooth = false))
                    add(PathShapeNode(0f, r, 0f, r, 0f, r - r * k, isSmooth = false))
                } else {
                    add(cornerNode(0f, bodyH))
                }
            }
        }
        LayerType.SHIELD -> {
            val sp = layer.shapeParams
            val archDip = h * sp.shieldArch.coerceIn(0f, 0.38f)
            val curve = sp.shieldCurve.coerceIn(0.15f, 1.0f)
            val midY = h * (0.34f + (1f - curve) * 0.25f)
            listOf(
                PathShapeNode(w * 0.5f, 0f, w * 0.28f, archDip * 0.85f, w * 0.72f, archDip * 0.85f, isSmooth = false, isMoveTo = true),
                PathShapeNode(w, archDip * 0.65f, w * 0.88f, archDip, w, archDip * 0.65f, isSmooth = false),
                PathShapeNode(w, midY, w, midY, w, h * (0.64f + curve * 0.16f), isSmooth = false),
                PathShapeNode(w * 0.5f, h, w * (0.82f - curve * 0.18f), h * 0.90f, w * (0.18f + curve * 0.18f), h * 0.90f, isSmooth = false),
                PathShapeNode(0f, midY, 0f, h * (0.64f + curve * 0.16f), 0f, midY, isSmooth = false),
                PathShapeNode(0f, archDip * 0.65f, 0f, archDip * 0.65f, w * 0.12f, archDip, isSmooth = false)
            )
        }
        else -> return null
    }

    return layer.copy(
        type = LayerType.PATH,
        name = "${layer.name} (Path)",
        pathNodes = nodes,
        pathClosed = true
    )
}

private fun perpendicularDistance(p: PathShapeNode, a: PathShapeNode, b: PathShapeNode): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lenSq = dx * dx + dy * dy
    if (lenSq < 1e-6f) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
    val projX = a.x + t * dx
    val projY = a.y + t * dy
    return hypot(p.x - projX, p.y - projY)
}

private fun rdpSimplify(points: List<PathShapeNode>, epsilon: Float): List<PathShapeNode> {
    if (points.size <= 2) return points
    var maxDist = -1f
    var maxIdx = 0
    val first = points.first()
    val last = points.last()
    for (i in 1 until points.lastIndex) {
        val d = perpendicularDistance(points[i], first, last)
        if (d > maxDist) {
            maxDist = d
            maxIdx = i
        }
    }
    return if (maxDist > epsilon) {
        val left = rdpSimplify(points.subList(0, maxIdx + 1), epsilon)
        val right = rdpSimplify(points.subList(maxIdx, points.size), epsilon)
        left.dropLast(1) + right
    } else {
        listOf(first, last)
    }
}

/**
 * Computes Catmull-Rom smooth cubic Bezier handles for a list of anchor points.
 */
fun smoothPathNodes(nodes: List<PathShapeNode>, closed: Boolean = true, tension: Float = 0.25f): List<PathShapeNode> {
    if (nodes.size < 3) return nodes
    val n = nodes.size
    return nodes.mapIndexed { i, curr ->
        val prev = if (i == 0) (if (closed) nodes.last() else curr) else nodes[i - 1]
        val next = if (i == n - 1) (if (closed) nodes.first() else curr) else nodes[i + 1]
        val dx = (next.x - prev.x) * tension
        val dy = (next.y - prev.y) * tension
        curr.copy(
            cp1x = curr.x - dx,
            cp1y = curr.y - dy,
            cp2x = curr.x + dx,
            cp2y = curr.y + dy,
            isSmooth = true
        )
    }
}

/**
 * Douglas-Peucker simplification + automatic smooth cubic Bezier refitting per subpath.
 */
fun simplifyPathNodes(nodes: List<PathShapeNode>, tolerance: Float, closed: Boolean = true): List<PathShapeNode> {
    if (nodes.size <= 3) return nodes
    val subpaths = mutableListOf<MutableList<PathShapeNode>>()
    for (node in nodes) {
        if (node.isMoveTo || subpaths.isEmpty()) {
            subpaths.add(mutableListOf(node))
        } else {
            subpaths.last().add(node)
        }
    }
    val eps = tolerance.coerceIn(0.5f, 80f)
    val result = mutableListOf<PathShapeNode>()
    for (sub in subpaths) {
        val reduced = if (sub.size > 3) rdpSimplify(sub, eps) else sub
        val smoothed = smoothPathNodes(reduced, closed = closed)
        smoothed.forEachIndexed { idx, pt ->
            result.add(pt.copy(isMoveTo = (idx == 0)))
        }
    }
    return result
}

fun reversePathNodes(nodes: List<PathShapeNode>): List<PathShapeNode> {
    if (nodes.size <= 1) return nodes
    val reversed = nodes.reversed()
    return reversed.mapIndexed { idx, n ->
        n.copy(
            cp1x = n.cp2x,
            cp1y = n.cp2y,
            cp2x = n.cp1x,
            cp2y = n.cp1y,
            isMoveTo = (idx == 0)
        )
    }
}
