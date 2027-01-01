package com.example.ui.canvas

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.example.data.model.DesignLayer
import com.example.data.model.EnvelopeWarpType
import com.example.data.model.FillType
import com.example.data.model.IntertwineWeaveZone
import com.example.data.model.LayerType
import com.example.data.model.PathFillRule
import com.example.data.model.PathShapeNode
import com.example.data.model.PerspectiveMockupPreset
import com.example.ui.editor.IllustratorGeometryEngine
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Offline Pro Studio Engine for:
 * 1. Live Envelope Mesh Warp on Bitmap/Image layers (`drawEnvelopeWarpedBitmap`)
 * 2. In-Canvas Multi-Color Image Trace (`traceBitmapToVectorLayers`) using color quantization + subpixel marching squares
 * 3. Live 4-Corner Perspective Pin Mockup presets & realistic directional surface lighting (`applyMockupPreset`, `drawMockupSurfaceShading`)
 * 4. Photoshop Layer Style Inner FX (`Inner Glow`, `Satin Sheen`) & PixelLab Double Stroke Gap rendering
 */
object EnvelopeWarpAndPerspectiveEngine {

    // -------------------------------------------------------------------------
    // 1. LIVE ENVELOPE WARP FOR BITMAP / IMAGE LAYERS
    // -------------------------------------------------------------------------

