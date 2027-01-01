package com.example.data.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

import androidx.compose.runtime.Immutable

/**
 * Per-range rich text style override (PixelLab per-word color, font, bold/italic/underline & highlight).
 * Indices [start] (inclusive) and [end] (exclusive) reference `DesignLayer.text`.
 */
@Immutable
data class TextStyleSpan(
    val start: Int,
    val end: Int,
    val color: Int? = null,
    val fontName: String? = null,
    val isBold: Boolean? = null,
    val isItalic: Boolean? = null,
    val isUnderline: Boolean? = null,
    val bgColor: Int? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("start", start)
        put("end", end)
        if (color != null) put("color", color)
        if (fontName != null) put("fontName", fontName)
        if (isBold != null) put("isBold", isBold)
        if (isItalic != null) put("isItalic", isItalic)
        if (isUnderline != null) put("isUnderline", isUnderline)
        if (bgColor != null) put("bgColor", bgColor)
    }

    companion object {
        fun fromJson(obj: JSONObject): TextStyleSpan = TextStyleSpan(
            start = obj.optInt("start", 0),
            end = obj.optInt("end", 0),
            color = if (obj.has("color") && !obj.isNull("color")) obj.getInt("color") else null,
            fontName = if (obj.has("fontName") && !obj.isNull("fontName")) obj.optString("fontName").takeIf { it.isNotEmpty() } else null,
            isBold = if (obj.has("isBold") && !obj.isNull("isBold")) obj.getBoolean("isBold") else null,
            isItalic = if (obj.has("isItalic") && !obj.isNull("isItalic")) obj.getBoolean("isItalic") else null,
            isUnderline = if (obj.has("isUnderline") && !obj.isNull("isUnderline")) obj.getBoolean("isUnderline") else null,
            bgColor = if (obj.has("bgColor") && !obj.isNull("bgColor")) obj.getInt("bgColor") else null
        )
    }
}

/**
 * Normalized control point on a Photoshop RGB Tone Curve graph (`x` input 0..1, `y` output 0..1).
 */
@Immutable
data class CurvePoint(
    val x: Float,
    val y: Float
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("x", x.coerceIn(0f, 1f).toDouble())
        put("y", y.coerceIn(0f, 1f).toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): CurvePoint = CurvePoint(
            x = obj.optDouble("x", 0.0).toFloat().coerceIn(0f, 1f),
            y = obj.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f)
        )

        fun defaultLinear(): List<CurvePoint> = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
    }
}

/**
 * Photoshop Color Balance 3-axis offset in [-100f..100f] for Shadows, Midtones, or Highlights.
 */
@Immutable
data class ColorBalanceTriple(
    val cyanRed: Float = 0f,
    val magentaGreen: Float = 0f,
    val yellowBlue: Float = 0f
) {
    fun isNeutral(): Boolean =
        kotlin.math.abs(cyanRed) < 0.25f &&
            kotlin.math.abs(magentaGreen) < 0.25f &&
            kotlin.math.abs(yellowBlue) < 0.25f

    fun toJson(): JSONObject = JSONObject().apply {
        put("cr", cyanRed.toDouble())
        put("mg", magentaGreen.toDouble())
        put("yb", yellowBlue.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): ColorBalanceTriple {
            if (obj == null) return ColorBalanceTriple()
            return ColorBalanceTriple(
                cyanRed = obj.optDouble("cr", 0.0).toFloat().coerceIn(-100f, 100f),
                magentaGreen = obj.optDouble("mg", 0.0).toFloat().coerceIn(-100f, 100f),
                yellowBlue = obj.optDouble("yb", 0.0).toFloat().coerceIn(-100f, 100f)
            )
        }
    }
}

enum class SymmetryMode(val label: String) {
    NONE("Off"),
    VERTICAL("Mirror V"),
    HORIZONTAL("Mirror H"),
    QUAD("4-Way"),
    RADIAL("Mandala")
}

enum class PerspectiveGridMode(val label: String) {
    NONE("Off"),
    ISOMETRIC_30("Isometric 30°"),
    PERSPECTIVE_1PT("1-Pt Perspective"),
    PERSPECTIVE_2PT("2-Pt Perspective")
}

enum class LassoMode(val label: String) {
    FREEHAND("Freehand"),
    POLYGONAL("Polygonal")
}

/**
 * PixelLab Pro Draw tool settings (applied live to newly drawn vector paths).
 */
@Immutable
data class ProDrawSettings(
    val brushColor: Int = 0xFF263CD9.toInt(),
    val brushSize: Float = 8f,
    val smoothing: Float = 0.55f,
    val neonGlowEnabled: Boolean = false,
    val neonGlowColor: Int = 0xFF00E5FF.toInt(),
    val neonGlowRadius: Float = 16f,
    val dashedEnabled: Boolean = false,
    val dottedEnabled: Boolean = false,
    val fillInsideEnabled: Boolean = false,
    val pressureSensitivityEnabled: Boolean = true,
    val brushNibType: BrushNibType = BrushNibType.STANDARD,
    val brushAngle: Float = 45f,
    val palmRejectionEnabled: Boolean = false,
    val symmetryMode: SymmetryMode = SymmetryMode.NONE,
    val radialAxes: Int = 6,
    val symmetryPivotX: Float = 0.5f,
    val symmetryPivotY: Float = 0.5f
)

/**
 * Illustrator Gradient Mesh vertex node in normalized (u, v) in [0..1] space.
 */
@Immutable
data class MeshControlPoint(
    val u: Float,
    val v: Float,
    val color: Int
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("u", u.coerceIn(0f, 1f).toDouble())
        put("v", v.coerceIn(0f, 1f).toDouble())
        put("color", color)
    }

    companion object {
        fun fromJson(obj: JSONObject): MeshControlPoint = MeshControlPoint(
            u = obj.optDouble("u", 0.5).toFloat().coerceIn(0f, 1f),
            v = obj.optDouble("v", 0.5).toFloat().coerceIn(0f, 1f),
            color = obj.optInt("color", 0xFF3D5AFE.toInt())
        )
    }
}

/**
 * Illustrator-style 2D Gradient Mesh (rows x cols bilinear/bicubic color lattice).
 */
