package com.example.data.model

import org.json.JSONArray
import org.json.JSONObject

import androidx.compose.runtime.Immutable

enum class PathFillRule { NON_ZERO, EVEN_ODD }

enum class TextPathPreset { NONE, CIRCLE, ARC, WAVE, SPIRAL }

enum class EnvelopeWarpType(val label: String) {
    NONE("None"),
    ARC("Arc"),
    ARC_LOWER("Arc Lower"),
    ARC_UPPER("Arc Upper"),
    ARCH("Arch"),
    BULGE("Bulge"),
    SHELL("Shell"),
    FLAG("Flag"),
    WAVE("Wave"),
    FISH("Fish"),
    RISE("Rise"),
    FISHEYE("Fisheye"),
    INFLATE("Inflate"),
    SQUEEZE("Squeeze"),
    TWIST("Twist")
}

enum class TextCaseMode(val label: String) {
    NORMAL("As Typed"),
    UPPERCASE("ALL CAPS"),
    LOWERCASE("lowercase"),
    TITLE_CASE("Title Case"),
    SMALL_CAPS("Small Caps")
}

enum class StrokeWidthProfile { UNIFORM, TAPER_BOTH, TAPER_END, DIAMOND, PULSE }

enum class BrushNibType {
    STANDARD,
    CALLIGRAPHIC_FLAT,
    CALLIGRAPHIC_ANGLED,
    ARTISTIC_TAPER,
    CHARCOAL_TEXTURE,
    SPRAY_MIST,
    WATERCOLOR_WASH
}

/**
 * Illustrator-style Global Color Swatch.
 * Updating [colorArgb] reactively propagates across all linked layers and gradient stops.
 */
@Immutable
data class GlobalSwatch(
    val id: String,
    val name: String,
    val colorArgb: Int
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("colorArgb", colorArgb)
    }

    companion object {
        fun fromJson(obj: JSONObject): GlobalSwatch = GlobalSwatch(
            id = obj.getString("id"),
            name = obj.optString("name", "Swatch"),
            colorArgb = obj.getInt("colorArgb")
        )
    }
}

/**
 * Illustrator-style Reusable Live Symbol master definition.
 * Instances reference [id] via `DesignLayer.symbolMasterId`.
 */
@Immutable
data class SymbolDefinition(
    val id: String,
    val name: String,
    val masterLayers: List<DesignLayer>
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        val arr = JSONArray()
        masterLayers.forEach { arr.put(it.toJson()) }
        put("masterLayers", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): SymbolDefinition {
            val arr = obj.optJSONArray("masterLayers")
            val layers = mutableListOf<DesignLayer>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    layers.add(DesignLayer.fromJson(arr.getJSONObject(i)))
                }
            }
            return SymbolDefinition(
                id = obj.getString("id"),
                name = obj.optString("name", "Symbol"),
                masterLayers = layers
            )
        }
    }
}

/**
 * PixelLab-style 1-tap Typography & Graphic Quick Style preset ("Browse Styles" / "My Styles").
 */
