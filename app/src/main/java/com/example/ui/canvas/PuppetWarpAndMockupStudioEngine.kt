package com.example.ui.canvas

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import com.example.data.model.DesignLayer
import com.example.data.model.FreeformGradientPin
import com.example.data.model.LiveBooleanOperation
import com.example.data.model.PuppetWarpPin
import com.example.data.model.SmartMockupTemplate
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Live On-Canvas Puppet Warp Pin Mesh Rigging, Freeform Multi-Point Color Diffusion Gradients,
 * Live Non-Destructive Boolean Compound Groups (Pathfinder Groups), and Live Smart Mockup Studio Backdrops.
 */
object PuppetWarpAndMockupStudioEngine {

    private val freeformLutCache = object : LruCache<Int, Bitmap>(24) {}

    /**
     * Deforms a layer-local coordinate `(localX, localY)` in `[0..w] x [0..h]` using closed-form
     * **2D Similarity Moving Least Squares (MLS)** (Schaefer et al.) across all active [PuppetWarpPin] anchors.
     *
     * Unlike naive IDW translation blending, Similarity MLS preserves local angles, rotations, and
     * organic limb bending with zero mesh tearing or aspect-ratio shear.
     */
    fun deformPointByPuppetPins(
        localX: Float,
        localY: Float,
        w: Float,
        h: Float,
        pins: List<PuppetWarpPin>
    ): PointF {
        if (pins.isEmpty() || w <= 1f || h <= 1f) return PointF(localX, localY)

        // When only 1 pin is placed, add gentle fixed boundary corner anchors (far from the pin)
        // so dragging a single pin bends the shape organically instead of rigidly translating the whole layer.
        val effectiveCount: Int
        val pxArr: FloatArray
        val pyArr: FloatArray
        val qxArr: FloatArray
        val qyArr: FloatArray
        val stiffArr: FloatArray

        if (pins.size == 1) {
            val p0 = pins[0]
            val p0x = p0.originU * w
            val p0y = p0.originV * h
            val corners = arrayOf(0f to 0f, w to 0f, w to h, 0f to h)
            val minCornerDist = min(w, h) * 0.14f
            val activeCorners = corners.filter { (cx, cy) -> hypot(cx - p0x, cy - p0y) > minCornerDist }
            effectiveCount = 1 + activeCorners.size
            pxArr = FloatArray(effectiveCount)
            pyArr = FloatArray(effectiveCount)
            qxArr = FloatArray(effectiveCount)
            qyArr = FloatArray(effectiveCount)
            stiffArr = FloatArray(effectiveCount)
            pxArr[0] = p0x; pyArr[0] = p0y
            qxArr[0] = p0.currentU * w; qyArr[0] = p0.currentV * h
            stiffArr[0] = p0.stiffness.coerceIn(0.2f, 3f)
            activeCorners.forEachIndexed { idx, (cx, cy) ->
                val k = idx + 1
                pxArr[k] = cx; pyArr[k] = cy
                qxArr[k] = cx; qyArr[k] = cy
                stiffArr[k] = 0.35f
            }
        } else {
            effectiveCount = pins.size
            pxArr = FloatArray(effectiveCount)
            pyArr = FloatArray(effectiveCount)
            qxArr = FloatArray(effectiveCount)
            qyArr = FloatArray(effectiveCount)
            stiffArr = FloatArray(effectiveCount)
            for (i in 0 until effectiveCount) {
                val pin = pins[i]
                pxArr[i] = pin.originU * w
                pyArr[i] = pin.originV * h
                qxArr[i] = pin.currentU * w
                qyArr[i] = pin.currentV * h
                stiffArr[i] = pin.stiffness.coerceIn(0.2f, 3f)
            }
        }

        // Step 1: Inverse-distance weights & weighted centroids (p*, q*)
        val diagSq = (w * w + h * h).coerceAtLeast(1f)
        val eps = diagSq * 1e-6f
        val weights = FloatArray(effectiveCount)
        var sumW = 0f
        var pStarX = 0f
        var pStarY = 0f
        var qStarX = 0f
        var qStarY = 0f

        for (i in 0 until effectiveCount) {
            val dx = localX - pxArr[i]
            val dy = localY - pyArr[i]
            val distSq = dx * dx + dy * dy
            if (distSq < 1e-3f) {
                // Exact interpolation at control pin origin
                return PointF(qxArr[i], qyArr[i])
            }
            val wi = stiffArr[i] / (distSq + eps)
            weights[i] = wi
            sumW += wi
            pStarX += wi * pxArr[i]
            pStarY += wi * pyArr[i]
            qStarX += wi * qxArr[i]
            qStarY += wi * qyArr[i]
        }

        if (sumW <= 1e-8f) return PointF(localX, localY)
        pStarX /= sumW
        pStarY /= sumW
        qStarX /= sumW
        qStarY /= sumW

        // Step 2: Closed-form 2D Similarity MLS matrix c = a + i*b minimizing sum_i w_i |c * pHat_i - qHat_i|^2
        var muS = 0f
        var numA = 0f
        var numB = 0f
        for (i in 0 until effectiveCount) {
            val wi = weights[i]
            val phx = pxArr[i] - pStarX
            val phy = pyArr[i] - pStarY
            val qhx = qxArr[i] - qStarX
            val qhy = qyArr[i] - qStarY
            muS += wi * (phx * phx + phy * phy)
            numA += wi * (qhx * phx + qhy * phy)
            numB += wi * (qhy * phx - qhx * phy)
        }

        val vx = localX - pStarX
        val vy = localY - pStarY
        if (muS <= 1e-6f) {
            return PointF(qStarX + vx, qStarY + vy)
        }

        val a = numA / muS
        val b = numB / muS
        val outX = qStarX + (a * vx - b * vy)
        val outY = qStarY + (b * vx + a * vy)
        return PointF(outX, outY)
    }