@Immutable
data class MeshGradientData(
    val rows: Int = 3,
    val cols: Int = 3,
    val points: List<MeshControlPoint> = defaultPreset("Aurora")
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("rows", rows)
        put("cols", cols)
        val arr = JSONArray()
        points.forEach { arr.put(it.toJson()) }
        put("points", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject?): MeshGradientData? {
            if (obj == null) return null
            val r = obj.optInt("rows", 3).coerceIn(2, 5)
            val c = obj.optInt("cols", 3).coerceIn(2, 5)
            val arr = obj.optJSONArray("points")
            val pts = mutableListOf<MeshControlPoint>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    pts.add(MeshControlPoint.fromJson(arr.getJSONObject(i)))
                }
            }
            if (pts.size != r * c) return MeshGradientData(r, c, buildGrid(r, c, listOf(0xFF1A237E.toInt(), 0xFFE91E63.toInt(), 0xFF00E5FF.toInt(), 0xFFFFD54F.toInt())))
            return MeshGradientData(r, c, pts)
        }

        fun buildGrid(rows: Int, cols: Int, palette: List<Int>): List<MeshControlPoint> {
            val safePalette = if (palette.isEmpty()) listOf(0xFF3D5AFE.toInt(), 0xFFFF4081.toInt()) else palette
            val out = mutableListOf<MeshControlPoint>()
            for (r in 0 until rows) {
                val v = if (rows <= 1) 0.5f else r.toFloat() / (rows - 1)
                for (c in 0 until cols) {
                    val u = if (cols <= 1) 0.5f else c.toFloat() / (cols - 1)
                    val color = safePalette[(r * cols + c) % safePalette.size]
                    out.add(MeshControlPoint(u = u, v = v, color = color))
                }
            }
            return out
        }

        fun defaultPreset(name: String, rows: Int = 3, cols: Int = 3): List<MeshControlPoint> {
            val palette = when (name) {
                "Sunset" -> listOf(
                    0xFF1A103D.toInt(), 0xFF8E24AA.toInt(), 0xFFFF5252.toInt(),
                    0xFFAD1457.toInt(), 0xFFFF7043.toInt(), 0xFFFFCA28.toInt(),
                    0xFF311B92.toInt(), 0xFFFF8F00.toInt(), 0xFFFFF176.toInt()
                )
                "Cyber" -> listOf(
                    0xFF0A0E27.toInt(), 0xFF00E5FF.toInt(), 0xFF7C4DFF.toInt(),
                    0xFF2979FF.toInt(), 0xFFFF007F.toInt(), 0xFF00E676.toInt(),
                    0xFF1A237E.toInt(), 0xFFE040FB.toInt(), 0xFF18FFFF.toInt()
                )
                "Ocean" -> listOf(
                    0xFF002F6C.toInt(), 0xFF0288D1.toInt(), 0xFF26C6DA.toInt(),
                    0xFF006064.toInt(), 0xFF00BFA5.toInt(), 0xFF80DEEA.toInt(),
                    0xFF01579B.toInt(), 0xFF4DD0E1.toInt(), 0xFFE0F7FA.toInt()
                )
                else -> listOf( // Aurora
                    0xFF0F2027.toInt(), 0xFF00C9A7.toInt(), 0xFF448AFF.toInt(),
                    0xFF203A43.toInt(), 0xFF7C4DFF.toInt(), 0xFF00E5FF.toInt(),
                    0xFF2C5364.toInt(), 0xFFE040FB.toInt(), 0xFF69F0AE.toInt()
                )
            }
            return buildGrid(rows, cols, palette)
        }
    }
}

enum class ClippingMatteMode(val label: String, val badge: String) {
    ALPHA_MATTE("Alpha Matte", "ALPHA"),
    INVERTED_ALPHA_MATTE("Inverted Alpha", "INV-A"),
    LUMA_MATTE("Luma Matte", "LUMA"),
    INVERTED_LUMA_MATTE("Inverted Luma", "INV-L"),
    VECTOR_CONTOUR("Vector Path", "PATH")
}

enum class CutoutBrushMode(val label: String) {
    NONE("Off"),
    KEEP_FOREGROUND("Keep (+)"),
    REMOVE_BACKGROUND("Remove (-)")
}

enum class PatternMotif(val label: String) {
    DOTS("Dots"),
    STRIPES("Stripes"),
    DIAGONAL("Diagonal"),
    CHEVRON("Chevron"),
    WAVES("Waves"),
    STARS("Stars"),
    HEXAGONS("Hex"),
    CHECKER("Checker")
}

enum class PatternTileMode(val label: String) {
    GRID("Grid"),
    BRICK("Brick"),
    HALF_DROP("Half-Drop"),
    MIRROR("Mirror")
}

/**
 * Illustrator Seamless Pattern / Tile Fill configuration.
 */
@Immutable
data class PatternFillData(
    val motif: PatternMotif = PatternMotif.DOTS,
    val tileMode: PatternTileMode = PatternTileMode.GRID,
    val scale: Float = 1f,
    val spacing: Float = 0.25f,
    val rotation: Float = 0f,
    val foregroundColor: Int = 0xFF263CD9.toInt(),
    val backgroundColor: Int = 0xFFF3F5FF.toInt()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("motif", motif.name)
        put("tileMode", tileMode.name)
        put("scale", scale.toDouble())
        put("spacing", spacing.toDouble())
        put("rotation", rotation.toDouble())
        put("fg", foregroundColor)
        put("bg", backgroundColor)
    }

    companion object {
        fun fromJson(obj: JSONObject?): PatternFillData? {
            if (obj == null) return null
            return PatternFillData(
                motif = runCatching { PatternMotif.valueOf(obj.optString("motif", PatternMotif.DOTS.name)) }
                    .getOrDefault(PatternMotif.DOTS),
                tileMode = runCatching { PatternTileMode.valueOf(obj.optString("tileMode", PatternTileMode.GRID.name)) }
                    .getOrDefault(PatternTileMode.GRID),
                scale = obj.optDouble("scale", 1.0).toFloat().coerceIn(0.25f, 4f),
                spacing = obj.optDouble("spacing", 0.25).toFloat().coerceIn(0f, 1.5f),
                rotation = obj.optDouble("rotation", 0.0).toFloat(),
                foregroundColor = obj.optInt("fg", 0xFF263CD9.toInt()),
                backgroundColor = obj.optInt("bg", 0xFFF3F5FF.toInt())
            )
        }
    }
}

/**
 * Direct on-canvas Illustrator Variable Width Tool stop along a path (t in 0..1, multiplier in 0.1..4.0).
 */
@Immutable
data class WidthStop(
    val t: Float,
    val multiplier: Float = 1f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("t", t.coerceIn(0f, 1f).toDouble())
        put("m", multiplier.coerceIn(0.1f, 4f).toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): WidthStop = WidthStop(
            t = obj.optDouble("t", 0.5).toFloat().coerceIn(0f, 1f),
            multiplier = obj.optDouble("m", 1.0).toFloat().coerceIn(0.1f, 4f)
        )
    }
}

enum class LiquifyMode(val label: String) {
    PUSH("Push"),
    TWIRL_CW("Twirl CW"),
    TWIRL_CCW("Twirl CCW"),
    BLOAT("Bloat"),
    PINCH("Pinch")
}

enum class RetouchToneRange(val label: String) {
    SHADOWS("Shadows"),
    MIDTONES("Midtones"),
    HIGHLIGHTS("Highlights")
}

/**
 * Photoshop Retouching & Smart Selection Tool settings (Clone Stamp, Liquify, Magic Wand, Dodge, Burn, Smudge).
 */
@Immutable
data class RetouchSettings(
    val cloneBrushSize: Float = 44f,
    val cloneHardness: Float = 0.65f,
    val cloneHealBlend: Boolean = true,
    val liquifyMode: LiquifyMode = LiquifyMode.PUSH,
    val liquifyBrushSize: Float = 68f,
    val liquifyStrength: Float = 0.55f,
    val magicWandTolerance: Float = 28f,
    val magicWandContiguous: Boolean = true,
    val magicWandFeather: Float = 2f,
    val dodgeBurnRange: RetouchToneRange = RetouchToneRange.MIDTONES,
    val dodgeBurnBrushSize: Float = 52f,
    val dodgeBurnExposure: Float = 0.35f,
    val smudgeBrushSize: Float = 48f,
    val smudgeStrength: Float = 0.55f
)

/**
 * Single artboard/page inside a multi-artboard Illustrator-style document.
 */
