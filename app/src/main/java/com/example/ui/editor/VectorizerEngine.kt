package com.example.ui.editor

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.PathFillRule
import com.example.data.model.PathShapeNode
import com.example.ui.canvas.OfflineParallelCompute
import java.util.Random
import java.util.UUID
import kotlin.math.*

/**
 * Rebuilt high-accuracy Vectorizer Engine:
 * - K-Means++ perceptual color quantization
 * - 3x3 majority speckle denoising
 * - 4-connected component labeling with exact directed grid boundary tracing (preserves concave shapes AND inner holes!)
 * - Ramer-Douglas-Peucker simplification + corner-aware cubic Bezier curve fitting
 * - Otsu adaptive B&W logo silhouette tracer with hole preservation
 * - Sobel edge-aware Bowyer-Watson Delaunay Low-Poly triangulation
 * - Painter's-order area sorting + tight bounding-box normalization + clean parent GROUP wrapper
 */
object VectorizerEngine {

    const val MODE_COLOR_CONTOURS = "Color Contours (Bezier + Holes)"
    const val MODE_BW_SILHOUETTE = "Silhouettes (High-Contrast B&W)"
    const val MODE_LOW_POLY = "Adaptive Low-Poly (Edge-Aware)"
    const val MODE_PIXEL_GRID = "Crisp Pixels (RLE Vector Grid)"
    const val MODE_HALFTONE = "Circular Halftone (Vector Bubbles)"

    val ALL_MODES = listOf(
        MODE_COLOR_CONTOURS,
        MODE_BW_SILHOUETTE,
        MODE_LOW_POLY,
        MODE_PIXEL_GRID,
        MODE_HALFTONE
    )

    enum class QualityTier(
        val label: String,
        val maxWorkDim: Int,
        val maxComponents: Int,
        val smoothPasses: Int
    ) {
        FAST("Fast", 260, 240, 1),
        BALANCED("Balanced", 448, 420, 2),
        ULTRA("Ultra Detail", 720, 750, 2)
    }

    data class TraceConfig(
        val mode: String = MODE_COLOR_CONTOURS,
        val detailDensity: Int = 28,      // 12..48 -> controls working grid resolution & low-poly vertex count
        val colorCount: Int = 10,         // 2..32 -> Oklab K-Means++ palette clusters
        val cornerSmoothness: Float = 0.55f, // 0..1 -> Bezier tangent smoothness / threshold bias
        val speckleFilter: Int = 4,       // 0..24 -> minimum connected pixel area to retain
        val ignoreWhite: Boolean = false,
        val targetCanvasSize: Float = 512f,
        val groupResult: Boolean = true,
        val qualityTier: QualityTier = QualityTier.BALANCED,
        val antiAliasCleanup: Boolean = true,
        val gapFreeOverlap: Boolean = true
    )

    data class TraceResult(
        val layers: List<DesignLayer>,
        val vectorPathCount: Int,
        val totalNodeCount: Int,
        val paletteColors: List<Int>,
        val targetWidth: Float,
        val targetHeight: Float
    )

    private data class Vec2(val x: Float, val y: Float)

