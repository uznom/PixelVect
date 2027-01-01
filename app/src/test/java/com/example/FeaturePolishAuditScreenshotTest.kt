package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.LayerType
import com.example.data.model.Pro3DBevelStyle
import com.example.data.model.Pro3DGeometryMode
import com.example.data.model.Pro3DMaterialPreset
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.True3DStudioEngine
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.ColorPickerDialog
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.MultiStopGradientEditor
import com.example.ui.editor.ProjectBrowserPanel
import com.example.ui.hyperos.HyperOSSettingsScreen
import com.example.ui.editor.ShapeInspectorSection
import com.example.ui.editor.ToolType
import com.example.ui.editor.VectorizerDialog
import com.example.ui.editor.offlineStarterTemplates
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
class FeaturePolishAuditScreenshotTest {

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

    private fun captureBitmap(bmp: Bitmap, path: String) {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = path)
    }

    @Test
    fun audit_01_shapes_gallery() {
        val types = listOf(
            LayerType.RECTANGLE, LayerType.CIRCLE, LayerType.TRIANGLE,
            LayerType.POLYGON, LayerType.STAR, LayerType.COG,
            LayerType.CLOUD, LayerType.DONUT, LayerType.ARROW,
            LayerType.HEART, LayerType.CALLOUT, LayerType.CROSS,
            LayerType.SHIELD
        )
        val colors = listOf(
            0xFF3D5AFE.toInt(), 0xFF00BCD4.toInt(), 0xFFFF9100.toInt(),
            0xFFAB47BC.toInt(), 0xFFFFD600.toInt(), 0xFF78909C.toInt(),
            0xFF42A5F5.toInt(), 0xFFFF4081.toInt(), 0xFF00E676.toInt(),
            0xFFFF1744.toInt(), 0xFF26A69A.toInt(), 0xFFEF5350.toInt(),
            0xFF5C6BC0.toInt()
        )
        val layers = types.mapIndexed { idx, type ->
            val col = idx % 3
            val row = idx / 3
            DesignLayer(
                id = "s_$idx",
                name = type.name,
                type = type,
                x = 70f + col * 320f,
                y = 70f + row * 280f,
                width = 240f,
                height = 220f,
                cornerRadius = 24f,
                polygonSides = 6,
                innerRadiusRatio = 0.45f,
                fillType = FillType.LINEAR_GRADIENT,
                fillColor = colors[idx],
                fillColorEnd = 0xFF1A237E.toInt(),
                strokeColor = Color.WHITE,
                strokeWidth = 3f
            )
        }
        val bmp = Bitmap.createBitmap(1080, 1520, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFF0F1320.toInt())
        val engine = VectorDrawingEngine(app, isHighResExportPass = true)
        engine.render(canvas, layers, emptySet(), 1f, ToolType.SELECT)
        captureBitmap(bmp, "../docs/screenshots/audit_01_shapes_gallery.png")
    }

    @Test
    fun audit_02_shapes_inspector() {
        val star = DesignLayer(
            id = "star_cfg",
            name = "Star",
            type = LayerType.STAR,
            x = 100f,
            y = 100f,
            width = 300f,
            height = 300f,
            polygonSides = 5,
            innerRadiusRatio = 0.46f,
            fillColor = 0xFFFFD600.toInt()
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            ShapeInspectorSection(
                                selectedLayer = star,
                                onUpdate = {}
                            )
                        }
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            filePath = "../docs/screenshots/audit_02_shapes_inspector.png"
        )
    }

    @Test
    fun audit_03_3d_closeup_comparison() {
        val extrudeStar = DesignLayer(
            id = "c_ext",
            name = "Extrude Round",
            type = LayerType.STAR,
            x = 80f,
            y = 60f,
            width = 420f,
            height = 420f,
            polygonSides = 5,
            innerRadiusRatio = 0.48f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFF00E5FF.toInt(),
            fillColorEnd = 0xFF2962FF.toInt(),
            is3DEnabled = true,
            depth3D = 64f,
            color3D = 0xFF0D47A1.toInt(),
            rotation3dX = -22f,
            rotation3dY = 28f,
            rotation3dZ = -6f
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.EXTRUDE,
                bevel3DStyle = Pro3DBevelStyle.ROUND,
                bevel3DSize = 14f,
                material3DType = Pro3DMaterialPreset.GLOSSY_PLASTIC,
                materialRoughness = 0.18f,
                materialMetallic = 0.15f
            )
        }

        val balloonStar = DesignLayer(
            id = "c_bal_star",
            name = "Balloon Star",
            type = LayerType.STAR,
            x = 580f,
            y = 60f,
            width = 420f,
            height = 420f,
            polygonSides = 5,
            innerRadiusRatio = 0.46f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFFF6D00.toInt(),
            fillColorEnd = 0xFFFF1744.toInt(),
            is3DEnabled = true,
            depth3D = 64f,
            color3D = 0xFFAD1457.toInt(),
            rotation3dX = -18f,
            rotation3dY = 24f,
            rotation3dZ = -8f
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                inflateVolume = 0.9f,
                inflateBothSides = true,
                material3DType = Pro3DMaterialPreset.GLOSSY_PLASTIC,
                materialRoughness = 0.16f,
                materialMetallic = 0.12f
            )
        }

        val balloonHeart = DesignLayer(
            id = "c_bal_heart",
            name = "Balloon Heart",
            type = LayerType.HEART,
            x = 80f,
            y = 580f,
            width = 420f,
            height = 420f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFFF4081.toInt(),
            fillColorEnd = 0xFF880E4F.toInt(),
            is3DEnabled = true,
            depth3D = 70f,
            color3D = 0xFF4A148C.toInt(),
            rotation3dX = -16f,
            rotation3dY = -22f,
            rotation3dZ = 5f
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                inflateVolume = 0.95f,
                inflateBothSides = true,
                material3DType = Pro3DMaterialPreset.GLOSSY_PLASTIC,
                materialRoughness = 0.14f,
                materialMetallic = 0.10f
            )
        }

        val latheCircle = DesignLayer(
            id = "c_lathe",
            name = "Revolve Lathe",
            type = LayerType.HEART,
            x = 580f,
            y = 580f,
            width = 360f,
            height = 420f,
            fillColor = 0xFFFFC107.toInt(),
            is3DEnabled = true,
            depth3D = 60f,
            rotation3dX = 20f,
            rotation3dY = -12f,
            rotation3dZ = 0f
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.REVOLVE_LATHE,
                revolveSweepDeg = 270f,
                material3DType = Pro3DMaterialPreset.BRUSHED_GOLD,
                materialRoughness = 0.24f,
                materialMetallic = 0.85f
            )
        }

        val bmp = Bitmap.createBitmap(1080, 1080, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFF0E1122.toInt())
        val engine = VectorDrawingEngine(app, isHighResExportPass = true)
        engine.render(canvas, listOf(extrudeStar, balloonStar, balloonHeart, latheCircle), emptySet(), 1f, ToolType.SELECT)
        captureBitmap(bmp, "../docs/screenshots/audit_03_3d_closeup_comparison.png")
    }

    @Test
    fun audit_04_vectorizer_dialog() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize())
                    }
                    VectorizerDialog(
                        onCreateProjectWithLayers = { _, _, _, _ -> },
                        onDismiss = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNode(isDialog()).captureRoboImage(
            filePath = "../docs/screenshots/audit_04_vectorizer_dialog.png"
        )
    }

    @Test
    fun audit_05_color_picker() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize())
                    }
                    ColorPickerDialog(
                        recentColors = listOf(0xFFFF1744.toInt(), 0xFF00E5FF.toInt(), 0xFFFFD600.toInt(), 0xFF00E676.toInt()),
                        onColorSelected = {},
                        onDismiss = {},
                        onEyedropperClick = {},
                        initialColor = 0xFF3D5AFE.toInt()
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNode(isDialog()).captureRoboImage(
            filePath = "../docs/screenshots/audit_05_color_picker.png"
        )
    }

    @Test
    fun audit_06_gradient_editor() {
        val gradLayer = DesignLayer(
            id = "g_layer",
            name = "Gradient Shape",
            type = LayerType.RECTANGLE,
            x = 0f,
            y = 0f,
            width = 300f,
            height = 200f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = 0xFFFF6D00.toInt(),
            fillColorEnd = 0xFF3D5AFE.toInt(),
            fillGradientAngle = 45f
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            MultiStopGradientEditor(
                                layer = gradLayer,
                                activeStopIndex = 0,
                                onSelectStopIndex = {},
                                onUpdateLayer = {},
                                onPickStopColor = {},
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            filePath = "../docs/screenshots/audit_06_gradient_editor.png"
        )
    }

    @Test
    fun audit_07_settings_dialog() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize())
                    }
                    HyperOSSettingsScreen(
                        onBack = {},
                        darkTheme = true,
                        editorState = viewModel.state.value,
                        onIntent = {},
                        onImportFontsClick = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            filePath = "../docs/screenshots/audit_07_settings_dialog.png"
        )
    }

    @Test
    fun audit_08_editor_light_theme() {
        val tpl = offlineStarterTemplates()[1]
        viewModel.createProjectFromTemplate(tpl)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    EditorScreen(viewModel = viewModel, onBack = {})
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            filePath = "../docs/screenshots/audit_08_editor_light_theme.png"
        )
    }

    @Test
    fun audit_09_empty_project_browser() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    ProjectBrowserPanel(
                        projects = emptyList(),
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
            filePath = "../docs/screenshots/audit_09_empty_project_browser.png"
        )
    }
}