@Immutable
data class ArtboardPage(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Artboard 1",
    val width: Float = 800f,
    val height: Float = 1000f,
    val backgroundType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    val backgroundColor: Int = 0xFFFFFFFF.toInt(),
    val backgroundColorEnd: Int = 0xFF3D5AFE.toInt(),
    val gradientAngle: Float = 135f,
    val backgroundImageUri: String? = null,
    val horizontalGuides: List<Float> = emptyList(),
    val verticalGuides: List<Float> = emptyList(),
    val layers: List<DesignLayer> = emptyList(),
    val frameDurationMs: Int = 450
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("width", width.toDouble())
        put("height", height.toDouble())
        put("backgroundType", backgroundType.name)
        put("backgroundColor", backgroundColor)
        put("backgroundColorEnd", backgroundColorEnd)
        put("gradientAngle", gradientAngle.toDouble())
        if (backgroundImageUri != null) put("backgroundImageUri", backgroundImageUri)
        val hArr = JSONArray()
        horizontalGuides.forEach { hArr.put(it.toDouble()) }
        put("horizontalGuides", hArr)
        val vArr = JSONArray()
        verticalGuides.forEach { vArr.put(it.toDouble()) }
        put("verticalGuides", vArr)
        val lArr = JSONArray()
        layers.forEach { lArr.put(it.toJson()) }
        put("layers", lArr)
        put("frameDurationMs", frameDurationMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): ArtboardPage {
            val hGuides = mutableListOf<Float>()
            obj.optJSONArray("horizontalGuides")?.let { arr ->
                for (i in 0 until arr.length()) hGuides.add(arr.optDouble(i, 0.0).toFloat())
            }
            val vGuides = mutableListOf<Float>()
            obj.optJSONArray("verticalGuides")?.let { arr ->
                for (i in 0 until arr.length()) vGuides.add(arr.optDouble(i, 0.0).toFloat())
            }
            val parsedLayers = mutableListOf<DesignLayer>()
            obj.optJSONArray("layers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    parsedLayers.add(DesignLayer.fromJson(arr.getJSONObject(i)))
                }
            }
            val bgType = runCatching {
                ArtboardBackgroundType.valueOf(obj.optString("backgroundType", ArtboardBackgroundType.SOLID.name))
            }.getOrDefault(ArtboardBackgroundType.SOLID)
            return ArtboardPage(
                id = obj.optString("id", UUID.randomUUID().toString()).ifBlank { UUID.randomUUID().toString() },
                name = obj.optString("name", "Artboard"),
                width = obj.optDouble("width", 800.0).toFloat().coerceIn(64f, 8192f),
                height = obj.optDouble("height", 1000.0).toFloat().coerceIn(64f, 8192f),
                backgroundType = bgType,
                backgroundColor = obj.optInt("backgroundColor", 0xFFFFFFFF.toInt()),
                backgroundColorEnd = obj.optInt("backgroundColorEnd", 0xFF3D5AFE.toInt()),
                gradientAngle = obj.optDouble("gradientAngle", 135.0).toFloat(),
                backgroundImageUri = obj.optString("backgroundImageUri", "").ifEmpty { null },
                horizontalGuides = hGuides,
                verticalGuides = vGuides,
                layers = parsedLayers,
                frameDurationMs = obj.optInt("frameDurationMs", 450).coerceIn(80, 5000)
            )
        }
    }
}

/**
 * Backward-compatible Room project document envelope supporting 1 or many artboards.
 * Decodes both legacy JSONArray layersJson and v2 multi-artboard JSONObject payloads cleanly.
 */
data class DocumentEnvelope(
    val activeArtboardIndex: Int,
    val artboards: List<ArtboardPage>
) {
    companion object {
        fun encode(artboards: List<ArtboardPage>, activeIndex: Int): String {
            val safeBoards = if (artboards.isEmpty()) listOf(ArtboardPage()) else artboards
            val root = JSONObject()
            root.put("documentVersion", 2)
            root.put("activeArtboardIndex", activeIndex.coerceIn(0, safeBoards.lastIndex))
            val arr = JSONArray()
            safeBoards.forEach { arr.put(it.toJson()) }
            root.put("artboards", arr)
            return root.toString()
        }

        fun decode(
            rawJson: String,
            fallbackWidth: Float,
            fallbackHeight: Float,
            fallbackBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
            fallbackBgColor: Int = 0xFFFFFFFF.toInt(),
            fallbackBgColorEnd: Int = 0xFF3D5AFE.toInt(),
            fallbackBgAngle: Float = 135f,
            fallbackBgImageUri: String? = null,
            fallbackHGuides: List<Float> = emptyList(),
            fallbackVGuides: List<Float> = emptyList()
        ): DocumentEnvelope {
            val trimmed = rawJson.trim()
            if (trimmed.startsWith("{")) {
                return try {
                    val root = JSONObject(trimmed)
                    val arr = root.optJSONArray("artboards")
                    val boards = mutableListOf<ArtboardPage>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            boards.add(ArtboardPage.fromJson(arr.getJSONObject(i)))
                        }
                    }
                    if (boards.isEmpty()) {
                        DocumentEnvelope(
                            activeArtboardIndex = 0,
                            artboards = listOf(
                                ArtboardPage(
                                    name = "Artboard 1",
                                    width = fallbackWidth,
                                    height = fallbackHeight,
                                    backgroundType = fallbackBgType,
                                    backgroundColor = fallbackBgColor,
                                    backgroundColorEnd = fallbackBgColorEnd,
                                    gradientAngle = fallbackBgAngle,
                                    backgroundImageUri = fallbackBgImageUri,
                                    horizontalGuides = fallbackHGuides,
                                    verticalGuides = fallbackVGuides
                                )
                            )
                        )
                    } else {
                        val active = root.optInt("activeArtboardIndex", 0).coerceIn(0, boards.lastIndex)
                        DocumentEnvelope(active, boards)
                    }
                } catch (_: Exception) {
                    DocumentEnvelope(0, listOf(ArtboardPage(width = fallbackWidth, height = fallbackHeight)))
                }
            }
            // Legacy JSONArray of DesignLayer
            val legacyLayers = try {
                val arr = JSONArray(trimmed.ifEmpty { "[]" })
                List(arr.length()) { i -> DesignLayer.fromJson(arr.getJSONObject(i)) }
            } catch (_: Exception) {
                emptyList()
            }
            return DocumentEnvelope(
                activeArtboardIndex = 0,
                artboards = listOf(
                    ArtboardPage(
                        name = "Artboard 1",
                        width = fallbackWidth,
                        height = fallbackHeight,
                        backgroundType = fallbackBgType,
                        backgroundColor = fallbackBgColor,
                        backgroundColorEnd = fallbackBgColorEnd,
                        gradientAngle = fallbackBgAngle,
                        backgroundImageUri = fallbackBgImageUri,
                        horizontalGuides = fallbackHGuides,
                        verticalGuides = fallbackVGuides,
                        layers = legacyLayers
                    )
                )
            )
        }
    }
}

enum class ImageTracePreset(
    val label: String,
    val defaultColorCount: Int,
    val defaultSmoothing: Float = 0.65f,
    val defaultCornerThreshold: Float = 1.0f,
    val ignoreWhite: Boolean = true
) {
    MONOCHROME_LOGO("Monochrome Logo", 1, 0.70f, 0.90f, true),
    FLAT_3_COLOR("3-Color Poster", 3, 0.65f, 1.0f, true),
    VECTOR_6_COLOR("6-Color Art", 6, 0.60f, 0.95f, true),
    DETAILED_12_COLOR("12-Color Detailed", 12, 0.45f, 0.75f, false);

    val defaultColors: Int get() = defaultColorCount

    companion object {
        val SIX_COLORS: ImageTracePreset get() = VECTOR_6_COLOR
    }
}

