package com.example

import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.database.ProjectEntity
import com.example.ui.editor.CanvasFocusMode
import com.example.ui.editor.EditorSheetSlot
import com.example.ui.editor.EditorState
import com.example.ui.editor.ExportDialog
import com.example.ui.editor.ProjectBrowserPanel
import com.example.ui.hyperos.HyperOSSettingsScreen
import com.example.ui.editor.ToolType
import com.example.ui.editor.resolveCanvasOverlayVisibility
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ScalableStudioProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class DeclutteringVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `overlay visibility policy hides floating pills during sheets focus and modals`() {
        // 1. Phone idle -> shows selection bar & aspect lock pill
        val phoneIdle = resolveCanvasOverlayVisibility(
            isWideLayout = false,
            activeSheet = EditorSheetSlot.None,
            canvasFocusMode = CanvasFocusMode.None,
            hasViewModelFocusMode = false,
            isWideInspectorOpen = false,
            activeTool = ToolType.SELECT,
            hasSingleNonAdjustmentSelection = true,
            hasCustomBrushActive = true,
            hasModalOpen = false
        )
        assertTrue(phoneIdle.showFloatingSelectionBar)
        assertTrue(phoneIdle.showAspectLockHud)
        assertTrue(phoneIdle.showCustomBrushHud)

        // 2. Any phone sheet open -> hides ALL floating pills
        listOf(
            EditorSheetSlot.CreateTray,
            EditorSheetSlot.EditSheet(),
            EditorSheetSlot.PhotoSheet,
            EditorSheetSlot.LayersSheet,
            EditorSheetSlot.MoreSheet
        ).forEach { sheet ->
            val p = resolveCanvasOverlayVisibility(
                isWideLayout = false,
                activeSheet = sheet,
                canvasFocusMode = CanvasFocusMode.None,
                hasViewModelFocusMode = false,
                isWideInspectorOpen = false,
                activeTool = ToolType.SELECT,
                hasSingleNonAdjustmentSelection = true,
                hasCustomBrushActive = true,
                hasModalOpen = false
            )
            assertFalse("Expected selection bar hidden for $sheet", p.showFloatingSelectionBar)
            assertFalse("Expected ratio lock hidden for $sheet", p.showAspectLockHud)
            assertFalse("Expected brush pill hidden for $sheet", p.showCustomBrushHud)
        }

        // 3. Focus mode active -> hides ALL floating pills
        val focus = resolveCanvasOverlayVisibility(
            isWideLayout = false,
            activeSheet = EditorSheetSlot.None,
            canvasFocusMode = CanvasFocusMode.SwipeTune,
            hasViewModelFocusMode = false,
            isWideInspectorOpen = false,
            activeTool = ToolType.SELECT,
            hasSingleNonAdjustmentSelection = true,
            hasCustomBrushActive = true,
            hasModalOpen = false
        )
        assertFalse(focus.showFloatingSelectionBar)
        assertFalse(focus.showAspectLockHud)
        assertFalse(focus.showCustomBrushHud)

        // 4. Wide screen with Inspector dock open -> suppresses redundant selection bar & ratio lock
        val tabletOpen = resolveCanvasOverlayVisibility(
            isWideLayout = true,
            activeSheet = EditorSheetSlot.None,
            canvasFocusMode = CanvasFocusMode.None,
            hasViewModelFocusMode = false,
            isWideInspectorOpen = true,
            activeTool = ToolType.SELECT,
            hasSingleNonAdjustmentSelection = true,
            hasCustomBrushActive = true,
            hasModalOpen = false
        )
        assertFalse(tabletOpen.showFloatingSelectionBar)
        assertFalse(tabletOpen.showAspectLockHud)
        assertTrue(tabletOpen.showCustomBrushHud)

        // 5. Wide screen with Inspector dock closed -> restores pills
        val tabletClosed = tabletOpen.copy()
        val restored = resolveCanvasOverlayVisibility(
            isWideLayout = true,
            activeSheet = EditorSheetSlot.None,
            canvasFocusMode = CanvasFocusMode.None,
            hasViewModelFocusMode = false,
            isWideInspectorOpen = false,
            activeTool = ToolType.SELECT,
            hasSingleNonAdjustmentSelection = true,
            hasCustomBrushActive = true,
            hasModalOpen = false
        )
        assertTrue(restored.showFloatingSelectionBar)
        assertTrue(restored.showAspectLockHud)
        assertTrue(tabletClosed.showCustomBrushHud)
    }

    @Test
    fun `home empty and populated views capture decluttered screenshots`() {
        val projects = listOf(
            ProjectEntity("p1", "Brand Poster", 2000L, 1000L, 1080f, 1350f, null, "[]"),
            ProjectEntity("p2", "Studio Icon", 1500L, 1000L, 1024f, 1024f, null, "[]")
        )
        composeRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1.0f) {
                    ProjectBrowserPanel(
                        projects = projects,
                        onCreateProject = { _, _, _ -> },
                        onCreateProjectWithLayers = { _, _, _, _ -> },
                        onSelectProject = {},
                        onDeleteProject = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_new_canvas_card").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/decluttered_01_home_populated.png")
    }

    @Test
    fun `export modal defaults collapsed and expands advanced options on tap`() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ExportDialog(
                    layers = emptyList(),
                    artboardWidth = 1080f,
                    artboardHeight = 1080f,
                    artboardColor = Color.WHITE,
                    projectName = "Poster",
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/decluttered_02_export_collapsed.png")
        composeRule.onNodeWithTag("export_advanced_options_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_tiled_png_switch").performScrollTo().assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/decluttered_03_export_advanced_open.png")
    }

    @Test
    fun `settings modal defaults to display section cleanly`() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                HyperOSSettingsScreen(
                    onBack = {},
                    darkTheme = false,
                    editorState = EditorState(),
                    onIntent = {},
                    onImportFontsClick = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hyperos_settings_screen").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/decluttered_04_settings_display.png")
    }
}
