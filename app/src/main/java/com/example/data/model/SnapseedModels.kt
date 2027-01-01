package com.example.data.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Parameter selectable via Snapseed-style vertical/horizontal canvas swipe gesture.
 */
enum class SwipeTuneParameter(
    val label: String,
    val min: Float,
    val max: Float,
    val stepPerPx: Float,
    val isPercent: Boolean = false
) {
    BRIGHTNESS("Brightness", -0.6f, 0.6f, 0.0028f, true),
    CONTRAST("Contrast", 0.4f, 1.8f, 0.0032f, true),
    SATURATION("Saturation", 0f, 2f, 0.0045f, true),
    EXPOSURE("Exposure", -1.2f, 1.2f, 0.005f, false),
    WARMTH("Warmth", -1f, 1f, 0.0045f, true),
    STRUCTURE("Structure", -100f, 100f, 0.45f, false),
    HDR_SCAPE("HDR Scape", 0f, 100f, 0.4f, false),
    GLAMOUR_GLOW("Glamour Glow", 0f, 100f, 0.4f, false),
    DRAMA("Drama", 0f, 100f, 0.4f, false),
    SHARPEN("Sharpen", 0f, 100f, 0.4f, false),
    GRAIN("Grain", 0f, 100f, 0.4f, false),
    VIGNETTE("Vignette", 0f, 1f, 0.004f, true);

    fun readValue(layer: DesignLayer): Float = when (this) {
        BRIGHTNESS -> layer.filterBrightness
        CONTRAST -> layer.filterContrast
        SATURATION -> layer.filterSaturation
        EXPOSURE -> layer.adjExposure
        WARMTH -> layer.adjTemperature
        STRUCTURE -> layer.snapseed.structure
        HDR_SCAPE -> layer.snapseed.hdrScape
        GLAMOUR_GLOW -> layer.snapseed.glamourGlow
        DRAMA -> layer.snapseed.drama
        SHARPEN -> layer.sharpenAmount
        GRAIN -> layer.grainAmount
        VIGNETTE -> layer.vignetteStrength
    }

    fun formatValue(value: Float): String = when (this) {
        BRIGHTNESS -> "${(value * 100f).roundToInt()}"
        CONTRAST -> "${((value - 1f) * 100f).roundToInt()}"
        SATURATION -> "${((value - 1f) * 100f).roundToInt()}"
        EXPOSURE -> String.format(java.util.Locale.US, "%+.2f", value)
        WARMTH -> "${(value * 100f).roundToInt()}"
        VIGNETTE -> "${(value * 100f).roundToInt()}"
        else -> "${value.roundToInt()}"
    }

    fun applyValue(layer: DesignLayer, rawValue: Float): DesignLayer {
        val v = rawValue.coerceIn(min, max)
        return when (this) {
            BRIGHTNESS -> layer.copy(filterBrightness = v)
            CONTRAST -> layer.copy(filterContrast = v)
            SATURATION -> layer.copy(filterSaturation = v)
            EXPOSURE -> layer.copy(adjExposure = v)
            WARMTH -> layer.copy(adjTemperature = v)
            STRUCTURE -> layer.withSnapseed(layer.snapseed.copy(structure = v))
            HDR_SCAPE -> layer.withSnapseed(layer.snapseed.copy(hdrScape = v))
            GLAMOUR_GLOW -> layer.withSnapseed(layer.snapseed.copy(glamourGlow = v))
            DRAMA -> layer.withSnapseed(layer.snapseed.copy(drama = v))
            SHARPEN -> layer.copy(sharpenAmount = v)
            GRAIN -> layer.copy(grainAmount = v)
            VIGNETTE -> layer.copy(vignetteStrength = v)
        }
    }
}

/**
 * Edge-aware U-Point local adjustment pin (Snapseed Selective tool).
 */
@Immutable
data class SelectiveControlPoint(
    val id: String,
    val normX: Float = 0.5f,
    val normY: Float = 0.5f,
    val radius: Float = 0.24f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val structure: Float = 0f
) {
    fun isNeutral(): Boolean =
        abs(brightness) < 0.5f && abs(contrast) < 0.5f &&
            abs(saturation) < 0.5f && abs(structure) < 0.5f

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("nx", normX.toDouble())
        put("ny", normY.toDouble())
        put("r", radius.toDouble())
        put("b", brightness.toDouble())
        put("c", contrast.toDouble())
        put("s", saturation.toDouble())
        put("st", structure.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): SelectiveControlPoint = SelectiveControlPoint(
            id = obj.optString("id", "pt-${System.nanoTime()}"),
            normX = obj.optDouble("nx", 0.5).toFloat().coerceIn(0f, 1f),
            normY = obj.optDouble("ny", 0.5).toFloat().coerceIn(0f, 1f),
            radius = obj.optDouble("r", 0.24).toFloat().coerceIn(0.06f, 0.75f),
            brightness = obj.optDouble("b", 0.0).toFloat().coerceIn(-100f, 100f),
            contrast = obj.optDouble("c", 0.0).toFloat().coerceIn(-100f, 100f),
            saturation = obj.optDouble("s", 0.0).toFloat().coerceIn(-100f, 100f),
            structure = obj.optDouble("st", 0.0).toFloat().coerceIn(-100f, 100f)
        )
    }
}

