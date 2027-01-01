package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.model.DesignLayer
import com.example.data.model.EnvelopeWarpType
import com.example.data.model.LayerType
import com.example.data.model.PuppetWarpPin
import com.example.nativecore.NativePixelVectBridge
import com.example.ui.canvas.CanvasSpatialIndex
import com.example.ui.canvas.CustomBrushAndPatternEngine
import com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine
import com.example.ui.canvas.OneEuroFilter2D
import com.example.ui.canvas.PuppetWarpAndMockupStudioEngine
import com.example.ui.canvas.StudioMemoryPool
import com.example.ui.canvas.StudioMicroBenchmark
import com.example.ui.canvas.StylusInputPipeline
import com.example.ui.editor.EditorState
import com.example.ui.hyperos.HyperOSSettingsScreen
import com.example.ui.editor.UndoRedoManager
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
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Stage4EngineUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun deltaUndoRedoManager_preservesExactHistoryAndSavesRam() {
        val mgr = UndoRedoManager()
        var doc = List(40) { i ->
            DesignLayer(id = "layer_$i", name = "L$i", type = LayerType.RECTANGLE, x = i * 10f, y = 20f)
        }
        val snapshots = mutableListOf(doc)

        // 25 sequential single-layer edits + 1 reorder + 1 add
        for (step in 0 until 25) {
            mgr.pushState(doc, "Move #$step")
            val targetIdx = step % 40
            doc = doc.mapIndexed { idx, l -> if (idx == targetIdx) l.copy(x = l.x + 15f) else l }
            snapshots.add(doc)
        }
        // Reorder last layer to front
        mgr.pushState(doc, "Reorder")
        doc = listOf(doc.last()) + doc.dropLast(1)
        snapshots.add(doc)

        // Verify structural sharing saves >= 70% RAM vs full deep snapshots
        val stats = mgr.getMemoryStats()
        assertEquals(26, stats.undoSteps)
        assertTrue(
            "Expected >= 70% delta undo RAM savings on 40-layer doc, got ${stats.savingsPercent}%",
            stats.savingsPercent >= 70
        )

        // Walk backward all the way to initial state and verify exact match at every step
        var cursor = doc
        for (i in snapshots.lastIndex - 1 downTo 0) {
            val prev = mgr.undo(cursor)
            assertNotNull("Undo at step $i must not be null", prev)
            assertEquals(snapshots[i], prev)
            cursor = prev!!
        }
        assertFalse(mgr.canUndo())
        assertTrue(mgr.canRedo())

        // Redo 5 steps, then branch with a new edit (verifies isFrontier bug-free interleaving!)
        repeat(5) {
            cursor = mgr.redo(cursor)!!
        }
        assertEquals(snapshots[5], cursor)
        mgr.pushState(cursor, "Branched Edit")
        val branched = cursor.mapIndexed { idx, l -> if (idx == 0) l.copy(y = 999f) else l }
        assertFalse(mgr.canRedo())

        // Undo branched edit, then undo step 5 -> must reach snapshots[4] cleanly
        val backTo5 = mgr.undo(branched)!!
        assertEquals(snapshots[5], backTo5)
        val backTo4 = mgr.undo(backTo5)!!
        assertEquals(snapshots[4], backTo4)

        // Timeline jump back to index 0 and forward to branched tip
        val (timeline, activeIdx) = mgr.buildTimeline(backTo4)
        assertEquals(4, activeIdx)
        assertEquals(snapshots[0], timeline[0].layers)
        val jumped = mgr.jumpToIndex(0, backTo4)
        assertEquals(snapshots[0], jumped)
    }

    @Test
    fun canvasSpatialIndex_matchesBruteForceHitTestingAndFrustumCulling() {
        val layers = ArrayList<DesignLayer>(160)
        for (i in 0 until 150) {
            layers.add(
                DesignLayer(
                    id = "grid_$i",
                    name = "Grid $i",
                    type = LayerType.RECTANGLE,
                    x = (i % 15) * 80f,
                    y = (i / 15) * 80f,
                    width = 60f,
                    height = 60f
                )
            )
        }
        // Add an overlapping higher-Z rotated layer on top of grid_0
        val topRotated = DesignLayer(
            id = "top_rotated",
            name = "Top Rotated",
            type = LayerType.RECTANGLE,
            x = 10f,
            y = 10f,
            width = 40f,
            height = 40f,
            rotation = 45f
        )
        layers.add(topRotated)

        val index = CanvasSpatialIndex()
        index.rebuildIfChanged(layers)
        assertEquals(151, index.size)

        // Center of topRotated (30, 30) must return topRotated (highest Z)
        assertEquals("top_rotated", index.hitTestTopmost(30f, 30f)?.id)
        // Far cell (14*80 + 25 = 1145, 9*80 + 25 = 745) must hit grid_149
        assertEquals("grid_149", index.hitTestTopmost(1145f, 745f)?.id)
        // Empty margin outside all shapes returns null
        assertNull(index.hitTestTopmost(-200f, -200f))

        // Viewport frustum query returns only layers intersecting small top-left box
        val visible = index.queryVisibleInRect(RectF(0f, 0f, 70f, 70f))
        assertTrue("Expected grid_0 and top_rotated in top-left frustum", visible.any { it.id == "grid_0" })
        assertTrue(visible.any { it.id == "top_rotated" })
        assertTrue("Frustum culling should skip distant layers", visible.size <= 6)
    }

    @Test
    fun oneEuroFilterAndStylusPipeline_smoothsJitterAndExtractsBatchedSamples() {
        val filter = OneEuroFilter2D()
        var t = 1000L
        val rawYs = floatArrayOf(50f, 54f, 46f, 53f, 47f, 52f, 48f, 51f)
        val filteredYs = FloatArray(rawYs.size)
        for (i in rawYs.indices) {
            val (_, fy) = filter.filter(100f + i * 2f, rawYs[i], t, smoothingStrength = 0.7f)
            filteredYs[i] = fy
            t += 16L
        }
        val rawVar = rawYs.indices.sumOf { abs(rawYs[it] - 50f).toDouble() }
        val smoothVar = filteredYs.indices.sumOf { abs(filteredYs[it] - 50f).toDouble() }
        assertTrue("1-Euro filter should attenuate slow jitter ($smoothVar < $rawVar)", smoothVar < rawVar)

        val downTime = SystemClock.uptimeMillis()
        val ev = MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, 120f, 240f, 0)
        try {
            val samples = StylusInputPipeline.extractBatchedSamples(ev, 0)
            assertEquals(1, samples.size)
            assertEquals(120f, samples[0].screenX, 0.01f)
            assertEquals(240f, samples[0].screenY, 0.01f)
        } finally {
            ev.recycle()
        }
        assertEquals("120Hz OK", StylusInputPipeline.classifyFrameBudget(6.5f))
        assertEquals("60Hz OK", StylusInputPipeline.classifyFrameBudget(12.0f))
        assertEquals("HEAVY", StylusInputPipeline.classifyFrameBudget(22.0f))
    }

    @Test
    fun stage4NativeBridgeAndFallbacks_executeCleanlyAndReusePool() {
        // Native bridge gracefully falls back on JVM without .so
        assertNull(NativePixelVectBridge.tryFitCubicBeziers(floatArrayOf(0f, 0f, 10f, 10f, 20f, 0f), 1f, false))
        assertNull(NativePixelVectBridge.tryOffsetPolygon(floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f), 4f, 1))
        assertFalse(
            NativePixelVectBridge.tryDeformGridMlsPuppet(
                100f, 100f, 4, 4, floatArrayOf(50f, 50f), floatArrayOf(60f, 50f), floatArrayOf(1f), FloatArray(50)
            )
        )
        assertFalse(
            NativePixelVectBridge.tryDeformGridEnvelope(100f, 100f, 4, 4, 4, 0.5f, 0f, 0f, FloatArray(50))
        )
        assertFalse(NativePixelVectBridge.trySynthesizeProceduralGrain(16, 16, 8f, 2, 1, IntArray(256)))

        // Procedural brush + smudge + grain + pooled mesh fallbacks
        StudioMemoryPool.trimAll(resetStats = true)
        val target = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        target.eraseColor(Color.BLACK)
        val strokeSamples = floatArrayOf(10f, 24f, 1f, 0f, 38f, 24f, 1f, 0.2f)
        CustomBrushAndPatternEngine.applyProceduralBrushOrSmudgeStroke(
            targetBitmap = target,
            samplesXypt = strokeSamples,
            argbColor = Color.rgb(255, 40, 40),
            baseRadius = 5f,
            hardness = 0.8f,
            opacity = 1f,
            smudgeStrength = 0.25f
        )
        val midPx = target.getPixel(24, 24)
        assertTrue("Expected brush stroke to deposit red pigment, got R=${Color.red(midPx)}", Color.red(midPx) > 150)

        val grain = CustomBrushAndPatternEngine.generateProceduralGrainBitmap(32, 32, scale = 8f, octaves = 3)
        assertEquals(32, grain.width)
        val dst = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(dst)
        val paint = Paint()
        EnvelopeWarpAndPerspectiveEngine.drawEnvelopeWarpedBitmap(
            canvas, target, 48f, 48f, EnvelopeWarpType.ARCH, 0.4f, 0f, 0f, paint, meshCols = 8, meshRows = 8
        )
        PuppetWarpAndMockupStudioEngine.drawPuppetWarpedBitmap(
            canvas, target, 48f, 48f,
            listOf(PuppetWarpPin(id = "p0", originU = 0.5f, originV = 0.5f, currentU = 0.6f, currentV = 0.45f)),
            paint
        )
        assertTrue("Pool should hold recycled float/int buffers", StudioMemoryPool.getStats().pooledBytes > 0L)
        target.recycle()
        grain.recycle()
        dst.recycle()
    }

    @Test
    fun studioMicroBenchmarkAndSettingsBenchmarkUi_runAndDisplayReport() {
        val report = StudioMicroBenchmark.runDeterministicSuite()
        assertEquals(5, report.kernels.size)
        assertTrue("Total benchmark time should be positive", report.totalMs > 0f)
        assertTrue("Delta undo savings should be >= 70%", report.deltaUndoSavingsPct >= 70)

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
        composeRule.onNodeWithTag("settings_run_benchmark_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_run_benchmark_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("settings_benchmark_report").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("settings_benchmark_report").performScrollTo().assertIsDisplayed()
    }
}
