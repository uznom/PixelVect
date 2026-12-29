package com.example.ui.editor

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.*
import com.example.ui.canvas.StudioMemoryPool
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.canvas.normalizePathLayer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.*

// ─────────────────────────────────────────────────────────────────────────────
// 1. Live Symmetry & Mandala Path Mirroring Engine
// ─────────────────────────────────────────────────────────────────────────────

object SymmetryDrawingEngine {

    /**
     * Mirrors a primary stroke's [PathShapeNode] list into a unified compound path node list
     * (using `isMoveTo = true` per reflected/rotated branch) around artboard pivot ([pivotX], [pivotY]).
     */
    fun buildSymmetricCompoundNodes(
        primaryNodes: List<PathShapeNode>,
        mode: SymmetryMode,
        radialAxes: Int,
        pivotX: Float,
        pivotY: Float
    ): List<PathShapeNode> {
        if (primaryNodes.isEmpty() || mode == SymmetryMode.NONE) return primaryNodes

        fun transformNodes(fn: (Float, Float) -> Pair<Float, Float>): List<PathShapeNode> {
            return primaryNodes.mapIndexed { idx, n ->
                val (nx, ny) = fn(n.x, n.y)
                val (c1x, c1y) = fn(n.cp1x, n.cp1y)
                val (c2x, c2y) = fn(n.cp2x, n.cp2y)
                n.copy(
                    x = nx, y = ny,
                    cp1x = c1x, cp1y = c1y,
                    cp2x = c2x, cp2y = c2y,
                    isMoveTo = idx == 0 || n.isMoveTo
                )
            }
        }

        val out = mutableListOf<PathShapeNode>()
        when (mode) {
            SymmetryMode.NONE -> out.addAll(primaryNodes)
            SymmetryMode.VERTICAL -> {
                out.addAll(primaryNodes)
                out.addAll(transformNodes { x, y -> (2f * pivotX - x) to y })
            }
            SymmetryMode.HORIZONTAL -> {
                out.addAll(primaryNodes)
                out.addAll(transformNodes { x, y -> x to (2f * pivotY - y) })
            }
            SymmetryMode.QUAD -> {
                out.addAll(primaryNodes)
                out.addAll(transformNodes { x, y -> (2f * pivotX - x) to y })
                out.addAll(transformNodes { x, y -> x to (2f * pivotY - y) })
                out.addAll(transformNodes { x, y -> (2f * pivotX - x) to (2f * pivotY - y) })
            }
            SymmetryMode.RADIAL -> {
                val axes = radialAxes.coerceIn(3, 16)
                for (k in 0 until axes) {
                    val angle = (2.0 * Math.PI * k) / axes
                    val cosA = cos(angle).toFloat()
                    val sinA = sin(angle).toFloat()
                    if (k == 0) {
                        out.addAll(primaryNodes)
                    } else {
                        out.addAll(transformNodes { x, y ->
                            val dx = x - pivotX
                            val dy = y - pivotY
                            (pivotX + dx * cosA - dy * sinA) to (pivotY + dx * sinA + dy * cosA)
                        })
                    }
                }
            }
        }
        return out
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. Convert Text Layer to Editable Vector Outlines (Bezier Paths)
// ─────────────────────────────────────────────────────────────────────────────

object TextToOutlinesEngine {

    /**
     * Converts a [LayerType.TEXT] layer into an editable [LayerType.PATH] layer by extracting
     * native glyph outlines via `Paint.getTextPath` and sampling every contour cleanly with
     * `isMoveTo` subpath markers so compound letter holes (O, A, B, e, etc.) render accurately.
     */
    fun convertTextLayerToOutlines(
        context: Context,
        layer: DesignLayer
    ): DesignLayer? {
        if (layer.type != LayerType.TEXT || layer.text.isBlank()) return null
        val drawingEngine = VectorDrawingEngine(context)
        val typeface = drawingEngine.getCachedTypeface(layer.fontName, layer.isBold, layer.isItalic)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            val baseSize = layer.textSize.coerceAtLeast(10f)
            val smallCapFactor = if (layer.textCase == TextCaseMode.SMALL_CAPS) 0.85f else 1f
            textSize = baseSize * layer.textScaleY.coerceIn(0.4f, 2.5f) * smallCapFactor
            textScaleX = (layer.textScaleX / layer.textScaleY.coerceAtLeast(0.1f)).coerceIn(0.25f, 4f)
            letterSpacing = layer.letterSpacing
            style = Paint.Style.FILL
        }

        val displayText = layer.formattedDisplayText()
        val lines = displayText.split("\n")
        val fm = paint.fontMetrics
        val lineHeight = (fm.descent - fm.ascent) * layer.lineSpacing.coerceAtLeast(0.6f)
        var combinedPath = Path()
        val linePath = Path()

        val availW = (layer.width - layer.textPaddingLeft - layer.textPaddingRight).coerceAtLeast(20f)
        lines.forEachIndexed { idx, lineText ->
            if (lineText.isEmpty()) return@forEachIndexed
            val lineW = paint.measureText(lineText)
            val startX = when (layer.textAlignment) {
                TextAlignment.LEFT -> layer.textPaddingLeft
                TextAlignment.CENTER -> layer.textPaddingLeft + (availW - lineW) * 0.5f
                TextAlignment.RIGHT -> layer.textPaddingLeft + (availW - lineW)
            }
            val baselineY = -fm.ascent + idx * lineHeight + layer.baselineShift
            linePath.reset()
            paint.getTextPath(lineText, 0, lineText.length, startX, baselineY, linePath)
            combinedPath.addPath(linePath)
        }

        if (layer.envelopeWarpType != EnvelopeWarpType.NONE) {
            combinedPath = IllustratorGeometryEngine.applyEnvelopeWarpToPath(
                source = combinedPath,
                w = layer.width,
                h = layer.height,
                warpType = layer.envelopeWarpType,
                bend = layer.envelopeBend,
                distortH = layer.envelopeDistortH,
                distortV = layer.envelopeDistortV
            )
        }

        val nodes = sampleAndroidPathToNodes(combinedPath, stepPx = (layer.textSize * 0.08f).coerceIn(2.2f, 6.5f))
        if (nodes.size < 3) return null

        val converted = layer.copy(
            id = UUID.randomUUID().toString(),
            name = "${layer.name} (Outlines)",
            type = LayerType.PATH,
            pathNodes = nodes,
            pathClosed = true,
            fillEnabled = true,
            text = ""
        )
        return normalizePathLayer(converted)
    }

    internal fun sampleAndroidPathToNodes(path: Path, stepPx: Float = 3.5f): List<PathShapeNode> {
        val nodes = mutableListOf<PathShapeNode>()
        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        do {
            val len = pm.length
            if (len < 1f) continue
            val samples = (len / stepPx).toInt().coerceIn(6, 160)
            val contourPts = ArrayList<Pair<Float, Float>>(samples)
            for (i in 0 until samples) {
                val dist = (i.toFloat() / samples) * len
                pm.getPosTan(dist, pos, null)
                contourPts.add(pos[0] to pos[1])
            }
            // Light RDP simplification to keep nodes crisp & editable while preserving curves
            val simplified = simplifyClosedPolyline(contourPts, epsilon = 0.75f)
            simplified.forEachIndexed { idx, (px, py) ->
                nodes.add(
                    PathShapeNode(
                        x = px, y = py,
                        cp1x = px, cp1y = py,
                        cp2x = px, cp2y = py,
                        isSmooth = false,
                        isMoveTo = idx == 0
                    )
                )
            }
        } while (pm.nextContour())
        return nodes
    }

    private fun simplifyClosedPolyline(pts: List<Pair<Float, Float>>, epsilon: Float): List<Pair<Float, Float>> {
        if (pts.size <= 4) return pts
        val out = mutableListOf<Pair<Float, Float>>()
        out.add(pts.first())
        for (i in 1 until pts.size - 1) {
            val prev = out.last()
            val cur = pts[i]
            val next = pts[i + 1]
            val d = pointToSegmentDist(cur.first, cur.second, prev.first, prev.second, next.first, next.second)
            if (d >= epsilon || hypot(cur.first - prev.first, cur.second - prev.second) > 16f) {
                out.add(cur)
            }
        }
        out.add(pts.last())
        return out
    }

    private fun pointToSegmentDist(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        if (lenSq < 0.0001f) return hypot(px - x1, py - y1)
        val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. Color Harmony, WCAG Contrast & K-Means Photo Palette Extractor
// ─────────────────────────────────────────────────────────────────────────────

data class ColorHarmonySet(
    val name: String,
    val colors: List<Int>
)

object ColorHarmonyEngine {

    fun computeHarmonies(argb: Int): List<ColorHarmonySet> {
        val hsv = FloatArray(3)
        Color.colorToHSV(argb, hsv)
        val h = hsv[0]
        val s = hsv[1].coerceAtLeast(0.15f)
        val v = hsv[2].coerceAtLeast(0.2f)

        fun fromHsv(hue: Float, sat: Float = s, value: Float = v): Int {
            val wrapped = ((hue % 360f) + 360f) % 360f
            return Color.HSVToColor(255, floatArrayOf(wrapped, sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f)))
        }

        return listOf(
            ColorHarmonySet(
                "Complementary",
                listOf(argb, fromHsv(h + 180f), fromHsv(h, s * 0.65f, min(1f, v + 0.18f)), fromHsv(h + 180f, s * 0.65f, min(1f, v + 0.18f)))
            ),
            ColorHarmonySet(
                "Analogous",
                listOf(fromHsv(h - 30f), fromHsv(h - 15f), argb, fromHsv(h + 15f), fromHsv(h + 30f))
            ),
            ColorHarmonySet(
                "Triadic",
                listOf(argb, fromHsv(h + 120f), fromHsv(h + 240f), fromHsv(h + 120f, s * 0.5f, min(1f, v + 0.15f)))
            ),
            ColorHarmonySet(
                "Split-Comp",
                listOf(argb, fromHsv(h + 150f), fromHsv(h + 210f), fromHsv(h, s * 0.45f, min(1f, v + 0.2f)))
            ),
            ColorHarmonySet(
                "Tetradic",
                listOf(argb, fromHsv(h + 90f), fromHsv(h + 180f), fromHsv(h + 270f))
            ),
            ColorHarmonySet(
                "Monochrome",
                listOf(
                    fromHsv(h, s, (v * 0.42f).coerceAtLeast(0.12f)),
                    fromHsv(h, s * 0.9f, (v * 0.72f).coerceAtLeast(0.22f)),
                    argb,
                    fromHsv(h, s * 0.55f, min(1f, v + 0.18f)),
                    fromHsv(h, s * 0.25f, min(1f, v + 0.32f))
                )
            )
        )
    }

    /**
     * Computes official WCAG 2.1 contrast ratio in [1.0 .. 21.0] between foreground and background colors.
     */
    fun computeContrastRatio(fgArgb: Int, bgArgb: Int): Float {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val hi = max(l1, l2)
        val lo = min(l1, l2)
        return ((hi + 0.05) / (lo + 0.05)).toFloat()
    }

    fun contrastGradeLabel(ratio: Float): String = when {
        ratio >= 7.0f -> "AAA"
        ratio >= 4.5f -> "AA"
        ratio >= 3.0f -> "AA Large"
        else -> "Low"
    }

    private fun relativeLuminance(argb: Int): Double {
        fun lin(c: Int): Double {
            val s = c / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin((argb ushr 16) and 0xFF) +
            0.7152 * lin((argb ushr 8) and 0xFF) +
            0.0722 * lin(argb and 0xFF)
    }

    /**
     * Extracts [colorCount] dominant representative colors from any [Bitmap] via deterministic k-means clustering.
     */
    fun extractPhotoPalette(bitmap: Bitmap, colorCount: Int = 6): List<Int> {
        val k = colorCount.coerceIn(2, 8)
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap &&
            bitmap.config == Bitmap.Config.ARGB_8888
        ) {
            com.example.nativecore.NativePixelVectBridge.tryExtractPhotoPaletteBitmap(bitmap, k)
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it.toList() }
        }
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val sampleStep = max(1, sqrt((w * h / 1200.0)).toInt())
        val maxSamples = ((w + sampleStep - 1) / sampleStep) * ((h + sampleStep - 1) / sampleStep)
        val samples = IntArray(maxSamples)
        var sampleCount = 0
        StudioMemoryPool.withIntArray(w * h) { pixels ->
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            var y = 0
            while (y < h) {
                val row = y * w
                var x = 0
                while (x < w) {
                    val px = pixels[row + x]
                    if ((px ushr 24) >= 128) {
                        samples[sampleCount++] = px or (0xFF shl 24)
                    }
                    x += sampleStep
                }
                y += sampleStep
            }
        }
        if (sampleCount == 0) return listOf(0xFF263CD9.toInt(), 0xFFFF5252.toInt(), 0xFF00BFA5.toInt())

        // Deterministic farthest-first centroid initialization
        val centroids = Array(k) { IntArray(3) }
        val first = samples[0]
        centroids[0] = intArrayOf((first ushr 16) and 0xFF, (first ushr 8) and 0xFF, first and 0xFF)
        for (c in 1 until k) {
            var bestSample = samples[c % sampleCount]
            var bestMinDist = -1L
            for (si in 0 until sampleCount) {
                val s = samples[si]
                val sr = (s ushr 16) and 0xFF
                val sg = (s ushr 8) and 0xFF
                val sb = s and 0xFF
                var minD = Long.MAX_VALUE
                for (prev in 0 until c) {
                    val dr = (sr - centroids[prev][0]).toLong()
                    val dg = (sg - centroids[prev][1]).toLong()
                    val db = (sb - centroids[prev][2]).toLong()
                    val d = dr * dr + dg * dg + db * db
                    if (d < minD) minD = d
                }
                if (minD > bestMinDist) {
                    bestMinDist = minD
                    bestSample = s
                }
            }
            centroids[c] = intArrayOf((bestSample ushr 16) and 0xFF, (bestSample ushr 8) and 0xFF, bestSample and 0xFF)
        }

        val counts = IntArray(k)
        val sumR = LongArray(k)
        val sumG = LongArray(k)
        val sumB = LongArray(k)
        repeat(8) {
            sumR.fill(0L); sumG.fill(0L); sumB.fill(0L); counts.fill(0)
            for (si in 0 until sampleCount) {
                val s = samples[si]
                val sr = (s ushr 16) and 0xFF
                val sg = (s ushr 8) and 0xFF
                val sb = s and 0xFF
                var bestIdx = 0
                var bestD = Long.MAX_VALUE
                for (c in 0 until k) {
                    val dr = (sr - centroids[c][0]).toLong()
                    val dg = (sg - centroids[c][1]).toLong()
                    val db = (sb - centroids[c][2]).toLong()
                    val d = dr * dr + dg * dg + db * db
                    if (d < bestD) { bestD = d; bestIdx = c }
                }
                sumR[bestIdx] += sr
                sumG[bestIdx] += sg
                sumB[bestIdx] += sb
                counts[bestIdx]++
            }
            for (c in 0 until k) {
                if (counts[c] > 0) {
                    centroids[c][0] = (sumR[c] / counts[c]).toInt().coerceIn(0, 255)
                    centroids[c][1] = (sumG[c] / counts[c]).toInt().coerceIn(0, 255)
                    centroids[c][2] = (sumB[c] / counts[c]).toInt().coerceIn(0, 255)
                }
            }
        }

        return (0 until k)
            .filter { counts[it] > 0 }
            .sortedByDescending { counts[it] }
            .map { c -> (0xFF shl 24) or (centroids[c][0] shl 16) or (centroids[c][1] shl 8) or centroids[c][2] }
            .distinct()
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. 100% Offline Reed-Solomon QR Code Matrix & Vector Layer Generator
// ─────────────────────────────────────────────────────────────────────────────

object OfflineQrGenerator {

    data class QrMatrix(val size: Int, val modules: Array<BooleanArray>)

    // Version 1..6 Level M parameters: (totalCodewords, dataCodewords, ecPerBlock, blocks)
    private data class QrVersionSpec(val version: Int, val totalCw: Int, val dataCw: Int, val ecCwPerBlock: Int, val numBlocks: Int, val alignPos: IntArray)

    private val specsM = listOf(
        QrVersionSpec(1, 26, 16, 10, 1, intArrayOf()),
        QrVersionSpec(2, 44, 28, 16, 1, intArrayOf(6, 18)),
        QrVersionSpec(3, 70, 44, 26, 1, intArrayOf(6, 22)),
        QrVersionSpec(4, 100, 64, 18, 2, intArrayOf(6, 26)),
        QrVersionSpec(5, 134, 86, 24, 2, intArrayOf(6, 30)),
        QrVersionSpec(6, 172, 108, 16, 4, intArrayOf(6, 34))
    )

    /**
     * Generates a genuine ISO/IEC 18004 Level-M Byte-Mode QR code matrix (up to 106 UTF-8 bytes)
     * 100% offline with full GF(256) Reed-Solomon error correction and Mask 0 format BCH code.
     */
    fun encodeToMatrix(content: String): QrMatrix {
        val rawBytes = content.ifBlank { "https://pixelvect.studio" }.toByteArray(Charsets.UTF_8)
        val spec = specsM.firstOrNull { rawBytes.size + 2 <= it.dataCw } ?: specsM.last()
        val payload = if (rawBytes.size + 2 > spec.dataCw) rawBytes.copyOf(spec.dataCw - 2) else rawBytes

        val size = 17 + 4 * spec.version
        val modules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun setFn(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y][x] = dark
                isFunction[y][x] = true
            }
        }

        // 1. Finder patterns + separators
        fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = max(abs(dx), abs(dy))
                    val x = cx + dx; val y = cy + dy
                    if (x in 0 until size && y in 0 until size) {
                        setFn(x, y, dist != 2 && dist != 4)
                    }
                }
            }
        }
        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        // 2. Alignment patterns
        for (ay in spec.alignPos) {
            for (ax in spec.alignPos) {
                if (isFunction[ay][ax]) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        setFn(ax + dx, ay + dy, max(abs(dx), abs(dy)) != 1)
                    }
                }
            }
        }

        // 3. Timing patterns
        for (i in 0 until size) {
            if (!isFunction[6][i]) setFn(i, 6, i % 2 == 0)
            if (!isFunction[i][6]) setFn(6, i, i % 2 == 0)
        }

        // 4. Reserve format information areas & dark module
        for (i in 0..8) {
            if (!isFunction[8][i]) setFn(i, 8, false)
            if (!isFunction[i][8]) setFn(8, i, false)
        }
        for (i in size - 8 until size) {
            setFn(i, 8, false)
            setFn(8, i, false)
        }
        setFn(8, size - 8, true)

        // 5. Encode data bit stream (Byte mode indicator 0100 + 8-bit length + bytes + terminator + pad)
        val bits = mutableListOf<Int>()
        fun pushBits(value: Int, count: Int) {
            for (b in count - 1 downTo 0) bits.add((value ushr b) and 1)
        }
        pushBits(0b0100, 4)
        pushBits(payload.size, 8)
        for (b in payload) pushBits(b.toInt() and 0xFF, 8)
        val maxDataBits = spec.dataCw * 8
        repeat(min(4, maxDataBits - bits.size)) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)
        val padBytes = intArrayOf(0xEC, 0x11)
        var padIdx = 0
        while (bits.size < maxDataBits) {
            pushBits(padBytes[padIdx % 2], 8)
            padIdx++
        }

        val dataCodewords = IntArray(spec.dataCw) { i ->
            var v = 0
            for (b in 0 until 8) v = (v shl 1) or bits[i * 8 + b]
            v
        }

        // 6. Split into RS blocks, compute EC codewords, and interleave
        val blockDataLen = spec.dataCw / spec.numBlocks
        val dataBlocks = Array(spec.numBlocks) { b ->
            dataCodewords.copyOfRange(b * blockDataLen, (b + 1) * blockDataLen)
        }
        val genPoly = rsGeneratorPoly(spec.ecCwPerBlock)
        val ecBlocks = Array(spec.numBlocks) { b -> rsRemainder(dataBlocks[b], genPoly) }

        val finalBytes = mutableListOf<Int>()
        for (i in 0 until blockDataLen) {
            for (b in 0 until spec.numBlocks) finalBytes.add(dataBlocks[b][i])
        }
        for (i in 0 until spec.ecCwPerBlock) {
            for (b in 0 until spec.numBlocks) finalBytes.add(ecBlocks[b][i])
        }

        // 7. Place codeword bits in zigzag upward/downward columns with Mask 0: (x + y) % 2 == 0
        var bitIndex = 0
        var upward = true
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right--
            for (vert in 0 until size) {
                val y = if (upward) size - 1 - vert else vert
                for (j in 0..1) {
                    val x = right - j
                    if (!isFunction[y][x]) {
                        val darkBit = if (bitIndex < finalBytes.size * 8) {
                            ((finalBytes[bitIndex ushr 3] ushr (7 - (bitIndex and 7))) and 1) != 0
                        } else false
                        val maskInvert = ((x + y) % 2) == 0
                        modules[y][x] = darkBit xor maskInvert
                        bitIndex++
                    }
                }
            }
            upward = !upward
            right -= 2
        }

        // 8. Write Format Information for Level M (00) + Mask 0 (000) -> 15-bit BCH + XOR 0x5412 = 0x5412
        val formatBits = computeFormatBits(ecLevelBits = 0b00, maskPattern = 0)
        for (i in 0..5) modules[8][i] = ((formatBits ushr (14 - i)) and 1) != 0
        modules[8][7] = ((formatBits ushr 8) and 1) != 0
        modules[8][8] = ((formatBits ushr 7) and 1) != 0
        modules[7][8] = ((formatBits ushr 6) and 1) != 0
        for (i in 9..14) modules[14 - i][8] = ((formatBits ushr (14 - i)) and 1) != 0
        for (i in 0..7) modules[8][size - 1 - i] = ((formatBits ushr i) and 1) != 0
        for (i in 8..14) modules[size - 15 + i][8] = ((formatBits ushr i) and 1) != 0

        return QrMatrix(size, modules)
    }

    /**
     * Converts a generated QR code into a crisp vector [DesignLayer] (LayerType.PATH)
     * that scales infinitely without pixelation and exports cleanly to SVG/PDF.
     */
    fun buildVectorQrLayer(
        content: String,
        centerX: Float,
        centerY: Float,
        sizePx: Float = 260f,
        foregroundColor: Int = 0xFF11131D.toInt(),
        roundedModules: Boolean = false
    ): DesignLayer {
        val matrix = encodeToMatrix(content)
        val quiet = 2
        val totalCells = matrix.size + quiet * 2
        val cell = sizePx / totalCells.toFloat()
        val nodes = mutableListOf<PathShapeNode>()

        for (r in 0 until matrix.size) {
            for (c in 0 until matrix.size) {
                if (!matrix.modules[r][c]) continue
                val x0 = (c + quiet) * cell
                val y0 = (r + quiet) * cell
                val x1 = x0 + cell
                val y1 = y0 + cell
                if (roundedModules) {
                    val inset = cell * 0.16f
                    val pts = listOf(
                        (x0 + inset) to y0, (x1 - inset) to y0,
                        x1 to (y0 + inset), x1 to (y1 - inset),
                        (x1 - inset) to y1, (x0 + inset) to y1,
                        x0 to (y1 - inset), x0 to (y0 + inset)
                    )
                    pts.forEachIndexed { idx, (px, py) ->
                        nodes.add(PathShapeNode(px, py, px, py, px, py, isSmooth = false, isMoveTo = idx == 0))
                    }
                } else {
                    val pts = listOf(x0 to y0, x1 to y0, x1 to y1, x0 to y1)
                    pts.forEachIndexed { idx, (px, py) ->
                        nodes.add(PathShapeNode(px, py, px, py, px, py, isSmooth = false, isMoveTo = idx == 0))
                    }
                }
            }
        }

        return DesignLayer(
            id = UUID.randomUUID().toString(),
            name = "QR Code",
            type = LayerType.PATH,
            x = centerX - sizePx * 0.5f,
            y = centerY - sizePx * 0.5f,
            width = sizePx,
            height = sizePx,
            fillColor = foregroundColor,
            fillEnabled = true,
            strokeWidth = 0f,
            pathNodes = nodes,
            pathClosed = true
        )
    }

    private fun computeFormatBits(ecLevelBits: Int, maskPattern: Int): Int {
        val data = (ecLevelBits shl 3) or maskPattern
        var rem = data
        repeat(10) { rem = (rem shl 1) xor (((rem ushr 9) * 0x537)) }
        return ((data shl 10) or rem) xor 0x5412
    }

    private fun gfMul(a: Int, b: Int): Int {
        var res = 0
        var aa = a
        var bb = b
        while (bb != 0) {
            if ((bb and 1) != 0) res = res xor aa
            aa = aa shl 1
            if ((aa and 0x100) != 0) aa = aa xor 0x11D
            bb = bb ushr 1
        }
        return res
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        var root = 1
        repeat(degree) {
            val next = IntArray(poly.size + 1)
            for (i in poly.indices) {
                next[i] = next[i] xor poly[i]
                next[i + 1] = next[i + 1] xor gfMul(poly[i], root)
            }
            poly = next
            root = gfMul(root, 2)
        }
        return poly
    }

    private fun rsRemainder(data: IntArray, genPoly: IntArray): IntArray {
        val deg = genPoly.size - 1
        val rem = IntArray(deg)
        for (byte in data) {
            val factor = byte xor rem[0]
            System.arraycopy(rem, 1, rem, 0, deg - 1)
            rem[deg - 1] = 0
            for (i in 0 until deg) {
                rem[i] = rem[i] xor gfMul(genPoly[i + 1], factor)
            }
        }
        return rem
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 5. Smart Vector Callouts, Arrows & Badges Generator
// ─────────────────────────────────────────────────────────────────────────────

enum class VectorCalloutPreset(val label: String, val category: String) {
    SPEECH_BUBBLE("Speech Bubble", "Callout"),
    ROUNDED_CALLOUT("Comic Callout", "Callout"),
    POINTER_TAG("Price Tag", "Badge"),
    RIGHT_ARROW("Bold Arrow", "Arrow"),
    DOUBLE_ARROW("Double Arrow", "Arrow"),
    CURVED_ARROW("Curved Arrow", "Arrow"),
    RIBBON_BANNER("Ribbon Banner", "Badge"),
    STARBURST_SEAL("Promo Burst", "Badge")
}

object VectorCalloutGenerator {

    fun buildCalloutLayer(
        preset: VectorCalloutPreset,
        centerX: Float,
        centerY: Float,
        width: Float = 240f,
        height: Float = 160f,
        fillColor: Int = 0xFF263CD9.toInt(),
        strokeColor: Int = 0xFFFFFFFF.toInt()
    ): DesignLayer {
        val pts: List<Pair<Float, Float>> = when (preset) {
            VectorCalloutPreset.SPEECH_BUBBLE -> listOf(
                0.08f to 0.05f, 0.92f to 0.05f, 0.96f to 0.12f, 0.96f to 0.68f,
                0.92f to 0.74f, 0.42f to 0.74f, 0.22f to 0.96f, 0.28f to 0.74f,
                0.08f to 0.74f, 0.04f to 0.68f, 0.04f to 0.12f
            )
            VectorCalloutPreset.ROUNDED_CALLOUT -> listOf(
                0.15f to 0.04f, 0.85f to 0.04f, 0.97f to 0.22f, 0.97f to 0.60f,
                0.85f to 0.76f, 0.74f to 0.76f, 0.86f to 0.96f, 0.56f to 0.76f,
                0.15f to 0.76f, 0.03f to 0.60f, 0.03f to 0.22f
            )
            VectorCalloutPreset.POINTER_TAG -> listOf(
                0.05f to 0.18f, 0.72f to 0.18f, 0.96f to 0.50f,
                0.72f to 0.82f, 0.05f to 0.82f
            )
            VectorCalloutPreset.RIGHT_ARROW -> listOf(
                0.04f to 0.32f, 0.60f to 0.32f, 0.60f to 0.10f,
                0.96f to 0.50f, 0.60f to 0.90f, 0.60f to 0.68f,
                0.04f to 0.68f
            )
            VectorCalloutPreset.DOUBLE_ARROW -> listOf(
                0.04f to 0.50f, 0.28f to 0.14f, 0.28f to 0.34f,
                0.72f to 0.34f, 0.72f to 0.14f, 0.96f to 0.50f,
                0.72f to 0.86f, 0.72f to 0.66f, 0.28f to 0.66f,
                0.28f to 0.86f
            )
            VectorCalloutPreset.CURVED_ARROW -> listOf(
                0.06f to 0.82f, 0.12f to 0.52f, 0.28f to 0.32f, 0.56f to 0.26f,
                0.56f to 0.08f, 0.94f to 0.38f, 0.56f to 0.68f, 0.56f to 0.50f,
                0.36f to 0.52f, 0.22f to 0.66f, 0.16f to 0.88f
            )
            VectorCalloutPreset.RIBBON_BANNER -> listOf(
                0.04f to 0.20f, 0.96f to 0.20f, 0.88f to 0.50f,
                0.96f to 0.80f, 0.04f to 0.80f, 0.12f to 0.50f
            )
            VectorCalloutPreset.STARBURST_SEAL -> {
                val spikes = 16
                List(spikes * 2) { i ->
                    val ang = (Math.PI * 2.0 * i) / (spikes * 2)
                    val rad = if (i % 2 == 0) 0.48f else 0.37f
                    (0.5f + rad * cos(ang).toFloat()) to (0.5f + rad * sin(ang).toFloat())
                }
            }
        }
        val nodes = pts.mapIndexed { idx, (nx, ny) ->
            val px = nx * width
            val py = ny * height
            PathShapeNode(px, py, px, py, px, py, isSmooth = false, isMoveTo = idx == 0)
        }
        return DesignLayer(
            id = UUID.randomUUID().toString(),
            name = preset.label,
            type = LayerType.PATH,
            x = centerX - width * 0.5f,
            y = centerY - height * 0.5f,
            width = width,
            height = height,
            fillColor = fillColor,
            fillEnabled = true,
            strokeColor = strokeColor,
            strokeWidth = 3f,
            pathNodes = nodes,
            pathClosed = true
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 6. Custom TTF / OTF Font Manager (Zero-Permission SAF Import)
// ─────────────────────────────────────────────────────────────────────────────

object CustomFontManager {

    val builtInFonts = listOf(
        "Inter",
        "Plus Jakarta Sans",
        "Montserrat",
        "Space Grotesk",
        "Oswald",
        "Bebas Neue",
        "Righteous",
        "Playfair Display",
        "Abril Fatface",
        "Cinzel",
        "Merriweather",
        "Lora",
        "Pacifico",
        "Lobster",
        "Dancing Script",
        "Caveat",
        "JetBrains Mono",
        "SansSerif",
        "Serif",
        "Monospace"
    )

    fun composeFontFamilyFor(fontName: String): androidx.compose.ui.text.font.FontFamily {
        val resId: Int? = when (fontName.lowercase().trim()) {
            "inter" -> com.example.R.font.inter
            "plus jakarta sans" -> com.example.R.font.plus_jakarta_sans
            "jetbrains mono" -> com.example.R.font.jetbrains_mono
            "playfair display" -> com.example.R.font.playfair_display
            "montserrat" -> com.example.R.font.montserrat
            "oswald" -> com.example.R.font.oswald
            "bebas neue" -> com.example.R.font.bebas_neue
            "pacifico" -> com.example.R.font.pacifico
            "lobster" -> com.example.R.font.lobster
            "abril fatface" -> com.example.R.font.abril_fatface
            "space grotesk" -> com.example.R.font.space_grotesk
            "merriweather" -> com.example.R.font.merriweather
            "lora" -> com.example.R.font.lora
            "dancing script" -> com.example.R.font.dancing_script
            "cinzel" -> com.example.R.font.cinzel
            "righteous" -> com.example.R.font.righteous
            "caveat" -> com.example.R.font.caveat
            else -> null
        }
        if (resId != null) {
            return androidx.compose.ui.text.font.FontFamily(
                androidx.compose.ui.text.font.Font(resId, androidx.compose.ui.text.font.FontWeight.Normal)
            )
        }
        return when (fontName.lowercase().trim()) {
            "serif" -> androidx.compose.ui.text.font.FontFamily.Serif
            "monospace" -> androidx.compose.ui.text.font.FontFamily.Monospace
            else -> androidx.compose.ui.text.font.FontFamily.SansSerif
        }
    }

    fun listImportedFonts(context: Context): List<String> {
        val dir = File(context.filesDir, "fonts")
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter {
                val low = it.name.lowercase()
                low.endsWith(".ttf") || low.endsWith(".otf")
            }
            ?.map { it.name.substringBeforeLast(".") }
            ?.distinct()
            ?.sorted()
            ?: emptyList()
    }

    /**
     * Copies a user-selected `.ttf` or `.otf` font from SAF [uri] into app-private font storage,
     * validates it with `Typeface.createFromFile`, and returns the sanitized font name.
     */
    fun importFontFromUri(context: Context, uri: Uri): String? {
        return try {
            var displayName = "CustomFont_${System.currentTimeMillis() % 10000}"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val raw = c.getString(0)
                    if (!raw.isNullOrBlank()) displayName = raw
                }
            }
            val lower = displayName.lowercase()
            val ext = if (lower.endsWith(".otf")) "otf" else "ttf"
            val baseName = com.example.data.security.SafeFileUtils.sanitizeFontBaseName(
                rawDisplayName = displayName,
                fallback = "CustomFont_${System.currentTimeMillis() % 10000}"
            )

            File(context.filesDir, "fonts").apply { mkdirs() }
            val dest = com.example.data.security.SafeFileUtils.resolveConfinedFontFile(context, baseName, ext) ?: return null
            val copiedBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    com.example.data.security.SafeFileUtils.copyStreamBounded(input, output)
                }
            } ?: return null

            // Validate font parses cleanly on Android
            val tf = if (copiedBytes >= 64L) Typeface.createFromFile(dest) else null
            if (tf == null || copiedBytes < 64L) {
                dest.delete()
                return null
            }
            baseName
        } catch (_: Exception) {
            null
        }
    }

    fun deleteImportedFont(context: Context, fontName: String): Boolean {
        val fTtf = com.example.data.security.SafeFileUtils.resolveConfinedFontFile(context, fontName, "ttf")
        val fOtf = com.example.data.security.SafeFileUtils.resolveConfinedFontFile(context, fontName, "otf")
        val a = if (fTtf != null && fTtf.exists()) fTtf.delete() else false
        val b = if (fOtf != null && fOtf.exists()) fOtf.delete() else false
        return a || b
    }

    fun resolvePreviewTypeface(context: Context, fontName: String): Typeface {
        return VectorDrawingEngine(context).getCachedTypeface(fontName, isBold = false, isItalic = false)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 7. Project Folder/Tag Store & Live Thumbnail Renderer
// ─────────────────────────────────────────────────────────────────────────────

data class ProjectFolderMeta(
    val folder: String = "",
    val tags: List<String> = emptyList()
)

object ProjectOrganizationStore {

    private const val PREFS_NAME = "pixelvect_project_org"
    private const val KEY_META_MAP = "project_meta_map_v1"
    private const val KEY_CUSTOM_FOLDERS = "custom_folders_v1"

    val defaultFolders = listOf("Logos", "Social", "Print", "Illustrations")

    fun loadAllMeta(context: Context): Map<String, ProjectFolderMeta> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_META_MAP, "{}") ?: "{}"
        val out = mutableMapOf<String, ProjectFolderMeta>()
        try {
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val obj = root.optJSONObject(id) ?: continue
                val folder = obj.optString("folder", "")
                val tagsArr = obj.optJSONArray("tags")
                val tags = mutableListOf<String>()
                if (tagsArr != null) {
                    for (i in 0 until tagsArr.length()) {
                        val t = tagsArr.optString(i, "").trim()
                        if (t.isNotEmpty()) tags.add(t)
                    }
                }
                out[id] = ProjectFolderMeta(folder = folder, tags = tags)
            }
        } catch (_: Exception) {}
        return out
    }

    fun setProjectMeta(context: Context, projectId: String, folder: String, tags: List<String>) {
        val current = loadAllMeta(context).toMutableMap()
        val cleanFolder = folder.trim()
        val cleanTags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(6)
        current[projectId] = ProjectFolderMeta(cleanFolder, cleanTags)
        val root = JSONObject()
        current.forEach { (id, meta) ->
            val obj = JSONObject()
            obj.put("folder", meta.folder)
            val arr = JSONArray()
            meta.tags.forEach { arr.put(it) }
            obj.put("tags", arr)
            root.put(id, obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_META_MAP, root.toString()).apply()

        if (cleanFolder.isNotEmpty() && cleanFolder !in defaultFolders) {
            addCustomFolder(context, cleanFolder)
        }
    }

    fun removeProjectMeta(context: Context, projectId: String) {
        val current = loadAllMeta(context).toMutableMap()
        if (current.remove(projectId) == null) return
        val root = JSONObject()
        current.forEach { (id, meta) ->
            val obj = JSONObject()
            obj.put("folder", meta.folder)
            val arr = JSONArray()
            meta.tags.forEach { arr.put(it) }
            obj.put("tags", arr)
            root.put(id, obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_META_MAP, root.toString()).apply()
    }

    fun listAllFolders(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CUSTOM_FOLDERS, "[]") ?: "[]"
        val custom = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val f = arr.optString(i, "").trim()
                if (f.isNotEmpty()) custom.add(f)
            }
        } catch (_: Exception) {}
        return (defaultFolders + custom).distinct()
    }

    fun addCustomFolder(context: Context, name: String) {
        val clean = name.trim().take(24)
        if (clean.isEmpty() || clean in defaultFolders) return
        val existing = listAllFolders(context).filter { it !in defaultFolders }.toMutableList()
        if (clean !in existing) existing.add(clean)
        val arr = JSONArray()
        existing.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_CUSTOM_FOLDERS, arr.toString()).apply()
    }

    /**
     * Renders a live miniature PNG preview of the project's active artboard into app-private storage
     * and returns its absolute file path for `ProjectEntity.thumbnailPath`.
     */
    fun renderLiveProjectThumbnail(
        context: Context,
        projectId: String,
        artboardWidth: Float,
        artboardHeight: Float,
        bgType: ArtboardBackgroundType,
        bgColor: Int,
        bgColorEnd: Int,
        gradientAngle: Float,
        bgImageUri: String?,
        layers: List<DesignLayer>,
        maxEdgePx: Int = 360
    ): String? {
        return try {
            val aw = artboardWidth.coerceAtLeast(1f)
            val ah = artboardHeight.coerceAtLeast(1f)
            val scale = min(maxEdgePx / aw, maxEdgePx / ah).coerceAtMost(1f)
            val tw = (aw * scale).roundToInt().coerceIn(32, maxEdgePx)
            val th = (ah * scale).roundToInt().coerceIn(32, maxEdgePx)

            val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.save()
            canvas.scale(scale, scale)
            val engine = VectorDrawingEngine(context)
            engine.drawArtboardBackground(
                canvas = canvas,
                width = aw,
                height = ah,
                bgType = bgType,
                color = bgColor,
                colorEnd = bgColorEnd,
                gradientAngle = gradientAngle,
                imageUri = bgImageUri,
                drawCheckerboard = true
            )
            engine.render(
                canvas = canvas,
                layers = layers,
                selectedIds = emptySet(),
                canvasZoom = scale,
                activeToolType = ToolType.SELECT,
                gpuShadersEnabled = false,
                contrastLevel = "DEFAULT",
                maximizeTextContrast = false,
                wireframeMode = false
            )
            canvas.restore()

            val dir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val safeProjectId = com.example.data.security.SafeFileUtils.sanitizeSlug(projectId, fallback = "project")
            val outFile = com.example.data.security.SafeFileUtils.resolveConfinedFile(dir, "thumb_${safeProjectId}.png")
            if (outFile == null) {
                bmp.recycle()
                return null
            }
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 92, fos)
            }
            bmp.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }
}
