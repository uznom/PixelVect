package com.example.ui.canvas

import com.example.data.model.ColorBalanceTriple
import com.example.data.model.CurvePoint
import com.example.data.model.DesignLayer
import kotlin.math.abs
import kotlin.math.exp

/**
 * Fast, zero-dependency Photoshop-grade RGB Tone Curves (monotone cubic spline 256-entry LUT)
 * and luminance-weighted Shadows / Midtones / Highlights Color Balance evaluator.
 */
object ColorGradingEngine {

    fun hasActiveToneCurves(layer: DesignLayer): Boolean {
        return !isCurveIdentity(layer.toneCurveRgb) ||
            !isCurveIdentity(layer.toneCurveR) ||
            !isCurveIdentity(layer.toneCurveG) ||
            !isCurveIdentity(layer.toneCurveB)
    }

    fun hasActiveColorBalance(layer: DesignLayer): Boolean {
        return !layer.colorBalanceShadows.isNeutral() ||
            !layer.colorBalanceMidtones.isNeutral() ||
            !layer.colorBalanceHighlights.isNeutral()
    }

    fun hasAnyColorGrading(layer: DesignLayer): Boolean =
        hasActiveToneCurves(layer) || hasActiveColorBalance(layer)

    fun isCurveIdentity(points: List<CurvePoint>): Boolean {
        if (points.size < 2) return true
        return points.all { abs(it.x - it.y) < 0.008f }
    }

    /**
     * Evaluates a sorted list of [CurvePoint]s (0..1) into a 256-entry LUT using
     * Fritsch-Carlson monotone cubic Hermite interpolation (prevents ringing/overshoot).
     */
    fun buildCurveLut(rawPoints: List<CurvePoint>): IntArray {
        val identity = IntArray(256) { it }
        if (isCurveIdentity(rawPoints)) return identity

        val pts = rawPoints
            .map { CurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
            .sortedBy { it.x }
            .fold(mutableListOf<CurvePoint>()) { acc, p ->
                if (acc.isEmpty() || abs(p.x - acc.last().x) > 0.004f) {
                    acc.add(p)
                } else {
                    acc[acc.lastIndex] = p
                }
                acc
            }
        if (pts.size < 2) return identity

        val n = pts.size
        val xs = FloatArray(n) { pts[it].x }
        val ys = FloatArray(n) { pts[it].y }
        val dx = FloatArray(n - 1) { (xs[it + 1] - xs[it]).coerceAtLeast(1e-5f) }
        val slope = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / dx[it] }

        val tangents = FloatArray(n)
        tangents[0] = slope[0]
        tangents[n - 1] = slope[n - 2]
        for (i in 1 until n - 1) {
            if (slope[i - 1] * slope[i] <= 0f) {
                tangents[i] = 0f
            } else {
                tangents[i] = (slope[i - 1] + slope[i]) * 0.5f
            }
        }
        // Enforce monotonicity
        for (i in 0 until n - 1) {
            if (abs(slope[i]) < 1e-5f) {
                tangents[i] = 0f
                tangents[i + 1] = 0f
            } else {
                val a = tangents[i] / slope[i]
                val b = tangents[i + 1] / slope[i]
                val h = kotlin.math.hypot(a, b)
                if (h > 3f) {
                    val scale = 3f / h
                    tangents[i] = scale * a * slope[i]
                    tangents[i + 1] = scale * b * slope[i]
                }
            }
        }

        val lut = IntArray(256)
        for (v in 0..255) {
            val x = v / 255f
            val y = when {
                x <= xs[0] -> ys[0]
                x >= xs[n - 1] -> ys[n - 1]
                else -> {
                    var seg = 0
                    while (seg < n - 2 && x > xs[seg + 1]) seg++
                    val h = dx[seg]
                    val t = ((x - xs[seg]) / h).coerceIn(0f, 1f)
                    val t2 = t * t
                    val t3 = t2 * t
                    val h00 = 2f * t3 - 3f * t2 + 1f
                    val h10 = t3 - 2f * t2 + t
                    val h01 = -2f * t3 + 3f * t2
                    val h11 = t3 - t2
                    (h00 * ys[seg] + h10 * h * tangents[seg] + h01 * ys[seg + 1] + h11 * h * tangents[seg + 1])
                        .coerceIn(0f, 1f)
                }
            }
            lut[v] = (y * 255f + 0.5f).toInt().coerceIn(0, 255)
        }
        return lut
    }

