package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.database.ProjectEntity
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.ArtboardPage
import com.example.data.model.CornerStyle
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.LayerType
import com.example.data.model.Pro3DBevelStyle
import com.example.data.model.Pro3DGeometryMode
import com.example.data.model.Pro3DMaterialPreset
import com.example.data.model.TextAlignment
import com.example.data.model.defaultCustomBrushPresets
import com.example.data.model.defaultCustomPatternPresets
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.True3DStudioEngine
import com.example.ui.editor.CustomBrushStudioSheet
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.ExportDialog
import com.example.ui.editor.PatternMakerSheet
import com.example.ui.editor.ProjectBrowserPanel
import com.example.ui.editor.offlineStarterTemplates
import com.example.ui.editor.renderProjectThumbnail
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ScalableStudioProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class ReadmeScreenshotsTest {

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

    private fun build3DShowcaseLayers(): List<DesignLayer> {
        val badgeBg = DesignLayer(
            id = "bg_glow_ring",
            name = "Studio Backdrop Glow",
            type = LayerType.CIRCLE,
            x = 140f,
            y = 110f,
            width = 800f,
            height = 800f,
            fillType = FillType.RADIAL_GRADIENT,
            fillColor = 0xFF283593.toInt(),
            fillColorEnd = 0x000D1021.toInt(),
            opacity = 0.72f
        )
        val balloonStar = DesignLayer(
            id = "star_3d_balloon",
            name = "3D Balloon Star",
            type = LayerType.STAR,
            x = 265f,
            y = 145f,
            width = 550f,
            height = 550f,
            polygonSides = 5,
            innerRadiusRatio = 0.46f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFFF6D00.toInt(),
            fillColorEnd = 0xFFFF1744.toInt(),
            fillGradientAngle = 135f,
            is3DEnabled = true,
            depth3D = 54f,
            color3D = 0xFFAD1457.toInt(),
            rotation3dX = -18f,
            rotation3dY = 24f,
            rotation3dZ = -8f,
            shadow3DEnabled = true,
            shadow3DOpacity = 0.5f,
            shadow3DBlur = 24f,
            shadow3DOffsetY = 28f
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                inflateVolume = 0.88f,
                inflateBothSides = true,
                bevel3DStyle = Pro3DBevelStyle.ROUND,
                bevel3DSize = 10f,
                material3DType = Pro3DMaterialPreset.GLOSSY_PLASTIC,
                materialRoughness = 0.16f,
                materialMetallic = 0.12f,
                light3DElevation = 48f,
                ambient3DIntensity = 0.32f
            )
        }
        val title3D = DesignLayer(
            id = "text_3d_title",
            name = "3D Studio Headline",
            type = LayerType.TEXT,
            x = 90f,
            y = 755f,
            width = 900f,
            height = 180f,
            text = "PIXELVECT 3D",
            textSize = 96f,
            isBold = true,
            textAlignment = TextAlignment.CENTER,
            fillColor = 0xFF00E5FF.toInt(),
            is3DEnabled = true,
            depth3D = 34f,
            color3D = 0xFF1A237E.toInt(),
            rotation3dX = -12f,
            rotation3dY = 16f,
            rotation3dZ = 0f
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.EXTRUDE,
                bevel3DStyle = Pro3DBevelStyle.CLASSIC,
                bevel3DSize = 6f,
                material3DType = Pro3DMaterialPreset.METALLIC_CHROME,
                materialRoughness = 0.2f,
                materialMetallic = 0.78f
            )
        }
        val subtitlePill = DesignLayer(
            id = "pill_3d_caption",
            name = "Caption Pill",
            type = LayerType.RECTANGLE,
            x = 240f,
            y = 955f,
            width = 600f,
            height = 68f,
            cornerRadius = 34f,
            cornerStyle = CornerStyle.ROUNDED,
            fillColor = 0xFF1A1F38.toInt(),
            strokeColor = 0xFF3D5AFE.toInt(),
            strokeWidth = 3f
        )
        val subtitleText = DesignLayer(
            id = "text_3d_caption",
            name = "Caption Text",
            type = LayerType.TEXT,
            x = 240f,
            y = 963f,
            width = 600f,
            height = 52f,
            text = "SDF INFLATE • 360° XYZ TRACKBALL",
            textSize = 24f,
            isBold = true,
            letterSpacing = 0.1f,
            textAlignment = TextAlignment.CENTER,
            fillColor = 0xFFD6DEFF.toInt()
        )
        return listOf(badgeBg, balloonStar, title3D, subtitlePill, subtitleText)
    }

    @Test
    fun capture_01_project_browser() {
        val templates = offlineStarterTemplates()
        val now = System.currentTimeMillis()
        val sampleProjects = listOf(
            Triple("proj_social", "Launch Story Poster", templates[1]),
            Triple("proj_brand", "PixelVect Icon", templates[0]),
            Triple("proj_badge", "Coffee Roasters Badge", templates[2])
        ).mapIndexed { index, (id, title, tpl) ->
            val layers = tpl.buildLayers()
            val thumbPath = renderProjectThumbnail(
                context = app,
                projectId = id,
                layers = layers,
                artboardWidth = tpl.width,
                artboardHeight = tpl.height,
                artboardColor = tpl.artboardColor
            )
            ProjectEntity(
                id = id,
                name = title,
                modifiedAt = now - index * 3_600_000L,
                createdAt = now - (index + 2) * 86_400_000L,
                widthPx = tpl.width,
                heightPx = tpl.height,
                thumbnailPath = thumbPath,
                layersJson = "[]"
            )
        } + run {
            val layers3D = build3DShowcaseLayers()
            val thumb3D = renderProjectThumbnail(
                context = app,
                projectId = "proj_3d_balloon",
                layers = layers3D,
                artboardWidth = 1080f,
                artboardHeight = 1080f,
                artboardColor = 0xFF0E1122.toInt()
            )
            ProjectEntity(
                id = "proj_3d_balloon",
                name = "3D Balloon Emblem",
                modifiedAt = now - 10_800_000L,
                createdAt = now - 4 * 86_400_000L,
                widthPx = 1080f,
                heightPx = 1080f,
                thumbnailPath = thumb3D,
                layersJson = "[]"
            )
        }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    ProjectBrowserPanel(
                        projects = sampleProjects,
                        onCreateProject = { _, _, _ -> },
                        onCreateProjectWithLayers = { _, _, _, _ -> },
                        onSelectProject = {},
                        onDeleteProject = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            filePath = "../docs/screenshots/01_project_browser.png"
        )
    }

    @Test
    fun capture_02_editor_workspace() {
        val posterTemplate = offlineStarterTemplates()[1]
        viewModel.createProjectFromTemplate(posterTemplate)
        val headline = viewModel.state.value.layers.firstOrNull { it.name == "Main Headline" }
        if (headline != null) {
            viewModel.handleIntent(EditorIntent.SelectLayer(headline.id))
        }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            filePath = "../docs/screenshots/02_editor_workspace.png"
        )
    }

    @Test
    fun capture_03_true_3d_studio() {
        val layers = build3DShowcaseLayers()
        viewModel.createProjectWithLayers(
            name = "3D Balloon Emblem",
            width = 1080f,
            height = 1080f,
            layers = layers,
            artboardColor = 0xFF0E1122.toInt()
        )
        viewModel.handleIntent(EditorIntent.SelectLayer("star_3d_balloon"))
        viewModel.handleIntent(EditorIntent.SetActiveQuickTray("3D"))
        viewModel.handleIntent(EditorIntent.SetGizmo3DActive(true))

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        Thread.sleep(300)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            filePath = "../docs/screenshots/03_true_3d_studio.png"
        )
    }

    @Test
    fun capture_05_custom_brush_studio() {
        val presets = defaultCustomBrushPresets()
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize())
                    }
                    CustomBrushStudioSheet(
                        presets = presets,
                        activeBrushId = presets.firstOrNull()?.id,
                        selectedLayer = null,
                        onSavePreset = {},
                        onDeletePreset = {},
                        onApplyToSelected = {},
                        onDrawWithBrush = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        Thread.sleep(500)
        composeTestRule.waitForIdle()
        composeTestRule.onNode(isDialog()).captureRoboImage(
            filePath = "../docs/screenshots/05_custom_brush_studio.png"
        )
    }

    @Test
    fun capture_06_pattern_maker() {
        val presets = defaultCustomPatternPresets()
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize())
                    }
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
        }
        composeTestRule.waitForIdle()
        Thread.sleep(500)
        composeTestRule.waitForIdle()
        composeTestRule.onNode(isDialog()).captureRoboImage(
            filePath = "../docs/screenshots/06_pattern_maker.png"
        )
    }

    @Test
    fun capture_07_export_studio() {
        val tpl = offlineStarterTemplates()[1]
        val layers = tpl.buildLayers()
        val artboards = listOf(
            ArtboardPage(
                name = "Story Slide 1",
                width = tpl.width,
                height = tpl.height,
                backgroundType = ArtboardBackgroundType.SOLID,
                backgroundColor = tpl.artboardColor,
                layers = layers
            ),
            ArtboardPage(
                name = "Story Slide 2",
                width = tpl.width,
                height = tpl.height,
                backgroundType = ArtboardBackgroundType.SOLID,
                backgroundColor = 0xFF1A1F38.toInt(),
                layers = layers
            )
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize())
                    }
                    ExportDialog(
                        layers = layers,
                        artboardWidth = tpl.width,
                        artboardHeight = tpl.height,
                        artboardColor = tpl.artboardColor,
                        projectName = "Launch Story Poster",
                        artboards = artboards,
                        activeArtboardIndex = 0,
                        onDismiss = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        Thread.sleep(250)
        composeTestRule.waitForIdle()
        composeTestRule.onNode(isDialog()).captureRoboImage(
            filePath = "../docs/screenshots/07_export_studio.png"
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1280dp-h800dp-xhdpi", sdk = [36])
class ReadmeTabletScreenshotTest {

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

    @Test
    fun capture_04_tablet_workspace() {
        val brandTemplate = offlineStarterTemplates()[0]
        viewModel.createProjectFromTemplate(brandTemplate)
        val firstLayer = viewModel.state.value.layers.lastOrNull()
        if (firstLayer != null) {
            viewModel.handleIntent(EditorIntent.SelectLayer(firstLayer.id))
        }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        Thread.sleep(250)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            filePath = "../docs/screenshots/04_tablet_workspace.png"
        )
    }
}
