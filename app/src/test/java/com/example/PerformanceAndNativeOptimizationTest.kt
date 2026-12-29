package com.example

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import com.example.data.model.ColorBalanceTriple
import com.example.data.model.CreativeFilterType
import com.example.data.model.CurvePoint
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.Pro3DGeometryMode
import com.example.nativecore.NativePixelVectBridge
import com.example.ui.canvas.ColorGradingEngine
import com.example.ui.canvas.GpuHardwareAccelerator
import com.example.ui.canvas.PhotoCompositingEngine
import com.example.ui.canvas.StudioMemoryPool
import com.example.ui.canvas.True3DStudioEngine
import com.example.ui.editor.OfflineGifEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PerformanceAndNativeOptimizationTest {

    @Before
    fun resetPool() {
        StudioMemoryPool.trimAll(resetStats = true)
        True3DStudioEngine.clearCache()
    }

    @Test
    fun memoryPoolReusesBuffersAndEnforcesMemoryCap() {
        val first = StudioMemoryPool.obtainIntArray(4096)
        first[0] = 12345
        StudioMemoryPool.recycleIntArray(first)

        val second = StudioMemoryPool.obtainIntArray(4096, zeroFill = true)
        assertEquals("zeroFill must clear recycled slots", 0, second[0])
        assertTrue("Reused array should record a pool hit", StudioMemoryPool.getStats().intHits >= 1)
        StudioMemoryPool.recycleIntArray(second)

        // Attempt to recycle more than MAX_POOL_BYTES to verify hard ceiling
        repeat(10) {
            StudioMemoryPool.recycleIntArray(IntArray(600_000)) // ~2.4 MB each -> 24 MB total
        }
        assertTrue(
            "Pooled RAM must stay strictly within MAX_POOL_BYTES",
            StudioMemoryPool.getStats().pooledBytes <= StudioMemoryPool.MAX_POOL_BYTES
        )

        StudioMemoryPool.trimAll()
        assertEquals(0L, StudioMemoryPool.getStats().pooledBytes)
    }

    @Test
    fun extraPhotoFiltersReusePooledBuffersAcrossRepeatedCalls() {
        val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        for (y in 0 until 48) {
            for (x in 0 until 48) {
                bmp.setPixel(x, y, if (x < 24) Color.rgb(40, 80, 180) else Color.rgb(220, 160, 40))
            }
        }
        val layer = DesignLayer(
            id = "fx_layer",
            name = "FxLayer",
            type = LayerType.IMAGE,
            sharpenAmount = 45f,
            motionBlurRadius = 6f,
            radialBlurAmount = 10f,
            grainAmount = 25f
        )

        val out1 = ColorGradingEngine.applyExtraPhotoFilters(bmp, layer)
        val out2 = ColorGradingEngine.applyExtraPhotoFilters(bmp, layer)
        assertEquals(48, out1.width)
        assertEquals(48, out2.width)

        val stats = StudioMemoryPool.getStats()
        assertTrue("Second pass should hit IntArray pool (hits=${stats.intHits})", stats.intHits >= 2)
        out1.recycle()
        out2.recycle()
        bmp.recycle()
    }

    @Test
    fun guidedFilterAndGifQuantizerReusePooledBuffers() {
        val w = 32
        val h = 32
        val guide = FloatArray(w * h) { i -> if ((i % w) >= 16) 1f else 0f }
        val mask = FloatArray(w * h) { i -> if ((i % w) >= 16) 1f else 0f }

        val alpha1 = PhotoCompositingEngine.guidedFilterAlpha(guide, mask, w, h, radius = 3, eps = 0.0025f)
        val alpha2 = PhotoCompositingEngine.guidedFilterAlpha(guide, mask, w, h, radius = 3, eps = 0.0025f)
        assertTrue("Left side should stay near 0", alpha1[16 * w + 13] < 0.1f)
        assertTrue("Right side should stay near 1", alpha2[16 * w + 18] > 0.9f)

        val statsAfterGuided = StudioMemoryPool.getStats()
        assertTrue("Guided filter should reuse FloatArray/DoubleArray pool", statsAfterGuided.floatHits >= 4 && statsAfterGuided.doubleHits >= 1)

        // GIF Floyd-Steinberg quantizer should also reuse IntArray error buffers
        val pixels = IntArray(w * h) { i -> Color.rgb((i * 3) and 0xFF, (i * 5) and 0xFF, 128) }
        val pal = IntArray(256) { i -> (i shl 16) or (i shl 8) or i }
        val lut = IntArray(32768) { -1 }
        val outIdx = ByteArray(w * h)
        val intHitsBefore = StudioMemoryPool.getStats().intHits
        OfflineGifEncoder.quantizeFloydSteinberg(pixels, w, h, pal, lut, outIdx)
        OfflineGifEncoder.quantizeFloydSteinberg(pixels, w, h, pal, lut, outIdx)
        assertTrue("GIF quantizer should reuse pooled IntArrays", StudioMemoryPool.getStats().intHits > intHitsBefore)
    }

    @Test
    fun gpuAcceleratorHandlesGammaColorBalanceAndExtraFiltersOnApi33Plus() {
        val gammaAndBalanceLayer = DesignLayer(
            id = "agsl_layer",
            name = "AgslLayer",
            type = LayerType.IMAGE,
            width = 200f,
            height = 200f,
            levelsGamma = 1.45f,
            colorBalanceMidtones = ColorBalanceTriple(cyanRed = 24f, magentaGreen = -10f, yellowBlue = 15f),
            sharpenAmount = 35f,
            motionBlurRadius = 8f,
            radialBlurAmount = 12f,
            grainAmount = 20f,
            gaussianBlurRadius = 4f
        )

        assertTrue(
            "Gamma + Color Balance + Extra Filters + Blur should be GPU-eligible on API 33+",
            GpuHardwareAccelerator.canAccelerateLayerEffectsOnGpu(gammaAndBalanceLayer, gpuShadersEnabled = true)
        )
        assertFalse(
            "Must respect gpuShadersEnabled=false",
            GpuHardwareAccelerator.canAccelerateLayerEffectsOnGpu(gammaAndBalanceLayer, gpuShadersEnabled = false)
        )

        val renderEffect = GpuHardwareAccelerator.buildHardwareRenderEffectForLayer(
            layer = gammaAndBalanceLayer,
            gpuShadersEnabled = true,
            layerWidthPx = 200f,
            layerHeightPx = 200f,
            nodePadPx = 32f
        )
        assertNotNull("Expected chained RenderEffect for API 33+ AGSL pipeline", renderEffect)

        // Tone Curves & Chroma Key & Crystallize stay on CPU/Rust path
        val curvesLayer = gammaAndBalanceLayer.copy(
            toneCurveRgb = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.72f), CurvePoint(1f, 1f))
        )
        assertFalse(GpuHardwareAccelerator.canAccelerateLayerEffectsOnGpu(curvesLayer, gpuShadersEnabled = true))

        val chromaLayer = gammaAndBalanceLayer.copy(eraseColorEnabled = true)
        assertFalse(GpuHardwareAccelerator.canAccelerateLayerEffectsOnGpu(chromaLayer, gpuShadersEnabled = true))

        val crystalLayer = DesignLayer(
            id = "crystal_layer",
            name = "Crystal",
            type = LayerType.IMAGE,
            creativeFilterType = CreativeFilterType.CRYSTALLIZE
        )
        assertFalse(GpuHardwareAccelerator.canAccelerateLayerEffectsOnGpu(crystalLayer, gpuShadersEnabled = true))
    }

    @Test
    fun true3dBalloonReusesPooledBuffersAndNativeBridgeFallsBackGracefullyOnJvm() {
        assertFalse("JVM unit test environment should not crash when .so is absent", NativePixelVectBridge.isNativeAvailable)
        assertTrue(NativePixelVectBridge.activeBackendLabel.contains("Kotlin"))

        val path = Path().apply { addCircle(60f, 60f, 45f, Path.Direction.CW) }
        val bounds = RectF(15f, 15f, 105f, 105f)
        val layer = DesignLayer(
            id = "perf_3d_star",
            name = "Perf3DStar",
            type = LayerType.CIRCLE,
            fillColor = Color.rgb(90, 140, 255),
            is3DEnabled = true
        ).updateProStyle {
            copy(
                mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                inflateVolume = 0.8f
            )
        }
        val light = True3DStudioEngine.computeLightVector(45f, 55f)
        val bmp1 = True3DStudioEngine.renderSdfInflateBitmap(
            path, bounds, 64, 64, layer, True3DStudioEngine.Mat3.fromEulerXYZ(0f, 0f, 0f), light, false
        )
        val bmp2 = True3DStudioEngine.renderSdfInflateBitmap(
            path, bounds, 64, 64, layer, True3DStudioEngine.Mat3.fromEulerXYZ(15f, 20f, 0f), light, false
        )
        assertTrue("Stage-1 SDF cache should hit on second rotation", True3DStudioEngine.sdfFieldCacheHits >= 1)
        assertTrue("Center pixel should be opaque", Color.alpha(bmp2.getPixel(32, 32)) > 200)
        bmp1.recycle()
        bmp2.recycle()
    }
}
