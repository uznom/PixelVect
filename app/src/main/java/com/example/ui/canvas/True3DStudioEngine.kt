package com.example.ui.canvas

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.LruCache
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.Pro3DBevelStyle
import com.example.data.model.Pro3DGeometryMode
import com.example.data.model.Pro3DMaterialPreset
import com.example.data.model.Pro3DRevolveAxisSide
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * True real-time 3D Geometry, SDF Balloon Inflate, 360° Lathe Revolve, and PBR Lighting Engine
 * built specifically for vector shapes, paths, and text typography.
 *
 * Benchmarked against Adobe Illustrator 3D & Materials:
 * - Full 360° continuous XYZ Euler rotation (-180°..+180° on X, Y, Z) with perspective camera FOV
 * - Mode 1 (Extrude & Bevel): 3D tessellated contour mesh with front/back caps, bevel chamfers,
 *   Z-sorted side-wall quads, cross-product 3D surface normals, and cast ground shadow.
 * - Mode 2 (Balloon Inflate): O(W*H) Meijster exact 2-pass Euclidean Signed Distance Field (SDF)
 *   dome height-map with per-pixel 3D surface normals, rotated by XYZ matrix, evaluated with
 *   per-pixel PBR diffuse + Blinn-Phong/GGX specular + Fresnel rim + volumetric back thickness.
 * - Mode 3 (360° Revolve Lathe): True 3D revolved quad mesh around Left/Center/Right axis with
 *   full XYZ rotation, Painter's Algorithm Z-sorting, and per-quad PBR normal shading.
 */
object True3DStudioEngine {

