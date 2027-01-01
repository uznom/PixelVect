package com.example.ui.canvas

import android.view.MotionEvent
import kotlin.math.PI
import kotlin.math.abs

/**
 * Normalized hardware pointer/stylus sample extracted from Android `MotionEvent` (including
 * batched historical samples for 120–240Hz styluses like Samsung S-Pen & USI 2.0 pens).
 */
data class StylusPointerSample(
    val screenX: Float,
    val screenY: Float,
    val pressure: Float,
    val tiltRad: Float,
    val orientationRad: Float,
    val isStylus: Boolean,
    val timestampMs: Long
)

/**
 * Adaptive 1-Euro Low-Pass Filter (Casiez, Roussel & Vogel) for jitter-free slow linework
 * and zero-lag fast sketching.
 *
 * - At low velocity: cutoff approaches `minCutoff` Hz -> ultra-smooth precision curves.
 * - At high velocity: cutoff rises proportionally to `beta * |dx/dt|` -> instant tracking.
 */
class OneEuroFilter2D(
    private val minCutoff: Float = 1.6f,
    private val beta: Float = 0.018f,
    private val dCutoff: Float = 1.0f
) {
    private var lastTimeMs: Long = -1L
    private var xPrev: Float = 0f
    private var yPrev: Float = 0f
    private var dxPrev: Float = 0f
    private var dyPrev: Float = 0f

    fun reset() {
        lastTimeMs = -1L
        xPrev = 0f
        yPrev = 0f
        dxPrev = 0f
        dyPrev = 0f
    }

    fun filter(x: Float, y: Float, timestampMs: Long, smoothingStrength: Float = 0.5f): Pair<Float, Float> {
        val s = smoothingStrength.coerceIn(0f, 1f)
        if (s <= 0.01f) {
            xPrev = x; yPrev = y; lastTimeMs = timestampMs
            return x to y
        }
        if (lastTimeMs < 0L) {
            xPrev = x
            yPrev = y
            dxPrev = 0f
            dyPrev = 0f
            lastTimeMs = timestampMs
            return x to y
        }

        val dtSec = ((timestampMs - lastTimeMs).coerceAtLeast(1L) / 1000f).coerceIn(0.001f, 0.25f)
        lastTimeMs = timestampMs

        val dx = (x - xPrev) / dtSec
        val dy = (y - yPrev) / dtSec

        val alphaD = alpha(dCutoff, dtSec)
        val edx = dxPrev + alphaD * (dx - dxPrev)
        val edy = dyPrev + alphaD * (dy - dyPrev)
        dxPrev = edx
        dyPrev = edy

        // Scale minCutoff inversely with user smoothing strength so higher smoothing = ultra-smooth slow strokes
        val effMinCutoff = (minCutoff * (1.8f - 1.62f * s)).coerceAtLeast(0.18f)
        val effBeta = beta * (1.3f - 0.85f * s)

        val cutoffX = effMinCutoff + effBeta * abs(edx)
        val cutoffY = effMinCutoff + effBeta * abs(edy)
        val alphaX = alpha(cutoffX, dtSec)
        val alphaY = alpha(cutoffY, dtSec)

        val fx = xPrev + alphaX * (x - xPrev)
        val fy = yPrev + alphaY * (y - yPrev)
        xPrev = fx
        yPrev = fy
        return fx to fy
    }

    private fun alpha(cutoffHz: Float, dtSec: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoffHz.coerceAtLeast(0.05f))
        return 1f / (1f + tau / dtSec)
    }
}

/**
 * Extracts all historical + current samples from a `MotionEvent` for high-rate 120–240Hz stylus
 * and touch input without losing intermediate curve curvature between display frames.
 */
object StylusInputPipeline {

    fun extractBatchedSamples(event: MotionEvent, pointerIndex: Int = 0): List<StylusPointerSample> {
        if (pointerIndex !in 0 until event.pointerCount) return emptyList()
        val isStylus = event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS ||
            event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_ERASER
        val histCount = event.historySize
        val out = ArrayList<StylusPointerSample>(histCount + 1)

        for (h in 0 until histCount) {
            val rawP = event.getHistoricalPressure(pointerIndex, h)
            val normP = normalizePressure(rawP, isStylus)
            val tilt = runCatching {
                event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, pointerIndex, h)
            }.getOrDefault(0f)
            val orient = runCatching {
                event.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex, h)
            }.getOrDefault(0f)
            out.add(
                StylusPointerSample(
                    screenX = event.getHistoricalX(pointerIndex, h),
                    screenY = event.getHistoricalY(pointerIndex, h),
                    pressure = normP,
                    tiltRad = tilt.coerceIn(0f, (PI * 0.5).toFloat()),
                    orientationRad = orient,
                    isStylus = isStylus,
                    timestampMs = event.getHistoricalEventTime(h)
                )
            )
        }

        val rawP = event.getPressure(pointerIndex)
        val tilt = runCatching { event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex) }.getOrDefault(0f)
        val orient = runCatching { event.getAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex) }.getOrDefault(0f)
        out.add(
            StylusPointerSample(
                screenX = event.getX(pointerIndex),
                screenY = event.getY(pointerIndex),
                pressure = normalizePressure(rawP, isStylus),
                tiltRad = tilt.coerceIn(0f, (PI * 0.5).toFloat()),
                orientationRad = orient,
                isStylus = isStylus,
                timestampMs = event.eventTime
            )
        )
        return out
    }

    /**
     * Normalizes raw hardware pressure into a responsive `[0.15f..1.5f]` brush curve.
     */
    fun normalizePressure(rawPressure: Float, isStylus: Boolean): Float {
        if (!isStylus) return rawPressure.coerceIn(0.45f, 1.15f)
        return rawPressure.coerceIn(0.08f, 1.5f)
    }

    /**
     * Classifies frame time against 120Hz (8.33ms) and 60Hz (16.67ms) display budgets.
     */
    fun classifyFrameBudget(frameMs: Float): String = when {
        frameMs <= 8.4f -> "120Hz OK"
        frameMs <= 16.7f -> "60Hz OK"
        else -> "HEAVY"
    }
}
