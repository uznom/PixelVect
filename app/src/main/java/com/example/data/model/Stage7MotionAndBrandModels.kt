package com.example.data.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Animatable layer properties supported by the Stage 7 Keyframe Motion Timeline.
 */
enum class MotionProperty(val label: String, val unit: String) {
    POS_X("Position X", "px"),
    POS_Y("Position Y", "px"),
    SCALE("Scale", "×"),
    ROTATION("Rotation", "°"),
    OPACITY("Opacity", "%")
}

/**
 * Cubic-bezier easing presets for smooth motion interpolation.
 */
enum class MotionEasing(
    val label: String,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float
) {
    LINEAR("Linear", 0f, 0f, 1f, 1f),
    EASE_IN("Ease In", 0.42f, 0f, 1f, 1f),
    EASE_OUT("Ease Out", 0f, 0f, 0.58f, 1f),
    EASE_IN_OUT("Ease In-Out", 0.42f, 0f, 0.58f, 1f),
    OVERSHOOT("Spring Pop", 0.34f, 1.56f, 0.64f, 1f)
}

@Immutable
data class MotionKeyframe(
    val timeMs: Int,
    val value: Float,
    val easing: MotionEasing = MotionEasing.EASE_IN_OUT
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("t", timeMs)
        put("v", value.toDouble())
        put("e", easing.name)
    }

    companion object {
        fun fromJson(obj: JSONObject): MotionKeyframe = MotionKeyframe(
            timeMs = obj.optInt("t", 0).coerceAtLeast(0),
            value = obj.optDouble("v", 0.0).toFloat(),
            easing = runCatching {
                MotionEasing.valueOf(obj.optString("e", MotionEasing.EASE_IN_OUT.name))
            }.getOrDefault(MotionEasing.EASE_IN_OUT)
        )
    }
}

@Immutable
data class LayerMotionTrack(
    val layerId: String,
    val property: MotionProperty,
    val keyframes: List<MotionKeyframe> = emptyList()
) {
    fun sortedKeyframes(): List<MotionKeyframe> = keyframes.sortedBy { it.timeMs }

    fun toJson(): JSONObject = JSONObject().apply {
        put("layerId", layerId)
        put("prop", property.name)
        val arr = JSONArray()
        sortedKeyframes().forEach { arr.put(it.toJson()) }
        put("keys", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): LayerMotionTrack {
            val arr = obj.optJSONArray("keys")
            val keys = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { add(MotionKeyframe.fromJson(it)) }
                    }
                }
            }
            return LayerMotionTrack(
                layerId = obj.optString("layerId", ""),
                property = runCatching {
                    MotionProperty.valueOf(obj.optString("prop", MotionProperty.POS_X.name))
                }.getOrDefault(MotionProperty.POS_X),
                keyframes = keys
            )
        }
    }
}

@Immutable
data class ArtboardMotionTimeline(
    val durationMs: Int = 2000,
    val fps: Int = 15,
    val loop: Boolean = true,
    val tracks: List<LayerMotionTrack> = emptyList()
) {
    val hasKeyframes: Boolean
        get() = tracks.any { it.keyframes.isNotEmpty() }

    fun toJson(): JSONObject = JSONObject().apply {
        put("durationMs", durationMs)
        put("fps", fps)
        put("loop", loop)
        val arr = JSONArray()
        tracks.forEach { arr.put(it.toJson()) }
        put("tracks", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject?): ArtboardMotionTimeline {
            if (obj == null) return ArtboardMotionTimeline()
            val arr = obj.optJSONArray("tracks")
            val list = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { add(LayerMotionTrack.fromJson(it)) }
                    }
                }
            }
            return ArtboardMotionTimeline(
                durationMs = obj.optInt("durationMs", 2000).coerceIn(500, 10000),
                fps = obj.optInt("fps", 15).coerceIn(6, 30),
                loop = obj.optBoolean("loop", true),
                tracks = list
            )
        }
    }
}

/**
 * Pure deterministic cubic-bezier motion timeline evaluator for live scrubbing and animation export.
 */
object MotionTimelineEngine {

