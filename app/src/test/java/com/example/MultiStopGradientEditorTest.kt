package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.GradientStop
import com.example.data.model.LayerType
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.ToolType
import com.example.ui.editor.MultiStopGradientEditor
import com.example.ui.editor.applyGraphicStyle
import com.example.ui.editor.evaluateMidpointCurve
import com.example.ui.editor.expandGradientStopsWithMidpoints
import com.example.ui.editor.extractGraphicStyle
import com.example.ui.editor.generateSVGString
import com.example.ui.editor.sampleGradientColorAt
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class MultiStopGradientEditorTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun midpointCurveAndSamplingRespectColorHintMath() {
        // At t == midpoint, the blend reaches exactly 0.5
        assertEquals(0.5f, evaluateMidpointCurve(0.25f, 0.25f), 0.005f)
        assertEquals(0.5f, evaluateMidpointCurve(0.75f, 0.75f), 0.005f)
        assertEquals(0.5f, evaluateMidpointCurve(0.5f, 0.5f), 0.001f)

        // With midpoint = 0.2f (shifted left), at offset 0.5f the blend is already heavily toward stop B (Blue)
        val stopsEarly = listOf(
            GradientStop(0f, Color.RED, midpoint = 0.2f),
            GradientStop(1f, Color.BLUE, midpoint = 0.5f)
        )
        val stopsLate = listOf(
            GradientStop(0f, Color.RED, midpoint = 0.8f),
            GradientStop(1f, Color.BLUE, midpoint = 0.5f)
        )

        val midEarly = sampleGradientColorAt(stopsEarly, 0.5f)
        val midLate = sampleGradientColorAt(stopsLate, 0.5f)
        assertTrue("Early midpoint should have much more Blue at 50%", Color.blue(midEarly) > Color.red(midEarly))
        assertTrue("Late midpoint should have much more Red at 50%", Color.red(midLate) > Color.blue(midLate))

        // Expanded stop list is monotonically increasing and inserts intermediate samples for skewed midpoints
        val expanded = expandGradientStopsWithMidpoints(stopsEarly, samplesPerAdjustedSegment = 8)
        assertTrue("Skewed midpoint should expand beyond 2 stops", expanded.size >= 9)
        assertEquals(0f, expanded.first().first, 0.001f)
        assertEquals(1f, expanded.last().first, 0.001f)
        for (i in 1 until expanded.size) {
            assertTrue("Offsets must be strictly non-decreasing", expanded[i].first >= expanded[i - 1].first)
        }
    }

    @Test
    fun designLayerAndGraphicStyleRoundTripMidpointsAndFocalGeometry() {
        val original = DesignLayer(
            id = "grad-1",
            name = "Radial Hero",
            type = LayerType.RECTANGLE,
            fillEnabled = true,
            fillType = FillType.RADIAL_GRADIENT,
            fillGradientAngle = 125f,
            gradientCenterX = 0.25f,
            gradientCenterY = 0.75f,
            gradientRadiusScale = 0.92f,
            gradientStops = listOf(
                GradientStop(0f, 0xFFFF006E.toInt(), midpoint = 0.22f),
                GradientStop(0.55f, 0x80FFBE0B.toInt(), midpoint = 0.78f),
                GradientStop(1f, 0xFF3A86FF.toInt(), midpoint = 0.5f)
            )
        )

        val restored = DesignLayer.fromJson(original.toJson())
        assertEquals(FillType.RADIAL_GRADIENT, restored.fillType)
        assertEquals(0.25f, restored.gradientCenterX, 0.001f)
        assertEquals(0.75f, restored.gradientCenterY, 0.001f)
        assertEquals(0.92f, restored.gradientRadiusScale, 0.001f)
        assertEquals(3, restored.gradientStops.size)
        assertEquals(0.22f, restored.gradientStops[0].midpoint, 0.001f)
        assertEquals(0.78f, restored.gradientStops[1].midpoint, 0.001f)
        assertEquals(0x80, (restored.gradientStops[1].color ushr 24) and 0xFF)

        // Graphic Style copy/paste preserves midpoints and focal geometry
        val style = extractGraphicStyle(original)
        val pasted = applyGraphicStyle(
            DesignLayer(id = "target", name = "Target", type = LayerType.CIRCLE),
            style
        )
        assertEquals(0.25f, pasted.gradientCenterX, 0.001f)
        assertEquals(0.75f, pasted.gradientCenterY, 0.001f)
        assertEquals(0.92f, pasted.gradientRadiusScale, 0.001f)
        assertEquals(0.22f, pasted.gradientStops[0].midpoint, 0.001f)

        // Legacy stop JSON without "midpoint" defaults safely to 0.5f
        val legacyStop = GradientStop.fromJson(JSONObject().apply {
            put("offset", 0.4)
            put("color", Color.GREEN)
        })
        assertEquals(0.5f, legacyStop.midpoint, 0.001f)
    }

    @Test
    fun nativeCanvasRenderingReflectsLinearMidpointsRadialFocalAndSweepAngle() {
        val engine = VectorDrawingEngine(app)

        fun renderLayer(layer: DesignLayer): Bitmap {
            val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            engine.render(canvas, listOf(layer), emptySet(), 1f, ToolType.SELECT)
            return bmp
        }

        // 1. Linear midpoint shift (Red -> Blue horizontally)
        val linearEarly = DesignLayer(
            id = "lin-early",
            name = "Linear Early",
            type = LayerType.RECTANGLE,
            x = 0f, y = 0f, width = 200f, height = 200f,
            fillEnabled = true,
            fillType = FillType.LINEAR_GRADIENT,
            fillGradientAngle = 0f,
            gradientStops = listOf(
                GradientStop(0f, Color.RED, midpoint = 0.15f),
                GradientStop(1f, Color.BLUE, midpoint = 0.5f)
            )
        )
        val linearLate = linearEarly.copy(
            id = "lin-late",
            gradientStops = listOf(
                GradientStop(0f, Color.RED, midpoint = 0.85f),
                GradientStop(1f, Color.BLUE, midpoint = 0.5f)
            )
        )
        val pxEarly = renderLayer(linearEarly).getPixel(100, 100)
        val pxLate = renderLayer(linearLate).getPixel(100, 100)
        assertTrue("Midpoint 0.15 should push Blue past center", Color.blue(pxEarly) > Color.red(pxEarly))
        assertTrue("Midpoint 0.85 should keep Red past center", Color.red(pxLate) > Color.blue(pxLate))

        // 2. Radial focal center shift (White center -> Black edge)
        val radialLeft = DesignLayer(
            id = "rad-left",
            name = "Radial Left",
            type = LayerType.RECTANGLE,
            x = 0f, y = 0f, width = 200f, height = 200f,
            fillEnabled = true,
            fillType = FillType.RADIAL_GRADIENT,
            gradientCenterX = 0.2f,
            gradientCenterY = 0.5f,
            gradientRadiusScale = 0.4f,
            gradientStops = listOf(
                GradientStop(0f, Color.WHITE, 0.5f),
                GradientStop(1f, Color.BLACK, 0.5f)
            )
        )
        val radialBmp = renderLayer(radialLeft)
        val leftFocalBrightness = Color.red(radialBmp.getPixel(40, 100))
        val rightEdgeBrightness = Color.red(radialBmp.getPixel(170, 100))
        assertTrue(
            "Radial focal center at x=20% should be bright on left ($leftFocalBrightness) and dark on right ($rightEdgeBrightness)",
            leftFocalBrightness > 200 && rightEdgeBrightness < 40
        )

        // 3. Sweep gradient with rotation angle
        val sweep0 = DesignLayer(
            id = "sweep-0",
            name = "Sweep",
            type = LayerType.RECTANGLE,
            x = 0f, y = 0f, width = 200f, height = 200f,
            fillEnabled = true,
            fillType = FillType.SWEEP_GRADIENT,
            fillGradientAngle = 0f,
            gradientCenterX = 0.5f,
            gradientCenterY = 0.5f,
            gradientStops = listOf(
                GradientStop(0f, Color.RED, 0.5f),
                GradientStop(0.5f, Color.GREEN, 0.5f),
                GradientStop(1f, Color.RED, 0.5f)
            )
        )
        val sweep180 = sweep0.copy(id = "sweep-180", fillGradientAngle = 180f)
        val rightPx0 = renderLayer(sweep0).getPixel(170, 100)
        val rightPx180 = renderLayer(sweep180).getPixel(170, 100)
        assertTrue("Sweep at 0° should be Red on right ray", Color.red(rightPx0) > Color.green(rightPx0))
        assertTrue("Sweep rotated 180° should be Green on right ray", Color.green(rightPx180) > Color.red(rightPx180))
    }

    @Test
    fun svgExportEmitsExpandedMidpointsAndRadialFocalAttributes() {
        val radialLayer = DesignLayer(
            id = "svg-rad",
            name = "Radial SVG",
            type = LayerType.RECTANGLE,
            x = 0f, y = 0f, width = 200f, height = 200f,
            fillEnabled = true,
            fillType = FillType.RADIAL_GRADIENT,
            gradientCenterX = 0.25f,
            gradientCenterY = 0.75f,
            gradientRadiusScale = 0.90f,
            gradientStops = listOf(
                GradientStop(0f, Color.RED, midpoint = 0.20f),
                GradientStop(1f, Color.BLUE, midpoint = 0.50f)
            )
        )
        val svg = generateSVGString(
            context = app,
            layers = listOf(radialLayer),
            w = 200f,
            h = 200f,
            bgColor = Color.WHITE,
            transparentBg = false
        )
        assertTrue("SVG should contain radialGradient", svg.contains("<radialGradient"))
        assertTrue("SVG should emit cx=25.0%", svg.contains("cx=\"25.0%\""))
        assertTrue("SVG should emit cy=75.0%", svg.contains("cy=\"75.0%\""))
        assertTrue("SVG should emit r=90.0%", svg.contains("r=\"90.0%\""))
        val stopCount = "<stop ".toRegex().findAll(svg).count()
        assertTrue("Skewed midpoint should expand SVG stops (got $stopCount)", stopCount >= 9)
    }

    @Test
    fun multiStopGradientEditorSupportsTypeSwitchingMidpointsAddReverseAndDistribute() {
        var currentLayer by mutableStateOf(
            DesignLayer(
                id = "ui-grad",
                name = "UI Grad",
                type = LayerType.RECTANGLE,
                fillEnabled = true,
                fillType = FillType.LINEAR_GRADIENT,
                gradientStops = listOf(
                    GradientStop(0f, Color.RED, midpoint = 0.5f),
                    GradientStop(1f, Color.BLUE, midpoint = 0.5f)
                )
            )
        )
        var activeStopIdx by mutableIntStateOf(0)

        composeRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    MultiStopGradientEditor(
                        layer = currentLayer,
                        activeStopIndex = activeStopIdx,
                        onSelectStopIndex = { activeStopIdx = it },
                        onUpdateLayer = { currentLayer = it },
                        onPickStopColor = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Live preview & interactive ramp are displayed
        composeRule.onNodeWithTag("multi_stop_gradient_editor").assertIsDisplayed()
        composeRule.onNodeWithTag("gradient_live_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("gradient_interactive_ramp").assertIsDisplayed()

        // 2. Switch Linear -> Radial -> Sweep
        composeRule.onNodeWithTag("gradient_editor_type_radial").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(FillType.RADIAL_GRADIENT, currentLayer.fillType)
        composeRule.onNodeWithTag("gradient_radius_slider").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("gradient_editor_type_sweep").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(FillType.SWEEP_GRADIENT, currentLayer.fillType)

        // 3. Select Mid-Point diamond #0 and set preset to 25%
        composeRule.onNodeWithTag("gradient_midpoint_pin_0").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gradient_midpoint_preset_25").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(0.25f, currentLayer.gradientStops[0].midpoint, 0.005f)

        // 4. Reverse gradient -> Blue now first, Red last, midpoint mirrored to 0.75f
        composeRule.onNodeWithTag("gradient_reverse_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(Color.BLUE, currentLayer.gradientStops.first().color)
        assertEquals(Color.RED, currentLayer.gradientStops.last().color)
        assertEquals(0.75f, currentLayer.gradientStops.first().midpoint, 0.005f)

        // 5. Add a 3rd stop -> total stops becomes 3
        composeRule.onNodeWithTag("gradient_add_stop_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(3, currentLayer.gradientStops.size)

        // 6. Reset all mid-points -> all midpoints back to 0.5f
        composeRule.onNodeWithTag("gradient_reset_midpoints_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(currentLayer.gradientStops.all { abs(it.midpoint - 0.5f) < 0.001f })

        // 7. Distribute evenly -> stops at 0.0, 0.5, 1.0
        composeRule.onNodeWithTag("gradient_distribute_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(0f, currentLayer.gradientStops[0].offset, 0.001f)
        assertEquals(0.5f, currentLayer.gradientStops[1].offset, 0.001f)
        assertEquals(1f, currentLayer.gradientStops[2].offset, 0.001f)
    }
}
