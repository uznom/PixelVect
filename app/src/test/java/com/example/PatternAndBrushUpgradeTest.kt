package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.database.CustomBrushEntity
import com.example.data.model.CustomBrushPreset
import com.example.data.model.CustomPatternPreset
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.SeamlessPatternLayout
import com.example.data.model.defaultCustomBrushPresets
import com.example.data.model.defaultCustomPatternPresets
import com.example.data.model.encodePatternTileLayersJson
import com.example.ui.canvas.CustomBrushAndPatternEngine
import com.example.ui.editor.CustomBrushStudioSheet
import com.example.ui.editor.IllustratorGeometryEngine
import com.example.ui.editor.PatternMakerSheet
import com.example.ui.editor.smoothPathNodes
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PatternAndBrushUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun makeBitmapSeamless_matchesOppositeEdgesSmoothly() {
        val w = 64
        val h = 64
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val r = (x * 4).coerceIn(0, 255)
                val g = (y * 4).coerceIn(0, 255)
                val b = ((x + y) * 2).coerceIn(0, 255)
                src.setPixel(x, y, Color.argb(255, r, g, b))
            }
        }

        val seamless = CustomBrushAndPatternEngine.makeBitmapSeamless(src, blendRatio = 0.28f)
        assertEquals(w, seamless.width)
        assertEquals(h, seamless.height)

        var maxHorizSeamDiff = 0
        for (y in 0 until h) {
            val left = seamless.getPixel(0, y)
            val right = seamless.getPixel(w - 1, y)
            val diff = abs(Color.red(left) - Color.red(right)) +
                abs(Color.green(left) - Color.green(right)) +
                abs(Color.blue(left) - Color.blue(right))
            if (diff > maxHorizSeamDiff) maxHorizSeamDiff = diff
        }
        var maxVertSeamDiff = 0
        for (x in 0 until w) {
            val top = seamless.getPixel(x, 0)
            val bot = seamless.getPixel(x, h - 1)
            val diff = abs(Color.red(top) - Color.red(bot)) +
                abs(Color.green(top) - Color.green(bot)) +
                abs(Color.blue(top) - Color.blue(bot))
            if (diff > maxVertSeamDiff) maxVertSeamDiff = diff
        }
        assertTrue("Expected seamless horizontal seam diff <= 24, got $maxHorizSeamDiff", maxHorizSeamDiff <= 24)
        assertTrue("Expected seamless vertical seam diff <= 24, got $maxVertSeamDiff", maxVertSeamDiff <= 24)

        src.recycle()
        seamless.recycle()
    }

    @Test
    fun mirrorPatternLayout_rendersSeamlessSymmetricalSuperTile() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val tile = listOf(
            DesignLayer(
                id = "asym_triangle",
                name = "Corner Triangle",
                type = LayerType.TRIANGLE,
                x = 12f,
                y = 10f,
                width = 48f,
                height = 48f,
                fillColor = Color.MAGENTA
            )
        )
        val superTile = CustomBrushAndPatternEngine.renderSeamlessSuperTileBitmap(
            context = app,
            layout = SeamlessPatternLayout.MIRROR,
            tileLayers = tile,
            tileWidth = 96f,
            tileHeight = 96f,
            spacingX = 0f,
            spacingY = 0f,
            backgroundColor = Color.WHITE
        )
        assertEquals(192, superTile.width)
        assertEquals(192, superTile.height)

        // Left edge must mirror right edge and top edge must mirror bottom edge
        var edgeMismatches = 0
        for (y in 0 until superTile.height) {
            if (superTile.getPixel(0, y) != superTile.getPixel(superTile.width - 1, y)) edgeMismatches++
        }
        for (x in 0 until superTile.width) {
            if (superTile.getPixel(x, 0) != superTile.getPixel(x, superTile.height - 1)) edgeMismatches++
        }
        assertEquals("Mirror 2x2 super-tile edges must match symmetrically", 0, edgeMismatches)
        superTile.recycle()
    }

    @Test
    fun buildPatternPresetFromSvgXml_normalizesVectorLayersInsideTile() {
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200">
              <rect x="20" y="20" width="80" height="80" fill="#FF5722"/>
              <circle cx="140" cy="140" r="35" fill="#009688"/>
            </svg>
        """.trimIndent()
        val base = CustomPatternPreset(name = "My SVG", tileWidth = 240f, tileHeight = 240f)
        val result = CustomBrushAndPatternEngine.buildPatternPresetFromSvgXml(svg, base, fitCover = false, replaceExisting = true)
        assertNotNull(result)
        val layers = result!!.decodeTileLayers()
        assertEquals(2, layers.size)
        layers.forEach { layer ->
            assertTrue("Layer x inside tile: ${layer.x}", layer.x >= 0f && layer.x + layer.width <= 241f)
            assertTrue("Layer y inside tile: ${layer.y}", layer.y >= 0f && layer.y + layer.height <= 241f)
            assertTrue("Nested pattern must be disabled inside tile", !layer.customPatternEnabled)
        }
    }

    @Test
    fun customBrushPreset_persistsStrokeSmoothingAcrossJsonAndEntity() {
        val preset = CustomBrushPreset(
            name = "Silky Liner",
            strokeSmoothing = 0.92f
        )
        val json = preset.toJson()
        val parsed = CustomBrushPreset.fromJson(json)
        assertEquals(0.92f, parsed.strokeSmoothing, 0.001f)

        val entity = CustomBrushEntity.fromPreset(preset)
        val roundTripped = entity.toPreset()
        assertEquals(0.92f, roundTripped.strokeSmoothing, 0.001f)
    }

    @Test
    fun smoothBrushStroke_reducesJitterAndGeneratesCubicHandles() {
        val jagged = (0..18).map { i ->
            val x = i * 16f
            val y = 100f + if (i % 2 == 0) 22f else -22f
            x to y
        }
        val smoothedPts = IllustratorGeometryEngine.smoothFreehandPolyline(jagged, smoothing = 0.92f, closed = false)
        val rawOscillation = jagged.zipWithNext { a, b -> abs(b.second - a.second) }.average()
        val smoothOscillation = smoothedPts.zipWithNext { a, b -> abs(b.second - a.second) }.average()
        assertTrue(
            "Smoothed oscillation ($smoothOscillation) should be much smaller than raw ($rawOscillation)",
            smoothOscillation < rawOscillation * 0.55
        )

        val rawNodes = smoothedPts.mapIndexed { idx, (px, py) ->
            com.example.data.model.PathShapeNode(px, py, px, py, px, py, isSmooth = true, isMoveTo = idx == 0)
        }
        val bezierNodes = smoothPathNodes(rawNodes, closed = false, tension = 0.25f)
        val mid = bezierNodes[bezierNodes.size / 2]
        val hasRealHandles = abs(mid.cp2x - mid.x) > 0.5f || abs(mid.cp2y - mid.y) > 0.5f
        assertTrue("Smoothed brush stroke must generate real cubic Bezier handles", hasRealHandles)
    }

    @Test
    fun patternMakerSheet_displaysImportPngSvgAndSeamlessControls() {
        val presets = defaultCustomPatternPresets()
        composeRule.setContent {
            MyApplicationTheme {
                PatternMakerSheet(
                    presets = presets,
                    selectedLayers = emptyList(),
                    onSavePattern = {},
                    onDeletePattern = {},
                    onApplyAsLayerFill = {},
                    onApplyToCanvas = {},
                    onClearFillFromSelected = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("pattern_import_image_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("pattern_import_svg_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("pattern_seam_offset_chip").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("pattern_tile_grid_chip").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("pattern_make_seamless_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("pattern_layout_mirror").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("pattern_auto_seamless_switch").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun customBrushStudioSheet_displaysSmoothStrokeSliderAndPresets() {
        val presets = defaultCustomBrushPresets()
        composeRule.setContent {
            MyApplicationTheme {
                CustomBrushStudioSheet(
                    presets = presets,
                    activeBrushId = presets.first().id,
                    selectedLayer = null,
                    onSavePreset = {},
                    onDeletePreset = {},
                    onApplyToSelected = {},
                    onDrawWithBrush = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("brush_slider_smoothing").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("brush_smooth_preset_ultra").performScrollTo().assertIsDisplayed().performClick()
    }
}
