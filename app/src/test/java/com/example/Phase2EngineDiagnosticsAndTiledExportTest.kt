package com.example

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.ArtboardPage
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.LiveBooleanOperation
import com.example.nativecore.NativePixelVectBridge
import com.example.ui.canvas.PuppetWarpAndMockupStudioEngine
import com.example.ui.canvas.StudioMemoryPool
import com.example.ui.editor.EditorState
import com.example.ui.editor.ExportDialog
import com.example.ui.hyperos.HyperOSSettingsScreen
import com.example.ui.editor.TiledExportEngine
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase2EngineDiagnosticsAndTiledExportTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tiledExportEngine_computesBounded4kStripHeight() {
        val stripH = TiledExportEngine.computeSafeStripHeight(
            outputWidth = 4096,
            outputHeight = 4096,
            maxStripBytes = 8 * 1024 * 1024
        )
        assertTrue("Expected strip height in 64..256, got $stripH", stripH in 64..256)
        val peakBytes = 4096L * stripH.toLong() * 4L
        val fullFrameBytes = 4096L * 4096L * 4L
        assertTrue("Peak strip RAM ($peakBytes) should be <= 8 MB", peakBytes <= 8L * 1024L * 1024L)
        assertTrue("Peak strip RAM should be <= 1/16th of 4K full frame", peakBytes * 16L <= fullFrameBytes)
    }

    @Test
    fun tiledExportEngine_streamsValidMultiStripPngWith300DpiAndCropMarks() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val rectLayer = DesignLayer(
            id = "rect_1",
            name = "Hero Rect",
            type = LayerType.RECTANGLE,
            x = 20f,
            y = 20f,
            width = 120f,
            height = 120f,
            fillColor = Color.rgb(240, 30, 60)
        )
        val page = ArtboardPage(
            name = "Print Sheet",
            width = 160f,
            height = 200f,
            backgroundType = ArtboardBackgroundType.SOLID,
            backgroundColor = Color.WHITE,
            layers = listOf(rectLayer)
        )

        val baos = ByteArrayOutputStream()
        var lastProgress = 0f
        val stats = TiledExportEngine.encodeTiledPngToStream(
            context = context,
            page = page,
            scale = 1f,
            transparentBg = false,
            printConfig = TiledExportEngine.PrintExportConfig(
                dpi = 300,
                includeCropMarks = true,
                bleedPx = 10f,
                cmykSoftProof = true,
                // Force multiple horizontal strips even at modest test dimensions
                maxStripBytes = 64 * 1024
            ),
            output = baos,
            onProgress = { p -> lastProgress = p }
        )

        val pngBytes = baos.toByteArray()
        assertTrue("PNG output should be non-empty", pngBytes.size > 100)
        assertEquals(1f, lastProgress, 0.001f)
        assertTrue("Should stream >= 3 strips with small strip cap, got ${stats.stripCount}", stats.stripCount >= 3)
        assertTrue("Output width with crop marks should exceed artboard width", stats.outputWidth > 160)
        assertTrue("Output height with crop marks should exceed artboard height", stats.outputHeight > 200)

        // Verify embedded pHYs chunk with 300 DPI (~11811 px/m)
        val physMarker = "pHYs".toByteArray(Charsets.US_ASCII)
        var physOffset = -1
        for (i in 0..(pngBytes.size - 16)) {
            if (pngBytes[i] == physMarker[0] &&
                pngBytes[i + 1] == physMarker[1] &&
                pngBytes[i + 2] == physMarker[2] &&
                pngBytes[i + 3] == physMarker[3]
            ) {
                physOffset = i
                break
            }
        }
        assertTrue("PNG must contain pHYs DPI metadata chunk", physOffset > 0)
        val pxPerMeterX = ByteBuffer.wrap(pngBytes, physOffset + 4, 4).int
        val expectedPxPerMeter = (300 / 0.0254).roundToInt()
        assertEquals(expectedPxPerMeter, pxPerMeterX)
        assertEquals(1.toByte(), pngBytes[physOffset + 12]) // meter unit

        // Decode streamed PNG back via Android BitmapFactory to guarantee RFC-2083 conformance
        val decoded = BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size)
        assertNotNull("BitmapFactory must decode tiled PNG cleanly", decoded)
        assertEquals(stats.outputWidth, decoded.width)
        assertEquals(stats.outputHeight, decoded.height)

        // Center pixel (inside red hero rect, soft-proofed for CMYK press gamut) should be reddish & non-white
        val centerPx = decoded.getPixel(decoded.width / 2, decoded.height / 2)
        val cr = Color.red(centerPx)
        val cg = Color.green(centerPx)
        val cb = Color.blue(centerPx)
        assertTrue("Expected reddish center pixel after CMYK soft-proof, got ($cr,$cg,$cb)", cr > cg + 80 && cr > cb + 80)
        decoded.recycle()
    }

    @Test
    fun cmykSoftProofInPlace_desaturatesNeonAndLiftsPureBlack() {
        val pixels = intArrayOf(
            Color.argb(255, 0, 0, 0),       // pure black -> lifted slightly for press ink
            Color.argb(255, 0, 255, 0),     // neon green -> compressed into CMYK gamut
            Color.argb(0, 12, 34, 56)       // transparent -> untouched
        )
        TiledExportEngine.applyCmykSoftProofInPlace(pixels)
        assertTrue("Black point should lift slightly", Color.red(pixels[0]) > 0)
        assertTrue("Neon green should compress below 255", Color.green(pixels[1]) < 250)
        assertEquals("Transparent pixel should stay transparent", 0, Color.alpha(pixels[2]))
        assertNotNull(TiledExportEngine.buildCmykSoftProofColorFilter())
    }

    @Test
    fun nativeBridgePhase2_gracefullyFallsBackOnJvmWithoutSo() {
        val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        assertFalse(NativePixelVectBridge.tryApplyExtraPhotoFiltersBitmap(bmp, 30f, 0f, 0f, 0f, 0f))
        bmp.recycle()

        val n = 16
        assertFalse(
            NativePixelVectBridge.tryComputeSdfGeometryField(
                IntArray(n), 4, 4, 1f, FloatArray(n), FloatArray(n), FloatArray(n)
            )
        )
        assertFalse(
            NativePixelVectBridge.tryRemoveBackgroundLab(
                IntArray(n), 4, 4, 0.5f, 2f, 0.3f, ByteArray(n), ByteArray(n), IntArray(n)
            )
        )
        assertFalse(NativePixelVectBridge.tryBuildMedianCut256Palette(IntArray(n), ByteArray(768)))
        assertNull(NativePixelVectBridge.tryEncodeGifLzw(ByteArray(n), 8))
        assertNull(
            PuppetWarpAndMockupStudioEngine.tryBooleanPolygonsNative(
                floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f),
                floatArrayOf(5f, 0f, 15f, 0f, 15f, 10f, 5f, 10f),
                LiveBooleanOperation.UNION
            )
        )
    }

    @Test
    fun settingsDialog_displaysEngineDiagnosticsAndTrimsMemoryPool() {
        StudioMemoryPool.trimAll(resetStats = true)
        val buf = StudioMemoryPool.obtainIntArray(4096)
        StudioMemoryPool.recycleIntArray(buf)
        assertTrue("Pool should hold recycled buffer before trim", StudioMemoryPool.getStats().pooledBytes > 0L)

        composeRule.setContent {
            MyApplicationTheme {
                HyperOSSettingsScreen(
                    onBack = {},
                    darkTheme = false,
                    editorState = EditorState(),
                    onIntent = {},
                    onImportFontsClick = {}
                )
            }
        }

        composeRule.onNodeWithTag("hyper_nav_tab_engine").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("engine_diagnostics_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_trim_memory_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_trim_memory_notice").performScrollTo().assertIsDisplayed()
        assertEquals("Pool bytes should be 0 after tapping Trim Memory", 0L, StudioMemoryPool.getStats().pooledBytes)
    }

    @Test
    fun exportDialog_displaysTiledPngDpiAndCmykSoftProofControls() {
        composeRule.setContent {
            MyApplicationTheme {
                ExportDialog(
                    layers = emptyList(),
                    artboardWidth = 1080f,
                    artboardHeight = 1080f,
                    artboardColor = Color.WHITE,
                    projectName = "PrintPoster",
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("export_advanced_options_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("export_tiled_png_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("export_dpi_300_dpi").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("export_cmyk_softproof_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("export_cmyk_softproof_switch").performClick()
    }
}
