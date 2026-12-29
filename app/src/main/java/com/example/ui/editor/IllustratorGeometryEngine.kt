package com.example.ui.editor

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Region
import com.example.data.model.*
import com.example.ui.canvas.ShapeMath
import java.util.UUID
import kotlin.math.*

/**
 * Pure Kotlin Adobe Illustrator Geometry Engine:
 * 1. Type on a Path (presets: Circle, Arc, Wave, Spiral + custom bound Path layers)
 * 2. Parametric Envelope Warp Distort (Arc, Arch, Bulge, Flag, Fish, Wave, Squeeze)
 * 3. Offset Path (miter/round/bevel outward expansion & inward contraction)
 * 4. Outline Stroke to Editable Filled Path (including variable-width & calligraphic ribbons)
 * 5. Calligraphic Brushes & Variable Stroke Width Ribbons
 * 6. Object Blend Tool (multi-step path shape & color morphing)
 * 7. Scissors Path Splitter (split path at tapped point)
 * 8. Knife Freehand Path Slicer (slice closed shape/path into 2 independent pieces)
 */
object IllustratorGeometryEngine {

    data class Pt(val x: Float, val y: Float)

    // -------------------------------------------------------------------------
    // 1. TYPE ON A PATH PRESET CURVE BUILDER
    // -------------------------------------------------------------------------

    fun buildPresetTextPath(preset: TextPathPreset, w: Float, h: Float, flipSide: Boolean = false): Path {
        val path = Path()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = (minOf(w, h) * 0.42f).coerceAtLeast(24f)
        when (preset) {
            TextPathPreset.CIRCLE -> {
                val rect = RectF(cx - r, cy - r, cx + r, cy + r)
                if (!flipSide) {
                    path.addArc(rect, 180f, 359.5f)
                } else {
                    path.addArc(rect, 180f, -359.5f)
                }
            }
            TextPathPreset.ARC -> {
                val arcR = (w * 0.55f).coerceAtLeast(40f)
                val rect = if (!flipSide) {
                    RectF(cx - arcR, cy - arcR * 0.3f, cx + arcR, cy + arcR * 1.7f)
                } else {
                    RectF(cx - arcR, cy - arcR * 1.7f, cx + arcR, cy + arcR * 0.3f)
                }
                if (!flipSide) {
                    path.addArc(rect, 200f, 140f)
                } else {
                    path.addArc(rect, 160f, -140f)
                }
            }
            TextPathPreset.WAVE -> {
                val amp = (h * 0.28f).coerceIn(12f, 80f) * if (flipSide) -1f else 1f
                path.moveTo(0f, cy)
                path.cubicTo(w * 0.25f, cy - amp * 2f, w * 0.35f, cy - amp * 2f, w * 0.5f, cy)
                path.cubicTo(w * 0.65f, cy + amp * 2f, w * 0.75f, cy + amp * 2f, w, cy)
            }
            TextPathPreset.SPIRAL -> {
                val turns = 1.6f
                val steps = 72
                val dir = if (flipSide) -1f else 1f
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val angle = t * turns * 2.0 * Math.PI * dir - Math.PI
                    val rad = r * (0.28f + 0.78f * t)
                    val x = cx + cos(angle).toFloat() * rad
                    val y = cy + sin(angle).toFloat() * rad
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
            }
            TextPathPreset.NONE -> {
                path.moveTo(0f, cy)
                path.lineTo(w, cy)
            }
        }
        return path
    }

    // -------------------------------------------------------------------------
    // 2. PARAMETRIC ENVELOPE WARP DISTORT
    // -------------------------------------------------------------------------

    fun deformPointByEnvelope(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        warpType: EnvelopeWarpType,
        bend: Float,       // -1f..1f
        distortH: Float,   // -1f..1f
        distortV: Float    // -1f..1f
    ): Pt {
        if (warpType == EnvelopeWarpType.NONE) return Pt(x, y)
        val safeW = w.coerceAtLeast(1f)
        val safeH = h.coerceAtLeast(1f)
        // Normalized coordinates u, v in [-1, 1]
        var u = (x / safeW) * 2f - 1f
        var v = (y / safeH) * 2f - 1f

        val b = bend.coerceIn(-1f, 1f)
        val dh = distortH.coerceIn(-1f, 1f)
        val dv = distortV.coerceIn(-1f, 1f)

        // Apply horizontal & vertical perspective/taper distortion first
        val vScale = (1f + dh * u * 0.45f).coerceIn(0.25f, 1.85f)
        val uScale = (1f + dv * v * 0.45f).coerceIn(0.25f, 1.85f)
        u *= uScale
        v *= vScale

        var outU = u
        var outV = v

        when (warpType) {
            EnvelopeWarpType.ARC -> {
                val angle = u * b * 1.15f
                val radius = if (abs(b) > 0.02f) 1.5f / abs(b) else 100f
                if (abs(b) > 0.02f) {
                    val sign = if (b >= 0f) 1f else -1f
                    val rLocal = radius - sign * v * 0.55f
                    outU = sin(angle) * rLocal * sign
                    outV = sign * (radius - cos(angle) * rLocal)
                }
            }
            EnvelopeWarpType.ARC_LOWER -> {
                val bottomWeight = ((v + 1f) * 0.5f).coerceIn(0f, 1f)
                outV = v + b * (1f - u * u) * bottomWeight * 0.85f
            }
            EnvelopeWarpType.ARC_UPPER -> {
                val topWeight = ((1f - v) * 0.5f).coerceIn(0f, 1f)
                outV = v - b * (1f - u * u) * topWeight * 0.85f
            }
            EnvelopeWarpType.ARCH -> {
                outV = v - b * (1f - u * u) * 0.65f
            }
            EnvelopeWarpType.BULGE -> {
                val factor = 1f + b * (1f - u * u) * 0.55f
                val factorH = 1f + b * (1f - v * v) * 0.30f
                outU = u * factorH
                outV = v * factor
            }
            EnvelopeWarpType.SHELL -> {
                val fan = 1f + b * (1f - v) * 0.35f
                outU = u * fan
                outV = v - b * (1f - u * u) * 0.45f
            }
            EnvelopeWarpType.FLAG -> {
                outV = v + sin(u * Math.PI).toFloat() * b * 0.42f
            }
            EnvelopeWarpType.FISH -> {
                val pinch = 1f + b * sin(u * Math.PI).toFloat() * 0.55f
                outV = v * pinch
            }
            EnvelopeWarpType.RISE -> {
                outV = v - u * b * 0.55f
            }
            EnvelopeWarpType.FISHEYE -> {
                val rSq = (u * u + v * v).coerceAtMost(1.5f)
                val lens = 1f - b * (1f - rSq * 0.65f) * 0.48f
                outU = u * lens
                outV = v * lens
            }
            EnvelopeWarpType.INFLATE -> {
                val puff = 1f + b * (1f - (u * u + v * v) * 0.45f) * 0.45f
                outU = u * puff
                outV = v * puff
            }
            EnvelopeWarpType.WAVE -> {
                outV = v + sin(u * Math.PI * 2.0).toFloat() * b * 0.30f
                outU = u + cos(v * Math.PI).toFloat() * b * 0.08f
            }
            EnvelopeWarpType.SQUEEZE -> {
                val pinchU = 1f - b * (1f - v * v) * 0.42f
                val pinchV = 1f - b * (1f - u * u) * 0.42f
                outU = u * pinchU
                outV = v * pinchV
            }
            EnvelopeWarpType.TWIST -> {
                val r = hypot(u, v)
                val falloff = (1f - r * 0.72f).coerceAtLeast(0f)
                val theta = b * falloff * Math.PI.toFloat() * 0.85f
                val cosT = cos(theta.toDouble()).toFloat()
                val sinT = sin(theta.toDouble()).toFloat()
                outU = u * cosT - v * sinT
                outV = u * sinT + v * cosT
            }
            EnvelopeWarpType.NONE -> {}
        }

        return Pt((outU + 1f) * 0.5f * safeW, (outV + 1f) * 0.5f * safeH)
    }