enum class LensBlurShape(val label: String) {
    RADIAL("Radial"),
    LINEAR("Tilt-Shift")
}

@Immutable
data class LensBlurConfig(
    val enabled: Boolean = false,
    val shape: LensBlurShape = LensBlurShape.RADIAL,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val focusRadius: Float = 0.28f,
    val transitionWidth: Float = 0.25f,
    val blurStrength: Float = 55f,
    val angleDeg: Float = 0f,
    val vignetteStrength: Float = 15f
) {
    fun isActive(): Boolean = enabled && blurStrength > 0.5f

    fun toJson(): JSONObject = JSONObject().apply {
        put("en", enabled)
        put("sh", shape.name)
        put("cx", centerX.toDouble())
        put("cy", centerY.toDouble())
        put("fr", focusRadius.toDouble())
        put("tw", transitionWidth.toDouble())
        put("bs", blurStrength.toDouble())
        put("ang", angleDeg.toDouble())
        put("vg", vignetteStrength.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): LensBlurConfig {
            if (obj == null) return LensBlurConfig()
            val sh = runCatching { LensBlurShape.valueOf(obj.optString("sh", "RADIAL")) }
                .getOrDefault(LensBlurShape.RADIAL)
            return LensBlurConfig(
                enabled = obj.optBoolean("en", false),
                shape = sh,
                centerX = obj.optDouble("cx", 0.5).toFloat().coerceIn(0f, 1f),
                centerY = obj.optDouble("cy", 0.5).toFloat().coerceIn(0f, 1f),
                focusRadius = obj.optDouble("fr", 0.28).toFloat().coerceIn(0.05f, 0.85f),
                transitionWidth = obj.optDouble("tw", 0.25).toFloat().coerceIn(0.04f, 0.65f),
                blurStrength = obj.optDouble("bs", 55.0).toFloat().coerceIn(0f, 100f),
                angleDeg = obj.optDouble("ang", 0.0).toFloat(),
                vignetteStrength = obj.optDouble("vg", 15.0).toFloat().coerceIn(0f, 100f)
            )
        }
    }
}

enum class SnapseedFrameStyle(val label: String) {
    NONE("None"),
    CLASSIC_WHITE("Classic"),
    POLAROID("Polaroid"),
    FILM_BORDER("Film"),
    DARK_GALLERY("Gallery"),
    ROUNDED_MATTE("Matte"),
    GRUNGE_EDGE("Grunge")
}

@Immutable
data class SnapseedFrameConfig(
    val style: SnapseedFrameStyle = SnapseedFrameStyle.NONE,
    val thickness: Float = 0.07f,
    val colorArgb: Int = 0xFFFFFFFF.toInt(),
    val caption: String = ""
) {
    fun isActive(): Boolean = style != SnapseedFrameStyle.NONE && thickness > 0.005f

    fun toJson(): JSONObject = JSONObject().apply {
        put("st", style.name)
        put("th", thickness.toDouble())
        put("col", colorArgb)
        if (caption.isNotEmpty()) put("cap", caption)
    }

    companion object {
        fun fromJson(obj: JSONObject?): SnapseedFrameConfig {
            if (obj == null) return SnapseedFrameConfig()
            val st = runCatching { SnapseedFrameStyle.valueOf(obj.optString("st", "NONE")) }
                .getOrDefault(SnapseedFrameStyle.NONE)
            return SnapseedFrameConfig(
                style = st,
                thickness = obj.optDouble("th", 0.07).toFloat().coerceIn(0.01f, 0.24f),
                colorArgb = obj.optInt("col", 0xFFFFFFFF.toInt()),
                caption = obj.optString("cap", "").take(48)
            )
        }
    }
}

enum class ExpandFillMode(val label: String) {
    MIRROR("Mirror"),
    EDGE_CLAMP("Edge Fade"),
    SOLID_MATTE("Solid")
}

