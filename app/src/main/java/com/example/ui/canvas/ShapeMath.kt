package com.example.ui.canvas

import android.graphics.Path
import android.graphics.RectF
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import kotlin.math.cos
import kotlin.math.sin

object ShapeMath {

    fun createPathForLayer(layer: DesignLayer): Path {
        val path = Path()
        val w = layer.width
        val h = layer.height
        if (w <= 0f || h <= 0f) return path

        path.fillType = when {
            layer.type == LayerType.DONUT || layer.type == LayerType.COG -> Path.FillType.EVEN_ODD
            layer.type == LayerType.PATH && layer.pathFillRule == com.example.data.model.PathFillRule.EVEN_ODD -> Path.FillType.EVEN_ODD
            layer.type == LayerType.PATH -> Path.FillType.WINDING
            else -> Path.FillType.EVEN_ODD
        }

        when (layer.type) {
            LayerType.RECTANGLE -> {
                val radii = layer.effectiveCornerRadii() // [TL, TR, BR, BL]
                val rTL = radii[0]
                val rTR = radii[1]
                val rBR = radii[2]
                val rBL = radii[3]
                val style = layer.cornerStyle
                val hasAnyRadius = (rTL > 0.1f || rTR > 0.1f || rBR > 0.1f || rBL > 0.1f) &&
                    style != com.example.data.model.CornerStyle.NONE
                if (hasAnyRadius) {
                    path.moveTo(rTL, 0f)

                    // 1. Top Edge to Top-Right
                    path.lineTo(w - rTR, 0f)
                    if (rTR > 0.1f) {
                        when (style) {
                            com.example.data.model.CornerStyle.ROUNDED ->
                                path.arcTo(w - 2 * rTR, 0f, w, 2 * rTR, -90f, 90f, false)
                            com.example.data.model.CornerStyle.STRAIGHT ->
                                path.lineTo(w, rTR)
                            com.example.data.model.CornerStyle.CONCAVE ->
                                path.arcTo(w - rTR, -rTR, w + rTR, rTR, 180f, -90f, false)
                            com.example.data.model.CornerStyle.CUTOUT -> {
                                path.lineTo(w - rTR, rTR)
                                path.lineTo(w, rTR)
                            }
                            else -> path.lineTo(w, rTR)
                        }
                    }

                    // 2. Right Edge to Bottom-Right
                    path.lineTo(w, h - rBR)
                    if (rBR > 0.1f) {
                        when (style) {
                            com.example.data.model.CornerStyle.ROUNDED ->
                                path.arcTo(w - 2 * rBR, h - 2 * rBR, w, h, 0f, 90f, false)
                            com.example.data.model.CornerStyle.STRAIGHT ->
                                path.lineTo(w - rBR, h)
                            com.example.data.model.CornerStyle.CONCAVE ->
                                path.arcTo(w - rBR, h - rBR, w + rBR, h + rBR, 270f, -90f, false)
                            com.example.data.model.CornerStyle.CUTOUT -> {
                                path.lineTo(w - rBR, h - rBR)
                                path.lineTo(w - rBR, h)
                            }
                            else -> path.lineTo(w - rBR, h)
                        }
                    }

                    // 3. Bottom Edge to Bottom-Left
                    path.lineTo(rBL, h)
                    if (rBL > 0.1f) {
                        when (style) {
                            com.example.data.model.CornerStyle.ROUNDED ->
                                path.arcTo(0f, h - 2 * rBL, 2 * rBL, h, 90f, 90f, false)
                            com.example.data.model.CornerStyle.STRAIGHT ->
                                path.lineTo(0f, h - rBL)
                            com.example.data.model.CornerStyle.CONCAVE ->
                                path.arcTo(-rBL, h - rBL, rBL, h + rBL, 0f, -90f, false)
                            com.example.data.model.CornerStyle.CUTOUT -> {
                                path.lineTo(rBL, h - rBL)
                                path.lineTo(0f, h - rBL)
                            }
                            else -> path.lineTo(0f, h - rBL)
                        }
                    }

                    // 4. Left Edge to Top-Left
                    path.lineTo(0f, rTL)
                    if (rTL > 0.1f) {
                        when (style) {
                            com.example.data.model.CornerStyle.ROUNDED ->
                                path.arcTo(0f, 0f, 2 * rTL, 2 * rTL, 180f, 90f, false)
                            com.example.data.model.CornerStyle.STRAIGHT ->
                                path.lineTo(rTL, 0f)
                            com.example.data.model.CornerStyle.CONCAVE ->
                                path.arcTo(-rTL, -rTL, rTL, rTL, 90f, -90f, false)
                            com.example.data.model.CornerStyle.CUTOUT -> {
                                path.lineTo(rTL, rTL)
                                path.lineTo(rTL, 0f)
                            }
                            else -> path.lineTo(rTL, 0f)
                        }
                    }
                    path.close()
                } else {
                    path.addRect(0f, 0f, w, h, Path.Direction.CW)
                }
            }
            LayerType.CIRCLE -> {
                val sweep = layer.sweepAngle.coerceIn(5f, 360f)
                if (sweep >= 359.5f) {
                    path.addOval(0f, 0f, w, h, Path.Direction.CW)
                } else {
                    val start = layer.startAngle
                    val rect = RectF(0f, 0f, w, h)
                    if (layer.pieClosed) {
                        path.moveTo(w / 2f, h / 2f)
                        path.arcTo(rect, start, sweep, false)
                        path.close()
                    } else {
                        path.addArc(rect, start, sweep)
                        if (layer.fillEnabled) path.close()
                    }
                }
            }
            LayerType.TRIANGLE -> {
                val apexX = (w * layer.shapeParams.triangleApexX.coerceIn(0f, 1f))
                val pts = listOf(
                    Pair(apexX, 0f),
                    Pair(w, h),
                    Pair(0f, h)
                )
                appendRoundedPolygonVertices(path, pts, layer.vertexRounding)
            }
            LayerType.POLYGON -> {
                val sides = layer.polygonSides.coerceIn(3, 30)
                val cx = w / 2f
                val cy = h / 2f
                val rx = w / 2f
                val ry = h / 2f
                val angleOff = Math.toRadians(layer.shapeParams.shapeAngleOffset.toDouble())
                val pts = ArrayList<Pair<Float, Float>>(sides)
                for (i in 0 until sides) {
                    val angle = (i * 2 * Math.PI / sides) - Math.PI / 2 + angleOff
                    val px = (cx + rx * cos(angle)).toFloat()
                    val py = (cy + ry * sin(angle)).toFloat()
                    pts.add(Pair(px, py))
                }
                appendRoundedPolygonVertices(path, pts, layer.vertexRounding)
            }
            LayerType.STAR -> {
                val sides = layer.polygonSides.coerceIn(3, 30) * 2
                val cx = w / 2f
                val cy = h / 2f
                val rx = w / 2f
                val ry = h / 2f
                val innerRatio = layer.innerRadiusRatio.coerceIn(0.05f, 0.95f)
                val irx = rx * innerRatio
                val iry = ry * innerRatio
                val angleOff = Math.toRadians(layer.shapeParams.shapeAngleOffset.toDouble())
                val twistRad = Math.toRadians(layer.shapeParams.starTwistDeg.toDouble())
                val pts = ArrayList<Pair<Float, Float>>(sides)

                for (i in 0 until sides) {
                    val isInner = (i % 2 == 1)
                    val angle = (i * 2 * Math.PI / sides) - Math.PI / 2 + angleOff + (if (isInner) twistRad else 0.0)
                    val currentRx = if (isInner) irx else rx
                    val currentRy = if (isInner) iry else ry
                    val px = (cx + currentRx * cos(angle)).toFloat()
                    val py = (cy + currentRy * sin(angle)).toFloat()
                    pts.add(Pair(px, py))
                }
                appendRoundedPolygonVertices(path, pts, layer.vertexRounding)
            }
            LayerType.COG -> {
                val teeth = layer.teethCount.coerceIn(4, 50)
                val cx = w / 2f
                val cy = h / 2f
                val rox = w / 2f
                val roy = h / 2f
                val toothRatio = layer.toothDepthRatio.coerceIn(0.05f, 0.7f)
                val rix = rox * (1f - toothRatio)
                val riy = roy * (1f - toothRatio)
                val sp = layer.shapeParams
                val widthFrac = sp.toothWidthRatio.coerceIn(0.2f, 0.8f)
                val taper = sp.toothTaper.coerceIn(0f, 1f)
                val step = 2 * Math.PI / teeth
                val outerHalf = step * widthFrac * 0.5 * (1.0 - taper * 0.68)
                val baseHalf = step * widthFrac * 0.5 * (1.0 + taper * 0.28)
                val pts = ArrayList<Pair<Float, Float>>(teeth * 4)

                for (i in 0 until teeth) {
                    val baseAngle = i * step - Math.PI / 2 + Math.toRadians(sp.shapeAngleOffset.toDouble())
                    val a1 = baseAngle - outerHalf
                    val a2 = baseAngle + outerHalf
                    val a3 = baseAngle + baseHalf
                    val a4 = (i + 1) * step - Math.PI / 2 + Math.toRadians(sp.shapeAngleOffset.toDouble()) - baseHalf

                    pts.add(Pair((cx + rox * cos(a1)).toFloat(), (cy + roy * sin(a1)).toFloat()))
                    pts.add(Pair((cx + rox * cos(a2)).toFloat(), (cy + roy * sin(a2)).toFloat()))
                    pts.add(Pair((cx + rix * cos(a3)).toFloat(), (cy + riy * sin(a3)).toFloat()))
                    pts.add(Pair((cx + rix * cos(a4)).toFloat(), (cy + riy * sin(a4)).toFloat()))
                }
                appendRoundedPolygonVertices(path, pts, layer.vertexRounding)

                // Subtract center hole if radius ratio > 0
                val holeRatio = layer.holeRadiusRatio.coerceIn(0f, 0.85f)
                if (holeRatio > 0.01f) {
                    path.addOval(cx - rox * holeRatio, cy - roy * holeRatio, cx + rox * holeRatio, cy + roy * holeRatio, Path.Direction.CCW)
                }
            }
            LayerType.DONUT -> {
                val cx = w / 2f
                val cy = h / 2f
                val rx = w / 2f
                val ry = h / 2f
                val holeRatio = layer.holeRadiusRatio.coerceIn(0.1f, 0.9f)
                val sweep = layer.sweepAngle.coerceIn(5f, 360f)
                if (sweep >= 359.5f) {
                    path.addOval(0f, 0f, w, h, Path.Direction.CW)
                    path.addOval(cx - rx * holeRatio, cy - ry * holeRatio, cx + rx * holeRatio, cy + ry * holeRatio, Path.Direction.CCW)
                } else {
                    val start = layer.startAngle
                    val outerRect = RectF(0f, 0f, w, h)
                    val innerRect = RectF(cx - rx * holeRatio, cy - ry * holeRatio, cx + rx * holeRatio, cy + ry * holeRatio)
                    val startRad = Math.toRadians(start.toDouble())
                    val startOuterX = (cx + rx * cos(startRad)).toFloat()
                    val startOuterY = (cy + ry * sin(startRad)).toFloat()
                    val endRad = Math.toRadians((start + sweep).toDouble())
                    val endInnerX = (cx + rx * holeRatio * cos(endRad)).toFloat()
                    val endInnerY = (cy + ry * holeRatio * sin(endRad)).toFloat()
                    path.moveTo(startOuterX, startOuterY)
                    path.arcTo(outerRect, start, sweep, false)
                    path.lineTo(endInnerX, endInnerY)
                    path.arcTo(innerRect, start + sweep, -sweep, false)
                    path.close()
                }
            }
            LayerType.CLOUD -> {
                val scallops = layer.scallopCount.coerceIn(4, 25)
                val cx = w / 2f
                val cy = h / 2f
                val rx = w / 2f
                val ry = h / 2f
                val puff = layer.puffiness.coerceIn(0.2f, 1.2f)
                val flatBottom = layer.shapeParams.cloudFlatBottom

                if (flatBottom) {
                    val baseY = h * 0.88f
                    val baseLeft = w * 0.14f
                    val baseRight = w * 0.86f
                    val topCount = scallops.coerceIn(3, 14)
                    val step = Math.PI / topCount
                    val arcCy = h * 0.72f
                    val arcRx = w * 0.42f
                    val arcRy = h * 0.56f
                    path.moveTo(baseLeft, baseY)
                    path.arcTo(
                        RectF(0f, h * 0.52f, w * 0.28f, baseY),
                        90f, 130f, false
                    )
                    for (i in 0 until topCount) {
                        val a1 = Math.PI + i * step
                        val a2 = Math.PI + (i + 1) * step
                        val mid = a1 + step * 0.5
                        val ex = (cx + arcRx * cos(a2)).toFloat()
                        val ey = (arcCy + arcRy * sin(a2)).toFloat().coerceAtMost(baseY - h * 0.08f)
                        val ctrlX = (cx + arcRx * (1f + 0.36f * puff) * cos(mid)).toFloat()
                        val ctrlY = (arcCy + arcRy * (1f + 0.36f * puff) * sin(mid)).toFloat().coerceAtLeast(0f)
                        path.quadTo(ctrlX, ctrlY, ex, ey)
                    }
                    path.arcTo(
                        RectF(w * 0.72f, h * 0.52f, w, baseY),
                        -40f, 130f, false
                    )
                    path.lineTo(baseLeft, baseY)
                    path.close()
                } else {
                    val step = 2 * Math.PI / scallops
                    val valleyScale = (0.84f - 0.16f * puff).coerceIn(0.62f, 0.88f)
                    val peakScale = (0.98f + 0.14f * puff).coerceIn(0.96f, 1.15f)
                    val irx = rx * valleyScale
                    val iry = ry * valleyScale
                    val midRx = rx * peakScale
                    val midRy = ry * peakScale
                    for (i in 0 until scallops) {
                        val angle = i * step - Math.PI / 2
                        val nextAngle = (i + 1) * step - Math.PI / 2

                        val px1 = (cx + irx * cos(angle)).toFloat()
                        val py1 = (cy + iry * sin(angle)).toFloat()
                        val px2 = (cx + irx * cos(nextAngle)).toFloat()
                        val py2 = (cy + iry * sin(nextAngle)).toFloat()

                        val midAngle = angle + step / 2
                        val cxScallop = (cx + midRx * cos(midAngle)).toFloat()
                        val cyScallop = (cy + midRy * sin(midAngle)).toFloat()

                        if (i == 0) {
                            path.moveTo(px1, py1)
                        }
                        path.quadTo(cxScallop, cyScallop, px2, py2)
                    }
                    path.close()
                }
            }
            LayerType.ARROW -> {
                val pts = buildArrowPoints(w, h, layer.shapeParams)
                appendRoundedPolygonVertices(path, pts, layer.vertexRounding)
            }
            LayerType.HEART -> {
                val sp = layer.shapeParams
                val lobeY = h * sp.heartLobeHeight.coerceIn(0.18f, 0.60f)
                val pinchY = h * sp.heartWaistPinch.coerceIn(0.08f, 0.55f)
                path.moveTo(w * 0.5f, h)
                path.cubicTo(
                    w * 0.08f, h * 0.72f,
                    0f, lobeY,
                    w * 0.25f, h * 0.04f
                )
                path.cubicTo(
                    w * 0.38f, -h * 0.02f,
                    w * 0.48f, pinchY * 0.55f,
                    w * 0.5f, pinchY
                )
                path.cubicTo(
                    w * 0.52f, pinchY * 0.55f,
                    w * 0.62f, -h * 0.02f,
                    w * 0.75f, h * 0.04f
                )
                path.cubicTo(
                    w, lobeY,
                    w * 0.92f, h * 0.72f,
                    w * 0.5f, h
                )
                path.close()
            }
            LayerType.CALLOUT -> {
                val sp = layer.shapeParams
                val tailLen = h * sp.calloutTailLength.coerceIn(0.08f, 0.48f)
                val bodyH = (h - tailLen).coerceAtLeast(h * 0.35f)
                val maxR = minOf(w, bodyH) * 0.48f
                val r = sp.calloutCornerRadius.coerceIn(0f, maxR)
                val tailPos = w * sp.calloutTailPos.coerceIn(0.12f, 0.88f)
                val tailHalfW = (w * sp.calloutTailWidth.coerceIn(0.08f, 0.40f) * 0.5f)
                val tailLeft = (tailPos - tailHalfW).coerceIn(r + 2f, (w - r - 4f).coerceAtLeast(r + 2f))
                val tailRight = (tailPos + tailHalfW).coerceIn(tailLeft + 2f, (w - r).coerceAtLeast(tailLeft + 2f))
                val tailTipX = (tailLeft + tailHalfW * 0.4f).coerceIn(0f, w)

                path.moveTo(r, 0f)
                path.lineTo(w - r, 0f)
                if (r > 0.4f) path.arcTo(w - 2 * r, 0f, w, 2 * r, -90f, 90f, false)
                path.lineTo(w, bodyH - r)
                if (r > 0.4f) path.arcTo(w - 2 * r, bodyH - 2 * r, w, bodyH, 0f, 90f, false)
                path.lineTo(tailRight, bodyH)
                path.lineTo(tailTipX, h)
                path.lineTo(tailLeft, bodyH)
                path.lineTo(r, bodyH)
                if (r > 0.4f) path.arcTo(0f, bodyH - 2 * r, 2 * r, bodyH, 90f, 90f, false)
                path.lineTo(0f, r)
                if (r > 0.4f) path.arcTo(0f, 0f, 2 * r, 2 * r, 180f, 90f, false)
                path.close()
            }
            LayerType.CROSS -> {
                val pts = buildCrossPoints(w, h, layer.shapeParams)
                appendRoundedPolygonVertices(path, pts, layer.vertexRounding)
            }
            LayerType.SHIELD -> {
                val sp = layer.shapeParams
                val archDip = h * sp.shieldArch.coerceIn(0f, 0.38f)
                val curve = sp.shieldCurve.coerceIn(0.15f, 1.0f)
                val midY = h * (0.34f + (1f - curve) * 0.25f)
                path.moveTo(w * 0.5f, 0f)
                path.cubicTo(
                    w * 0.72f, archDip * 0.85f,
                    w * 0.88f, archDip,
                    w, archDip * 0.65f
                )
                path.lineTo(w, midY)
                path.cubicTo(
                    w, h * (0.64f + curve * 0.16f),
                    w * (0.82f - curve * 0.18f), h * 0.90f,
                    w * 0.5f, h
                )
                path.cubicTo(
                    w * (0.18f + curve * 0.18f), h * 0.90f,
                    0f, h * (0.64f + curve * 0.16f),
                    0f, midY
                )
                path.lineTo(0f, archDip * 0.65f)
                path.cubicTo(
                    w * 0.12f, archDip,
                    w * 0.28f, archDip * 0.85f,
                    w * 0.5f, 0f
                )
                path.close()
            }
            LayerType.PATH -> {
                val nodes = layer.pathNodes
                if (layer.pathClosed && nodes.count { it.isMoveTo } > 1) {
                    path.fillType = Path.FillType.EVEN_ODD
                }
                var subpathStartIdx = 0
                var isFirst = true
                for (i in nodes.indices) {
                    val curr = nodes[i]
                    if (curr.isMoveTo || isFirst) {
                        // Close the previous subpath before starting a new one (if closed)
                        if (i > 0 && !isFirst && layer.pathClosed) {
                            val prev = nodes[i - 1]
                            val startNode = nodes[subpathStartIdx]
                            path.cubicTo(
                                prev.cp2x, prev.cp2y,
                                startNode.cp1x, startNode.cp1y,
                                startNode.x, startNode.y
                            )
                            path.close()
                        }
                        path.moveTo(curr.x, curr.y)
                        subpathStartIdx = i
                        isFirst = false
                    } else {
                        val prev = nodes[i - 1]
                        path.cubicTo(
                            prev.cp2x, prev.cp2y,
                            curr.cp1x, curr.cp1y,
                            curr.x, curr.y
                        )
                    }
                }
                // Close the final subpath only if layer.pathClosed is true
                if (nodes.isNotEmpty() && !isFirst && layer.pathClosed) {
                    val prev = nodes.last()
                    val startNode = nodes[subpathStartIdx]
                    path.cubicTo(
                        prev.cp2x, prev.cp2y,
                        startNode.cp1x, startNode.cp1y,
                        startNode.x, startNode.y
                    )
                    path.close()
                }
            }
            else -> {
                // fallback basic rect
                path.addRect(0f, 0f, w, h, Path.Direction.CW)
            }
        }
        return path
    }