    /**
     * Applies RGB Tone Curves + Shadows/Midtones/Highlights Color Balance in-place on an ARGB pixel buffer.
     */
    fun applyGradingBitmapInPlace(bitmap: android.graphics.Bitmap, layer: DesignLayer) {
        val useCurves = hasActiveToneCurves(layer)
        val useBalance = hasActiveColorBalance(layer)
        if (!useCurves && !useBalance) return
        if (!bitmap.isMutable || bitmap.config != android.graphics.Bitmap.Config.ARGB_8888) return
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap) {
            val emptyLut = IntArray(0)
            val sh = layer.colorBalanceShadows
            val md = layer.colorBalanceMidtones
            val hi = layer.colorBalanceHighlights
            val bal9 = floatArrayOf(
                sh.cyanRed, sh.magentaGreen, sh.yellowBlue,
                md.cyanRed, md.magentaGreen, md.yellowBlue,
                hi.cyanRed, hi.magentaGreen, hi.yellowBlue
            )
            if (com.example.nativecore.NativePixelVectBridge.tryApplyColorGradingBitmap(
                    mutableArgb8888Bitmap = bitmap,
                    useCurves = useCurves,
                    masterLut = if (useCurves) buildCurveLut(layer.toneCurveRgb) else emptyLut,
                    redLut = if (useCurves) buildCurveLut(layer.toneCurveR) else emptyLut,
                    greenLut = if (useCurves) buildCurveLut(layer.toneCurveG) else emptyLut,
                    blueLut = if (useCurves) buildCurveLut(layer.toneCurveB) else emptyLut,
                    useBalance = useBalance,
                    balance9 = bal9
                )
            ) {
                return
            }
        }
        val w = bitmap.width
        val h = bitmap.height
        val total = w.toLong() * h.toLong()
        if (total <= 0L || total > Int.MAX_VALUE) return
        val n = total.toInt()
        StudioMemoryPool.withIntArray(n) { pixels ->
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            applyGradingInPlace(pixels, layer, n)
            bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    fun applyGradingInPlace(pixels: IntArray, layer: DesignLayer, count: Int = pixels.size) {
        val useCurves = hasActiveToneCurves(layer)
        val useBalance = hasActiveColorBalance(layer)
        if (!useCurves && !useBalance) return
        val limit = count.coerceIn(0, pixels.size)

        val masterLut = if (useCurves) buildCurveLut(layer.toneCurveRgb) else null
        val redLut = if (useCurves) buildCurveLut(layer.toneCurveR) else null
        val greenLut = if (useCurves) buildCurveLut(layer.toneCurveG) else null
        val blueLut = if (useCurves) buildCurveLut(layer.toneCurveB) else null

        val sh: ColorBalanceTriple = layer.colorBalanceShadows
        val md: ColorBalanceTriple = layer.colorBalanceMidtones
        val hi: ColorBalanceTriple = layer.colorBalanceHighlights

        if (com.example.nativecore.NativePixelVectBridge.isNativeAvailable && limit > 0) {
            val emptyLut = IntArray(0)
            val bal9 = floatArrayOf(
                sh.cyanRed, sh.magentaGreen, sh.yellowBlue,
                md.cyanRed, md.magentaGreen, md.yellowBlue,
                hi.cyanRed, hi.magentaGreen, hi.yellowBlue
            )
            if (com.example.nativecore.NativePixelVectBridge.tryApplyColorGrading(
                    pixels = pixels,
                    count = limit,
                    useCurves = useCurves,
                    masterLut = masterLut ?: emptyLut,
                    redLut = redLut ?: emptyLut,
                    greenLut = greenLut ?: emptyLut,
                    blueLut = blueLut ?: emptyLut,
                    useBalance = useBalance,
                    balance9 = bal9
                )
            ) {
                return
            }
        }

        // Precompute smooth tonal weights for luminance 0..255 (Shadows, Midtones, Highlights)
        val wShadow = FloatArray(256)
        val wMid = FloatArray(256)
        val wHigh = FloatArray(256)
        if (useBalance) {
            for (l in 0..255) {
                val n = l / 255f
                val ds = n / 0.35f
                wShadow[l] = exp((-ds * ds).toDouble()).toFloat()
                val dm = (n - 0.5f) / 0.28f
                wMid[l] = exp((-dm * dm).toDouble()).toFloat()
                val dh = (1f - n) / 0.35f
                wHigh[l] = exp((-dh * dh).toDouble()).toFloat()
            }
        }

        // Convert balance sliders (-100..100) into RGB delta scale (~0.85px per unit)
        val scale = 0.85f
        for (i in 0 until limit) {
            val px = pixels[i]
            val a = px ushr 24
            if (a == 0) continue
            var r = (px ushr 16) and 0xFF
            var g = (px ushr 8) and 0xFF
            var b = px and 0xFF

            if (useCurves) {
                r = redLut!![masterLut!![r]]
                g = greenLut!![masterLut[g]]
                b = blueLut!![masterLut[b]]
            }

            if (useBalance) {
                val lum = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255)
                val ws = wShadow[lum]
                val wm = wMid[lum]
                val wh = wHigh[lum]

                val dR = (sh.cyanRed * ws + md.cyanRed * wm + hi.cyanRed * wh) * scale
                val dG = (sh.magentaGreen * ws + md.magentaGreen * wm + hi.magentaGreen * wh) * scale
                val dB = (sh.yellowBlue * ws + md.yellowBlue * wm + hi.yellowBlue * wh) * scale

                r = (r + dR).toInt().coerceIn(0, 255)
                g = (g + dG).toInt().coerceIn(0, 255)
                b = (b + dB).toInt().coerceIn(0, 255)
            }

            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    /**
     * Normalized RGB + Luminance histogram bins (0..1) for Photoshop Levels & Tone Curves overlays.
     */
    data class RgbHistogram(
        val red: FloatArray,
        val green: FloatArray,
        val blue: FloatArray,
        val luma: FloatArray
    )

    fun computeHistogram(bitmap: android.graphics.Bitmap, bins: Int = 64): RgbHistogram {
        val safeBins = bins.coerceIn(16, 256)
        val rCnt = IntArray(safeBins)
        val gCnt = IntArray(safeBins)
        val bCnt = IntArray(safeBins)
        val lCnt = IntArray(safeBins)
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val stepX = (w / 128).coerceAtLeast(1)
        val stepY = (h / 128).coerceAtLeast(1)
        val row = IntArray(w)
        var y = 0
        while (y < h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val px = row[x]
                if ((px ushr 24) > 8) {
                    val r = (px ushr 16) and 0xFF
                    val g = (px ushr 8) and 0xFF
                    val b = px and 0xFF
                    val l = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255)
                    rCnt[(r * safeBins) / 256]++
                    gCnt[(g * safeBins) / 256]++
                    bCnt[(b * safeBins) / 256]++
                    lCnt[(l * safeBins) / 256]++
                }
                x += stepX
            }
            y += stepY
        }
        val maxVal = maxOf(
            rCnt.maxOrNull() ?: 1,
            gCnt.maxOrNull() ?: 1,
            bCnt.maxOrNull() ?: 1,
            lCnt.maxOrNull() ?: 1,
            1
        ).toFloat()
        return RgbHistogram(
            red = FloatArray(safeBins) { (rCnt[it] / maxVal).coerceIn(0f, 1f) },
            green = FloatArray(safeBins) { (gCnt[it] / maxVal).coerceIn(0f, 1f) },
            blue = FloatArray(safeBins) { (bCnt[it] / maxVal).coerceIn(0f, 1f) },
            luma = FloatArray(safeBins) { (lCnt[it] / maxVal).coerceIn(0f, 1f) }
        )
    }

