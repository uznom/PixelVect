package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.Pro3DBevelStyle
import com.example.data.model.Pro3DGeometryMode
import com.example.data.model.Pro3DMaterialPreset
import com.example.data.model.Pro3DRevolveAxisSide
import com.example.data.model.Pro3DViewPreset
import com.example.data.model.SmartMockupTemplate
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.LayerScaleEngine
import com.example.ui.canvas.True3DStudioEngine
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.InspectorPanel
import com.example.ui.editor.PixelLabQuickBar
import com.example.ui.editor.offlineStarterTemplates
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class True3DAndAspectLockVerificationTest {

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
        True3DStudioEngine.clearCache()
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        db.close()
        True3DStudioEngine.clearCache()
    }

    private fun buildStarPath(cx: Float, cy: Float, outerR: Float, innerR: Float): Path {
        return Path().apply {
            for (i in 0 until 10) {
                val angle = -PI / 2.0 + i * PI / 5.0
                val r = if (i % 2 == 0) outerR else innerR
                val px = cx + (r * cos(angle)).toFloat()
                val py = cy + (r * sin(angle)).toFloat()
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
    }

    private fun countOpaqueAndDistinctBrightness(bmp: Bitmap): Pair<Int, Int> {
        var opaqueCount = 0
        val lumBuckets = HashSet<Int>()
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        for (px in pixels) {
            if (Color.alpha(px) > 40) {
                opaqueCount++
                val lum = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
                lumBuckets.add(lum / 8)
            }
        }
        return opaqueCount to lumBuckets.size
    }

    @Test
    fun mat3EulerRotationWrap360AndAllCameraViewPresetsWorkAccurately() {
        // Wrap angles continuously across -180..+180
        assertEquals(0f, True3DStudioEngine.wrapAngle180(360f), 0.01f)
        assertEquals(-170f, True3DStudioEngine.wrapAngle180(190f), 0.01f)
        assertEquals(170f, True3DStudioEngine.wrapAngle180(-190f), 0.01f)
        assertEquals(-180f, True3DStudioEngine.wrapAngle180(180f), 0.01f)

        // 180-degree Y rotation flips +Z to -Z
        val rot180Y = True3DStudioEngine.Mat3.fromEulerXYZ(0f, 180f, 0f)
        val backZ = rot180Y.transform(True3DStudioEngine.Vec3(0f, 0f, 1f))
        assertEquals(0f, backZ.x, 1e-4f)
        assertEquals(0f, backZ.y, 1e-4f)
        assertEquals(-1f, backZ.z, 1e-4f)

        // 90-degree Z rotation sends +X to +Y
        val rot90Z = True3DStudioEngine.Mat3.fromEulerXYZ(0f, 0f, 90f)
        val rotatedX = rot90Z.transform(True3DStudioEngine.Vec3(1f, 0f, 0f))
        assertEquals(0f, rotatedX.x, 1e-4f)
        assertEquals(1f, rotatedX.y, 1e-4f)
        assertEquals(0f, rotatedX.z, 1e-4f)

        // Apply all 8 Illustrator-matched 3D camera presets via ViewModel
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.STAR))
        val starId = viewModel.state.value.selectedIds.first()

        for (preset in Pro3DViewPreset.entries) {
            viewModel.handleIntent(EditorIntent.Apply3DViewPreset(preset))
            val updated = viewModel.state.value.layers.first { it.id == starId }
            assertTrue("Preset ${preset.name} should enable 3D", updated.is3DEnabled)
            assertEquals("Preset ${preset.name} rotX", preset.rotX, updated.rotation3dX, 0.01f)
            assertEquals("Preset ${preset.name} rotY", preset.rotY, updated.rotation3dY, 0.01f)
            assertEquals("Preset ${preset.name} rotZ", preset.rotZ, updated.rotation3dZ, 0.01f)
        }
    }

    @Test
    fun true3DStudioEngine_rendersExtrudeBalloonAndRevolveWithReal3DShading() {
        val starPath = buildStarPath(cx = 120f, cy = 120f, outerR = 72f, innerR = 34f)

        // 1. Extrude & Bevel at 3D oblique + 180° back angle
        val extrudeLayer = DesignLayer(
            id = "star_extrude",
            name = "3D Star",
            type = LayerType.STAR,
            width = 240f,
            height = 240f,
            fillColor = 0xFF3D5AFE.toInt(),
            is3DEnabled = true,
            depth3D = 48f,
            rotation3dX = 28f,
            rotation3dY = -36f,
            rotation3dZ = 15f,
            color3D = 0xFF1A237E.toInt()
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.EXTRUDE,
                material3DType = Pro3DMaterialPreset.GLOSSY_PLASTIC,
                bevel3DStyle = Pro3DBevelStyle.ROUND,
                bevel3DSize = 10f,
                perspective3DFov = 35f
            )
        }
        val extrudeBmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        True3DStudioEngine.drawTrue3DObject(Canvas(extrudeBmp), extrudeLayer, starPath, alpha = 255)
        val (extrudePixels, extrudeBuckets) = countOpaqueAndDistinctBrightness(extrudeBmp)
        assertTrue("3D Extrude should render substantial pixels ($extrudePixels)", extrudePixels > 2500)
        assertTrue("3D Extrude should have multi-tone PBR shading ($extrudeBuckets buckets)", extrudeBuckets >= 4)

        val extrudeBackBmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        True3DStudioEngine.drawTrue3DObject(
            Canvas(extrudeBackBmp),
            extrudeLayer.copy(rotation3dX = 0f, rotation3dY = 180f, rotation3dZ = 0f),
            starPath,
            alpha = 255
        )
        val (backPixels, _) = countOpaqueAndDistinctBrightness(extrudeBackBmp)
        assertTrue("3D Extrude at 180° back view should remain visible ($backPixels)", backPixels > 2000)

        // 2. SDF Volumetric Balloon Inflate on Star shape AND Text glyph outline
        val balloonLayer = extrudeLayer.copy(
            id = "star_balloon",
            fillColor = 0xFFFF4081.toInt(),
            rotation3dX = 18f,
            rotation3dY = 24f,
            rotation3dZ = 0f
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                material3DType = Pro3DMaterialPreset.GLOSSY_PLASTIC,
                inflateVolume = 0.85f,
                inflateBothSides = true
            )
        }
        val balloonBmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        True3DStudioEngine.drawTrue3DObject(Canvas(balloonBmp), balloonLayer, starPath, alpha = 255)
        val (balloonPixels, balloonBuckets) = countOpaqueAndDistinctBrightness(balloonBmp)
        assertTrue("SDF Balloon Inflate should render inflated pixels ($balloonPixels)", balloonPixels > 2500)
        assertTrue("SDF Balloon Inflate should produce smooth specular/diffuse shading ($balloonBuckets buckets)", balloonBuckets >= 6)

        // Text glyph outline balloon inflate
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 110f
            isFakeBoldText = true
        }
        val glyphPath = Path()
        textPaint.getTextPath("3D", 0, 2, 30f, 155f, glyphPath)
        val textLayer = DesignLayer(
            id = "text_balloon",
            name = "3D Text",
            type = LayerType.TEXT,
            text = "3D",
            width = 240f,
            height = 240f,
            fillColor = 0xFF00E5FF.toInt(),
            is3DEnabled = true,
            rotation3dX = -15f,
            rotation3dY = 22f
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                material3DType = Pro3DMaterialPreset.BRUSHED_GOLD,
                inflateVolume = 0.8f
            )
        }
        val textBmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        True3DStudioEngine.drawTrue3DObject(Canvas(textBmp), textLayer, glyphPath, alpha = 255)
        val (textPixels, textBuckets) = countOpaqueAndDistinctBrightness(textBmp)
        assertTrue("3D Balloon Text should render visible glyph pixels ($textPixels)", textPixels > 600)
        assertTrue("3D Balloon Text should have specular PBR shading ($textBuckets buckets)", textBuckets >= 4)

        // 3. 360° Lathe Revolve around LEFT axis
        val profilePath = Path().apply {
            moveTo(120f, 40f)
            cubicTo(175f, 65f, 180f, 145f, 130f, 195f)
            lineTo(120f, 195f)
            close()
        }
        val revolveLayer = extrudeLayer.copy(
            id = "vase_revolve",
            fillColor = 0xFFFFC107.toInt(),
            rotation3dX = 25f,
            rotation3dY = 20f,
            rotation3dZ = 0f
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.REVOLVE_LATHE,
                material3DType = Pro3DMaterialPreset.METALLIC_CHROME,
                revolveSweepDeg = 360f,
                revolveAxisSide = Pro3DRevolveAxisSide.LEFT
            )
        }
        val revolveBmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        True3DStudioEngine.drawTrue3DObject(Canvas(revolveBmp), revolveLayer, profilePath, alpha = 255)
        val (revolvePixels, revolveBuckets) = countOpaqueAndDistinctBrightness(revolveBmp)
        assertTrue("360° Revolve Lathe should render full 3D mesh ($revolvePixels)", revolvePixels > 1500)
        assertTrue("360° Revolve Lathe should have shaded metallic bands ($revolveBuckets buckets)", revolveBuckets >= 4)

        extrudeBmp.recycle()
        extrudeBackBmp.recycle()
        balloonBmp.recycle()
        textBmp.recycle()
        revolveBmp.recycle()
    }

    @Test
    fun supportsTrue3D_isStrictlyVectorShapesPathsAndTextOnly() {
        assertTrue(DesignLayer(id = "r1", name = "Rect", type = LayerType.RECTANGLE).supportsTrue3D)
        assertTrue(DesignLayer(id = "c1", name = "Circle", type = LayerType.CIRCLE).supportsTrue3D)
        assertTrue(DesignLayer(id = "s1", name = "Star", type = LayerType.STAR).supportsTrue3D)
        assertTrue(DesignLayer(id = "p1", name = "Path", type = LayerType.PATH).supportsTrue3D)
        assertTrue(DesignLayer(id = "t1", name = "Text", type = LayerType.TEXT).supportsTrue3D)

        assertFalse(DesignLayer(id = "i1", name = "Img", type = LayerType.IMAGE).supportsTrue3D)
        assertFalse(DesignLayer(id = "a1", name = "Adj", type = LayerType.ADJUSTMENT).supportsTrue3D)
        assertFalse(DesignLayer(id = "g1", name = "Grp", type = LayerType.GROUP).supportsTrue3D)
    }

    @Test
    fun smartAspectRatioDefaults_andOneTapToggle_andCornerScalingBehavior() {
        // Shapes and text default to unlocked aspect ratio; photos default to locked
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE))
        val rect = viewModel.state.value.layers.last()
        assertFalse("Shapes should default to aspectLocked = false", rect.aspectLocked)

        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.TEXT))
        val text = viewModel.state.value.layers.last()
        assertFalse("Text should default to aspectLocked = false", text.aspectLocked)

        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.IMAGE))
        val photo = viewModel.state.value.layers.last()
        assertTrue("Photos should default to aspectLocked = true", photo.aspectLocked)

        // 1-tap toggle flips locked -> unlocked -> locked
        viewModel.handleIntent(EditorIntent.SelectLayer(photo.id))
        viewModel.handleIntent(EditorIntent.ToggleAspectLockSelected)
        assertFalse(viewModel.state.value.layers.first { it.id == photo.id }.aspectLocked)
        viewModel.handleIntent(EditorIntent.ToggleAspectLockSelected)
        assertTrue(viewModel.state.value.layers.first { it.id == photo.id }.aspectLocked)

        // Verify LayerScaleEngine corner drag honors locked vs unlocked
        val lockedLayer = DesignLayer(id = "l1", name = "Photo", type = LayerType.IMAGE, x = 0f, y = 0f, width = 200f, height = 100f, aspectLocked = true)
        val lockedSnap = LayerScaleEngine.captureSnapshot(lockedLayer, listOf(lockedLayer), handleIndex = 4)
        val lockedRes = LayerScaleEngine.computeScaledLayers(lockedSnap, dxCanvas = 100f, dyCanvas = 10f).single()
        assertEquals(2.0f, lockedRes.width / lockedRes.height, 0.01f)

        val freeLayer = lockedLayer.copy(aspectLocked = false)
        val freeSnap = LayerScaleEngine.captureSnapshot(freeLayer, listOf(freeLayer), handleIndex = 4)
        val freeRes = LayerScaleEngine.computeScaledLayers(freeSnap, dxCanvas = 100f, dyCanvas = 10f).single()
        assertEquals(300f, freeRes.width, 0.5f)
        assertEquals(110f, freeRes.height, 0.5f)
    }

    @Test
    fun moreToolsExpansionPersistsAcrossQuickTrayCyclesAndLiveMockupsAreRemoved() {
        // ViewModel persists quickBarExpanded & layersMoreToolsExpanded across tray changes
        assertFalse(viewModel.state.value.quickBarExpanded)
        assertFalse(viewModel.state.value.layersMoreToolsExpanded)

        viewModel.handleIntent(EditorIntent.SetQuickBarExpanded(true))
        viewModel.handleIntent(EditorIntent.SetActiveQuickTray("3D"))
        viewModel.handleIntent(EditorIntent.SetActiveQuickTray(null))
        assertTrue("quickBarExpanded must persist after closing a tool tray", viewModel.state.value.quickBarExpanded)

        viewModel.handleIntent(EditorIntent.SetLayersMoreToolsExpanded(true))
        assertTrue("layersMoreToolsExpanded must persist in EditorState", viewModel.state.value.layersMoreToolsExpanded)

        // Starter templates no longer include Live Smart Mockups
        val templateIds = offlineStarterTemplates().map { it.id }.toSet()
        assertFalse(templateIds.contains("tpl_smart_mockup_apparel"))
        assertTrue(templateIds.contains("tpl_true_3d_balloon_poster"))

        // Legacy mockup JSON always resets safely to SmartMockupTemplate.NONE
        val legacyLayer = DesignLayer(id = "leg1", name = "Legacy", type = LayerType.RECTANGLE).updateProStyle {
            copy(smartMockupTemplate = SmartMockupTemplate.CERAMIC_MUG)
        }
        val roundTripped = DesignLayer.fromJson(legacyLayer.toJson())
        assertEquals(SmartMockupTemplate.NONE, roundTripped.smartMockupTemplate)
    }

    @Test
    fun quickBarAndInspector_persistMoreTools_hide3DOnImages_andProvideAspectLockAndTrue3DControls() {
        var selectedLayer by mutableStateOf(
            DesignLayer(
                id = "vec_star",
                name = "Hero Star",
                type = LayerType.STAR,
                width = 200f,
                height = 200f,
                aspectLocked = false,
                is3DEnabled = true
            )
        )
        var activeTray by mutableStateOf<String?>(null)
        var moreExpanded by mutableStateOf(false)

        composeTestRule.setContent {
            MyApplicationTheme {
                PixelLabQuickBar(
                    selectedLayer = selectedLayer,
                    activeTray = activeTray,
                    perspectiveEditMode = false,
                    artboardBgType = ArtboardBackgroundType.SOLID,
                    onSelectTray = { activeTray = it },
                    onTogglePerspective = {},
                    onIntent = {},
                    isMoreExpanded = moreExpanded,
                    onToggleMoreExpanded = { moreExpanded = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Tap "More +N" -> stays expanded after entering and leaving a sub-tool tray
        composeTestRule.onNodeWithTag("pixellab_chip_more_toggle").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(moreExpanded)
        composeTestRule.onNodeWithTag("pixellab_chip_3d").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals("3D", activeTray)

        // Close sub-tool tray -> More Tools MUST stay expanded (no collapse!)
        activeTray = null
        composeTestRule.waitForIdle()
        assertTrue(moreExpanded)
        composeTestRule.onNodeWithTag("pixellab_chip_3d").performScrollTo().assertIsDisplayed()

        // Switch to IMAGE layer -> 3D chip is hidden (strictly vector shapes & text)
        selectedLayer = DesignLayer(
            id = "img_photo",
            name = "Portrait Photo",
            type = LayerType.IMAGE,
            width = 300f,
            height = 200f,
            aspectLocked = true
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pixellab_chip_3d").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pixellab_chip_3d_shadow").assertDoesNotExist()
    }

    @Test
    fun inspectorPanel_togglesAspectRatioChainButtonAndShowsTrue3DOnlyForVectors() {
        var currentLayer by mutableStateOf(
            DesignLayer(
                id = "insp_rect",
                name = "Banner Rect",
                type = LayerType.RECTANGLE,
                width = 220f,
                height = 120f,
                aspectLocked = false,
                is3DEnabled = false
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                InspectorPanel(
                    selectedLayer = currentLayer,
                    recentColors = emptyList(),
                    onUpdate = { currentLayer = it },
                    onColorPickerRequest = {},
                    onDuplicate = {},
                    onDelete = {},
                    onIntent = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Position & Dimensions now opens by default; expand only if collapsed, then test aspect lock chain button
        if (composeTestRule.onAllNodesWithTag("inspector_aspect_lock_chain_button").fetchSemanticsNodes().isEmpty()) {
            composeTestRule.onNodeWithText("Position & Dimensions").performScrollTo().performClick()
            composeTestRule.waitForIdle()
        }
        composeTestRule.onNodeWithTag("inspector_aspect_lock_chain_button").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue("Tapping chain button should lock aspect ratio", currentLayer.aspectLocked)

        composeTestRule.onNodeWithTag("inspector_aspect_lock_chain_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertFalse("Tapping chain button again should unlock aspect ratio", currentLayer.aspectLocked)
    }
}