    internal fun buildArrowPoints(
        w: Float,
        h: Float,
        sp: com.example.data.model.ShapeParamConfig
    ): List<Pair<Float, Float>> {
        val shaftHalf = (h * sp.arrowShaftRatio.coerceIn(0.12f, 0.85f)) * 0.5f
        val headHalf = (h * sp.arrowHeadWidthRatio.coerceIn(0.35f, 1.0f)) * 0.5f
        val cy = h * 0.5f
        val maxHeadLen = if (sp.arrowDoubleHeaded) w * 0.48f else w * 0.78f
        val headLen = (w * sp.arrowHeadLengthRatio.coerceIn(0.15f, 0.75f)).coerceAtMost(maxHeadLen)
        val rightNeckX = w - headLen
        return if (sp.arrowDoubleHeaded) {
            val leftNeckX = headLen
            listOf(
                0f to cy,
                leftNeckX to (cy - headHalf),
                leftNeckX to (cy - shaftHalf),
                rightNeckX to (cy - shaftHalf),
                rightNeckX to (cy - headHalf),
                w to cy,
                rightNeckX to (cy + headHalf),
                rightNeckX to (cy + shaftHalf),
                leftNeckX to (cy + shaftHalf),
                leftNeckX to (cy + headHalf)
            )
        } else {
            listOf(
                0f to (cy - shaftHalf),
                rightNeckX to (cy - shaftHalf),
                rightNeckX to (cy - headHalf),
                w to cy,
                rightNeckX to (cy + headHalf),
                rightNeckX to (cy + shaftHalf),
                0f to (cy + shaftHalf)
            )
        }
    }

