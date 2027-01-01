package com.example.data.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

enum class LayerType {
    TEXT, RECTANGLE, CIRCLE, TRIANGLE, POLYGON, STAR,
    COG, CLOUD, DONUT, ARROW, HEART, CALLOUT, CROSS, SHIELD,
    PATH, IMAGE, GROUP, ISOMETRIC_CUBE, ADJUSTMENT
}

enum class FillType { SOLID, LINEAR_GRADIENT, RADIAL_GRADIENT, SWEEP_GRADIENT, TEXTURE, MESH_GRADIENT, PATTERN }

enum class CustomBlendMode {
    NORMAL, MULTIPLY, SCREEN, OVERLAY, DARKEN, LIGHTEN, DIFFERENCE,
    COLOR_DODGE, COLOR_BURN, HARD_LIGHT, SOFT_LIGHT, EXCLUSION,
    HUE, SATURATION, COLOR, LUMINOSITY
}

enum class TextAlignment { LEFT, CENTER, RIGHT }

enum class CornerStyle { NONE, ROUNDED, STRAIGHT, CONCAVE, CUTOUT }

enum class WarpType { NONE, WAVE, ARCH, BULGE, SHEAR, TAPER, TWIST, LIQUIFY }

enum class ExtrusionMode { OBLIQUE, PERSPECTIVE }

enum class ArtboardBackgroundType { SOLID, GRADIENT, IMAGE, TRANSPARENT }

enum class StrokeCapStyle { ROUND, BUTT, SQUARE }

enum class StrokeJoinStyle { ROUND, MITER, BEVEL }

enum class StrokeAlignMode { CENTER, INSIDE, OUTSIDE }

enum class CreativeFilterType {
    NONE, INVERT, SEPIA, BLACK_AND_WHITE, POSTERIZE, THRESHOLD, DUOTONE,
    HALFTONE, PIXELATE, CRYSTALLIZE, CHROMATIC_ABERRATION
}

@Immutable
data class GradientStop(
    val offset: Float,
    val color: Int,
    val midpoint: Float = 0.5f
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("offset", offset)
        obj.put("color", color)
        obj.put("midpoint", midpoint)
        return obj
    }
    companion object {
        fun fromJson(obj: JSONObject): GradientStop {
            return GradientStop(
                offset = obj.getDouble("offset").toFloat(),
                color = obj.getInt("color"),
                midpoint = obj.optDouble("midpoint", 0.5).toFloat().coerceIn(0.05f, 0.95f)
            )
        }
    }
}

@Immutable
data class PathShapeNode(
    val x: Float, val y: Float,
    val cp1x: Float, val cp1y: Float,   // in-control point
    val cp2x: Float, val cp2y: Float,   // out-control point
    val isSmooth: Boolean = true,
    val isMoveTo: Boolean = false,
    val pressure: Float = 1f
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("x", x)
        obj.put("y", y)
        obj.put("cp1x", cp1x)
        obj.put("cp1y", cp1y)
        obj.put("cp2x", cp2x)
        obj.put("cp2y", cp2y)
        obj.put("isSmooth", isSmooth)
        obj.put("isMoveTo", isMoveTo)
        if (kotlin.math.abs(pressure - 1f) > 0.01f) obj.put("pressure", pressure.toDouble())
        return obj
    }

    companion object {
        fun fromJson(obj: JSONObject): PathShapeNode {
            val cx = obj.getDouble("cp1x").toFloat()
            val cy = obj.getDouble("cp1y").toFloat()
            return PathShapeNode(
                x = obj.getDouble("x").toFloat(),
                y = obj.getDouble("y").toFloat(),
                cp1x = cx,
                cp1y = cy,
                cp2x = obj.optDouble("cp2x", cx.toDouble()).toFloat(),
                cp2y = obj.optDouble("cp2y", cy.toDouble()).toFloat(),
                isSmooth = obj.optBoolean("isSmooth", true),
                isMoveTo = obj.optBoolean("isMoveTo", false),
                pressure = obj.optDouble("pressure", 1.0).toFloat().coerceIn(0.1f, 3.0f)
            )
        }
    }
}

@Immutable
data class EraserStroke(
    val points: List<Pair<Float, Float>>,
    val width: Float,
    val hardness: Float = 1f,
    val isRestore: Boolean = false
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        val ptsArr = JSONArray()
        for (p in points) {
            val pObj = JSONObject()
            pObj.put("x", p.first)
            pObj.put("y", p.second)
            ptsArr.put(pObj)
        }
        obj.put("points", ptsArr)
        obj.put("width", width)
        obj.put("hardness", hardness)
        obj.put("isRestore", isRestore)
        return obj
    }

    companion object {
        fun fromJson(obj: JSONObject): EraserStroke {
            val ptsArr = obj.getJSONArray("points")
            val points = mutableListOf<Pair<Float, Float>>()
            for (i in 0 until ptsArr.length()) {
                val pObj = ptsArr.getJSONObject(i)
                points.add(Pair(pObj.getDouble("x").toFloat(), pObj.getDouble("y").toFloat()))
            }
            return EraserStroke(
                points = points,
                width = obj.getDouble("width").toFloat(),
                hardness = obj.optDouble("hardness", 1.0).toFloat(),
                isRestore = obj.optBoolean("isRestore", false)
            )
        }
    }
}

enum class ShaderFXType {
    NONE, PERLIN_NOISE, HALFTONE_CIRCLE, DUOTONE, CHROMATIC_ABERRATION,
    HALFTONE_DOTS, HALFTONE_LINES, HALFTONE_CMYK, GRUNGE_CONCRETE
}

@Immutable
data class ShapeParamConfig(
    val triangleApexX: Float = 0.5f,          // 0..1 (left right-tri, 0.5 iso, 1 right-tri)
    val shapeAngleOffset: Float = 0f,         // -180..180 deg (flat-top vs pointy-top)
    val starTwistDeg: Float = 0f,             // -60..60 deg (Illustrator star twist)
    val toothTaper: Float = 0.35f,            // 0..1 (square -> trapezoid -> pointed)
    val toothWidthRatio: Float = 0.5f,        // 0.2..0.8 (tooth width vs gap)
    val cloudFlatBottom: Boolean = false,     // weather/speech cloud flat base
    val arrowDoubleHeaded: Boolean = false,   // double-headed arrow
    val arrowShaftRatio: Float = 0.42f,       // 0.12..0.85
    val arrowHeadWidthRatio: Float = 0.96f,   // 0.35..1.0
    val arrowHeadLengthRatio: Float = 0.38f,  // 0.15..0.75
    val heartLobeHeight: Float = 0.38f,       // 0.18..0.60
    val heartWaistPinch: Float = 0.28f,       // 0.08..0.55
    val calloutTailPos: Float = 0.28f,        // 0.12..0.88
    val calloutTailWidth: Float = 0.18f,      // 0.08..0.40
    val calloutTailLength: Float = 0.24f,     // 0.08..0.48
    val calloutCornerRadius: Float = 22f,     // 0..80 px
    val crossArmRatio: Float = 0.36f,         // 0.14..0.78
    val shieldCurve: Float = 0.65f,           // 0.15..1.0
    val shieldArch: Float = 0.16f             // 0..0.38
) {
    fun isDefault(): Boolean = this == ShapeParamConfig()

    fun toJson(): JSONObject = JSONObject().apply {
        if (kotlin.math.abs(triangleApexX - 0.5f) > 0.001f) put("triangleApexX", triangleApexX.toDouble())
        if (kotlin.math.abs(shapeAngleOffset) > 0.01f) put("shapeAngleOffset", shapeAngleOffset.toDouble())
        if (kotlin.math.abs(starTwistDeg) > 0.01f) put("starTwistDeg", starTwistDeg.toDouble())
        if (kotlin.math.abs(toothTaper - 0.35f) > 0.001f) put("toothTaper", toothTaper.toDouble())
        if (kotlin.math.abs(toothWidthRatio - 0.5f) > 0.001f) put("toothWidthRatio", toothWidthRatio.toDouble())
        if (cloudFlatBottom) put("cloudFlatBottom", true)
        if (arrowDoubleHeaded) put("arrowDoubleHeaded", true)
        if (kotlin.math.abs(arrowShaftRatio - 0.42f) > 0.001f) put("arrowShaftRatio", arrowShaftRatio.toDouble())
        if (kotlin.math.abs(arrowHeadWidthRatio - 0.96f) > 0.001f) put("arrowHeadWidthRatio", arrowHeadWidthRatio.toDouble())
        if (kotlin.math.abs(arrowHeadLengthRatio - 0.38f) > 0.001f) put("arrowHeadLengthRatio", arrowHeadLengthRatio.toDouble())
        if (kotlin.math.abs(heartLobeHeight - 0.38f) > 0.001f) put("heartLobeHeight", heartLobeHeight.toDouble())
        if (kotlin.math.abs(heartWaistPinch - 0.28f) > 0.001f) put("heartWaistPinch", heartWaistPinch.toDouble())
        if (kotlin.math.abs(calloutTailPos - 0.28f) > 0.001f) put("calloutTailPos", calloutTailPos.toDouble())
        if (kotlin.math.abs(calloutTailWidth - 0.18f) > 0.001f) put("calloutTailWidth", calloutTailWidth.toDouble())
        if (kotlin.math.abs(calloutTailLength - 0.24f) > 0.001f) put("calloutTailLength", calloutTailLength.toDouble())
        if (kotlin.math.abs(calloutCornerRadius - 22f) > 0.05f) put("calloutCornerRadius", calloutCornerRadius.toDouble())
        if (kotlin.math.abs(crossArmRatio - 0.36f) > 0.001f) put("crossArmRatio", crossArmRatio.toDouble())
        if (kotlin.math.abs(shieldCurve - 0.65f) > 0.001f) put("shieldCurve", shieldCurve.toDouble())
        if (kotlin.math.abs(shieldArch - 0.16f) > 0.001f) put("shieldArch", shieldArch.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): ShapeParamConfig {
            if (obj == null) return ShapeParamConfig()
            return ShapeParamConfig(
                triangleApexX = obj.optDouble("triangleApexX", 0.5).toFloat().coerceIn(0f, 1f),
                shapeAngleOffset = obj.optDouble("shapeAngleOffset", 0.0).toFloat().coerceIn(-180f, 180f),
                starTwistDeg = obj.optDouble("starTwistDeg", 0.0).toFloat().coerceIn(-60f, 60f),
                toothTaper = obj.optDouble("toothTaper", 0.35).toFloat().coerceIn(0f, 1f),
                toothWidthRatio = obj.optDouble("toothWidthRatio", 0.5).toFloat().coerceIn(0.2f, 0.8f),
                cloudFlatBottom = obj.optBoolean("cloudFlatBottom", false),
                arrowDoubleHeaded = obj.optBoolean("arrowDoubleHeaded", false),
                arrowShaftRatio = obj.optDouble("arrowShaftRatio", 0.42).toFloat().coerceIn(0.12f, 0.85f),
                arrowHeadWidthRatio = obj.optDouble("arrowHeadWidthRatio", 0.96).toFloat().coerceIn(0.35f, 1.0f),
                arrowHeadLengthRatio = obj.optDouble("arrowHeadLengthRatio", 0.38).toFloat().coerceIn(0.15f, 0.75f),
                heartLobeHeight = obj.optDouble("heartLobeHeight", 0.38).toFloat().coerceIn(0.18f, 0.60f),
                heartWaistPinch = obj.optDouble("heartWaistPinch", 0.28).toFloat().coerceIn(0.08f, 0.55f),
                calloutTailPos = obj.optDouble("calloutTailPos", 0.28).toFloat().coerceIn(0.12f, 0.88f),
                calloutTailWidth = obj.optDouble("calloutTailWidth", 0.18).toFloat().coerceIn(0.08f, 0.40f),
                calloutTailLength = obj.optDouble("calloutTailLength", 0.24).toFloat().coerceIn(0.08f, 0.48f),
                calloutCornerRadius = obj.optDouble("calloutCornerRadius", 22.0).toFloat().coerceIn(0f, 80f),
                crossArmRatio = obj.optDouble("crossArmRatio", 0.36).toFloat().coerceIn(0.14f, 0.78f),
                shieldCurve = obj.optDouble("shieldCurve", 0.65).toFloat().coerceIn(0.15f, 1.0f),
                shieldArch = obj.optDouble("shieldArch", 0.16).toFloat().coerceIn(0f, 0.38f)
            )
        }
    }
}