    fun traceBitmap(
        source: Bitmap,
        config: TraceConfig,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): TraceResult {
        val aspect = source.width.toFloat() / source.height.coerceAtLeast(1).toFloat()
        val targetW: Float
        val targetH: Float
        if (aspect >= 1f) {
            targetW = config.targetCanvasSize
            targetH = (config.targetCanvasSize / aspect).coerceAtLeast(128f)
        } else {
            targetH = config.targetCanvasSize
            targetW = (config.targetCanvasSize * aspect).coerceAtLeast(128f)
        }

        val rawLayers: List<DesignLayer>
        var paletteUsed: List<Int> = emptyList()

        when (config.mode) {
            MODE_COLOR_CONTOURS, "Bezier Outline Contours (Traced)" -> {
                onProgress(0.08f, "Preparing high-resolution sampling grid...")
                val tier = config.qualityTier
                val densityFrac = ((config.detailDensity - 12) / 36f).coerceIn(0f, 1f)
                val workMax = (160 + (tier.maxWorkDim - 160) * (0.45f + 0.55f * densityFrac)).roundToInt()
                    .coerceIn(140, tier.maxWorkDim)
                val work = scaleBitmapPreservingAspect(source, workMax)
                val w = work.width
                val h = work.height
                val rdpEps = (0.32f - densityFrac * 0.18f).coerceIn(0.10f, 0.42f)
                val cornerDeg = (124f - config.cornerSmoothness * 28f).coerceIn(85f, 128f)
                val smoothPassesEff = if (config.cornerSmoothness > 0.05f) tier.smoothPasses else 0
                val minCompPx = maxOf(2, config.speckleFilter)

                // Single-JNI-call fused Rust end-to-end pipeline (bilateral + Oklab K-means + labeling + majority denoise + sub-pixel trace)
                val fusedLayers: List<DesignLayer>? = if (!config.ignoreWhite && com.example.nativecore.NativePixelVectBridge.isNativeAvailable) {
                    onProgress(0.24f, "Running fused native Oklab + spline trace...")
                    val fusedPacked = if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap) {
                        com.example.nativecore.NativePixelVectBridge.tryTraceColorContoursEndToEndBitmap(
                            bitmap = work,
                            kColors = config.colorCount.coerceIn(2, 32),
                            bilateralStrength = if (config.antiAliasCleanup) 0.55f else 0f,
                            denoiseMajority = config.speckleFilter > 0,
                            minComponentPixels = minCompPx,
                            smoothPasses = smoothPassesEff,
                            cornerDeg = cornerDeg,
                            rdpMicroEpsilon = rdpEps,
                            maxComponents = tier.maxComponents
                        )
                    } else {
                        val tmpPx = IntArray(w * h)
                        work.getPixels(tmpPx, 0, w, 0, 0, w, h)
                        com.example.nativecore.NativePixelVectBridge.tryTraceColorContoursEndToEnd(
                            pixels = tmpPx,
                            w = w,
                            h = h,
                            kColors = config.colorCount.coerceIn(2, 32),
                            bilateralStrength = if (config.antiAliasCleanup) 0.55f else 0f,
                            denoiseMajority = config.speckleFilter > 0,
                            minComponentPixels = minCompPx,
                            smoothPasses = smoothPassesEff,
                            cornerDeg = cornerDeg,
                            rdpMicroEpsilon = rdpEps,
                            maxComponents = tier.maxComponents
                        )
                    }
                    if (fusedPacked != null && fusedPacked.size > 4) {
                        val palCount = fusedPacked[0].toInt()
                        val dataStart = 1 + palCount * 3
                        if (palCount > 0 && dataStart < fusedPacked.size) {
                            val fusedPalette = IntArray(palCount) { pi ->
                                val o = 1 + pi * 3
                                val r = fusedPacked[o].toInt().coerceIn(0, 255)
                                val g = fusedPacked[o + 1].toInt().coerceIn(0, 255)
                                val b = fusedPacked[o + 2].toInt().coerceIn(0, 255)
                                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            }
                            val unpacked = unpackColorContourLayers(
                                nativePacked = fusedPacked,
                                startOffset = dataStart,
                                palette = fusedPalette,
                                scaleX = targetW / w.toFloat(),
                                scaleY = targetH / h.toFloat(),
                                smoothness = config.cornerSmoothness,
                                seamStroke = if (config.gapFreeOverlap) 0.65f else 0f,
                                namePrefix = "Vector Shape"
                            )
                            if (unpacked.isNotEmpty()) {
                                paletteUsed = fusedPalette.toList()
                                unpacked
                            } else null
                        } else null
                    } else null
                } else null

                if (fusedLayers != null) {
                    onProgress(0.90f, "Fitting smooth Bézier curves & sorting...")
                    rawLayers = fusedLayers
                    if (work !== source) work.recycle()
                    // Skip multi-stage fallback below
                } else {
                val rawPixels = IntArray(w * h)
                work.getPixels(rawPixels, 0, w, 0, 0, w, h)

                val pixels = if (config.antiAliasCleanup) {
                    onProgress(0.18f, "Filtering AA halos & compression noise...")
                    bilateralFilterArgb(rawPixels, w, h, strength = 0.55f)
                } else rawPixels

                onProgress(0.32f, "Quantizing perceptual Oklab palette...")
                val palette = quantizePaletteKMeans(pixels, config.colorCount.coerceIn(2, 32))
                val paletteLab = Array(palette.size) { argbToOklab(palette[it]) }
                paletteUsed = palette.toList()

                // Map each pixel to closest perceptual Oklab palette index in parallel with exact L1-cache LUT
                val labels = IntArray(w * h) { -1 }
                val palCount = palette.size
                val palL = FloatArray(palCount) { paletteLab[it][0] }
                val palA = FloatArray(palCount) { paletteLab[it][1] }
                val palB = FloatArray(palCount) { paletteLab[it][2] }
                val palIgnore = BooleanArray(palCount) { config.ignoreWhite && isNearWhite(palette[it]) }
                val ignoreWhite = config.ignoreWhite
                val linLut = OfflineParallelCompute.SRGB_TO_LINEAR_LUT

                OfflineParallelCompute.parallelRange(0, pixels.size, minParallelItems = 8_192) { start, end ->
                    val cacheKeys = IntArray(4096) { -1 }
                    val cacheVals = IntArray(4096) { -2 }
                    for (i in start until end) {
                        val c = pixels[i]
                        if ((c ushr 24) < 60) continue
                        val rgb = c and 0x00FFFFFF
                        if (ignoreWhite && ((rgb ushr 16) and 0xFF) > 240 && ((rgb ushr 8) and 0xFF) > 240 && (rgb and 0xFF) > 240) continue

                        val slot = ((rgb * -1640531527) ushr 20) and 0xFFF
                        var pIdx = if (cacheKeys[slot] == rgb) cacheVals[slot] else -2
                        if (pIdx == -2) {
                            val r = linLut[(rgb ushr 16) and 0xFF]
                            val g = linLut[(rgb ushr 8) and 0xFF]
                            val b = linLut[rgb and 0xFF]
                            val l = 0.41222146f * r + 0.53633255f * g + 0.051445995f * b
                            val m = 0.2119035f * r + 0.6806995f * g + 0.10739696f * b
                            val s = 0.08830246f * r + 0.28171885f * g + 0.6299787f * b
                            val l_ = cbrt(l.coerceAtLeast(0f).toDouble()).toFloat()
                            val m_ = cbrt(m.coerceAtLeast(0f).toDouble()).toFloat()
                            val s_ = cbrt(s.coerceAtLeast(0f).toDouble()).toFloat()
                            val labL = 0.21045426f * l_ + 0.7936178f * m_ - 0.004072047f * s_
                            val labA = 1.9779985f * l_ - 2.4285922f * m_ + 0.4505937f * s_
                            val labB = 0.025904037f * l_ + 0.78277177f * m_ - 0.80867577f * s_

                            var bestIdx = 0
                            var bestDist = Float.MAX_VALUE
                            for (pi in 0 until palCount) {
                                val dl = labL - palL[pi]
                                val da = labA - palA[pi]
                                val db = labB - palB[pi]
                                val d = dl * dl + da * da + db * db
                                if (d < bestDist) {
                                    bestDist = d
                                    bestIdx = pi
                                }
                            }
                            pIdx = if (palIgnore[bestIdx]) -1 else bestIdx
                            cacheKeys[slot] = rgb
                            cacheVals[slot] = pIdx
                        }
                        if (pIdx >= 0) labels[i] = pIdx
                    }
                }

                // 3x3 majority speckle smoothing if requested
                if (config.speckleFilter > 0) {
                    denoiseLabelsMajority(labels, w, h)
                }

                onProgress(0.60f, "Tracing sub-pixel splines & inner holes...")
                val traced = extractColorContourLayers(
                    labels = labels,
                    palette = palette,
                    w = w,
                    h = h,
                    targetW = targetW,
                    targetH = targetH,
                    minComponentPixels = maxOf(2, config.speckleFilter),
                    rdpEpsilon = (0.32f - densityFrac * 0.18f).coerceIn(0.10f, 0.42f),
                    smoothness = config.cornerSmoothness,
                    smoothPasses = tier.smoothPasses,
                    maxComponents = tier.maxComponents,
                    gapFreeOverlap = config.gapFreeOverlap
                )

                onProgress(0.90f, "Fitting smooth Bézier curves & sorting...")
                rawLayers = traced
                if (work !== source) work.recycle()
                }
            }

            MODE_BW_SILHOUETTE -> {
                onProgress(0.12f, "Computing adaptive luminance threshold...")
                val tier = config.qualityTier
                val densityFrac = ((config.detailDensity - 12) / 36f).coerceIn(0f, 1f)
                val workMax = (192 + (tier.maxWorkDim - 192) * (0.5f + 0.5f * densityFrac)).roundToInt()
                    .coerceIn(180, tier.maxWorkDim)
                val work = scaleBitmapPreservingAspect(source, workMax)
                val w = work.width
                val h = work.height
                val rawPixels = IntArray(w * h)
                work.getPixels(rawPixels, 0, w, 0, 0, w, h)
                val pixels = if (config.antiAliasCleanup) bilateralFilterArgb(rawPixels, w, h, 0.45f) else rawPixels

                val otsu = computeOtsuThreshold(pixels)
                val threshold = (otsu + (config.cornerSmoothness - 0.5f) * 120f).coerceIn(25f, 230f)
                val palette = intArrayOf(0xFF11131A.toInt(), 0xFFFFFFFF.toInt())
                paletteUsed = if (config.ignoreWhite) listOf(palette[0]) else palette.toList()

                val labels = IntArray(w * h) { -1 }
                for (i in pixels.indices) {
                    val c = pixels[i]
                    if (Color.alpha(c) < 60) continue
                    val lum = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                    val isDark = lum < threshold
                    if (!isDark && config.ignoreWhite) continue
                    labels[i] = if (isDark) 0 else 1
                }
                if (config.speckleFilter > 0) {
                    denoiseLabelsMajority(labels, w, h)
                }

                onProgress(0.60f, "Tracing crisp sub-pixel silhouette splines...")
                rawLayers = extractColorContourLayers(
                    labels = labels,
                    palette = palette,
                    w = w,
                    h = h,
                    targetW = targetW,
                    targetH = targetH,
                    minComponentPixels = maxOf(2, config.speckleFilter),
                    rdpEpsilon = (0.28f - densityFrac * 0.16f).coerceIn(0.10f, 0.35f),
                    smoothness = 0.5f,
                    namePrefix = "Silhouette",
                    smoothPasses = tier.smoothPasses,
                    maxComponents = tier.maxComponents,
                    gapFreeOverlap = false
                )
                if (work !== source) work.recycle()
            }

            MODE_LOW_POLY, "Triangular Mosaic (Low-Poly)" -> {
                onProgress(0.18f, "Detecting Sobel feature edges...")
                val work = scaleBitmapPreservingAspect(source, 160)
                val w = work.width
                val h = work.height
                val pixels = IntArray(w * h)
                work.getPixels(pixels, 0, w, 0, 0, w, h)

                val palette = quantizePaletteKMeans(pixels, config.colorCount.coerceIn(4, 32))
                paletteUsed = palette.toList()

                onProgress(0.50f, "Running Bowyer-Watson Delaunay triangulation...")
                rawLayers = buildAdaptiveDelaunayLowPoly(
                    pixels = pixels,
                    w = w,
                    h = h,
                    palette = palette,
                    detailDensity = config.detailDensity,
                    jitterBias = config.cornerSmoothness,
                    ignoreWhite = config.ignoreWhite,
                    targetW = targetW,
                    targetH = targetH
                )
                if (work !== source) work.recycle()
            }

            MODE_PIXEL_GRID, "Crisp Pixels (Retro Game Grid)" -> {
                onProgress(0.25f, "Sampling pixel art grid & merging runs...")
                val cols = config.detailDensity.coerceIn(10, 48)
                val rows = (cols / aspect).roundToInt().coerceIn(8, 48)
                val work = Bitmap.createScaledBitmap(source, cols, rows, false)
                val pixels = IntArray(cols * rows)
                work.getPixels(pixels, 0, cols, 0, 0, cols, rows)
                val palette = quantizePaletteKMeans(pixels, config.colorCount.coerceIn(2, 32))
                paletteUsed = palette.toList()

                val cellW = targetW / cols
                val cellH = targetH / rows
                val out = mutableListOf<DesignLayer>()
                for (r in 0 until rows) {
                    var c = 0
                    while (c < cols) {
                        val px = pixels[r * cols + c]
                        if (Color.alpha(px) < 60 || (config.ignoreWhite && isNearWhite(px))) {
                            c++
                            continue
                        }
                        val snapped = palette[findClosestPaletteIndex(px, palette)]
                        if (config.ignoreWhite && isNearWhite(snapped)) {
                            c++
                            continue
                        }
                        // Merge adjacent horizontal same-color cells (RLE optimization!)
                        var runEnd = c + 1
                        while (runEnd < cols) {
                            val nextPx = pixels[r * cols + runEnd]
                            if (Color.alpha(nextPx) < 60 || (config.ignoreWhite && isNearWhite(nextPx))) break
                            if (palette[findClosestPaletteIndex(nextPx, palette)] != snapped) break
                            runEnd++
                        }
                        val runW = (runEnd - c) * cellW
                        out.add(
                            DesignLayer(
                                id = UUID.randomUUID().toString(),
                                name = "Pixel Row ${r + 1} Span ${c + 1}",
                                type = LayerType.RECTANGLE,
                                x = c * cellW,
                                y = r * cellH,
                                width = runW + 0.35f,
                                height = cellH + 0.35f,
                                cornerRadius = config.cornerSmoothness * minOf(cellW, cellH) * 0.35f,
                                fillEnabled = true,
                                fillColor = snapped,
                                strokeWidth = 0f
                            )
                        )
                        c = runEnd
                    }
                }
                rawLayers = out
                if (work !== source) work.recycle()
            }

            else -> {
                // Circular Halftone
                onProgress(0.30f, "Computing halftone bubble radii...")
                val cols = config.detailDensity.coerceIn(10, 44)
                val rows = (cols / aspect).roundToInt().coerceIn(8, 44)
                val work = Bitmap.createScaledBitmap(source, cols, rows, true)
                val pixels = IntArray(cols * rows)
                work.getPixels(pixels, 0, cols, 0, 0, cols, rows)
                val palette = quantizePaletteKMeans(pixels, config.colorCount.coerceIn(2, 32))
                paletteUsed = palette.toList()

                val cellW = targetW / cols
                val cellH = targetH / rows
                val out = mutableListOf<DesignLayer>()
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val px = pixels[r * cols + c]
                        if (Color.alpha(px) < 60 || (config.ignoreWhite && isNearWhite(px))) continue
                        val lum = (0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)) / 255f
                        val scale = (1.12f - lum * 0.72f * (0.4f + config.cornerSmoothness)).coerceIn(0.28f, 1.05f)
                        val d = minOf(cellW, cellH) * scale
                        val snapped = palette[findClosestPaletteIndex(px, palette)]
                        if (config.ignoreWhite && isNearWhite(snapped)) continue
                        out.add(
                            DesignLayer(
                                id = UUID.randomUUID().toString(),
                                name = "Halftone ${r + 1}_${c + 1}",
                                type = LayerType.CIRCLE,
                                x = c * cellW + (cellW - d) / 2f,
                                y = r * cellH + (cellH - d) / 2f,
                                width = d,
                                height = d,
                                fillEnabled = true,
                                fillColor = snapped,
                                strokeWidth = 0f
                            )
                        )
                    }
                }
                rawLayers = out
                if (work !== source) work.recycle()
            }
        }

        val finalLayers = if (config.groupResult && rawLayers.isNotEmpty()) {
            wrapInNormalizedGroup(rawLayers, "Traced Vector")
        } else {
            rawLayers
        }

        val totalNodes = rawLayers.sumOf { if (it.type == LayerType.PATH) it.pathNodes.size else 4 }
        onProgress(1.0f, "Vector trace complete!")
        return TraceResult(
            layers = finalLayers,
            vectorPathCount = rawLayers.size,
            totalNodeCount = totalNodes,
            paletteColors = paletteUsed,
            targetWidth = targetW,
            targetHeight = targetH
        )
    }

    // -------------------------------------------------------------------------
    // PERCEPTUAL OKLAB K-MEANS++ COLOR QUANTIZATION & BILATERAL AA PRE-FILTER
    // -------------------------------------------------------------------------

    private fun srgbU8ToLinear(v: Int): Float =
        OfflineParallelCompute.SRGB_TO_LINEAR_LUT[v.coerceIn(0, 255)]

    private fun linearToSrgbU8(x: Float): Int =
        OfflineParallelCompute.linearToSrgbFast(x)

    internal fun argbToOklab(argb: Int): FloatArray {
        val lut = OfflineParallelCompute.SRGB_TO_LINEAR_LUT
        val r = lut[(argb ushr 16) and 0xFF]
        val g = lut[(argb ushr 8) and 0xFF]
        val b = lut[argb and 0xFF]
        val l = 0.41222146f * r + 0.53633255f * g + 0.051445995f * b
        val m = 0.2119035f * r + 0.6806995f * g + 0.10739696f * b
        val s = 0.08830246f * r + 0.28171885f * g + 0.6299787f * b
        val l_ = cbrt(l.coerceAtLeast(0f).toDouble()).toFloat()
        val m_ = cbrt(m.coerceAtLeast(0f).toDouble()).toFloat()
        val s_ = cbrt(s.coerceAtLeast(0f).toDouble()).toFloat()
        return floatArrayOf(
            0.21045426f * l_ + 0.7936178f * m_ - 0.004072047f * s_,
            1.9779985f * l_ - 2.4285922f * m_ + 0.4505937f * s_,
            0.025904037f * l_ + 0.78277177f * m_ - 0.80867577f * s_
        )
    }

    internal fun oklabToArgb(lab: FloatArray): Int {
        val l_ = lab[0] + 0.39633778f * lab[1] + 0.21580376f * lab[2]
        val m_ = lab[0] - 0.105561346f * lab[1] - 0.06385417f * lab[2]
        val s_ = lab[0] - 0.08948418f * lab[1] - 1.2914855f * lab[2]
        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_
        return Color.rgb(
            linearToSrgbU8(4.0767417f * l - 3.3077116f * m + 0.23096994f * s),
            linearToSrgbU8(-1.268438f * l + 2.6097574f * m - 0.34131938f * s),
            linearToSrgbU8(-0.0041960863f * l - 0.7034186f * m + 1.7076147f * s)
        )
    }

    private fun bilateralFilterArgb(pixels: IntArray, w: Int, h: Int, strength: Float): IntArray {
        val out = IntArray(pixels.size)
        if (com.example.nativecore.NativePixelVectBridge.tryBilateralFilterArgb(pixels, w, h, strength, out)) {
            return out
        }
        val sigmaColor = (18f + strength.coerceIn(0.1f, 1.5f) * 32f).coerceAtLeast(8f)
        val inv2SigmaCSq = 1f / (2f * sigmaColor * sigmaColor)
        // Precompute 3x3 spatial weights and quantized color-distance exponential LUT (zero exp() per pixel!)
        val spatialW0 = 1f
        val spatialW1 = exp(-1f / 4.5f)
        val spatialW2 = exp(-2f / 4.5f)
        // distCSq is in [0..65025]; bin by 64 -> 1024-entry LUT (<0.1% error)
        val colorLut = FloatArray(1025) { i -> exp(-(i * 64f) * inv2SigmaCSq) }

        OfflineParallelCompute.parallelRows(0, h, w, minPixels = 8_192) { yStart, yEnd ->
            for (y in yStart until yEnd) {
                val y0 = if (y > 0) y - 1 else 0
                val y1 = if (y + 1 < h) y + 1 else h - 1
                val rowBase = y * w
                for (x in 0 until w) {
                    val idx = rowBase + x
                    val c = pixels[idx]
                    val a = (c ushr 24) and 0xFF
                    if (a < 16) {
                        out[idx] = c
                        continue
                    }
                    val cr = (c ushr 16) and 0xFF
                    val cg = (c ushr 8) and 0xFF
                    val cb = c and 0xFF
                    var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
                    val x0 = if (x > 0) x - 1 else 0
                    val x1 = if (x + 1 < w) x + 1 else w - 1
                    for (ny in y0..y1) {
                        val dyNz = if (ny != y) 1 else 0
                        val nRow = ny * w
                        for (nx in x0..x1) {
                            val nc = pixels[nRow + nx]
                            if ((nc ushr 24) < 32) continue
                            val nr = (nc ushr 16) and 0xFF
                            val ng = (nc ushr 8) and 0xFF
                            val nb = nc and 0xFF
                            val dr = nr - cr
                            val dg = ng - cg
                            val db = nb - cb
                            // Integer approximation of 0.299*dr^2 + 0.587*dg^2 + 0.114*db^2
                            val distCSqInt = (77 * dr * dr + 150 * dg * dg + 29 * db * db) ushr 8
                            val lutIdx = (distCSqInt ushr 6).coerceAtMost(1024)
                            val dSum = dyNz + (if (nx != x) 1 else 0)
                            val sW = when (dSum) {
                                0 -> spatialW0
                                1 -> spatialW1
                                else -> spatialW2
                            }
                            val wgt = sW * colorLut[lutIdx]
                            sr += nr * wgt; sg += ng * wgt; sb += nb * wgt; sw += wgt
                        }
                    }
                    out[idx] = if (sw > 1e-4f) {
                        val invSw = 1f / sw
                        val ri = (sr * invSw + 0.5f).toInt().coerceIn(0, 255)
                        val gi = (sg * invSw + 0.5f).toInt().coerceIn(0, 255)
                        val bi = (sb * invSw + 0.5f).toInt().coerceIn(0, 255)
                        (a shl 24) or (ri shl 16) or (gi shl 8) or bi
                    } else c
                }
            }
        }
        return out
    }

    private fun findClosestPaletteIndexOklab(argb: Int, paletteLab: Array<FloatArray>): Int {
        val lab = argbToOklab(argb)
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in paletteLab.indices) {
            val p = paletteLab[i]
            val dl = lab[0] - p[0]
            val da = lab[1] - p[1]
            val db = lab[2] - p[2]
            val d = dl * dl + da * da + db * db
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun quantizePaletteKMeans(pixels: IntArray, k: Int): IntArray {
        com.example.nativecore.NativePixelVectBridge.tryQuantizeOklabKMeans(pixels, k)?.let { nativePal ->
            if (nativePal.isNotEmpty()) return nativePal
        }
        com.example.nativecore.NativePixelVectBridge.tryKMeansQuantize(pixels, k)?.let { nativePal ->
            if (nativePal.isNotEmpty()) return nativePal
        }
        val opaque = ArrayList<Int>(minOf(pixels.size, 4096))
        val stride = maxOf(1, pixels.size / 4000)
        var idx = 0
        while (idx < pixels.size) {
            val c = pixels[idx]
            if (Color.alpha(c) >= 60) opaque.add(c or (0xFF shl 24))
            idx += stride
        }
        if (opaque.isEmpty()) return intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())

        val unique = opaque.distinct()
        if (unique.size <= k) return unique.toIntArray()

        val uniqueLab = Array(unique.size) { argbToOklab(unique[it]) }
        val rng = Random(42L)
        val centroids = Array(k) { FloatArray(3) }

        val firstIdx = rng.nextInt(unique.size)
        centroids[0][0] = uniqueLab[firstIdx][0]
        centroids[0][1] = uniqueLab[firstIdx][1]
        centroids[0][2] = uniqueLab[firstIdx][2]

        val minDists = DoubleArray(unique.size) { Double.MAX_VALUE }
        for (cIdx in 1 until k) {
            var totalDist = 0.0
            val prev = centroids[cIdx - 1]
            for (uIdx in unique.indices) {
                val u = uniqueLab[uIdx]
                val dl = u[0] - prev[0]
                val da = u[1] - prev[1]
                val db = u[2] - prev[2]
                val d = (dl * dl + da * da + db * db).toDouble()
                if (d < minDists[uIdx]) minDists[uIdx] = d
                totalDist += minDists[uIdx]
            }
            var target = rng.nextDouble() * totalDist
            var chosen = unique.lastIndex
            for (uIdx in unique.indices) {
                target -= minDists[uIdx]
                if (target <= 0.0) {
                    chosen = uIdx
                    break
                }
            }
            centroids[cIdx][0] = uniqueLab[chosen][0]
            centroids[cIdx][1] = uniqueLab[chosen][1]
            centroids[cIdx][2] = uniqueLab[chosen][2]
        }

        val sampleLabs = Array(opaque.size) { argbToOklab(opaque[it]) }
        val sumL = FloatArray(k)
        val sumA = FloatArray(k)
        val sumB = FloatArray(k)
        val counts = IntArray(k)

        repeat(10) {
            sumL.fill(0f); sumA.fill(0f); sumB.fill(0f); counts.fill(0)
            for (p in sampleLabs) {
                var best = 0
                var bestD = Float.MAX_VALUE
                for (cIdx in 0 until k) {
                    val c = centroids[cIdx]
                    val dl = p[0] - c[0]
                    val da = p[1] - c[1]
                    val db = p[2] - c[2]
                    val d = dl * dl + da * da + db * db
                    if (d < bestD) {
                        bestD = d
                        best = cIdx
                    }
                }
                sumL[best] += p[0]
                sumA[best] += p[1]
                sumB[best] += p[2]
                counts[best]++
            }
            for (cIdx in 0 until k) {
                if (counts[cIdx] > 0) {
                    centroids[cIdx][0] = sumL[cIdx] / counts[cIdx]
                    centroids[cIdx][1] = sumA[cIdx] / counts[cIdx]
                    centroids[cIdx][2] = sumB[cIdx] / counts[cIdx]
                }
            }
        }

        return IntArray(k) { i -> oklabToArgb(centroids[i]) }.distinct().toIntArray()
    }

    private fun perceptualDistSq(r1: Float, g1: Float, b1: Float, r2: Float, g2: Float, b2: Float): Float {
        val dr = r1 - r2
        val dg = g1 - g2
        val db = b1 - b2
        return 0.30f * dr * dr + 0.59f * dg * dg + 0.11f * db * db
    }

    private fun findClosestPaletteIndex(argb: Int, palette: IntArray): Int {
        val r = Color.red(argb).toFloat()
        val g = Color.green(argb).toFloat()
        val b = Color.blue(argb).toFloat()
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in palette.indices) {
            val p = palette[i]
            val d = perceptualDistSq(r, g, b, Color.red(p).toFloat(), Color.green(p).toFloat(), Color.blue(p).toFloat())
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun isNearWhite(argb: Int): Boolean {
        return Color.red(argb) > 240 && Color.green(argb) > 240 && Color.blue(argb) > 240
    }

    private fun computeOtsuThreshold(pixels: IntArray): Float {
        val hist = IntArray(256)
        var total = 0
        for (c in pixels) {
            if (Color.alpha(c) < 60) continue
            val lum = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c))
                .roundToInt().coerceIn(0, 255)
            hist[lum]++
            total++
        }
        if (total == 0) return 128f
        var sum = 0.0
        for (t in 0..255) sum += t * hist[t]
        var sumB = 0.0
        var wB = 0
        var varMax = -1.0
        var threshold = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * hist[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val varBetween = wB.toDouble() * wF.toDouble() * (mB - mF) * (mB - mF)
            if (varBetween > varMax) {
                varMax = varBetween
                threshold = t
            }
        }
        return threshold.toFloat()
    }

    private fun denoiseLabelsMajority(labels: IntArray, w: Int, h: Int) {
        val copy = labels.copyOf()
        OfflineParallelCompute.parallelRows(1, h - 1, w, minPixels = 8_192) { yStart, yEnd ->
            val freq = IntArray(64)
            for (y in yStart until yEnd) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val center = copy[row + x]
                    if (center < 0) continue
                    var sameCount = 0
                    var bestLabel = center
                    var bestCount = 0
                    for (dy in -1..1) {
                        val nRow = (y + dy) * w
                        for (dx in -1..1) {
                            val nl = copy[nRow + x + dx]
                            if (nl == center) sameCount++
                            if (nl in 0 until freq.size) {
                                val c = freq[nl] + 1
                                freq[nl] = c
                                if (c > bestCount) {
                                    bestCount = c
                                    bestLabel = nl
                                }
                            }
                        }
                    }
                    for (dy in -1..1) {
                        val nRow = (y + dy) * w
                        for (dx in -1..1) {
                            val nl = copy[nRow + x + dx]
                            if (nl in 0 until freq.size) freq[nl] = 0
                        }
                    }
                    if (sameCount <= 2 && bestCount >= 5) {
                        labels[row + x] = bestLabel
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // CONNECTED-COMPONENT EXACT GRID BOUNDARY TRACER (OUTER + HOLES!)
    // -------------------------------------------------------------------------

    private data class ComponentTrace(
        val colorArgb: Int,
        val pixelArea: Int,
        val loops: List<List<Vec2>> // loop[0..] include outer boundary + all inner holes
    )

    private fun unpackColorContourLayers(
        nativePacked: FloatArray,
        startOffset: Int,
        palette: IntArray,
        scaleX: Float,
        scaleY: Float,
        smoothness: Float,
        seamStroke: Float,
        namePrefix: String
    ): List<DesignLayer> {
        if (startOffset >= nativePacked.size) return emptyList()
        val compCount = nativePacked[startOffset].toInt()
        var cursor = startOffset + 1
        val nativeLayers = ArrayList<DesignLayer>(compCount.coerceAtLeast(0))
        for (ci in 0 until compCount) {
            if (cursor + 2 >= nativePacked.size) break
            val lblIdx = nativePacked[cursor].toInt()
            cursor += 2 // skip pixelArea
            val loopCount = nativePacked[cursor].toInt()
            cursor++
            val simplifiedLoops = ArrayList<List<Vec2>>(loopCount.coerceAtLeast(0))
            for (li in 0 until loopCount) {
                if (cursor >= nativePacked.size) break
                val ptCount = nativePacked[cursor].toInt()
                cursor++
                if (ptCount < 0 || cursor + ptCount * 2 > nativePacked.size) break
                if (ptCount >= 3) {
                    val pts = ArrayList<Vec2>(ptCount)
                    for (pi in 0 until ptCount) {
                        pts.add(Vec2(nativePacked[cursor] * scaleX, nativePacked[cursor + 1] * scaleY))
                        cursor += 2
                    }
                    simplifiedLoops.add(pts)
                } else {
                    cursor += ptCount * 2
                }
            }
            if (simplifiedLoops.isEmpty() || lblIdx !in palette.indices) continue
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (loop in simplifiedLoops) {
                for (pt in loop) {
                    if (pt.x < minX) minX = pt.x
                    if (pt.y < minY) minY = pt.y
                    if (pt.x > maxX) maxX = pt.x
                    if (pt.y > maxY) maxY = pt.y
                }
            }
            val bw = (maxX - minX).coerceAtLeast(1f)
            val bh = (maxY - minY).coerceAtLeast(1f)
            val allNodes = ArrayList<PathShapeNode>()
            for (loop in simplifiedLoops) {
                val localPts = loop.map { Vec2(it.x - minX, it.y - minY) }
                allNodes.addAll(fitCornerAwareBeziers(localPts, smoothness))
            }
            val fillCol = palette[lblIdx]
            nativeLayers.add(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "$namePrefix ${nativeLayers.size + 1}",
                    type = LayerType.PATH,
                    x = minX,
                    y = minY,
                    width = bw,
                    height = bh,
                    pathNodes = allNodes,
                    pathClosed = true,
                    pathFillRule = if (simplifiedLoops.size > 1) PathFillRule.EVEN_ODD else PathFillRule.NON_ZERO,
                    fillEnabled = true,
                    fillColor = fillCol,
                    strokeColor = if (seamStroke > 0f && simplifiedLoops.size == 1) fillCol else Color.TRANSPARENT,
                    strokeWidth = if (seamStroke > 0f && simplifiedLoops.size == 1) seamStroke else 0f
                )
            )
        }
        return nativeLayers
    }

    private fun extractColorContourLayers(
        labels: IntArray,
        palette: IntArray,
        w: Int,
        h: Int,
        targetW: Float,
        targetH: Float,
        minComponentPixels: Int,
        rdpEpsilon: Float,
        smoothness: Float,
        namePrefix: String = "Traced Shape",
        smoothPasses: Int = 2,
        maxComponents: Int = 420,
        gapFreeOverlap: Boolean = true
    ): List<DesignLayer> {
        val scaleX = targetW / w.toFloat()
        val scaleY = targetH / h.toFloat()
        val cornerDeg = (124f - smoothness * 28f).coerceIn(85f, 128f)
        val seamStroke = if (gapFreeOverlap) 0.65f else 0f

        // Fast path: Rust Stage-8 sub-pixel spline contour tracer (corner-preserving Chaikin + micro-RDP)
        val nativePacked = com.example.nativecore.NativePixelVectBridge.tryTraceSubpixelContours(
            labels = labels,
            w = w,
            h = h,
            minComponentPixels = minComponentPixels,
            smoothPasses = if (smoothness > 0.05f) smoothPasses else 0,
            cornerDeg = cornerDeg,
            rdpMicroEpsilon = rdpEpsilon,
            maxComponents = maxComponents
        ) ?: com.example.nativecore.NativePixelVectBridge.tryTraceColorContours(
            labels = labels,
            w = w,
            h = h,
            denoise = false,
            minComponentPixels = minComponentPixels,
            rdpEpsilon = rdpEpsilon,
            maxComponents = maxComponents
        )
        if (nativePacked != null && nativePacked.isNotEmpty()) {
            val nativeLayers = unpackColorContourLayers(
                nativePacked = nativePacked,
                startOffset = 0,
                palette = palette,
                scaleX = scaleX,
                scaleY = scaleY,
                smoothness = smoothness,
                seamStroke = seamStroke,
                namePrefix = namePrefix
            )
            if (nativeLayers.isNotEmpty()) return nativeLayers
        }

        val visited = BooleanArray(w * h)
        val components = mutableListOf<ComponentTrace>()
        // Unboxed primitive IntArray BFS queue (zero Integer boxing per pixel!)
        val bfsQueue = IntArray(w * h)

        // 4-Connected Component BFS + exact directed boundary edge extraction
        val compMask = BooleanArray(w * h)
        val compPixels = ArrayList<Int>(256)

        for (startIdx in labels.indices) {
            val lbl = labels[startIdx]
            if (lbl < 0 || visited[startIdx]) continue

            compPixels.clear()
            visited[startIdx] = true
            var head = 0
            var tail = 0
            bfsQueue[tail++] = startIdx

            while (head < tail) {
                val cur = bfsQueue[head++]
                compPixels.add(cur)
                compMask[cur] = true
                val cx = cur % w
                val cy = cur / w

                if (cx > 0) {
                    val n = cur - 1
                    if (!visited[n] && labels[n] == lbl) { visited[n] = true; bfsQueue[tail++] = n }
                }
                if (cx + 1 < w) {
                    val n = cur + 1
                    if (!visited[n] && labels[n] == lbl) { visited[n] = true; bfsQueue[tail++] = n }
                }
                if (cy > 0) {
                    val n = cur - w
                    if (!visited[n] && labels[n] == lbl) { visited[n] = true; bfsQueue[tail++] = n }
                }
                if (cy + 1 < h) {
                    val n = cur + w
                    if (!visited[n] && labels[n] == lbl) { visited[n] = true; bfsQueue[tail++] = n }
                }
            }

            if (compPixels.size >= minComponentPixels) {
                val loops = traceDirectedBoundaryLoops(compPixels, compMask, w, h)
                if (loops.isNotEmpty()) {
                    components.add(ComponentTrace(palette[lbl], compPixels.size, loops))
                }
            }

            // Reset mask cleanly for next component
            for (p in compPixels) compMask[p] = false
        }

        // Sort painter's order: largest background shapes first, smaller foreground details on top
        components.sortByDescending { it.pixelArea }

        // Keep higher saliency/area count determined by QualityTier (no longer stuck at 180!)
        val kept = if (components.size > maxComponents) components.take(maxComponents) else components
        val out = ArrayList<DesignLayer>(kept.size)

        kept.forEachIndexed { idx, comp ->
            val simplifiedLoops = comp.loops.mapNotNull { rawLoop ->
                val colinearPruned = removeCollinearGridPoints(rawLoop)
                val smoothed = if (smoothness > 0.05f && smoothPasses > 0) {
                    cornerPreservingChaikinClosed(colinearPruned, smoothPasses, cornerDeg)
                } else colinearPruned
                val simplified = rdpSimplifyClosed(smoothed, rdpEpsilon)
                if (simplified.size >= 3) {
                    simplified.map { Vec2(it.x * scaleX, it.y * scaleY) }
                } else null
            }
            if (simplifiedLoops.isEmpty()) return@forEachIndexed

            // Compute exact tight bounding box across all outer + hole loops
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (loop in simplifiedLoops) {
                for (pt in loop) {
                    if (pt.x < minX) minX = pt.x
                    if (pt.y < minY) minY = pt.y
                    if (pt.x > maxX) maxX = pt.x
                    if (pt.y > maxY) maxY = pt.y
                }
            }
            val bw = (maxX - minX).coerceAtLeast(1f)
            val bh = (maxY - minY).coerceAtLeast(1f)

            // Build compound PathShapeNode list localized to (0..bw, 0..bh) with corner-aware cubic Beziers!
            val allNodes = ArrayList<PathShapeNode>()
            for (loop in simplifiedLoops) {
                val localPts = loop.map { Vec2(it.x - minX, it.y - minY) }
                allNodes.addAll(fitCornerAwareBeziers(localPts, smoothness))
            }

            out.add(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "$namePrefix ${idx + 1}",
                    type = LayerType.PATH,
                    x = minX,
                    y = minY,
                    width = bw,
                    height = bh,
                    pathNodes = allNodes,
                    pathClosed = true,
                    pathFillRule = if (simplifiedLoops.size > 1) PathFillRule.EVEN_ODD else PathFillRule.NON_ZERO,
                    fillEnabled = true,
                    fillColor = comp.colorArgb,
                    strokeColor = if (seamStroke > 0f && simplifiedLoops.size == 1) comp.colorArgb else Color.TRANSPARENT,
                    strokeWidth = if (seamStroke > 0f && simplifiedLoops.size == 1) seamStroke else 0f
                )
            )
        }
        return out
    }

    /**
     * Corner-preserving Chaikin subdivision: keeps sharp graphic corners anchored (< cornerDeg)
     * while transforming integer staircases into silky sub-pixel splines prior to curve fitting.
     */
    private fun cornerPreservingChaikinClosed(pts: List<Vec2>, passes: Int, cornerDeg: Float): List<Vec2> {
        if (pts.size < 4 || passes <= 0) return pts
        val cosThresh = cos(Math.toRadians(cornerDeg.coerceIn(45f, 160f).toDouble())).toFloat()
        var cur = pts
        repeat(passes.coerceAtMost(3)) {
            val n = cur.size
            if (n > 2200) return cur
            val next = ArrayList<Vec2>(n * 2)
            for (i in 0 until n) {
                val prev = cur[(i - 1 + n) % n]
                val p = cur[i]
                val nxt = cur[(i + 1) % n]
                val v1x = prev.x - p.x; val v1y = prev.y - p.y
                val v2x = nxt.x - p.x; val v2y = nxt.y - p.y
                val l1 = hypot(v1x, v1y)
                val l2 = hypot(v2x, v2y)
                val isCorner = if (l1 > 1e-4f && l2 > 1e-4f) {
                    ((v1x * v2x + v1y * v2y) / (l1 * l2)).coerceIn(-1f, 1f) > cosThresh
                } else false
                if (isCorner) {
                    next.add(p)
                } else {
                    next.add(Vec2(0.75f * p.x + 0.25f * prev.x, 0.75f * p.y + 0.25f * prev.y))
                    next.add(Vec2(0.75f * p.x + 0.25f * nxt.x, 0.75f * p.y + 0.25f * nxt.y))
                }
            }
            if (next.size >= 3) cur = next
        }
        return cur
    }

    /**
     * Traces exact directed grid half-edges around a 4-connected binary region.
     * Outer boundaries automatically wind clockwise; inner hole boundaries automatically wind counter-clockwise!
     */
    private fun traceDirectedBoundaryLoops(
        compPixels: List<Int>,
        compMask: BooleanArray,
        w: Int,
        h: Int
    ): List<List<Vec2>> {
        val gridStride = w + 1
        fun vKey(vx: Int, vy: Int): Int = vy * gridStride + vx

        // Map startVertex -> list of outgoing endVertices (at most 2 at a saddle vertex)
        val outgoing = HashMap<Int, ArrayList<Int>>(compPixels.size * 2)
        fun addEdge(x1: Int, y1: Int, x2: Int, y2: Int) {
            val k1 = vKey(x1, y1)
            val k2 = vKey(x2, y2)
            outgoing.getOrPut(k1) { ArrayList(2) }.add(k2)
        }

        for (idx in compPixels) {
            val x = idx % w
            val y = idx / w
            // Top edge: (x, y) -> (x+1, y) if top neighbor is outside
            if (y == 0 || !compMask[idx - w]) addEdge(x, y, x + 1, y)
            // Right edge: (x+1, y) -> (x+1, y+1) if right neighbor is outside
            if (x + 1 == w || !compMask[idx + 1]) addEdge(x + 1, y, x + 1, y + 1)
            // Bottom edge: (x+1, y+1) -> (x, y+1) if bottom neighbor is outside
            if (y + 1 == h || !compMask[idx + w]) addEdge(x + 1, y + 1, x, y + 1)
            // Left edge: (x, y+1) -> (x, y) if left neighbor is outside
            if (x == 0 || !compMask[idx - 1]) addEdge(x, y + 1, x, y)
        }

        val loops = mutableListOf<List<Vec2>>()
        val keys = outgoing.keys.toList()
        for (startV in keys) {
            while (true) {
                val outs = outgoing[startV]
                if (outs == null || outs.isEmpty()) break

                val loop = ArrayList<Vec2>(32)
                var prevV = -1
                var currV = startV
                var nextV = outs.removeAt(outs.lastIndex)

                var guard = 0
                val maxSteps = compPixels.size * 4 + 16
                while (guard++ < maxSteps) {
                    val vx = currV % gridStride
                    val vy = currV / gridStride
                    loop.add(Vec2(vx.toFloat(), vy.toFloat()))
                    prevV = currV
                    currV = nextV
                    if (currV == startV) break

                    val nextOuts = outgoing[currV] ?: break
                    if (nextOuts.isEmpty()) break

                    // At saddle vertices (degree 2), choose the sharpest right turn to keep loops non-self-intersecting
                    nextV = if (nextOuts.size == 1) {
                        nextOuts.removeAt(0)
                    } else {
                        val dxIn = (currV % gridStride) - (prevV % gridStride)
                        val dyIn = (currV / gridStride) - (prevV / gridStride)
                        var bestIdx = 0
                        var bestScore = Int.MIN_VALUE
                        for (i in nextOuts.indices) {
                            val cand = nextOuts[i]
                            val dxOut = (cand % gridStride) - (currV % gridStride)
                            val dyOut = (cand / gridStride) - (currV / gridStride)
                            // Prefer turning right (cross > 0 in screen Y-down coords)
                            val cross = dxIn * dyOut - dyIn * dxOut
                            val score = if (cross > 0) 2 else if (cross == 0) 1 else 0
                            if (score > bestScore) {
                                bestScore = score
                                bestIdx = i
                            }
                        }
                        nextOuts.removeAt(bestIdx)
                    }
                }
                if (loop.size >= 4) {
                    loops.add(loop)
                }
            }
        }
        return loops
    }

    private fun removeCollinearGridPoints(pts: List<Vec2>): List<Vec2> {
        if (pts.size <= 3) return pts
        val res = ArrayList<Vec2>(pts.size)
        val n = pts.size
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val curr = pts[i]
            val next = pts[(i + 1) % n]
            val cross = (curr.x - prev.x) * (next.y - curr.y) - (curr.y - prev.y) * (next.x - curr.x)
            if (abs(cross) > 1e-4f) res.add(curr)
        }
        return if (res.size >= 3) res else pts
    }

    private fun rdpSimplifyClosed(pts: List<Vec2>, epsilon: Float): List<Vec2> {
        if (pts.size <= 4) return pts
        // Split closed ring at two farthest points for symmetric simplification
        var idxA = 0
        var idxB = pts.size / 2
        var maxD = -1f
        val p0 = pts[0]
        for (i in 1 until pts.size) {
            val dx = pts[i].x - p0.x
            val dy = pts[i].y - p0.y
            val d = dx * dx + dy * dy
            if (d > maxD) {
                maxD = d
                idxB = i
            }
        }
        val half1 = rdpOpen(pts.subList(idxA, idxB + 1), epsilon)
        val rest = ArrayList<Vec2>(pts.size - idxB + 1)
        for (i in idxB until pts.size) rest.add(pts[i])
        rest.add(pts[0])
        val half2 = rdpOpen(rest, epsilon)

        val merged = ArrayList<Vec2>(half1.size + half2.size)
        merged.addAll(half1.dropLast(1))
        merged.addAll(half2.dropLast(1))
        return if (merged.size >= 3) merged else pts
    }

    private fun rdpOpen(pts: List<Vec2>, epsilon: Float): List<Vec2> {
        if (pts.size <= 2) return pts
        val a = pts.first()
        val b = pts.last()
        var maxDist = 0f
        var splitIdx = 0
        for (i in 1 until pts.lastIndex) {
            val d = pointToSegmentDist(pts[i], a, b)
            if (d > maxDist) {
                maxDist = d
                splitIdx = i
            }
        }
        return if (maxDist > epsilon) {
            val left = rdpOpen(pts.subList(0, splitIdx + 1), epsilon)
            val right = rdpOpen(pts.subList(splitIdx, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(a, b)
        }
    }

    private fun pointToSegmentDist(p: Vec2, a: Vec2, b: Vec2): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    /**
     * Fits corner-aware cubic Bezier handles:
     * - Sharp corners (angle < 110°) stay crisp (isSmooth = false, handles at anchor)
     * - Smooth curves receive Catmull-Rom tangent handles scaled by [smoothness]
     */
    private fun fitCornerAwareBeziers(pts: List<Vec2>, smoothness: Float): List<PathShapeNode> {
        val n = pts.size
        if (n >= 3 && smoothness > 0.05f && com.example.nativecore.NativePixelVectBridge.isNativeAvailable) {
            val flat = FloatArray(n * 2)
            for (i in 0 until n) {
                flat[i * 2] = pts[i].x
                flat[i * 2 + 1] = pts[i].y
            }
            val maxErr = (0.45f + smoothness * 2.2f).coerceIn(0.4f, 4.0f)
            val packed = com.example.nativecore.NativePixelVectBridge.tryFitCubicBeziers(flat, maxErr, closed = true)
            if (packed != null && packed.size >= 21 && packed.size % 7 == 0) {
                val count = packed.size / 7
                val out = ArrayList<PathShapeNode>(count)
                for (i in 0 until count) {
                    val base = i * 7
                    out.add(
                        PathShapeNode(
                            x = packed[base],
                            y = packed[base + 1],
                            cp1x = packed[base + 2],
                            cp1y = packed[base + 3],
                            cp2x = packed[base + 4],
                            cp2y = packed[base + 5],
                            isSmooth = packed[base + 6] > 0.5f,
                            isMoveTo = i == 0
                        )
                    )
                }
                return out
            }
        }
        val tension = (smoothness * 0.24f).coerceIn(0f, 0.28f)
        val nodes = ArrayList<PathShapeNode>(n)

        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val curr = pts[i]
            val next = pts[(i + 1) % n]

            val v1x = prev.x - curr.x
            val v1y = prev.y - curr.y
            val v2x = next.x - curr.x
            val v2y = next.y - curr.y
            val l1 = hypot(v1x, v1y).coerceAtLeast(1e-4f)
            val l2 = hypot(v2x, v2y).coerceAtLeast(1e-4f)
            val cosAngle = ((v1x * v2x + v1y * v2y) / (l1 * l2)).coerceIn(-1f, 1f)
            val angleDeg = Math.toDegrees(acos(cosAngle.toDouble())).toFloat()

            // Preserve crisp geometric corners (< 118 degrees)
            val isCorner = angleDeg < 118f || tension < 0.02f
            if (isCorner) {
                nodes.add(
                    PathShapeNode(
                        x = curr.x, y = curr.y,
                        cp1x = curr.x, cp1y = curr.y,
                        cp2x = curr.x, cp2y = curr.y,
                        isSmooth = false,
                        isMoveTo = i == 0
                    )
                )
            } else {
                val tx = next.x - prev.x
                val ty = next.y - prev.y
                val tLen = hypot(tx, ty).coerceAtLeast(1e-4f)
                val ux = tx / tLen
                val uy = ty / tLen
                val h1 = minOf(l1 * 0.35f, tLen * tension)
                val h2 = minOf(l2 * 0.35f, tLen * tension)
                nodes.add(
                    PathShapeNode(
                        x = curr.x, y = curr.y,
                        cp1x = curr.x - ux * h1, cp1y = curr.y - uy * h1,
                        cp2x = curr.x + ux * h2, cp2y = curr.y + uy * h2,
                        isSmooth = true,
                        isMoveTo = i == 0
                    )
                )
            }
        }
        return nodes
    }

    // -------------------------------------------------------------------------
    // ADAPTIVE EDGE-AWARE DELAUNAY LOW-POLY MOSAIC
    // -------------------------------------------------------------------------

    private data class Tri(val a: Int, val b: Int, val c: Int)

    private fun buildAdaptiveDelaunayLowPoly(
        pixels: IntArray,
        w: Int,
        h: Int,
        palette: IntArray,
        detailDensity: Int,
        jitterBias: Float,
        ignoreWhite: Boolean,
        targetW: Float,
        targetH: Float
    ): List<DesignLayer> {
        // Compute Sobel edge magnitude
        val gray = FloatArray(w * h) { i ->
            val c = pixels[i]
            0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
        }
        val edgeCandidates = ArrayList<Pair<Float, Vec2>>(w * h / 4)
        for (y in 2 until h - 2 step 2) {
            for (x in 2 until w - 2 step 2) {
                val gx = -gray[(y - 1) * w + (x - 1)] + gray[(y - 1) * w + (x + 1)] -
                    2f * gray[y * w + (x - 1)] + 2f * gray[y * w + (x + 1)] -
                    gray[(y + 1) * w + (x - 1)] + gray[(y + 1) * w + (x + 1)]
                val gy = -gray[(y - 1) * w + (x - 1)] - 2f * gray[(y - 1) * w + x] - gray[(y - 1) * w + (x + 1)] +
                    gray[(y + 1) * w + (x - 1)] + 2f * gray[(y + 1) * w + x] + gray[(y + 1) * w + (x + 1)]
                val mag = hypot(gx, gy)
                if (mag > 45f) {
                    edgeCandidates.add(mag to Vec2(x.toFloat(), y.toFloat()))
                }
            }
        }
        edgeCandidates.sortByDescending { it.first }

        val pts = ArrayList<Vec2>()
        // Border vertices so triangulation frames the image cleanly
        val borderSteps = (detailDensity / 4).coerceIn(4, 10)
        for (i in 0..borderSteps) {
            val fx = i * (w - 1).toFloat() / borderSteps
            val fy = i * (h - 1).toFloat() / borderSteps
            pts.add(Vec2(fx, 0f))
            pts.add(Vec2(fx, (h - 1).toFloat()))
            if (i in 1 until borderSteps) {
                pts.add(Vec2(0f, fy))
                pts.add(Vec2((w - 1).toFloat(), fy))
            }
        }

        val targetVertices = (detailDensity * 7).coerceIn(70, 260)
        val minSpacing = (minOf(w, h) / sqrt(targetVertices.toFloat()) * 0.65f).coerceAtLeast(3.5f)
        val minSpacingSq = minSpacing * minSpacing

        fun tryAddPoint(cand: Vec2): Boolean {
            for (existing in pts) {
                val dx = existing.x - cand.x
                val dy = existing.y - cand.y
                if (dx * dx + dy * dy < minSpacingSq) return false
            }
            pts.add(cand)
            return true
        }

        // 65% of interior points snapped to strongest Sobel edges
        val edgeQuota = (targetVertices * 0.65f).toInt()
        for ((_, p) in edgeCandidates) {
            if (pts.size >= edgeQuota) break
            tryAddPoint(p)
        }

        // Fill remaining space with Poisson-spaced interior points
        val rng = Random(1337L)
        var attempts = 0
        while (pts.size < targetVertices && attempts++ < targetVertices * 14) {
            val px = 1f + rng.nextFloat() * (w - 2f)
            val py = 1f + rng.nextFloat() * (h - 2f)
            tryAddPoint(Vec2(px, py))
        }

        val triangles = bowyerWatsonTriangulate(pts, w.toFloat(), h.toFloat())
        val scaleX = targetW / (w - 1).coerceAtLeast(1).toFloat()
        val scaleY = targetH / (h - 1).coerceAtLeast(1).toFloat()

        val layers = ArrayList<DesignLayer>(triangles.size)
        triangles.forEachIndexed { idx, tri ->
            val p1 = pts[tri.a]
            val p2 = pts[tri.b]
            val p3 = pts[tri.c]

            val cx = ((p1.x + p2.x + p3.x) / 3f).roundToInt().coerceIn(0, w - 1)
            val cy = ((p1.y + p2.y + p3.y) / 3f).roundToInt().coerceIn(0, h - 1)
            val rawCol = pixels[cy * w + cx]
            if (Color.alpha(rawCol) < 60) return@forEachIndexed
            if (ignoreWhite && isNearWhite(rawCol)) return@forEachIndexed
            val snapped = palette[findClosestPaletteIndex(rawCol, palette)]
            if (ignoreWhite && isNearWhite(snapped)) return@forEachIndexed

            val x1 = p1.x * scaleX; val y1 = p1.y * scaleY
            val x2 = p2.x * scaleX; val y2 = p2.y * scaleY
            val x3 = p3.x * scaleX; val y3 = p3.y * scaleY

            val minX = minOf(x1, x2, x3)
            val minY = minOf(y1, y2, y3)
            val bw = (maxOf(x1, x2, x3) - minX).coerceAtLeast(1f)
            val bh = (maxOf(y1, y2, y3) - minY).coerceAtLeast(1f)

            val nodes = listOf(
                PathShapeNode(x1 - minX, y1 - minY, x1 - minX, y1 - minY, x1 - minX, y1 - minY, isSmooth = false, isMoveTo = true),
                PathShapeNode(x2 - minX, y2 - minY, x2 - minX, y2 - minY, x2 - minX, y2 - minY, isSmooth = false, isMoveTo = false),
                PathShapeNode(x3 - minX, y3 - minY, x3 - minX, y3 - minY, x3 - minX, y3 - minY, isSmooth = false, isMoveTo = false)
            )
            layers.add(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "LowPoly Facet ${idx + 1}",
                    type = LayerType.PATH,
                    x = minX,
                    y = minY,
                    width = bw,
                    height = bh,
                    pathNodes = nodes,
                    pathClosed = true,
                    fillEnabled = true,
                    fillColor = snapped,
                    strokeWidth = if (jitterBias > 0.7f) 0.5f else 0f,
                    strokeColor = snapped
                )
            )
        }
        return layers
    }

    private fun bowyerWatsonTriangulate(points: List<Vec2>, w: Float, h: Float): List<Tri> {
        val allPts = ArrayList<Vec2>(points.size + 3)
        allPts.addAll(points)
        val margin = maxOf(w, h) * 4f
        val stA = allPts.size; allPts.add(Vec2(-margin, -margin))
        val stB = allPts.size; allPts.add(Vec2(w + margin * 2f, -margin))
        val stC = allPts.size; allPts.add(Vec2(w * 0.5f, h + margin * 2f))

        var tris = mutableListOf(Tri(stA, stB, stC))

        for (pIdx in points.indices) {
            val p = allPts[pIdx]
            val bad = ArrayList<Tri>()
            for (t in tris) {
                if (inCircumcircle(p, allPts[t.a], allPts[t.b], allPts[t.c])) {
                    bad.add(t)
                }
            }
            val edgeCounts = HashMap<Long, Pair<Int, Int>>()
            fun addUndirectedEdge(u: Int, v: Int) {
                val lo = minOf(u, v)
                val hi = maxOf(u, v)
                val key = (lo.toLong() shl 32) or (hi.toLong() and 0xFFFFFFFFL)
                if (edgeCounts.containsKey(key)) {
                    edgeCounts.remove(key) // Shared interior edge -> cancel out
                } else {
                    edgeCounts[key] = u to v
                }
            }
            for (t in bad) {
                addUndirectedEdge(t.a, t.b)
                addUndirectedEdge(t.b, t.c)
                addUndirectedEdge(t.c, t.a)
            }
            tris.removeAll(bad.toSet())
            for ((u, v) in edgeCounts.values) {
                tris.add(Tri(u, v, pIdx))
            }
        }

        return tris.filter { it.a < stA && it.b < stA && it.c < stA }
    }

    private fun inCircumcircle(p: Vec2, a: Vec2, b: Vec2, c: Vec2): Boolean {
        val ax = (a.x - p.x).toDouble(); val ay = (a.y - p.y).toDouble()
        val bx = (b.x - p.x).toDouble(); val by = (b.y - p.y).toDouble()
        val cx = (c.x - p.x).toDouble(); val cy = (c.y - p.y).toDouble()

        val det = (ax * ax + ay * ay) * (bx * cy - cx * by) -
            (bx * bx + by * by) * (ax * cy - cx * ay) +
            (cx * cx + cy * cy) * (ax * by - bx * ay)
        val orient = (b.x - a.x).toDouble() * (c.y - a.y).toDouble() - (b.y - a.y).toDouble() * (c.x - a.x).toDouble()
        return if (orient > 0.0) det > 1e-6 else det < -1e-6
    }

    private fun scaleBitmapPreservingAspect(src: Bitmap, maxSide: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        if (maxOf(w, h) <= maxSide) return src
        val scale = maxSide.toFloat() / maxOf(w, h).toFloat()
        val nw = (w * scale).roundToInt().coerceAtLeast(16)
        val nh = (h * scale).roundToInt().coerceAtLeast(16)
        return Bitmap.createScaledBitmap(src, nw, nh, true)
    }

    private fun wrapInNormalizedGroup(children: List<DesignLayer>, groupName: String): List<DesignLayer> {
        val groupId = UUID.randomUUID().toString()
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (c in children) {
            minX = minOf(minX, c.x)
            minY = minOf(minY, c.y)
            maxX = maxOf(maxX, c.x + c.width)
            maxY = maxOf(maxY, c.y + c.height)
        }
        val groupLayer = DesignLayer(
            id = groupId,
            name = groupName,
            type = LayerType.GROUP,
            isGroup = true,
            childIds = children.map { it.id },
            x = minX,
            y = minY,
            width = (maxX - minX).coerceAtLeast(10f),
            height = (maxY - minY).coerceAtLeast(10f)
        )
        val linkedChildren = children.map {
            it.copy(
                groupId = groupId,
                x = it.x - minX,
                y = it.y - minY
            )
        }
        return listOf(groupLayer) + linkedChildren
    }
}
