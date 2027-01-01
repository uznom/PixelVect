package com.example

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.model.ArtboardMotionTimeline
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.MotionEasing
import com.example.data.model.MotionProperty
import com.example.data.model.MotionTimelineEngine
import com.example.data.model.StudioBrandKit
import com.example.ui.editor.BrandKitManagerDialog
import com.example.ui.editor.ExportDialog
import com.example.ui.editor.LayeredPsdCodec
import com.example.ui.editor.MotionTimelineDrawer
import com.example.ui.editor.PrePressPreflightEngine
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Stage7PrePressAndMotionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun prePressPreflight_detectsRichBlackOverTacAndWhitePasses() {
        val richBlack = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(0, 0, 0))
        }
        val (proofedBlack, blackReport) = PrePressPreflightEngine.analyzeAndSoftProof(
            source = richBlack,
            layers = emptyList(),
            targetDpi = 300,
            tacLimitPercent = 300f,
            applySoftProof = true,
            highlightOverTac = true
        )
        assertTrue("Expected rich black TAC > 300%, got ${blackReport.maxTacPercent}", blackReport.maxTacPercent > 300f)
        assertTrue("Expected over-limit pixels > 0.9, got ${blackReport.overLimitPixelRatio}", blackReport.overLimitPixelRatio > 0.9f)
        assertFalse(blackReport.passed)
        val flaggedPx = proofedBlack.getPixel(8, 8)
        assertTrue("Expected vivid magenta overlay red channel", Color.red(flaggedPx) > 180)
        assertTrue("Expected vivid magenta overlay blue channel", Color.blue(flaggedPx) > 60)
        richBlack.recycle()
        proofedBlack.recycle()

        val pureWhite = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val scaledImageLayer = DesignLayer(
            id = "img_1",
            name = "Hero Photo",
            type = LayerType.IMAGE,
            scaleX = 2.4f,
            scaleY = 2.4f,
            visible = true
        )
        val (whiteOut, whiteOkReport) = PrePressPreflightEngine.analyzeAndSoftProof(
            source = pureWhite,
            layers = emptyList(),
            targetDpi = 300,
            tacLimitPercent = 300f
        )
        assertTrue("Pure white should pass TAC check", whiteOkReport.passed)
        assertEquals(0f, whiteOkReport.overLimitPixelRatio, 0.001f)
        whiteOut.recycle()

        val (whiteOut2, lowDpiReport) = PrePressPreflightEngine.analyzeAndSoftProof(
            source = pureWhite,
            layers = listOf(scaledImageLayer),
            targetDpi = 300,
            tacLimitPercent = 300f
        )
        assertFalse("Scaled-up raster layer should trigger low-DPI warning", lowDpiReport.passed)
        assertEquals(listOf("Hero Photo"), lowDpiReport.lowDpiImageLayerNames)
        pureWhite.recycle()
        whiteOut2.recycle()

        val neonGreen = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(0, 255, 110))
        }
        val (neonOut, neonReport) = PrePressPreflightEngine.analyzeAndSoftProof(source = neonGreen)
        assertTrue("Neon green should register out-of-gamut pixels", neonReport.outOfGamutPixelRatio > 0.5f)
        neonGreen.recycle()
        neonOut.recycle()
    }

    @Test
    fun layeredPsdCodec_writesValidPsdHeaderWithMultipleNamedLayers() {
        val context = RuntimeEnvironment.getApplication()
        val layers = listOf(
            DesignLayer(
                id = "l1",
                name = "Hero Card",
                type = LayerType.RECTANGLE,
                x = 10f,
                y = 10f,
                width = 40f,
                height = 40f,
                fillColor = Color.BLUE
            ),
            DesignLayer(
                id = "l2",
                name = "Headline",
                type = LayerType.TEXT,
                x = 16f,
                y = 20f,
                text = "PIXELVECT",
                fillColor = Color.RED
            )
        )
        val composite = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val psdBytes = LayeredPsdCodec.encodeLayeredPsd(
            context = context,
            artboardWidth = 64f,
            artboardHeight = 64f,
            outputWidth = 32,
            outputHeight = 32,
            layers = layers,
            compositeBitmap = composite
        )
        composite.recycle()

        assertTrue("PSD header magic 8BPS v1 must be valid", LayeredPsdCodec.isValidPsdHeader(psdBytes))
        // Tight bounding-box cropping keeps composite RGBA planes + cropped layer planes smaller than full-canvas layers
        assertTrue("PSD payload should contain composite planes and cropped layers", psdBytes.size > (32 * 32 * 4))
        assertTrue("Cropped PSD should be smaller than uncropped full-canvas layers", psdBytes.size < (32 * 32 * 4 * 3))
        val ascii = String(psdBytes, Charsets.ISO_8859_1)
        assertTrue("PSD must embed 8BIM normal layer markers", ascii.contains("8BIMnorm"))
        assertTrue("PSD must embed Unicode luni block", ascii.contains("8BIMluni"))
        assertTrue("PSD must embed first layer name", ascii.contains("Hero Card"))
        assertTrue("PSD must embed second layer name", ascii.contains("Headline"))
    }

    @Test
    fun motionTimelineEngine_cubicBezierInterpolationAndJsonRoundTrip() {
        assertEquals(0f, MotionTimelineEngine.evaluateCubicBezier(0f, 0.42f, 0f, 0.58f, 1f), 0.0001f)
        assertEquals(1f, MotionTimelineEngine.evaluateCubicBezier(1f, 0.42f, 0f, 0.58f, 1f), 0.0001f)
        val midEase = MotionTimelineEngine.evaluateCubicBezier(0.5f, 0.42f, 0f, 0.58f, 1f)
        assertEquals(0.5f, midEase, 0.02f)
        val overshootMid = MotionTimelineEngine.evaluateCubicBezier(
            0.65f,
            MotionEasing.OVERSHOOT.x1,
            MotionEasing.OVERSHOOT.y1,
            MotionEasing.OVERSHOOT.x2,
            MotionEasing.OVERSHOOT.y2
        )
        assertTrue("Spring Pop easing should overshoot > 1.0, got $overshootMid", overshootMid > 1.0f)

        val baseLayer = DesignLayer(
            id = "anim_1",
            name = "Logo",
            type = LayerType.RECTANGLE,
            x = 100f,
            y = 100f,
            rotation = 0f,
            scaleX = 1f,
            scaleY = 1f,
            opacity = 0.2f
        )
        var timeline = ArtboardMotionTimeline(durationMs = 2000, fps = 12, loop = true)
        timeline = MotionTimelineEngine.upsertKeyframe(timeline, baseLayer, MotionProperty.POS_X, 0, MotionEasing.LINEAR)
        timeline = MotionTimelineEngine.upsertKeyframe(timeline, baseLayer.copy(x = 300f), MotionProperty.POS_X, 2000, MotionEasing.LINEAR)
        timeline = MotionTimelineEngine.upsertKeyframe(timeline, baseLayer, MotionProperty.ROTATION, 0, MotionEasing.LINEAR)
        timeline = MotionTimelineEngine.upsertKeyframe(timeline, baseLayer.copy(rotation = 180f), MotionProperty.ROTATION, 2000, MotionEasing.LINEAR)
        timeline = MotionTimelineEngine.upsertKeyframe(timeline, baseLayer, MotionProperty.OPACITY, 0, MotionEasing.LINEAR)
        timeline = MotionTimelineEngine.upsertKeyframe(timeline, baseLayer.copy(opacity = 1.0f), MotionProperty.OPACITY, 2000, MotionEasing.LINEAR)

        val evaluated = MotionTimelineEngine.evaluateLayersAtTime(listOf(baseLayer), timeline, 1000).first()
        assertEquals(200f, evaluated.x, 1.5f)
        assertEquals(90f, evaluated.rotation, 1.5f)
        assertEquals(0.6f, evaluated.opacity, 0.02f)
        // Original base layer must remain untouched
        assertEquals(100f, baseLayer.x, 0.001f)

        val timestamps = MotionTimelineEngine.sampleFrameTimestamps(timeline)
        assertEquals(24, timestamps.size)
        assertEquals(0, timestamps.first())
        assertEquals(2000, timestamps.last())

        val restored = ArtboardMotionTimeline.fromJson(timeline.toJson())
        assertEquals(timeline.durationMs, restored.durationMs)
        assertEquals(timeline.fps, restored.fps)
        assertEquals(timeline.tracks.size, restored.tracks.size)
        assertEquals(2, restored.tracks.first().keyframes.size)
    }

    @Test
    fun studioBrandKit_extractFromProjectAndJsonRoundTrip() {
        val layers = listOf(
            DesignLayer(id = "1", name = "Card", type = LayerType.RECTANGLE, fillColor = 0xFF1E88E5.toInt(), strokeColor = 0xFFFFB300.toInt(), strokeWidth = 4f),
            DesignLayer(id = "2", name = "Title", type = LayerType.TEXT, fillColor = 0xFF111111.toInt(), fontName = "Space Grotesk")
        )
        val extracted = StudioBrandKit.extractFromProject("Summer Launch", layers)
        assertEquals("Summer Launch Brand Kit", extracted.name)
        assertTrue(extracted.colors.contains(0xFF1E88E5.toInt()))
        assertTrue(extracted.colors.contains(0xFFFFB300.toInt()))
        assertTrue(extracted.fontNames.contains("Space Grotesk"))

        val encoded = StudioBrandKit.encodeList(listOf(extracted))
        val decoded = StudioBrandKit.decodeList(encoded)
        assertEquals(1, decoded.size)
        assertEquals(extracted.name, decoded.first().name)
        assertEquals(extracted.colors, decoded.first().colors)
        assertEquals(extracted.fontNames, decoded.first().fontNames)

        assertTrue(StudioBrandKit.decodeList(null).size >= 2)
    }

    @Test
    fun motionTimelineDrawer_interactiveKeyframingAndControls() {
        val layer = DesignLayer(id = "hero", name = "Hero", type = LayerType.RECTANGLE, x = 120f, rotation = 30f)
        var timeline by mutableStateOf(ArtboardMotionTimeline())
        var playhead by mutableIntStateOf(500)
        var isPlaying by mutableStateOf(false)
        var exportGifClicks = 0

        composeRule.setContent {
            MyApplicationTheme {
                MotionTimelineDrawer(
                    timeline = timeline,
                    playheadMs = playhead,
                    isPlaying = isPlaying,
                    selectedLayer = layer,
                    onPlayheadChange = { playhead = it },
                    onTogglePlaying = { isPlaying = !isPlaying },
                    onUpdateTimeline = { timeline = it },
                    onExportMotionGif = { exportGifClicks++ },
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithTag("motion_timeline_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("motion_prop_rotation").performScrollTo().performClick()
        composeRule.onNodeWithTag("motion_easing_overshoot").performScrollTo().performClick()
        composeRule.onNodeWithTag("motion_add_keyframe_btn").performClick()

        assertTrue(timeline.hasKeyframes)
        assertEquals(MotionProperty.ROTATION, timeline.tracks.first().property)
        assertEquals(MotionEasing.OVERSHOOT, timeline.tracks.first().keyframes.first().easing)

        composeRule.onNodeWithTag("motion_export_gif_btn").performClick()
        assertEquals(1, exportGifClicks)

        composeRule.onNodeWithTag("motion_play_btn").performClick()
        assertTrue(isPlaying)
    }

    @Test
    fun brandKitManagerDialog_extractApplySwatchAndDelete() {
        var kits by mutableStateOf(StudioBrandKit.builtInStarterKits())
        var appliedColor = 0
        val layers = listOf(DesignLayer(id = "a", name = "Accent", type = LayerType.RECTANGLE, fillColor = 0xFF009688.toInt()))

        composeRule.setContent {
            MyApplicationTheme {
                BrandKitManagerDialog(
                    kits = kits,
                    projectName = "Brand Demo",
                    layers = layers,
                    onSaveKit = { kits = listOf(it) + kits },
                    onDeleteKit = { id -> kits = kits.filterNot { it.id == id } },
                    onApplySwatchColor = { appliedColor = it },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("brand_kit_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("brand_kit_extract_btn").performClick()
        assertEquals(3, kits.size)

        composeRule.onNodeWithTag("brand_kit_swatch_kit_editorial_indigo_0").performClick()
        assertEquals(0xFF1E2A78.toInt(), appliedColor)

        composeRule.onNodeWithTag("brand_kit_delete_kit_editorial_indigo").performClick()
        assertFalse(kits.any { it.id == "kit_editorial_indigo" })
    }

    @Test
    fun exportDialog_supportsPsdFormatAndLiveTacPreflightCard() {
        val richBlackLayer = DesignLayer(
            id = "bg_black",
            name = "Dark Print Panel",
            type = LayerType.RECTANGLE,
            x = 0f,
            y = 0f,
            width = 120f,
            height = 120f,
            fillColor = Color.BLACK
        )

        composeRule.setContent {
            MyApplicationTheme {
                ExportDialog(
                    layers = listOf(richBlackLayer),
                    artboardWidth = 120f,
                    artboardHeight = 120f,
                    artboardColor = Color.BLACK,
                    projectName = "PrePress Test",
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("export_format_psd").performScrollTo().performClick()
        composeRule.onNodeWithTag("export_format_pdf").performScrollTo().performClick()
        composeRule.onNodeWithTag("export_advanced_options_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("export_tac_check_switch").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("export_preflight_report_card")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("export_preflight_report_card").performScrollTo().assertIsDisplayed()
    }
}
