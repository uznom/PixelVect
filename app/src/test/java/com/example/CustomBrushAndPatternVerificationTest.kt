package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.CustomBrushEntity
import com.example.data.database.CustomPatternEntity
import com.example.data.database.PixelVectDatabase
import com.example.data.model.CustomBrushPreset
import com.example.data.model.CustomBrushTipType
import com.example.data.model.CustomPatternPreset
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.SeamlessPatternLayout
import com.example.data.model.VectorBrushMode
import com.example.data.model.VectorBrushMotif
import com.example.data.model.defaultCustomBrushPresets
import com.example.data.model.defaultCustomPatternPresets
import com.example.ui.canvas.CustomBrushAndPatternEngine
import com.example.ui.editor.CustomBrushStudioSheet
import com.example.ui.editor.PatternMakerSheet
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomBrushAndPatternVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun customBrushTaperAndPngStampPreviewRendersPixels() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Verify start & end taper envelope tapers smoothly at endpoints and stays 1.0 in middle
        val startVal = CustomBrushAndPatternEngine.computeTaperMultiplier(0f, 0.8f, 0.8f)
        val midVal = CustomBrushAndPatternEngine.computeTaperMultiplier(0.5f, 0.8f, 0.8f)
        val endVal = CustomBrushAndPatternEngine.computeTaperMultiplier(1f, 0.8f, 0.8f)
        assertTrue("Start taper should be < 0.3", startVal < 0.3f)
        assertEquals("Mid stroke should be full thickness", 1.0f, midVal, 0.01f)
        assertTrue("End taper should be < 0.3", endVal < 0.3f)

        // Create a temporary PNG stamp on disk and render preview with it
        val stampFile = File(context.cacheDir, "test_stamp.png")
        val stampBmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        Canvas(stampBmp).drawCircle(24f, 24f, 18f, Paint().apply { color = Color.WHITE })
        FileOutputStream(stampFile).use { stampBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        stampBmp.recycle()

        val preset = CustomBrushPreset(
            name = "Stamp Test",
            tipType = CustomBrushTipType.PNG_STAMP,
            brushMode = VectorBrushMode.SCATTER,
            motif = VectorBrushMotif.PNG_STAMP,
            stampImagePath = stampFile.absolutePath,
            spacingPx = 18f,
            scatterJitterPx = 10f,
            baseRotationDeg = 35f,
            angleJitterDeg = 20f,
            taperStart = 0.5f,
            taperEnd = 0.5f,
            strokeWidth = 22f
        )

        val preview = CustomBrushAndPatternEngine.renderBrushPreviewBitmap(
            preset = preset,
            widthPx = 320,
            heightPx = 120,
            strokeColor = 0xFF3D5AFE.toInt()
        )
        assertEquals(320, preview.width)
        assertEquals(120, preview.height)
        var nonTransparentCount = 0
        for (y in 0 until preview.height step 2) {
            for (x in 0 until preview.width step 2) {
                if (Color.alpha(preview.getPixel(x, y)) > 10) nonTransparentCount++
            }
        }
        preview.recycle()
        stampFile.delete()
        assertTrue("PNG stamp brush preview should draw visible pixels", nonTransparentCount > 30)
    }

    @Test
    fun seamlessPatternCaptureSerializationAndAllFourLayoutsRender() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sourceShape = DesignLayer(
            id = "src_shape_1",
            name = "Gold Star",
            type = LayerType.STAR,
            x = 120f,
            y = 140f,
            width = 160f,
            height = 160f,
            fillColor = 0xFFFFB300.toInt()
        )

        val captured = CustomPatternPreset.captureFromLayers(
            sourceLayers = listOf(sourceShape),
            name = "Star Repeat",
            layout = SeamlessPatternLayout.HALF_DROP,
            backgroundColor = 0xFF1E293B.toInt()
        )
        assertEquals("Star Repeat", captured.name)
        assertEquals(1, captured.decodeTileLayers().size)

        // Verify DesignLayer JSON round-trip with custom pattern fill
        val filledLayer = captured.applyAsFillToLayer(
            DesignLayer(
                id = "target_rect",
                name = "Filled Card",
                type = LayerType.RECTANGLE,
                width = 400f,
                height = 400f
            )
        )
        val roundTripped = DesignLayer.fromJson(filledLayer.toJson())
        assertTrue(roundTripped.customPatternEnabled)
        assertEquals(SeamlessPatternLayout.HALF_DROP, roundTripped.customPatternLayout)
        assertEquals(captured.id, roundTripped.customPatternId)

        // Verify Grid, Brick, Half-Drop, and Hex all produce valid super-tiles & shaders
        SeamlessPatternLayout.entries.forEach { layout ->
            val variant = captured.copy(layout = layout, spacingX = 12f, spacingY = 12f)
            val preview = CustomBrushAndPatternEngine.renderPatternPreviewBitmap(
                context = context,
                preset = variant,
                previewWidthPx = 240,
                previewHeightPx = 160
            )
            assertEquals(240, preview.width)
            assertEquals(160, preview.height)
            preview.recycle()

            val shaderLayer = variant.applyAsFillToLayer(filledLayer)
            val shader = CustomBrushAndPatternEngine.buildCustomPatternShader(context, shaderLayer)
            assertNotNull("Shader must build cleanly for layout ${layout.name}", shader)
        }
    }

    @Test
    fun roomPersistsCustomBrushesAndPatternsAcrossSessions() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, PixelVectDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.dao()
            val brush = CustomBrushPreset(
                id = "brush_test_persist",
                name = "Calligraphy Gold",
                spacingPx = 14f,
                taperStart = 0.7f,
                taperEnd = 0.6f
            )
            dao.insertCustomBrush(CustomBrushEntity.fromPreset(brush))
            val storedBrushes = dao.getAllCustomBrushes().first().map { it.toPreset() }
            assertEquals(1, storedBrushes.size)
            assertEquals("Calligraphy Gold", storedBrushes.first().name)
            assertEquals(0.7f, storedBrushes.first().taperStart, 0.001f)

            val pattern = defaultCustomPatternPresets().first().copy(
                id = "pattern_test_persist",
                name = "Hexagon Silk",
                layout = SeamlessPatternLayout.HEX
            )
            dao.insertCustomPattern(CustomPatternEntity.fromPreset(pattern))
            val storedPatterns = dao.getAllCustomPatterns().first().map { it.toPreset() }
            assertEquals(1, storedPatterns.size)
            assertEquals("Hexagon Silk", storedPatterns.first().name)
            assertEquals(SeamlessPatternLayout.HEX, storedPatterns.first().layout)

            dao.deleteCustomBrushById(brush.id)
            dao.deleteCustomPatternById(pattern.id)
            assertTrue(dao.getAllCustomBrushes().first().isEmpty())
            assertTrue(dao.getAllCustomPatterns().first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun customBrushStudioSheetRendersAndSaves() {
        var savedBrush: CustomBrushPreset? = null

        val sampleLayer = DesignLayer(
            id = "layer_ui_1",
            name = "Hero Badge",
            type = LayerType.CIRCLE,
            width = 180f,
            height = 180f,
            fillColor = 0xFF5C6BC0.toInt()
        )

        composeRule.setContent {
            MyApplicationTheme {
                CustomBrushStudioSheet(
                    presets = defaultCustomBrushPresets(),
                    activeBrushId = null,
                    selectedLayer = sampleLayer,
                    onSavePreset = { savedBrush = it },
                    onDeletePreset = {},
                    onApplyToSelected = {},
                    onDrawWithBrush = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("custom_brush_studio_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("brush_studio_preview_pad").assertIsDisplayed()
        composeRule.onNodeWithTag("brush_tip_png").performScrollTo().performClick()
        composeRule.onNodeWithTag("brush_import_png_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("brush_save_preset_button").performClick()
        assertNotNull("Save button should emit CustomBrushPreset", savedBrush)
    }

    @Test
    fun patternMakerSheetRendersCapturesAndApplies() {
        var savedPattern: CustomPatternPreset? = null
        var appliedFillPattern: CustomPatternPreset? = null

        val sampleLayer = DesignLayer(
            id = "layer_ui_1",
            name = "Hero Badge",
            type = LayerType.CIRCLE,
            width = 180f,
            height = 180f,
            fillColor = 0xFF5C6BC0.toInt()
        )

        composeRule.setContent {
            MyApplicationTheme {
                PatternMakerSheet(
                    presets = defaultCustomPatternPresets(),
                    selectedLayers = listOf(sampleLayer),
                    onSavePattern = { savedPattern = it },
                    onDeletePattern = {},
                    onApplyAsLayerFill = { appliedFillPattern = it },
                    onApplyToCanvas = {},
                    onClearFillFromSelected = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("pattern_maker_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("pattern_maker_live_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("pattern_capture_selected_button").performClick()
        composeRule.onNodeWithTag("pattern_layout_hex").performScrollTo().performClick()
        composeRule.onNodeWithTag("pattern_save_preset_button").performClick()
        assertNotNull("Save button should emit CustomPatternPreset", savedPattern)
        assertEquals(SeamlessPatternLayout.HEX, savedPattern?.layout)

        composeRule.onNodeWithTag("pattern_apply_fill_button").performClick()
        assertNotNull("Apply Fill button should emit CustomPatternPreset", appliedFillPattern)
    }

    @Test
    fun customBrushStroke_replacesBaseStrokeWithoutUnderlyingSolidLine() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = com.example.ui.canvas.VectorDrawingEngine(context)

        // Straight horizontal path with wide spacing (80px) and 12px custom brush stamps
        val brushPathLayer = DesignLayer(
            id = "custom_brush_no_line",
            name = "Spaced Brush Stroke",
            type = LayerType.PATH,
            x = 0f,
            y = 0f,
            width = 240f,
            height = 100f,
            fillEnabled = false,
            strokeColor = Color.BLUE,
            strokeWidth = 12f,
            pathNodes = listOf(
                com.example.data.model.PathShapeNode(20f, 50f, 20f, 50f, 20f, 50f, isMoveTo = true),
                com.example.data.model.PathShapeNode(220f, 50f, 220f, 50f, 220f, 50f)
            )
        ).updateProStyle {
            copy(
                vectorBrushMode = VectorBrushMode.PATTERN_REPEAT,
                vectorBrushMotif = VectorBrushMotif.HALFTONE_DOTS,
                vectorBrushSpacing = 80f,
                vectorBrushScatterJitter = 0f,
                vectorBrushScaleJitter = 0f,
                vectorBrushAngleJitter = 0f
            )
        }

        val bmp = Bitmap.createBitmap(240, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        engine.render(
            canvas = canvas,
            layers = listOf(brushPathLayer),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = com.example.ui.editor.ToolType.SELECT,
            gpuShadersEnabled = false
        )

        // At d=0 (x=20, y=50) and d=80 (x=100, y=50), custom brush stamps MUST be painted
        assertNotEquals("Brush stamp at x=20 must render", Color.WHITE, bmp.getPixel(20, 50))
        assertNotEquals("Brush stamp at x=100 must render", Color.WHITE, bmp.getPixel(100, 50))
        // Midpoint gap at d=40 (x=60, y=50) MUST remain clean white (no solid connecting base stroke!)
        assertEquals(
            "Gap between spaced custom brush stamps must NOT have an underlying solid stroke line",
            Color.WHITE,
            bmp.getPixel(60, 50)
        )
        bmp.recycle()

        // Verify SVG export also emits vector-brush stamps without an underlying base stroke line
        val svg = com.example.ui.editor.generateSVGString(
            context = context,
            layers = listOf(brushPathLayer),
            w = 240f,
            h = 100f,
            bgColor = Color.WHITE,
            transparentBg = false
        )
        assertTrue("SVG should contain vector-brush path", svg.contains("class=\"vector-brush\""))
        assertFalse("SVG should not emit base stroke-width underneath a custom brush", svg.contains("stroke-width=\"12.0\""))
    }
}