enum class PerspectiveMockupPreset(val label: String) {
    FREEFORM("Freeform"),
    BILLBOARD_LEFT("Billboard Left"),
    BILLBOARD_RIGHT("Billboard Right"),
    ISOMETRIC_LEFT("Iso Left"),
    ISOMETRIC_RIGHT("Iso Right"),
    ISOMETRIC_FLOOR("Iso Floor"),
    PHONE_SCREEN("Phone Screen"),
    POSTER_TILT("Poster Wall");

    companion object {
        val NONE: PerspectiveMockupPreset get() = FREEFORM
        val BILLBOARD_TILT_LEFT: PerspectiveMockupPreset get() = BILLBOARD_LEFT
    }
}

enum class IntertwineInputMode(val label: String) {
    OFF("Off"),
    TAP_ZONE("Tap Overlap"),
    FREEHAND_LASSO("Lasso Weave")
}

/**
 * Illustrator-style Live Intertwine / Partial Overlap weave zone in artboard coordinates.
 * Within this zone (either a circle of [radius] around [centerX],[centerY] or a closed [lassoPoints] polygon),
 * the owner layer locally renders ON TOP of upper intersecting layers when [invertOrder] is true.
 */
@Immutable
data class IntertwineWeaveZone(
    val id: String = UUID.randomUUID().toString(),
    val centerX: Float = 0f,
    val centerY: Float = 0f,
    val radius: Float = 56f,
    val lassoPoints: List<Pair<Float, Float>> = emptyList(),
    val targetOverLayerId: String? = null,
    val invertOrder: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("cx", centerX.toDouble())
        put("cy", centerY.toDouble())
        put("r", radius.toDouble())
        if (targetOverLayerId != null) put("targetId", targetOverLayerId)
        put("invert", invertOrder)
        if (lassoPoints.isNotEmpty()) {
            val arr = JSONArray()
            for ((px, py) in lassoPoints) {
                arr.put(JSONObject().apply {
                    put("x", px.toDouble())
                    put("y", py.toDouble())
                })
            }
            put("lasso", arr)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): IntertwineWeaveZone {
            val pts = mutableListOf<Pair<Float, Float>>()
            val arr = obj.optJSONArray("lasso")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val p = arr.getJSONObject(i)
                    pts.add(p.optDouble("x", 0.0).toFloat() to p.optDouble("y", 0.0).toFloat())
                }
            }
            return IntertwineWeaveZone(
                id = obj.optString("id", UUID.randomUUID().toString()).ifBlank { UUID.randomUUID().toString() },
                centerX = obj.optDouble("cx", 0.0).toFloat(),
                centerY = obj.optDouble("cy", 0.0).toFloat(),
                radius = obj.optDouble("r", 56.0).toFloat().coerceIn(8f, 600f),
                lassoPoints = pts,
                targetOverLayerId = obj.optString("targetId", "").takeIf { it.isNotEmpty() },
                invertOrder = obj.optBoolean("invert", true)
            )
        }
    }
}

enum class VectorBrushMode(val label: String) {
    NONE("Off"),
    PATTERN_REPEAT("Pattern"),
    SCATTER("Scatter"),
    ART_STRETCH("Art Brush")
}

enum class VectorBrushMotif(val label: String) {
    CHAIN_LINK("Chain Link"),
    LAUREL_LEAF("Laurel Leaf"),
    NEON_TUBE("Neon Tube"),
    HALFTONE_DOTS("Halftone"),
    STITCHED_SEAM("Stitching"),
    RIBBON_BANNER("Ribbon"),
    ARROW_STREAM("Arrows"),
    SPARKLE_TRAIL("Sparkles"),
    CUSTOM_LAYER("Custom Layer"),
    PNG_STAMP("PNG Stamp")
}

/**
 * Live Puppet Warp deformation pin in normalized layer space (`originU/V` and `currentU/V` in -0.5..1.5).
 */
@Immutable
data class PuppetWarpPin(
    val id: String = UUID.randomUUID().toString(),
    val originU: Float,
    val originV: Float,
    val currentU: Float,
    val currentV: Float,
    val stiffness: Float = 1f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("ou", originU.toDouble())
        put("ov", originV.toDouble())
        put("cu", currentU.toDouble())
        put("cv", currentV.toDouble())
        put("stiff", stiffness.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): PuppetWarpPin = PuppetWarpPin(
            id = obj.optString("id", UUID.randomUUID().toString()).ifBlank { UUID.randomUUID().toString() },
            originU = obj.optDouble("ou", 0.5).toFloat().coerceIn(-0.5f, 1.5f),
            originV = obj.optDouble("ov", 0.5).toFloat().coerceIn(-0.5f, 1.5f),
            currentU = obj.optDouble("cu", 0.5).toFloat().coerceIn(-0.5f, 1.5f),
            currentV = obj.optDouble("cv", 0.5).toFloat().coerceIn(-0.5f, 1.5f),
            stiffness = obj.optDouble("stiff", 1.0).toFloat().coerceIn(0.2f, 3f)
        )

        fun defaultRig4CornersAndCenter(): List<PuppetWarpPin> = listOf(
            PuppetWarpPin(originU = 0.15f, originV = 0.15f, currentU = 0.15f, currentV = 0.15f),
            PuppetWarpPin(originU = 0.85f, originV = 0.15f, currentU = 0.85f, currentV = 0.15f),
            PuppetWarpPin(originU = 0.50f, originV = 0.50f, currentU = 0.50f, currentV = 0.50f),
            PuppetWarpPin(originU = 0.15f, originV = 0.85f, currentU = 0.15f, currentV = 0.85f),
            PuppetWarpPin(originU = 0.85f, originV = 0.85f, currentU = 0.85f, currentV = 0.85f)
        )
    }
}

enum class Pro3DGeometryMode(val label: String) {
    EXTRUDE("Extrude"),
    INFLATE_BALLOON("Balloon Inflate"),
    REVOLVE_LATHE("360° Revolve")
}

enum class Pro3DMaterialPreset(val label: String) {
    MATTE_CLAY("Matte Clay"),
    GLOSSY_PLASTIC("Glossy Plastic"),
    METALLIC_CHROME("Chrome"),
    BRUSHED_GOLD("Brushed Gold"),
    FROSTED_GLASS("Frosted Glass"),
    NEON_EMISSIVE("Neon Glow")
}

enum class Pro3DBevelStyle(val label: String) {
    NONE("Flat"),
    CLASSIC("Classic"),
    ROUND("Round"),
    CHISEL("Chisel")
}

enum class Pro3DRevolveAxisSide(val label: String) {
    LEFT("Left Edge"),
    CENTER("Center"),
    RIGHT("Right Edge")
}

/**
 * Illustrator-matched 3D camera angle presets in full -180°..+180° XYZ Euler degrees.
 */
enum class Pro3DViewPreset(
    val label: String,
    val rotX: Float,
    val rotY: Float,
    val rotZ: Float
) {
    FRONT("Front", 0f, 0f, 0f),
    ISO_TOP("Iso Top", 60f, 0f, -45f),
    ISO_LEFT("Iso Left", 35f, -35f, 0f),
    ISO_RIGHT("Iso Right", 35f, 35f, 0f),
    OFF_AXIS_LEFT("Off-Axis L", -18f, -26f, 8f),
    OFF_AXIS_RIGHT("Off-Axis R", -18f, 26f, -8f),
    BOTTOM_UP("Hero Low", -32f, 22f, 0f),
    BACK_180("Back 180°", 0f, 180f, 0f)
}

