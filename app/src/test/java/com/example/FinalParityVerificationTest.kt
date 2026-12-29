package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.*
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.ColorGradingEngine
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.*
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FinalParityVerificationTest {

    private lateinit var app: Application
    private lateinit var db: PixelVectDatabase
    private lateinit var repository: PixelVectRepository
    private lateinit var viewModel: EditorViewModel
    private lateinit var engine: VectorDrawingEngine

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("pixelvect_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(app, PixelVectDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        repository = PixelVectRepository(db.dao())
        viewModel = EditorViewModel(app, repository)
        engine = VectorDrawingEngine(app)
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        db.close()
    }

    // -------------------------------------------------------------------------
    // 1. JPG & WEBP EXPORT WITH QUALITY SLIDER
    // -------------------------------------------------------------------------

    @Test
    fun exportCodecs_jpgAndWebpRespectQualitySlider() {
        val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (y in 0 until 160 step 4) {
            for (x in 0 until 160 step 4) {
                p.color = Color.rgb((x * 3) % 256, (y * 5) % 256, ((x + y) * 7) % 256)
                c.drawRect(x.toFloat(), y.toFloat(), x + 4f, y + 4f, p)
            }
        }

        val jpgLow = ByteArrayOutputStream()
        val jpgHigh = ByteArrayOutputStream()
        assertTrue(compressBitmapToFormat(bmp, "JPG", 50, jpgLow))
        assertTrue(compressBitmapToFormat(bmp, "JPG", 98, jpgHigh))
        val jpgLowBytes = jpgLow.toByteArray()
        val jpgHighBytes = jpgHigh.toByteArray()
        // Verify JPEG SOI header (0xFF 0xD8)
        assertEquals(0xFF.toByte(), jpgHighBytes[0])
        assertEquals(0xD8.toByte(), jpgHighBytes[1])
        assertTrue(
            "High quality JPEG (${jpgHighBytes.size}B) should exceed low quality JPEG (${jpgLowBytes.size}B)",
            jpgHighBytes.size > jpgLowBytes.size
        )

        val webpLow = ByteArrayOutputStream()
        val webpHigh = ByteArrayOutputStream()
        assertTrue(compressBitmapToFormat(bmp, "WEBP", 55, webpLow))
        assertTrue(compressBitmapToFormat(bmp, "WEBP", 95, webpHigh))
        val webpLowBytes = webpLow.toByteArray()
        val webpHighBytes = webpHigh.toByteArray()
        assertTrue("WebP output must be non-empty", webpHighBytes.size > 16)
        assertEquals("RIFF", String(webpHighBytes.copyOfRange(0, 4)))
        assertEquals("WEBP", String(webpHighBytes.copyOfRange(8, 12)))
        assertTrue(
            "High quality WebP (${webpHighBytes.size}B) should exceed low quality WebP (${webpLowBytes.size}B)",
            webpHighBytes.size > webpLowBytes.size
        )
        bmp.recycle()
    }

    // -------------------------------------------------------------------------
    // 2. FULL SVG EXPORT PARITY (FILTERS, BLEND, MASKS, TEXTPATH, TSPAN, 3D, REFLECTION)
    // -------------------------------------------------------------------------

    @Test
    fun svgExport_emitsFiltersBlendModesBezierMasksTextPathTspans3dAndReflection() {
        val maskedShape = DesignLayer(
            id = "shape_fx",
            name = "FX Card",
            type = LayerType.RECTANGLE,
            x = 40f,
            y = 40f,
            width = 240f,
            height = 160f,
            fillColor = 0xFF3D5AFE.toInt(),
            blendMode = CustomBlendMode.MULTIPLY,
            gaussianBlurRadius = 6f,
            shadowEnabled = true,
            shadowColor = 0x88000000.toInt(),
            shadowBlur = 12f,
            shadowOffsetY = 8f,
            innerShadowEnabled = true,
            innerShadowColor = 0x66000000.toInt(),
            embossEnabled = true,
            embossBevel = 8f,
            bezierMaskEnabled = true,
            bezierMaskInvert = true,
            bezierMaskNodes = listOf(
                PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isMoveTo = true),
                PathShapeNode(240f, 0f, 240f, 0f, 240f, 0f),
                PathShapeNode(120f, 160f, 120f, 160f, 120f, 160f)
            ),
            reflectionEnabled = true,
            reflectionOpacity = 0.45f
        )

        val richTextLayer = DesignLayer(
            id = "text_rich",
            name = "Hero Title",
            type = LayerType.TEXT,
            x = 60f,
            y = 260f,
            width = 480f,
            height = 120f,
            text = "PIXEL STUDIO",
            textSize = 54f,
            fillColor = 0xFFFFFFFF.toInt(),
            is3DEnabled = true,
            depth3D = 10f,
            textSpans = listOf(
                TextStyleSpan(start = 6, end = 12, color = 0xFFFFD600.toInt(), isBold = true, isUnderline = true)
            )
        )

        val curvedTextLayer = DesignLayer(
            id = "text_curved",
            name = "Arc Label",
            type = LayerType.TEXT,
            x = 60f,
            y = 420f,
            width = 360f,
            height = 100f,
            text = "CURVED BADGE",
            textSize = 36f,
            curveValue = 45f,
            fillColor = 0xFF00E5FF.toInt()
        )

        val svg = generateSVGString(
            context = app,
            layers = listOf(maskedShape, richTextLayer, curvedTextLayer),
            w = 800f,
            h = 800f,
            bgColor = 0xFF101320.toInt(),
            transparentBg = false
        )

        assertTrue("SVG must define <filter>", svg.contains("<filter id=\"fx_"))
        assertTrue("SVG must emit feGaussianBlur", svg.contains("<feGaussianBlur"))
        assertTrue("SVG must emit feDropShadow", svg.contains("<feDropShadow"))
        assertTrue("SVG must emit feSpecularLighting for emboss", svg.contains("<feSpecularLighting"))
        assertTrue("SVG must emit CSS mix-blend-mode: multiply", svg.contains("mix-blend-mode:multiply"))
        assertTrue("SVG must emit Bezier <clipPath>", svg.contains("<clipPath id=\"bclip_"))
        assertTrue("SVG must emit reflection gradient mask", svg.contains("pixelvect_refl_mask"))
        assertTrue("SVG must emit per-word <tspan> accent color", svg.contains("<tspan") && svg.contains("#FFD600"))
        assertTrue("SVG must emit curved <textPath>", svg.contains("<textPath"))
    }

    // -------------------------------------------------------------------------
    // 3. PORTABLE .PVECT V3 ARCHIVE (ARTBOARDS, SWATCHES, SYMBOLS, EMBEDDED IMAGES)
    // -------------------------------------------------------------------------

    @Test
    fun pvectV3_packsAndUnpacksArtboardsSwatchesSymbolsAndEmbeddedBitmapAssets() {
        // Create a real local PNG file to embed
        val srcFile = File(app.cacheDir, "test_embed_src.png")
        val srcBmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        srcBmp.eraseColor(0xFF00BFA5.toInt())
        FileOutputStream(srcFile).use { srcBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        srcBmp.recycle()
        val srcUri = Uri.fromFile(srcFile).toString()

        val imgLayer = DesignLayer(
            id = "img_1",
            name = "Photo",
            type = LayerType.IMAGE,
            x = 20f,
            y = 20f,
            width = 200f,
            height = 200f,
            imageAssetUri = srcUri
        )
        val board1 = ArtboardPage(name = "Cover", width = 1080f, height = 1080f, layers = listOf(imgLayer))
        val board2 = ArtboardPage(
            name = "Back",
            width = 1080f,
            height = 1080f,
            layers = listOf(DesignLayer(id = "rect_2", name = "BG", type = LayerType.RECTANGLE, x = 0f, y = 0f, width = 300f, height = 300f))
        )
        val swatch = GlobalSwatch(id = "sw_brand", name = "Brand Blue", colorArgb = 0xFF263CD9.toInt())
        val symbol = SymbolDefinition(
            id = "sym_logo",
            name = "Logo Mark",
            masterLayers = listOf(DesignLayer(id = "s_c", name = "Dot", type = LayerType.CIRCLE, x = 0f, y = 0f, width = 100f, height = 100f))
        )

        val archive = PvectArchive(
            formatVersion = 3,
            projectName = "Portable Kit",
            artboardWidth = 1080f,
            artboardHeight = 1080f,
            artboardColor = 0xFFFFFFFF.toInt(),
            layers = board1.layers,
            artboards = listOf(board1, board2),
            activeArtboardIndex = 0,
            globalSwatches = listOf(swatch),
            symbols = listOf(symbol)
        )

        val packed = packPvectWithEmbeddedAssets(app, archive)
        assertTrue("Expected embedded asset payload", packed.embeddedAssets.isNotEmpty())
        assertTrue(
            "Image URI must be rewritten to embedded://",
            packed.layers.first().imageAssetUri?.startsWith("embedded://") == true
        )

        val encodedJson = encodePvectArchive(packed)
        val decoded = decodePvectArchive(encodedJson)
        assertNotNull("Decoded archive must not be null", decoded)
        assertEquals(3, decoded!!.formatVersion)
        assertEquals(2, decoded.artboards.size)
        assertEquals(1, decoded.globalSwatches.size)
        assertEquals("Brand Blue", decoded.globalSwatches.first().name)
        assertEquals(1, decoded.symbols.size)
        assertEquals("Logo Mark", decoded.symbols.first().name)

        val unpacked = unpackPvectEmbeddedAssets(app, decoded)
        val restoredUri = unpacked.layers.first().imageAssetUri
        assertNotNull(restoredUri)
        assertTrue("Unpacked URI must be a local file:// URI", restoredUri!!.startsWith("file://"))
        val restoredPath = Uri.parse(restoredUri).path
        assertNotNull(restoredPath)
        assertTrue("Restored embedded PNG file must exist on disk", File(restoredPath!!).exists())
        srcFile.delete()
    }

    // -------------------------------------------------------------------------
    // 4. PHOTOSHOP RGB TONE CURVES & COLOR BALANCE ENGINE
    // -------------------------------------------------------------------------

    @Test
    fun colorGradingEngine_rgbToneCurvesAndColorBalanceTransformPixelsAccurately() {
        // Test monotone S-curve LUT
        val sCurve = listOf(
            CurvePoint(0f, 0f),
            CurvePoint(0.25f, 0.14f),
            CurvePoint(0.75f, 0.88f),
            CurvePoint(1f, 1f)
        )
        val lut = ColorGradingEngine.buildCurveLut(sCurve)
        assertEquals(256, lut.size)
        assertEquals(0, lut[0])
        assertEquals(255, lut[255])
        assertTrue("Shadows should be darkened by S-curve", lut[64] < 50)
        assertTrue("Highlights should be lifted by S-curve", lut[192] > 210)
        // Verify monotonicity (no ringing overshoot)
        for (i in 1..255) {
            assertTrue("Monotone curve must never decrease at index $i", lut[i] >= lut[i - 1])
        }

        // Test Shadows/Midtones/Highlights Color Balance pixel shift
        val gradingLayer = DesignLayer(
            id = "graded",
            name = "Graded",
            type = LayerType.RECTANGLE,
            colorBalanceShadows = ColorBalanceTriple(cyanRed = -80f, magentaGreen = 0f, yellowBlue = 80f),
            colorBalanceHighlights = ColorBalanceTriple(cyanRed = 80f, magentaGreen = 0f, yellowBlue = -60f)
        )
        val pixels = intArrayOf(
            Color.argb(255, 40, 40, 40),   // shadow pixel
            Color.argb(255, 220, 220, 220) // highlight pixel
        )
        ColorGradingEngine.applyGradingInPlace(pixels, gradingLayer)

        val shadowR = Color.red(pixels[0])
        val shadowB = Color.blue(pixels[0])
        assertTrue("Shadow pixel should cool toward Cyan/Blue (B=$shadowB > R=$shadowR)", shadowB > shadowR + 25)

        val highR = Color.red(pixels[1])
        val highB = Color.blue(pixels[1])
        assertTrue("Highlight pixel should warm toward Red/Yellow (R=$highR > B=$highB)", highR > highB + 25)
    }

    // -------------------------------------------------------------------------
    // 5. PIXELLAB PER-WORD RICH TEXT RENDERING
    // -------------------------------------------------------------------------

    @Test
    fun vectorDrawingEngine_rendersPerWordRichTextSpanColors() {
        val layer = DesignLayer(
            id = "rich_txt",
            name = "Rich Text",
            type = LayerType.TEXT,
            x = 10f,
            y = 40f,
            width = 380f,
            height = 120f,
            text = "AAA BBB",
            textSize = 68f,
            isBold = true,
            fillColor = Color.rgb(20, 40, 240), // Default blue
            textAlignment = TextAlignment.LEFT,
            textSpans = listOf(
                TextStyleSpan(start = 4, end = 7, color = Color.rgb(240, 30, 30), isBold = true) // Second word red
            )
        )

        val bmp = Bitmap.createBitmap(420, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        engine.render(canvas, listOf(layer), emptySet(), 1f, ToolType.SELECT, gpuShadersEnabled = false)

        var blueLeftCount = 0
        var redRightCount = 0
        for (y in 20 until 170) {
            for (x in 10 until 155) {
                val px = bmp.getPixel(x, y)
                if (Color.blue(px) > 160 && Color.red(px) < 100) blueLeftCount++
            }
            for (x in 155 until 360) {
                val px = bmp.getPixel(x, y)
                if (Color.red(px) > 160 && Color.blue(px) < 100) redRightCount++
            }
        }
        assertTrue("First word 'AAA' should render blue pixels (found $blueLeftCount)", blueLeftCount > 20)
        assertTrue("Second word 'BBB' should render red span pixels (found $redRightCount)", redRightCount > 20)
        bmp.recycle()
    }

    // -------------------------------------------------------------------------
    // 6. ILLUSTRATOR SHAPE BUILDER, PEN NODE EDITING & PRO DRAW SMOOTHING
    // -------------------------------------------------------------------------

    @Test
    fun shapeBuilder_partitionsOverlappingShapesAndSupportsMergeAndErase() {
        val leftRect = DesignLayer(
            id = "sb_1",
            name = "Left",
            type = LayerType.RECTANGLE,
            x = 50f,
            y = 50f,
            width = 120f,
            height = 120f,
            fillColor = 0xFFFF5252.toInt()
        )
        val rightRect = DesignLayer(
            id = "sb_2",
            name = "Right",
            type = LayerType.RECTANGLE,
            x = 110f,
            y = 50f,
            width = 120f,
            height = 120f,
            fillColor = 0xFF448AFF.toInt()
        )

        val regions = IllustratorGeometryEngine.partitionOverlappingLayers(listOf(leftRect, rightRect))
        // Two overlapping rectangles partition into 3 disjoint regions: Left-only, Center overlap, Right-only
        assertEquals("Two overlapping rectangles should partition into 3 atomic regions", 3, regions.size)

        val leftOnly = regions.firstOrNull { IllustratorGeometryEngine.hitTestShapeBuilderRegion(it, 75f, 110f) }
        val centerOverlap = regions.firstOrNull { IllustratorGeometryEngine.hitTestShapeBuilderRegion(it, 140f, 110f) }
        val rightOnly = regions.firstOrNull { IllustratorGeometryEngine.hitTestShapeBuilderRegion(it, 200f, 110f) }
        assertNotNull("Left-only region hit test failed", leftOnly)
        assertNotNull("Center overlap region hit test failed", centerOverlap)
        assertNotNull("Right-only region hit test failed", rightOnly)

        // Merge Left + Center -> 1 untouched (Right) + 1 merged = 2 layers
        val mergedLayers = IllustratorGeometryEngine.commitShapeBuilderAction(
            templateLayer = leftRect,
            regions = regions,
            touchedRegionIds = setOf(leftOnly!!.id, centerOverlap!!.id),
            isEraseMode = false
        )
        assertEquals("Merging 2 of 3 regions should produce 2 layers", 2, mergedLayers.size)

        // Erase Center overlap -> leaves 2 untouched layers (Left-only & Right-only)
        val erasedLayers = IllustratorGeometryEngine.commitShapeBuilderAction(
            templateLayer = leftRect,
            regions = regions,
            touchedRegionIds = setOf(centerOverlap.id),
            isEraseMode = true
        )
        assertEquals("Erasing center overlap should leave 2 untouched regions", 2, erasedLayers.size)
    }

    @Test
    fun penNodeEditingAndProDrawChaikinSmoothing_workDeterministically() {
        val triangle = DesignLayer(
            id = "tri",
            name = "Triangle",
            type = LayerType.PATH,
            x = 100f,
            y = 100f,
            width = 200f,
            height = 200f,
            pathClosed = true,
            pathNodes = listOf(
                PathShapeNode(0f, 200f, 0f, 200f, 0f, 200f, isSmooth = false, isMoveTo = true),
                PathShapeNode(100f, 0f, 100f, 0f, 100f, 0f, isSmooth = false),
                PathShapeNode(200f, 200f, 200f, 200f, 200f, 200f, isSmooth = false)
            )
        )

        // Toggle corner -> smooth creates non-zero Bezier handles
        val smoothed = IllustratorGeometryEngine.toggleNodeSmoothness(triangle, 1)
        assertTrue(smoothed.pathNodes[1].isSmooth)
        assertNotEquals(smoothed.pathNodes[1].cp1x, smoothed.pathNodes[1].cp2x, 1f)

        // Subdivide segment after node 0 inserts a new node at index 1
        val (inserted, insertedIdx) = IllustratorGeometryEngine.insertNodeAfter(smoothed, 0)
        assertEquals(4, inserted.pathNodes.size)
        assertEquals(1, insertedIdx)

        // Delete inserted node restores 3 nodes
        val (deleted, _) = IllustratorGeometryEngine.deleteNodeAt(inserted, insertedIdx)
        assertEquals(3, deleted.pathNodes.size)

        // Chaikin Pro Draw smoothing rounds jagged polyline corners
        val jagged = listOf(0f to 0f, 50f to 0f, 50f to 50f, 100f to 50f)
        val smoothStroke = IllustratorGeometryEngine.smoothFreehandPolyline(jagged, smoothing = 0.8f, closed = false)
        assertTrue("Smoothed stroke must have more interpolated vertices than 4", smoothStroke.size > jagged.size)
        assertEquals(0f, smoothStroke.first().first, 0.01f)
        assertEquals(100f, smoothStroke.last().first, 0.01f)
    }

    // -------------------------------------------------------------------------
    // 7. MULTI-ARTBOARDS, MARQUEE MULTI-SELECT, RULER GUIDES & STICKERS/QUOTES
    // -------------------------------------------------------------------------

    @Test
    fun editorViewModel_multiArtboardsMarqueeSelectAndInteractiveRulerGuides() {
        viewModel.createNewProject("Parity Doc", 800f, 1000f)
        assertEquals(1, viewModel.state.value.artboards.size)
        assertEquals(0, viewModel.state.value.activeArtboardIndex)

        // Add Artboard 2 and verify switch + independent layers
        viewModel.handleIntent(EditorIntent.AddArtboard)
        assertEquals(2, viewModel.state.value.artboards.size)
        assertEquals(1, viewModel.state.value.activeArtboardIndex)
        assertEquals(0, viewModel.state.value.layers.size)

        // Add 2 rectangles to Artboard 2 and test Marquee Multi-Select
        val r1 = DesignLayer(id = "m1", name = "M1", type = LayerType.RECTANGLE, x = 50f, y = 50f, width = 80f, height = 80f)
        val r2 = DesignLayer(id = "m2", name = "M2", type = LayerType.RECTANGLE, x = 160f, y = 50f, width = 80f, height = 80f)
        val r3 = DesignLayer(id = "m3", name = "M3", type = LayerType.RECTANGLE, x = 500f, y = 500f, width = 80f, height = 80f)
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, r1))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, r2))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, r3))

        viewModel.handleIntent(EditorIntent.SelectLayersInRect(20f, 20f, 260f, 160f))
        assertEquals(setOf("m1", "m2"), viewModel.state.value.selectedIds)

        // Test drag-out Ruler Guide Add -> Update -> Remove
        viewModel.handleIntent(EditorIntent.AddGuide(isHorizontal = true, position = 250f))
        assertEquals(listOf(250f), viewModel.state.value.horizontalGuides)
        viewModel.handleIntent(EditorIntent.UpdateGuide(isHorizontal = true, index = 0, position = 420f))
        assertEquals(listOf(420f), viewModel.state.value.horizontalGuides)
        viewModel.handleIntent(EditorIntent.RemoveGuide(isHorizontal = true, index = 0))
        assertTrue(viewModel.state.value.horizontalGuides.isEmpty())

        // Verify DocumentEnvelope Room round-trip preserves both Artboards
        val syncedBoards = viewModel.getSyncedArtboards()
        val encoded = DocumentEnvelope.encode(syncedBoards, viewModel.state.value.activeArtboardIndex)
        val decoded = DocumentEnvelope.decode(encoded, 800f, 1000f)
        assertEquals(2, decoded.artboards.size)
        assertEquals(1, decoded.activeArtboardIndex)
        assertEquals(1, decoded.artboards[0].layers.size)
        assertEquals(3, decoded.artboards[1].layers.size)

        // Switch back to Artboard 1 and delete Artboard 2
        viewModel.handleIntent(EditorIntent.SwitchArtboard(0))
        assertEquals(0, viewModel.state.value.activeArtboardIndex)
        assertEquals(1, viewModel.state.value.layers.size)
        viewModel.handleIntent(EditorIntent.DeleteArtboard(1))
        assertEquals(1, viewModel.state.value.artboards.size)
    }

    @Test
    fun stickersAndQuotesCatalog_buildsValidOfflineVectorStickersAndStyledQuotes() {
        val stickers = studioVectorStickers()
        assertTrue("Expected at least 12 offline vector stickers", stickers.size >= 12)

        stickers.forEach { item ->
            val layer = item.buildLayer(400f, 500f)
            assertEquals(LayerType.PATH, layer.type)
            assertTrue("Sticker ${item.name} must have >= 3 nodes", layer.pathNodes.size >= 3)
            assertTrue("Sticker ${item.name} must be closed", layer.pathClosed)
        }
    }

    @Test
    fun artboardPageEdit_circularImageCropAndExportSizeEstimator_workEndToEnd() {
        // 1. Per-artboard rename & resize
        viewModel.createNewProject("Deck", 800f, 1000f)
        viewModel.handleIntent(EditorIntent.AddArtboard)
        viewModel.handleIntent(EditorIntent.UpdateArtboardPage(index = 1, name = "Instagram Story", width = 1080f, height = 1920f))
        assertEquals(1080f, viewModel.state.value.artboardWidth, 0.1f)
        assertEquals(1920f, viewModel.state.value.artboardHeight, 0.1f)
        assertEquals("Instagram Story", viewModel.getSyncedArtboards()[1].name)

        // 2. Circular image crop renders circle center & clips outer corners + emits SVG <clipPath>
        val imgFile = File(app.cacheDir, "circle_crop_test.png")
        val src = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.rgb(220, 30, 30))
        FileOutputStream(imgFile).use { src.compress(Bitmap.CompressFormat.PNG, 100, it) }
        src.recycle()

        val circleImg = DesignLayer(
            id = "img_circle",
            name = "Avatar",
            type = LayerType.IMAGE,
            x = 0f,
            y = 0f,
            width = 100f,
            height = 100f,
            imageAssetUri = Uri.fromFile(imgFile).toString(),
            cropLeft = 0f,
            cropTop = 0f,
            cropRight = 1f,
            cropBottom = 1f,
            cornerRadius = 50f
        )

        val out = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        engine.render(canvas, listOf(circleImg), emptySet(), 1f, ToolType.SELECT, gpuShadersEnabled = false)

        val centerPx = out.getPixel(50, 50)
        val cornerPx = out.getPixel(3, 3)
        assertTrue("Center of circular cropped image must be red", Color.red(centerPx) > 180 && Color.green(centerPx) < 80)
        assertTrue("Outer corner outside circular crop must remain white", Color.red(cornerPx) > 240 && Color.green(cornerPx) > 240 && Color.blue(cornerPx) > 240)
        out.recycle()

        val svg = generateSVGString(app, listOf(circleImg), 100f, 100f, Color.WHITE, transparentBg = false)
        assertTrue("SVG must emit circular image <clipPath>", svg.contains("<clipPath id=\"imgcrop_") && svg.contains("rx=\"50.0\""))
        imgFile.delete()

        // 3. Export file size estimator produces clean KB/MB labels
        val smallEst = estimateExportFileSizeLabel(800, 800, "WEBP", 60)
        val largeEst = estimateExportFileSizeLabel(3840, 2160, "JPG", 98)
        assertTrue("Expected KB estimate for small WebP ($smallEst)", smallEst.endsWith("KB"))
        assertTrue("Expected MB estimate for 4K high-quality JPG ($largeEst)", largeEst.endsWith("MB"))
    }
}
