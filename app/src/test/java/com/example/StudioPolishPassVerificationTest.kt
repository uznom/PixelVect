package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ProjectEntity
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.ArtboardPage
import com.example.data.model.CustomBrushPreset
import com.example.data.model.CustomBrushTipType
import com.example.data.model.CustomPatternPreset
import com.example.data.model.DesignLayer
import com.example.data.model.LayerOverlayAndMatteConfig
import com.example.data.model.LayerProWarpAndStyleConfig
import com.example.data.model.LayerType
import com.example.data.model.PathShapeNode
import com.example.data.model.Pro3DGeometryMode
import com.example.data.model.SeamlessPatternLayout
import com.example.data.model.VectorBrushMode
import com.example.data.model.VectorBrushMotif
import com.example.data.model.decodeCustomBrushPackJson
import com.example.data.model.decodeCustomPatternPackJson
import com.example.data.model.defaultCustomPatternPresets
import com.example.data.model.encodeCustomBrushPackJson
import com.example.data.model.encodeCustomPatternPackJson
import com.example.ui.canvas.CustomBrushAndPatternEngine
import com.example.ui.editor.CrashRecoveryManager
import com.example.ui.editor.CrashRecoverySnapshot
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.InspectorPanel
import com.example.ui.editor.ProjectBrowserPanel
import com.example.ui.editor.PvectArchive
import com.example.ui.editor.buildMultiArtboardZipBytes
import com.example.ui.editor.generateSVGString
import com.example.ui.editor.packPvectWithEmbeddedAssets
import com.example.ui.editor.unpackPvectEmbeddedAssets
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
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioPolishPassVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun stylusPressureSensitivityAndBrushPackCodecRoundTrip() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Zero sensitivity returns constant 1.0 multiplier
        assertEquals(1f, CustomBrushAndPatternEngine.computePressureSizeMultiplier(0.2f, 0f), 0.001f)
        assertEquals(1f, CustomBrushAndPatternEngine.computePressureOpacityMultiplier(0.2f, 0f), 0.001f)

        // Positive sensitivity scales size & opacity monotonically with stylus pressure
        val lowSize = CustomBrushAndPatternEngine.computePressureSizeMultiplier(0.15f, 0.8f)
        val midSize = CustomBrushAndPatternEngine.computePressureSizeMultiplier(0.55f, 0.8f)
        val highSize = CustomBrushAndPatternEngine.computePressureSizeMultiplier(1.0f, 0.8f)
        assertTrue("Expected lowSize < midSize < highSize ($lowSize, $midSize, $highSize)", lowSize < midSize && midSize < highSize)

        val lowOp = CustomBrushAndPatternEngine.computePressureOpacityMultiplier(0.15f, 0.8f)
        val highOp = CustomBrushAndPatternEngine.computePressureOpacityMultiplier(1.0f, 0.8f)
        assertTrue("Expected lowOp < highOp ($lowOp, $highOp)", lowOp < highOp)

        // Create a temporary PNG stamp on disk for brush pack round-trip
        val stampFile = File(context.cacheDir, "pack_stamp_test.png")
        val stampBmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        Canvas(stampBmp).drawCircle(16f, 16f, 12f, Paint().apply { color = Color.WHITE })
        FileOutputStream(stampFile).use { stampBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        stampBmp.recycle()

        val preset = CustomBrushPreset(
            id = "brush_pack_1",
            name = "Stylus Ink Stamp",
            tipType = CustomBrushTipType.PNG_STAMP,
            brushMode = VectorBrushMode.SCATTER,
            motif = VectorBrushMotif.PNG_STAMP,
            stampImagePath = stampFile.absolutePath,
            strokeWidth = 28f,
            spacingPx = 16f,
            pressureSizeSensitivity = 0.85f,
            pressureOpacitySensitivity = 0.45f
        )

        // Verify overrideStrokeWidth = true carries preset strokeWidth and pressure values through DesignLayer JSON
        val baseLayer = DesignLayer(id = "p1", name = "Stroke", type = LayerType.PATH, strokeWidth = 6f)
        val applied = preset.applyToLayer(baseLayer, overrideStrokeWidth = true)
        val decodedLayer = DesignLayer.fromJson(applied.toJson())
        assertEquals(28f, decodedLayer.strokeWidth, 0.01f)
        assertEquals(0.85f, decodedLayer.vectorBrushPressureSize, 0.01f)
        assertEquals(0.45f, decodedLayer.vectorBrushPressureOpacity, 0.01f)

        // Encode & decode .pvbrush.json pack with embedded base64 PNG stamp
        val packJson = encodeCustomBrushPackJson(listOf(preset)) { path ->
            CustomBrushAndPatternEngine.encodeStampToBase64(path)
        }
        stampFile.delete()
        assertFalse(stampFile.exists())

        val restored = decodeCustomBrushPackJson(packJson) { b64 ->
            CustomBrushAndPatternEngine.restoreStampFromBase64(context, b64)
        }
        assertEquals(1, restored.size)
        val restoredBrush = restored.first()
        assertEquals("Stylus Ink Stamp", restoredBrush.name)
        assertEquals(0.85f, restoredBrush.pressureSizeSensitivity, 0.01f)
        assertEquals(0.45f, restoredBrush.pressureOpacitySensitivity, 0.01f)
        val restoredStampFile = File(restoredBrush.stampImagePath.orEmpty())
        assertTrue("Restored PNG stamp file should exist on disk", restoredStampFile.exists() && restoredStampFile.length() > 0L)
        restoredStampFile.delete()
    }

    @Test
    fun patternDirectTileComposerPackCodecAndStandaloneSvgWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val base = defaultCustomPatternPresets().first()
        val initialCount = base.decodeTileLayers().size

        val withStar = base.addQuickMotifToTile(LayerType.STAR, 0xFFFFB300.toInt())
        assertEquals(initialCount + 1, withStar.decodeTileLayers().size)

        val mirrored = withStar.mirrorTileLayers(horizontal = true)
        assertEquals(withStar.decodeTileLayers().size, mirrored.decodeTileLayers().size)

        val rotated = mirrored.rotateTileLayers(45f)
        val firstRotBefore = mirrored.decodeTileLayers().first().rotation
        val firstRotAfter = rotated.decodeTileLayers().first().rotation
        assertEquals((firstRotBefore + 45f) % 360f, firstRotAfter, 0.1f)

        // Pack encode/decode round-trip
        val packJson = encodeCustomPatternPackJson(listOf(rotated))
        val unpacked = decodeCustomPatternPackJson(packJson)
        assertEquals(1, unpacked.size)
        assertEquals(rotated.name, unpacked.first().name)
        assertEquals(rotated.layout, unpacked.first().layout)
        assertEquals(rotated.decodeTileLayers().size, unpacked.first().decodeTileLayers().size)

        // Standalone seamless pattern SVG contains <pattern> and base64 tile data URI
        val tileSvg = CustomBrushAndPatternEngine.buildStandalonePatternTileSvg(context, rotated)
        assertTrue("Tile SVG should contain <svg", tileSvg.contains("<svg"))
        assertTrue("Tile SVG should contain <pattern", tileSvg.contains("<pattern"))
        assertTrue("Tile SVG should embed base64 PNG data URI", tileSvg.contains("data:image/png;base64,"))
    }

    @Test
    fun hybridSvgEmitsSeamlessPatternAndRasterFallbacks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val patternPreset = defaultCustomPatternPresets().first().copy(layout = SeamlessPatternLayout.BRICK)
        val patternLayer = patternPreset.applyAsFillToLayer(
            DesignLayer(
                id = "pat_rect",
                name = "Pattern Backdrop",
                type = LayerType.RECTANGLE,
                x = 20f,
                y = 20f,
                width = 300f,
                height = 240f
            )
        )

        // Create a temporary PNG stamp for the PNG_STAMP brush layer
        val stampFile = File(context.cacheDir, "svg_hybrid_stamp.png")
        val stampBmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        Canvas(stampBmp).drawCircle(12f, 12f, 10f, Paint().apply { color = Color.RED })
        FileOutputStream(stampFile).use { stampBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        stampBmp.recycle()

        val stampBrushPreset = CustomBrushPreset(
            name = "Red Dot Stamp",
            tipType = CustomBrushTipType.PNG_STAMP,
            brushMode = VectorBrushMode.SCATTER,
            motif = VectorBrushMotif.PNG_STAMP,
            stampImagePath = stampFile.absolutePath,
            strokeWidth = 20f
        )
        val stampPathLayer = stampBrushPreset.applyToLayer(
            DesignLayer(
                id = "stamp_path",
                name = "Stamped Stroke",
                type = LayerType.PATH,
                x = 40f,
                y = 60f,
                width = 240f,
                height = 120f,
                fillEnabled = false,
                strokeColor = 0xFFE91E63.toInt(),
                pathNodes = listOf(
                    PathShapeNode(0f, 60f, 0f, 60f, 0f, 60f),
                    PathShapeNode(120f, 10f, 120f, 10f, 120f, 10f),
                    PathShapeNode(240f, 90f, 240f, 90f, 240f, 90f)
                )
            ),
            overrideStrokeWidth = true
        )

        val revolve3dLayer = DesignLayer(
            id = "revolve_3d",
            name = "3D Trophy",
            type = LayerType.CIRCLE,
            x = 120f,
            y = 120f,
            width = 160f,
            height = 160f,
            fillColor = 0xFF3D5AFE.toInt(),
            is3DEnabled = true,
            overlayAndMatte = LayerOverlayAndMatteConfig(
                proStyle = LayerProWarpAndStyleConfig(mode3DType = Pro3DGeometryMode.REVOLVE_LATHE)
            )
        )

        val svg = generateSVGString(
            context = context,
            layers = listOf(patternLayer, stampPathLayer, revolve3dLayer),
            w = 400f,
            h = 400f,
            bgColor = Color.WHITE,
            transparentBg = false
        )
        stampFile.delete()

        assertTrue("SVG should define seamless <pattern id=\"cpat_...", svg.contains("<pattern id=\"cpat_"))
        assertTrue("SVG should reference url(#cpat_...)", svg.contains("url(#cpat_"))
        val fallbackCount = Regex("""data-hybrid-fallback="true"""").findAll(svg).count()
        assertEquals(
            "Expected 2 hybrid PNG <image> fallbacks (PNG_STAMP brush + 3D Revolve)",
            2,
            fallbackCount
        )
    }

    @Test
    fun multiArtboardZipBundlerPackagesAllArtboardsForPngAndSvg() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val page1 = ArtboardPage(
            id = "ab_1",
            name = "Cover",
            width = 240f,
            height = 240f,
            layers = listOf(
                DesignLayer(id = "l1", name = "Square", type = LayerType.RECTANGLE, x = 20f, y = 20f, width = 100f, height = 100f)
            )
        )
        val page2 = ArtboardPage(
            id = "ab_2",
            name = "Slide Two",
            width = 240f,
            height = 240f,
            layers = listOf(
                DesignLayer(id = "l2", name = "Circle", type = LayerType.CIRCLE, x = 40f, y = 40f, width = 120f, height = 120f)
            )
        )

        // PNG multi-artboard ZIP
        val pngZip = buildMultiArtboardZipBytes(
            context = context,
            pages = listOf(page1, page2),
            format = "PNG",
            scale = 1f,
            baseFileName = "deck"
        )
        val pngEntries = mutableListOf<Pair<String, Int>>()
        ZipInputStream(ByteArrayInputStream(pngZip)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                pngEntries.add(entry.name to zis.readBytes().size)
                entry = zis.nextEntry
            }
        }
        assertEquals(2, pngEntries.size)
        assertTrue(pngEntries.all { (name, size) -> name.endsWith(".png") && size > 100 })

        // SVG multi-artboard ZIP
        val svgZip = buildMultiArtboardZipBytes(
            context = context,
            pages = listOf(page1, page2),
            format = "SVG",
            scale = 1f,
            baseFileName = "deck"
        )
        val svgEntries = mutableListOf<Pair<String, String>>()
        ZipInputStream(ByteArrayInputStream(svgZip)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                svgEntries.add(entry.name to zis.readBytes().toString(Charsets.UTF_8))
                entry = zis.nextEntry
            }
        }
        assertEquals(2, svgEntries.size)
        assertTrue(svgEntries.all { (name, body) -> name.endsWith(".svg") && body.contains("<svg") })
    }

    @Test
    fun pvectV3PacksAndUnpacksCustomPngBrushStamps() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val origStamp = File(context.cacheDir, "pvect_stamp_orig.png")
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawCircle(16f, 16f, 14f, Paint().apply { color = Color.GREEN })
        FileOutputStream(origStamp).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        val brushPreset = CustomBrushPreset(
            name = "Green Stamp",
            tipType = CustomBrushTipType.PNG_STAMP,
            brushMode = VectorBrushMode.SCATTER,
            motif = VectorBrushMotif.PNG_STAMP,
            stampImagePath = origStamp.absolutePath
        )
        val strokeLayer = brushPreset.applyToLayer(
            DesignLayer(id = "l_stamp", name = "Brush", type = LayerType.PATH)
        )
        val archive = PvectArchive(
            projectName = "Portable Brush Project",
            artboardWidth = 800f,
            artboardHeight = 800f,
            artboardColor = Color.WHITE,
            layers = listOf(strokeLayer),
            artboards = listOf(ArtboardPage(name = "Main", layers = listOf(strokeLayer)))
        )

        val packed = packPvectWithEmbeddedAssets(context, archive)
        val packedPath = packed.artboards.first().layers.first().vectorBrushStampPath.orEmpty()
        assertTrue("Packed stamp path should use embedded:// scheme", packedPath.startsWith("embedded://"))
        assertTrue("Archive should contain embedded asset payload", packed.embeddedAssets.isNotEmpty())

        // Delete original source file to prove complete portability
        origStamp.delete()
        assertFalse(origStamp.exists())

        val unpacked = unpackPvectEmbeddedAssets(context, packed)
        val restoredPath = unpacked.artboards.first().layers.first().vectorBrushStampPath.orEmpty()
        assertFalse("Unpacked path should be restored local file path", restoredPath.startsWith("embedded://"))
        val restoredFile = File(restoredPath)
        assertTrue("Restored stamp file should exist and be non-empty", restoredFile.exists() && restoredFile.length() > 0L)
        restoredFile.delete()
    }

    @Test
    fun crashRecoveryManagerAtomicWriteReadClearLifecycle() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        CrashRecoveryManager.clearSnapshot(context)
        assertNull(CrashRecoveryManager.readSnapshot(context))

        val snap = CrashRecoverySnapshot(
            projectId = "proj_crash_42",
            projectName = "Client Poster Draft",
            savedAtMillis = 1765400000000L,
            artboardWidth = 1080f,
            artboardHeight = 1350f,
            artboardColor = Color.WHITE,
            artboardBgType = ArtboardBackgroundType.SOLID,
            artboardColorEnd = Color.BLUE,
            artboardGradientAngle = 90f,
            artboardImageUri = null,
            layersJson = """{"documentVersion":2,"activeArtboardIndex":0,"artboards":[]}""",
            activeArtboardIndex = 0
        )

        CrashRecoveryManager.writeSnapshot(context, snap)
        val loaded = CrashRecoveryManager.readSnapshot(context)
        assertNotNull(loaded)
        assertEquals("proj_crash_42", loaded?.projectId)
        assertEquals("Client Poster Draft", loaded?.projectName)
        assertEquals(1080f, loaded?.artboardWidth ?: 0f, 0.01f)
        assertEquals(1350f, loaded?.artboardHeight ?: 0f, 0.01f)

        CrashRecoveryManager.clearSnapshot(context)
        assertNull(CrashRecoveryManager.readSnapshot(context))
    }

    @Test
    fun projectBrowserShowsCrashRecoveryBannerAndBulkSelectActions() {
        var restoredClicked = false
        var bulkDuplicatedIds: Set<String> = emptySet()

        val sampleProjects = listOf(
            ProjectEntity(
                id = "p_alpha",
                name = "Brand Logo",
                widthPx = 1080f,
                heightPx = 1080f,
                layersJson = "[]",
                createdAt = 1000L,
                modifiedAt = 2000L,
                thumbnailPath = null
            ),
            ProjectEntity(
                id = "p_beta",
                name = "Poster Art",
                widthPx = 800f,
                heightPx = 1200f,
                layersJson = "[]",
                createdAt = 500L,
                modifiedAt = 1000L,
                thumbnailPath = null
            )
        )
        val snapshot = CrashRecoverySnapshot(
            projectId = "p_alpha",
            projectName = "Brand Logo",
            savedAtMillis = System.currentTimeMillis(),
            artboardWidth = 1080f,
            artboardHeight = 1080f,
            artboardColor = Color.WHITE,
            artboardBgType = ArtboardBackgroundType.SOLID,
            artboardColorEnd = Color.BLUE,
            artboardGradientAngle = 135f,
            artboardImageUri = null,
            layersJson = "[]",
            activeArtboardIndex = 0
        )

        composeRule.setContent {
            MyApplicationTheme {
                ProjectBrowserPanel(
                    projects = sampleProjects,
                    onCreateProject = { _, _, _ -> },
                    onCreateProjectWithLayers = { _, _, _, _ -> },
                    onSelectProject = {},
                    onDeleteProject = {},
                    recoverySnapshot = snapshot,
                    onRestoreRecovery = { restoredClicked = true },
                    onBulkDuplicateProjects = { bulkDuplicatedIds = it }
                )
            }
        }

        // Verify Crash Recovery Banner & Restore callback
        composeRule.onNodeWithTag("crash_recovery_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("crash_recovery_restore_button").performClick()
        assertTrue("Restore button should trigger onRestoreRecovery", restoredClicked)

        // Enter Multi-Select Mode, Select All, and trigger Bulk Duplicate
        composeRule.onNodeWithTag("project_browser_grid")
            .performScrollToNode(hasTestTag("project_browser_multiselect_toggle"))
        composeRule.onNodeWithTag("project_browser_multiselect_toggle").performClick()
        composeRule.onNodeWithTag("project_browser_grid")
            .performScrollToNode(hasTestTag("project_browser_bulk_bar"))
        composeRule.onNodeWithTag("project_browser_bulk_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("bulk_select_all_button").performClick()
        composeRule.onNodeWithTag("bulk_duplicate_button").performClick()
        assertEquals(setOf("p_alpha", "p_beta"), bulkDuplicatedIds)
    }

    @Test
    fun inspectorPanelShowsActiveCustomBrushAndPatternCards() {
        var openedBrushStudio = false
        var openedPatternMaker = false
        val intents = mutableListOf<EditorIntent>()

        val brush = CustomBrushPreset(
            name = "Chalk Ribbon",
            spacingPx = 12f,
            pressureSizeSensitivity = 0.7f
        )
        val pattern = defaultCustomPatternPresets().first().copy(layout = SeamlessPatternLayout.HEX)
        val styledLayer = pattern.applyAsFillToLayer(
            brush.applyToLayer(
                DesignLayer(
                    id = "styled_1",
                    name = "Decorated Badge",
                    type = LayerType.RECTANGLE,
                    width = 240f,
                    height = 240f
                ),
                overrideStrokeWidth = true
            )
        )

        composeRule.setContent {
            MyApplicationTheme {
                InspectorPanel(
                    selectedLayer = styledLayer,
                    recentColors = listOf(Color.BLACK, Color.WHITE),
                    onUpdate = {},
                    onColorPickerRequest = {},
                    onDuplicate = {},
                    onDelete = {},
                    onOpenBrushStudio = { openedBrushStudio = true },
                    onOpenPatternMaker = { openedPatternMaker = true },
                    onIntent = { intents.add(it) }
                )
            }
        }

        composeRule.onNodeWithTag("inspector_custom_brush_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("inspector_edit_brush_button").performClick()
        assertTrue("Inspector Edit Brush button should open Brush Studio", openedBrushStudio)

        composeRule.onNodeWithTag("inspector_clear_brush_button").performClick()
        assertTrue(
            "Inspector Clear Brush button should emit ClearCustomBrushFromSelected",
            intents.any { it is EditorIntent.ClearCustomBrushFromSelected }
        )

        composeRule.onNodeWithTag("inspector_custom_pattern_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("inspector_edit_pattern_button").performClick()
        assertTrue("Inspector Edit Pattern button should open Pattern Maker", openedPatternMaker)

        composeRule.onNodeWithTag("inspector_clear_pattern_button").performClick()
        assertTrue(
            "Inspector Clear Pattern button should emit ClearCustomPatternFromSelected",
            intents.any { it is EditorIntent.ClearCustomPatternFromSelected }
        )
    }
}
