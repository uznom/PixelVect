package com.example

import android.graphics.PathMeasure
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.ShapeParamConfig
import com.example.ui.canvas.ShapeMath
import com.example.ui.editor.PARAMETRIC_SHAPE_TYPES
import com.example.ui.editor.ShapeInspectorSection
import com.example.ui.editor.ShapeSelectorPopover
import com.example.ui.editor.convertShapeToEditablePath
import com.example.ui.editor.generateSVGString
import com.example.ui.theme.MyApplicationTheme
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
class ConfigurableShapesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun shapeParamConfig_roundTripsThroughDesignLayerJson() {
        val original = DesignLayer(
            id = "shape-rt-1",
            name = "Custom Star",
            type = LayerType.STAR,
            x = 40f,
            y = 60f,
            width = 220f,
            height = 220f,
            polygonSides = 8,
            innerRadiusRatio = 0.55f,
            vertexRounding = 0.35f
        ).updateShapeParams {
            ShapeParamConfig(
                triangleApexX = 0.15f,
                shapeAngleOffset = 22.5f,
                starTwistDeg = 18f,
                toothTaper = 0.75f,
                toothWidthRatio = 0.6f,
                cloudFlatBottom = true,
                arrowDoubleHeaded = true,
                arrowShaftRatio = 0.34f,
                arrowHeadWidthRatio = 0.88f,
                arrowHeadLengthRatio = 0.32f,
                heartLobeHeight = 0.28f,
                heartWaistPinch = 0.36f,
                calloutTailPos = 0.72f,
                calloutTailWidth = 0.22f,
                calloutTailLength = 0.28f,
                calloutCornerRadius = 16f,
                crossArmRatio = 0.28f,
                shieldCurve = 0.7f,
                shieldArch = 0.24f
            )
        }

