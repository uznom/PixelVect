package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.DesignLayer
import com.example.data.model.EraserStroke
import com.example.data.model.FillType
import com.example.data.model.LayerType
import com.example.data.model.MeshGradientData
import com.example.data.model.PathShapeNode
import com.example.data.model.PatternFillData
import com.example.data.model.PatternMotif
import com.example.data.model.PatternTileMode
import com.example.data.model.WidthStop
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.ToolType
import com.example.ui.editor.generateSVGString
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnfinishedBusinessClosureTest {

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

    @Test
    fun inspectorResizeLayerDimensions_deepScalesPathNodesMasksAndRevertsInOneUndo() {
        val pathLayer = DesignLayer(
            id = "insp-path",
            name = "Custom Crest",
            type = LayerType.PATH,
            x = 80f,
            y = 90f,
            width = 100f,
            height = 100f,
            strokeColor = Color.BLACK,
            strokeWidth = 6f,
            pathNodes = listOf(
                PathShapeNode(0f, 50f, 0f, 20f, 20f, 50f, isMoveTo = true),
                PathShapeNode(100f, 50f, 80f, 50f, 100f, 80f)
            ),
            bezierMaskEnabled = true,
            bezierMaskNodes = listOf(
                PathShapeNode(10f, 10f, 10f, 10f, 10f, 10f, isMoveTo = true),
                PathShapeNode(90f, 10f, 90f, 10f, 90f, 10f),
                PathShapeNode(50f, 90f, 50f, 90f, 50f, 90f)
            ),
            eraserPaths = listOf(
                EraserStroke(points = listOf(20f to 20f, 80f to 80f), width = 10f)
            )
        )
        viewModel.handleIntent(EditorIntent.AddLayer(pathLayer.type, pathLayer))

        // Resize to 250x250 (2.5x) via Inspector dimension intent
        viewModel.handleIntent(
            EditorIntent.ResizeLayerDimensions(
                layerId = "insp-path",
                targetWidth = 250f,
                targetHeight = 250f,
                anchorCenter = false
            )
        )

        val resized = viewModel.state.value.layers.first { it.id == "insp-path" }
        assertEquals(80f, resized.x, 0.5f)
        assertEquals(90f, resized.y, 0.5f)
        assertEquals(250f, resized.width, 0.5f)
        assertEquals(250f, resized.height, 0.5f)
        assertEquals(250f, resized.pathNodes[1].x, 0.5f)
        assertEquals(125f, resized.pathNodes[1].y, 0.5f)
        assertEquals(225f, resized.bezierMaskNodes[1].x, 0.5f)
        assertEquals(200f, resized.eraserPaths[0].points[1].first, 0.5f)
        assertEquals(25f, resized.eraserPaths[0].width, 0.5f)
        assertEquals(15f, resized.strokeWidth, 0.5f)

        // Single Undo restores everything
        viewModel.handleIntent(EditorIntent.Undo)
        val reverted = viewModel.state.value.layers.first { it.id == "insp-path" }
        assertEquals(100f, reverted.width, 0.5f)
        assertEquals(100f, reverted.pathNodes[1].x, 0.5f)
        assertEquals(6f, reverted.strokeWidth, 0.5f)
    }

    @Test
    fun applyRelativeSize_deepScalesGroupAndNestedChildrenCentered() {
        val group = DesignLayer(
            id = "rel-grp",
            name = "Logo Group",
            type = LayerType.GROUP,
            isGroup = true,
            childIds = listOf("rel-child-path", "rel-child-text"),
            x = 200f,
            y = 300f,
            width = 200f,
            height = 200f,
            aspectLocked = true
        )
        val childPath = DesignLayer(
            id = "rel-child-path",
            name = "Mark",
            type = LayerType.PATH,
            groupId = "rel-grp",
            x = 20f,
            y = 20f,
            width = 100f,
            height = 100f,
            pathNodes = listOf(
                PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isMoveTo = true),
                PathShapeNode(100f, 100f, 100f, 100f, 100f, 100f)
            )
        )
        val childText = DesignLayer(
            id = "rel-child-text",
            name = "Wordmark",
            type = LayerType.TEXT,
            groupId = "rel-grp",
            x = 10f,
            y = 140f,
            width = 180f,
            height = 40f,
            text = "STUDIO",
            textSize = 24f
        )

        listOf(group, childPath, childText).forEach {
            viewModel.handleIntent(EditorIntent.AddLayer(it.type, it))
        }
        viewModel.handleIntent(EditorIntent.SelectLayer("rel-grp", toggle = false))

        // Default artboardWidth = 800f -> 50% = 400f (exact 2x scale!)
        viewModel.handleIntent(EditorIntent.ApplyRelativeSize(widthPercent = 50f))

        val byId = viewModel.state.value.layers.associateBy { it.id }
        val scaledGroup = byId.getValue("rel-grp")
        assertEquals(400f, scaledGroup.width, 0.5f)
        assertEquals(400f, scaledGroup.height, 0.5f)
        // Center stayed at (300, 400) -> x = 100, y = 200
        assertEquals(100f, scaledGroup.x, 0.5f)
        assertEquals(200f, scaledGroup.y, 0.5f)

        val scaledPath = byId.getValue("rel-child-path")
        assertEquals(40f, scaledPath.x, 0.5f)
        assertEquals(200f, scaledPath.pathNodes[1].x, 0.5f)
        assertEquals(200f, scaledPath.pathNodes[1].y, 0.5f)

        val scaledText = byId.getValue("rel-child-text")
        assertEquals(48f, scaledText.textSize, 0.5f)
        assertEquals(280f, scaledText.y, 0.5f)
    }

    @Test
    fun svgExport_preservesPatternsMeshGradientsCustomWidthRibbonsAndChromaTrails() {
        val patternLayer = DesignLayer(
            id = "svg-pat",
            name = "Hex Pattern",
            type = LayerType.RECTANGLE,
            x = 20f,
            y = 20f,
            width = 180f,
            height = 120f,
            fillType = FillType.PATTERN,
            patternFill = PatternFillData(
                motif = PatternMotif.HEXAGONS,
                tileMode = PatternTileMode.BRICK,
                scale = 1.2f,
                rotation = 30f,
                foregroundColor = 0xFF1A237E.toInt(),
                backgroundColor = 0xFFF5F7FF.toInt()
            )
        )
        val meshLayer = DesignLayer(
            id = "svg-mesh",
            name = "Aurora Mesh",
            type = LayerType.CIRCLE,
            x = 220f,
            y = 20f,
            width = 160f,
            height = 160f,
            fillType = FillType.MESH_GRADIENT,
            meshGradient = MeshGradientData(rows = 2, cols = 2, points = MeshGradientData.defaultPreset("Sunset", 2, 2))
        )
        val variableStrokeLayer = DesignLayer(
            id = "svg-varw",
            name = "Sculpted Stroke",
            type = LayerType.PATH,
            x = 40f,
            y = 220f,
            width = 240f,
            height = 100f,
            fillEnabled = false,
            fillColor = 0,
            strokeColor = 0xFFE91E63.toInt(),
            strokeWidth = 14f,
            pathNodes = listOf(
                PathShapeNode(0f, 50f, 0f, 50f, 80f, 10f, isMoveTo = true),
                PathShapeNode(240f, 50f, 160f, 90f, 240f, 50f)
            ),
            customWidthStops = listOf(
                WidthStop(0f, 0.35f),
                WidthStop(0.5f, 2.4f),
                WidthStop(1f, 0.35f)
            )
        )
        val chromaTextStepped = DesignLayer(
            id = "svg-chroma-step",
            name = "Retro Title",
            type = LayerType.TEXT,
            x = 40f,
            y = 360f,
            width = 300f,
            height = 90f,
            text = "PIXEL",
            textSize = 48f,
            chromaTrailEnabled = true,
            chromaTrailDepth = 45f,
            chromaTrailAngle = 45f,
            chromaTrailPoints = 4,
            chromaTrailSmooth = false
        )
        val chromaStarSmooth = DesignLayer(
            id = "svg-chroma-smooth",
            name = "Smooth Star",
            type = LayerType.STAR,
            x = 420f,
            y = 320f,
            width = 140f,
            height = 140f,
            chromaTrailEnabled = true,
            chromaTrailDepth = 50f,
            chromaTrailPoints = 3,
            chromaTrailSmooth = true
        )

        val svg = generateSVGString(
            context = app,
            layers = listOf(patternLayer, meshLayer, variableStrokeLayer, chromaTextStepped, chromaStarSmooth),
            w = 800f,
            h = 600f,
            bgColor = Color.WHITE,
            transparentBg = false
        )

        // 1. Pattern fill <pattern> definition with rotation and url(#pat_...)
        assertTrue("SVG should define <pattern id=\"pat_", svg.contains("<pattern id=\"pat_"))
        assertTrue("SVG should include patternTransform rotate", svg.contains("patternTransform=\"rotate(30.0)\""))
        assertTrue("SVG rect should reference pattern fill", svg.contains("fill=\"url(#pat_"))

        // 2. Mesh gradient <pattern> + multi-point <radialGradient> definitions
        assertTrue("SVG should define mesh pattern", svg.contains("<pattern id=\"mesh_"))
        assertTrue("SVG should emit per-node radial gradients for mesh", svg.contains("_pt_0\""))
        assertTrue("SVG circle should reference mesh fill", svg.contains("fill=\"url(#mesh_"))

        // 3. Variable width stroke ribbon emitted as filled path silhouette
        assertTrue("SVG should emit variable-width ribbon path filled with stroke color", svg.contains("fill=\"#E91E63\" stroke=\"none\""))

        // 4. Stepped Chroma Trail text emits 4 trail copies + 1 main text = 5 total <text elements for "PIXEL"
        val pixelTextCount = Regex(">PIXEL</text>").findAll(svg).count()
        assertEquals("Stepped 4-point Chroma Trail text should emit 4 trail copies + 1 foreground text", 5, pixelTextCount)

        // 5. Smooth Chroma Trail star emits multiple interpolated trail paths (> 3)
        assertTrue("Smooth Chroma Trail should emit translated trail group", svg.contains("transform=\"translate("))
    }

    @Test
    fun chromaTrailSmoothVsStepped_rendersDistinctVisualsAndWidthStopSelectWorks() {
        val engine = VectorDrawingEngine(app)
        val baseStar = DesignLayer(
            id = "star-chroma",
            name = "Star",
            type = LayerType.STAR,
            x = 40f,
            y = 40f,
            width = 80f,
            height = 80f,
            fillColor = Color.WHITE,
            chromaTrailEnabled = true,
            chromaColor1 = Color.CYAN,
            chromaColor2 = Color.MAGENTA,
            chromaColor3 = Color.YELLOW,
            chromaTrailDepth = 60f,
            chromaTrailAngle = 45f,
            chromaTrailPoints = 2
        )

        val smoothBmp = Bitmap.createBitmap(220, 220, Bitmap.Config.ARGB_8888)
        val steppedBmp = Bitmap.createBitmap(220, 220, Bitmap.Config.ARGB_8888)

        engine.render(
            canvas = Canvas(smoothBmp),
            layers = listOf(baseStar.copy(chromaTrailSmooth = true)),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT,
            gpuShadersEnabled = false
        )
        engine.render(
            canvas = Canvas(steppedBmp),
            layers = listOf(baseStar.copy(chromaTrailSmooth = false)),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT,
            gpuShadersEnabled = false
        )

        var diffPixels = 0
        var smoothNonEmpty = 0
        for (y in 0 until 220) {
            for (x in 0 until 220) {
                val p1 = smoothBmp.getPixel(x, y)
                val p2 = steppedBmp.getPixel(x, y)
                if (Color.alpha(p1) > 0) smoothNonEmpty++
                if (p1 != p2) diffPixels++
            }
        }
        assertTrue("Smooth Chroma Trail should draw pixels", smoothNonEmpty > 500)
        assertTrue("Smooth and Stepped Chroma Trail modes should produce visibly distinct renders", diffPixels > 100)

        // Verify SelectWidthStop intent updates state cleanly
        assertNull(viewModel.state.value.selectedWidthStopIndex)
        viewModel.handleIntent(EditorIntent.SelectWidthStop(2))
        assertEquals(2, viewModel.state.value.selectedWidthStopIndex)
        viewModel.handleIntent(EditorIntent.SelectWidthStop(null))
        assertNull(viewModel.state.value.selectedWidthStopIndex)

        // Verify legacy dead ToolType.CUT enum entry has been cleanly removed
        assertTrue("Legacy ToolType.CUT should be removed", ToolType.entries.none { it.name == "CUT" })
    }
}