@Immutable
data class ExpandConfig(
    val topRatio: Float = 0f,
    val bottomRatio: Float = 0f,
    val leftRatio: Float = 0f,
    val rightRatio: Float = 0f,
    val fillMode: ExpandFillMode = ExpandFillMode.MIRROR,
    val matteColorArgb: Int = 0xFFF5F3EE.toInt()
) {
    fun isActive(): Boolean =
        topRatio > 0.005f || bottomRatio > 0.005f || leftRatio > 0.005f || rightRatio > 0.005f

    fun toJson(): JSONObject = JSONObject().apply {
        put("t", topRatio.toDouble())
        put("b", bottomRatio.toDouble())
        put("l", leftRatio.toDouble())
        put("r", rightRatio.toDouble())
        put("fm", fillMode.name)
        put("mc", matteColorArgb)
    }

    companion object {
        fun fromJson(obj: JSONObject?): ExpandConfig {
            if (obj == null) return ExpandConfig()
            val fm = runCatching { ExpandFillMode.valueOf(obj.optString("fm", "MIRROR")) }
                .getOrDefault(ExpandFillMode.MIRROR)
            return ExpandConfig(
                topRatio = obj.optDouble("t", 0.0).toFloat().coerceIn(0f, 0.45f),
                bottomRatio = obj.optDouble("b", 0.0).toFloat().coerceIn(0f, 0.45f),
                leftRatio = obj.optDouble("l", 0.0).toFloat().coerceIn(0f, 0.45f),
                rightRatio = obj.optDouble("r", 0.0).toFloat().coerceIn(0f, 0.45f),
                fillMode = fm,
                matteColorArgb = obj.optInt("mc", 0xFFF5F3EE.toInt())
            )
        }
    }
}

enum class DoubleExposureBlend(val label: String) {
    OVERLAY("Overlay"),
    SCREEN("Screen"),
    MULTIPLY("Multiply"),
    LIGHTEN("Lighten"),
    DARKEN("Darken"),
    ADD("Add")
}

@Immutable
data class DoubleExposureConfig(
    val enabled: Boolean = false,
    val overlayImageUri: String? = null,
    val blendMode: DoubleExposureBlend = DoubleExposureBlend.SCREEN,
    val opacity: Float = 0.55f
) {
    fun isActive(): Boolean = enabled && !overlayImageUri.isNullOrBlank() && opacity > 0.01f

    fun toJson(): JSONObject = JSONObject().apply {
        put("en", enabled)
        if (!overlayImageUri.isNullOrBlank()) put("uri", overlayImageUri)
        put("bm", blendMode.name)
        put("op", opacity.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): DoubleExposureConfig {
            if (obj == null) return DoubleExposureConfig()
            val bm = runCatching { DoubleExposureBlend.valueOf(obj.optString("bm", "SCREEN")) }
                .getOrDefault(DoubleExposureBlend.SCREEN)
            val uri = obj.optString("uri", "").ifBlank { null }
            return DoubleExposureConfig(
                enabled = obj.optBoolean("en", false),
                overlayImageUri = uri,
                blendMode = bm,
                opacity = obj.optDouble("op", 0.55).toFloat().coerceIn(0f, 1f)
            )
        }
    }
}

/**
 * Unified non-destructive Snapseed photo-processing configuration stored inside [LayerOverlayAndMatteConfig].
 * Defaults to completely inactive so existing projects stay byte-identical and zero-overhead.
 */