@Immutable
data class LayerOverlayAndMatteConfig(
    val clipToBelow: Boolean = false,
    val clippingMatteMode: ClippingMatteMode = ClippingMatteMode.ALPHA_MATTE,
    val gradientOverlayEnabled: Boolean = false,
    val gradientOverlayType: FillType = FillType.LINEAR_GRADIENT,
    val gradientOverlayStartColor: Int = 0xFF3D5AFE.toInt(),
    val gradientOverlayEndColor: Int = 0xFFFF4081.toInt(),
    val gradientOverlayAngle: Float = 45f,
    val gradientOverlayOpacity: Float = 0.65f,
    val gradientOverlayBlendMode: CustomBlendMode = CustomBlendMode.OVERLAY,
    val patternOverlayEnabled: Boolean = false,
    val patternOverlayMotif: PatternMotif = PatternMotif.DOTS,
    val patternOverlayColor: Int = 0xFFFFFFFF.toInt(),
    val patternOverlayScale: Float = 1.0f,
    val patternOverlayOpacity: Float = 0.45f,
    val patternOverlayBlendMode: CustomBlendMode = CustomBlendMode.OVERLAY,
    val eraseColorContiguous: Boolean = false,
    val eraseColorSpillSuppression: Float = 0.35f,
    val filterCellSize: Float = 12f,
    val filterAngle: Float = 45f,
    val aberrationShiftPx: Float = 8f,
    val proStyle: LayerProWarpAndStyleConfig = LayerProWarpAndStyleConfig(),
    val shapeParams: ShapeParamConfig = ShapeParamConfig(),
    val snapseed: SnapseedLayerConfig = SnapseedLayerConfig()
)

