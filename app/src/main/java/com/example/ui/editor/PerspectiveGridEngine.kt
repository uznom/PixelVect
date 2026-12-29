package com.example.ui.editor

import android.content.Context
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.PerspectiveGridMode
import com.example.data.model.StrokeJoinStyle
import kotlin.math.*

/**
 * Pure Kotlin Isometric (30°) & 1-Point / 2-Point Perspective Grid Engine
 * plus Text-aware Offset Path expansion helper.
 */
object PerspectiveGridEngine {

    data class GridLine(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val accent: Boolean = false
    )

    /**
     * Generates clipped architectural grid lines inside an artboard [0..width] x [0..height].
     */
    fun buildGridLines(
        mode: PerspectiveGridMode,
        width: Float,
        height: Float,
        cellSizePx: Float = 48f,
        horizonRatio: Float = 0.44f
    ): List<GridLine> {
        if (mode == PerspectiveGridMode.NONE || width <= 1f || height <= 1f) return emptyList()
        val lines = mutableListOf<GridLine>()
        val step = cellSizePx.coerceIn(20f, 160f)

        when (mode) {
            PerspectiveGridMode.ISOMETRIC_30 -> {
                val tan30 = tan(Math.toRadians(30.0)).toFloat() // ~0.57735
                val dxStep = step * cos(Math.toRadians(30.0)).toFloat()
                // Vertical ribs
                var x = 0f
                while (x <= width + 0.5f) {
                    lines.add(GridLine(x, 0f, x, height))
                    x += dxStep
                }
                // +30 deg diagonals (slope = +tan30)
                val span = height + width * tan30
                var yStart = -width * tan30
                while (yStart <= span) {
                    clipLineToRect(0f, yStart, width, yStart + width * tan30, width, height)?.let { lines.add(it) }
                    yStart += step
                }
                // -30 deg diagonals (slope = -tan30)
                yStart = 0f
                while (yStart <= span) {
                    clipLineToRect(0f, yStart, width, yStart - width * tan30, width, height)?.let { lines.add(it) }
                    yStart += step
                }
            }

            PerspectiveGridMode.PERSPECTIVE_1PT -> {
                val vx = width * 0.5f
                val vy = height * horizonRatio.coerceIn(0.15f, 0.85f)
                // Horizon line (accent)
                lines.add(GridLine(0f, vy, width, vy, accent = true))
                // Radiating rays from central vanishing point
                val rays = 24
                val maxR = hypot(width, height) * 1.4f
                for (i in 0 until rays) {
                    val ang = (2.0 * Math.PI * i) / rays
                    val ex = vx + cos(ang).toFloat() * maxR
                    val ey = vy + sin(ang).toFloat() * maxR
                    clipLineToRect(vx, vy, ex, ey, width, height)?.let { lines.add(it) }
                }
                // Depth horizontal parallels (foreshortened toward horizon)
                for (k in 1..8) {
                    val t = (k / 8f).pow(1.65f)
                    val yBelow = vy + (height - vy) * t
                    val yAbove = vy - vy * t
                    lines.add(GridLine(0f, yBelow, width, yBelow))
                    lines.add(GridLine(0f, yAbove, width, yAbove))
                }
            }

            PerspectiveGridMode.PERSPECTIVE_2PT -> {
                val vy = height * horizonRatio.coerceIn(0.18f, 0.82f)
                val vpLeftX = -width * 0.18f
                val vpRightX = width * 1.18f
                // Horizon line (accent)
                lines.add(GridLine(0f, vy, width, vy, accent = true))
                // Vertical elevation lines
                var x = step
                while (x < width) {
                    lines.add(GridLine(x, 0f, x, height))
                    x += step * 1.6f
                }
                // Rays from left & right vanishing points
                val anglesDeg = (-56..56 step 8)
                val rayLen = hypot(width * 1.6f, height * 1.6f)
                for (deg in anglesDeg) {
                    val rad = Math.toRadians(deg.toDouble())
                    // From left VP rightward
                    val lx2 = vpLeftX + cos(rad).toFloat() * rayLen
                    val ly2 = vy + sin(rad).toFloat() * rayLen
                    clipLineToRect(vpLeftX, vy, lx2, ly2, width, height)?.let { lines.add(it) }
                    // From right VP leftward
                    val rx2 = vpRightX - cos(rad).toFloat() * rayLen
                    val ry2 = vy + sin(rad).toFloat() * rayLen
                    clipLineToRect(vpRightX, vy, rx2, ry2, width, height)?.let { lines.add(it) }
                }
            }

            PerspectiveGridMode.NONE -> {}
        }
        return lines
    }

