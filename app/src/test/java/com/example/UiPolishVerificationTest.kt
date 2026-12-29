package com.example

import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.ClippingMatteMode
import com.example.data.model.CornerStyle
import com.example.data.model.CreativeFilterType
import com.example.data.model.DesignLayer
import com.example.data.model.EnvelopeWarpType
import com.example.data.model.FillType
import com.example.data.model.LayerType
import com.example.data.model.PatternMotif
import com.example.data.model.TextCaseMode
import com.example.data.repository.PixelVectRepository
import com.example.ui.editor.CategorizedStudioToolbar
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.FloatingSelectionActionBar
import com.example.ui.editor.PixelLabQuickBar
import com.example.ui.editor.ToolType
import com.example.ui.editor.VectorizerDialog
import com.example.ui.editor.isToolCompatibleWithLayer
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class UiPolishVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: PixelVectDatabase
    private lateinit var vm: EditorViewModel

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, PixelVectDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        vm = EditorViewModel(app, PixelVectRepository(db.dao()))
    }

    @After
    fun tearDown() {
        vm.viewModelScope.cancel()
        db.close()
    }

    @Test
    fun categorizedToolbarDisplaysCompactLabelsAnd48dpTouchTargets() {
        var activeTool by mutableStateOf(ToolType.PEN)
        val photoLayer = DesignLayer(
            id = "photo_1",
            name = "Photo",
            type = LayerType.IMAGE,
            x = 0f,
            y = 0f,
            width = 300f,
            height = 300f
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                Row {
                    CategorizedStudioToolbar(
                        activeTool = activeTool,
                        clipboardCount = 1,
                        selectedLayer = photoLayer,
                        marqueeSelectMode = false,
                        isVertical = false,
                        onToolSelect = { activeTool = it },
                        onOpenMedia = {},
                        onQuickPaste = {}
                    )
                }
            }
        }

        // Verify all 5 category labels and pinned Media label render visibly for a Photo layer
        listOf("Select", "Draw", "Create", "Retouch", "Cut", "Media").forEach { label ->
            composeTestRule.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        }

        // Verify every category button and pinned Media button meets >= 48dp accessibility touch targets
        listOf(
            "tool_category_select",
            "tool_category_draw",
            "tool_category_create",
            "tool_category_retouch",
            "tool_category_cut",
            "tool_insert_media"
        ).forEach { tag ->
            composeTestRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun vectorizerDialogRendersInLightAndDarkMaterial3Themes() {
        var isDark by mutableStateOf(false)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = isDark, dynamicColor = false) {
                VectorizerDialog(
                    onCreateProjectWithLayers = { _, _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("vectorizer_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Pro Vectorizer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vectorizer_generate_button").performScrollTo().assertIsDisplayed()

        // Switch dynamically to Dark Theme and confirm clean recomposition
        isDark = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vectorizer_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vectorizer_generate_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun floatingQuickActionBarUses48dpAccessibleTouchTargets() {
        var duplicated = false
        var deleted = false
        val textLayer = DesignLayer(
            id = "text_1",
            name = "Headline",
            type = LayerType.TEXT,
            text = "Hello",
            x = 20f,
            y = 20f,
            width = 160f,
            height = 60f
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                FloatingSelectionActionBar(
                    selectedLayers = listOf(textLayer),
                    onDuplicate = { duplicated = true },
                    onDelete = { deleted = true },
                    onToggleLock = {},
                    onMoveForward = {},
                    onMoveBackward = {},
                    onOpacityChange = {},
                    onGroup = {},
                    onUngroup = {},
                    onEditText = {}
                )
            }
        }

        listOf(
            "fab_edit_text",
            "fab_duplicate",
            "fab_opacity",
            "fab_bring_forward",
            "fab_send_backward",
            "fab_toggle_lock",
            "fab_delete"
        ).forEach { tag ->
            composeTestRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }

        composeTestRule.onNodeWithTag("fab_duplicate").performClick()
        assertTrue(duplicated)
        composeTestRule.onNodeWithTag("fab_delete").performClick()
        assertTrue(deleted)
    }

    @Test
    fun colorPickerApplyAutoClosesModalAndAppliesSolidColorToGradientShape() {
        vm.createNewProject("Solid Color Test", 1080f, 1080f)

        val gradientShape = DesignLayer(
            id = "shape_grad_1",
            name = "Gradient Rect",
            type = LayerType.RECTANGLE,
            x = 100f,
            y = 100f,
            width = 240f,
            height = 240f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFF263CD9.toInt(),
            fillColorEnd = 0xFFE91E63.toInt()
        )
        vm.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, gradientShape))

        // Open Color Picker targeting FILL -> Apply Color -> modal auto-closes & switches shape to SOLID
        vm.handleIntent(EditorIntent.ShowColorPicker(show = true, fill = true, target = "FILL"))
        assertTrue(vm.state.value.showColorPicker)

        val emerald = 0xFF00C853.toInt()
        vm.handleIntent(EditorIntent.UpdateColor(emerald))

        assertFalse("Color picker must auto-close on Apply", vm.state.value.showColorPicker)
        val updatedShape = vm.state.value.layers.first { it.id == "shape_grad_1" }
        assertEquals(FillType.SOLID, updatedShape.fillType)
        assertEquals(emerald, updatedShape.fillColor)
        assertTrue(updatedShape.fillEnabled)
    }

    @Test
    fun layerAwareToolsHideIncompatibleActionsAndAutoSwitchToSelect() {
        vm.createNewProject("Layer Tools Test", 1080f, 1080f)

        val photo = DesignLayer(id = "p1", name = "Photo", type = LayerType.IMAGE, x = 0f, y = 0f, width = 300f, height = 300f)
        val shape = DesignLayer(id = "s1", name = "Star", type = LayerType.STAR, x = 50f, y = 50f, width = 180f, height = 180f)
        vm.handleIntent(EditorIntent.AddLayer(LayerType.IMAGE, photo))
        vm.handleIntent(EditorIntent.AddLayer(LayerType.STAR, shape))

        // Verify compatibility helper
        assertTrue(isToolCompatibleWithLayer(ToolType.LIQUIFY, photo))
        assertFalse(isToolCompatibleWithLayer(ToolType.LIQUIFY, shape))
        assertTrue(isToolCompatibleWithLayer(ToolType.SHAPE_BUILDER, shape))
        assertFalse(isToolCompatibleWithLayer(ToolType.SHAPE_BUILDER, photo))

        // Select Photo -> activate Liquify -> switch to Star shape -> must auto-switch to SELECT
        vm.handleIntent(EditorIntent.SelectLayer("p1"))
        vm.handleIntent(EditorIntent.SetTool(ToolType.LIQUIFY))
        assertEquals(ToolType.LIQUIFY, vm.state.value.activeTool)

        vm.handleIntent(EditorIntent.SelectLayer("s1"))
        assertEquals(ToolType.SELECT, vm.state.value.activeTool)
    }

    @Test
    fun quickBarShowsSolidColorForShapesAndFiltersByLayerType() {
        var selectedLayer by mutableStateOf<DesignLayer?>(
            DesignLayer(
                id = "rect_q1",
                name = "Rectangle",
                type = LayerType.RECTANGLE,
                x = 40f,
                y = 40f,
                width = 200f,
                height = 200f
            )
        )
        var activeTray by mutableStateOf<String?>(null)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                PixelLabQuickBar(
                    selectedLayer = selectedLayer,
                    activeTray = activeTray,
                    perspectiveEditMode = false,
                    artboardBgType = ArtboardBackgroundType.SOLID,
                    onSelectTray = { activeTray = it },
                    onTogglePerspective = {},
                    onIntent = {}
                )
            }
        }

        // Shape shows Solid Color & Gradient, hides photo-only Crop & text-only Styles
        composeTestRule.onNodeWithTag("pixellab_chip_fill_color").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pixellab_chip_gradient").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pixellab_chip_crop").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pixellab_chip_styles").assertDoesNotExist()

        // Switch to Photo -> hides Color/Gradient, shows Crop & Adjust
        selectedLayer = DesignLayer(
            id = "img_q1",
            name = "Photo",
            type = LayerType.IMAGE,
            x = 0f,
            y = 0f,
            width = 300f,
            height = 300f
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pixellab_chip_crop").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pixellab_chip_adjust").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pixellab_chip_fill_color").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pixellab_chip_gradient").assertDoesNotExist()
    }

    @Test
    fun enlargingTextFontSizeAutomaticallyEnlarges4PointBoundingBoxCentered() {
        vm.createNewProject("Text Bounds Test", 1080f, 1080f)

        val textLayer = DesignLayer(
            id = "txt_1",
            name = "Headline",
            type = LayerType.TEXT,
            text = "PIXELVECT",
            textSize = 40f,
            x = 200f,
            y = 200f,
            width = 240f,
            height = 80f
        )
        vm.handleIntent(EditorIntent.AddLayer(LayerType.TEXT, textLayer))

        val originalCenterX = textLayer.x + textLayer.width / 2f
        val originalCenterY = textLayer.y + textLayer.height / 2f

        // Enlarge font size from 40f -> 80f (2x)
        vm.handleIntent(EditorIntent.UpdateLayer(textLayer.copy(textSize = 80f), saveUndo = true))

        val enlarged = vm.state.value.layers.first { it.id == "txt_1" }
        assertTrue("4-point box width should grow when font size doubles", enlarged.width >= textLayer.width * 1.95f)
        assertTrue("4-point box height should grow when font size doubles", enlarged.height >= textLayer.height * 1.95f)
        assertEquals(originalCenterX, enlarged.x + enlarged.width / 2f, 0.5f)
        assertEquals(originalCenterY, enlarged.y + enlarged.height / 2f, 0.5f)
    }

    @Test
    fun photoshopAndIllustratorShapeCustomizationSupportsIndependentCornersPieArcsAndBezierConversion() {
        vm.createNewProject("Shape Customization Test", 1080f, 1080f)
        val rect = DesignLayer(
            id = "rect_custom",
            name = "Custom Rect",
            type = LayerType.RECTANGLE,
            x = 100f,
            y = 100f,
            width = 240f,
            height = 160f,
            unlinkCorners = true,
            cornerRadiusTL = 48f,
            cornerRadiusTR = 12f,
            cornerRadiusBR = 64f,
            cornerRadiusBL = 0f,
            cornerStyle = CornerStyle.CUTOUT,
            skewX = 15f
        )
        val radii = rect.effectiveCornerRadii()
        assertEquals(48f, radii[0], 0.1f)
        assertEquals(12f, radii[1], 0.1f)
        assertEquals(64f, radii[2], 0.1f)
        assertEquals(0f, radii[3], 0.1f)

        // Verify JSON round-trip preserves independent corners, pie angles, vertex rounding, and skew
        val roundTrip = DesignLayer.fromJson(rect.toJson())
        assertTrue(roundTrip.unlinkCorners)
        assertEquals(48f, roundTrip.cornerRadiusTL, 0.1f)
        assertEquals(64f, roundTrip.cornerRadiusBR, 0.1f)
        assertEquals(15f, roundTrip.skewX, 0.1f)

        // Convert shape to editable Bezier anchor points
        val pathLayer = com.example.ui.editor.convertShapeToEditablePath(rect)!!
        assertEquals(LayerType.PATH, pathLayer.type)
        assertTrue("Converted rectangle with rounded/cutout corners should have >= 6 Bezier nodes", pathLayer.pathNodes.size >= 6)

        // Verify Circle Pie & Star Vertex Rounding paths generate non-empty bounds
        val pieLayer = DesignLayer(
            id = "pie_1",
            name = "Pie",
            type = LayerType.CIRCLE,
            width = 200f,
            height = 200f,
            startAngle = 30f,
            sweepAngle = 210f,
            pieClosed = true
        )
        val piePath = com.example.ui.canvas.ShapeMath.createPathForLayer(pieLayer)
        assertFalse(piePath.isEmpty)
        val starLayer = DesignLayer(
            id = "star_1",
            name = "Rounded Star",
            type = LayerType.STAR,
            width = 220f,
            height = 220f,
            polygonSides = 5,
            innerRadiusRatio = 0.45f,
            vertexRounding = 0.65f
        )
        val roundedStarPath = com.example.ui.canvas.ShapeMath.createPathForLayer(starLayer)
        assertFalse(roundedStarPath.isEmpty)
    }

    @Test
    fun illustratorTypographySupportsTextCaseGlyphScaleEnvelopeWarpsAndBundledFonts() {
        val textLayer = DesignLayer(
            id = "type_ai",
            name = "Illustrator Type",
            type = LayerType.TEXT,
            text = "vector studio pro",
            fontName = "Playfair Display",
            textCase = TextCaseMode.TITLE_CASE,
            textScaleX = 1.25f,
            textScaleY = 0.9f,
            baselineShift = -8f,
            envelopeWarpType = EnvelopeWarpType.FLAG,
            envelopeBend = 0.55f
        )
        assertEquals("Vector Studio Pro", textLayer.formattedDisplayText())
        assertEquals("VECTOR STUDIO PRO", textLayer.copy(textCase = TextCaseMode.UPPERCASE).formattedDisplayText())

        // Verify JSON serialization preserves typography and envelope warp fields
        val decoded = DesignLayer.fromJson(textLayer.toJson())
        assertEquals(TextCaseMode.TITLE_CASE, decoded.textCase)
        assertEquals(1.25f, decoded.textScaleX, 0.01f)
        assertEquals(0.9f, decoded.textScaleY, 0.01f)
        assertEquals(-8f, decoded.baselineShift, 0.01f)
        assertEquals(EnvelopeWarpType.FLAG, decoded.envelopeWarpType)

        // Verify expanded built-in Google Fonts catalog (>= 18 entries)
        assertTrue(com.example.ui.editor.CustomFontManager.builtInFonts.size >= 18)
        assertTrue(com.example.ui.editor.CustomFontManager.builtInFonts.contains("Bebas Neue"))
        assertTrue(com.example.ui.editor.CustomFontManager.builtInFonts.contains("Playfair Display"))
        assertTrue(com.example.ui.editor.CustomFontManager.builtInFonts.contains("Pacifico"))
    }

    @Test
    fun vectorDrawingEngineSupportsAdaptiveBitmapLruCacheAndBoundedPathCache() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. Verify adaptive inSampleSize downsampling between interactive canvas preview (1536px) and export (4096px)
        val previewSample = com.example.ui.canvas.VectorDrawingEngine.computeAdaptiveInSampleSize(
            outWidth = 4000,
            outHeight = 3000,
            reqMaxDim = com.example.ui.canvas.VectorDrawingEngine.CANVAS_PREVIEW_MAX_DIM
        )
        val exportSample = com.example.ui.canvas.VectorDrawingEngine.computeAdaptiveInSampleSize(
            outWidth = 4000,
            outHeight = 3000,
            reqMaxDim = com.example.ui.canvas.VectorDrawingEngine.EXPORT_FULL_MAX_DIM
        )
        assertTrue("Interactive canvas should downsample 4000px image (inSampleSize >= 2)", previewSample >= 2)
        assertEquals("High-res export should keep full 4000px image resolution (inSampleSize == 1)", 1, exportSample)

        // 2. Verify bounded pathCache never exceeds MAX_PATH_CACHE_ENTRIES (128)
        val engine = com.example.ui.canvas.VectorDrawingEngine(context, isHighResExportPass = false)
        for (i in 0 until 180) {
            val layer = DesignLayer(
                id = "poly_$i",
                name = "Poly $i",
                type = LayerType.STAR,
                width = 100f + i * 2f,
                height = 100f + i * 2f,
                polygonSides = 5 + (i % 7),
                vertexRounding = (i % 10) * 0.08f
            )
            val path = engine.buildShapePath(layer)
            assertFalse(path.isEmpty)
        }
        assertTrue(
            "Path cache size (${engine.getPathCacheSize()}) must stay bounded at <= ${com.example.ui.canvas.VectorDrawingEngine.MAX_PATH_CACHE_ENTRIES}",
            engine.getPathCacheSize() <= com.example.ui.canvas.VectorDrawingEngine.MAX_PATH_CACHE_ENTRIES
        )
    }

    @Test
    fun offlineProCompositingSupportsClipToLayerBelowTrackMattesAndMakeClippingMaskGroup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        vm.createNewProject("Clipping & Track Matte Test", 400f, 400f)

        val baseCircle = DesignLayer(
            id = "base_circle",
            name = "Base Circle",
            type = LayerType.CIRCLE,
            x = 100f,
            y = 100f,
            width = 200f,
            height = 200f,
            fillColor = 0xFFFFFFFF.toInt(),
            fillEnabled = true
        ).copy(
            clippingMatteMode = ClippingMatteMode.ALPHA_MATTE
        )
        val clippedRect1 = DesignLayer(
            id = "clip_rect_1",
            name = "Clipped Red",
            type = LayerType.RECTANGLE,
            x = 0f,
            y = 0f,
            width = 400f,
            height = 400f,
            fillColor = 0xFFFF1744.toInt(),
            fillEnabled = true
        )
        val clippedRect2 = DesignLayer(
            id = "clip_rect_2",
            name = "Top Mask Circle",
            type = LayerType.CIRCLE,
            x = 120f,
            y = 120f,
            width = 160f,
            height = 160f,
            fillColor = 0xFF00E676.toInt(),
            fillEnabled = true
        )

        vm.handleIntent(EditorIntent.AddLayer(LayerType.CIRCLE, baseCircle))
        vm.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, clippedRect1))
        vm.handleIntent(EditorIntent.AddLayer(LayerType.CIRCLE, clippedRect2))

        // 1. Test Photoshop-style Clip to Layer Below (↳) and Track Matte Mode
        vm.handleIntent(EditorIntent.ToggleClipToBelow("clip_rect_1"))
        vm.handleIntent(EditorIntent.SetClippingMatteMode("base_circle", ClippingMatteMode.LUMA_MATTE))
        val updatedClip1 = vm.state.value.layers.first { it.id == "clip_rect_1" }
        val updatedBase = vm.state.value.layers.first { it.id == "base_circle" }
        assertTrue(updatedClip1.clipToBelow)
        assertEquals(ClippingMatteMode.LUMA_MATTE, updatedBase.clippingMatteMode)

        // Verify JSON serialization round-trip for clipToBelow and clippingMatteMode
        val decodedClip1 = DesignLayer.fromJson(updatedClip1.toJson())
        val decodedBase = DesignLayer.fromJson(updatedBase.toJson())
        assertTrue(decodedClip1.clipToBelow)
        assertEquals(ClippingMatteMode.LUMA_MATTE, decodedBase.clippingMatteMode)

        // 2. Test Illustrator-style Make Clipping Mask Group (topmost selected object becomes base mask below clipped children)
        vm.handleIntent(EditorIntent.SelectLayer("clip_rect_1", toggle = false))
        vm.handleIntent(EditorIntent.SelectLayer("clip_rect_2", toggle = true))
        vm.handleIntent(EditorIntent.MakeClippingMaskGroup)
        val afterMaskGroup = vm.state.value.layers
        val topMaskIdx = afterMaskGroup.indexOfFirst { it.id == "clip_rect_2" }
        val childIdx = afterMaskGroup.indexOfFirst { it.id == "clip_rect_1" }
        assertTrue("Top mask object should be placed directly below the clipped child", topMaskIdx < childIdx)
        assertTrue(afterMaskGroup[topMaskIdx].isClippingMask)
        assertTrue(afterMaskGroup[childIdx].clipToBelow)

        // 3. Verify pixel-accurate Track Matte compositing in VectorDrawingEngine
        val engine = com.example.ui.canvas.VectorDrawingEngine(context)
        val outBmp = android.graphics.Bitmap.createBitmap(400, 400, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(outBmp)
        engine.render(
            canvas = canvas,
            layers = listOf(
                baseCircle.copy(clippingMatteMode = ClippingMatteMode.ALPHA_MATTE),
                clippedRect1.copy(clipToBelow = true)
            ),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT,
            gpuShadersEnabled = false
        )
        // Inside the base circle center (200, 200) should have the clipped red pixel, while outside corner (10, 10) must be transparent
        val centerAlpha = android.graphics.Color.alpha(outBmp.getPixel(200, 200))
        val cornerAlpha = android.graphics.Color.alpha(outBmp.getPixel(10, 10))
        assertTrue("Center of clipped circle should be opaque ($centerAlpha)", centerAlpha > 200)
        assertEquals("Outside base circle must be clipped to transparent", 0, cornerAlpha)
        outBmp.recycle()
    }

    @Test
    fun offlineLayerOverlaysCutoutBrushesContiguousChromaKeyFiltersAndVectorBlend() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. Verify Gradient Overlay, Pattern Overlay, Contiguous Chroma Key, and Filter fields round-trip through JSON
        val styledLayer = DesignLayer(
            id = "styled_fx",
            name = "Styled FX",
            type = LayerType.RECTANGLE,
            width = 160f,
            height = 160f,
            eraseColorEnabled = true,
            creativeFilterType = CreativeFilterType.HALFTONE
        ).copy(
            gradientOverlayEnabled = true,
            gradientOverlayType = FillType.RADIAL_GRADIENT,
            gradientOverlayStartColor = 0xFF00E5FF.toInt(),
            gradientOverlayEndColor = 0xFF7C4DFF.toInt(),
            gradientOverlayAngle = 60f,
            gradientOverlayOpacity = 0.8f,
            patternOverlayEnabled = true,
            patternOverlayMotif = PatternMotif.HEXAGONS,
            patternOverlayColor = 0xFFFFEA00.toInt(),
            patternOverlayScale = 24f,
            patternOverlayOpacity = 0.55f,
            eraseColorContiguous = true,
            eraseColorSpillSuppression = 0.7f,
            filterCellSize = 14f,
            filterAngle = 35f,
            aberrationShiftPx = 9f
        )
        val roundTrip = DesignLayer.fromJson(styledLayer.toJson())
        assertTrue(roundTrip.gradientOverlayEnabled)
        assertEquals(FillType.RADIAL_GRADIENT, roundTrip.gradientOverlayType)
        assertTrue(roundTrip.patternOverlayEnabled)
        assertEquals(PatternMotif.HEXAGONS, roundTrip.patternOverlayMotif)
        assertTrue(roundTrip.eraseColorContiguous)
        assertEquals(0.7f, roundTrip.eraseColorSpillSuppression, 0.01f)
        assertEquals(CreativeFilterType.HALFTONE, roundTrip.creativeFilterType)
        assertEquals(14f, roundTrip.filterCellSize, 0.01f)
        assertEquals(9f, roundTrip.aberrationShiftPx, 0.01f)

        // Render styled layer with Gradient + Pattern Overlays without error
        val engine = com.example.ui.canvas.VectorDrawingEngine(context)
        val overlayBmp = android.graphics.Bitmap.createBitmap(200, 200, android.graphics.Bitmap.Config.ARGB_8888)
        engine.render(
            canvas = android.graphics.Canvas(overlayBmp),
            layers = listOf(styledLayer.copy(creativeFilterType = CreativeFilterType.NONE, eraseColorEnabled = false)),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT,
            gpuShadersEnabled = false
        )
        assertTrue(android.graphics.Color.alpha(overlayBmp.getPixel(80, 80)) > 180)
        overlayBmp.recycle()

        // 2. Verify Interactive Keep (+) and Remove (-) Background Cutout Brushes & Offline Filters
        val srcBmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        for (y in 0 until 64) {
            for (x in 0 until 64) {
                val isCenter = x in 18..46 && y in 18..46
                srcBmp.setPixel(x, y, if (isCenter) 0xFF2979FF.toInt() else 0xFF00E676.toInt())
            }
        }
        val cutout = com.example.ui.canvas.PhotoCompositingEngine.removeBackgroundWithSeedStrokes(
            source = srcBmp,
            sensitivity = 0.55f,
            featherPx = 1f,
            decontaminate = 0.6f,
            keepStrokesNorm = listOf(listOf(0.5f to 0.5f)),
            removeStrokesNorm = listOf(listOf(0.05f to 0.05f)),
            brushRadiusNorm = 0.08f
        )
        assertEquals("Border green background should be removed to transparent", 0, android.graphics.Color.alpha(cutout.getPixel(2, 2)))
        assertTrue("Center blue subject with Keep (+) stroke should remain opaque", android.graphics.Color.alpha(cutout.getPixel(32, 32)) > 220)
        cutout.recycle()

        val halftone = com.example.ui.canvas.PhotoCompositingEngine.applyHalftoneFilter(srcBmp, 8f, 45f, 0xFF11131D.toInt(), 0xFFFFFFFF.toInt())
        val pixelated = com.example.ui.canvas.PhotoCompositingEngine.applyPixelateFilter(srcBmp, 8f)
        val crystallized = com.example.ui.canvas.PhotoCompositingEngine.applyCrystallizeFilter(srcBmp, 10f)
        val aberrated = com.example.ui.canvas.PhotoCompositingEngine.applyChromaticAberrationFilter(srcBmp, 6f, 0f)
        assertEquals(64, halftone.width)
        assertEquals(64, pixelated.width)
        assertEquals(64, crystallized.width)
        assertEquals(64, aberrated.width)
        halftone.recycle()
        pixelated.recycle()
        crystallized.recycle()
        aberrated.recycle()
        srcBmp.recycle()

        // 3. Verify Illustrator Vector Blend Tool with smooth cubic Bezier tangents
        val startShape = DesignLayer(
            id = "blend_a",
            name = "Start Star",
            type = LayerType.STAR,
            x = 40f,
            y = 40f,
            width = 120f,
            height = 120f,
            fillColor = 0xFFFF1744.toInt(),
            skewX = -10f
        )
        val endShape = DesignLayer(
            id = "blend_b",
            name = "End Circle",
            type = LayerType.CIRCLE,
            x = 260f,
            y = 220f,
            width = 180f,
            height = 180f,
            fillColor = 0xFF00E5FF.toInt(),
            skewX = 14f
        )
        val blendSteps = com.example.ui.editor.IllustratorGeometryEngine.generateBlendLayers(
            layerA = startShape,
            layerB = endShape,
            steps = 5,
            curvedSpine = true
        )
        assertEquals("Should return 1 Blend Group + 5 intermediate child steps", 6, blendSteps.size)
        val childPaths = blendSteps.filter { it.type == LayerType.PATH }
        assertEquals(5, childPaths.size)
        assertTrue("Intermediate blend steps should be smooth PATH contours", childPaths.all { it.pathNodes.size >= 16 })
        assertTrue("Intermediate blend steps should have smooth cubic Bezier tangents", childPaths.first().pathNodes.any { it.cp1x != it.x || it.cp1y != it.y })
    }

    @Test
    fun pixelVect1To1SvgRetraceAndMaterialTheme_parsesAndRendersCorrectly() {
        val parsed = com.example.ui.editor.parseSvgToLayers(com.example.ui.editor.PIXELVECT_OFFICIAL_LOGO_SVG)
        assertEquals(1280f, parsed.width, 0.1f)
        assertEquals(1280f, parsed.height, 0.1f)
        assertEquals("Should parse 4 editable vector layers from the 1:1 PixelVect SVG", 4, parsed.layers.size)

        val badge = parsed.layers[0]
        assertEquals(LayerType.RECTANGLE, badge.type)
        assertEquals(0xFF0035EA.toInt(), badge.fillColor)
        assertEquals(217.67f, badge.cornerRadius, 0.5f)

        val accentCircle = parsed.layers[1]
        assertEquals(LayerType.CIRCLE, accentCircle.type)
        assertTrue("Corner accent circle should clip to the blue squircle badge below it", accentCircle.clipToBelow)

        val pixelWordmark = parsed.layers[2]
        val vectWordmark = parsed.layers[3]
        assertEquals(LayerType.PATH, pixelWordmark.type)
        assertEquals(LayerType.PATH, vectWordmark.type)
        assertTrue("Pixel wordmark should contain multiple subpaths (glyphs + counter holes)", pixelWordmark.pathNodes.count { it.isMoveTo } >= 6)
        assertTrue("Vect wordmark should contain multiple subpaths (glyphs + counter holes)", vectWordmark.pathNodes.count { it.isMoveTo } >= 5)

        val templates = com.example.ui.editor.offlineStarterTemplates()
        assertEquals("tpl_pixelvect_brand_svg", templates.first().id)
        assertEquals(0xFF0035EA.toInt(), templates.first().accentColor)

        assertEquals(androidx.compose.ui.graphics.Color(0xFF0035EA), com.example.ui.theme.BentoIndigoPrimary)
    }

    @Test
    fun liveIntertwineWeavingAndAdrenoMaliGpuAccelerator_weavesOverUnderAndClassifiesVendors() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. Verify Multi-Vendor GPU classification & tile-grid bounds alignment (Adreno 32x32, Mali 16x16, Xclipse, PowerVR)
        assertEquals(
            com.example.ui.canvas.GpuVendorArchitecture.QUALCOMM_ADRENO,
            com.example.ui.canvas.GpuHardwareAccelerator.classifyVendorArchitecture("Qualcomm", "Adreno (TM) 740", "Snapdragon 8 Gen 2")
        )
        assertEquals(
            com.example.ui.canvas.GpuVendorArchitecture.ARM_MALI_IMMORTALIS,
            com.example.ui.canvas.GpuHardwareAccelerator.classifyVendorArchitecture("ARM", "Mali-G715-Immortalis MC11", "Tensor G3")
        )
        assertEquals(
            com.example.ui.canvas.GpuVendorArchitecture.SAMSUNG_XCLIPSE,
            com.example.ui.canvas.GpuHardwareAccelerator.classifyVendorArchitecture("Samsung", "Samsung Xclipse 940", "Exynos 2400")
        )
        assertEquals(
            com.example.ui.canvas.GpuVendorArchitecture.POWERVR_TBDR,
            com.example.ui.canvas.GpuHardwareAccelerator.classifyVendorArchitecture("Imagination Technologies", "PowerVR Rogue GE8320", "")
        )

        val rawRect = android.graphics.RectF(3f, 5f, 100f, 110f)
        val adrenoAligned = com.example.ui.canvas.GpuHardwareAccelerator.alignBoundsToGpuTileGrid(rawRect, 32)
        assertEquals(0f, adrenoAligned.left, 0.01f)
        assertEquals(0f, adrenoAligned.top, 0.01f)
        assertEquals(128f, adrenoAligned.width(), 0.01f)
        assertEquals(128f, adrenoAligned.height(), 0.01f)

        // 2. Verify Live Intertwine & Overlap Weaving over-and-under z-order inversion
        vm.createNewProject("Intertwine Weave Test", 300f, 300f)

        // Lower layer (Blue horizontal bar from x=20..280, y=110..190)
        val lowerBar = DesignLayer(
            id = "lower_blue_bar",
            name = "Lower Blue Bar",
            type = LayerType.RECTANGLE,
            x = 20f,
            y = 110f,
            width = 260f,
            height = 80f,
            fillEnabled = true,
            fillColor = 0xFF0035EA.toInt(),
            strokeWidth = 0f
        )
        // Upper layer (Red vertical bar from x=60..240, y=40..260, overlapping at both left x=90 and right x=210)
        val upperBar = DesignLayer(
            id = "upper_red_bar",
            name = "Upper Red Bar",
            type = LayerType.RECTANGLE,
            x = 60f,
            y = 40f,
            width = 180f,
            height = 220f,
            fillEnabled = true,
            fillColor = 0xFFFF1744.toInt(),
            strokeWidth = 0f
        )
        vm.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, lowerBar))
        vm.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, upperBar))

        // Add a circular Tap-to-Flip weave zone at left crossing (95, 150) with radius 36px on the lower layer
        vm.handleIntent(
            EditorIntent.AddIntertwineTapZone(
                layerId = "lower_blue_bar",
                artboardX = 95f,
                artboardY = 150f,
                radius = 36f
            )
        )
        // Also test Freehand Lasso Weave zone serialization round-trip
        val afterTap = vm.state.value.layers.first { it.id == "lower_blue_bar" }
        assertEquals(1, afterTap.intertwineZones.size)
        val decodedLower = DesignLayer.fromJson(afterTap.toJson())
        assertEquals(1, decodedLower.intertwineZones.size)
        assertEquals(95f, decodedLower.intertwineZones.first().centerX, 0.1f)

        // Render both layers and check pixels:
        // At (95, 150) inside the weave zone, lowerBlueBar (0xFF0035EA) must pass OVER upperRedBar!
        // At (205, 150) outside the weave zone, upperRedBar (0xFFFF1744) must remain ON TOP of lowerBlueBar!
        val engine = com.example.ui.canvas.VectorDrawingEngine(context)
        val bmp = android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888)
        engine.render(
            canvas = android.graphics.Canvas(bmp),
            layers = vm.state.value.layers,
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT,
            gpuShadersEnabled = false
        )
        val wovenPixel = bmp.getPixel(95, 150)
        val unwovenPixel = bmp.getPixel(205, 150)
        assertTrue(
            "Inside weave zone (95, 150), lower blue layer should render OVER upper red layer (blue=${android.graphics.Color.blue(wovenPixel)}, red=${android.graphics.Color.red(wovenPixel)})",
            android.graphics.Color.blue(wovenPixel) > 200 && android.graphics.Color.red(wovenPixel) < 50
        )
        assertTrue(
            "Outside weave zone (205, 150), upper red layer should remain OVER lower blue layer (red=${android.graphics.Color.red(unwovenPixel)}, blue=${android.graphics.Color.blue(unwovenPixel)})",
            android.graphics.Color.red(unwovenPixel) > 200 && android.graphics.Color.blue(unwovenPixel) < 100
        )
        bmp.recycle()
    }

    @Test
    fun liveEnvelopeWarpImageTraceInnerGlowSatinDoubleStrokeAndPerspectiveMockups_workEndToEnd() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        vm.createNewProject("Pro Warp & Trace Test", 400f, 400f)

        // 1. Verify EnvelopeWarpType.TWIST geometry deformation
        val twistedPt = com.example.ui.editor.IllustratorGeometryEngine.deformPointByEnvelope(
            x = 30f,
            y = 30f,
            w = 200f,
            h = 200f,
            warpType = EnvelopeWarpType.TWIST,
            bend = 0.75f,
            distortH = 0.1f,
            distortV = -0.1f
        )
        assertTrue(
            "TWIST envelope warp should displace non-center points",
            kotlin.math.abs(twistedPt.x - 30f) > 1f || kotlin.math.abs(twistedPt.y - 30f) > 1f
        )

        // 2. Verify In-Canvas Multi-Color Image Trace (Bitmap -> Editable Vector PATH layers)
        val traceSrcBmp = android.graphics.Bitmap.createBitmap(80, 80, android.graphics.Bitmap.Config.ARGB_8888)
        for (y in 0 until 80) {
            for (x in 0 until 80) {
                val color = when {
                    x in 10..35 && y in 10..70 -> 0xFF0035EA.toInt() // Royal blue block
                    x in 45..70 && y in 10..70 -> 0xFFFF1744.toInt() // Crimson block
                    else -> 0xFFFFFFFF.toInt() // White background
                }
                traceSrcBmp.setPixel(x, y, color)
            }
        }
        val tracedVectors = com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine.traceBitmapToVectorLayers(
            source = traceSrcBmp,
            targetX = 50f,
            targetY = 50f,
            targetWidth = 200f,
            targetHeight = 200f,
            colorCount = 2,
            smoothing = 0.6f,
            cornerThreshold = 1.0f,
            ignoreWhiteBackground = true,
            baseLayerName = "Logo Trace"
        )
        traceSrcBmp.recycle()
        assertTrue("Multi-color image trace should extract at least 2 vector PATH layers", tracedVectors.size >= 2)
        assertTrue(tracedVectors.all { it.type == LayerType.PATH && it.pathNodes.size >= 4 })

        // 3. Verify 4-Corner Perspective Mockup Preset & Inner Glow + Satin + Double Stroke Gap serialization & rendering
        val baseLayer = DesignLayer(
            id = "pro_fx_layer",
            name = "Pro FX Rect",
            type = LayerType.RECTANGLE,
            x = 60f,
            y = 60f,
            width = 220f,
            height = 140f,
            fillEnabled = true,
            fillColor = 0xFF0035EA.toInt(),
            strokeWidth = 4f,
            strokeColor = 0xFFFFFFFF.toInt(),
            outerStrokeEnabled = true,
            outerStrokeWidth = 6f,
            outerStrokeColor = 0xFF00E5FF.toInt()
        ).updateProStyle {
            copy(
                innerGlowEnabled = true,
                innerGlowColor = 0xFFFFEA00.toInt(),
                innerGlowOpacity = 0.8f,
                innerGlowRadius = 18f,
                innerGlowChoke = 0.25f,
                satinEnabled = true,
                satinColor = 0xFF000000.toInt(),
                satinOpacity = 0.5f,
                satinAngle = 125f,
                satinDistance = 14f,
                satinBlur = 16f,
                outerStrokeGap = 8f,
                outerStrokeOpacity = 0.9f
            )
        }
        val mockupLayer = com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine.applyMockupPreset(
            layer = baseLayer,
            preset = com.example.data.model.PerspectiveMockupPreset.BILLBOARD_TILT_LEFT
        )
        assertTrue(mockupLayer.perspectivePinModeActive)
        assertEquals(com.example.data.model.PerspectiveMockupPreset.BILLBOARD_TILT_LEFT, mockupLayer.mockupPreset)
        assertTrue(
            "Mockup preset should set non-zero 4-corner perspective offsets",
            kotlin.math.abs(mockupLayer.quadTopLeftY) > 0.1f || kotlin.math.abs(mockupLayer.quadTopRightY) > 0.1f
        )

        val roundTrip = DesignLayer.fromJson(mockupLayer.toJson())
        assertTrue(roundTrip.innerGlowEnabled)
        assertEquals(18f, roundTrip.innerGlowRadius, 0.1f)
        assertTrue(roundTrip.satinEnabled)
        assertEquals(8f, roundTrip.outerStrokeGap, 0.1f)
        assertEquals(com.example.data.model.PerspectiveMockupPreset.BILLBOARD_TILT_LEFT, roundTrip.mockupPreset)

        val engine = com.example.ui.canvas.VectorDrawingEngine(context)
        val renderBmp = android.graphics.Bitmap.createBitmap(400, 400, android.graphics.Bitmap.Config.ARGB_8888)
        engine.render(
            canvas = android.graphics.Canvas(renderBmp),
            layers = listOf(roundTrip),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT,
            gpuShadersEnabled = false
        )
        assertTrue("Rendered layer with Inner Glow, Satin, Double Stroke Gap, and Mockup shading should produce visible pixels", android.graphics.Color.alpha(renderBmp.getPixel(170, 130)) > 180)
        renderBmp.recycle()
    }

    @Test
    fun proStudio6Tracks_vectorBrushPuppetWarp3DRevolveLiveBooleanFreeformGradientAndSmartMockups_workEndToEnd() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val engine = com.example.ui.canvas.VectorDrawingEngine(context)

        // 1. Verify JSON Serialization Round-Trip for all 6 tracks in LayerProWarpAndStyleConfig
        val configuredLayer = DesignLayer(
            id = "pro_6_tracks_layer",
            name = "Pro 6 Tracks Layer",
            type = LayerType.STAR,
            x = 50f,
            y = 50f,
            width = 180f,
            height = 180f,
            fillEnabled = true,
            fillColor = 0xFF00E5FF.toInt(),
            strokeWidth = 6f,
            strokeColor = 0xFFFFFFFF.toInt(),
            is3DEnabled = true,
            depth3D = 20f
        ).updateProStyle {
            copy(
                vectorBrushMode = com.example.data.model.VectorBrushMode.PATTERN_REPEAT,
                vectorBrushMotif = com.example.data.model.VectorBrushMotif.LAUREL_LEAF,
                vectorBrushSpacing = 22f,
                vectorBrushScatterJitter = 0.25f,
                vectorBrushScaleJitter = 0.15f,
                vectorBrushAngleJitter = 12f,
                vectorBrushFollowTangent = true,
                vectorBrushSourceLayerId = "source_motif_id",
                puppetPins = listOf(
                    com.example.data.model.PuppetWarpPin(
                        id = "pin_a",
                        originU = 0.25f,
                        originV = 0.25f,
                        currentU = 0.15f,
                        currentV = 0.10f,
                        stiffness = 1.5f
                    ),
                    com.example.data.model.PuppetWarpPin(
                        id = "pin_b",
                        originU = 0.75f,
                        originV = 0.75f,
                        currentU = 0.75f,
                        currentV = 0.75f,
                        stiffness = 1.0f
                    )
                ),
                mode3DType = com.example.data.model.Pro3DGeometryMode.REVOLVE_LATHE,
                material3DType = com.example.data.model.Pro3DMaterialPreset.BRUSHED_GOLD,
                revolveSweepDeg = 320f,
                revolveAxisOffsetPx = 12f,
                inflateVolume = 0.85f,
                liveBooleanOp = com.example.data.model.LiveBooleanOperation.SUBTRACT,
                freeformGradientEnabled = true,
                freeformPins = listOf(
                    com.example.data.model.FreeformGradientPin(id = "fp1", u = 0.2f, v = 0.2f, colorArgb = 0xFFFF1744.toInt(), spread = 0.6f),
                    com.example.data.model.FreeformGradientPin(id = "fp2", u = 0.8f, v = 0.8f, colorArgb = 0xFF00E5FF.toInt(), spread = 0.5f),
                    com.example.data.model.FreeformGradientPin(id = "fp3", u = 0.5f, v = 0.2f, colorArgb = 0xFFFFEA00.toInt(), spread = 0.5f)
                ),
                smartMockupTemplate = com.example.data.model.SmartMockupTemplate.TSHIRT_APPAREL,
                smartMockupTintColor = 0xFF1A2238.toInt(),
                smartMockupBlendIntensity = 0.65f
            )
        }

        val decoded = DesignLayer.fromJson(configuredLayer.toJson())
        assertEquals(com.example.data.model.VectorBrushMode.PATTERN_REPEAT, decoded.vectorBrushMode)
        assertEquals(com.example.data.model.VectorBrushMotif.LAUREL_LEAF, decoded.vectorBrushMotif)
        assertEquals("source_motif_id", decoded.vectorBrushSourceLayerId)
        assertEquals(2, decoded.puppetPins.size)
        assertEquals("pin_a", decoded.puppetPins[0].id)
        assertEquals(0.15f, decoded.puppetPins[0].currentU, 0.01f)
        assertEquals(com.example.data.model.Pro3DGeometryMode.REVOLVE_LATHE, decoded.mode3DType)
        assertEquals(com.example.data.model.Pro3DMaterialPreset.BRUSHED_GOLD, decoded.material3DType)
        assertEquals(320f, decoded.revolveSweepDeg, 0.1f)
        assertEquals(com.example.data.model.LiveBooleanOperation.SUBTRACT, decoded.liveBooleanOp)
        assertTrue(decoded.freeformGradientEnabled)
        assertEquals(3, decoded.freeformPins.size)
        // Live Mockups Studio was removed; legacy mockup JSON safely resets to NONE
        assertEquals(com.example.data.model.SmartMockupTemplate.NONE, decoded.smartMockupTemplate)

        // 2. Verify Live On-Canvas Puppet Warp Point & Path Deformation
        val pins = decoded.puppetPins
        val movedPt = com.example.ui.canvas.PuppetWarpAndMockupStudioEngine.deformPointByPuppetPins(
            localX = 50f,
            localY = 50f,
            w = 200f,
            h = 200f,
            pins = pins
        )
        // At (0.25, 0.25) = (50, 50), pin_a moves exactly to currentU/V (0.15, 0.10) = (30, 20)
        assertEquals(30f, movedPt.x, 0.5f)
        assertEquals(20f, movedPt.y, 0.5f)

        val srcPath = android.graphics.Path().apply {
            addRect(20f, 20f, 180f, 180f, android.graphics.Path.Direction.CW)
        }
        val warpedPath = com.example.ui.canvas.PuppetWarpAndMockupStudioEngine.deformPathByPuppetPins(
            sourcePath = srcPath,
            w = 200f,
            h = 200f,
            pins = pins
        )
        assertFalse("Deformed puppet warp path should not be empty", warpedPath.isEmpty)

        // 3. Verify Freeform Multi-Point Gradient Shader Generation
        val freeformShader = com.example.ui.canvas.PuppetWarpAndMockupStudioEngine.createFreeformGradientShader(
            w = 200f,
            h = 200f,
            pins = decoded.freeformPins,
            alpha = 255
        )
        assertTrue("Freeform multi-point gradient shader should be generated", freeformShader != null)

        // 4. Verify Live Non-Destructive Boolean Compound Group Path (UNION & SUBTRACT)
        val groupLayer = DesignLayer(
            id = "live_bool_group",
            name = "Boolean Subtract Group",
            type = LayerType.GROUP,
            x = 20f,
            y = 20f,
            width = 160f,
            height = 160f,
            childIds = listOf("bool_child_1", "bool_child_2")
        ).updateProStyle {
            copy(liveBooleanOp = com.example.data.model.LiveBooleanOperation.SUBTRACT)
        }
        val childBase = DesignLayer(
            id = "bool_child_1",
            name = "Base Rect",
            type = LayerType.RECTANGLE,
            groupId = "live_bool_group",
            x = 0f,
            y = 0f,
            width = 160f,
            height = 160f
        )
        val childCutter = DesignLayer(
            id = "bool_child_2",
            name = "Cutter Circle",
            type = LayerType.CIRCLE,
            groupId = "live_bool_group",
            x = 40f,
            y = 40f,
            width = 80f,
            height = 80f
        )
        val subtractPath = com.example.ui.canvas.PuppetWarpAndMockupStudioEngine.computeLiveBooleanGroupPath(
            groupLayer = groupLayer,
            allLayers = listOf(groupLayer, childBase, childCutter),
            buildLayerLocalPath = { child ->
                android.graphics.Path().apply {
                    if (child.type == LayerType.CIRCLE) {
                        addOval(0f, 0f, child.width, child.height, android.graphics.Path.Direction.CW)
                    } else {
                        addRect(0f, 0f, child.width, child.height, android.graphics.Path.Direction.CW)
                    }
                }
            }
        )
        assertTrue("Live Boolean SUBTRACT compound path should be non-null", subtractPath != null)
        assertFalse("Live Boolean SUBTRACT compound path should be non-empty", subtractPath!!.isEmpty)

        // 5. Verify full render of all 6 features combined through VectorDrawingEngine
        val renderBmp = android.graphics.Bitmap.createBitmap(320, 320, android.graphics.Bitmap.Config.ARGB_8888)
        engine.render(
            canvas = android.graphics.Canvas(renderBmp),
            layers = listOf(decoded),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT,
            gpuShadersEnabled = false
        )
        assertTrue(
            "Rendering layer with Smart Mockup backdrop, 3D Revolve, Freeform Gradient, Puppet Warp, and Vector Brush should produce visible pixels",
            android.graphics.Color.alpha(renderBmp.getPixel(140, 140)) > 150
        )
        renderBmp.recycle()
    }

    @Test
    fun savedGraphicStylesPreserveProStyleAndSvgExportBakesPuppetWarpAndLiveBooleans() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. Verify GraphicStyleData extracts and applies proStyleConfig (3D Material, Vector Brush, Inner Glow, Satin, Freeform Gradient)
        // while preserving target layer spatial pins and weave zones
        val sourceLayer = DesignLayer(
            id = "src_styled",
            name = "Gold Satin Source",
            type = LayerType.STAR,
            width = 180f,
            height = 180f,
            fillColor = 0xFFFFD54F.toInt(),
            strokeWidth = 6f
        ).updateProStyle {
            copy(
                innerGlowEnabled = true,
                innerGlowColor = 0xFFFFFFFF.toInt(),
                innerGlowRadius = 24f,
                satinEnabled = true,
                satinColor = 0xFF3E2723.toInt(),
                outerStrokeGap = 5f,
                vectorBrushMode = com.example.data.model.VectorBrushMode.PATTERN_REPEAT,
                vectorBrushMotif = com.example.data.model.VectorBrushMotif.LAUREL_LEAF,
                mode3DType = com.example.data.model.Pro3DGeometryMode.INFLATE_BALLOON,
                inflateVolume = 0.75f,
                material3DType = com.example.data.model.Pro3DMaterialPreset.BRUSHED_GOLD,
                freeformGradientEnabled = true,
                puppetPins = listOf(
                    com.example.data.model.PuppetWarpPin("src_pin", 0.5f, 0.5f, 0.7f, 0.6f)
                )
            )
        }

        val extractedStyle = com.example.ui.editor.extractGraphicStyle(sourceLayer)
        val encodedJson = com.example.ui.editor.serializeGraphicStylePresets(
            listOf(
                com.example.ui.editor.GraphicStylePreset(
                    id = "custom_gold_balloon",
                    name = "Studio Gold Balloon",
                    style = extractedStyle,
                    isBuiltIn = false
                )
            )
        )
        val decodedPresets = com.example.ui.editor.deserializeGraphicStylePresets(encodedJson)
        assertEquals(1, decodedPresets.size)
        val restoredStyle = decodedPresets.first().style
        assertTrue(restoredStyle.proStyle.innerGlowEnabled)
        assertTrue(restoredStyle.proStyle.satinEnabled)
        assertEquals(com.example.data.model.VectorBrushMotif.LAUREL_LEAF, restoredStyle.proStyle.vectorBrushMotif)
        assertEquals(com.example.data.model.Pro3DGeometryMode.INFLATE_BALLOON, restoredStyle.proStyle.mode3DType)
        assertEquals(com.example.data.model.Pro3DMaterialPreset.BRUSHED_GOLD, restoredStyle.proStyle.material3DType)

        val existingTargetPin = com.example.data.model.PuppetWarpPin("target_pin", 0.25f, 0.25f, 0.35f, 0.40f)
        val targetLayer = DesignLayer(
            id = "target_circle",
            name = "Target Circle",
            type = LayerType.CIRCLE,
            x = 40f,
            y = 40f,
            width = 160f,
            height = 160f
        ).updateProStyle {
            copy(puppetPins = listOf(existingTargetPin))
        }

        val styledTarget = com.example.ui.editor.applyGraphicStyle(targetLayer, restoredStyle)
        assertTrue(styledTarget.proStyle.innerGlowEnabled)
        assertTrue(styledTarget.proStyle.satinEnabled)
        assertEquals(com.example.data.model.Pro3DMaterialPreset.BRUSHED_GOLD, styledTarget.proStyle.material3DType)
        // Spatial puppet pins on target must be preserved rather than overwritten by source style
        assertEquals(1, styledTarget.proStyle.puppetPins.size)
        assertEquals("target_pin", styledTarget.proStyle.puppetPins.first().id)

        // 2. Verify SVG export bakes Puppet Warp deformed circle and Live Boolean compound group into standard <path d="...">
        val groupLayer = DesignLayer(
            id = "live_bool_svg_group",
            name = "Baked Union Group",
            type = LayerType.GROUP,
            x = 20f,
            y = 20f,
            width = 160f,
            height = 160f,
            fillColor = 0xFF00E5FF.toInt(),
            fillEnabled = true,
            childIds = listOf("svg_bool_c1", "svg_bool_c2")
        ).updateProStyle {
            copy(liveBooleanOp = com.example.data.model.LiveBooleanOperation.UNION)
        }
        val boolChild1 = DesignLayer(
            id = "svg_bool_c1",
            name = "Union Rect",
            type = LayerType.RECTANGLE,
            groupId = "live_bool_svg_group",
            x = 0f,
            y = 0f,
            width = 120f,
            height = 120f
        )
        val boolChild2 = DesignLayer(
            id = "svg_bool_c2",
            name = "Union Circle",
            type = LayerType.CIRCLE,
            groupId = "live_bool_svg_group",
            x = 60f,
            y = 60f,
            width = 100f,
            height = 100f
        )

        val svgOutput = com.example.ui.editor.generateSVGString(
            context = context,
            layers = listOf(styledTarget, groupLayer, boolChild1, boolChild2),
            w = 400f,
            h = 400f,
            bgColor = 0xFF121212.toInt(),
            transparentBg = true
        )
        assertTrue(
            "SVG export should bake displaced Puppet Warp circle into a <path id=\"target_circle\" d=\"...\"> element",
            svgOutput.contains("<path id=\"target_circle\" d=\"M")
        )
        assertTrue(
            "SVG export should bake Live Boolean compound group into a <path id=\"live_bool_svg_group\" d=\"...\"> element",
            svgOutput.contains("<path id=\"live_bool_svg_group\" d=\"M")
        )
    }

    @Test
    fun proSvgExportFiltersInEditorExpandToPathBuiltInStylesAndStarterTemplates() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. Verify Built-in Pro Graphic Style Presets & Starter Templates
        val builtInStyleIds = com.example.ui.editor.builtInGraphicStyles().map { it.id }.toSet()
        assertTrue(builtInStyleIds.contains("preset_gold_balloon_3d"))
        assertTrue(builtInStyleIds.contains("preset_chrome_lathe_3d"))
        assertTrue(builtInStyleIds.contains("preset_frosted_inner_glow"))
        assertTrue(builtInStyleIds.contains("preset_velvet_satin_emblem"))
        assertTrue(builtInStyleIds.contains("preset_aurora_freeform_laurel"))

        val starterTemplates = com.example.ui.editor.offlineStarterTemplates()
        val templateIds = starterTemplates.map { it.id }.toSet()
        assertTrue(templateIds.contains("tpl_intertwine_weave_monogram"))
        assertTrue(templateIds.contains("tpl_3d_balloon_lathe_poster"))
        assertTrue(templateIds.contains("tpl_true_3d_balloon_poster"))
        assertFalse(templateIds.contains("tpl_smart_mockup_apparel"))
        val intertwineTemplateLayers = starterTemplates.first { it.id == "tpl_intertwine_weave_monogram" }.buildLayers()
        assertTrue(intertwineTemplateLayers.any { it.intertwineZones.isNotEmpty() })

        // 2. Verify SVG export for Envelope Warp, 4-Corner Perspective, Vector Brush stamps, Freeform Gradient, and Inner Glow / Satin FX
        val proWarpedBrushLayer = DesignLayer(
            id = "pro_svg_rect",
            name = "Warped Brush Rect",
            type = LayerType.RECTANGLE,
            x = 30f,
            y = 30f,
            width = 180f,
            height = 120f,
            strokeWidth = 10f,
            strokeColor = 0xFFFFD600.toInt(),
            envelopeWarpType = com.example.data.model.EnvelopeWarpType.ARC,
            envelopeBend = 0.45f,
            quadTopLeftX = 12f,
            quadTopLeftY = 8f
        ).updateProStyle {
            copy(
                freeformGradientEnabled = true,
                freeformPins = com.example.data.model.FreeformGradientPin.defaultQuadPins(),
                innerGlowEnabled = true,
                innerGlowOpacity = 0.65f,
                satinEnabled = true,
                satinOpacity = 0.55f,
                vectorBrushMode = com.example.data.model.VectorBrushMode.PATTERN_REPEAT,
                vectorBrushMotif = com.example.data.model.VectorBrushMotif.LAUREL_LEAF,
                vectorBrushSpacing = 24f
            )
        }

        val svg = com.example.ui.editor.generateSVGString(
            context = context,
            layers = listOf(proWarpedBrushLayer),
            w = 400f,
            h = 400f,
            bgColor = 0xFF101322.toInt(),
            transparentBg = true
        )
        assertTrue("SVG should include Freeform Gradient pattern def", svg.contains("<pattern id=\"freeform_"))
        assertTrue("SVG should include Inner Glow filter composite", svg.contains("result=\"withInnerGlow\""))
        assertTrue("SVG should include Satin Sheen filter composite", svg.contains("result=\"withSatin\""))
        assertTrue("SVG should bake Envelope + Perspective warped rectangle into <path id=\"pro_svg_rect\"", svg.contains("<path id=\"pro_svg_rect\" d=\"M"))
        assertTrue("SVG should emit Vector Brush motif path stamps", svg.contains("<path class=\"vector-brush\" d=\"M"))

        // 3. Verify In-Editor ExpandToEditablePath replaces warped shape in-place with LayerType.PATH and supports Undo
        vm.createNewProject("Expand Path Test", 400f, 400f)
        vm.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, proWarpedBrushLayer))
        vm.handleIntent(EditorIntent.SelectLayer("pro_svg_rect", toggle = false))
        vm.handleIntent(EditorIntent.ExpandToEditablePath("pro_svg_rect"))

        val expanded = vm.state.value.layers.first { it.id == "pro_svg_rect" }
        assertEquals(LayerType.PATH, expanded.type)
        assertTrue("Expanded Bezier path must contain editable pathNodes", expanded.pathNodes.size >= 4)
        assertEquals(com.example.data.model.EnvelopeWarpType.NONE, expanded.envelopeWarpType)
        assertEquals(com.example.data.model.VectorBrushMode.NONE, expanded.vectorBrushMode)

        // Undo restores original parametric RECTANGLE with its Envelope Warp and Vector Brush intact
        vm.handleIntent(EditorIntent.Undo)
        val restored = vm.state.value.layers.first { it.id == "pro_svg_rect" }
        assertEquals(LayerType.RECTANGLE, restored.type)
        assertEquals(com.example.data.model.EnvelopeWarpType.ARC, restored.envelopeWarpType)
        assertEquals(com.example.data.model.VectorBrushMode.PATTERN_REPEAT, restored.vectorBrushMode)
    }

    @Test
    fun proColorPickerEyedropperScaleEngineAndIntertwineZoneTranslation_workEndToEnd() {
        vm.createNewProject("Pro Color & Geometry Parity", 400f, 400f)

        val base = DesignLayer(
            id = "parity_layer",
            name = "Parity Shape",
            type = LayerType.RECTANGLE,
            x = 40f,
            y = 50f,
            width = 100f,
            height = 100f,
            fillColor = 0xFF112233.toInt()
        ).updateProStyle {
            copy(
                outerStrokeGap = 6f,
                innerGlowEnabled = true,
                innerGlowRadius = 10f,
                satinEnabled = true,
                satinDistance = 8f,
                satinBlur = 12f,
                vectorBrushMode = com.example.data.model.VectorBrushMode.PATTERN_REPEAT,
                vectorBrushSpacing = 20f,
                vectorBrushScatterJitter = 4f,
                revolveAxisOffsetPx = 15f,
                intertwineZones = listOf(
                    com.example.data.model.IntertwineWeaveZone(
                        id = "zone_1",
                        centerX = 90f,
                        centerY = 100f,
                        radius = 25f,
                        lassoPoints = listOf(80f to 90f, 100f to 110f)
                    )
                )
            )
        }
        vm.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, base))
        vm.handleIntent(EditorIntent.SelectLayer("parity_layer", toggle = false))

        // 1. UpdateColor for INNER_GLOW and SATIN
        vm.handleIntent(EditorIntent.ShowColorPicker(show = true, target = "INNER_GLOW"))
        vm.handleIntent(EditorIntent.UpdateColor(0xFF00FFAA.toInt()))
        vm.handleIntent(EditorIntent.ShowColorPicker(show = true, target = "SATIN"))
        vm.handleIntent(EditorIntent.UpdateColor(0xFFAA00FF.toInt()))

        var current = vm.state.value.layers.first { it.id == "parity_layer" }
        assertEquals(0xFF00FFAA.toInt(), current.innerGlowColor)
        assertEquals(0xFFAA00FF.toInt(), current.satinColor)
        assertEquals(0xFF112233.toInt(), current.fillColor)

        // 2. SampleEyedropperColor for INNER_GLOW, SATIN, FREEFORM_PIN, MOCKUP_TINT, MESH_NODE, PATTERN_FG, PATTERN_BG
        vm.handleIntent(EditorIntent.ShowColorPicker(show = false, target = "INNER_GLOW"))
        vm.handleIntent(EditorIntent.SampleEyedropperColor(0xFF123456.toInt()))
        vm.handleIntent(EditorIntent.ShowColorPicker(show = false, target = "SATIN"))
        vm.handleIntent(EditorIntent.SampleEyedropperColor(0xFF654321.toInt()))
        vm.handleIntent(EditorIntent.ShowColorPicker(show = false, target = "FREEFORM_PIN"))
        vm.handleIntent(EditorIntent.SampleEyedropperColor(0xFFABCDEF.toInt()))
        vm.handleIntent(EditorIntent.ShowColorPicker(show = false, target = "MESH_NODE"))
        vm.handleIntent(EditorIntent.SampleEyedropperColor(0xFF335577.toInt()))
        vm.handleIntent(EditorIntent.ShowColorPicker(show = false, target = "PATTERN_FG"))
        vm.handleIntent(EditorIntent.SampleEyedropperColor(0xFF446688.toInt()))
        vm.handleIntent(EditorIntent.ShowColorPicker(show = false, target = "PATTERN_BG"))
        vm.handleIntent(EditorIntent.SampleEyedropperColor(0xFF557799.toInt()))

        current = vm.state.value.layers.first { it.id == "parity_layer" }
        assertEquals(0xFF123456.toInt(), current.innerGlowColor)
        assertEquals(0xFF654321.toInt(), current.satinColor)
        assertTrue(current.freeformGradientEnabled)
        assertEquals(0xFFABCDEF.toInt(), current.freeformPins.first().colorArgb)
        assertEquals(0xFF335577.toInt(), current.meshGradient?.points?.first()?.color)
        assertEquals(0xFF446688.toInt(), current.patternFill?.foregroundColor)
        assertEquals(0xFF557799.toInt(), current.patternFill?.backgroundColor)
        assertEquals("Eyedropper sampling specialized targets should not clobber fillColor", 0xFF112233.toInt(), current.fillColor)

        // 3. LayerScaleEngine scales proStyle geometry + intertwineZones proportionally (2x)
        val scaledBatch = com.example.ui.canvas.LayerScaleEngine.resizeLayerToDimensions(
            rootLayer = current,
            allLayers = listOf(current),
            targetWidth = 200f,
            targetHeight = 200f,
            anchorCenter = false
        )
        val scaled = scaledBatch.first()
        assertEquals(12f, scaled.outerStrokeGap, 0.2f)
        assertEquals(20f, scaled.innerGlowRadius, 0.2f)
        assertEquals(16f, scaled.satinDistance, 0.2f)
        assertEquals(24f, scaled.satinBlur, 0.2f)
        assertEquals(40f, scaled.vectorBrushSpacing, 0.2f)
        assertEquals(8f, scaled.vectorBrushScatterJitter, 0.2f)
        assertEquals(30f, scaled.revolveAxisOffsetPx, 0.2f)
        val scaledZone = scaled.intertwineZones.first()
        // Origin stayed at (40, 50); zone center was at +50,+50 from origin -> now +100,+100 -> (140, 150)
        assertEquals(140f, scaledZone.centerX, 0.2f)
        assertEquals(150f, scaledZone.centerY, 0.2f)
        assertEquals(50f, scaledZone.radius, 0.2f)
        assertEquals(120f, scaledZone.lassoPoints[0].first, 0.2f)
        assertEquals(130f, scaledZone.lassoPoints[0].second, 0.2f)

        // 4. IntertwineWeaveZone artboard translation across UpdateLayer, NudgeSelected, ApplyRelativePosition, and DuplicateSelected
        vm.handleIntent(EditorIntent.UpdateLayer(current.copy(x = 60f, y = 80f), saveUndo = true))
        val afterMove = vm.state.value.layers.first { it.id == "parity_layer" }
        assertEquals(110f, afterMove.intertwineZones.first().centerX, 0.2f)
        assertEquals(130f, afterMove.intertwineZones.first().centerY, 0.2f)
        assertEquals(100f, afterMove.intertwineZones.first().lassoPoints[0].first, 0.2f)

        vm.handleIntent(EditorIntent.NudgeSelected(dx = 10f, dy = -15f))
        val afterNudge = vm.state.value.layers.first { it.id == "parity_layer" }
        assertEquals(120f, afterNudge.intertwineZones.first().centerX, 0.2f)
        assertEquals(115f, afterNudge.intertwineZones.first().centerY, 0.2f)

        vm.handleIntent(EditorIntent.ApplyRelativePosition(com.example.ui.editor.LayerAlignment.LEFT))
        val afterRelLeft = vm.state.value.layers.first { it.id == "parity_layer" }
        // Moved from x=70 to x=0 -> dx=-70 -> zone centerX: 120 - 70 = 50
        assertEquals(50f, afterRelLeft.intertwineZones.first().centerX, 0.2f)

        vm.handleIntent(EditorIntent.DuplicateSelected)
        val duplicated = vm.state.value.layers.first { it.name == "Parity Shape Copy" }
        val dupDx = duplicated.x - afterRelLeft.x
        val dupDy = duplicated.y - afterRelLeft.y
        assertEquals(afterRelLeft.intertwineZones.first().centerX + dupDx, duplicated.intertwineZones.first().centerX, 0.2f)
        assertEquals(afterRelLeft.intertwineZones.first().centerY + dupDy, duplicated.intertwineZones.first().centerY, 0.2f)

        // 5. IllustratorGeometryEngine (Offset Path & Knife Slice) bakes active warps and clears double-warp state
        val warpedRect = DesignLayer(
            id = "warped_geo_rect",
            name = "Warped Geo",
            type = LayerType.RECTANGLE,
            x = 50f,
            y = 50f,
            width = 160f,
            height = 120f,
            envelopeWarpType = EnvelopeWarpType.ARC,
            envelopeBend = 0.5f,
            quadTopLeftX = 10f
        ).updateProStyle {
            copy(
                puppetPins = listOf(
                    com.example.data.model.PuppetWarpPin("p1", 0.5f, 0.5f, 0.6f, 0.4f)
                ),
                perspectivePinModeActive = true
            )
        }
        val offsetResult = com.example.ui.editor.IllustratorGeometryEngine.offsetLayerPath(warpedRect, offsetPx = 8f)
        assertEquals(LayerType.PATH, offsetResult.type)
        assertEquals(EnvelopeWarpType.NONE, offsetResult.envelopeWarpType)
        assertEquals(0f, offsetResult.quadTopLeftX, 0.01f)
        assertTrue(offsetResult.puppetPins.isEmpty())
        assertFalse(offsetResult.perspectivePinModeActive)

        val slicedHalves = com.example.ui.editor.IllustratorGeometryEngine.sliceLayerWithKnife(
            layer = warpedRect,
            knifeStrokeCanvas = listOf(130f to 10f, 130f to 220f)
        )
        assertTrue(slicedHalves != null && slicedHalves.size == 2)
        assertTrue(slicedHalves!!.all { it.envelopeWarpType == EnvelopeWarpType.NONE && it.puppetPins.isEmpty() })

        // 6. InsertLayers proportionally scales proStyle dimensions and translates intertwineZones
        vm.handleIntent(
            EditorIntent.InsertLayers(
                layers = listOf(base),
                sourceWidth = 800f,
                sourceHeight = 800f
            )
        )
        val insertedLayer = vm.state.value.layers.last()
        // Artboard is 400x400, source is 800x800 -> scale = (400 * 0.85) / 800 = 0.425
        assertEquals(6f * 0.425f, insertedLayer.outerStrokeGap, 0.2f)
        assertTrue(insertedLayer.intertwineZones.isNotEmpty())
    }
}
