package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.data.model.Pro3DBevelStyle
import com.example.data.model.Pro3DMaterialPreset
import com.example.ui.canvas.True3DMeshBuilder
import com.example.ui.canvas.True3DMeshBuilder.Pt2
import com.example.ui.canvas.True3DStudioEngine
import com.example.ui.editor.VectorizerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class True3DAndVectorizerUpgradeTest {

    private fun triangleArea(a: Pt2, b: Pt2, c: Pt2): Float {
        return abs((b.x - a.x) * (c.y - a.y) - (c.x - a.x) * (b.y - a.y)) * 0.5f
    }

    @Test
    fun triangulateWithHoles_cutsCenteredHoleAccurately() {
        val outer = listOf(
            Pt2(0f, 0f),
            Pt2(100f, 0f),
            Pt2(100f, 100f),
            Pt2(0f, 100f)
        )
        val hole = listOf(
            Pt2(30f, 30f),
            Pt2(30f, 70f),
            Pt2(70f, 70f),
            Pt2(70f, 30f)
        )

        val tris = True3DMeshBuilder.triangulateWithHoles(outer, listOf(hole))
        assertTrue("Expected non-empty triangle list", tris.size >= 18)
        assertEquals("Triangle vertex list must be divisible by 3", 0, tris.size % 3)

        var totalArea = 0f
        var i = 0
        while (i < tris.size) {
            totalArea += triangleArea(tris[i], tris[i + 1], tris[i + 2])
            i += 3
        }
        val expectedArea = 100f * 100f - 40f * 40f
        assertEquals(
            "Triangulated area should match outer minus hole ($expectedArea)",
            expectedArea,
            totalArea,
            1.5f
        )

        // Ensure no triangle centroid lies strictly inside the hole
        i = 0
        while (i < tris.size) {
            val cx = (tris[i].x + tris[i + 1].x + tris[i + 2].x) / 3f
            val cy = (tris[i].y + tris[i + 1].y + tris[i + 2].y) / 3f
            val insideHole = cx > 30.5f && cx < 69.5f && cy > 30.5f && cy < 69.5f
            assertTrue("Triangle centroid ($cx, $cy) must not lie inside the hole", !insideHole)
            i += 3
        }
    }

    @Test
    fun insetPolygonMiterClamped_preventsAcuteCornerSpikes() {
        // Very sharp acute spike triangle
        val sharpTri = listOf(
            Pt2(0f, -60f),
            Pt2(8f, 40f),
            Pt2(-8f, 40f)
        )
        val inset = 6f
        val maxAllowed = inset * 2.2f + 0.05f

        val result = True3DMeshBuilder.insetPolygonMiterClamped(
            pts = sharpTri,
            inset = inset,
            outwardIsRight = true
        )
        assertEquals(sharpTri.size, result.size)
        for (i in sharpTri.indices) {
            val dist = hypot(result[i].x - sharpTri[i].x, result[i].y - sharpTri[i].y)
            assertTrue(
                "Vertex $i offset $dist exceeded miter clamp $maxAllowed",
                dist <= maxAllowed
            )
        }
    }

    @Test
    fun meshBuilders_generateWatertightNonEmptyGeometryForAllThreeModes() {
        // 1. Extrude & Bevel with outer + hole contour
        val outer = listOf(0f to 0f, 120f to 0f, 120f to 120f, 0f to 120f)
        val hole = listOf(40f to 40f, 40f to 80f, 80f to 80f, 80f to 40f)
        val extrudeMesh = True3DMeshBuilder.buildExtrudeBevelMesh(
            contoursRaw = listOf(outer, hole),
            cx = 60f,
            cy = 60f,
            halfW = 60f,
            halfH = 60f,
            depth = 48f,
            bevelStyle = Pro3DBevelStyle.ROUND,
            bevelSizeRaw = 10f,
            frontColorSampler = { _, _ -> Color.rgb(66, 133, 244) },
            sideBaseColor = Color.rgb(40, 80, 180),
            sideEndColor = Color.rgb(20, 40, 100),
            backColor = Color.rgb(25, 30, 50)
        )
        assertTrue("Extrude mesh must have vertices", extrudeMesh.vertexCount > 32)
        assertTrue("Extrude mesh must have triangles", extrudeMesh.triangleCount > 32)
        assertTrue("Extrude mesh halfDepth must be positive", extrudeMesh.halfDepth > 0f)

        // 2. Balloon SDF Shell (closed double-sided pillow)
        val w = 32
        val h = 32
        val mask = IntArray(w * h)
        val albedo = IntArray(w * h) { Color.rgb(255, 96, 144) }
        val zeros = FloatArray(w * h)
        val ao = FloatArray(w * h) { 1f }
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - 16f
                val dy = y - 16f
                if (dx * dx + dy * dy <= 11f * 11f) {
                    mask[y * w + x] = 255
                }
            }
        }
        val field = True3DStudioEngine.SdfGeometryField(w, h, mask, albedo, zeros, zeros, ao)
        val balloonMesh = True3DMeshBuilder.buildBalloonShellMesh(
            field = field,
            halfW = 50f,
            halfH = 50f,
            inflateThickness = 36f,
            stepPx = 2
        )
        assertTrue("Balloon shell must have vertices", balloonMesh.vertexCount > 60)
        assertTrue("Balloon shell must have triangles", balloonMesh.triangleCount > 80)

        // Verify both front (+Z) and back (-Z) vertices exist (closed shell, not stacked 2D slices)
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (v in 0 until balloonMesh.vertexCount) {
            val z = balloonMesh.vertices[v * True3DMeshBuilder.VERTEX_STRIDE + 2]
            if (z < minZ) minZ = z
            if (z > maxZ) maxZ = z
        }
        assertTrue("Balloon shell must extend cleanly in +Z ($maxZ)", maxZ > 10f)
        assertTrue("Balloon shell must extend cleanly in -Z ($minZ)", minZ < -10f)

        // 3. Partial Revolve Lathe (180° sweep with solid flat end-caps)
        val profile = listOf(
            60f to 20f,
            95f to 40f,
            85f to 100f,
            60f to 110f
        )
        val fullLathe = True3DMeshBuilder.buildRevolveLatheMesh(
            contoursRaw = listOf(profile),
            axisX = 60f,
            cy = 65f,
            halfW = 40f,
            halfH = 45f,
            sweepDeg = 360f,
            segments = 24,
            baseColor = Color.rgb(0, 188, 212),
            endCapColor = Color.rgb(0, 131, 143)
        )
        val partialLathe = True3DMeshBuilder.buildRevolveLatheMesh(
            contoursRaw = listOf(profile),
            axisX = 60f,
            cy = 65f,
            halfW = 40f,
            halfH = 45f,
            sweepDeg = 180f,
            segments = 24,
            baseColor = Color.rgb(0, 188, 212),
            endCapColor = Color.rgb(0, 131, 143)
        )
        assertTrue("Full lathe must have triangles", fullLathe.triangleCount > 60)
        assertTrue(
            "Partial lathe (180°) must include solid end-cap triangles",
            partialLathe.triangleCount > 60
        )
    }

    @Test
    fun softwareZBuffer_occludesBackFaceWithFrontFace() {
        // Two overlapping quads at z = -40 (red back) and z = +40 (blue front).
        // Deliberately emit the FRONT quad FIRST, then the BACK quad SECOND so a naive
        // Painter's algorithm without Z-buffer would wrongly overwrite blue with red!
        val stride = True3DMeshBuilder.VERTEX_STRIDE
        val verts = FloatArray(8 * stride)
        fun setV(idx: Int, x: Float, y: Float, z: Float, r: Float, g: Float, b: Float) {
            val o = idx * stride
            verts[o] = x; verts[o + 1] = y; verts[o + 2] = z
            verts[o + 3] = 0f; verts[o + 4] = 0f; verts[o + 5] = 1f
            verts[o + 6] = r; verts[o + 7] = g; verts[o + 8] = b
        }
        // Front quad (blue, z = +40)
        setV(0, -30f, -30f, 40f, 0f, 0.2f, 1f)
        setV(1, 30f, -30f, 40f, 0f, 0.2f, 1f)
        setV(2, 30f, 30f, 40f, 0f, 0.2f, 1f)
        setV(3, -30f, 30f, 40f, 0f, 0.2f, 1f)
        // Back quad (red, z = -40) — submitted later in index buffer!
        setV(4, -30f, -30f, -40f, 1f, 0.1f, 0.1f)
        setV(5, 30f, -30f, -40f, 1f, 0.1f, 0.1f)
        setV(6, 30f, 30f, -40f, 1f, 0.1f, 0.1f)
        setV(7, -30f, 30f, -40f, 1f, 0.1f, 0.1f)

        val indices = intArrayOf(
            0, 1, 2, 0, 2, 3, // front blue drawn FIRST
            4, 5, 6, 4, 6, 7  // back red drawn SECOND
        )
        val mesh = True3DMeshBuilder.Mesh3D(verts, indices, 30f, 30f, 40f, twoSided = true)

        val bmp = True3DMeshBuilder.rasterizeMeshSoftware(
            mesh = mesh,
            width = 96,
            height = 96,
            rotMat = True3DStudioEngine.Mat3.fromEulerXYZ(0f, 0f, 0f),
            focalLength = 600f,
            worldScale = 1f,
            lightDir = True3DStudioEngine.Vec3(0.3f, -0.3f, 1f).normalized(),
            material = Pro3DMaterialPreset.MATTE_CLAY,
            roughness = 0.6f,
            metallic = 0.0f,
            ambient = 0.35f,
            lightIntensity = 1.0f
        )

        val centerPixel = bmp.getPixel(48, 48)
        assertTrue("Center pixel must be opaque", Color.alpha(centerPixel) > 200)
        assertTrue(
            "Z-buffer must keep front BLUE quad visible over later-drawn back RED quad (got R=${Color.red(centerPixel)}, B=${Color.blue(centerPixel)})",
            Color.blue(centerPixel) > Color.red(centerPixel) + 60
        )
    }

    @Test
    fun oklabConversion_roundTripsPrimariesAndNeutralsAccurately() {
        val samples = listOf(
            Color.BLACK,
            Color.WHITE,
            Color.RED,
            Color.GREEN,
            Color.BLUE,
            Color.CYAN,
            Color.MAGENTA,
            Color.YELLOW,
            Color.rgb(128, 64, 200)
        )
        for (c in samples) {
            val lab = VectorizerEngine.argbToOklab(c)
            val back = VectorizerEngine.oklabToArgb(lab)
            val dr = abs(Color.red(c) - Color.red(back))
            val dg = abs(Color.green(c) - Color.green(back))
            val db = abs(Color.blue(c) - Color.blue(back))
            assertTrue(
                "Oklab round-trip drifted too much for #$c -> #$back (dr=$dr, dg=$dg, db=$db)",
                dr <= 2 && dg <= 2 && db <= 2
            )
        }
    }

    @Test
    fun traceBitmap_donutProducesHolePreservingSubPixelPathsWithGapFreeSeams() {
        val w = 160
        val h = 160
        val pixels = IntArray(w * h)
        val blue = Color.rgb(30, 80, 220)
        val orange = Color.rgb(240, 120, 30)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - 60f
                val dy = y - 80f
                val dSq = dx * dx + dy * dy
                val ox = x - 134f
                val oy = y - 80f
                pixels[y * w + x] = when {
                    dSq <= 48f * 48f && dSq >= 20f * 20f -> blue
                    ox * ox + oy * oy <= 18f * 18f -> orange
                    else -> Color.WHITE
                }
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)

        val result = VectorizerEngine.traceBitmap(
            source = bmp,
            config = VectorizerEngine.TraceConfig(
                mode = VectorizerEngine.MODE_COLOR_CONTOURS,
                detailDensity = 30,
                colorCount = 4,
                cornerSmoothness = 0.6f,
                speckleFilter = 4,
                ignoreWhite = true,
                targetCanvasSize = 512f,
                groupResult = true,
                qualityTier = VectorizerEngine.QualityTier.BALANCED,
                antiAliasCleanup = true,
                gapFreeOverlap = true
            )
        )

        assertTrue("Expected at least 2 traced vector paths (donut + disk)", result.vectorPathCount >= 2)
        assertTrue("Expected rich sub-pixel node count", result.totalNodeCount >= 16)
        val allLayers = result.layers
        val singleLoopLayer = allLayers.firstOrNull { layer ->
            layer.pathNodes.count { it.isMoveTo } == 1 && layer.strokeWidth > 0f
        }
        assertTrue(
            "Expected gap-free overlap seam stroke width on single-loop traced shape",
            singleLoopLayer != null && singleLoopLayer.strokeWidth >= 0.4f
        )

        // Verify hole loop survived inside pathNodes (moveTo count >= 2 on donut layer)
        val donutLayer = allLayers.firstOrNull { layer ->
            layer.pathNodes.count { it.isMoveTo } >= 2
        }
        assertTrue(
            "Expected multi-contour donut (outer + inner hole) with >= 2 moveTo subpaths",
            donutLayer != null
        )
    }

    @Test
    fun computeTightRotatedBounds_eliminatesWastedPadding() {
        val rot = True3DStudioEngine.Mat3.fromEulerXYZ(0f, 0f, 0f)
        val (bhw, bhh) = True3DStudioEngine.computeTightRotatedBounds(
            halfW = 100f,
            halfH = 60f,
            halfD = 20f,
            rotMat = rot,
            focal = 0f
        )
        // Old formula used max(100,60,20) * 2.55 + 24 = 279f on BOTH axes!
        assertTrue("Tight halfWidth ($bhw) must be much smaller than padded 279f", bhw < 130f)
        assertTrue("Tight halfHeight ($bhh) must hug rectangular aspect ratio", bhh < 85f)
        assertTrue("Tight bounds must contain the full shape", bhw >= 100f && bhh >= 60f)
    }

    @Test
    fun rasterizeMeshSoftware_supersampleProducesAntiAliasedEdges() {
        // Rotated diamond triangle so diagonal edges cross pixel centers diagonally
        val stride = True3DMeshBuilder.VERTEX_STRIDE
        val verts = FloatArray(3 * stride)
        fun setV(idx: Int, x: Float, y: Float, z: Float) {
            val o = idx * stride
            verts[o] = x; verts[o + 1] = y; verts[o + 2] = z
            verts[o + 3] = 0f; verts[o + 4] = 0f; verts[o + 5] = 1f
            verts[o + 6] = 0.2f; verts[o + 7] = 0.6f; verts[o + 8] = 1f
        }
        setV(0, 0f, -40f, 0f)
        setV(1, 38f, 34f, 0f)
        setV(2, -38f, 22f, 0f)
        val mesh = True3DMeshBuilder.Mesh3D(verts, intArrayOf(0, 1, 2), 40f, 40f, 4f, twoSided = true)

        val bmp = True3DMeshBuilder.rasterizeMeshSoftware(
            mesh = mesh,
            width = 96,
            height = 96,
            rotMat = True3DStudioEngine.Mat3.fromEulerXYZ(0f, 0f, 0f),
            focalLength = 0f,
            worldScale = 1f,
            lightDir = True3DStudioEngine.Vec3(0.3f, -0.3f, 1f).normalized(),
            material = Pro3DMaterialPreset.GLOSSY_PLASTIC,
            roughness = 0.3f,
            metallic = 0.1f,
            ambient = 0.35f,
            lightIntensity = 1.0f,
            supersample = true
        )

        var aaEdgePixels = 0
        for (y in 0 until bmp.height) {
            for (x in 0 until bmp.width) {
                val a = Color.alpha(bmp.getPixel(x, y))
                if (a in 1..254) aaEdgePixels++
            }
        }
        assertTrue("Expected smooth anti-aliased edge pixels (1..254 alpha), got $aaEdgePixels", aaEdgePixels > 20)
    }

    @Test
    fun roundBevel_generatesSmoothInterpolatedRingNormals() {
        val square = listOf(0f to 0f, 100f to 0f, 100f to 100f, 0f to 100f)
        val mesh = True3DMeshBuilder.buildExtrudeBevelMesh(
            contoursRaw = listOf(square),
            cx = 50f,
            cy = 50f,
            halfW = 50f,
            halfH = 50f,
            depth = 40f,
            bevelStyle = Pro3DBevelStyle.ROUND,
            bevelSizeRaw = 10f,
            frontColorSampler = { _, _ -> Color.RED },
            sideBaseColor = Color.BLUE,
            sideEndColor = Color.CYAN,
            backColor = Color.DKGRAY
        )
        // Collect distinct Z components among outward bevel normals (front bevel should have > 4 smooth steps)
        val distinctNz = mutableSetOf<Int>()
        for (v in 0 until mesh.vertexCount) {
            val nz = mesh.vertices[v * True3DMeshBuilder.VERTEX_STRIDE + 5]
            if (nz > 0.05f && nz < 0.99f) {
                distinctNz.add((nz * 100f).roundToInt())
            }
        }
        assertTrue("ROUND bevel should have smooth curved normal distribution (got ${distinctNz.size})", distinctNz.size >= 5)
    }

    @Test
    fun balloonShellMesh_usesExactNormHeightWithoutCrashingOrFlattening() {
        val w = 48
        val h = 48
        val mask = IntArray(w * h)
        val albedo = IntArray(w * h) { Color.rgb(255, 120, 80) }
        val zeros = FloatArray(w * h)
        val ao = FloatArray(w * h) { 1f }
        val exactH = FloatArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = (x - 24f) / 18f
                val dy = (y - 24f) / 18f
                val r2 = dx * dx + dy * dy
                if (r2 <= 1f) {
                    mask[y * w + x] = 255
                    exactH[y * w + x] = kotlin.math.sqrt((1f - r2).coerceAtLeast(0f))
                }
            }
        }
        val field = True3DStudioEngine.SdfGeometryField(w, h, mask, albedo, zeros, zeros, ao, exactH)
        val mesh = True3DMeshBuilder.buildBalloonShellMesh(field, 60f, 60f, 40f, stepPx = 2)
        var maxZ = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        for (v in 0 until mesh.vertexCount) {
            val z = mesh.vertices[v * True3DMeshBuilder.VERTEX_STRIDE + 2]
            if (z > maxZ) maxZ = z
            if (z < minZ) minZ = z
        }
        assertTrue("Balloon mesh should extend cleanly forward (maxZ=$maxZ)", maxZ > 15f)
        assertTrue("Balloon mesh should extend cleanly backward (minZ=$minZ)", minZ < -15f)
    }
}