    internal fun buildCrossPoints(
        w: Float,
        h: Float,
        sp: com.example.data.model.ShapeParamConfig
    ): List<Pair<Float, Float>> {
        val armFrac = sp.crossArmRatio.coerceIn(0.14f, 0.78f)
        val armW = w * armFrac
        val armH = h * armFrac
        val lx = (w - armW) * 0.5f
        val rx = lx + armW
        val ty = (h - armH) * 0.5f
        val by = ty + armH
        return listOf(
            lx to 0f,
            rx to 0f,
            rx to ty,
            w to ty,
            w to by,
            rx to by,
            rx to h,
            lx to h,
            lx to by,
            0f to by,
            0f to ty,
            lx to ty
        )
    }

    private fun appendRoundedPolygonVertices(
        path: Path,
        pts: List<Pair<Float, Float>>,
        roundingValue: Float
    ) {
        if (pts.isEmpty()) return
        val clamped = roundingValue.coerceIn(0f, 80f)
        if (clamped <= 0.005f || pts.size < 3) {
            pts.forEachIndexed { idx, (px, py) ->
                if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            return
        }
        // Values in (0..1] represent a 0%-100% live rounding fraction (matching the Inspector & Quick Bar sliders);
        // values > 1 remain supported as raw pixel radii for backward compatibility with older saved projects.
        val isFraction = clamped <= 1f
        val n = pts.size
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val curr = pts[i]
            val next = pts[(i + 1) % n]

            val dx1 = prev.first - curr.first
            val dy1 = prev.second - curr.second
            val len1 = kotlin.math.hypot(dx1, dy1).coerceAtLeast(1e-4f)

            val dx2 = next.first - curr.first
            val dy2 = next.second - curr.second
            val len2 = kotlin.math.hypot(dx2, dy2).coerceAtLeast(1e-4f)

            val maxSafeCut = minOf(len1, len2) * 0.48f
            val cut = if (isFraction) {
                maxSafeCut * clamped
            } else {
                minOf(clamped, maxSafeCut)
            }
            val p1x = curr.first + (dx1 / len1) * cut
            val p1y = curr.second + (dy1 / len1) * cut
            val p2x = curr.first + (dx2 / len2) * cut
            val p2y = curr.second + (dy2 / len2) * cut

            if (i == 0) {
                path.moveTo(p1x, p1y)
            } else {
                path.lineTo(p1x, p1y)
            }
            path.quadTo(curr.first, curr.second, p2x, p2y)
        }
        path.close()
    }
}
