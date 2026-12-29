package com.example.ui.canvas

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.Build
import com.example.data.model.AppearanceEntryType
import com.example.data.model.AppearanceStackEntry
import com.example.data.model.CustomBlendMode
import com.example.data.model.HslColorChannel
import com.example.data.model.LiveHslAndToneConfig
import com.example.data.model.LivePathEffectConfig
import com.example.data.model.LivePathEffectType
import com.example.data.model.PathHandleMode
import com.example.data.model.PathShapeNode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Stage 5 Non-Destructive Pro Vector & Photo Engine:
 * 1. Live Path Effects (`ZIGZAG`, `ROUGHEN`, `OFFSET_EXPAND`)
 * 2. Multi-Fill & Multi-Stroke Appearance Stack Renderer (`renderAppearanceStack`)
 * 3. Pooled 8-Channel Targeted HSL + Split-Toning + Micro-Contrast Clarity Processor (`applyLiveHslAndSplitToneInPlace`)
 * 4. Bezier Tangent Handle Breaking & Mirroring (`applyHandleModeToNode`)
 */
object LiveAdjustmentStackEngine {

    // -------------------------------------------------------------------------
    // 1. NON-DESTRUCTIVE LIVE PATH EFFECTS
    // -------------------------------------------------------------------------

    fun applyLivePathEffect(sourcePath: Path, config: LivePathEffectConfig): Path {
        if (!config.isActive()) return sourcePath
        return when (config.type) {
            LivePathEffectType.NONE -> sourcePath
            LivePathEffectType.OFFSET_EXPAND -> applyLiveOffset(sourcePath, config.offsetPx)
            LivePathEffectType.ZIGZAG -> applyZigZagOrRoughen(sourcePath, config, roughen = false)
            LivePathEffectType.ROUGHEN -> applyZigZagOrRoughen(sourcePath, config, roughen = true)
        }
    }

    private fun applyLiveOffset(sourcePath: Path, offsetPx: Float): Path {
        if (abs(offsetPx) < 0.25f) return sourcePath
        val strokeOutline = Path()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = abs(offsetPx) * 2f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        paint.getFillPath(sourcePath, strokeOutline)
        if (strokeOutline.isEmpty) return sourcePath
        val out = Path()
        val op = if (offsetPx > 0f) Path.Op.UNION else Path.Op.DIFFERENCE
        return if (out.op(sourcePath, strokeOutline, op) && !out.isEmpty) out else sourcePath
    }

    private fun applyZigZagOrRoughen(sourcePath: Path, config: LivePathEffectConfig, roughen: Boolean): Path {
        val out = Path()
        out.fillType = sourcePath.fillType
        val pm = PathMeasure(sourcePath, false)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        val segLen = config.segmentLengthPx.coerceIn(4f, 120f)
        val amp = config.amplitudePx.coerceIn(0.25f, 48f)
        var contourIdx = 0

        do {
            val len = pm.length
            if (len > 1f) {
                val steps = (len / segLen).roundToInt().coerceIn(4, 360)
                val ptsX = FloatArray(steps + 1)
                val ptsY = FloatArray(steps + 1)
                for (i in 0..steps) {
                    val d = (i.toFloat() / steps) * len
                    pm.getPosTan(d, pos, tan)
                    val tLen = hypot(tan[0], tan[1]).coerceAtLeast(1e-4f)
                    val nx = -tan[1] / tLen
                    val ny = tan[0] / tLen
                    val disp = if (roughen) {
                        val h = deterministicJitter(contourIdx * 997 + i * 31)
                        h * amp
                    } else {
                        if (i % 2 == 0) amp else -amp
                    }
                    // Keep closed-loop seam continuous
                    val edgeScale = if (pm.isClosed && (i == 0 || i == steps)) 0f else 1f
                    ptsX[i] = pos[0] + nx * disp * edgeScale
                    ptsY[i] = pos[1] + ny * disp * edgeScale
                }

                out.moveTo(ptsX[0], ptsY[0])
                if (config.smoothCorners && steps >= 2) {
                    for (i in 1 until steps) {
                        val midX = (ptsX[i] + ptsX[i + 1]) * 0.5f
                        val midY = (ptsY[i] + ptsY[i + 1]) * 0.5f
                        out.quadTo(ptsX[i], ptsY[i], midX, midY)
                    }
                    out.lineTo(ptsX[steps], ptsY[steps])
                } else {
                    for (i in 1..steps) {
                        out.lineTo(ptsX[i], ptsY[i])
                    }
                }
                if (pm.isClosed) out.close()
            }
            contourIdx++
        } while (pm.nextContour())

        return if (out.isEmpty) sourcePath else out
    }

