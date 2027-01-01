package com.example.ui.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.example.data.model.DoubleExposureBlend
import com.example.data.model.DoubleExposureConfig
import com.example.data.model.ExpandConfig
import com.example.data.model.ExpandFillMode
import com.example.data.model.LensBlurConfig
import com.example.data.model.LensBlurShape
import com.example.data.model.SelectiveControlPoint
import com.example.data.model.SnapseedFrameConfig
import com.example.data.model.SnapseedFrameStyle
import com.example.data.model.SnapseedLayerConfig
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 100% offline Snapseed-grade photo processing engine.
 * Implements fast O(W*H) separable sliding-window box/Gaussian passes for:
 * - Structure (local micro-contrast detail boost / skin soften)
 * - HDR Scape (multi-scale shadow lift + highlight recovery + micro-contrast)
 * - Glamour Glow (highlight-masked dreamy bloom + tonal softness)
 * - Drama (moody adaptive local-contrast tone mapping)
 * - Selective U-Point (edge-aware Gaussian radius local B/C/S/Structure pins)
 * - Lens Blur & Tilt-Shift (radial ellipse or rotated linear focus falloff + bokeh vignette)
 * - Double Exposure (real blend modes over any offline bitmap)
 * - Expand / Outpainting (seamless MIRROR, EDGE_CLAMP, SOLID_MATTE)
 * - Frames (Classic, Polaroid + caption, Film sprockets, Dark Gallery, Rounded Matte, Grunge)
 */
object SnapseedPhotoEngine {

    fun hasActiveEffects(config: SnapseedLayerConfig): Boolean = config.isActive()

    /**
     * Applies all active Snapseed effects sequentially in a single clean offline pass.
     * May return a newly allocated Bitmap (e.g., when Expand changes dimensions); callers should
     * recycle the input only if the returned reference differs.
     */
    fun applyEffects(
        source: Bitmap,
        config: SnapseedLayerConfig,
        doubleExposureOverlay: Bitmap? = null
    ): Bitmap {
        if (!config.isActive()) return source
        var working = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } ?: return source

        val w = working.width.coerceAtLeast(1)
        val h = working.height.coerceAtLeast(1)
        val n = w * h

        val needsPixelOps = abs(config.structure) > 0.5f ||
            config.hdrScape > 0.5f ||
            config.glamourGlow > 0.5f ||
            config.drama > 0.5f ||
            config.selectivePoints.any { !it.isNeutral() }

        if (needsPixelOps) {
            val px = IntArray(n)
            working.getPixels(px, 0, w, 0, 0, w, h)

            if (abs(config.structure) > 0.5f) {
                applyStructureInPlace(px, w, h, config.structure)
            }
            if (config.hdrScape > 0.5f) {
                applyHdrScapeInPlace(px, w, h, config.hdrScape)
            }
            if (config.glamourGlow > 0.5f) {
                applyGlamourGlowInPlace(px, w, h, config.glamourGlow)
            }
            if (config.drama > 0.5f) {
                applyDramaInPlace(px, w, h, config.drama)
            }
            val activePins = config.selectivePoints.filter { !it.isNeutral() }
            if (activePins.isNotEmpty()) {
                applySelectivePointsInPlace(px, w, h, activePins)
            }
            working.setPixels(px, 0, w, 0, 0, w, h)
        }

        if (config.lensBlur.isActive()) {
            applyLensBlurInPlace(working, config.lensBlur)
        }

        if (config.doubleExposure.enabled && doubleExposureOverlay != null && config.doubleExposure.opacity > 0.01f) {
            applyDoubleExposureInPlace(working, doubleExposureOverlay, config.doubleExposure)
        }

        if (config.expand.isActive()) {
            val expanded = applyExpand(working, config.expand)
            if (expanded !== working) {
                working.recycle()
                working = expanded
            }
        }

        if (config.frame.isActive()) {
            applyFrameInPlace(working, config.frame)
        }