@Immutable
data class TextStylePreset(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean = false,
    val fillType: FillType = FillType.SOLID,
    val fillColor: Int = 0xFFFFFFFF.toInt(),
    val fillColorEnd: Int = 0xFF3D5AFE.toInt(),
    val fillGradientAngle: Float = 90f,
    val gradientStops: List<GradientStop> = emptyList(),
    val strokeWidth: Float = 0f,
    val strokeColor: Int = 0xFF000000.toInt(),
    val outerStrokeEnabled: Boolean = false,
    val outerStrokeWidth: Float = 0f,
    val outerStrokeColor: Int = 0xFFFFFFFF.toInt(),
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val shadowEnabled: Boolean = false,
    val shadowColor: Int = 0xAA000000.toInt(),
    val shadowBlur: Float = 12f,
    val shadowOffsetX: Float = 4f,
    val shadowOffsetY: Float = 6f,
    val shadowOuterGlow: Boolean = false,
    val is3DEnabled: Boolean = false,
    val depth3D: Float = 18f,
    val color3D: Int = 0xFF281A55.toInt(),
    val extrusionColorEnd: Int = 0xFF0E0824.toInt(),
    val extrusionUseGradient: Boolean = false,
    val extrusionMode: ExtrusionMode = ExtrusionMode.OBLIQUE,
    val extrusionAngle: Float = 45f,
    val extrusionSimulateLighting: Boolean = false,
    val embossEnabled: Boolean = false,
    val embossIntensity: Float = 65f,
    val embossSpecular: Float = 65f,
    val embossBevel: Float = 8f,
    val reflectionEnabled: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("isBuiltIn", isBuiltIn)
        put("fillType", fillType.name)
        put("fillColor", fillColor)
        put("fillColorEnd", fillColorEnd)
        put("fillGradientAngle", fillGradientAngle.toDouble())
        val stopsArr = JSONArray()
        gradientStops.forEach { stopsArr.put(it.toJson()) }
        put("gradientStops", stopsArr)
        put("strokeWidth", strokeWidth.toDouble())
        put("strokeColor", strokeColor)
        put("outerStrokeEnabled", outerStrokeEnabled)
        put("outerStrokeWidth", outerStrokeWidth.toDouble())
        put("outerStrokeColor", outerStrokeColor)
        put("isBold", isBold)
        put("isItalic", isItalic)
        put("shadowEnabled", shadowEnabled)
        put("shadowColor", shadowColor)
        put("shadowBlur", shadowBlur.toDouble())
        put("shadowOffsetX", shadowOffsetX.toDouble())
        put("shadowOffsetY", shadowOffsetY.toDouble())
        put("shadowOuterGlow", shadowOuterGlow)
        put("is3DEnabled", is3DEnabled)
        put("depth3D", depth3D.toDouble())
        put("color3D", color3D)
        put("extrusionColorEnd", extrusionColorEnd)
        put("extrusionUseGradient", extrusionUseGradient)
        put("extrusionMode", extrusionMode.name)
        put("extrusionAngle", extrusionAngle.toDouble())
        put("extrusionSimulateLighting", extrusionSimulateLighting)
        put("embossEnabled", embossEnabled)
        put("embossIntensity", embossIntensity.toDouble())
        put("embossSpecular", embossSpecular.toDouble())
        put("embossBevel", embossBevel.toDouble())
        put("reflectionEnabled", reflectionEnabled)
    }

    fun applyTo(layer: DesignLayer): DesignLayer = layer.copy(
        fillEnabled = true,
        fillType = fillType,
        fillColor = fillColor,
        fillColorEnd = fillColorEnd,
        fillGradientAngle = fillGradientAngle,
        gradientStops = gradientStops,
        strokeWidth = strokeWidth,
        strokeColor = strokeColor,
        outerStrokeEnabled = outerStrokeEnabled,
        outerStrokeWidth = outerStrokeWidth,
        outerStrokeColor = outerStrokeColor,
        isBold = isBold,
        isItalic = isItalic,
        shadowEnabled = shadowEnabled,
        shadowColor = shadowColor,
        shadowBlur = shadowBlur,
        shadowOffsetX = shadowOffsetX,
        shadowOffsetY = shadowOffsetY,
        shadowOuterGlow = shadowOuterGlow,
        is3DEnabled = is3DEnabled,
        depth3D = depth3D,
        color3D = color3D,
        extrusionColorEnd = extrusionColorEnd,
        extrusionUseGradient = extrusionUseGradient,
        extrusionMode = extrusionMode,
        extrusionAngle = extrusionAngle,
        extrusionSimulateLighting = extrusionSimulateLighting,
        embossEnabled = embossEnabled,
        embossIntensity = embossIntensity,
        embossSpecular = embossSpecular,
        embossBevel = embossBevel,
        reflectionEnabled = reflectionEnabled
    )

    companion object {
        fun fromLayer(id: String, name: String, layer: DesignLayer): TextStylePreset = TextStylePreset(
            id = id,
            name = name,
            isBuiltIn = false,
            fillType = layer.fillType,
            fillColor = layer.fillColor,
            fillColorEnd = layer.fillColorEnd,
            fillGradientAngle = layer.fillGradientAngle,
            gradientStops = layer.gradientStops,
            strokeWidth = layer.strokeWidth,
            strokeColor = layer.strokeColor,
            outerStrokeEnabled = layer.outerStrokeEnabled,
            outerStrokeWidth = layer.outerStrokeWidth,
            outerStrokeColor = layer.outerStrokeColor,
            isBold = layer.isBold,
            isItalic = layer.isItalic,
            shadowEnabled = layer.shadowEnabled,
            shadowColor = layer.shadowColor,
            shadowBlur = layer.shadowBlur,
            shadowOffsetX = layer.shadowOffsetX,
            shadowOffsetY = layer.shadowOffsetY,
            shadowOuterGlow = layer.shadowOuterGlow,
            is3DEnabled = layer.is3DEnabled,
            depth3D = layer.depth3D,
            color3D = layer.color3D,
            extrusionColorEnd = layer.extrusionColorEnd,
            extrusionUseGradient = layer.extrusionUseGradient,
            extrusionMode = layer.extrusionMode,
            extrusionAngle = layer.extrusionAngle,
            extrusionSimulateLighting = layer.extrusionSimulateLighting,
            embossEnabled = layer.embossEnabled,
            embossIntensity = layer.embossIntensity,
            embossSpecular = layer.embossSpecular,
            embossBevel = layer.embossBevel,
            reflectionEnabled = layer.reflectionEnabled
        )

        fun fromJson(obj: JSONObject): TextStylePreset {
            val stopsArr = obj.optJSONArray("gradientStops")
            val stops = mutableListOf<GradientStop>()
            if (stopsArr != null) {
                for (i in 0 until stopsArr.length()) {
                    stops.add(GradientStop.fromJson(stopsArr.getJSONObject(i)))
                }
            }
            return TextStylePreset(
                id = obj.getString("id"),
                name = obj.optString("name", "Style"),
                isBuiltIn = obj.optBoolean("isBuiltIn", false),
                fillType = runCatching { FillType.valueOf(obj.optString("fillType", "SOLID")) }.getOrDefault(FillType.SOLID),
                fillColor = obj.optInt("fillColor", 0xFFFFFFFF.toInt()),
                fillColorEnd = obj.optInt("fillColorEnd", 0xFF3D5AFE.toInt()),
                fillGradientAngle = obj.optDouble("fillGradientAngle", 90.0).toFloat(),
                gradientStops = stops,
                strokeWidth = obj.optDouble("strokeWidth", 0.0).toFloat(),
                strokeColor = obj.optInt("strokeColor", 0xFF000000.toInt()),
                outerStrokeEnabled = obj.optBoolean("outerStrokeEnabled", false),
                outerStrokeWidth = obj.optDouble("outerStrokeWidth", 0.0).toFloat(),
                outerStrokeColor = obj.optInt("outerStrokeColor", 0xFFFFFFFF.toInt()),
                isBold = obj.optBoolean("isBold", true),
                isItalic = obj.optBoolean("isItalic", false),
                shadowEnabled = obj.optBoolean("shadowEnabled", false),
                shadowColor = obj.optInt("shadowColor", 0xAA000000.toInt()),
                shadowBlur = obj.optDouble("shadowBlur", 12.0).toFloat(),
                shadowOffsetX = obj.optDouble("shadowOffsetX", 4.0).toFloat(),
                shadowOffsetY = obj.optDouble("shadowOffsetY", 6.0).toFloat(),
                shadowOuterGlow = obj.optBoolean("shadowOuterGlow", false),
                is3DEnabled = obj.optBoolean("is3DEnabled", false),
                depth3D = obj.optDouble("depth3D", 18.0).toFloat(),
                color3D = obj.optInt("color3D", 0xFF281A55.toInt()),
                extrusionColorEnd = obj.optInt("extrusionColorEnd", 0xFF0E0824.toInt()),
                extrusionUseGradient = obj.optBoolean("extrusionUseGradient", false),
                extrusionMode = runCatching { ExtrusionMode.valueOf(obj.optString("extrusionMode", "OBLIQUE")) }.getOrDefault(ExtrusionMode.OBLIQUE),
                extrusionAngle = obj.optDouble("extrusionAngle", 45.0).toFloat(),
                extrusionSimulateLighting = obj.optBoolean("extrusionSimulateLighting", false),
                embossEnabled = obj.optBoolean("embossEnabled", false),
                embossIntensity = obj.optDouble("embossIntensity", 65.0).toFloat(),
                embossSpecular = obj.optDouble("embossSpecular", 65.0).toFloat(),
                embossBevel = obj.optDouble("embossBevel", 8.0).toFloat(),
                reflectionEnabled = obj.optBoolean("reflectionEnabled", false)
            )
        }

        fun builtInPixelLabStyles(): List<TextStylePreset> = listOf(
            TextStylePreset(
                id = "pl_gold_3d",
                name = "3D Gold",
                isBuiltIn = true,
                fillType = FillType.LINEAR_GRADIENT,
                fillColor = 0xFFFFF3B0.toInt(),
                fillColorEnd = 0xFFB38728.toInt(),
                fillGradientAngle = 90f,
                gradientStops = listOf(
                    GradientStop(0f, 0xFFFFF8C9.toInt(), 0.45f),
                    GradientStop(0.45f, 0xFFE6B422.toInt(), 0.55f),
                    GradientStop(1f, 0xFF8A5A00.toInt(), 0.5f)
                ),
                strokeWidth = 2.5f,
                strokeColor = 0xFF4A2E00.toInt(),
                isBold = true,
                is3DEnabled = true,
                depth3D = 22f,
                color3D = 0xFF6B4400.toInt(),
                extrusionColorEnd = 0xFF2B1900.toInt(),
                extrusionUseGradient = true,
                extrusionMode = ExtrusionMode.PERSPECTIVE,
                extrusionSimulateLighting = true,
                embossEnabled = true,
                embossIntensity = 75f,
                embossSpecular = 80f,
                embossBevel = 7f,
                shadowEnabled = true,
                shadowColor = 0xAA000000.toInt(),
                shadowBlur = 16f,
                shadowOffsetY = 10f
            ),
            TextStylePreset(
                id = "pl_neon_cyber",
                name = "Neon Glow",
                isBuiltIn = true,
                fillType = FillType.LINEAR_GRADIENT,
                fillColor = 0xFF00F5D4.toInt(),
                fillColorEnd = 0xFF3A86FF.toInt(),
                fillGradientAngle = 45f,
                gradientStops = listOf(
                    GradientStop(0f, 0xFF00F5D4.toInt(), 0.5f),
                    GradientStop(1f, 0xFF7B2CBF.toInt(), 0.5f)
                ),
                strokeWidth = 2f,
                strokeColor = 0xFFFFFFFF.toInt(),
                isBold = true,
                shadowEnabled = true,
                shadowColor = 0xEE00F5D4.toInt(),
                shadowBlur = 24f,
                shadowOffsetX = 0f,
                shadowOffsetY = 0f,
                shadowOuterGlow = true
            ),
            TextStylePreset(
                id = "pl_comic_pop",
                name = "Comic Pop",
                isBuiltIn = true,
                fillType = FillType.LINEAR_GRADIENT,
                fillColor = 0xFFFFE600.toInt(),
                fillColorEnd = 0xFFFF5722.toInt(),
                fillGradientAngle = 90f,
                gradientStops = listOf(
                    GradientStop(0f, 0xFFFFF14D.toInt(), 0.6f),
                    GradientStop(1f, 0xFFFF4D00.toInt(), 0.5f)
                ),
                strokeWidth = 5f,
                strokeColor = 0xFF111111.toInt(),
                outerStrokeEnabled = true,
                outerStrokeWidth = 6f,
                outerStrokeColor = 0xFFFFFFFF.toInt(),
                isBold = true,
                isItalic = true,
                is3DEnabled = true,
                depth3D = 16f,
                color3D = 0xFF111111.toInt(),
                extrusionAngle = 135f
            ),
            TextStylePreset(
                id = "pl_chrome_bevel",
                name = "Chrome",
                isBuiltIn = true,
                fillType = FillType.LINEAR_GRADIENT,
                fillColor = 0xFFFFFFFF.toInt(),
                fillColorEnd = 0xFF4F5D75.toInt(),
                fillGradientAngle = 90f,
                gradientStops = listOf(
                    GradientStop(0f, 0xFFFFFFFF.toInt(), 0.35f),
                    GradientStop(0.45f, 0xFF9AA7B8.toInt(), 0.5f),
                    GradientStop(0.55f, 0xFF2D3648.toInt(), 0.5f),
                    GradientStop(1f, 0xFFE8EEF5.toInt(), 0.5f)
                ),
                strokeWidth = 2f,
                strokeColor = 0xFF1C2331.toInt(),
                isBold = true,
                embossEnabled = true,
                embossIntensity = 80f,
                embossSpecular = 90f,
                embossBevel = 8f,
                reflectionEnabled = true
            ),
            TextStylePreset(
                id = "pl_minimal_poster",
                name = "Clean Shadow",
                isBuiltIn = true,
                fillType = FillType.SOLID,
                fillColor = 0xFFFFFFFF.toInt(),
                isBold = true,
                shadowEnabled = true,
                shadowColor = 0x88000000.toInt(),
                shadowBlur = 18f,
                shadowOffsetX = 0f,
                shadowOffsetY = 10f
            ),
            TextStylePreset(
                id = "pl_crimson_3d",
                name = "Crimson 3D",
                isBuiltIn = true,
                fillType = FillType.LINEAR_GRADIENT,
                fillColor = 0xFFFF5F6D.toInt(),
                fillColorEnd = 0xFFFFC371.toInt(),
                fillGradientAngle = 45f,
                gradientStops = listOf(
                    GradientStop(0f, 0xFFFF1E56.toInt(), 0.5f),
                    GradientStop(1f, 0xFFFFAC41.toInt(), 0.5f)
                ),
                strokeWidth = 3f,
                strokeColor = 0xFFFFFFFF.toInt(),
                isBold = true,
                is3DEnabled = true,
                depth3D = 26f,
                color3D = 0xFF7A0022.toInt(),
                extrusionColorEnd = 0xFF29000C.toInt(),
                extrusionUseGradient = true,
                extrusionSimulateLighting = true,
                shadowEnabled = true,
                shadowBlur = 18f,
                shadowOffsetY = 14f
            )
        )
    }
}
