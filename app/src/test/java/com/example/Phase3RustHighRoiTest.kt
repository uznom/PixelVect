package com.example

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.ArtboardPage
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.LayerType
import com.example.data.model.LiquifyMode
import com.example.data.model.MeshGradientData
import com.example.nativecore.NativePixelVectBridge
import com.example.ui.canvas.ProFillAndStrokeShaders
import com.example.ui.canvas.ProRetouchEngine
import com.example.ui.canvas.StudioMemoryPool
import com.example.ui.editor.TiledExportEngine
import com.example.ui.editor.VectorizerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase3RustHighRoiTest {

    @Test
    fun phase3NativeWrappers_fallBackSafelyOnJvmWithoutSo() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        assertNull(NativePixelVectBridge.tryTraceColorContours(IntArray(256), 16, 16, true, 2, 0.5f))
        assertFalse(NativePixelVectBridge.tryApplyCloneStampBitmap(bmp, floatArrayOf(4f, 4f, 8f, 8f), 2f, 2f, 4f, 0.8f, true))
        assertFalse(NativePixelVectBridge.tryApplyLiquifyBitmap(bmp, floatArrayOf(4f, 4f, 8f, 8f), 0, 6f, 0.5f))
        assertEquals(-1, NativePixelVectBridge.tryMagicWandMask(IntArray(256), 16, 16, 8, 8, 20f, true, ByteArray(256)))
        assertFalse(
            NativePixelVectBridge.tryFilterPngStripAdaptive(
                IntArray(64), 8, 8, false, ByteArray(32), ByteArray((32 + 1) * 8)
            )
        )
        assertFalse(
            NativePixelVectBridge.tryApplyColorGrading(
                IntArray(16), 16, true, IntArray(256), IntArray(256), IntArray(256), IntArray(256),
                true, FloatArray(9)
            )
        )
        assertFalse(
            NativePixelVectBridge.tryCompositeMatte(
                IntArray(16), IntArray(16), NativePixelVectBridge.MATTE_LUMA, IntArray(16)
            )
        )
        assertFalse(
            NativePixelVectBridge.tryRasterizeMeshGradient(
                floatArrayOf(0f, 1f), floatArrayOf(0f, 1f), intArrayOf(Color.RED, Color.BLUE), 16, 16, IntArray(256)
            )
        )
        bmp.recycle()
    }

    @Test
    fun adaptivePngFilter_selectsPredictiveFilterOnGradientAndDecodesCleanlyAcrossStrips() {
        // Test predictive filter selection directly on a smooth horizontal ramp
        val width = 64
        val rowBytes = width * 4
        val prevRow = ByteArray(rowBytes)
        val curRow = ByteArray(rowBytes)
        for (x in 0 until width) {
            curRow[x * 4] = (x * 4).toByte()
            curRow[x * 4 + 1] = (128 + x).toByte()
            curRow[x * 4 + 2] = (255 - x * 3).toByte()
            curRow[x * 4 + 3] = 0xFF.toByte()
            prevRow[x * 4] = (x * 4).toByte()
            prevRow[x * 4 + 1] = (128 + x).toByte()
            prevRow[x * 4 + 2] = (255 - x * 3).toByte()
            prevRow[x * 4 + 3] = 0xFF.toByte()
        }
        val outScanline = ByteArray(1 + rowBytes)
        val chosenFilter = TiledExportEngine.writeAdaptiveFilteredScanline(curRow, prevRow, rowBytes, outScanline)
        assertTrue("Identical consecutive rows should choose predictive Up/Paeth filter, got $chosenFilter", chosenFilter == 2 || chosenFilter == 4)

        // End-to-end multi-strip PNG encoding with linear gradient & BitmapFactory pixel check
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val gradLayer = DesignLayer(
            id = "grad_1",
            name = "Gradient Card",
            type = LayerType.RECTANGLE,
            x = 0f,
            y = 0f,
            width = 128f,
            height = 192f,
            fillType = FillType.LINEAR_GRADIENT,
            fillColor = Color.rgb(30, 90, 240),
            fillColorEnd = Color.rgb(245, 70, 140)
        )
        val page = ArtboardPage(
            name = "Gradient Strip Check",
            width = 128f,
            height = 192f,
            backgroundType = ArtboardBackgroundType.SOLID,
            backgroundColor = Color.WHITE,
            layers = listOf(gradLayer)
        )
        val baos = ByteArrayOutputStream()
        val stats = TiledExportEngine.encodeTiledPngToStream(
            context = context,
            page = page,
            scale = 1f,
            transparentBg = false,
            printConfig = TiledExportEngine.PrintExportConfig(
                dpi = 300,
                includeCropMarks = false,
                cmykSoftProof = false,
                maxStripBytes = 64 * 1024
            ),
            output = baos
        )
        val bytes = baos.toByteArray()
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertNotNull("Adaptive-filtered multi-strip PNG must decode cleanly", decoded)
        assertEquals(128, decoded.width)
        assertEquals(192, decoded.height)
        assertTrue("Expected multi-strip streaming, got ${stats.stripCount}", stats.stripCount >= 2)
        // Top-left is bluish, bottom-right is pinkish-red
        val tl = decoded.getPixel(8, 8)
        val br = decoded.getPixel(120, 184)
        assertTrue("Top-left should be predominantly blue", Color.blue(tl) > Color.red(tl))
        assertTrue("Bottom-right should be predominantly red", Color.red(br) > Color.blue(br))
        decoded.recycle()
    }

    @Test
    fun retouchVectorizerAndMeshFallbackPipelines_executeAndReuseMemoryPool() {
        StudioMemoryPool.trimAll(resetStats = true)

        // 1. Mesh gradient rasterizer reuses StudioMemoryPool
        val mesh = MeshGradientData(
            rows = 3,
            cols = 3,
            points = MeshGradientData.defaultPreset("Aurora", 3, 3)
        )
        val meshBmp = ProFillAndStrokeShaders.rasterizeMeshBitmap(mesh, 48, 48)
        assertEquals(48, meshBmp.width)
        assertEquals(48, meshBmp.height)
        meshBmp.recycle()
        assertTrue("Pool should hold recycled mesh buffer", StudioMemoryPool.getStats().pooledBytes > 0L)

        // 2. Retouch: Magic Wand, Liquify, Clone/Healing Stamp
        val src = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.rgb(20, 40, 80))
        for (y in 12..28) {
            for (x in 12..28) {
                src.setPixel(x, y, Color.rgb(230, 60, 50))
            }
        }
        val wand = ProRetouchEngine.computeMagicWandMask(src, 20, 20, tolerance = 15f, contiguous = true)
        assertEquals(17 * 17, wand.selectedCount)

        val liquified = ProRetouchEngine.applyLiquifyStroke(
            src, listOf(16f to 20f, 24f to 20f), LiquifyMode.PUSH, brushRadiusPx = 10f, strength = 0.7f
        )
        assertEquals(40, liquified.width)
        val healed = ProRetouchEngine.applyCloneStampStroke(
            liquified, listOf(20f to 20f), -6f, 0f, brushRadiusPx = 6f, hardness = 0.7f, healBlend = true
        )
        assertEquals(40, healed.width)

        // 3. Vectorizer Color Contours fallback path traces cleanly
        val trace = VectorizerEngine.traceBitmap(
            source = src,
            config = VectorizerEngine.TraceConfig(
                mode = VectorizerEngine.MODE_COLOR_CONTOURS,
                detailDensity = 16,
                colorCount = 4,
                speckleFilter = 2
            )
        )
        assertTrue("Vectorizer should trace at least 1 vector shape", trace.vectorPathCount >= 1)

        src.recycle()
        liquified.recycle()
        healed.recycle()
    }
}