    /**
     * Deforms any vector Path by subdividing its contours and mapping vertices through the Envelope Warp field.
     */
    fun applyEnvelopeWarpToPath(
        source: Path,
        w: Float,
        h: Float,
        warpType: EnvelopeWarpType,
        bend: Float,
        distortH: Float,
        distortV: Float
    ): Path {
        if (warpType == EnvelopeWarpType.NONE) return source
        if (abs(bend) < 0.005f && abs(distortH) < 0.005f && abs(distortV) < 0.005f) return source

        val result = Path()
        result.fillType = source.fillType
        val pm = PathMeasure(source, false)
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len < 0.5f) continue
            val steps = (len / 4f).toInt().coerceIn(24, 180)
            for (i in 0..steps) {
                pm.getPosTan(len * i / steps.toFloat(), pos, null)
                val warped = deformPointByEnvelope(pos[0], pos[1], w, h, warpType, bend, distortH, distortV)
                if (i == 0) result.moveTo(warped.x, warped.y) else result.lineTo(warped.x, warped.y)
            }
            if (pm.isClosed) result.close()
        } while (pm.nextContour())
        return result
    }

    // -------------------------------------------------------------------------
    // 3. CALLIGRAPHIC BRUSHES & VARIABLE STROKE WIDTH RIBBON
    // -------------------------------------------------------------------------

    fun evaluateWidthProfileFactor(t: Float, profile: StrokeWidthProfile): Float {
        val u = t.coerceIn(0f, 1f)
        return when (profile) {
            StrokeWidthProfile.UNIFORM -> 1f
            StrokeWidthProfile.TAPER_BOTH -> (sin(u * Math.PI).toFloat()).coerceAtLeast(0.08f)
            StrokeWidthProfile.TAPER_END -> (1f - u * 0.92f).coerceAtLeast(0.08f)
            StrokeWidthProfile.DIAMOND -> (1f - abs(u * 2f - 1f)).coerceAtLeast(0.10f)
            StrokeWidthProfile.PULSE -> (0.35f + 0.65f * abs(sin(u * Math.PI * 3.0).toFloat()))
        }
    }

    /**
     * Constructs a closed filled vector ribbon Path along [sourcePath] using either a
     * Variable Width Profile or a Calligraphic Nib (Flat/Angled/Artistic).
     */
    fun buildVariableWidthStrokePath(
        sourcePath: Path,
        baseStrokeWidth: Float,
        profile: StrokeWidthProfile,
        nibType: BrushNibType,
        brushAngleDeg: Float = 45f,
        brushRoundness: Float = 0.35f
    ): Path {
        val out = Path()
        val pm = PathMeasure(sourcePath, false)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        val nibRad = Math.toRadians(brushAngleDeg.toDouble())
        val nibCos = cos(nibRad).toFloat()
        val nibSin = sin(nibRad).toFloat()
        val minThick = brushRoundness.coerceIn(0.12f, 1f)

        do {
            val len = pm.length
            if (len < 1f) continue
            val steps = (len / 5f).toInt().coerceIn(24, 160)
            val leftEdge = ArrayList<Pt>(steps + 1)
            val rightEdge = ArrayList<Pt>(steps + 1)

            for (i in 0..steps) {
                val t = i.toFloat() / steps
                pm.getPosTan(t * len, pos, tan)
                val tLen = hypot(tan[0], tan[1]).coerceAtLeast(1e-4f)
                val tx = tan[0] / tLen
                val ty = tan[1] / tLen
                val nx = -ty
                val ny = tx

                val profileFactor = evaluateWidthProfileFactor(t, profile)
                val nibFactor = when (nibType) {
                    BrushNibType.STANDARD -> 1f
                    BrushNibType.CALLIGRAPHIC_FLAT -> {
                        // Broad along vertical strokes, razor thin along horizontal strokes
                        val proj = abs(tx * 0f + ty * 1f)
                        minThick + (1f - minThick) * proj
                    }
                    BrushNibType.CALLIGRAPHIC_ANGLED -> {
                        // Classic italic pen nib rotated by brushAngleDeg
                        val cross = abs(tx * nibSin - ty * nibCos)
                        minThick + (1f - minThick) * cross
                    }
                    BrushNibType.ARTISTIC_TAPER -> {
                        val wave = 0.72f + 0.28f * sin(t * Math.PI * 5.0).toFloat()
                        val ends = sin(t * Math.PI).toFloat().coerceAtLeast(0.15f)
                        wave * ends
                    }
                    BrushNibType.CHARCOAL_TEXTURE -> {
                        val grain = 0.80f + 0.20f * sin(t * Math.PI * 19.0).toFloat()
                        val taper = sin(t * Math.PI).toFloat().coerceIn(0.28f, 1f)
                        grain * taper
                    }
                    BrushNibType.SPRAY_MIST -> {
                        0.85f + 0.15f * cos(t * Math.PI * 9.0).toFloat()
                    }
                    BrushNibType.WATERCOLOR_WASH -> {
                        val pool = 0.86f + 0.14f * sin(t * Math.PI * 6.0).toFloat()
                        pool
                    }
                }

                val halfW = (baseStrokeWidth * 0.5f * profileFactor * nibFactor).coerceAtLeast(0.4f)
                leftEdge.add(Pt(pos[0] + nx * halfW, pos[1] + ny * halfW))
                rightEdge.add(Pt(pos[0] - nx * halfW, pos[1] - ny * halfW))
            }

            if (leftEdge.size >= 2) {
                out.moveTo(leftEdge[0].x, leftEdge[0].y)
                for (i in 1 until leftEdge.size) {
                    out.lineTo(leftEdge[i].x, leftEdge[i].y)
                }
                for (i in rightEdge.lastIndex downTo 0) {
                    out.lineTo(rightEdge[i].x, rightEdge[i].y)
                }
                out.close()
            }
        } while (pm.nextContour())

        return out
    }

    // -------------------------------------------------------------------------
    // 4. OFFSET PATH & OUTLINE STROKE TO EDITABLE PATH
    // -------------------------------------------------------------------------

    fun offsetLayerPath(
        layer: DesignLayer,
        offsetPx: Float,
        joinStyle: StrokeJoinStyle = StrokeJoinStyle.ROUND
    ): DesignLayer {
        if (abs(offsetPx) < 0.25f) return layer
        val rawPath = buildUnifiedWarpedLocalPath(layer)
        val rawLoops = flattenPathContours(rawPath, stepPx = 5f)
        if (rawLoops.isEmpty()) return layer

        // Primary path: Skia Paint.getFillPath + Path.Op (UNION for outward, DIFFERENCE for inward)
        // Guarantees true circular Round arcs, flat Bevel chamfers, Miter limit, and zero self-intersections
        // on concave, compound, and deeply inset shapes.
        val hasClosedContour = rawLoops.any { it.second } || layer.pathClosed
        val skiaOffsetLoops: List<Pair<List<Pt>, Boolean>> = if (hasClosedContour) {
            val strokeOutline = Path()
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = abs(offsetPx) * 2f
                strokeJoin = when (joinStyle) {
                    StrokeJoinStyle.MITER -> Paint.Join.MITER
                    StrokeJoinStyle.BEVEL -> Paint.Join.BEVEL
                    StrokeJoinStyle.ROUND -> Paint.Join.ROUND
                }
                strokeCap = when (joinStyle) {
                    StrokeJoinStyle.ROUND -> Paint.Cap.ROUND
                    else -> Paint.Cap.SQUARE
                }
                strokeMiter = 4.0f
            }
            strokePaint.getFillPath(rawPath, strokeOutline)
            if (!strokeOutline.isEmpty) {
                val combined = Path()
                val op = if (offsetPx > 0f) Path.Op.UNION else Path.Op.DIFFERENCE
                val ok = combined.op(rawPath, strokeOutline, op)
                if (ok && isPathMeaningful(combined)) {
                    flattenPathContours(combined, stepPx = 3.5f)
                        .filter { (pts, _) -> pts.size >= 3 && abs(computeSignedArea(pts)) >= 4f }
                        .map { (pts, closed) -> simplifyClosedOrOpenPolyline(pts, closed, epsilon = 0.35f) to true }
                        .filter { (pts, _) -> pts.size >= 3 }
                } else emptyList()
            } else emptyList()
        } else emptyList()

        // Geometric fallback with Rust native fast path + explicit Round/Bevel/Miter Kotlin parity
        val offsetLoops = if (skiaOffsetLoops.isNotEmpty()) {
            skiaOffsetLoops
        } else {
            val joinCode = when (joinStyle) {
                StrokeJoinStyle.MITER -> 0
                StrokeJoinStyle.ROUND -> 1
                StrokeJoinStyle.BEVEL -> 2
            }
            rawLoops.mapNotNull { (rawPts, isClosed) ->
                val pts = simplifyClosedOrOpenPolyline(rawPts, isClosed, epsilon = 0.6f)
                if (pts.size < 3) return@mapNotNull null
                if (com.example.nativecore.NativePixelVectBridge.isNativeAvailable) {
                    val flat = FloatArray(pts.size * 2)
                    for (i in pts.indices) {
                        flat[i * 2] = pts[i].x
                        flat[i * 2 + 1] = pts[i].y
                    }
                    val nativeOut = com.example.nativecore.NativePixelVectBridge.tryOffsetPolygon(
                        polyXy = flat,
                        offsetPx = offsetPx,
                        joinStyle = joinCode,
                        miterLimit = 4.0f
                    )
                    if (nativeOut != null && nativeOut.size >= 6) {
                        val outPts = ArrayList<Pt>(nativeOut.size / 2)
                        var k = 0
                        while (k + 1 < nativeOut.size) {
                            outPts.add(Pt(nativeOut[k], nativeOut[k + 1]))
                            k += 2
                        }
                        return@mapNotNull outPts to isClosed
                    }
                }
                val signedArea = computeSignedArea(pts)
                val sign = if (signedArea >= 0f) 1f else -1f
                val offsetSign = if (offsetPx >= 0f) 1f else -1f
                val absOffset = abs(offsetPx)
                val n = pts.size
                val res = ArrayList<Pt>(n * 3)
                for (i in 0 until n) {
                    val prev = pts[(i - 1 + n) % n]
                    val curr = pts[i]
                    val next = pts[(i + 1) % n]

                    val e1x = curr.x - prev.x; val e1y = curr.y - prev.y
                    val l1 = hypot(e1x, e1y).coerceAtLeast(1e-4f)
                    val n1x = (e1y / l1) * sign; val n1y = (-e1x / l1) * sign

                    val e2x = next.x - curr.x; val e2y = next.y - curr.y
                    val l2 = hypot(e2x, e2y).coerceAtLeast(1e-4f)
                    val n2x = (e2y / l2) * sign; val n2y = (-e2x / l2) * sign

                    val cross = n1x * n2y - n1y * n2x
                    val dot = (n1x * n2x + n1y * n2y).coerceIn(-1f, 1f)
                    val isOuterJoin = (cross * sign * offsetPx) > 1e-3f && dot < 0.995f

                    if (isOuterJoin && joinStyle == StrokeJoinStyle.BEVEL) {
                        res.add(Pt(curr.x + n1x * offsetPx, curr.y + n1y * offsetPx))
                        res.add(Pt(curr.x + n2x * offsetPx, curr.y + n2y * offsetPx))
                    } else if (isOuterJoin && joinStyle == StrokeJoinStyle.ROUND) {
                        val a1 = atan2((n1y * offsetSign).toDouble(), (n1x * offsetSign).toDouble())
                        val a2 = atan2((n2y * offsetSign).toDouble(), (n2x * offsetSign).toDouble())
                        var delta = a2 - a1
                        while (delta > Math.PI) delta -= 2.0 * Math.PI
                        while (delta < -Math.PI) delta += 2.0 * Math.PI
                        val arcSteps = ceil(abs(delta) / (Math.PI / 8.0)).toInt().coerceIn(2, 10)
                        for (s in 0..arcSteps) {
                            val ang = a1 + delta * (s.toDouble() / arcSteps.toDouble())
                            res.add(Pt(curr.x + cos(ang).toFloat() * absOffset, curr.y + sin(ang).toFloat() * absOffset))
                        }
                    } else {
                        var bx = n1x + n2x
                        var by = n1y + n2y
                        val bLen = hypot(bx, by)
                        if (bLen < 1e-3f) {
                            res.add(Pt(curr.x + n1x * offsetPx, curr.y + n1y * offsetPx))
                        } else {
                            bx /= bLen; by /= bLen
                            val cosHalf = (bx * n1x + by * n1y).coerceIn(0.15f, 1f)
                            val invCos = 1f / cosHalf
                            if (isOuterJoin && invCos > 4.0f) {
                                // Exceeded miter limit -> clean bevel fallback
                                res.add(Pt(curr.x + n1x * offsetPx, curr.y + n1y * offsetPx))
                                res.add(Pt(curr.x + n2x * offsetPx, curr.y + n2y * offsetPx))
                            } else {
                                val scale = invCos.coerceAtMost(2.4f)
                                res.add(Pt(curr.x + bx * offsetPx * scale, curr.y + by * offsetPx * scale))
                            }
                        }
                    }
                }
                if (res.size >= 3) res to isClosed else null
            }
        }

        if (offsetLoops.isEmpty()) return layer
        return buildNormalizedPathLayer(
            template = layer,
            name = "${layer.name} Offset",
            loopsCanvas = offsetLoops.map { (pts, closed) ->
                pts.map { Pt(it.x + layer.x, it.y + layer.y) } to closed
            },
            fillColor = layer.fillColor,
            strokeWidth = layer.strokeWidth,
            strokeColor = layer.strokeColor
        )
    }

    /**
     * Converts a layer's stroke (including variable width & calligraphic nibs) into an editable closed filled PATH layer.
     */
    fun outlineStrokeToPath(layer: DesignLayer): DesignLayer {
        val width = layer.strokeWidth.coerceAtLeast(2f)
        val basePath = buildUnifiedWarpedLocalPath(layer)
        val ribbon = buildVariableWidthStrokePath(
            sourcePath = basePath,
            baseStrokeWidth = width,
            profile = layer.strokeWidthProfile,
            nibType = layer.brushNibType,
            brushAngleDeg = layer.brushAngle,
            brushRoundness = layer.brushRoundness
        )
        val loops = flattenPathContours(ribbon, stepPx = 5f)
        if (loops.isEmpty()) return layer
        val resolvedColor = if (layer.strokeColor != 0) layer.strokeColor else layer.fillColor
        return buildNormalizedPathLayer(
            template = layer,
            name = "${layer.name} Outlined Stroke",
            loopsCanvas = loops.map { (pts, closed) ->
                pts.map { Pt(it.x + layer.x, it.y + layer.y) } to closed
            },
            fillColor = resolvedColor,
            strokeWidth = 0f,
            strokeColor = 0
        ).copy(
            fillEnabled = true,
            strokeWidthProfile = StrokeWidthProfile.UNIFORM,
            brushNibType = BrushNibType.STANDARD
        )
    }

    // -------------------------------------------------------------------------
    // 5. OBJECT BLEND TOOL (N-STEP SHAPE & COLOR MORPHING)
    // -------------------------------------------------------------------------

    /**
     * Perceptual Oklab color interpolation eliminating muddy sRGB midpoints between saturated hues.
     */
    fun lerpArgbColorOklab(c1: Int, c2: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        if (u <= 0f) return c1
        if (u >= 1f) return c2

        fun srgbToLinear(ch: Int): Double {
            val v = ch / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }

        fun linearToSrgbByte(v: Double): Int {
            val clamped = v.coerceIn(0.0, 1.0)
            val s = if (clamped <= 0.0031308) clamped * 12.92 else 1.055 * clamped.pow(1.0 / 2.4) - 0.055
            return (s * 255.0 + 0.5).toInt().coerceIn(0, 255)
        }

        fun rgbToOklab(argb: Int): DoubleArray {
            val r = srgbToLinear((argb shr 16) and 0xFF)
            val g = srgbToLinear((argb shr 8) and 0xFF)
            val b = srgbToLinear(argb and 0xFF)
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            return doubleArrayOf(
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
            )
        }

        val lab1 = rgbToOklab(c1)
        val lab2 = rgbToOklab(c2)
        val bigL = lab1[0] + (lab2[0] - lab1[0]) * u
        val a = lab1[1] + (lab2[1] - lab1[1]) * u
        val b = lab1[2] + (lab2[2] - lab1[2]) * u

        val l_ = bigL + 0.3963377774 * a + 0.2158037573 * b
        val m_ = bigL - 0.1055613458 * a - 0.0638541728 * b
        val s_ = bigL - 0.0894841775 * a - 1.2914855480 * b

        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_

        val rLin = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        val gLin = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        val bLin = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s

        val a1 = (c1 ushr 24) and 0xFF
        val a2 = (c2 ushr 24) and 0xFF
        val alpha = (a1 + (a2 - a1) * u + 0.5f).toInt().coerceIn(0, 255)
        return (alpha shl 24) or (linearToSrgbByte(rLin) shl 16) or (linearToSrgbByte(gLin) shl 8) or linearToSrgbByte(bLin)
    }

    private fun alignContourWindingAndPhase(refPts: List<Pt>, targetPts: List<Pt>): Pair<List<Pt>, List<Pt>> {
        val n = refPts.size
        if (n < 3 || targetPts.size != n) return refPts to targetPts
        val normA = if (computeSignedArea(refPts) < 0f) refPts.reversed() else refPts
        val normB = if (computeSignedArea(targetPts) < 0f) targetPts.reversed() else targetPts

        // Rotate target contour starting vertex to minimize squared correspondence distance (prevents morph twisting)
        var bestShift = 0
        var bestCost = Float.MAX_VALUE
        for (shift in 0 until n) {
            var cost = 0f
            for (i in 0 until n) {
                val a = normA[i]
                val b = normB[(i + shift) % n]
                val dx = a.x - b.x
                val dy = a.y - b.y
                cost += dx * dx + dy * dy
                if (cost >= bestCost) break
            }
            if (cost < bestCost) {
                bestCost = cost
                bestShift = shift
            }
        }
        val alignedB = if (bestShift == 0) normB else List(n) { i -> normB[(i + bestShift) % n] }
        return normA to alignedB
    }

    fun generateBlendLayers(
        layerA: DesignLayer,
        layerB: DesignLayer,
        steps: Int,
        curvedSpine: Boolean = false
    ): List<DesignLayer> {
        val count = steps.coerceIn(1, 32)
        val sampleN = 48
        val rawPtsA = resamplePrimaryContourNormalized(buildUnifiedWarpedLocalPath(layerA), layerA.width, layerA.height, sampleN)
        val rawPtsB = resamplePrimaryContourNormalized(buildUnifiedWarpedLocalPath(layerB), layerB.width, layerB.height, sampleN)
        val (ptsA, ptsB) = alignContourWindingAndPhase(rawPtsA, rawPtsB)

        val groupId = UUID.randomUUID().toString()
        val children = ArrayList<DesignLayer>(count)

        val cxA = layerA.x + layerA.width * 0.5f
        val cyA = layerA.y + layerA.height * 0.5f
        val cxB = layerB.x + layerB.width * 0.5f
        val cyB = layerB.y + layerB.height * 0.5f
        val dx = cxB - cxA
        val dy = cyB - cyA
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        // Perpendicular arc offset for curved spine mode
        val arcNx = -dy / dist
        val arcNy = dx / dist
        val arcHeight = if (curvedSpine) dist * 0.28f else 0f

        for (s in 1..count) {
            val t = s.toFloat() / (count + 1).toFloat()
            val w = layerA.width + (layerB.width - layerA.width) * t
            val h = layerA.height + (layerB.height - layerA.height) * t
            val arcLift = sin(t * Math.PI).toFloat() * arcHeight
            val cx = cxA + dx * t + arcNx * arcLift
            val cy = cyA + dy * t + arcNy * arcLift

            val rawPts = List(sampleN) { idx ->
                val a = ptsA[idx]
                val b = ptsB[idx]
                Pt((a.x + (b.x - a.x) * t) * w, (a.y + (b.y - a.y) * t) * h)
            }
            // Compute smooth Catmull-Rom cubic tangents so morphed contours stay silky smooth
            val morphedNodes = List(sampleN) { idx ->
                val prev = rawPts[(idx - 1 + sampleN) % sampleN]
                val curr = rawPts[idx]
                val next = rawPts[(idx + 1) % sampleN]
                val tx = (next.x - prev.x) * 0.16f
                val ty = (next.y - prev.y) * 0.16f
                PathShapeNode(
                    x = curr.x,
                    y = curr.y,
                    cp1x = curr.x - tx,
                    cp1y = curr.y - ty,
                    cp2x = curr.x + tx,
                    cp2y = curr.y + ty,
                    isSmooth = true,
                    isMoveTo = idx == 0
                )
            }

            children.add(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Blend Step $s",
                    type = LayerType.PATH,
                    groupId = groupId,
                    x = cx - w * 0.5f,
                    y = cy - h * 0.5f,
                    width = w.coerceAtLeast(4f),
                    height = h.coerceAtLeast(4f),
                    rotation = layerA.rotation + (layerB.rotation - layerA.rotation) * t,
                    skewX = layerA.skewX + (layerB.skewX - layerA.skewX) * t,
                    skewY = layerA.skewY + (layerB.skewY - layerA.skewY) * t,
                    opacity = (layerA.opacity + (layerB.opacity - layerA.opacity) * t).coerceIn(0.05f, 1f),
                    pathNodes = morphedNodes,
                    pathClosed = true,
                    fillEnabled = layerA.fillEnabled || layerB.fillEnabled,
                    fillType = if (layerA.fillType == layerB.fillType) layerA.fillType else FillType.SOLID,
                    fillColor = lerpArgbColorOklab(layerA.fillColor, layerB.fillColor, t),
                    fillColorEnd = lerpArgbColorOklab(layerA.fillColorEnd, layerB.fillColorEnd, t),
                    fillGradientAngle = layerA.fillGradientAngle + (layerB.fillGradientAngle - layerA.fillGradientAngle) * t,
                    strokeWidth = layerA.strokeWidth + (layerB.strokeWidth - layerA.strokeWidth) * t,
                    strokeColor = lerpArgbColorOklab(layerA.strokeColor, layerB.strokeColor, t)
                )
            )
        }

        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (c in children) {
            minX = minOf(minX, c.x); minY = minOf(minY, c.y)
            maxX = maxOf(maxX, c.x + c.width); maxY = maxOf(maxY, c.y + c.height)
        }
        val group = DesignLayer(
            id = groupId,
            name = "Blend (${count} Steps)",
            type = LayerType.GROUP,
            isGroup = true,
            childIds = children.map { it.id },
            x = minX,
            y = minY,
            width = (maxX - minX).coerceAtLeast(10f),
            height = (maxY - minY).coerceAtLeast(10f)
        )
        val relativeChildren = children.map {
            it.copy(
                x = it.x - minX,
                y = it.y - minY
            )
        }
        return listOf(group) + relativeChildren
    }

    // -------------------------------------------------------------------------
    // 6. SCISSORS TOOL (SPLIT PATH AT TAPPED POINT WITH ROTATION/SCALE SUPPORT)
    // -------------------------------------------------------------------------

    private fun buildLayerToCanvasMatrix(layer: DesignLayer): Matrix {
        val m = Matrix()
        val px = layer.width * layer.pivotX
        val py = layer.height * layer.pivotY
        m.postTranslate(-px, -py)
        m.postScale(layer.scaleX, layer.scaleY)
        m.postRotate(layer.rotation)
        m.postTranslate(layer.x + px, layer.y + py)
        return m
    }

    fun splitPathWithScissors(
        layer: DesignLayer,
        tapCanvasX: Float,
        tapCanvasY: Float
    ): List<DesignLayer>? {
        val canvasMatrix = buildLayerToCanvasMatrix(layer)
        val invMatrix = Matrix()
        val tapLocal = floatArrayOf(tapCanvasX, tapCanvasY)
        if (canvasMatrix.invert(invMatrix)) {
            invMatrix.mapPoints(tapLocal)
        } else {
            tapLocal[0] = tapCanvasX - layer.x
            tapLocal[1] = tapCanvasY - layer.y
        }
        val localX = tapLocal[0]
        val localY = tapLocal[1]

        val rawPath = buildUnifiedWarpedLocalPath(layer)
        val contours = flattenPathContours(rawPath, stepPx = 5f)
        val primary = contours.firstOrNull() ?: return null
        val pts = primary.first
        if (pts.size < 2) return null

        val isClosed = primary.second || layer.pathClosed
        val segCount = if (isClosed) pts.size else pts.size - 1
        if (segCount < 1) return null

        // Exact closest point-to-segment projection along the contour
        var bestSegIdx = 0
        var bestProj = pts[0]
        var bestDist = Float.MAX_VALUE
        for (i in 0 until segCount) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val abx = b.x - a.x
            val aby = b.y - a.y
            val abLenSq = abx * abx + aby * aby
            val t = if (abLenSq > 1e-6f) {
                (((localX - a.x) * abx + (localY - a.y) * aby) / abLenSq).coerceIn(0f, 1f)
            } else 0f
            val px = a.x + abx * t
            val py = a.y + aby * t
            val d = hypot(px - localX, py - localY)
            if (d < bestDist) {
                bestDist = d
                bestSegIdx = i
                bestProj = Pt(px, py)
            }
        }

        val scaleAvg = (abs(layer.scaleX) + abs(layer.scaleY)) * 0.5f
        val hitThreshold = maxOf(36f / scaleAvg.coerceAtLeast(0.25f), minOf(layer.width, layer.height) * 0.45f)
        if (bestDist > hitThreshold) return null

        fun mapToCanvas(p: Pt): Pt {
            val arr = floatArrayOf(p.x, p.y)
            canvasMatrix.mapPoints(arr)
            return Pt(arr[0], arr[1])
        }

        val bakedTemplate = layer.copy(rotation = 0f, scaleX = 1f, scaleY = 1f)
        val strokeW = layer.strokeWidth.coerceAtLeast(3f)
        val strokeCol = if (layer.strokeColor != 0) layer.strokeColor else layer.fillColor

        return if (isClosed && pts.size >= 3) {
            // Insert exact split point at tap projection and cut cleanly into 2 crisp open halves
            val splitContour = ArrayList<Pt>(pts.size + 1)
            for (i in pts.indices) {
                splitContour.add(pts[i])
                if (i == bestSegIdx && hypot(bestProj.x - pts[i].x, bestProj.y - pts[i].y) > 0.5f) {
                    splitContour.add(bestProj)
                }
            }
            val startIdx = (bestSegIdx + if (splitContour.size > pts.size) 1 else 0) % splitContour.size
            val oppIdx = (startIdx + splitContour.size / 2) % splitContour.size
            val half1 = ArrayList<Pt>()
            var idx = startIdx
            while (true) {
                half1.add(mapToCanvas(splitContour[idx]))
                if (idx == oppIdx) break
                idx = (idx + 1) % splitContour.size
            }
            val half2 = ArrayList<Pt>()
            idx = oppIdx
            while (true) {
                half2.add(mapToCanvas(splitContour[idx]))
                if (idx == startIdx) break
                idx = (idx + 1) % splitContour.size
            }
            listOf(
                buildNormalizedPathLayer(bakedTemplate, "${layer.name} Cut A", listOf(half1 to false), layer.fillColor, strokeW, strokeCol)
                    .copy(fillEnabled = false, pathClosed = false),
                buildNormalizedPathLayer(bakedTemplate, "${layer.name} Cut B", listOf(half2 to false), layer.fillColor, strokeW, strokeCol)
                    .copy(fillEnabled = false, pathClosed = false)
            )
        } else {
            val partA = ArrayList<Pt>()
            for (i in 0..bestSegIdx) partA.add(mapToCanvas(pts[i]))
            val cutCanvas = mapToCanvas(bestProj)
            if (partA.isEmpty() || hypot(cutCanvas.x - partA.last().x, cutCanvas.y - partA.last().y) > 0.25f) {
                partA.add(cutCanvas)
            }
            val partB = ArrayList<Pt>()
            partB.add(cutCanvas)
            for (i in (bestSegIdx + 1) until pts.size) {
                val mapped = mapToCanvas(pts[i])
                if (hypot(mapped.x - partB.last().x, mapped.y - partB.last().y) > 0.25f) {
                    partB.add(mapped)
                }
            }
            if (partA.size < 2 || partB.size < 2) return null
            listOf(
                buildNormalizedPathLayer(bakedTemplate, "${layer.name} Cut A", listOf(partA to false), layer.fillColor, strokeW, strokeCol)
                    .copy(fillEnabled = false, pathClosed = false),
                buildNormalizedPathLayer(bakedTemplate, "${layer.name} Cut B", listOf(partB to false), layer.fillColor, strokeW, strokeCol)
                    .copy(fillEnabled = false, pathClosed = false)
            )
        }
    }

    // -------------------------------------------------------------------------
    // 7. KNIFE TOOL (CURVED FREEHAND POLYLINE SLICE VIA PATH.OP.INTERSECT)
    // -------------------------------------------------------------------------

    fun sliceLayerWithKnife(
        layer: DesignLayer,
        knifeStrokeCanvas: List<Pair<Float, Float>>
    ): List<DesignLayer>? {
        if (knifeStrokeCanvas.size < 2) return null
        // Thin ultra-dense consecutive points while retaining the full curved freehand trajectory
        val stroke = ArrayList<Pt>(knifeStrokeCanvas.size)
        for ((x, y) in knifeStrokeCanvas) {
            if (stroke.isEmpty() || hypot(x - stroke.last().x, y - stroke.last().y) >= 2.0f) {
                stroke.add(Pt(x, y))
            }
        }
        val rawLast = knifeStrokeCanvas.last()
        if (stroke.isNotEmpty() && hypot(rawLast.first - stroke.last().x, rawLast.second - stroke.last().y) > 0.5f) {
            stroke.add(Pt(rawLast.first, rawLast.second))
        }
        if (stroke.size < 2) return null

        val start = stroke.first()
        val end = stroke.last()
        val lineDx = end.x - start.x
        val lineDy = end.y - start.y
        val chordLen = hypot(lineDx, lineDy)
        if (chordLen < 8f) return null

        // Build layer path in true canvas space (respecting rotation, scale, pivot, warp & puppet pins)
        val canvasPath = buildCanvasSpacePath(layer)
        val bounds = RectF()
        canvasPath.computeBounds(bounds, true)
        if (bounds.isEmpty || bounds.width() < 4f || bounds.height() < 4f) return null

        val pad = maxOf(bounds.width(), bounds.height(), chordLen) * 2.5f + 400f

        // Extend first and last tangent directions past the layer bounds so the knife completely partitions the shape
        val startDx = stroke[1].x - stroke[0].x
        val startDy = stroke[1].y - stroke[0].y
        val startLen = hypot(startDx, startDy).coerceAtLeast(1e-3f)
        val extStart = Pt(stroke[0].x - (startDx / startLen) * pad, stroke[0].y - (startDy / startLen) * pad)

        val endDx = stroke.last().x - stroke[stroke.lastIndex - 1].x
        val endDy = stroke.last().y - stroke[stroke.lastIndex - 1].y
        val endLen = hypot(endDx, endDy).coerceAtLeast(1e-3f)
        val extEnd = Pt(stroke.last().x + (endDx / endLen) * pad, stroke.last().y + (endDy / endLen) * pad)

        // Overall perpendicular normal for closing left/right half-plane masks cleanly
        val nx = -lineDy / chordLen
        val ny = lineDx / chordLen

        fun buildHalfMask(sideSign: Float): Path = Path().apply {
            moveTo(extStart.x, extStart.y)
            for (pt in stroke) lineTo(pt.x, pt.y)
            lineTo(extEnd.x, extEnd.y)
            lineTo(extEnd.x + nx * pad * sideSign, extEnd.y + ny * pad * sideSign)
            lineTo(extStart.x + nx * pad * sideSign, extStart.y + ny * pad * sideSign)
            close()
        }

        val leftMask = buildHalfMask(1f)
        val rightMask = buildHalfMask(-1f)

        val piece1 = Path()
        val piece2 = Path()
        val ok1 = piece1.op(canvasPath, leftMask, Path.Op.INTERSECT)
        val ok2 = piece2.op(canvasPath, rightMask, Path.Op.INTERSECT)
        if (!ok1 || !ok2) return null

        val loops1 = flattenPathContours(piece1, stepPx = 3.5f)
            .filter { (pts, _) -> pts.size >= 3 && abs(computeSignedArea(pts)) >= 16f }
        val loops2 = flattenPathContours(piece2, stepPx = 3.5f)
            .filter { (pts, _) -> pts.size >= 3 && abs(computeSignedArea(pts)) >= 16f }
        if (loops1.isEmpty() || loops2.isEmpty()) return null

        // Gently nudge pieces apart by 4px along stroke normal so the curved cut is immediately visible
        val shiftedLoops1 = loops1.map { (pts, _) ->
            pts.map { Pt(it.x + nx * 4f, it.y + ny * 4f) } to true
        }
        val shiftedLoops2 = loops2.map { (pts, _) ->
            pts.map { Pt(it.x - nx * 4f, it.y - ny * 4f) } to true
        }

        val bakedTemplate = layer.copy(rotation = 0f, scaleX = 1f, scaleY = 1f)
        return listOf(
            buildNormalizedPathLayer(bakedTemplate, "${layer.name} Slice 1", shiftedLoops1, layer.fillColor, layer.strokeWidth, layer.strokeColor)
                .copy(pathClosed = true),
            buildNormalizedPathLayer(bakedTemplate, "${layer.name} Slice 2", shiftedLoops2, layer.fillColor, layer.strokeWidth, layer.strokeColor)
                .copy(pathClosed = true)
        )
    }

    // -------------------------------------------------------------------------
    // SHARED GEOMETRY UTILITIES
    // -------------------------------------------------------------------------

    private fun flattenPathContours(path: Path, stepPx: Float): List<Pair<List<Pt>, Boolean>> {
        val out = mutableListOf<Pair<List<Pt>, Boolean>>()
        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len < 1f) continue
            val steps = (len / stepPx).toInt().coerceIn(12, 180)
            val pts = ArrayList<Pt>(steps)
            for (i in 0 until steps) {
                pm.getPosTan(len * i / steps.toFloat(), pos, null)
                pts.add(Pt(pos[0], pos[1]))
            }
            if (!pm.isClosed) {
                pm.getPosTan(len, pos, null)
                pts.add(Pt(pos[0], pos[1]))
            }
            if (pts.size >= 2) out.add(pts to pm.isClosed)
        } while (pm.nextContour())
        return out
    }

    private fun resamplePrimaryContourNormalized(path: Path, w: Float, h: Float, count: Int): List<Pt> {
        val safeW = w.coerceAtLeast(1f)
        val safeH = h.coerceAtLeast(1f)
        val pm = PathMeasure(path, false)
        val len = pm.length
        if (len < 1f) {
            return List(count) { i ->
                val a = (i.toFloat() / count) * 2.0 * Math.PI
                Pt(0.5f + 0.5f * cos(a).toFloat(), 0.5f + 0.5f * sin(a).toFloat())
            }
        }
        val pos = FloatArray(2)
        return List(count) { i ->
            pm.getPosTan(len * i / count.toFloat(), pos, null)
            Pt(pos[0] / safeW, pos[1] / safeH)
        }
    }

    private fun simplifyClosedOrOpenPolyline(pts: List<Pt>, isClosed: Boolean, epsilon: Float): List<Pt> {
        if (pts.size <= 3) return pts
        val current = ArrayList<Pt>(pts.size)
        for (p in pts) {
            if (current.isEmpty() || hypot(p.x - current.last().x, p.y - current.last().y) > 0.25f) {
                current.add(p)
            }
        }
        if (isClosed && current.size > 2 && hypot(current.first().x - current.last().x, current.first().y - current.last().y) <= 0.25f) {
            current.removeAt(current.lastIndex)
        }
        if (current.size <= 3) return current

        // Iteratively remove collinear interior vertices (preserves sharp corners & curves, strips flat straight-line samples)
        var changed = true
        var list = current
        var passes = 0
        while (changed && list.size > 3 && passes < 16) {
            changed = false
            passes++
            val nextList = ArrayList<Pt>(list.size)
            val n = list.size
            for (i in 0 until n) {
                if (!isClosed && (i == 0 || i == n - 1)) {
                    nextList.add(list[i])
                    continue
                }
                val prev = if (nextList.isNotEmpty()) nextList.last() else list[(i - 1 + n) % n]
                val curr = list[i]
                val next = list[(i + 1) % n]
                val dx = next.x - prev.x
                val dy = next.y - prev.y
                val len = hypot(dx, dy)
                val dist = if (len < 1e-4f) {
                    hypot(curr.x - prev.x, curr.y - prev.y)
                } else {
                    abs((curr.x - prev.x) * dy - (curr.y - prev.y) * dx) / len
                }
                if (dist > epsilon) {
                    nextList.add(curr)
                } else {
                    changed = true
                }
            }
            if (nextList.size >= 3) {
                list = nextList
            } else {
                break
            }
        }
        return list
    }

    private fun computeSignedArea(pts: List<Pt>): Float {
        var area = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            area += (a.x * b.y - b.x * a.y)
        }
        return area * 0.5f
    }

    private fun buildNormalizedPathLayer(
        template: DesignLayer,
        name: String,
        loopsCanvas: List<Pair<List<Pt>, Boolean>>,
        fillColor: Int,
        strokeWidth: Float,
        strokeColor: Int
    ): DesignLayer {
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for ((pts, _) in loopsCanvas) {
            for (p in pts) {
                if (p.x < minX) minX = p.x
                if (p.y < minY) minY = p.y
                if (p.x > maxX) maxX = p.x
                if (p.y > maxY) maxY = p.y
            }
        }
        val bw = (maxX - minX).coerceAtLeast(2f)
        val bh = (maxY - minY).coerceAtLeast(2f)

        val nodes = ArrayList<PathShapeNode>()
        var anyClosed = false
        for ((pts, closed) in loopsCanvas) {
            if (closed) anyClosed = true
            pts.forEachIndexed { idx, p ->
                val lx = p.x - minX
                val ly = p.y - minY
                nodes.add(
                    PathShapeNode(
                        x = lx, y = ly,
                        cp1x = lx, cp1y = ly,
                        cp2x = lx, cp2y = ly,
                        isSmooth = false,
                        isMoveTo = idx == 0
                    )
                )
            }
        }

        return template.copy(
            id = UUID.randomUUID().toString(),
            name = name,
            type = LayerType.PATH,
            x = minX,
            y = minY,
            width = bw,
            height = bh,
            pathNodes = nodes,
            pathClosed = anyClosed,
            pathFillRule = if (loopsCanvas.size > 1) PathFillRule.EVEN_ODD else PathFillRule.NON_ZERO,
            fillColor = fillColor,
            strokeWidth = strokeWidth,
            strokeColor = strokeColor,
            envelopeWarpType = EnvelopeWarpType.NONE,
            envelopeBend = 0f,
            envelopeDistortH = 0f,
            envelopeDistortV = 0f,
            quadTopLeftX = 0f,
            quadTopLeftY = 0f,
            quadTopRightX = 0f,
            quadTopRightY = 0f,
            quadBottomRightX = 0f,
            quadBottomRightY = 0f,
            quadBottomLeftX = 0f,
            quadBottomLeftY = 0f
        ).updateProStyle {
            copy(
                puppetPins = emptyList(),
                perspectivePinModeActive = false
            )
        }
    }

    // -------------------------------------------------------------------------
    // 9. ILLUSTRATOR SHAPE BUILDER (ATOMIC REGION PARTITION + MERGE / ERASE)
    // -------------------------------------------------------------------------

    data class ShapeBuilderRegion(
        val id: String,
        val path: Path,
        val bounds: RectF,
        val fillColor: Int,
        val strokeColor: Int,
        val strokeWidth: Float,
        val sourceLayerIds: Set<String>
    )

    private fun buildCanvasSpacePath(layer: DesignLayer): Path {
        val local = buildUnifiedWarpedLocalPath(layer)
        val out = Path(local)
        val m = Matrix()
        val px = layer.width * layer.pivotX
        val py = layer.height * layer.pivotY
        m.postTranslate(-px, -py)
        m.postScale(layer.scaleX, layer.scaleY)
        m.postRotate(layer.rotation)
        m.postTranslate(layer.x + px, layer.y + py)
        out.transform(m)
        return out
    }

    private fun isPathMeaningful(path: Path): Boolean {
        val r = RectF()
        path.computeBounds(r, true)
        return !r.isEmpty && r.width() >= 2f && r.height() >= 2f
    }

    /**
     * Partitions 2..6 selected vector layers into atomic disjoint regions using Android native Path.Op
     * so the user can drag across regions to Merge (+) or Punch/Erase (-) like Adobe Illustrator.
     */
    fun partitionOverlappingLayers(layers: List<DesignLayer>): List<ShapeBuilderRegion> {
        val eligible = layers.filter {
            it.type != LayerType.IMAGE && it.type != LayerType.GROUP && it.type != LayerType.TEXT && it.visible
        }.take(6)
        if (eligible.isEmpty()) return emptyList()

        data class AtomicCell(
            val path: Path,
            val fillColor: Int,
            val strokeColor: Int,
            val strokeWidth: Float,
            val sources: Set<String>
        )

        var cells = mutableListOf<AtomicCell>()
        for (layer in eligible) {
            val layerPath = buildCanvasSpacePath(layer)
            if (!isPathMeaningful(layerPath)) continue

            val nextCells = mutableListOf<AtomicCell>()
            var remainingNew = Path(layerPath)

            for (existing in cells) {
                val inter = Path()
                inter.op(existing.path, layerPath, Path.Op.INTERSECT)
                val diffExisting = Path()
                diffExisting.op(existing.path, layerPath, Path.Op.DIFFERENCE)

                if (isPathMeaningful(diffExisting)) {
                    nextCells.add(existing.copy(path = diffExisting))
                }
                if (isPathMeaningful(inter)) {
                    // Overlap inherits top layer's fill style
                    nextCells.add(
                        AtomicCell(
                            path = inter,
                            fillColor = layer.fillColor,
                            strokeColor = layer.strokeColor,
                            strokeWidth = layer.strokeWidth,
                            sources = existing.sources + layer.id
                        )
                    )
                    val trimmedNew = Path()
                    trimmedNew.op(remainingNew, existing.path, Path.Op.DIFFERENCE)
                    remainingNew = trimmedNew
                }
            }

            if (isPathMeaningful(remainingNew)) {
                nextCells.add(
                    AtomicCell(
                        path = remainingNew,
                        fillColor = layer.fillColor,
                        strokeColor = layer.strokeColor,
                        strokeWidth = layer.strokeWidth,
                        sources = setOf(layer.id)
                    )
                )
            }
            cells = nextCells
        }

        return cells.mapIndexed { idx, c ->
            val b = RectF()
            c.path.computeBounds(b, true)
            ShapeBuilderRegion(
                id = "sb_reg_$idx",
                path = c.path,
                bounds = b,
                fillColor = c.fillColor,
                strokeColor = c.strokeColor,
                strokeWidth = c.strokeWidth,
                sourceLayerIds = c.sources
            )
        }
    }

    /**
     * Exact hit test against a ShapeBuilderRegion using Android Region containment.
     */
    fun hitTestShapeBuilderRegion(region: ShapeBuilderRegion, canvasX: Float, canvasY: Float): Boolean {
        if (!region.bounds.contains(canvasX, canvasY)) return false
        val clip = Region(
            region.bounds.left.toInt() - 1,
            region.bounds.top.toInt() - 1,
            region.bounds.right.toInt() + 2,
            region.bounds.bottom.toInt() + 2
        )
        val r = Region()
        r.setPath(region.path, clip)
        return r.contains(canvasX.toInt(), canvasY.toInt())
    }

    /**
     * Commits a Shape Builder gesture:
     * - Merge mode (`isEraseMode = false`): unions all [touchedRegionIds] into a single crisp PATH layer,
     *   preserving all untouched regions as clean PATH layers.
     * - Erase mode (`isEraseMode = true`): deletes all [touchedRegionIds] and keeps untouched regions.
     */
    fun commitShapeBuilderAction(
        templateLayer: DesignLayer,
        regions: List<ShapeBuilderRegion>,
        touchedRegionIds: Set<String>,
        isEraseMode: Boolean
    ): List<DesignLayer> {
        if (regions.isEmpty() || touchedRegionIds.isEmpty()) return emptyList()
        val touched = regions.filter { it.id in touchedRegionIds }
        val untouched = regions.filter { it.id !in touchedRegionIds }
        val result = mutableListOf<DesignLayer>()

        // Preserve untouched regions cleanly
        untouched.forEachIndexed { idx, reg ->
            val loops = flattenPathContours(reg.path, stepPx = 4f)
            if (loops.isNotEmpty()) {
                result.add(
                    buildNormalizedPathLayer(
                        template = templateLayer.copy(rotation = 0f, scaleX = 1f, scaleY = 1f),
                        name = "${templateLayer.name} Part ${idx + 1}",
                        loopsCanvas = loops,
                        fillColor = reg.fillColor,
                        strokeWidth = reg.strokeWidth,
                        strokeColor = reg.strokeColor
                    ).copy(fillEnabled = true, pathClosed = true)
                )
            }
        }

        if (!isEraseMode && touched.isNotEmpty()) {
            val mergedPath = Path(touched.first().path)
            for (i in 1 until touched.size) {
                mergedPath.op(touched[i].path, Path.Op.UNION)
            }
            val loops = flattenPathContours(mergedPath, stepPx = 4f)
            if (loops.isNotEmpty()) {
                val lead = touched.last()
                result.add(
                    buildNormalizedPathLayer(
                        template = templateLayer.copy(rotation = 0f, scaleX = 1f, scaleY = 1f),
                        name = "${templateLayer.name} Built",
                        loopsCanvas = loops,
                        fillColor = lead.fillColor,
                        strokeWidth = lead.strokeWidth,
                        strokeColor = lead.strokeColor
                    ).copy(fillEnabled = true, pathClosed = true)
                )
            }
        }
        return result
    }

    // -------------------------------------------------------------------------
    // 10. PEN NODE EDITING (SMOOTH <-> CORNER, SUBDIVIDE INSERT, DELETE)
    // -------------------------------------------------------------------------

    fun toggleNodeSmoothness(layer: DesignLayer, nodeIndex: Int): DesignLayer {
        val nodes = layer.pathNodes
        if (nodeIndex !in nodes.indices) return layer
        val n = nodes.size
        val curr = nodes[nodeIndex]
        val nextSmooth = !curr.isSmooth
        val updatedNode = if (!nextSmooth) {
            // Convert to sharp corner (collapse handles to anchor)
            curr.copy(cp1x = curr.x, cp1y = curr.y, cp2x = curr.x, cp2y = curr.y, isSmooth = false)
        } else {
            // Compute automatic symmetric Catmull-Rom tangent handles
            val prev = if (nodeIndex > 0) nodes[nodeIndex - 1] else if (layer.pathClosed) nodes[n - 1] else curr
            val next = if (nodeIndex < n - 1) nodes[nodeIndex + 1] else if (layer.pathClosed) nodes[0] else curr
            val tx = (next.x - prev.x) * 0.22f
            val ty = (next.y - prev.y) * 0.22f
            curr.copy(
                cp1x = curr.x - tx,
                cp1y = curr.y - ty,
                cp2x = curr.x + tx,
                cp2y = curr.y + ty,
                isSmooth = true
            )
        }
        val list = nodes.toMutableList()
        list[nodeIndex] = updatedNode
        return layer.copy(pathNodes = list)
    }

    /**
     * Subdivides the cubic Bezier segment between [nodeIndex] and the next node at t = 0.5 using
     * exact de Casteljau subdivision so the curve geometry stays visually identical.
     */
    fun insertNodeAfter(layer: DesignLayer, nodeIndex: Int): Pair<DesignLayer, Int> {
        val nodes = layer.pathNodes
        if (nodes.size < 2 || nodeIndex !in nodes.indices) return layer to nodeIndex
        val nextIdx = if (nodeIndex < nodes.lastIndex) nodeIndex + 1 else if (layer.pathClosed) 0 else return layer to nodeIndex
        val a = nodes[nodeIndex]
        val b = nodes[nextIdx]

        val p0x = a.x; val p0y = a.y
        val p1x = a.cp2x; val p1y = a.cp2y
        val p2x = b.cp1x; val p2y = b.cp1y
        val p3x = b.x; val p3y = b.y

        val m01x = (p0x + p1x) * 0.5f; val m01y = (p0y + p1y) * 0.5f
        val m12x = (p1x + p2x) * 0.5f; val m12y = (p1y + p2y) * 0.5f
        val m23x = (p2x + p3x) * 0.5f; val m23y = (p2y + p3y) * 0.5f

        val q0x = (m01x + m12x) * 0.5f; val q0y = (m01y + m12y) * 0.5f
        val q1x = (m12x + m23x) * 0.5f; val q1y = (m12y + m23y) * 0.5f
        val midX = (q0x + q1x) * 0.5f; val midY = (q0y + q1y) * 0.5f

        val list = nodes.toMutableList()
        list[nodeIndex] = a.copy(cp2x = m01x, cp2y = m01y)
        list[nextIdx] = b.copy(cp1x = m23x, cp1y = m23y)
        val inserted = PathShapeNode(
            x = midX, y = midY,
            cp1x = q0x, cp1y = q0y,
            cp2x = q1x, cp2y = q1y,
            isSmooth = true,
            isMoveTo = false
        )
        val insertPos = nodeIndex + 1
        list.add(insertPos, inserted)
        return layer.copy(pathNodes = list) to insertPos
    }

    fun deleteNodeAt(layer: DesignLayer, nodeIndex: Int): Pair<DesignLayer, Int?> {
        val nodes = layer.pathNodes
        if (nodes.size <= 2 || nodeIndex !in nodes.indices) return layer to nodeIndex
        val list = nodes.toMutableList()
        val removedMoveTo = list[nodeIndex].isMoveTo
        list.removeAt(nodeIndex)
        if (removedMoveTo && list.isNotEmpty()) {
            list[0] = list[0].copy(isMoveTo = true)
        }
        val nextSel = (nodeIndex - 1).coerceIn(0, list.lastIndex)
        return layer.copy(pathNodes = list) to nextSel
    }

    // -------------------------------------------------------------------------
    // 11. PIXELLAB PRO DRAW FREEHAND CHAIKIN SMOOTHING
    // -------------------------------------------------------------------------

    fun smoothFreehandPolyline(
        points: List<Pair<Float, Float>>,
        smoothing: Float,
        closed: Boolean = false
    ): List<Pair<Float, Float>> {
        if (points.size < 3 || smoothing <= 0.05f) return points
        val iterations = when {
            smoothing < 0.35f -> 1
            smoothing < 0.72f -> 2
            else -> 3
        }
        var current = points
        repeat(iterations) {
            if (current.size < 3) return@repeat
            val next = ArrayList<Pair<Float, Float>>(current.size * 2)
            if (!closed) next.add(current.first())
            val lastIdx = if (closed) current.size else current.size - 1
            for (i in 0 until lastIdx) {
                val p0 = current[i]
                val p1 = current[(i + 1) % current.size]
                next.add(0.75f * p0.first + 0.25f * p1.first to 0.75f * p0.second + 0.25f * p1.second)
                next.add(0.25f * p0.first + 0.75f * p1.first to 0.25f * p0.second + 0.75f * p1.second)
            }
            if (!closed) next.add(current.last())
            current = next
        }
        // Thin out overly dense points while preserving smooth shape
        val thinned = ArrayList<Pair<Float, Float>>(current.size)
        val minStep = (2.5f + smoothing * 4.5f)
        for (pt in current) {
            if (thinned.isEmpty() || hypot(pt.first - thinned.last().first, pt.second - thinned.last().second) >= minStep) {
                thinned.add(pt)
            }
        }
        if (thinned.isNotEmpty() && thinned.last() != current.last()) {
            thinned.add(current.last())
        }
        return thinned
    }

    // -------------------------------------------------------------------------
    // 12. UNIFIED WARPED PATH BUILDER & IN-EDITOR EXPAND TO EDITABLE PATH
    // -------------------------------------------------------------------------

    fun hasActiveQuadPerspective(layer: DesignLayer): Boolean =
        abs(layer.quadTopLeftX) > 0.1f || abs(layer.quadTopLeftY) > 0.1f ||
            abs(layer.quadTopRightX) > 0.1f || abs(layer.quadTopRightY) > 0.1f ||
            abs(layer.quadBottomRightX) > 0.1f || abs(layer.quadBottomRightY) > 0.1f ||
            abs(layer.quadBottomLeftX) > 0.1f || abs(layer.quadBottomLeftY) > 0.1f

    fun hasActivePuppetWarp(layer: DesignLayer): Boolean =
        layer.puppetPins.any {
            abs(it.currentU - it.originU) > 0.001f || abs(it.currentV - it.originV) > 0.001f
        }

    fun hasActiveProceduralWarpOrBrush(layer: DesignLayer): Boolean =
        (layer.isGroup && layer.liveBooleanOp != LiveBooleanOperation.NONE) ||
            (layer.envelopeWarpType != EnvelopeWarpType.NONE &&
                (abs(layer.envelopeBend) > 0.005f || abs(layer.envelopeDistortH) > 0.005f || abs(layer.envelopeDistortV) > 0.005f)) ||
            hasActiveQuadPerspective(layer) ||
            hasActivePuppetWarp(layer) ||
            layer.vectorBrushMode != VectorBrushMode.NONE

    fun applyQuadPerspectiveToPath(
        source: Path,
        layer: DesignLayer
    ): Path {
        if (!hasActiveQuadPerspective(layer)) return source
        val w = layer.width.coerceAtLeast(1f)
        val h = layer.height.coerceAtLeast(1f)
        val src = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
        val dst = floatArrayOf(
            layer.quadTopLeftX, layer.quadTopLeftY,
            w + layer.quadTopRightX, layer.quadTopRightY,
            w + layer.quadBottomRightX, h + layer.quadBottomRightY,
            layer.quadBottomLeftX, h + layer.quadBottomLeftY
        )
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return source

        val out = Path()
        out.fillType = source.fillType
        val pm = PathMeasure(source, false)
        val pos = FloatArray(2)
        val mapped = FloatArray(2)
        do {
            val len = pm.length
            if (len < 0.5f) continue
            val steps = (len / 4.5f).toInt().coerceIn(16, 180)
            for (i in 0..steps) {
                pm.getPosTan(len * i / steps.toFloat(), pos, null)
                mapped[0] = pos[0]
                mapped[1] = pos[1]
                matrix.mapPoints(mapped)
                if (i == 0) out.moveTo(mapped[0], mapped[1]) else out.lineTo(mapped[0], mapped[1])
            }
            if (pm.isClosed) out.close()
        } while (pm.nextContour())
        return if (out.isEmpty) source else out
    }

    /**
     * Evaluates a layer's local vector path with Envelope Warp, 4-Corner Perspective Pin,
     * and Live Puppet Warp pin deformations baked in order.
     */
    fun buildUnifiedWarpedLocalPath(layer: DesignLayer): Path {
        val base = ShapeMath.createPathForLayer(layer)
        val envWarped = if (layer.envelopeWarpType != EnvelopeWarpType.NONE) {
            applyEnvelopeWarpToPath(
                source = base,
                w = layer.width,
                h = layer.height,
                warpType = layer.envelopeWarpType,
                bend = layer.envelopeBend,
                distortH = layer.envelopeDistortH,
                distortV = layer.envelopeDistortV
            )
        } else base
        val puppetWarped = if (hasActivePuppetWarp(layer)) {
            com.example.ui.canvas.PuppetWarpAndMockupStudioEngine.deformPathByPuppetPins(
                sourcePath = envWarped,
                w = layer.width,
                h = layer.height,
                pins = layer.puppetPins
            )
        } else envWarped
        return if (hasActiveQuadPerspective(layer)) {
            applyQuadPerspectiveToPath(puppetWarped, layer)
        } else puppetWarped
    }

    /**
     * Converts a Live Boolean Pathfinder Group or any layer with active Envelope Warp,
     * 4-Corner Perspective Pin, Puppet Warp pins, or Vector Brush into a normalized editable
     * Bezier [LayerType.PATH] in artboard coordinates.
     */
    fun expandLayerOrBooleanGroupToEditablePath(
        targetLayer: DesignLayer,
        allLayers: List<DesignLayer>
    ): DesignLayer? {
        if (targetLayer.isGroup || targetLayer.type == LayerType.GROUP) {
            if (targetLayer.liveBooleanOp == LiveBooleanOperation.NONE) return null
            val children = allLayers.filter { it.groupId == targetLayer.id && it.visible }
            if (children.isEmpty()) return null
            val compound = com.example.ui.canvas.PuppetWarpAndMockupStudioEngine.computeLiveBooleanGroupPath(
                groupLayer = targetLayer,
                allLayers = allLayers,
                buildLayerLocalPath = { child -> buildUnifiedWarpedLocalPath(child) }
            ) ?: return null
            val loops = flattenPathContours(compound, stepPx = 4.5f)
            if (loops.isEmpty()) return null
            val styleDonor = children.lastOrNull() ?: targetLayer
            return buildNormalizedPathLayer(
                template = styleDonor.copy(
                    groupId = targetLayer.groupId,
                    isGroup = false,
                    childIds = emptyList(),
                    rotation = targetLayer.rotation,
                    scaleX = targetLayer.scaleX,
                    scaleY = targetLayer.scaleY
                ),
                name = "${targetLayer.name} (Baked Path)",
                loopsCanvas = loops.map { (pts, closed) ->
                    pts.map { Pt(it.x + targetLayer.x, it.y + targetLayer.y) } to closed
                },
                fillColor = styleDonor.fillColor,
                strokeWidth = styleDonor.strokeWidth,
                strokeColor = styleDonor.strokeColor
            ).copy(
                envelopeWarpType = EnvelopeWarpType.NONE,
                envelopeBend = 0f,
                envelopeDistortH = 0f,
                envelopeDistortV = 0f,
                quadTopLeftX = 0f,
                quadTopLeftY = 0f,
                quadTopRightX = 0f,
                quadTopRightY = 0f,
                quadBottomRightX = 0f,
                quadBottomRightY = 0f,
                quadBottomLeftX = 0f,
                quadBottomLeftY = 0f
            ).updateProStyle {
                copy(
                    liveBooleanOp = LiveBooleanOperation.NONE,
                    puppetPins = emptyList(),
                    perspectivePinModeActive = false
                )
            }
        }

        if (targetLayer.type == LayerType.IMAGE || targetLayer.type == LayerType.ADJUSTMENT || targetLayer.type == LayerType.TEXT) {
            return null
        }

        val warpedLocal = buildUnifiedWarpedLocalPath(targetLayer)
        val effectivePath = if (targetLayer.vectorBrushMode != VectorBrushMode.NONE) {
            val stamped = com.example.ui.canvas.ProVectorBrushAnd3DEngine.buildVectorBrushStampedPath(
                layer = targetLayer,
                path = warpedLocal,
                allLayers = allLayers,
                buildLayerLocalPath = { buildUnifiedWarpedLocalPath(it) }
            )
            if (!stamped.isEmpty) {
                if (targetLayer.fillEnabled) {
                    Path(warpedLocal).apply { addPath(stamped) }
                } else {
                    stamped
                }
            } else warpedLocal
        } else warpedLocal

        val loops = flattenPathContours(effectivePath, stepPx = 4.5f)
        if (loops.isEmpty()) return null
        val useBrushAsFill = targetLayer.vectorBrushMode != VectorBrushMode.NONE && !targetLayer.fillEnabled
        val resolvedFill = if (useBrushAsFill && targetLayer.strokeColor != 0) targetLayer.strokeColor else targetLayer.fillColor
        val resolvedStrokeW = if (targetLayer.vectorBrushMode != VectorBrushMode.NONE) 0f else targetLayer.strokeWidth

        return buildNormalizedPathLayer(
            template = targetLayer,
            name = "${targetLayer.name} (Baked Path)",
            loopsCanvas = loops.map { (pts, closed) ->
                pts.map { Pt(it.x + targetLayer.x, it.y + targetLayer.y) } to closed
            },
            fillColor = resolvedFill,
            strokeWidth = resolvedStrokeW,
            strokeColor = targetLayer.strokeColor
        ).copy(
            id = targetLayer.id,
            fillEnabled = targetLayer.fillEnabled || useBrushAsFill,
            envelopeWarpType = EnvelopeWarpType.NONE,
            envelopeBend = 0f,
            envelopeDistortH = 0f,
            envelopeDistortV = 0f,
            quadTopLeftX = 0f,
            quadTopLeftY = 0f,
            quadTopRightX = 0f,
            quadTopRightY = 0f,
            quadBottomRightX = 0f,
            quadBottomRightY = 0f,
            quadBottomLeftX = 0f,
            quadBottomLeftY = 0f
        ).updateProStyle {
            copy(
                puppetPins = emptyList(),
                perspectivePinModeActive = false,
                vectorBrushMode = VectorBrushMode.NONE
            )
        }
    }
}