enum class LiveBooleanOperation(val label: String, val badge: String) {
    NONE("Standard Group", "GRP"),
    UNION("Unite", "UNITE"),
    SUBTRACT("Minus Front", "SUB"),
    INTERSECT("Intersect", "INT"),
    EXCLUDE("Exclude", "XOR")
}

/**
 * Illustrator Freeform Gradient arbitrary color diffusion pin in normalized layer bounds (0..1).
 */
@Immutable
data class FreeformGradientPin(
    val id: String = UUID.randomUUID().toString(),
    val u: Float,
    val v: Float,
    val colorArgb: Int,
    val spread: Float = 0.45f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("u", u.coerceIn(0f, 1f).toDouble())
        put("v", v.coerceIn(0f, 1f).toDouble())
        put("color", colorArgb)
        put("spread", spread.coerceIn(0.1f, 1.5f).toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): FreeformGradientPin = FreeformGradientPin(
            id = obj.optString("id", UUID.randomUUID().toString()).ifBlank { UUID.randomUUID().toString() },
            u = obj.optDouble("u", 0.5).toFloat().coerceIn(0f, 1f),
            v = obj.optDouble("v", 0.5).toFloat().coerceIn(0f, 1f),
            colorArgb = obj.optInt("color", 0xFF0035EA.toInt()),
            spread = obj.optDouble("spread", 0.45).toFloat().coerceIn(0.1f, 1.5f)
        )

        fun defaultQuadPins(): List<FreeformGradientPin> = listOf(
            FreeformGradientPin(u = 0.18f, v = 0.22f, colorArgb = 0xFF0035EA.toInt(), spread = 0.5f),
            FreeformGradientPin(u = 0.82f, v = 0.20f, colorArgb = 0xFF00E5FF.toInt(), spread = 0.5f),
            FreeformGradientPin(u = 0.22f, v = 0.80f, colorArgb = 0xFFFF2A85.toInt(), spread = 0.5f),
            FreeformGradientPin(u = 0.80f, v = 0.78f, colorArgb = 0xFFFFD600.toInt(), spread = 0.5f)
        )
    }
}

enum class SmartMockupTemplate(val label: String) {
    NONE("None"),
    TSHIRT_APPAREL("T-Shirt"),
    CERAMIC_MUG("Ceramic Mug"),
    STREETWEAR_HOODIE("Hoodie"),
    ALUMINUM_CAN("Soda Can"),
    PACKAGING_BOX("Product Box"),
    NEON_BRICK_WALL("Neon Wall")
}

/**
 * Photoshop Layer Style Inner FX (Inner Glow, Satin Sheen), Double Stroke Gap, Live 4-Corner Perspective Mockup,
 * Illustrator Live Intertwine weave zones, Vector Brushes, Puppet Warp pins, 3D Revolve/Inflate/Materials,
 * Live Boolean Compound Group op, Freeform Multi-Point Diffusion Gradients, and Smart Mockup Studio config.
 * Nested inside `LayerOverlayAndMatteConfig` to keep `DesignLayer`'s primary constructor well under the 255 JVM argument slot limit.
 */
@Immutable
enum class NoiseType(val label: String) {
    FILM_GRAIN("Film Grain"),
    GAUSSIAN("Gaussian"),
    RGB_COLOR("RGB Color"),
    PERLIN_ORGANIC("Organic Perlin"),
    PAPER_FIBER("Paper Fiber"),
    SPECKLE_DUST("Speckle / Dust"),
    HALFTONE_GRAIN("Halftone Stipple")
}

