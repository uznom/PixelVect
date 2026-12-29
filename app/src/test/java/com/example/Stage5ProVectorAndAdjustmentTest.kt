package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.model.AppearanceEntryType
import com.example.data.model.AppearanceStackEntry
import com.example.data.model.DesignLayer
import com.example.data.model.HslChannelAdjustment
import com.example.data.model.HslColorChannel
import com.example.data.model.LayerType
import com.example.data.model.LiveHslAndToneConfig
import com.example.data.model.LivePathEffectConfig
import com.example.data.model.LivePathEffectType
import com.example.data.model.PathHandleMode
import com.example.data.model.PathShapeNode
import com.example.data.model.SplitToningConfig
import com.example.ui.canvas.LiveAdjustmentStackEngine
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.AppearanceStackAndPathEffectsEditor
import com.example.ui.editor.HslSplitToneAndClarityEditor
import com.example.ui.editor.PenHandleModeFloatingDock
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Stage5ProVectorAndAdjustmentTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun stage5Models_jsonRoundTripAndLegacyDefaults() {
        val layer = DesignLayer(
            id = "s5_vec_1",
            name = "Hero Badge",
            type = LayerType.RECTANGLE,
            width = 240f,
            height = 140f,
            cornerRadius = 18f,
            unlinkCorners = true,
            cornerRadiusTL = 32f,
            cornerRadiusTR = 8f,
            cornerRadiusBR = 24f,
            cornerRadiusBL = 4f
        ).updateProStyle {
            copy(
                appearanceStack = listOf(
                    AppearanceStackEntry(
                        id = "ap_1",
                        type = AppearanceEntryType.FILL,
                        color = Color.CYAN,
                        opacity = 0.5f,
                        offsetX = 4f,
                        offsetY = -3f
                    ),
                    AppearanceStackEntry(
                        id = "ap_2",
                        type = AppearanceEntryType.STROKE,
                        color = Color.YELLOW,
                        strokeWidth = 8f,
                        dashLength = 12f,
                        dashGap = 6f
                    )
                ),
                livePathEffect = LivePathEffectConfig(
                    type = LivePathEffectType.ZIGZAG,
                    amplitudePx = 14f,
                    segmentLengthPx = 18f,
                    smoothCorners = true
                ),
                liveHslTone = LiveHslAndToneConfig(
                    hslChannels = List(8) { idx ->
                        when (idx) {
                            HslColorChannel.RED.ordinal -> HslChannelAdjustment(25f, 35f, -10f)
                            HslColorChannel.BLUE.ordinal -> HslChannelAdjustment(-40f, -25f, 20f)
                            else -> HslChannelAdjustment()
                        }
                    },
                    splitToning = SplitToningConfig(
                        highlightHue = 42f,
                        highlightSat = 35f,
                        shadowHue = 220f,
                        shadowSat = 40f,
                        balance = 15f
                    ),
                    clarityAmount = 45f
                )
            )
        }

        val json = layer.toJson()
        val restored = DesignLayer.fromJson(json)

        assertEquals(2, restored.appearanceStack.size)
        assertEquals("ap_1", restored.appearanceStack[0].id)
        assertEquals(AppearanceEntryType.FILL, restored.appearanceStack[0].type)
        assertEquals(AppearanceEntryType.STROKE, restored.appearanceStack[1].type)
        assertEquals(8f, restored.appearanceStack[1].strokeWidth, 0.01f)
        assertEquals(LivePathEffectType.ZIGZAG, restored.livePathEffect.type)
        assertEquals(14f, restored.livePathEffect.amplitudePx, 0.01f)
        assertTrue(restored.livePathEffect.smoothCorners)
        assertEquals(25f, restored.liveHslTone.normalizedChannels()[HslColorChannel.RED.ordinal].hueShift, 0.01f)
        assertEquals(-40f, restored.liveHslTone.normalizedChannels()[HslColorChannel.BLUE.ordinal].hueShift, 0.01f)
        assertEquals(42f, restored.liveHslTone.splitToning.highlightHue, 0.01f)
        assertEquals(45f, restored.liveHslTone.clarityAmount, 0.01f)

        // Legacy layer without Stage 5 keys deserializes to neutral defaults
        val legacy = DesignLayer.fromJson(DesignLayer(id = "legacy", name = "Old", type = LayerType.RECTANGLE).toJson())
        assertTrue(legacy.appearanceStack.isEmpty())
        assertFalse(legacy.livePathEffect.isActive())
        assertFalse(legacy.liveHslTone.isActive())
    }

    @Test
    fun livePathEffects_zigzagRoughenAndOffsetExpandProduceDeformedBounds() {
        val base = Path().apply {
            addRect(40f, 40f, 160f, 160f, Path.Direction.CW)
        }
        val baseBounds = RectF()
        @Suppress("DEPRECATION")
        base.computeBounds(baseBounds, true)

        for (effectType in listOf(
            LivePathEffectType.ZIGZAG,
            LivePathEffectType.ROUGHEN,
            LivePathEffectType.OFFSET_EXPAND
        )) {
            val out = LiveAdjustmentStackEngine.applyLivePathEffect(
                sourcePath = base,
                config = LivePathEffectConfig(
                    type = effectType,
                    amplitudePx = 12f,
                    segmentLengthPx = 14f,
                    offsetPx = 16f,
                    smoothCorners = true
                )
            )
            val bounds = RectF()
            @Suppress("DEPRECATION")
            out.computeBounds(bounds, true)
            assertFalse("Effect $effectType produced empty bounds", bounds.isEmpty)
            assertTrue(
                "Effect $effectType should expand beyond base rect (${bounds.width()} vs ${baseBounds.width()})",
                bounds.width() > baseBounds.width() + 2f
            )
        }
    }

    @Test
    fun appearanceStack_rendersStackedFillsAndStrokesOntoBitmap() {
        val context = RuntimeEnvironment.getApplication()
        val engine = VectorDrawingEngine(context)
        val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val layer = DesignLayer(
            id = "stack_render",
            name = "Stacked",
            type = LayerType.RECTANGLE,
            x = 20f,
            y = 20f,
            width = 100f,
            height = 100f,
            fillEnabled = true,
            fillColor = Color.rgb(30, 30, 30),
            strokeWidth = 0f
        ).updateProStyle {
            copy(
                appearanceStack = listOf(
                    AppearanceStackEntry(
                        type = AppearanceEntryType.STROKE,
                        color = Color.rgb(255, 40, 40),
                        strokeWidth = 10f,
                        opacity = 1f
                    )
                )
            )
        }

        engine.render(
            canvas = canvas,
            layers = listOf(layer),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = "SELECT",
            gpuShadersEnabled = false
        )

        // Edge pixel along rectangle border should pick up red appearance stroke
        val borderPx = bmp.getPixel(20, 70)
        assertTrue("Expected red appearance stroke on border, got R=${Color.red(borderPx)}", Color.red(borderPx) > 180)
        bmp.recycle()
    }

    @Test
    fun liveHslSplitToneAndClarity_targetsRedWithoutCorruptingBlueAndTintsTones() {
        // 1. Targeted 8-Channel HSL: red half + blue half
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                bmp.setPixel(x, y, if (x < 8) Color.rgb(220, 30, 30) else Color.rgb(30, 40, 220))
            }
        }
        val origBlue = bmp.getPixel(12, 8)
        val origRed = bmp.getPixel(4, 8)

        LiveAdjustmentStackEngine.applyLiveHslAndSplitToneInPlace(
            bitmap = bmp,
            config = LiveHslAndToneConfig(
                hslChannels = List(8) { idx ->
                    if (idx == HslColorChannel.RED.ordinal) {
                        HslChannelAdjustment(hueShift = 120f, satShift = 0f, lumShift = 0f)
                    } else HslChannelAdjustment()
                }
            )
        )

        val shiftedRed = bmp.getPixel(4, 8)
        val untouchedBlue = bmp.getPixel(12, 8)
        assertNotEquals("Red pixel should shift hue toward green", origRed, shiftedRed)
        assertTrue("Shifted red should now have higher green channel", Color.green(shiftedRed) > Color.red(shiftedRed))
        assertEquals("Blue pixel should remain untouched by Red channel HSL edit", origBlue, untouchedBlue)
        bmp.recycle()

        // 2. Split-Toning: warm highlights (30°) + cool shadows (220°) + positive clarity
        val toneBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                toneBmp.setPixel(x, y, if (y < 8) Color.rgb(215, 215, 215) else Color.rgb(45, 45, 45))
            }
        }
        LiveAdjustmentStackEngine.applyLiveHslAndSplitToneInPlace(
            bitmap = toneBmp,
            config = LiveHslAndToneConfig(
                splitToning = SplitToningConfig(
                    highlightHue = 30f,
                    highlightSat = 60f,
                    shadowHue = 220f,
                    shadowSat = 60f,
                    balance = 0f
                ),
                clarityAmount = 50f
            )
        )
        val hiPx = toneBmp.getPixel(8, 2)
        val shPx = toneBmp.getPixel(8, 14)
        assertTrue("Highlights should warm (R > B)", Color.red(hiPx) > Color.blue(hiPx) + 15)
        assertTrue("Shadows should cool (B > R)", Color.blue(shPx) > Color.red(shPx) + 10)
        toneBmp.recycle()
    }

    @Test
    fun bezierHandleModes_enforceCuspSmoothAndSymmetricInvariants() {
        val node = PathShapeNode(
            x = 100f,
            y = 100f,
            cp1x = 70f,
            cp1y = 100f, // len = 30
            cp2x = 160f,
            cp2y = 100f, // len = 60
            isSmooth = true
        )

        // CUSP: moving cp1 does not move cp2
        val cusp = LiveAdjustmentStackEngine.applyHandleModeToNode(node, 1, 100f, 50f, PathHandleMode.CUSP)
        assertFalse(cusp.isSmooth)
        assertEquals(160f, cusp.cp2x, 0.01f)
        assertEquals(100f, cusp.cp2y, 0.01f)

        // SMOOTH: moving cp1 to (100, 50) rotates cp2 to straight down (100, 160) preserving cp2 length = 60
        val smooth = LiveAdjustmentStackEngine.applyHandleModeToNode(node, 1, 100f, 50f, PathHandleMode.SMOOTH)
        assertTrue(smooth.isSmooth)
        assertEquals(100f, smooth.cp2x, 0.1f)
        assertEquals(160f, smooth.cp2y, 0.1f)
        val smoothOppLen = hypot((smooth.cp2x - smooth.x).toDouble(), (smooth.cp2y - smooth.y).toDouble()).toFloat()
        assertEquals(60f, smoothOppLen, 0.2f)

        // SYMMETRIC: moving cp1 to (100, 50) mirrors cp2 to (100, 150) with equal length = 50
        val sym = LiveAdjustmentStackEngine.applyHandleModeToNode(node, 1, 100f, 50f, PathHandleMode.SYMMETRIC)
        assertTrue(sym.isSmooth)
        assertEquals(100f, sym.cp2x, 0.01f)
        assertEquals(150f, sym.cp2y, 0.01f)
        assertTrue(abs((sym.cp1y - sym.y) + (sym.cp2y - sym.y)) < 0.01f)
    }

    @Test
    fun stage5InspectorControls_addStrokeSelectLiveEffectAndSwitchHslChannels() {
        var currentLayer by mutableStateOf(
            DesignLayer(id = "ui_l1", name = "UI Rect", type = LayerType.RECTANGLE)
        )
        var selectedHandleMode by mutableStateOf(PathHandleMode.SMOOTH)
        var doneClicked = false

        composeRule.setContent {
            MyApplicationTheme {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    AppearanceStackAndPathEffectsEditor(
                        layer = currentLayer,
                        onUpdate = { currentLayer = it }
                    )
                    HslSplitToneAndClarityEditor(
                        layer = currentLayer,
                        onUpdate = { currentLayer = it }
                    )
                    PenHandleModeFloatingDock(
                        selectedMode = selectedHandleMode,
                        onSelectMode = { selectedHandleMode = it },
                        onDone = { doneClicked = true }
                    )
                }
            }
        }

        // Add stroke in Appearance Stack
        composeRule.onNodeWithTag("appearance_add_stroke_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, currentLayer.appearanceStack.size)
        assertEquals(AppearanceEntryType.STROKE, currentLayer.appearanceStack[0].type)
        composeRule.onNodeWithTag("appearance_entry_card_0").performScrollTo().assertIsDisplayed()

        // Toggle dashed stroke
        composeRule.onNodeWithTag("appearance_dash_0").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(currentLayer.appearanceStack[0].dashLength > 0f)

        // Activate ZigZag Live Path Effect
        composeRule.onNodeWithTag("live_path_effect_zigzag").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(LivePathEffectType.ZIGZAG, currentLayer.livePathEffect.type)

        // Delete appearance entry
        composeRule.onNodeWithTag("appearance_delete_0").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(currentLayer.appearanceStack.isEmpty())

        // Switch HSL color channel to Blue
        composeRule.onNodeWithTag("hsl_channel_BLUE").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HSL Target: Blue").performScrollTo().assertIsDisplayed()

        // Switch Pen handle mode to Cusp and tap Done
        composeRule.onNodeWithTag("pen_handle_mode_dock").performScrollTo()
        composeRule.onNodeWithTag("pen_handle_mode_cusp").performScrollTo().performClick()
        composeRule.onNodeWithTag("pen_dock_done_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(PathHandleMode.CUSP, selectedHandleMode)
        assertTrue(doneClicked)
    }
}