        val restored = DesignLayer.fromJson(original.toJson())
        assertEquals(original.shapeParams, restored.shapeParams)
        assertFalse(restored.shapeParams.isDefault())
        assertTrue(restored.isParametricShape)
    }

    @Test
    fun vertexRoundingFraction_actuallyCurvesPolygonCorners() {
        val sharp = DesignLayer(
            id = "poly-sharp",
            name = "Sharp Hex",
            type = LayerType.POLYGON,
            width = 200f,
            height = 200f,
            polygonSides = 6,
            vertexRounding = 0f
        )
        val rounded = sharp.copy(id = "poly-round", vertexRounding = 0.6f)

        val sharpLen = PathMeasure(ShapeMath.createPathForLayer(sharp), true).length
        val roundedLen = PathMeasure(ShapeMath.createPathForLayer(rounded), true).length

        assertTrue("Expected positive polygon perimeter", sharpLen > 400f)
        assertTrue(
            "Fractional vertex rounding (0.6f) should visibly shorten perimeter vs sharp corners (sharp=$sharpLen, rounded=$roundedLen)",
            sharpLen - roundedLen > 20f
        )
    }

    @Test
    fun newParametricShapes_buildClosedPaths_convertToNodes_andExportSvg() {
        val newTypes = listOf(
            LayerType.ARROW,
            LayerType.HEART,
            LayerType.CALLOUT,
            LayerType.CROSS,
            LayerType.SHIELD
        )

        newTypes.forEach { type ->
            val layer = DesignLayer(
                id = "new-${type.name.lowercase()}",
                name = type.name,
                type = type,
                x = 100f,
                y = 100f,
                width = 220f,
                height = 180f,
                fillColor = 0xFF263CD9.toInt()
            )
            assertTrue("$type must be in PARAMETRIC_SHAPE_TYPES", type in PARAMETRIC_SHAPE_TYPES)
            assertTrue("$type must report isParametricShape", layer.isParametricShape)

            val path = ShapeMath.createPathForLayer(layer)
            val len = PathMeasure(path, true).length
            assertTrue("$type path must have substantial closed perimeter (got $len)", len > 200f)

            val converted = convertShapeToEditablePath(layer)
            assertNotNull("$type must convert to editable path", converted)
            assertEquals(LayerType.PATH, converted!!.type)
            assertTrue("$type converted path must contain >= 4 nodes", converted.pathNodes.size >= 4)

            val appContext = ApplicationProvider.getApplicationContext<Application>()
            val svg = generateSVGString(appContext, listOf(layer), 800f, 800f, 0xFFFFFFFF.toInt(), false)
            assertTrue("$type SVG export must contain a path element", svg.contains("<path "))
            assertFalse("$type SVG export must not be empty d attribute", svg.contains("d=\"\""))
        }
    }

    @Test
    fun liveShapeParams_visiblyAlterGeneratedGeometry() {
        val triIso = DesignLayer(id = "t1", name = "Tri", type = LayerType.TRIANGLE, width = 200f, height = 200f)
        val triRight = triIso.updateShapeParams { copy(triangleApexX = 0f) }
        val triLenDiff = abs(
            PathMeasure(ShapeMath.createPathForLayer(triIso), true).length -
                PathMeasure(ShapeMath.createPathForLayer(triRight), true).length
        )
        assertTrue("Triangle apexX should change perimeter (diff=$triLenDiff)", triLenDiff > 10f)

        val starFlat = DesignLayer(id = "s1", name = "Star", type = LayerType.STAR, width = 200f, height = 200f, polygonSides = 6)
        val starTwisted = starFlat.updateShapeParams { copy(starTwistDeg = 22f) }
        val starLenDiff = abs(
            PathMeasure(ShapeMath.createPathForLayer(starFlat), true).length -
                PathMeasure(ShapeMath.createPathForLayer(starTwisted), true).length
        )
        assertTrue("Star twist should alter perimeter (diff=$starLenDiff)", starLenDiff > 5f)

        val cloudRound = DesignLayer(id = "c1", name = "Cloud", type = LayerType.CLOUD, width = 240f, height = 160f)
        val cloudFlat = cloudRound.updateShapeParams { copy(cloudFlatBottom = true) }
        val cloudLenDiff = abs(
            PathMeasure(ShapeMath.createPathForLayer(cloudRound), true).length -
                PathMeasure(ShapeMath.createPathForLayer(cloudFlat), true).length
        )
        assertTrue("Cloud flatBottom should change geometry (diff=$cloudLenDiff)", cloudLenDiff > 15f)

        val arrowSingle = DesignLayer(id = "a1", name = "Arrow", type = LayerType.ARROW, width = 240f, height = 120f)
        val arrowDouble = arrowSingle.updateShapeParams { copy(arrowDoubleHeaded = true) }
        val arrowLenDiff = abs(
            PathMeasure(ShapeMath.createPathForLayer(arrowSingle), true).length -
                PathMeasure(ShapeMath.createPathForLayer(arrowDouble), true).length
        )
        assertTrue("Double-headed arrow should change geometry (diff=$arrowLenDiff)", arrowLenDiff > 15f)
    }

    @Test
    fun shapeSelectorPopover_usesShapesTitle_andListsNewShapes() {
        var droppedType: LayerType? = null
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ShapeSelectorPopover(
                    onSelectDrawTool = {},
                    onDropCentered = { droppedType = it },
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Shapes").assertIsDisplayed()
        composeTestRule.onNodeWithText("Vector Shapes").assertDoesNotExist()
        composeTestRule.onNodeWithTag("shape_option_arrow").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("shape_option_heart").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("shape_option_callout").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("shape_option_cross").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("shape_option_shield").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("shape_drop_heart").performScrollTo().performClick()
        assertEquals(LayerType.HEART, droppedType)
    }

    @Test
    fun shapeInspectorSection_supportsNonDestructiveSwitch_presets_andReset() {
        var layer by mutableStateOf(
            DesignLayer(
                id = "insp-shape-1",
                name = "Live Star",
                type = LayerType.STAR,
                width = 200f,
                height = 200f,
                polygonSides = 5,
                innerRadiusRatio = 0.45f
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ShapeInspectorSection(
                        selectedLayer = layer,
                        onUpdate = { layer = it }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Apply Twisted Star preset
        composeTestRule.onNodeWithTag("shape_preset_twisted").performScrollTo().performClick()
        assertEquals(6, layer.polygonSides)
        assertNotEquals(0f, layer.shapeParams.starTwistDeg, 0.1f)

        // Increment points via precision stepper
        composeTestRule.onNodeWithTag("shape_star_points_inc").performScrollTo().performClick()
        assertEquals(7, layer.polygonSides)

        // Reset geometry restores defaults
        composeTestRule.onNodeWithTag("inspector_shape_reset_btn").performScrollTo().performClick()
        assertEquals(5, layer.polygonSides)
        assertTrue(layer.shapeParams.isDefault())
    }

    @Test
    fun shapeInspectorSection_switchesShapeTypeNonDestructively() {
        var layer by mutableStateOf(
            DesignLayer(
                id = "insp-shape-switch",
                name = "Live Star",
                type = LayerType.STAR,
                width = 200f,
                height = 140f,
                fillColor = 0xFF123456.toInt()
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ShapeInspectorSection(
                    selectedLayer = layer,
                    onUpdate = { layer = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("shape_convert_arrow").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(LayerType.ARROW, layer.type)
        assertEquals("insp-shape-switch", layer.id)
        assertEquals(200f, layer.width, 0.1f)
        assertEquals(140f, layer.height, 0.1f)
        assertEquals(0xFF123456.toInt(), layer.fillColor)
    }
}
