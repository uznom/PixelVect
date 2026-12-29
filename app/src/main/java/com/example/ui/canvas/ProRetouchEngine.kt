package com.example.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import com.example.data.model.LiquifyMode
import com.example.data.model.RetouchToneRange
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin offline Photoshop-grade raster retouching & smart selection engine:
 *  - Clone Stamp & Healing Brush (soft-feathered copy + luminance-matched healing)
 *  - Liquify Mesh Warp (Push, Twirl CW, Twirl CCW, Bloat, Pinch with bilinear resampling)
 *  - Magic Wand Flood-Fill Selection + Magic Erase / Extract / Invert / Fill
 */
object ProRetouchEngine {

    /**
     * Applies a Clone Stamp or Healing Brush dab/stroke on a mutable copy of [source].
     * All coordinates are in bitmap pixel space.
     */
    fun applyCloneStampStroke(
        source: Bitmap,
        dstPoints: List<Pair<Float, Float>>,
        srcOffsetX: Float,
        srcOffsetY: Float,
        brushRadiusPx: Float,
        hardness: Float,
        healBlend: Boolean
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        if (dstPoints.isEmpty()) return out

        // Zero-copy native path via libjnigraphics (avoids full-frame IntArray copies)
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap) {
            val ptsXy = FloatArray(dstPoints.size * 2)
            for (i in dstPoints.indices) {
                ptsXy[i * 2] = dstPoints[i].first
                ptsXy[i * 2 + 1] = dstPoints[i].second
            }
            if (com.example.nativecore.NativePixelVectBridge.tryApplyCloneStampBitmap(
                    out, ptsXy, srcOffsetX, srcOffsetY, brushRadiusPx, hardness, healBlend
                )
            ) {
                return out
            }
        }

        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val dstPixels = srcPixels.copyOf()

        val r = brushRadiusPx.coerceAtLeast(2f)
        val rInt = r.toInt() + 1
        val hardStart = hardness.coerceIn(0.05f, 0.98f)

        // Interpolate densely along stroke path so rapid drags never leave gaps
        val densePts = mutableListOf<Pair<Float, Float>>()
        val step = (r * 0.25f).coerceAtLeast(1.5f)
        for (i in dstPoints.indices) {
            if (i == 0) {
                densePts.add(dstPoints[0])
            } else {
                val (x0, y0) = dstPoints[i - 1]
                val (x1, y1) = dstPoints[i]
                val dist = hypot(x1 - x0, y1 - y0)
                val steps = (dist / step).toInt().coerceAtLeast(1)
                for (s in 1..steps) {
                    val t = s.toFloat() / steps
                    densePts.add(Pair(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t))
                }
            }
        }

