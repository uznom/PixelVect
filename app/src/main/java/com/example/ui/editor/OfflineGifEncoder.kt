package com.example.ui.editor

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.PriorityQueue
import kotlin.math.ln
import kotlin.math.max

/**
 * Pure-Kotlin 100% offline Animated GIF89a encoder with adaptive Median-Cut 256-color palette
 * quantization, Floyd-Steinberg error-diffusion dithering, Netscape 2.0 loop extension,
 * Graphic Control Extension frame delays, and full LZW variable-bit-width compression.
 */
object OfflineGifEncoder {

    /**
     * Encodes [frames] (all resized/assumed same dimensions as first frame) into a valid GIF89a byte stream.
     */
    fun encode(
        frames: List<Bitmap>,
        delayMs: Int = 450,
        loopForever: Boolean = true
    ): ByteArray = encodeWithFrameDelays(
        frames = frames,
        frameDelaysMs = List(frames.size) { delayMs },
        loopForever = loopForever,
        crossFadeSteps = 0
    )

    /**
     * Encodes [frames] with individual per-frame durations [frameDelaysMs] and optional
     * [crossFadeSteps] smooth cross-fade tween frames between consecutive artboards.
     */
    fun encodeWithFrameDelays(
        frames: List<Bitmap>,
        frameDelaysMs: List<Int>,
        loopForever: Boolean = true,
        crossFadeSteps: Int = 0,
        orderedDither: Boolean = false
    ): ByteArray {
        val validFrames = frames.filter { !it.isRecycled && it.width > 0 && it.height > 0 }
        if (validFrames.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream()
        val width = validFrames.first().width.coerceIn(1, 65535)
        val height = validFrames.first().height.coerceIn(1, 65535)

        // Normalize all source frames to (width, height) pixel arrays first so Median-Cut learns the true global palette
        val normalizedPixels = validFrames.map { frame ->
            val scaled = if (frame.width == width && frame.height == height) {
                null
            } else {
                Bitmap.createScaledBitmap(frame, width, height, true)
            }
            val src = scaled ?: frame
            val px = IntArray(width * height)
            try {
                src.getPixels(px, 0, width, 0, 0, width, height)
            } finally {
                if (scaled != null && !scaled.isRecycled) scaled.recycle()
            }
            px
        }

        val palette = buildMedianCut256Palette(normalizedPixels)
        val paletteRgb = IntArray(256) { i ->
            val r = palette[i * 3].toInt() and 0xFF
            val g = palette[i * 3 + 1].toInt() and 0xFF
            val b = palette[i * 3 + 2].toInt() and 0xFF
            (r shl 16) or (g shl 8) or b
        }
        val lutCache = IntArray(32768) { -1 }

        // 1. Header: GIF89a
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))

        // 2. Logical Screen Descriptor (Global Color Table Flag=1, ColorRes=7, Size=7 => 256 colors)
        writeShortLE(out, width)
        writeShortLE(out, height)
        out.write(0xF7)
        out.write(0x00)
        out.write(0x00)

        // 3. Global Color Table (256 * 3 = 768 bytes)
        out.write(palette)

        // 4. Netscape 2.0 Application Extension (for looping multi-frame GIFs)
        if (loopForever) {
            out.write(0x21)
            out.write(0xFF)
            out.write(11)
            out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            out.write(3)
            out.write(1)
            writeShortLE(out, 0)
            out.write(0)
        }

        val indexed = ByteArray(width * height)
        val blendBuf = if (crossFadeSteps > 0 && normalizedPixels.size > 1) IntArray(width * height) else null