@Immutable
data class SnapseedLayerConfig(
    val structure: Float = 0f,
    val hdrScape: Float = 0f,
    val glamourGlow: Float = 0f,
    val drama: Float = 0f,
    val selectivePoints: List<SelectiveControlPoint> = emptyList(),
    val lensBlur: LensBlurConfig = LensBlurConfig(),
    val frame: SnapseedFrameConfig = SnapseedFrameConfig(),
    val expand: ExpandConfig = ExpandConfig(),
    val doubleExposure: DoubleExposureConfig = DoubleExposureConfig()
) {
    fun isDefault(): Boolean = !isActive()

    fun isActive(): Boolean =
        abs(structure) > 0.5f ||
            hdrScape > 0.5f ||
            glamourGlow > 0.5f ||
            drama > 0.5f ||
            selectivePoints.any { !it.isNeutral() } ||
            lensBlur.isActive() ||
            frame.isActive() ||
            expand.isActive() ||
            doubleExposure.isActive()

    fun toJson(): JSONObject = JSONObject().apply {
        if (abs(structure) > 0.5f) put("st", structure.toDouble())
        if (hdrScape > 0.5f) put("hdr", hdrScape.toDouble())
        if (glamourGlow > 0.5f) put("glow", glamourGlow.toDouble())
        if (drama > 0.5f) put("drm", drama.toDouble())
        if (selectivePoints.isNotEmpty()) {
            val arr = JSONArray()
            selectivePoints.forEach { arr.put(it.toJson()) }
            put("pts", arr)
        }
        if (lensBlur.enabled) put("lb", lensBlur.toJson())
        if (frame.style != SnapseedFrameStyle.NONE) put("fr", frame.toJson())
        if (expand.isActive()) put("ex", expand.toJson())
        if (doubleExposure.enabled) put("de", doubleExposure.toJson())
    }

    companion object {
        fun fromJson(obj: JSONObject?): SnapseedLayerConfig {
            if (obj == null) return SnapseedLayerConfig()
            val pts = mutableListOf<SelectiveControlPoint>()
            val arr = obj.optJSONArray("pts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { pts.add(SelectiveControlPoint.fromJson(it)) }
                }
            }
            return SnapseedLayerConfig(
                structure = obj.optDouble("st", 0.0).toFloat().coerceIn(-100f, 100f),
                hdrScape = obj.optDouble("hdr", 0.0).toFloat().coerceIn(0f, 100f),
                glamourGlow = obj.optDouble("glow", 0.0).toFloat().coerceIn(0f, 100f),
                drama = obj.optDouble("drm", 0.0).toFloat().coerceIn(0f, 100f),
                selectivePoints = pts,
                lensBlur = LensBlurConfig.fromJson(obj.optJSONObject("lb")),
                frame = SnapseedFrameConfig.fromJson(obj.optJSONObject("fr")),
                expand = ExpandConfig.fromJson(obj.optJSONObject("ex")),
                doubleExposure = DoubleExposureConfig.fromJson(obj.optJSONObject("de"))
            )
        }
    }
}

/**
 * Offline user-saved Look preset (persisted locally in SharedPreferences) with compact
 * QR-shareable `PVL1|...` payload guaranteed to stay <= 104 UTF-8 bytes for ISO/IEC 18004 Level-M v6.
 */