        for ((cx, cy) in densePts) {
            val minX = (cx - rInt).toInt().coerceIn(0, w - 1)
            val maxX = (cx + rInt).toInt().coerceIn(0, w - 1)
            val minY = (cy - rInt).toInt().coerceIn(0, h - 1)
            val maxY = (cy + rInt).toInt().coerceIn(0, h - 1)

            // For healing mode, compute local mean luminance shift between source and target ring
            var healShiftR = 0f
            var healShiftG = 0f
            var healShiftB = 0f
            if (healBlend) {
                var sumDr = 0f; var sumDg = 0f; var sumDb = 0f; var cnt = 0
                val ringStep = (rInt / 4).coerceAtLeast(1)
                var ry = minY
                while (ry <= maxY) {
                    var rx = minX
                    while (rx <= maxX) {
                        val distNorm = hypot(rx - cx, ry - cy) / r
                        if (distNorm in 0.65f..1.0f) {
                            val sx = (rx + srcOffsetX).toInt().coerceIn(0, w - 1)
                            val sy = (ry + srcOffsetY).toInt().coerceIn(0, h - 1)
                            val sp = srcPixels[sy * w + sx]
                            val dp = dstPixels[ry * w + rx]
                            sumDr += ((dp ushr 16) and 0xFF) - ((sp ushr 16) and 0xFF)
                            sumDg += ((dp ushr 8) and 0xFF) - ((sp ushr 8) and 0xFF)
                            sumDb += (dp and 0xFF) - (sp and 0xFF)
                            cnt++
                        }
                        rx += ringStep
                    }
                    ry += ringStep
                }
                if (cnt > 0) {
                    healShiftR = (sumDr / cnt) * 0.72f
                    healShiftG = (sumDg / cnt) * 0.72f
                    healShiftB = (sumDb / cnt) * 0.72f
                }
            }

            for (y in minY..maxY) {
                val dy = y - cy
                for (x in minX..maxX) {
                    val distNorm = hypot(x - cx, dy) / r
                    if (distNorm >= 1f) continue
                    val sx = (x + srcOffsetX).toInt()
                    val sy = (y + srcOffsetY).toInt()
                    if (sx !in 0 until w || sy !in 0 until h) continue

                    val alpha = if (distNorm <= hardStart) 1f
                    else {
                        val t = ((distNorm - hardStart) / (1f - hardStart)).coerceIn(0f, 1f)
                        val s = 1f - t
                        s * s * (3f - 2f * s)
                    }
                    val sp = srcPixels[sy * w + sx]
                    val dp = dstPixels[y * w + x]
                    val sa = sp ushr 24
                    val da = dp ushr 24
                    val sr = (((sp ushr 16) and 0xFF) + healShiftR).coerceIn(0f, 255f)
                    val sg = (((sp ushr 8) and 0xFF) + healShiftG).coerceIn(0f, 255f)
                    val sb = ((sp and 0xFF) + healShiftB).coerceIn(0f, 255f)

                    val dr = ((dp ushr 16) and 0xFF).toFloat()
                    val dg = ((dp ushr 8) and 0xFF).toFloat()
                    val db = (dp and 0xFF).toFloat()

                    val nr = (dr + (sr - dr) * alpha).toInt().coerceIn(0, 255)
                    val ng = (dg + (sg - dg) * alpha).toInt().coerceIn(0, 255)
                    val nb = (db + (sb - db) * alpha).toInt().coerceIn(0, 255)
                    val na = (da + (sa - da) * alpha).toInt().coerceIn(0, 255)
                    dstPixels[y * w + x] = (na shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }

        out.setPixels(dstPixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Applies a Photoshop Liquify warp stroke (Push, Twirl CW/CCW, Bloat, Pinch)
     * using inverse bilinear resampling on [source].
     */
    fun applyLiquifyStroke(
        source: Bitmap,
        strokePoints: List<Pair<Float, Float>>,
        mode: LiquifyMode,
        brushRadiusPx: Float,
        strength: Float
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        if (strokePoints.isEmpty()) return source.copy(Bitmap.Config.ARGB_8888, true)

        // Zero-copy native path via libjnigraphics + dirty-bbox parallel Rayon warp
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap) {
            val outNative = source.copy(Bitmap.Config.ARGB_8888, true)
            val ptsXy = FloatArray(strokePoints.size * 2)
            for (i in strokePoints.indices) {
                ptsXy[i * 2] = strokePoints[i].first
                ptsXy[i * 2 + 1] = strokePoints[i].second
            }
            val modeOrd = when (mode) {
                LiquifyMode.PUSH -> 0
                LiquifyMode.TWIRL_CW -> 1
                LiquifyMode.TWIRL_CCW -> 2
                LiquifyMode.BLOAT -> 3
                LiquifyMode.PINCH -> 4
            }
            if (com.example.nativecore.NativePixelVectBridge.tryApplyLiquifyBitmap(
                    outNative, ptsXy, modeOrd, brushRadiusPx, strength
                )
            ) {
                return outNative
            }
            outNative.recycle()
        }

        val cur = IntArray(w * h)
        source.getPixels(cur, 0, w, 0, 0, w, h)
        val tmp = cur.copyOf()

        val r = brushRadiusPx.coerceAtLeast(4f)
        val rInt = r.toInt() + 1
        val str = strength.coerceIn(0.05f, 1f)

        val steps = if (strokePoints.size == 1) {
            listOf(Triple(strokePoints[0].first, strokePoints[0].second, Pair(0f, 0f)))
        } else {
            val outSteps = mutableListOf<Triple<Float, Float, Pair<Float, Float>>>()
            for (i in 1 until strokePoints.size) {
                val (x0, y0) = strokePoints[i - 1]
                val (x1, y1) = strokePoints[i]
                val dx = x1 - x0
                val dy = y1 - y0
                val dist = hypot(dx, dy)
                val n = (dist / (r * 0.2f).coerceAtLeast(2f)).toInt().coerceAtLeast(1)
                val stepDx = dx / n
                val stepDy = dy / n
                for (s in 1..n) {
                    val t = s.toFloat() / n
                    outSteps.add(Triple(x0 + dx * t, y0 + dy * t, Pair(stepDx, stepDy)))
                }
            }
            outSteps
        }

        for ((cx, cy, delta) in steps) {
            val minX = (cx - rInt).toInt().coerceIn(0, w - 1)
            val maxX = (cx + rInt).toInt().coerceIn(0, w - 1)
            val minY = (cy - rInt).toInt().coerceIn(0, h - 1)
            val maxY = (cy + rInt).toInt().coerceIn(0, h - 1)

            for (y in minY..maxY) {
                val dy = y - cy
                for (x in minX..maxX) {
                    val dx = x - cx
                    val dist = hypot(dx, dy)
                    if (dist >= r) continue
                    val norm = dist / r
                    val falloff = (1f - norm * norm) * (1f - norm * norm)

                    val (sx, sy) = when (mode) {
                        LiquifyMode.PUSH -> {
                            val pull = falloff * (0.45f + str * 0.85f)
                            Pair(x - delta.first * pull, y - delta.second * pull)
                        }
                        LiquifyMode.TWIRL_CW, LiquifyMode.TWIRL_CCW -> {
                            val sign = if (mode == LiquifyMode.TWIRL_CW) -1f else 1f
                            val angle = sign * falloff * str * 0.42f
                            val cosA = cos(angle)
                            val sinA = sin(angle)
                            Pair(cx + dx * cosA - dy * sinA, cy + dx * sinA + dy * cosA)
                        }
                        LiquifyMode.BLOAT -> {
                            // Inverse map shrinks sampling radius so center expands outward
                            val factor = 1f - falloff * str * 0.28f
                            Pair(cx + dx * factor, cy + dy * factor)
                        }
                        LiquifyMode.PINCH -> {
                            // Inverse map expands sampling radius so center pinches inward
                            val factor = 1f + falloff * str * 0.32f
                            Pair(cx + dx * factor, cy + dy * factor)
                        }
                    }
                    tmp[y * w + x] = sampleBilinear(cur, w, h, sx, sy)
                }
            }
            // Copy patched region back to cur for next dab
            for (y in minY..maxY) {
                val rowOff = y * w
                System.arraycopy(tmp, rowOff + minX, cur, rowOff + minX, maxX - minX + 1)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(cur, 0, w, 0, 0, w, h)
        return out
    }

    private fun sampleBilinear(pixels: IntArray, w: Int, h: Int, fx: Float, fy: Float): Int {
        val x = fx.coerceIn(0f, (w - 1).toFloat())
        val y = fy.coerceIn(0f, (h - 1).toFloat())
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = (x0 + 1).coerceAtMost(w - 1)
        val y1 = (y0 + 1).coerceAtMost(h - 1)
        val tx = x - x0
        val ty = y - y0

        val c00 = pixels[y0 * w + x0]
        val c10 = pixels[y0 * w + x1]
        val c01 = pixels[y1 * w + x0]
        val c11 = pixels[y1 * w + x1]

        fun lerpCh(shift: Int): Int {
            val v00 = (c00 ushr shift) and 0xFF
            val v10 = (c10 ushr shift) and 0xFF
            val v01 = (c01 ushr shift) and 0xFF
            val v11 = (c11 ushr shift) and 0xFF
            val top = v00 + (v10 - v00) * tx
            val bot = v01 + (v11 - v01) * tx
            return (top + (bot - top) * ty).toInt().coerceIn(0, 255)
        }
        return (lerpCh(24) shl 24) or (lerpCh(16) shl 16) or (lerpCh(8) shl 8) or lerpCh(0)
    }

    data class MagicWandResult(
        val width: Int,
        val height: Int,
        val mask: BooleanArray,
        val selectedCount: Int,
        /** Normalized (0..1, 0..1) perimeter points for marching-ants visualization */
        val contourNormalized: List<Pair<Float, Float>>
    )

    /**
     * Computes a Photoshop Magic Wand selection mask (contiguous BFS flood-fill or global match)
     * starting at pixel ([seedX], [seedY]) within Euclidean RGB+Alpha [tolerance] (0..100).
     */
    fun computeMagicWandMask(
        source: Bitmap,
        seedX: Int,
        seedY: Int,
        tolerance: Float,
        contiguous: Boolean
    ): MagicWandResult {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val sx = seedX.coerceIn(0, w - 1)
        val sy = seedY.coerceIn(0, h - 1)
        val n = w * h
        val pixels = StudioMemoryPool.obtainIntArray(n)
        try {
            source.getPixels(pixels, 0, w, 0, 0, w, h)

            if (com.example.nativecore.NativePixelVectBridge.isNativeAvailable) {
                val maskBytes = StudioMemoryPool.obtainByteArray(n)
                try {
                    val nativeCount = com.example.nativecore.NativePixelVectBridge.tryMagicWandMask(
                        pixels, w, h, sx, sy, tolerance, contiguous, maskBytes
                    )
                    if (nativeCount >= 0) {
                        val mask = BooleanArray(n) { maskBytes[it].toInt() != 0 }
                        val contours = extractContourPoints(mask, w, h)
                        return MagicWandResult(w, h, mask, nativeCount, contours)
                    }
                } finally {
                    StudioMemoryPool.recycleByteArray(maskBytes)
                }
            }

            val seedColor = pixels[sy * w + sx]
        val sA = seedColor ushr 24
        val sR = (seedColor ushr 16) and 0xFF
        val sG = (seedColor ushr 8) and 0xFF
        val sB = seedColor and 0xFF

        val maxDist = (tolerance.coerceIn(0f, 100f) / 100f) * 442f
        val maxDistSq = maxDist * maxDist

        fun matches(px: Int): Boolean {
            val dr = ((px ushr 16) and 0xFF) - sR
            val dg = ((px ushr 8) and 0xFF) - sG
            val db = (px and 0xFF) - sB
            val da = (px ushr 24) - sA
            return (dr * dr + dg * dg + db * db + da * da * 0.5f) <= maxDistSq
        }

        val mask = BooleanArray(w * h)
        var count = 0

        if (!contiguous) {
            for (i in pixels.indices) {
                if (matches(pixels[i])) {
                    mask[i] = true
                    count++
                }
            }
        } else {
            val queue = IntArray(w * h)
            var head = 0
            var tail = 0
            val startIdx = sy * w + sx
            mask[startIdx] = true
            queue[tail++] = startIdx
            count = 1

            while (head < tail) {
                val idx = queue[head++]
                val x = idx % w
                val y = idx / w
                if (x > 0) {
                    val n = idx - 1
                    if (!mask[n] && matches(pixels[n])) { mask[n] = true; queue[tail++] = n; count++ }
                }
                if (x + 1 < w) {
                    val n = idx + 1
                    if (!mask[n] && matches(pixels[n])) { mask[n] = true; queue[tail++] = n; count++ }
                }
                if (y > 0) {
                    val n = idx - w
                    if (!mask[n] && matches(pixels[n])) { mask[n] = true; queue[tail++] = n; count++ }
                }
                if (y + 1 < h) {
                    val n = idx + w
                    if (!mask[n] && matches(pixels[n])) { mask[n] = true; queue[tail++] = n; count++ }
                }
            }
        }

        // Extract subsampled normalized perimeter pixels for crisp canvas marching-ants preview
        val contours = extractContourPoints(mask, w, h)
        return MagicWandResult(w, h, mask, count, contours)
        } finally {
            StudioMemoryPool.recycleIntArray(pixels)
        }
    }

    fun extractContourPoints(mask: BooleanArray, w: Int, h: Int, maxPts: Int = 900): List<Pair<Float, Float>> {
        val raw = mutableListOf<Pair<Float, Float>>()
        val step = ((w * h) / 48_000).coerceAtLeast(1)
        val stride = sqrt(step.toDouble()).toInt().coerceAtLeast(1)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val idx = y * w + x
                if (mask[idx]) {
                    val isEdge = x == 0 || y == 0 || x >= w - 1 || y >= h - 1 ||
                        !mask[idx - 1] || !mask[idx + 1] || !mask[idx - w] || !mask[idx + w]
                    if (isEdge) {
                        raw.add(Pair(x.toFloat() / w, y.toFloat() / h))
                    }
                }
                x += stride
            }
            y += stride
        }
        if (raw.size <= maxPts) return raw
        val pickEvery = (raw.size.toFloat() / maxPts).coerceAtLeast(1f)
        val sampled = mutableListOf<Pair<Float, Float>>()
        var acc = 0f
        while (acc < raw.size) {
            sampled.add(raw[acc.toInt()])
            acc += pickEvery
        }
        return sampled
    }

    enum class MagicWandAction { ERASE, EXTRACT, FILL }

    /**
     * Executes Magic Erase, Extract (Keep Selection Only), or Fill on [source] using [mask].
     */
    fun applyMagicWandAction(
        source: Bitmap,
        mask: BooleanArray,
        maskWidth: Int,
        maskHeight: Int,
        action: MagicWandAction,
        featherPx: Float = 0f,
        fillColor: Int = 0xFF263CD9.toInt()
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        // Build float alpha mask (0..1) at bitmap resolution
        val selAlpha = FloatArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val mx = ((x.toFloat() / w) * maskWidth).toInt().coerceIn(0, maskWidth - 1)
            val my = ((y.toFloat() / h) * maskHeight).toInt().coerceIn(0, maskHeight - 1)
            if (mask[my * maskWidth + mx]) 1f else 0f
        }

        // Optional simple box feather on selection mask
        val fRad = featherPx.toInt().coerceIn(0, 6)
        val feathered = if (fRad > 0) {
            val tmp = FloatArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var sum = 0f; var cnt = 0
                    for (kx in -fRad..fRad) {
                        val sx = (x + kx).coerceIn(0, w - 1)
                        sum += selAlpha[y * w + sx]; cnt++
                    }
                    tmp[y * w + x] = sum / cnt
                }
            }
            val outM = FloatArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var sum = 0f; var cnt = 0
                    for (ky in -fRad..fRad) {
                        val sy = (y + ky).coerceIn(0, h - 1)
                        sum += tmp[sy * w + x]; cnt++
                    }
                    outM[y * w + x] = sum / cnt
                }
            }
            outM
        } else selAlpha

        val fA = (fillColor ushr 24) and 0xFF
        val fR = (fillColor ushr 16) and 0xFF
        val fG = (fillColor ushr 8) and 0xFF
        val fB = fillColor and 0xFF

        for (i in pixels.indices) {
            val p = pixels[i]
            val m = feathered[i]
            val a = p ushr 24
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            pixels[i] = when (action) {
                MagicWandAction.ERASE -> {
                    val na = (a * (1f - m)).toInt().coerceIn(0, 255)
                    (na shl 24) or (r shl 16) or (g shl 8) or b
                }
                MagicWandAction.EXTRACT -> {
                    val na = (a * m).toInt().coerceIn(0, 255)
                    (na shl 24) or (r shl 16) or (g shl 8) or b
                }
                MagicWandAction.FILL -> {
                    if (m <= 0.01f) p else {
                        val blend = m * (fA / 255f)
                        val nr = (r + (fR - r) * blend).toInt().coerceIn(0, 255)
                        val ng = (g + (fG - g) * blend).toInt().coerceIn(0, 255)
                        val nb = (b + (fB - b) * blend).toInt().coerceIn(0, 255)
                        val na = maxOf(a, (fA * m).toInt()).coerceIn(0, 255)
                        (na shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Photoshop Dodge (lighten) or Burn (darken) tonal brush stroke with
     * Shadows / Midtones / Highlights luminance weighting.
     */
    fun applyDodgeBurnStroke(
        source: Bitmap,
        strokePoints: List<Pair<Float, Float>>,
        isBurn: Boolean,
        range: RetouchToneRange,
        brushRadiusPx: Float,
        exposure: Float
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        if (strokePoints.isEmpty()) return out

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        applyDodgeBurnPixels(pixels, w, h, strokePoints, isBurn, range, brushRadiusPx, exposure)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyDodgeBurnPixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        strokePoints: List<Pair<Float, Float>>,
        isBurn: Boolean,
        range: RetouchToneRange,
        brushRadiusPx: Float,
        exposure: Float
    ) {
        val r = brushRadiusPx.coerceAtLeast(3f)
        val rInt = r.toInt() + 1
        val exp = exposure.coerceIn(0.05f, 1f)
        val densePts = interpolateStroke(strokePoints, (r * 0.3f).coerceAtLeast(2f))
        // Track max dab mask per pixel so overlapping dabs within one stroke stay smooth
        val accum = FloatArray(w * h)
        for ((cx, cy) in densePts) {
            val minX = (cx - rInt).toInt().coerceIn(0, w - 1)
            val maxX = (cx + rInt).toInt().coerceIn(0, w - 1)
            val minY = (cy - rInt).toInt().coerceIn(0, h - 1)
            val maxY = (cy + rInt).toInt().coerceIn(0, h - 1)
            for (y in minY..maxY) {
                val dy = y - cy
                val row = y * w
                for (x in minX..maxX) {
                    val norm = hypot(x - cx, dy) / r
                    if (norm >= 1f) continue
                    val falloff = (1f - norm * norm).let { it * it }
                    val idx = row + x
                    if (falloff > accum[idx]) accum[idx] = falloff
                }
            }
        }
        val sign = if (isBurn) -1f else 1f
        for (i in pixels.indices) {
            val mask = accum[i]
            if (mask <= 0.002f) continue
            val p = pixels[i]
            val a = p ushr 24
            if (a == 0) continue
            val pr = ((p ushr 16) and 0xFF) / 255f
            val pg = ((p ushr 8) and 0xFF) / 255f
            val pb = (p and 0xFF) / 255f
            val lum = 0.299f * pr + 0.587f * pg + 0.114f * pb
            val rangeWeight = when (range) {
                RetouchToneRange.SHADOWS -> (1f - lum).coerceIn(0f, 1f).let { it * it }
                RetouchToneRange.HIGHLIGHTS -> lum.coerceIn(0f, 1f).let { it * it }
                RetouchToneRange.MIDTONES -> (1f - abs(lum - 0.5f) * 2f).coerceIn(0.15f, 1f)
            }
            val delta = sign * mask * exp * (0.28f + 0.55f * rangeWeight)
            val nr = ((pr + delta * (if (isBurn) pr + 0.12f else (1f - pr) + 0.12f)) * 255f).toInt().coerceIn(0, 255)
            val ng = ((pg + delta * (if (isBurn) pg + 0.12f else (1f - pg) + 0.12f)) * 255f).toInt().coerceIn(0, 255)
            val nb = ((pb + delta * (if (isBurn) pb + 0.12f else (1f - pb) + 0.12f)) * 255f).toInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
    }

    /**
     * Photoshop Smudge Brush: carries pigment softly along the stroke direction using
     * a circular brush pickup buffer blended at [strength].
     */
    fun applySmudgeStroke(
        source: Bitmap,
        strokePoints: List<Pair<Float, Float>>,
        brushRadiusPx: Float,
        strength: Float
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        if (strokePoints.size < 2) return out

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        applySmudgePixels(pixels, w, h, strokePoints, brushRadiusPx, strength)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun applySmudgePixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        strokePoints: List<Pair<Float, Float>>,
        brushRadiusPx: Float,
        strength: Float
    ) {
        if (strokePoints.size < 2) return
        val r = brushRadiusPx.coerceAtLeast(3f)
        val rInt = r.toInt().coerceAtLeast(2)
        val diam = rInt * 2 + 1
        val str = strength.coerceIn(0.1f, 0.92f)
        val densePts = interpolateStroke(strokePoints, (r * 0.22f).coerceAtLeast(1.5f))
        if (densePts.size < 2) return

        val carryA = FloatArray(diam * diam)
        val carryR = FloatArray(diam * diam)
        val carryG = FloatArray(diam * diam)
        val carryB = FloatArray(diam * diam)

        // Seed pickup buffer at stroke start
        val (sx0, sy0) = densePts[0]
        for (ky in -rInt..rInt) {
            val py = (sy0.toInt() + ky).coerceIn(0, h - 1)
            for (kx in -rInt..rInt) {
                val px = (sx0.toInt() + kx).coerceIn(0, w - 1)
                val p = pixels[py * w + px]
                val bIdx = (ky + rInt) * diam + (kx + rInt)
                carryA[bIdx] = (p ushr 24).toFloat()
                carryR[bIdx] = ((p ushr 16) and 0xFF).toFloat()
                carryG[bIdx] = ((p ushr 8) and 0xFF).toFloat()
                carryB[bIdx] = (p and 0xFF).toFloat()
            }
        }

        for (i in 1 until densePts.size) {
            val (cx, cy) = densePts[i]
            val icx = cx.toInt()
            val icy = cy.toInt()
            for (ky in -rInt..rInt) {
                val py = icy + ky
                if (py !in 0 until h) continue
                for (kx in -rInt..rInt) {
                    val px = icx + kx
                    if (px !in 0 until w) continue
                    val norm = hypot(kx.toFloat(), ky.toFloat()) / r
                    if (norm >= 1f) continue
                    val falloff = (1f - norm * norm).let { it * it }
                    val alpha = falloff * str
                    val pIdx = py * w + px
                    val bIdx = (ky + rInt) * diam + (kx + rInt)
                    val dp = pixels[pIdx]
                    val da = (dp ushr 24).toFloat()
                    val dr = ((dp ushr 16) and 0xFF).toFloat()
                    val dg = ((dp ushr 8) and 0xFF).toFloat()
                    val db = (dp and 0xFF).toFloat()

                    val na = da + (carryA[bIdx] - da) * alpha
                    val nr = dr + (carryR[bIdx] - dr) * alpha
                    val ng = dg + (carryG[bIdx] - dg) * alpha
                    val nb = db + (carryB[bIdx] - db) * alpha
                    pixels[pIdx] = (na.toInt().coerceIn(0, 255) shl 24) or
                        (nr.toInt().coerceIn(0, 255) shl 16) or
                        (ng.toInt().coerceIn(0, 255) shl 8) or
                        nb.toInt().coerceIn(0, 255)

                    // Update brush pickup slightly from destination so smudge naturally fades
                    val pickup = 0.22f
                    carryA[bIdx] = carryA[bIdx] + (na - carryA[bIdx]) * pickup
                    carryR[bIdx] = carryR[bIdx] + (nr - carryR[bIdx]) * pickup
                    carryG[bIdx] = carryG[bIdx] + (ng - carryG[bIdx]) * pickup
                    carryB[bIdx] = carryB[bIdx] + (nb - carryB[bIdx]) * pickup
                }
            }
        }
    }

    /**
     * Real-time interactive preview helper: mutates [target] in-place for the latest stroke
     * segment [fromPt] -> [toPt] so Liquify, Clone Stamp, Dodge, Burn, and Smudge render live
     * on canvas during drag without full-res main-thread stalls.
     */
    fun applyLivePreviewSegmentInPlace(
        target: Bitmap,
        originalForClone: Bitmap?,
        mode: String,
        fromPt: Pair<Float, Float>,
        toPt: Pair<Float, Float>,
        srcOffsetX: Float = 0f,
        srcOffsetY: Float = 0f,
        liquifyMode: LiquifyMode = LiquifyMode.PUSH,
        toneRange: RetouchToneRange = RetouchToneRange.MIDTONES,
        brushRadiusPx: Float,
        strengthOrHardness: Float,
        healBlend: Boolean = false
    ) {
        val seg = listOf(fromPt, toPt)
        val updated = when (mode) {
            "CLONE" -> {
                val base = originalForClone ?: target
                // Stamp only the tiny segment onto target
                val w = target.width
                val h = target.height
                val out = target.copy(Bitmap.Config.ARGB_8888, true)
                val srcPx = IntArray(w * h)
                base.getPixels(srcPx, 0, w, 0, 0, w, h)
                val dstPx = IntArray(w * h)
                out.getPixels(dstPx, 0, w, 0, 0, w, h)
                val r = brushRadiusPx.coerceAtLeast(2f)
                val rInt = r.toInt() + 1
                val hardStart = strengthOrHardness.coerceIn(0.05f, 0.98f)
                for ((cx, cy) in interpolateStroke(seg, (r * 0.3f).coerceAtLeast(2f))) {
                    val minX = (cx - rInt).toInt().coerceIn(0, w - 1)
                    val maxX = (cx + rInt).toInt().coerceIn(0, w - 1)
                    val minY = (cy - rInt).toInt().coerceIn(0, h - 1)
                    val maxY = (cy + rInt).toInt().coerceIn(0, h - 1)
                    for (y in minY..maxY) {
                        val dy = y - cy
                        for (x in minX..maxX) {
                            val norm = hypot(x - cx, dy) / r
                            if (norm >= 1f) continue
                            val sx = (x + srcOffsetX).toInt()
                            val sy = (y + srcOffsetY).toInt()
                            if (sx !in 0 until w || sy !in 0 until h) continue
                            val alpha = if (norm <= hardStart) 1f else {
                                val s = 1f - ((norm - hardStart) / (1f - hardStart)).coerceIn(0f, 1f)
                                s * s * (3f - 2f * s)
                            }
                            val sp = srcPx[sy * w + sx]
                            val dp = dstPx[y * w + x]
                            val na = ((dp ushr 24) + ((sp ushr 24) - (dp ushr 24)) * alpha).toInt().coerceIn(0, 255)
                            val nr = (((dp ushr 16) and 0xFF) + (((sp ushr 16) and 0xFF) - ((dp ushr 16) and 0xFF)) * alpha).toInt().coerceIn(0, 255)
                            val ng = (((dp ushr 8) and 0xFF) + (((sp ushr 8) and 0xFF) - ((dp ushr 8) and 0xFF)) * alpha).toInt().coerceIn(0, 255)
                            val nb = ((dp and 0xFF) + ((sp and 0xFF) - (dp and 0xFF)) * alpha).toInt().coerceIn(0, 255)
                            dstPx[y * w + x] = (na shl 24) or (nr shl 16) or (ng shl 8) or nb
                        }
                    }
                }
                target.setPixels(dstPx, 0, w, 0, 0, w, h)
                out.recycle()
                return
            }
            "LIQUIFY" -> applyLiquifyStroke(target, seg, liquifyMode, brushRadiusPx, strengthOrHardness)
            "DODGE" -> applyDodgeBurnStroke(target, seg, isBurn = false, range = toneRange, brushRadiusPx = brushRadiusPx, exposure = strengthOrHardness * 0.45f)
            "BURN" -> applyDodgeBurnStroke(target, seg, isBurn = true, range = toneRange, brushRadiusPx = brushRadiusPx, exposure = strengthOrHardness * 0.45f)
            "SMUDGE" -> applySmudgeStroke(target, seg, brushRadiusPx, strengthOrHardness)
            else -> return
        }
        val px = IntArray(target.width * target.height)
        updated.getPixels(px, 0, target.width, 0, 0, target.width, target.height)
        target.setPixels(px, 0, target.width, 0, 0, target.width, target.height)
        updated.recycle()
    }

    private fun interpolateStroke(pts: List<Pair<Float, Float>>, step: Float): List<Pair<Float, Float>> {
        if (pts.size <= 1) return pts
        val out = mutableListOf(pts[0])
        for (i in 1 until pts.size) {
            val (x0, y0) = pts[i - 1]
            val (x1, y1) = pts[i]
            val dist = hypot(x1 - x0, y1 - y0)
            val steps = (dist / step).toInt().coerceAtLeast(1)
            for (s in 1..steps) {
                val t = s.toFloat() / steps
                out.add(Pair(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t))
            }
        }
        return out
    }

    /**
     * Persists a retouched bitmap into app-private storage so every retouch operation
     * stays 100% immutable across undo/redo history and portable `.pvect` exports.
     */
    fun persistRetouchedBitmap(context: Context, bitmap: Bitmap): String? {
        return try {
            val dir = File(context.filesDir, "retouched").apply { mkdirs() }
            val file = File(dir, "retouch_${UUID.randomUUID()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            "file://${file.absolutePath}"
        } catch (_: Exception) {
            null
        }
    }
}