    /**
     * Subdivides [sourcePath] contours and deforms every vertex smoothly via [deformPointByPuppetPins].
     */
    fun deformPathByPuppetPins(
        sourcePath: Path,
        w: Float,
        h: Float,
        pins: List<PuppetWarpPin>
    ): Path {
        if (pins.isEmpty()) return sourcePath
        val hasDisplacement = pins.any {
            kotlin.math.abs(it.currentU - it.originU) > 0.001f ||
                kotlin.math.abs(it.currentV - it.originV) > 0.001f
        }
        if (!hasDisplacement) return sourcePath

        val out = Path()
        out.fillType = sourcePath.fillType
        val pm = PathMeasure(sourcePath, false)
        val pos = FloatArray(2)
        val stepPx = 4.5f

        do {
            val length = pm.length
            if (length > 0.5f) {
                val steps = (length / stepPx).toInt().coerceIn(8, 360)
                for (i in 0..steps) {
                    val d = (i.toFloat() / steps) * length
                    if (pm.getPosTan(d, pos, null)) {
                        val pt = deformPointByPuppetPins(pos[0], pos[1], w, h, pins)
                        if (i == 0) {
                            out.moveTo(pt.x, pt.y)
                        } else {
                            out.lineTo(pt.x, pt.y)
                        }
                    }
                }
                if (pm.isClosed) {
                    out.close()
                }
            }
        } while (pm.nextContour())

        return if (out.isEmpty) sourcePath else out
    }