        fun writeSingleFrame(pixels: IntArray, delayMs: Int) {
            if (orderedDither) {
                val nativeOk = com.example.nativecore.NativePixelVectBridge.tryQuantizeOrderedBayer(
                    pixels, width, height, paletteRgb, indexed
                )
                if (!nativeOk) {
                    quantizeOrderedBayerFallback(pixels, width, height, paletteRgb, lutCache, indexed)
                }
            } else {
                quantizeFloydSteinberg(pixels, width, height, paletteRgb, lutCache, indexed)
            }
            val delayCs = (delayMs / 10).coerceIn(2, 65535)
            out.write(0x21)
            out.write(0xF9)
            out.write(4)
            out.write(0x04)
            writeShortLE(out, delayCs)
            out.write(0x00)
            out.write(0x00)

            out.write(0x2C)
            writeShortLE(out, 0)
            writeShortLE(out, 0)
            writeShortLE(out, width)
            writeShortLE(out, height)
            out.write(0x00)
            writeLzwData(out, indexed, minCodeSize = 8)
        }

        val clampedTween = crossFadeSteps.coerceIn(0, 4)
        for (i in normalizedPixels.indices) {
            val durMs = frameDelaysMs.getOrElse(i) { 450 }.coerceIn(60, 10000)
            writeSingleFrame(normalizedPixels[i], durMs)
            if (clampedTween > 0 && normalizedPixels.size > 1 && blendBuf != null) {
                val nextIdx = (i + 1) % normalizedPixels.size
                if (!loopForever && i == normalizedPixels.lastIndex) continue
                val curPx = normalizedPixels[i]
                val nxtPx = normalizedPixels[nextIdx]
                for (step in 1..clampedTween) {
                    val alpha = step.toFloat() / (clampedTween + 1)
                    val inv = 1f - alpha
                    for (p in blendBuf.indices) {
                        val c0 = curPx[p]
                        val c1 = nxtPx[p]
                        val r = (((c0 ushr 16) and 0xFF) * inv + ((c1 ushr 16) and 0xFF) * alpha).toInt().coerceIn(0, 255)
                        val g = (((c0 ushr 8) and 0xFF) * inv + ((c1 ushr 8) and 0xFF) * alpha).toInt().coerceIn(0, 255)
                        val b = ((c0 and 0xFF) * inv + (c1 and 0xFF) * alpha).toInt().coerceIn(0, 255)
                        blendBuf[p] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    writeSingleFrame(blendBuf, 70)
                }
            }
        }

        // 8. GIF Trailer
        out.write(0x3B)
        return out.toByteArray()
    }

    private class ColorBin(
        val r: Int,
        val g: Int,
        val b: Int,
        val count: Int
    )

    private class ColorBox(val bins: List<ColorBin>) {
        val minR: Int
        val maxR: Int
        val minG: Int
        val maxG: Int
        val minB: Int
        val maxB: Int
        val totalCount: Long
        val priority: Double

        init {
            var loR = 255; var hiR = 0
            var loG = 255; var hiG = 0
            var loB = 255; var hiB = 0
            var total = 0L
            for (bin in bins) {
                if (bin.r < loR) loR = bin.r
                if (bin.r > hiR) hiR = bin.r
                if (bin.g < loG) loG = bin.g
                if (bin.g > hiG) hiG = bin.g
                if (bin.b < loB) loB = bin.b
                if (bin.b > hiB) hiB = bin.b
                total += bin.count
            }
            minR = loR; maxR = hiR
            minG = loG; maxG = hiG
            minB = loB; maxB = hiB
            totalCount = total
            val span = max(max(hiR - loR, hiG - loG), hiB - loB)
            priority = if (bins.size <= 1 || span == 0) 0.0 else span * ln(total.toDouble() + 2.0)
        }

        fun canSplit(): Boolean = bins.size > 1 && priority > 0.0

        fun split(): Pair<ColorBox, ColorBox> {
            val spanR = maxR - minR
            val spanG = maxG - minG
            val spanB = maxB - minB
            val sorted = when {
                spanG >= spanR && spanG >= spanB -> bins.sortedBy { it.g }
                spanR >= spanB -> bins.sortedBy { it.r }
                else -> bins.sortedBy { it.b }
            }
            val half = totalCount / 2L
            var acc = 0L
            var splitIdx = 1
            for (i in 0 until sorted.lastIndex) {
                acc += sorted[i].count
                if (acc >= half) {
                    splitIdx = (i + 1).coerceIn(1, sorted.lastIndex)
                    break
                }
            }
            return ColorBox(sorted.subList(0, splitIdx)) to ColorBox(sorted.subList(splitIdx, sorted.size))
        }

