package com.example.ui.canvas

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.example.data.model.DesignLayer
import com.example.data.model.PathShapeNode
import com.example.data.model.Pro3DGeometryMode
import com.example.data.model.Pro3DMaterialPreset
import com.example.data.model.VectorBrushMode
import com.example.data.model.VectorBrushMotif
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Illustrator Vector Brush Studio (Pattern Repeat, Scatter, Art Brush & Custom Layer Brush along Paths)
 * and 3D Revolve (360° Lathe), Balloon Inflate Dome Shading, and Physically Inspired Material Shaders.
 */
object ProVectorBrushAnd3DEngine {

    /**
     * Renders an Illustrator-style Vector Brush along all contours of [path].
     * Supports built-in motifs (`CHAIN_LINK`, `LAUREL_LEAF`, `NEON_TUBE`, `HALFTONE_DOTS`,
     * `STITCHED_SEAM`, `RIBBON_BANNER`, `ARROW_STREAM`, `SPARKLE_TRAIL`) and `CUSTOM_LAYER`.
     */
    fun drawVectorBrushAlongPath(
        canvas: Canvas,
        layer: DesignLayer,
        path: Path,
        allLayers: List<DesignLayer>,
        alpha: Int,
        buildLayerLocalPath: (DesignLayer) -> Path?
    ) {
        val mode = layer.vectorBrushMode
        if (mode == VectorBrushMode.NONE) return

        val baseColor = if (layer.strokeWidth > 0f && layer.strokeColor != 0) {
            layer.strokeColor
        } else {
            layer.fillColor
        }
        val secondaryColor = if (layer.outerStrokeEnabled && layer.outerStrokeColor != 0) {
            layer.outerStrokeColor
        } else {
            layer.fillColorEnd
        }
        val baseSize = layer.strokeWidth.takeIf { it >= 2f } ?: 14f

        val customSourcePath: Path? = if (layer.vectorBrushMotif == VectorBrushMotif.CUSTOM_LAYER) {
            val sourceLayer = allLayers.firstOrNull {
                it.id == layer.vectorBrushSourceLayerId && it.id != layer.id
            } ?: allLayers.firstOrNull {
                it.id != layer.id && !it.isGroup && it.visible
            }
            sourceLayer?.let { src ->
                val raw = buildLayerLocalPath(src)
                if (raw != null && !raw.isEmpty) {
                    normalizePathToUnitStamp(raw, baseSize * 1.4f)
                } else null
            }
        } else null

        val effectiveAlpha = (alpha * layer.vectorBrushOpacity.coerceIn(0.1f, 1f)).toInt().coerceIn(0, 255)
        val pngStampBitmap = if (layer.vectorBrushMotif == VectorBrushMotif.PNG_STAMP) {
            CustomBrushAndPatternEngine.loadStampBitmap(layer.vectorBrushStampPath)
        } else null

        if (mode == VectorBrushMode.ART_STRETCH && layer.vectorBrushMotif != VectorBrushMotif.PNG_STAMP) {
            drawArtStretchBrush(canvas, layer, path, baseColor, secondaryColor, baseSize, effectiveAlpha, customSourcePath)
            return
        }

        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        val spacing = layer.vectorBrushSpacing.coerceIn(6f, 120f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var stepIndex = 0
        val seedBase = layer.id.hashCode()

        val samplePressureAt = buildArcLengthPressureSampler(layer.pathNodes)

        do {
            val length = pm.length
            if (length >= 2f) {
                var d = 0f
                while (d <= length) {
                    if (pm.getPosTan(d, pos, tan)) {
                        val t = (d / length).coerceIn(0f, 1f)
                        val taperMult = CustomBrushAndPatternEngine.computeTaperMultiplier(
                            t = t,
                            taperStart = layer.vectorBrushTaperStart,
                            taperEnd = layer.vectorBrushTaperEnd
                        )
                        val pVal = samplePressureAt(t)
                        val pressureSizeMult = CustomBrushAndPatternEngine.computePressureSizeMultiplier(
                            pressure = pVal,
                            sensitivity = layer.vectorBrushPressureSize
                        )
                        val pressureAlphaMult = CustomBrushAndPatternEngine.computePressureOpacityMultiplier(
                            pressure = pVal,
                            sensitivity = layer.vectorBrushPressureOpacity
                        )
                        val stampAlpha = (effectiveAlpha * pressureAlphaMult).toInt().coerceIn(8, 255)
                        val tangentDeg = (atan2(tan[1].toDouble(), tan[0].toDouble()) * 180.0 / PI).toFloat()
                        val normalX = -tan[1]
                        val normalY = tan[0]

                        val rand1 = pseudoSignedFloat(seedBase, stepIndex, 1)
                        val rand2 = pseudoSignedFloat(seedBase, stepIndex, 2)
                        val rand3 = pseudoSignedFloat(seedBase, stepIndex, 3)

                        val scatterOffset = if (mode == VectorBrushMode.SCATTER) {
                            rand1 * layer.vectorBrushScatterJitter
                        } else {
                            rand1 * (layer.vectorBrushScatterJitter * 0.35f)
                        }
                        val angleJitter = rand2 * layer.vectorBrushAngleJitter
                        val scaleFactor = (1f + rand3 * layer.vectorBrushScaleJitter).coerceIn(0.25f, 2.4f) *
                            taperMult * pressureSizeMult

                        val drawX = pos[0] + normalX * scatterOffset
                        val drawY = pos[1] + normalY * scatterOffset
                        val finalAngle = (if (layer.vectorBrushFollowTangent) tangentDeg else 0f) +
                            layer.vectorBrushBaseRotation + angleJitter
                        val motifSize = (baseSize * scaleFactor).coerceAtLeast(3f)

                        canvas.save()
                        canvas.translate(drawX, drawY)
                        canvas.rotate(finalAngle)
                        if (layer.vectorBrushMotif == VectorBrushMotif.PNG_STAMP && pngStampBitmap != null) {
                            CustomBrushAndPatternEngine.drawPngStampAtOrigin(
                                canvas = canvas,
                                stamp = pngStampBitmap,
                                size = motifSize,
                                tintColor = baseColor,
                                tintEnabled = layer.vectorBrushTintStamp,
                                alpha = stampAlpha,
                                paint = paint
                            )
                        } else {
                            drawSingleBrushMotif(
                                canvas = canvas,
                                motif = layer.vectorBrushMotif,
                                customStamp = customSourcePath,
                                size = motifSize,
                                stepIndex = stepIndex,
                                primaryColor = baseColor,
                                secondaryColor = secondaryColor,
                                alpha = stampAlpha,
                                paint = paint
                            )
                        }
                        canvas.restore()
                    }
                    stepIndex++
                    d += spacing
                }
            }
        } while (pm.nextContour())
    }

    /**
     * Builds a smoothed, cumulative arc-length parameterized pressure lookup function `[0..1] -> pressure`.
     * Prevents stylus pressure drift when brush strokes combine slow dense regions with fast sparse segments.
     */
    internal fun buildArcLengthPressureSampler(nodes: List<PathShapeNode>): (Float) -> Float {
        if (nodes.size < 2 || nodes.none { kotlin.math.abs(it.pressure - 1f) > 0.03f }) {
            return { 1f }
        }
        val n = nodes.size
        // 3-point weighted smoothing (preserving endpoints) to remove stylus digitization jitter
        val smoothed = FloatArray(n) { i ->
            when {
                i == 0 || i == n - 1 -> nodes[i].pressure.coerceIn(0.05f, 1.5f)
                else -> (0.25f * nodes[i - 1].pressure + 0.50f * nodes[i].pressure + 0.25f * nodes[i + 1].pressure).coerceIn(0.05f, 1.5f)
            }
        }
        // Cumulative arc length along cubic Bezier segments (average of chord + control polygon)
        val cumLen = FloatArray(n)
        var total = 0f
        for (i in 1 until n) {
            val a = nodes[i - 1]
            val b = nodes[i]
            val chord = hypot(b.x - a.x, b.y - a.y)
            val poly = hypot(a.cp2x - a.x, a.cp2y - a.y) +
                hypot(b.cp1x - a.cp2x, b.cp1y - a.cp2y) +
                hypot(b.x - b.cp1x, b.y - b.cp1y)
            total += 0.5f * (chord + poly)
            cumLen[i] = total
        }
        if (total < 1e-3f) {
            return { t ->
                val fIdx = (t.coerceIn(0f, 1f) * (n - 1)).coerceIn(0f, (n - 1).toFloat())
                val i0 = fIdx.toInt()
                val i1 = (i0 + 1).coerceAtMost(n - 1)
                val frac = fIdx - i0
                smoothed[i0] * (1f - frac) + smoothed[i1] * frac
            }
        }
        val normArc = FloatArray(n) { i -> cumLen[i] / total }
        return { t ->
            val u = t.coerceIn(0f, 1f)
            var lo = 0
            var hi = n - 1
            while (lo + 1 < hi) {
                val mid = (lo + hi) ushr 1
                if (normArc[mid] <= u) lo = mid else hi = mid
            }
            val span = (normArc[hi] - normArc[lo]).coerceAtLeast(1e-5f)
            val frac = ((u - normArc[lo]) / span).coerceIn(0f, 1f)
            smoothed[lo] * (1f - frac) + smoothed[hi] * frac
        }
    }

    private fun drawArtStretchBrush(
        canvas: Canvas,
        layer: DesignLayer,
        path: Path,
        primaryColor: Int,
        secondaryColor: Int,
        baseSize: Float,
        alpha: Int,
        customStamp: Path?
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (layer.vectorBrushMotif) {
            VectorBrushMotif.NEON_TUBE -> {
                // Outer neon halo
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                paint.color = applyAlpha(primaryColor, (alpha * 0.42f).toInt())
                paint.strokeWidth = baseSize * 2.1f
                paint.maskFilter = BlurMaskFilter((baseSize * 0.85f).coerceAtLeast(2f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(path, paint)

                // Mid saturated tube
                paint.maskFilter = null
                paint.color = applyAlpha(primaryColor, (alpha * 0.88f).toInt())
                paint.strokeWidth = baseSize * 1.05f
                canvas.drawPath(path, paint)

                // Hot white core
                paint.color = applyAlpha(Color.WHITE, alpha)
                paint.strokeWidth = (baseSize * 0.36f).coerceAtLeast(1.5f)
                canvas.drawPath(path, paint)
            }
            else -> {
                // Tapered artistic brush along path contour + subtle inner highlight rib
                val pm = PathMeasure(path, false)
                val pos = FloatArray(2)
                val tan = FloatArray(2)
                do {
                    val len = pm.length
                    if (len >= 4f) {
                        val ribbon = Path()
                        val samples = (len / 5f).toInt().coerceIn(12, 160)
                        val leftPts = ArrayList<Pair<Float, Float>>(samples + 1)
                        val rightPts = ArrayList<Pair<Float, Float>>(samples + 1)
                        for (i in 0..samples) {
                            val t = i.toFloat() / samples
                            val dist = t * len
                            if (pm.getPosTan(dist, pos, tan)) {
                                val nx = -tan[1]
                                val ny = tan[0]
                                val hasCustomTaper = layer.vectorBrushTaperStart > 0.01f || layer.vectorBrushTaperEnd > 0.01f
                                val profile = if (hasCustomTaper) {
                                    CustomBrushAndPatternEngine.computeTaperMultiplier(
                                        t = t,
                                        taperStart = layer.vectorBrushTaperStart,
                                        taperEnd = layer.vectorBrushTaperEnd
                                    )
                                } else {
                                    sin(t * PI).toFloat().coerceIn(0.18f, 1f)
                                }
                                val halfW = baseSize * 0.65f * profile
                                leftPts.add((pos[0] + nx * halfW) to (pos[1] + ny * halfW))
                                rightPts.add((pos[0] - nx * halfW) to (pos[1] - ny * halfW))
                            }
                        }
                        if (leftPts.isNotEmpty()) {
                            ribbon.moveTo(leftPts[0].first, leftPts[0].second)
                            for (i in 1 until leftPts.size) {
                                ribbon.lineTo(leftPts[i].first, leftPts[i].second)
                            }
                            for (i in rightPts.lastIndex downTo 0) {
                                ribbon.lineTo(rightPts[i].first, rightPts[i].second)
                            }
                            ribbon.close()
                            paint.style = Paint.Style.FILL
                            paint.color = applyAlpha(primaryColor, alpha)
                            canvas.drawPath(ribbon, paint)

                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = (baseSize * 0.16f).coerceAtLeast(1f)
                            paint.color = applyAlpha(secondaryColor, (alpha * 0.75f).toInt())
                            canvas.drawPath(path, paint)
                        }
                    }
                } while (pm.nextContour())

                if (customStamp != null) {
                    paint.style = Paint.Style.FILL
                    paint.color = applyAlpha(secondaryColor, alpha)
                    val pm2 = PathMeasure(path, false)
                    if (pm2.length > 0f && pm2.getPosTan(pm2.length * 0.5f, pos, tan)) {
                        canvas.save()
                        canvas.translate(pos[0], pos[1])
                        canvas.drawPath(customStamp, paint)
                        canvas.restore()
                    }
                }
            }
        }
    }

    private fun drawSingleBrushMotif(
        canvas: Canvas,
        motif: VectorBrushMotif,
        customStamp: Path?,
        size: Float,
        stepIndex: Int,
        primaryColor: Int,
        secondaryColor: Int,
        alpha: Int,
        paint: Paint
    ) {
        val r = (size * 0.5f).coerceAtLeast(3f)
        when (motif) {
            VectorBrushMotif.CUSTOM_LAYER, VectorBrushMotif.PNG_STAMP -> {
                if (customStamp != null) {
                    paint.style = Paint.Style.FILL
                    paint.color = applyAlpha(primaryColor, alpha)
                    canvas.drawPath(customStamp, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = (r * 0.14f).coerceAtLeast(1f)
                    paint.color = applyAlpha(secondaryColor, (alpha * 0.85f).toInt())
                    canvas.drawPath(customStamp, paint)
                } else {
                    drawSparkleMotif(canvas, r, primaryColor, secondaryColor, alpha, paint)
                }
            }
            VectorBrushMotif.CHAIN_LINK -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = (r * 0.34f).coerceAtLeast(1.5f)
                val isEven = stepIndex % 2 == 0
                paint.color = applyAlpha(if (isEven) primaryColor else secondaryColor, alpha)
                val rect = RectF(-r * 0.95f, -r * (if (isEven) 0.52f else 0.32f), r * 0.95f, r * (if (isEven) 0.52f else 0.32f))
                canvas.drawRoundRect(rect, r * 0.45f, r * 0.45f, paint)
            }
            VectorBrushMotif.LAUREL_LEAF -> {
                paint.style = Paint.Style.FILL
                paint.color = applyAlpha(primaryColor, alpha)
                val leaf = Path().apply {
                    // Upper leaf
                    moveTo(-r * 0.4f, 0f)
                    quadTo(0f, -r * 0.95f, r * 0.85f, -r * 0.25f)
                    quadTo(0f, -r * 0.15f, -r * 0.4f, 0f)
                    // Lower leaf
                    moveTo(-r * 0.4f, 0f)
                    quadTo(0f, r * 0.95f, r * 0.85f, r * 0.25f)
                    quadTo(0f, r * 0.15f, -r * 0.4f, 0f)
                    close()
                }
                canvas.drawPath(leaf, paint)
            }
            VectorBrushMotif.NEON_TUBE -> {
                paint.style = Paint.Style.FILL
                paint.color = applyAlpha(primaryColor, (alpha * 0.45f).toInt())
                canvas.drawCircle(0f, 0f, r * 1.15f, paint)
                paint.color = applyAlpha(Color.WHITE, alpha)
                canvas.drawCircle(0f, 0f, r * 0.48f, paint)
            }
            VectorBrushMotif.HALFTONE_DOTS -> {
                paint.style = Paint.Style.FILL
                val pulse = 0.55f + 0.45f * sin(stepIndex * 0.65f)
                paint.color = applyAlpha(if (stepIndex % 2 == 0) primaryColor else secondaryColor, alpha)
                canvas.drawCircle(0f, 0f, r * pulse, paint)
            }
            VectorBrushMotif.STITCHED_SEAM -> {
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = (r * 0.28f).coerceAtLeast(1.4f)
                paint.color = applyAlpha(primaryColor, alpha)
                canvas.drawLine(-r * 0.65f, -r * 0.35f, r * 0.65f, r * 0.35f, paint)
                paint.color = applyAlpha(secondaryColor, (alpha * 0.85f).toInt())
                canvas.drawLine(-r * 0.65f, r * 0.35f, r * 0.65f, -r * 0.35f, paint)
            }
            VectorBrushMotif.RIBBON_BANNER -> {
                paint.style = Paint.Style.FILL
                paint.color = applyAlpha(if (stepIndex % 2 == 0) primaryColor else secondaryColor, alpha)
                val seg = Path().apply {
                    moveTo(-r * 0.8f, -r * 0.55f)
                    lineTo(r * 0.8f, -r * 0.35f)
                    lineTo(r * 0.8f, r * 0.55f)
                    lineTo(-r * 0.8f, r * 0.35f)
                    close()
                }
                canvas.drawPath(seg, paint)
            }
            VectorBrushMotif.ARROW_STREAM -> {
                paint.style = Paint.Style.FILL
                paint.color = applyAlpha(primaryColor, alpha)
                val chevron = Path().apply {
                    moveTo(-r * 0.7f, -r * 0.65f)
                    lineTo(r * 0.75f, 0f)
                    lineTo(-r * 0.7f, r * 0.65f)
                    lineTo(-r * 0.25f, 0f)
                    close()
                }
                canvas.drawPath(chevron, paint)
            }
            VectorBrushMotif.SPARKLE_TRAIL -> {
                drawSparkleMotif(canvas, r, primaryColor, secondaryColor, alpha, paint)
            }
        }
    }

    private fun drawSparkleMotif(
        canvas: Canvas,
        r: Float,
        primaryColor: Int,
        secondaryColor: Int,
        alpha: Int,
        paint: Paint
    ) {
        paint.style = Paint.Style.FILL
        paint.color = applyAlpha(primaryColor, alpha)
        val star = Path().apply {
            moveTo(0f, -r)
            quadTo(r * 0.18f, -r * 0.18f, r, 0f)
            quadTo(r * 0.18f, r * 0.18f, 0f, r)
            quadTo(-r * 0.18f, r * 0.18f, -r, 0f)
            quadTo(-r * 0.18f, -r * 0.18f, 0f, -r)
            close()
        }
        canvas.drawPath(star, paint)
        paint.color = applyAlpha(secondaryColor, alpha)
        canvas.drawCircle(0f, 0f, r * 0.22f, paint)
    }

    private fun normalizePathToUnitStamp(source: Path, targetDiameter: Float): Path {
        val bounds = RectF()
        source.computeBounds(bounds, true)
        val w = bounds.width().coerceAtLeast(1f)
        val h = bounds.height().coerceAtLeast(1f)
        val scale = targetDiameter / max(w, h)
        val m = Matrix().apply {
            postTranslate(-bounds.centerX(), -bounds.centerY())
            postScale(scale, scale)
        }
        val out = Path(source)
        out.transform(m)
        return out
    }

    /**
     * Renders Illustrator 3D Revolve (360° Lathe around vertical axis) or Balloon Inflate (3D puffy dome rings).
     */
    fun draw3DRevolveAndInflate(
        canvas: Canvas,
        layer: DesignLayer,
        basePath: Path,
        alpha: Int
    ) {
        if (!layer.is3DEnabled) return
        when (layer.mode3DType) {
            Pro3DGeometryMode.REVOLVE_LATHE -> draw3DRevolveLathe(canvas, layer, basePath, alpha)
            Pro3DGeometryMode.INFLATE_BALLOON -> draw3DBalloonInflate(canvas, layer, basePath, alpha)
            Pro3DGeometryMode.EXTRUDE -> Unit
        }
    }

    private fun draw3DRevolveLathe(
        canvas: Canvas,
        layer: DesignLayer,
        basePath: Path,
        alpha: Int
    ) {
        val bounds = RectF()
        basePath.computeBounds(bounds, true)
        if (bounds.isEmpty) return

        val axisX = bounds.left + layer.revolveAxisOffsetPx
        val sweepRad = (layer.revolveSweepDeg.coerceIn(30f, 360f) * PI / 180.0).toFloat()
        val steps = 24
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val lightRad = (layer.extrusionLightAngle * PI / 180.0).toFloat()
        val lx = cos(lightRad)
        val ly = sin(lightRad)
        val baseCol = layer.fillColor
        val mat = Matrix()
        val slicePath = Path()

        // Sort slices from back (min cos(theta)) to front (max cos(theta)) for correct painter's order
        val sliceIndices = (0..steps).sortedBy { idx ->
            val theta = (idx.toFloat() / steps) * sweepRad
            sin(theta)
        }

        for (i in sliceIndices) {
            val t = i.toFloat() / steps
            val theta = t * sweepRad
            val cosT = cos(theta)
            val sinT = sin(theta)

            // Project 3D rotation around vertical axis at axisX with slight isometric pitch
            mat.reset()
            mat.postTranslate(-axisX, -bounds.centerY())
            mat.postScale(cosT, 1f)
            val depthShiftY = sinT * (layer.depth3D.coerceIn(8f, 120f) * 0.35f)
            mat.postTranslate(axisX + sinT * (bounds.width() * 0.35f), bounds.centerY() + depthShiftY)

            slicePath.set(basePath)
            slicePath.transform(mat)

            // Normal lighting based on lathe angle theta
            val ndotl = (cosT * lx + sinT * ly).coerceIn(-1f, 1f)
            val shadeColor = shadeMaterialColor(
                baseColor = baseCol,
                material = layer.material3DType,
                ndotl = ndotl,
                roughness = layer.materialRoughness,
                metallic = layer.materialMetallic
            )
            paint.color = applyAlpha(shadeColor, alpha)
            canvas.drawPath(slicePath, paint)
        }
    }

    private fun draw3DBalloonInflate(
        canvas: Canvas,
        layer: DesignLayer,
        basePath: Path,
        alpha: Int
    ) {
        val bounds = RectF()
        basePath.computeBounds(bounds, true)
        if (bounds.isEmpty) return

        val volume = layer.inflateVolume.coerceIn(0.1f, 1.5f)
        val rings = 14
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val mat = Matrix()
        val ringPath = Path()
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val lightRad = (layer.extrusionLightAngle * PI / 180.0).toFloat()
        val lx = cos(lightRad) * 0.65f
        val ly = sin(lightRad) * 0.65f
        val maxLift = layer.depth3D.coerceIn(6f, 90f) * 0.42f * volume

        canvas.save()
        canvas.clipPath(basePath)
        for (i in 0..rings) {
            val u = i.toFloat() / rings // 0 = outer edge, 1 = dome apex
            val scale = 1f - u * 0.72f
            val nz = kotlin.math.sqrt((1f - (1f - u) * (1f - u)).coerceIn(0f, 1f))
            val ndotl = ((1f - u) * (-lx - ly) + nz * 0.88f).coerceIn(-1f, 1f)

            val domeColor = shadeMaterialColor(
                baseColor = layer.fillColor,
                material = layer.material3DType,
                ndotl = ndotl,
                roughness = layer.materialRoughness,
                metallic = layer.materialMetallic
            )

            mat.reset()
            mat.postTranslate(-cx, -cy)
            mat.postScale(scale, scale)
            mat.postTranslate(
                cx - lx * maxLift * u,
                cy - ly * maxLift * u
            )
            ringPath.set(basePath)
            ringPath.transform(mat)

            paint.color = applyAlpha(domeColor, alpha)
            canvas.drawPath(ringPath, paint)
        }
        canvas.restore()
    }

    /**
     * Renders physically inspired 3D material surface reflections (`METALLIC_CHROME`, `BRUSHED_GOLD`,
     * `FROSTED_GLASS`, `NEON_EMISSIVE`) clipped inside [targetPath].
     */
    fun draw3DMaterialSurfaceOverlay(
        canvas: Canvas,
        layer: DesignLayer,
        targetPath: Path,
        alpha: Int
    ) {
        val material = layer.material3DType
        if (material == Pro3DMaterialPreset.MATTE_CLAY) return

        val bounds = RectF()
        targetPath.computeBounds(bounds, true)
        if (bounds.width() < 2f || bounds.height() < 2f) return

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        canvas.save()
        canvas.clipPath(targetPath)

        when (material) {
            Pro3DMaterialPreset.METALLIC_CHROME -> {
                val specAlpha = ((1f - layer.materialRoughness * 0.6f) * layer.materialMetallic * alpha).toInt().coerceIn(20, 255)
                paint.shader = LinearGradient(
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom,
                    intArrayOf(
                        applyAlpha(0xFFFFFFFF.toInt(), specAlpha),
                        applyAlpha(0xFF8FA8C8.toInt(), (specAlpha * 0.7f).toInt()),
                        applyAlpha(0xFF1A2233.toInt(), (specAlpha * 0.85f).toInt()),
                        applyAlpha(0xFFFFFFFF.toInt(), specAlpha),
                        applyAlpha(0xFFCED8E6.toInt(), (specAlpha * 0.65f).toInt())
                    ),
                    floatArrayOf(0f, 0.32f, 0.50f, 0.58f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(bounds, paint)
            }
            Pro3DMaterialPreset.BRUSHED_GOLD -> {
                val specAlpha = ((0.55f + 0.45f * layer.materialMetallic) * alpha).toInt().coerceIn(30, 255)
                paint.shader = LinearGradient(
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom,
                    intArrayOf(
                        applyAlpha(0xFFFFF4B8.toInt(), specAlpha),
                        applyAlpha(0xFFD4AF37.toInt(), (specAlpha * 0.88f).toInt()),
                        applyAlpha(0xFF7A5805.toInt(), (specAlpha * 0.82f).toInt()),
                        applyAlpha(0xFFFFE57F.toInt(), specAlpha)
                    ),
                    floatArrayOf(0f, 0.4f, 0.68f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(bounds, paint)
            }
            Pro3DMaterialPreset.FROSTED_GLASS -> {
                val glassAlpha = (alpha * 0.55f).toInt().coerceIn(20, 220)
                paint.shader = LinearGradient(
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom,
                    intArrayOf(
                        applyAlpha(0xE6FFFFFF.toInt(), glassAlpha),
                        applyAlpha(0x66D8ECFF.toInt(), (glassAlpha * 0.6f).toInt()),
                        applyAlpha(0xB3FFFFFF.toInt(), (glassAlpha * 0.85f).toInt())
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(bounds, paint)

                // Crisp frosted rim highlight
                val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                    color = applyAlpha(Color.WHITE, (alpha * 0.78f).toInt())
                }
                canvas.drawPath(targetPath, rimPaint)
            }
            Pro3DMaterialPreset.NEON_EMISSIVE -> {
                val cx = bounds.centerX()
                val cy = bounds.centerY()
                val rad = max(bounds.width(), bounds.height()) * 0.6f
                paint.shader = RadialGradient(
                    cx,
                    cy,
                    rad.coerceAtLeast(4f),
                    intArrayOf(
                        applyAlpha(Color.WHITE, alpha),
                        applyAlpha(layer.fillColor, (alpha * 0.88f).toInt()),
                        applyAlpha(layer.fillColorEnd, (alpha * 0.45f).toInt())
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(bounds, paint)
            }
            Pro3DMaterialPreset.GLOSSY_PLASTIC -> {
                val sheenAlpha = ((1f - layer.materialRoughness * 0.5f) * alpha * 0.65f).toInt().coerceIn(20, 210)
                paint.shader = LinearGradient(
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom,
                    intArrayOf(
                        applyAlpha(Color.WHITE, sheenAlpha),
                        applyAlpha(Color.TRANSPARENT, 0),
                        applyAlpha(0x33000000, (sheenAlpha * 0.55f).toInt())
                    ),
                    floatArrayOf(0f, 0.42f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(bounds, paint)
            }
            Pro3DMaterialPreset.MATTE_CLAY -> Unit
        }

        canvas.restore()
    }

    private fun shadeMaterialColor(
        baseColor: Int,
        material: Pro3DMaterialPreset,
        ndotl: Float,
        roughness: Float,
        metallic: Float
    ): Int {
        val baseR = Color.red(baseColor)
        val baseG = Color.green(baseColor)
        val baseB = Color.blue(baseColor)

        val (targetR, targetG, targetB) = when (material) {
            Pro3DMaterialPreset.METALLIC_CHROME -> Triple(
                (baseR * 0.35f + 215 * 0.65f).toInt(),
                (baseG * 0.35f + 225 * 0.65f).toInt(),
                (baseB * 0.35f + 240 * 0.65f).toInt()
            )
            Pro3DMaterialPreset.BRUSHED_GOLD -> Triple(
                (baseR * 0.25f + 228 * 0.75f).toInt(),
                (baseG * 0.25f + 182 * 0.75f).toInt(),
                (baseB * 0.25f + 64 * 0.75f).toInt()
            )
            Pro3DMaterialPreset.FROSTED_GLASS -> Triple(
                (baseR * 0.45f + 235 * 0.55f).toInt(),
                (baseG * 0.45f + 245 * 0.55f).toInt(),
                (baseB * 0.45f + 255 * 0.55f).toInt()
            )
            Pro3DMaterialPreset.NEON_EMISSIVE -> Triple(
                min(255, (baseR * 1.25f + 40).toInt()),
                min(255, (baseG * 1.25f + 40).toInt()),
                min(255, (baseB * 1.25f + 40).toInt())
            )
            Pro3DMaterialPreset.GLOSSY_PLASTIC -> Triple(
                min(255, (baseR * 1.06f + 8).toInt()),
                min(255, (baseG * 1.06f + 8).toInt()),
                min(255, (baseB * 1.06f + 8).toInt())
            )
            Pro3DMaterialPreset.MATTE_CLAY -> Triple(baseR, baseG, baseB)
        }

        val diffuse = (0.58f + 0.42f * ndotl).coerceIn(0.22f, 1.2f)
        val specPower = ((1f - roughness) * 14f).coerceAtLeast(2f)
        val spec = if (ndotl > 0f) {
            Math.pow(ndotl.toDouble(), specPower.toDouble()).toFloat() * (0.25f + 0.65f * metallic)
        } else 0f

        val r = (targetR * diffuse + 255f * spec).toInt().coerceIn(0, 255)
        val g = (targetG * diffuse + 255f * spec).toInt().coerceIn(0, 255)
        val b = (targetB * diffuse + 255f * spec).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(baseColor), r, g, b)
    }

    private fun pseudoSignedFloat(seed: Int, index: Int, channel: Int): Float {
        var h = seed xor (index * 374761393) xor (channel * 668265263)
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0x7FFFFFFF) % 2000 - 1000) / 1000f
    }

    private fun applyAlpha(color: Int, alpha: Int): Int {
        val a = ((Color.alpha(color) / 255f) * alpha).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    /**
     * Builds a pure compound vector [Path] containing all vector brush motif stamps along [path]
     * (or the tapered ribbon for [VectorBrushMode.ART_STRETCH]) for SVG export and in-editor Expand to Path.
     */
    fun buildVectorBrushStampedPath(
        layer: DesignLayer,
        path: Path,
        allLayers: List<DesignLayer>,
        buildLayerLocalPath: (DesignLayer) -> Path?
    ): Path {
        val out = Path()
        val mode = layer.vectorBrushMode
        if (mode == VectorBrushMode.NONE) return out

        val baseSize = layer.strokeWidth.takeIf { it >= 2f } ?: 14f
        val customSourcePath: Path? = if (layer.vectorBrushMotif == VectorBrushMotif.CUSTOM_LAYER) {
            val sourceLayer = allLayers.firstOrNull {
                it.id == layer.vectorBrushSourceLayerId && it.id != layer.id
            } ?: allLayers.firstOrNull {
                it.id != layer.id && !it.isGroup && it.visible
            }
            sourceLayer?.let { src ->
                val raw = buildLayerLocalPath(src)
                if (raw != null && !raw.isEmpty) {
                    normalizePathToUnitStamp(raw, baseSize * 1.4f)
                } else null
            }
        } else null

        if (mode == VectorBrushMode.ART_STRETCH) {
            val pm = PathMeasure(path, false)
            val pos = FloatArray(2)
            val tan = FloatArray(2)
            do {
                val len = pm.length
                if (len >= 4f) {
                    val samples = (len / 5f).toInt().coerceIn(12, 160)
                    val leftPts = ArrayList<Pair<Float, Float>>(samples + 1)
                    val rightPts = ArrayList<Pair<Float, Float>>(samples + 1)
                    for (i in 0..samples) {
                        val t = i.toFloat() / samples
                        if (pm.getPosTan(t * len, pos, tan)) {
                            val nx = -tan[1]
                            val ny = tan[0]
                            val profile = sin(t * PI).toFloat().coerceIn(0.18f, 1f)
                            val halfW = baseSize * 0.65f * profile
                            leftPts.add((pos[0] + nx * halfW) to (pos[1] + ny * halfW))
                            rightPts.add((pos[0] - nx * halfW) to (pos[1] - ny * halfW))
                        }
                    }
                    if (leftPts.isNotEmpty()) {
                        out.moveTo(leftPts[0].first, leftPts[0].second)
                        for (i in 1 until leftPts.size) out.lineTo(leftPts[i].first, leftPts[i].second)
                        for (i in rightPts.lastIndex downTo 0) out.lineTo(rightPts[i].first, rightPts[i].second)
                        out.close()
                    }
                }
            } while (pm.nextContour())
            return out
        }

        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        val spacing = layer.vectorBrushSpacing.coerceIn(6f, 120f)
        var stepIndex = 0
        val seedBase = layer.id.hashCode()
        val m = Matrix()

        val nodePressures = layer.pathNodes.map { it.pressure }
        val hasVariablePressure = nodePressures.size >= 2 && nodePressures.any { kotlin.math.abs(it - 1f) > 0.03f }
        fun samplePressureAt(t: Float): Float {
            if (!hasVariablePressure) return 1f
            val fIdx = (t.coerceIn(0f, 1f) * nodePressures.lastIndex).coerceIn(0f, nodePressures.lastIndex.toFloat())
            val i0 = fIdx.toInt()
            val i1 = (i0 + 1).coerceAtMost(nodePressures.lastIndex)
            val frac = fIdx - i0
            return nodePressures[i0] * (1f - frac) + nodePressures[i1] * frac
        }

        do {
            val length = pm.length
            if (length >= 2f) {
                var d = 0f
                while (d <= length) {
                    if (pm.getPosTan(d, pos, tan)) {
                        val t = (d / length).coerceIn(0f, 1f)
                        val taperMult = CustomBrushAndPatternEngine.computeTaperMultiplier(
                            t = t,
                            taperStart = layer.vectorBrushTaperStart,
                            taperEnd = layer.vectorBrushTaperEnd
                        )
                        val pressureSizeMult = CustomBrushAndPatternEngine.computePressureSizeMultiplier(
                            pressure = samplePressureAt(t),
                            sensitivity = layer.vectorBrushPressureSize
                        )
                        val tangentDeg = (atan2(tan[1].toDouble(), tan[0].toDouble()) * 180.0 / PI).toFloat()
                        val normalX = -tan[1]
                        val normalY = tan[0]
                        val rand1 = pseudoSignedFloat(seedBase, stepIndex, 1)
                        val rand2 = pseudoSignedFloat(seedBase, stepIndex, 2)
                        val rand3 = pseudoSignedFloat(seedBase, stepIndex, 3)
                        val scatterOffset = if (mode == VectorBrushMode.SCATTER) {
                            rand1 * layer.vectorBrushScatterJitter
                        } else {
                            rand1 * (layer.vectorBrushScatterJitter * 0.35f)
                        }
                        val angleJitter = rand2 * layer.vectorBrushAngleJitter
                        val scaleFactor = (1f + rand3 * layer.vectorBrushScaleJitter).coerceIn(0.25f, 2.4f) *
                            taperMult * pressureSizeMult
                        val drawX = pos[0] + normalX * scatterOffset
                        val drawY = pos[1] + normalY * scatterOffset
                        val finalAngle = (if (layer.vectorBrushFollowTangent) tangentDeg else 0f) +
                            layer.vectorBrushBaseRotation + angleJitter
                        val motifSize = (baseSize * scaleFactor).coerceAtLeast(3f)

                        val stamp = buildSingleBrushMotifPath(
                            motif = layer.vectorBrushMotif,
                            customStamp = customSourcePath,
                            size = motifSize,
                            stepIndex = stepIndex
                        )
                        m.reset()
                        m.postRotate(finalAngle)
                        m.postTranslate(drawX, drawY)
                        stamp.transform(m)
                        out.addPath(stamp)
                    }
                    stepIndex++
                    d += spacing
                }
            }
        } while (pm.nextContour())

        return out
    }

    private fun buildSingleBrushMotifPath(
        motif: VectorBrushMotif,
        customStamp: Path?,
        size: Float,
        stepIndex: Int
    ): Path {
        val r = (size * 0.5f).coerceAtLeast(3f)
        return when (motif) {
            VectorBrushMotif.CUSTOM_LAYER -> {
                if (customStamp != null) Path(customStamp) else buildSparkleMotifPath(r)
            }
            VectorBrushMotif.PNG_STAMP -> Path().apply {
                addCircle(0f, 0f, r * 0.75f, Path.Direction.CW)
            }
            VectorBrushMotif.CHAIN_LINK -> Path().apply {
                val isEven = stepIndex % 2 == 0
                val halfH = r * (if (isEven) 0.52f else 0.32f)
                addRoundRect(RectF(-r * 0.95f, -halfH, r * 0.95f, halfH), r * 0.45f, r * 0.45f, Path.Direction.CW)
            }
            VectorBrushMotif.LAUREL_LEAF -> Path().apply {
                moveTo(-r * 0.4f, 0f)
                quadTo(0f, -r * 0.95f, r * 0.85f, -r * 0.25f)
                quadTo(0f, -r * 0.15f, -r * 0.4f, 0f)
                moveTo(-r * 0.4f, 0f)
                quadTo(0f, r * 0.95f, r * 0.85f, r * 0.25f)
                quadTo(0f, r * 0.15f, -r * 0.4f, 0f)
                close()
            }
            VectorBrushMotif.NEON_TUBE -> Path().apply {
                addCircle(0f, 0f, r * 0.72f, Path.Direction.CW)
            }
            VectorBrushMotif.HALFTONE_DOTS -> Path().apply {
                val pulse = 0.55f + 0.45f * sin(stepIndex * 0.65f)
                addCircle(0f, 0f, r * pulse, Path.Direction.CW)
            }
            VectorBrushMotif.STITCHED_SEAM -> Path().apply {
                val t = (r * 0.14f).coerceAtLeast(1f)
                moveTo(-r * 0.65f, -r * 0.35f - t)
                lineTo(r * 0.65f, r * 0.35f - t)
                lineTo(r * 0.65f, r * 0.35f + t)
                lineTo(-r * 0.65f, -r * 0.35f + t)
                close()
                moveTo(-r * 0.65f, r * 0.35f - t)
                lineTo(r * 0.65f, -r * 0.35f - t)
                lineTo(r * 0.65f, -r * 0.35f + t)
                lineTo(-r * 0.65f, r * 0.35f + t)
                close()
            }
            VectorBrushMotif.RIBBON_BANNER -> Path().apply {
                moveTo(-r * 0.8f, -r * 0.55f)
                lineTo(r * 0.8f, -r * 0.35f)
                lineTo(r * 0.8f, r * 0.55f)
                lineTo(-r * 0.8f, r * 0.35f)
                close()
            }
            VectorBrushMotif.ARROW_STREAM -> Path().apply {
                moveTo(-r * 0.7f, -r * 0.65f)
                lineTo(r * 0.75f, 0f)
                lineTo(-r * 0.7f, r * 0.65f)
                lineTo(-r * 0.25f, 0f)
                close()
            }
            VectorBrushMotif.SPARKLE_TRAIL -> buildSparkleMotifPath(r)
        }
    }

    private fun buildSparkleMotifPath(r: Float): Path = Path().apply {
        moveTo(0f, -r)
        quadTo(r * 0.18f, -r * 0.18f, r, 0f)
        quadTo(r * 0.18f, r * 0.18f, 0f, r)
        quadTo(-r * 0.18f, r * 0.18f, -r, 0f)
        quadTo(-r * 0.18f, -r * 0.18f, 0f, -r)
        close()
    }
}
