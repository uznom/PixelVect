package com.example.ui.canvas

import android.content.Context
import android.graphics.*
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.DesignLayer
import com.example.ui.editor.ToolType
import kotlin.math.*

/**
 * 100% Offline Photo Compositing, Segmentation, Histogram & Smart Mockup Engine:
 * 1. One-Tap Salient Subject Background Removal (border K-Means + exterior flood-prune + feathering)
 * 2. Freehand & Polygonal Lasso Selection Mask Rasterizer + Contour Extraction
 * 3. Live 64-Bin RGB & Luminance Histogram Analyzer
 * 4. Offline 3D-Lit Perspective-Warped Smart Mockup Studio Renderer (6 templates)
 */
object PhotoCompositingEngine {

    // ─────────────────────────────────────────────────────────────────────────
    // 1. ONE-TAP OFFLINE BACKGROUND REMOVAL (MULTI-CUE SALIENT SEGMENTATION)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Removes the background from [source] 100% offline using border-ring K-Means background
     * color modeling, exterior border-connected flood pruning (so interior highlights matching the
     * backdrop aren't punched out), center-salience weighting, and soft Gaussian alpha feathering.
     *
     * @param sensitivity 0.1f..1.0f (higher removes wider background color variations)
     * @param featherPx 0f..6f soft edge anti-aliasing radius
     */
    fun removeBackgroundOffline(
        source: Bitmap,
        sensitivity: Float = 0.55f,
        featherPx: Float = 2f
    ): Bitmap = removeBackgroundWithSeedStrokes(
        source = source,
        sensitivity = sensitivity,
        featherPx = featherPx,
        decontaminate = 0.35f,
        keepStrokesNorm = emptyList(),
        removeStrokesNorm = emptyList()
    )

    /**
     * Removes the background 100% offline using border-ring K-Means background color modeling,
     * interactive user-painted Keep Foreground (+) and Remove Background (-) seed strokes,
     * exterior + seed-connected flood pruning, soft alpha feathering, and edge halo decontamination.
     */
    fun removeBackgroundWithSeedStrokes(
        source: Bitmap,
        sensitivity: Float = 0.55f,
        featherPx: Float = 2f,
        decontaminate: Float = 0.35f,
        keepStrokesNorm: List<List<Pair<Float, Float>>> = emptyList(),
        removeStrokesNorm: List<List<Pair<Float, Float>>> = emptyList(),
        brushRadiusNorm: Float = 0.035f
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val keepSeedMask = BooleanArray(w * h)
        val removeSeedMask = BooleanArray(w * h)
        val radPx = max(2, (min(w, h) * brushRadiusNorm.coerceIn(0.01f, 0.15f)).roundToInt())

        if (keepStrokesNorm.isNotEmpty()) {
            rasterizeNormalizedStrokes(keepStrokesNorm, w, h, radPx, keepSeedMask)
        }
        if (removeStrokesNorm.isNotEmpty()) {
            rasterizeNormalizedStrokes(removeStrokesNorm, w, h, radPx, removeSeedMask)
            // Keep strokes win if they overlap remove strokes
            for (i in keepSeedMask.indices) {
                if (keepSeedMask[i]) removeSeedMask[i] = false
            }
        }

        // Fast path: full Chroma-Weighted CIE Lab + BFS + Guided Filter + spill decontamination in Rust
        if (com.example.nativecore.NativePixelVectBridge.isNativeAvailable) {
            val n = w * h
            val keepBytes = StudioMemoryPool.obtainByteArray(n)
            val remBytes = StudioMemoryPool.obtainByteArray(n)
            val outNative = StudioMemoryPool.obtainIntArray(n)
            try {
                for (i in 0 until n) {
                    keepBytes[i] = if (keepSeedMask[i]) 1 else 0
                    remBytes[i] = if (removeSeedMask[i]) 1 else 0
                }
                if (com.example.nativecore.NativePixelVectBridge.tryRemoveBackgroundLab(
                        pixels = pixels,
                        w = w,
                        h = h,
                        sensitivity = sensitivity,
                        featherPx = featherPx,
                        decontaminate = decontaminate,
                        keepMask = keepBytes,
                        removeMask = remBytes,
                        outPixels = outNative
                    )
                ) {
                    val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    outBmp.setPixels(outNative, 0, w, 0, 0, w, h)
                    return outBmp
                }
            } finally {
                StudioMemoryPool.recycleByteArray(keepBytes)
                StudioMemoryPool.recycleByteArray(remBytes)
                StudioMemoryPool.recycleIntArray(outNative)
            }
        }

        // 1. Sample border ring + user Remove (-) strokes to learn background color clusters
        val borderSamples = ArrayList<Int>(w * 2 + h * 2 + 512)
        val strip = max(2, min(w, h) / 28)
        for (x in 0 until w step max(1, w / 96)) {
            for (dy in 0 until strip) {
                val topIdx = dy * w + x
                val botIdx = (h - 1 - dy) * w + x
                if (!keepSeedMask[topIdx]) borderSamples.add(pixels[topIdx])
                if (!keepSeedMask[botIdx]) borderSamples.add(pixels[botIdx])
            }
        }
        for (y in strip until (h - strip) step max(1, h / 96)) {
            for (dx in 0 until strip) {
                val leftIdx = y * w + dx
                val rightIdx = y * w + (w - 1 - dx)
                if (!keepSeedMask[leftIdx]) borderSamples.add(pixels[leftIdx])
                if (!keepSeedMask[rightIdx]) borderSamples.add(pixels[rightIdx])
            }
        }
        val fgSamples = ArrayList<Int>(512)
        for (i in pixels.indices step max(1, (w * h) / 16000)) {
            if (removeSeedMask[i]) borderSamples.add(pixels[i])
            if (keepSeedMask[i]) fgSamples.add(pixels[i])
        }
        val bgClusters = computeBgClusters(borderSamples, k = 5)
        val fgClusters = if (fgSamples.isNotEmpty()) computeBgClusters(fgSamples, k = 4) else emptyList()
        val bgClustersLab = bgClusters.map { rgbToLab(it[0], it[1], it[2]) }
        val fgClustersLab = fgClusters.map { rgbToLab(it[0], it[1], it[2]) }

        // 2. Compute per-pixel background likelihood in parallel using chroma-weighted CIE Lab squared distance
        val sens = sensitivity.coerceIn(0.10f, 1.0f)
        val baseThresh = 14f + sens * 48f
        val bgCandidate = BooleanArray(w * h)
        val guideLuma = FloatArray(w * h)
        val bgCount = bgClustersLab.size
        val bgL = FloatArray(bgCount) { bgClustersLab[it][0] }
        val bgA = FloatArray(bgCount) { bgClustersLab[it][1] }
        val bgB = FloatArray(bgCount) { bgClustersLab[it][2] }
        val fgCount = fgClustersLab.size
        val fgL = FloatArray(fgCount) { fgClustersLab[it][0] }
        val fgA = FloatArray(fgCount) { fgClustersLab[it][1] }
        val fgB = FloatArray(fgCount) { fgClustersLab[it][2] }
        val invW = 1f / w.toFloat()
        val invH = 1f / h.toFloat()
        val inv255 = 1f / 255f
        val fgRatioSq = 1.15f * 1.15f

        OfflineParallelCompute.parallelRows(0, h, w, minPixels = 8_192) { yStart, yEnd ->
            val labBuf = FloatArray(3)
            for (y in yStart until yEnd) {
                val ny = (y * invH - 0.5f) * 2f
                val nySq = ny * ny
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    val px = pixels[idx]
                    val r = (px ushr 16) and 0xFF
                    val g = (px ushr 8) and 0xFF
                    val b = px and 0xFF
                    guideLuma[idx] = (0.299f * r + 0.587f * g + 0.114f * b) * inv255

                    if (keepSeedMask[idx]) {
                        bgCandidate[idx] = false
                        continue
                    }
                    if (removeSeedMask[idx]) {
                        bgCandidate[idx] = true
                        continue
                    }
                    val a = px ushr 24
                    if (a < 20) {
                        bgCandidate[idx] = true
                        continue
                    }
                    rgbToLabInto(r, g, b, labBuf)
                    val pL = labBuf[0]; val pa = labBuf[1]; val pb = labBuf[2]

                    var minBgDistSq = Float.MAX_VALUE
                    for (ci in 0 until bgCount) {
                        val dL = pL - bgL[ci]
                        val da = pa - bgA[ci]
                        val db = pb - bgB[ci]
                        val dSq = 0.45f * dL * dL + 1.35f * (da * da + db * db)
                        if (dSq < minBgDistSq) minBgDistSq = dSq
                    }
                    var minFgDistSq = Float.MAX_VALUE
                    for (ci in 0 until fgCount) {
                        val dL = pL - fgL[ci]
                        val da = pa - fgA[ci]
                        val db = pb - fgB[ci]
                        val dSq = 0.45f * dL * dL + 1.35f * (da * da + db * db)
                        if (dSq < minFgDistSq) minFgDistSq = dSq
                    }
                    val nx = (x * invW - 0.5f) * 2f
                    val radial = sqrt(nx * nx + nySq).coerceIn(0f, 1.4f)
                    val localThresh = baseThresh * (0.86f + 0.24f * (radial / 1.4f))
                    val closerToFg = fgCount > 0 && (minFgDistSq * fgRatioSq < minBgDistSq)
                    bgCandidate[idx] = !closerToFg && (minBgDistSq <= localThresh * localThresh)
                }
            }
        }

        // 3. Flood-fill from all 4 image edges AND any Remove (-) seed strokes
        val isBackground = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        fun enqueue(idx: Int) {
            if (!isBackground[idx] && !keepSeedMask[idx] && bgCandidate[idx]) {
                isBackground[idx] = true
                queue[tail++] = idx
            }
        }
        for (x in 0 until w) {
            enqueue(x)
            enqueue((h - 1) * w + x)
        }
        for (y in 0 until h) {
            enqueue(y * w)
            enqueue(y * w + (w - 1))
        }
        for (i in removeSeedMask.indices) {
            if (removeSeedMask[i]) enqueue(i)
        }
        while (head < tail) {
            val idx = queue[head++]
            val x = idx % w
            val y = idx / w
            if (x > 0) enqueue(idx - 1)
            if (x + 1 < w) enqueue(idx + 1)
            if (y > 0) enqueue(idx - w)
            if (y + 1 < h) enqueue(idx + w)
        }

        // 4. Edge-aware O(W*H) Guided Filter alpha matting + edge halo color decontamination
        val fgAlpha = FloatArray(w * h) { i -> if (isBackground[i]) 0f else 1f }
        val fRad = featherPx.roundToInt().coerceIn(0, 8)
        val finalAlpha = if (fRad > 0 && w >= 4 && h >= 4) {
            guidedFilterAlpha(
                guideI = guideLuma,
                srcP = fgAlpha,
                w = w,
                h = h,
                radius = max(2, fRad * 2).coerceIn(2, 12),
                eps = 0.0025f
            )
        } else fgAlpha
        val deconAmount = decontaminate.coerceIn(0f, 1f)

        val outPixels = StudioMemoryPool.obtainIntArray(w * h)
        try {
            OfflineParallelCompute.parallelRange(0, pixels.size, minParallelItems = 8_192) { start, end ->
                for (i in start until end) {
                    val px = pixels[i]
                    val origA = px ushr 24
                    var r = (px ushr 16) and 0xFF
                    var g = (px ushr 8) and 0xFF
                    var b = px and 0xFF
                    val alphaFactor = if (keepSeedMask[i]) 1f else finalAlpha[i]
                    val na = (origA * alphaFactor + 0.5f).toInt().coerceIn(0, 255)

                    // Edge halo decontamination on semi-transparent boundary pixels
                    if (deconAmount > 0.01f && alphaFactor in 0.04f..0.96f && bgClusters.isNotEmpty()) {
                        var nearestBg = bgClusters[0]
                        var minD = Float.MAX_VALUE
                        for (c in bgClusters) {
                            val dr = (r - c[0]).toFloat()
                            val dg = (g - c[1]).toFloat()
                            val db = (b - c[2]).toFloat()
                            val d = dr * dr + dg * dg + db * db
                            if (d < minD) {
                                minD = d
                                nearestBg = c
                            }
                        }
                        val spillWeight = (1f - alphaFactor) * deconAmount * 0.65f
                        val invA = (1f - spillWeight).coerceAtLeast(0.25f)
                        r = ((r - nearestBg[0] * spillWeight) / invA + 0.5f).toInt().coerceIn(0, 255)
                        g = ((g - nearestBg[1] * spillWeight) / invA + 0.5f).toInt().coerceIn(0, 255)
                        b = ((b - nearestBg[2] * spillWeight) / invA + 0.5f).toInt().coerceIn(0, 255)
                    }
                    outPixels[i] = (na shl 24) or (r shl 16) or (g shl 8) or b
                }
            }

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(outPixels, 0, w, 0, 0, w, h)
            return out
        } finally {
            StudioMemoryPool.recycleIntArray(outPixels)
        }
    }

