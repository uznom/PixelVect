package com.example.data.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

enum class AppearanceEntryType(val label: String) {
    FILL("Fill"),
    STROKE("Stroke")
}

/**
 * Illustrator / Affinity-style stackable Fill or Stroke entry inside a layer's non-destructive Appearance Stack.
 */
@Immutable
data class AppearanceStackEntry(
    val id: String = UUID.randomUUID().toString(),
    val type: AppearanceEntryType = AppearanceEntryType.STROKE,
    val enabled: Boolean = true,
    val color: Int = 0xFFFFFFFF.toInt(),
    val opacity: Float = 1f,
    val strokeWidth: Float = 6f,
    val dashLength: Float = 0f,
    val dashGap: Float = 0f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val blendMode: CustomBlendMode = CustomBlendMode.NORMAL
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type.name)
        put("enabled", enabled)
        put("color", color)
        put("opacity", opacity.toDouble())
        put("strokeWidth", strokeWidth.toDouble())
        if (dashLength > 0.05f) put("dashLength", dashLength.toDouble())
        if (dashGap > 0.05f) put("dashGap", dashGap.toDouble())
        if (abs(offsetX) > 0.05f) put("offsetX", offsetX.toDouble())
        if (abs(offsetY) > 0.05f) put("offsetY", offsetY.toDouble())
        if (blendMode != CustomBlendMode.NORMAL) put("blendMode", blendMode.name)
    }

    companion object {
        fun fromJson(obj: JSONObject): AppearanceStackEntry = AppearanceStackEntry(
            id = obj.optString("id", UUID.randomUUID().toString()),
            type = runCatching {
                AppearanceEntryType.valueOf(obj.optString("type", AppearanceEntryType.STROKE.name))
            }.getOrDefault(AppearanceEntryType.STROKE),
            enabled = obj.optBoolean("enabled", true),
            color = obj.optInt("color", 0xFFFFFFFF.toInt()),
            opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
            strokeWidth = obj.optDouble("strokeWidth", 6.0).toFloat().coerceIn(0.5f, 120f),
            dashLength = obj.optDouble("dashLength", 0.0).toFloat().coerceIn(0f, 120f),
            dashGap = obj.optDouble("dashGap", 0.0).toFloat().coerceIn(0f, 120f),
            offsetX = obj.optDouble("offsetX", 0.0).toFloat().coerceIn(-160f, 160f),
            offsetY = obj.optDouble("offsetY", 0.0).toFloat().coerceIn(-160f, 160f),
            blendMode = runCatching {
                CustomBlendMode.valueOf(obj.optString("blendMode", CustomBlendMode.NORMAL.name))
            }.getOrDefault(CustomBlendMode.NORMAL)
        )
    }
}

enum class LivePathEffectType(val label: String) {
    NONE("None"),
    ZIGZAG("Zig Zag"),
    ROUGHEN("Roughen"),
    OFFSET_EXPAND("Live Offset")
}

/**
 * Non-destructive vector path effect evaluated live before fills/strokes without mutating original nodes.
 */
@Immutable
data class LivePathEffectConfig(
    val type: LivePathEffectType = LivePathEffectType.NONE,
    val amplitudePx: Float = 6f,
    val segmentLengthPx: Float = 18f,
    val smoothCorners: Boolean = true,
    val offsetPx: Float = 0f
) {
    fun isActive(): Boolean = type != LivePathEffectType.NONE && (
        (type == LivePathEffectType.OFFSET_EXPAND && abs(offsetPx) >= 0.25f) ||
            (type != LivePathEffectType.OFFSET_EXPAND && amplitudePx >= 0.25f)
        )

    fun toJson(): JSONObject = JSONObject().apply {
        put("type", type.name)
        put("amplitudePx", amplitudePx.toDouble())
        put("segmentLengthPx", segmentLengthPx.toDouble())
        put("smoothCorners", smoothCorners)
        put("offsetPx", offsetPx.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): LivePathEffectConfig {
            if (obj == null) return LivePathEffectConfig()
            return LivePathEffectConfig(
                type = runCatching {
                    LivePathEffectType.valueOf(obj.optString("type", LivePathEffectType.NONE.name))
                }.getOrDefault(LivePathEffectType.NONE),
                amplitudePx = obj.optDouble("amplitudePx", 6.0).toFloat().coerceIn(0f, 48f),
                segmentLengthPx = obj.optDouble("segmentLengthPx", 18.0).toFloat().coerceIn(4f, 120f),
                smoothCorners = obj.optBoolean("smoothCorners", true),
                offsetPx = obj.optDouble("offsetPx", 0.0).toFloat().coerceIn(-48f, 48f)
            )
        }
    }
}

