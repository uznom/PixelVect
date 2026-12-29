package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.PixelVectDatabase
import com.example.data.model.*
import com.example.data.repository.PixelVectRepository
import com.example.ui.canvas.ProRetouchEngine
import com.example.ui.editor.*
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProErgonomicsAndGeneratorsTest {

    private lateinit var app: Application
    private lateinit var db: PixelVectDatabase
    private lateinit var repository: PixelVectRepository
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("pixelvect_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("pixelvect_project_org", Context.MODE_PRIVATE).edit().clear().commit()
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
        db.close()
        File(app.filesDir, "fonts").deleteRecursively()
        File(app.filesDir, "thumbnails").deleteRecursively()
    }

    // 1. Live Symmetry & Mandala Drawing Engine
    @Test
    fun symmetryEngine_mirrorsVerticalHorizontalQuadAndRadialMandala() {
        val stroke = listOf(
            PathShapeNode(100f, 200f, 100f, 200f, 100f, 200f, isSmooth = false, isMoveTo = true),
            PathShapeNode(150f, 240f, 150f, 240f, 150f, 240f, isSmooth = false, isMoveTo = false)
        )
        val pivotX = 400f
        val pivotY = 400f

        val vertical = SymmetryDrawingEngine.buildSymmetricCompoundNodes(stroke, SymmetryMode.VERTICAL, 6, pivotX, pivotY)
        assertEquals(4, vertical.size)
        assertEquals(700f, vertical[2].x, 0.01f)
        assertEquals(200f, vertical[2].y, 0.01f)
        assertTrue(vertical[2].isMoveTo)

        val horizontal = SymmetryDrawingEngine.buildSymmetricCompoundNodes(stroke, SymmetryMode.HORIZONTAL, 6, pivotX, pivotY)
        assertEquals(4, horizontal.size)
        assertEquals(100f, horizontal[2].x, 0.01f)
        assertEquals(600f, horizontal[2].y, 0.01f)

        val quad = SymmetryDrawingEngine.buildSymmetricCompoundNodes(stroke, SymmetryMode.QUAD, 6, pivotX, pivotY)
        assertEquals(8, quad.size)
        assertEquals(4, quad.count { it.isMoveTo })

        val radial6 = SymmetryDrawingEngine.buildSymmetricCompoundNodes(stroke, SymmetryMode.RADIAL, 6, pivotX, pivotY)
        assertEquals(12, radial6.size)
        assertEquals(6, radial6.count { it.isMoveTo })
    }

    // 2. Convert Text to Editable Vector Outlines (Engine + ViewModel Intent)
    @Test
    fun textToOutlines_convertsTextLayerToEditablePathLayer() {
        val textLayer = DesignLayer(
            id = "text_outline_src",
            name = "Headline",
            type = LayerType.TEXT,
            x = 80f,
            y = 120f,
            width = 360f,
            height = 120f,
            text = "PRO",
            textSize = 72f,
            fillColor = Color.BLUE
        )
        val converted = TextToOutlinesEngine.convertTextLayerToOutlines(app, textLayer)
        assertNotNull("Expected TextToOutlinesEngine to produce a PATH layer", converted)
        assertEquals(LayerType.PATH, converted!!.type)
        assertTrue("Expected multiple vector outline nodes", converted.pathNodes.size >= 12)
        assertTrue("Expected closed outline path", converted.pathClosed)
        assertTrue("Expected subpath moveTo markers", converted.pathNodes.any { it.isMoveTo })

        // Verify ViewModel intent replaces TEXT layer with editable PATH layer & selects it
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.TEXT, textLayer))
        viewModel.handleIntent(EditorIntent.ConvertTextToOutlines(textLayer.id))
        val state = viewModel.state.value
        assertFalse("Original TEXT layer should be replaced", state.layers.any { it.id == textLayer.id })
        val outLayer = state.layers.firstOrNull { it.type == LayerType.PATH && it.name.contains("Outlines") }
        assertNotNull("Outline PATH layer should be in state", outLayer)
        assertTrue("Converted PATH layer should be selected", state.selectedIds.contains(outLayer!!.id))
    }

    // 3. Color Harmony, WCAG Contrast & K-Means Photo Palette Extractor
    @Test
    fun colorHarmony_computesSixHarmoniesWcagContrastAndExtractsPhotoPalette() {
        val brandBlue = Color.rgb(38, 60, 217)
        val harmonies = ColorHarmonyEngine.computeHarmonies(brandBlue)
        assertEquals(6, harmonies.size)
        assertTrue(harmonies.all { it.colors.size >= 4 })

        val bwRatio = ColorHarmonyEngine.computeContrastRatio(Color.BLACK, Color.WHITE)
        assertEquals(21.0f, bwRatio, 0.05f)
        assertEquals("AAA", ColorHarmonyEngine.contrastGradeLabel(bwRatio))
        assertEquals("Low", ColorHarmonyEngine.contrastGradeLabel(1.5f))

        // Synthetic 3-band color bitmap: Red, Green, Blue
        val bmp = Bitmap.createBitmap(90, 90, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        p.color = Color.RED; c.drawRect(0f, 0f, 30f, 90f, p)
        p.color = Color.GREEN; c.drawRect(30f, 0f, 60f, 90f, p)
        p.color = Color.BLUE; c.drawRect(60f, 0f, 90f, 90f, p)

        val extracted = ColorHarmonyEngine.extractPhotoPalette(bmp, colorCount = 3)
        bmp.recycle()
        assertEquals(3, extracted.size)
        assertTrue("Expected a red-dominant swatch", extracted.any { Color.red(it) > 200 && Color.green(it) < 60 })
        assertTrue("Expected a green-dominant swatch", extracted.any { Color.green(it) > 200 && Color.red(it) < 60 })
        assertTrue("Expected a blue-dominant swatch", extracted.any { Color.blue(it) > 200 && Color.red(it) < 60 })
    }

    // 4. Offline Reed-Solomon QR Code & Vector Callout Generators
    @Test
    fun offlineQrAndVectorCallouts_generateCrispVectorLayers() {
        val qrMatrix = OfflineQrGenerator.encodeToMatrix("https://pixelvect.studio")
        assertTrue("QR version matrix size should be >= 21", qrMatrix.size >= 21)
        // Top-left 7x7 finder outer border must be dark
        for (i in 0..6) {
            assertTrue("Finder top border ($i,0) should be dark", qrMatrix.modules[0][i])
            assertTrue("Finder left border (0,$i) should be dark", qrMatrix.modules[i][0])
        }

        val qrLayer = OfflineQrGenerator.buildVectorQrLayer(
            content = "WIFI:T:WPA;S:StudioNet;P:secret123;;",
            centerX = 400f,
            centerY = 400f,
            sizePx = 280f,
            roundedModules = true
        )
        assertEquals(LayerType.PATH, qrLayer.type)
        assertTrue("QR vector path should have many module nodes", qrLayer.pathNodes.size > 200)

        VectorCalloutPreset.entries.forEach { preset ->
            val callout = VectorCalloutGenerator.buildCalloutLayer(preset, 400f, 400f)
            assertEquals(LayerType.PATH, callout.type)
            assertEquals(preset.label, callout.name)
            assertTrue("Callout ${preset.label} should have >= 5 nodes", callout.pathNodes.size >= 5)
            assertTrue(callout.pathClosed)
        }
    }

    // 5. Custom Font Manager (.ttf and .otf listing + deletion)
    @Test
    fun customFontManager_listsBothTtfAndOtfAndDeletesCleanly() {
        val fontsDir = File(app.filesDir, "fonts").apply { mkdirs() }
        File(fontsDir, "BrandDisplay.ttf").writeBytes(ByteArray(128) { 1 })
        File(fontsDir, "EditorialSerif.otf").writeBytes(ByteArray(128) { 2 })

        val listed = CustomFontManager.listImportedFonts(app)
        assertEquals(listOf("BrandDisplay", "EditorialSerif"), listed)

        assertTrue(CustomFontManager.deleteImportedFont(app, "EditorialSerif"))
        assertEquals(listOf("BrandDisplay"), CustomFontManager.listImportedFonts(app))
    }

    // 6. Project Folder/Tag Store & Live Thumbnail Renderer
    @Test
    fun projectOrganizationStore_persistsFoldersTagsAndRendersThumbnailPng() {
        ProjectOrganizationStore.setProjectMeta(app, "proj_1", "Client Brand", listOf("logo", "vector"))
        val allMeta = ProjectOrganizationStore.loadAllMeta(app)
        val meta = allMeta["proj_1"]
        assertNotNull(meta)
        assertEquals("Client Brand", meta!!.folder)
        assertEquals(listOf("logo", "vector"), meta.tags)
        assertTrue(ProjectOrganizationStore.listAllFolders(app).contains("Client Brand"))

        val sampleLayer = DesignLayer(
            id = "rect_thumb",
            name = "Card",
            type = LayerType.RECTANGLE,
            x = 100f,
            y = 100f,
            width = 200f,
            height = 200f,
            fillColor = Color.MAGENTA
        )
        val thumbPath = ProjectOrganizationStore.renderLiveProjectThumbnail(
            context = app,
            projectId = "proj_1",
            artboardWidth = 400f,
            artboardHeight = 400f,
            bgType = ArtboardBackgroundType.SOLID,
            bgColor = Color.WHITE,
            bgColorEnd = Color.CYAN,
            gradientAngle = 90f,
            bgImageUri = null,
            layers = listOf(sampleLayer),
            maxEdgePx = 128
        )
        assertNotNull("Expected non-null live thumbnail path", thumbPath)
        val thumbFile = File(thumbPath!!)
        assertTrue("Thumbnail PNG file must exist and be non-empty", thumbFile.exists() && thumbFile.length() > 100L)
    }

    // 7. Dodge, Burn, Smudge & Real-Time Live Preview Retouch Engine
    @Test
    fun retouchEngine_dodgeBurnSmudgeAndLivePreviewModifyPixelsCorrectly() {
        // Mid-gray 64x64 bitmap for Dodge & Burn
        val grayBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        grayBmp.eraseColor(Color.rgb(128, 128, 128))
        val stroke = listOf(20f to 32f, 32f to 32f, 44f to 32f)

        val dodged = ProRetouchEngine.applyDodgeBurnStroke(
            source = grayBmp,
            strokePoints = stroke,
            isBurn = false,
            range = RetouchToneRange.MIDTONES,
            brushRadiusPx = 14f,
            exposure = 0.7f
        )
        val dodgeCenterR = Color.red(dodged.getPixel(32, 32))
        assertTrue("Dodge must brighten center pixel above 128, got $dodgeCenterR", dodgeCenterR > 140)
        dodged.recycle()

        val burned = ProRetouchEngine.applyDodgeBurnStroke(
            source = grayBmp,
            strokePoints = stroke,
            isBurn = true,
            range = RetouchToneRange.MIDTONES,
            brushRadiusPx = 14f,
            exposure = 0.7f
        )
        val burnCenterR = Color.red(burned.getPixel(32, 32))
        assertTrue("Burn must darken center pixel below 128, got $burnCenterR", burnCenterR < 115)
        burned.recycle()

        // Split red/blue bitmap for Smudge
        val splitBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val c = Canvas(splitBmp)
        val p = Paint()
        p.color = Color.RED; c.drawRect(0f, 0f, 32f, 64f, p)
        p.color = Color.BLUE; c.drawRect(32f, 0f, 64f, 64f, p)

        val smudged = ProRetouchEngine.applySmudgeStroke(
            source = splitBmp,
            strokePoints = listOf(20f to 32f, 32f to 32f, 44f to 32f),
            brushRadiusPx = 12f,
            strength = 0.85f
        )
        val rightSidePx = smudged.getPixel(38, 32)
        assertTrue("Smudge dragging red into blue should carry red pigment into right half", Color.red(rightSidePx) > 25)
        smudged.recycle()

        // Live in-place preview for DODGE mutates target bitmap directly
        val liveTarget = grayBmp.copy(Bitmap.Config.ARGB_8888, true)
        ProRetouchEngine.applyLivePreviewSegmentInPlace(
            target = liveTarget,
            originalForClone = null,
            mode = "DODGE",
            fromPt = 24f to 32f,
            toPt = 40f to 32f,
            toneRange = RetouchToneRange.MIDTONES,
            brushRadiusPx = 14f,
            strengthOrHardness = 0.8f
        )
        assertTrue("Live DODGE preview should brighten target in-place", Color.red(liveTarget.getPixel(32, 32)) > 132)
        liveTarget.recycle()
        grayBmp.recycle()
        splitBmp.recycle()
    }

    // 8. Animated GIF Encoder with Per-Frame Delays & Cross-Fade Tweens
    @Test
    fun offlineGifEncoder_supportsPerFrameDelaysAndCrossFadeTweens() {
        val f1 = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val f2 = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }

        val plainBytes = OfflineGifEncoder.encodeWithFrameDelays(
            frames = listOf(f1, f2),
            frameDelaysMs = listOf(250, 900),
            loopForever = true,
            crossFadeSteps = 0
        )
        val tweenBytes = OfflineGifEncoder.encodeWithFrameDelays(
            frames = listOf(f1, f2),
            frameDelaysMs = listOf(250, 900),
            loopForever = true,
            crossFadeSteps = 2
        )
        f1.recycle()
        f2.recycle()

        val header = String(plainBytes.copyOfRange(0, 6), Charsets.US_ASCII)
        assertEquals("GIF89a", header)
        assertEquals(0x3B.toByte(), plainBytes.last())
        assertEquals(0x3B.toByte(), tweenBytes.last())
        assertTrue("Cross-fade tweened GIF should contain additional blended frames", tweenBytes.size > plainBytes.size)
    }

    // 9. ViewModel Layer Drag-Reorder, Folder Group Drop, Artboard Frame Timing & Retouch Tools
    @Test
    fun editorViewModel_handlesReorderLayerGroupDropFrameDurationAndRetouchTools() {
        val l1 = DesignLayer(id = "l1", name = "Bottom", type = LayerType.RECTANGLE)
        val l2 = DesignLayer(id = "l2", name = "Middle", type = LayerType.CIRCLE)
        val l3 = DesignLayer(id = "l3", name = "Top", type = LayerType.STAR)
        val grp = DesignLayer(id = "g1", name = "Brand Group", type = LayerType.GROUP)

        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.RECTANGLE, l1))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.CIRCLE, l2))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.STAR, l3))
        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.GROUP, grp))

        // Reorder l1 from bottom to index 2
        viewModel.handleIntent(EditorIntent.ReorderLayer(layerId = "l1", targetIndex = 2, targetGroupId = null))
        val idsAfterMove = viewModel.state.value.layers.map { it.id }
        assertEquals("l1", idsAfterMove[2])

        // Drop l2 inside folder group g1
        viewModel.handleIntent(EditorIntent.ReorderLayer(layerId = "l2", targetIndex = 0, targetGroupId = "g1"))
        val movedL2 = viewModel.state.value.layers.first { it.id == "l2" }
        assertEquals("g1", movedL2.groupId)

        // Add second artboard & update its per-frame GIF timing
        viewModel.handleIntent(EditorIntent.AddArtboard)
        viewModel.handleIntent(EditorIntent.UpdateArtboardFrameDuration(artboardIndex = 1, durationMs = 850))
        val syncedArtboards = viewModel.getSyncedArtboards()
        assertEquals(2, syncedArtboards.size)
        assertEquals(850, syncedArtboards[1].frameDurationMs)

        // Select Dodge, Burn, and Smudge tools
        viewModel.handleIntent(EditorIntent.SetTool(ToolType.DODGE))
        assertEquals(ToolType.DODGE, viewModel.state.value.activeTool)
        viewModel.handleIntent(EditorIntent.SetTool(ToolType.BURN))
        assertEquals(ToolType.BURN, viewModel.state.value.activeTool)
        viewModel.handleIntent(EditorIntent.SetTool(ToolType.SMUDGE))
        assertEquals(ToolType.SMUDGE, viewModel.state.value.activeTool)
    }
}