    private fun rasterizeNormalizedStrokes(
        strokes: List<List<Pair<Float, Float>>>,
        w: Int,
        h: Int,
        radPx: Int,
        mask: BooleanArray
    ) {
        val rSq = radPx * radPx
        for (stroke in strokes) {
            if (stroke.isEmpty()) continue
            var prevX = (stroke[0].first.coerceIn(0f, 1f) * (w - 1)).roundToInt()
            var prevY = (stroke[0].second.coerceIn(0f, 1f) * (h - 1)).roundToInt()
            stampDisk(mask, w, h, prevX, prevY, radPx, rSq)
            for (k in 1 until stroke.size) {
                val curX = (stroke[k].first.coerceIn(0f, 1f) * (w - 1)).roundToInt()
                val curY = (stroke[k].second.coerceIn(0f, 1f) * (h - 1)).roundToInt()
                val dist = hypot((curX - prevX).toFloat(), (curY - prevY).toFloat())
                val steps = max(1, (dist / max(1f, radPx * 0.45f)).roundToInt())
                for (s in 1..steps) {
                    val t = s.toFloat() / steps
                    val sx = (prevX + (curX - prevX) * t).roundToInt()
                    val sy = (prevY + (curY - prevY) * t).roundToInt()
                    stampDisk(mask, w, h, sx, sy, radPx, rSq)
                }
                prevX = curX
                prevY = curY
            }
        }
    }

