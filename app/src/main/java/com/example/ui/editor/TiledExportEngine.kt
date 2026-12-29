package com.example.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.ArtboardPage
import com.example.ui.canvas.StudioMemoryPool
import com.example.ui.canvas.VectorDrawingEngine
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Low-RAM 4K+ Tiled Streaming PNG & Pro Print Export Engine.
 *
 * Instead of allocating a single full-resolution `ARGB_8888` Bitmap (e.g. 64–128 MB at 4K–6K),
 * renders the artboard in bounded horizontal strips (~4–8 MB peak bitmap RAM), embeds physical
 * DPI metadata (`pHYs` chunk, e.g. 300 DPI for print), optionally applies press-gamut CMYK
 * soft-proofing and registration crop marks + bleed margins, and streams DEFLATE-compressed
 * `IDAT` chunks directly to the output stream.
 */
object TiledExportEngine {

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )
    private const val IDAT_CHUNK_TARGET_BYTES = 64 * 1024

    data class PrintExportConfig(
        val dpi: Int = 300,
        val includeCropMarks: Boolean = false,
        val bleedPx: Float = 12f,
        val cmykSoftProof: Boolean = false,
        val maxStripBytes: Int = 8 * 1024 * 1024
    )

    data class TiledExportStats(
        val outputWidth: Int,
        val outputHeight: Int,
        val stripHeight: Int,
        val stripCount: Int,
        val peakStripBytes: Long,
        val dpi: Int,
        val includesCropMarks: Boolean,
        val cmykSoftProof: Boolean
    )

    /**
     * Computes a safe horizontal strip height so the reusable strip bitmap never exceeds
     * [maxStripBytes] (default 8 MB, capped at 256px tall so 4K uses <= 4 MB per strip).
     */
    fun computeSafeStripHeight(
        outputWidth: Int,
        outputHeight: Int,
        maxStripBytes: Int = 8 * 1024 * 1024
    ): Int {
        val safeW = outputWidth.coerceAtLeast(1)
        val safeH = outputHeight.coerceAtLeast(1)
        val bytesPerRow = safeW.toLong() * 4L
        val maxRowsByRam = (maxStripBytes.coerceAtLeast(64 * 1024).toLong() / bytesPerRow)
            .toInt()
            .coerceIn(16, 256)
        return min(safeH, maxRowsByRam).coerceAtLeast(1)
    }

    /**
     * Builds a coated-paper CMYK press gamut soft-proof [ColorMatrixColorFilter]
     * (gently compresses out-of-gamut neon saturation, lifts ink black point, subtle warm paper cast).
     */
    fun buildCmykSoftProofColorFilter(): ColorMatrixColorFilter {
        val sat = ColorMatrix().apply { setSaturation(0.84f) }
        val paperPress = ColorMatrix(
            floatArrayOf(
                0.96f, 0.01f, 0.00f, 0f, 6f,
                0.00f, 0.95f, 0.01f, 0f, 6f,
                0.00f, 0.01f, 0.91f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        sat.postConcat(paperPress)
        return ColorMatrixColorFilter(sat)
    }

    /**
     * Zero-extra-bitmap pixel-level CMYK gamut soft-proof filter matching [buildCmykSoftProofColorFilter].
     */
    fun applyCmykSoftProofInPlace(pixels: IntArray, count: Int = pixels.size) {
        val limit = count.coerceIn(0, pixels.size)
        for (i in 0 until limit) {
            val px = pixels[i]
            val a = px ushr 24
            if (a == 0) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF

            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val sr = luma + (r - luma) * 0.84f
            val sg = luma + (g - luma) * 0.84f
            val sb = luma + (b - luma) * 0.84f

            val nr = (sr * 0.96f + sg * 0.01f + 6f).roundToInt().coerceIn(0, 255)
            val ng = (sg * 0.95f + sb * 0.01f + 6f).roundToInt().coerceIn(0, 255)
            val nb = (sg * 0.01f + sb * 0.91f + 8f).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
    }

    /**
     * Draws press-ready corner crop marks and 4-edge registration crosshairs around the trim box.
     */
    fun drawPrintCropMarks(
        canvas: Canvas,
        trimLeft: Float,
        trimTop: Float,
        trimRight: Float,
        trimBottom: Float,
        bleed: Float,
        scale: Float = 1f
    ) {
        val strokeW = (1.1f * scale).coerceAtLeast(1f)
        val gap = (bleed.coerceAtLeast(2f) + 4f * scale)
        val markLen = (18f * scale).coerceAtLeast(8f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = strokeW
        }

        // Top-Left
        canvas.drawLine(trimLeft - gap - markLen, trimTop, trimLeft - gap, trimTop, paint)
        canvas.drawLine(trimLeft, trimTop - gap - markLen, trimLeft, trimTop - gap, paint)
        // Top-Right
        canvas.drawLine(trimRight + gap, trimTop, trimRight + gap + markLen, trimTop, paint)
        canvas.drawLine(trimRight, trimTop - gap - markLen, trimRight, trimTop - gap, paint)
        // Bottom-Left
        canvas.drawLine(trimLeft - gap - markLen, trimBottom, trimLeft - gap, trimBottom, paint)
        canvas.drawLine(trimLeft, trimBottom + gap, trimLeft, trimBottom + gap + markLen, paint)
        // Bottom-Right
        canvas.drawLine(trimRight + gap, trimBottom, trimRight + gap + markLen, trimBottom, paint)
        canvas.drawLine(trimRight, trimBottom + gap, trimRight, trimBottom + gap + markLen, paint)

        // Registration crosshairs centered on all 4 edges
        val midX = (trimLeft + trimRight) * 0.5f
        val midY = (trimTop + trimBottom) * 0.5f
        val r = (5f * scale).coerceAtLeast(3f)
        val regOffset = gap + markLen * 0.5f
        val centers = arrayOf(
            midX to (trimTop - regOffset),
            midX to (trimBottom + regOffset),
            (trimLeft - regOffset) to midY,
            (trimRight + regOffset) to midY
        )
        for ((cx, cy) in centers) {
            canvas.drawCircle(cx, cy, r, paint)
            canvas.drawLine(cx - r * 1.5f, cy, cx + r * 1.5f, cy, paint)
            canvas.drawLine(cx, cy - r * 1.5f, cx, cy + r * 1.5f, paint)
        }
    }

    /**
     * Streams a complete RFC-2083 32-bit RGBA PNG (with embedded `pHYs` DPI metadata) directly
     * into [output] by rendering horizontal strips into one reusable low-RAM bitmap.
     */
    fun encodeTiledPngToStream(
        context: Context,
        page: ArtboardPage,
        scale: Float,
        transparentBg: Boolean,
        printConfig: PrintExportConfig = PrintExportConfig(),
        output: OutputStream,
        onProgress: (Float) -> Unit = {}
    ): TiledExportStats {
        val safeScale = scale.coerceAtLeast(0.1f)
        val artW = (page.width * safeScale).roundToInt().coerceAtLeast(1)
        val artH = (page.height * safeScale).roundToInt().coerceAtLeast(1)

        val bleedScaled = if (printConfig.includeCropMarks) {
            printConfig.bleedPx.coerceIn(0f, 72f) * safeScale
        } else 0f
        val marginOut = if (printConfig.includeCropMarks) {
            (bleedScaled + 28f * safeScale).roundToInt().coerceAtLeast(16)
        } else 0

        val totalW = artW + marginOut * 2
        val totalH = artH + marginOut * 2
        val stripH = computeSafeStripHeight(totalW, totalH, printConfig.maxStripBytes)
        val stripCount = (totalH + stripH - 1) / stripH

        val drawingEngine = VectorDrawingEngine(context, isHighResExportPass = true)
        val pageBg = if (transparentBg && !printConfig.includeCropMarks) {
            ArtboardBackgroundType.TRANSPARENT
        } else {
            page.backgroundType
        }

        var stripBmp: Bitmap? = null
        var stripPixels: IntArray? = null
        var deflater: Deflater? = null

        try {
            val bmp = Bitmap.createBitmap(totalW, stripH, Bitmap.Config.ARGB_8888).also { stripBmp = it }
            val stripCanvas = Canvas(bmp)
            val pixels = StudioMemoryPool.obtainIntArray(totalW * stripH).also { stripPixels = it }
            val rowBytes = totalW * 4
            val scanlineStride = 1 + rowBytes
            val prevRowRgba = ByteArray(rowBytes)
            val curRowRgba = ByteArray(rowBytes)
            val scanlineBuf = ByteArray(scanlineStride)
            val nativeFilteredStrip = if (com.example.nativecore.NativePixelVectBridge.isNativeAvailable) {
                ByteArray(scanlineStride * stripH)
            } else null
            val deflateBuf = ByteArray(16 * 1024)
            val idatAccumulator = ByteArrayOutputStream(IDAT_CHUNK_TARGET_BYTES + 16 * 1024)
            val activeDeflater = Deflater(Deflater.DEFAULT_COMPRESSION).also { deflater = it }

            fun drainDeflater(finish: Boolean) {
                if (finish) activeDeflater.finish()
                while (true) {
                    val written = activeDeflater.deflate(deflateBuf)
                    if (written > 0) {
                        idatAccumulator.write(deflateBuf, 0, written)
                        if (idatAccumulator.size() >= IDAT_CHUNK_TARGET_BYTES) {
                            writePngChunk(output, "IDAT", idatAccumulator.toByteArray())
                            idatAccumulator.reset()
                        }
                    } else {
                        if (finish && !activeDeflater.finished()) continue
                        break
                    }
                }
                if (finish && idatAccumulator.size() > 0) {
                    writePngChunk(output, "IDAT", idatAccumulator.toByteArray())
                    idatAccumulator.reset()
                }
            }

            // 1. PNG Signature
            output.write(PNG_SIGNATURE)

            // 2. IHDR (8-bit truecolor + alpha, non-interlaced)
            val ihdr = ByteArray(13)
            putIntBE(ihdr, 0, totalW)
            putIntBE(ihdr, 4, totalH)
            ihdr[8] = 8 // bit depth
            ihdr[9] = 6 // color type RGBA
            ihdr[10] = 0 // compression
            ihdr[11] = 0 // filter
            ihdr[12] = 0 // interlace
            writePngChunk(output, "IHDR", ihdr)

            // 3. pHYs physical pixel density chunk (meters)
            val safeDpi = printConfig.dpi.coerceIn(72, 1200)
            val pxPerMeter = (safeDpi / 0.0254).roundToInt().coerceAtLeast(1)
            val phys = ByteArray(9)
            putIntBE(phys, 0, pxPerMeter)
            putIntBE(phys, 4, pxPerMeter)
            phys[8] = 1 // unit = meter
            writePngChunk(output, "pHYs", phys)

            // 4. Render & stream each horizontal strip
            var stripY = 0
            var stripIndex = 0
            while (stripY < totalH) {
                val curH = min(stripH, totalH - stripY)
                if (printConfig.includeCropMarks) {
                    stripCanvas.drawColor(Color.WHITE, PorterDuff.Mode.SRC)
                } else {
                    stripCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                }

                // Clip & translate artboard into this strip
                stripCanvas.save()
                if (printConfig.includeCropMarks) {
                    val bleedL = (marginOut - bleedScaled).coerceAtLeast(0f)
                    val bleedT = (marginOut - bleedScaled - stripY).coerceAtLeast(0f)
                    val bleedR = (marginOut + artW + bleedScaled).coerceAtMost(totalW.toFloat())
                    val bleedB = (marginOut + artH + bleedScaled - stripY).coerceAtMost(curH.toFloat())
                    if (bleedR > bleedL && bleedB > bleedT) {
                        stripCanvas.clipRect(bleedL, bleedT, bleedR, bleedB)
                    }
                }
                stripCanvas.translate(marginOut.toFloat(), (marginOut - stripY).toFloat())
                stripCanvas.scale(safeScale, safeScale)
                drawingEngine.drawArtboardBackground(
                    canvas = stripCanvas,
                    width = page.width,
                    height = page.height,
                    bgType = pageBg,
                    color = page.backgroundColor,
                    colorEnd = page.backgroundColorEnd,
                    gradientAngle = page.gradientAngle,
                    imageUri = page.backgroundImageUri,
                    drawCheckerboard = false
                )
                drawingEngine.render(stripCanvas, page.layers, emptySet(), safeScale, ToolType.SELECT)
                stripCanvas.restore()

                if (printConfig.includeCropMarks) {
                    stripCanvas.save()
                    stripCanvas.translate(0f, -stripY.toFloat())
                    drawPrintCropMarks(
                        canvas = stripCanvas,
                        trimLeft = marginOut.toFloat(),
                        trimTop = marginOut.toFloat(),
                        trimRight = (marginOut + artW).toFloat(),
                        trimBottom = (marginOut + artH).toFloat(),
                        bleed = bleedScaled,
                        scale = safeScale
                    )
                    stripCanvas.restore()
                }

                bmp.getPixels(pixels, 0, totalW, 0, 0, totalW, curH)

                val usedNativeFilter = nativeFilteredStrip != null &&
                    com.example.nativecore.NativePixelVectBridge.tryFilterPngStripAdaptive(
                        pixels = pixels,
                        width = totalW,
                        height = curH,
                        cmykSoftProof = printConfig.cmykSoftProof,
                        prevRowRgbaInOut = prevRowRgba,
                        outFiltered = nativeFilteredStrip
                    )

                if (usedNativeFilter) {
                    activeDeflater.setInput(nativeFilteredStrip, 0, curH * scanlineStride)
                    drainDeflater(finish = false)
                } else {
                    if (printConfig.cmykSoftProof) {
                        applyCmykSoftProofInPlace(pixels, totalW * curH)
                    }
                    // Adaptive Sub/Up/Paeth PNG scanline filtering in Kotlin fallback (15-35% smaller PNGs)
                    for (row in 0 until curH) {
                        val rowOff = row * totalW
                        var dst = 0
                        for (x in 0 until totalW) {
                            val px = pixels[rowOff + x]
                            curRowRgba[dst] = ((px ushr 16) and 0xFF).toByte()
                            curRowRgba[dst + 1] = ((px ushr 8) and 0xFF).toByte()
                            curRowRgba[dst + 2] = (px and 0xFF).toByte()
                            curRowRgba[dst + 3] = ((px ushr 24) and 0xFF).toByte()
                            dst += 4
                        }
                        writeAdaptiveFilteredScanline(curRowRgba, prevRowRgba, rowBytes, scanlineBuf)
                        System.arraycopy(curRowRgba, 0, prevRowRgba, 0, rowBytes)
                        activeDeflater.setInput(scanlineBuf)
                        drainDeflater(finish = false)
                    }
                }

                stripY += curH
                stripIndex++
                onProgress((stripIndex.toFloat() / stripCount.coerceAtLeast(1)).coerceIn(0f, 1f))
            }

            // 5. Finalize IDAT & write IEND
            drainDeflater(finish = true)
            writePngChunk(output, "IEND", ByteArray(0))
            output.flush()

            return TiledExportStats(
                outputWidth = totalW,
                outputHeight = totalH,
                stripHeight = stripH,
                stripCount = stripCount,
                peakStripBytes = totalW.toLong() * stripH.toLong() * 4L,
                dpi = safeDpi,
                includesCropMarks = printConfig.includeCropMarks,
                cmykSoftProof = printConfig.cmykSoftProof
            )
        } finally {
            deflater?.end()
            StudioMemoryPool.recycleIntArray(stripPixels)
            stripBmp?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun paethPredictor(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = kotlin.math.abs(p - a)
        val pb = kotlin.math.abs(p - b)
        val pc = kotlin.math.abs(p - c)
        return when {
            pa <= pb && pa <= pc -> a
            pb <= pc -> b
            else -> c
        }
    }

    /**
     * Selects the minimum-SAD RFC-2083 scanline predictor (None=0, Sub=1, Up=2, Paeth=4)
     * and writes `[filterType, filteredBytes...]` into [outScanline].
     */
    internal fun writeAdaptiveFilteredScanline(
        curRow: ByteArray,
        prevRow: ByteArray,
        rowBytes: Int,
        outScanline: ByteArray
    ): Int {
        var sadNone = 0L
        var sadSub = 0L
        var sadUp = 0L
        var sadPaeth = 0L

        for (i in 0 until rowBytes) {
            val x = curRow[i].toInt() and 0xFF
            val a = if (i >= 4) curRow[i - 4].toInt() and 0xFF else 0
            val b = prevRow[i].toInt() and 0xFF
            val c = if (i >= 4) prevRow[i - 4].toInt() and 0xFF else 0

            sadNone += kotlin.math.abs(x.toByte().toInt())
            sadSub += kotlin.math.abs(((x - a) and 0xFF).toByte().toInt())
            sadUp += kotlin.math.abs(((x - b) and 0xFF).toByte().toInt())
            sadPaeth += kotlin.math.abs(((x - paethPredictor(a, b, c)) and 0xFF).toByte().toInt())
        }

        var bestType = 0
        var bestSad = sadNone
        if (sadSub < bestSad) { bestSad = sadSub; bestType = 1 }
        if (sadUp < bestSad) { bestSad = sadUp; bestType = 2 }
        if (sadPaeth < bestSad) { bestType = 4 }

        outScanline[0] = bestType.toByte()
        when (bestType) {
            0 -> System.arraycopy(curRow, 0, outScanline, 1, rowBytes)
            1 -> {
                for (i in 0 until rowBytes) {
                    val x = curRow[i].toInt() and 0xFF
                    val a = if (i >= 4) curRow[i - 4].toInt() and 0xFF else 0
                    outScanline[i + 1] = ((x - a) and 0xFF).toByte()
                }
            }
            2 -> {
                for (i in 0 until rowBytes) {
                    val x = curRow[i].toInt() and 0xFF
                    val b = prevRow[i].toInt() and 0xFF
                    outScanline[i + 1] = ((x - b) and 0xFF).toByte()
                }
            }
            else -> {
                for (i in 0 until rowBytes) {
                    val x = curRow[i].toInt() and 0xFF
                    val a = if (i >= 4) curRow[i - 4].toInt() and 0xFF else 0
                    val b = prevRow[i].toInt() and 0xFF
                    val c = if (i >= 4) prevRow[i - 4].toInt() and 0xFF else 0
                    outScanline[i + 1] = ((x - paethPredictor(a, b, c)) and 0xFF).toByte()
                }
            }
        }
        return bestType
    }

    private fun writePngChunk(out: OutputStream, typeAscii: String, data: ByteArray) {
        val lenBytes = ByteArray(4)
        putIntBE(lenBytes, 0, data.size)
        val typeBytes = typeAscii.toByteArray(Charsets.US_ASCII)
        val crcValue = if (data.size >= 4096 && com.example.nativecore.NativePixelVectBridge.isNativeAvailable) {
            val c1 = com.example.nativecore.NativePixelVectBridge.tryCrc32Ieee(0, typeBytes)
            if (c1 != null) com.example.nativecore.NativePixelVectBridge.tryCrc32Ieee(c1, data) else null
        } else null
        val finalCrc = crcValue ?: CRC32().apply {
            update(typeBytes)
            update(data)
        }.value.toInt()
        val crcBytes = ByteArray(4)
        putIntBE(crcBytes, 0, finalCrc)

        out.write(lenBytes)
        out.write(typeBytes)
        if (data.isNotEmpty()) out.write(data)
        out.write(crcBytes)
    }

    private fun putIntBE(buf: ByteArray, offset: Int, v: Int) {
        buf[offset] = ((v ushr 24) and 0xFF).toByte()
        buf[offset + 1] = ((v ushr 16) and 0xFF).toByte()
        buf[offset + 2] = ((v ushr 8) and 0xFF).toByte()
        buf[offset + 3] = (v and 0xFF).toByte()
    }
}
