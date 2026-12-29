package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.*
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.PhotoCompositingEngine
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
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrecisionVectorAndCompositingTest {

    private lateinit var app: Application
    private lateinit var db: PixelVectDatabase
    private lateinit var repository: PixelVectRepository
    private lateinit var viewModel: EditorViewModel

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
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        db.close()
    }

    // 1. Isometric (30°) & 1-Pt / 2-Pt Perspective Grids + Live Snapping
    @Test
    fun perspectiveGridEngine_generatesLinesAndSnapsPoints() {
        assertTrue(PerspectiveGridEngine.buildGridLines(PerspectiveGridMode.NONE, 800f, 600f).isEmpty())

        val isoLines = PerspectiveGridEngine.buildGridLines(PerspectiveGridMode.ISOMETRIC_30, 800f, 600f, cellSizePx = 48f)
        assertTrue("Isometric grid should generate vertical and +/-30deg lines", isoLines.size > 30)

        val onePtLines = PerspectiveGridEngine.buildGridLines(PerspectiveGridMode.PERSPECTIVE_1PT, 800f, 600f)
        assertTrue("1-Pt perspective should include horizon accent line", onePtLines.any { it.accent })
        assertTrue("1-Pt perspective should include rays and depth lines", onePtLines.size > 20)

        val twoPtLines = PerspectiveGridEngine.buildGridLines(PerspectiveGridMode.PERSPECTIVE_2PT, 800f, 600f)
        assertTrue("2-Pt perspective should include horizon accent line", twoPtLines.any { it.accent })
        assertTrue("2-Pt perspective should include converging rails", twoPtLines.size > 25)

        // Snap near origin lattice node in Isometric 30°
        val (sx, sy) = PerspectiveGridEngine.snapPointToGrid(
            x = 3f,
            y = 2f,
            mode = PerspectiveGridMode.ISOMETRIC_30,
            width = 800f,
            height = 600f,
            snapRadiusPx = 14f
        )
        assertEquals(0f, sx, 0.5f)
        assertEquals(0f, sy, 0.5f)
    }

    // 2. Text-Aware Offset Path, Outline Stroke, and Vector Blend / Morph
    @Test
    fun precisionVectorTools_offsetPathOnShapeAndText_outlineStroke_andBlend() {
        val rect = DesignLayer(
            id = "rect-1",
            name = "Card",
            type = LayerType.RECTANGLE,
            x = 100f,
            y = 100f,
            width = 160f,
            height = 100f,
            fillColor = Color.BLUE,
            strokeColor = Color.RED,
            strokeWidth = 10f
        )
        val expandedRect = PerspectiveGridEngine.offsetAnyLayer(app, rect, offsetPx = 14f, joinStyle = StrokeJoinStyle.ROUND)
        assertNotNull(expandedRect)
        assertEquals(LayerType.PATH, expandedRect!!.type)
        assertTrue("Expanded width should exceed original", expandedRect.width > rect.width)
        assertTrue("Expanded height should exceed original", expandedRect.height > rect.height)

        val textLayer = DesignLayer(
            id = "text-1",
            name = "Logo",
            type = LayerType.TEXT,
            text = "HI",
            textSize = 64f,
            x = 80f,
            y = 80f,
            width = 200f,
            height = 90f,
            fillColor = Color.BLACK
        )
        val offsetText = PerspectiveGridEngine.offsetAnyLayer(app, textLayer, offsetPx = 8f, joinStyle = StrokeJoinStyle.ROUND)
        assertNotNull("Offset Path should convert & expand Text layers cleanly", offsetText)
        assertEquals(LayerType.PATH, offsetText!!.type)
        assertTrue(offsetText.pathNodes.size >= 4)

        val outlined = IllustratorGeometryEngine.outlineStrokeToPath(rect)
        assertEquals(LayerType.PATH, outlined.type)
        assertTrue(outlined.pathNodes.size >= 4)

        val circle = DesignLayer(
            id = "circle-1",
            name = "Dot",
            type = LayerType.CIRCLE,
            x = 420f,
            y = 260f,
            width = 80f,
            height = 80f,
            fillColor = Color.YELLOW
        )
        val blendLayers = IllustratorGeometryEngine.generateBlendLayers(rect, circle, steps = 5, curvedSpine = true)
        assertEquals("Group + 5 interpolated steps expected", 6, blendLayers.size)
    }

    // 3. Textured Brushes (Charcoal, Spray Mist, Watercolor Wash) + Stylus Pressure Rendering
    @Test
    fun texturedBrushes_renderVisibleStrokesWithoutCrashing() {
        val engine = VectorDrawingEngine(app)
        val texturedTypes = listOf(
            BrushNibType.CHARCOAL_TEXTURE,
            BrushNibType.SPRAY_MIST,
            BrushNibType.WATERCOLOR_WASH
        )

        for (nib in texturedTypes) {
            val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val strokeLayer = DesignLayer(
                id = "brush-${nib.name}",
                name = nib.name,
                type = LayerType.PATH,
                x = 0f,
                y = 0f,
                width = 240f,
                height = 240f,
                fillEnabled = false,
                strokeColor = Color.rgb(30, 60, 220),
                strokeWidth = 18f,
                brushNibType = nib,
                brushAngle = 35f,
                pathNodes = listOf(
                    PathShapeNode(30f, 120f, 30f, 120f, 30f, 120f, isSmooth = false, isMoveTo = true, pressure = 0.5f),
                    PathShapeNode(120f, 80f, 120f, 80f, 120f, 80f, isSmooth = false, isMoveTo = false, pressure = 1.4f),
                    PathShapeNode(210f, 140f, 210f, 140f, 210f, 140f, isSmooth = false, isMoveTo = false, pressure = 0.8f)
                )
            )
            engine.render(canvas, listOf(strokeLayer), emptySet(), 1f, ToolType.PENCIL, gpuShadersEnabled = false)

            val pixels = IntArray(240 * 240)
            bmp.getPixels(pixels, 0, 240, 0, 0, 240, 240)
            val painted = pixels.count { Color.alpha(it) > 15 }
            assertTrue("Expected visible textured brush pixels for $nib, got $painted", painted > 120)
            bmp.recycle()
        }
    }

    // 4. One-Tap Offline Background Removal
    @Test
    fun removeBackgroundOffline_stripsBackdropAndPreservesCenteredSubject() {
        val w = 120
        val h = 120
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(src)
        // Bright studio cyan backdrop
        canvas.drawColor(Color.rgb(210, 245, 250))
        // Rich dark crimson centered foreground subject
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(185, 28, 42) }
        canvas.drawCircle(w * 0.5f, h * 0.5f, 28f, paint)

        val cutout = PhotoCompositingEngine.removeBackgroundOffline(src, sensitivity = 0.55f, featherPx = 1.5f)

        // Corners should be stripped transparent
        assertTrue("Top-left corner should be transparent", Color.alpha(cutout.getPixel(4, 4)) < 25)
        assertTrue("Bottom-right corner should be transparent", Color.alpha(cutout.getPixel(w - 5, h - 5)) < 25)
        // Center subject should remain solidly opaque
        assertTrue("Center subject should stay opaque", Color.alpha(cutout.getPixel(w / 2, h / 2)) > 230)

        src.recycle()
        cutout.recycle()
    }

    // 5. Freehand / Polygonal Lasso Selection Mask Rasterizer
    @Test
    fun buildLassoSelectionMask_fillsPolygonAndExtractsContours() {
        val squarePoly = listOf(
            0.25f to 0.25f,
            0.75f to 0.25f,
            0.75f to 0.75f,
            0.25f to 0.75f
        )
        val res = PhotoCompositingEngine.buildLassoSelectionMask(
            bitmapWidth = 100,
            bitmapHeight = 100,
            normalizedPolygon = squarePoly
        )
        assertEquals(100, res.width)
        assertEquals(100, res.height)
        assertTrue("Center pixel should be selected", res.mask[50 * 100 + 50])
        assertFalse("Corner pixel should NOT be selected", res.mask[5 * 100 + 5])
        val selectedCount = res.mask.count { it }
        assertTrue("Selected pixel count should be ~2500 (was $selectedCount)", selectedCount in 2200..2800)
        assertTrue("Marching-ants contours should be extracted", res.contourNormalized.size >= 40)
    }

    // 6. Live RGB Histogram Analyzer
    @Test
    fun computeRgbHistogram_detectsChannelPeaksAndBrightness() {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(240, 128, 16))

        val hist = PhotoCompositingEngine.computeRgbHistogram(bmp, bins = 64)
        assertEquals(64, hist.red.size)
        assertEquals(64, hist.green.size)
        assertEquals(64, hist.blue.size)
        assertEquals(64, hist.luma.size)

        val redPeakBin = hist.red.indices.maxByOrNull { hist.red[it] } ?: -1
        val greenPeakBin = hist.green.indices.maxByOrNull { hist.green[it] } ?: -1
        val bluePeakBin = hist.blue.indices.maxByOrNull { hist.blue[it] } ?: -1

        assertTrue("Red peak should be near high end ($redPeakBin)", redPeakBin >= 56)
        assertTrue("Green peak should be near midpoint ($greenPeakBin)", greenPeakBin in 28..36)
        assertTrue("Blue peak should be near low end ($bluePeakBin)", bluePeakBin <= 8)
        assertTrue("Mean brightness should be mid-range", hist.meanBrightness in 0.45f..0.70f)
        bmp.recycle()
    }

    // 7. Before / After Split Wipe Rendering
    @Test
    fun vectorDrawingEngine_beforeAfterSplitRendersUngradedLeftAndGradedRight() {
        val engine = VectorDrawingEngine(app)
        val bmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // Bright red rectangle with Invert filter applied so graded half becomes cyan
        val gradedLayer = DesignLayer(
            id = "graded-1",
            name = "Graded Rect",
            type = LayerType.RECTANGLE,
            x = 0f,
            y = 0f,
            width = 200f,
            height = 100f,
            fillColor = Color.rgb(230, 40, 40),
            creativeFilterType = CreativeFilterType.INVERT
        )
        engine.render(
            canvas = canvas,
            layers = listOf(gradedLayer),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT,
            gpuShadersEnabled = false,
            beforeAfterSplitX = 100f
        )

        val leftPx = bmp.getPixel(40, 50)
        val rightPx = bmp.getPixel(160, 50)
        // Left (BEFORE): ungraded red -> high R, low B
        assertTrue("Before side should stay red (R=${Color.red(leftPx)}, B=${Color.blue(leftPx)})", Color.red(leftPx) > Color.blue(leftPx) + 100)
        // Right (AFTER): inverted cyan -> low R, high B
        assertTrue("After side should be inverted cyan (R=${Color.red(rightPx)}, B=${Color.blue(rightPx)})", Color.blue(rightPx) > Color.red(rightPx) + 100)
        bmp.recycle()
    }

    // 8. Smart Mockup Studio (All 6 Templates)
    @Test
    fun smartMockupStudio_rendersAllSixTemplatesIntoValidBitmaps() {
        val sampleLayers = listOf(
            DesignLayer(
                id = "hero-bg",
                name = "Hero Shape",
                type = LayerType.RECTANGLE,
                x = 60f,
                y = 60f,
                width = 480f,
                height = 480f,
                fillColor = Color.rgb(61, 90, 254),
                cornerRadius = 48f
            ),
            DesignLayer(
                id = "hero-text",
                name = "Headline",
                type = LayerType.TEXT,
                text = "STUDIO",
                textSize = 72f,
                x = 120f,
                y = 240f,
                width = 360f,
                height = 120f,
                fillColor = Color.WHITE
            )
        )

        for (template in PhotoCompositingEngine.MockupTemplate.values()) {
            val out = PhotoCompositingEngine.renderMockupComposite(
                context = app,
                template = template,
                layers = sampleLayers,
                artboardWidth = 600f,
                artboardHeight = 600f,
                artboardBgType = ArtboardBackgroundType.SOLID,
                artboardColor = Color.WHITE,
                artboardColorEnd = Color.LTGRAY,
                artboardGradientAngle = 90f,
                artboardImageUri = null,
                sceneBackdropColor = 0xFFE8ECF4.toInt(),
                outputSizePx = 320
            )
            assertEquals(320, out.width)
            assertTrue("Expected positive height for ${template.name}", out.height >= 200)
            // Verify non-uniform rendered output (contains both backdrop and mockup artwork)
            val corner = out.getPixel(4, 4)
            val center = out.getPixel(out.width / 2, out.height / 2)
            assertNotEquals("Center of ${template.name} mockup should differ from backdrop corner", corner, center)
            out.recycle()
        }
    }

    // 9. EditorViewModel End-to-End Integration for Tracks 1 & 2 Intents
    @Test
    fun editorViewModel_handlesPerspectiveGrid_lassoToMask_beforeAfterWipe_andAttachTextToPath() {
        viewModel.handleIntent(EditorIntent.SetPerspectiveGridMode(PerspectiveGridMode.ISOMETRIC_30))
        assertEquals(PerspectiveGridMode.ISOMETRIC_30, viewModel.state.value.perspectiveGridMode)

        viewModel.handleIntent(EditorIntent.SetTool(ToolType.LASSO))
        assertEquals(ToolType.LASSO, viewModel.state.value.activeTool)

        viewModel.handleIntent(EditorIntent.SetLassoMode(LassoMode.POLYGONAL))
        assertEquals(LassoMode.POLYGONAL, viewModel.state.value.lassoMode)

        viewModel.handleIntent(EditorIntent.ToggleBeforeAfterSplit)
        assertTrue(viewModel.state.value.beforeAfterSplitEnabled)

        viewModel.handleIntent(EditorIntent.SetBeforeAfterSplitRatio(0.72f))
        assertEquals(0.72f, viewModel.state.value.beforeAfterSplitRatio, 0.001f)

        // Add image layer, set Lasso selection, convert to non-destructive Bezier Layer Mask
        val imgLayer = DesignLayer(
            id = "img-mask-test",
            name = "Photo",
            type = LayerType.IMAGE,
            x = 50f,
            y = 50f,
            width = 300f,
            height = 200f
        )
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.IMAGE, imgLayer))
        val poly = listOf(0.2f to 0.2f, 0.8f to 0.2f, 0.8f to 0.8f, 0.2f to 0.8f)
        val maskRes = PhotoCompositingEngine.buildLassoSelectionMask(60, 40, poly)
        viewModel.handleIntent(
            EditorIntent.SetLassoSelection(
                layerId = imgLayer.id,
                maskWidth = maskRes.width,
                maskHeight = maskRes.height,
                mask = maskRes.mask,
                contours = maskRes.contourNormalized,
                polygonNorm = poly
            )
        )
        assertEquals(imgLayer.id, viewModel.state.value.magicWandLayerId)
        assertEquals(4, viewModel.state.value.lastSelectionPolygon.size)

        viewModel.handleIntent(EditorIntent.ConvertSelectionToLayerMask(imgLayer.id))
        val maskedImg = viewModel.state.value.layers.find { it.id == imgLayer.id }!!
        assertTrue("Selection should convert to non-destructive Bezier layer mask", maskedImg.bezierMaskEnabled)
        assertEquals(4, maskedImg.bezierMaskNodes.size)
        assertNull("Active selection should clear after converting to mask", viewModel.state.value.magicWandLayerId)

        // Attach Text to Custom Path + Offset Text Path
        val pathLayer = DesignLayer(
            id = "custom-wave",
            name = "Wave Path",
            type = LayerType.PATH,
            x = 100f,
            y = 300f,
            width = 400f,
            height = 120f,
            pathNodes = listOf(
                PathShapeNode(0f, 60f, 0f, 60f, 120f, 0f, isSmooth = true, isMoveTo = true),
                PathShapeNode(400f, 60f, 280f, 120f, 400f, 60f, isSmooth = true, isMoveTo = false)
            )
        )
        val textLayer = DesignLayer(
            id = "curved-title",
            name = "Curved Title",
            type = LayerType.TEXT,
            text = "HELLO",
            textSize = 48f,
            x = 120f,
            y = 280f,
            width = 240f,
            height = 70f
        )
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.PATH, pathLayer))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.TEXT, textLayer))
        viewModel.handleIntent(EditorIntent.AttachTextToPath(textLayer.id, pathLayer.id))
        val attached = viewModel.state.value.layers.find { it.id == textLayer.id }!!
        assertEquals(pathLayer.id, attached.textPathLayerId)

        // Apply Offset Path directly on the selected Text layer
        viewModel.handleIntent(EditorIntent.SelectLayer(textLayer.id, toggle = false))
        val countBefore = viewModel.state.value.layers.size
        viewModel.handleIntent(EditorIntent.ApplyOffsetPath(offsetPx = 10f, keepOriginal = true))
        assertEquals(countBefore + 1, viewModel.state.value.layers.size)
        val newest = viewModel.state.value.layers.last()
        assertEquals(LayerType.PATH, newest.type)
        assertTrue(abs(newest.width) > 10f)
    }
}