        return working
    }

    /**
     * Multi-scale local micro-contrast detail enhancer/softener (Snapseed Structure).
     */
    fun applyStructureInPlace(pixels: IntArray, w: Int, h: Int, strength: Float) {
        val k = (strength / 100f).coerceIn(-1f, 1f) * 1.45f
        if (abs(k) < 0.01f) return
        val n = w * h
        val luma = FloatArray(n)
        for (i in 0 until n) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }
        val radius = max(2, min(14, (min(w, h) * 0.025f).roundToInt()))
        val blurred = separableBoxBlurFloat(luma, w, h, radius, passes = 2)
        for (i in 0 until n) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val detail = luma[i] - blurred[i]
            // Soft-clip extreme halo spikes
            val damped = detail / (1f + abs(detail) * 0.022f)
            val delta = damped * k
            val nr = (r + delta).roundToInt().coerceIn(0, 255)
            val ng = (g + delta).roundToInt().coerceIn(0, 255)
            val nb = (b + delta).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
    }

    /**
     * Multi-scale HDR Scape: lifts deep shadows, tames clipped highlights, adds crisp local punch.
     */
    fun applyHdrScapeInPlace(pixels: IntArray, w: Int, h: Int, strength: Float) {
        val s = (strength / 100f).coerceIn(0f, 1f)
        if (s < 0.01f) return
        val n = w * h
        val luma = FloatArray(n)
        for (i in 0 until n) {
            val c = pixels[i]
            luma[i] = (0.299f * ((c ushr 16) and 0xFF) + 0.587f * ((c ushr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
        }
        val fineR = max(2, min(10, (min(w, h) * 0.02f).roundToInt()))
        val coarseR = max(8, min(36, (min(w, h) * 0.09f).roundToInt()))
        val blurFine = separableBoxBlurFloat(luma, w, h, fineR, passes = 2)
        val blurCoarse = separableBoxBlurFloat(luma, w, h, coarseR, passes = 2)

        for (i in 0 until n) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val base = blurCoarse[i]
            val l = luma[i]
            // Pull shadows up, pull bright sky down using smooth coarse illumination map
            val shadowLift = (1f - base) * (1f - base) * 0.34f * s
            val highlightPull = base * base * 0.28f * s
            val microDetail = (l - blurFine[i]) * (0.95f * s)
            val toneGain = (1f + shadowLift - highlightPull + microDetail * 1.4f).coerceIn(0.45f, 1.9f)

            var nr = (r * toneGain).coerceIn(0f, 1f)
            var ng = (g * toneGain).coerceIn(0f, 1f)
            var nb = (b * toneGain).coerceIn(0f, 1f)
            // Subtle HDR vibrance lift
            val nl = 0.299f * nr + 0.587f * ng + 0.114f * nb
            val satBoost = 1f + 0.28f * s
            nr = (nl + (nr - nl) * satBoost).coerceIn(0f, 1f)
            ng = (nl + (ng - nl) * satBoost).coerceIn(0f, 1f)
            nb = (nl + (nb - nl) * satBoost).coerceIn(0f, 1f)
            pixels[i] = (a shl 24) or ((nr * 255f).roundToInt() shl 16) or ((ng * 255f).roundToInt() shl 8) or (nb * 255f).roundToInt()
        }
    }

    /**
     * Dreamy Glamour Glow: large highlight-weighted bloom blended softly with velvet contrast.
     */
    fun applyGlamourGlowInPlace(pixels: IntArray, w: Int, h: Int, strength: Float) {
        val s = (strength / 100f).coerceIn(0f, 1f)
        if (s < 0.01f) return
        val n = w * h
        val rF = FloatArray(n)
        val gF = FloatArray(n)
        val bF = FloatArray(n)
        for (i in 0 until n) {
            val c = pixels[i]
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            // Highlight bias so glow radiates primarily from lit surfaces
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            val mask = (lum * 0.72f + 0.28f)
            rF[i] = r * mask
            gF[i] = g * mask
            bF[i] = b * mask
        }
        val radius = max(5, min(28, (min(w, h) * 0.06f).roundToInt()))
        val br = separableBoxBlurFloat(rF, w, h, radius, passes = 2)
        val bg = separableBoxBlurFloat(gF, w, h, radius, passes = 2)
        val bb = separableBoxBlurFloat(bF, w, h, radius, passes = 2)

        val glowAlpha = 0.62f * s
        val warmSat = 1f + 0.16f * s
        for (i in 0 until n) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            // Screen blend with blurred highlight map
            val sr = 1f - (1f - r) * (1f - br[i].coerceIn(0f, 1f))
            val sg = 1f - (1f - g) * (1f - bg[i].coerceIn(0f, 1f))
            val sb = 1f - (1f - b) * (1f - bb[i].coerceIn(0f, 1f))
            var nr = r + (sr - r) * glowAlpha
            var ng = g + (sg - g) * glowAlpha
            var nb = b + (sb - b) * glowAlpha
            val nl = 0.299f * nr + 0.587f * ng + 0.114f * nb
            nr = (nl + (nr - nl) * warmSat).coerceIn(0f, 1f)
            ng = (nl + (ng - nl) * warmSat).coerceIn(0f, 1f)
            nb = (nl + (nb - nl) * warmSat).coerceIn(0f, 1f)
            pixels[i] = (a shl 24) or ((nr * 255f).roundToInt() shl 16) or ((ng * 255f).roundToInt() shl 8) or (nb * 255f).roundToInt()
        }
    }

    /**
     * Moody Snapseed Drama: dramatic local-contrast S-curve with restrained atmospheric saturation.
     */
    fun applyDramaInPlace(pixels: IntArray, w: Int, h: Int, strength: Float) {
        val s = (strength / 100f).coerceIn(0f, 1f)
        if (s < 0.01f) return
        val n = w * h
        val luma = FloatArray(n)
        for (i in 0 until n) {
            val c = pixels[i]
            luma[i] = (0.299f * ((c ushr 16) and 0xFF) + 0.587f * ((c ushr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
        }
        val radius = max(4, min(22, (min(w, h) * 0.045f).roundToInt()))
        val local = separableBoxBlurFloat(luma, w, h, radius, passes = 2)
        val desat = 1f - 0.36f * s
        for (i in 0 until n) {
            val c = pixels[i]
            val a = c ushr 24
            if (a == 0) continue
            var r = ((c ushr 16) and 0xFF) / 255f
            var g = ((c ushr 8) and 0xFF) / 255f
            var b = (c and 0xFF) / 255f
            val l = luma[i]
            // Deep local contrast push + moody darker midtones
            val detail = (l - local[i]) * (1.55f * s)
            val sCurve = ((l - 0.5f) * (1f + 0.42f * s) + 0.47f).coerceIn(0f, 1f)
            val targetL = (sCurve + detail).coerceIn(0f, 1f)
            val delta = targetL - l
            r = (r + delta).coerceIn(0f, 1f)
            g = (g + delta).coerceIn(0f, 1f)
            b = (b + delta).coerceIn(0f, 1f)
            val nl = 0.299f * r + 0.587f * g + 0.114f * b
            r = (nl + (r - nl) * desat).coerceIn(0f, 1f)
            g = (nl + (g - nl) * desat).coerceIn(0f, 1f)
            b = (nl + (b - nl) * desat).coerceIn(0f, 1f)
            pixels[i] = (a shl 24) or ((r * 255f).roundToInt() shl 16) or ((g * 255f).roundToInt() shl 8) or (b * 255f).roundToInt()
        }
    }

    /**
     * Edge-aware U-Point Selective adjustments matching Snapseed's Control Points:
     * combines smooth Gaussian spatial falloff with color-similarity weight sampled at the pin.
     */
    fun applySelectivePointsInPlace(
        pixels: IntArray,
        w: Int,
        h: Int,
        pins: List<SelectiveControlPoint>
    ) {
        if (pins.isEmpty()) return
        val n = w * h
        val hasAnyStruct = pins.any { abs(it.structure) > 0.5f }
        val detailMap: FloatArray? = if (hasAnyStruct) {
            val luma = FloatArray(n)
            for (i in 0 until n) {
                val c = pixels[i]
                luma[i] = 0.299f * ((c ushr 16) and 0xFF) + 0.587f * ((c ushr 8) and 0xFF) + 0.114f * (c and 0xFF)
            }
            val r = max(2, min(10, (min(w, h) * 0.022f).roundToInt()))
            val blur = separableBoxBlurFloat(luma, w, h, r, passes = 2)
            FloatArray(n) { i -> luma[i] - blur[i] }
        } else {
            null
        }

        val minDim = min(w, h).toFloat().coerceAtLeast(1f)
        for (pin in pins) {
            if (pin.isNeutral()) continue
            val cx = (pin.normX * (w - 1)).roundToInt().coerceIn(0, w - 1)
            val cy = (pin.normY * (h - 1)).roundToInt().coerceIn(0, h - 1)
            val samplePx = pixels[cy * w + cx]
            val sr = (samplePx ushr 16) and 0xFF
            val sg = (samplePx ushr 8) and 0xFF
            val sb = samplePx and 0xFF

            val radPx = (pin.radius * minDim).coerceAtLeast(8f)
            val invTwoRadSq = 1f / (2f * radPx * radPx)
            val x0 = max(0, (cx - radPx * 2.2f).roundToInt())
            val x1 = min(w - 1, (cx + radPx * 2.2f).roundToInt())
            val y0 = max(0, (cy - radPx * 2.2f).roundToInt())
            val y1 = min(h - 1, (cy + radPx * 2.2f).roundToInt())

            val bAdd = (pin.brightness / 100f) * 90f
            val cMul = 1f + (pin.contrast / 100f) * 0.72f
            val sMul = 1f + (pin.saturation / 100f) * 0.95f
            val stMul = (pin.structure / 100f) * 1.25f

            for (y in y0..y1) {
                val dy = (y - cy).toFloat()
                val row = y * w
                for (x in x0..x1) {
                    val idx = row + x
                    val c = pixels[idx]
                    val a = c ushr 24
                    if (a == 0) continue
                    val dx = (x - cx).toFloat()
                    val spatial = exp(-(dx * dx + dy * dy) * invTwoRadSq)
                    if (spatial < 0.015f) continue

                    val r = (c ushr 16) and 0xFF
                    val g = (c ushr 8) and 0xFF
                    val b = c and 0xFF
                    // Color similarity weight (prevents bleeding hard across sharp object edges)
                    val dr = (r - sr).toFloat()
                    val dg = (g - sg).toFloat()
                    val db = (b - sb).toFloat()
                    val colorSim = exp(-(dr * dr + dg * dg + db * db) / (2f * 92f * 92f))
                    val wt = (spatial * (0.35f + 0.65f * colorSim)).coerceIn(0f, 1f)

                    var nr = r + bAdd
                    var ng = g + bAdd
                    var nb = b + bAdd
                    if (abs(pin.contrast) > 0.5f) {
                        nr = (nr - 127.5f) * cMul + 127.5f
                        ng = (ng - 127.5f) * cMul + 127.5f
                        nb = (nb - 127.5f) * cMul + 127.5f
                    }
                    if (abs(pin.saturation) > 0.5f) {
                        val nl = 0.299f * nr + 0.587f * ng + 0.114f * nb
                        nr = nl + (nr - nl) * sMul
                        ng = nl + (ng - nl) * sMul
                        nb = nl + (nb - nl) * sMul
                    }
                    if (detailMap != null && abs(pin.structure) > 0.5f) {
                        val dd = detailMap[idx] * stMul
                        nr += dd
                        ng += dd
                        nb += dd
                    }
                    val fr = (r + (nr - r) * wt).roundToInt().coerceIn(0, 255)
                    val fg = (g + (ng - g) * wt).roundToInt().coerceIn(0, 255)
                    val fb = (b + (nb - b) * wt).roundToInt().coerceIn(0, 255)
                    pixels[idx] = (a shl 24) or (fr shl 16) or (fg shl 8) or fb
                }
            }
        }
    }

    /**
     * Radial Lens Blur or rotated Linear Tilt-Shift focus falloff with optional lens vignette.
     */
    fun applyLensBlurInPlace(bitmap: Bitmap, cfg: LensBlurConfig) {
        if (!cfg.isActive()) return
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val n = w * h
        val sharp = IntArray(n)
        bitmap.getPixels(sharp, 0, w, 0, 0, w, h)

        val blurRadius = max(2, ((cfg.blurStrength / 100f) * min(w, h) * 0.045f).roundToInt()).coerceAtMost(24)
        val rF = FloatArray(n)
        val gF = FloatArray(n)
        val bF = FloatArray(n)
        for (i in 0 until n) {
            val c = sharp[i]
            rF[i] = ((c ushr 16) and 0xFF).toFloat()
            gF[i] = ((c ushr 8) and 0xFF).toFloat()
            bF[i] = (c and 0xFF).toFloat()
        }
        val br = separableBoxBlurFloat(rF, w, h, blurRadius, passes = 3)
        val bg = separableBoxBlurFloat(gF, w, h, blurRadius, passes = 3)
        val bb = separableBoxBlurFloat(bF, w, h, blurRadius, passes = 3)

        val cx = cfg.centerX * w
        val cy = cfg.centerY * h
        val minDim = min(w, h).toFloat().coerceAtLeast(1f)
        val focusPx = cfg.focusRadius * minDim
        val transPx = (cfg.transitionWidth * minDim).coerceAtLeast(8f)
        val rad = Math.toRadians(cfg.angleDeg.toDouble())
        val nx = -sin(rad).toFloat()
        val ny = cos(rad).toFloat()
        val vig = (cfg.vignetteStrength / 100f) * 0.55f

        for (y in 0 until h) {
            val dy = y - cy
            val row = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val dist = when (cfg.shape) {
                    LensBlurShape.RADIAL -> hypot(dx, dy)
                    LensBlurShape.LINEAR -> abs(dx * nx + dy * ny)
                }
                val t = ((dist - focusPx) / transPx).coerceIn(0f, 1f)
                // Smoothstep falloff
                val blurMask = t * t * (3f - 2f * t)
                val idx = row + x
                val c = sharp[idx]
                val a = c ushr 24
                if (a == 0) continue
                val sr = (c ushr 16) and 0xFF
                val sg = (c ushr 8) and 0xFF
                val sb = c and 0xFF
                val vFactor = 1f - vig * blurMask * blurMask
                val fr = ((sr + (br[idx] - sr) * blurMask) * vFactor).roundToInt().coerceIn(0, 255)
                val fg = ((sg + (bg[idx] - sg) * blurMask) * vFactor).roundToInt().coerceIn(0, 255)
                val fb = ((sb + (bb[idx] - sb) * blurMask) * vFactor).roundToInt().coerceIn(0, 255)
                sharp[idx] = (a shl 24) or (fr shl 16) or (fg shl 8) or fb
            }
        }
        bitmap.setPixels(sharp, 0, w, 0, 0, w, h)
    }

    /**
     * Composites a secondary offline image onto [base] using real Double Exposure blend modes.
     */
    fun applyDoubleExposureInPlace(base: Bitmap, overlay: Bitmap, cfg: DoubleExposureConfig) {
        val w = base.width.coerceAtLeast(1)
        val h = base.height.coerceAtLeast(1)
        val scaled = if (overlay.width != w || overlay.height != h) {
            Bitmap.createScaledBitmap(overlay, w, h, true)
        } else {
            overlay
        }
        val n = w * h
        val dst = IntArray(n)
        val src = IntArray(n)
        base.getPixels(dst, 0, w, 0, 0, w, h)
        scaled.getPixels(src, 0, w, 0, 0, w, h)
        if (scaled !== overlay) scaled.recycle()

        val op = cfg.opacity.coerceIn(0f, 1f)
        for (i in 0 until n) {
            val bPx = dst[i]
            val ba = bPx ushr 24
            if (ba == 0) continue
            val sPx = src[i]
            val sa = (sPx ushr 24) / 255f
            val weight = op * sa
            if (weight <= 0.001f) continue

            val br = ((bPx ushr 16) and 0xFF) / 255f
            val bg = ((bPx ushr 8) and 0xFF) / 255f
            val bb = (bPx and 0xFF) / 255f
            val sr = ((sPx ushr 16) and 0xFF) / 255f
            val sg = ((sPx ushr 8) and 0xFF) / 255f
            val sb = (sPx and 0xFF) / 255f

            val mr = blendChannel(br, sr, cfg.blendMode)
            val mg = blendChannel(bg, sg, cfg.blendMode)
            val mb = blendChannel(bb, sb, cfg.blendMode)

            val fr = ((br + (mr - br) * weight) * 255f).roundToInt().coerceIn(0, 255)
            val fg = ((bg + (mg - bg) * weight) * 255f).roundToInt().coerceIn(0, 255)
            val fb = ((bb + (mb - bb) * weight) * 255f).roundToInt().coerceIn(0, 255)
            dst[i] = (ba shl 24) or (fr shl 16) or (fg shl 8) or fb
        }
        base.setPixels(dst, 0, w, 0, 0, w, h)
    }

    private fun blendChannel(b: Float, s: Float, mode: DoubleExposureBlend): Float = when (mode) {
        DoubleExposureBlend.SCREEN -> 1f - (1f - b) * (1f - s)
        DoubleExposureBlend.MULTIPLY -> b * s
        DoubleExposureBlend.OVERLAY -> if (b < 0.5f) 2f * b * s else 1f - 2f * (1f - b) * (1f - s)
        DoubleExposureBlend.LIGHTEN -> max(b, s)
        DoubleExposureBlend.DARKEN -> min(b, s)
        DoubleExposureBlend.ADD -> (b + s).coerceAtMost(1f)
    }

    /**
     * Offline Expand / Outpainting: extends canvas margins via seamless mirrored reflection,
     * clamped edge gradient, or solid gallery matte.
     */
    fun applyExpand(source: Bitmap, cfg: ExpandConfig): Bitmap {
        if (!cfg.isActive()) return source
        val sw = source.width.coerceAtLeast(1)
        val sh = source.height.coerceAtLeast(1)
        val padL = (sw * cfg.leftRatio).roundToInt()
        val padR = (sw * cfg.rightRatio).roundToInt()
        val padT = (sh * cfg.topRatio).roundToInt()
        val padB = (sh * cfg.bottomRatio).roundToInt()
        val dw = (sw + padL + padR).coerceAtMost(4096)
        val dh = (sh + padT + padB).coerceAtMost(4096)
        if (dw == sw && dh == sh) return source

        val out = Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888)
        when (cfg.fillMode) {
            ExpandFillMode.SOLID_MATTE -> {
                val canvas = Canvas(out)
                canvas.drawColor(cfg.matteColorArgb)
                canvas.drawBitmap(source, padL.toFloat(), padT.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG))
            }
            ExpandFillMode.MIRROR, ExpandFillMode.EDGE_CLAMP -> {
                val srcPx = IntArray(sw * sh)
                source.getPixels(srcPx, 0, sw, 0, 0, sw, sh)
                val dstPx = IntArray(dw * dh)
                for (y in 0 until dh) {
                    val syRaw = y - padT
                    val sy = mapOutpaintCoord(syRaw, sh, cfg.fillMode == ExpandFillMode.MIRROR)
                    val sRow = sy * sw
                    val dRow = y * dw
                    val outsideY = syRaw < 0 || syRaw >= sh
                    for (x in 0 until dw) {
                        val sxRaw = x - padL
                        val sx = mapOutpaintCoord(sxRaw, sw, cfg.fillMode == ExpandFillMode.MIRROR)
                        val px = srcPx[sRow + sx]
                        // Very subtle edge feathering so mirrored seam blends naturally
                        if (cfg.fillMode == ExpandFillMode.MIRROR && (outsideY || sxRaw < 0 || sxRaw >= sw)) {
                            val dOut = max(
                                max(if (sxRaw < 0) -sxRaw else 0, if (sxRaw >= sw) sxRaw - sw + 1 else 0),
                                max(if (syRaw < 0) -syRaw else 0, if (syRaw >= sh) syRaw - sh + 1 else 0)
                            )
                            val soft = (1f - (dOut / max(1f, min(sw, sh) * 0.65f)) * 0.14f).coerceIn(0.84f, 1f)
                            val a = px ushr 24
                            val r = (((px ushr 16) and 0xFF) * soft).roundToInt()
                            val g = (((px ushr 8) and 0xFF) * soft).roundToInt()
                            val b = ((px and 0xFF) * soft).roundToInt()
                            dstPx[dRow + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                        } else {
                            dstPx[dRow + x] = px
                        }
                    }
                }
                out.setPixels(dstPx, 0, dw, 0, 0, dw, dh)
            }
        }
        return out
    }

    private fun mapOutpaintCoord(raw: Int, len: Int, mirror: Boolean): Int {
        if (len <= 1) return 0
        if (raw in 0 until len) return raw
        if (!mirror) return raw.coerceIn(0, len - 1)
        val period = (len - 1) * 2
        val m = ((raw % period) + period) % period
        return if (m < len) m else period - m
    }

    /**
     * Draws Snapseed-grade photo frames directly onto [bitmap]:
     * Classic White, Polaroid (with optional caption), Film Border (with sprocket holes),
     * Dark Gallery (double museum mat), Rounded Matte, and organic Grunge Edge.
     */
    fun applyFrameInPlace(bitmap: Bitmap, cfg: SnapseedFrameConfig) {
        if (!cfg.isActive()) return
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val minDim = min(w, h)
        val border = (minDim * cfg.thickness).coerceAtLeast(4f)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        when (cfg.style) {
            SnapseedFrameStyle.NONE -> return

            SnapseedFrameStyle.CLASSIC_WHITE -> {
                paint.style = Paint.Style.STROKE
                paint.color = cfg.colorArgb
                paint.strokeWidth = border * 2f
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.color = Color.argb(40, 0, 0, 0)
                paint.strokeWidth = max(1f, border * 0.08f)
                canvas.drawRect(border, border, w - border, h - border, paint)
            }

            SnapseedFrameStyle.POLAROID -> {
                val side = border * 0.9f
                val bottom = border * 2.85f
                paint.style = Paint.Style.FILL
                paint.color = cfg.colorArgb
                // Top, Left, Right, Bottom matte
                canvas.drawRect(0f, 0f, w, side, paint)
                canvas.drawRect(0f, 0f, side, h, paint)
                canvas.drawRect(w - side, 0f, w, h, paint)
                canvas.drawRect(0f, h - bottom, w, h, paint)
                // Inner photo shadow hairline
                paint.style = Paint.Style.STROKE
                paint.color = Color.argb(48, 0, 0, 0)
                paint.strokeWidth = max(1.2f, minDim * 0.004f)
                canvas.drawRect(side, side, w - side, h - bottom, paint)
                // Caption text centered in Polaroid chin
                if (cfg.caption.isNotBlank()) {
                    paint.style = Paint.Style.FILL
                    paint.color = if (luminanceOf(cfg.colorArgb) > 0.5f) Color.rgb(42, 42, 46) else Color.rgb(236, 236, 240)
                    paint.textAlign = Paint.Align.CENTER
                    paint.typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                    paint.textSize = (bottom * 0.34f).coerceIn(12f, 64f)
                    val baseline = h - bottom * 0.36f
                    canvas.drawText(cfg.caption, w * 0.5f, baseline, paint)
                }
            }

            SnapseedFrameStyle.FILM_BORDER -> {
                val bar = border * 1.45f
                paint.style = Paint.Style.FILL
                paint.color = Color.rgb(18, 18, 22)
                canvas.drawRect(0f, 0f, bar, h, paint)
                canvas.drawRect(w - bar, 0f, w, h, paint)
                canvas.drawRect(0f, 0f, w, border * 0.45f, paint)
                canvas.drawRect(0f, h - border * 0.45f, w, h, paint)
                // Sprocket holes along both vertical edges
                paint.color = Color.rgb(238, 236, 228)
                val holeW = bar * 0.46f
                val holeH = holeW * 1.35f
                val pitch = holeH * 1.85f
                val r = holeW * 0.22f
                var y = pitch * 0.45f
                while (y + holeH < h) {
                    canvas.drawRoundRect(RectF((bar - holeW) * 0.5f, y, (bar + holeW) * 0.5f, y + holeH), r, r, paint)
                    canvas.drawRoundRect(RectF(w - (bar + holeW) * 0.5f, y, w - (bar - holeW) * 0.5f, y + holeH), r, r, paint)
                    y += pitch
                }
            }

            SnapseedFrameStyle.DARK_GALLERY -> {
                paint.style = Paint.Style.STROKE
                paint.color = Color.rgb(20, 22, 26)
                paint.strokeWidth = border * 2f
                canvas.drawRect(0f, 0f, w, h, paint)
                // Crisp double gallery pinstripe
                paint.color = Color.argb(180, 222, 212, 188)
                paint.strokeWidth = max(1.4f, border * 0.08f)
                val inset1 = border * 1.04f
                val inset2 = border * 1.24f
                canvas.drawRect(inset1, inset1, w - inset1, h - inset1, paint)
                paint.strokeWidth = max(0.8f, border * 0.04f)
                canvas.drawRect(inset2, inset2, w - inset2, h - inset2, paint)
            }

            SnapseedFrameStyle.ROUNDED_MATTE -> {
                val inner = RectF(border, border, w - border, h - border)
                val cr = border * 1.35f
                val path = Path().apply {
                    fillType = Path.FillType.EVEN_ODD
                    addRect(0f, 0f, w, h, Path.Direction.CW)
                    addRoundRect(inner, cr, cr, Path.Direction.CW)
                }
                paint.style = Paint.Style.FILL
                paint.color = cfg.colorArgb
                canvas.drawPath(path, paint)
            }

            SnapseedFrameStyle.GRUNGE_EDGE -> {
                val inner = Path()
                val steps = 34
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val jitter = deterministicEdgeJitter(i, 11) * border * 0.42f
                    val px = border + (w - 2f * border) * t
                    val py = border + jitter
                    if (i == 0) inner.moveTo(px, py) else inner.lineTo(px, py)
                }
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val jitter = deterministicEdgeJitter(i, 29) * border * 0.42f
                    inner.lineTo(w - border + jitter, border + (h - 2f * border) * t)
                }
                for (i in 0..steps) {
                    val t = 1f - i.toFloat() / steps
                    val jitter = deterministicEdgeJitter(i, 47) * border * 0.42f
                    inner.lineTo(border + (w - 2f * border) * t, h - border + jitter)
                }
                for (i in 0..steps) {
                    val t = 1f - i.toFloat() / steps
                    val jitter = deterministicEdgeJitter(i, 61) * border * 0.42f
                    inner.lineTo(border + jitter, border + (h - 2f * border) * t)
                }
                inner.close()
                val outer = Path().apply {
                    fillType = Path.FillType.EVEN_ODD
                    addRect(0f, 0f, w, h, Path.Direction.CW)
                    addPath(inner)
                }
                paint.style = Paint.Style.FILL
                paint.color = cfg.colorArgb
                canvas.drawPath(outer, paint)
            }
        }
    }

    private fun deterministicEdgeJitter(i: Int, seed: Int): Float {
        var h = i * 374761393 + seed * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0xFFFF) / 32768f) - 1f
    }

    private fun luminanceOf(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return 0.299f * r + 0.587f * g + 0.114f * b
    }

    /**
     * Fast O(W*H) separable sliding-window box blur repeated [passes] times to closely approximate
     * a true Gaussian kernel without any radius-dependent inner loop cost.
     */
    internal fun separableBoxBlurFloat(
        src: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        passes: Int
    ): FloatArray {
        val r = radius.coerceIn(1, 64)
        var cur = src.copyOf()
        val tmp = FloatArray(w * h)
        val invWin = 1f / (2 * r + 1)

        repeat(passes.coerceIn(1, 3)) {
            // Horizontal sliding sum
            for (y in 0 until h) {
                val row = y * w
                var sum = cur[row] * (r + 1)
                for (i in 1..r) sum += cur[row + min(i, w - 1)]
                for (x in 0 until w) {
                    tmp[row + x] = sum * invWin
                    val addIdx = row + min(x + r + 1, w - 1)
                    val subIdx = row + max(x - r, 0)
                    sum += cur[addIdx] - cur[subIdx]
                }
            }
            // Vertical sliding sum
            for (x in 0 until w) {
                var sum = tmp[x] * (r + 1)
                for (i in 1..r) sum += tmp[min(i, h - 1) * w + x]
                for (y in 0 until h) {
                    cur[y * w + x] = sum * invWin
                    val addIdx = min(y + r + 1, h - 1) * w + x
                    val subIdx = max(y - r, 0) * w + x
                    sum += tmp[addIdx] - tmp[subIdx]
                }
            }
        }
        return cur
    }
}