    fun hasExtraPhotoFilters(layer: DesignLayer): Boolean =
        layer.grainAmount > 0.5f ||
            layer.sharpenAmount > 0.5f ||
            layer.motionBlurRadius > 0.5f ||
            layer.radialBlurAmount > 0.5f

    /**
     * Applies Photoshop-grade extra raster filters: Sharpen (Unsharp Mask),
     * Motion Blur, Radial/Zoom Blur, and deterministic Film Grain.
     * Uses Rust native core when bundled, otherwise reuses pooled ping-pong buffers via [StudioMemoryPool].
     */
    fun applyExtraPhotoFilters(source: android.graphics.Bitmap, layer: DesignLayer): android.graphics.Bitmap {
        if (!hasExtraPhotoFilters(layer)) return source

        // Zero-copy native path via libjnigraphics (avoids JVM IntArray getPixels/setPixels copies)
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap) {
            val copy = source.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
            if (copy != null) {
                if (com.example.nativecore.NativePixelVectBridge.tryApplyExtraPhotoFiltersBitmap(
                        mutableArgb8888Bitmap = copy,
                        sharpenAmount = layer.sharpenAmount,
                        motionBlurRadius = layer.motionBlurRadius,
                        motionBlurAngle = layer.motionBlurAngle,
                        radialBlurAmount = layer.radialBlurAmount,
                        grainAmount = layer.grainAmount
                    )
                ) {
                    return copy
                }
                copy.recycle()
            }
        }

        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val n = w * h

