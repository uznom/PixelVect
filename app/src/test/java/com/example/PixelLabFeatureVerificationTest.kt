package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.DesignLayer
import com.example.data.model.ExtrusionMode
import com.example.data.model.FillType
import com.example.data.model.LayerType
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.ArtboardInspector
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.PixelLabQuickBar
import com.example.ui.editor.PixelLabQuickTray
import com.example.ui.editor.PvectArchive
import com.example.ui.editor.ToolType
import com.example.ui.editor.decodePvectArchive
import com.example.ui.editor.encodePvectArchive
import com.example.ui.editor.generateSVGString
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PixelLabFeatureVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: PixelVectDatabase
    private lateinit var repository: PixelVectRepository
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("pixelvect_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(app, PixelVectDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        repository = PixelVectRepository(db.dao())
        viewModel = EditorViewModel(app, repository)
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        if (db.isOpen) {
            db.close()
        }
    }

    @Test
    fun `design layer json round trips all pixellab fields and supports legacy payloads`() {
        val layer = DesignLayer(
            id = "pl_1",
            name = "Hero Text",
            type = LayerType.TEXT,
            text = "PIXEL\nLAB",
            lineSpacing = 1.65f,
            isUnderline = true,
            isStrikethrough = true,
            textBgEnabled = true,
            textBgColor = 0xFF223344.toInt(),
            textBgPaddingLeft = 20f,
            textBgPaddingRight = 18f,
            textBgPaddingTop = 12f,
            textBgPaddingBottom = 10f,
            textBgCornerRadius = 16f,
            fillType = FillType.TEXTURE,
            textureImageUri = "file:///data/user/0/com.example/files/textures/gold.png",
            textureScale = 2.4f,
            shadowEnabled = true,
            shadowColor = 0xCC112233.toInt(),
            shadowBlur = 18f,
            shadowOffsetX = -6f,
            shadowOffsetY = 12f,
            shadowOuterGlow = true,
            innerShadowEnabled = true,
            innerShadowColor = 0xAA445566.toInt(),
            innerShadowBlur = 11f,
            innerShadowOffsetX = 4f,
            innerShadowOffsetY = -5f,
            is3DEnabled = true,
            depth3D = 42f,
            extrusionMode = ExtrusionMode.PERSPECTIVE,
            extrusionAngle = 215f,
            extrusionAutoColor = true,
            darkenExtrusion3D = 0.55f,
            shadow3DEnabled = true,
            shadow3DOpacity = 0.7f,
            shadow3DBlur = 22f,
            shadow3DExpand = 14f,
            shadow3DOffsetY = 26f,
            embossEnabled = true,
            embossAngle = 310f,
            embossIntensity = 0.8f,
            embossAmbient = 0.4f,
            embossSpecular = 0.75f,
            embossBevel = 12f,
            reflectionEnabled = true,
            reflectionOffset = 14f,
            reflectionOpacity = 0.6f,
            filterHue = 45f,
            filterSaturation = 1.5f,
            filterBrightness = 25f,
            filterContrast = 1.35f,
            eraseColorEnabled = true,
            eraseColor = 0xFF00FF00.toInt(),
            eraseColorTolerance = 32f,
            eraseColorSmoothness = 18f
        )

        val restored = DesignLayer.fromJson(layer.toJson())
        assertEquals(1.65f, restored.lineSpacing, 0.001f)
        assertTrue(restored.isUnderline)
        assertTrue(restored.isStrikethrough)
        assertTrue(restored.textBgEnabled)
        assertEquals(0xFF223344.toInt(), restored.textBgColor)
        assertEquals(20f, restored.textBgPaddingLeft, 0.001f)
        assertEquals(18f, restored.textBgPaddingRight, 0.001f)
        assertEquals(12f, restored.textBgPaddingTop, 0.001f)
        assertEquals(10f, restored.textBgPaddingBottom, 0.001f)
        assertEquals(16f, restored.textBgCornerRadius, 0.001f)
        assertEquals("file:///data/user/0/com.example/files/textures/gold.png", restored.textureImageUri)
        assertEquals(2.4f, restored.textureScale, 0.001f)
        assertTrue(restored.shadowEnabled)
        assertEquals(0xCC112233.toInt(), restored.shadowColor)
        assertEquals(18f, restored.shadowBlur, 0.001f)
        assertEquals(-6f, restored.shadowOffsetX, 0.001f)
        assertEquals(12f, restored.shadowOffsetY, 0.001f)
        assertTrue(restored.shadowOuterGlow)
        assertTrue(restored.innerShadowEnabled)
        assertEquals(0xAA445566.toInt(), restored.innerShadowColor)
        assertEquals(11f, restored.innerShadowBlur, 0.001f)
        assertEquals(4f, restored.innerShadowOffsetX, 0.001f)
        assertEquals(-5f, restored.innerShadowOffsetY, 0.001f)
        assertEquals(ExtrusionMode.PERSPECTIVE, restored.extrusionMode)
        assertEquals(215f, restored.extrusionAngle, 0.001f)
        assertTrue(restored.extrusionAutoColor)
        assertTrue(restored.shadow3DEnabled)
        assertEquals(0.7f, restored.shadow3DOpacity, 0.001f)
        assertEquals(22f, restored.shadow3DBlur, 0.001f)
        assertEquals(14f, restored.shadow3DExpand, 0.001f)
        assertEquals(26f, restored.shadow3DOffsetY, 0.001f)
        assertEquals(0.75f, restored.embossSpecular, 0.001f)
        assertTrue(restored.reflectionEnabled)
        assertEquals(14f, restored.reflectionOffset, 0.001f)
        assertEquals(0.6f, restored.reflectionOpacity, 0.001f)
        assertEquals(45f, restored.filterHue, 0.001f)
        assertEquals(1.5f, restored.filterSaturation, 0.001f)
        assertEquals(25f, restored.filterBrightness, 0.001f)
        assertEquals(1.35f, restored.filterContrast, 0.001f)
        assertEquals(18f, restored.eraseColorSmoothness, 0.001f)

        // Legacy payload missing new fields should decode safely with defaults
        val legacyJson = JSONObject().apply {
            put("id", "legacy_1")
            put("name", "Old Shape")
            put("type", "RECTANGLE")
        }
        val legacyLayer = DesignLayer.fromJson(legacyJson)
        assertEquals(ExtrusionMode.OBLIQUE, legacyLayer.extrusionMode)
        assertEquals(1.2f, legacyLayer.lineSpacing, 0.001f)
        assertFalse(legacyLayer.shadowEnabled)
        assertNull(legacyLayer.textureImageUri)
    }

    @Test
    fun `pvect archive v2 round trips gradient background and remains compatible with v1`() {
        val archive = PvectArchive(
            projectName = "Gradient Poster",
            artboardWidth = 1080f,
            artboardHeight = 1350f,
            artboardColor = 0xFF102040.toInt(),
            artboardBgType = ArtboardBackgroundType.GRADIENT,
            artboardColorEnd = 0xFFE91E63.toInt(),
            artboardGradientAngle = 60f,
            artboardImageUri = "file:///tmp/bg.png",
            layers = listOf(DesignLayer(id = "t1", name = "Title", type = LayerType.TEXT, text = "Hello"))
        )

        val decoded = decodePvectArchive(encodePvectArchive(archive))
        assertNotNull(decoded)
        assertEquals(ArtboardBackgroundType.GRADIENT, decoded!!.artboardBgType)
        assertEquals(0xFFE91E63.toInt(), decoded.artboardColorEnd)
        assertEquals(60f, decoded.artboardGradientAngle, 0.01f)
        assertEquals("file:///tmp/bg.png", decoded.artboardImageUri)

        // Legacy v1 JSON without artboardBgType still decodes cleanly
        val v1Json = """
            {
              "format": "pixelvect_archive",
              "version": 1,
              "projectName": "Legacy V1",
              "artboardWidth": 800,
              "artboardHeight": 800,
              "artboardColor": -1,
              "layers": []
            }
        """.trimIndent()
        val decodedV1 = decodePvectArchive(v1Json)
        assertNotNull(decodedV1)
        assertEquals(ArtboardBackgroundType.SOLID, decodedV1!!.artboardBgType)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `vector drawing engine renders full pixellab text effects color filters and artboard backgrounds`() {
        val engine = VectorDrawingEngine(app)
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. Artboard gradient backdrop
        engine.drawArtboardBackground(
            canvas = canvas,
            width = 400f,
            height = 300f,
            bgType = ArtboardBackgroundType.GRADIENT,
            color = 0xFF1E2A78.toInt(),
            colorEnd = 0xFFFF2E63.toInt(),
            gradientAngle = 45f
        )
        assertTrue(Color.alpha(bitmap.getPixel(200, 150)) == 255)

        // 2. Full PixelLab Text with Gradient, Stroke, 3D Oblique, 3D Shadow, Emboss, Drop Shadow, Inner Shadow, Reflection, Text BG
        val richText = DesignLayer(
            id = "rich_text",
            name = "Banner",
            type = LayerType.TEXT,
            text = "PIXEL\nVECT",
            x = 40f,
            y = 40f,
            width = 320f,
            height = 140f,
            textSize = 48f,
            lineSpacing = 1.3f,
            isBold = true,
            isUnderline = true,
            isStrikethrough = true,
            textBgEnabled = true,
            textBgColor = 0xFF0E1324.toInt(),
            textBgCornerRadius = 14f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFFFD54F.toInt(),
            fillColorEnd = 0xFFFF5722.toInt(),
            strokeColor = 0xFF101018.toInt(),
            strokeWidth = 4f,
            is3DEnabled = true,
            extrusionMode = ExtrusionMode.OBLIQUE,
            extrusionAngle = 45f,
            depth3D = 16f,
            extrusionAutoColor = true,
            shadow3DEnabled = true,
            shadowEnabled = true,
            shadowOuterGlow = true,
            innerShadowEnabled = true,
            embossEnabled = true,
            embossAngle = 120f,
            embossBevel = 6f,
            reflectionEnabled = true,
            reflectionOffset = 10f
        )
        val filteredShape = DesignLayer(
            id = "filtered_rect",
            name = "Card",
            type = LayerType.RECTANGLE,
            x = 20f,
            y = 190f,
            width = 120f,
            height = 80f,
            fillColor = 0xFF00BCD4.toInt(),
            is3DEnabled = true,
            extrusionMode = ExtrusionMode.PERSPECTIVE,
            depth3D = 14f,
            embossEnabled = true,
            filterHue = 60f,
            filterSaturation = 1.4f,
            filterBrightness = 15f,
            filterContrast = 1.2f
        )

        engine.render(
            canvas = canvas,
            layers = listOf(richText, filteredShape),
            selectedIds = emptySet(),
            canvasZoom = 1f,
            activeToolType = ToolType.SELECT
        )

        // Transparent artboard without checkerboard leaves transparent pixels untouched
        val transparentBmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        engine.drawArtboardBackground(
            canvas = Canvas(transparentBmp),
            width = 100f,
            height = 100f,
            bgType = ArtboardBackgroundType.TRANSPARENT,
            color = Color.WHITE,
            drawCheckerboard = false
        )
        assertEquals(0, Color.alpha(transparentBmp.getPixel(50, 50)))

        // Transparent artboard with checkerboard paints opaque tiles
        engine.drawArtboardBackground(
            canvas = Canvas(transparentBmp),
            width = 100f,
            height = 100f,
            bgType = ArtboardBackgroundType.TRANSPARENT,
            color = Color.WHITE,
            drawCheckerboard = true
        )
        assertEquals(255, Color.alpha(transparentBmp.getPixel(50, 50)))

        bitmap.recycle()
        transparentBmp.recycle()
    }

    @Test
    fun `svg export emits gradient artboard backdrop text decoration and text background box`() {
        val textLayer = DesignLayer(
            id = "txt_dec",
            name = "Badge",
            type = LayerType.TEXT,
            text = "SALE",
            x = 50f,
            y = 60f,
            width = 180f,
            height = 60f,
            isUnderline = true,
            isStrikethrough = true,
            textBgEnabled = true,
            textBgColor = 0xFF112233.toInt(),
            textBgCornerRadius = 12f
        )
        val svg = generateSVGString(
            context = app,
            layers = listOf(textLayer),
            w = 800f,
            h = 600f,
            bgColor = 0xFF1A237E.toInt(),
            transparentBg = false,
            artboardBgType = ArtboardBackgroundType.GRADIENT,
            artboardColorEnd = 0xFF00ACC1.toInt(),
            artboardGradientAngle = 90f
        )

        assertTrue(svg.contains("<linearGradient id=\"artboard_bg_grad\""))
        assertTrue(svg.contains("fill=\"url(#artboard_bg_grad)\""))
        assertTrue(svg.contains("text-decoration=\"underline line-through\""))
        assertTrue(svg.contains("fill=\"#112233\""))
    }

    @Test
    fun `editor view model handles nudge perspective mode quick trays artboard bg and erase color eyedropper`() {
        viewModel.createNewProject("PixelLab Studio", 1000f, 1000f)
        val layerId = viewModel.state.value.layers.first().id
        viewModel.handleIntent(EditorIntent.SelectLayer(layerId))
        val initialX = viewModel.state.value.layers.first().x
        val initialY = viewModel.state.value.layers.first().y

        // Precision step + nudge
        viewModel.handleIntent(EditorIntent.SetNudgeStep(12f))
        assertEquals(12f, viewModel.state.value.nudgeStepPx, 0.01f)
        viewModel.handleIntent(EditorIntent.NudgeSelected(12f, -6f))
        val nudged = viewModel.state.value.layers.first { it.id == layerId }
        assertEquals(initialX + 12f, nudged.x, 0.01f)
        assertEquals(initialY - 6f, nudged.y, 0.01f)

        // Perspective edit mode & quick tray state
        viewModel.handleIntent(EditorIntent.SetActiveQuickTray("SHADOW"))
        assertEquals("SHADOW", viewModel.state.value.activeQuickTray)
        viewModel.handleIntent(EditorIntent.SetPerspectiveEditMode(true))
        assertTrue(viewModel.state.value.perspectiveEditMode)
        assertNull(viewModel.state.value.activeQuickTray)

        // Artboard background updates
        viewModel.handleIntent(
            EditorIntent.UpdateArtboardBackground(
                bgType = ArtboardBackgroundType.GRADIENT,
                colorEnd = 0xFF7B1FA2.toInt(),
                gradientAngle = 120f
            )
        )
        assertEquals(ArtboardBackgroundType.GRADIENT, viewModel.state.value.artboardBgType)
        assertEquals(0xFF7B1FA2.toInt(), viewModel.state.value.artboardColorEnd)
        assertEquals(120f, viewModel.state.value.artboardGradientAngle, 0.01f)

        // Extended color targets
        viewModel.handleIntent(EditorIntent.ShowColorPicker(show = true, fill = true, target = "SHADOW"))
        viewModel.handleIntent(EditorIntent.UpdateColor(0xFF334455.toInt()))
        assertEquals(0xFF334455.toInt(), viewModel.state.value.layers.first { it.id == layerId }.shadowColor)

        viewModel.handleIntent(EditorIntent.ShowColorPicker(show = true, fill = true, target = "TEXT_BG"))
        viewModel.handleIntent(EditorIntent.UpdateColor(0xFF556677.toInt()))
        assertEquals(0xFF556677.toInt(), viewModel.state.value.layers.first { it.id == layerId }.textBgColor)

        // PickEraseColorFromCanvas + eyedropper sample auto-enables eraseColorEnabled
        viewModel.handleIntent(EditorIntent.PickEraseColorFromCanvas)
        assertEquals(ToolType.EYEDROPPER, viewModel.state.value.activeTool)
        assertEquals("CHROMA_KEY", viewModel.state.value.pickingColorTarget)

        val pickedGreen = 0xFF00CC44.toInt()
        viewModel.handleIntent(EditorIntent.SampleEyedropperColor(pickedGreen))
        val updated = viewModel.state.value.layers.first { it.id == layerId }
        assertTrue(updated.eraseColorEnabled)
        assertEquals(pickedGreen, updated.eraseColor)
        assertEquals(ToolType.SELECT, viewModel.state.value.activeTool)
    }

    @Test
    fun `pixellab quick bar opens position dpad tray and dispatches nudge intents in compose`() {
        val sampleLayer = DesignLayer(id = "txt1", name = "Headline", type = LayerType.TEXT, x = 100f, y = 200f)
        val capturedIntents = mutableListOf<EditorIntent>()

        composeTestRule.setContent {
            var activeTray by remember { mutableStateOf<String?>(null) }
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                androidx.compose.foundation.layout.Column {
                    PixelLabQuickTray(
                        activeTray = activeTray,
                        selectedLayer = sampleLayer,
                        nudgeStepPx = 8f,
                        artboardColor = 0xFFFFFFFF.toInt(),
                        artboardBgType = ArtboardBackgroundType.SOLID,
                        artboardColorEnd = 0xFF3D5AFE.toInt(),
                        artboardGradientAngle = 135f,
                        artboardImageUri = null,
                        onUpdateLayer = {},
                        onColorPickerRequest = {},
                        onPickPhotoTexture = {},
                        onPickArtboardPhoto = {},
                        onIntent = { capturedIntents.add(it) },
                        onDismiss = { activeTray = null }
                    )
                    PixelLabQuickBar(
                        selectedLayer = sampleLayer,
                        activeTray = activeTray,
                        perspectiveEditMode = false,
                        artboardBgType = ArtboardBackgroundType.SOLID,
                        onSelectTray = { activeTray = if (activeTray == it) null else it },
                        onTogglePerspective = {},
                        onIntent = { capturedIntents.add(it) }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pixellab_quick_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pixellab_chip_position").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pixellab_quick_tray").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dpad_right").performClick()
        composeTestRule.onNodeWithTag("dpad_up").performClick()
        composeTestRule.waitForIdle()

        assertTrue(capturedIntents.any { it is EditorIntent.NudgeSelected && it.dx == 8f && it.dy == 0f })
        assertTrue(capturedIntents.any { it is EditorIntent.NudgeSelected && it.dx == 0f && it.dy == -8f })
    }

    @Test
    fun `artboard inspector background switcher dispatches background type update`() {
        val capturedIntents = mutableListOf<EditorIntent>()
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ArtboardInspector(
                    projectName = "Poster",
                    artboardWidth = 1080f,
                    artboardHeight = 1080f,
                    artboardColor = 0xFFFFFFFF.toInt(),
                    artboardBgType = ArtboardBackgroundType.SOLID,
                    clipboardCount = 0,
                    onColorPickerRequest = {},
                    onPickArtboardPhoto = {},
                    onIntent = { capturedIntents.add(it) },
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("artboard_inspector").assertIsDisplayed()
        composeTestRule.onNodeWithTag("artboard_bg_mode_grad").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertTrue(
            capturedIntents.any {
                it is EditorIntent.UpdateArtboardBackground && it.bgType == ArtboardBackgroundType.GRADIENT
            }
        )
    }
}