    /**
     * Snaps a canvas coordinate ([x], [y]) to the nearest isometric or perspective lattice node
     * when within [snapRadiusPx].
     */
    fun snapPointToGrid(
        x: Float,
        y: Float,
        mode: PerspectiveGridMode,
        width: Float,
        height: Float,
        cellSizePx: Float = 48f,
        horizonRatio: Float = 0.44f,
        snapRadiusPx: Float = 14f
    ): Pair<Float, Float> {
        if (mode == PerspectiveGridMode.NONE) return x to y
        val step = cellSizePx.coerceIn(20f, 160f)

        return when (mode) {
            PerspectiveGridMode.ISOMETRIC_30 -> {
                val cos30 = cos(Math.toRadians(30.0)).toFloat()
                val sin30 = 0.5f
                // Basis vectors: u = (step*cos30, step*sin30), v = (step*cos30, -step*sin30)
                val dx = step * cos30
                val dy = step * sin30
                val a = (x / dx + y / dy) * 0.5f
                val b = (x / dx - y / dy) * 0.5f
                val ra = a.roundToInt()
                val rb = b.roundToInt()
                val sx = (ra + rb) * dx
                val sy = (ra - rb) * dy
                if (hypot(sx - x, sy - y) <= snapRadiusPx) sx to sy else x to y
            }

            PerspectiveGridMode.PERSPECTIVE_1PT -> {
                val vx = width * 0.5f
                val vy = height * horizonRatio.coerceIn(0.15f, 0.85f)
                val angle = atan2((y - vy).toDouble(), (x - vx).toDouble())
                val sector = (2.0 * Math.PI) / 24.0
                val snappedAngle = (angle / sector).roundToInt() * sector
                val dist = hypot(x - vx, y - vy)
                val sx = vx + cos(snappedAngle).toFloat() * dist
                val sy = vy + sin(snappedAngle).toFloat() * dist
                if (hypot(sx - x, sy - y) <= snapRadiusPx) sx to sy else x to y
            }

            PerspectiveGridMode.PERSPECTIVE_2PT -> {
                val vy = height * horizonRatio.coerceIn(0.18f, 0.82f)
                val colStep = step * 1.6f
                val nearestX = (x / colStep).roundToInt() * colStep
                val snappedX = if (abs(nearestX - x) <= snapRadiusPx) nearestX else x
                val snappedY = if (abs(vy - y) <= snapRadiusPx) vy else y
                snappedX to snappedY
            }

            PerspectiveGridMode.NONE -> x to y
        }
    }

    /**
     * Text-aware Offset Path: converts TEXT layers to glyph outlines first before expanding/contracting,
     * so die-cut sticker borders work seamlessly on typography as well as shapes and Bezier paths.
     */
    fun offsetAnyLayer(
        context: Context,
        layer: DesignLayer,
        offsetPx: Float,
        joinStyle: StrokeJoinStyle = StrokeJoinStyle.ROUND
    ): DesignLayer {
        val baseLayer = if (layer.type == LayerType.TEXT) {
            TextToOutlinesEngine.convertTextLayerToOutlines(context, layer) ?: layer
        } else {
            layer
        }
        return IllustratorGeometryEngine.offsetLayerPath(baseLayer, offsetPx, joinStyle)
    }

    // Liang-Barsky line clipping against [0..w] x [0..h]
    private fun clipLineToRect(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        w: Float, h: Float
    ): GridLine? {
        val dx = x2 - x1
        val dy = y2 - y1
        var t0 = 0f
        var t1 = 1f
        val p = floatArrayOf(-dx, dx, -dy, dy)
        val q = floatArrayOf(x1, w - x1, y1, h - y1)
        for (i in 0 until 4) {
            if (abs(p[i]) < 1e-6f) {
                if (q[i] < 0f) return null
            } else {
                val r = q[i] / p[i]
                if (p[i] < 0f) {
                    if (r > t1) return null
                    if (r > t0) t0 = r
                } else {
                    if (r < t0) return null
                    if (r < t1) t1 = r
                }
            }
        }
        val cx1 = x1 + t0 * dx
        val cy1 = y1 + t0 * dy
        val cx2 = x1 + t1 * dx
        val cy2 = y1 + t1 * dy
        if (hypot(cx2 - cx1, cy2 - cy1) < 1f) return null
        return GridLine(cx1, cy1, cx2, cy2)
    }
}