    private fun stampDisk(mask: BooleanArray, w: Int, h: Int, cx: Int, cy: Int, rad: Int, rSq: Int) {
        val y0 = max(0, cy - rad)
        val y1 = min(h - 1, cy + rad)
        val x0 = max(0, cx - rad)
        val x1 = min(w - 1, cx + rad)
        for (y in y0..y1) {
            val dy = y - cy
            val row = y * w
            for (x in x0..x1) {
                val dx = x - cx
                if (dx * dx + dy * dy <= rSq) {
                    mask[row + x] = true
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 1B. OFFLINE CREATIVE FILTERS (HALFTONE, PIXELATE, CRYSTALLIZE, ABERRATION)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Renders a crisp rotated newspaper/comic halftone dot screen over [source] while respecting alpha.
     */
    fun applyHalftoneFilter(
        source: Bitmap,
        cellSize: Float = 12f,
        angleDeg: Float = 45f,
        dotColor: Int = 0xFF141824.toInt(),
        paperColor: Int = 0xFFFDFBF7.toInt()
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val pitch = cellSize.coerceIn(4f, 64f)
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap &&
            source.config == Bitmap.Config.ARGB_8888
        ) {
            val copy = source.copy(Bitmap.Config.ARGB_8888, true)
            if (copy != null) {
                if (com.example.nativecore.NativePixelVectBridge.tryApplyHalftoneFilterColoredBitmap(
                        mutableArgb8888Bitmap = copy,
                        dotSize = pitch,
                        angleDeg = angleDeg,
                        dotColorArgb = dotColor,
                        paperColorArgb = paperColor,
                        monochrome = true
                    )
                ) {
                    return copy
                }
                if (dotColor == 0xFF141824.toInt() && paperColor == 0xFFFDFBF7.toInt() &&
                    com.example.nativecore.NativePixelVectBridge.tryApplyHalftoneFilterBitmap(copy, pitch, angleDeg, true)
                ) {
                    return copy
                }
                copy.recycle()
            }
        }
        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val rad = Math.toRadians(angleDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val outPixels = IntArray(w * h)

        val dotR = (dotColor ushr 16) and 0xFF
        val dotG = (dotColor ushr 8) and 0xFF
        val dotB = dotColor and 0xFF
        val papR = (paperColor ushr 16) and 0xFF
        val papG = (paperColor ushr 8) and 0xFF
        val papB = paperColor and 0xFF

        for (y in 0 until h) {
            val dy = y - cy
            val row = y * w
            for (x in 0 until w) {
                val orig = srcPixels[row + x]
                val a = orig ushr 24
                if (a < 8) {
                    outPixels[row + x] = 0
                    continue
                }
                val dx = x - cx
                // Rotate into halftone screen grid space
                val u = (dx * cosA + dy * sinA) / pitch
                val v = (-dx * sinA + dy * cosA) / pitch
                val cellU = floor(u) + 0.5f
                val cellV = floor(v) + 0.5f

                // Map cell center back to image space to sample cell luminance
                val sampleX = (cx + (cellU * cosA - cellV * sinA) * pitch).roundToInt().coerceIn(0, w - 1)
                val sampleY = (cy + (cellU * sinA + cellV * cosA) * pitch).roundToInt().coerceIn(0, h - 1)
                val spx = srcPixels[sampleY * w + sampleX]
                val sr = (spx ushr 16) and 0xFF
                val sg = (spx ushr 8) and 0xFF
                val sb = spx and 0xFF
                val luma = (0.299f * sr + 0.587f * sg + 0.114f * sb) / 255f
                val darkness = (1f - luma).coerceIn(0f, 1f)

                val distInCell = hypot(u - cellU, v - cellV)
                val maxDotRadius = 0.68f * sqrt(darkness)
                val edgeSoftness = (1.1f / pitch).coerceIn(0.03f, 0.18f)
                val dotCov = ((maxDotRadius - distInCell) / edgeSoftness + 0.5f).coerceIn(0f, 1f)

                val r = (papR + (dotR - papR) * dotCov).roundToInt().coerceIn(0, 255)
                val g = (papG + (dotG - papG) * dotCov).roundToInt().coerceIn(0, 255)
                val b = (papB + (dotB - papB) * dotCov).roundToInt().coerceIn(0, 255)
                outPixels[row + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Offline mosaic block pixelation filter.
     */
    fun applyPixelateFilter(source: Bitmap, blockSize: Float = 12f): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val block = blockSize.roundToInt().coerceIn(2, 64)
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap &&
            source.config == Bitmap.Config.ARGB_8888
        ) {
            val copy = source.copy(Bitmap.Config.ARGB_8888, true)
            if (com.example.nativecore.NativePixelVectBridge.tryApplyPixelateFilterBitmap(copy, block)) {
                return copy
            }
            copy.recycle()
        }
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        var by = 0
        while (by < h) {
            val yEnd = min(h, by + block)
            var bx = 0
            while (bx < w) {
                val xEnd = min(w, bx + block)
                var sumA = 0L
                var sumR = 0L
                var sumG = 0L
                var sumB = 0L
                var count = 0
                for (y in by until yEnd) {
                    val row = y * w
                    for (x in bx until xEnd) {
                        val px = pixels[row + x]
                        val a = (px ushr 24) and 0xFF
                        sumA += a
                        sumR += ((px ushr 16) and 0xFF)
                        sumG += ((px ushr 8) and 0xFF)
                        sumB += (px and 0xFF)
                        count++
                    }
                }
                val c = count.coerceAtLeast(1)
                val avgColor = (((sumA / c).toInt() shl 24) or
                    ((sumR / c).toInt() shl 16) or
                    ((sumG / c).toInt() shl 8) or
                    (sumB / c).toInt())
                for (y in by until yEnd) {
                    val row = y * w
                    for (x in bx until xEnd) {
                        pixels[row + x] = avgColor
                    }
                }
                bx += block
            }
            by += block
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Offline Voronoi polygonal crystal facet filter (Photoshop Filter > Pixelate > Crystallize).
     */
    fun applyCrystallizeFilter(source: Bitmap, cellSize: Float = 16f): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val pitch = cellSize.coerceIn(5f, 64f)
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap &&
            source.config == Bitmap.Config.ARGB_8888
        ) {
            val copy = source.copy(Bitmap.Config.ARGB_8888, true)
            if (com.example.nativecore.NativePixelVectBridge.tryApplyCrystallizeFilterBitmap(copy, pitch)) {
                return copy
            }
            copy.recycle()
        }
        val cols = max(2, ceil(w / pitch).toInt() + 1)
        val rows = max(2, ceil(h / pitch).toInt() + 1)

        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)

        val seedX = FloatArray(rows * cols)
        val seedY = FloatArray(rows * cols)
        val seedColor = IntArray(rows * cols)

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val idx = r * cols + c
                // Deterministic pseudo-random jitter in [0.15, 0.85]
                val h1 = ((c * 73856093) xor (r * 19349663)) and 0x7FFFFFFF
                val h2 = ((c * 83492791) xor (r * 297121507)) and 0x7FFFFFFF
                val jx = 0.15f + (h1 % 700) / 1000f
                val jy = 0.15f + (h2 % 700) / 1000f
                val sx = ((c + jx) * pitch).coerceIn(0f, (w - 1).toFloat())
                val sy = ((r + jy) * pitch).coerceIn(0f, (h - 1).toFloat())
                seedX[idx] = sx
                seedY[idx] = sy
                seedColor[idx] = srcPixels[sy.roundToInt() * w + sx.roundToInt()]
            }
        }

        val outPixels = IntArray(w * h)
        for (y in 0 until h) {
            val gr = (y / pitch).toInt().coerceIn(0, rows - 1)
            val r0 = max(0, gr - 1)
            val r1 = min(rows - 1, gr + 1)
            val row = y * w
            for (x in 0 until w) {
                val gc = (x / pitch).toInt().coerceIn(0, cols - 1)
                val c0 = max(0, gc - 1)
                val c1 = min(cols - 1, gc + 1)
                var bestIdx = gr * cols + gc
                var bestDist = Float.MAX_VALUE
                for (rr in r0..r1) {
                    val base = rr * cols
                    for (cc in c0..c1) {
                        val sIdx = base + cc
                        val dx = x - seedX[sIdx]
                        val dy = y - seedY[sIdx]
                        val d = dx * dx + dy * dy
                        if (d < bestDist) {
                            bestDist = d
                            bestIdx = sIdx
                        }
                    }
                }
                val origA = srcPixels[row + x] ushr 24
                val sc = seedColor[bestIdx]
                outPixels[row + x] = (origA shl 24) or (sc and 0x00FFFFFF)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Offline RGB channel-split Chromatic Aberration filter.
     */
    fun applyChromaticAberrationFilter(
        source: Bitmap,
        shiftPx: Float = 8f,
        angleDeg: Float = 0f
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val shift = shiftPx.coerceIn(0f, 48f)
        val rad = Math.toRadians(angleDeg.toDouble())
        val dx = (cos(rad) * shift).roundToInt()
        val dy = (sin(rad) * shift).roundToInt()

        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val outPixels = IntArray(w * h)

        for (y in 0 until h) {
            val ry = (y - dy).coerceIn(0, h - 1)
            val by = (y + dy).coerceIn(0, h - 1)
            val row = y * w
            val rRow = ry * w
            val bRow = by * w
            for (x in 0 until w) {
                val rx = (x - dx).coerceIn(0, w - 1)
                val bx = (x + dx).coerceIn(0, w - 1)

                val centerPx = srcPixels[row + x]
                val redPx = srcPixels[rRow + rx]
                val bluePx = srcPixels[bRow + bx]

                val a = maxOf(
                    (centerPx ushr 24) and 0xFF,
                    maxOf(((redPx ushr 24) and 0xFF) * 3 / 4, ((bluePx ushr 24) and 0xFF) * 3 / 4)
                )
                val r = (redPx ushr 16) and 0xFF
                val g = (centerPx ushr 8) and 0xFF
                val b = bluePx and 0xFF
                outPixels[row + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Offline radial lens-dispersion Chromatic Aberration filter (RGB channel shift proportional
     * to distance from image center). Backed by zero-copy native Rust kernel when available.
     */
    fun applyRadialChromaticAberrationFilter(
        source: Bitmap,
        offsetPx: Float = 8f
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val offset = offsetPx.coerceIn(-48f, 48f)
        val copy = source.copy(Bitmap.Config.ARGB_8888, true)
        if (abs(offset) < 0.05f) return copy
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap &&
            com.example.nativecore.NativePixelVectBridge.tryApplyChromaticAberrationFilterBitmap(copy, offset)
        ) {
            return copy
        }
        val srcPixels = IntArray(w * h)
        copy.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val outPixels = IntArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val invMaxR = 1f / kotlin.math.hypot(cx, cy).coerceAtLeast(1f)
        val wi = w - 1
        val hi = h - 1
        for (y in 0 until h) {
            val dy = y - cy
            val row = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val dist = kotlin.math.hypot(dx, dy)
                val scale = dist * invMaxR * offset
                val nx = if (dist > 1e-4f) dx / dist else 0f
                val ny = if (dist > 1e-4f) dy / dist else 0f
                val sx = (nx * scale).roundToInt()
                val sy = (ny * scale).roundToInt()
                val rx = (x + sx).coerceIn(0, wi)
                val ry = (y + sy).coerceIn(0, hi)
                val bx = (x - sx).coerceIn(0, wi)
                val by = (y - sy).coerceIn(0, hi)
                val center = srcPixels[row + x]
                val rPx = srcPixels[ry * w + rx]
                val bPx = srcPixels[by * w + bx]
                outPixels[row + x] = (center and 0xFF000000.toInt()) or
                    (rPx and 0x00FF0000) or
                    (center and 0x0000FF00) or
                    (bPx and 0x000000FF)
            }
        }
        copy.setPixels(outPixels, 0, w, 0, 0, w, h)
        return copy
    }

    private fun computeBgClusters(samples: List<Int>, k: Int): List<IntArray> {
        val opaque = samples.filter { (it ushr 24) >= 128 }
        if (opaque.isEmpty()) return listOf(intArrayOf(255, 255, 255))
        val clusterCount = min(k, opaque.size)
        val centroids = Array(clusterCount) { i ->
            val px = opaque[(i * opaque.size) / clusterCount]
            intArrayOf((px ushr 16) and 0xFF, (px ushr 8) and 0xFF, px and 0xFF)
        }
        repeat(5) {
            val sumR = LongArray(clusterCount)
            val sumG = LongArray(clusterCount)
            val sumB = LongArray(clusterCount)
            val cnt = IntArray(clusterCount)
            for (px in opaque) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                var bestIdx = 0
                var bestD = Long.MAX_VALUE
                for (c in 0 until clusterCount) {
                    val dr = (r - centroids[c][0]).toLong()
                    val dg = (g - centroids[c][1]).toLong()
                    val db = (b - centroids[c][2]).toLong()
                    val d = dr * dr + dg * dg + db * db
                    if (d < bestD) { bestD = d; bestIdx = c }
                }
                sumR[bestIdx] += r; sumG[bestIdx] += g; sumB[bestIdx] += b; cnt[bestIdx]++
            }
            for (c in 0 until clusterCount) {
                if (cnt[c] > 0) {
                    centroids[c][0] = (sumR[c] / cnt[c]).toInt()
                    centroids[c][1] = (sumG[c] / cnt[c]).toInt()
                    centroids[c][2] = (sumB[c] / cnt[c]).toInt()
                }
            }
        }
        return centroids.toList()
    }

    private fun rgbToLab(r: Int, g: Int, b: Int): FloatArray {
        val out = FloatArray(3)
        rgbToLabInto(r, g, b, out)
        return out
    }

    private fun rgbToLabInto(r: Int, g: Int, b: Int, out: FloatArray) {
        val lut = OfflineParallelCompute.SRGB_TO_LINEAR_LUT
        val rl = lut[r and 0xFF]
        val gl = lut[g and 0xFF]
        val bl = lut[b and 0xFF]

        // sRGB -> CIE XYZ (D65 normalized to white point)
        val x = (0.4124564f * rl + 0.3575761f * gl + 0.1804375f * bl) * 1.0521111f
        val y = (0.2126729f * rl + 0.7151522f * gl + 0.0721750f * bl)
        val z = (0.0193339f * rl + 0.1191920f * gl + 0.9503041f * bl) * 0.91841704f

        val fx = if (x > 0.008856f) cbrt(x.toDouble()).toFloat() else (7.787f * x + 0.13793103f)
        val fy = if (y > 0.008856f) cbrt(y.toDouble()).toFloat() else (7.787f * y + 0.13793103f)
        val fz = if (z > 0.008856f) cbrt(z.toDouble()).toFloat() else (7.787f * z + 0.13793103f)
        out[0] = (116f * fy - 16f).coerceIn(0f, 100f)
        out[1] = 500f * (fx - fy)
        out[2] = 200f * (fy - fz)
    }

    /**
     * O(W*H) integral-image Box Mean filter writing into [out] using a shared SAT buffer [sat]
     * so repeated calls in Guided Filter incur zero per-call heap allocations.
     */
    private fun boxMeanIntegralInto(
        src: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        sat: DoubleArray,
        out: FloatArray
    ) {
        val stride = w + 1
        sat.fill(0.0, 0, stride)
        for (y in 0 until h) {
            var rowSum = 0.0
            val srcRow = y * w
            val prevSatRow = y * stride
            val curSatRow = (y + 1) * stride
            sat[curSatRow] = 0.0
            for (x in 0 until w) {
                rowSum += src[srcRow + x].toDouble()
                sat[curSatRow + x + 1] = sat[prevSatRow + x + 1] + rowSum
            }
        }
        for (y in 0 until h) {
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            val r0 = y0 * stride
            val r1 = (y1 + 1) * stride
            val outRow = y * w
            for (x in 0 until w) {
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                val sum = sat[r1 + x1 + 1] - sat[r0 + x1 + 1] - sat[r1 + x0] + sat[r0 + x0]
                val area = (x1 - x0 + 1) * (y1 - y0 + 1)
                out[outRow + x] = (sum / area).toFloat()
            }
        }
    }

    /**
     * Fast O(W*H) Edge-Aware Guided Image Filter (He et al.) aligning alpha feathering tightly
     * along actual luminance edges of the foreground subject instead of blurring across them.
     * Dispatches to Rust native core when available, otherwise reuses pooled scratch buffers.
     */
    internal fun guidedFilterAlpha(
        guideI: FloatArray,
        srcP: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        eps: Float
    ): FloatArray {
        val n = w * h
        val result = FloatArray(n)
        if (com.example.nativecore.NativePixelVectBridge.tryGuidedFilterAlpha(
                guideI, srcP, w, h, radius, eps, result
            )
        ) {
            return result
        }

        val sat = StudioMemoryPool.obtainDoubleArray((w + 1) * (h + 1))
        val meanI = StudioMemoryPool.obtainFloatArray(n)
        val meanP = StudioMemoryPool.obtainFloatArray(n)
        val tmpA = StudioMemoryPool.obtainFloatArray(n)
        val tmpB = StudioMemoryPool.obtainFloatArray(n)
        val corrI = StudioMemoryPool.obtainFloatArray(n)
        val corrIP = StudioMemoryPool.obtainFloatArray(n)
        try {
            boxMeanIntegralInto(guideI, w, h, radius, sat, meanI)
            boxMeanIntegralInto(srcP, w, h, radius, sat, meanP)
            for (i in 0 until n) {
                val gi = guideI[i]
                tmpA[i] = gi * gi
                tmpB[i] = gi * srcP[i]
            }
            boxMeanIntegralInto(tmpA, w, h, radius, sat, corrI)
            boxMeanIntegralInto(tmpB, w, h, radius, sat, corrIP)

            for (i in 0 until n) {
                val varI = (corrI[i] - meanI[i] * meanI[i]).coerceAtLeast(0f)
                val covIP = corrIP[i] - meanI[i] * meanP[i]
                val ai = covIP / (varI + eps)
                tmpA[i] = ai
                tmpB[i] = meanP[i] - ai * meanI[i]
            }
            // Reuse corrI/corrIP as meanA/meanB
            boxMeanIntegralInto(tmpA, w, h, radius, sat, corrI)
            boxMeanIntegralInto(tmpB, w, h, radius, sat, corrIP)
            for (i in 0 until n) {
                result[i] = (corrI[i] * guideI[i] + corrIP[i]).coerceIn(0f, 1f)
            }
            return result
        } finally {
            StudioMemoryPool.recycleDoubleArray(sat)
            StudioMemoryPool.recycleFloatArray(meanI)
            StudioMemoryPool.recycleFloatArray(meanP)
            StudioMemoryPool.recycleFloatArray(tmpA)
            StudioMemoryPool.recycleFloatArray(tmpB)
            StudioMemoryPool.recycleFloatArray(corrI)
            StudioMemoryPool.recycleFloatArray(corrIP)
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. FREEHAND & POLYGONAL LASSO SELECTION MASK RASTERIZER
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Converts a normalized lasso polygon (`x, y` in `0..1` relative to the target image layer)
     * into a pixel-accurate [ProRetouchEngine.MagicWandResult] mask compatible with Erase, Extract,
     * Fill, Invert, and Convert-to-Layer-Mask workflows.
     */
    fun buildLassoSelectionMask(
        bitmapWidth: Int,
        bitmapHeight: Int,
        normalizedPolygon: List<Pair<Float, Float>>
    ): ProRetouchEngine.MagicWandResult {
        val maxSide = 360f
        val scale = (maxSide / max(bitmapWidth, bitmapHeight).coerceAtLeast(1)).coerceAtMost(1f)
        val w = (bitmapWidth * scale).roundToInt().coerceAtLeast(16)
        val h = (bitmapHeight * scale).roundToInt().coerceAtLeast(16)
        val mask = BooleanArray(w * h)
        if (normalizedPolygon.size < 3) {
            return ProRetouchEngine.MagicWandResult(w, h, mask, 0, emptyList())
        }

        val polyX = FloatArray(normalizedPolygon.size) { normalizedPolygon[it].first.coerceIn(0f, 1f) * w }
        val polyY = FloatArray(normalizedPolygon.size) { normalizedPolygon[it].second.coerceIn(0f, 1f) * h }
        val n = normalizedPolygon.size
        var selectedCount = 0

        val nativeLassoOk = if (com.example.nativecore.NativePixelVectBridge.isNativeAvailable) {
            val polyXy = FloatArray(n * 2)
            for (i in 0 until n) {
                polyXy[i * 2] = polyX[i]
                polyXy[i * 2 + 1] = polyY[i]
            }
            val byteMask = ByteArray(w * h)
            if (com.example.nativecore.NativePixelVectBridge.tryRasterizeLassoMask(polyXy, w, h, byteMask)) {
                for (i in byteMask.indices) {
                    if (byteMask[i].toInt() != 0) {
                        mask[i] = true
                        selectedCount++
                    }
                }
                true
            } else false
        } else false

        if (!nativeLassoOk) {
            val intersections = FloatArray(n)
            // Fast scanline even-odd polygon fill
            for (y in 0 until h) {
                val scanY = y + 0.5f
                var count = 0
                var j = n - 1
                for (i in 0 until n) {
                    val yi = polyY[i]
                    val yj = polyY[j]
                    if ((yi <= scanY && yj > scanY) || (yj <= scanY && yi > scanY)) {
                        val t = (scanY - yi) / (yj - yi)
                        intersections[count++] = polyX[i] + t * (polyX[j] - polyX[i])
                    }
                    j = i
                }
                if (count >= 2) {
                    // Insertion sort tiny intersection array
                    for (a in 1 until count) {
                        val key = intersections[a]
                        var b = a - 1
                        while (b >= 0 && intersections[b] > key) {
                            intersections[b + 1] = intersections[b]
                            b--
                        }
                        intersections[b + 1] = key
                    }
                    var k = 0
                    while (k + 1 < count) {
                        val xStart = intersections[k].toInt().coerceIn(0, w - 1)
                        val xEnd = intersections[k + 1].toInt().coerceIn(0, w - 1)
                        val row = y * w
                        for (x in xStart..xEnd) {
                            if (!mask[row + x]) {
                                mask[row + x] = true
                                selectedCount++
                            }
                        }
                        k += 2
                    }
                }
            }
        }

        val contours = ProRetouchEngine.extractContourPoints(mask, w, h)
        return ProRetouchEngine.MagicWandResult(w, h, mask, selectedCount, contours)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. LIVE RGB & LUMINANCE HISTOGRAM ANALYZER
    // ─────────────────────────────────────────────────────────────────────────

    data class RgbHistogramData(
        val bins: Int,
        val red: FloatArray,
        val green: FloatArray,
        val blue: FloatArray,
        val luma: FloatArray,
        val meanBrightness: Float,
        val clippedShadowsPct: Float,
        val clippedHighlightsPct: Float
    )

    /**
     * Computes a normalized [bins]-bucket RGB + Luminance histogram from [bitmap].
     */
    fun computeRgbHistogram(bitmap: Bitmap, bins: Int = 64): RgbHistogramData {
        val safeBins = bins.coerceIn(16, 256)
        val rCounts = IntArray(safeBins)
        val gCounts = IntArray(safeBins)
        val bCounts = IntArray(safeBins)
        val lCounts = IntArray(safeBins)

        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        var total = 0
        var lumaSum = 0.0
        var clippedDark = 0
        var clippedBright = 0

        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap &&
            bitmap.config == Bitmap.Config.ARGB_8888
        ) {
            val raw1024 = IntArray(1024)
            if (com.example.nativecore.NativePixelVectBridge.tryComputeRgbHistogramBitmap(bitmap, raw1024)) {
                for (i in 0 until 256) {
                    val bucket = (i * safeBins) ushr 8
                    rCounts[bucket] += raw1024[i]
                    gCounts[bucket] += raw1024[256 + i]
                    bCounts[bucket] += raw1024[512 + i]
                    val lc = raw1024[768 + i]
                    lCounts[bucket] += lc
                    if (lc > 0) {
                        total += lc
                        lumaSum += lc * (i / 255.0)
                        if (i <= 3) clippedDark += lc
                        if (i >= 252) clippedBright += lc
                    }
                }
                val maxPeak = max(
                    max(rCounts.maxOrNull() ?: 1, gCounts.maxOrNull() ?: 1),
                    max(bCounts.maxOrNull() ?: 1, lCounts.maxOrNull() ?: 1)
                ).coerceAtLeast(1).toFloat()
                val safeTotal = total.coerceAtLeast(1).toFloat()
                return RgbHistogramData(
                    bins = safeBins,
                    red = FloatArray(safeBins) { rCounts[it] / maxPeak },
                    green = FloatArray(safeBins) { gCounts[it] / maxPeak },
                    blue = FloatArray(safeBins) { bCounts[it] / maxPeak },
                    luma = FloatArray(safeBins) { lCounts[it] / maxPeak },
                    meanBrightness = (lumaSum / safeTotal).toFloat().coerceIn(0f, 1f),
                    clippedShadowsPct = (clippedDark / safeTotal * 100f).coerceIn(0f, 100f),
                    clippedHighlightsPct = (clippedBright / safeTotal * 100f).coerceIn(0f, 100f)
                )
            }
        }

        val step = max(1, sqrt((w * h) / 14_000.0).toInt())

        // Single bulk JNI transfer instead of 14,000+ per-pixel getPixel() crossings
        val totalPixels = w * h
        StudioMemoryPool.withIntArray(totalPixels) { pixels ->
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            var y = 0
            while (y < h) {
                val row = y * w
                var x = 0
                while (x < w) {
                    val px = pixels[row + x]
                    if ((px ushr 24) >= 16) {
                        val r = (px ushr 16) and 0xFF
                        val g = (px ushr 8) and 0xFF
                        val b = px and 0xFF
                        val l = ((77 * r + 150 * g + 29 * b) ushr 8).coerceIn(0, 255)
                        rCounts[(r * safeBins) ushr 8]++
                        gCounts[(g * safeBins) ushr 8]++
                        bCounts[(b * safeBins) ushr 8]++
                        lCounts[(l * safeBins) ushr 8]++
                        lumaSum += l / 255.0
                        if (l <= 3) clippedDark++
                        if (l >= 252) clippedBright++
                        total++
                    }
                    x += step
                }
                y += step
            }
        }

        val maxPeak = max(
            max(rCounts.maxOrNull() ?: 1, gCounts.maxOrNull() ?: 1),
            max(bCounts.maxOrNull() ?: 1, lCounts.maxOrNull() ?: 1)
        ).coerceAtLeast(1).toFloat()
        val safeTotal = total.coerceAtLeast(1).toFloat()

        return RgbHistogramData(
            bins = safeBins,
            red = FloatArray(safeBins) { rCounts[it] / maxPeak },
            green = FloatArray(safeBins) { gCounts[it] / maxPeak },
            blue = FloatArray(safeBins) { bCounts[it] / maxPeak },
            luma = FloatArray(safeBins) { lCounts[it] / maxPeak },
            meanBrightness = (lumaSum / safeTotal).toFloat().coerceIn(0f, 1f),
            clippedShadowsPct = (clippedDark / safeTotal) * 100f,
            clippedHighlightsPct = (clippedBright / safeTotal) * 100f
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 4. OFFLINE SMART MOCKUP STUDIO (PERSPECTIVE-WARPED 3D-LIT TEMPLATES)
    // ─────────────────────────────────────────────────────────────────────────

    enum class MockupTemplate(val label: String, val subtitle: String) {
        SMARTPHONE("Smartphone", "Bezel glass screen with sheen"),
        POSTER_FRAME("Gallery Frame", "Matted wall frame & spotlight"),
        CERAMIC_MUG("Ceramic Mug", "Curved glossy drinkware wrap"),
        TOTE_BAG("Canvas Tote", "Fabric grain & woven straps"),
        BUSINESS_CARD("Business Card", "Isometric floating card stack"),
        BILLBOARD("City Billboard", "Tilted outdoor display panel")
    }

    /**
     * Renders the user's current artboard into an offline 3D-lit perspective-warped studio mockup.
     */
    fun renderMockupComposite(
        context: Context,
        template: MockupTemplate,
        layers: List<DesignLayer>,
        artboardWidth: Float,
        artboardHeight: Float,
        artboardBgType: ArtboardBackgroundType,
        artboardColor: Int,
        artboardColorEnd: Int,
        artboardGradientAngle: Float,
        artboardImageUri: String?,
        sceneBackdropColor: Int = 0xFFE8ECF4.toInt(),
        outputSizePx: Int = 720
    ): Bitmap {
        val outW = outputSizePx.coerceIn(256, 1600)
        val outH = (outW * 0.78f).roundToInt()

        // 1. Render user's active artboard cleanly into an offscreen bitmap
        val artMax = min(outW, 640).toFloat()
        val artScale = min(artMax / artboardWidth.coerceAtLeast(1f), artMax / artboardHeight.coerceAtLeast(1f))
        val aw = (artboardWidth * artScale).roundToInt().coerceAtLeast(64)
        val ah = (artboardHeight * artScale).roundToInt().coerceAtLeast(64)
        val artBitmap = Bitmap.createBitmap(aw, ah, Bitmap.Config.ARGB_8888)
        val artCanvas = Canvas(artBitmap)
        val engine = VectorDrawingEngine(context)
        artCanvas.scale(artScale, artScale)
        engine.drawArtboardBackground(
            canvas = artCanvas,
            width = artboardWidth,
            height = artboardHeight,
            bgType = artboardBgType,
            color = artboardColor,
            colorEnd = artboardColorEnd,
            gradientAngle = artboardGradientAngle,
            imageUri = artboardImageUri,
            drawCheckerboard = false
        )
        engine.render(artCanvas, layers, emptySet(), artScale, ToolType.SELECT)

        // 2. Render studio scene backdrop + perspective-warped artwork + 3D lighting
        val scene = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scene)
        drawStudioBackdrop(canvas, outW.toFloat(), outH.toFloat(), sceneBackdropColor)

        val w = outW.toFloat()
        val h = outH.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        when (template) {
            MockupTemplate.SMARTPHONE -> {
                val phoneW = w * 0.34f
                val phoneH = h * 0.84f
                val left = (w - phoneW) * 0.5f
                val top = (h - phoneH) * 0.5f
                val bodyRect = RectF(left, top, left + phoneW, top + phoneH)

                // Soft studio drop shadow
                paint.color = Color.argb(85, 10, 15, 30)
                paint.maskFilter = BlurMaskFilter(w * 0.035f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawRoundRect(RectF(left + 12f, top + 18f, left + phoneW + 12f, top + phoneH + 18f), phoneW * 0.14f, phoneW * 0.14f, paint)
                paint.maskFilter = null

                // Titanium outer chassis
                paint.shader = LinearGradient(left, top, left + phoneW, top + phoneH, 0xFF333845.toInt(), 0xFF14161D.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRoundRect(bodyRect, phoneW * 0.14f, phoneW * 0.14f, paint)
                paint.shader = null

                // Screen inset
                val pad = phoneW * 0.055f
                val screenRect = RectF(left + pad, top + pad, left + phoneW - pad, top + phoneH - pad)
                val screenPath = Path().apply { addRoundRect(screenRect, phoneW * 0.105f, phoneW * 0.105f, Path.Direction.CW) }
                canvas.save()
                canvas.clipPath(screenPath)
                drawBitmapCoverInQuad(canvas, artBitmap, screenRect.left, screenRect.top, screenRect.right, screenRect.top, screenRect.right, screenRect.bottom, screenRect.left, screenRect.bottom)
                // Glass diagonal specular sheen
                paint.shader = LinearGradient(screenRect.left, screenRect.top, screenRect.right, screenRect.bottom * 0.65f, Color.argb(64, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                canvas.drawRect(screenRect, paint)
                paint.shader = null
                canvas.restore()

                // Dynamic island notch
                paint.color = 0xFF0E1016.toInt()
                val pillW = phoneW * 0.28f
                val pillH = phoneW * 0.07f
                canvas.drawRoundRect(RectF(w * 0.5f - pillW * 0.5f, screenRect.top + pad * 0.7f, w * 0.5f + pillW * 0.5f, screenRect.top + pad * 0.7f + pillH), pillH * 0.5f, pillH * 0.5f, paint)
            }

            MockupTemplate.POSTER_FRAME -> {
                val frameW = w * 0.54f
                val frameH = h * 0.78f
                val left = (w - frameW) * 0.5f
                val top = (h - frameH) * 0.5f
                val outer = RectF(left, top, left + frameW, top + frameH)

                paint.color = Color.argb(95, 15, 18, 28)
                paint.maskFilter = BlurMaskFilter(w * 0.04f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawRect(RectF(left + 16f, top + 20f, left + frameW + 16f, top + frameH + 20f), paint)
                paint.maskFilter = null

                // Walnut frame border
                paint.color = 0xFF231F20.toInt()
                canvas.drawRect(outer, paint)
                // Cream archival mat board
                val frameThick = frameW * 0.05f
                val matRect = RectF(left + frameThick, top + frameThick, left + frameW - frameThick, top + frameH - frameThick)
                paint.color = 0xFFF7F5F0.toInt()
                canvas.drawRect(matRect, paint)

                // Art window
                val matPad = frameW * 0.085f
                val artRect = RectF(matRect.left + matPad, matRect.top + matPad, matRect.right - matPad, matRect.bottom - matPad)
                drawBitmapCoverInQuad(canvas, artBitmap, artRect.left, artRect.top, artRect.right, artRect.top, artRect.right, artRect.bottom, artRect.left, artRect.bottom)

                // Gallery glass reflection + inner mat shadow
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.5f
                paint.color = Color.argb(60, 0, 0, 0)
                canvas.drawRect(artRect, paint)
                paint.style = Paint.Style.FILL
                paint.shader = LinearGradient(artRect.left, artRect.top, artRect.right, artRect.bottom, Color.argb(46, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                canvas.drawRect(artRect, paint)
                paint.shader = null
            }

            MockupTemplate.CERAMIC_MUG -> {
                val mugW = w * 0.44f
                val mugH = h * 0.62f
                val left = w * 0.24f
                val top = (h - mugH) * 0.52f

                // Table contact shadow
                paint.color = Color.argb(80, 12, 16, 28)
                paint.maskFilter = BlurMaskFilter(w * 0.03f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawOval(RectF(left - 8f, top + mugH - 18f, left + mugW + 30f, top + mugH + 22f), paint)
                paint.maskFilter = null

                // Mug handle on right
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = mugW * 0.095f
                paint.color = 0xFFEDEFF4.toInt()
                canvas.drawArc(RectF(left + mugW - mugW * 0.14f, top + mugH * 0.16f, left + mugW + mugW * 0.26f, top + mugH * 0.78f), -90f, 180f, false, paint)
                paint.style = Paint.Style.FILL

                // Mug cylindrical ceramic body
                val mugPath = Path().apply {
                    addRoundRect(RectF(left, top, left + mugW, top + mugH), mugW * 0.07f, mugW * 0.07f, Path.Direction.CW)
                }
                paint.shader = LinearGradient(left, top, left + mugW, top, intArrayOf(0xFFD5DAE3.toInt(), 0xFFFFFFFF.toInt(), 0xFFF4F6FA.toInt(), 0xFFC5CCD8.toInt()), floatArrayOf(0f, 0.28f, 0.72f, 1f), Shader.TileMode.CLAMP)
                canvas.drawPath(mugPath, paint)
                paint.shader = null

                // Artwork print area wrapped in cylindrical vertical strips
                val artLeft = left + mugW * 0.10f
                val artRight = left + mugW * 0.90f
                val artTop = top + mugH * 0.14f
                val artBottom = top + mugH * 0.86f
                val strips = 18
                for (i in 0 until strips) {
                    val t0 = i.toFloat() / strips
                    val t1 = (i + 1).toFloat() / strips
                    val curve0 = sin(t0 * Math.PI).toFloat() * mugH * 0.025f
                    val curve1 = sin(t1 * Math.PI).toFloat() * mugH * 0.025f
                    val sx0 = (t0 * artBitmap.width).roundToInt().coerceIn(0, artBitmap.width - 1)
                    val sx1 = (t1 * artBitmap.width).roundToInt().coerceIn(sx0 + 1, artBitmap.width)
                    val dx0 = artLeft + t0 * (artRight - artLeft)
                    val dx1 = artLeft + t1 * (artRight - artLeft)
                    canvas.drawBitmap(
                        artBitmap,
                        Rect(sx0, 0, sx1, artBitmap.height),
                        RectF(dx0, artTop + curve0, dx1, artBottom + curve1),
                        paint
                    )
                }
                // Cylindrical specular highlight & side shading
                canvas.save()
                canvas.clipPath(mugPath)
                paint.shader = LinearGradient(
                    left, top, left + mugW, top,
                    intArrayOf(Color.argb(95, 10, 14, 24), Color.argb(0, 0, 0, 0), Color.argb(85, 255, 255, 255), Color.argb(0, 0, 0, 0), Color.argb(115, 10, 14, 24)),
                    floatArrayOf(0f, 0.18f, 0.30f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(RectF(left, top, left + mugW, top + mugH), paint)
                paint.shader = null
                canvas.restore()
            }

            MockupTemplate.TOTE_BAG -> {
                val bagW = w * 0.48f
                val bagH = h * 0.62f
                val left = (w - bagW) * 0.5f
                val top = h * 0.30f

                // Woven cotton handles
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = bagW * 0.055f
                paint.color = 0xFFD9CDB8.toInt()
                canvas.drawArc(RectF(left + bagW * 0.24f, top - bagH * 0.36f, left + bagW * 0.76f, top + bagH * 0.26f), 180f, 180f, false, paint)
                paint.style = Paint.Style.FILL

                // Soft shadow
                paint.color = Color.argb(72, 18, 16, 12)
                paint.maskFilter = BlurMaskFilter(w * 0.032f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawRoundRect(RectF(left + 10f, top + 14f, left + bagW + 10f, top + bagH + 14f), 14f, 14f, paint)
                paint.maskFilter = null

                // Natural canvas bag body
                val bagRect = RectF(left, top, left + bagW, top + bagH)
                paint.shader = LinearGradient(left, top, left + bagW, top + bagH, 0xFFF3ECE0.toInt(), 0xFFDFD5C3.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRoundRect(bagRect, 14f, 14f, paint)
                paint.shader = null

                // Printed artwork center on tote
                val pLeft = left + bagW * 0.16f
                val pTop = top + bagH * 0.16f
                val pRight = left + bagW * 0.84f
                val pBottom = top + bagH * 0.80f
                drawBitmapCoverInQuad(canvas, artBitmap, pLeft, pTop, pRight, pTop, pRight, pBottom, pLeft, pBottom)

                // Soft fabric fold lighting overlay
                paint.shader = LinearGradient(left, top, left + bagW, top, intArrayOf(Color.argb(40, 40, 30, 20), Color.TRANSPARENT, Color.argb(32, 255, 255, 255), Color.argb(48, 40, 30, 20)), floatArrayOf(0f, 0.22f, 0.58f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRoundRect(bagRect, 14f, 14f, paint)
                paint.shader = null
            }

            MockupTemplate.BUSINESS_CARD -> {
                // Perspective-tilted floating hero card + subtle back stack card
                val tlX = w * 0.22f; val tlY = h * 0.24f
                val trX = w * 0.82f; val trY = h * 0.18f
                val brX = w * 0.78f; val brY = h * 0.76f
                val blX = w * 0.18f; val blY = h * 0.80f

                // Back shadow + card thickness edge
                val shadowPath = Path().apply {
                    moveTo(tlX + 14f, tlY + 28f); lineTo(trX + 14f, trY + 28f)
                    lineTo(brX + 14f, brY + 28f); lineTo(blX + 14f, blY + 28f); close()
                }
                paint.color = Color.argb(90, 10, 14, 28)
                paint.maskFilter = BlurMaskFilter(w * 0.038f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(shadowPath, paint)
                paint.maskFilter = null

                // Secondary stacked card underneath
                val backCard = Path().apply {
                    moveTo(tlX - 18f, tlY + 18f); lineTo(trX - 18f, trY + 18f)
                    lineTo(brX - 18f, brY + 18f); lineTo(blX - 18f, blY + 18f); close()
                }
                paint.color = 0xFFD9DEE8.toInt()
                canvas.drawPath(backCard, paint)

                // Perspective-warped front business card
                drawBitmapCoverInQuad(canvas, artBitmap, tlX, tlY, trX, trY, brX, brY, blX, blY)

                // Soft matte paper sheen across tilted plane
                val cardPath = Path().apply {
                    moveTo(tlX, tlY); lineTo(trX, trY); lineTo(brX, brY); lineTo(blX, blY); close()
                }
                paint.shader = LinearGradient(tlX, tlY, brX, brY, Color.argb(38, 255, 255, 255), Color.argb(36, 0, 0, 20), Shader.TileMode.CLAMP)
                canvas.drawPath(cardPath, paint)
                paint.shader = null
            }

            MockupTemplate.BILLBOARD -> {
                // Dusk skyline backdrop override for dramatic outdoor billboard look
                paint.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF1A2238.toInt(), 0xFF394A6D.toInt(), 0xFF6B5B7B.toInt()), floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.shader = null

                // Steel support pillar
                paint.color = 0xFF1F242D.toInt()
                canvas.drawRect(RectF(w * 0.45f, h * 0.66f, w * 0.55f, h), paint)

                // Perspective tilted billboard frame
                val tlX = w * 0.12f; val tlY = h * 0.14f
                val trX = w * 0.88f; val trY = h * 0.21f
                val brX = w * 0.86f; val brY = h * 0.70f
                val blX = w * 0.12f; val blY = h * 0.73f

                val framePath = Path().apply {
                    moveTo(tlX - 10f, tlY - 10f); lineTo(trX + 10f, trY - 10f)
                    lineTo(brX + 10f, brY + 12f); lineTo(blX - 10f, blY + 12f); close()
                }
                paint.color = 0xFF151821.toInt()
                canvas.drawPath(framePath, paint)

                drawBitmapCoverInQuad(canvas, artBitmap, tlX, tlY, trX, trY, brX, brY, blX, blY)

                // Top floodlight glow cones
                paint.shader = LinearGradient(w * 0.5f, tlY, w * 0.5f, blY, Color.argb(58, 255, 248, 220), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                val panelPath = Path().apply {
                    moveTo(tlX, tlY); lineTo(trX, trY); lineTo(brX, brY); lineTo(blX, blY); close()
                }
                canvas.drawPath(panelPath, paint)
                paint.shader = null
            }
        }

        artBitmap.recycle()
        return scene
    }

    private fun drawStudioBackdrop(canvas: Canvas, w: Float, h: Float, baseColor: Int) {
        val r = (baseColor ushr 16) and 0xFF
        val g = (baseColor ushr 8) and 0xFF
        val b = baseColor and 0xFF
        val lighter = Color.rgb(min(255, r + 24), min(255, g + 24), min(255, b + 24))
        val darker = Color.rgb(max(0, r - 34), max(0, g - 34), max(0, b - 34))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(w * 0.5f, h * 0.42f, max(w, h) * 0.75f, lighter, darker, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    private fun drawBitmapCoverInQuad(
        canvas: Canvas,
        bmp: Bitmap,
        tlX: Float, tlY: Float,
        trX: Float, trY: Float,
        brX: Float, brY: Float,
        blX: Float, blY: Float
    ) {
        val bw = bmp.width.toFloat().coerceAtLeast(1f)
        val bh = bmp.height.toFloat().coerceAtLeast(1f)
        val src = floatArrayOf(0f, 0f, bw, 0f, bw, bh, 0f, bh)
        val dst = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val matrix = Matrix()
        matrix.setPolyToPoly(src, 0, dst, 0, 4)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bmp, matrix, paint)
    }
}
