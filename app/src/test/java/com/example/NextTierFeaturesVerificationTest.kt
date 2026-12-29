package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.*
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.ColorGradingEngine
import com.example.ui.canvas.ProFillAndStrokeShaders
import com.example.ui.canvas.ProRetouchEngine
import com.example.ui.canvas.SmartGuidesEngine
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.OfflineGifEncoder
import com.example.ui.editor.ToolType
import com.example.ui.editor.drawPdfCropMarks
import com.example.ui.editor.generateSVGString
import com.example.ui.editor.parseSvgToLayers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NextTierFeaturesVerificationTest {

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

    // 1 & 2. Complete SVG Importer: elliptical arcs, <defs> gradients, <clipPath>, matrix(), <image>
    @Test
    fun svgImporter_parsesArcsGradientsClipPathsMatrixAndImage() {
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" width="400" height="400" viewBox="0 0 400 400">
              <defs>
                <linearGradient id="g1" x1="0%" y1="0%" x2="100%" y2="0%">
                  <stop offset="0%" stop-color="#FF3366"/>
                  <stop offset="100%" stop-color="#22CCFF"/>
                </linearGradient>
                <radialGradient id="g2" cx="50%" cy="50%" r="50%">
                  <stop offset="0%" stop-color="#FFEE00"/>
                  <stop offset="100%" stop-color="#0055FF"/>
                </radialGradient>
                <clipPath id="clipRect">
                  <rect x="10" y="10" width="120" height="120"/>
                </clipPath>
              </defs>
              <rect x="20" y="20" width="140" height="100" fill="url(#g1)" clip-path="url(#clipRect)" transform="matrix(1 0 0 1 15 25)"/>
              <circle cx="240" cy="120" r="60" fill="url(#g2)"/>
              <path d="M 50 250 A 60 40 0 1 1 170 250 Z" fill="#11AA44"/>
              <image x="200" y="220" width="100" height="80" href="file:///tmp/sample.png"/>
            </svg>
        """.trimIndent()

        val result = parseSvgToLayers(svg)
        assertEquals(400f, result.width, 0.1f)
        assertEquals(400f, result.height, 0.1f)
        assertTrue("Expected at least 4 imported layers, got ${result.layers.size}", result.layers.size >= 4)

        val gradRect = result.layers.first { it.type == LayerType.RECTANGLE }
        assertEquals(FillType.LINEAR_GRADIENT, gradRect.fillType)
        assertEquals(2, gradRect.gradientStops.size)
        assertTrue("Expected matrix translation to offset rect x", gradRect.x >= 30f)
        assertTrue("Expected clipPath applied as bezier mask", gradRect.bezierMaskEnabled)

        val radCircle = result.layers.first { it.type == LayerType.CIRCLE }
        assertEquals(FillType.RADIAL_GRADIENT, radCircle.fillType)

        val arcPath = result.layers.first { it.type == LayerType.PATH }
        assertTrue("Expected elliptical arc subdivided into curve nodes", arcPath.pathNodes.size >= 3)

        val imgLayer = result.layers.first { it.type == LayerType.IMAGE }
        assertEquals("file:///tmp/sample.png", imgLayer.imageAssetUri)
    }

    // 3. SVG Export of Photoshop Photo Adjustments (<feComponentTransfer>/<feColorMatrix>) & Soft-Brush Masks
    @Test
    fun svgExporter_emitsPhotoAdjustmentFiltersAndSoftBrushMasks() {
        val gradedLayer = DesignLayer(
            id = "rect_graded",
            name = "Graded Rect",
            type = LayerType.RECTANGLE,
            x = 20f,
            y = 20f,
            width = 160f,
            height = 120f,
            fillColor = 0xFF3366FF.toInt(),
            filterBrightness = 18f,
            filterContrast = 1.25f,
            filterSaturation = 1.4f,
            filterHue = 20f,
            eraserPaths = listOf(
                EraserStroke(
                    points = listOf(10f to 10f, 80f to 60f, 120f to 90f),
                    width = 24f,
                    hardness = 0.5f,
                    isRestore = false
                )
            ),
            maskEnabled = true
        )

        val svg = generateSVGString(
            context = app,
            layers = listOf(gradedLayer),
            w = 300f,
            h = 300f,
            bgColor = Color.WHITE,
            transparentBg = false
        )

        assertTrue("SVG must contain feComponentTransfer or feColorMatrix filter", svg.contains("feComponentTransfer") || svg.contains("feColorMatrix"))
        assertTrue("SVG must contain brushmask_ definition", svg.contains("brushmask_"))
        assertTrue("SVG must reference mask url(#brushmask_...)", svg.contains("mask=\"url(#brushmask_"))
    }

    // 4. Rich Text Span parity on Curved Text, Type-on-a-Path, and Envelope Warp
    @Test
    fun richTextSpans_renderSafelyAcrossCurvedPathAndEnvelopeModes() {
        val spans = listOf(
            TextStyleSpan(0, 5, color = 0xFFFF2E63.toInt(), isBold = true),
            TextStyleSpan(6, 11, color = 0xFF00E5FF.toInt(), isItalic = true, isUnderline = true)
        )
        val bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val curved = DesignLayer(
            id = "txt_curved", name = "Curved", type = LayerType.TEXT,
            x = 20f, y = 20f, width = 260f, height = 100f,
            text = "Hello World", textSize = 36f, curveValue = 60f, textSpans = spans
        )
        val onPath = curved.copy(id = "txt_path", curveValue = 0f, textPathPreset = TextPathPreset.WAVE)
        val warped = curved.copy(id = "txt_warp", curveValue = 0f, envelopeWarpType = EnvelopeWarpType.ARCH, envelopeBend = 0.4f)

        engine.render(canvas, listOf(curved, onPath, warped), emptySet(), 1f, ToolType.SELECT)
        // Verify non-empty pixels were rendered without throwing
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        assertTrue("Expected rich text spans to draw pixels", pixels.any { Color.alpha(it) > 0 })
        bmp.recycle()
    }

    // 5 & 7. RGB Histogram + Extra Photo Filters + Adjustment Layers
    @Test
    fun colorGrading_computesRgbHistogramAndAppliesExtraPhotoFilters() {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(40, 120, 220))
        c.drawRect(16f, 16f, 48f, 48f, Paint().apply { color = Color.rgb(240, 80, 30) })

        val hist = ColorGradingEngine.computeHistogram(bmp, bins = 32)
        assertEquals(32, hist.red.size)
        assertEquals(32, hist.green.size)
        assertEquals(32, hist.blue.size)
        assertEquals(32, hist.luma.size)
        assertTrue("Histogram peak must be > 0", hist.red.maxOrNull()!! > 0f)

        val fxLayer = DesignLayer(
            id = "fx1", name = "FX", type = LayerType.IMAGE,
            x = 0f, y = 0f, width = 64f, height = 64f,
            sharpenAmount = 0.6f,
            grainAmount = 0.25f,
            motionBlurRadius = 6f,
            motionBlurAngle = 30f,
            radialBlurAmount = 0.2f
        )
        assertTrue(ColorGradingEngine.hasExtraPhotoFilters(fxLayer))
        val out = ColorGradingEngine.applyExtraPhotoFilters(bmp, fxLayer)
        assertEquals(64, out.width)
        assertEquals(64, out.height)
        bmp.recycle()
        out.recycle()
    }

    @Test
    fun adjustmentLayer_rendersAffectingUnderlyingLayers() {
        val baseRect = DesignLayer(
            id = "base", name = "Red Box", type = LayerType.RECTANGLE,
            x = 20f, y = 20f, width = 100f, height = 100f,
            fillColor = Color.rgb(220, 60, 40)
        )
        val adjLayer = DesignLayer(
            id = "adj", name = "B&W Adjustment", type = LayerType.ADJUSTMENT,
            x = 0f, y = 0f, width = 140f, height = 140f,
            creativeFilterType = CreativeFilterType.BLACK_AND_WHITE
        )

        val bmpPlain = Bitmap.createBitmap(140, 140, Bitmap.Config.ARGB_8888)
        engine.render(Canvas(bmpPlain), listOf(baseRect), emptySet(), 1f, ToolType.SELECT)
        val plainPixel = bmpPlain.getPixel(60, 60)

        val bmpAdjusted = Bitmap.createBitmap(140, 140, Bitmap.Config.ARGB_8888)
        engine.render(Canvas(bmpAdjusted), listOf(baseRect, adjLayer), emptySet(), 1f, ToolType.SELECT)
        val adjPixel = bmpAdjusted.getPixel(60, 60)

        assertTrue("Original red channel should exceed blue", Color.red(plainPixel) - Color.blue(plainPixel) > 100)
        assertTrue(
            "Adjustment layer should convert underlying red box to neutral grayscale",
            kotlin.math.abs(Color.red(adjPixel) - Color.blue(adjPixel)) <= 4
        )
        bmpPlain.recycle()
        bmpAdjusted.recycle()
    }

    // 6. Pro Retouching Engine: Clone Stamp / Healing, Liquify Warp, and Magic Wand
    @Test
    fun proRetouchEngine_cloneLiquifyAndMagicWandOperateCleanly() {
        val src = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(src)
        canvas.drawColor(Color.WHITE)
        canvas.drawRect(8f, 8f, 30f, 30f, Paint().apply { color = Color.RED })
        canvas.drawRect(36f, 36f, 58f, 58f, Paint().apply { color = Color.BLUE })

        // Clone stamp copies red square over blue square
        val cloned = ProRetouchEngine.applyCloneStampStroke(
            source = src,
            dstPoints = listOf(46f to 46f, 48f to 48f),
            srcOffsetX = -28f,
            srcOffsetY = -28f,
            brushRadiusPx = 8f,
            hardness = 0.9f,
            healBlend = false
        )
        assertTrue("Cloned pixel should shift toward red", Color.red(cloned.getPixel(46, 46)) > 120)
        cloned.recycle()

        // Liquify Push / Twirl / Bloat / Pinch produce valid bitmaps
        for (mode in LiquifyMode.entries) {
            val warped = ProRetouchEngine.applyLiquifyStroke(
                source = src,
                strokePoints = listOf(20f to 20f, 34f to 34f),
                mode = mode,
                brushRadiusPx = 14f,
                strength = 0.65f
            )
            assertEquals(64, warped.width)
            warped.recycle()
        }

        // Magic Wand flood-fill selects the red square and erases it to transparent
        val wand = ProRetouchEngine.computeMagicWandMask(src, seedX = 18, seedY = 18, tolerance = 20f, contiguous = true)
        assertTrue("Magic wand should select red box pixels", wand.selectedCount in 350..600)
        assertTrue("Magic wand should extract contour points", wand.contourNormalized.isNotEmpty())
        val erased = ProRetouchEngine.applyMagicWandAction(
            source = src,
            mask = wand.mask,
            maskWidth = wand.width,
            maskHeight = wand.height,
            action = ProRetouchEngine.MagicWandAction.ERASE,
            featherPx = 0f
        )
        assertEquals("Erased interior pixel must be transparent", 0, Color.alpha(erased.getPixel(18, 18)))
        assertEquals("Unselected blue pixel must remain opaque", 255, Color.alpha(erased.getPixel(48, 48)))
        erased.recycle()
        src.recycle()
    }

    // 8. Smart Guides, 2D Gradient Mesh, Seamless Patterns, Variable Width & Stylus Pressure
    @Test
    fun smartGuides_snapsToNeighborEdgeAndDetectsEqualSpacing() {
        val leftBox = DesignLayer(id = "a", name = "A", type = LayerType.RECTANGLE, x = 100f, y = 100f, width = 80f, height = 80f)
        val midBox = DesignLayer(id = "b", name = "B", type = LayerType.RECTANGLE, x = 220f, y = 100f, width = 80f, height = 80f)
        val dragged = DesignLayer(id = "c", name = "C", type = LayerType.RECTANGLE, x = 342f, y = 103f, width = 80f, height = 80f)

        val snap = SmartGuidesEngine.computeSmartSnap(
            draggedLayerId = dragged.id,
            proposedX = 342f,
            proposedY = 103f,
            width = dragged.width,
            height = dragged.height,
            otherLayers = listOf(leftBox, midBox, dragged),
            artboardWidth = 800f,
            artboardHeight = 800f,
            threshold = 10f
        )

        assertEquals("Y should snap cleanly to top edge 100f", 100f, snap.snappedY, 0.5f)
        assertTrue("Should generate alignment guide lines", snap.guides.isNotEmpty())
        assertTrue("Should emit spacing callout pills", snap.spacingCallouts.isNotEmpty())
    }

    @Test
    fun proShadersAndVariableWidth_buildMeshPatternAndPressureRibbons() {
        val mesh = MeshGradientData()
        val meshBmp = ProFillAndStrokeShaders.rasterizeMeshBitmap(mesh, 48, 48)
        assertEquals(48, meshBmp.width)
        assertNotNull(ProFillAndStrokeShaders.buildMeshGradientShader(mesh, 200f, 200f))
        meshBmp.recycle()

        for (motif in PatternMotif.entries) {
            val pat = PatternFillData(motif = motif, tileMode = PatternTileMode.BRICK, scale = 1.1f)
            val tileBmp = ProFillAndStrokeShaders.renderPatternTileBitmap(pat)
            assertTrue(tileBmp.width > 0 && tileBmp.height > 0)
            assertNotNull(ProFillAndStrokeShaders.buildPatternFillShader(pat))
            tileBmp.recycle()
        }

        val line = Path().apply {
            moveTo(10f, 50f)
            lineTo(190f, 50f)
        }
        val stops = listOf(WidthStop(0f, 0.3f), WidthStop(0.5f, 2.5f), WidthStop(1f, 0.3f))
        val pressures = listOf(0.4f, 1.8f, 0.6f)
        val ribbon = ProFillAndStrokeShaders.buildCustomWidthRibbonPath(line, 12f, stops, pressures)
        assertFalse("Variable width ribbon path must not be empty", ribbon.isEmpty)
    }

    // 9 & 10. Animated GIF89a Export + Print PDF Crop Marks + Serialization + ViewModel Intents
    @Test
    fun offlineGifEncoder_writesValidGif89aMultiFrameStream() {
        val f1 = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val f2 = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }

        val bytes = OfflineGifEncoder.encode(listOf(f1, f2), delayMs = 300, loopForever = true)
        f1.recycle()
        f2.recycle()

        assertTrue("GIF output should be non-trivial", bytes.size > 100)
        assertEquals("GIF89a", String(bytes, 0, 6, Charsets.US_ASCII))
        assertEquals("GIF trailer must be 0x3B", 0x3B.toByte(), bytes.last())
    }

    @Test
    fun pdfCropMarks_drawWithoutErrorOnBleedCanvas() {
        val bmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        drawPdfCropMarks(c, trimLeft = 40f, trimTop = 40f, trimRight = 360f, trimBottom = 360f, bleed = 9f)
        // Top-left crop mark spans x in [40 - 13 - 18, 40 - 13] = [9, 27] at y = 40
        assertNotEquals("Crop mark should draw ink in bleed margin", Color.WHITE, bmp.getPixel(18, 40))
        bmp.recycle()
    }

    @Test
    fun designLayerJson_roundTripsAllNextTierFields() {
        val original = DesignLayer(
            id = "full_next_tier",
            name = "Mesh & FX",
            type = LayerType.PATH,
            fillType = FillType.MESH_GRADIENT,
            meshGradient = MeshGradientData(rows = 3, cols = 3, points = MeshGradientData.defaultPreset("Sunset")),
            patternFill = PatternFillData(motif = PatternMotif.HEXAGONS, tileMode = PatternTileMode.HALF_DROP, scale = 1.5f),
            customWidthStops = listOf(WidthStop(0.25f, 1.8f), WidthStop(0.75f, 0.5f)),
            pathNodes = listOf(PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isMoveTo = true, pressure = 1.65f)),
            sharpenAmount = 0.7f,
            grainAmount = 0.35f,
            motionBlurRadius = 12f,
            motionBlurAngle = 45f,
            radialBlurAmount = 0.4f,
            tagColor = 0xFFFF5252.toInt()
        )

        val restored = DesignLayer.fromJson(original.toJson())
        assertEquals(FillType.MESH_GRADIENT, restored.fillType)
        assertEquals(9, restored.meshGradient?.points?.size)
        assertEquals(PatternMotif.HEXAGONS, restored.patternFill?.motif)
        assertEquals(2, restored.customWidthStops.size)
        assertEquals(1.65f, restored.pathNodes.first().pressure, 0.01f)
        assertEquals(0.7f, restored.sharpenAmount, 0.01f)
        assertEquals(0.35f, restored.grainAmount, 0.01f)
        assertEquals(12f, restored.motionBlurRadius, 0.01f)
        assertEquals(45f, restored.motionBlurAngle, 0.01f)
        assertEquals(0.4f, restored.radialBlurAmount, 0.01f)
        assertEquals(0xFFFF5252.toInt(), restored.tagColor)
    }

    @Test
    fun editorViewModel_handlesAllNextTierProIntents() {
        // Adjustment Layer
        viewModel.handleIntent(EditorIntent.AddAdjustmentLayer)
        val adj = viewModel.state.value.layers.last()
        assertEquals(LayerType.ADJUSTMENT, adj.type)

        // Smart Guides & Multi-Artboard Overview toggles
        val initialGuides = viewModel.state.value.smartGuidesEnabled
        viewModel.handleIntent(EditorIntent.ToggleSmartGuides)
        assertEquals(!initialGuides, viewModel.state.value.smartGuidesEnabled)

        viewModel.handleIntent(EditorIntent.AddArtboard)
        assertTrue(viewModel.getSyncedArtboards().size >= 2)
        viewModel.handleIntent(EditorIntent.ToggleMultiArtboardOverview)
        assertTrue(viewModel.state.value.multiArtboardOverviewMode)
        viewModel.handleIntent(EditorIntent.SwitchArtboard(0))

        // Layer Search, Type Filter & Color Tags
        viewModel.handleIntent(EditorIntent.SetLayerSearchQuery("adjust"))
        assertEquals("adjust", viewModel.state.value.layerSearchQuery)
        viewModel.handleIntent(EditorIntent.SetLayerTypeFilter("FX"))
        assertEquals("FX", viewModel.state.value.layerTypeFilter)
        viewModel.handleIntent(EditorIntent.SetLayerTagColor(adj.id, 0xFF00E5FF.toInt()))
        assertEquals(0xFF00E5FF.toInt(), viewModel.state.value.layers.first { it.id == adj.id }.tagColor)

        // Width Stops & Gradient Mesh node editing
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE))
        val rect = viewModel.state.value.layers.last()
        viewModel.handleIntent(EditorIntent.UpsertWidthStop(rect.id, null, 0.5f, 2.4f, recordUndo = true))
        assertEquals(1, viewModel.state.value.layers.first { it.id == rect.id }.customWidthStops.size)
        viewModel.handleIntent(EditorIntent.ResetWidthStops(rect.id))
        assertTrue(viewModel.state.value.layers.first { it.id == rect.id }.customWidthStops.isEmpty())

        viewModel.handleIntent(
            EditorIntent.UpdateLayer(
                rect.copy(fillType = FillType.MESH_GRADIENT, meshGradient = MeshGradientData()),
                saveUndo = true
            )
        )
        viewModel.handleIntent(EditorIntent.SelectMeshNode(4))
        assertEquals(4, viewModel.state.value.selectedMeshNodeIndex)
        viewModel.handleIntent(EditorIntent.UpdateMeshNodePosition(rect.id, 4, 0.62f, 0.38f, recordUndo = true))
        val movedNode = viewModel.state.value.layers.first { it.id == rect.id }.meshGradient!!.points[4]
        assertEquals(0.62f, movedNode.u, 0.01f)
        assertEquals(0.38f, movedNode.v, 0.01f)
    }
}
