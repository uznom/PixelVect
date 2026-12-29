package com.example.ui.canvas

import android.graphics.*
import android.util.LruCache
import com.example.data.model.MeshGradientData
import com.example.data.model.PatternFillData
import com.example.data.model.PatternMotif
import com.example.data.model.PatternTileMode
import com.example.data.model.WidthStop
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin GPU-friendly shader and geometry builders for Illustrator Pro fills & strokes:
 *  - 2D Gradient Mesh (smooth bilinear patch rasterizer cached as BitmapShader)
 *  - Seamless Pattern / Tile Maker (8 motifs x 4 tile modes cached as REPEAT BitmapShader)
 *  - Direct On-Canvas Variable Width Stops + Stylus Pressure Ribbon generator
 */
object ProFillAndStrokeShaders {

    private val meshCache = LruCache<Int, Bitmap>(16)
    private val patternCache = LruCache<Int, Bitmap>(24)

    fun buildMeshGradientShader(mesh: MeshGradientData, w: Float, h: Float): Shader {
        val safeW = w.coerceAtLeast(1f)
        val safeH = h.coerceAtLeast(1f)
        val targetDim = if (com.example.nativecore.NativePixelVectBridge.isNativeAvailable) 256 else 96
        val key = mesh.hashCode() * 31 + targetDim
        var bmp = meshCache.get(key)
        if (bmp == null || bmp.isRecycled) {
            bmp = rasterizeMeshBitmap(mesh, targetDim, targetDim)
            meshCache.put(key, bmp)
        }
        val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val m = Matrix()
        m.setScale(safeW / bmp.width.toFloat(), safeH / bmp.height.toFloat())
        shader.setLocalMatrix(m)
        return shader
    }

