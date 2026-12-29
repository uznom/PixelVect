package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.*
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.ShapeMath
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.IllustratorGeometryEngine
import com.example.ui.editor.LayerAlignment
import com.example.ui.editor.ToolType
import com.example.ui.editor.VectorizerEngine
import com.example.ui.editor.generateSVGString
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioProUpgradeTest {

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
    // PILLAR 1: REBUILT VECTORIZER ENGINE
    // -------------------------------------------------------------------------

    @Test
    fun vectorizer_colorContours_tracesConcaveLShapeAccuratelyWithoutFillingNotch() {
        val src = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(src)
        c.drawColor(Color.WHITE)
        val p = Paint().apply { color = Color.rgb(220, 30, 60); style = Paint.Style.FILL }
        // Concave L-shape: vertical bar on left + horizontal bar at bottom
        c.drawRect(20f, 20f, 52f, 108f, p)
        c.drawRect(20f, 76f, 108f, 108f, p)

        val result = VectorizerEngine.traceBitmap(
            source = src,
            config = VectorizerEngine.TraceConfig(
                mode = VectorizerEngine.MODE_COLOR_CONTOURS,
                detailDensity = 32,
                colorCount = 4,
                ignoreWhite = true,
                targetCanvasSize = 256f,
                groupResult = true
            )
        )

        assertTrue("Expected at least 1 traced vector path", result.vectorPathCount >= 1)
        val group = result.layers.firstOrNull { it.type == LayerType.GROUP }
        assertNotNull("Expected normalized GROUP wrapper", group)
        val children = result.layers.filter { it.groupId == group!!.id }
        assertTrue("Expected child path layers inside group", children.isNotEmpty())
        // Verify normalized relative child coordinates (0 <= child.x < group.width)
        children.forEach { child ->
            assertTrue("Child x should be relative to group >= 0", child.x >= -1f)
            assertTrue("Child y should be relative to group >= 0", child.y >= -1f)
        }

        // Render traced vector layers onto bitmap and verify L-shape fill vs empty upper-right concave notch
        val outBmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(outBmp)
        outCanvas.drawColor(Color.WHITE)
        engine.render(outCanvas, result.layers, emptySet(), 1f, ToolType.SELECT)

        // Inside vertical bar (scaled 2x: x=70, y=100) should be red-ish
        val barPixel = outBmp.getPixel(72, 100)
        assertTrue("Expected red pixel on L-shape bar", Color.red(barPixel) > 150 && Color.green(barPixel) < 100)

        // Inside concave notch (upper-right empty quadrant: x=170, y=90) must stay WHITE!
        val notchPixel = outBmp.getPixel(170, 90)
        assertTrue("Concave notch must NOT be filled (convex hull regression check)", Color.red(notchPixel) > 235 && Color.green(notchPixel) > 235 && Color.blue(notchPixel) > 235)
    }

    @Test
    fun vectorizer_colorContoursAndBwLogo_detectInnerHoleWithEvenOdd() {
        val src = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(src)
        c.drawColor(Color.WHITE)
        val outerPaint = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL; isAntiAlias = false }
        val holePaint = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL; isAntiAlias = false }
        c.drawCircle(64f, 64f, 44f, outerPaint)
        c.drawCircle(64f, 64f, 20f, holePaint)

        val bwRes = VectorizerEngine.traceBitmap(
            source = src,
            config = VectorizerEngine.TraceConfig(
                mode = VectorizerEngine.MODE_BW_SILHOUETTE,
                detailDensity = 32,
                ignoreWhite = true,
                targetCanvasSize = 256f,
                groupResult = false
            )
        )

        val ringLayer = bwRes.layers.firstOrNull { it.type == LayerType.PATH }
        assertNotNull("B&W Logo mode should produce a PATH layer", ringLayer)
        assertEquals("Ring with hole must use EVEN_ODD fill rule", PathFillRule.EVEN_ODD, ringLayer!!.pathFillRule)
        val moveCount = ringLayer.pathNodes.count { it.isMoveTo }
        assertTrue("Compound ring path must have >= 2 subpaths (outer + hole), got $moveCount", moveCount >= 2)

        // Render and verify center hole is white while ring wall is dark
        val outBmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(outBmp)
        outCanvas.drawColor(Color.WHITE)
        engine.render(outCanvas, bwRes.layers, emptySet(), 1f, ToolType.SELECT)

        val centerPx = outBmp.getPixel(128, 128)
        assertTrue("Inner hole of 'O' ring must remain white", Color.red(centerPx) > 230 && Color.green(centerPx) > 230)
        val wallPx = outBmp.getPixel(128, 60)
        assertTrue("Ring wall must be dark", Color.red(wallPx) < 40)
    }

    @Test
    fun vectorizer_adaptiveLowPoly_producesDelaunayTriangleMesh() {
        val src = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(src)
        c.drawColor(Color.rgb(20, 40, 90))
        val p = Paint().apply { color = Color.rgb(255, 190, 40) }
        c.drawCircle(64f, 64f, 36f, p)

        val res = VectorizerEngine.traceBitmap(
            source = src,
            config = VectorizerEngine.TraceConfig(
                mode = VectorizerEngine.MODE_LOW_POLY,
                detailDensity = 24,
                colorCount = 8,
                targetCanvasSize = 256f,
                groupResult = true
            )
        )

        assertTrue("Low-Poly should generate multiple Delaunay triangles", res.vectorPathCount >= 16)
        assertTrue("Expected palette colors populated", res.paletteColors.isNotEmpty())
    }

    // -------------------------------------------------------------------------
    // PILLAR 2: GPU PIPELINE, VIEWPORT CULLING & JSON SERIALIZATION
    // -------------------------------------------------------------------------

    @Test
    fun vectorDrawingEngine_viewportFrustumCulling_cullsOffscreenLayers() {
        val visibleLayer = DesignLayer(
            id = "on_screen", name = "OnScreen", type = LayerType.RECTANGLE,
            x = 20f, y = 20f, width = 80f, height = 80f, fillColor = Color.BLUE
        )
        val offscreenLayer = DesignLayer(
            id = "off_screen", name = "OffScreen", type = LayerType.RECTANGLE,
            x = 2000f, y = 2000f, width = 100f, height = 100f, fillColor = Color.RED
        )
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        engine.render(
            canvas = canvas,
            layers = listOf(visibleLayer, offscreenLayer),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT,
            viewportRectCanvas = RectF(0f, 0f, 200f, 200f)
        )

        val drawn = engine.lastFrameStats.totalLayers - engine.lastFrameStats.culledCount
        assertEquals("Exactly 1 onscreen layer should be drawn", 1, drawn)
        assertEquals("Exactly 1 offscreen layer should be culled", 1, engine.lastFrameStats.culledCount)
        assertEquals("Onscreen layer pixel must be blue", Color.BLUE, bmp.getPixel(50, 50))
    }

    @Test
    fun designLayer_jsonRoundTrip_preservesAllProStudioFields() {
        val original = DesignLayer(
            id = "pro_1",
            name = "Pro Layer",
            type = LayerType.TEXT,
            text = "STUDIO",
            pathFillRule = PathFillRule.EVEN_ODD,
            textPathPreset = TextPathPreset.WAVE,
            textPathOffset = 0.25f,
            textPathFlipSide = true,
            envelopeWarpType = EnvelopeWarpType.ARCH,
            envelopeBend = 0.6f,
            envelopeDistortH = -0.2f,
            envelopeDistortV = 0.3f,
            strokeWidthProfile = StrokeWidthProfile.TAPER_BOTH,
            brushNibType = BrushNibType.CALLIGRAPHIC_ANGLED,
            brushAngle = 35f,
            brushRoundness = 0.28f,
            fillSwatchId = "swatch_1",
            strokeSwatchId = "swatch_2",
            symbolMasterId = "sym_1",
            textPaddingLeft = 18f,
            textPaddingRight = 24f,
            extrusionColorEnd = 0xFF330066.toInt(),
            extrusionUseGradient = true,
            extrusionSimulateLighting = true,
            extrusionLightAngle = 210f,
            extrusionLightIntensity = 85f,
            extrusionLightSpecular = 70f,
            bezierMaskEnabled = true,
            bezierMaskInvert = true,
            bezierMaskFeather = 6f,
            bezierMaskNodes = listOf(
                PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isMoveTo = true),
                PathShapeNode(100f, 0f, 100f, 0f, 100f, 0f),
                PathShapeNode(50f, 100f, 50f, 100f, 50f, 100f)
            )
        )
        val restored = DesignLayer.fromJson(original.toJson())
        assertEquals(original.pathFillRule, restored.pathFillRule)
        assertEquals(original.textPathPreset, restored.textPathPreset)
        assertEquals(original.textPathOffset, restored.textPathOffset, 0.001f)
        assertEquals(original.textPathFlipSide, restored.textPathFlipSide)
        assertEquals(original.envelopeWarpType, restored.envelopeWarpType)
        assertEquals(original.envelopeBend, restored.envelopeBend, 0.001f)
        assertEquals(original.strokeWidthProfile, restored.strokeWidthProfile)
        assertEquals(original.brushNibType, restored.brushNibType)
        assertEquals(original.brushAngle, restored.brushAngle, 0.01f)
        assertEquals(original.fillSwatchId, restored.fillSwatchId)
        assertEquals(original.symbolMasterId, restored.symbolMasterId)
        assertEquals(original.textPaddingLeft, restored.textPaddingLeft, 0.01f)
        assertEquals(original.textPaddingRight, restored.textPaddingRight, 0.01f)
        assertEquals(original.extrusionUseGradient, restored.extrusionUseGradient)
        assertEquals(original.extrusionSimulateLighting, restored.extrusionSimulateLighting)
        assertEquals(original.bezierMaskEnabled, restored.bezierMaskEnabled)
        assertEquals(original.bezierMaskInvert, restored.bezierMaskInvert)
        assertEquals(3, restored.bezierMaskNodes.size)
    }

    // -------------------------------------------------------------------------
    // PILLAR 3: ADOBE ILLUSTRATOR VECTOR TOOLS
    // -------------------------------------------------------------------------

    @Test
    fun illustratorGeometry_offsetPath_expandsAndInsetsBounds() {
        val rect = DesignLayer(
            id = "r1", name = "Box", type = LayerType.RECTANGLE,
            x = 100f, y = 100f, width = 120f, height = 80f, fillColor = Color.BLUE
        )
        val expanded = IllustratorGeometryEngine.offsetLayerPath(rect, 20f, StrokeJoinStyle.ROUND)
        assertNotNull(expanded)
        assertEquals(LayerType.PATH, expanded!!.type)
        assertTrue("Expanded width (${expanded.width}) should exceed original 120", expanded.width > 145f)
        assertTrue("Expanded height (${expanded.height}) should exceed original 80", expanded.height > 105f)

        val inset = IllustratorGeometryEngine.offsetLayerPath(rect, -15f, StrokeJoinStyle.MITER)
        assertNotNull(inset)
        assertTrue("Inset width (${inset!!.width}) should be smaller than original 120", inset.width < 105f)
    }

    @Test
    fun illustratorGeometry_outlineStroke_convertsStrokeToFilledPath() {
        val stroked = DesignLayer(
            id = "s1", name = "Stroked", type = LayerType.RECTANGLE,
            x = 50f, y = 50f, width = 100f, height = 100f,
            fillEnabled = false, strokeColor = Color.MAGENTA, strokeWidth = 12f
        )
        val outlined = IllustratorGeometryEngine.outlineStrokeToPath(stroked)
        assertEquals(LayerType.PATH, outlined.type)
        assertTrue("Outlined path should have fill enabled", outlined.fillEnabled)
        assertEquals("Outlined fill color must inherit stroke color", Color.MAGENTA, outlined.fillColor)
        assertEquals("Outlined path stroke width should be cleared", 0f, outlined.strokeWidth, 0.01f)
        assertTrue("Outlined path must have nodes", outlined.pathNodes.size >= 4)
    }

    @Test
    fun illustratorGeometry_scissorsAndKnife_splitAndSliceLayersCleanly() {
        val openLine = DesignLayer(
            id = "p1", name = "Line", type = LayerType.PATH,
            x = 50f, y = 50f, width = 200f, height = 20f, pathClosed = false,
            pathNodes = listOf(
                PathShapeNode(0f, 10f, 0f, 10f, 0f, 10f, isMoveTo = true),
                PathShapeNode(100f, 10f, 100f, 10f, 100f, 10f),
                PathShapeNode(200f, 10f, 200f, 10f, 200f, 10f)
            )
        )
        val splitParts = IllustratorGeometryEngine.splitPathWithScissors(openLine, 150f, 60f)
        assertNotNull("Scissors should split line into two open paths", splitParts)
        assertEquals(2, splitParts!!.size)
        assertFalse(splitParts[0].pathClosed)
        assertFalse(splitParts[1].pathClosed)
        assertTrue(splitParts[0].pathNodes.size >= 2)
        assertTrue(splitParts[1].pathNodes.size >= 2)

        val rect = DesignLayer(
            id = "r2", name = "Square", type = LayerType.RECTANGLE,
            x = 100f, y = 100f, width = 120f, height = 120f, fillColor = Color.GREEN
        )
        val sliced = IllustratorGeometryEngine.sliceLayerWithKnife(
            rect,
            listOf(90f to 160f, 230f to 160f)
        )
        assertNotNull("Knife horizontal cut should split rectangle into 2 halves", sliced)
        assertEquals(2, sliced!!.size)
        assertTrue(sliced[0].pathClosed)
        assertTrue(sliced[1].pathClosed)
        assertTrue("Top half height should be roughly half", sliced[0].height in 45f..75f)
        assertTrue("Bottom half height should be roughly half", sliced[1].height in 45f..75f)
    }

    @Test
    fun illustratorGeometry_objectBlend_variableWidthAndEnvelopeWarp() {
        val start = DesignLayer(
            id = "a", name = "Start", type = LayerType.RECTANGLE,
            x = 20f, y = 20f, width = 60f, height = 60f, fillColor = Color.RED
        )
        val end = DesignLayer(
            id = "b", name = "End", type = LayerType.CIRCLE,
            x = 220f, y = 120f, width = 80f, height = 80f, fillColor = Color.BLUE
        )
        val blended = IllustratorGeometryEngine.generateBlendLayers(start, end, steps = 4, curvedSpine = true)
        val group = blended.firstOrNull { it.type == LayerType.GROUP }
        assertNotNull("Blend should produce a GROUP parent", group)
        val steps = blended.filter { it.groupId == group!!.id }
        assertEquals("Blend should produce 4 intermediate steps", 4, steps.size)
        assertTrue("Step children should have normalized coords inside group", steps.all { it.x >= -1f && it.y >= -1f })

        // Variable-width / calligraphic ribbon path
        val sourcePath = ShapeMath.createPathForLayer(end)
        val ribbon = IllustratorGeometryEngine.buildVariableWidthStrokePath(
            sourcePath = sourcePath,
            baseStrokeWidth = 14f,
            profile = StrokeWidthProfile.TAPER_BOTH,
            nibType = BrushNibType.CALLIGRAPHIC_ANGLED,
            brushAngleDeg = 45f,
            brushRoundness = 0.3f
        )
        val ribbonBounds = RectF()
        ribbon.computeBounds(ribbonBounds, true)
        assertTrue("Calligraphic ribbon must have non-empty bounds", ribbonBounds.width() > 20f && ribbonBounds.height() > 20f)

        // Envelope Warp deformation
        val warped = IllustratorGeometryEngine.applyEnvelopeWarpToPath(
            source = ShapeMath.createPathForLayer(start),
            w = start.width,
            h = start.height,
            warpType = EnvelopeWarpType.ARCH,
            bend = 0.7f,
            distortH = 0f,
            distortV = 0f
        )
        val origBounds = RectF()
        val warpBounds = RectF()
        ShapeMath.createPathForLayer(start).computeBounds(origBounds, true)
        warped.computeBounds(warpBounds, true)
        assertTrue("Arch envelope warp must shift top Y upward", warpBounds.top < origBounds.top - 5f)
    }

    @Test
    fun editorViewModel_globalSwatchesAndSymbols_syncAcrossInstances() {
        viewModel.createNewProject("ProTest", 800f, 800f)
        val firstId = viewModel.state.value.layers.first().id
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.CIRCLE))
        val secondId = viewModel.state.value.layers.last().id

        // Create Global Swatch and bind both layers
        viewModel.handleIntent(EditorIntent.UpsertGlobalSwatch(null, "Brand Blue", Color.BLUE))
        val swatch = viewModel.state.value.globalSwatches.first()
        viewModel.handleIntent(EditorIntent.SelectLayer(firstId, false))
        viewModel.handleIntent(EditorIntent.BindSelectedToGlobalSwatch(swatch.id, isFill = true))
        viewModel.handleIntent(EditorIntent.SelectLayer(secondId, false))
        viewModel.handleIntent(EditorIntent.BindSelectedToGlobalSwatch(swatch.id, isFill = true))

        // Update Global Swatch color -> BOTH bound layers update reactively
        viewModel.handleIntent(EditorIntent.UpsertGlobalSwatch(swatch.id, "Brand Crimson", Color.RED))
        val l1 = viewModel.state.value.layers.find { it.id == firstId }!!
        val l2 = viewModel.state.value.layers.find { it.id == secondId }!!
        assertEquals(Color.RED, l1.fillColor)
        assertEquals(Color.RED, l2.fillColor)

        // Create Symbol from first layer, place an instance, move instance, then edit & sync master
        viewModel.handleIntent(EditorIntent.SelectLayer(firstId, false))
        viewModel.handleIntent(EditorIntent.CreateSymbolFromSelection("Badge"))
        val symbol = viewModel.state.value.symbols.first()
        viewModel.handleIntent(EditorIntent.PlaceSymbolInstance(symbol.id))
        val instanceId = viewModel.state.value.selectedIds.first()
        val placedInstance = viewModel.state.value.layers.find { it.id == instanceId }!!
        viewModel.handleIntent(EditorIntent.UpdateLayer(placedInstance.copy(x = 420f, y = 310f, rotation = 30f)))

        // Edit first symbol instance color and Sync All
        val masterInstance = viewModel.state.value.layers.find { it.id == firstId }!!
        viewModel.handleIntent(EditorIntent.SelectLayer(firstId, false))
        viewModel.handleIntent(EditorIntent.UpdateLayer(masterInstance.copy(fillColor = Color.GREEN)))
        viewModel.handleIntent(EditorIntent.SyncSymbolMasterFromSelected)

        val syncedInstance = viewModel.state.value.layers.find { it.id == instanceId }!!
        assertEquals("Synced symbol instance should inherit updated fill color", Color.GREEN, syncedInstance.fillColor)
        assertEquals("Synced symbol instance must preserve its X position", 420f, syncedInstance.x, 0.01f)
        assertEquals("Synced symbol instance must preserve its rotation", 30f, syncedInstance.rotation, 0.01f)
    }

    @Test
    fun svgExport_emitsEvenOddAndTextPath() {
        val ring = DesignLayer(
            id = "ring", name = "Ring", type = LayerType.PATH,
            x = 10f, y = 10f, width = 100f, height = 100f,
            pathClosed = true, pathFillRule = PathFillRule.EVEN_ODD,
            pathNodes = listOf(
                PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isMoveTo = true),
                PathShapeNode(100f, 0f, 100f, 0f, 100f, 0f),
                PathShapeNode(100f, 100f, 100f, 100f, 100f, 100f)
            )
        )
        val pathText = DesignLayer(
            id = "tpath", name = "WaveText", type = LayerType.TEXT,
            text = "HELLO", x = 20f, y = 120f, width = 200f, height = 80f,
            textPathPreset = TextPathPreset.WAVE
        )
        val svg = generateSVGString(app, listOf(ring, pathText), 400f, 400f, Color.WHITE, false)
        assertTrue("SVG should emit fill-rule=\"evenodd\"", svg.contains("fill-rule=\"evenodd\""))
        assertTrue("SVG should emit <textPath for Type on a Path", svg.contains("<textPath"))
    }

    // -------------------------------------------------------------------------
    // PILLAR 4: PIXELLAB 1:1 RENDERING, STYLES, RELATIVE POS/SIZE & FLATTEN
    // -------------------------------------------------------------------------

    @Test
    fun pixelLab_curvedText3dEmbossAndBezierInOutMask_renderCleanly() {
        // 1. Positive & Negative Curved Text + 3D Gradient Lighting + Emboss
        val curvedPos = DesignLayer(
            id = "ct_pos", name = "ArcPos", type = LayerType.TEXT,
            text = "PIXEL", textSize = 36f, isBold = true,
            x = 20f, y = 20f, width = 260f, height = 120f,
            fillColor = Color.BLUE, curveValue = 45f,
            is3DEnabled = true, depth3D = 12f,
            color3D = Color.DKGRAY, extrusionColorEnd = Color.BLACK,
            extrusionUseGradient = true, extrusionSimulateLighting = true,
            embossEnabled = true, embossBevel = 6f, embossIntensity = 70f
        )
        val curvedNeg = curvedPos.copy(id = "ct_neg", y = 140f, curveValue = -45f)

        val bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        engine.render(canvas, listOf(curvedPos, curvedNeg), emptySet(), 1f, ToolType.SELECT)

        var nonWhiteTop = 0
        var nonWhiteBot = 0
        for (y in 10 until 150) {
            for (x in 10 until 290) {
                if (bmp.getPixel(x, y) != Color.WHITE) nonWhiteTop++
            }
        }
        for (y in 150 until 290) {
            for (x in 10 until 290) {
                if (bmp.getPixel(x, y) != Color.WHITE) nonWhiteBot++
            }
        }
        assertTrue("Positive curved 3D+Emboss text must render visible pixels", nonWhiteTop > 100)
        assertTrue("Negative curved text must render visible pixels", nonWhiteBot > 100)

        // 2. Bezier In vs Out Polygon Mask
        val maskNodes = listOf(
            PathShapeNode(30f, 30f, 30f, 30f, 30f, 30f, isMoveTo = true),
            PathShapeNode(70f, 30f, 70f, 30f, 70f, 30f),
            PathShapeNode(70f, 70f, 70f, 70f, 70f, 70f),
            PathShapeNode(30f, 70f, 30f, 70f, 30f, 70f)
        )
        val maskInRect = DesignLayer(
            id = "m_in", name = "MaskIn", type = LayerType.RECTANGLE,
            x = 0f, y = 0f, width = 100f, height = 100f, fillColor = Color.RED,
            bezierMaskEnabled = true, bezierMaskInvert = false, bezierMaskNodes = maskNodes
        )
        val bmpIn = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        Canvas(bmpIn).apply {
            drawColor(Color.WHITE)
            engine.render(this, listOf(maskInRect), emptySet(), 1f, ToolType.SELECT)
        }
        // Mask In cuts out the interior polygon (center 50,50 -> white; corner 10,10 -> red)
        assertEquals("Mask In should leave outer corner visible", Color.RED, bmpIn.getPixel(10, 10))
        assertEquals("Mask In should cut out interior polygon", Color.WHITE, bmpIn.getPixel(50, 50))

        val maskOutRect = maskInRect.copy(id = "m_out", bezierMaskInvert = true)
        val bmpOut = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        Canvas(bmpOut).apply {
            drawColor(Color.WHITE)
            engine.render(this, listOf(maskOutRect), emptySet(), 1f, ToolType.SELECT)
        }
        // Mask Out keeps only the interior polygon (center 50,50 -> red; corner 10,10 -> white)
        assertEquals("Mask Out should hide outer corner", Color.WHITE, bmpOut.getPixel(10, 10))
        assertEquals("Mask Out should keep interior polygon", Color.RED, bmpOut.getPixel(50, 50))
    }

    @Test
    fun editorViewModel_pixelLabRelativePosSizeStylesAndFlattenPng() {
        viewModel.createNewProject("PixelLabTest", 800f, 1000f)
        val id1 = viewModel.state.value.layers.first().id
        viewModel.handleIntent(EditorIntent.SelectLayer(id1, false))

        // Relative Size: 50% width, 25% height
        viewModel.handleIntent(EditorIntent.ApplyRelativeSize(widthPercent = 50f, heightPercent = 25f))
        val resized = viewModel.state.value.layers.find { it.id == id1 }!!
        assertEquals(400f, resized.width, 0.5f)
        assertEquals(250f, resized.height, 0.5f)

        // Relative Position: CENTER_H & MIDDLE_V
        viewModel.handleIntent(EditorIntent.ApplyRelativePosition(LayerAlignment.CENTER_H))
        viewModel.handleIntent(EditorIntent.ApplyRelativePosition(LayerAlignment.MIDDLE_V))
        val centered = viewModel.state.value.layers.find { it.id == id1 }!!
        assertEquals(200f, centered.x, 0.5f)
        assertEquals(375f, centered.y, 0.5f)

        // Quick Styles apply & save
        val goldPreset = TextStylePreset.builtInPixelLabStyles().first()
        viewModel.handleIntent(EditorIntent.ApplyTextStylePreset(goldPreset))
        val styled = viewModel.state.value.layers.find { it.id == id1 }!!
        assertTrue(styled.is3DEnabled)
        assertEquals(goldPreset.fillColor, styled.fillColor)

        val beforeStylesCount = viewModel.state.value.textStylePresets.size
        viewModel.handleIntent(EditorIntent.SaveCurrentAsTextStyle("Custom Gold"))
        assertEquals(beforeStylesCount + 1, viewModel.state.value.textStylePresets.size)

        // Add second layer, multi-select both, and FlattenSelectedLayers -> transparent PNG IMAGE layer
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.TEXT))
        val id2 = viewModel.state.value.layers.last().id
        viewModel.handleIntent(EditorIntent.SelectLayer(id1, false))
        viewModel.handleIntent(EditorIntent.SelectLayer(id2, true))
        viewModel.handleIntent(EditorIntent.FlattenSelectedLayers)

        assertEquals("Flattening 2 layers should leave 1 flattened IMAGE layer", 1, viewModel.state.value.layers.size)
        val flattened = viewModel.state.value.layers.first()
        assertEquals(LayerType.IMAGE, flattened.type)
        assertNotNull("Flattened layer must reference saved PNG URI", flattened.imageAssetUri)
        val pngFile = File(Uri.parse(flattened.imageAssetUri!!).path!!)
        assertTrue("Flattened PNG file must exist and be non-empty", pngFile.exists() && pngFile.length() > 100L)
    }
}