    /**
     * Evaluates a 1D CSS/After-Effects cubic-bezier easing curve `(0,0)-(x1,y1)-(x2,y2)-(1,1)` at normalized `x`.
     */
    fun evaluateCubicBezier(x: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val cx = x.coerceIn(0f, 1f)
        if (cx <= 0f) return 0f
        if (cx >= 1f) return 1f
        if (abs(x1 - y1) < 1e-4f && abs(x2 - y2) < 1e-4f) return cx

        // Newton-Raphson solve for parameter u where BezierX(u) == cx
        var u = cx
        for (iter in 0 until 8) {
            val inv = 1f - u
            val bx = 3f * inv * inv * u * x1 + 3f * inv * u * u * x2 + u * u * u
            val dbx = 3f * inv * inv * x1 + 6f * inv * u * (x2 - x1) + 3f * u * u * (1f - x2)
            val err = bx - cx
            if (abs(err) < 1e-4f) break
            if (abs(dbx) > 1e-5f) {
                u = (u - err / dbx).coerceIn(0f, 1f)
            } else {
                break
            }
        }
        val inv = 1f - u
        return 3f * inv * inv * u * y1 + 3f * inv * u * u * y2 + u * u * u
    }

    private fun isSortedByTime(keys: List<MotionKeyframe>): Boolean {
        for (i in 0 until keys.lastIndex) {
            if (keys[i].timeMs > keys[i + 1].timeMs) return false
        }
        return true
    }

