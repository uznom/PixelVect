package com.example

import android.app.Application
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.cancel
import com.example.data.database.PixelVectDatabase
import com.example.data.model.CreativeFilterType
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.repository.PixelVectRepository
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.SnapseedLooksCarousel
import com.example.ui.editor.ToolType
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ScalableStudioProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class SnapseedNavigationTest {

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
    fun `compact editor uses unified 5-tab bar, dims incompatible tools with hint, and closes sheet on tool select`() {
        viewModel.createNewProject("Unified Nav Demo", 1080f, 1080f)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()

        // Unified 4-tab floating pill bottom bar meets >= 48dp touch targets
        listOf(
            "nav_tab_create",
            "nav_tab_edit",
            "nav_tab_photo",
            "nav_tab_more"
        ).forEach { tag ->
            composeTestRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }

        // Minimal HyperOS 4 header keeps Back, Undo, Redo, Layers, Export, Menu accessible
        listOf(
            "editor_back_button",
            "editor_undo_button",
            "editor_redo_button",
            "editor_header_layers_button",
            "editor_export_button",
            "editor_menu_button"
        ).forEach { tag ->
            composeTestRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
        }

        // Tapping Photo opens the Photo sheet with non-blocking hint banner + visible dimmed retouch tools
        composeTestRule.onNodeWithTag("nav_tab_photo").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_photo").assertIsDisplayed()
        composeTestRule.onNodeWithTag("photo_sheet_hint_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("photo_tool_clone").performScrollTo().assertIsDisplayed()
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("photo_tool_clone").performClick()
        composeTestRule.mainClock.advanceTimeBy(350L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("compatibility_hint_snackbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("compatibility_hint_action").assertIsDisplayed()
        composeTestRule.mainClock.autoAdvance = true

        // Tapping Create closes Photo sheet (single-slot mutual exclusion) and opens Create tray
        composeTestRule.onNodeWithTag("nav_tab_create").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_photo").assertDoesNotExist()
        composeTestRule.onNodeWithTag("sheet_create").assertIsDisplayed()

        // Tapping Text immediately closes the Create sheet and switches the active tool
        composeTestRule.onNodeWithTag("create_tool_text").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("sheet_create").assertDoesNotExist()
        assertEquals(ToolType.TEXT, viewModel.state.value.activeTool)
    }

    @Test
    fun `photo looks carousel applies non-destructive monochrome look and toggles compare`() {
        var updatedLayer: DesignLayer? = null
        var compareToggled = false
        val photoLayer = DesignLayer(
            id = "img-1",
            name = "Photo",
            type = LayerType.IMAGE,
            x = 0f,
            y = 0f,
            width = 400f,
            height = 300f
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                SnapseedLooksCarousel(
                    selectedLayer = photoLayer,
                    textStylePresets = emptyList(),
                    graphicStylePresets = emptyList(),
                    beforeAfterSplitEnabled = false,
                    onUpdateLayer = { updatedLayer = it },
                    onApplyTextStylePreset = {},
                    onApplyGraphicStylePreset = {},
                    onUpdateCanvasBackground = { _, _, _, _ -> },
                    onToggleBeforeAfter = { compareToggled = true },
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("snapseed_look_bw_punch").assertIsDisplayed().performClick()
        assertEquals(CreativeFilterType.BLACK_AND_WHITE, updatedLayer?.creativeFilterType)
        assertTrue((updatedLayer?.grainAmount ?: 0f) > 0f)

        composeTestRule.onNodeWithTag("snapseed_looks_compare_btn").assertIsDisplayed().performClick()
        assertTrue(compareToggled)
    }
}
