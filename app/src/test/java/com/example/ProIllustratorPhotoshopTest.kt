package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.*
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.*
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ProIllustratorPhotoshopTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: PixelVectDatabase
    private lateinit var repo: PixelVectRepository
    private lateinit var vm: EditorViewModel

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("pixelvect_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(app, PixelVectDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        repo = PixelVectRepository(db.dao())
        vm = EditorViewModel(app, repo)
    }

    @After
    fun teardown() {
        vm.viewModelScope.cancel()
        if (db.isOpen) {
            db.close()
        }
    }

    @Test
    fun designLayerJsonRoundTripPreservesAllProIllustratorPhotoshopFields() {
        val original = DesignLayer(
            id = "pro-1",
            name = "Pro Badge",
            type = LayerType.STAR,
            x = 40f,
            y = 50f,
            width = 240f,
            height = 240f,
            blendMode = CustomBlendMode.COLOR_DODGE,
            fillType = FillType.SWEEP_GRADIENT,
            gradientStops = listOf(
                GradientStop(0f, 0xFFFF006E.toInt()),
                GradientStop(0.5f, 0xFFFFBE0B.toInt()),
                GradientStop(1f, 0xFF3A86FF.toInt())
            ),
            strokeWidth = 6f,
            strokeColor = 0xFF111111.toInt(),
            strokeCap = StrokeCapStyle.SQUARE,
            strokeJoin = StrokeJoinStyle.BEVEL,
            strokeAlignment = StrokeAlignMode.OUTSIDE,
            strokeDashLength = 14f,
            strokeDashGap = 8f,
            strokeDashOffset = 4f,
            outerStrokeEnabled = true,
            outerStrokeColor = 0xFFFFFFFF.toInt(),
            outerStrokeWidth = 10f,
            gaussianBlurRadius = 6f,
            colorOverlayEnabled = true,
            colorOverlayColor = 0xFFFF4081.toInt(),
            colorOverlayOpacity = 0.45f,
            adjExposure = 0.75f,
            adjTemperature = 35f,
            adjTint = -20f,
            adjVibrance = 0.6f,
            levelsBlack = 15f,
            levelsGamma = 1.4f,
            levelsWhite = 240f,
            vignetteStrength = 0.5f,
            vignetteRadius = 0.65f,
            creativeFilterType = CreativeFilterType.DUOTONE,
            posterizeLevels = 5,
            thresholdValue = 140,
            duotoneShadowColor = 0xFF101840.toInt(),
            duotoneHighlightColor = 0xFFFFE066.toInt(),
            maskEnabled = true,
            maskInverted = true,
            maskFeather = 8f,
            eraserPaths = listOf(
                EraserStroke(
                    points = listOf(Pair(20f, 20f), Pair(120f, 120f)),
                    width = 28f,
                    hardness = 0.35f,
                    isRestore = true
                )
            )
        )

        val restored = DesignLayer.fromJson(original.toJson())
        assertEquals(CustomBlendMode.COLOR_DODGE, restored.blendMode)
        assertEquals(FillType.SWEEP_GRADIENT, restored.fillType)
        assertEquals(3, restored.gradientStops.size)
        assertEquals(0.5f, restored.gradientStops[1].offset, 0.001f)
        assertEquals(StrokeCapStyle.SQUARE, restored.strokeCap)
        assertEquals(StrokeJoinStyle.BEVEL, restored.strokeJoin)
        assertEquals(StrokeAlignMode.OUTSIDE, restored.strokeAlignment)
        assertEquals(14f, restored.strokeDashLength, 0.001f)
        assertEquals(8f, restored.strokeDashGap, 0.001f)
        assertEquals(4f, restored.strokeDashOffset, 0.001f)
        assertTrue(restored.outerStrokeEnabled)
        assertEquals(10f, restored.outerStrokeWidth, 0.001f)
        assertEquals(6f, restored.gaussianBlurRadius, 0.001f)
        assertTrue(restored.colorOverlayEnabled)
        assertEquals(0.45f, restored.colorOverlayOpacity, 0.001f)
        assertEquals(0.75f, restored.adjExposure, 0.001f)
        assertEquals(35f, restored.adjTemperature, 0.001f)
        assertEquals(-20f, restored.adjTint, 0.001f)
        assertEquals(0.6f, restored.adjVibrance, 0.001f)
        assertEquals(15f, restored.levelsBlack, 0.001f)
        assertEquals(1.4f, restored.levelsGamma, 0.001f)
        assertEquals(240f, restored.levelsWhite, 0.001f)
        assertEquals(0.5f, restored.vignetteStrength, 0.001f)
        assertEquals(CreativeFilterType.DUOTONE, restored.creativeFilterType)
        assertEquals(5, restored.posterizeLevels)
        assertEquals(140, restored.thresholdValue)
        assertTrue(restored.maskInverted)
        assertEquals(8f, restored.maskFeather, 0.001f)
        assertEquals(1, restored.eraserPaths.size)
        assertEquals(0.35f, restored.eraserPaths[0].hardness, 0.001f)
        assertTrue(restored.eraserPaths[0].isRestore)

        // Legacy JSON missing all new keys parses safely with sensible defaults
        val legacyJson = JSONObject().apply {
            put("id", "legacy-1")
            put("name", "Old Rect")
            put("type", "RECTANGLE")
            put("x", 10.0)
            put("y", 20.0)
            put("width", 100.0)
            put("height", 80.0)
        }
        val legacyRestored = DesignLayer.fromJson(legacyJson)
        assertEquals(CreativeFilterType.NONE, legacyRestored.creativeFilterType)
        assertEquals(1f, legacyRestored.levelsGamma, 0.001f)
        assertEquals(255f, legacyRestored.levelsWhite, 0.001f)
        assertTrue(legacyRestored.maskEnabled)
        assertFalse(legacyRestored.maskInverted)
    }

    @Test
    fun vectorDrawingEngineRendersProGradientsStrokesFiltersBlurAndMasks() {
        val engine = VectorDrawingEngine(app)

        fun renderToBitmap(layer: DesignLayer): Bitmap {
            val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            engine.render(canvas, listOf(layer), emptySet(), 1f, ToolType.SELECT)
            return bmp
        }

        val baseRect = DesignLayer(
            id = "r1",
            name = "Base",
            type = LayerType.RECTANGLE,
            x = 40f,
            y = 40f,
            width = 120f,
            height = 120f,
            fillColor = 0xFF2060E0.toInt()
        )
        val baseBmp = renderToBitmap(baseRect)
        val centerBase = baseBmp.getPixel(100, 100)

        // 1. Multi-stop Sweep Gradient paints varied colors around the shape
        val sweepBmp = renderToBitmap(
            baseRect.copy(
                fillType = FillType.SWEEP_GRADIENT,
                gradientStops = listOf(
                    GradientStop(0f, 0xFFFF0000.toInt()),
                    GradientStop(0.5f, 0xFF00FF00.toInt()),
                    GradientStop(1f, 0xFF0000FF.toInt())
                )
            )
        )
        assertNotEquals(sweepBmp.getPixel(130, 100), sweepBmp.getPixel(70, 100))

        // 2. Double Outer Outline renders halo pixels outside the rectangle bounds
        val outerStrokeBmp = renderToBitmap(
            baseRect.copy(
                strokeWidth = 4f,
                strokeColor = 0xFF000000.toInt(),
                strokeDashLength = 10f,
                strokeDashGap = 6f,
                outerStrokeEnabled = true,
                outerStrokeColor = 0xFFFF0000.toInt(),
                outerStrokeWidth = 14f
            )
        )
        // Pixel 8px left of rect edge (x=32, y=100) should be colored red by outer outline rather than white
        assertNotEquals(Color.WHITE, outerStrokeBmp.getPixel(32, 100))

        // 3. Creative Filters (Invert, Threshold, Duotone, Posterize) mutate pixel color cleanly
        val invertBmp = renderToBitmap(baseRect.copy(creativeFilterType = CreativeFilterType.INVERT))
        assertNotEquals(centerBase, invertBmp.getPixel(100, 100))

        val duotoneBmp = renderToBitmap(
            baseRect.copy(
                creativeFilterType = CreativeFilterType.DUOTONE,
                duotoneShadowColor = 0xFF10002B.toInt(),
                duotoneHighlightColor = 0xFFFFD60A.toInt()
            )
        )
        assertNotEquals(centerBase, duotoneBmp.getPixel(100, 100))

        val thresholdBmp = renderToBitmap(
            baseRect.copy(creativeFilterType = CreativeFilterType.THRESHOLD, thresholdValue = 200)
        )
        val thPixel = thresholdBmp.getPixel(100, 100)
        assertTrue(thPixel == Color.BLACK || thPixel == Color.WHITE)

        // 4. Color Overlay shifts fill color cleanly toward overlay color
        val overlayBmp = renderToBitmap(
            baseRect.copy(
                colorOverlayEnabled = true,
                colorOverlayColor = 0xFFFF0000.toInt(),
                colorOverlayOpacity = 1f
            )
        )
        val overlayCenter = overlayBmp.getPixel(100, 100)
        assertTrue(Color.red(overlayCenter) > 220 && Color.blue(overlayCenter) < 40)

        // 5. Gaussian Blur softens edges outside the rectangle boundary
        val blurBmp = renderToBitmap(baseRect.copy(gaussianBlurRadius = 10f))
        assertNotEquals(Color.WHITE, blurBmp.getPixel(36, 100))

        // 6. Non-destructive Layer Mask: Hide stroke punches hole -> Toggle off restores -> Invert reveals only stroke!
        val maskStroke = EraserStroke(
            points = listOf(Pair(60f, 60f), Pair(60f, 60f)),
            width = 36f,
            hardness = 0.8f,
            isRestore = false
        )
        val maskedBmp = renderToBitmap(baseRect.copy(eraserPaths = listOf(maskStroke), maskEnabled = true))
        // Center of rect (100,100 in canvas = 60,60 in local) should now be punched through to white background
        assertEquals(Color.WHITE, maskedBmp.getPixel(100, 100))
        // Corner inside rect (50,50 in canvas = 10,10 local) should remain blue
        assertNotEquals(Color.WHITE, maskedBmp.getPixel(50, 50))

        // Toggle maskEnabled = false brings back center fill non-destructively
        val unmaskedBmp = renderToBitmap(baseRect.copy(eraserPaths = listOf(maskStroke), maskEnabled = false))
        assertEquals(centerBase, unmaskedBmp.getPixel(100, 100))

        // Invert mask makes center visible and hides outer corner
        val invertedMaskBmp = renderToBitmap(baseRect.copy(eraserPaths = listOf(maskStroke), maskEnabled = true, maskInverted = true))
        assertNotEquals(Color.WHITE, invertedMaskBmp.getPixel(100, 100))
        assertEquals(Color.WHITE, invertedMaskBmp.getPixel(50, 50))

        // Restore stroke over Hide stroke restores center visibility
        val restoreStroke = EraserStroke(
            points = listOf(Pair(60f, 60f), Pair(60f, 60f)),
            width = 36f,
            hardness = 1f,
            isRestore = true
        )
        val restoredMaskBmp = renderToBitmap(baseRect.copy(eraserPaths = listOf(maskStroke, restoreStroke), maskEnabled = true))
        assertNotEquals(Color.WHITE, restoredMaskBmp.getPixel(100, 100))
    }

    @Test
    fun repeatObjectGeneratorCreatesRadialGridAndStepBlendLayers() {
        vm.createNewProject("Repeat Test", 800f, 800f)
        val baseId = vm.state.value.layers.first().id
        vm.handleIntent(EditorIntent.SelectLayer(baseId))

        // Radial repeat (6 instances, grouped)
        vm.handleIntent(
            EditorIntent.GenerateRepeatPattern(
                RepeatConfig(mode = RepeatMode.RADIAL, radialCount = 6, radialRadius = 150f, groupResult = true)
            )
        )
        val afterRadial = vm.state.value.layers
        assertEquals(1 + 6 + 1, afterRadial.size) // original + 6 copies + 1 group
        assertTrue(afterRadial.any { it.type == LayerType.GROUP && it.childIds.size == 6 })

        // Grid repeat (2 x 3 = 6 copies, ungrouped)
        vm.handleIntent(EditorIntent.SelectLayer(baseId))
        vm.handleIntent(
            EditorIntent.GenerateRepeatPattern(
                RepeatConfig(mode = RepeatMode.GRID, gridRows = 2, gridCols = 3, groupResult = false)
            )
        )
        assertEquals(8 + 6, vm.state.value.layers.size)

        // Step Blend (4 copies with progressive opacity falloff)
        val countBeforeStep = vm.state.value.layers.size
        vm.handleIntent(EditorIntent.SelectLayer(baseId))
        vm.handleIntent(
            EditorIntent.GenerateRepeatPattern(
                RepeatConfig(
                    mode = RepeatMode.STEP_BLEND,
                    stepCopies = 4,
                    stepDeltaX = 25f,
                    stepOpacityFactor = 0.8f,
                    groupResult = false
                )
            )
        )
        assertEquals(countBeforeStep + 4, vm.state.value.layers.size)
        val stepCopies = vm.state.value.layers.takeLast(4)
        assertTrue(stepCopies.last().opacity < stepCopies.first().opacity)
    }

    @Test
    fun convertShapeToEditablePathAndSimplifySmoothReverseWork() {
        vm.createNewProject("Path Test", 800f, 800f)
        val starLayer = DesignLayer(
            id = "star-1",
            name = "Star",
            type = LayerType.STAR,
            x = 100f,
            y = 100f,
            width = 200f,
            height = 200f,
            polygonSides = 8
        )
        vm.handleIntent(EditorIntent.AddLayer(LayerType.STAR, starLayer))
        vm.handleIntent(EditorIntent.SelectLayer("star-1"))

        vm.handleIntent(EditorIntent.ConvertSelectedToPath)
        val converted = vm.state.value.layers.find { it.id == "star-1" }!!
        assertEquals(LayerType.PATH, converted.type)
        assertTrue(converted.pathClosed)
        assertEquals(16, converted.pathNodes.size) // 8-point star = 16 vertices

        // Create a dense noisy freehand path and simplify it
        val noisyNodes = (0..30).map { i ->
            val x = i * 8f
            val y = if (i % 2 == 0) 20f else 21f
            PathShapeNode(x, y, x, y, x, y, isMoveTo = (i == 0))
        }
        val noisyPath = DesignLayer(
            id = "noisy-path",
            name = "Pencil",
            type = LayerType.PATH,
            x = 50f,
            y = 50f,
            width = 240f,
            height = 40f,
            pathNodes = noisyNodes,
            pathClosed = false
        )
        vm.handleIntent(EditorIntent.AddLayer(LayerType.PATH, noisyPath))
        vm.handleIntent(EditorIntent.SelectLayer("noisy-path"))
        vm.handleIntent(EditorIntent.SimplifySelectedPath(tolerance = 5f))

        val simplified = vm.state.value.layers.find { it.id == "noisy-path" }!!
        assertTrue("Expected fewer nodes after simplify, got ${simplified.pathNodes.size}", simplified.pathNodes.size < noisyNodes.size)

        // Reverse path direction
        val firstBeforeReverse = simplified.pathNodes.first()
        vm.handleIntent(EditorIntent.ReverseSelectedPath)
        val reversed = vm.state.value.layers.find { it.id == "noisy-path" }!!
        assertEquals(firstBeforeReverse.x, reversed.pathNodes.last().x, 0.01f)
    }

    @Test
    fun copyPasteGraphicStylesAndVisualHistoryTimeTravelWork() {
        vm.createNewProject("Style & History", 800f, 800f)
        val styledSource = DesignLayer(
            id = "src-style",
            name = "Styled Source",
            type = LayerType.RECTANGLE,
            x = 20f,
            y = 20f,
            width = 160f,
            height = 160f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFFF006E.toInt(),
            fillColorEnd = 0xFF3A86FF.toInt(),
            strokeWidth = 8f,
            strokeDashLength = 12f,
            outerStrokeEnabled = true,
            outerStrokeWidth = 6f,
            blendMode = CustomBlendMode.SCREEN,
            creativeFilterType = CreativeFilterType.SEPIA
        )
        val targetText = DesignLayer(
            id = "dst-text",
            name = "Headline",
            type = LayerType.TEXT,
            text = "KEEP ME",
            x = 300f,
            y = 300f,
            width = 260f,
            height = 90f,
            fillColor = 0xFF000000.toInt()
        )
        vm.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, styledSource))
        vm.handleIntent(EditorIntent.AddLayer(LayerType.TEXT, targetText))

        // Copy style from styledSource -> Paste onto targetText
        vm.handleIntent(EditorIntent.SelectLayer("src-style"))
        vm.handleIntent(EditorIntent.CopyLayerStyle)
        assertNotNull(vm.state.value.copiedStyle)

        vm.handleIntent(EditorIntent.SelectLayer("dst-text"))
        vm.handleIntent(EditorIntent.PasteLayerStyle)

        val updatedText = vm.state.value.layers.find { it.id == "dst-text" }!!
        assertEquals("KEEP ME", updatedText.text)
        assertEquals(300f, updatedText.x, 0.01f)
        assertEquals(FillType.LINEAR_GRADIENT, updatedText.fillType)
        assertEquals(8f, updatedText.strokeWidth, 0.01f)
        assertEquals(12f, updatedText.strokeDashLength, 0.01f)
        assertTrue(updatedText.outerStrokeEnabled)
        assertEquals(CustomBlendMode.SCREEN, updatedText.blendMode)
        assertEquals(CreativeFilterType.SEPIA, updatedText.creativeFilterType)

        // Visual History Timeline: should have multiple labeled steps & allow direct jumping back/forward
        val timelineBeforeJump = vm.state.value.historyEntries
        assertTrue("Expected at least 4 history entries, got ${timelineBeforeJump.size}", timelineBeforeJump.size >= 4)
        val latestIdx = vm.state.value.historyIndex
        assertEquals(timelineBeforeJump.lastIndex, latestIdx)

        // Jump all the way back to step 0 ("New Canvas" with 1 initial rectangle)
        vm.handleIntent(EditorIntent.JumpToHistoryStep(0))
        assertEquals(0, vm.state.value.historyIndex)
        assertEquals(1, vm.state.value.layers.size)
        assertTrue(vm.state.value.canRedo)

        // Jump forward back to latest step
        vm.handleIntent(EditorIntent.JumpToHistoryStep(latestIdx))
        assertEquals(latestIdx, vm.state.value.historyIndex)
        assertEquals(3, vm.state.value.layers.size)
        assertEquals(FillType.LINEAR_GRADIENT, vm.state.value.layers.find { it.id == "dst-text" }!!.fillType)
    }

    @Test
    fun svgExportEmitsMultiStopGradientsProStrokesAndOuterOutline() {
        val layer = DesignLayer(
            id = "svg-pro",
            name = "Pro Shape",
            type = LayerType.RECTANGLE,
            x = 10f,
            y = 20f,
            width = 200f,
            height = 100f,
            fillType = FillType.LINEAR_GRADIENT,
            gradientStops = listOf(
                GradientStop(0f, 0xFFFF0000.toInt()),
                GradientStop(0.5f, 0xFF00FF00.toInt()),
                GradientStop(1f, 0xFF0000FF.toInt())
            ),
            strokeWidth = 5f,
            strokeColor = 0xFF000000.toInt(),
            strokeCap = StrokeCapStyle.SQUARE,
            strokeJoin = StrokeJoinStyle.BEVEL,
            strokeDashLength = 12f,
            strokeDashGap = 6f,
            strokeDashOffset = 3f,
            outerStrokeEnabled = true,
            outerStrokeColor = 0xFFFFFFFF.toInt(),
            outerStrokeWidth = 8f
        )

        val svg = generateSVGString(
            context = app,
            layers = listOf(layer),
            w = 400f,
            h = 400f,
            bgColor = Color.WHITE,
            transparentBg = false
        )
        assertTrue(svg.contains("offset=\"50.0%\""))
        assertTrue(svg.contains("stroke-dasharray=\"12.0,6.0\""))
        assertTrue(svg.contains("stroke-dashoffset=\"3.0\""))
        assertTrue(svg.contains("stroke-linecap=\"square\""))
        assertTrue(svg.contains("stroke-linejoin=\"bevel\""))
        assertTrue(svg.contains("stroke=\"#FFFFFF\"")) // Double outer outline underlay
    }

    @Test
    fun visualHistorySheetRendersAndJumpsToStep() {
        var jumpedTo = -1
        val historyEntries = listOf(
            HistoryEntry(0, "New Canvas", 0L, emptyList()),
            HistoryEntry(1, "Add Star", 1L, listOf(DesignLayer(id = "s1", name = "Star", type = LayerType.STAR))),
            HistoryEntry(2, "Paste Style", 2L, listOf(DesignLayer(id = "s1", name = "Star", type = LayerType.STAR)))
        )

        composeRule.setContent {
            MaterialTheme {
                VisualHistorySheet(
                    entries = historyEntries,
                    activeIndex = 2,
                    onJumpToStep = { jumpedTo = it },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("visual_history_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("history_step_1").performClick()
        assertEquals(1, jumpedTo)
    }

    @Test
    fun repeatGeneratorDialogRendersAndGeneratesGrid() {
        var generatedConfig: RepeatConfig? = null
        composeRule.setContent {
            MaterialTheme {
                RepeatGeneratorDialog(
                    sourceLayerName = "Badge",
                    onGenerate = { generatedConfig = it },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("repeat_generator_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("repeat_mode_grid").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("repeat_generate_button").performClick()
        composeRule.waitForIdle()
        assertEquals(RepeatMode.GRID, generatedConfig?.mode)
    }

    @Test
    fun floatingMaskBrushBarRendersAndTogglesRestoreMode() {
        var maskRestoreClicked = false
        composeRule.setContent {
            MaterialTheme {
                FloatingMaskBrushBar(
                    selectedLayer = DesignLayer(id = "m1", name = "Layer", type = LayerType.RECTANGLE),
                    brushSize = 24f,
                    brushHardness = 0.6f,
                    restoreMode = false,
                    onIntent = {
                        if (it is EditorIntent.SetMaskBrushRestoreMode && it.restore) {
                            maskRestoreClicked = true
                        }
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_mask_brush_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("mask_mode_reveal").performClick()
        assertTrue(maskRestoreClicked)
    }
}