    fun evaluateTrackAt(track: LayerMotionTrack, timeMs: Int): Float? {
        val raw = track.keyframes
        if (raw.isEmpty()) return null
        val keys = if (raw.size <= 1 || isSortedByTime(raw)) raw else raw.sortedBy { it.timeMs }
        if (keys.size == 1 || timeMs <= keys.first().timeMs) return keys.first().value
        if (timeMs >= keys.last().timeMs) return keys.last().value

        for (i in 0 until keys.lastIndex) {
            val k0 = keys[i]
            val k1 = keys[i + 1]
            if (timeMs in k0.timeMs..k1.timeMs) {
                val span = (k1.timeMs - k0.timeMs).coerceAtLeast(1)
                val rawT = ((timeMs - k0.timeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
                val e = k1.easing
                val easedT = evaluateCubicBezier(rawT, e.x1, e.y1, e.x2, e.y2)
                return k0.value + (k1.value - k0.value) * easedT
            }
        }
        return keys.last().value
    }

    /**
     * Evaluates all tracks in [timeline] at [timeMs] and returns a new layer list with
     * animated transforms & opacity applied non-destructively.
     */
    fun evaluateLayersAtTime(
        baseLayers: List<DesignLayer>,
        timeline: ArtboardMotionTimeline,
        timeMs: Int
    ): List<DesignLayer> {
        if (!timeline.hasKeyframes) return baseLayers
        val clampedTime = timeMs.coerceIn(0, timeline.durationMs.coerceAtLeast(1))
        val byLayer = timeline.tracks.groupBy { it.layerId }
        return baseLayers.map { layer ->
            val layerTracks = byLayer[layer.id] ?: return@map layer
            var cur = layer
            for (track in layerTracks) {
                val v = evaluateTrackAt(track, clampedTime) ?: continue
                cur = when (track.property) {
                    MotionProperty.POS_X -> cur.copy(x = v)
                    MotionProperty.POS_Y -> cur.copy(y = v)
                    MotionProperty.SCALE -> cur.copy(
                        scaleX = v.coerceIn(0.05f, 8f),
                        scaleY = v.coerceIn(0.05f, 8f)
                    )
                    MotionProperty.ROTATION -> cur.copy(rotation = v)
                    MotionProperty.OPACITY -> cur.copy(opacity = v.coerceIn(0f, 1f))
                }
            }
            cur
        }
    }

    fun readPropertyValue(layer: DesignLayer, property: MotionProperty): Float = when (property) {
        MotionProperty.POS_X -> layer.x
        MotionProperty.POS_Y -> layer.y
        MotionProperty.SCALE -> layer.scaleX
        MotionProperty.ROTATION -> layer.rotation
        MotionProperty.OPACITY -> layer.opacity
    }

    fun upsertKeyframe(
        timeline: ArtboardMotionTimeline,
        layer: DesignLayer,
        property: MotionProperty,
        timeMs: Int,
        easing: MotionEasing = MotionEasing.EASE_IN_OUT
    ): ArtboardMotionTimeline {
        val value = readPropertyValue(layer, property)
        val clampedMs = timeMs.coerceIn(0, timeline.durationMs)
        val existingIdx = timeline.tracks.indexOfFirst { it.layerId == layer.id && it.property == property }
        val mutableTracks = timeline.tracks.toMutableList()
        if (existingIdx >= 0) {
            val track = mutableTracks[existingIdx]
            val filtered = track.keyframes.filterNot { abs(it.timeMs - clampedMs) <= 25 }
            mutableTracks[existingIdx] = track.copy(
                keyframes = (filtered + MotionKeyframe(clampedMs, value, easing)).sortedBy { it.timeMs }
            )
        } else {
            mutableTracks.add(
                LayerMotionTrack(
                    layerId = layer.id,
                    property = property,
                    keyframes = listOf(MotionKeyframe(clampedMs, value, easing))
                )
            )
        }
        return timeline.copy(tracks = mutableTracks)
    }

    fun sampleFrameTimestamps(timeline: ArtboardMotionTimeline): List<Int> {
        val dur = timeline.durationMs.coerceIn(500, 10000)
        val fps = timeline.fps.coerceIn(6, 30)
        val totalFrames = ((dur / 1000f) * fps).roundToInt().coerceIn(4, 90)
        return List(totalFrames) { idx ->
            if (totalFrames <= 1) 0 else ((idx.toFloat() / (totalFrames - 1).toFloat()) * dur).roundToInt()
        }
    }
}

/**
 * Stage 7 Offline Studio Brand Kit (curated colors + typography + identity tagline)
 * persisted locally in preferences and exportable inside self-contained `.pvect` archives.
 */
@Immutable
data class StudioBrandKit(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val colors: List<Int>,
    val fontNames: List<String> = listOf("Roboto", "Montserrat"),
    val tagline: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("tagline", tagline)
        put("updatedAtMs", updatedAtMs)
        val cArr = JSONArray()
        colors.forEach { cArr.put(it) }
        put("colors", cArr)
        val fArr = JSONArray()
        fontNames.forEach { fArr.put(it) }
        put("fonts", fArr)
    }

    companion object {
        fun fromJson(obj: JSONObject): StudioBrandKit {
            val cArr = obj.optJSONArray("colors")
            val colors = buildList {
                if (cArr != null) {
                    for (i in 0 until cArr.length()) add(cArr.optInt(i))
                }
            }
            val fArr = obj.optJSONArray("fonts")
            val fonts = buildList {
                if (fArr != null) {
                    for (i in 0 until fArr.length()) {
                        val s = fArr.optString(i, "")
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            return StudioBrandKit(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Brand Kit"),
                colors = colors.ifEmpty { listOf(0xFF263CD9.toInt(), 0xFF00ACC1.toInt(), 0xFF141824.toInt()) },
                fontNames = fonts.ifEmpty { listOf("Roboto") },
                tagline = obj.optString("tagline", ""),
                updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
            )
        }

        fun encodeList(kits: List<StudioBrandKit>): String {
            val arr = JSONArray()
            kits.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeList(raw: String?): List<StudioBrandKit> {
            if (raw.isNullOrBlank()) return builtInStarterKits()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { add(fromJson(it)) }
                    }
                }.ifEmpty { builtInStarterKits() }
            }.getOrElse { builtInStarterKits() }
        }

        fun extractFromProject(projectName: String, layers: List<DesignLayer>): StudioBrandKit {
            val colors = linkedSetOf<Int>()
            val fonts = linkedSetOf<String>()
            for (l in layers) {
                if (l.fillEnabled) colors.add(l.fillColor)
                if (l.strokeWidth > 0.5f) colors.add(l.strokeColor)
                if (l.type == LayerType.TEXT && l.fontName.isNotBlank()) fonts.add(l.fontName)
            }
            return StudioBrandKit(
                name = "${projectName.ifBlank { "Studio" }} Brand Kit",
                colors = colors.take(8).ifEmpty { listOf(0xFF263CD9.toInt(), 0xFF00BFA5.toInt(), 0xFFFFFFFF.toInt()) },
                fontNames = fonts.take(4).ifEmpty { listOf("Roboto") },
                tagline = "Extracted from ${layers.size} layers"
            )
        }

        fun builtInStarterKits(): List<StudioBrandKit> = listOf(
            StudioBrandKit(
                id = "kit_editorial_indigo",
                name = "Editorial Indigo",
                colors = listOf(0xFF1E2A78.toInt(), 0xFF4F6AF5.toInt(), 0xFFFFB703.toInt(), 0xFFF4F6FB.toInt(), 0xFF121521.toInt()),
                fontNames = listOf("Space Grotesk", "Inter"),
                tagline = "High-contrast poster & UI palette"
            ),
            StudioBrandKit(
                id = "kit_warm_craft",
                name = "Warm Print Craft",
                colors = listOf(0xFFD1495B.toInt(), 0xFFEDAE49.toInt(), 0xFF00798C.toInt(), 0xFFFAF3E0.toInt(), 0xFF231F20.toInt()),
                fontNames = listOf("Playfair Display", "DM Sans"),
                tagline = "CMYK-safe coated editorial tones"
            )
        )
    }
}
