package com.example.ui.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.PuppetWarpPin
import com.example.nativecore.NativePixelVectBridge
import com.example.ui.editor.UndoRedoManager
import kotlin.math.roundToInt

data class BenchmarkKernelResult(
    val name: String,
    val durationMs: Float,
    val detail: String
)

data class StudioBenchmarkReport(
    val backendLabel: String,
    val totalMs: Float,
    val kernels: List<BenchmarkKernelResult>,
    val poolHitRatePct: Int,
    val deltaUndoSavingsPct: Int
)

/**
 * Deterministic, bounded in-app Studio Micro-Benchmark (Stage 4).
 *
 * Exercises the real production compute kernels (Spatial Quadtree, MLS Puppet Mesh,
 * Procedural Grain, Color Grading LUT, and Structural-Sharing Delta Undo + Buffer Pool)
 * so users can inspect live latency and RAM efficiency inside Settings Diagnostics.
 */
object StudioMicroBenchmark {

    fun runDeterministicSuite(): StudioBenchmarkReport {
        val results = ArrayList<BenchmarkKernelResult>(5)
        val suiteStartNs = System.nanoTime()

        // 1. Spatial Quadtree (200 layers + 250 hit tests)
        val spatialMs = measureMs {
            val layers = List(200) { i ->
                DesignLayer(
                    id = "bench_$i",
                    name = "Layer $i",
                    type = LayerType.RECTANGLE,
                    x = (i % 20) * 55f,
                    y = (i / 20) * 55f,
                    width = 48f,
                    height = 48f
                )
            }
            val index = CanvasSpatialIndex()
            index.rebuild(layers)
            var hits = 0
            for (q in 0 until 250) {
                val hit = index.hitTestTopmost((q % 20) * 55f + 20f, ((q / 20) % 10) * 55f + 20f)
                if (hit != null) hits++
            }
            hits
        }
        results.add(BenchmarkKernelResult("Spatial Quadtree (200L/250Q)", spatialMs, "O(log N) HitTest"))

        // 2. MLS Puppet Warp 16x16 Mesh (10 frames)
        val puppetMs = measureMs {
            val pins = listOf(
                PuppetWarpPin(id = "p0", originU = 0.2f, originV = 0.2f, currentU = 0.25f, currentV = 0.18f),
                PuppetWarpPin(id = "p1", originU = 0.8f, originV = 0.2f, currentU = 0.78f, currentV = 0.24f),
                PuppetWarpPin(id = "p2", originU = 0.5f, originV = 0.5f, currentU = 0.56f, currentV = 0.45f),
                PuppetWarpPin(id = "p3", originU = 0.2f, originV = 0.8f, currentU = 0.2f, currentV = 0.82f),
                PuppetWarpPin(id = "p4", originU = 0.8f, originV = 0.8f, currentU = 0.82f, currentV = 0.76f)
            )
            val src = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            val dst = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(dst)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            try {
                repeat(8) {
                    PuppetWarpAndMockupStudioEngine.drawPuppetWarpedBitmap(canvas, src, 64f, 64f, pins, paint)
                }
            } finally {
                src.recycle()
                dst.recycle()
            }
        }
        results.add(BenchmarkKernelResult("Puppet MLS Mesh (8× 16×16)", puppetMs, "Pooled + Rayon"))

        // 3. Procedural Grain Synthesis (96x96, 3 octaves)
        val grainMs = measureMs {
            val bmp = CustomBrushAndPatternEngine.generateProceduralGrainBitmap(96, 96, scale = 10f, octaves = 3)
            bmp.recycle()
        }
        results.add(BenchmarkKernelResult("Procedural Grain (96×96×3)", grainMs, "Value Noise"))

        // 4. Color Grading / Buffer Pool Throughput (128x128)
        val gradingMs = measureMs {
            val count = 128 * 128
            val buf = StudioMemoryPool.obtainIntArray(count)
            try {
                for (i in 0 until count) {
                    buf[i] = Color.argb(255, i and 0xFF, (i ushr 2) and 0xFF, (i ushr 4) and 0xFF)
                }
                val identityLut = IntArray(256) { ((it * 240) / 255 + 8).coerceIn(0, 255) }
                val bal = floatArrayOf(0.08f, 0f, -0.05f, 0.02f, 0.04f, 0f, -0.03f, 0f, 0.06f)
                if (!NativePixelVectBridge.tryApplyColorGrading(
                        pixels = buf,
                        count = count,
                        useCurves = true,
                        masterLut = identityLut,
                        redLut = identityLut,
                        greenLut = identityLut,
                        blueLut = identityLut,
                        useBalance = true,
                        balance9 = bal
                    )
                ) {
                    for (i in 0 until count) {
                        val px = buf[i]
                        val r = identityLut[(px ushr 16) and 0xFF]
                        val g = identityLut[(px ushr 8) and 0xFF]
                        val b = identityLut[px and 0xFF]
                        buf[i] = (px and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
                    }
                }
            } finally {
                StudioMemoryPool.recycleIntArray(buf)
            }
        }
        results.add(BenchmarkKernelResult("Color Grading LUT (128×128)", gradingMs, "Fused Curves"))

        // 5. Structural-Sharing Delta Undo (40 layers × 25 edits)
        var undoSavingsPct = 0
        val undoMs = measureMs {
            val mgr = UndoRedoManager()
            var doc = List(40) { i ->
                DesignLayer(id = "u_$i", name = "L$i", type = LayerType.RECTANGLE, x = i * 10f, y = 10f)
            }
            repeat(25) { step ->
                mgr.pushState(doc, "Move #$step")
                doc = doc.mapIndexed { idx, l -> if (idx == step % 40) l.copy(x = l.x + 5f) else l }
            }
            undoSavingsPct = mgr.getMemoryStats().savingsPercent
        }
        results.add(BenchmarkKernelResult("Delta Undo (40L × 25 steps)", undoMs, "-$undoSavingsPct% RAM"))

        val totalMs = ((System.nanoTime() - suiteStartNs) / 1_000_000f).coerceAtLeast(0.1f)
        val poolStats = StudioMemoryPool.getStats()
        val reqs = poolStats.totalHits + poolStats.totalMisses
        val hitPct = if (reqs > 0) ((poolStats.totalHits * 100f) / reqs).roundToInt() else 100

        return StudioBenchmarkReport(
            backendLabel = NativePixelVectBridge.activeBackendLabel,
            totalMs = totalMs,
            kernels = results,
            poolHitRatePct = hitPct,
            deltaUndoSavingsPct = undoSavingsPct
        )
    }

    private inline fun measureMs(block: () -> Unit): Float {
        val t0 = System.nanoTime()
        block()
        return ((System.nanoTime() - t0) / 1_000_000f).coerceAtLeast(0.05f)
    }
}