@Immutable
data class DesignLayer(
    val id: String,
    val name: String,
    val type: LayerType,
    val visible: Boolean = true,
    val locked: Boolean = false,

    // Grouping
    val isGroup: Boolean = false,
    val groupId: String? = null,
    val childIds: List<String> = emptyList(),
    val clipToGroup: Boolean = false,

    // Transformation
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = 150f,
    val height: Float = 150f,
    val rotation: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val opacity: Float = 1f,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 0.5f,

    // Blend
    val blendMode: CustomBlendMode = CustomBlendMode.NORMAL,

    // Fill & Stroke
    val fillType: FillType = FillType.SOLID,
    val fillColor: Int = 0xFF263CD9.toInt(),
    val fillColorEnd: Int = 0xFF3D5AFE.toInt(), // Quick gradient end
    val fillGradientAngle: Float = 0f,
    val strokeColor: Int = 0,
    val strokeWidth: Float = 0f,

    // Corner radius for Rect
    val cornerRadius: Float = 0f,
    val cornerStyle: CornerStyle = CornerStyle.ROUNDED,
    val fillEnabled: Boolean = true,

    // Typography
    val text: String = "Double Tap to Edit",
    val textSize: Float = 40f,
    val letterSpacing: Float = 0f,
    val fontName: String = "Inter",
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val textAlignment: TextAlignment = TextAlignment.CENTER,
    val curveValue: Float = 0f, // Curved path bending
    val warpType: WarpType = WarpType.NONE,
    val warpValue: Float = 0f,

    // 3D Extrusion
    val is3DEnabled: Boolean = false,
    val depth3D: Float = 30f,
    val color3D: Int = 0xFF311B92.toInt(),
    val darkenExtrusion3D: Float = 0.3f,

    // Lighting Emboss
    val embossEnabled: Boolean = false,
    val embossIntensity: Float = 50f,
    val embossAmbient: Float = 30f,
    val embossBevel: Float = 8f,
    val embossAngle: Float = 135f,

    // Procedural Shape Parameters
    val polygonSides: Int = 6,
    val innerRadiusRatio: Float = 0.4f, // for STAR
    val teethCount: Int = 12,           // COG
    val toothDepthRatio: Float = 0.25f, // COG
    val holeRadiusRatio: Float = 0.4f,  // DONUT & COG
    val scallopCount: Int = 8,          // CLOUD
    val puffiness: Float = 0.6f,        // CLOUD

    // Bezier Path Nodes
    val pathNodes: List<PathShapeNode> = emptyList(),
    val pathClosed: Boolean = false,

    // Image & Custom masking
    val imageAssetUri: String? = null,
    val eraserPaths: List<EraserStroke> = emptyList(),
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,

    // Shader FX
    val shaderFXType: ShaderFXType = ShaderFXType.NONE,
    val shaderFXIntensity: Float = 0.5f,

    // Erase Color & Clipping Masks
    val eraseColorEnabled: Boolean = false,
    val eraseColor: Int = 0,
    val eraseColorTolerance: Float = 15f,
    val isClippingMask: Boolean = false,

    // Aspect Ratio Lock (unlocked by default for vector shapes & text; locked by default for photos)
    val aspectLocked: Boolean = false,

    // Chroma Trail Effect (3-Color Extrude Shadow)
    val chromaTrailEnabled: Boolean = false,
    val chromaColor1: Int = 0xFF101935.toInt(),
    val chromaColor2: Int = 0xFFE91E63.toInt(),
    val chromaColor3: Int = 0xFFFFC107.toInt(),
    val chromaTrailDepth: Float = 80f,
    val chromaTrailAngle: Float = 45f,
    val chromaTrailPoints: Int = 5,
    val chromaTrailSmooth: Boolean = true,

    // Composite & Multi-dimension properties
    val booleanOp: String? = null,
    val textureType: String = "stripes",
    val textureScale: Float = 1f,
    val rotation3dX: Float = 0f,
    val rotation3dY: Float = 0f,
    val rotation3dZ: Float = 0f,
    val quadTopLeftX: Float = 0f,
    val quadTopLeftY: Float = 0f,
    val quadTopRightX: Float = 0f,
    val quadTopRightY: Float = 0f,
    val quadBottomRightX: Float = 0f,
    val quadBottomRightY: Float = 0f,
    val quadBottomLeftX: Float = 0f,
    val quadBottomLeftY: Float = 0f,
    val showPerspectiveGrid: Boolean = false,

    // PixelLab Typography Enhancements
    val lineSpacing: Float = 1.2f,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val textBgEnabled: Boolean = false,
    val textBgColor: Int = 0xFF1A1C2E.toInt(),
    val textBgPaddingLeft: Float = 14f,
    val textBgPaddingRight: Float = 14f,
    val textBgPaddingTop: Float = 8f,
    val textBgPaddingBottom: Float = 8f,
    val textBgCornerRadius: Float = 10f,

    // PixelLab Custom Photo Texture Fill
    val textureImageUri: String? = null,

    // PixelLab Drop Shadow & Outer Glow
    val shadowEnabled: Boolean = false,
    val shadowColor: Int = 0xAA000000.toInt(),
    val shadowBlur: Float = 12f,
    val shadowOffsetX: Float = 6f,
    val shadowOffsetY: Float = 8f,
    val shadowOuterGlow: Boolean = false,

    // PixelLab Inner Shadow
    val innerShadowEnabled: Boolean = false,
    val innerShadowColor: Int = 0xAA000000.toInt(),
    val innerShadowBlur: Float = 8f,
    val innerShadowOffsetX: Float = 3f,
    val innerShadowOffsetY: Float = 3f,

    // PixelLab Upgraded 3D Extrusion & 3D Floor Shadow
    val extrusionMode: ExtrusionMode = ExtrusionMode.OBLIQUE,
    val extrusionAngle: Float = 45f,
    val extrusionAutoColor: Boolean = false,
    val shadow3DEnabled: Boolean = false,
    val shadow3DOpacity: Float = 0.55f,
    val shadow3DBlur: Float = 16f,
    val shadow3DExpand: Float = 1.0f,
    val shadow3DOffsetY: Float = 18f,

    // PixelLab Emboss Specular Hardness
    val embossSpecular: Float = 50f,

    // PixelLab Glossy Floor Reflection
    val reflectionEnabled: Boolean = false,
    val reflectionOffset: Float = 8f,
    val reflectionOpacity: Float = 0.45f,

    // PixelLab Color Filters (ColorMatrix)
    val filterHue: Float = 0f,
    val filterSaturation: Float = 1f,
    val filterBrightness: Float = 0f,
    val filterContrast: Float = 1f,

    // PixelLab Erase Color Smooth Edges
    val eraseColorSmoothness: Float = 10f,

    // Illustrator Multi-Stop Gradient
    val gradientStops: List<GradientStop> = emptyList(),
    val gradientCenterX: Float = 0.5f,
    val gradientCenterY: Float = 0.5f,
    val gradientRadiusScale: Float = 0.67f,

    // Illustrator Pro Stroke & Double Outline
    val strokeCap: StrokeCapStyle = StrokeCapStyle.ROUND,
    val strokeJoin: StrokeJoinStyle = StrokeJoinStyle.ROUND,
    val strokeAlignment: StrokeAlignMode = StrokeAlignMode.CENTER,
    val strokeDashLength: Float = 0f,
    val strokeDashGap: Float = 0f,
    val strokeDashOffset: Float = 0f,
    val outerStrokeEnabled: Boolean = false,
    val outerStrokeColor: Int = 0xFFFFFFFF.toInt(),
    val outerStrokeWidth: Float = 8f,

    // Photoshop Layer Gaussian Blur & Color Overlay
    val gaussianBlurRadius: Float = 0f,
    val colorOverlayEnabled: Boolean = false,
    val colorOverlayColor: Int = 0xFF263CD9.toInt(),
    val colorOverlayOpacity: Float = 0.5f,

    // Photoshop Non-Destructive Adjustments (Exposure, Temp, Tint, Vibrance, Levels, Vignette)
    val adjExposure: Float = 0f,
    val adjTemperature: Float = 0f,
    val adjTint: Float = 0f,
    val adjVibrance: Float = 0f,
    val levelsBlack: Float = 0f,
    val levelsGamma: Float = 1f,
    val levelsWhite: Float = 255f,
    val vignetteStrength: Float = 0f,
    val vignetteRadius: Float = 0.75f,

    // Photoshop Creative Filters
    val creativeFilterType: CreativeFilterType = CreativeFilterType.NONE,
    val posterizeLevels: Int = 6,
    val thresholdValue: Int = 128,
    val duotoneShadowColor: Int = 0xFF141E46.toInt(),
    val duotoneHighlightColor: Int = 0xFFFFD93D.toInt(),

    // Photoshop Non-Destructive Layer Mask Controls
    val maskEnabled: Boolean = true,
    val maskInverted: Boolean = false,
    val maskFeather: Float = 0f,

    // Vectorizer & Compound Path Fill Rule (enables crisp inner holes)
    val pathFillRule: PathFillRule = PathFillRule.NON_ZERO,

    // Illustrator Type on a Path & Envelope Warp Distort
    val textPathLayerId: String? = null,
    val textPathPreset: TextPathPreset = TextPathPreset.NONE,
    val textPathOffset: Float = 0f,
    val textPathFlipSide: Boolean = false,
    val envelopeWarpType: EnvelopeWarpType = EnvelopeWarpType.NONE,
    val envelopeBend: Float = 0f,
    val envelopeDistortH: Float = 0f,
    val envelopeDistortV: Float = 0f,

    // Illustrator Calligraphic Brushes & Variable Stroke Width Profiles
    val strokeWidthProfile: StrokeWidthProfile = StrokeWidthProfile.UNIFORM,
    val brushNibType: BrushNibType = BrushNibType.STANDARD,
    val brushAngle: Float = 45f,
    val brushRoundness: Float = 0.35f,

    // Illustrator Global Color Swatches & Live Symbol Master Link
    val fillSwatchId: String? = null,
    val strokeSwatchId: String? = null,
    val symbolMasterId: String? = null,

    // PixelLab 1:1 Text Padding, 3D Lighting & Gradient Depth, Bezier In/Out Mask
    val textPaddingLeft: Float = 0f,
    val textPaddingRight: Float = 0f,
    val extrusionColorEnd: Int = 0xFF12082A.toInt(),
    val extrusionUseGradient: Boolean = false,
    val extrusionSimulateLighting: Boolean = false,
    val extrusionLightAngle: Float = 135f,
    val extrusionLightIntensity: Float = 75f,
    val extrusionLightSpecular: Float = 55f,
    val bezierMaskEnabled: Boolean = false,
    val bezierMaskInvert: Boolean = false,
    val bezierMaskNodes: List<PathShapeNode> = emptyList(),
    val bezierMaskFeather: Float = 0f,

    // PixelLab Per-Word / Per-Range Rich Text Spans
    val textSpans: List<TextStyleSpan> = emptyList(),

    // Photoshop RGB Tone Curves & Color Balance (Shadows / Midtones / Highlights)
    val toneCurveRgb: List<CurvePoint> = emptyList(),
    val toneCurveR: List<CurvePoint> = emptyList(),
    val toneCurveG: List<CurvePoint> = emptyList(),
    val toneCurveB: List<CurvePoint> = emptyList(),
    val colorBalanceShadows: ColorBalanceTriple = ColorBalanceTriple(),
    val colorBalanceMidtones: ColorBalanceTriple = ColorBalanceTriple(),
    val colorBalanceHighlights: ColorBalanceTriple = ColorBalanceTriple(),

    // Illustrator Gradient Mesh, Seamless Pattern Fill & Direct Variable Width Stops
    val meshGradient: MeshGradientData? = null,
    val patternFill: PatternFillData? = null,
    val customWidthStops: List<WidthStop> = emptyList(),

    // Photoshop Extra Filters (Grain, Sharpen, Motion Blur, Radial Blur)
    val grainAmount: Float = 0f,
    val sharpenAmount: Float = 0f,
    val motionBlurRadius: Float = 0f,
    val motionBlurAngle: Float = 0f,
    val radialBlurAmount: Float = 0f,

    // Studio Organization: Layer Color Tag (0 = untagged)
    val tagColor: Int = 0,

    // Photoshop & Illustrator Live Shape Geometry & Free Transform
    val unlinkCorners: Boolean = false,
    val cornerRadiusTL: Float = 0f,
    val cornerRadiusTR: Float = 0f,
    val cornerRadiusBR: Float = 0f,
    val cornerRadiusBL: Float = 0f,
    val startAngle: Float = 0f,
    val sweepAngle: Float = 360f,
    val pieClosed: Boolean = true,
    val vertexRounding: Float = 0f,
    val skewX: Float = 0f,
    val skewY: Float = 0f,

    // Illustrator Character Panel & Type Customization
    val textCase: TextCaseMode = TextCaseMode.NORMAL,
    val textScaleX: Float = 1f,
    val textScaleY: Float = 1f,
    val baselineShift: Float = 0f,

    // Photoshop Clip to Layer Below, Alpha/Luma Track Mattes, Gradient/Pattern Overlays & Offline Filters
    val overlayAndMatte: LayerOverlayAndMatteConfig = LayerOverlayAndMatteConfig()
) {
    val clipToBelow: Boolean get() = overlayAndMatte.clipToBelow
    val clippingMatteMode: ClippingMatteMode get() = overlayAndMatte.clippingMatteMode
    val gradientOverlayEnabled: Boolean get() = overlayAndMatte.gradientOverlayEnabled
    val gradientOverlayType: FillType get() = overlayAndMatte.gradientOverlayType
    val gradientOverlayStartColor: Int get() = overlayAndMatte.gradientOverlayStartColor
    val gradientOverlayEndColor: Int get() = overlayAndMatte.gradientOverlayEndColor
    val gradientOverlayAngle: Float get() = overlayAndMatte.gradientOverlayAngle
    val gradientOverlayOpacity: Float get() = overlayAndMatte.gradientOverlayOpacity
    val gradientOverlayBlendMode: CustomBlendMode get() = overlayAndMatte.gradientOverlayBlendMode
    val patternOverlayEnabled: Boolean get() = overlayAndMatte.patternOverlayEnabled
    val patternOverlayMotif: PatternMotif get() = overlayAndMatte.patternOverlayMotif
    val patternOverlayColor: Int get() = overlayAndMatte.patternOverlayColor
    val patternOverlayScale: Float get() = overlayAndMatte.patternOverlayScale
    val patternOverlayOpacity: Float get() = overlayAndMatte.patternOverlayOpacity
    val patternOverlayBlendMode: CustomBlendMode get() = overlayAndMatte.patternOverlayBlendMode
    val eraseColorContiguous: Boolean get() = overlayAndMatte.eraseColorContiguous
    val eraseColorSpillSuppression: Float get() = overlayAndMatte.eraseColorSpillSuppression
    val filterCellSize: Float get() = overlayAndMatte.filterCellSize
    val filterAngle: Float get() = overlayAndMatte.filterAngle
    val aberrationShiftPx: Float get() = overlayAndMatte.aberrationShiftPx
    val proStyle: LayerProWarpAndStyleConfig get() = overlayAndMatte.proStyle
    val shapeParams: ShapeParamConfig get() = overlayAndMatte.shapeParams
    val snapseed: SnapseedLayerConfig get() = overlayAndMatte.snapseed
    fun withSnapseed(next: SnapseedLayerConfig): DesignLayer =
        copy(overlayAndMatte = overlayAndMatte.copy(snapseed = next))
    val isParametricShape: Boolean
        get() = type in setOf(
            LayerType.RECTANGLE, LayerType.CIRCLE, LayerType.TRIANGLE, LayerType.POLYGON,
            LayerType.STAR, LayerType.COG, LayerType.CLOUD, LayerType.DONUT,
            LayerType.ARROW, LayerType.HEART, LayerType.CALLOUT, LayerType.CROSS, LayerType.SHIELD
        )

    fun updateShapeParams(block: ShapeParamConfig.() -> ShapeParamConfig): DesignLayer =
        copy(overlayAndMatte = overlayAndMatte.copy(shapeParams = overlayAndMatte.shapeParams.block()))
    val innerGlowEnabled: Boolean get() = overlayAndMatte.proStyle.innerGlowEnabled
    val innerGlowColor: Int get() = overlayAndMatte.proStyle.innerGlowColor
    val innerGlowOpacity: Float get() = overlayAndMatte.proStyle.innerGlowOpacity
    val innerGlowRadius: Float get() = overlayAndMatte.proStyle.innerGlowRadius
    val innerGlowChoke: Float get() = overlayAndMatte.proStyle.innerGlowChoke
    val satinEnabled: Boolean get() = overlayAndMatte.proStyle.satinEnabled
    val satinColor: Int get() = overlayAndMatte.proStyle.satinColor
    val satinOpacity: Float get() = overlayAndMatte.proStyle.satinOpacity
    val satinAngle: Float get() = overlayAndMatte.proStyle.satinAngle
    val satinDistance: Float get() = overlayAndMatte.proStyle.satinDistance
    val satinBlur: Float get() = overlayAndMatte.proStyle.satinBlur
    val satinInvert: Boolean get() = overlayAndMatte.proStyle.satinInvert
    val outerStrokeGap: Float get() = overlayAndMatte.proStyle.outerStrokeGap
    val outerStrokeOpacity: Float get() = overlayAndMatte.proStyle.outerStrokeOpacity
    val perspectivePinModeActive: Boolean get() = overlayAndMatte.proStyle.perspectivePinModeActive
    val mockupPreset: PerspectiveMockupPreset get() = overlayAndMatte.proStyle.mockupPreset
    val mockupSurfaceShading: Float get() = overlayAndMatte.proStyle.mockupSurfaceShading
    val intertwineZones: List<IntertwineWeaveZone> get() = overlayAndMatte.proStyle.intertwineZones
    val intertwineContactShadow: Float get() = overlayAndMatte.proStyle.intertwineContactShadow
    val vectorBrushMode: VectorBrushMode get() = overlayAndMatte.proStyle.vectorBrushMode
    val vectorBrushMotif: VectorBrushMotif get() = overlayAndMatte.proStyle.vectorBrushMotif
    val vectorBrushSourceLayerId: String? get() = overlayAndMatte.proStyle.vectorBrushSourceLayerId
    val vectorBrushSpacing: Float get() = overlayAndMatte.proStyle.vectorBrushSpacing
    val vectorBrushScatterJitter: Float get() = overlayAndMatte.proStyle.vectorBrushScatterJitter
    val vectorBrushAngleJitter: Float get() = overlayAndMatte.proStyle.vectorBrushAngleJitter
    val vectorBrushScaleJitter: Float get() = overlayAndMatte.proStyle.vectorBrushScaleJitter
    val vectorBrushFollowTangent: Boolean get() = overlayAndMatte.proStyle.vectorBrushFollowTangent
    val vectorBrushTaperStart: Float get() = overlayAndMatte.proStyle.vectorBrushTaperStart
    val vectorBrushTaperEnd: Float get() = overlayAndMatte.proStyle.vectorBrushTaperEnd
    val vectorBrushBaseRotation: Float get() = overlayAndMatte.proStyle.vectorBrushBaseRotation
    val vectorBrushStampPath: String? get() = overlayAndMatte.proStyle.vectorBrushStampPath
    val vectorBrushTintStamp: Boolean get() = overlayAndMatte.proStyle.vectorBrushTintStamp
    val vectorBrushOpacity: Float get() = overlayAndMatte.proStyle.vectorBrushOpacity
    val vectorBrushPressureSize: Float get() = overlayAndMatte.proStyle.vectorBrushPressureSize
    val appearanceStack: List<AppearanceStackEntry> get() = overlayAndMatte.proStyle.appearanceStack
    val livePathEffect: LivePathEffectConfig get() = overlayAndMatte.proStyle.livePathEffect
    val liveHslTone: LiveHslAndToneConfig get() = overlayAndMatte.proStyle.liveHslTone
    val noiseType: NoiseType get() = overlayAndMatte.proStyle.noiseType
    val noiseScale: Float get() = overlayAndMatte.proStyle.noiseScale
    val noiseMonochrome: Boolean get() = overlayAndMatte.proStyle.noiseMonochrome
    val vectorBrushPressureOpacity: Float get() = overlayAndMatte.proStyle.vectorBrushPressureOpacity
    val customBrushId: String? get() = overlayAndMatte.proStyle.customBrushId
    val puppetPins: List<PuppetWarpPin> get() = overlayAndMatte.proStyle.puppetPins
    val supportsTrue3D: Boolean
        get() = type != LayerType.IMAGE && type != LayerType.ADJUSTMENT && type != LayerType.GROUP
    val mode3DType: Pro3DGeometryMode get() = overlayAndMatte.proStyle.mode3DType
    val revolveSweepDeg: Float get() = overlayAndMatte.proStyle.revolveSweepDeg
    val revolveAxisOffsetPx: Float get() = overlayAndMatte.proStyle.revolveAxisOffsetPx
    val revolveAxisSide: Pro3DRevolveAxisSide get() = overlayAndMatte.proStyle.revolveAxisSide
    val inflateVolume: Float get() = overlayAndMatte.proStyle.inflateVolume
    val inflateBothSides: Boolean get() = overlayAndMatte.proStyle.inflateBothSides
    val bevel3DStyle: Pro3DBevelStyle get() = overlayAndMatte.proStyle.bevel3DStyle
    val bevel3DSize: Float get() = overlayAndMatte.proStyle.bevel3DSize
    val perspective3DFov: Float get() = overlayAndMatte.proStyle.perspective3DFov
    val light3DElevation: Float get() = overlayAndMatte.proStyle.light3DElevation
    val ambient3DIntensity: Float get() = overlayAndMatte.proStyle.ambient3DIntensity
    val material3DType: Pro3DMaterialPreset get() = overlayAndMatte.proStyle.material3DType
    val materialRoughness: Float get() = overlayAndMatte.proStyle.materialRoughness
    val materialMetallic: Float get() = overlayAndMatte.proStyle.materialMetallic
    val liveBooleanOp: LiveBooleanOperation get() = overlayAndMatte.proStyle.liveBooleanOp
    val freeformGradientEnabled: Boolean get() = overlayAndMatte.proStyle.freeformGradientEnabled
    val freeformPins: List<FreeformGradientPin> get() = overlayAndMatte.proStyle.freeformPins
    val smartMockupTemplate: SmartMockupTemplate get() = SmartMockupTemplate.NONE
    val smartMockupTintColor: Int get() = overlayAndMatte.proStyle.smartMockupTintColor
    val smartMockupBlendIntensity: Float get() = overlayAndMatte.proStyle.smartMockupBlendIntensity
    val customPatternEnabled: Boolean get() = overlayAndMatte.proStyle.customPatternEnabled
    val customPatternId: String? get() = overlayAndMatte.proStyle.customPatternId
    val customPatternLayout: SeamlessPatternLayout get() = overlayAndMatte.proStyle.customPatternLayout
    val customPatternTileLayersJson: String get() = overlayAndMatte.proStyle.customPatternTileLayersJson
    val customPatternTileWidth: Float get() = overlayAndMatte.proStyle.customPatternTileWidth
    val customPatternTileHeight: Float get() = overlayAndMatte.proStyle.customPatternTileHeight
    val customPatternSpacingX: Float get() = overlayAndMatte.proStyle.customPatternSpacingX
    val customPatternSpacingY: Float get() = overlayAndMatte.proStyle.customPatternSpacingY
    val customPatternScale: Float get() = overlayAndMatte.proStyle.customPatternScale
    val customPatternRotation: Float get() = overlayAndMatte.proStyle.customPatternRotation
    val customPatternBackgroundColor: Int get() = overlayAndMatte.proStyle.customPatternBackgroundColor
    val customPatternOpacity: Float get() = overlayAndMatte.proStyle.customPatternOpacity

    fun updateProStyle(
        transform: LayerProWarpAndStyleConfig.() -> LayerProWarpAndStyleConfig
    ): DesignLayer = copy(
        overlayAndMatte = overlayAndMatte.copy(proStyle = overlayAndMatte.proStyle.transform())
    )

    fun copy(
        clipToBelow: Boolean = this.clipToBelow,
        clippingMatteMode: ClippingMatteMode = this.clippingMatteMode,
        gradientOverlayEnabled: Boolean = this.gradientOverlayEnabled,
        gradientOverlayType: FillType = this.gradientOverlayType,
        gradientOverlayStartColor: Int = this.gradientOverlayStartColor,
        gradientOverlayEndColor: Int = this.gradientOverlayEndColor,
        gradientOverlayAngle: Float = this.gradientOverlayAngle,
        gradientOverlayOpacity: Float = this.gradientOverlayOpacity,
        gradientOverlayBlendMode: CustomBlendMode = this.gradientOverlayBlendMode,
        patternOverlayEnabled: Boolean = this.patternOverlayEnabled,
        patternOverlayMotif: PatternMotif = this.patternOverlayMotif,
        patternOverlayColor: Int = this.patternOverlayColor,
        patternOverlayScale: Float = this.patternOverlayScale,
        patternOverlayOpacity: Float = this.patternOverlayOpacity,
        patternOverlayBlendMode: CustomBlendMode = this.patternOverlayBlendMode,
        eraseColorContiguous: Boolean = this.eraseColorContiguous,
        eraseColorSpillSuppression: Float = this.eraseColorSpillSuppression,
        filterCellSize: Float = this.filterCellSize,
        filterAngle: Float = this.filterAngle,
        aberrationShiftPx: Float = this.aberrationShiftPx
    ): DesignLayer = copy(
        overlayAndMatte = overlayAndMatte.copy(
            clipToBelow = clipToBelow,
            clippingMatteMode = clippingMatteMode,
            gradientOverlayEnabled = gradientOverlayEnabled,
            gradientOverlayType = gradientOverlayType,
            gradientOverlayStartColor = gradientOverlayStartColor,
            gradientOverlayEndColor = gradientOverlayEndColor,
            gradientOverlayAngle = gradientOverlayAngle,
            gradientOverlayOpacity = gradientOverlayOpacity,
            gradientOverlayBlendMode = gradientOverlayBlendMode,
            patternOverlayEnabled = patternOverlayEnabled,
            patternOverlayMotif = patternOverlayMotif,
            patternOverlayColor = patternOverlayColor,
            patternOverlayScale = patternOverlayScale,
            patternOverlayOpacity = patternOverlayOpacity,
            patternOverlayBlendMode = patternOverlayBlendMode,
            eraseColorContiguous = eraseColorContiguous,
            eraseColorSpillSuppression = eraseColorSpillSuppression,
            filterCellSize = filterCellSize,
            filterAngle = filterAngle,
            aberrationShiftPx = aberrationShiftPx
        )
    )
    /**
     * Returns [TL, TR, BR, BL] effective corner radii in px, clamped to half the minimum box dimension.
     */
    fun effectiveCornerRadii(): FloatArray {
        val maxR = (kotlin.math.min(width, height) * 0.5f).coerceAtLeast(0f)
        return if (unlinkCorners) {
            floatArrayOf(
                cornerRadiusTL.coerceIn(0f, maxR),
                cornerRadiusTR.coerceIn(0f, maxR),
                cornerRadiusBR.coerceIn(0f, maxR),
                cornerRadiusBL.coerceIn(0f, maxR)
            )
        } else {
            val r = cornerRadius.coerceIn(0f, maxR)
            floatArrayOf(r, r, r, r)
        }
    }

    /**
     * Applies Illustrator Character panel case transformation (`As Typed`, `ALL CAPS`, `lowercase`, `Title Case`, `Small Caps`).
     */
    fun formattedDisplayText(): String {
        if (text.isEmpty()) return text
        return when (textCase) {
            TextCaseMode.NORMAL -> text
            TextCaseMode.UPPERCASE, TextCaseMode.SMALL_CAPS -> text.uppercase()
            TextCaseMode.LOWERCASE -> text.lowercase()
            TextCaseMode.TITLE_CASE -> {
                val sb = StringBuilder(text.length)
                var capitalizeNext = true
                for (ch in text) {
                    if (ch.isWhitespace() || ch == '-' || ch == '/' || ch == '_') {
                        capitalizeNext = true
                        sb.append(ch)
                    } else if (capitalizeNext) {
                        sb.append(ch.titlecaseChar())
                        capitalizeNext = false
                    } else {
                        sb.append(ch.lowercaseChar())
                    }
                }
                sb.toString()
            }
        }
    }

    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("id", id)
        obj.put("name", name)
        obj.put("type", type.name)
        obj.put("visible", visible)
        obj.put("locked", locked)
        obj.put("isGroup", isGroup)
        obj.put("groupId", groupId ?: JSONObject.NULL)
        
        val childrenArr = JSONArray()
        childIds.forEach { childrenArr.put(it) }
        obj.put("childIds", childrenArr)
        obj.put("clipToGroup", clipToGroup)

        obj.put("x", x)
        obj.put("y", y)
        obj.put("width", width)
        obj.put("height", height)
        obj.put("rotation", rotation)
        obj.put("scaleX", scaleX)
        obj.put("scaleY", scaleY)
        obj.put("opacity", opacity)
        obj.put("pivotX", pivotX)
        obj.put("pivotY", pivotY)

        obj.put("blendMode", blendMode.name)
        obj.put("fillType", fillType.name)
        obj.put("fillColor", fillColor)
        obj.put("fillColorEnd", fillColorEnd)
        obj.put("fillGradientAngle", fillGradientAngle)
        obj.put("strokeColor", strokeColor)
        obj.put("strokeWidth", strokeWidth)
        obj.put("cornerRadius", cornerRadius)
        obj.put("cornerStyle", cornerStyle.name)
        obj.put("fillEnabled", fillEnabled)

        obj.put("text", text)
        obj.put("textSize", textSize)
        obj.put("letterSpacing", letterSpacing)
        obj.put("fontName", fontName)
        obj.put("isBold", isBold)
        obj.put("isItalic", isItalic)
        obj.put("textAlignment", textAlignment.name)
        obj.put("curveValue", curveValue)
        obj.put("warpType", warpType.name)
        obj.put("warpValue", warpValue)

        obj.put("is3DEnabled", is3DEnabled)
        obj.put("depth3D", depth3D)
        obj.put("color3D", color3D)
        obj.put("darkenExtrusion3D", darkenExtrusion3D)

        obj.put("embossEnabled", embossEnabled)
        obj.put("embossIntensity", embossIntensity)
        obj.put("embossAmbient", embossAmbient)
        obj.put("embossBevel", embossBevel)
        obj.put("embossAngle", embossAngle)

        obj.put("polygonSides", polygonSides)
        obj.put("innerRadiusRatio", innerRadiusRatio)
        obj.put("teethCount", teethCount)
        obj.put("toothDepthRatio", toothDepthRatio)
        obj.put("holeRadiusRatio", holeRadiusRatio)
        obj.put("scallopCount", scallopCount)
        obj.put("puffiness", puffiness)

        val nodeArr = JSONArray()
        pathNodes.forEach { nodeArr.put(it.toJson()) }
        obj.put("pathNodes", nodeArr)
        obj.put("pathClosed", pathClosed)

        obj.put("imageAssetUri", imageAssetUri ?: JSONObject.NULL)
        obj.put("cropLeft", cropLeft)
        obj.put("cropTop", cropTop)
        obj.put("cropRight", cropRight)
        obj.put("cropBottom", cropBottom)

        val eraserArr = JSONArray()
        eraserPaths.forEach { eraserArr.put(it.toJson()) }
        obj.put("eraserPaths", eraserArr)

        obj.put("shaderFXType", shaderFXType.name)
        obj.put("shaderFXIntensity", shaderFXIntensity)

        // Custom properties serialization
        obj.put("eraseColorEnabled", eraseColorEnabled)
        obj.put("eraseColor", eraseColor)
        obj.put("eraseColorTolerance", eraseColorTolerance)
        obj.put("isClippingMask", isClippingMask)

        // Aspect configuration
        obj.put("aspectLocked", aspectLocked)

        // Chroma trail serialization
        obj.put("chromaTrailEnabled", chromaTrailEnabled)
        obj.put("chromaColor1", chromaColor1)
        obj.put("chromaColor2", chromaColor2)
        obj.put("chromaColor3", chromaColor3)
        obj.put("chromaTrailDepth", chromaTrailDepth)
        obj.put("chromaTrailAngle", chromaTrailAngle)
        obj.put("chromaTrailPoints", chromaTrailPoints)
        obj.put("chromaTrailSmooth", chromaTrailSmooth)

        // Composite & Multi-dimension properties serialization
        obj.put("booleanOp", booleanOp ?: JSONObject.NULL)
        obj.put("textureType", textureType)
        obj.put("textureScale", textureScale)
        obj.put("rotation3dX", rotation3dX)
        obj.put("rotation3dY", rotation3dY)
        obj.put("rotation3dZ", rotation3dZ)
        obj.put("quadTopLeftX", quadTopLeftX)
        obj.put("quadTopLeftY", quadTopLeftY)
        obj.put("quadTopRightX", quadTopRightX)
        obj.put("quadTopRightY", quadTopRightY)
        obj.put("quadBottomRightX", quadBottomRightX)
        obj.put("quadBottomRightY", quadBottomRightY)
        obj.put("quadBottomLeftX", quadBottomLeftX)
        obj.put("quadBottomLeftY", quadBottomLeftY)
        obj.put("showPerspectiveGrid", showPerspectiveGrid)

        // PixelLab Typography Enhancements
        obj.put("lineSpacing", lineSpacing)
        obj.put("isUnderline", isUnderline)
        obj.put("isStrikethrough", isStrikethrough)
        obj.put("textBgEnabled", textBgEnabled)
        obj.put("textBgColor", textBgColor)
        obj.put("textBgPaddingLeft", textBgPaddingLeft)
        obj.put("textBgPaddingRight", textBgPaddingRight)
        obj.put("textBgPaddingTop", textBgPaddingTop)
        obj.put("textBgPaddingBottom", textBgPaddingBottom)
        obj.put("textBgCornerRadius", textBgCornerRadius)

        // PixelLab Custom Photo Texture Fill
        obj.put("textureImageUri", textureImageUri ?: JSONObject.NULL)

        // PixelLab Drop Shadow
        obj.put("shadowEnabled", shadowEnabled)
        obj.put("shadowColor", shadowColor)
        obj.put("shadowBlur", shadowBlur)
        obj.put("shadowOffsetX", shadowOffsetX)
        obj.put("shadowOffsetY", shadowOffsetY)
        obj.put("shadowOuterGlow", shadowOuterGlow)

        // PixelLab Inner Shadow
        obj.put("innerShadowEnabled", innerShadowEnabled)
        obj.put("innerShadowColor", innerShadowColor)
        obj.put("innerShadowBlur", innerShadowBlur)
        obj.put("innerShadowOffsetX", innerShadowOffsetX)
        obj.put("innerShadowOffsetY", innerShadowOffsetY)

        // PixelLab 3D Extrusion & 3D Floor Shadow
        obj.put("extrusionMode", extrusionMode.name)
        obj.put("extrusionAngle", extrusionAngle)
        obj.put("extrusionAutoColor", extrusionAutoColor)
        obj.put("shadow3DEnabled", shadow3DEnabled)
        obj.put("shadow3DOpacity", shadow3DOpacity)
        obj.put("shadow3DBlur", shadow3DBlur)
        obj.put("shadow3DExpand", shadow3DExpand)
        obj.put("shadow3DOffsetY", shadow3DOffsetY)

        // PixelLab Emboss Specular
        obj.put("embossSpecular", embossSpecular)

        // PixelLab Reflection
        obj.put("reflectionEnabled", reflectionEnabled)
        obj.put("reflectionOffset", reflectionOffset)
        obj.put("reflectionOpacity", reflectionOpacity)

        // PixelLab Color Filters
        obj.put("filterHue", filterHue)
        obj.put("filterSaturation", filterSaturation)
        obj.put("filterBrightness", filterBrightness)
        obj.put("filterContrast", filterContrast)

        // PixelLab Erase Color Smooth Edges
        obj.put("eraseColorSmoothness", eraseColorSmoothness)

        // Illustrator Multi-Stop Gradient
        val stopsArr = JSONArray()
        gradientStops.forEach { stopsArr.put(it.toJson()) }
        obj.put("gradientStops", stopsArr)
        obj.put("gradientCenterX", gradientCenterX)
        obj.put("gradientCenterY", gradientCenterY)
        obj.put("gradientRadiusScale", gradientRadiusScale)

        // Illustrator Pro Stroke & Double Outline
        obj.put("strokeCap", strokeCap.name)
        obj.put("strokeJoin", strokeJoin.name)
        obj.put("strokeAlignment", strokeAlignment.name)
        obj.put("strokeDashLength", strokeDashLength)
        obj.put("strokeDashGap", strokeDashGap)
        obj.put("strokeDashOffset", strokeDashOffset)
        obj.put("outerStrokeEnabled", outerStrokeEnabled)
        obj.put("outerStrokeColor", outerStrokeColor)
        obj.put("outerStrokeWidth", outerStrokeWidth)

        // Photoshop Layer Blur & Color Overlay
        obj.put("gaussianBlurRadius", gaussianBlurRadius)
        obj.put("colorOverlayEnabled", colorOverlayEnabled)
        obj.put("colorOverlayColor", colorOverlayColor)
        obj.put("colorOverlayOpacity", colorOverlayOpacity)

        // Photoshop Non-Destructive Adjustments
        obj.put("adjExposure", adjExposure)
        obj.put("adjTemperature", adjTemperature)
        obj.put("adjTint", adjTint)
        obj.put("adjVibrance", adjVibrance)
        obj.put("levelsBlack", levelsBlack)
        obj.put("levelsGamma", levelsGamma)
        obj.put("levelsWhite", levelsWhite)
        obj.put("vignetteStrength", vignetteStrength)
        obj.put("vignetteRadius", vignetteRadius)

        // Photoshop Creative Filters
        obj.put("creativeFilterType", creativeFilterType.name)
        obj.put("posterizeLevels", posterizeLevels)
        obj.put("thresholdValue", thresholdValue)
        obj.put("duotoneShadowColor", duotoneShadowColor)
        obj.put("duotoneHighlightColor", duotoneHighlightColor)

        // Photoshop Non-Destructive Layer Mask
        obj.put("maskEnabled", maskEnabled)
        obj.put("maskInverted", maskInverted)
        obj.put("maskFeather", maskFeather)

        // Compound Path Fill Rule
        obj.put("pathFillRule", pathFillRule.name)

        // Illustrator Type on Path & Envelope Warp
        obj.put("textPathLayerId", textPathLayerId)
        obj.put("textPathPreset", textPathPreset.name)
        obj.put("textPathOffset", textPathOffset)
        obj.put("textPathFlipSide", textPathFlipSide)
        obj.put("envelopeWarpType", envelopeWarpType.name)
        obj.put("envelopeBend", envelopeBend)
        obj.put("envelopeDistortH", envelopeDistortH)
        obj.put("envelopeDistortV", envelopeDistortV)

        // Illustrator Variable Stroke & Calligraphic Brush
        obj.put("strokeWidthProfile", strokeWidthProfile.name)
        obj.put("brushNibType", brushNibType.name)
        obj.put("brushAngle", brushAngle)
        obj.put("brushRoundness", brushRoundness)

        // Illustrator Global Swatches & Live Symbols
        obj.put("fillSwatchId", fillSwatchId)
        obj.put("strokeSwatchId", strokeSwatchId)
        obj.put("symbolMasterId", symbolMasterId)

        // PixelLab 1:1 Padding, 3D Lighting, Bezier In/Out Mask
        obj.put("textPaddingLeft", textPaddingLeft)
        obj.put("textPaddingRight", textPaddingRight)
        obj.put("extrusionColorEnd", extrusionColorEnd)
        obj.put("extrusionUseGradient", extrusionUseGradient)
        obj.put("extrusionSimulateLighting", extrusionSimulateLighting)
        obj.put("extrusionLightAngle", extrusionLightAngle)
        obj.put("extrusionLightIntensity", extrusionLightIntensity)
        obj.put("extrusionLightSpecular", extrusionLightSpecular)
        obj.put("bezierMaskEnabled", bezierMaskEnabled)
        obj.put("bezierMaskInvert", bezierMaskInvert)
        obj.put("bezierMaskFeather", bezierMaskFeather)
        val bMaskArr = JSONArray()
        for (node in bezierMaskNodes) {
            bMaskArr.put(node.toJson())
        }
        obj.put("bezierMaskNodes", bMaskArr)

        // Rich Text Spans
        if (textSpans.isNotEmpty()) {
            val spArr = JSONArray()
            textSpans.forEach { spArr.put(it.toJson()) }
            obj.put("textSpans", spArr)
        }

        // Photoshop RGB Tone Curves & Color Balance
        fun putCurve(key: String, pts: List<CurvePoint>) {
            if (pts.isNotEmpty()) {
                val arr = JSONArray()
                pts.forEach { arr.put(it.toJson()) }
                obj.put(key, arr)
            }
        }
        putCurve("toneCurveRgb", toneCurveRgb)
        putCurve("toneCurveR", toneCurveR)
        putCurve("toneCurveG", toneCurveG)
        putCurve("toneCurveB", toneCurveB)
        if (!colorBalanceShadows.isNeutral()) obj.put("colorBalanceShadows", colorBalanceShadows.toJson())
        if (!colorBalanceMidtones.isNeutral()) obj.put("colorBalanceMidtones", colorBalanceMidtones.toJson())
        if (!colorBalanceHighlights.isNeutral()) obj.put("colorBalanceHighlights", colorBalanceHighlights.toJson())

        if (meshGradient != null) obj.put("meshGradient", meshGradient.toJson())
        if (patternFill != null) obj.put("patternFill", patternFill.toJson())
        if (customWidthStops.isNotEmpty()) {
            val wArr = JSONArray()
            customWidthStops.forEach { wArr.put(it.toJson()) }
            obj.put("customWidthStops", wArr)
        }
        if (grainAmount > 0f) obj.put("grainAmount", grainAmount.toDouble())
        if (sharpenAmount > 0f) obj.put("sharpenAmount", sharpenAmount.toDouble())
        if (motionBlurRadius > 0f) {
            obj.put("motionBlurRadius", motionBlurRadius.toDouble())
            obj.put("motionBlurAngle", motionBlurAngle.toDouble())
        }
        if (radialBlurAmount > 0f) obj.put("radialBlurAmount", radialBlurAmount.toDouble())
        if (tagColor != 0) obj.put("tagColor", tagColor)

        // Photoshop & Illustrator Shape & Character Customization
        if (unlinkCorners) {
            obj.put("unlinkCorners", true)
            obj.put("cornerRadiusTL", cornerRadiusTL.toDouble())
            obj.put("cornerRadiusTR", cornerRadiusTR.toDouble())
            obj.put("cornerRadiusBR", cornerRadiusBR.toDouble())
            obj.put("cornerRadiusBL", cornerRadiusBL.toDouble())
        }
        if (kotlin.math.abs(startAngle) > 0.01f) obj.put("startAngle", startAngle.toDouble())
        if (kotlin.math.abs(sweepAngle - 360f) > 0.01f) obj.put("sweepAngle", sweepAngle.toDouble())
        if (!pieClosed) obj.put("pieClosed", false)
        if (vertexRounding > 0.01f) obj.put("vertexRounding", vertexRounding.toDouble())
        if (kotlin.math.abs(skewX) > 0.01f) obj.put("skewX", skewX.toDouble())
        if (kotlin.math.abs(skewY) > 0.01f) obj.put("skewY", skewY.toDouble())
        if (textCase != TextCaseMode.NORMAL) obj.put("textCase", textCase.name)
        if (kotlin.math.abs(textScaleX - 1f) > 0.01f) obj.put("textScaleX", textScaleX.toDouble())
        if (kotlin.math.abs(textScaleY - 1f) > 0.01f) obj.put("textScaleY", textScaleY.toDouble())
        if (kotlin.math.abs(baselineShift) > 0.01f) obj.put("baselineShift", baselineShift.toDouble())

        // Clipping Mattes, Gradient/Pattern Overlays, Chroma Key Spill & Offline Filters
        if (clipToBelow) obj.put("clipToBelow", true)
        if (clippingMatteMode != ClippingMatteMode.ALPHA_MATTE) obj.put("clippingMatteMode", clippingMatteMode.name)
        if (gradientOverlayEnabled) {
            obj.put("gradientOverlayEnabled", true)
            obj.put("gradientOverlayType", gradientOverlayType.name)
            obj.put("gradientOverlayStartColor", gradientOverlayStartColor)
            obj.put("gradientOverlayEndColor", gradientOverlayEndColor)
            obj.put("gradientOverlayAngle", gradientOverlayAngle.toDouble())
            obj.put("gradientOverlayOpacity", gradientOverlayOpacity.toDouble())
            obj.put("gradientOverlayBlendMode", gradientOverlayBlendMode.name)
        }
        if (patternOverlayEnabled) {
            obj.put("patternOverlayEnabled", true)
            obj.put("patternOverlayMotif", patternOverlayMotif.name)
            obj.put("patternOverlayColor", patternOverlayColor)
            obj.put("patternOverlayScale", patternOverlayScale.toDouble())
            obj.put("patternOverlayOpacity", patternOverlayOpacity.toDouble())
            obj.put("patternOverlayBlendMode", patternOverlayBlendMode.name)
        }
        if (eraseColorContiguous) obj.put("eraseColorContiguous", true)
        if (kotlin.math.abs(eraseColorSpillSuppression - 0.35f) > 0.01f) {
            obj.put("eraseColorSpillSuppression", eraseColorSpillSuppression.toDouble())
        }
        if (kotlin.math.abs(filterCellSize - 12f) > 0.01f) obj.put("filterCellSize", filterCellSize.toDouble())
        if (kotlin.math.abs(filterAngle - 45f) > 0.01f) obj.put("filterAngle", filterAngle.toDouble())
        if (kotlin.math.abs(aberrationShiftPx - 8f) > 0.01f) obj.put("aberrationShiftPx", aberrationShiftPx.toDouble())
        if (!proStyle.isDefault()) obj.put("proStyle", proStyle.toJson())
        if (!shapeParams.isDefault()) obj.put("shapeParams", shapeParams.toJson())
        if (!snapseed.isDefault()) obj.put("snapseed", snapseed.toJson())

        return obj
    }

    companion object {
        fun fromJson(obj: JSONObject): DesignLayer {
            val childIdsList = mutableListOf<String>()
            val cArr = obj.optJSONArray("childIds")
            if (cArr != null) {
                for (i in 0 until cArr.length()) {
                    childIdsList.add(cArr.getString(i))
                }
            }

            val pathNodesList = mutableListOf<PathShapeNode>()
            val nArr = obj.optJSONArray("pathNodes")
            if (nArr != null) {
                for (i in 0 until nArr.length()) {
                    pathNodesList.add(PathShapeNode.fromJson(nArr.getJSONObject(i)))
                }
            }

            val eraserList = mutableListOf<EraserStroke>()
            val eArr = obj.optJSONArray("eraserPaths")
            if (eArr != null) {
                for (i in 0 until eArr.length()) {
                    eraserList.add(EraserStroke.fromJson(eArr.getJSONObject(i)))
                }
            }

            val stopsList = mutableListOf<GradientStop>()
            val sArr = obj.optJSONArray("gradientStops")
            if (sArr != null) {
                for (i in 0 until sArr.length()) {
                    stopsList.add(GradientStop.fromJson(sArr.getJSONObject(i)))
                }
            }

            val bezierMaskList = mutableListOf<PathShapeNode>()
            val bmArr = obj.optJSONArray("bezierMaskNodes")
            if (bmArr != null) {
                for (i in 0 until bmArr.length()) {
                    bezierMaskList.add(PathShapeNode.fromJson(bmArr.getJSONObject(i)))
                }
            }

            val textSpansList = mutableListOf<TextStyleSpan>()
            val tsArr = obj.optJSONArray("textSpans")
            if (tsArr != null) {
                for (i in 0 until tsArr.length()) {
                    textSpansList.add(TextStyleSpan.fromJson(tsArr.getJSONObject(i)))
                }
            }

            fun parseCurve(key: String): List<CurvePoint> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return List(arr.length()) { i -> CurvePoint.fromJson(arr.getJSONObject(i)) }
            }

            val parsedType = LayerType.valueOf(obj.getString("type"))
            return DesignLayer(
                id = obj.getString("id"),
                name = obj.getString("name"),
                type = parsedType,
                visible = obj.optBoolean("visible", true),
                locked = obj.optBoolean("locked", false),
                isGroup = obj.optBoolean("isGroup", false),
                groupId = if (obj.isNull("groupId")) null else obj.optString("groupId"),
                childIds = childIdsList,
                clipToGroup = obj.optBoolean("clipToGroup", false),

                x = obj.optDouble("x", 0.0).toFloat(),
                y = obj.optDouble("y", 0.0).toFloat(),
                width = obj.optDouble("width", 150.0).toFloat(),
                height = obj.optDouble("height", 150.0).toFloat(),
                rotation = obj.optDouble("rotation", 0.0).toFloat(),
                scaleX = obj.optDouble("scaleX", 1.0).toFloat(),
                scaleY = obj.optDouble("scaleY", 1.0).toFloat(),
                opacity = obj.optDouble("opacity", 1.0).toFloat(),
                pivotX = obj.optDouble("pivotX", 0.5).toFloat(),
                pivotY = obj.optDouble("pivotY", 0.5).toFloat(),

                blendMode = runCatching {
                    CustomBlendMode.valueOf(obj.optString("blendMode", CustomBlendMode.NORMAL.name))
                }.getOrDefault(CustomBlendMode.NORMAL),
                fillType = runCatching {
                    FillType.valueOf(obj.optString("fillType", FillType.SOLID.name))
                }.getOrDefault(FillType.SOLID),
                fillColor = obj.optInt("fillColor", 0xFF263CD9.toInt()),
                fillColorEnd = obj.optInt("fillColorEnd", 0xFF3D5AFE.toInt()),
                fillGradientAngle = obj.optDouble("fillGradientAngle", 0.0).toFloat(),
                strokeColor = obj.optInt("strokeColor", 0),
                strokeWidth = obj.optDouble("strokeWidth", 0.0).toFloat(),
                cornerRadius = obj.optDouble("cornerRadius", 0.0).toFloat(),
                cornerStyle = CornerStyle.valueOf(obj.optString("cornerStyle", CornerStyle.ROUNDED.name)),
                fillEnabled = obj.optBoolean("fillEnabled", true),

                text = obj.optString("text", "Double Tap to Edit"),
                textSize = obj.optDouble("textSize", 40.0).toFloat(),
                letterSpacing = obj.optDouble("letterSpacing", 0.0).toFloat(),
                fontName = obj.optString("fontName", "Inter"),
                isBold = obj.optBoolean("isBold", false),
                isItalic = obj.optBoolean("isItalic", false),
                textAlignment = TextAlignment.valueOf(obj.optString("textAlignment", TextAlignment.CENTER.name)),
                curveValue = obj.optDouble("curveValue", 0.0).toFloat(),
                warpType = WarpType.valueOf(obj.optString("warpType", WarpType.NONE.name)),
                warpValue = obj.optDouble("warpValue", 0.0).toFloat(),

                is3DEnabled = obj.optBoolean("is3DEnabled", false),
                depth3D = obj.optDouble("depth3D", 30.0).toFloat(),
                color3D = obj.optInt("color3D", 0xFF311B92.toInt()),
                darkenExtrusion3D = obj.optDouble("darkenExtrusion3D", 0.3).toFloat(),

                embossEnabled = obj.optBoolean("embossEnabled", false),
                embossIntensity = obj.optDouble("embossIntensity", 50.0).toFloat(),
                embossAmbient = obj.optDouble("embossAmbient", 30.0).toFloat(),
                embossBevel = obj.optDouble("embossBevel", 8.0).toFloat(),
                embossAngle = obj.optDouble("embossAngle", 135.0).toFloat(),

                polygonSides = obj.optInt("polygonSides", 6),
                innerRadiusRatio = obj.optDouble("innerRadiusRatio", 0.4).toFloat(),
                teethCount = obj.optInt("teethCount", 12),
                toothDepthRatio = obj.optDouble("toothDepthRatio", 0.25).toFloat(),
                holeRadiusRatio = obj.optDouble("holeRadiusRatio", 0.4).toFloat(),
                scallopCount = obj.optInt("scallopCount", 8),
                puffiness = obj.optDouble("puffiness", 0.6).toFloat(),

                pathNodes = pathNodesList,
                pathClosed = obj.optBoolean("pathClosed", false),

                imageAssetUri = if (obj.isNull("imageAssetUri")) null else obj.optString("imageAssetUri"),
                cropLeft = obj.optDouble("cropLeft", 0.0).toFloat(),
                cropTop = obj.optDouble("cropTop", 0.0).toFloat(),
                cropRight = obj.optDouble("cropRight", 1.0).toFloat(),
                cropBottom = obj.optDouble("cropBottom", 1.0).toFloat(),
                eraserPaths = eraserList,

                shaderFXType = ShaderFXType.valueOf(obj.optString("shaderFXType", ShaderFXType.NONE.name)),
                shaderFXIntensity = obj.optDouble("shaderFXIntensity", 0.5).toFloat(),

                // Custom properties deserialization
                eraseColorEnabled = obj.optBoolean("eraseColorEnabled", false),
                eraseColor = obj.optInt("eraseColor", 0),
                eraseColorTolerance = obj.optDouble("eraseColorTolerance", 15.0).toFloat(),
                isClippingMask = obj.optBoolean("isClippingMask", false),

                // Aspect Ratio deserialization (photos default locked; shapes/text default unlocked)
                aspectLocked = obj.optBoolean("aspectLocked", parsedType == LayerType.IMAGE),

                // Chroma trail deserialization
                chromaTrailEnabled = obj.optBoolean("chromaTrailEnabled", false),
                chromaColor1 = obj.optInt("chromaColor1", 0xFF101935.toInt()),
                chromaColor2 = obj.optInt("chromaColor2", 0xFFE91E63.toInt()),
                chromaColor3 = obj.optInt("chromaColor3", 0xFFFFC107.toInt()),
                chromaTrailDepth = obj.optDouble("chromaTrailDepth", 80.0).toFloat(),
                chromaTrailAngle = obj.optDouble("chromaTrailAngle", 45.0).toFloat(),
                chromaTrailPoints = obj.optInt("chromaTrailPoints", 5),
                chromaTrailSmooth = obj.optBoolean("chromaTrailSmooth", true),

                // Composite & Multi-dimension properties deserialization
                booleanOp = if (obj.isNull("booleanOp")) null else obj.optString("booleanOp"),
                textureType = obj.optString("textureType", "stripes"),
                textureScale = obj.optDouble("textureScale", 1.0).toFloat(),
                rotation3dX = obj.optDouble("rotation3dX", 0.0).toFloat(),
                rotation3dY = obj.optDouble("rotation3dY", 0.0).toFloat(),
                rotation3dZ = obj.optDouble("rotation3dZ", 0.0).toFloat(),
                quadTopLeftX = obj.optDouble("quadTopLeftX", 0.0).toFloat(),
                quadTopLeftY = obj.optDouble("quadTopLeftY", 0.0).toFloat(),
                quadTopRightX = obj.optDouble("quadTopRightX", 0.0).toFloat(),
                quadTopRightY = obj.optDouble("quadTopRightY", 0.0).toFloat(),
                quadBottomRightX = obj.optDouble("quadBottomRightX", 0.0).toFloat(),
                quadBottomRightY = obj.optDouble("quadBottomRightY", 0.0).toFloat(),
                quadBottomLeftX = obj.optDouble("quadBottomLeftX", 0.0).toFloat(),
                quadBottomLeftY = obj.optDouble("quadBottomLeftY", 0.0).toFloat(),
                showPerspectiveGrid = obj.optBoolean("showPerspectiveGrid", false),

                // PixelLab Typography Enhancements
                lineSpacing = obj.optDouble("lineSpacing", 1.2).toFloat(),
                isUnderline = obj.optBoolean("isUnderline", false),
                isStrikethrough = obj.optBoolean("isStrikethrough", false),
                textBgEnabled = obj.optBoolean("textBgEnabled", false),
                textBgColor = obj.optInt("textBgColor", 0xFF1A1C2E.toInt()),
                textBgPaddingLeft = obj.optDouble("textBgPaddingLeft", 14.0).toFloat(),
                textBgPaddingRight = obj.optDouble("textBgPaddingRight", 14.0).toFloat(),
                textBgPaddingTop = obj.optDouble("textBgPaddingTop", 8.0).toFloat(),
                textBgPaddingBottom = obj.optDouble("textBgPaddingBottom", 8.0).toFloat(),
                textBgCornerRadius = obj.optDouble("textBgCornerRadius", 10.0).toFloat(),

                // PixelLab Custom Photo Texture Fill
                textureImageUri = if (obj.isNull("textureImageUri")) null else obj.optString("textureImageUri"),

                // PixelLab Drop Shadow
                shadowEnabled = obj.optBoolean("shadowEnabled", false),
                shadowColor = obj.optInt("shadowColor", 0xAA000000.toInt()),
                shadowBlur = obj.optDouble("shadowBlur", 12.0).toFloat(),
                shadowOffsetX = obj.optDouble("shadowOffsetX", 6.0).toFloat(),
                shadowOffsetY = obj.optDouble("shadowOffsetY", 8.0).toFloat(),
                shadowOuterGlow = obj.optBoolean("shadowOuterGlow", false),

                // PixelLab Inner Shadow
                innerShadowEnabled = obj.optBoolean("innerShadowEnabled", false),
                innerShadowColor = obj.optInt("innerShadowColor", 0xAA000000.toInt()),
                innerShadowBlur = obj.optDouble("innerShadowBlur", 8.0).toFloat(),
                innerShadowOffsetX = obj.optDouble("innerShadowOffsetX", 3.0).toFloat(),
                innerShadowOffsetY = obj.optDouble("innerShadowOffsetY", 3.0).toFloat(),

                // PixelLab 3D Extrusion & 3D Floor Shadow
                extrusionMode = runCatching {
                    ExtrusionMode.valueOf(obj.optString("extrusionMode", ExtrusionMode.OBLIQUE.name))
                }.getOrDefault(ExtrusionMode.OBLIQUE),
                extrusionAngle = obj.optDouble("extrusionAngle", 45.0).toFloat(),
                extrusionAutoColor = obj.optBoolean("extrusionAutoColor", false),
                shadow3DEnabled = obj.optBoolean("shadow3DEnabled", false),
                shadow3DOpacity = obj.optDouble("shadow3DOpacity", 0.55).toFloat(),
                shadow3DBlur = obj.optDouble("shadow3DBlur", 16.0).toFloat(),
                shadow3DExpand = obj.optDouble("shadow3DExpand", 1.0).toFloat(),
                shadow3DOffsetY = obj.optDouble("shadow3DOffsetY", 18.0).toFloat(),

                // PixelLab Emboss Specular
                embossSpecular = obj.optDouble("embossSpecular", 50.0).toFloat(),

                // PixelLab Reflection
                reflectionEnabled = obj.optBoolean("reflectionEnabled", false),
                reflectionOffset = obj.optDouble("reflectionOffset", 8.0).toFloat(),
                reflectionOpacity = obj.optDouble("reflectionOpacity", 0.45).toFloat(),

                // PixelLab Color Filters
                filterHue = obj.optDouble("filterHue", 0.0).toFloat(),
                filterSaturation = obj.optDouble("filterSaturation", 1.0).toFloat(),
                filterBrightness = obj.optDouble("filterBrightness", 0.0).toFloat(),
                filterContrast = obj.optDouble("filterContrast", 1.0).toFloat(),

                // PixelLab Erase Color Smooth Edges
                eraseColorSmoothness = obj.optDouble("eraseColorSmoothness", 10.0).toFloat(),

                // Illustrator Multi-Stop Gradient
                gradientStops = stopsList,
                gradientCenterX = obj.optDouble("gradientCenterX", 0.5).toFloat().coerceIn(0f, 1f),
                gradientCenterY = obj.optDouble("gradientCenterY", 0.5).toFloat().coerceIn(0f, 1f),
                gradientRadiusScale = obj.optDouble("gradientRadiusScale", 0.67).toFloat().coerceIn(0.15f, 1.6f),

                // Illustrator Pro Stroke & Double Outline
                strokeCap = runCatching {
                    StrokeCapStyle.valueOf(obj.optString("strokeCap", StrokeCapStyle.ROUND.name))
                }.getOrDefault(StrokeCapStyle.ROUND),
                strokeJoin = runCatching {
                    StrokeJoinStyle.valueOf(obj.optString("strokeJoin", StrokeJoinStyle.ROUND.name))
                }.getOrDefault(StrokeJoinStyle.ROUND),
                strokeAlignment = runCatching {
                    StrokeAlignMode.valueOf(obj.optString("strokeAlignment", StrokeAlignMode.CENTER.name))
                }.getOrDefault(StrokeAlignMode.CENTER),
                strokeDashLength = obj.optDouble("strokeDashLength", 0.0).toFloat(),
                strokeDashGap = obj.optDouble("strokeDashGap", 0.0).toFloat(),
                strokeDashOffset = obj.optDouble("strokeDashOffset", 0.0).toFloat(),
                outerStrokeEnabled = obj.optBoolean("outerStrokeEnabled", false),
                outerStrokeColor = obj.optInt("outerStrokeColor", 0xFFFFFFFF.toInt()),
                outerStrokeWidth = obj.optDouble("outerStrokeWidth", 8.0).toFloat(),

                // Photoshop Layer Blur & Color Overlay
                gaussianBlurRadius = obj.optDouble("gaussianBlurRadius", 0.0).toFloat(),
                colorOverlayEnabled = obj.optBoolean("colorOverlayEnabled", false),
                colorOverlayColor = obj.optInt("colorOverlayColor", 0xFF263CD9.toInt()),
                colorOverlayOpacity = obj.optDouble("colorOverlayOpacity", 0.5).toFloat(),

                // Photoshop Non-Destructive Adjustments
                adjExposure = obj.optDouble("adjExposure", 0.0).toFloat(),
                adjTemperature = obj.optDouble("adjTemperature", 0.0).toFloat(),
                adjTint = obj.optDouble("adjTint", 0.0).toFloat(),
                adjVibrance = obj.optDouble("adjVibrance", 0.0).toFloat(),
                levelsBlack = obj.optDouble("levelsBlack", 0.0).toFloat(),
                levelsGamma = obj.optDouble("levelsGamma", 1.0).toFloat(),
                levelsWhite = obj.optDouble("levelsWhite", 255.0).toFloat(),
                vignetteStrength = obj.optDouble("vignetteStrength", 0.0).toFloat(),
                vignetteRadius = obj.optDouble("vignetteRadius", 0.75).toFloat(),

                // Photoshop Creative Filters
                creativeFilterType = runCatching {
                    CreativeFilterType.valueOf(obj.optString("creativeFilterType", CreativeFilterType.NONE.name))
                }.getOrDefault(CreativeFilterType.NONE),
                posterizeLevels = obj.optInt("posterizeLevels", 6),
                thresholdValue = obj.optInt("thresholdValue", 128),
                duotoneShadowColor = obj.optInt("duotoneShadowColor", 0xFF141E46.toInt()),
                duotoneHighlightColor = obj.optInt("duotoneHighlightColor", 0xFFFFD93D.toInt()),

                // Photoshop Non-Destructive Layer Mask
                maskEnabled = obj.optBoolean("maskEnabled", true),
                maskInverted = obj.optBoolean("maskInverted", false),
                maskFeather = obj.optDouble("maskFeather", 0.0).toFloat(),

                // Compound Path Fill Rule
                pathFillRule = runCatching {
                    PathFillRule.valueOf(obj.optString("pathFillRule", PathFillRule.NON_ZERO.name))
                }.getOrDefault(PathFillRule.NON_ZERO),

                // Illustrator Type on Path & Envelope Warp
                textPathLayerId = if (obj.isNull("textPathLayerId")) null else obj.optString("textPathLayerId").takeIf { it.isNotEmpty() },
                textPathPreset = runCatching {
                    TextPathPreset.valueOf(obj.optString("textPathPreset", TextPathPreset.NONE.name))
                }.getOrDefault(TextPathPreset.NONE),
                textPathOffset = obj.optDouble("textPathOffset", 0.0).toFloat(),
                textPathFlipSide = obj.optBoolean("textPathFlipSide", false),
                envelopeWarpType = runCatching {
                    EnvelopeWarpType.valueOf(obj.optString("envelopeWarpType", EnvelopeWarpType.NONE.name))
                }.getOrDefault(EnvelopeWarpType.NONE),
                envelopeBend = obj.optDouble("envelopeBend", 0.0).toFloat(),
                envelopeDistortH = obj.optDouble("envelopeDistortH", 0.0).toFloat(),
                envelopeDistortV = obj.optDouble("envelopeDistortV", 0.0).toFloat(),

                // Illustrator Variable Stroke & Calligraphic Brush
                strokeWidthProfile = runCatching {
                    StrokeWidthProfile.valueOf(obj.optString("strokeWidthProfile", StrokeWidthProfile.UNIFORM.name))
                }.getOrDefault(StrokeWidthProfile.UNIFORM),
                brushNibType = runCatching {
                    BrushNibType.valueOf(obj.optString("brushNibType", BrushNibType.STANDARD.name))
                }.getOrDefault(BrushNibType.STANDARD),
                brushAngle = obj.optDouble("brushAngle", 45.0).toFloat(),
                brushRoundness = obj.optDouble("brushRoundness", 0.35).toFloat(),

                // Illustrator Global Swatches & Live Symbols
                fillSwatchId = if (obj.isNull("fillSwatchId")) null else obj.optString("fillSwatchId").takeIf { it.isNotEmpty() },
                strokeSwatchId = if (obj.isNull("strokeSwatchId")) null else obj.optString("strokeSwatchId").takeIf { it.isNotEmpty() },
                symbolMasterId = if (obj.isNull("symbolMasterId")) null else obj.optString("symbolMasterId").takeIf { it.isNotEmpty() },

                // PixelLab 1:1 Padding, 3D Lighting, Bezier In/Out Mask
                textPaddingLeft = obj.optDouble("textPaddingLeft", 0.0).toFloat(),
                textPaddingRight = obj.optDouble("textPaddingRight", 0.0).toFloat(),
                extrusionColorEnd = obj.optInt("extrusionColorEnd", 0xFF12082A.toInt()),
                extrusionUseGradient = obj.optBoolean("extrusionUseGradient", false),
                extrusionSimulateLighting = obj.optBoolean("extrusionSimulateLighting", false),
                extrusionLightAngle = obj.optDouble("extrusionLightAngle", 135.0).toFloat(),
                extrusionLightIntensity = obj.optDouble("extrusionLightIntensity", 75.0).toFloat(),
                extrusionLightSpecular = obj.optDouble("extrusionLightSpecular", 55.0).toFloat(),
                bezierMaskEnabled = obj.optBoolean("bezierMaskEnabled", false),
                bezierMaskInvert = obj.optBoolean("bezierMaskInvert", false),
                bezierMaskNodes = bezierMaskList,
                bezierMaskFeather = obj.optDouble("bezierMaskFeather", 0.0).toFloat(),

                // Rich Text Spans
                textSpans = textSpansList,

                // Photoshop RGB Tone Curves & Color Balance
                toneCurveRgb = parseCurve("toneCurveRgb"),
                toneCurveR = parseCurve("toneCurveR"),
                toneCurveG = parseCurve("toneCurveG"),
                toneCurveB = parseCurve("toneCurveB"),
                colorBalanceShadows = ColorBalanceTriple.fromJson(obj.optJSONObject("colorBalanceShadows")),
                colorBalanceMidtones = ColorBalanceTriple.fromJson(obj.optJSONObject("colorBalanceMidtones")),
                colorBalanceHighlights = ColorBalanceTriple.fromJson(obj.optJSONObject("colorBalanceHighlights")),

                meshGradient = MeshGradientData.fromJson(obj.optJSONObject("meshGradient")),
                patternFill = PatternFillData.fromJson(obj.optJSONObject("patternFill")),
                customWidthStops = obj.optJSONArray("customWidthStops")?.let { arr ->
                    List(arr.length()) { i -> WidthStop.fromJson(arr.getJSONObject(i)) }
                } ?: emptyList(),
                grainAmount = obj.optDouble("grainAmount", 0.0).toFloat().coerceIn(0f, 100f),
                sharpenAmount = obj.optDouble("sharpenAmount", 0.0).toFloat().coerceIn(0f, 100f),
                motionBlurRadius = obj.optDouble("motionBlurRadius", 0.0).toFloat().coerceIn(0f, 40f),
                motionBlurAngle = obj.optDouble("motionBlurAngle", 0.0).toFloat(),
                radialBlurAmount = obj.optDouble("radialBlurAmount", 0.0).toFloat().coerceIn(0f, 40f),
                tagColor = obj.optInt("tagColor", 0),
                unlinkCorners = obj.optBoolean("unlinkCorners", false),
                cornerRadiusTL = obj.optDouble("cornerRadiusTL", obj.optDouble("cornerRadius", 0.0)).toFloat().coerceAtLeast(0f),
                cornerRadiusTR = obj.optDouble("cornerRadiusTR", obj.optDouble("cornerRadius", 0.0)).toFloat().coerceAtLeast(0f),
                cornerRadiusBR = obj.optDouble("cornerRadiusBR", obj.optDouble("cornerRadius", 0.0)).toFloat().coerceAtLeast(0f),
                cornerRadiusBL = obj.optDouble("cornerRadiusBL", obj.optDouble("cornerRadius", 0.0)).toFloat().coerceAtLeast(0f),
                startAngle = obj.optDouble("startAngle", 0.0).toFloat().coerceIn(-360f, 360f),
                sweepAngle = obj.optDouble("sweepAngle", 360.0).toFloat().coerceIn(5f, 360f),
                pieClosed = obj.optBoolean("pieClosed", true),
                vertexRounding = obj.optDouble("vertexRounding", 0.0).toFloat().coerceIn(0f, 80f),
                skewX = obj.optDouble("skewX", 0.0).toFloat().coerceIn(-65f, 65f),
                skewY = obj.optDouble("skewY", 0.0).toFloat().coerceIn(-65f, 65f),
                textCase = runCatching {
                    TextCaseMode.valueOf(obj.optString("textCase", TextCaseMode.NORMAL.name))
                }.getOrDefault(TextCaseMode.NORMAL),
                textScaleX = obj.optDouble("textScaleX", 1.0).toFloat().coerceIn(0.4f, 2.5f),
                textScaleY = obj.optDouble("textScaleY", 1.0).toFloat().coerceIn(0.4f, 2.5f),
                baselineShift = obj.optDouble("baselineShift", 0.0).toFloat().coerceIn(-120f, 120f),
                overlayAndMatte = LayerOverlayAndMatteConfig(
                    clipToBelow = obj.optBoolean("clipToBelow", false),
                    clippingMatteMode = runCatching {
                        ClippingMatteMode.valueOf(obj.optString("clippingMatteMode", ClippingMatteMode.ALPHA_MATTE.name))
                    }.getOrDefault(ClippingMatteMode.ALPHA_MATTE),
                    gradientOverlayEnabled = obj.optBoolean("gradientOverlayEnabled", false),
                    gradientOverlayType = runCatching {
                        FillType.valueOf(obj.optString("gradientOverlayType", FillType.LINEAR_GRADIENT.name))
                    }.getOrDefault(FillType.LINEAR_GRADIENT),
                    gradientOverlayStartColor = obj.optInt("gradientOverlayStartColor", 0xFF3D5AFE.toInt()),
                    gradientOverlayEndColor = obj.optInt("gradientOverlayEndColor", 0xFFFF4081.toInt()),
                    gradientOverlayAngle = obj.optDouble("gradientOverlayAngle", 45.0).toFloat(),
                    gradientOverlayOpacity = obj.optDouble("gradientOverlayOpacity", 0.65).toFloat().coerceIn(0f, 1f),
                    gradientOverlayBlendMode = runCatching {
                        CustomBlendMode.valueOf(obj.optString("gradientOverlayBlendMode", CustomBlendMode.OVERLAY.name))
                    }.getOrDefault(CustomBlendMode.OVERLAY),
                    patternOverlayEnabled = obj.optBoolean("patternOverlayEnabled", false),
                    patternOverlayMotif = runCatching {
                        PatternMotif.valueOf(obj.optString("patternOverlayMotif", PatternMotif.DOTS.name))
                    }.getOrDefault(PatternMotif.DOTS),
                    patternOverlayColor = obj.optInt("patternOverlayColor", 0xFFFFFFFF.toInt()),
                    patternOverlayScale = obj.optDouble("patternOverlayScale", 1.0).toFloat().coerceIn(0.25f, 4f),
                    patternOverlayOpacity = obj.optDouble("patternOverlayOpacity", 0.45).toFloat().coerceIn(0f, 1f),
                    patternOverlayBlendMode = runCatching {
                        CustomBlendMode.valueOf(obj.optString("patternOverlayBlendMode", CustomBlendMode.OVERLAY.name))
                    }.getOrDefault(CustomBlendMode.OVERLAY),
                    eraseColorContiguous = obj.optBoolean("eraseColorContiguous", false),
                    eraseColorSpillSuppression = obj.optDouble("eraseColorSpillSuppression", 0.35).toFloat().coerceIn(0f, 1f),
                    filterCellSize = obj.optDouble("filterCellSize", 12.0).toFloat().coerceIn(4f, 64f),
                    filterAngle = obj.optDouble("filterAngle", 45.0).toFloat().coerceIn(0f, 180f),
                    aberrationShiftPx = obj.optDouble("aberrationShiftPx", 8.0).toFloat().coerceIn(0f, 40f),
                    proStyle = LayerProWarpAndStyleConfig.fromJson(obj.optJSONObject("proStyle")),
                    shapeParams = ShapeParamConfig.fromJson(obj.optJSONObject("shapeParams")),
                    snapseed = SnapseedLayerConfig.fromJson(obj.optJSONObject("snapseed"))
                )
            )
        }
    }
}