    private fun deterministicJitter(seed: Int): Float {
        var x = seed xor 0x27d4eb2d
        x = (x xor (x ushr 15)) * 0x85ebca6b.toInt()
        x = x xor (x ushr 13)
        return ((x and 0xFFFF) / 32767.5f) - 1f
    }

    // -------------------------------------------------------------------------
    // 2. MULTI-FILL & MULTI-STROKE APPEARANCE STACK RENDERER
    // -------------------------------------------------------------------------

    fun renderAppearanceStack(
        canvas: Canvas,
        basePath: Path,
        entries: List<AppearanceStackEntry>,
        layerOpacity: Float
    ) {
        if (entries.isEmpty()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (entry in entries) {
            if (!entry.enabled) continue
            val effAlpha = (entry.opacity * layerOpacity * (Color.alpha(entry.color) / 255f) * 255f)
                .roundToInt()
                .coerceIn(0, 255)
            if (effAlpha <= 0) continue

            paint.reset()
            paint.isAntiAlias = true
            paint.color = (entry.color and 0x00FFFFFF) or (effAlpha shl 24)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && entry.blendMode != CustomBlendMode.NORMAL) {
                paint.blendMode = mapBlendMode(entry.blendMode)
            }
            if (entry.type == AppearanceEntryType.FILL) {
                paint.style = Paint.Style.FILL
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = entry.strokeWidth.coerceAtLeast(0.5f)
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                if (entry.dashLength > 0.25f) {
                    val gap = entry.dashGap.coerceAtLeast(entry.dashLength * 0.5f)
                    paint.pathEffect = DashPathEffect(floatArrayOf(entry.dashLength, gap), 0f)
                }
            }

            val hasOffset = abs(entry.offsetX) > 0.05f || abs(entry.offsetY) > 0.05f
            if (hasOffset) {
                canvas.save()
                canvas.translate(entry.offsetX, entry.offsetY)
                canvas.drawPath(basePath, paint)
                canvas.restore()
            } else {
                canvas.drawPath(basePath, paint)
            }
        }
    }

    private fun mapBlendMode(mode: CustomBlendMode): BlendMode = when (mode) {
        CustomBlendMode.NORMAL -> BlendMode.SRC_OVER
        CustomBlendMode.MULTIPLY -> BlendMode.MULTIPLY
        CustomBlendMode.SCREEN -> BlendMode.SCREEN
        CustomBlendMode.OVERLAY -> BlendMode.OVERLAY
        CustomBlendMode.DARKEN -> BlendMode.DARKEN
        CustomBlendMode.LIGHTEN -> BlendMode.LIGHTEN
        CustomBlendMode.COLOR_DODGE -> BlendMode.COLOR_DODGE
        CustomBlendMode.COLOR_BURN -> BlendMode.COLOR_BURN
        CustomBlendMode.HARD_LIGHT -> BlendMode.HARD_LIGHT
        CustomBlendMode.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
        CustomBlendMode.DIFFERENCE -> BlendMode.DIFFERENCE
        CustomBlendMode.EXCLUSION -> BlendMode.EXCLUSION
        CustomBlendMode.HUE -> BlendMode.HUE
        CustomBlendMode.SATURATION -> BlendMode.SATURATION
        CustomBlendMode.COLOR -> BlendMode.COLOR
        CustomBlendMode.LUMINOSITY -> BlendMode.LUMINOSITY
    }

    // -------------------------------------------------------------------------
    // 3. POOLED 8-CHANNEL TARGETED HSL + SPLIT-TONING + CLARITY PROCESSOR
    // -------------------------------------------------------------------------

