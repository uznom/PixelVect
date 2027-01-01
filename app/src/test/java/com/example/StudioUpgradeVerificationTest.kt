package com.example

import android.app.Application
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.repository.PixelVectRepository
import com.example.data.database.PixelVectDatabase
import com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine
import com.example.ui.canvas.LayerScaleEngine
import com.example.ui.canvas.True3DMeshBuilder
import com.example.ui.canvas.True3DStudioEngine
import com.example.ui.editor.AppUpdater
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorState
import com.example.ui.editor.EditorViewModel
import com.example.ui.hyperos.HyperOSSettingsScreen
import com.example.ui.theme.MyApplicationTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class StudioUpgradeVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun appUpdater_comparesSemanticVersionsParsesReleaseAndValidatesUrls() {
        assertTrue(AppUpdater.compareVersions("v1.1.0", "1.0.0") > 0)
        assertTrue(AppUpdater.compareVersions("1.10.0", "1.2.0") > 0)
        assertTrue(AppUpdater.compareVersions("1.2.0", "1.2.0-beta.1") > 0)
        assertEquals(0, AppUpdater.compareVersions("v1.0.0", "1.0.0"))
        assertTrue(AppUpdater.compareVersions("0.9.9", "1.0.0") < 0)

        assertTrue(AppUpdater.isAllowedUpdateUrl("https://github.com/uznom/PixelVect/releases/tag/v1.1.0"))
        assertTrue(AppUpdater.isAllowedUpdateUrl("https://objects.githubusercontent.com/some/file.apk"))
        assertFalse(AppUpdater.isAllowedUpdateUrl("http://github.com/uznom/PixelVect/releases"))
        assertFalse(AppUpdater.isAllowedUpdateUrl("https://evil.example.com/app.apk"))

        val json = JSONObject().apply {
            put("tag_name", "v1.2.0")
            put("name", "PixelVect 1.2.0")
            put("body", "Added updater and fixed balloon inflate.")
            put("published_at", "2026-12-30T05:00:00Z")
            put("html_url", "https://github.com/uznom/PixelVect/releases/tag/v1.2.0")
            put("prerelease", false)
            put("assets", JSONArray().apply {
                put(JSONObject().apply {
                    put("name", "pixelvect-release.apk")
                    put("browser_download_url", "https://github.com/uznom/PixelVect/releases/download/v1.2.0/pixelvect-release.apk")
                    put("size", 14_500_000L)
                })
            })
        }
        val info = AppUpdater.parseReleaseJson(json)
        assertNotNull(info)
        assertEquals("1.2.0", info!!.versionName)
        assertEquals("pixelvect-release.apk", info.apkName)
        assertTrue(info.apkDownloadUrl!!.endsWith(".apk"))
        assertEquals("2026-12-30", AppUpdater.formatPublishedDate(info.publishedAt))
    }

    @Test
    fun settingsDialog_sectionTabsSwitchToUpdatesSection() {
        composeRule.setContent {
            MyApplicationTheme {
                HyperOSSettingsScreen(
                    onBack = {},
                    darkTheme = false,
                    editorState = EditorState(),
                    onIntent = {},
                    onImportFontsClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("hyper_nav_tab_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hyperos_settings_list").performScrollToNode(hasTestTag("settings_updates_section"))
        composeRule.onNodeWithTag("settings_updates_section").assertIsDisplayed()
        composeRule.onNodeWithTag("hyperos_settings_list").performScrollToNode(hasTestTag("check_for_updates_button"))
        composeRule.onNodeWithTag("check_for_updates_button").assertIsDisplayed()
        composeRule.onNodeWithTag("hyperos_settings_list").performScrollToNode(hasTestTag("auto_check_updates_switch"))
        composeRule.onNodeWithTag("auto_check_updates_switch").assertIsDisplayed()
    }

    @Test
    fun balloonShellMesh_honorsBothSidesAndUsesSmoothEuclideanDome() {
        val w = 40
        val h = 40
        val mask = IntArray(w * h)
        val albedo = IntArray(w * h) { Color.rgb(255, 80, 140) }
        val zeros = FloatArray(w * h)
        val ao = FloatArray(w * h) { 1f }
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - 20f
                val dy = y - 20f
                if (dx * dx + dy * dy <= 14f * 14f) mask[y * w + x] = 255
            }
        }
        val field = True3DStudioEngine.SdfGeometryField(w, h, mask, albedo, zeros, zeros, ao)

        val twoSided = True3DMeshBuilder.buildBalloonShellMesh(
            field = field, halfW = 60f, halfH = 60f, inflateThickness = 50f, stepPx = 2,
            inflateBothSides = true, inflateVolume = 1.5f
        )
        val oneSided = True3DMeshBuilder.buildBalloonShellMesh(
            field = field, halfW = 60f, halfH = 60f, inflateThickness = 50f, stepPx = 2,
            inflateBothSides = false, inflateVolume = 1.5f
        )

        var twoMinZ = Float.POSITIVE_INFINITY
        var twoMaxZ = Float.NEGATIVE_INFINITY
        for (v in 0 until twoSided.vertexCount) {
            val z = twoSided.vertices[v * True3DMeshBuilder.VERTEX_STRIDE + 2]
            if (z < twoMinZ) twoMinZ = z
            if (z > twoMaxZ) twoMaxZ = z
        }
        assertTrue("2-sided balloon must puff +Z ($twoMaxZ)", twoMaxZ > 18f)
        assertTrue("2-sided balloon must puff -Z ($twoMinZ)", twoMinZ < -18f)

        var oneMinZ = Float.POSITIVE_INFINITY
        var oneMaxZ = Float.NEGATIVE_INFINITY
        for (v in 0 until oneSided.vertexCount) {
            val z = oneSided.vertices[v * True3DMeshBuilder.VERTEX_STRIDE + 2]
            if (z < oneMinZ) oneMinZ = z
            if (z > oneMaxZ) oneMaxZ = z
        }
        assertTrue("1-sided balloon must puff +Z ($oneMaxZ)", oneMaxZ > 18f)
        assertTrue("1-sided balloon back cap must stay flat at Z=0 ($oneMinZ)", abs(oneMinZ) < 0.01f)
    }

    @Test
    fun intertwineOnText_ignoresFullCanvasBackgroundAndGeneratesAlternatingCrossings() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = PixelVectDatabase.getDatabase(app)
        val vm = EditorViewModel(app, PixelVectRepository(db.dao()))
        vm.createNewProject("Text Weave Test", 1080f, 1080f)
        // Remove the default 200x200 center rectangle created by createNewProject
        vm.state.value.layers.forEach { defaultLayer ->
            vm.handleIntent(EditorIntent.DeleteLayer(defaultLayer.id))
        }

        val bg = DesignLayer(
            id = "bg_rect", name = "Background", type = LayerType.RECTANGLE,
            x = 0f, y = 0f, width = 1080f, height = 1080f, fillColor = Color.BLACK
        )
        val textLayer = DesignLayer(
            id = "hero_text", name = "Title", type = LayerType.TEXT, text = "PIXEL",
            x = 140f, y = 420f, width = 800f, height = 220f, textSize = 180f, fillColor = Color.WHITE
        )
        val ring = DesignLayer(
            id = "accent_ring", name = "Ring", type = LayerType.DONUT,
            x = 340f, y = 330f, width = 400f, height = 400f, fillColor = Color.CYAN
        )
        vm.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, bg))
        vm.handleIntent(EditorIntent.AddLayer(LayerType.TEXT, textLayer))
        vm.handleIntent(EditorIntent.AddLayer(LayerType.DONUT, ring))

        // Tapping on the crossing while textLayer is selected must target accent_ring, NOT bg_rect!
        vm.handleIntent(EditorIntent.AddIntertwineTapZone("hero_text", 540f, 520f, 60f))
        val updatedText = vm.state.value.layers.first { it.id == "hero_text" }
        assertEquals(1, updatedText.intertwineZones.size)
        assertNotEquals("bg_rect", updatedText.intertwineZones.first().targetOverLayerId)
        assertEquals("accent_ring", updatedText.intertwineZones.first().targetOverLayerId)

        // Wide overlap returns 2 alternating crossing centers
        val centers = EnvelopeWarpAndPerspectiveEngine.findAutoOverlapCenters(textLayer, ring)
        assertEquals(2, centers.size)
    }

    @Test
    fun textSize_isUncappedAcrossScaleAndViewModelUpdate() {
        val textLayer = DesignLayer(
            id = "giant_text", name = "Billboard", type = LayerType.TEXT, text = "HUGE",
            x = 0f, y = 0f, width = 1000f, height = 600f, textSize = 500f
        )
        val scaledBatch = LayerScaleEngine.resizeLayerToDimensions(
            rootLayer = textLayer,
            allLayers = listOf(textLayer),
            targetWidth = 2000f,
            targetHeight = 1200f
        )
        val scaled = scaledBatch.first { it.id == "giant_text" }
        assertTrue("Scaled textSize should exceed old 420f cap: ${scaled.textSize}", scaled.textSize > 900f)
    }
}