        val bufA = StudioMemoryPool.obtainIntArray(n)
        val bufB = StudioMemoryPool.obtainIntArray(n)
        try {
            source.getPixels(bufA, 0, w, 0, 0, w, h)

            // Fast path: Rust SIMD/Rayon native core (when libpixelvect_core.so is bundled)
            if (com.example.nativecore.NativePixelVectBridge.tryApplyExtraPhotoFilters(
                    pixels = bufA,
                    w = w,
                    h = h,
                    sharpenAmount = layer.sharpenAmount,
                    motionBlurRadius = layer.motionBlurRadius,
                    motionBlurAngle = layer.motionBlurAngle,
                    radialBlurAmount = layer.radialBlurAmount,
                    grainAmount = layer.grainAmount,
                    outPixels = bufB
                )
            ) {
                val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                out.setPixels(bufB, 0, w, 0, 0, w, h)
                return out
            }

            var cur = bufA
            var alt = bufB
            fun swap() {
                val tmp = cur
                cur = alt
                alt = tmp
            }

            // 1. Sharpen (3x3 unsharp kernel)
            if (layer.sharpenAmount > 0.5f) {
                val amount = (layer.sharpenAmount / 100f) * 1.6f
                val dst = alt
                for (y in 0 until h) {
                    val yU = (y - 1).coerceAtLeast(0)
                    val yD = (y + 1).coerceAtMost(h - 1)
                    for (x in 0 until w) {
                        val xL = (x - 1).coerceAtLeast(0)
                        val xR = (x + 1).coerceAtMost(w - 1)
                        val idx = y * w + x
                        val c = cur[idx]
                        val a = c ushr 24
                        if (a == 0) { dst[idx] = c; continue }
                        val cU = cur[yU * w + x]
                        val cD = cur[yD * w + x]
                        val cL = cur[y * w + xL]
                        val cR = cur[y * w + xR]
                        val cr = (c ushr 16) and 0xFF
                        val cg = (c ushr 8) and 0xFF
                        val cb = c and 0xFF
                        val avgR = (((cU ushr 16) and 0xFF) + ((cD ushr 16) and 0xFF) + ((cL ushr 16) and 0xFF) + ((cR ushr 16) and 0xFF)) * 0.25f
                        val avgG = (((cU ushr 8) and 0xFF) + ((cD ushr 8) and 0xFF) + ((cL ushr 8) and 0xFF) + ((cR ushr 8) and 0xFF)) * 0.25f
                        val avgB = ((cU and 0xFF) + (cD and 0xFF) + (cL and 0xFF) + (cR and 0xFF)) * 0.25f
                        val nr = (cr + (cr - avgR) * amount).toInt().coerceIn(0, 255)
                        val ng = (cg + (cg - avgG) * amount).toInt().coerceIn(0, 255)
                        val nb = (cb + (cb - avgB) * amount).toInt().coerceIn(0, 255)
                        dst[idx] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
                swap()
            }

            // 2. Motion Blur (directional multi-tap convolution)
            if (layer.motionBlurRadius > 0.5f) {
                val radius = layer.motionBlurRadius.coerceIn(1f, 36f)
                val rad = Math.toRadians(layer.motionBlurAngle.toDouble())
                val dx = kotlin.math.cos(rad).toFloat()
                val dy = kotlin.math.sin(rad).toFloat()
                val taps = (radius.toInt().coerceIn(3, 15))
                val cnt = taps * 2 + 1
                val dst = alt
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        var sumA = 0; var sumR = 0; var sumG = 0; var sumB = 0
                        for (t in -taps..taps) {
                            val frac = t.toFloat() / taps
                            val sx = (x + dx * radius * frac).toInt().coerceIn(0, w - 1)
                            val sy = (y + dy * radius * frac).toInt().coerceIn(0, h - 1)
                            val p = cur[sy * w + sx]
                            sumA += p ushr 24
                            sumR += (p ushr 16) and 0xFF
                            sumG += (p ushr 8) and 0xFF
                            sumB += p and 0xFF
                        }
                        dst[y * w + x] = ((sumA / cnt) shl 24) or ((sumR / cnt) shl 16) or ((sumG / cnt) shl 8) or (sumB / cnt)
                    }
                }
                swap()
            }

            // 3. Radial / Zoom Blur (center-outward multi-tap)
            if (layer.radialBlurAmount > 0.5f) {
                val strength = (layer.radialBlurAmount / 40f).coerceIn(0.02f, 0.45f)
                val cx = w * 0.5f
                val cy = h * 0.5f
                val samples = 9
                val dst = alt
                for (y in 0 until h) {
                    val vy = y - cy
                    for (x in 0 until w) {
                        val vx = x - cx
                        var sumA = 0; var sumR = 0; var sumG = 0; var sumB = 0
                        for (s in 0 until samples) {
                            val scale = 1f - strength * (s.toFloat() / (samples - 1))
                            val sx = (cx + vx * scale).toInt().coerceIn(0, w - 1)
                            val sy = (cy + vy * scale).toInt().coerceIn(0, h - 1)
                            val p = cur[sy * w + sx]
                            sumA += p ushr 24
                            sumR += (p ushr 16) and 0xFF
                            sumG += (p ushr 8) and 0xFF
                            sumB += p and 0xFF
                        }
                        dst[y * w + x] = ((sumA / samples) shl 24) or ((sumR / samples) shl 16) or ((sumG / samples) shl 8) or (sumB / samples)
                    }
                }
                swap()
            }

            // 4. Film Grain / Noise (deterministic hash so redraws never flicker)
            if (layer.grainAmount > 0.5f) {
                val amp = (layer.grainAmount / 100f) * 58f
                for (i in 0 until n) {
                    val p = cur[i]
                    val a = p ushr 24
                    if (a == 0) continue
                    var hash = i * 374761393 + 668265263
                    hash = (hash xor (hash ushr 13)) * 1274126177
                    val grain = (((hash xor (hash ushr 16)) and 0xFFFF) / 32768f - 1f) * amp
                    val r = (((p ushr 16) and 0xFF) + grain).toInt().coerceIn(0, 255)
                    val g = (((p ushr 8) and 0xFF) + grain).toInt().coerceIn(0, 255)
                    val b = ((p and 0xFF) + grain).toInt().coerceIn(0, 255)
                    cur[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }

            val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            out.setPixels(cur, 0, w, 0, 0, w, h)
            return out
        } finally {
            StudioMemoryPool.recycleIntArray(bufA)
            StudioMemoryPool.recycleIntArray(bufB)
        }
    }

    /**
     * Generates standard SVG `<feComponentTransfer>` and `<feColorMatrix>` filter primitives
     * translating Photoshop Tone Curves, Color Balance, Exposure, Levels, Hue/Sat/Contrast/Brightness,
     * and Creative Filters (Invert, Sepia, B&W, Posterize, Threshold, Duotone) for faithful SVG export.
     */
    fun buildSvgColorFilterPrimitives(layer: DesignLayer): String {
        val sb = StringBuilder()
        val hasGrading = hasAnyColorGrading(layer)
        val hasLevels = layer.levelsBlack > 0.5f || layer.levelsWhite < 254.5f || abs(layer.levelsGamma - 1f) > 0.02f
        val hasExposure = abs(layer.adjExposure) > 0.02f || abs(layer.filterBrightness) > 0.5f || abs(layer.filterContrast - 1f) > 0.02f
        val hasCreative = layer.creativeFilterType != com.example.data.model.CreativeFilterType.NONE
        val hasHueSat = abs(layer.filterHue) > 0.5f || abs(layer.filterSaturation - 1f) > 0.02f

        if (!hasGrading && !hasLevels && !hasExposure && !hasCreative && !hasHueSat) return ""

        // 1. Hue & Saturation via feColorMatrix
        if (abs(layer.filterHue) > 0.5f) {
            sb.append("      <feColorMatrix type=\"hueRotate\" values=\"${String.format(java.util.Locale.US, "%.1f", layer.filterHue)}\" />\n")
        }
        if (abs(layer.filterSaturation - 1f) > 0.02f || layer.creativeFilterType == com.example.data.model.CreativeFilterType.BLACK_AND_WHITE) {
            val sat = if (layer.creativeFilterType == com.example.data.model.CreativeFilterType.BLACK_AND_WHITE) 0f else layer.filterSaturation.coerceIn(0f, 3f)
            sb.append("      <feColorMatrix type=\"saturate\" values=\"${String.format(java.util.Locale.US, "%.2f", sat)}\" />\n")
        }
        if (layer.creativeFilterType == com.example.data.model.CreativeFilterType.SEPIA) {
            sb.append("      <feColorMatrix type=\"matrix\" values=\"0.393 0.769 0.189 0 0  0.349 0.686 0.168 0 0  0.272 0.534 0.131 0 0  0 0 0 1 0\" />\n")
        } else if (layer.creativeFilterType == com.example.data.model.CreativeFilterType.DUOTONE) {
            val sr = ((layer.duotoneShadowColor ushr 16) and 0xFF) / 255f
            val sg = ((layer.duotoneShadowColor ushr 8) and 0xFF) / 255f
            val sbC = (layer.duotoneShadowColor and 0xFF) / 255f
            val hr = ((layer.duotoneHighlightColor ushr 16) and 0xFF) / 255f
            val hg = ((layer.duotoneHighlightColor ushr 8) and 0xFF) / 255f
            val hb = (layer.duotoneHighlightColor and 0xFF) / 255f
            sb.append("      <feColorMatrix type=\"saturate\" values=\"0\" />\n")
            sb.append("      <feComponentTransfer>\n")
            sb.append(String.format(java.util.Locale.US, "        <feFuncR type=\"table\" tableValues=\"%.3f %.3f\" />\n", sr, hr))
            sb.append(String.format(java.util.Locale.US, "        <feFuncG type=\"table\" tableValues=\"%.3f %.3f\" />\n", sg, hg))
            sb.append(String.format(java.util.Locale.US, "        <feFuncB type=\"table\" tableValues=\"%.3f %.3f\" />\n", sbC, hb))
            sb.append("      </feComponentTransfer>\n")
        }

        // 2. Combined 33-point LUT transfer table for Curves + Color Balance + Exposure + Levels + Posterize/Threshold/Invert
        if (hasGrading || hasLevels || hasExposure ||
            layer.creativeFilterType == com.example.data.model.CreativeFilterType.INVERT ||
            layer.creativeFilterType == com.example.data.model.CreativeFilterType.POSTERIZE ||
            layer.creativeFilterType == com.example.data.model.CreativeFilterType.THRESHOLD
        ) {
            val samples = 33
            val rVals = StringBuilder()
            val gVals = StringBuilder()
            val bVals = StringBuilder()
            val testPixels = IntArray(samples) { idx ->
                val v = ((idx * 255f) / (samples - 1)).toInt().coerceIn(0, 255)
                (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
            applyGradingInPlace(testPixels, layer)
            val expMult = Math.pow(2.0, layer.adjExposure.toDouble()).toFloat()
            val range = (layer.levelsWhite - layer.levelsBlack).coerceAtLeast(1f)
            val invGamma = 1f / layer.levelsGamma.coerceIn(0.2f, 4f)
            val pLevels = (layer.posterizeLevels - 1).coerceAtLeast(1).toFloat()

            for (i in 0 until samples) {
                val px = testPixels[i]
                fun xform(ch: Int): Float {
                    var v = ch.toFloat()
                    v = ((v - layer.levelsBlack) / range).coerceIn(0f, 1f)
                    v = Math.pow(v.toDouble(), invGamma.toDouble()).toFloat() * 255f
                    v = (v * expMult)
                    v = ((v - 128f) * layer.filterContrast + 128f + layer.filterBrightness)
                    var n = (v / 255f).coerceIn(0f, 1f)
                    when (layer.creativeFilterType) {
                        com.example.data.model.CreativeFilterType.INVERT -> n = 1f - n
                        com.example.data.model.CreativeFilterType.POSTERIZE -> n = kotlin.math.round(n * pLevels) / pLevels
                        com.example.data.model.CreativeFilterType.THRESHOLD -> n = if (n * 255f >= layer.thresholdValue) 1f else 0f
                        else -> Unit
                    }
                    return n.coerceIn(0f, 1f)
                }
                if (i > 0) { rVals.append(' '); gVals.append(' '); bVals.append(' ') }
                rVals.append(String.format(java.util.Locale.US, "%.3f", xform((px ushr 16) and 0xFF)))
                gVals.append(String.format(java.util.Locale.US, "%.3f", xform((px ushr 8) and 0xFF)))
                bVals.append(String.format(java.util.Locale.US, "%.3f", xform(px and 0xFF)))
            }
            sb.append("      <feComponentTransfer>\n")
            sb.append("        <feFuncR type=\"table\" tableValues=\"$rVals\" />\n")
            sb.append("        <feFuncG type=\"table\" tableValues=\"$gVals\" />\n")
            sb.append("        <feFuncB type=\"table\" tableValues=\"$bVals\" />\n")
            sb.append("      </feComponentTransfer>\n")
        }
        return sb.toString()
    }
}