    fun applyLiveHslAndSplitToneInPlace(bitmap: Bitmap, config: LiveHslAndToneConfig) {
        if (!config.isActive() || !bitmap.isMutable) return
        val w = bitmap.width
        val h = bitmap.height
        val n = w * h
        if (n <= 0) return

        val channels = config.normalizedChannels()
        val hasHsl = channels.any { !it.isNeutral() }
        val split = config.splitToning
        val hasSplit = split.isActive()
        val clarity = (config.clarityAmount / 100f).coerceIn(-1f, 1f)

        // Precompute Split-Toning RGB tint vectors
        val hiRgb = hslToRgbUnit(split.highlightHue, 1f, 0.55f)
        val shRgb = hslToRgbUnit(split.shadowHue, 1f, 0.45f)

        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap &&
            bitmap.config == Bitmap.Config.ARGB_8888
        ) {
            val hue8 = FloatArray(8) { channels[it].hueShift / 30f }
            val sat8 = FloatArray(8) { channels[it].satShift / 100f }
            val lum8 = FloatArray(8) { channels[it].lumShift / 100f }
            val splitStrength = if (hasSplit) {
                (maxOf(split.highlightSat, split.shadowSat) / 100f).coerceIn(0f, 1f)
            } else 0f
            if (com.example.nativecore.NativePixelVectBridge.tryApplyLiveHslSplitToneClarityBitmap(
                    bitmap, hue8, sat8, lum8, hasHsl,
                    shRgb, hiRgb, (split.balance / 100f).coerceIn(-1f, 1f), splitStrength, clarity
                )
            ) {
                return
            }
        }

        val pixels = StudioMemoryPool.obtainIntArray(n)
        try {
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val hiStr = (split.highlightSat / 100f).coerceIn(0f, 1f) * 0.45f
            val shStr = (split.shadowSat / 100f).coerceIn(0f, 1f) * 0.45f
            val splitPivot = (0.5f - (split.balance / 100f) * 0.35f).coerceIn(0.15f, 0.85f)

            val centerHues = FloatArray(8) { HslColorChannel.entries[it].centerHueDeg }

            // Precompute 360-entry Hue Adjustment LUT once (eliminates 8x cos() per pixel!)
            val dHueLut = if (hasHsl) FloatArray(360) else null
            val dSatLut = if (hasHsl) FloatArray(360) else null
            val dLumLut = if (hasHsl) FloatArray(360) else null
            if (hasHsl && dHueLut != null && dSatLut != null && dLumLut != null) {
                val radius = 45f
                val invRadiusPi = (PI / radius).toFloat()
                for (hDeg in 0 until 360) {
                    val hf = hDeg.toFloat()
                    var dh = 0f
                    var ds = 0f
                    var dl = 0f
                    for (cIdx in 0 until 8) {
                        val adj = channels[cIdx]
                        if (adj.isNeutral()) continue
                        var dist = abs(hf - centerHues[cIdx])
                        if (dist > 180f) dist = 360f - dist
                        if (dist < radius) {
                            val wCh = 0.5f * (1f + cos(dist * invRadiusPi))
                            dh += adj.hueShift * wCh
                            ds += (adj.satShift / 100f) * wCh
                            dl += (adj.lumShift / 100f) * 0.45f * wCh
                        }
                    }
                    dHueLut[hDeg] = dh
                    dSatLut[hDeg] = ds
                    dLumLut[hDeg] = dl
                }
            }

            if (hasHsl || hasSplit) {
                val hiR = hiRgb[0]; val hiG = hiRgb[1]; val hiB = hiRgb[2]
                val shR = shRgb[0]; val shG = shRgb[1]; val shB = shRgb[2]
                val invHiSpan = 1f / (1f - splitPivot).coerceAtLeast(0.05f)
                val invShSpan = 1f / splitPivot.coerceAtLeast(0.05f)
                val inv255 = 1f / 255f

                OfflineParallelCompute.parallelRange(0, n, minParallelItems = 8_192) { start, end ->
                    for (i in start until end) {
                        val px = pixels[i]
                        val a = (px ushr 24) and 0xFF
                        if (a == 0) continue

                        var r = ((px ushr 16) and 0xFF) * inv255
                        var g = ((px ushr 8) and 0xFF) * inv255
                        var b = (px and 0xFF) * inv255

                        if (hasHsl && dHueLut != null && dSatLut != null && dLumLut != null) {
                            val cMax = max(r, max(g, b))
                            val cMin = min(r, min(g, b))
                            val delta = cMax - cMin
                            var l = (cMax + cMin) * 0.5f
                            var s = if (delta < 1e-5f) 0f else delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-4f)
                            val satGate = (s * 4f).coerceIn(0f, 1f)
                            if (satGate > 0.01f && delta >= 1e-5f) {
                                var hue = when (cMax) {
                                    r -> 60f * (((g - b) / delta) % 6f)
                                    g -> 60f * (((b - r) / delta) + 2f)
                                    else -> 60f * (((r - g) / delta) + 4f)
                                }
                                if (hue < 0f) hue += 360f
                                val hIdx = hue.toInt().coerceIn(0, 359)
                                val dHue = dHueLut[hIdx] * satGate
                                val dSat = dSatLut[hIdx] * satGate
                                val dLum = dLumLut[hIdx] * satGate
                                if (abs(dHue) > 0.01f || abs(dSat) > 0.001f || abs(dLum) > 0.001f) {
                                    hue = ((hue + dHue) % 360f + 360f) % 360f
                                    s = (s * (1f + dSat)).coerceIn(0f, 1f)
                                    l = (l + dLum).coerceIn(0f, 1f)

                                    // Zero-allocation inline HSL -> RGB
                                    val c = (1f - abs(2f * l - 1f)) * s
                                    val hSect = hue / 60f
                                    val x = c * (1f - abs((hSect % 2f) - 1f))
                                    val m = l - c * 0.5f
                                    val r1: Float
                                    val g1: Float
                                    val b1: Float
                                    when {
                                        hue < 60f -> { r1 = c; g1 = x; b1 = 0f }
                                        hue < 120f -> { r1 = x; g1 = c; b1 = 0f }
                                        hue < 180f -> { r1 = 0f; g1 = c; b1 = x }
                                        hue < 240f -> { r1 = 0f; g1 = x; b1 = c }
                                        hue < 300f -> { r1 = x; g1 = 0f; b1 = c }
                                        else -> { r1 = c; g1 = 0f; b1 = x }
                                    }
                                    r = (r1 + m).coerceIn(0f, 1f)
                                    g = (g1 + m).coerceIn(0f, 1f)
                                    b = (b1 + m).coerceIn(0f, 1f)
                                }
                            }
                        }

                        if (hasSplit) {
                            val luma = 0.299f * r + 0.587f * g + 0.114f * b
                            val hiWeight = ((luma - splitPivot) * invHiSpan).coerceIn(0f, 1f)
                            val shWeight = ((splitPivot - luma) * invShSpan).coerceIn(0f, 1f)
                            if (hiStr > 0.001f && hiWeight > 0.001f) {
                                val t = hiWeight * hiStr
                                r += (hiR - r) * t
                                g += (hiG - g) * t
                                b += (hiB - b) * t
                            }
                            if (shStr > 0.001f && shWeight > 0.001f) {
                                val t = shWeight * shStr
                                r += (shR - r) * t
                                g += (shG - g) * t
                                b += (shB - b) * t
                            }
                        }

                        val ri = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
                        val gi = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
                        val bi = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
                        pixels[i] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
                    }
                }
            }

