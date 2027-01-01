package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CreativeFilterType
import com.example.data.model.CutoutBrushMode
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.IntertwineInputMode
import com.example.data.model.LayerProWarpAndStyleConfig
import com.example.data.model.LayerType
import com.example.data.model.NoiseType
import com.example.data.model.Pro3DGeometryMode
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.ColorGradingEngine
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.ToolType
import com.example.ui.editor.generateSVGString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioPolishAndFiltersTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var app: Application

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        app = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun noiseTypesSerializeRoundTripAndProduceDistinctDistributions() {
        val cfg = LayerProWarpAndStyleConfig(
            noiseType = NoiseType.PERLIN_ORGANIC,
            noiseScale = 1.75f,
            noiseMonochrome = false
        )
        assertFalse(cfg.isDefault())
        val parsed = LayerProWarpAndStyleConfig.fromJson(cfg.toJson())
        assertEquals(NoiseType.PERLIN_ORGANIC, parsed.noiseType)
        assertEquals(1.75f, parsed.noiseScale, 0.01f)
        assertFalse(parsed.noiseMonochrome)

        val w = 48
        val h = 48
        val baseGray = IntArray(w * h) { Color.argb(255, 128, 128, 128) }

        val filmPx = baseGray.copyOf().also {
            ColorGradingEngine.applyNoiseInPlace(it, w, h, 55f, NoiseType.FILM_GRAIN, 1f, monochrome = true)
        }
        val rgbPx = baseGray.copyOf().also {
            ColorGradingEngine.applyNoiseInPlace(it, w, h, 55f, NoiseType.RGB_COLOR, 1f, monochrome = false)
        }
        val specklePx = baseGray.copyOf().also {
            ColorGradingEngine.applyNoiseInPlace(it, w, h, 55f, NoiseType.SPECKLE_DUST, 1f, monochrome = true)
        }
        val perlinPx = baseGray.copyOf().also {
            ColorGradingEngine.applyNoiseInPlace(it, w, h, 55f, NoiseType.PERLIN_ORGANIC, 1.5f, monochrome = true)
        }

        // Monochrome film grain keeps R == G == B
        assertTrue(filmPx.all { Color.red(it) == Color.green(it) && Color.green(it) == Color.blue(it) })
        // RGB color noise produces distinct R/G/B channels
        assertTrue(rgbPx.any { Color.red(it) != Color.green(it) || Color.green(it) != Color.blue(it) })
        // Speckle leaves many untouched gray pixels (sparse dust)
        val speckleUntouched = specklePx.count { it == Color.argb(255, 128, 128, 128) }
        val filmUntouched = filmPx.count { it == Color.argb(255, 128, 128, 128) }
        assertTrue("Speckle ($speckleUntouched) should be sparser than film grain ($filmUntouched)", speckleUntouched > filmUntouched)
        // Perlin differs from uniform film grain
        assertTrue((0 until w * h).any { perlinPx[it] != filmPx[it] })

        // Transparent pixels stay transparent
        val alphaTest = IntArray(w * h) { Color.TRANSPARENT }
        ColorGradingEngine.applyNoiseInPlace(alphaTest, w, h, 80f, NoiseType.PAPER_FIBER, 1f, true)
        assertTrue(alphaTest.all { Color.alpha(it) == 0 })

        // SVG export includes feTurbulence when noise is active
        val layer = DesignLayer(
            id = "n1", name = "Noisy", type = LayerType.RECTANGLE,
            width = 120f, height = 120f, grainAmount = 45f
        ).updateProStyle { copy(noiseType = NoiseType.PERLIN_ORGANIC, noiseScale = 1.5f) }
        val svgFilters = ColorGradingEngine.buildSvgColorFilterPrimitives(layer)
        assertTrue(svgFilters.contains("<feTurbulence"))
        assertTrue(svgFilters.contains("fractalNoise"))
    }

    @Test
    fun highResExportRendersSmooth3DAndEmbossAndValidSvgFilter() {
        val engine = VectorDrawingEngine(app, isHighResExportPass = true)

        val embossLayer = DesignLayer(
            id = "emb1",
            name = "Embossed Badge",
            type = LayerType.CIRCLE,
            x = 60f, y = 60f, width = 160f, height = 160f,
            fillColor = Color.rgb(65, 105, 225),
            embossEnabled = true,
            embossAngle = 45f,
            embossBevel = 14f,
            embossIntensity = 80f,
            embossAmbient = 25f,
            embossSpecular = 90f
        )
        val bmpEmboss = Bitmap.createBitmap(280, 280, Bitmap.Config.ARGB_8888)
        engine.render(Canvas(bmpEmboss), listOf(embossLayer), emptySet(), 1f, ToolType.SELECT)
        val topLeftPx = bmpEmboss.getPixel(95, 95)
        val botRightPx = bmpEmboss.getPixel(185, 185)
        assertTrue(Color.alpha(topLeftPx) > 200)
        assertTrue(Color.alpha(botRightPx) > 200)
        // Highlighted top-left should be brighter than shadowed bottom-right along the 45° light axis
        val lumaTL = 0.299 * Color.red(topLeftPx) + 0.587 * Color.green(topLeftPx) + 0.114 * Color.blue(topLeftPx)
        val lumaBR = 0.299 * Color.red(botRightPx) + 0.587 * Color.green(botRightPx) + 0.114 * Color.blue(botRightPx)
        assertTrue("Expected embossed highlight > shadow (TL=$lumaTL, BR=$lumaBR)", lumaTL > lumaBR + 8.0)
        bmpEmboss.recycle()

        val balloonLayer = DesignLayer(
            id = "bal1",
            name = "Balloon",
            type = LayerType.CIRCLE,
            x = 60f, y = 60f, width = 160f, height = 160f,
            fillColor = Color.rgb(255, 64, 129),
            is3DEnabled = true,
            depth3D = 42f
        ).updateProStyle {
            copy(mode3DType = Pro3DGeometryMode.INFLATE_BALLOON, inflateVolume = 0.9f)
        }
        val bmp3D = Bitmap.createBitmap(280, 280, Bitmap.Config.ARGB_8888)
        engine.render(Canvas(bmp3D), listOf(balloonLayer), emptySet(), 1f, ToolType.SELECT)
        assertTrue(Color.alpha(bmp3D.getPixel(140, 140)) > 200)
        bmp3D.recycle()

        val svg = generateSVGString(app, listOf(embossLayer), 280f, 280f, Color.WHITE, false)
        assertTrue(svg.contains("feDiffuseLighting"))
        assertTrue(svg.contains("feSpecularLighting"))
        assertTrue(svg.contains("width=\"190%\""))
    }

    @Test
    fun blurOverlayAndCreativeFiltersRenderProperlyWithoutBleedOrClipping() {
        val engine = VectorDrawingEngine(app, isHighResExportPass = true)

        // 1. Gaussian blur creates feathered halo pixels outside the layer rectangle bounds
        val blurLayer = DesignLayer(
            id = "blur1", name = "Blur Rect", type = LayerType.RECTANGLE,
            x = 80f, y = 80f, width = 100f, height = 100f,
            fillColor = Color.RED,
            gaussianBlurRadius = 28f
        )
        val bmpBlur = Bitmap.createBitmap(260, 260, Bitmap.Config.ARGB_8888)
        engine.render(Canvas(bmpBlur), listOf(blurLayer), emptySet(), 1f, ToolType.SELECT, gpuShadersEnabled = false)
        val haloAlpha = Color.alpha(bmpBlur.getPixel(70, 130))
        assertTrue("Expected soft blur halo outside rect bounds, got alpha=$haloAlpha", haloAlpha in 1..254)
        bmpBlur.recycle()

        // 2. Color + Gradient Overlay stays strictly inside layer alpha and does not bleed onto background
        val overlayLayer = DesignLayer(
            id = "ov1", name = "Overlay Rect", type = LayerType.RECTANGLE,
            x = 80f, y = 80f, width = 100f, height = 100f,
            fillColor = Color.RED,
            opacity = 0.6f,
            colorOverlayEnabled = true,
            colorOverlayColor = Color.BLUE,
            colorOverlayOpacity = 1f
        ).copy(
            gradientOverlayEnabled = true,
            gradientOverlayType = FillType.LINEAR_GRADIENT,
            gradientOverlayStartColor = Color.GREEN,
            gradientOverlayEndColor = Color.BLUE,
            gradientOverlayOpacity = 0.5f
        )
        val bmpOv = Bitmap.createBitmap(260, 260, Bitmap.Config.ARGB_8888)
        engine.render(Canvas(bmpOv), listOf(overlayLayer), emptySet(), 1f, ToolType.SELECT, gpuShadersEnabled = false)
        assertEquals("Overlay must not bleed outside layer bounds", 0, Color.alpha(bmpOv.getPixel(20, 20)))
        val insidePx = bmpOv.getPixel(130, 130)
        assertTrue("Expected ~60% layer opacity inside (got ${Color.alpha(insidePx)})", abs(Color.alpha(insidePx) - 153) <= 10)
        assertTrue("Expected blue/green overlay tint to replace pure red", Color.blue(insidePx) > Color.red(insidePx))
        bmpOv.recycle()

        // 3. Creative filter (Posterize 2 levels) quantizes cleanly to extremes
        val postLayer = DesignLayer(
            id = "post1", name = "Poster", type = LayerType.RECTANGLE,
            x = 20f, y = 20f, width = 80f, height = 80f,
            fillColor = Color.rgb(190, 90, 40),
            creativeFilterType = CreativeFilterType.POSTERIZE,
            posterizeLevels = 2
        )
        val bmpPost = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        engine.render(Canvas(bmpPost), listOf(postLayer), emptySet(), 1f, ToolType.SELECT, gpuShadersEnabled = false)
        val px = bmpPost.getPixel(60, 60)
        assertEquals(255, Color.red(px))
        assertEquals(0, Color.green(px))
        assertEquals(0, Color.blue(px))
        bmpPost.recycle()
    }

    @Test
    fun selectingAnyToolClosesActiveEditModesAndQuickTray() {
        val db = com.example.data.database.PixelVectDatabase.getDatabase(app)
        val repo = PixelVectRepository(db.dao())
        val vm = EditorViewModel(app, repo)

        vm.handleIntent(EditorIntent.SetActiveQuickTray("EMBOSS"))
        vm.handleIntent(EditorIntent.SetGizmo3DActive(true))
        vm.handleIntent(EditorIntent.SetIntertwineInputMode(IntertwineInputMode.TAP_ZONE))
        vm.handleIntent(EditorIntent.SetBgCutoutBrushMode(CutoutBrushMode.KEEP_FOREGROUND))
        vm.handleIntent(EditorIntent.SetGradientHandleEditMode(true))
        vm.handleIntent(EditorIntent.SetCropEditMode(true))
        vm.handleIntent(EditorIntent.SetPerspectiveEditMode(true))
        vm.handleIntent(EditorIntent.SetBezierMaskEditMode(true))
        vm.handleIntent(EditorIntent.SetPuppetWarpEditMode(true))
        vm.handleIntent(EditorIntent.SetFreeformGradientEditMode(true))

        vm.handleIntent(EditorIntent.SetTool(ToolType.PENCIL))

        val s = vm.state.value
        assertEquals(ToolType.PENCIL, s.activeTool)
        assertNull(s.activeQuickTray)
        assertFalse(s.gizmo3DActive)
        assertEquals(IntertwineInputMode.OFF, s.intertwineInputMode)
        assertEquals(CutoutBrushMode.NONE, s.bgCutoutBrushMode)
        assertFalse(s.gradientHandleEditMode)
        assertFalse(s.cropEditMode)
        assertFalse(s.perspectiveEditMode)
        assertFalse(s.bezierMaskEditMode)
        assertFalse(s.puppetWarpEditMode)
        assertFalse(s.freeformGradientEditMode)
    }
}
