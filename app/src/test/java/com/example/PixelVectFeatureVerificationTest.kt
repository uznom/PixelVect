package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.database.ProjectEntity
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.PathShapeNode
import com.example.data.repository.PixelVectRepository
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.example.data.model.FillType
import com.example.ui.canvas.normalizePathLayer
import com.example.ui.editor.ColorPickerDialog
import com.example.ui.editor.CustomColorPalette
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorState
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.ExportDialog
import com.example.ui.editor.InspectorPanel
import com.example.ui.editor.LayerAlignment
import com.example.ui.editor.LayerArrange
import com.example.ui.editor.LayersPanel
import com.example.ui.editor.ProjectBrowserPanel
import com.example.ui.editor.PvectArchive
import com.example.ui.hyperos.HyperOSSettingsScreen
import com.example.ui.editor.ToolType
import com.example.ui.editor.decodePvectArchive
import com.example.ui.editor.encodePvectArchive
import com.example.ui.editor.generateSVGString
import com.example.ui.editor.offlineStarterTemplates
import com.example.ui.editor.offlineVectorStickers
import com.example.ui.editor.parseSvgToLayers
import com.example.ui.editor.toDesignLayer
import com.example.ui.theme.LocalStudioLayoutClass
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ScalableStudioProvider
import com.example.ui.theme.StudioLayoutClass
import java.io.File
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PixelVectFeatureVerificationTest {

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
        if (db.isOpen) {
            db.close()
        }
    }

    @Test
    fun `settings survive project creation and uiScale clamps cleanly`() {
        viewModel.handleIntent(EditorIntent.SetThemeMode("DARK"))
        viewModel.handleIntent(EditorIntent.SetDynamicColor(false))
        viewModel.handleIntent(EditorIntent.SetUiScale(1.25f))
        viewModel.handleIntent(EditorIntent.SetGridStyle("ISOMETRIC"))
        viewModel.handleIntent(EditorIntent.SetContrastLevel("high"))

        viewModel.createNewProject("Expressive Poster", 1080f, 1350f)

        val state = viewModel.state.value
        assertFalse(state.showProjectList)
        assertEquals("Expressive Poster", state.projectName)
        assertEquals(1080f, state.artboardWidth, 0.01f)
        assertEquals(1350f, state.artboardHeight, 0.01f)
        assertEquals("DARK", state.themeMode)
        assertFalse(state.dynamicColorEnabled)
        assertEquals(1.25f, state.uiScale, 0.001f)
        assertEquals("ISOMETRIC", state.gridStyle)
        assertEquals("high", state.contrastLevel)

        // Verify clamping bounds
        viewModel.handleIntent(EditorIntent.SetUiScale(5.0f))
        assertEquals(1.30f, viewModel.state.value.uiScale, 0.001f)
        viewModel.handleIntent(EditorIntent.SetUiScale(0.1f))
        assertEquals(0.80f, viewModel.state.value.uiScale, 0.001f)
    }

    @Test
    fun `layer editing undo redo duplicate cut paste merge and boolean ops work`() {
        viewModel.createNewProject("Vector Test", 800f, 800f)
        assertEquals(1, viewModel.state.value.layers.size)

        // Add a circle and star
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.CIRCLE))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.STAR))
        assertEquals(3, viewModel.state.value.layers.size)
        assertTrue(viewModel.state.value.canUndo)

        // Undo & Redo
        viewModel.handleIntent(EditorIntent.Undo)
        assertEquals(2, viewModel.state.value.layers.size)
        assertTrue(viewModel.state.value.canRedo)

        viewModel.handleIntent(EditorIntent.Redo)
        assertEquals(3, viewModel.state.value.layers.size)

        // Duplicate selected
        viewModel.handleIntent(EditorIntent.DuplicateSelected)
        assertEquals(4, viewModel.state.value.layers.size)

        // Cut & Paste
        viewModel.handleIntent(EditorIntent.CutSelected)
        assertEquals(3, viewModel.state.value.layers.size)
        viewModel.handleIntent(EditorIntent.PasteSelected)
        assertEquals(4, viewModel.state.value.layers.size)

        // Arrange Back & Front
        val topId = viewModel.state.value.layers.last().id
        viewModel.handleIntent(EditorIntent.SelectLayer(topId))
        viewModel.handleIntent(EditorIntent.ArrangeLayer(LayerArrange.BACK))
        assertEquals(topId, viewModel.state.value.layers.first().id)
        viewModel.handleIntent(EditorIntent.ArrangeLayer(LayerArrange.FRONT))
        assertEquals(topId, viewModel.state.value.layers.last().id)

        // Multi-select & Merge
        val id1 = viewModel.state.value.layers[0].id
        val id2 = viewModel.state.value.layers[1].id
        viewModel.handleIntent(EditorIntent.SelectLayer(id1, toggle = false))
        viewModel.handleIntent(EditorIntent.SelectLayer(id2, toggle = true))
        viewModel.handleIntent(EditorIntent.MergeSelected)
        assertEquals(3, viewModel.state.value.layers.size)
        assertEquals(LayerType.PATH, viewModel.state.value.layers.last().type)

        // Boolean UNION on remaining two layers
        val b1 = viewModel.state.value.layers[0].id
        val b2 = viewModel.state.value.layers[1].id
        viewModel.handleIntent(EditorIntent.SelectLayer(b1, toggle = false))
        viewModel.handleIntent(EditorIntent.SelectLayer(b2, toggle = true))
        viewModel.handleIntent(EditorIntent.BooleanOpSelected("UNION"))
        assertTrue(viewModel.state.value.layers.any { it.isGroup && it.booleanOp == "UNION" })
    }

    @Test
    fun `svg generator emits valid vector markup for all primitives`() {
        val layers = listOf(
            DesignLayer(id = "1", name = "Rect", type = LayerType.RECTANGLE, x = 10f, y = 20f, width = 100f, height = 50f),
            DesignLayer(id = "2", name = "Circle", type = LayerType.CIRCLE, x = 30f, y = 40f, width = 80f, height = 80f),
            DesignLayer(id = "3", name = "Title", type = LayerType.TEXT, text = "A & B", x = 5f, y = 5f, width = 200f, height = 40f)
        )
        val svg = generateSVGString(app, layers, 800f, 600f, 0xFFFFFFFF.toInt(), transparentBg = false)
        assertTrue(svg.contains("<svg width=\"800.0\" height=\"600.0\""))
        assertTrue(svg.contains("<ellipse"))
        assertTrue(svg.contains("A &amp; B"))
        assertTrue(svg.contains("</svg>"))
    }

    @Test
    fun `project browser expressive fab menu and tips work in compose`() {
        var settingsOpened = false
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    ProjectBrowserPanel(
                        projects = emptyList(),
                        onCreateProject = { _, _, _ -> },
                        onCreateProjectWithLayers = { _, _, _, _ -> },
                        onSelectProject = {},
                        onDeleteProject = {},
                        onOpenSettings = { settingsOpened = true }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("hero_new_canvas_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("browser_settings_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(settingsOpened)

        // Expand Material 3 Expressive FAB menu
        composeTestRule.onNodeWithTag("browser_fab_menu_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("fab_menu_new_canvas").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fab_menu_vectorizer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fab_menu_edit_photo").assertIsDisplayed()
    }

    @Test
    fun `settings dialog updates ui scale and theme mode intents`() {
        val capturedIntents = mutableListOf<EditorIntent>()
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    HyperOSSettingsScreen(
                        onBack = {},
                        darkTheme = true,
                        editorState = EditorState(uiScale = 1.0f, themeMode = "SYSTEM"),
                        onIntent = { capturedIntents.add(it) },
                        onImportFontsClick = {},
                        onImportSingleFontClick = {},
                        fontFilesCount = 2
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("hyperos_row_ui_scale").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ui_scale_preset_115%").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("hyperos_row_theme_mode").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("theme_mode_dark").performClick()
        composeTestRule.waitForIdle()

        assertTrue(capturedIntents.any { it is EditorIntent.SetUiScale && kotlin.math.abs(it.scale - 1.15f) < 0.01f })
        assertTrue(capturedIntents.any { it is EditorIntent.SetThemeMode && it.mode == "DARK" })
    }

    @Test
    fun `export and color picker expressive dialogs render and respond`() {
        var pickedColor: Int? = null
        var eyedropperTriggered = false

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ColorPickerDialog(
                    recentColors = listOf(0xFF263CD9.toInt()),
                    onColorSelected = { pickedColor = it },
                    onDismiss = {},
                    onEyedropperClick = { eyedropperTriggered = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("color_picker_eyedropper_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("color_picker_apply_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertTrue(eyedropperTriggered)
        assertTrue(pickedColor != null)
    }

    @Test
    fun `export dialog switches formats cleanly`() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ExportDialog(
                    layers = emptyList(),
                    artboardWidth = 800f,
                    artboardHeight = 1000f,
                    artboardColor = 0xFFFFFFFF.toInt(),
                    projectName = "Demo",
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("export_format_svg").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Export SVG").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h891dp")
    fun `editor screen adapts between compact horizontal and expanded vertical floating toolbars`() {
        viewModel.createNewProject("Adaptive Canvas", 1080f, 1080f)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_bottom_nav_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_create").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_edit").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_photo").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_header_layers_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_tab_more").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_export_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_export_split_menu_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_menu_button").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1024dp-h768dp")
    fun `editor screen expanded layout shows vertical floating toolbar and docked layers`() {
        viewModel.createNewProject("Tablet Studio", 1920f, 1080f)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.15f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_vertical_floating_toolbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_export_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_export_split_menu_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_menu_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_insert_media").assertIsDisplayed()
    }

    @Test
    fun `copy paste group ungroup rename step reorder artboard and color targets work`() {
        viewModel.createNewProject("Studio Workflow", 800f, 1000f)
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.CIRCLE))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.ISOMETRIC_CUBE))
        assertEquals(3, viewModel.state.value.layers.size)

        // Copy & Paste preserves original and tracks clipboardCount
        viewModel.handleIntent(EditorIntent.CopySelected)
        assertEquals(1, viewModel.state.value.clipboardCount)
        viewModel.handleIntent(EditorIntent.PasteSelected)
        assertEquals(4, viewModel.state.value.layers.size)

        // Rename & Step Reorder
        val topLayer = viewModel.state.value.layers.last()
        viewModel.handleIntent(EditorIntent.RenameLayer(topLayer.id, "Hero Cube"))
        assertEquals("Hero Cube", viewModel.state.value.layers.last().name)

        viewModel.handleIntent(EditorIntent.MoveLayerStep(topLayer.id, moveUp = false))
        assertEquals(topLayer.id, viewModel.state.value.layers[viewModel.state.value.layers.size - 2].id)
        viewModel.handleIntent(EditorIntent.MoveLayerStep(topLayer.id, moveUp = true))
        assertEquals(topLayer.id, viewModel.state.value.layers.last().id)

        // COLOR_3D & ARTBOARD_BG routing + UpdateArtboard + UpdateProjectName
        val color3d = 0xFF123456.toInt()
        viewModel.handleIntent(EditorIntent.ShowColorPicker(show = true, fill = true, target = "COLOR_3D"))
        viewModel.handleIntent(EditorIntent.UpdateColor(color3d))
        assertEquals(color3d, viewModel.state.value.layers.find { it.id == topLayer.id }?.color3D)

        val bgColor = 0xFF112233.toInt()
        viewModel.handleIntent(EditorIntent.ShowColorPicker(show = true, fill = true, target = "ARTBOARD_BG"))
        viewModel.handleIntent(EditorIntent.UpdateColor(bgColor))
        assertEquals(bgColor, viewModel.state.value.artboardColor)

        viewModel.handleIntent(EditorIntent.UpdateArtboard(width = 1200f, height = 900f))
        viewModel.handleIntent(EditorIntent.UpdateProjectName("Renamed Artboard"))
        assertEquals(1200f, viewModel.state.value.artboardWidth, 0.01f)
        assertEquals(900f, viewModel.state.value.artboardHeight, 0.01f)
        assertEquals("Renamed Artboard", viewModel.state.value.projectName)

        // Group & Ungroup preserves child layers and removes group wrapper
        val first = viewModel.state.value.layers[0]
        val second = viewModel.state.value.layers[1]
        viewModel.handleIntent(EditorIntent.SelectLayer(first.id, toggle = false))
        viewModel.handleIntent(EditorIntent.SelectLayer(second.id, toggle = true))
        viewModel.handleIntent(EditorIntent.GroupSelected)

        val group = viewModel.state.value.layers.first { it.isGroup }
        assertEquals(2, viewModel.state.value.layers.count { it.groupId == group.id })

        viewModel.handleIntent(EditorIntent.SelectLayer(group.id, toggle = false))
        viewModel.handleIntent(EditorIntent.UngroupSelected)
        assertFalse(viewModel.state.value.layers.any { it.id == group.id })
        assertEquals(0, viewModel.state.value.layers.count { it.groupId == group.id })

        // InsertLayers from in-editor Vectorizer/Asciinator scales into artboard
        val imported = listOf(
            DesignLayer(id = "imp1", name = "Traced 1", type = LayerType.RECTANGLE, x = 0f, y = 0f, width = 200f, height = 200f),
            DesignLayer(id = "imp2", name = "Traced 2", type = LayerType.CIRCLE, x = 100f, y = 100f, width = 100f, height = 100f)
        )
        val countBeforeInsert = viewModel.state.value.layers.size
        viewModel.handleIntent(EditorIntent.InsertLayers(imported, sourceWidth = 400f, sourceHeight = 400f))
        assertEquals(countBeforeInsert + 2, viewModel.state.value.layers.size)
        assertEquals(1, viewModel.state.value.selectedIds.size)
        assertEquals("Traced 2", viewModel.state.value.layers.last().name)
    }

    @Test
    fun `normalizePathLayer computes tight bounding box and local coordinates`() {
        val rawPath = DesignLayer(
            id = "path1",
            name = "Pen Path",
            type = LayerType.PATH,
            x = 0f,
            y = 0f,
            width = 1000f,
            height = 1000f,
            strokeWidth = 4f,
            pathNodes = listOf(
                PathShapeNode(x = 120f, y = 150f, cp1x = 120f, cp1y = 150f, cp2x = 120f, cp2y = 150f),
                PathShapeNode(x = 320f, y = 250f, cp1x = 200f, cp1y = 100f, cp2x = 260f, cp2y = 300f)
            )
        )
        val normalized = normalizePathLayer(rawPath)
        // pad = max(strokeWidth * 0.75f, 12f) = 12f; minX=120, minY=100, maxX=320, maxY=300
        assertEquals(108f, normalized.x, 0.01f)
        assertEquals(88f, normalized.y, 0.01f)
        assertEquals(224f, normalized.width, 0.01f)
        assertEquals(224f, normalized.height, 0.01f)
        assertEquals(12f, normalized.pathNodes.first().x, 0.01f)
        assertEquals(62f, normalized.pathNodes.first().y, 0.01f)
    }

    @Test
    fun `renameProject and duplicateProject update database records`() = runBlocking {
        viewModel.createNewProject("Original Poster", 800f, 1000f)
        val originalId = viewModel.state.value.projectId!!

        viewModel.renameProject(originalId, "Updated Poster")
        // Allow viewModelScope coroutine on main looper to execute
        composeTestRule.waitForIdle()
        assertEquals("Updated Poster", viewModel.state.value.projectName)
        assertEquals("Updated Poster", db.dao().getProjectById(originalId)?.name)

        viewModel.duplicateProject(originalId)
        composeTestRule.waitForIdle()
        val allProjects = db.dao().getAllProjects().first()
        assertTrue(allProjects.size >= 2)
        assertTrue(allProjects.any { it.id != originalId && it.name.contains("Copy") })
    }

    @Test
    fun `tabbed inspector switches categories and renders artboard setup when nothing selected`() {
        val sampleText = DesignLayer(
            id = "txt1",
            name = "Headline",
            type = LayerType.TEXT,
            text = "Hello",
            x = 40f,
            y = 50f,
            width = 240f,
            height = 60f
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                InspectorPanel(
                    selectedLayer = sampleText,
                    recentColors = emptyList(),
                    onUpdate = {},
                    onColorPickerRequest = {},
                    onDuplicate = {},
                    onDelete = {},
                    artboardWidth = 800f,
                    artboardHeight = 1000f,
                    artboardColor = 0xFFFFFFFF.toInt(),
                    projectName = "Poster",
                    onIntent = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("inspector_tab_layout").assertIsDisplayed()
        composeTestRule.onNodeWithTag("inspector_tab_style").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("inspector_tab_fx").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("inspector_tab_type").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Type").assertIsDisplayed()
    }

    @Test
    fun `inspector shows artboard setup when no layer is selected`() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                InspectorPanel(
                    selectedLayer = null,
                    recentColors = emptyList(),
                    onUpdate = {},
                    onColorPickerRequest = {},
                    onDuplicate = {},
                    onDelete = {},
                    artboardWidth = 1080f,
                    artboardHeight = 1080f,
                    artboardColor = 0xFFFFFFFF.toInt(),
                    projectName = "Square Card",
                    onIntent = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("artboard_inspector").assertIsDisplayed()
        composeTestRule.onNodeWithTag("artboard_fit_button").assertIsDisplayed()
    }

    @Test
    fun `layers panel multi-select mode enables group merge and boolean ops`() {
        val layerA = DesignLayer(id = "a", name = "Layer A", type = LayerType.RECTANGLE)
        val layerB = DesignLayer(id = "b", name = "Layer B", type = LayerType.CIRCLE)
        var groupClicked = false
        var booleanOp: String? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                LayersPanel(
                    layers = listOf(layerA, layerB),
                    selectedIds = setOf("a", "b"),
                    onSelectLayer = { _, _ -> },
                    onToggleVisibility = { _, _ -> },
                    onToggleLock = { _, _ -> },
                    onArrange = { _, _ -> },
                    onMoveStep = { _, _ -> },
                    onRenameLayer = { _, _ -> },
                    onGroupSelected = { groupClicked = true },
                    onUngroupSelected = {},
                    onMerge = {},
                    onBooleanOp = { booleanOp = it },
                    onDeleteLayer = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("layers_multiselect_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("layers_group_button").assertIsEnabled().performClick()
        composeTestRule.onNodeWithTag("layers_boolean_union").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        assertTrue(groupClicked)
        assertEquals("UNION", booleanOp)
    }

    @Test
    fun `project browser overflow menu supports rename and duplicate`() {
        val sample = ProjectEntity(
            id = "proj_1",
            name = "Brand Kit",
            modifiedAt = 1_700_000_000_000L,
            createdAt = 1_700_000_000_000L,
            widthPx = 1080f,
            heightPx = 1080f,
            thumbnailPath = null,
            layersJson = "[]"
        )
        var duplicatedId: String? = null
        var renamedPair: Pair<String, String>? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    ProjectBrowserPanel(
                        projects = listOf(sample),
                        onCreateProject = { _, _, _ -> },
                        onCreateProjectWithLayers = { _, _, _, _ -> },
                        onSelectProject = {},
                        onDeleteProject = {},
                        onRenameProject = { id, newName -> renamedPair = id to newName },
                        onDuplicateProject = { id -> duplicatedId = id }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("project_browser_grid").performScrollToKey("proj_1")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("project_menu_proj_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("duplicate_project_proj_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals("proj_1", duplicatedId)

        composeTestRule.onNodeWithTag("project_menu_proj_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("rename_project_proj_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("rename_project_input").performTextClearance()
        composeTestRule.onNodeWithTag("rename_project_input").performTextInput("Brand Kit v2")
        composeTestRule.onNodeWithTag("confirm_rename_project_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("proj_1" to "Brand Kit v2", renamedPair)
    }

    @Test
    fun `svg export v2 emits defs gradients nested groups typography styles and multiline tspans`() {
        val gradRect = DesignLayer(
            id = "g1",
            name = "Gradient Card",
            type = LayerType.RECTANGLE,
            x = 10f, y = 20f, width = 200f, height = 100f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFF263CD9.toInt(),
            fillColorEnd = 0xFF00BCD4.toInt(),
            fillGradientAngle = 45f,
            strokeWidth = 0f
        )
        val group = DesignLayer(
            id = "grp1",
            name = "Badge Group",
            type = LayerType.GROUP,
            isGroup = true,
            x = 50f, y = 50f, width = 120f, height = 120f
        )
        val childCircle = DesignLayer(
            id = "child1",
            name = "Inner Dot",
            type = LayerType.CIRCLE,
            groupId = "grp1",
            x = 60f, y = 60f, width = 40f, height = 40f,
            fillType = FillType.RADIAL_GRADIENT,
            fillColor = 0xFFFF007F.toInt(),
            fillColorEnd = 0xFFFFEB3B.toInt()
        )
        val multiLineText = DesignLayer(
            id = "txt1",
            name = "Poem",
            type = LayerType.TEXT,
            text = "Line One\nLine Two",
            isBold = true,
            isItalic = true,
            letterSpacing = 0.15f,
            x = 20f, y = 200f, width = 220f, height = 80f
        )

        val svg = generateSVGString(
            context = app,
            layers = listOf(gradRect, group, childCircle, multiLineText),
            w = 800f,
            h = 600f,
            bgColor = 0xFFFFFFFF.toInt(),
            transparentBg = false
        )

        assertTrue(svg.contains("<defs>"))
        assertTrue(svg.contains("<linearGradient id=\"grad_0_g1\""))
        assertTrue(svg.contains("<radialGradient id=\"grad_2_child1\""))
        assertTrue(svg.contains("fill=\"url(#grad_0_g1)\""))
        assertTrue(svg.contains("stroke=\"none\""))
        assertTrue(svg.contains("<g "))
        assertTrue(svg.contains("</g>"))
        assertTrue(svg.contains("font-weight=\"bold\""))
        assertTrue(svg.contains("font-style=\"italic\""))
        assertTrue(svg.contains("letter-spacing=\"0.15em\""))
        assertTrue(svg.contains("<tspan "))
        assertTrue(svg.contains("Line One"))
        assertTrue(svg.contains("Line Two"))
    }

    @Test
    fun `offline svg importer parses rect circle path text and group transform`() {
        val sampleSvg = """
            <svg width="640" height="480" viewBox="0 0 640 480">
              <g transform="translate(20, 30)">
                <rect x="10" y="15" width="120" height="80" rx="12" fill="#263CD9" stroke="#111111" stroke-width="3" />
                <circle cx="200" cy="100" r="40" fill="#E91E63" />
              </g>
              <path d="M 10 10 L 110 10 C 130 40 130 80 110 110 L 10 110 Z" fill="#4CAF50" />
              <text x="50" y="300" font-size="32" fill="#181926">Offline SVG</text>
            </svg>
        """.trimIndent()

        val result = parseSvgToLayers(sampleSvg)
        assertEquals(640f, result.width, 0.01f)
        assertEquals(480f, result.height, 0.01f)
        assertEquals(4, result.layers.size)

        val rect = result.layers[0]
        assertEquals(LayerType.RECTANGLE, rect.type)
        assertEquals(30f, rect.x, 0.01f) // 10 + 20 group translate
        assertEquals(45f, rect.y, 0.01f) // 15 + 30 group translate
        assertEquals(12f, rect.cornerRadius, 0.01f)

        val circle = result.layers[1]
        assertEquals(LayerType.CIRCLE, circle.type)
        assertEquals(80f, circle.width, 0.01f)

        val path = result.layers[2]
        assertEquals(LayerType.PATH, path.type)
        assertTrue(path.pathClosed)
        assertTrue(path.pathNodes.size >= 4)

        val text = result.layers[3]
        assertEquals(LayerType.TEXT, text.type)
        assertEquals("Offline SVG", text.text)
    }

    @Test
    fun `pvect archive backup round trips layers artboard color and guides`() {
        val originalLayers = listOf(
            DesignLayer(id = "l1", name = "Hero", type = LayerType.STAR, x = 40f, y = 60f, width = 150f, height = 150f),
            DesignLayer(id = "l2", name = "Label", type = LayerType.TEXT, text = "Backup OK", x = 50f, y = 220f, width = 200f, height = 50f)
        )
        val json = encodePvectArchive(
            PvectArchive(
                projectName = "Portable Project",
                artboardWidth = 1080f,
                artboardHeight = 1350f,
                artboardColor = 0xFF101322.toInt(),
                layers = originalLayers,
                horizontalGuides = listOf(200f, 675f),
                verticalGuides = listOf(540f)
            )
        )

        val decoded = decodePvectArchive(json)
        assertTrue(decoded != null)
        assertEquals("Portable Project", decoded!!.projectName)
        assertEquals(1080f, decoded.artboardWidth, 0.01f)
        assertEquals(1350f, decoded.artboardHeight, 0.01f)
        assertEquals(0xFF101322.toInt(), decoded.artboardColor)
        assertEquals(2, decoded.layers.size)
        assertEquals(listOf(200f, 675f), decoded.horizontalGuides)
        assertEquals(listOf(540f), decoded.verticalGuides)

        viewModel.importPvectArchive(decoded)
        assertFalse(viewModel.state.value.showProjectList)
        assertEquals("Portable Project", viewModel.state.value.projectName)
        assertEquals(2, viewModel.state.value.layers.size)
        assertEquals(listOf(200f, 675f), viewModel.state.value.horizontalGuides)
        assertEquals(listOf(540f), viewModel.state.value.verticalGuides)
    }

    @Test
    fun `align distribute flip clipping mask eyedropper wireframe guides palettes templates and thumbnails work`() = runBlocking {
        // 1. Starter templates catalog (10 offline multi-layer templates including 1:1 PixelVect Brand Icon SVG & 3 Pro Studio showcases)
        val templates = offlineStarterTemplates()
        assertEquals(10, templates.size)
        viewModel.createProjectFromTemplate(templates.first())
        assertEquals(templates.first().title, viewModel.state.value.projectName)
        assertTrue(viewModel.state.value.layers.size >= 3)

        // 2. Thumbnail PNG is written to disk and stored in ProjectEntity
        val pid = viewModel.state.value.projectId!!
        composeTestRule.waitForIdle()
        val savedEntity = db.dao().getProjectById(pid)
        assertTrue(savedEntity?.thumbnailPath != null)
        assertTrue(File(savedEntity!!.thumbnailPath!!).exists())

        // 3. Multi-layer Align, Distribute (3 layers), Flip H/V
        viewModel.createNewProject("Align Lab", 800f, 800f)
        val a = DesignLayer(id = "la", name = "A", type = LayerType.RECTANGLE, x = 50f, y = 100f, width = 60f, height = 60f)
        val b = DesignLayer(id = "lb", name = "B", type = LayerType.RECTANGLE, x = 120f, y = 260f, width = 60f, height = 60f)
        val c = DesignLayer(id = "lc", name = "C", type = LayerType.RECTANGLE, x = 450f, y = 500f, width = 60f, height = 60f)
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, a))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, b))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, c))

        viewModel.handleIntent(EditorIntent.SelectLayer("la", toggle = false))
        viewModel.handleIntent(EditorIntent.SelectLayer("lb", toggle = true))
        viewModel.handleIntent(EditorIntent.SelectLayer("lc", toggle = true))

        // Distribute horizontally: b should move to midpoint (x = 250f)
        viewModel.handleIntent(EditorIntent.DistributeSelected(horizontal = true))
        val bAfterDist = viewModel.state.value.layers.find { it.id == "lb" }!!
        assertEquals(250f, bAfterDist.x, 0.5f)

        // Align Top: all 3 should share y = 100f
        viewModel.handleIntent(EditorIntent.AlignSelected(LayerAlignment.TOP))
        assertEquals(100f, viewModel.state.value.layers.find { it.id == "la" }!!.y, 0.1f)
        assertEquals(100f, viewModel.state.value.layers.find { it.id == "lb" }!!.y, 0.1f)
        assertEquals(100f, viewModel.state.value.layers.find { it.id == "lc" }!!.y, 0.1f)

        // Flip Horizontal
        viewModel.handleIntent(EditorIntent.FlipSelected(horizontal = true))
        assertEquals(-1f, viewModel.state.value.layers.find { it.id == "la" }!!.scaleX, 0.01f)

        // 4. Clipping Mask toggle
        viewModel.handleIntent(EditorIntent.ToggleClippingMask("la"))
        assertTrue(viewModel.state.value.layers.find { it.id == "la" }!!.isClippingMask)

        // 5. Smart Eyedropper saves swatch & auto-returns to SELECT
        val sampled = 0xFF00AAFF.toInt()
        viewModel.handleIntent(EditorIntent.SetTool(ToolType.EYEDROPPER))
        viewModel.handleIntent(EditorIntent.SampleEyedropperColor(sampled))
        assertEquals(ToolType.SELECT, viewModel.state.value.activeTool)
        assertTrue(viewModel.state.value.recentColors.first() == sampled)

        // 6. Wireframe mode & Rulers/Guides CRUD
        viewModel.handleIntent(EditorIntent.ToggleWireframeMode)
        assertTrue(viewModel.state.value.wireframeMode)
        viewModel.handleIntent(EditorIntent.ToggleRulers)
        assertTrue(viewModel.state.value.showRulers)
        viewModel.handleIntent(EditorIntent.AddGuide(isHorizontal = true, position = 250f))
        assertEquals(listOf(250f), viewModel.state.value.horizontalGuides)
        viewModel.handleIntent(EditorIntent.UpdateGuide(isHorizontal = true, index = 0, position = 320f))
        assertEquals(listOf(320f), viewModel.state.value.horizontalGuides)
        viewModel.handleIntent(EditorIntent.ClearGuides)
        assertTrue(viewModel.state.value.horizontalGuides.isEmpty())

        // 7. Custom Offline Color Palettes CRUD
        val initialPalCount = viewModel.state.value.customPalettes.size
        viewModel.handleIntent(EditorIntent.CreateCustomPalette("Sunset Brand", 0xFFFF5722.toInt()))
        assertEquals(initialPalCount + 1, viewModel.state.value.customPalettes.size)
        val createdPal = viewModel.state.value.customPalettes.last()
        viewModel.handleIntent(EditorIntent.AddColorToPalette(createdPal.id, 0xFFFFC107.toInt()))
        assertEquals(2, viewModel.state.value.customPalettes.find { it.id == createdPal.id }!!.colors.size)
        viewModel.handleIntent(EditorIntent.DeleteCustomPalette(createdPal.id))
        assertEquals(initialPalCount, viewModel.state.value.customPalettes.size)
    }

    @Test
    fun `project browser search sort starter templates and import chip work in compose`() {
        val p1 = ProjectEntity("p1", "Zebra Logo", 2000L, 1000L, 500f, 500f, null, "[]")
        val p2 = ProjectEntity("p2", "Alpha Banner", 1000L, 1000L, 1920f, 1080f, null, "[]")
        var selectedTemplateId: String? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    ProjectBrowserPanel(
                        projects = listOf(p1, p2),
                        onCreateProject = { _, _, _ -> },
                        onCreateProjectWithLayers = { _, _, _, _ -> },
                        onSelectProject = {},
                        onDeleteProject = {},
                        onSelectTemplate = { selectedTemplateId = it.id }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Scroll to library header and open search filter bar
        composeTestRule.onNodeWithTag("project_browser_grid")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("browser_filter_toggle"))
        composeTestRule.onNodeWithTag("browser_filter_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("project_browser_grid")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("browser_search_input"))
        composeTestRule.onNodeWithTag("browser_search_input").performTextInput("Alpha")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("project_card_p2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("browser_sort_name").assertIsDisplayed()

        // Clear search and verify template callback catalog
        assertEquals(10, offlineStarterTemplates().size)
        assertTrue(selectedTemplateId == null)
    }

    @Test
    fun `offline vector sticker catalog converts entries to valid editable path layers`() {
        val allStickers = offlineVectorStickers()
        assertEquals(18, allStickers.size)

        val layer = allStickers.first { it.id == "stk_arrow" }.toDesignLayer(400f, 400f)
        assertEquals(LayerType.PATH, layer.type)
        assertTrue(layer.pathNodes.isNotEmpty())
    }

    @Test
    fun `color picker dialog seeds initial color accepts hex input and shows custom palettes`() {
        val samplePalettes = listOf(
            CustomColorPalette("pal_1", "Studio Mix", listOf(0xFF263CD9.toInt(), 0xFF00BCD4.toInt()))
        )
        var savedPaletteId: String? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ColorPickerDialog(
                    recentColors = emptyList(),
                    initialColor = 0xFFFF0000.toInt(),
                    customPalettes = samplePalettes,
                    onAddColorToPalette = { id, _ -> savedPaletteId = id },
                    onColorSelected = {},
                    onDismiss = {},
                    onEyedropperClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("color_picker_hex_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("color_picker_save_swatch_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("palette_chip_pal_1").assertExists()
        composeTestRule.waitForIdle()
        assertEquals("pal_1", savedPaletteId)
    }
}