            // Optional 3x3 Midtone Micro-Contrast Clarity Pass (parallelized across CPU cores)
            if (abs(clarity) >= 0.01f && w >= 3 && h >= 3) {
                val out = StudioMemoryPool.obtainIntArray(n)
                try {
                    System.arraycopy(pixels, 0, out, 0, n)
                    val gain = clarity * 0.85f
                    val inv255 = 1f / 255f
                    OfflineParallelCompute.parallelRows(1, h - 1, w, minPixels = 8_192) { yStart, yEnd ->
                        for (y in yStart until yEnd) {
                            val row = y * w
                            for (x in 1 until w - 1) {
                                val idx = row + x
                                val px = pixels[idx]
                                val a = (px ushr 24) and 0xFF
                                if (a == 0) continue
                                val r = (px ushr 16) and 0xFF
                                val g = (px ushr 8) and 0xFF
                                val b = px and 0xFF
                                val pL = pixels[idx - 1]
                                val pR = pixels[idx + 1]
                                val pU = pixels[idx - w]
                                val pD = pixels[idx + w]
                                val avgR = (((pL ushr 16) and 0xFF) + ((pR ushr 16) and 0xFF) + ((pU ushr 16) and 0xFF) + ((pD ushr 16) and 0xFF)) * 0.25f
                                val avgG = (((pL ushr 8) and 0xFF) + ((pR ushr 8) and 0xFF) + ((pU ushr 8) and 0xFF) + ((pD ushr 8) and 0xFF)) * 0.25f
                                val avgB = ((pL and 0xFF) + (pR and 0xFF) + (pU and 0xFF) + (pD and 0xFF)) * 0.25f
                                val luma = (0.299f * r + 0.587f * g + 0.114f * b) * inv255
                                val midWeight = (4f * luma * (1f - luma)).coerceIn(0.15f, 1f)
                                val effGain = gain * midWeight
                                val nr = (r + (r - avgR) * effGain + 0.5f).toInt().coerceIn(0, 255)
                                val ng = (g + (g - avgG) * effGain + 0.5f).toInt().coerceIn(0, 255)
                                val nb = (b + (b - avgB) * effGain + 0.5f).toInt().coerceIn(0, 255)
                                out[idx] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                            }
                        }
                    }
                    System.arraycopy(out, 0, pixels, 0, n)
                } finally {
                    StudioMemoryPool.recycleIntArray(out)
                }
            }

            bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        } finally {
            StudioMemoryPool.recycleIntArray(pixels)
        }
    }

    private fun hslToRgbUnit(hDeg: Float, s: Float, l: Float): FloatArray {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs(((hDeg / 60f) % 2f) - 1f))
        val m = l - c * 0.5f
        val r1: Float
        val g1: Float
        val b1: Float
        when {
            hDeg < 60f -> { r1 = c; g1 = x; b1 = 0f }
            hDeg < 120f -> { r1 = x; g1 = c; b1 = 0f }
            hDeg < 180f -> { r1 = 0f; g1 = c; b1 = x }
            hDeg < 240f -> { r1 = 0f; g1 = x; b1 = c }
            hDeg < 300f -> { r1 = x; g1 = 0f; b1 = c }
            else -> { r1 = c; g1 = 0f; b1 = x }
        }
        return floatArrayOf(
            (r1 + m).coerceIn(0f, 1f),
            (g1 + m).coerceIn(0f, 1f),
            (b1 + m).coerceIn(0f, 1f)
        )
    }

    // -------------------------------------------------------------------------
    // 4. PRECISION BEZIER TANGENT HANDLE BREAKING & MIRRORING
    // -------------------------------------------------------------------------

    /**
     * Updates a Bezier anchor's control handles according to [mode]:
     * - [PathHandleMode.CUSP]: moves only the dragged handle (`draggedControlIndex` 1 = cp1, 2 = cp2)
     * - [PathHandleMode.SMOOTH]: keeps opposite handle collinear while preserving its existing length
     * - [PathHandleMode.SYMMETRIC]: mirrors both angle and exact length onto the opposite handle
     */
    fun applyHandleModeToNode(
        node: PathShapeNode,
        draggedControlIndex: Int,
        newCtrlX: Float,
        newCtrlY: Float,
        mode: PathHandleMode
    ): PathShapeNode {
        val dx = newCtrlX - node.x
        val dy = newCtrlY - node.y
        val len = hypot(dx, dy)

        return when (mode) {
            PathHandleMode.CUSP -> {
                if (draggedControlIndex == 1) {
                    node.copy(cp1x = newCtrlX, cp1y = newCtrlY, isSmooth = false)
                } else {
                    node.copy(cp2x = newCtrlX, cp2y = newCtrlY, isSmooth = false)
                }
            }
            PathHandleMode.SYMMETRIC -> {
                if (draggedControlIndex == 1) {
                    node.copy(
                        cp1x = newCtrlX,
                        cp1y = newCtrlY,
                        cp2x = node.x - dx,
                        cp2y = node.y - dy,
                        isSmooth = true
                    )
                } else {
                    node.copy(
                        cp2x = newCtrlX,
                        cp2y = newCtrlY,
                        cp1x = node.x - dx,
                        cp1y = node.y - dy,
                        isSmooth = true
                    )
                }
            }
            PathHandleMode.SMOOTH -> {
                if (len < 1e-3f) {
                    if (draggedControlIndex == 1) node.copy(cp1x = newCtrlX, cp1y = newCtrlY, isSmooth = true)
                    else node.copy(cp2x = newCtrlX, cp2y = newCtrlY, isSmooth = true)
                } else {
                    val ux = -dx / len
                    val uy = -dy / len
                    if (draggedControlIndex == 1) {
                        val oppLen = hypot(node.cp2x - node.x, node.cp2y - node.y).coerceAtLeast(len * 0.25f)
                        node.copy(
                            cp1x = newCtrlX,
                            cp1y = newCtrlY,
                            cp2x = node.x + ux * oppLen,
                            cp2y = node.y + uy * oppLen,
                            isSmooth = true
                        )
                    } else {
                        val oppLen = hypot(node.cp1x - node.x, node.cp1y - node.y).coerceAtLeast(len * 0.25f)
                        node.copy(
                            cp2x = newCtrlX,
                            cp2y = newCtrlY,
                            cp1x = node.x + ux * oppLen,
                            cp1y = node.y + uy * oppLen,
                            isSmooth = true
                        )
                    }
                }
            }
        }
    }
}