        fun averageRgb(): Triple<Int, Int, Int> {
            var sr = 0L; var sg = 0L; var sb = 0L; var sc = 0L
            for (bin in bins) {
                val c = bin.count.toLong()
                sr += bin.r * c
                sg += bin.g * c
                sb += bin.b * c
                sc += c
            }
            if (sc <= 0L) return Triple(0, 0, 0)
            return Triple(
                (sr / sc).toInt().coerceIn(0, 255),
                (sg / sc).toInt().coerceIn(0, 255),
                (sb / sc).toInt().coerceIn(0, 255)
            )
        }
    }

    /**
     * Adaptive 256-color Median-Cut palette builder operating on a 15-bit RGB histogram across all frames.
     */
    internal fun buildMedianCut256Palette(framePixelsList: List<IntArray>): ByteArray {
        val totalPixels = framePixelsList.sumOf { it.size }.coerceAtLeast(1)
        val stride = max(1, totalPixels / 28_000)

        if (com.example.nativecore.NativePixelVectBridge.isNativeAvailable && framePixelsList.isNotEmpty()) {
            val sampled = ArrayList<Int>(minOf(totalPixels, 30_000))
            for (pixels in framePixelsList) {
                var i = 0
                while (i < pixels.size) {
                    sampled.add(pixels[i])
                    i += stride
                }
            }
            val palOut = ByteArray(768)
            if (sampled.isNotEmpty() && com.example.nativecore.NativePixelVectBridge.tryBuildMedianCut256Palette(
                    sampled.toIntArray(), palOut
                )
            ) {
                return palOut
            }
        }

        val histCount = IntArray(32768)
        val histR = LongArray(32768)
        val histG = LongArray(32768)
        val histB = LongArray(32768)

        for (pixels in framePixelsList) {
            var i = 0
            while (i < pixels.size) {
                val px = pixels[i]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val key = ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)
                histCount[key]++
                histR[key] += r
                histG[key] += g
                histB[key] += b
                i += stride
            }
        }

        val bins = ArrayList<ColorBin>(4096)
        for (k in 0 until 32768) {
            val c = histCount[k]
            if (c > 0) {
                bins.add(
                    ColorBin(
                        r = (histR[k] / c).toInt().coerceIn(0, 255),
                        g = (histG[k] / c).toInt().coerceIn(0, 255),
                        b = (histB[k] / c).toInt().coerceIn(0, 255),
                        count = c
                    )
                )
            }
        }

        val pal = ByteArray(256 * 3)
        if (bins.isEmpty()) return pal

        val pq = PriorityQueue<ColorBox>(256) { a, b -> b.priority.compareTo(a.priority) }
        pq.add(ColorBox(bins))

        while (pq.size < 256) {
            val top = pq.peek() ?: break
            if (!top.canSplit()) break
            pq.poll()
            val (left, right) = top.split()
            pq.add(left)
            pq.add(right)
        }

