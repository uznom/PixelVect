package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.LayerType
import com.example.data.model.PathShapeNode
import com.example.data.model.Pro3DGeometryMode
import com.example.data.model.Pro3DMaterialPreset
import com.example.data.model.PuppetWarpPin
import com.example.data.model.StrokeJoinStyle
import com.example.data.security.SafeFileUtils
import com.example.ui.canvas.PhotoCompositingEngine
import com.example.ui.canvas.ProVectorBrushAnd3DEngine
import com.example.ui.canvas.PuppetWarpAndMockupStudioEngine
import com.example.ui.canvas.ShapeMath
import com.example.ui.canvas.SmartGuidesEngine
import com.example.ui.canvas.True3DStudioEngine
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.IllustratorGeometryEngine
import com.example.ui.editor.OfflineGifEncoder
import com.example.ui.editor.ToolType
import com.example.ui.editor.parseSvgToLayers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Benchmark & Regression Verification Suite validating all Illustrator / Photoshop / Affinity /
 * PixelLab parity upgrades implemented across storage, vector geometry, 3D SDF rendering,
 * MLS Puppet Warp, Smart Guides, offline BG matting, GIF quantization, and stylus brush pressure.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeatureBenchmarkUpgradeTest {

    private fun appContext(): Context = ApplicationProvider.getApplicationContext()

    private fun encodeSamplePng(width: Int, height: Int, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    // -------------------------------------------------------------------------
    // 1. P0 ASSET LOADING (images/ & textures/) & SVG ROUND-TRIP FIDELITY
    // -------------------------------------------------------------------------

    @Test
    fun safeFileUtils_allowsImportedImagesAndTextures_andBlocksTraversal() {
        val ctx = appContext()
        val imgDir = File(ctx.filesDir, "images").apply { mkdirs() }
        val texDir = File(ctx.filesDir, "textures").apply { mkdirs() }
        val imgFile = File(imgDir, "photo_layer_test.png")
        val texFile = File(texDir, "fabric_tex_test.png")
        imgFile.writeBytes(encodeSamplePng(16, 16, Color.RED))
        texFile.writeBytes(encodeSamplePng(16, 16, Color.BLUE))

        assertTrue("filesDir/images/ must be allowed for imported photo layers", SafeFileUtils.isAllowedLocalAssetFile(ctx, imgFile))
        assertTrue("filesDir/textures/ must be allowed for texture fills", SafeFileUtils.isAllowedLocalAssetFile(ctx, texFile))
        assertFalse("Path traversal outside app directories must stay blocked", SafeFileUtils.isAllowedLocalAssetFile(ctx, File("/etc/passwd")))

        // Verify VectorDrawingEngine renders both the local photo file and an inline data:image/png;base64 URI
        val engine = VectorDrawingEngine(ctx)
        val photoLayer = DesignLayer(
            id = "img_local", name = "Photo", type = LayerType.IMAGE,
            x = 10f, y = 10f, width = 40f, height = 40f, imageAssetUri = imgFile.absolutePath
        )
        val dataUri = "data:image/png;base64," + Base64.encodeToString(encodeSamplePng(16, 16, Color.GREEN), Base64.NO_WRAP)
        val inlineLayer = DesignLayer(
            id = "img_inline", name = "Inline", type = LayerType.IMAGE,
            x = 60f, y = 10f, width = 40f, height = 40f, imageAssetUri = dataUri
        )

        val outBmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        outBmp.eraseColor(Color.WHITE)
        val canvas = Canvas(outBmp)
        engine.render(canvas, listOf(photoLayer, inlineLayer), emptySet(), 1f, ToolType.SELECT)

        val leftPx = outBmp.getPixel(30, 30)
        val rightPx = outBmp.getPixel(80, 30)
        assertTrue("Local filesDir/images/ photo layer must render red, got #${Integer.toHexString(leftPx)}", Color.red(leftPx) > 200 && Color.green(leftPx) < 40)
        assertTrue("Inline data:image/png;base64 layer must render green, got #${Integer.toHexString(rightPx)}", Color.green(rightPx) > 200 && Color.red(rightPx) < 40)

        // Reject malformed or non-image data URIs safely
        assertNull(SafeFileUtils.decodeBoundedBase64DataImage("data:text/plain;base64,SGVsbG8="))
        outBmp.recycle()
        imgFile.delete()
        texFile.delete()
    }

    @Test
    fun svgCodec_parsesFillOpacityRgbaAndMatrixTransform() {
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 400">
              <rect x="0" y="0" width="80" height="40"
                    fill="rgba(255, 64, 32, 0.5)"
                    stroke="#00FF88" stroke-width="4" stroke-opacity="0.25"
                    transform="translate(120, 80) rotate(45, 40, 20)" />
              <circle cx="50" cy="50" r="25" fill="#3366FF" fill-opacity="0.4"
                    transform="matrix(1, 0, 0, 1, 100, 150)" />
            </svg>
        """.trimIndent()

        val parsed = parseSvgToLayers(svg).layers
        assertEquals(2, parsed.size)

        val rect = parsed[0]
        assertTrue("rgba alpha 0.5 should map to ~128, got ${Color.alpha(rect.fillColor)}", abs(Color.alpha(rect.fillColor) - 128) <= 4)
        assertEquals(255, Color.red(rect.fillColor))
        assertTrue("stroke-opacity 0.25 should map to ~64, got ${Color.alpha(rect.strokeColor)}", abs(Color.alpha(rect.strokeColor) - 64) <= 4)
        assertEquals("rotate(45, 40, 20) should extract 45deg rotation", 45f, rect.rotation, 1.5f)

        val circle = parsed[1]
        assertTrue("fill-opacity 0.4 should map to ~102, got ${Color.alpha(circle.fillColor)}", abs(Color.alpha(circle.fillColor) - 102) <= 4)
        assertEquals("matrix translate X=100 + cx-r=25 -> x=125", 125f, circle.x, 2f)
        assertEquals("matrix translate Y=150 + cy-r=25 -> y=175", 175f, circle.y, 2f)
    }

    // -------------------------------------------------------------------------
    // 2. CURVED KNIFE, ROTATED SCISSORS, TRUE ROUND/BEVEL OFFSET & OKLAB BLEND
    // -------------------------------------------------------------------------

    @Test
    fun illustratorGeometry_curvedKnifeOnRotatedConcaveStar_andRotatedScissors() {
        // Concave 5-point star rotated 30 degrees sliced with a wavy multi-point curve
        val star = DesignLayer(
            id = "star_rot", name = "Star", type = LayerType.STAR,
            x = 100f, y = 100f, width = 160f, height = 160f,
            rotation = 30f, fillColor = Color.YELLOW, polygonSides = 5, innerRadiusRatio = 0.42f
        )
        val wavyKnife = listOf(
            80f to 180f,
            130f to 155f,
            180f to 195f,
            230f to 160f,
            280f to 180f
        )
        val pieces = IllustratorGeometryEngine.sliceLayerWithKnife(star, wavyKnife)
        assertNotNull("Curved knife across rotated concave star must produce 2 pieces", pieces)
        assertEquals(2, pieces!!.size)
        assertTrue("Both sliced halves must be closed paths", pieces.all { it.pathClosed && it.pathNodes.size >= 6 })
        assertEquals("Baked slices should reset rotation to 0", 0f, pieces[0].rotation, 0.01f)
        // Verify curved cut produced intermediate vertices not lying solely on a straight horizontal line
        val distinctY = pieces[0].pathNodes.map { it.y.toInt() / 5 }.toSet().size
        assertTrue("Curved cut contour should preserve multi-level Y profile", distinctY >= 4)

        // Rotated 90-degree open path split by Scissors at its true rotated canvas midpoint
        val rotatedLine = DesignLayer(
            id = "rot_line", name = "RotLine", type = LayerType.PATH,
            x = 100f, y = 100f, width = 200f, height = 20f,
            rotation = 90f, pathClosed = false,
            pathNodes = listOf(
                PathShapeNode(0f, 10f, 0f, 10f, 0f, 10f, isMoveTo = true),
                PathShapeNode(200f, 10f, 200f, 10f, 200f, 10f)
            )
        )
        // Center of line is (200, 110); rotating 90deg around center puts endpoints at (200, 10) and (200, 210)
        // Tapping (200, 160) is directly on the rotated segment (whereas unrotated y=160 would miss!)
        val split = IllustratorGeometryEngine.splitPathWithScissors(rotatedLine, 200f, 160f)
        assertNotNull("Scissors must hit rotated open path using inverse matrix", split)
        assertEquals(2, split!!.size)
        assertFalse(split[0].pathClosed)
        assertFalse(split[1].pathClosed)
    }

    @Test
    fun illustratorGeometry_offsetPathJoins_andOklabWindingAlignedBlend() {
        val box = DesignLayer(
            id = "box", name = "Box", type = LayerType.RECTANGLE,
            x = 50f, y = 50f, width = 100f, height = 100f, fillColor = Color.BLUE
        )
        val roundOff = IllustratorGeometryEngine.offsetLayerPath(box, 20f, StrokeJoinStyle.ROUND)
        val bevelOff = IllustratorGeometryEngine.offsetLayerPath(box, 20f, StrokeJoinStyle.BEVEL)
        val miterOff = IllustratorGeometryEngine.offsetLayerPath(box, 20f, StrokeJoinStyle.MITER)

        assertTrue("ROUND offset should emit curved corner vertices (> miter count)", roundOff.pathNodes.size > miterOff.pathNodes.size)
        assertTrue("BEVEL offset should emit chamfered corner vertices (>= 8)", bevelOff.pathNodes.size >= 8)
        assertTrue("Expanded width should be ~140px", roundOff.width in 134f..146f)

        // Perceptual Oklab midpoint between pure Red and pure Cyan avoids muddy dark gray (#7F7F7F)
        val oklabMid = IllustratorGeometryEngine.lerpArgbColorOklab(Color.RED, Color.CYAN, 0.5f)
        val lum = 0.299f * Color.red(oklabMid) + 0.587f * Color.green(oklabMid) + 0.114f * Color.blue(oklabMid)
        assertTrue("Oklab midpoint between Red & Cyan should stay perceptually bright (>150), got $lum", lum > 150f)

        // Blend between opposite-winding paths should align winding without collapsing to 0 area
        val cwSquare = DesignLayer(
            id = "cw", name = "CW", type = LayerType.PATH,
            x = 0f, y = 0f, width = 80f, height = 80f, fillColor = Color.RED, pathClosed = true,
            pathNodes = listOf(
                PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isMoveTo = true),
                PathShapeNode(80f, 0f, 80f, 0f, 80f, 0f),
                PathShapeNode(80f, 80f, 80f, 80f, 80f, 80f),
                PathShapeNode(0f, 80f, 0f, 80f, 0f, 80f)
            )
        )
        val ccwSquare = cwSquare.copy(
            id = "ccw", x = 200f, fillColor = Color.CYAN,
            pathNodes = cwSquare.pathNodes.reversed().mapIndexed { i, n -> n.copy(isMoveTo = i == 0) }
        )
        val blended = IllustratorGeometryEngine.generateBlendLayers(cwSquare, ccwSquare, steps = 1)
        val midStep = blended.first { it.type == LayerType.PATH }
        val midBounds = RectF()
        ShapeMath.createPathForLayer(midStep).computeBounds(midBounds, true)
        assertTrue("Winding-aligned blend midpoint must preserve full ~80x80 size without bowtie collapse", midBounds.width() > 65f && midBounds.height() > 65f)
    }

    // -------------------------------------------------------------------------
    // 3. 3D STUDIO ENGINE: GRADIENT MAPPING & ROTATION-INVARIANT SDF CACHE
    // -------------------------------------------------------------------------

    @Test
    fun true3DStudio_balloonPreservesGradientAlbedo_andReusesSdfAcrossRotations() {
        True3DStudioEngine.clearCache()
        val gradLayer = DesignLayer(
            id = "balloon_grad", name = "GradBalloon", type = LayerType.RECTANGLE,
            x = 20f, y = 20f, width = 160f, height = 120f, cornerRadius = 24f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = Color.RED,
            fillColorEnd = Color.BLUE,
            fillGradientAngle = 0f,
            is3DEnabled = true
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                material3DType = Pro3DMaterialPreset.GLOSSY_PLASTIC,
                inflateVolume = 0.8f
            )
        }
        val path = ShapeMath.createPathForLayer(gradLayer)
        val bounds = RectF()
        path.computeBounds(bounds, true)
        val light = True3DStudioEngine.computeLightVector(315f, 45f)

        // Render across 6 distinct XYZ orbit angles -> Stage 1 Meijster SDF must compute ONLY ONCE!
        var firstBmp: Bitmap? = null
        val angles = listOf(0f, 15f, 30f, -25f, 45f, -40f)
        for (a in angles) {
            val bmp = True3DStudioEngine.renderSdfInflateBitmap(
                basePath = path,
                bounds = bounds,
                bmpW = 120,
                bmpH = 90,
                layer = gradLayer,
                rotMat = True3DStudioEngine.Mat3.fromEulerXYZ(a, a * 0.7f, 0f),
                lightDir = light,
                showingBack = false
            )
            if (firstBmp == null) firstBmp = bmp else bmp.recycle()
        }

        assertEquals("Stage 1 Meijster SDF must compute only once across XYZ orbit frames", 1, True3DStudioEngine.sdfFieldComputeCount)
        assertEquals("Subsequent 5 orbit frames must reuse cached SDF field", 5, True3DStudioEngine.sdfFieldCacheHits)

        // Verify gradient albedo was preserved: left side is red-dominant, right side is blue-dominant
        val leftPx = firstBmp!!.getPixel(22, 45)
        val rightPx = firstBmp.getPixel(98, 45)
        assertTrue("Left side of gradient balloon should be red-dominant, got #${Integer.toHexString(leftPx)}", Color.red(leftPx) > Color.blue(leftPx) + 50)
        assertTrue("Right side of gradient balloon should be blue-dominant, got #${Integer.toHexString(rightPx)}", Color.blue(rightPx) > Color.red(rightPx) + 50)
        firstBmp.recycle()
    }

    // -------------------------------------------------------------------------
    // 4. PUPPET WARP: 2D SIMILARITY MOVING LEAST SQUARES (MLS)
    // -------------------------------------------------------------------------

    @Test
    fun puppetWarp_similarityMls_preservesExact90DegreeRotationWithoutShear() {
        // Two pins at (0.25, 0.5) and (0.75, 0.5) rotated 90 degrees CCW around center (0.5, 0.5)
        // => (0.5, 0.75) and (0.5, 0.25)
        val w = 200f
        val h = 200f
        val pins = listOf(
            PuppetWarpPin("p1", originU = 0.25f, originV = 0.50f, currentU = 0.50f, currentV = 0.25f),
            PuppetWarpPin("p2", originU = 0.75f, originV = 0.50f, currentU = 0.50f, currentV = 0.75f)
        )
        // Query an off-axis point (100, 50) = (0.5, 0.25). Under pure +90deg rotation around (100, 100):
        // (0, -50) -> (+50, 0) => (150, 100)! Naive IDW would translate it to (100, 50) instead!
        val deformed = PuppetWarpAndMockupStudioEngine.deformPointByPuppetPins(100f, 50f, w, h, pins)
        assertEquals("Similarity MLS must rotate off-axis X cleanly to 150", 150f, deformed.x, 1.0f)
        assertEquals("Similarity MLS must rotate off-axis Y cleanly to 100", 100f, deformed.y, 1.0f)

        // Single pin bends locally instead of rigidly shifting the entire canvas corners
        val singlePin = listOf(PuppetWarpPin("solo", originU = 0.5f, originV = 0.5f, currentU = 0.65f, currentV = 0.5f))
        val pinMoved = PuppetWarpAndMockupStudioEngine.deformPointByPuppetPins(100f, 100f, w, h, singlePin)
        val cornerAnchored = PuppetWarpAndMockupStudioEngine.deformPointByPuppetPins(0f, 0f, w, h, singlePin)
        assertEquals(130f, pinMoved.x, 0.5f)
        assertEquals(0f, cornerAnchored.x, 1.0f)
    }

    // -------------------------------------------------------------------------
    // 5. SMART GUIDES: ROTATED BOUNDS, RULER GUIDES & MAGNETIC EQUAL SPACING
    // -------------------------------------------------------------------------

    @Test
    fun smartGuides_snapsToRulerGuidesRotatedBoundsAndMagneticEqualSpacing() {
        val leftObj = DesignLayer(id = "l1", name = "A", type = LayerType.RECTANGLE, x = 50f, y = 100f, width = 60f, height = 60f)
        val rightObj = DesignLayer(id = "l2", name = "B", type = LayerType.RECTANGLE, x = 250f, y = 100f, width = 60f, height = 60f)
        // Gap between leftObj.right (110) and rightObj.left (250) is 140px.
        // A 60px wide object centered between them has exact equal gaps (40px, 40px) at x = 150.
        val snapMid = SmartGuidesEngine.computeSmartSnap(
            draggedLayerId = "drag",
            proposedX = 154f, // 4px off exact midpoint
            proposedY = 100f,
            width = 60f,
            height = 60f,
            otherLayers = listOf(leftObj, rightObj),
            artboardWidth = 800f,
            artboardHeight = 800f,
            threshold = 8f
        )
        assertEquals("Magnetic equal-spacing snap must pull dragged object to exact midpoint x=150", 150f, snapMid.snappedX, 0.5f)
        assertTrue("Both equal spacing callouts should flag isEqualGap=true", snapMid.spacingCallouts.count { it.isEqualGap } >= 2)

        // Ruler guide snap
        val snapRuler = SmartGuidesEngine.computeSmartSnap(
            draggedLayerId = "drag",
            proposedX = 323f,
            proposedY = 204f,
            width = 50f,
            height = 50f,
            otherLayers = emptyList(),
            artboardWidth = 800f,
            artboardHeight = 800f,
            threshold = 8f,
            horizontalGuides = listOf(200f),
            verticalGuides = listOf(320f)
        )
        assertEquals("Must snap X to vertical ruler guide at 320", 320f, snapRuler.snappedX, 0.5f)
        assertEquals("Must snap Y to horizontal ruler guide at 200", 200f, snapRuler.snappedY, 0.5f)

        // Rotated 45-degree square of 100x100 centered at (200, 200) has visual left ~200 - 70.71 = 129.29
        val rotatedObj = DesignLayer(id = "rot", name = "Rot", type = LayerType.RECTANGLE, x = 150f, y = 150f, width = 100f, height = 100f, rotation = 45f)
        val expectedVisLeft = 200f - 50f * sqrt(2f)
        val snapRot = SmartGuidesEngine.computeSmartSnap(
            draggedLayerId = "drag",
            proposedX = expectedVisLeft + 3f,
            proposedY = 300f,
            width = 40f,
            height = 40f,
            otherLayers = listOf(rotatedObj),
            artboardWidth = 800f,
            artboardHeight = 800f,
            threshold = 8f
        )
        assertEquals("Must snap to rotated layer's visual bounding edge", expectedVisLeft, snapRot.snappedX, 0.6f)
    }

    // -------------------------------------------------------------------------
    // 6. OFFLINE BG REMOVAL: CIE LAB SHADOW REJECTION & GUIDED FILTER EDGES
    // -------------------------------------------------------------------------

    @Test
    fun photoCompositing_labBgRemovalRejectsBackdropShadowAndPreservesSubject() {
        val w = 80
        val h = 80
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // Bright neutral white studio backdrop
        src.eraseColor(Color.rgb(240, 240, 240))
        val canvas = Canvas(src)
        // Cast neutral shadow on backdrop (same zero chroma, darker luminance)
        canvas.drawRect(8f, 52f, 72f, 72f, Paint().apply { color = Color.rgb(185, 185, 185) })
        // Saturated crimson subject in the center
        canvas.drawCircle(40f, 40f, 20f, Paint().apply { color = Color.rgb(215, 35, 55) })

        val cutout = PhotoCompositingEngine.removeBackgroundWithSeedStrokes(
            source = src,
            sensitivity = 0.55f,
            featherPx = 2f
        )
        val cornerAlpha = Color.alpha(cutout.getPixel(4, 4))
        val shadowAlpha = Color.alpha(cutout.getPixel(12, 62))
        val centerAlpha = Color.alpha(cutout.getPixel(40, 40))

        assertTrue("Backdrop corner should be transparent (<20), got $cornerAlpha", cornerAlpha < 20)
        assertTrue("Neutral backdrop shadow should be cleanly removed (<40), got $shadowAlpha", shadowAlpha < 40)
        assertTrue("Crimson subject center must remain opaque (>235), got $centerAlpha", centerAlpha > 235)
        src.recycle()
        cutout.recycle()
    }

    // -------------------------------------------------------------------------
    // 7. ANIMATED GIF: MEDIAN-CUT + FLOYD-STEINBERG QUANTIZATION BENCHMARK
    // -------------------------------------------------------------------------

    @Test
    fun offlineGifEncoder_medianCutBeatsWebSafeOnSubtlePastelGradient() {
        val w = 64
        val h = 64
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawRect(
            0f, 0f, w.toFloat(), h.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    Color.rgb(252, 212, 198), Color.rgb(184, 152, 214),
                    Shader.TileMode.CLAMP
                )
            }
        )
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        val palBytes = OfflineGifEncoder.buildMedianCut256Palette(listOf(pixels))
        val palRgb = IntArray(256) { i ->
            ((palBytes[i * 3].toInt() and 0xFF) shl 16) or
                ((palBytes[i * 3 + 1].toInt() and 0xFF) shl 8) or
                (palBytes[i * 3 + 2].toInt() and 0xFF)
        }
        val lut = IntArray(32768) { -1 }
        val indices = ByteArray(w * h)
        OfflineGifEncoder.quantizeFloydSteinberg(pixels, w, h, palRgb, lut, indices)

        // Compare per-pixel MSE of Median-Cut palette vs fixed 6-6-6 web-safe cube
        var mcMse = 0.0
        var wsMse = 0.0
        for (i in pixels.indices) {
            val orig = pixels[i]
            val r = (orig ushr 16) and 0xFF
            val g = (orig ushr 8) and 0xFF
            val b = orig and 0xFF

            val q = palRgb[indices[i].toInt() and 0xFF]
            val dr = r - ((q ushr 16) and 0xFF)
            val dg = g - ((q ushr 8) and 0xFF)
            val db = b - (q and 0xFF)
            mcMse += (dr * dr + dg * dg + db * db)

            val wr = ((r * 5 + 127) / 255) * 51
            val wg = ((g * 5 + 127) / 255) * 51
            val wb = ((b * 5 + 127) / 255) * 51
            wsMse += ((r - wr) * (r - wr) + (g - wg) * (g - wg) + (b - wb) * (b - wb))
        }
        mcMse /= pixels.size
        wsMse /= pixels.size
        assertTrue(
            "Median-Cut MSE ($mcMse) should be dramatically lower than fixed 6-6-6 web-safe MSE ($wsMse)",
            mcMse * 4.0 < wsMse
        )

        val gifBytes = OfflineGifEncoder.encode(listOf(bmp), delayMs = 200)
        assertTrue("Valid GIF89a header required", gifBytes.size > 800 && String(gifBytes, 0, 6) == "GIF89a")
        assertEquals("GIF trailer byte 0x3B required", 0x3B.toByte(), gifBytes.last())
        bmp.recycle()
    }

    // -------------------------------------------------------------------------
    // 8. CUSTOM BRUSH: CUMULATIVE ARC-LENGTH PRESSURE SAMPLING
    // -------------------------------------------------------------------------

    @Test
    fun customBrush_arcLengthPressureSampler_alignsWithPhysicalStrokeDistance() {
        // 5 dense nodes over the first 20px (pressure = 0.2), then 1 long 180px tail segment ending at pressure = 1.0
        // Total arc length = 200px. At physical midpoint t = 0.5 (100px), we are ~44% along the tail segment (20px..200px),
        // so pressure should be ~0.55..0.65 (NOT 0.2 as naive index-based sampling at index 2.5 would return!).
        val nodes = listOf(
            PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isMoveTo = true, pressure = 0.2f),
            PathShapeNode(5f, 0f, 5f, 0f, 5f, 0f, pressure = 0.2f),
            PathShapeNode(10f, 0f, 10f, 0f, 10f, 0f, pressure = 0.2f),
            PathShapeNode(15f, 0f, 15f, 0f, 15f, 0f, pressure = 0.2f),
            PathShapeNode(20f, 0f, 20f, 0f, 20f, 0f, pressure = 0.2f),
            PathShapeNode(200f, 0f, 200f, 0f, 200f, 0f, pressure = 1.0f)
        )
        val sampler = ProVectorBrushAnd3DEngine.buildArcLengthPressureSampler(nodes)
        val pStart = sampler(0f)
        val pMid = sampler(0.5f)
        val pEnd = sampler(1f)

        assertEquals(0.2f, pStart, 0.05f)
        assertTrue("Arc-length pressure at physical midpoint (100px/200px) must reflect tail ramp (~0.6), got $pMid", pMid in 0.52f..0.72f)
        assertEquals(1.0f, pEnd, 0.05f)
    }
}