    /**
     * Renders a bitmap deformed through a 16x16 Puppet Warp pin lattice using `Canvas.drawBitmapMesh`.
     */
    fun drawPuppetWarpedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        w: Float,
        h: Float,
        pins: List<PuppetWarpPin>,
        paint: Paint
    ) {
        val cols = 16
        val rows = 16
        val vertFloats = (cols + 1) * (rows + 1) * 2
        val verts = StudioMemoryPool.obtainFloatArray(vertFloats)
        try {
            var nativeOk = false
            if (com.example.nativecore.NativePixelVectBridge.isNativeAvailable && pins.isNotEmpty()) {
                val orig = FloatArray(pins.size * 2)
                val targ = FloatArray(pins.size * 2)
                val stiff = FloatArray(pins.size)
                for (i in pins.indices) {
                    val p = pins[i]
                    orig[i * 2] = p.originU * w
                    orig[i * 2 + 1] = p.originV * h
                    targ[i * 2] = p.currentU * w
                    targ[i * 2 + 1] = p.currentV * h
                    stiff[i] = p.stiffness
                }
                nativeOk = com.example.nativecore.NativePixelVectBridge.tryDeformGridMlsPuppet(
                    w, h, cols, rows, orig, targ, stiff, verts
                )
            }
            if (!nativeOk) {
                var idx = 0
                for (r in 0..rows) {
                    val ly = (r.toFloat() / rows) * h
                    for (c in 0..cols) {
                        val lx = (c.toFloat() / cols) * w
                        val pt = deformPointByPuppetPins(lx, ly, w, h, pins)
                        verts[idx++] = pt.x
                        verts[idx++] = pt.y
                    }
                }
            }
            canvas.drawBitmapMesh(bitmap, cols, rows, verts, 0, null, 0, paint)
        } finally {
            StudioMemoryPool.recycleFloatArray(verts)
        }
    }

    /**
     * Synthesizes a multi-point inverse-distance Freeform Color Diffusion Shader for [pins] across `(w, h)`.
     */
    fun createFreeformGradientShader(
        w: Float,
        h: Float,
        pins: List<FreeformGradientPin>,
        alpha: Int
    ): Shader? {
        if (pins.isEmpty() || w <= 1f || h <= 1f) return null
        val lutW = 72
        val lutH = 72
        val cacheKey = pins.hashCode() * 31 + alpha

        val lutBitmap = freeformLutCache.get(cacheKey) ?: run {
            val pixels = IntArray(lutW * lutH)
            val eps = 0.0025f
            for (y in 0 until lutH) {
                val v = y.toFloat() / (lutH - 1)
                for (x in 0 until lutW) {
                    val u = x.toFloat() / (lutW - 1)
                    var sumW = 0f
                    var sumR = 0f
                    var sumG = 0f
                    var sumB = 0f
                    var sumA = 0f

                    for (pin in pins) {
                        val du = (u - pin.u) / pin.spread.coerceIn(0.15f, 1.5f)
                        val dv = (v - pin.v) / pin.spread.coerceIn(0.15f, 1.5f)
                        val distSq = du * du + dv * dv
                        val weight = 1f / ((distSq + eps) * (distSq + eps))
                        sumW += weight
                        sumR += Color.red(pin.colorArgb) * weight
                        sumG += Color.green(pin.colorArgb) * weight
                        sumB += Color.blue(pin.colorArgb) * weight
                        sumA += Color.alpha(pin.colorArgb) * weight
                    }

                    val invW = if (sumW > 0f) 1f / sumW else 0f
                    val r = (sumR * invW).toInt().coerceIn(0, 255)
                    val g = (sumG * invW).toInt().coerceIn(0, 255)
                    val b = (sumB * invW).toInt().coerceIn(0, 255)
                    val a = (((sumA * invW) / 255f) * alpha).toInt().coerceIn(0, 255)
                    pixels[y * lutW + x] = Color.argb(a, r, g, b)
                }
            }
            Bitmap.createBitmap(pixels, lutW, lutH, Bitmap.Config.ARGB_8888).also {
                freeformLutCache.put(cacheKey, it)
            }
        }

        val shader = BitmapShader(lutBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val matrix = Matrix().apply {
            setScale(w / lutW.toFloat(), h / lutH.toFloat())
        }
        shader.setLocalMatrix(matrix)
        return shader
    }

    /**
     * Combines visible child layers of a `GROUP` layer non-destructively in artboard coordinates
     * using `Path.Op` (`UNION`, `DIFFERENCE`, `INTERSECT`, `XOR`) when `groupLayer.liveBooleanOp != NONE`.
     */
    fun computeLiveBooleanGroupPath(
        groupLayer: DesignLayer,
        allLayers: List<DesignLayer>,
        buildLayerLocalPath: (DesignLayer) -> Path
    ): Path? {
        val op = groupLayer.liveBooleanOp
        if (op == LiveBooleanOperation.NONE) return null

        val children = allLayers.filter { child ->
            child.visible &&
                !child.isGroup &&
                (child.groupId == groupLayer.id || groupLayer.childIds.contains(child.id))
        }
        if (children.isEmpty()) return null

        val pathOp = when (op) {
            LiveBooleanOperation.UNION -> Path.Op.UNION
            LiveBooleanOperation.SUBTRACT -> Path.Op.DIFFERENCE
            LiveBooleanOperation.INTERSECT -> Path.Op.INTERSECT
            LiveBooleanOperation.EXCLUDE -> Path.Op.XOR
            LiveBooleanOperation.NONE -> return null
        }

        var accumulated: Path? = null
        val matrix = Matrix()

        for (child in children) {
            val localPath = buildLayerLocalPath(child)
            if (localPath.isEmpty) continue

            val px = child.width * child.pivotX
            val py = child.height * child.pivotY
            matrix.reset()
            matrix.postTranslate(-px, -py)
            matrix.postScale(child.scaleX, child.scaleY)
            matrix.postRotate(child.rotation)
            matrix.postTranslate(child.x + px, child.y + py)

            val worldChildPath = Path(localPath)
            worldChildPath.transform(matrix)

            if (accumulated == null) {
                accumulated = worldChildPath
            } else {
                accumulated.op(worldChildPath, pathOp)
            }
        }
        return accumulated
    }

    /**
     * Optional exact Rust polygon boolean helper for flattened closed contours (`[x0, y0, x1, y1, ...]`).
     * Returns an Android [Path] when `libpixelvect_core.so` is bundled, or `null` to fall back to Skia `Path.Op`.
     */
    fun tryBooleanPolygonsNative(
        polyAFlat: FloatArray,
        polyBFlat: FloatArray,
        op: LiveBooleanOperation
    ): Path? {
        val opCode = when (op) {
            LiveBooleanOperation.UNION -> com.example.nativecore.NativePixelVectBridge.POLY_OP_UNION
            LiveBooleanOperation.SUBTRACT -> com.example.nativecore.NativePixelVectBridge.POLY_OP_SUBTRACT
            LiveBooleanOperation.INTERSECT -> com.example.nativecore.NativePixelVectBridge.POLY_OP_INTERSECT
            LiveBooleanOperation.EXCLUDE -> com.example.nativecore.NativePixelVectBridge.POLY_OP_EXCLUDE
            LiveBooleanOperation.NONE -> return null
        }
        val packed = com.example.nativecore.NativePixelVectBridge.tryBooleanPolygonOp(polyAFlat, polyBFlat, opCode)
            ?: return null
        if (packed.size < 2) return null
        val contourCount = packed[0].toInt()
        if (contourCount <= 0) return null
        val result = Path()
        var idx = 1
        for (c in 0 until contourCount) {
            if (idx >= packed.size) break
            val pts = packed[idx].toInt()
            idx++
            if (pts < 3 || idx + pts * 2 > packed.size) break
            result.moveTo(packed[idx], packed[idx + 1])
            for (p in 1 until pts) {
                result.lineTo(packed[idx + p * 2], packed[idx + p * 2 + 1])
            }
            result.close()
            idx += pts * 2
        }
        return if (result.isEmpty) null else result
    }

    // Live Smart Mockups Studio renderer removed — Puppet Warp Pin Rigging & Live Boolean Pathfinder remain active above.


    private fun applyAlpha(color: Int, alpha: Int): Int {
        val a = ((Color.alpha(color) / 255f) * alpha).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
}
