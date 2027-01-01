package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.ArtboardMotionTimeline
import com.example.data.model.CustomBlendMode
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.IntertwineInputMode
import com.example.data.model.LayerType
import com.example.data.model.MotionEasing
import com.example.data.model.MotionProperty
import com.example.data.model.MotionTimelineEngine
import com.example.data.model.PerspectiveGridMode
import com.example.data.model.StudioBrandKit
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.BrandKitManagerDialog
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.LayerAlignment
import com.example.ui.editor.LayerArrange
import com.example.ui.editor.LayeredPsdCodec
import com.example.ui.editor.MotionTimelineDrawer
import com.example.ui.editor.OfflineGifEncoder
import com.example.ui.editor.PrePressPreflightEngine
import com.example.ui.editor.ProjectBrowserPanel
import com.example.ui.editor.PvectArchive
import com.example.ui.editor.ToolType
import com.example.ui.editor.decodePvectArchive
import com.example.ui.editor.encodePvectArchive
import com.example.ui.editor.generateSVGString
import com.example.ui.editor.parseSvgToLayers
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ManualFeatureSweepTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: PixelVectDatabase
    private lateinit var repository: PixelVectRepository
    private lateinit var viewModel: EditorViewModel
    private lateinit var engine: VectorDrawingEngine

    @Before
    fun setUp() {
        ShadowLog.clear()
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
        val errorLogs = ShadowLog.getLogs().filter {
            it.type >= Log.WARN &&
                !it.tag.contains("Robolectric", ignoreCase = true) &&
                !it.tag.contains("Shadow", ignoreCase = true) &&
                !it.tag.contains("Hwui", ignoreCase = true) &&
                !it.tag.contains("RenderThread", ignoreCase = true)
        }
        if (errorLogs.isNotEmpty()) {
            println("=== CAPTURED WARN/ERROR LOGS (${errorLogs.size}) ===")
            errorLogs.forEach { entry ->
                val level = if (entry.type >= Log.ERROR) "E" else "W"
                println("$level/${entry.tag}: ${entry.msg} ${entry.throwable?.let { "(${it::class.simpleName}: ${it.message})" } ?: ""}")
            }
        }
        viewModel.viewModelScope.cancel()
        db.close()
    }

    @Test
    fun sweep01_projectLifecycle_createRenameDuplicateDelete() = runBlocking {
        viewModel.createNewProject("Sweep Project", 800f, 600f)
        ShadowLooper.idleMainLooper()
        val id1 = viewModel.state.value.projectId
        assertTrue("Project ID should be assigned", id1.isNotBlank())
        assertEquals("Sweep Project", viewModel.state.value.projectName)
        assertFalse("Editor should open after creating project", viewModel.state.value.showProjectList)

        // Add a motion timeline keyframe to verify persistence, duplicate copy, and cleanup on delete
        val layer = viewModel.state.value.layers.first()
        val timeline = MotionTimelineEngine.upsertKeyframe(
            timeline = ArtboardMotionTimeline(durationMs = 1500, fps = 15, loop = false),
            layer = layer,
            property = MotionProperty.POS_X,
            timeMs = 0,
            easing = MotionEasing.EASE_IN_OUT
        )
        viewModel.handleIntent(EditorIntent.UpdateMotionTimeline(timeline))
        viewModel.saveProject()
        ShadowLooper.idleMainLooper()

        // Rename project
        viewModel.renameProject(id1, "Sweep Renamed")
        ShadowLooper.idleMainLooper()
        assertEquals("Sweep Renamed", viewModel.state.value.projectName)

        // Creating a brand-new project must reset motion timeline (no cross-project leak!)
        viewModel.createNewProject("Second Blank", 500f, 500f)
        ShadowLooper.idleMainLooper()
        val id2 = viewModel.state.value.projectId
        assertFalse("New project must not inherit previous project keyframes", viewModel.state.value.motionTimeline.hasKeyframes)

        // Re-loading Project 1 must restore its persisted motion timeline
        viewModel.loadProject(id1)
        ShadowLooper.idleMainLooper()
        assertTrue("Reloaded project must restore saved motion timeline", viewModel.state.value.motionTimeline.hasKeyframes)
        assertEquals(1500, viewModel.state.value.motionTimeline.durationMs)
        assertFalse(viewModel.state.value.motionTimeline.loop)

        // Duplicate project copies motion timeline metadata
        viewModel.duplicateProject(id1)
        ShadowLooper.idleMainLooper()

        // Delete removes preferences cleanly
        val prefs = app.getSharedPreferences("pixelvect_prefs", Context.MODE_PRIVATE)
        assertNotNull(prefs.getString("motion_timeline_$id1", null))
        viewModel.deleteProject(id1)
        viewModel.deleteProject(id2)
        ShadowLooper.idleMainLooper()
        assertTrue("motion_timeline pref must be removed on delete", prefs.getString("motion_timeline_$id1", null) == null)
    }

    @Test
    fun sweep02_drawAllShapesTextPathAndAdjustment_renderWithoutCrash() {
        viewModel.createNewProject("Draw All Shapes", 600f, 600f)
        val typesToAdd = listOf(
            LayerType.RECTANGLE,
            LayerType.CIRCLE,
            LayerType.TRIANGLE,
            LayerType.POLYGON,
            LayerType.STAR,
            LayerType.COG,
            LayerType.CLOUD,
            LayerType.DONUT,
            LayerType.ISOMETRIC_CUBE,
            LayerType.TEXT
        )
        val initialCount = viewModel.state.value.layers.size
        typesToAdd.forEach { t ->
            viewModel.handleIntent(EditorIntent.AddLayer(t))
        }
        viewModel.handleIntent(EditorIntent.AddAdjustmentLayer)
        assertEquals(initialCount + typesToAdd.size + 1, viewModel.state.value.layers.size)

        // Render every single layer type onto a real native-backed Bitmap via VectorDrawingEngine
        val bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            engine.drawArtboardBackground(
                canvas = canvas,
                width = 600f,
                height = 600f,
                bgType = ArtboardBackgroundType.GRADIENT,
                color = Color.WHITE,
                colorEnd = Color.LTGRAY,
                gradientAngle = 45f,
                imageUri = null,
                drawCheckerboard = false
            )
            canvas.scale(0.5f, 0.5f)
            engine.render(canvas, viewModel.state.value.layers, viewModel.state.value.selectedIds, 0.5f, ToolType.SELECT)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun sweep03_editTransformStyleGroupBooleanAndUndoRedo() {
        viewModel.createNewProject("Edit Ops", 800f, 600f)
        val rect1 = viewModel.state.value.layers.first()
        viewModel.handleIntent(EditorIntent.SelectLayer(rect1.id))

        // Edit color, fill type, blend mode, opacity, and position
        viewModel.handleIntent(EditorIntent.UpdateColor(Color.MAGENTA))
        assertEquals(Color.MAGENTA, viewModel.state.value.layers.first().fillColor)

        val edited = viewModel.state.value.layers.first().copy(
            x = 120f,
            y = 90f,
            rotation = 22f,
            opacity = 0.8f,
            blendMode = CustomBlendMode.MULTIPLY,
            fillType = FillType.LINEAR_GRADIENT,
            fillColorEnd = Color.CYAN,
            is3DEnabled = true
        )
        viewModel.handleIntent(EditorIntent.UpdateLayer(edited, saveUndo = true))
        viewModel.handleIntent(EditorIntent.NudgeSelected(10f, -5f))
        assertEquals(130f, viewModel.state.value.layers.first().x, 0.1f)
        assertEquals(85f, viewModel.state.value.layers.first().y, 0.1f)

        // Flip, align, relative position/size
        viewModel.handleIntent(EditorIntent.FlipSelected(horizontal = true))
        viewModel.handleIntent(EditorIntent.AlignSelected(LayerAlignment.CENTER_H))
        viewModel.handleIntent(EditorIntent.ApplyRelativeSize(widthPercent = 50f))

        // Duplicate, copy, cut, paste
        viewModel.handleIntent(EditorIntent.DuplicateSelected)
        assertEquals(2, viewModel.state.value.layers.size)
        val second = viewModel.state.value.layers.last()
        viewModel.handleIntent(EditorIntent.CopySelected)
        viewModel.handleIntent(EditorIntent.PasteSelected)
        assertEquals(3, viewModel.state.value.layers.size)
        viewModel.handleIntent(EditorIntent.CutSelected)
        assertEquals(2, viewModel.state.value.layers.size)
        viewModel.handleIntent(EditorIntent.PasteSelected)
        assertEquals(3, viewModel.state.value.layers.size)

        // Arrange / reorder / rename / clipping mask
        viewModel.handleIntent(EditorIntent.RenameLayer(second.id, "Hero Layer ★"))
        assertEquals("Hero Layer ★", viewModel.state.value.layers.find { it.id == second.id }?.name)
        viewModel.handleIntent(EditorIntent.MoveLayerStep(second.id, moveUp = false))
        viewModel.handleIntent(EditorIntent.ArrangeLayer(LayerArrange.FRONT))
        viewModel.handleIntent(EditorIntent.ToggleClippingMask(second.id))

        // Select two and Group -> Ungroup
        viewModel.handleIntent(EditorIntent.ClearSelection)
        val l0 = viewModel.state.value.layers[0]
        val l1 = viewModel.state.value.layers[1]
        viewModel.handleIntent(EditorIntent.SelectLayer(l0.id))
        viewModel.handleIntent(EditorIntent.SelectLayer(l1.id, toggle = true))
        viewModel.handleIntent(EditorIntent.GroupSelected)
        assertTrue("Group layer should exist after GroupSelected", viewModel.state.value.layers.any { it.isGroup })
        viewModel.handleIntent(EditorIntent.UngroupSelected)
        assertFalse("Group layer should be gone after UngroupSelected", viewModel.state.value.layers.any { it.isGroup })

        // Undo & Redo
        assertTrue(viewModel.state.value.canUndo)
        val beforeUndoCount = viewModel.state.value.layers.size
        viewModel.handleIntent(EditorIntent.Undo)
        assertTrue(viewModel.state.value.canRedo)
        viewModel.handleIntent(EditorIntent.Redo)
        assertEquals(beforeUndoCount, viewModel.state.value.layers.size)

        // Delete single and selected
        val delId = viewModel.state.value.layers.last().id
        viewModel.handleIntent(EditorIntent.DeleteLayer(delId))
        assertFalse(viewModel.state.value.layers.any { it.id == delId })
        val remId = viewModel.state.value.layers.first().id
        viewModel.handleIntent(EditorIntent.SelectLayer(remId))
        viewModel.handleIntent(EditorIntent.DeleteSelected)
        assertFalse(viewModel.state.value.layers.any { it.id == remId })
    }

    @Test
    fun sweep04_vectorPathsBooleansGuidesSwatchesSymbolsAndArtboards() {
        viewModel.createNewProject("Vector & Artboards", 800f, 600f)
        val a = viewModel.state.value.layers.first()
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.CIRCLE))
        val b = viewModel.state.value.layers.last().copy(x = a.x + 60f, y = a.y + 40f, width = 200f, height = 200f)
        viewModel.handleIntent(EditorIntent.UpdateLayer(b, saveUndo = true))

        // Boolean UNION
        viewModel.handleIntent(EditorIntent.SelectLayer(a.id))
        viewModel.handleIntent(EditorIntent.SelectLayer(b.id, toggle = true))
        viewModel.handleIntent(EditorIntent.BooleanOpSelected("UNION"))
        assertTrue("Boolean union should succeed with >= 1 layer", viewModel.state.value.layers.isNotEmpty())

        // Convert to path -> simplify -> smooth -> reverse -> toggle closed -> offset -> outline stroke
        val target = viewModel.state.value.layers.first()
        viewModel.handleIntent(EditorIntent.SelectLayer(target.id))
        viewModel.handleIntent(EditorIntent.ConvertSelectedToPath)
        viewModel.handleIntent(EditorIntent.SimplifySelectedPath(2f))
        viewModel.handleIntent(EditorIntent.SmoothSelectedPath)
        viewModel.handleIntent(EditorIntent.ReverseSelectedPath)
        viewModel.handleIntent(EditorIntent.TogglePathClosed)
        viewModel.handleIntent(EditorIntent.ApplyOffsetPath(offsetPx = 8f, keepOriginal = true))
        viewModel.handleIntent(EditorIntent.OutlineSelectedStroke)

        // Guides, grids, wireframe, rulers
        viewModel.handleIntent(EditorIntent.ToggleGrid)
        viewModel.handleIntent(EditorIntent.SetGridSize(32f))
        viewModel.handleIntent(EditorIntent.SetGridStyle("DOTS"))
        viewModel.handleIntent(EditorIntent.ToggleSnap)
        viewModel.handleIntent(EditorIntent.ToggleMagnetSnap)
        viewModel.handleIntent(EditorIntent.ToggleWireframeMode)
        viewModel.handleIntent(EditorIntent.ToggleRulers)
        viewModel.handleIntent(EditorIntent.AddGuide(isHorizontal = true, position = 100f))
        viewModel.handleIntent(EditorIntent.UpdateGuide(isHorizontal = true, index = 0, position = 150f))
        assertEquals(150f, viewModel.state.value.horizontalGuides.first(), 0.1f)
        viewModel.handleIntent(EditorIntent.RemoveGuide(isHorizontal = true, index = 0))
        viewModel.handleIntent(EditorIntent.ClearGuides)

        // Global swatch & Symbol
        viewModel.handleIntent(EditorIntent.UpsertGlobalSwatch(null, "Brand Blue", Color.BLUE))
        val swId = viewModel.state.value.globalSwatches.first().id
        viewModel.handleIntent(EditorIntent.BindSelectedToGlobalSwatch(swId, isFill = true))
        viewModel.handleIntent(EditorIntent.CreateSymbolFromSelection("Badge"))
        val symId = viewModel.state.value.symbols.first().id
        viewModel.handleIntent(EditorIntent.PlaceSymbolInstance(symId))
        viewModel.handleIntent(EditorIntent.BreakSymbolLink)
        viewModel.handleIntent(EditorIntent.DeleteSymbol(symId))
        viewModel.handleIntent(EditorIntent.DeleteGlobalSwatch(swId))

        // Multi-Artboard add, duplicate, switch, delete (and guard against deleting last)
        assertEquals(1, viewModel.state.value.artboards.size)
        viewModel.handleIntent(EditorIntent.AddArtboard)
        assertEquals(2, viewModel.state.value.artboards.size)
        viewModel.handleIntent(EditorIntent.DuplicateArtboard(0))
        assertEquals(3, viewModel.state.value.artboards.size)
        viewModel.handleIntent(EditorIntent.SwitchArtboard(1))
        assertEquals(1, viewModel.state.value.activeArtboardIndex)
        viewModel.handleIntent(EditorIntent.UpdateArtboardPage(1, "Slide 2", 1080f, 1080f))
        viewModel.handleIntent(EditorIntent.DeleteArtboard(2))
        viewModel.handleIntent(EditorIntent.DeleteArtboard(1))
        assertEquals(1, viewModel.state.value.artboards.size)
        viewModel.handleIntent(EditorIntent.DeleteArtboard(0))
        assertEquals("Cannot delete the final remaining artboard", 1, viewModel.state.value.artboards.size)
    }

    @Test
    fun sweep05_exports_psdBlendUnicode_svgRoundtrip_pvect_gif_cmyk() {
        val layers = listOf(
            DesignLayer(
                id = "bg_card",
                name = "Card • Accent",
                type = LayerType.RECTANGLE,
                x = 12f,
                y = 12f,
                width = 40f,
                height = 40f,
                fillColor = Color.rgb(10, 20, 220),
                blendMode = CustomBlendMode.MULTIPLY
            ),
            DesignLayer(
                id = "title_1",
                name = "Café Title",
                type = LayerType.TEXT,
                x = 14f,
                y = 24f,
                text = "HELLO",
                fillColor = Color.BLACK
            )
        )

        // 1. PSD export with Multiply blend mode, Unicode luni names, and tight cropping
        val comp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val psdBytes = try {
            LayeredPsdCodec.encodeLayeredPsd(
                context = app,
                artboardWidth = 64f,
                artboardHeight = 64f,
                outputWidth = 64,
                outputHeight = 64,
                layers = layers,
                compositeBitmap = comp
            )
        } finally {
            comp.recycle()
        }
        assertTrue(LayeredPsdCodec.isValidPsdHeader(psdBytes))
        val psdLatin = String(psdBytes, Charsets.ISO_8859_1)
        assertTrue("PSD must contain Multiply blend key", psdLatin.contains("8BIMmul "))
        assertTrue("PSD must contain Unicode luni block", psdLatin.contains("8BIMluni"))

        // 2. CMYK soft-proof & TAC preflight (without dead double-pow)
        val src = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(2, 2, 2)) }
        val (proofBmp, report) = PrePressPreflightEngine.analyzeAndSoftProof(
            source = src,
            layers = layers,
            targetDpi = 300,
            tacLimitPercent = 300f,
            applySoftProof = true,
            highlightOverTac = true
        )
        src.recycle()
        proofBmp.recycle()
        assertTrue("Rich black should exceed 300% TAC", report.maxTacPercent > 300f)

        // 3. SVG export + re-import roundtrip
        val svg = generateSVGString(app, layers, 64f, 64f, Color.WHITE, transparentBg = false)
        assertTrue(svg.contains("<svg"))
        val reparsed = parseSvgToLayers(svg)
        assertTrue("Re-imported SVG should produce layers", reparsed.layers.isNotEmpty())

        // 4. .pvect v3 archive roundtrip
        val archive = PvectArchive(
            formatVersion = 3,
            projectName = "Sweep Archive",
            artboardWidth = 64f,
            artboardHeight = 64f,
            artboardColor = Color.WHITE,
            layers = layers
        )
        val decoded = decodePvectArchive(encodePvectArchive(archive))
        assertNotNull(decoded)
        assertEquals("Sweep Archive", decoded!!.projectName)
        assertEquals(2, decoded.layers.size)

        // 5. GIF multi-frame encode
        val f1 = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val f2 = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val gifBytes = try {
            OfflineGifEncoder.encodeWithFrameDelays(listOf(f1, f2), listOf(100, 100), loopForever = true, crossFadeSteps = 0)
        } finally {
            f1.recycle()
            f2.recycle()
        }
        assertTrue("GIF header should be GIF89a", String(gifBytes, 0, 6, Charsets.US_ASCII) == "GIF89a")

        // 6. Brand Kits extract/save/delete
        val kit = StudioBrandKit.extractFromProject("Sweep", layers)
        viewModel.handleIntent(EditorIntent.SaveBrandKit(kit))
        assertTrue(viewModel.state.value.brandKits.any { it.id == kit.id })
        viewModel.handleIntent(EditorIntent.DeleteBrandKit(kit.id))
        assertFalse(viewModel.state.value.brandKits.any { it.id == kit.id })
    }

    @Test
    fun sweep06_composeUi_editorControlsDrawersAndDialogs() {
        viewModel.createNewProject("UI Sweep", 600f, 600f)
        composeRule.setContent {
            MyApplicationTheme {
                EditorScreen(
                    viewModel = viewModel,
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Toggle Layers drawer or open Export if present
        if (composeRule.onAllNodesWithTag("editor_export_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("editor_export_button").performClick()
            composeRule.waitForIdle()
            if (composeRule.onAllNodesWithTag("export_format_psd").fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithTag("export_format_psd").performClick()
                composeRule.waitForIdle()
            }
            if (composeRule.onAllNodesWithTag("export_cancel_button").fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithTag("export_cancel_button").performClick()
                composeRule.waitForIdle()
            }
        }

        // Open Project Browser UI smoke check via ViewModel toggle
        viewModel.handleIntent(EditorIntent.SetTool(ToolType.PEN))
        composeRule.waitForIdle()
        assertTrue("Tool hint done button should appear in PEN mode",
            composeRule.onAllNodesWithTag("tool_hint_done_button").fetchSemanticsNodes().isNotEmpty()
        )
        composeRule.onNodeWithTag("tool_hint_done_button").performClick()
        composeRule.waitForIdle()
        assertEquals(ToolType.SELECT, viewModel.state.value.activeTool)

        // Verify Done/Exit exits before/after split wipe
        viewModel.handleIntent(EditorIntent.ToggleBeforeAfterSplit)
        composeRule.waitForIdle()
        assertTrue(viewModel.state.value.beforeAfterSplitEnabled)
        composeRule.onNodeWithTag("tool_hint_done_button").performClick()
        composeRule.waitForIdle()
        assertFalse(viewModel.state.value.beforeAfterSplitEnabled)

        // Verify Done/Exit exits perspective grid mode
        viewModel.handleIntent(EditorIntent.SetPerspectiveGridMode(PerspectiveGridMode.ISOMETRIC_30))
        composeRule.waitForIdle()
        assertEquals(PerspectiveGridMode.ISOMETRIC_30, viewModel.state.value.perspectiveGridMode)
        composeRule.onNodeWithTag("tool_hint_done_button").performClick()
        composeRule.waitForIdle()
        assertEquals(PerspectiveGridMode.NONE, viewModel.state.value.perspectiveGridMode)

        // Verify Done/Exit exits intertwine mode via the unified bottom focus commit bar when a layer is selected
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE))
        viewModel.handleIntent(EditorIntent.SetIntertwineInputMode(IntertwineInputMode.TAP_ZONE))
        composeRule.waitForIdle()
        assertEquals(IntertwineInputMode.TAP_ZONE, viewModel.state.value.intertwineInputMode)
        composeRule.onNodeWithTag("focus_bar_done").performClick()
        composeRule.waitForIdle()
        assertEquals(IntertwineInputMode.OFF, viewModel.state.value.intertwineInputMode)
    }

    @Test
    fun sweep08_composeUi_motionTimelineAndBrandKit() {
        val sampleLayer = DesignLayer(
            id = "motion_rect",
            name = "Motion Rect",
            type = LayerType.RECTANGLE,
            x = 40f,
            y = 40f,
            width = 120f,
            height = 120f,
            fillColor = Color.MAGENTA
        )
        var timeline = ArtboardMotionTimeline()
        var closed = false
        var playhead = 0
        var kits = emptyList<StudioBrandKit>()
        var kitDialogClosed = false

        composeRule.setContent {
            var uiTimeline by remember { mutableStateOf(timeline) }
            var uiKits by remember { mutableStateOf(kits) }
            var uiMotionClosed by remember { mutableStateOf(false) }
            var uiKitDialogClosed by remember { mutableStateOf(false) }
            MyApplicationTheme {
                if (!uiMotionClosed) {
                    MotionTimelineDrawer(
                        timeline = uiTimeline,
                        playheadMs = playhead,
                        isPlaying = false,
                        selectedLayer = sampleLayer,
                        onPlayheadChange = { playhead = it },
                        onTogglePlaying = {},
                        onUpdateTimeline = {
                            uiTimeline = it
                            timeline = it
                        },
                        onExportMotionGif = {},
                        onClose = {
                            uiMotionClosed = true
                            closed = true
                        }
                    )
                }
                if (!uiKitDialogClosed) {
                    BrandKitManagerDialog(
                        kits = uiKits,
                        projectName = "Sweep Brand",
                        layers = listOf(sampleLayer),
                        onSaveKit = {
                            uiKits = uiKits + it
                            kits = uiKits
                        },
                        onDeleteKit = { id ->
                            uiKits = uiKits.filterNot { it.id == id }
                            kits = uiKits
                        },
                        onApplySwatchColor = {},
                        onDismiss = {
                            uiKitDialogClosed = true
                            kitDialogClosed = true
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brand_kit_extract_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(1, kits.size)
        val createdKitId = kits.first().id
        composeRule.onNodeWithTag("brand_kit_delete_$createdKitId").performClick()
        composeRule.waitForIdle()
        assertTrue(kits.isEmpty())
        composeRule.onNodeWithTag("brand_kit_close_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(kitDialogClosed)

        composeRule.onNodeWithTag("motion_add_keyframe_btn").performClick()
        composeRule.waitForIdle()
        assertTrue("Expected keyframe to be added", timeline.hasKeyframes)
        composeRule.onNodeWithTag("motion_clear_btn").performClick()
        composeRule.waitForIdle()
        assertFalse("Expected keyframe track to be cleared", timeline.hasKeyframes)
        composeRule.onNodeWithTag("motion_close_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(closed)
    }

    @Test
    fun sweep07_composeUi_projectBrowserRender() {
        composeRule.setContent {
            MyApplicationTheme {
                ProjectBrowserPanel(
                    projects = emptyList(),
                    onCreateProject = { _, _, _ -> },
                    onCreateProjectWithLayers = { _, _, _, _ -> },
                    onSelectProject = {},
                    onDeleteProject = {},
                    onRenameProject = { _, _ -> },
                    onDuplicateProject = {},
                    onOpenSettings = {},
                    onSelectTemplate = {},
                    onImportFile = {},
                    onBackupProject = {},
                    recoverySnapshot = null,
                    onRestoreRecovery = {},
                    onDismissRecovery = {},
                    onBulkDeleteProjects = {},
                    onBulkDuplicateProjects = {},
                    onBulkMoveProjectsToFolder = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("hero_new_canvas_button").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithTag("browser_settings_button").fetchSemanticsNodes().isNotEmpty())
        shadowOf(app.mainLooper).idle()
    }
}