        var idx = 0
        for (box in pq) {
            if (idx >= 256) break
            val (r, g, b) = box.averageRgb()
            pal[idx * 3] = r.toByte()
            pal[idx * 3 + 1] = g.toByte()
            pal[idx * 3 + 2] = b.toByte()
            idx++
        }
        return pal
    }

    private fun findNearestPaletteIndex(r: Int, g: Int, b: Int, paletteRgb: IntArray, lutCache: IntArray): Int {
        val cr = r.coerceIn(0, 255)
        val cg = g.coerceIn(0, 255)
        val cb = b.coerceIn(0, 255)
        val key = ((cr ushr 3) shl 10) or ((cg ushr 3) shl 5) or (cb ushr 3)
        val cached = lutCache[key]
        if (cached >= 0) return cached

        var bestIdx = 0
        var bestDist = Int.MAX_VALUE
        for (i in 0 until 256) {
            val rgb = paletteRgb[i]
            val pr = (rgb ushr 16) and 0xFF
            val pg = (rgb ushr 8) and 0xFF
            val pb = rgb and 0xFF
            val dr = cr - pr
            val dg = cg - pg
            val db = cb - pb
            // Perceptually weighted squared distance (green > red > blue sensitivity)
            val d = 2 * dr * dr + 4 * dg * dg + db * db
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
                if (d == 0) break
            }
        }
        lutCache[key] = bestIdx
        return bestIdx
    }

    private val BAYER_4X4 = intArrayOf(
        0, 8, 2, 10,
        12, 4, 14, 6,
        3, 11, 1, 9,
        15, 7, 13, 5
    )

    internal fun quantizeOrderedBayerFallback(
        pixels: IntArray,
        width: Int,
        height: Int,
        paletteRgb: IntArray,
        lutCache: IntArray,
        outIndices: ByteArray
    ) {
        val spread = 20
        for (y in 0 until height) {
            val row = y * width
            val by = (y and 3) shl 2
            for (x in 0 until width) {
                val i = row + x
                val px = pixels[i]
                val bias = ((BAYER_4X4[by or (x and 3)] - 8) * spread) / 16
                val r = (((px ushr 16) and 0xFF) + bias).coerceIn(0, 255)
                val g = (((px ushr 8) and 0xFF) + bias).coerceIn(0, 255)
                val b = ((px and 0xFF) + bias).coerceIn(0, 255)
                outIndices[i] = findNearestPaletteIndex(r, g, b, paletteRgb, lutCache).toByte()
            }
        }
    }

    /**
     * Quantizes [pixels] to [paletteRgb] using Floyd-Steinberg error-diffusion dithering for
     * smooth, banding-free gradients and photography.
     * Dispatches to Rust native core when bundled, otherwise reuses pooled error buffers.
     */
    internal fun quantizeFloydSteinberg(
        pixels: IntArray,
        width: Int,
        height: Int,
        paletteRgb: IntArray,
        lutCache: IntArray,
        outIndices: ByteArray
    ) {
        if (com.example.nativecore.NativePixelVectBridge.tryQuantizeFloydSteinberg(
                pixels, width, height, paletteRgb, outIndices
            )
        ) {
            return
        }

        val total = width * height
        val rBuf = com.example.ui.canvas.StudioMemoryPool.obtainIntArray(total)
        val gBuf = com.example.ui.canvas.StudioMemoryPool.obtainIntArray(total)
        val bBuf = com.example.ui.canvas.StudioMemoryPool.obtainIntArray(total)
        try {
            for (i in 0 until total) {
                val px = pixels[i]
                rBuf[i] = (px ushr 16) and 0xFF
                gBuf[i] = (px ushr 8) and 0xFF
                bBuf[i] = px and 0xFF
            }

            for (y in 0 until height) {
                val row = y * width
                val hasNextRow = y + 1 < height
                val nextRow = (y + 1) * width
                for (x in 0 until width) {
                    val i = row + x
                    val oldR = rBuf[i].coerceIn(0, 255)
                    val oldG = gBuf[i].coerceIn(0, 255)
                    val oldB = bBuf[i].coerceIn(0, 255)

                    val palIdx = findNearestPaletteIndex(oldR, oldG, oldB, paletteRgb, lutCache)
                    outIndices[i] = palIdx.toByte()

                    val chosen = paletteRgb[palIdx]
                    val errR = (oldR - ((chosen ushr 16) and 0xFF)).coerceIn(-64, 64)
                    val errG = (oldG - ((chosen ushr 8) and 0xFF)).coerceIn(-64, 64)
                    val errB = (oldB - (chosen and 0xFF)).coerceIn(-64, 64)

                    if (x + 1 < width) {
                        val ri = i + 1
                        rBuf[ri] += (errR * 7) shr 4
                        gBuf[ri] += (errG * 7) shr 4
                        bBuf[ri] += (errB * 7) shr 4
                    }
                    if (hasNextRow) {
                        if (x > 0) {
                            val bl = nextRow + x - 1
                            rBuf[bl] += (errR * 3) shr 4
                            gBuf[bl] += (errG * 3) shr 4
                            bBuf[bl] += (errB * 3) shr 4
                        }
                        val bm = nextRow + x
                        rBuf[bm] += (errR * 5) shr 4
                        gBuf[bm] += (errG * 5) shr 4
                        bBuf[bm] += (errB * 5) shr 4
                        if (x + 1 < width) {
                            val br = nextRow + x + 1
                            rBuf[br] += errR shr 4
                            gBuf[br] += errG shr 4
                            bBuf[br] += errB shr 4
                        }
                    }
                }
            }
        } finally {
            com.example.ui.canvas.StudioMemoryPool.recycleIntArray(rBuf)
            com.example.ui.canvas.StudioMemoryPool.recycleIntArray(gBuf)
            com.example.ui.canvas.StudioMemoryPool.recycleIntArray(bBuf)
        }
    }

    private fun writeLzwData(out: OutputStream, indices: ByteArray, minCodeSize: Int) {
        com.example.nativecore.NativePixelVectBridge.tryEncodeGifLzw(indices, minCodeSize)?.let { nativeLzw ->
            out.write(nativeLzw)
            return
        }

        out.write(minCodeSize)
        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1

        // Hash table for (prefix << 8 | k) -> code (prime size 5003)
        val tableSize = 5003
        val keys = IntArray(tableSize) { -1 }
        val vals = IntArray(tableSize)

        var codeSize = minCodeSize + 1
        var nextCode = eoiCode + 1
        var curBitBuf = 0
        var curBitCount = 0

        val subBlock = ByteArray(255)
        var subLen = 0

        fun flushSubBlock() {
            if (subLen > 0) {
                out.write(subLen)
                out.write(subBlock, 0, subLen)
                subLen = 0
            }
        }

        fun emitCode(code: Int) {
            curBitBuf = curBitBuf or (code shl curBitCount)
            curBitCount += codeSize
            while (curBitCount >= 8) {
                subBlock[subLen++] = (curBitBuf and 0xFF).toByte()
                curBitBuf = curBitBuf ushr 8
                curBitCount -= 8
                if (subLen == 255) flushSubBlock()
            }
        }

        fun resetDict() {
            keys.fill(-1)
            codeSize = minCodeSize + 1
            nextCode = eoiCode + 1
        }

        emitCode(clearCode)
        if (indices.isEmpty()) {
            emitCode(eoiCode)
            if (curBitCount > 0) {
                subBlock[subLen++] = (curBitBuf and 0xFF).toByte()
            }
            flushSubBlock()
            out.write(0)
            return
        }

        var prefix = indices[0].toInt() and 0xFF
        for (i in 1 until indices.size) {
            val k = indices[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            var slot = ((key * 2654435761L).toInt() and 0x7FFFFFFF) % tableSize
            var found = -1
            while (keys[slot] != -1) {
                if (keys[slot] == key) {
                    found = vals[slot]
                    break
                }
                slot = (slot + 1) % tableSize
            }
            if (found != -1) {
                prefix = found
            } else {
                emitCode(prefix)
                if (nextCode < 4096) {
                    keys[slot] = key
                    vals[slot] = nextCode
                    if (nextCode == (1 shl codeSize) && codeSize < 12) {
                        codeSize++
                    }
                    nextCode++
                } else {
                    emitCode(clearCode)
                    resetDict()
                }
                prefix = k
            }
        }
        emitCode(prefix)
        emitCode(eoiCode)
        if (curBitCount > 0) {
            subBlock[subLen++] = (curBitBuf and 0xFF).toByte()
        }
        flushSubBlock()
        out.write(0) // Block terminator
    }

    private fun writeShortLE(out: OutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
    }
}