    fun drawEnvelopeWarpedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        w: Float,
        h: Float,
        warpType: EnvelopeWarpType,
        bend: Float,
        distortH: Float,
        distortV: Float,
        paint: Paint,
        meshCols: Int = 16,
        meshRows: Int = 16
    ) {
        if (warpType == EnvelopeWarpType.NONE ||
            (abs(bend) < 0.005f && abs(distortH) < 0.005f && abs(distortV) < 0.005f)
        ) {
            val src = android.graphics.Rect(0, 0, bitmap.width, bitmap.height)
            val dst = RectF(0f, 0f, w, h)
            canvas.drawBitmap(bitmap, src, dst, paint)
            return
        }

        val cols = meshCols.coerceIn(4, 32)
        val rows = meshRows.coerceIn(4, 32)
        val vertFloats = (cols + 1) * (rows + 1) * 2
        val verts = StudioMemoryPool.obtainFloatArray(vertFloats)
        try {
            val nativeOk = com.example.nativecore.NativePixelVectBridge.tryDeformGridEnvelope(
                w = w,
                h = h,
                cols = cols,
                rows = rows,
                warpTypeOrd = warpType.ordinal,
                bend = bend,
                distortH = distortH,
                distortV = distortV,
                outVertsXy = verts
            )
            if (!nativeOk) {
                var idx = 0
                for (r in 0..rows) {
                    val y = (r.toFloat() / rows) * h
                    for (c in 0..cols) {
                        val x = (c.toFloat() / cols) * w
                        val pt = IllustratorGeometryEngine.deformPointByEnvelope(
                            x = x,
                            y = y,
                            w = w,
                            h = h,
                            warpType = warpType,
                            bend = bend,
                            distortH = distortH,
                            distortV = distortV
                        )
                        verts[idx++] = pt.x
                        verts[idx++] = pt.y
                    }
                }
            }
            canvas.drawBitmapMesh(bitmap, cols, rows, verts, 0, null, 0, paint)
        } finally {
            StudioMemoryPool.recycleFloatArray(verts)
        }
    }

    // -------------------------------------------------------------------------
    // 2. LIVE 4-CORNER PERSPECTIVE PIN PRESETS & MOCKUP SURFACE LIGHTING
    // -------------------------------------------------------------------------

    fun applyMockupPreset(layer: DesignLayer, preset: PerspectiveMockupPreset): DesignLayer {
        val w = layer.width.coerceAtLeast(32f)
        val h = layer.height.coerceAtLeast(32f)
        val (tlX, tlY, trX, trY, brX, brY, blX, blY) = when (preset) {
            PerspectiveMockupPreset.FREEFORM -> floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            PerspectiveMockupPreset.BILLBOARD_LEFT -> floatArrayOf(
                w * 0.08f, h * 0.14f,
                -w * 0.04f, -h * 0.06f,
                -w * 0.04f, h * 0.06f,
                w * 0.08f, -h * 0.14f
            )
            PerspectiveMockupPreset.BILLBOARD_RIGHT -> floatArrayOf(
                w * 0.04f, -h * 0.06f,
                -w * 0.08f, h * 0.14f,
                -w * 0.08f, -h * 0.14f,
                w * 0.04f, h * 0.06f
            )
            PerspectiveMockupPreset.ISOMETRIC_LEFT -> floatArrayOf(
                w * 0.10f, -h * 0.12f,
                -w * 0.10f, h * 0.12f,
                -w * 0.10f, h * 0.12f,
                w * 0.10f, -h * 0.12f
            )
            PerspectiveMockupPreset.ISOMETRIC_RIGHT -> floatArrayOf(
                w * 0.10f, h * 0.12f,
                -w * 0.10f, -h * 0.12f,
                -w * 0.10f, -h * 0.12f,
                w * 0.10f, h * 0.12f
            )
            PerspectiveMockupPreset.ISOMETRIC_FLOOR -> floatArrayOf(
                w * 0.24f, h * 0.08f,
                -w * 0.04f, h * 0.26f,
                -w * 0.24f, -h * 0.08f,
                w * 0.04f, -h * 0.26f
            )
            PerspectiveMockupPreset.PHONE_SCREEN -> floatArrayOf(
                w * 0.16f, h * 0.06f,
                -w * 0.06f, h * 0.16f,
                -w * 0.16f, -h * 0.04f,
                w * 0.06f, -h * 0.14f
            )
            PerspectiveMockupPreset.POSTER_TILT -> floatArrayOf(
                w * 0.12f, h * 0.05f,
                -w * 0.12f, h * 0.05f,
                w * 0.06f, -h * 0.04f,
                -w * 0.06f, -h * 0.04f
            )
        }
        val defaultShading = if (preset == PerspectiveMockupPreset.FREEFORM) 0f else 0.35f
        return layer.copy(
            quadTopLeftX = tlX,
            quadTopLeftY = tlY,
            quadTopRightX = trX,
            quadTopRightY = trY,
            quadBottomRightX = brX,
            quadBottomRightY = brY,
            quadBottomLeftX = blX,
            quadBottomLeftY = blY
        ).updateProStyle {
            copy(
                perspectivePinModeActive = true,
                mockupPreset = preset,
                mockupSurfaceShading = if (mockupSurfaceShading > 0.01f) mockupSurfaceShading else defaultShading
            )
        }
    }

    private operator fun FloatArray.component6(): Float = this[5]
    private operator fun FloatArray.component7(): Float = this[6]
    private operator fun FloatArray.component8(): Float = this[7]

    fun drawMockupSurfaceShading(
        canvas: Canvas,
        layer: DesignLayer,
        clipPath: Path?,
        w: Float,
        h: Float,
        layerAlpha: Int
    ) {
        val intensity = layer.mockupSurfaceShading.coerceIn(0f, 1f)
        if (intensity <= 0.01f) return
        val highlightAlpha = (intensity * 115f * (layerAlpha / 255f)).roundToInt().coerceIn(0, 200)
        val shadowAlpha = (intensity * 150f * (layerAlpha / 255f)).roundToInt().coerceIn(0, 220)

        val shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(
                Color.argb(highlightAlpha, 255, 255, 255),
                Color.argb(0, 128, 128, 128),
                Color.argb(shadowAlpha, 10, 14, 28)
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.shader = shader
        }
        canvas.save()
        if (clipPath != null) {
            canvas.clipPath(clipPath)
            canvas.drawPath(clipPath, paint)
        } else {
            canvas.drawRect(0f, 0f, w, h, paint)
        }
        canvas.restore()
    }

    // -------------------------------------------------------------------------
    // 3. PHOTOSHOP INNER GLOW & SATIN SHEEN RENDERING
    // -------------------------------------------------------------------------

    fun drawVectorInnerGlowAndSatin(
        canvas: Canvas,
        layer: DesignLayer,
        path: Path,
        w: Float,
        h: Float,
        layerAlpha: Int
    ) {
        if (!layer.innerGlowEnabled && !layer.satinEnabled) return

        // 3a. Photoshop Inner Glow (interior edge halo clipped inside path)
        if (layer.innerGlowEnabled && layer.innerGlowOpacity > 0.01f) {
            val radius = layer.innerGlowRadius.coerceIn(1f, 60f)
            val choke = layer.innerGlowChoke.coerceIn(0f, 0.9f)
            val pad = radius * 2.5f + 24f
            val bounds = RectF(-pad, -pad, w + pad, h + pad)

            canvas.save()
            canvas.clipPath(path)
            val sc = canvas.saveLayer(bounds, null)

            val glowAlpha = (layer.innerGlowOpacity * (Color.alpha(layer.innerGlowColor) / 255f) * layerAlpha)
                .roundToInt().coerceIn(0, 255)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = layer.innerGlowColor
                alpha = glowAlpha
            }
            canvas.drawRect(bounds, fillPaint)

            val blurRadius = (radius * (1f - choke * 0.65f)).coerceAtLeast(1f)
            val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.BLACK
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
            }
            // If choke > 0, shrink the cut mask slightly toward the center so the inner glow band is thicker
            if (choke > 0.02f) {
                val insetScaleX = ((w - radius * choke * 1.4f) / w.coerceAtLeast(1f)).coerceIn(0.2f, 1f)
                val insetScaleY = ((h - radius * choke * 1.4f) / h.coerceAtLeast(1f)).coerceIn(0.2f, 1f)
                canvas.save()
                canvas.scale(insetScaleX, insetScaleY, w * 0.5f, h * 0.5f)
                canvas.drawPath(path, cutPaint)
                canvas.restore()
            } else {
                canvas.drawPath(path, cutPaint)
            }

            canvas.restoreToCount(sc)
            canvas.restore()
        }

        // 3b. Photoshop Satin Sheen (dual opposite offset contour waves clipped inside path)
        if (layer.satinEnabled && layer.satinOpacity > 0.01f) {
            val rad = Math.toRadians(layer.satinAngle.toDouble())
            val dist = layer.satinDistance.coerceIn(1f, 80f)
            val dx = (cos(rad) * dist).toFloat()
            val dy = (sin(rad) * dist).toFloat()
            val blur = layer.satinBlur.coerceIn(1f, 50f)
            val pad = dist + blur * 2f + 24f
            val bounds = RectF(-pad, -pad, w + pad, h + pad)

            canvas.save()
            canvas.clipPath(path)
            val sc = canvas.saveLayer(bounds, null)

            val satinAlpha = (layer.satinOpacity * (Color.alpha(layer.satinColor) / 255f) * layerAlpha)
                .roundToInt().coerceIn(0, 255)

            if (layer.satinInvert) {
                val baseFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = layer.satinColor
                    alpha = satinAlpha
                }
                canvas.drawRect(bounds, baseFill)

                val waveCut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.BLACK
                    alpha = 180
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                    maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
                }
                canvas.save()
                canvas.translate(dx, dy)
                canvas.drawPath(path, waveCut)
                canvas.restore()

                canvas.save()
                canvas.translate(-dx, -dy)
                canvas.drawPath(path, waveCut)
                canvas.restore()
            } else {
                val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (dist * 0.8f).coerceIn(4f, 40f)
                    color = layer.satinColor
                    alpha = satinAlpha
                    maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
                }
                canvas.save()
                canvas.translate(dx, dy)
                canvas.drawPath(path, wavePaint)
                canvas.restore()

                canvas.save()
                canvas.translate(-dx, -dy)
                canvas.drawPath(path, wavePaint)
                canvas.restore()
            }

            canvas.restoreToCount(sc)
            canvas.restore()
        }
    }

    fun drawTextInnerGlowAndSatin(
        canvas: Canvas,
        layer: DesignLayer,
        baseTextPaint: Paint,
        w: Float,
        h: Float,
        layerAlpha: Int,
        drawTextWithPaint: (Canvas, Paint) -> Unit
    ) {
        if (!layer.innerGlowEnabled && !layer.satinEnabled) return

        if (layer.innerGlowEnabled && layer.innerGlowOpacity > 0.01f) {
            val radius = layer.innerGlowRadius.coerceIn(1f, 60f)
            val choke = layer.innerGlowChoke.coerceIn(0f, 0.9f)
            val pad = radius * 2.5f + 24f
            val bounds = RectF(-pad, -pad, w + pad, h + pad)
            val saveOuter = canvas.saveLayer(bounds, null)

            val maskPaint = Paint(baseTextPaint).apply {
                style = Paint.Style.FILL
                color = Color.BLACK
                alpha = 255
            }
            drawTextWithPaint(canvas, maskPaint)

            val innerLayer = canvas.saveLayer(bounds, Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            })
            val glowAlpha = (layer.innerGlowOpacity * (Color.alpha(layer.innerGlowColor) / 255f) * layerAlpha)
                .roundToInt().coerceIn(0, 255)
            val glowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = layer.innerGlowColor
                alpha = glowAlpha
            }
            canvas.drawRect(bounds, glowFill)

            val blurRadius = (radius * (1f - choke * 0.65f)).coerceAtLeast(1f)
            val cutPaint = Paint(baseTextPaint).apply {
                style = Paint.Style.FILL
                color = Color.BLACK
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
            }
            drawTextWithPaint(canvas, cutPaint)

            canvas.restoreToCount(innerLayer)
            canvas.restoreToCount(saveOuter)
        }

        if (layer.satinEnabled && layer.satinOpacity > 0.01f) {
            val rad = Math.toRadians(layer.satinAngle.toDouble())
            val dist = layer.satinDistance.coerceIn(1f, 80f)
            val dx = (cos(rad) * dist).toFloat()
            val dy = (sin(rad) * dist).toFloat()
            val blur = layer.satinBlur.coerceIn(1f, 50f)
            val pad = dist + blur * 2f + 24f
            val bounds = RectF(-pad, -pad, w + pad, h + pad)
            val saveOuter = canvas.saveLayer(bounds, null)

            val maskPaint = Paint(baseTextPaint).apply {
                style = Paint.Style.FILL
                color = Color.BLACK
                alpha = 255
            }
            drawTextWithPaint(canvas, maskPaint)

            val innerLayer = canvas.saveLayer(bounds, Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            })
            val satinAlpha = (layer.satinOpacity * (Color.alpha(layer.satinColor) / 255f) * layerAlpha)
                .roundToInt().coerceIn(0, 255)
            val baseFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = layer.satinColor
                alpha = satinAlpha
            }
            canvas.drawRect(bounds, baseFill)

            val cutPaint = Paint(baseTextPaint).apply {
                style = Paint.Style.FILL
                color = Color.BLACK
                alpha = 180
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.save()
            canvas.translate(dx, dy)
            drawTextWithPaint(canvas, cutPaint)
            canvas.restore()

            canvas.save()
            canvas.translate(-dx, -dy)
            drawTextWithPaint(canvas, cutPaint)
            canvas.restore()

            canvas.restoreToCount(innerLayer)
            canvas.restoreToCount(saveOuter)
        }
    }

    // -------------------------------------------------------------------------
    // 4. IN-CANVAS MULTI-COLOR IMAGE TRACE (BITMAP TO EDITABLE VECTOR PATHS)
    // -------------------------------------------------------------------------

    /**
     * Converts any raster [Bitmap] from an in-canvas `IMAGE` layer into 1..16 editable
     * `LayerType.PATH` vector layers with subpixel marching-squares contours and `EVEN_ODD` counter holes.
     */
    fun traceBitmapToVectorLayers(
        source: Bitmap,
        targetX: Float,
        targetY: Float,
        targetWidth: Float,
        targetHeight: Float,
        baseLayerName: String = "Traced Vector",
        colorCount: Int = 4,
        smoothing: Float = 0.55f,
        cornerThreshold: Float = 0.85f,
        speckleMinArea: Int = 8,
        ignoreWhiteBackground: Boolean = true
    ): List<DesignLayer> {
        val maxGrid = 140
        val srcW = source.width.coerceAtLeast(4)
        val srcH = source.height.coerceAtLeast(4)
        val scale = min(maxGrid.toFloat() / srcW, maxGrid.toFloat() / srcH).coerceAtMost(1f)
        val gw = (srcW * scale).roundToInt().coerceIn(8, maxGrid)
        val gh = (srcH * scale).roundToInt().coerceIn(8, maxGrid)

        val workBmp = if (gw != srcW || gh != srcH) {
            Bitmap.createScaledBitmap(source, gw, gh, true)
        } else source

        val pixels = IntArray(gw * gh)
        workBmp.getPixels(pixels, 0, gw, 0, 0, gw, gh)
        if (workBmp !== source) workBmp.recycle()

        val clampedColors = colorCount.coerceIn(1, 16)
        val sx = targetWidth / gw.toFloat()
        val sy = targetHeight / gh.toFloat()

        // Collect valid foreground pixels
        val validIndices = IntArray(gw * gh)
        var validCount = 0
        var lumSum = 0L
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = Color.alpha(c)
            if (a < 64) {
                validIndices[i] = -1
                continue
            }
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            if (ignoreWhiteBackground && r > 236 && g > 236 && b > 236) {
                validIndices[i] = -1
                continue
            }
            validIndices[i] = 1
            validCount++
            lumSum += (r * 299 + g * 587 + b * 114) / 1000
        }

        if (validCount == 0) return emptyList()

        // Cluster assignment array: -1 = background, 0..K-1 = color cluster
        val labels = IntArray(gw * gh) { -1 }
        val palette: IntArray

        if (clampedColors == 1) {
            // Monochrome threshold mode
            val avgLum = (lumSum / validCount).toInt()
            val thresh = if (ignoreWhiteBackground) 215 else (avgLum + 15).coerceIn(64, 210)
            var rAcc = 0L
            var gAcc = 0L
            var bAcc = 0L
            var fgCnt = 0
            for (i in pixels.indices) {
                if (validIndices[i] < 0) continue
                val c = pixels[i]
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val lum = (r * 299 + g * 587 + b * 114) / 1000
                if (lum <= thresh || !ignoreWhiteBackground) {
                    labels[i] = 0
                    rAcc += r
                    gAcc += g
                    bAcc += b
                    fgCnt++
                }
            }
            if (fgCnt == 0) {
                // Fallback: include all valid foreground pixels
                for (i in pixels.indices) {
                    if (validIndices[i] >= 0) {
                        val c = pixels[i]
                        labels[i] = 0
                        rAcc += Color.red(c)
                        gAcc += Color.green(c)
                        bAcc += Color.blue(c)
                        fgCnt++
                    }
                }
            }
            val monoColor = if (fgCnt > 0) {
                Color.rgb((rAcc / fgCnt).toInt(), (gAcc / fgCnt).toInt(), (bAcc / fgCnt).toInt())
            } else 0xFF111526.toInt()
            palette = intArrayOf(monoColor)
        } else {
            // Deterministic K-Means color quantization
            val k = clampedColors
            val centersR = FloatArray(k)
            val centersG = FloatArray(k)
            val centersB = FloatArray(k)

            // Seed k centers evenly across valid pixels
            var seeded = 0
            val step = max(1, validCount / k)
            var seen = 0
            for (i in pixels.indices) {
                if (validIndices[i] < 0) continue
                if (seen % step == 0 && seeded < k) {
                    val c = pixels[i]
                    centersR[seeded] = Color.red(c).toFloat()
                    centersG[seeded] = Color.green(c).toFloat()
                    centersB[seeded] = Color.blue(c).toFloat()
                    seeded++
                }
                seen++
            }
            while (seeded < k) {
                centersR[seeded] = (seeded * 255f) / k
                centersG[seeded] = (seeded * 255f) / k
                centersB[seeded] = (seeded * 255f) / k
                seeded++
            }

            val sumR = FloatArray(k)
            val sumG = FloatArray(k)
            val sumB = FloatArray(k)
            val counts = IntArray(k)

            repeat(6) {
                java.util.Arrays.fill(sumR, 0f)
                java.util.Arrays.fill(sumG, 0f)
                java.util.Arrays.fill(sumB, 0f)
                java.util.Arrays.fill(counts, 0)

                for (i in pixels.indices) {
                    if (validIndices[i] < 0) continue
                    val c = pixels[i]
                    val r = Color.red(c).toFloat()
                    val g = Color.green(c).toFloat()
                    val b = Color.blue(c).toFloat()
                    var bestK = 0
                    var bestDist = Float.MAX_VALUE
                    for (ci in 0 until k) {
                        val dr = r - centersR[ci]
                        val dg = g - centersG[ci]
                        val db = b - centersB[ci]
                        val d = dr * dr * 0.30f + dg * dg * 0.59f + db * db * 0.11f
                        if (d < bestDist) {
                            bestDist = d
                            bestK = ci
                        }
                    }
                    labels[i] = bestK
                    sumR[bestK] += r
                    sumG[bestK] += g
                    sumB[bestK] += b
                    counts[bestK]++
                }

                for (ci in 0 until k) {
                    if (counts[ci] > 0) {
                        centersR[ci] = sumR[ci] / counts[ci]
                        centersG[ci] = sumG[ci] / counts[ci]
                        centersB[ci] = sumB[ci] / counts[ci]
                    }
                }
            }

            palette = IntArray(k) { ci ->
                Color.rgb(
                    centersR[ci].roundToInt().coerceIn(0, 255),
                    centersG[ci].roundToInt().coerceIn(0, 255),
                    centersB[ci].roundToInt().coerceIn(0, 255)
                )
            }
        }

        // Order clusters by pixel count descending so dominant base shapes sit underneath fine details
        val clusterOrder = palette.indices
            .map { ci -> ci to labels.count { it == ci } }
            .filter { it.second >= speckleMinArea.coerceAtLeast(2) }
            .sortedByDescending { it.second }

        val outLayers = mutableListOf<DesignLayer>()
        val simplifyEps = (0.35f + (1.2f - smoothing.coerceIn(0f, 1f)) * 0.75f) * cornerThreshold.coerceIn(0.2f, 2.5f)

        for ((rank, pair) in clusterOrder.withIndex()) {
            val clusterIdx = pair.first
            val clusterColor = palette[clusterIdx]
            val loops = extractMarchingSquaresLoopsForCluster(
                labels = labels,
                gw = gw,
                gh = gh,
                clusterId = clusterIdx,
                minLoopPoints = max(6, speckleMinArea)
            )
            if (loops.isEmpty()) continue

            val compoundNodes = mutableListOf<PathShapeNode>()
            for (rawLoop in loops) {
                val smoothed = smoothClosedPolygon(rawLoop, passes = if (smoothing > 0.6f) 2 else 1)
                val simplified = simplifyClosedPolygon(smoothed, eps = simplifyEps)
                if (simplified.size < 3) continue
                for ((ptIdx, pt) in simplified.withIndex()) {
                    val ax = targetX + pt.first * sx
                    val ay = targetY + pt.second * sy
                    compoundNodes.add(
                        PathShapeNode(
                            x = ax,
                            y = ay,
                            cp1x = ax,
                            cp1y = ay,
                            cp2x = ax,
                            cp2y = ay,
                            isSmooth = false,
                            isMoveTo = (ptIdx == 0)
                        )
                    )
                }
            }

            if (compoundNodes.size >= 3) {
                val hexLabel = String.format("#%06X", 0xFFFFFF and clusterColor)
                val rawLayer = DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "$baseLayerName ${rank + 1} ($hexLabel)",
                    type = LayerType.PATH,
                    x = targetX,
                    y = targetY,
                    width = targetWidth,
                    height = targetHeight,
                    fillEnabled = true,
                    fillType = FillType.SOLID,
                    fillColor = clusterColor,
                    strokeWidth = 0f,
                    pathNodes = compoundNodes,
                    pathClosed = true,
                    pathFillRule = PathFillRule.EVEN_ODD
                )
                outLayers.add(normalizePathLayer(rawLayer))
            }
        }

        return outLayers
    }

    private fun extractMarchingSquaresLoopsForCluster(
        labels: IntArray,
        gw: Int,
        gh: Int,
        clusterId: Int,
        minLoopPoints: Int
    ): List<List<Pair<Float, Float>>> {
        // Padded binary field (gw + 2) x (gh + 2) so border contours always close cleanly
        val pw = gw + 2
        val ph = gh + 2
        val field = FloatArray(pw * ph)
        for (y in 0 until gh) {
            for (x in 0 until gw) {
                if (labels[y * gw + x] == clusterId) {
                    field[(y + 1) * pw + (x + 1)] = 1f
                }
            }
        }

        val segments = HashMap<Pair<Int, Int>, MutableList<Pair<Int, Int>>>()
        fun quantKey(x: Float, y: Float): Pair<Int, Int> =
            ((x * 100f).roundToInt()) to ((y * 100f).roundToInt())

        for (gy in 0 until ph - 1) {
            for (gx in 0 until pw - 1) {
                val v00 = field[gy * pw + gx]
                val v10 = field[gy * pw + gx + 1]
                val v11 = field[(gy + 1) * pw + gx + 1]
                val v01 = field[(gy + 1) * pw + gx]
                val c0 = if (v00 >= 0.5f) 1 else 0
                val c1 = if (v10 >= 0.5f) 2 else 0
                val c2 = if (v11 >= 0.5f) 4 else 0
                val c3 = if (v01 >= 0.5f) 8 else 0
                val code = c0 or c1 or c2 or c3
                if (code == 0 || code == 15) continue

                val fx = (gx - 0.5f).coerceIn(0f, gw.toFloat())
                val fy = (gy - 0.5f).coerceIn(0f, gh.toFloat())
                val top = quantKey(fx + 0.5f, fy)
                val right = quantKey(fx + 1f, fy + 0.5f)
                val bottom = quantKey(fx + 0.5f, fy + 1f)
                val left = quantKey(fx, fy + 0.5f)

                fun addEdge(a: Pair<Int, Int>, b: Pair<Int, Int>) {
                    segments.getOrPut(a) { mutableListOf() }.add(b)
                }

                when (code) {
                    1 -> addEdge(left, top)
                    2 -> addEdge(top, right)
                    3 -> addEdge(left, right)
                    4 -> addEdge(right, bottom)
                    5 -> {
                        addEdge(left, bottom)
                        addEdge(right, top)
                    }
                    6 -> addEdge(top, bottom)
                    7 -> addEdge(left, bottom)
                    8 -> addEdge(bottom, left)
                    9 -> addEdge(bottom, top)
                    10 -> {
                        addEdge(top, left)
                        addEdge(bottom, right)
                    }
                    11 -> addEdge(bottom, right)
                    12 -> addEdge(right, left)
                    13 -> addEdge(right, top)
                    14 -> addEdge(top, left)
                }
            }
        }

        val loops = mutableListOf<List<Pair<Float, Float>>>()
        for (start in segments.keys.toList()) {
            val startList = segments[start] ?: continue
            while (startList.isNotEmpty()) {
                val nxt = startList.removeAt(startList.lastIndex)
                val loop = mutableListOf(start, nxt)
                var cur = nxt
                var guard = 0
                while (cur != start && guard < 20000) {
                    guard++
                    val curList = segments[cur]
                    if (curList.isNullOrEmpty()) break
                    val nxt2 = curList.removeAt(curList.lastIndex)
                    loop.add(nxt2)
                    cur = nxt2
                }
                if (loop.size >= minLoopPoints) {
                    if (loop.last() == loop.first()) loop.removeAt(loop.lastIndex)
                    loops.add(loop.map { (it.first / 100f) to (it.second / 100f) })
                }
            }
        }
        return loops
    }

    private fun smoothClosedPolygon(
        pts: List<Pair<Float, Float>>,
        passes: Int = 1
    ): List<Pair<Float, Float>> {
        var cur = pts
        val n = cur.size
        if (n < 4) return cur
        repeat(passes) {
            val next = ArrayList<Pair<Float, Float>>(n)
            for (i in 0 until n) {
                val pPrev = cur[(i - 1 + n) % n]
                val pCur = cur[i]
                val pNext = cur[(i + 1) % n]
                next.add(
                    (0.25f * pPrev.first + 0.5f * pCur.first + 0.25f * pNext.first) to
                        (0.25f * pPrev.second + 0.5f * pCur.second + 0.25f * pNext.second)
                )
            }
            cur = next
        }
        return cur
    }

    private fun rdpOpen(pts: List<Pair<Float, Float>>, eps: Float): List<Pair<Float, Float>> {
        if (pts.size < 3) return pts
        val (x1, y1) = pts.first()
        val (x2, y2) = pts.last()
        val dx = x2 - x1
        val dy = y2 - y1
        val denom = hypot(dx, dy)
        var maxD = -1f
        var idx = 0
        for (i in 1 until pts.lastIndex) {
            val (px, py) = pts[i]
            val d = if (denom < 1e-6f) {
                hypot(px - x1, py - y1)
            } else {
                abs(dy * px - dx * py + x2 * y1 - y2 * x1) / denom
            }
            if (d > maxD) {
                maxD = d
                idx = i
            }
        }
        return if (maxD > eps) {
            val left = rdpOpen(pts.subList(0, idx + 1), eps)
            val right = rdpOpen(pts.subList(idx, pts.size), eps)
            left.dropLast(1) + right
        } else {
            listOf(pts.first(), pts.last())
        }
    }

    private fun simplifyClosedPolygon(
        pts: List<Pair<Float, Float>>,
        eps: Float
    ): List<Pair<Float, Float>> {
        if (pts.size <= 4) return pts
        val minIdx = pts.indices.minByOrNull { pts[it].first } ?: 0
        val rotated = pts.subList(minIdx, pts.size) + pts.subList(0, minIdx)
        val maxIdx = rotated.indices.maxByOrNull { rotated[it].first } ?: (rotated.size / 2)
        if (maxIdx <= 0 || maxIdx >= rotated.lastIndex) return rotated
        val half1 = rdpOpen(rotated.subList(0, maxIdx + 1), eps)
        val half2 = rdpOpen(rotated.subList(maxIdx, rotated.size) + listOf(rotated.first()), eps)
        return half1.dropLast(1) + half2.dropLast(1)
    }

    // -------------------------------------------------------------------------
    // 5. LIVE INTERTWINE & OVERLAP WEAVING ENGINE (Text, Shapes & Brush Strokes)
    // -------------------------------------------------------------------------

    /**
     * Builds an artboard-space clipping [Path] for an [IntertwineWeaveZone]:
     * - Freehand lasso zones (`lassoPoints.size >= 3`) produce a closed polygonal path.
     * - Tap-to-flip zones produce a circular region around `(centerX, centerY)` with [IntertwineWeaveZone.radius].
     */
    fun buildIntertwineZoneClipPath(zone: IntertwineWeaveZone): Path {
        val path = Path()
        if (zone.lassoPoints.size >= 3) {
            val first = zone.lassoPoints.first()
            path.moveTo(first.first, first.second)
            for (i in 1 until zone.lassoPoints.size) {
                val pt = zone.lassoPoints[i]
                path.lineTo(pt.first, pt.second)
            }
            path.close()
        } else {
            val r = zone.radius.coerceIn(8f, 600f)
            path.addCircle(zone.centerX, zone.centerY, r, Path.Direction.CW)
        }
        return path
    }

    /**
     * Computes the artboard-space bounding rectangle of an [IntertwineWeaveZone].
     */
    fun computeIntertwineZoneBounds(zone: IntertwineWeaveZone): RectF {
        if (zone.lassoPoints.size >= 3) {
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for ((px, py) in zone.lassoPoints) {
                if (px < minX) minX = px
                if (py < minY) minY = py
                if (px > maxX) maxX = px
                if (py > maxY) maxY = py
            }
            return RectF(minX, minY, maxX, maxY)
        }
        val r = zone.radius.coerceIn(8f, 600f)
        return RectF(zone.centerX - r, zone.centerY - r, zone.centerX + r, zone.centerY + r)
    }

    /**
     * Computes expanded artboard bounding box for a layer (accounting for stroke, 3D depth, and rotation margin).
     */
    fun computeLayerExpandedArtboardRect(layer: DesignLayer): RectF {
        val textPad = if (layer.type == LayerType.TEXT) layer.textSize * 0.35f else 0f
        val pad = maxOf(layer.strokeWidth, layer.outerStrokeWidth * 2f, layer.depth3D, textPad, 24f)
        val cx = layer.x + layer.width * 0.5f
        val cy = layer.y + layer.height * 0.5f
        val halfW = (layer.width * abs(layer.scaleX) * 0.5f) + pad
        val halfH = (layer.height * abs(layer.scaleY) * 0.5f) + pad
        val rotRad = Math.toRadians(layer.rotation.toDouble())
        val cosA = abs(cos(rotRad)).toFloat()
        val sinA = abs(sin(rotRad)).toFloat()
        val rotHalfW = halfW * cosA + halfH * sinA
        val rotHalfH = halfW * sinA + halfH * cosA
        return RectF(cx - rotHalfW, cy - rotHalfH, cx + rotHalfW, cy + rotHalfH)
    }

    /**
     * Automatically detects overlap crossing centers between [lowerLayer] and [upperLayer] in artboard coordinates.
     * Returns up to 2 alternating crossing centers (e.g. left/right or top/bottom crossings of a ring/shape around text)
     * so one-tap "Auto-Weave Crossing" immediately creates an over-and-under intertwine effect.
     */
    fun findAutoOverlapCenters(lowerLayer: DesignLayer, upperLayer: DesignLayer): List<Pair<Float, Float>> {
        val rectA = computeLayerExpandedArtboardRect(lowerLayer)
        val rectB = computeLayerExpandedArtboardRect(upperLayer)
        val intersection = RectF()
        if (!intersection.setIntersect(rectA, rectB)) {
            val midX = (rectA.centerX() + rectB.centerX()) * 0.5f
            val midY = (rectA.centerY() + rectB.centerY()) * 0.5f
            return listOf(midX to midY)
        }
        val iw = intersection.width()
        val ih = intersection.height()
        // Place alternating crossing points so one section of text/shape dives UNDER and the other rises OVER!
        return if (iw >= ih * 1.25f && iw > 110f) {
            listOf(
                (intersection.left + iw * 0.24f) to intersection.centerY(),
                (intersection.left + iw * 0.76f) to intersection.centerY()
            )
        } else if (ih >= iw * 1.25f && ih > 110f) {
            listOf(
                intersection.centerX() to (intersection.top + ih * 0.24f),
                intersection.centerX() to (intersection.top + ih * 0.76f)
            )
        } else if (iw > 100f && ih > 100f) {
            listOf(
                (intersection.left + iw * 0.28f) to (intersection.top + ih * 0.30f),
                (intersection.left + iw * 0.72f) to (intersection.top + ih * 0.70f)
            )
        } else {
            listOf(intersection.centerX() to intersection.centerY())
        }
    }

    /**
     * Draws a soft 3D contact shadow along the weave crossing zone before re-compositing the lower layer over the upper layer,
     * giving realistic physical over/under ribbon & typography depth.
     */
    fun drawIntertwineContactShadow(
        canvas: Canvas,
        zone: IntertwineWeaveZone,
        zonePath: Path,
        intensity: Float,
        alpha: Int
    ) {
        val strength = intensity.coerceIn(0f, 1f)
        if (strength <= 0.01f || alpha <= 0) return
        val bounds = computeIntertwineZoneBounds(zone)
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val radius = max(bounds.width(), bounds.height()).coerceAtLeast(16f) * 0.6f
        val peakAlpha = (strength * 115f * (alpha / 255f)).roundToInt().coerceIn(0, 180)
        if (peakAlpha <= 2) return

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                cx,
                cy,
                radius,
                intArrayOf(
                    Color.argb(peakAlpha, 6, 10, 22),
                    Color.argb((peakAlpha * 0.55f).roundToInt(), 6, 10, 22),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.clipPath(zonePath)
        canvas.drawRect(bounds.left - 12f, bounds.top - 12f, bounds.right + 12f, bounds.bottom + 12f, paint)
        canvas.restore()
    }
}