@Immutable
data class LayerProWarpAndStyleConfig(
    val innerGlowEnabled: Boolean = false,
    val innerGlowColor: Int = 0xFF00E5FF.toInt(),
    val innerGlowOpacity: Float = 0.75f,
    val innerGlowRadius: Float = 14f,
    val innerGlowChoke: Float = 0.25f,
    val satinEnabled: Boolean = false,
    val satinColor: Int = 0xFF1A1C2E.toInt(),
    val satinOpacity: Float = 0.45f,
    val satinAngle: Float = 19f,
    val satinDistance: Float = 16f,
    val satinBlur: Float = 14f,
    val satinInvert: Boolean = true,
    val outerStrokeGap: Float = 0f,
    val outerStrokeOpacity: Float = 1f,
    val perspectivePinModeActive: Boolean = false,
    val mockupPreset: PerspectiveMockupPreset = PerspectiveMockupPreset.FREEFORM,
    val mockupSurfaceShading: Float = 0f,
    val intertwineZones: List<IntertwineWeaveZone> = emptyList(),
    val intertwineContactShadow: Float = 0.35f,
    // 1. Illustrator Vector Brush Studio
    val vectorBrushMode: VectorBrushMode = VectorBrushMode.NONE,
    val vectorBrushMotif: VectorBrushMotif = VectorBrushMotif.CHAIN_LINK,
    val vectorBrushSourceLayerId: String? = null,
    val vectorBrushSpacing: Float = 24f,
    val vectorBrushScatterJitter: Float = 0f,
    val vectorBrushAngleJitter: Float = 0f,
    val vectorBrushScaleJitter: Float = 0f,
    val vectorBrushFollowTangent: Boolean = true,
    val vectorBrushTaperStart: Float = 0f,
    val vectorBrushTaperEnd: Float = 0f,
    val vectorBrushBaseRotation: Float = 0f,
    val vectorBrushStampPath: String? = null,
    val vectorBrushTintStamp: Boolean = true,
    val vectorBrushOpacity: Float = 1f,
    val vectorBrushPressureSize: Float = 0.65f,
    val vectorBrushPressureOpacity: Float = 0f,
    val customBrushId: String? = null,
    // 2. Live Puppet Warp Pin Rigging
    val puppetPins: List<PuppetWarpPin> = emptyList(),
    // 3. True 3D Studio Engine (Extrude & Bevel, SDF Balloon Inflate, 360° Revolve & PBR Lighting)
    val mode3DType: Pro3DGeometryMode = Pro3DGeometryMode.EXTRUDE,
    val revolveSweepDeg: Float = 360f,
    val revolveAxisOffsetPx: Float = 0f,
    val revolveAxisSide: Pro3DRevolveAxisSide = Pro3DRevolveAxisSide.LEFT,
    val inflateVolume: Float = 0.72f,
    val inflateBothSides: Boolean = true,
    val bevel3DStyle: Pro3DBevelStyle = Pro3DBevelStyle.ROUND,
    val bevel3DSize: Float = 6f,
    val perspective3DFov: Float = 0.35f,
    val light3DElevation: Float = 45f,
    val ambient3DIntensity: Float = 0.25f,
    val material3DType: Pro3DMaterialPreset = Pro3DMaterialPreset.GLOSSY_PLASTIC,
    val materialRoughness: Float = 0.25f,
    val materialMetallic: Float = 0.85f,
    // 4. Live Non-Destructive Boolean Compound Groups
    val liveBooleanOp: LiveBooleanOperation = LiveBooleanOperation.NONE,
    // 5. Freeform Multi-Point Color Diffusion Gradients
    val freeformGradientEnabled: Boolean = false,
    val freeformPins: List<FreeformGradientPin> = emptyList(),
    // 6. Legacy Mockup Fields (Live Mockups Studio removed; kept defaulted for safe legacy project load)
    val smartMockupTemplate: SmartMockupTemplate = SmartMockupTemplate.NONE,
    val smartMockupTintColor: Int = 0xFF1E2235.toInt(),
    val smartMockupBlendIntensity: Float = 0.65f,
    // 7. Custom Seamless Pattern Fill
    val customPatternEnabled: Boolean = false,
    val customPatternId: String? = null,
    val customPatternLayout: SeamlessPatternLayout = SeamlessPatternLayout.GRID,
    val customPatternTileLayersJson: String = "[]",
    val customPatternTileWidth: Float = 240f,
    val customPatternTileHeight: Float = 240f,
    val customPatternSpacingX: Float = 0f,
    val customPatternSpacingY: Float = 0f,
    val customPatternScale: Float = 1f,
    val customPatternRotation: Float = 0f,
    val customPatternBackgroundColor: Int = 0,
    val customPatternOpacity: Float = 1f,
    // 8. Stage 5 Non-Destructive Appearance Stack, Live Path Effects & 8-Channel HSL/Split-Toning
    val appearanceStack: List<AppearanceStackEntry> = emptyList(),
    val livePathEffect: LivePathEffectConfig = LivePathEffectConfig(),
    val liveHslTone: LiveHslAndToneConfig = LiveHslAndToneConfig(),
    // 9. Procedural Noise & Film Grain Type Controls
    val noiseType: NoiseType = NoiseType.FILM_GRAIN,
    val noiseScale: Float = 1f,
    val noiseMonochrome: Boolean = true
) {
    fun isDefault(): Boolean =
        !innerGlowEnabled &&
            !satinEnabled &&
            kotlin.math.abs(outerStrokeGap) < 0.01f &&
            kotlin.math.abs(outerStrokeOpacity - 1f) < 0.01f &&
            !perspectivePinModeActive &&
            mockupPreset == PerspectiveMockupPreset.FREEFORM &&
            kotlin.math.abs(mockupSurfaceShading) < 0.01f &&
            intertwineZones.isEmpty() &&
            kotlin.math.abs(intertwineContactShadow - 0.35f) < 0.01f &&
            vectorBrushMode == VectorBrushMode.NONE &&
            puppetPins.isEmpty() &&
            mode3DType == Pro3DGeometryMode.EXTRUDE &&
            material3DType == Pro3DMaterialPreset.GLOSSY_PLASTIC &&
            bevel3DStyle == Pro3DBevelStyle.ROUND &&
            kotlin.math.abs(bevel3DSize - 6f) < 0.01f &&
            kotlin.math.abs(perspective3DFov - 0.35f) < 0.01f &&
            kotlin.math.abs(light3DElevation - 45f) < 0.01f &&
            kotlin.math.abs(ambient3DIntensity - 0.25f) < 0.01f &&
            revolveAxisSide == Pro3DRevolveAxisSide.LEFT &&
            inflateBothSides &&
            liveBooleanOp == LiveBooleanOperation.NONE &&
            !freeformGradientEnabled &&
            freeformPins.isEmpty() &&
            !customPatternEnabled &&
            appearanceStack.isEmpty() &&
            !livePathEffect.isActive() &&
            !liveHslTone.isActive() &&
            noiseType == NoiseType.FILM_GRAIN &&
            kotlin.math.abs(noiseScale - 1f) < 0.01f &&
            noiseMonochrome

    fun toJson(): JSONObject = JSONObject().apply {
        if (innerGlowEnabled) {
            put("innerGlowEnabled", true)
            put("innerGlowColor", innerGlowColor)
            put("innerGlowOpacity", innerGlowOpacity.toDouble())
            put("innerGlowRadius", innerGlowRadius.toDouble())
            put("innerGlowChoke", innerGlowChoke.toDouble())
        }
        if (satinEnabled) {
            put("satinEnabled", true)
            put("satinColor", satinColor)
            put("satinOpacity", satinOpacity.toDouble())
            put("satinAngle", satinAngle.toDouble())
            put("satinDistance", satinDistance.toDouble())
            put("satinBlur", satinBlur.toDouble())
            put("satinInvert", satinInvert)
        }
        if (kotlin.math.abs(outerStrokeGap) > 0.01f) put("outerStrokeGap", outerStrokeGap.toDouble())
        if (kotlin.math.abs(outerStrokeOpacity - 1f) > 0.01f) put("outerStrokeOpacity", outerStrokeOpacity.toDouble())
        if (perspectivePinModeActive) put("perspectivePinModeActive", true)
        if (mockupPreset != PerspectiveMockupPreset.FREEFORM) put("mockupPreset", mockupPreset.name)
        if (kotlin.math.abs(mockupSurfaceShading) > 0.01f) put("mockupSurfaceShading", mockupSurfaceShading.toDouble())
        if (intertwineZones.isNotEmpty()) {
            val zArr = JSONArray()
            intertwineZones.forEach { zArr.put(it.toJson()) }
            put("intertwineZones", zArr)
        }
        if (kotlin.math.abs(intertwineContactShadow - 0.35f) > 0.01f) {
            put("intertwineContactShadow", intertwineContactShadow.toDouble())
        }
        if (vectorBrushMode != VectorBrushMode.NONE) {
            put("vectorBrushMode", vectorBrushMode.name)
            put("vectorBrushMotif", vectorBrushMotif.name)
            if (vectorBrushSourceLayerId != null) put("vectorBrushSourceLayerId", vectorBrushSourceLayerId)
            put("vectorBrushSpacing", vectorBrushSpacing.toDouble())
            put("vectorBrushScatterJitter", vectorBrushScatterJitter.toDouble())
            put("vectorBrushAngleJitter", vectorBrushAngleJitter.toDouble())
            put("vectorBrushScaleJitter", vectorBrushScaleJitter.toDouble())
            put("vectorBrushFollowTangent", vectorBrushFollowTangent)
            if (vectorBrushTaperStart > 0.005f) put("vectorBrushTaperStart", vectorBrushTaperStart.toDouble())
            if (vectorBrushTaperEnd > 0.005f) put("vectorBrushTaperEnd", vectorBrushTaperEnd.toDouble())
            if (kotlin.math.abs(vectorBrushBaseRotation) > 0.1f) put("vectorBrushBaseRotation", vectorBrushBaseRotation.toDouble())
            if (!vectorBrushStampPath.isNullOrBlank()) put("vectorBrushStampPath", vectorBrushStampPath)
            put("vectorBrushTintStamp", vectorBrushTintStamp)
            if (kotlin.math.abs(vectorBrushOpacity - 1f) > 0.01f) put("vectorBrushOpacity", vectorBrushOpacity.toDouble())
            if (kotlin.math.abs(vectorBrushPressureSize - 0.65f) > 0.01f) put("vectorBrushPressureSize", vectorBrushPressureSize.toDouble())
            if (vectorBrushPressureOpacity > 0.005f) put("vectorBrushPressureOpacity", vectorBrushPressureOpacity.toDouble())
            if (!customBrushId.isNullOrBlank()) put("customBrushId", customBrushId)
        }
        if (puppetPins.isNotEmpty()) {
            val pArr = JSONArray()
            puppetPins.forEach { pArr.put(it.toJson()) }
            put("puppetPins", pArr)
        }
        val hasCustom3D = mode3DType != Pro3DGeometryMode.EXTRUDE ||
            material3DType != Pro3DMaterialPreset.GLOSSY_PLASTIC ||
            bevel3DStyle != Pro3DBevelStyle.ROUND ||
            kotlin.math.abs(bevel3DSize - 6f) > 0.01f ||
            kotlin.math.abs(perspective3DFov - 0.35f) > 0.01f ||
            kotlin.math.abs(light3DElevation - 45f) > 0.01f ||
            kotlin.math.abs(ambient3DIntensity - 0.25f) > 0.01f ||
            revolveAxisSide != Pro3DRevolveAxisSide.LEFT ||
            !inflateBothSides ||
            kotlin.math.abs(revolveSweepDeg - 360f) > 0.1f ||
            kotlin.math.abs(inflateVolume - 0.72f) > 0.01f ||
            kotlin.math.abs(materialRoughness - 0.25f) > 0.01f ||
            kotlin.math.abs(materialMetallic - 0.85f) > 0.01f
        if (hasCustom3D) {
            put("mode3DType", mode3DType.name)
            put("revolveSweepDeg", revolveSweepDeg.toDouble())
            put("revolveAxisOffsetPx", revolveAxisOffsetPx.toDouble())
            put("revolveAxisSide", revolveAxisSide.name)
            put("inflateVolume", inflateVolume.toDouble())
            put("inflateBothSides", inflateBothSides)
            put("bevel3DStyle", bevel3DStyle.name)
            put("bevel3DSize", bevel3DSize.toDouble())
            put("perspective3DFov", perspective3DFov.toDouble())
            put("light3DElevation", light3DElevation.toDouble())
            put("ambient3DIntensity", ambient3DIntensity.toDouble())
            put("material3DType", material3DType.name)
            put("materialRoughness", materialRoughness.toDouble())
            put("materialMetallic", materialMetallic.toDouble())
        }
        if (liveBooleanOp != LiveBooleanOperation.NONE) {
            put("liveBooleanOp", liveBooleanOp.name)
        }
        if (freeformGradientEnabled || freeformPins.isNotEmpty()) {
            put("freeformGradientEnabled", freeformGradientEnabled)
            val fArr = JSONArray()
            freeformPins.forEach { fArr.put(it.toJson()) }
            put("freeformPins", fArr)
        }
        if (customPatternEnabled) {
            put("customPatternEnabled", true)
            if (!customPatternId.isNullOrBlank()) put("customPatternId", customPatternId)
            put("customPatternLayout", customPatternLayout.name)
            put("customPatternTileLayersJson", customPatternTileLayersJson)
            put("customPatternTileWidth", customPatternTileWidth.toDouble())
            put("customPatternTileHeight", customPatternTileHeight.toDouble())
            put("customPatternSpacingX", customPatternSpacingX.toDouble())
            put("customPatternSpacingY", customPatternSpacingY.toDouble())
            put("customPatternScale", customPatternScale.toDouble())
            put("customPatternRotation", customPatternRotation.toDouble())
            put("customPatternBackgroundColor", customPatternBackgroundColor)
            put("customPatternOpacity", customPatternOpacity.toDouble())
        }
        if (appearanceStack.isNotEmpty()) {
            val aArr = JSONArray()
            appearanceStack.forEach { aArr.put(it.toJson()) }
            put("appearanceStack", aArr)
        }
        if (livePathEffect.isActive()) {
            put("livePathEffect", livePathEffect.toJson())
        }
        if (liveHslTone.isActive()) {
            put("liveHslTone", liveHslTone.toJson())
        }
        if (noiseType != NoiseType.FILM_GRAIN || kotlin.math.abs(noiseScale - 1f) > 0.01f || !noiseMonochrome) {
            put("noiseType", noiseType.name)
            put("noiseScale", noiseScale.toDouble())
            put("noiseMonochrome", noiseMonochrome)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject?): LayerProWarpAndStyleConfig {
            if (obj == null) return LayerProWarpAndStyleConfig()
            val zones = mutableListOf<IntertwineWeaveZone>()
            obj.optJSONArray("intertwineZones")?.let { zArr ->
                for (i in 0 until zArr.length()) {
                    zones.add(IntertwineWeaveZone.fromJson(zArr.getJSONObject(i)))
                }
            }
            val parsedPuppetPins = mutableListOf<PuppetWarpPin>()
            obj.optJSONArray("puppetPins")?.let { pArr ->
                for (i in 0 until pArr.length()) {
                    parsedPuppetPins.add(PuppetWarpPin.fromJson(pArr.getJSONObject(i)))
                }
            }
            val parsedFreeformPins = mutableListOf<FreeformGradientPin>()
            obj.optJSONArray("freeformPins")?.let { fArr ->
                for (i in 0 until fArr.length()) {
                    parsedFreeformPins.add(FreeformGradientPin.fromJson(fArr.getJSONObject(i)))
                }
            }
            val parsedAppearance = mutableListOf<AppearanceStackEntry>()
            obj.optJSONArray("appearanceStack")?.let { aArr ->
                for (i in 0 until aArr.length()) {
                    parsedAppearance.add(AppearanceStackEntry.fromJson(aArr.getJSONObject(i)))
                }
            }
            return LayerProWarpAndStyleConfig(
                innerGlowEnabled = obj.optBoolean("innerGlowEnabled", false),
                innerGlowColor = obj.optInt("innerGlowColor", 0xFF00E5FF.toInt()),
                innerGlowOpacity = obj.optDouble("innerGlowOpacity", 0.75).toFloat().coerceIn(0f, 1f),
                innerGlowRadius = obj.optDouble("innerGlowRadius", 14.0).toFloat().coerceIn(1f, 60f),
                innerGlowChoke = obj.optDouble("innerGlowChoke", 0.25).toFloat().coerceIn(0f, 0.9f),
                satinEnabled = obj.optBoolean("satinEnabled", false),
                satinColor = obj.optInt("satinColor", 0xFF1A1C2E.toInt()),
                satinOpacity = obj.optDouble("satinOpacity", 0.45).toFloat().coerceIn(0f, 1f),
                satinAngle = obj.optDouble("satinAngle", 19.0).toFloat().coerceIn(-180f, 180f),
                satinDistance = obj.optDouble("satinDistance", 16.0).toFloat().coerceIn(1f, 80f),
                satinBlur = obj.optDouble("satinBlur", 14.0).toFloat().coerceIn(1f, 50f),
                satinInvert = obj.optBoolean("satinInvert", true),
                outerStrokeGap = obj.optDouble("outerStrokeGap", 0.0).toFloat().coerceIn(0f, 32f),
                outerStrokeOpacity = obj.optDouble("outerStrokeOpacity", 1.0).toFloat().coerceIn(0.05f, 1f),
                perspectivePinModeActive = obj.optBoolean("perspectivePinModeActive", false),
                mockupPreset = runCatching {
                    PerspectiveMockupPreset.valueOf(obj.optString("mockupPreset", PerspectiveMockupPreset.FREEFORM.name))
                }.getOrDefault(PerspectiveMockupPreset.FREEFORM),
                mockupSurfaceShading = obj.optDouble("mockupSurfaceShading", 0.0).toFloat().coerceIn(0f, 1f),
                intertwineZones = zones,
                intertwineContactShadow = obj.optDouble("intertwineContactShadow", 0.35).toFloat().coerceIn(0f, 1f),
                vectorBrushMode = runCatching {
                    VectorBrushMode.valueOf(obj.optString("vectorBrushMode", VectorBrushMode.NONE.name))
                }.getOrDefault(VectorBrushMode.NONE),
                vectorBrushMotif = runCatching {
                    VectorBrushMotif.valueOf(obj.optString("vectorBrushMotif", VectorBrushMotif.CHAIN_LINK.name))
                }.getOrDefault(VectorBrushMotif.CHAIN_LINK),
                vectorBrushSourceLayerId = obj.optString("vectorBrushSourceLayerId", "").takeIf { it.isNotEmpty() },
                vectorBrushSpacing = obj.optDouble("vectorBrushSpacing", 24.0).toFloat().coerceIn(6f, 120f),
                vectorBrushScatterJitter = obj.optDouble("vectorBrushScatterJitter", 0.0).toFloat().coerceIn(0f, 80f),
                vectorBrushAngleJitter = obj.optDouble("vectorBrushAngleJitter", 0.0).toFloat().coerceIn(0f, 180f),
                vectorBrushScaleJitter = obj.optDouble("vectorBrushScaleJitter", 0.0).toFloat().coerceIn(0f, 0.85f),
                vectorBrushFollowTangent = obj.optBoolean("vectorBrushFollowTangent", true),
                vectorBrushTaperStart = obj.optDouble("vectorBrushTaperStart", 0.0).toFloat().coerceIn(0f, 1f),
                vectorBrushTaperEnd = obj.optDouble("vectorBrushTaperEnd", 0.0).toFloat().coerceIn(0f, 1f),
                vectorBrushBaseRotation = obj.optDouble("vectorBrushBaseRotation", 0.0).toFloat().coerceIn(0f, 360f),
                vectorBrushStampPath = obj.optString("vectorBrushStampPath", "").takeIf { it.isNotEmpty() },
                vectorBrushTintStamp = obj.optBoolean("vectorBrushTintStamp", true),
                vectorBrushOpacity = obj.optDouble("vectorBrushOpacity", 1.0).toFloat().coerceIn(0.1f, 1f),
                vectorBrushPressureSize = obj.optDouble("vectorBrushPressureSize", 0.65).toFloat().coerceIn(0f, 1f),
                vectorBrushPressureOpacity = obj.optDouble("vectorBrushPressureOpacity", 0.0).toFloat().coerceIn(0f, 1f),
                customBrushId = obj.optString("customBrushId", "").takeIf { it.isNotEmpty() },
                puppetPins = parsedPuppetPins,
                mode3DType = runCatching {
                    Pro3DGeometryMode.valueOf(obj.optString("mode3DType", Pro3DGeometryMode.EXTRUDE.name))
                }.getOrDefault(Pro3DGeometryMode.EXTRUDE),
                revolveSweepDeg = obj.optDouble("revolveSweepDeg", 360.0).toFloat().coerceIn(30f, 360f),
                revolveAxisOffsetPx = obj.optDouble("revolveAxisOffsetPx", 0.0).toFloat().coerceIn(-160f, 160f),
                revolveAxisSide = runCatching {
                    Pro3DRevolveAxisSide.valueOf(obj.optString("revolveAxisSide", Pro3DRevolveAxisSide.LEFT.name))
                }.getOrDefault(Pro3DRevolveAxisSide.LEFT),
                inflateVolume = obj.optDouble("inflateVolume", 0.72).toFloat().coerceIn(0.1f, 2.5f),
                inflateBothSides = obj.optBoolean("inflateBothSides", true),
                bevel3DStyle = runCatching {
                    Pro3DBevelStyle.valueOf(obj.optString("bevel3DStyle", Pro3DBevelStyle.ROUND.name))
                }.getOrDefault(Pro3DBevelStyle.ROUND),
                bevel3DSize = obj.optDouble("bevel3DSize", 6.0).toFloat().coerceIn(0f, 24f),
                perspective3DFov = obj.optDouble("perspective3DFov", 0.35).toFloat().coerceIn(0f, 1f),
                light3DElevation = obj.optDouble("light3DElevation", 45.0).toFloat().coerceIn(5f, 85f),
                ambient3DIntensity = obj.optDouble("ambient3DIntensity", 0.25).toFloat().coerceIn(0.05f, 0.75f),
                material3DType = runCatching {
                    Pro3DMaterialPreset.valueOf(obj.optString("material3DType", Pro3DMaterialPreset.GLOSSY_PLASTIC.name))
                }.getOrDefault(Pro3DMaterialPreset.GLOSSY_PLASTIC),
                materialRoughness = obj.optDouble("materialRoughness", 0.25).toFloat().coerceIn(0f, 1f),
                materialMetallic = obj.optDouble("materialMetallic", 0.85).toFloat().coerceIn(0f, 1f),
                liveBooleanOp = runCatching {
                    LiveBooleanOperation.valueOf(obj.optString("liveBooleanOp", LiveBooleanOperation.NONE.name))
                }.getOrDefault(LiveBooleanOperation.NONE),
                freeformGradientEnabled = obj.optBoolean("freeformGradientEnabled", false),
                freeformPins = parsedFreeformPins,
                smartMockupTemplate = SmartMockupTemplate.NONE,
                customPatternEnabled = obj.optBoolean("customPatternEnabled", false),
                customPatternId = obj.optString("customPatternId", "").takeIf { it.isNotEmpty() },
                customPatternLayout = runCatching {
                    SeamlessPatternLayout.valueOf(obj.optString("customPatternLayout", SeamlessPatternLayout.GRID.name))
                }.getOrDefault(SeamlessPatternLayout.GRID),
                customPatternTileLayersJson = obj.optString("customPatternTileLayersJson", "[]"),
                customPatternTileWidth = obj.optDouble("customPatternTileWidth", 240.0).toFloat().coerceIn(64f, 640f),
                customPatternTileHeight = obj.optDouble("customPatternTileHeight", 240.0).toFloat().coerceIn(64f, 640f),
                customPatternSpacingX = obj.optDouble("customPatternSpacingX", 0.0).toFloat().coerceIn(0f, 160f),
                customPatternSpacingY = obj.optDouble("customPatternSpacingY", 0.0).toFloat().coerceIn(0f, 160f),
                customPatternScale = obj.optDouble("customPatternScale", 1.0).toFloat().coerceIn(0.25f, 3.5f),
                customPatternRotation = obj.optDouble("customPatternRotation", 0.0).toFloat().coerceIn(-180f, 180f),
                customPatternBackgroundColor = obj.optInt("customPatternBackgroundColor", 0),
                customPatternOpacity = obj.optDouble("customPatternOpacity", 1.0).toFloat().coerceIn(0.05f, 1f),
                appearanceStack = parsedAppearance,
                livePathEffect = LivePathEffectConfig.fromJson(obj.optJSONObject("livePathEffect")),
                liveHslTone = LiveHslAndToneConfig.fromJson(obj.optJSONObject("liveHslTone")),
                noiseType = runCatching {
                    NoiseType.valueOf(obj.optString("noiseType", NoiseType.FILM_GRAIN.name))
                }.getOrDefault(NoiseType.FILM_GRAIN),
                noiseScale = obj.optDouble("noiseScale", 1.0).toFloat().coerceIn(0.25f, 4f),
                noiseMonochrome = obj.optBoolean("noiseMonochrome", true)
            )
        }
    }
}