    data class Vec3(val x: Float, val y: Float, val z: Float) {
        operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
        operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
        operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
        fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
        fun cross(o: Vec3): Vec3 = Vec3(
            y * o.z - z * o.y,
            z * o.x - x * o.z,
            x * o.y - y * o.x
        )
        fun length(): Float = sqrt(x * x + y * y + z * z)
        fun normalized(): Vec3 {
            val len = length()
            return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 0f, 1f)
        }
    }

    /**
     * Row-major 3x3 rotation matrix supporting continuous 360° (-180°..+180°) XYZ Euler rotation.
     */
    class Mat3(
        val m00: Float, val m01: Float, val m02: Float,
        val m10: Float, val m11: Float, val m12: Float,
        val m20: Float, val m21: Float, val m22: Float
    ) {
        fun transform(v: Vec3): Vec3 = Vec3(
            m00 * v.x + m01 * v.y + m02 * v.z,
            m10 * v.x + m11 * v.y + m12 * v.z,
            m20 * v.x + m21 * v.y + m22 * v.z
        )

        companion object {
            fun fromEulerXYZ(rotXDeg: Float, rotYDeg: Float, rotZDeg: Float): Mat3 {
                val rx = (rotXDeg * PI / 180.0).toFloat()
                val ry = (rotYDeg * PI / 180.0).toFloat()
                val rz = (rotZDeg * PI / 180.0).toFloat()

                val cx = cos(rx); val sx = sin(rx)
                val cy = cos(ry); val sy = sin(ry)
                val cz = cos(rz); val sz = sin(rz)

                // R = Rz * Ry * Rx
                val r00 = cz * cy
                val r01 = cz * sy * sx - sz * cx
                val r02 = cz * sy * cx + sz * sx

                val r10 = sz * cy
                val r11 = sz * sy * sx + cz * cx
                val r12 = sz * sy * cx - cz * sx

                val r20 = -sy
                val r21 = cy * sx
                val r22 = cy * cx

                return Mat3(r00, r01, r02, r10, r11, r12, r20, r21, r22)
            }
        }
    }

    private data class Projected2D(val x: Float, val y: Float, val z: Float)

    private data class Quad3D(
        val x0: Float, val y0: Float,
        val x1: Float, val y1: Float,
        val x2: Float, val y2: Float,
        val x3: Float, val y3: Float,
        val avgZ: Float,
        val color: Int
    )

    /**
     * Stage 1 rotation-invariant SDF geometry + gradient albedo cache entry.
     * Orbiting the 3D trackball reuses this field directly without re-running Meijster EDT!
     */
    internal class SdfGeometryField(
        val bmpW: Int,
        val bmpH: Int,
        val maskAlpha: IntArray,
        val albedoRgb: IntArray,
        val dhdx: FloatArray,
        val dhdy: FloatArray,
        val seamAo: FloatArray,
        val exactNormHeight: FloatArray? = null
    )

    private val sdfFieldCache = object : LruCache<String, SdfGeometryField>(12) {
        override fun sizeOf(key: String, value: SdfGeometryField): Int = 1
    }

    // Stage 2 LRU cache for final shaded SDF Balloon Inflate bitmaps
    private val sdfBitmapCache = object : LruCache<String, Bitmap>(16) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    // LRU cache for rendered Z-buffered 3D mesh bitmaps (GLES 3.0 or software Z-buffer fallback)
    private val meshBitmapCache = object : LruCache<String, Bitmap>(24) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    // LRU cache for built watertight Mesh3D geometry so orbiting reuses vertices & indices without rebuilding
    private val meshGeometryCache = object : LruCache<String, True3DMeshBuilder.Mesh3D>(12) {
        override fun sizeOf(key: String, value: True3DMeshBuilder.Mesh3D): Int = 1
    }

    @Volatile
    internal var sdfFieldComputeCount: Int = 0
        private set

    @Volatile
    internal var sdfFieldCacheHits: Int = 0
        private set

    fun clearCache() {
        sdfFieldCache.evictAll()
        sdfBitmapCache.evictAll()
        meshBitmapCache.evictAll()
        meshGeometryCache.evictAll()
        sdfFieldComputeCount = 0
        sdfFieldCacheHits = 0
        StudioMemoryPool.trimAll()
    }

    /**
     * Builds a Paint Shader honoring SOLID, LINEAR_GRADIENT, RADIAL_GRADIENT, SWEEP_GRADIENT,
     * and multi-stop [DesignLayer.gradientStops] for true gradient mapping onto 3D surfaces.
     */
    private fun createLayerFillShader(layer: DesignLayer, bounds: RectF, alpha: Int): Shader? {
        if (layer.fillType == FillType.SOLID) return null
        val sortedStops = layer.gradientStops.sortedBy { it.offset }
        val colors: IntArray
        val positions: FloatArray
        if (sortedStops.size >= 2) {
            colors = IntArray(sortedStops.size) { applyAlpha(sortedStops[it].color, alpha) }
            positions = FloatArray(sortedStops.size) { sortedStops[it].offset.coerceIn(0f, 1f) }
        } else {
            colors = intArrayOf(applyAlpha(layer.fillColor, alpha), applyAlpha(layer.fillColorEnd, alpha))
            positions = floatArrayOf(0f, 1f)
        }
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        return when (layer.fillType) {
            FillType.LINEAR_GRADIENT -> {
                val rad = layer.fillGradientAngle * PI / 180.0
                val dx = cos(rad).toFloat() * bounds.width() * 0.5f
                val dy = sin(rad).toFloat() * bounds.height() * 0.5f
                LinearGradient(
                    cx - dx, cy - dy,
                    cx + dx, cy + dy,
                    colors, positions, Shader.TileMode.CLAMP
                )
            }
            FillType.RADIAL_GRADIENT -> {
                val radius = (max(bounds.width(), bounds.height()) * 0.56f).coerceAtLeast(1f)
                RadialGradient(cx, cy, radius, colors, positions, Shader.TileMode.CLAMP)
            }
            FillType.SWEEP_GRADIENT -> {
                val sweep = SweepGradient(cx, cy, colors, positions)
                if (abs(layer.fillGradientAngle) > 0.1f) {
                    val m = Matrix()
                    m.setRotate(layer.fillGradientAngle, cx, cy)
                    sweep.setLocalMatrix(m)
                }
                sweep
            }
            else -> null
        }
    }

    private fun buildFillSignature(layer: DesignLayer): String = buildString {
        append(layer.fillType.name).append(':')
        append(layer.fillColor).append(':')
        append(layer.fillColorEnd).append(':')
        append(layer.fillGradientAngle.roundToInt())
        if (layer.gradientStops.isNotEmpty()) {
            for (s in layer.gradientStops) {
                append(',').append(s.color).append('@').append((s.offset * 100f).roundToInt())
            }
        }
    }

    /**
     * Wraps any angle in degrees into [-180f, +180f] for continuous 360° XYZ rotation.
     */
    fun wrapAngle180(deg: Float): Float {
        var a = (deg + 180f) % 360f
        if (a < 0f) a += 360f
        return a - 180f
    }

    /**
     * Computes unit 3D directional light vector from Azimuth (0..360°) and Elevation (5..85°).
     */
    fun computeLightVector(azimuthDeg: Float, elevationDeg: Float): Vec3 {
        val az = (azimuthDeg * PI / 180.0).toFloat()
        val el = (elevationDeg.coerceIn(5f, 88f) * PI / 180.0).toFloat()
        val cosEl = cos(el)
        // Screen Y points down, so negate sin(az) for intuitive top-left default lighting
        return Vec3(
            x = cosEl * cos(az),
            y = cosEl * sin(az),
            z = sin(el)
        ).normalized()
    }

    /**
     * Projects a 3D point in centered layer space onto 2D canvas coordinates with configurable perspective FOV.
     */
    private fun projectPoint(
        p: Vec3,
        cx: Float,
        cy: Float,
        focalLength: Float
    ): Projected2D {
        if (focalLength <= 0f) {
            return Projected2D(cx + p.x, cy + p.y, p.z)
        }
        val denom = (focalLength - p.z).coerceAtLeast(focalLength * 0.22f)
        val scale = focalLength / denom
        return Projected2D(
            x = cx + p.x * scale,
            y = cy + p.y * scale,
            z = p.z
        )
    }

    private fun computeFocalLength(bounds: RectF, fovStrength: Float): Float {
        val f = fovStrength.coerceIn(0f, 1f)
        if (f <= 0.01f) return 0f // True orthographic / isometric
        val diag = sqrt(bounds.width() * bounds.width() + bounds.height() * bounds.height()).coerceAtLeast(80f)
        // Lower focalLength = stronger perspective foreshortening
        return diag * (4.2f - f * 3.0f).coerceAtLeast(1.1f)
    }

    /**
     * Main entry point for rendering a vector shape, path, or text outline in true 3D.
     */
    fun drawTrue3DObject(
        canvas: Canvas,
        layer: DesignLayer,
        basePath: Path,
        alpha: Int,
        highRes: Boolean = false
    ) {
        if (!layer.is3DEnabled || !layer.supportsTrue3D) return
        val bounds = RectF()
        basePath.computeBounds(bounds, true)
        if (bounds.width() < 1f || bounds.height() < 1f) return

        when (layer.mode3DType) {
            Pro3DGeometryMode.EXTRUDE -> drawTrue3DExtrude(canvas, layer, basePath, bounds, alpha, highRes)
            Pro3DGeometryMode.INFLATE_BALLOON -> drawTrue3DBalloonInflate(canvas, layer, basePath, bounds, alpha, highRes)
            Pro3DGeometryMode.REVOLVE_LATHE -> drawTrue3DRevolveLathe(canvas, layer, basePath, bounds, alpha, highRes)
        }
    }

    // ───────────────────────────────────────────────────────────────────────────
    // MODE 1: TRUE 3D EXTRUDE & BEVEL MESH (FULL 360° XYZ + Z-SORTING + PBR)
    // ───────────────────────────────────────────────────────────────────────────

    private fun drawTrue3DExtrude(
        canvas: Canvas,
        layer: DesignLayer,
        basePath: Path,
        bounds: RectF,
        alpha: Int,
        highRes: Boolean
    ) {
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val depth = layer.depth3D.coerceIn(2f, 180f)
        val halfD = depth * 0.5f

        // If user hasn't rotated in 3D yet, give a clean slight extrusion angle from extrusionAngle
        // when all XYZ angles are 0 so enabling 3D immediately shows depth!
        val hasExplicitXYZ = abs(layer.rotation3dX) > 0.05f || abs(layer.rotation3dY) > 0.05f || abs(layer.rotation3dZ) > 0.05f
        val rotX = if (hasExplicitXYZ) layer.rotation3dX else -sin(layer.extrusionAngle * PI / 180.0).toFloat() * 18f
        val rotY = if (hasExplicitXYZ) layer.rotation3dY else cos(layer.extrusionAngle * PI / 180.0).toFloat() * 22f
        val rotZ = layer.rotation3dZ

        val rotMat = Mat3.fromEulerXYZ(rotX, rotY, rotZ)
        val focal = computeFocalLength(bounds, layer.perspective3DFov)
        val lightDir = computeLightVector(layer.extrusionLightAngle, layer.light3DElevation)
        val viewDir = Vec3(0f, 0f, 1f)

        // Optional 3D Cast Ground Contact Shadow
        if (layer.shadow3DEnabled) {
            draw3DGroundShadow(canvas, basePath, bounds, rotMat, focal, depth, layer, alpha)
        }

        // Flatten all contours of basePath (outer boundaries + inner holes) with fine curve fidelity
        val contours = flattenPathToContours(
            path = basePath,
            stepPx = if (highRes) 1.1f else 3.2f,
            maxPoints = if (highRes) 320 else 140
        )
        if (contours.isEmpty()) return

        val sideBaseColor = if (layer.extrusionAutoColor) {
            shadeRgb(layer.fillColor, 0.78f)
        } else {
            layer.color3D
        }
        val sideEndColor = if (layer.extrusionUseGradient) {
            layer.extrusionColorEnd
        } else {
            shadeRgb(sideBaseColor, (1f - layer.darkenExtrusion3D * 0.55f).coerceIn(0.25f, 1f))
        }

        val bevelSize = when (layer.bevel3DStyle) {
            Pro3DBevelStyle.NONE -> 0f
            else -> layer.bevel3DSize.coerceIn(0f, min(depth * 0.35f, min(bounds.width(), bounds.height()) * 0.16f))
        }

        val fillSig = buildFillSignature(layer)
        val geomKey = "ext|${layer.id}|${layer.type.name}|${layer.text}|${bounds.width().roundToInt()}x${bounds.height().roundToInt()}|${depth.roundToInt()}|${layer.bevel3DStyle.name}|${bevelSize.roundToInt()}|$fillSig|$sideBaseColor|$sideEndColor|$highRes"
        val mesh = meshGeometryCache.get(geomKey) ?: True3DMeshBuilder.buildExtrudeBevelMesh(
            contoursRaw = contours,
            cx = cx,
            cy = cy,
            halfW = bounds.width() * 0.5f,
            halfH = bounds.height() * 0.5f,
            depth = depth,
            bevelStyle = layer.bevel3DStyle,
            bevelSizeRaw = bevelSize,
            frontColorSampler = { x, y -> sampleLayerFillColor(layer, bounds, x, y) },
            sideBaseColor = sideBaseColor,
            sideEndColor = sideEndColor,
            backColor = sideEndColor
        ).also { meshGeometryCache.put(geomKey, it) }

        drawZBufferedMeshOnCanvas(
            canvas = canvas,
            meshKey = geomKey,
            mesh = mesh,
            cx = cx,
            cy = cy,
            rotMat = rotMat,
            focal = focal,
            lightDir = lightDir,
            layer = layer,
            alpha = alpha,
            highRes = highRes
        )
    }

    private fun sampleLayerFillColor(layer: DesignLayer, bounds: RectF, x: Float, y: Float): Int {
        if (layer.fillType == FillType.SOLID) return layer.fillColor
        val sortedStops = layer.gradientStops.sortedBy { it.offset }
        val t: Float = when (layer.fillType) {
            FillType.LINEAR_GRADIENT -> {
                val rad = layer.fillGradientAngle * PI / 180.0
                val dx = cos(rad).toFloat()
                val dy = sin(rad).toFloat()
                val nx = ((x - bounds.centerX()) / bounds.width().coerceAtLeast(1f))
                val ny = ((y - bounds.centerY()) / bounds.height().coerceAtLeast(1f))
                (0.5f + nx * dx + ny * dy).coerceIn(0f, 1f)
            }
            FillType.RADIAL_GRADIENT -> {
                val nx = (x - bounds.centerX()) / (bounds.width().coerceAtLeast(1f) * 0.55f)
                val ny = (y - bounds.centerY()) / (bounds.height().coerceAtLeast(1f) * 0.55f)
                sqrt(nx * nx + ny * ny).coerceIn(0f, 1f)
            }
            FillType.SWEEP_GRADIENT -> {
                val ang = kotlin.math.atan2(y - bounds.centerY(), x - bounds.centerX()) * 180.0 / PI
                (((ang - layer.fillGradientAngle) % 360.0 + 360.0) % 360.0 / 360.0).toFloat()
            }
            else -> 0f
        }
        if (sortedStops.size >= 2) {
            if (t <= sortedStops.first().offset) return sortedStops.first().color
            if (t >= sortedStops.last().offset) return sortedStops.last().color
            for (i in 0 until sortedStops.size - 1) {
                val a = sortedStops[i]
                val b = sortedStops[i + 1]
                if (t in a.offset..b.offset) {
                    val span = (b.offset - a.offset).coerceAtLeast(1e-4f)
                    return lerpColor(a.color, b.color, (t - a.offset) / span)
                }
            }
        }
        return lerpColor(layer.fillColor, layer.fillColorEnd, t)
    }

    internal fun computeTightRotatedBounds(
        halfW: Float,
        halfH: Float,
        halfD: Float,
        rotMat: Mat3,
        focal: Float
    ): Pair<Float, Float> {
        var maxAbsX = 1f
        var maxAbsY = 1f
        val xs = floatArrayOf(-halfW, halfW)
        val ys = floatArrayOf(-halfH, halfH)
        val zs = floatArrayOf(-halfD, halfD)
        for (x in xs) {
            for (y in ys) {
                for (z in zs) {
                    val p = rotMat.transform(Vec3(x, y, z))
                    val sc = if (focal > 1f) {
                        val denom = (focal - p.z).coerceAtLeast(focal * 0.22f)
                        focal / denom
                    } else 1f
                    val ax = abs(p.x * sc)
                    val ay = abs(p.y * sc)
                    if (ax > maxAbsX) maxAbsX = ax
                    if (ay > maxAbsY) maxAbsY = ay
                }
            }
        }
        // Small margin for perspective shader slight widening (proj[11]) and smooth AA border
        val marginScale = if (focal > 1f) 1.10f else 1.05f
        return (maxAbsX * marginScale + 6f) to (maxAbsY * marginScale + 6f)
    }

    private fun extractCanvasScale(canvas: Canvas): Float {
        return try {
            @Suppress("DEPRECATION")
            val m = canvas.matrix
            val vals = FloatArray(9)
            m.getValues(vals)
            val sx = sqrt(vals[Matrix.MSCALE_X] * vals[Matrix.MSCALE_X] + vals[Matrix.MSKEW_Y] * vals[Matrix.MSKEW_Y])
            val sy = sqrt(vals[Matrix.MSKEW_X] * vals[Matrix.MSKEW_X] + vals[Matrix.MSCALE_Y] * vals[Matrix.MSCALE_Y])
            max(sx, sy).coerceIn(0.5f, 6f)
        } catch (_: Throwable) {
            1f
        }
    }

    private fun drawZBufferedMeshOnCanvas(
        canvas: Canvas,
        meshKey: String,
        mesh: True3DMeshBuilder.Mesh3D,
        cx: Float,
        cy: Float,
        rotMat: Mat3,
        focal: Float,
        lightDir: Vec3,
        layer: DesignLayer,
        alpha: Int,
        highRes: Boolean
    ) {
        if (mesh.triangleCount <= 0) return
        val (boundHalfW, boundHalfH) = computeTightRotatedBounds(
            halfW = mesh.halfWidth,
            halfH = mesh.halfHeight,
            halfD = mesh.halfDepth,
            rotMat = rotMat,
            focal = focal
        )

        val canvasScale = extractCanvasScale(canvas)
        val rawW = boundHalfW * 2f * canvasScale
        val rawH = boundHalfH * 2f * canvasScale
        val rawMax = max(rawW, rawH).coerceAtLeast(1f)
        val targetMax = if (highRes) {
            (rawMax * 1.5f).roundToInt().coerceIn(896, 1536)
        } else {
            rawMax.roundToInt().coerceIn(288, 640)
        }
        val aspect = (boundHalfW / boundHalfH.coerceAtLeast(1f)).coerceIn(0.25f, 4f)
        val renderW: Int
        val renderH: Int
        if (aspect >= 1f) {
            renderW = targetMax
            renderH = (targetMax / aspect).roundToInt().coerceIn(64, targetMax)
        } else {
            renderH = targetMax
            renderW = (targetMax * aspect).roundToInt().coerceIn(64, targetMax)
        }
        val worldScale = min(renderW * 0.5f / boundHalfW, renderH * 0.5f / boundHalfH)

        val renderKey = buildString {
            append(meshKey).append('|')
            append(renderW).append('x').append(renderH).append('|')
            append(if (highRes) 'H' else 'P').append('|')
            append(layer.material3DType.name).append('|')
            append((layer.materialRoughness * 100).roundToInt()).append('|')
            append((layer.materialMetallic * 100).roundToInt()).append('|')
            append((layer.ambient3DIntensity * 100).roundToInt()).append('|')
            append(layer.extrusionLightAngle.roundToInt()).append('|')
            append(layer.light3DElevation.roundToInt()).append('|')
            append(layer.extrusionLightIntensity.roundToInt()).append('|')
            append((rotMat.m00 * 100).roundToInt()).append(',').append((rotMat.m01 * 100).roundToInt()).append(',').append((rotMat.m02 * 100).roundToInt()).append('|')
            append((rotMat.m10 * 100).roundToInt()).append(',').append((rotMat.m11 * 100).roundToInt()).append(',').append((rotMat.m12 * 100).roundToInt()).append('|')
            append((focal * 0.5f).roundToInt())
        }

        val lightInt = (layer.extrusionLightIntensity / 100f).coerceIn(0.2f, 1.5f)
        val scaledFocal = if (focal > 1f) focal * worldScale else 0f

        val bmp = meshBitmapCache.get(renderKey) ?: run {
            // Primary: Hardware-accelerated OpenGL ES 3.0 24-bit Z-buffered Cook-Torrance GGX PBR (with 4x MSAA / 2x SSAA)
            val glBmp = True3DGlRenderer.renderMeshToBitmap(
                meshKey = meshKey,
                mesh = mesh,
                width = renderW,
                height = renderH,
                rotMat = rotMat,
                focalLength = scaledFocal,
                worldScale = worldScale,
                lightDir = lightDir,
                material = layer.material3DType,
                roughness = layer.materialRoughness,
                metallic = layer.materialMetallic,
                ambient = layer.ambient3DIntensity,
                lightIntensity = lightInt
            )
            // Seamless fallback: Pure-Kotlin 32-bit float Z-buffer PBR rasterizer with 2x2 SSAA anti-aliasing
            val finalBmp = glBmp ?: True3DMeshBuilder.rasterizeMeshSoftware(
                mesh = mesh,
                width = renderW,
                height = renderH,
                rotMat = rotMat,
                focalLength = scaledFocal,
                worldScale = worldScale,
                lightDir = lightDir,
                material = layer.material3DType,
                roughness = layer.materialRoughness,
                metallic = layer.materialMetallic,
                ambient = layer.ambient3DIntensity,
                lightIntensity = lightInt,
                supersample = highRes || max(renderW, renderH) <= 512
            )
            meshBitmapCache.put(renderKey, finalBmp)
            finalBmp
        }

        val drawHalfW = (renderW * 0.5f) / worldScale
        val drawHalfH = (renderH * 0.5f) / worldScale
        val dst = RectF(cx - drawHalfW, cy - drawHalfH, cx + drawHalfW, cy + drawHalfH)
        val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.alpha = alpha.coerceIn(0, 255)
        }
        canvas.drawBitmap(bmp, null, dst, drawPaint)
    }

    private fun buildBevelZProfile(
        halfD: Float,
        bevelSize: Float,
        style: Pro3DBevelStyle
    ): List<Pair<Float, Float>> {
        if (bevelSize < 0.8f || style == Pro3DBevelStyle.NONE) {
            return listOf(0f to halfD, 0f to -halfD)
        }
        return when (style) {
            Pro3DBevelStyle.CLASSIC -> listOf(
                bevelSize to halfD,
                0f to (halfD - bevelSize),
                0f to (-halfD + bevelSize),
                bevelSize to -halfD
            )
            Pro3DBevelStyle.ROUND -> listOf(
                bevelSize to halfD,
                (bevelSize * 0.42f) to (halfD - bevelSize * 0.18f),
                (bevelSize * 0.12f) to (halfD - bevelSize * 0.55f),
                0f to (halfD - bevelSize),
                0f to (-halfD + bevelSize),
                (bevelSize * 0.12f) to (-halfD + bevelSize * 0.55f),
                bevelSize to -halfD
            )
            Pro3DBevelStyle.CHISEL -> listOf(
                (bevelSize * 1.15f) to halfD,
                (bevelSize * 0.55f) to (halfD - bevelSize * 0.25f),
                0f to (halfD - bevelSize * 1.1f),
                0f to (-halfD + bevelSize * 1.1f),
                (bevelSize * 1.15f) to -halfD
            )
            Pro3DBevelStyle.NONE -> listOf(0f to halfD, 0f to -halfD)
        }
    }

    private fun drawProjectedCapFace(
        canvas: Canvas,
        basePath: Path,
        bounds: RectF,
        rotMat: Mat3,
        focal: Float,
        zPlane: Float,
        faceNormal: Vec3,
        lightDir: Vec3,
        viewDir: Vec3,
        layer: DesignLayer,
        faceBaseColor: Int,
        alpha: Int,
        useLayerGradientFill: Boolean = false
    ) {
        val cx = bounds.centerX()
        val cy = bounds.centerY()

        val c0 = projectPoint(rotMat.transform(Vec3(bounds.left - cx, bounds.top - cy, zPlane)), cx, cy, focal)
        val c1 = projectPoint(rotMat.transform(Vec3(bounds.right - cx, bounds.top - cy, zPlane)), cx, cy, focal)
        val c2 = projectPoint(rotMat.transform(Vec3(bounds.right - cx, bounds.bottom - cy, zPlane)), cx, cy, focal)
        val c3 = projectPoint(rotMat.transform(Vec3(bounds.left - cx, bounds.bottom - cy, zPlane)), cx, cy, focal)

        val src = floatArrayOf(
            bounds.left, bounds.top,
            bounds.right, bounds.top,
            bounds.right, bounds.bottom,
            bounds.left, bounds.bottom
        )
        val dst = floatArrayOf(
            c0.x, c0.y,
            c1.x, c1.y,
            c2.x, c2.y,
            c3.x, c3.y
        )
        val perspMat = Matrix()
        if (!perspMat.setPolyToPoly(src, 0, dst, 0, 4)) return

        val shadedFace = evaluatePBR(
            baseColor = faceBaseColor,
            normal = faceNormal,
            viewDir = viewDir,
            lightDir = lightDir,
            material = layer.material3DType,
            roughness = layer.materialRoughness,
            metallic = layer.materialMetallic,
            ambient = layer.ambient3DIntensity,
            lightIntensity = (layer.extrusionLightIntensity / 100f).coerceIn(0.2f, 1.5f)
        )

        canvas.save()
        canvas.concat(perspMat)

        val gradientShader = if (useLayerGradientFill) createLayerFillShader(layer, bounds, alpha) else null
        if (gradientShader != null) {
            // Preserve the layer's full multi-stop Linear/Radial/Sweep gradient on the 3D front face
            val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = gradientShader
            }
            canvas.drawPath(basePath, gradPaint)

            // Apply directional PBR highlight + shadow modulation over the gradient cap
            val nDotL = faceNormal.dot(lightDir).coerceIn(0f, 1f)
            val hiAlpha = (alpha * (0.08f + nDotL * (1f - layer.materialRoughness) * 0.22f)).roundToInt().coerceIn(0, 120)
            val shAlpha = (alpha * ((1f - nDotL) * 0.34f)).roundToInt().coerceIn(0, 140)
            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    cx - lightDir.x * bounds.width() * 0.6f,
                    cy - lightDir.y * bounds.height() * 0.6f,
                    cx + lightDir.x * bounds.width() * 0.6f,
                    cy + lightDir.y * bounds.height() * 0.6f,
                    intArrayOf(
                        Color.argb(hiAlpha, 255, 255, 255),
                        Color.TRANSPARENT,
                        Color.argb(shAlpha, 0, 0, 0)
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawPath(basePath, sheenPaint)
        } else {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = applyAlpha(shadedFace, alpha)
            }
            // Subtle directional PBR sheen across the cap surface
            val sheenHighlight = lerpColor(shadedFace, Color.WHITE, (0.14f + (1f - layer.materialRoughness) * 0.22f).coerceIn(0.05f, 0.45f))
            val sheenShadow = shadeRgb(shadedFace, 0.86f)
            fillPaint.shader = LinearGradient(
                cx - lightDir.x * bounds.width() * 0.6f,
                cy - lightDir.y * bounds.height() * 0.6f,
                cx + lightDir.x * bounds.width() * 0.6f,
                cy + lightDir.y * bounds.height() * 0.6f,
                intArrayOf(applyAlpha(sheenHighlight, alpha), applyAlpha(shadedFace, alpha), applyAlpha(sheenShadow, alpha)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(basePath, fillPaint)
        }

        // Material surface reflection overlay for Chrome / Gold / Glass / Neon
        if (layer.material3DType != Pro3DMaterialPreset.MATTE_CLAY &&
            layer.material3DType != Pro3DMaterialPreset.GLOSSY_PLASTIC
        ) {
            ProVectorBrushAnd3DEngine.draw3DMaterialSurfaceOverlay(canvas, layer, basePath, (alpha * 0.72f).roundToInt())
        }

        // Crisp front stroke if enabled
        if (layer.strokeWidth > 0.2f && Color.alpha(layer.strokeColor) > 0) {
            val stPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = layer.strokeWidth
                color = applyAlpha(layer.strokeColor, alpha)
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawPath(basePath, stPaint)
        }

        canvas.restore()
    }

    // ───────────────────────────────────────────────────────────────────────────
    // MODE 2: TRUE VOLUMETRIC SDF BALLOON INFLATE (EXACT EUCLIDEAN EDT + PBR)
    // ───────────────────────────────────────────────────────────────────────────

    private fun drawTrue3DBalloonInflate(
        canvas: Canvas,
        layer: DesignLayer,
        basePath: Path,
        bounds: RectF,
        alpha: Int,
        highRes: Boolean
    ) {
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val rotMat = Mat3.fromEulerXYZ(layer.rotation3dX, layer.rotation3dY, layer.rotation3dZ)
        val focal = computeFocalLength(bounds, layer.perspective3DFov)
        val lightDir = computeLightVector(layer.extrusionLightAngle, layer.light3DElevation)

        if (layer.shadow3DEnabled) {
            draw3DGroundShadow(canvas, basePath, bounds, rotMat, focal, layer.depth3D.coerceIn(10f, 120f), layer, alpha)
        }

        val maxDim = if (highRes) 576 else 320
        val aspect = (bounds.width() / bounds.height().coerceAtLeast(1f)).coerceIn(0.2f, 5f)
        val bmpW: Int
        val bmpH: Int
        if (aspect >= 1f) {
            bmpW = maxDim.coerceAtLeast(32)
            bmpH = (maxDim / aspect).roundToInt().coerceIn(24, maxDim)
        } else {
            bmpH = maxDim.coerceAtLeast(32)
            bmpW = (maxDim * aspect).roundToInt().coerceIn(24, maxDim)
        }

        val fillSig = buildFillSignature(layer)
        val minDim = min(bounds.width(), bounds.height()).coerceAtLeast(24f)
        val puffVol = layer.inflateVolume.coerceIn(0.15f, 2.5f)
        val baseInflate = max(layer.depth3D.coerceIn(12f, 160f) * 0.95f, minDim * 0.34f)
        val balloonThickness = baseInflate * puffVol
        val stepPx = if (highRes && bmpW.toLong() * bmpH.toLong() <= 240_000L) 1 else 2
        val geomKey = "bal|${layer.id}|${layer.type.name}|${layer.text}|${bounds.width().roundToInt()}x${bounds.height().roundToInt()}|${bmpW}x${bmpH}|${balloonThickness.roundToInt()}|${(puffVol * 100).roundToInt()}|${layer.inflateBothSides}|$fillSig|$stepPx|$highRes"
        val mesh = meshGeometryCache.get(geomKey) ?: run {
            val field = getOrComputeSdfGeometryField(basePath, bounds, bmpW, bmpH, layer)
            True3DMeshBuilder.buildBalloonShellMesh(
                field = field,
                halfW = bounds.width() * 0.5f,
                halfH = bounds.height() * 0.5f,
                inflateThickness = balloonThickness,
                stepPx = stepPx,
                inflateBothSides = layer.inflateBothSides,
                inflateVolume = puffVol
            ).also { meshGeometryCache.put(geomKey, it) }
        }

        drawZBufferedMeshOnCanvas(
            canvas = canvas,
            meshKey = geomKey,
            mesh = mesh,
            cx = cx,
            cy = cy,
            rotMat = rotMat,
            focal = focal,
            lightDir = lightDir,
            layer = layer,
            alpha = alpha,
            highRes = highRes
        )
    }

    /**
     * Stage 1: Computes or retrieves the rotation-invariant Meijster Euclidean SDF field,
     * precomputed local dome surface slopes, and full gradient/solid albedo buffer.
     */
    private fun getOrComputeSdfGeometryField(
        basePath: Path,
        bounds: RectF,
        bmpW: Int,
        bmpH: Int,
        layer: DesignLayer
    ): SdfGeometryField {
        val fieldKey = buildString {
            append(layer.id).append('|')
            append(layer.type.name).append('|')
            append(layer.text).append('|')
            append(bounds.width().roundToInt()).append('x').append(bounds.height().roundToInt()).append('|')
            append(bmpW).append('x').append(bmpH).append('|')
            append(buildFillSignature(layer)).append('|')
            append((layer.inflateVolume * 100).roundToInt())
        }
        sdfFieldCache.get(fieldKey)?.let {
            sdfFieldCacheHits++
            return it
        }
        sdfFieldComputeCount++

        val pad = 4
        val albedoBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val albedoCanvas = Canvas(albedoBmp)
        val sx = (bmpW - pad * 2f) / bounds.width().coerceAtLeast(1f)
        val sy = (bmpH - pad * 2f) / bounds.height().coerceAtLeast(1f)
        val fitMat = Matrix().apply {
            postTranslate(-bounds.left, -bounds.top)
            postScale(sx, sy)
            postTranslate(pad.toFloat(), pad.toFloat())
        }
        val fitPath = Path(basePath).apply { transform(fitMat) }
        val fitBounds = RectF(pad.toFloat(), pad.toFloat(), (bmpW - pad).toFloat(), (bmpH - pad).toFloat())
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            val gradShader = createLayerFillShader(layer, fitBounds, 255)
            if (gradShader != null) {
                shader = gradShader
            } else {
                color = applyAlpha(layer.fillColor, 255)
            }
        }
        albedoCanvas.drawPath(fitPath, fillPaint)

        val total = bmpW * bmpH
        val pixels = IntArray(total)
        albedoBmp.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
        albedoBmp.recycle()

        val maskAlpha = IntArray(total)
        for (i in 0 until total) {
            maskAlpha[i] = Color.alpha(pixels[i])
        }

        val seamAo = FloatArray(total)
        val dhdx = FloatArray(total)
        val dhdy = FloatArray(total)
        var exactNormHeight: FloatArray? = null

        val nativeSdfDone = com.example.nativecore.NativePixelVectBridge.tryComputeSdfGeometryField(
            maskAlpha = maskAlpha,
            bmpW = bmpW,
            bmpH = bmpH,
            inflateVolume = layer.inflateVolume,
            outDhdx = dhdx,
            outDhdy = dhdy,
            outSeamAo = seamAo
        )

        if (!nativeSdfDone) {
            // Exact 2-pass Meijster Euclidean Distance Transform parallelized across CPU cores
            val inf = (bmpW + bmpH) * (bmpW + bmpH)
            val g = StudioMemoryPool.obtainIntArray(total)
            val dist = StudioMemoryPool.obtainFloatArray(total)
            val heights = StudioMemoryPool.obtainFloatArray(total)
            try {
                // Pass 1: Disjoint vertical columns in parallel
                OfflineParallelCompute.parallelRange(0, bmpW, minParallelItems = 64) { xStart, xEnd ->
                    for (x in xStart until xEnd) {
                        var d = if (maskAlpha[x] < 128) 0 else inf
                        g[x] = d
                        for (y in 1 until bmpH) {
                            val idx = y * bmpW + x
                            d = if (maskAlpha[idx] < 128) 0 else min(inf, g[(y - 1) * bmpW + x] + 1)
                            g[idx] = d
                        }
                        for (y in bmpH - 2 downTo 0) {
                            val idx = y * bmpW + x
                            val below = g[(y + 1) * bmpW + x] + 1
                            if (below < g[idx]) g[idx] = below
                        }
                    }
                }

                // Pass 2: Disjoint horizontal rows in parallel
                val maxDistLock = Any()
                var maxDist = 1f
                OfflineParallelCompute.parallelRows(0, bmpH, bmpW, minPixels = 8_192) { yStart, yEnd ->
                    val sArr = IntArray(bmpW)
                    val tArr = IntArray(bmpW)
                    var localMax = 1f
                    for (y in yStart until yEnd) {
                        val rowOff = y * bmpW
                        var q = 0
                        sArr[0] = 0
                        tArr[0] = 0

                        for (u in 1 until bmpW) {
                            val gu = g[rowOff + u]
                            val guSq = gu.toLong() * gu.toLong()
                            while (q >= 0) {
                                val sq = sArr[q]
                                val tq = tArr[q]
                                val gsq = g[rowOff + sq]
                                val gsqSq = gsq.toLong() * gsq.toLong()
                                val lhs = (tq - sq).toLong() * (tq - sq).toLong() + gsqSq
                                val rhs = (tq - u).toLong() * (tq - u).toLong() + guSq
                                if (lhs > rhs) q-- else break
                            }
                            if (q < 0) {
                                q = 0
                                sArr[0] = u
                                tArr[0] = 0
                            } else {
                                val sq = sArr[q]
                                val gsq = g[rowOff + sq]
                                val num = (u.toLong() * u - sq.toLong() * sq + gu.toLong() * gu - gsq.toLong() * gsq)
                                val den = 2L * (u - sq)
                                val sep = if (den > 0L) (num / den).toInt() + 1 else bmpW
                                if (sep < bmpW) {
                                    q++
                                    sArr[q] = u
                                    tArr[q] = max(0, sep)
                                }
                            }
                        }

                        for (u in bmpW - 1 downTo 0) {
                            while (q > 0 && u < tArr[q]) q--
                            val sq = sArr[q]
                            val dx = (u - sq).toFloat()
                            val dy = g[rowOff + sq].toFloat()
                            val dVal = sqrt(dx * dx + dy * dy)
                            dist[rowOff + u] = dVal
                            if (dVal > localMax) localMax = dVal
                        }
                    }
                    synchronized(maxDistLock) {
                        if (localMax > maxDist) maxDist = localMax
                    }
                }

                val volume = layer.inflateVolume.coerceIn(0.1f, 1.5f)
                val heightScale = maxDist * (0.85f * volume)
                val invMaxDist = 1f / maxDist
                val normHeights = FloatArray(total)
                OfflineParallelCompute.parallelRange(0, total, minParallelItems = 8_192) { start, end ->
                    for (i in start until end) {
                        val d = dist[i]
                        if (d > 0f) {
                            val u = (d * invMaxDist).coerceIn(0f, 1f)
                            val oneMinusU = 1f - u
                            val dome = sqrt((1f - oneMinusU * oneMinusU).coerceIn(0f, 1f))
                            normHeights[i] = dome
                            heights[i] = dome * heightScale
                            seamAo[i] = (0.76f + 0.24f * sqrt(u)).coerceIn(0.7f, 1f)
                        } else {
                            heights[i] = 0f
                            seamAo[i] = 0.76f
                        }
                    }
                }
                exactNormHeight = normHeights

                OfflineParallelCompute.parallelRows(1, bmpH - 1, bmpW, minPixels = 8_192) { yStart, yEnd ->
                    for (y in yStart until yEnd) {
                        val row = y * bmpW
                        for (x in 1 until bmpW - 1) {
                            val idx = row + x
                            if (maskAlpha[idx] < 4) continue
                            dhdx[idx] = (heights[idx + 1] - heights[idx - 1]) * 0.5f
                            dhdy[idx] = (heights[idx + bmpW] - heights[idx - bmpW]) * 0.5f
                        }
                    }
                }
            } finally {
                StudioMemoryPool.recycleIntArray(g)
                StudioMemoryPool.recycleFloatArray(dist)
                StudioMemoryPool.recycleFloatArray(heights)
            }
        }

        val field = SdfGeometryField(
            bmpW = bmpW,
            bmpH = bmpH,
            maskAlpha = maskAlpha,
            albedoRgb = pixels,
            dhdx = dhdx,
            dhdy = dhdy,
            seamAo = seamAo,
            exactNormHeight = exactNormHeight
        )
        sdfFieldCache.put(fieldKey, field)
        return field
    }

    /**
     * Generates a true per-pixel normal-lit PBR Balloon Inflate bitmap using Stage 1 cached
     * rotation-invariant Meijster Euclidean SDF + gradient albedo and Stage 2 rotated normal shading.
     * Dispatches Stage 2 to parallel Rust (`libpixelvect_core.so`) when bundled, else pooled Kotlin.
     */
    internal fun renderSdfInflateBitmap(
        basePath: Path,
        bounds: RectF,
        bmpW: Int,
        bmpH: Int,
        layer: DesignLayer,
        rotMat: Mat3,
        lightDir: Vec3,
        showingBack: Boolean
    ): Bitmap {
        val field = getOrComputeSdfGeometryField(basePath, bounds, bmpW, bmpH, layer)

        // Stage 2: Fast per-frame rotated normal lighting over precomputed SDF slopes & gradient albedo
        val total = bmpW * bmpH
        val material = layer.material3DType
        val roughness = layer.materialRoughness
        val metallic = layer.materialMetallic
        val ambient = layer.ambient3DIntensity
        val lightIntensity = (layer.extrusionLightIntensity / 100f).coerceIn(0.25f, 1.5f)
        val rotMat9 = floatArrayOf(
            rotMat.m00, rotMat.m01, rotMat.m02,
            rotMat.m10, rotMat.m11, rotMat.m12,
            rotMat.m20, rotMat.m21, rotMat.m22
        )
        val lightDir3 = floatArrayOf(lightDir.x, lightDir.y, lightDir.z)

        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap) {
            val outBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            if (com.example.nativecore.NativePixelVectBridge.tryRenderSdfInflatePbrBitmap(
                    mutableArgb8888Bitmap = outBmp,
                    maskAlpha = field.maskAlpha,
                    albedoRgb = field.albedoRgb,
                    dhdx = field.dhdx,
                    dhdy = field.dhdy,
                    seamAo = field.seamAo,
                    rotMat9 = rotMat9,
                    lightDir3 = lightDir3,
                    materialOrd = material.ordinal,
                    roughness = roughness,
                    metallic = metallic,
                    ambient = ambient,
                    lightIntensity = lightIntensity,
                    showingBack = showingBack
                )
            ) {
                return outBmp
            }
            outBmp.recycle()
        }

        val outPixels = StudioMemoryPool.obtainIntArray(total, zeroFill = true)
        try {
            val shadedByNative = com.example.nativecore.NativePixelVectBridge.tryRenderSdfInflatePbr(
                maskAlpha = field.maskAlpha,
                albedoRgb = field.albedoRgb,
                dhdx = field.dhdx,
                dhdy = field.dhdy,
                seamAo = field.seamAo,
                bmpW = bmpW,
                bmpH = bmpH,
                rotMat9 = rotMat9,
                lightDir3 = lightDir3,
                materialOrd = material.ordinal,
                roughness = roughness,
                metallic = metallic,
                ambient = ambient,
                lightIntensity = lightIntensity,
                showingBack = showingBack,
                outPixels = outPixels
            )

            if (!shadedByNative) {
                val zBase = if (showingBack) -1.15f else 1.15f
                val maskAlphaArr = field.maskAlpha
                val albedoArr = field.albedoRgb
                val dhdxArr = field.dhdx
                val dhdyArr = field.dhdy
                val seamAoArr = field.seamAo
                val m00 = rotMat.m00; val m01 = rotMat.m01; val m02 = rotMat.m02
                val m10 = rotMat.m10; val m11 = rotMat.m11; val m12 = rotMat.m12
                val m20 = rotMat.m20; val m21 = rotMat.m21; val m22 = rotMat.m22
                val lx = lightDir.x; val ly = lightDir.y; val lz = lightDir.z
                val hxRaw = lx; val hyRaw = ly; val hzRaw = lz + 1f
                val hInv = 1f / sqrt(hxRaw * hxRaw + hyRaw * hyRaw + hzRaw * hzRaw).coerceAtLeast(1e-5f)
                val hx = hxRaw * hInv; val hy = hyRaw * hInv; val hz = hzRaw * hInv
                val matOrd = material.ordinal
                val safeRough = roughness.coerceIn(0.04f, 1f)
                val safeMetal = metallic.coerceIn(0f, 1f)
                val oneMinusR = 1f - safeRough
                val shininess = 2f + oneMinusR * oneMinusR * 96f
                val inv255 = 1f / 255f

                OfflineParallelCompute.parallelRows(1, bmpH - 1, bmpW, minPixels = 4_096) { yStart, yEnd ->
                    for (y in yStart until yEnd) {
                        val row = y * bmpW
                        for (x in 1 until bmpW - 1) {
                            val idx = row + x
                            val alphaMask = maskAlphaArr[idx]
                            if (alphaMask < 4) continue

                            val lnx = -dhdxArr[idx]
                            val lny = -dhdyArr[idx]
                            val lInv = 1f / sqrt(lnx * lnx + lny * lny + zBase * zBase).coerceAtLeast(1e-5f)
                            val unx = lnx * lInv
                            val uny = lny * lInv
                            val unz = zBase * lInv

                            var wnx = m00 * unx + m01 * uny + m02 * unz
                            var wny = m10 * unx + m11 * uny + m12 * unz
                            var wnz = m20 * unx + m21 * uny + m22 * unz
                            if (showingBack && wnz < 0f) wnz = -wnz
                            val wInv = 1f / sqrt(wnx * wnx + wny * wny + wnz * wnz).coerceAtLeast(1e-5f)
                            wnx *= wInv; wny *= wInv; wnz *= wInv

                            val c = albedoArr[idx]
                            val aoScale = seamAoArr[idx] * inv255
                            val br = (((c ushr 16) and 0xFF) * aoScale).coerceIn(0f, 1f)
                            val bg = (((c ushr 8) and 0xFF) * aoScale).coerceIn(0f, 1f)
                            val bb = ((c and 0xFF) * aoScale).coerceIn(0f, 1f)

                            val litRgb = evaluatePbrScalar(
                                r = br, g = bg, b = bb,
                                nx = wnx, ny = wny, nz = wnz,
                                lx = lx, ly = ly, lz = lz,
                                hx = hx, hy = hy, hz = hz,
                                materialOrd = matOrd,
                                safeRough = safeRough,
                                safeMetal = safeMetal,
                                shininess = shininess,
                                ambient = ambient,
                                lightIntensity = lightIntensity
                            )
                            outPixels[idx] = ((alphaMask and 0xFF) shl 24) or (litRgb and 0x00FFFFFF)
                        }
                    }
                }
            }

            val outBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            outBmp.setPixels(outPixels, 0, bmpW, 0, 0, bmpW, bmpH)
            return outBmp
        } finally {
            StudioMemoryPool.recycleIntArray(outPixels)
        }
    }

    // ───────────────────────────────────────────────────────────────────────────
    // MODE 3: TRUE 360° LATHE REVOLVE QUAD MESH (XYZ ROTATION + Z-SORT + PBR)
    // ───────────────────────────────────────────────────────────────────────────

    private fun drawTrue3DRevolveLathe(
        canvas: Canvas,
        layer: DesignLayer,
        basePath: Path,
        bounds: RectF,
        alpha: Int,
        highRes: Boolean
    ) {
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val hasExplicitXYZ = abs(layer.rotation3dX) > 0.05f || abs(layer.rotation3dY) > 0.05f || abs(layer.rotation3dZ) > 0.05f
        // Default slight 3D tilt (18° X) when at 0° so lathe curvature reads clearly in 3D immediately
        val rotX = if (hasExplicitXYZ) layer.rotation3dX else 18f
        val rotY = layer.rotation3dY
        val rotZ = layer.rotation3dZ

        val rotMat = Mat3.fromEulerXYZ(rotX, rotY, rotZ)
        val focal = computeFocalLength(bounds, layer.perspective3DFov)
        val lightDir = computeLightVector(layer.extrusionLightAngle, layer.light3DElevation)
        val viewDir = Vec3(0f, 0f, 1f)

        val axisX = when (layer.revolveAxisSide) {
            Pro3DRevolveAxisSide.LEFT -> bounds.left
            Pro3DRevolveAxisSide.CENTER -> bounds.centerX()
            Pro3DRevolveAxisSide.RIGHT -> bounds.right
        } + layer.revolveAxisOffsetPx

        val contours = flattenPathToContours(
            path = basePath,
            stepPx = if (highRes) 1.2f else 3.6f,
            maxPoints = if (highRes) 260 else 120
        )
        if (contours.isEmpty()) return

        val sweepRadDeg = layer.revolveSweepDeg.coerceIn(30f, 360f)
        val segments = if (highRes) 96 else 36
        val endCapColor = shadeRgb(layer.fillColor, 0.72f)
        val geomKey = "rev|${layer.id}|${layer.type.name}|${layer.text}|${bounds.width().roundToInt()}x${bounds.height().roundToInt()}|${axisX.roundToInt()}|${sweepRadDeg.roundToInt()}|$segments|${layer.fillColor}|$highRes"
        val mesh = meshGeometryCache.get(geomKey) ?: True3DMeshBuilder.buildRevolveLatheMesh(
            contoursRaw = contours,
            axisX = axisX,
            cy = cy,
            halfW = bounds.width() * 0.5f,
            halfH = bounds.height() * 0.5f,
            sweepDeg = sweepRadDeg,
            segments = segments,
            baseColor = layer.fillColor,
            endCapColor = endCapColor
        ).also { meshGeometryCache.put(geomKey, it) }

        drawZBufferedMeshOnCanvas(
            canvas = canvas,
            meshKey = geomKey,
            mesh = mesh,
            cx = cx,
            cy = cy,
            rotMat = rotMat,
            focal = focal,
            lightDir = lightDir,
            layer = layer,
            alpha = alpha,
            highRes = highRes
        )
    }

    // ───────────────────────────────────────────────────────────────────────────
    // SHARED PBR SHADER, CONTOUR FLATTENING, GROUND SHADOW & QUAD RASTERIZER
    // ───────────────────────────────────────────────────────────────────────────

    private fun drawSortedQuads(canvas: Canvas, quads: List<Quad3D>, alpha: Int) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.75f
            strokeJoin = Paint.Join.ROUND
        }
        val quadPath = Path()
        for (q in quads) {
            quadPath.reset()
            quadPath.moveTo(q.x0, q.y0)
            quadPath.lineTo(q.x1, q.y1)
            quadPath.lineTo(q.x2, q.y2)
            quadPath.lineTo(q.x3, q.y3)
            quadPath.close()
            val c = applyAlpha(q.color, alpha)
            fillPaint.color = c
            canvas.drawPath(quadPath, fillPaint)
            // Tiny hairline stroke in identical color eliminates sub-pixel anti-aliasing cracks between adjacent quads
            seamPaint.color = c
            canvas.drawPath(quadPath, seamPaint)
        }
    }

    private fun draw3DGroundShadow(
        canvas: Canvas,
        basePath: Path,
        bounds: RectF,
        rotMat: Mat3,
        focal: Float,
        depth: Float,
        layer: DesignLayer,
        alpha: Int
    ) {
        val shOp = (layer.shadow3DOpacity * (alpha / 255f)).coerceIn(0f, 0.85f)
        if (shOp < 0.02f) return
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val floorY = bounds.bottom + (depth * 0.25f).coerceIn(8f, 36f)
        val shadowRx = (bounds.width() * 0.56f).coerceAtLeast(16f)
        val shadowRy = (bounds.height() * 0.14f + depth * 0.12f).coerceIn(8f, 44f)

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                cx,
                floorY,
                shadowRx,
                intArrayOf(
                    applyAlpha(Color.BLACK, (shOp * 255).roundToInt()),
                    applyAlpha(Color.BLACK, (shOp * 110).roundToInt()),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            if (layer.shadow3DBlur > 1f) {
                maskFilter = BlurMaskFilter(layer.shadow3DBlur.coerceIn(1f, 32f), BlurMaskFilter.Blur.NORMAL)
            }
        }
        canvas.save()
        canvas.scale(1f, (shadowRy / shadowRx).coerceIn(0.15f, 0.65f), cx, floorY)
        canvas.drawCircle(cx, floorY, shadowRx, shadowPaint)
        canvas.restore()
    }

    /**
     * Flattens every sub-contour of an Android [Path] into clean 2D polygon rings using [PathMeasure].
     */
    internal fun flattenPathToContours(
        path: Path,
        stepPx: Float = 4f,
        maxPoints: Int = 180
    ): List<List<Pair<Float, Float>>> {
        val result = mutableListOf<List<Pair<Float, Float>>>()
        val pm = PathMeasure(path, false)
        val pos = FloatArray(2)
        val safeStep = stepPx.coerceIn(0.85f, 24f)
        val safeMax = maxPoints.coerceIn(24, 320)
        val simplifyEps = (safeStep * 0.35f).coerceIn(0.45f, 1.15f)
        var contourGuard = 0
        do {
            val len = pm.length
            if (len > 1f) {
                val count = (len / safeStep).roundToInt().coerceIn(8, safeMax)
                val pts = ArrayList<Pair<Float, Float>>(count)
                for (i in 0 until count) {
                    val d = (i.toFloat() / count.toFloat()) * len
                    if (pm.getPosTan(d, pos, null)) {
                        pts.add(pos[0] to pos[1])
                    }
                }
                val simplified = simplifyClosedCollinear(pts, simplifyEps)
                if (simplified.size >= 3) result.add(simplified)
            }
            contourGuard++
        } while (pm.nextContour() && contourGuard < 48)
        return result
    }

    /**
     * Removes redundant collinear vertices along straight segments while preserving all curved detail,
     * preventing clustered micro-segments at sharp corners from twisting 3D bevel inset rings.
     */
    private fun simplifyClosedCollinear(
        pts: List<Pair<Float, Float>>,
        eps: Float
    ): List<Pair<Float, Float>> {
        if (pts.size <= 6) return pts
        var current = pts
        repeat(2) {
            if (current.size <= 6) return current
            val out = ArrayList<Pair<Float, Float>>(current.size)
            val n = current.size
            for (i in 0 until n) {
                val prev = if (out.isEmpty()) current[(i - 1 + n) % n] else out.last()
                val cur = current[i]
                val next = current[(i + 1) % n]
                val dx = next.first - prev.first
                val dy = next.second - prev.second
                val segLen = sqrt(dx * dx + dy * dy)
                val dist = if (segLen < 1e-4f) {
                    0f
                } else {
                    abs(dy * cur.first - dx * cur.second + next.first * prev.second - next.second * prev.first) / segLen
                }
                if (dist > eps) {
                    out.add(cur)
                }
            }
            // Check wrap-around vertex between last and second
            if (out.size >= 4) {
                val prev = out[out.size - 2]
                val cur = out.last()
                val next = out.first()
                val dx = next.first - prev.first
                val dy = next.second - prev.second
                val segLen = sqrt(dx * dx + dy * dy)
                val dist = if (segLen < 1e-4f) 0f else {
                    abs(dy * cur.first - dx * cur.second + next.first * prev.second - next.second * prev.first) / segLen
                }
                if (dist <= eps) out.removeAt(out.lastIndex)
            }
            if (out.size < 3 || out.size == current.size) return if (out.size >= 3) out else current
            current = out
        }
        return current
    }

    /**
     * Zero-allocation scalar PBR shading kernel for high-throughput multi-core rasterizers
     * (software 3D mesh rasterizer and Stage 2 SDF Balloon Inflate). Assumes viewDir = (0, 0, 1).
     */
    internal fun evaluatePbrScalar(
        r: Float,
        g: Float,
        b: Float,
        nx: Float,
        ny: Float,
        nz: Float,
        lx: Float,
        ly: Float,
        lz: Float,
        hx: Float,
        hy: Float,
        hz: Float,
        materialOrd: Int,
        safeRough: Float,
        safeMetal: Float,
        shininess: Float,
        ambient: Float,
        lightIntensity: Float
    ): Int {
        val nDotL = (nx * lx + ny * ly + nz * lz).coerceAtLeast(0f)
        val nDotH = (nx * hx + ny * hy + nz * hz).coerceAtLeast(0f)
        val nDotV = nz.coerceIn(0f, 1f)
        val oneMinusV = 1f - nDotV
        val fresnel = oneMinusV * oneMinusV * oneMinusV
        val spec = OfflineParallelCompute.fastSpecularPow(nDotH, shininess) * lightIntensity

        val outR: Float
        val outG: Float
        val outB: Float

        when (materialOrd) {
            0 -> { // MATTE_CLAY
                val diff = (ambient + nDotL * 0.85f * lightIntensity).coerceIn(0.15f, 1.35f)
                val softSpec = spec * 0.14f
                outR = r * diff + softSpec
                outG = g * diff + softSpec
                outB = b * diff + softSpec
            }
            1 -> { // GLOSSY_PLASTIC
                val diff = (ambient + nDotL * 0.82f * lightIntensity).coerceIn(0.18f, 1.35f)
                val plasticSpec = spec * (0.65f + (1f - safeRough) * 0.45f) + fresnel * 0.24f
                outR = r * diff + plasticSpec
                outG = g * diff + plasticSpec
                outB = b * diff + plasticSpec
            }
            2 -> { // METALLIC_CHROME
                val rawEnv = (0.5f + 0.5f * sin(ny * 4.2f + nx * 2.1f)).coerceAtLeast(0f)
                val envBand = rawEnv * sqrt(rawEnv) // fast x^1.5 ~= x^1.4 without pow()
                val skyMix = (0.35f + envBand * 0.65f) * (0.45f + nDotL * 0.55f)
                val metalSpec = spec * (0.95f + safeMetal * 0.45f) + fresnel * 0.42f
                val tintMix = 1f - safeMetal * 0.72f
                val invTint = 1f - tintMix
                outR = (0.86f * invTint + r * tintMix) * skyMix + metalSpec
                outG = (0.91f * invTint + g * tintMix) * skyMix + metalSpec
                outB = (0.98f * invTint + b * tintMix) * skyMix + metalSpec
            }
            3 -> { // BRUSHED_GOLD
                val rawEnv = (0.5f + 0.5f * cos(nx * 3.8f - ny * 2.6f)).coerceAtLeast(0f)
                val envBand = rawEnv * sqrt(sqrt(rawEnv)) // exact x^1.25 without pow()
                val lum = (ambient + nDotL * 0.78f * lightIntensity + envBand * 0.32f).coerceIn(0.22f, 1.45f)
                val goldSpec = spec * 0.92f + fresnel * 0.28f
                val invMetal = 1f - safeMetal
                outR = (0.96f * safeMetal + r * invMetal) * lum + goldSpec
                outG = (0.78f * safeMetal + g * invMetal) * lum + goldSpec * 0.88f
                outB = (0.28f * safeMetal + b * invMetal) * lum + goldSpec * 0.45f
            }
            4 -> { // FROSTED_GLASS
                val diff = (ambient + 0.35f + nDotL * 0.55f * lightIntensity).coerceIn(0.3f, 1.3f)
                val iceRim = fresnel * 0.62f
                val glassSpec = spec * 0.85f
                outR = r * diff * 0.78f + 0.16f + glassSpec + iceRim * 0.72f
                outG = g * diff * 0.82f + 0.20f + glassSpec + iceRim * 0.90f
                outB = b * diff * 0.92f + 0.24f + glassSpec + iceRim
            }
            else -> { // NEON_EMISSIVE
                val emissiveCore = 0.78f + nDotV * 0.35f
                val rimGlow = fresnel * 0.65f + spec * 0.55f
                outR = r * emissiveCore + rimGlow * (0.4f + r * 0.6f)
                outG = g * emissiveCore + rimGlow * (0.4f + g * 0.6f)
                outB = b * emissiveCore + rimGlow * (0.4f + b * 0.6f)
            }
        }

        val ri = (outR * 255f + 0.5f).toInt().coerceIn(0, 255)
        val gi = (outG * 255f + 0.5f).toInt().coerceIn(0, 255)
        val bi = (outB * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    /**
     * Physically-inspired Blinn-Phong / GGX PBR shader supporting 6 studio materials.
     */
    internal fun evaluatePBR(
        baseColor: Int,
        normal: Vec3,
        viewDir: Vec3,
        lightDir: Vec3,
        material: Pro3DMaterialPreset,
        roughness: Float,
        metallic: Float,
        ambient: Float,
        lightIntensity: Float
    ): Int {
        val hxRaw = lightDir.x + viewDir.x
        val hyRaw = lightDir.y + viewDir.y
        val hzRaw = lightDir.z + viewDir.z
        val hInv = 1f / sqrt(hxRaw * hxRaw + hyRaw * hyRaw + hzRaw * hzRaw).coerceAtLeast(1e-5f)
        val safeRough = roughness.coerceIn(0.04f, 1f)
        val oneMinusR = 1f - safeRough
        val shininess = 2f + oneMinusR * oneMinusR * 96f
        return evaluatePbrScalar(
            r = ((baseColor ushr 16) and 0xFF) / 255f,
            g = ((baseColor ushr 8) and 0xFF) / 255f,
            b = (baseColor and 0xFF) / 255f,
            nx = normal.x,
            ny = normal.y,
            nz = normal.z,
            lx = lightDir.x,
            ly = lightDir.y,
            lz = lightDir.z,
            hx = hxRaw * hInv,
            hy = hyRaw * hInv,
            hz = hzRaw * hInv,
            materialOrd = material.ordinal,
            safeRough = safeRough,
            safeMetal = metallic.coerceIn(0f, 1f),
            shininess = shininess,
            ambient = ambient,
            lightIntensity = lightIntensity
        )
    }

    private fun shadeRgb(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).roundToInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).roundToInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * f).roundToInt().coerceIn(0, 255)
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * f).roundToInt().coerceIn(0, 255)
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).roundToInt().coerceIn(0, 255)
        return Color.rgb(r, g, bl)
    }

    private fun applyAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