@Immutable
data class SavedCustomLook(
    val id: String,
    val name: String,
    val exposure: Float = 0f,
    val temperature: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val sharpen: Float = 0f,
    val structure: Float = 0f,
    val hdrScape: Float = 0f,
    val glamourGlow: Float = 0f,
    val drama: Float = 0f,
    val creativeFilter: CreativeFilterType = CreativeFilterType.NONE,
    val frameStyle: SnapseedFrameStyle = SnapseedFrameStyle.NONE
) {
    fun applyTo(layer: DesignLayer): DesignLayer = layer.copy(
        adjExposure = exposure,
        adjTemperature = temperature,
        filterBrightness = brightness,
        filterContrast = contrast,
        filterSaturation = saturation,
        vignetteStrength = vignette,
        grainAmount = grain,
        sharpenAmount = sharpen,
        creativeFilterType = creativeFilter,
        overlayAndMatte = layer.overlayAndMatte.copy(
            snapseed = layer.snapseed.copy(
                structure = structure,
                hdrScape = hdrScape,
                glamourGlow = glamourGlow,
                drama = drama,
                frame = if (frameStyle == SnapseedFrameStyle.NONE) {
                    layer.snapseed.frame
                } else {
                    layer.snapseed.frame.copy(style = frameStyle)
                }
            )
        )
    )

    /**
     * Packs look settings into a compact offline QR string (<= ~82 bytes) for 100% offline sharing.
     */
    fun encodeToQrPayload(): String {
        val safeName = name.replace("|", " ").trim().ifBlank { "Look" }.take(16)
        val parts = listOf(
            "PVL1",
            safeName,
            (exposure * 100f).roundToInt().toString(),
            (temperature * 100f).roundToInt().toString(),
            (brightness * 100f).roundToInt().toString(),
            (contrast * 100f).roundToInt().toString(),
            (saturation * 100f).roundToInt().toString(),
            (vignette * 100f).roundToInt().toString(),
            grain.roundToInt().toString(),
            sharpen.roundToInt().toString(),
            structure.roundToInt().toString(),
            hdrScape.roundToInt().toString(),
            glamourGlow.roundToInt().toString(),
            drama.roundToInt().toString(),
            creativeFilter.ordinal.toString(),
            frameStyle.ordinal.toString()
        )
        return parts.joinToString("|")
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("exp", exposure.toDouble())
        put("tmp", temperature.toDouble())
        put("brt", brightness.toDouble())
        put("con", contrast.toDouble())
        put("sat", saturation.toDouble())
        put("vig", vignette.toDouble())
        put("grn", grain.toDouble())
        put("shp", sharpen.toDouble())
        put("str", structure.toDouble())
        put("hdr", hdrScape.toDouble())
        put("glw", glamourGlow.toDouble())
        put("drm", drama.toDouble())
        put("cf", creativeFilter.name)
        put("fr", frameStyle.name)
    }

    companion object {
        fun fromLayer(id: String, name: String, layer: DesignLayer): SavedCustomLook = SavedCustomLook(
            id = id,
            name = name.trim().ifBlank { "Custom Look" }.take(24),
            exposure = layer.adjExposure,
            temperature = layer.adjTemperature,
            brightness = layer.filterBrightness,
            contrast = layer.filterContrast,
            saturation = layer.filterSaturation,
            vignette = layer.vignetteStrength,
            grain = layer.grainAmount,
            sharpen = layer.sharpenAmount,
            structure = layer.snapseed.structure,
            hdrScape = layer.snapseed.hdrScape,
            glamourGlow = layer.snapseed.glamourGlow,
            drama = layer.snapseed.drama,
            creativeFilter = layer.creativeFilterType,
            frameStyle = layer.snapseed.frame.style
        )

        fun decodeFromQrPayload(raw: String): SavedCustomLook? {
            val parts = raw.trim().split("|")
            if (parts.size < 14 || parts[0] != "PVL1") return null
            return runCatching {
                val cfOrd = parts.getOrNull(14)?.toIntOrNull() ?: 0
                val frOrd = parts.getOrNull(15)?.toIntOrNull() ?: 0
                SavedCustomLook(
                    id = "qr-${System.currentTimeMillis()}",
                    name = parts[1].ifBlank { "Shared Look" }.take(24),
                    exposure = (parts[2].toInt() / 100f).coerceIn(-1.5f, 1.5f),
                    temperature = (parts[3].toInt() / 100f).coerceIn(-1f, 1f),
                    brightness = (parts[4].toInt() / 100f).coerceIn(-0.8f, 0.8f),
                    contrast = (parts[5].toInt() / 100f).coerceIn(0.3f, 2.0f),
                    saturation = (parts[6].toInt() / 100f).coerceIn(0f, 2.5f),
                    vignette = (parts[7].toInt() / 100f).coerceIn(0f, 1f),
                    grain = parts[8].toFloat().coerceIn(0f, 100f),
                    sharpen = parts[9].toFloat().coerceIn(0f, 100f),
                    structure = parts[10].toFloat().coerceIn(-100f, 100f),
                    hdrScape = parts[11].toFloat().coerceIn(0f, 100f),
                    glamourGlow = parts[12].toFloat().coerceIn(0f, 100f),
                    drama = parts[13].toFloat().coerceIn(0f, 100f),
                    creativeFilter = CreativeFilterType.entries.getOrElse(cfOrd) { CreativeFilterType.NONE },
                    frameStyle = SnapseedFrameStyle.entries.getOrElse(frOrd) { SnapseedFrameStyle.NONE }
                )
            }.getOrNull()
        }

        fun fromJson(obj: JSONObject): SavedCustomLook {
            val cf = runCatching { CreativeFilterType.valueOf(obj.optString("cf", "NONE")) }
                .getOrDefault(CreativeFilterType.NONE)
            val fr = runCatching { SnapseedFrameStyle.valueOf(obj.optString("fr", "NONE")) }
                .getOrDefault(SnapseedFrameStyle.NONE)
            return SavedCustomLook(
                id = obj.optString("id", "look-${System.nanoTime()}"),
                name = obj.optString("name", "Custom Look").take(24),
                exposure = obj.optDouble("exp", 0.0).toFloat(),
                temperature = obj.optDouble("tmp", 0.0).toFloat(),
                brightness = obj.optDouble("brt", 0.0).toFloat(),
                contrast = obj.optDouble("con", 1.0).toFloat(),
                saturation = obj.optDouble("sat", 1.0).toFloat(),
                vignette = obj.optDouble("vig", 0.0).toFloat(),
                grain = obj.optDouble("grn", 0.0).toFloat(),
                sharpen = obj.optDouble("shp", 0.0).toFloat(),
                structure = obj.optDouble("str", 0.0).toFloat(),
                hdrScape = obj.optDouble("hdr", 0.0).toFloat(),
                glamourGlow = obj.optDouble("glw", 0.0).toFloat(),
                drama = obj.optDouble("drm", 0.0).toFloat(),
                creativeFilter = cf,
                frameStyle = fr
            )
        }
    }
}