    /**
     * Rasterizes an NxM [MeshGradientData] using inverse-distance / smooth bilinear patch
     * interpolation respecting displaced `(u, v)` control vertices.
     * Uses parallel Rust native core at 256×256 when bundled, else pooled Kotlin at 96×96.
     */
    fun rasterizeMeshBitmap(mesh: MeshGradientData, bmpW: Int = 96, bmpH: Int = 96): Bitmap {
        val rows = mesh.rows.coerceIn(2, 5)
        val cols = mesh.cols.coerceIn(2, 5)
        val pts = if (mesh.points.size == rows * cols) mesh.points else MeshGradientData.defaultPreset("Aurora", rows, cols)
        val total = bmpW * bmpH
        val pixels = StudioMemoryPool.obtainIntArray(total)

        val us = FloatArray(pts.size) { pts[it].u.coerceIn(0f, 1f) }
        val vs = FloatArray(pts.size) { pts[it].v.coerceIn(0f, 1f) }
        val colors = IntArray(pts.size) { pts[it].color }

        try {
            val ranNative = com.example.nativecore.NativePixelVectBridge.tryRasterizeMeshGradient(
                us = us,
                vs = vs,
                colors = colors,
                bmpW = bmpW,
                bmpH = bmpH,
                outPixels = pixels
            )

            if (!ranNative) {
                val rs = FloatArray(pts.size) { ((colors[it] ushr 16) and 0xFF).toFloat() }
                val gs = FloatArray(pts.size) { ((colors[it] ushr 8) and 0xFF).toFloat() }
                val bs = FloatArray(pts.size) { (colors[it] and 0xFF).toFloat() }
                val aS = FloatArray(pts.size) { ((colors[it] ushr 24) and 0xFF).toFloat() }

                val eps = 0.008f
                for (py in 0 until bmpH) {
                    val v = py.toFloat() / (bmpH - 1).coerceAtLeast(1)
                    for (px in 0 until bmpW) {
                        val u = px.toFloat() / (bmpW - 1).coerceAtLeast(1)
                        var wSum = 0f
                        var rAcc = 0f; var gAcc = 0f; var bAcc = 0f; var aAcc = 0f
                        for (i in pts.indices) {
                            val du = u - us[i]
                            val dv = v - vs[i]
                            val d2 = du * du + dv * dv + eps
                            val wgt = 1f / (d2 * d2)
                            wSum += wgt
                            rAcc += rs[i] * wgt
                            gAcc += gs[i] * wgt
                            bAcc += bs[i] * wgt
                            aAcc += aS[i] * wgt
                        }
                        val inv = 1f / wSum.coerceAtLeast(1e-6f)
                        val a = (aAcc * inv).roundToInt().coerceIn(0, 255)
                        val r = (rAcc * inv).roundToInt().coerceIn(0, 255)
                        val g = (gAcc * inv).roundToInt().coerceIn(0, 255)
                        val b = (bAcc * inv).roundToInt().coerceIn(0, 255)
                        pixels[py * bmpW + px] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
            return bmp
        } finally {
            StudioMemoryPool.recycleIntArray(pixels)
        }
    }

    fun buildPatternFillShader(pattern: PatternFillData): Shader {
        val key = pattern.hashCode()
        var bmp = patternCache.get(key)
        if (bmp == null || bmp.isRecycled) {
            bmp = renderPatternTileBitmap(pattern)
            patternCache.put(key, bmp)
        }
        val tileModeX = if (pattern.tileMode == PatternTileMode.MIRROR) Shader.TileMode.MIRROR else Shader.TileMode.REPEAT
        val shader = BitmapShader(bmp, tileModeX, tileModeX)
        if (abs(pattern.rotation) > 0.1f) {
            val m = Matrix()
            m.setRotate(pattern.rotation)
            shader.setLocalMatrix(m)
        }
        return shader
    }

    fun renderPatternTileBitmap(pattern: PatternFillData): Bitmap {
        val baseCell = (48f * pattern.scale.coerceIn(0.25f, 4f)).roundToInt().coerceIn(16, 220)
        val cellW = (baseCell * (1f + pattern.spacing.coerceIn(0f, 1.5f))).roundToInt().coerceIn(16, 280)
        val cellH = cellW
        val tileW = if (pattern.tileMode == PatternTileMode.HALF_DROP) cellW * 2 else cellW
        val tileH = if (pattern.tileMode == PatternTileMode.BRICK) cellH * 2 else cellH

        val bmp = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(pattern.backgroundColor)

        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pattern.foregroundColor
            style = Paint.Style.FILL
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        fun drawMotifAt(cx: Float, cy: Float, size: Float) {
            val r = size * 0.34f
            when (pattern.motif) {
                PatternMotif.DOTS -> {
                    fgPaint.style = Paint.Style.FILL
                    canvas.drawCircle(cx, cy, r * 0.72f, fgPaint)
                }
                PatternMotif.STRIPES -> {
                    fgPaint.style = Paint.Style.FILL
                    canvas.drawRect(cx - size * 0.5f, cy - r * 0.45f, cx + size * 0.5f, cy + r * 0.45f, fgPaint)
                }
                PatternMotif.DIAGONAL -> {
                    fgPaint.style = Paint.Style.STROKE
                    fgPaint.strokeWidth = (size * 0.16f).coerceAtLeast(2f)
                    canvas.drawLine(cx - size * 0.6f, cy + size * 0.6f, cx + size * 0.6f, cy - size * 0.6f, fgPaint)
                    canvas.drawLine(cx - size * 0.6f, cy - size * 0.4f, cx + size * 0.4f, cy - size * 1.4f, fgPaint)
                }
                PatternMotif.CHEVRON -> {
                    fgPaint.style = Paint.Style.STROKE
                    fgPaint.strokeWidth = (size * 0.14f).coerceAtLeast(2f)
                    val p = Path().apply {
                        moveTo(cx - size * 0.5f, cy + r * 0.4f)
                        lineTo(cx, cy - r * 0.45f)
                        lineTo(cx + size * 0.5f, cy + r * 0.4f)
                    }
                    canvas.drawPath(p, fgPaint)
                }
                PatternMotif.WAVES -> {
                    fgPaint.style = Paint.Style.STROKE
                    fgPaint.strokeWidth = (size * 0.12f).coerceAtLeast(2f)
                    val p = Path().apply {
                        moveTo(cx - size * 0.5f, cy)
                        quadTo(cx - size * 0.25f, cy - r * 0.85f, cx, cy)
                        quadTo(cx + size * 0.25f, cy + r * 0.85f, cx + size * 0.5f, cy)
                    }
                    canvas.drawPath(p, fgPaint)
                }
                PatternMotif.STARS -> {
                    fgPaint.style = Paint.Style.FILL
                    val p = Path()
                    for (i in 0 until 10) {
                        val ang = i * PI / 5.0 - PI / 2.0
                        val rad = if (i % 2 == 0) r else r * 0.44f
                        val px = cx + (rad * cos(ang)).toFloat()
                        val py = cy + (rad * sin(ang)).toFloat()
                        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                    }
                    p.close()
                    canvas.drawPath(p, fgPaint)
                }
                PatternMotif.HEXAGONS -> {
                    fgPaint.style = Paint.Style.STROKE
                    fgPaint.strokeWidth = (size * 0.1f).coerceAtLeast(2f)
                    val p = Path()
                    for (i in 0 until 6) {
                        val ang = i * PI / 3.0
                        val px = cx + (r * cos(ang)).toFloat()
                        val py = cy + (r * sin(ang)).toFloat()
                        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                    }
                    p.close()
                    canvas.drawPath(p, fgPaint)
                }
                PatternMotif.CHECKER -> {
                    fgPaint.style = Paint.Style.FILL
                    val half = size * 0.5f
                    canvas.drawRect(cx - half, cy - half, cx, cy, fgPaint)
                    canvas.drawRect(cx, cy, cx + half, cy + half, fgPaint)
                }
            }
        }

        val sz = baseCell.toFloat()
        when (pattern.tileMode) {
            PatternTileMode.BRICK -> {
                drawMotifAt(cellW * 0.5f, cellH * 0.5f, sz)
                drawMotifAt(0f, cellH * 1.5f, sz)
                drawMotifAt(cellW.toFloat(), cellH * 1.5f, sz)
            }
            PatternTileMode.HALF_DROP -> {
                drawMotifAt(cellW * 0.5f, cellH * 0.5f, sz)
                drawMotifAt(cellW * 1.5f, 0f, sz)
                drawMotifAt(cellW * 1.5f, cellH.toFloat(), sz)
            }
            else -> {
                drawMotifAt(cellW * 0.5f, cellH * 0.5f, sz)
            }
        }
        return bmp
    }

    /**
     * Evaluates smooth piecewise-linear width multiplier at normalized path distance [t] in [0..1]
     * combining user-dragged [WidthStop]s and optional stylus [nodePressures].
     */
    fun sampleWidthMultiplier(
        t: Float,
        widthStops: List<WidthStop>,
        nodePressures: List<Float>
    ): Float {
        var mult = 1f
        if (widthStops.isNotEmpty()) {
            val sorted = widthStops.sortedBy { it.t }
            val ct = t.coerceIn(0f, 1f)
            mult = when {
                ct <= sorted.first().t -> sorted.first().multiplier
                ct >= sorted.last().t -> sorted.last().multiplier
                else -> {
                    var idx = 0
                    while (idx < sorted.size - 2 && ct > sorted[idx + 1].t) idx++
                    val a = sorted[idx]
                    val b = sorted[idx + 1]
                    val span = (b.t - a.t).coerceAtLeast(1e-4f)
                    val frac = ((ct - a.t) / span).coerceIn(0f, 1f)
                    // Smoothstep easing for graceful Illustrator stroke tapering
                    val s = frac * frac * (3f - 2f * frac)
                    a.multiplier + (b.multiplier - a.multiplier) * s
                }
            }
        }
        if (nodePressures.size >= 2) {
            val fIdx = t.coerceIn(0f, 1f) * (nodePressures.size - 1)
            val i0 = fIdx.toInt().coerceIn(0, nodePressures.lastIndex)
            val i1 = (i0 + 1).coerceIn(0, nodePressures.lastIndex)
            val frac = fIdx - i0
            val p = nodePressures[i0] + (nodePressures[i1] - nodePressures[i0]) * frac
            mult *= p.coerceIn(0.2f, 2.5f)
        }
        return mult.coerceIn(0.1f, 4.5f)
    }

    /**
     * Builds a smooth filled variable-width ribbon [Path] from [sourcePath] driven by
     * direct on-canvas [widthStops] and/or stylus [nodePressures].
     */
    fun buildCustomWidthRibbonPath(
        sourcePath: Path,
        baseStrokeWidth: Float,
        widthStops: List<WidthStop>,
        nodePressures: List<Float>
    ): Path {
        val result = Path()
        val pm = PathMeasure(sourcePath, false)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        do {
            val len = pm.length
            if (len < 1f) continue
            val steps = (len / 4f).toInt().coerceIn(18, 220)
            val leftPts = ArrayList<Pair<Float, Float>>(steps + 1)
            val rightPts = ArrayList<Pair<Float, Float>>(steps + 1)
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                pm.getPosTan(len * t, pos, tan)
                val mag = hypot(tan[0].toDouble(), tan[1].toDouble()).toFloat().coerceAtLeast(1e-4f)
                val nx = -tan[1] / mag
                val ny = tan[0] / mag
                val halfW = (baseStrokeWidth * 0.5f * sampleWidthMultiplier(t, widthStops, nodePressures)).coerceAtLeast(0.5f)
                leftPts.add(Pair(pos[0] + nx * halfW, pos[1] + ny * halfW))
                rightPts.add(Pair(pos[0] - nx * halfW, pos[1] - ny * halfW))
            }
            if (leftPts.size >= 2) {
                val contour = Path()
                contour.moveTo(leftPts[0].first, leftPts[0].second)
                for (i in 1 until leftPts.size) contour.lineTo(leftPts[i].first, leftPts[i].second)
                for (i in rightPts.lastIndex downTo 0) contour.lineTo(rightPts[i].first, rightPts[i].second)
                contour.close()
                result.addPath(contour)
            }
        } while (pm.nextContour())
        return result
    }
}
