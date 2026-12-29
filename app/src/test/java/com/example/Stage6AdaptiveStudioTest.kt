package com.example

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.model.DesignLayer
import com.example.data.model.FoldPosture
import com.example.data.model.LayerType
import com.example.data.model.StudioHingeSnapshot
import com.example.data.model.StudioPostureInfo
import com.example.data.model.StudioPostureResolver
import com.example.data.model.StudioWorkspacePreset
import com.example.ui.editor.DualTabbedStudioDock
import com.example.ui.editor.FoldableHingeSplitLayout
import com.example.ui.editor.KeyboardShortcutsDialog
import com.example.ui.editor.LayerAlignment
import com.example.ui.editor.PhoneThumbMiniInspectorPill
import com.example.ui.editor.TabletContextualNumericBar
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Stage6AdaptiveStudioTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun postureResolver_detectsFlatBookVerticalAndTabletopHorizontal() {
        val flat = StudioPostureResolver.resolve(emptyList(), isTabletopHint = false, density = 2f)
        assertEquals(FoldPosture.FLAT, flat.posture)
        assertFalse(flat.isFoldedSplit)

        val book = StudioPostureResolver.resolve(
            hinges = listOf(
                StudioHingeSnapshot(
                    isVertical = true,
                    isSeparating = true,
                    isOccluding = false,
                    widthPx = 48f,
                    heightPx = 1800f
                )
            ),
            isTabletopHint = false,
            density = 2f
        )
        assertEquals(FoldPosture.BOOK_VERTICAL, book.posture)
        assertEquals(24f, book.hingeSizeDp, 0.01f)
        assertTrue(book.isFoldedSplit)

        val tabletop = StudioPostureResolver.resolve(
            hinges = listOf(
                StudioHingeSnapshot(
                    isVertical = false,
                    isSeparating = true,
                    isOccluding = false,
                    widthPx = 1800f,
                    heightPx = 36f
                )
            ),
            isTabletopHint = true,
            density = 2f
        )
        assertEquals(FoldPosture.TABLETOP_HORIZONTAL, tabletop.posture)
        assertEquals(18f, tabletop.hingeSizeDp, 0.01f)
        assertTrue(tabletop.isFoldedSplit)

        val fallbackHint = StudioPostureResolver.resolve(emptyList(), isTabletopHint = true, density = 2f)
        assertEquals(FoldPosture.TABLETOP_HORIZONTAL, fallbackHint.posture)
        assertTrue(fallbackHint.isFoldedSplit)
    }

    @Test
    fun workspacePreset_roundTripsStoredNamesAndFallsBackSafely() {
        for (preset in StudioWorkspacePreset.entries) {
            assertEquals(preset, StudioWorkspacePreset.fromStoredName(preset.name))
        }
        assertEquals(StudioWorkspacePreset.VECTOR_PRO, StudioWorkspacePreset.fromStoredName(null))
        assertEquals(StudioWorkspacePreset.VECTOR_PRO, StudioWorkspacePreset.fromStoredName("UNKNOWN"))
    }

    @Test
    fun tabletContextualBarAndShortcutsDialog_updateLayerPresetAlignAndOpenShortcuts() {
        var preset by mutableStateOf(StudioWorkspacePreset.VECTOR_PRO)
        var layer by mutableStateOf(
            DesignLayer(id = "t_1", name = "Card", type = LayerType.RECTANGLE, x = 100f, y = 80f, width = 200f, height = 120f, rotation = 0f, opacity = 1f)
        )
        var lastAlignment: LayerAlignment? = null
        var showShortcuts by mutableStateOf(false)

        composeRule.setContent {
            MyApplicationTheme {
                TabletContextualNumericBar(
                    workspacePreset = preset,
                    selectedLayer = layer,
                    postureInfo = StudioPostureInfo(FoldPosture.BOOK_VERTICAL, hingeSizeDp = 24f, isSeparating = true),
                    onSelectWorkspacePreset = { preset = it },
                    onUpdateLayer = { layer = it },
                    onAlignSelected = { lastAlignment = it },
                    onOpenShortcuts = { showShortcuts = true }
                )
                if (showShortcuts) {
                    KeyboardShortcutsDialog(onDismiss = { showShortcuts = false })
                }
            }
        }

        composeRule.onNodeWithTag("fold_posture_badge").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("workspace_preset_photo_retouch").performScrollTo().performClick()
        composeRule.onNodeWithTag("contextual_x_plus").performScrollTo().performClick()
        composeRule.onNodeWithTag("contextual_rot_plus").performScrollTo().performClick()
        composeRule.onNodeWithTag("contextual_align_center_h").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(StudioWorkspacePreset.PHOTO_RETOUCH, preset)
        assertEquals(110f, layer.x, 0.01f)
        assertEquals(15f, layer.rotation, 0.01f)
        assertEquals(LayerAlignment.CENTER_H, lastAlignment)

        composeRule.onNodeWithTag("open_shortcuts_sheet_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("keyboard_shortcuts_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("shortcuts_close_btn").performClick()
        composeRule.waitForIdle()
        assertFalse(showShortcuts)
    }

    @Test
    fun phoneThumbMiniInspectorPill_triggersColorOpacityRotateDuplicateAndEdit() {
        var layer by mutableStateOf(
            DesignLayer(id = "p_1", name = "Badge", type = LayerType.CIRCLE, opacity = 1f, rotation = 0f)
        )
        var colorOpened = false
        var duplicated = false
        var fullInspectorOpened = false

        composeRule.setContent {
            MyApplicationTheme {
                PhoneThumbMiniInspectorPill(
                    layer = layer,
                    onOpenColorPicker = { colorOpened = true },
                    onUpdateLayer = { layer = it },
                    onDuplicate = { duplicated = true },
                    onOpenFullInspector = { fullInspectorOpened = true }
                )
            }
        }

        composeRule.onNodeWithTag("mini_inspector_color_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("mini_inspector_opacity_minus").performScrollTo().performClick()
        composeRule.onNodeWithTag("mini_inspector_rotate_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("mini_inspector_duplicate_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("mini_inspector_edit_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(colorOpened)
        assertEquals(0.9f, layer.opacity, 0.01f)
        assertEquals(15f, layer.rotation, 0.01f)
        assertTrue(duplicated)
        assertTrue(fullInspectorOpened)
    }

    @Test
    fun foldableHingeSplitLayoutAndDualDock_respectBookAndTabletopHinges() {
        var posture by mutableStateOf(
            StudioPostureInfo(FoldPosture.BOOK_VERTICAL, hingeSizeDp = 24f, isSeparating = true)
        )

        composeRule.setContent {
            MyApplicationTheme {
                FoldableHingeSplitLayout(
                    postureInfo = posture,
                    canvasPane = { Text("Primary Canvas Pane") },
                    studioDockPane = {
                        DualTabbedStudioDock(
                            layersContent = { Text("Layers Panel Body") },
                            inspectorContent = { Text("Inspector Panel Body") },
                            initialTab = 1
                        )
                    }
                )
            }
        }

        composeRule.onNodeWithTag("foldable_book_split_layout").assertIsDisplayed()
        composeRule.onNodeWithTag("foldable_hinge_spacer").assertIsDisplayed()
        composeRule.onNodeWithText("Inspector Panel Body").assertIsDisplayed()

        // Flip to Layers tab on the secondary foldable display segment
        composeRule.onNodeWithTag("dual_dock_tab_layers").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Layers Panel Body").assertIsDisplayed()

        // Switch dynamically to Tabletop Flex posture
        posture = StudioPostureInfo(FoldPosture.TABLETOP_HORIZONTAL, hingeSizeDp = 18f, isSeparating = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("foldable_tabletop_split_layout").assertIsDisplayed()
        composeRule.onNodeWithTag("foldable_hinge_spacer").assertIsDisplayed()
    }
}
