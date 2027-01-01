package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.example.data.database.ProjectEntity
import com.example.ui.editor.ProjectBrowserPanel
import com.example.ui.hyperos.HyperOSSettingsScreen
import com.example.ui.theme.HyperOSTheme
import com.example.ui.theme.ScalableStudioProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.Calendar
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
class HyperOSScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleHomeProjects(): List<ProjectEntity> {
        val cal = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 1, 1, 39, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return listOf(
            ProjectEntity(
                id = "hp1",
                name = "New Project Design",
                modifiedAt = cal.timeInMillis,
                createdAt = cal.timeInMillis,
                widthPx = 800f,
                heightPx = 1000f,
                thumbnailPath = null,
                layersJson = "[]"
            )
        )
    }

    @Test
    fun hyperos_01_settings_light() {
        composeRule.setContent {
            HyperOSSettingsScreen(
                onBack = {},
                darkTheme = false
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hyperos_settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("hyper_floating_nav_bar").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/hyperos_01_settings_light.png"
        )
    }

    @Test
    fun hyperos_02_settings_dark_oled() {
        composeRule.setContent {
            HyperOSSettingsScreen(
                onBack = {},
                darkTheme = true
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hyperos_settings_screen").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/hyperos_02_settings_dark_oled.png"
        )
    }

    @Test
    fun hyperos_03_floating_bottom_sheet_dark() {
        composeRule.setContent {
            HyperOSSettingsScreen(
                onBack = {},
                darkTheme = true,
                initialSheetPreview = true
            )
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/hyperos_03_floating_sheet_dark.png"
        )
    }

    @Test
    fun hyperos_04_interactions_and_back() {
        var backed = false
        composeRule.setContent {
            HyperOSSettingsScreen(
                onBack = { backed = true },
                darkTheme = false
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hyper_nav_tab_canvas").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hyperos_switch_grid").performClick()
        composeRule.onNodeWithTag("hyperos_back_button").performClick()
        assertTrue(backed)
    }

    @Test
    fun hyperos_05_home_light() {
        val projects = sampleHomeProjects()
        composeRule.setContent {
            HyperOSTheme(darkTheme = false) {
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
        composeRule.onNodeWithTag("browser_settings_button").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/hyperos_05_home_light.png"
        )
    }

    @Test
    fun hyperos_06_home_dark_oled() {
        val projects = sampleHomeProjects()
        composeRule.setContent {
            HyperOSTheme(darkTheme = true) {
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
        composeRule.onNodeWithTag("browser_fab_menu_toggle").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/hyperos_06_home_dark_oled.png"
        )
    }

    @Test
    fun hyperos_07_home_fab_menu_dark() {
        val projects = sampleHomeProjects()
        composeRule.setContent {
            HyperOSTheme(darkTheme = true) {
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
        composeRule.onNodeWithTag("browser_fab_menu_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fab_menu_new_canvas").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/hyperos_07_home_fab_menu_dark.png"
        )
    }
}