enum class HslColorChannel(val label: String, val centerHueDeg: Float, val swatchColor: Int) {
    RED("Red", 0f, 0xFFE53935.toInt()),
    ORANGE("Orange", 30f, 0xFFFB8C00.toInt()),
    YELLOW("Yellow", 60f, 0xFFFDD835.toInt()),
    GREEN("Green", 120f, 0xFF43A047.toInt()),
    AQUA("Aqua", 180f, 0xFF00ACC1.toInt()),
    BLUE("Blue", 240f, 0xFF1E88E5.toInt()),
    PURPLE("Purple", 280f, 0xFF8E24AA.toInt()),
    MAGENTA("Magenta", 320f, 0xFFD81B60.toInt())
}

@Immutable
data class HslChannelAdjustment(
    val hueShift: Float = 0f, // -180..180 deg
    val satShift: Float = 0f, // -100..100
    val lumShift: Float = 0f  // -100..100
) {
    fun isNeutral(): Boolean = abs(hueShift) < 0.25f && abs(satShift) < 0.25f && abs(lumShift) < 0.25f

    fun toJson(): JSONObject = JSONObject().apply {
        put("h", hueShift.toDouble())
        put("s", satShift.toDouble())
        put("l", lumShift.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): HslChannelAdjustment {
            if (obj == null) return HslChannelAdjustment()
            return HslChannelAdjustment(
                hueShift = obj.optDouble("h", 0.0).toFloat().coerceIn(-180f, 180f),
                satShift = obj.optDouble("s", 0.0).toFloat().coerceIn(-100f, 100f),
                lumShift = obj.optDouble("l", 0.0).toFloat().coerceIn(-100f, 100f)
            )
        }
    }
}

@Immutable
data class SplitToningConfig(
    val highlightHue: Float = 45f,  // 0..360 deg
    val highlightSat: Float = 0f,   // 0..100
    val shadowHue: Float = 220f,    // 0..360 deg
    val shadowSat: Float = 0f,      // 0..100
    val balance: Float = 0f         // -100..100
) {
    fun isActive(): Boolean = highlightSat >= 0.5f || shadowSat >= 0.5f

    fun toJson(): JSONObject = JSONObject().apply {
        put("hh", highlightHue.toDouble())
        put("hs", highlightSat.toDouble())
        put("sh", shadowHue.toDouble())
        put("ss", shadowSat.toDouble())
        put("bal", balance.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): SplitToningConfig {
            if (obj == null) return SplitToningConfig()
            return SplitToningConfig(
                highlightHue = obj.optDouble("hh", 45.0).toFloat().coerceIn(0f, 360f),
                highlightSat = obj.optDouble("hs", 0.0).toFloat().coerceIn(0f, 100f),
                shadowHue = obj.optDouble("sh", 220.0).toFloat().coerceIn(0f, 360f),
                shadowSat = obj.optDouble("ss", 0.0).toFloat().coerceIn(0f, 100f),
                balance = obj.optDouble("bal", 0.0).toFloat().coerceIn(-100f, 100f)
            )
        }
    }
}

/**
 * Non-destructive 8-Channel Targeted HSL + Split-Toning + Clarity Live Filter Stack config.
 */
@Immutable
data class LiveHslAndToneConfig(
    val hslChannels: List<HslChannelAdjustment> = List(8) { HslChannelAdjustment() },
    val splitToning: SplitToningConfig = SplitToningConfig(),
    val clarityAmount: Float = 0f // -100..100
) {
    fun isActive(): Boolean =
        hslChannels.any { !it.isNeutral() } || splitToning.isActive() || abs(clarityAmount) >= 0.5f

    fun normalizedChannels(): List<HslChannelAdjustment> {
        if (hslChannels.size == 8) return hslChannels
        return List(8) { idx -> hslChannels.getOrElse(idx) { HslChannelAdjustment() } }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        val arr = JSONArray()
        normalizedChannels().forEach { arr.put(it.toJson()) }
        put("hsl", arr)
        if (splitToning.isActive()) put("split", splitToning.toJson())
        if (abs(clarityAmount) >= 0.5f) put("clarity", clarityAmount.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): LiveHslAndToneConfig {
            if (obj == null) return LiveHslAndToneConfig()
            val arr = obj.optJSONArray("hsl")
            val channels = List(8) { idx ->
                if (arr != null && idx < arr.length()) {
                    HslChannelAdjustment.fromJson(arr.optJSONObject(idx))
                } else {
                    HslChannelAdjustment()
                }
            }
            return LiveHslAndToneConfig(
                hslChannels = channels,
                splitToning = SplitToningConfig.fromJson(obj.optJSONObject("split")),
                clarityAmount = obj.optDouble("clarity", 0.0).toFloat().coerceIn(-100f, 100f)
            )
        }
    }
}

/**
 * Bezier tangent-handle relationship mode for precision Pen / Direct Selection editing.
 */
enum class PathHandleMode(val label: String) {
    SMOOTH("Smooth"),
    SYMMETRIC("Symmetric"),
    CUSP("Broken / Cusp")
}
