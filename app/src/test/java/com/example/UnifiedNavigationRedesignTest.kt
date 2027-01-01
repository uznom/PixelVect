package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.LayerType
import com.example.data.repository.PixelVectRepository
import com.example.ui.editor.CanvasFocusMode
import com.example.ui.editor.CompatibilityQuickAction
import com.example.ui.editor.EditSheetMode
import com.example.ui.editor.EditorBottomTab
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorModalSlot
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorSheetSlot
import com.example.ui.editor.EditorShellState
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.ShellBackOutcome
import com.example.ui.editor.ToolCompatibilityMatrix
import com.example.ui.editor.ToolCompatibilityResult
import com.example.ui.editor.ToolType
import com.example.ui.editor.resolveShellBackOutcome
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ScalableStudioProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class UnifiedNavigationRedesignTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var db: PixelVectDatabase
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(app, PixelVectDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        viewModel = EditorViewModel(app, PixelVectRepository(db.dao()))
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        db.close()
    }

    @Test
    fun `back stack rules follow strict deterministic priority`() {
        // 1. Menus beat everything
        val withMenu = EditorShellState(
            workspaceMenuOpen = true,
            activeModal = EditorModalSlot.Settings,
            canvasFocusMode = CanvasFocusMode.SwipeTune,
            activeSheet = EditorSheetSlot.PhotoSheet
        )
        assertEquals(
            ShellBackOutcome.CloseMenus,
            resolveShellBackOutcome(withMenu, hasViewModelModal = true, hasViewModelFocusMode = true, activeTool = ToolType.PEN)
        )

        // 2. Shell modal beats ViewModel modal / focus / sheet
        val withModal = withMenu.copy(workspaceMenuOpen = false)
        assertEquals(
            ShellBackOutcome.CloseModal,
            resolveShellBackOutcome(withModal, hasViewModelModal = true, hasViewModelFocusMode = true, activeTool = ToolType.PEN)
        )

        // 3. ViewModel modal beats focus / sheet
        val withVmModal = withModal.copy(activeModal = EditorModalSlot.None)
        assertEquals(
            ShellBackOutcome.ExitViewModelModal,
            resolveShellBackOutcome(withVmModal, hasViewModelModal = true, hasViewModelFocusMode = true, activeTool = ToolType.PEN)
        )

        // 4. Focus mode beats sheet
        assertEquals(
            ShellBackOutcome.ExitFocusMode(CanvasFocusMode.SwipeTune),
            resolveShellBackOutcome(withVmModal, hasViewModelModal = false, hasViewModelFocusMode = false, activeTool = ToolType.PEN)
        )

        // 5. Open sheet beats tool reset
        val withSheet = withVmModal.copy(canvasFocusMode = CanvasFocusMode.None)
        assertEquals(
            ShellBackOutcome.CloseSheet,
            resolveShellBackOutcome(withSheet, hasViewModelModal = false, hasViewModelFocusMode = false, activeTool = ToolType.PEN)
        )

        // 6. Active non-SELECT tool resets to SELECT before leaving editor
        val idle = withSheet.copy(activeSheet = EditorSheetSlot.None)
        assertEquals(
            ShellBackOutcome.ResetToolToSelect,
            resolveShellBackOutcome(idle, hasViewModelModal = false, hasViewModelFocusMode = false, activeTool = ToolType.PEN)
        )

        // 7. Completely idle confirms exit
        assertEquals(
            ShellBackOutcome.ConfirmExitEditor,
            resolveShellBackOutcome(idle, hasViewModelModal = false, hasViewModelFocusMode = false, activeTool = ToolType.SELECT)
        )
    }

    @Test
    fun `compatibility matrix returns actionable quick actions`() {
        val textLayer = com.example.data.model.DesignLayer(
            id = "t1", name = "Headline", type = LayerType.TEXT, text = "Hello"
        )
        val photoLayer = com.example.data.model.DesignLayer(
            id = "p1", name = "Hero Photo", type = LayerType.IMAGE
        )

        // Retouch on text with no photo -> ADD_PHOTO
        val cloneNoPhoto = ToolCompatibilityMatrix.evaluateTool(ToolType.CLONE_STAMP, textLayer, listOf(textLayer))
        assertTrue(cloneNoPhoto is ToolCompatibilityResult.Dimmed)
        assertEquals(CompatibilityQuickAction.ADD_PHOTO, (cloneNoPhoto as ToolCompatibilityResult.Dimmed).quickAction)

        // Retouch on text WITH existing photo -> SELECT_EXISTING_PHOTO pointing to p1
        val cloneWithPhoto = ToolCompatibilityMatrix.evaluateTool(ToolType.CLONE_STAMP, textLayer, listOf(textLayer, photoLayer))
        assertTrue(cloneWithPhoto is ToolCompatibilityResult.Dimmed)
        cloneWithPhoto as ToolCompatibilityResult.Dimmed
        assertEquals(CompatibilityQuickAction.SELECT_EXISTING_PHOTO, cloneWithPhoto.quickAction)
        assertEquals("p1", cloneWithPhoto.quickActionTargetId)

        // Retouch on photo -> Enabled
        assertEquals(
            ToolCompatibilityResult.Enabled,
            ToolCompatibilityMatrix.evaluateTool(ToolType.CLONE_STAMP, photoLayer, listOf(photoLayer))
        )

        // Photo FX on text -> Dimmed with ADD_ADJUSTMENT when no photo exists
        val fxOnText = ToolCompatibilityMatrix.evaluatePhotoFx("SWIPE_TUNE", textLayer, listOf(textLayer))
        assertTrue(fxOnText is ToolCompatibilityResult.Dimmed)

        // Shape Builder on text -> EXPAND_TEXT_TO_OUTLINES
        val builderOnText = ToolCompatibilityMatrix.evaluateTool(ToolType.SHAPE_BUILDER, textLayer, listOf(textLayer))
        assertTrue(builderOnText is ToolCompatibilityResult.Dimmed)
        assertEquals(CompatibilityQuickAction.EXPAND_TEXT_TO_OUTLINES, (builderOnText as ToolCompatibilityResult.Dimmed).quickAction)
    }

    @Test
    fun `shell remembers last edit mode and toggles mutually exclusive sheets`() {
        var shell = EditorShellState()
        shell = shell.toggleTab(EditorBottomTab.EDIT)
        assertEquals(EditorSheetSlot.EditSheet(EditSheetMode.QUICK), shell.activeSheet)

        shell = shell.setEditMode(EditSheetMode.FULL)
        assertEquals(EditorSheetSlot.EditSheet(EditSheetMode.FULL), shell.activeSheet)

        // Switching to Photo closes Edit
        shell = shell.toggleTab(EditorBottomTab.PHOTO)
        assertEquals(EditorSheetSlot.PhotoSheet, shell.activeSheet)

        // Returning to Edit preserves FULL mode
        shell = shell.toggleTab(EditorBottomTab.EDIT)
        assertEquals(EditorSheetSlot.EditSheet(EditSheetMode.FULL), shell.activeSheet)

        // Tapping active tab closes sheet
        shell = shell.toggleTab(EditorBottomTab.EDIT)
        assertEquals(EditorSheetSlot.None, shell.activeSheet)
    }

    @Test
    fun `capture unified phone sheets, dimmed hint snackbar, and focus commit bar`() {
        viewModel.createNewProject("Summer Poster", 1080f, 1350f)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_bottom_nav_bar").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_01_phone_idle.png")

        // Create sheet
        composeTestRule.onNodeWithTag("nav_tab_create").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_create").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_02_phone_create.png")

        // Add text layer & open Edit Quick
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_tab_edit").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_edit").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_03_phone_edit_quick.png")

        // Toggle Edit Full
        composeTestRule.onNodeWithTag("edit_mode_full").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("compact_inspector_sheet").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_04_phone_edit_full.png")

        // Photo sheet on Vector shape -> hint banner + dimmed retouch + tap snackbar
        composeTestRule.onNodeWithTag("nav_tab_photo").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("photo_sheet_hint_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("photo_tool_clone").performScrollTo().assertIsDisplayed()
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("photo_tool_clone").performClick()
        composeTestRule.mainClock.advanceTimeBy(350L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("compatibility_hint_snackbar").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_05_phone_photo_dimmed_hint.png")
        composeTestRule.mainClock.autoAdvance = true

        // Layers sheet (opened from header button)
        composeTestRule.onNodeWithTag("editor_header_layers_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_layers").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_06_phone_layers.png")

        // More sheet
        composeTestRule.onNodeWithTag("nav_tab_more").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_more").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_07_phone_more.png")

        // Focus commit bar (Perspective Pin)
        composeTestRule.onNodeWithTag("nav_tab_edit").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("edit_mode_quick").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("edit_tool_perspective").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("canvas_focus_commit_bar").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_08_phone_focus_commit_bar.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `capture unified phone dark mode photo sheet with active photo layer`() {
        viewModel.createNewProject("Night Portrait", 1080f, 1350f)
        viewModel.handleIntent(
            EditorIntent.AddLayer(
                LayerType.IMAGE,
                com.example.data.model.DesignLayer(
                    id = "photo-1",
                    name = "Portrait.jpg",
                    type = LayerType.IMAGE,
                    x = 140f,
                    y = 200f,
                    width = 800f,
                    height = 900f
                )
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_tab_photo").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_photo").assertIsDisplayed()
        composeTestRule.onNodeWithTag("photo_sheet_hint_banner").assertDoesNotExist()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_09_phone_photo_active_dark.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1024dp-h768dp-xhdpi")
    fun `capture unified tablet expanded dark workspace with dimmed rail and Photo FX`() {
        viewModel.createNewProject("Brand Poster", 1920f, 1080f)
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.TEXT))

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_vertical_floating_toolbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_category_retouch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_snapseed_photo_fx").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_menu_button").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_10_tablet_expanded_dark.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `capture dark mode create sheet z-index layering above nav bar`() {
        viewModel.createNewProject("Dark Studio", 1080f, 1350f)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_tab_create").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_create").assertIsDisplayed()
        composeTestRule.onNodeWithTag("editor_bottom_nav_bar").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_11_phone_create_dark.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h580dp-xxhdpi")
    fun `capture short viewport create sheet caps height and scrolls cleanly`() {
        viewModel.createNewProject("Compact Viewport", 1080f, 1350f)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_tab_create").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_create").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_12_short_create_dark.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `capture redesigned workspace menu popover in light mode`() {
        viewModel.createNewProject("New Project Design", 800f, 1000f)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_settings_button").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_13_workspace_menu_light.png")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `capture redesigned workspace menu popover in dark mode`() {
        viewModel.createNewProject("Dark Canvas", 1080f, 1350f)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_settings_button").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage("src/test/screenshots/unified_14_workspace_menu_dark.png")
    }
}
