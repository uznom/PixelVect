package com.example

import android.app.Application
import android.content.Context
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.DesignLayer
import com.example.data.model.EraserStroke
import com.example.data.model.LayerType
import com.example.data.model.PathShapeNode
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.LayerScaleEngine
import com.example.ui.editor.CategorizedStudioToolbar
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.ToolCategory
import com.example.ui.editor.ToolType
import com.example.ui.editor.toolCategoryFor
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayerScaleAndCategorizedToolbarTest {

    @get:Rule
    val composeTestRule = createComposeRule()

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
    fun fourCornerZoom_scalesPathLayerNodesAndStrokeProportionallyAcrossAllCorners() {
        val pathLayer = DesignLayer(
            id = "path-1",
            name = "Vector Star",
            type = LayerType.PATH,
            x = 100f,
            y = 120f,
            width = 200f,
            height = 100f,
            strokeColor = Color.BLACK,
            strokeWidth = 8f,
            aspectLocked = true,
            pathNodes = listOf(
                PathShapeNode(x = 0f, y = 50f, cp1x = 0f, cp1y = 20f, cp2x = 40f, cp2y = 50f, isMoveTo = true),
                PathShapeNode(x = 200f, y = 50f, cp1x = 160f, cp1y = 50f, cp2x = 200f, cp2y = 80f)
            )
        )

        // Test all 4 corner handles (0=TL, 2=TR, 4=BR, 6=BL) dragging outward by +50%
        val cornerCases = listOf(
            Triple(4, 100f, 50f),   // BR outward -> TL pinned at (100, 120)
            Triple(0, -100f, -50f), // TL outward -> BR pinned at (300, 220)
            Triple(2, 100f, -50f),  // TR outward -> BL pinned at (100, 220)
            Triple(6, -100f, 50f)   // BL outward -> TR pinned at (300, 120)
        )

        for ((handleIndex, dx, dy) in cornerCases) {
            val snapshot = LayerScaleEngine.captureSnapshot(pathLayer, listOf(pathLayer), handleIndex)
            val scaled = LayerScaleEngine.computeScaledLayers(snapshot, dx, dy).single()

            // Exact 1.5x proportional zoom when aspectLocked = true
            assertEquals("Width for corner $handleIndex", 300f, scaled.width, 0.5f)
            assertEquals("Height for corner $handleIndex", 150f, scaled.height, 0.5f)
            assertEquals("Aspect ratio preserved for corner $handleIndex", 2.0f, scaled.width / scaled.height, 0.01f)

            // Every PathShapeNode anchor & control handle scaled 1.5x
            assertEquals(75f, scaled.pathNodes[0].y, 0.5f)
            assertEquals(30f, scaled.pathNodes[0].cp1y, 0.5f)
            assertEquals(60f, scaled.pathNodes[0].cp2x, 0.5f)
            assertEquals(300f, scaled.pathNodes[1].x, 0.5f)
            assertEquals(240f, scaled.pathNodes[1].cp1x, 0.5f)
            assertEquals(120f, scaled.pathNodes[1].cp2y, 0.5f)

            // Stroke width scaled proportionally
            assertEquals(12f, scaled.strokeWidth, 0.2f)

            // Opposite corner stayed pinned in artboard space
            val (anchorAfterX, anchorAfterY) = LayerScaleEngine.normalizedPointToArtboard(
                scaled, snapshot.anchorU, snapshot.anchorV
            )
            assertEquals("Anchor X pinned for corner $handleIndex", snapshot.anchorArtboardX, anchorAfterX, 0.5f)
            assertEquals("Anchor Y pinned for corner $handleIndex", snapshot.anchorArtboardY, anchorAfterY, 0.5f)
        }

        // When aspectLocked = false, dragging a corner scales W and H independently
        val unlockedPath = pathLayer.copy(aspectLocked = false)
        val unlockedSnap = LayerScaleEngine.captureSnapshot(unlockedPath, listOf(unlockedPath), handleIndex = 4)
        val freeScaled = LayerScaleEngine.computeScaledLayers(unlockedSnap, dxCanvas = 100f, dyCanvas = 10f).single()
        assertEquals(300f, freeScaled.width, 0.5f)
        assertEquals(110f, freeScaled.height, 0.5f)
    }

    @Test
    fun fourCornerZoom_recursivelyScalesGroupAndNestedChildrenAndRevertsInOneUndo() {
        val group = DesignLayer(
            id = "grp-1",
            name = "Badge Group",
            type = LayerType.GROUP,
            isGroup = true,
            childIds = listOf("child-path", "child-text", "sub-grp"),
            x = 50f,
            y = 60f,
            width = 200f,
            height = 200f
        )
        val childPath = DesignLayer(
            id = "child-path",
            name = "Icon Path",
            type = LayerType.PATH,
            groupId = "grp-1",
            x = 20f,
            y = 30f,
            width = 80f,
            height = 60f,
            pathNodes = listOf(
                PathShapeNode(0f, 0f, 0f, 0f, 20f, 10f, isMoveTo = true),
                PathShapeNode(80f, 60f, 60f, 50f, 80f, 60f)
            )
        )
        val childText = DesignLayer(
            id = "child-text",
            name = "Label",
            type = LayerType.TEXT,
            groupId = "grp-1",
            x = 10f,
            y = 120f,
            width = 180f,
            height = 40f,
            text = "PRO",
            textSize = 32f
        )
        val subGroup = DesignLayer(
            id = "sub-grp",
            name = "Nested SubGroup",
            type = LayerType.GROUP,
            isGroup = true,
            groupId = "grp-1",
            childIds = listOf("grandchild-rect"),
            x = 100f,
            y = 20f,
            width = 80f,
            height = 80f
        )
        val grandChildRect = DesignLayer(
            id = "grandchild-rect",
            name = "Pill",
            type = LayerType.RECTANGLE,
            groupId = "sub-grp",
            x = 10f,
            y = 10f,
            width = 60f,
            height = 40f,
            cornerRadius = 12f
        )

        val initialLayers = listOf(group, childPath, childText, subGroup, grandChildRect)
        initialLayers.forEach { layer ->
            viewModel.handleIntent(EditorIntent.AddLayer(layer.type, layer))
        }
        val insertedLayers = viewModel.state.value.layers
        val insertedGroup = insertedLayers.first { it.id == "grp-1" }

        // Zoom group 2x via bottom-right corner handle (4)
        val snapshot = LayerScaleEngine.captureSnapshot(insertedGroup, insertedLayers, handleIndex = 4)
        val scaledBatch = LayerScaleEngine.computeScaledLayers(
            snapshot = snapshot,
            dxCanvas = insertedGroup.width,
            dyCanvas = insertedGroup.height
        )
        assertEquals("Root + 4 descendants should all be in scaled batch", 5, scaledBatch.size)

        viewModel.handleIntent(
            EditorIntent.ApplyScaledLayersBatch(
                updatedLayers = scaledBatch,
                preDragLayers = insertedLayers,
                saveUndo = true
            )
        )

        val after = viewModel.state.value.layers.associateBy { it.id }
        assertEquals(insertedGroup.width * 2f, after.getValue("grp-1").width, 0.5f)
        assertEquals(insertedGroup.height * 2f, after.getValue("grp-1").height, 0.5f)

        val scaledChildPath = after.getValue("child-path")
        assertEquals(childPath.x * 2f, scaledChildPath.x, 0.5f)
        assertEquals(childPath.y * 2f, scaledChildPath.y, 0.5f)
        assertEquals(childPath.width * 2f, scaledChildPath.width, 0.5f)
        assertEquals(160f, scaledChildPath.pathNodes[1].x, 0.5f)
        assertEquals(120f, scaledChildPath.pathNodes[1].y, 0.5f)

        val scaledChildText = after.getValue("child-text")
        assertEquals(64f, scaledChildText.textSize, 0.5f)
        assertEquals(childText.y * 2f, scaledChildText.y, 0.5f)

        val scaledGrandChild = after.getValue("grandchild-rect")
        assertEquals(grandChildRect.width * 2f, scaledGrandChild.width, 0.5f)
        assertEquals(24f, scaledGrandChild.cornerRadius, 0.5f)

        // Single Undo step restores group AND every nested child atomically
        assertTrue(viewModel.state.value.canUndo)
        viewModel.handleIntent(EditorIntent.Undo)

        val reverted = viewModel.state.value.layers.associateBy { it.id }
        assertEquals(insertedGroup.width, reverted.getValue("grp-1").width, 0.5f)
        assertEquals(childPath.width, reverted.getValue("child-path").width, 0.5f)
        assertEquals(80f, reverted.getValue("child-path").pathNodes[1].x, 0.5f)
        assertEquals(32f, reverted.getValue("child-text").textSize, 0.5f)
        assertEquals(12f, reverted.getValue("grandchild-rect").cornerRadius, 0.5f)
    }

    @Test
    fun fourCornerZoom_rotatedLayerPinsOppositeCornerInArtboardSpaceAndScalesMasks() {
        val angleDeg = 45f
        val rad = Math.toRadians(angleDeg.toDouble())
        val layer = DesignLayer(
            id = "rot-img",
            name = "Rotated Photo",
            type = LayerType.IMAGE,
            x = 200f,
            y = 200f,
            width = 160f,
            height = 160f,
            rotation = angleDeg,
            bezierMaskEnabled = true,
            bezierMaskNodes = listOf(
                PathShapeNode(20f, 20f, 20f, 20f, 20f, 20f, isMoveTo = true),
                PathShapeNode(140f, 140f, 140f, 140f, 140f, 140f)
            ),
            eraserPaths = listOf(
                EraserStroke(points = listOf(40f to 80f, 120f to 80f), width = 16f)
            )
        )

        val snapshot = LayerScaleEngine.captureSnapshot(layer, listOf(layer), handleIndex = 4)
        // Drag +80 along local X and +80 along local Y, rotated into artboard space by +45 deg
        val dxArtboard = (80.0 * cos(rad) - 80.0 * sin(rad)).toFloat()
        val dyArtboard = (80.0 * sin(rad) + 80.0 * cos(rad)).toFloat()

        val scaled = LayerScaleEngine.computeScaledLayers(snapshot, dxArtboard, dyArtboard).single()

        // Scaled by 1.5x (160 -> 240)
        assertEquals(240f, scaled.width, 0.5f)
        assertEquals(240f, scaled.height, 0.5f)

        // Rotated top-left anchor stayed pinned in artboard space (< 0.5px drift)
        val (anchorAfterX, anchorAfterY) = LayerScaleEngine.normalizedPointToArtboard(scaled, 0f, 0f)
        assertEquals(snapshot.anchorArtboardX, anchorAfterX, 0.5f)
        assertEquals(snapshot.anchorArtboardY, anchorAfterY, 0.5f)

        // Bezier mask and eraser paths scaled 1.5x
        assertEquals(30f, scaled.bezierMaskNodes[0].x, 0.5f)
        assertEquals(210f, scaled.bezierMaskNodes[1].x, 0.5f)
        assertEquals(60f, scaled.eraserPaths[0].points[0].first, 0.5f)
        assertEquals(180f, scaled.eraserPaths[0].points[1].first, 0.5f)
        assertEquals(24f, scaled.eraserPaths[0].width, 0.5f)
    }

    @Test
    fun categorizedToolbar_displaysFiveCategoriesAndInsertMediaAndOpensFlyoutTrays() {
        // Verify complete category mapping coverage
        assertEquals(ToolCategory.SELECT, toolCategoryFor(ToolType.SELECT))
        assertEquals(ToolCategory.SELECT, toolCategoryFor(ToolType.EYEDROPPER))
        assertEquals(ToolCategory.SELECT, toolCategoryFor(ToolType.PEN, marqueeSelectMode = true))
        assertEquals(ToolCategory.DRAW, toolCategoryFor(ToolType.PEN))
        assertEquals(ToolCategory.DRAW, toolCategoryFor(ToolType.PENCIL))
        assertEquals(ToolCategory.DRAW, toolCategoryFor(ToolType.WIDTH_TOOL))
        assertEquals(ToolCategory.DRAW, toolCategoryFor(ToolType.SHAPE_BUILDER))
        assertEquals(ToolCategory.CREATE, toolCategoryFor(ToolType.TEXT))
        assertEquals(ToolCategory.CREATE, toolCategoryFor(ToolType.STAR))
        assertEquals(ToolCategory.RETOUCH, toolCategoryFor(ToolType.MAGIC_WAND))
        assertEquals(ToolCategory.RETOUCH, toolCategoryFor(ToolType.LASSO))
        assertEquals(ToolCategory.RETOUCH, toolCategoryFor(ToolType.DODGE))
        assertEquals(ToolCategory.CUT, toolCategoryFor(ToolType.ERASER))
        assertEquals(ToolCategory.CUT, toolCategoryFor(ToolType.SCISSORS))
        assertEquals(ToolCategory.CUT, toolCategoryFor(ToolType.KNIFE))

        var currentTool by mutableStateOf(ToolType.SELECT)
        var selectedLayer by mutableStateOf<DesignLayer?>(
            DesignLayer(
                id = "photo-1",
                name = "Sample Photo",
                type = LayerType.IMAGE,
                x = 0f,
                y = 0f,
                width = 400f,
                height = 400f
            )
        )
        var mediaOpened = false
        var stickersOpened = false
        var generatorsOpened = false

        var lastDimmedReason: String? = null
        composeTestRule.setContent {
            MyApplicationTheme {
                Row {
                    CategorizedStudioToolbar(
                        activeTool = currentTool,
                        clipboardCount = 2,
                        selectedLayer = selectedLayer,
                        marqueeSelectMode = false,
                        isVertical = false,
                        onToolSelect = { currentTool = it },
                        onDimmedClick = { lastDimmedReason = it.reason },
                        onOpenStickers = { stickersOpened = true },
                        onOpenVectorGenerators = { generatorsOpened = true },
                        onOpenMedia = { mediaOpened = true },
                        onQuickPaste = {}
                    )
                }
            }
        }

        // All 5 category buttons + pinned Insert Media button are immediately visible for Photo layers
        composeTestRule.onNodeWithTag("tool_category_select").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_category_draw").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_category_create").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_category_retouch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_category_cut").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_insert_media").assertIsDisplayed()

        // Tap Retouch category -> opens Retouch flyout -> tap Lasso -> activates ToolType.LASSO
        composeTestRule.onNodeWithTag("tool_category_retouch").performClick()
        composeTestRule.onNodeWithTag("tool_flyout_retouch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_lasso").assertIsDisplayed().performClick()
        assertEquals(ToolType.LASSO, currentTool)

        // Tap Create category -> opens Create flyout -> tap QR & Callouts generator
        composeTestRule.onNodeWithTag("tool_category_create").performClick()
        composeTestRule.onNodeWithTag("tool_flyout_create").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_vector_generators").assertIsDisplayed().performClick()
        assertTrue(generatorsOpened)

        // Tap Create category again -> verify renamed Shapes entry & removed Vector Stickers entry
        composeTestRule.onNodeWithTag("tool_category_create").performClick()
        composeTestRule.onNodeWithTag("tool_rectangle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_stickers_quotes").assertDoesNotExist()
        assertFalse(stickersOpened)

        // Tap pinned Insert Media directly (1 tap without opening any flyout)
        assertFalse(mediaOpened)
        composeTestRule.onNodeWithTag("tool_insert_media").performClick()
        assertTrue(mediaOpened)

        // Switch selection to a Vector Shape -> Retouch stays visible (dimmed) and explains why on tap
        selectedLayer = DesignLayer(
            id = "rect-1",
            name = "Rectangle",
            type = LayerType.RECTANGLE,
            x = 0f,
            y = 0f,
            width = 200f,
            height = 200f
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_category_retouch").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("tool_flyout_retouch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_clone_stamp").assertIsDisplayed().performClick()
        assertTrue("Expected plain-English hint for dimmed retouch tool", !lastDimmedReason.isNullOrBlank())
        composeTestRule.onNodeWithTag("tool_category_select").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_category_draw").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_category_create").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_category_cut").assertIsDisplayed()
    }
}
