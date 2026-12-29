package com.example.ui.canvas

import com.example.data.model.DesignLayer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Illustrator-style Smart Guides & Live Pixel Spacing Callouts engine.
 * Computes live object-to-object edge/center alignment snaps (respecting rotated visual bounds),
 * user ruler guide snapping, AND active magnetic equal-spacing snapping with exact gap badges.
 */
data class SmartGuideLine(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val isEqualSpacing: Boolean = false
)

data class SpacingCallout(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val distancePx: Int,
    val isEqualGap: Boolean = false
)

data class SmartSnapResult(
    val snappedX: Float,
    val snappedY: Float,
    val guides: List<SmartGuideLine>,
    val spacingCallouts: List<SpacingCallout>
)

object SmartGuidesEngine {

    private data class VisualBox(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
        val centerX: Float get() = (left + right) * 0.5f
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    private fun computeVisualBox(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        rotationDeg: Float,
        scaleX: Float = 1f,
        scaleY: Float = 1f
    ): VisualBox {
        val cx = x + w * 0.5f
        val cy = y + h * 0.5f
        val hw = abs(w * scaleX) * 0.5f
        val hh = abs(h * scaleY) * 0.5f
        val rotMod = abs(rotationDeg % 180f)
        if (rotMod < 0.05f || abs(rotMod - 180f) < 0.05f) {
            return VisualBox(cx - hw, cy - hh, cx + hw, cy + hh)
        }
        val rad = rotationDeg * PI / 180.0
        val c = abs(cos(rad)).toFloat()
        val s = abs(sin(rad)).toFloat()
        val effHw = hw * c + hh * s
        val effHh = hw * s + hh * c
        return VisualBox(cx - effHw, cy - effHh, cx + effHw, cy + effHh)
    }

    fun computeSmartSnap(
        draggedLayerId: String,
        proposedX: Float,
        proposedY: Float,
        width: Float,
        height: Float,
        otherLayers: List<DesignLayer>,
        artboardWidth: Float,
        artboardHeight: Float,
        threshold: Float = 8f,
        horizontalGuides: List<Float> = emptyList(),
        verticalGuides: List<Float> = emptyList(),
        draggedRotation: Float = 0f,
        draggedScaleX: Float = 1f,
        draggedScaleY: Float = 1f
    ): SmartSnapResult {
        var bestDx = Float.MAX_VALUE
        var bestDy = Float.MAX_VALUE
        var snapX = proposedX
        var snapY = proposedY

        val dBox = computeVisualBox(proposedX, proposedY, width, height, draggedRotation, draggedScaleX, draggedScaleY)
        val dLeft = dBox.left
        val dCenterX = dBox.centerX
        val dRight = dBox.right
        val dTop = dBox.top
        val dCenterY = dBox.centerY
        val dBottom = dBox.bottom

        val candidatesX = mutableListOf<Triple<Float, Float, Float>>() // (targetX, minY, maxY)
        val candidatesY = mutableListOf<Triple<Float, Float, Float>>() // (targetY, minX, maxX)

        // Artboard edges & center
        candidatesX.add(Triple(0f, 0f, artboardHeight))
        candidatesX.add(Triple(artboardWidth * 0.5f, 0f, artboardHeight))
        candidatesX.add(Triple(artboardWidth, 0f, artboardHeight))
        candidatesY.add(Triple(0f, 0f, artboardWidth))
        candidatesY.add(Triple(artboardHeight * 0.5f, 0f, artboardWidth))
        candidatesY.add(Triple(artboardHeight, 0f, artboardWidth))

        // User ruler guides
        for (gx in verticalGuides) {
            candidatesX.add(Triple(gx, 0f, artboardHeight))
        }
        for (gy in horizontalGuides) {
            candidatesY.add(Triple(gy, 0f, artboardWidth))
        }

        val visibleBoxes = otherLayers
            .filter { it.id != draggedLayerId && it.visible && !it.isGroup }
            .map { o -> computeVisualBox(o.x, o.y, o.width, o.height, o.rotation, o.scaleX, o.scaleY) }

        for (b in visibleBoxes) {
            candidatesX.add(Triple(b.left, b.top, b.bottom))
            candidatesX.add(Triple(b.centerX, b.top, b.bottom))
            candidatesX.add(Triple(b.right, b.top, b.bottom))
            candidatesY.add(Triple(b.top, b.left, b.right))
            candidatesY.add(Triple(b.centerY, b.left, b.right))
            candidatesY.add(Triple(b.bottom, b.left, b.right))
        }

        // Evaluate X alignment snap (left, center, right)
        val dXs = floatArrayOf(dLeft, dCenterX, dRight)
        for ((tx, _, _) in candidatesX) {
            for (dxAnchor in dXs) {
                val diff = tx - dxAnchor
                if (abs(diff) <= threshold && abs(diff) < abs(bestDx)) {
                    bestDx = diff
                }
            }
        }

        // Active magnetic horizontal equal-spacing snap
        val hBand = visibleBoxes.filter { it.top < dBottom && it.bottom > dTop }
        val leftCandidates = hBand.filter { it.right <= dLeft + threshold }.sortedBy { it.right }
        val rightCandidates = hBand.filter { it.left >= dRight - threshold }.sortedBy { it.left }
        val nearLeft = leftCandidates.lastOrNull()
        val nearRight = rightCandidates.firstOrNull()
        if (nearLeft != null && nearRight != null && (nearRight.left - nearLeft.right) > dBox.width + 4f) {
            // Equal gap centered between left and right neighbors
            val targetLeft = (nearLeft.right + nearRight.left - dBox.width) * 0.5f
            val diff = targetLeft - dLeft
            if (abs(diff) <= threshold && abs(diff) < abs(bestDx)) {
                bestDx = diff
            }
        }
        if (leftCandidates.size >= 2) {
            val prevL = leftCandidates[leftCandidates.lastIndex - 1]
            val curL = leftCandidates.last()
            val prevGap = curL.left - prevL.right
            if (prevGap in 2f..600f) {
                val diff = (curL.right + prevGap) - dLeft
                if (abs(diff) <= threshold && abs(diff) < abs(bestDx)) {
                    bestDx = diff
                }
            }
        }
        if (rightCandidates.size >= 2) {
            val curR = rightCandidates[0]
            val nextR = rightCandidates[1]
            val nextGap = nextR.left - curR.right
            if (nextGap in 2f..600f) {
                val diff = (curR.left - nextGap - dBox.width) - dLeft
                if (abs(diff) <= threshold && abs(diff) < abs(bestDx)) {
                    bestDx = diff
                }
            }
        }

        if (abs(bestDx) <= threshold) snapX = proposedX + bestDx

        // Evaluate Y alignment snap (top, middle, bottom)
        val dYs = floatArrayOf(dTop, dCenterY, dBottom)
        for ((ty, _, _) in candidatesY) {
            for (dyAnchor in dYs) {
                val diff = ty - dyAnchor
                if (abs(diff) <= threshold && abs(diff) < abs(bestDy)) {
                    bestDy = diff
                }
            }
        }

        // Active magnetic vertical equal-spacing snap
        val vBand = visibleBoxes.filter { it.left < dRight && it.right > dLeft }
        val topCandidates = vBand.filter { it.bottom <= dTop + threshold }.sortedBy { it.bottom }
        val botCandidates = vBand.filter { it.top >= dBottom - threshold }.sortedBy { it.top }
        val nearTop = topCandidates.lastOrNull()
        val nearBot = botCandidates.firstOrNull()
        if (nearTop != null && nearBot != null && (nearBot.top - nearTop.bottom) > dBox.height + 4f) {
            val targetTop = (nearTop.bottom + nearBot.top - dBox.height) * 0.5f
            val diff = targetTop - dTop
            if (abs(diff) <= threshold && abs(diff) < abs(bestDy)) {
                bestDy = diff
            }
        }
        if (topCandidates.size >= 2) {
            val prevT = topCandidates[topCandidates.lastIndex - 1]
            val curT = topCandidates.last()
            val prevGap = curT.top - prevT.bottom
            if (prevGap in 2f..600f) {
                val diff = (curT.bottom + prevGap) - dTop
                if (abs(diff) <= threshold && abs(diff) < abs(bestDy)) {
                    bestDy = diff
                }
            }
        }
        if (botCandidates.size >= 2) {
            val curB = botCandidates[0]
            val nextB = botCandidates[1]
            val nextGap = nextB.top - curB.bottom
            if (nextGap in 2f..600f) {
                val diff = (curB.top - nextGap - dBox.height) - dTop
                if (abs(diff) <= threshold && abs(diff) < abs(bestDy)) {
                    bestDy = diff
                }
            }
        }

        if (abs(bestDy) <= threshold) snapY = proposedY + bestDy

        // Collect all aligned guide lines at the snapped visual position
        val guides = mutableListOf<SmartGuideLine>()
        val sBox = computeVisualBox(snapX, snapY, width, height, draggedRotation, draggedScaleX, draggedScaleY)
        val sLeft = sBox.left
        val sCx = sBox.centerX
        val sRight = sBox.right
        val sTop = sBox.top
        val sCy = sBox.centerY
        val sBot = sBox.bottom

        val seenV = mutableSetOf<Int>()
        for ((tx, minY, maxY) in candidatesX) {
            if (abs(tx - sLeft) < 0.75f || abs(tx - sCx) < 0.75f || abs(tx - sRight) < 0.75f) {
                val key = tx.roundToInt()
                if (seenV.add(key)) {
                    guides.add(SmartGuideLine(tx, min(minY, sTop) - 12f, tx, max(maxY, sBot) + 12f))
                }
            }
        }
        val seenH = mutableSetOf<Int>()
        for ((ty, minX, maxX) in candidatesY) {
            if (abs(ty - sTop) < 0.75f || abs(ty - sCy) < 0.75f || abs(ty - sBot) < 0.75f) {
                val key = ty.roundToInt()
                if (seenH.add(key)) {
                    guides.add(SmartGuideLine(min(minX, sLeft) - 12f, ty, max(maxX, sRight) + 12f, ty))
                }
            }
        }

        // Compute nearest horizontal & vertical object-to-object pixel spacing callouts using visual bounds
        val callouts = mutableListOf<SpacingCallout>()
        val sHBand = visibleBoxes.filter { it.top < sBot && it.bottom > sTop }
        val leftList = sHBand.filter { it.right <= sLeft + 1f }.sortedBy { it.right }
        val rightList = sHBand.filter { it.left >= sRight - 1f }.sortedBy { it.left }
        val leftNeighbor = leftList.lastOrNull()
        val rightNeighbor = rightList.firstOrNull()

        val leftGap = leftNeighbor?.let { (sLeft - it.right).roundToInt().coerceAtLeast(0) }
        val rightGap = rightNeighbor?.let { (it.left - sRight).roundToInt().coerceAtLeast(0) }
        val prevLeftPairGap = if (leftList.size >= 2) {
            (leftList.last().left - leftList[leftList.lastIndex - 1].right).roundToInt().coerceAtLeast(0)
        } else null
        val nextRightPairGap = if (rightList.size >= 2) {
            (rightList[1].left - rightList[0].right).roundToInt().coerceAtLeast(0)
        } else null

        val equalBetweenH = leftGap != null && rightGap != null && abs(leftGap - rightGap) <= 2
        val equalLeftChain = leftGap != null && prevLeftPairGap != null && leftGap in 2..600 && abs(leftGap - prevLeftPairGap) <= 2
        val equalRightChain = rightGap != null && nextRightPairGap != null && rightGap in 2..600 && abs(rightGap - nextRightPairGap) <= 2

        if (leftNeighbor != null && leftGap != null && leftGap in 2..600) {
            val midY = (max(sTop, leftNeighbor.top) + min(sBot, leftNeighbor.bottom)) * 0.5f
            callouts.add(SpacingCallout(leftNeighbor.right, midY, sLeft, midY, leftGap, equalBetweenH || equalLeftChain))
            if (equalLeftChain) {
                val prevL = leftList[leftList.lastIndex - 1]
                val pMidY = (max(prevL.top, leftNeighbor.top) + min(prevL.bottom, leftNeighbor.bottom)) * 0.5f
                callouts.add(SpacingCallout(prevL.right, pMidY, leftNeighbor.left, pMidY, prevLeftPairGap!!, true))
            }
        }
        if (rightNeighbor != null && rightGap != null && rightGap in 2..600) {
            val midY = (max(sTop, rightNeighbor.top) + min(sBot, rightNeighbor.bottom)) * 0.5f
            callouts.add(SpacingCallout(sRight, midY, rightNeighbor.left, midY, rightGap, equalBetweenH || equalRightChain))
            if (equalRightChain) {
                val nextR = rightList[1]
                val nMidY = (max(rightNeighbor.top, nextR.top) + min(rightNeighbor.bottom, nextR.bottom)) * 0.5f
                callouts.add(SpacingCallout(rightNeighbor.right, nMidY, nextR.left, nMidY, nextRightPairGap!!, true))
            }
        }

        // Nearest top & bottom neighbors overlapping horizontally
        val sVBand = visibleBoxes.filter { it.left < sRight && it.right > sLeft }
        val topList = sVBand.filter { it.bottom <= sTop + 1f }.sortedBy { it.bottom }
        val botList = sVBand.filter { it.top >= sBot - 1f }.sortedBy { it.top }
        val topNeighbor = topList.lastOrNull()
        val bottomNeighbor = botList.firstOrNull()

        val topGap = topNeighbor?.let { (sTop - it.bottom).roundToInt().coerceAtLeast(0) }
        val bottomGap = bottomNeighbor?.let { (it.top - sBot).roundToInt().coerceAtLeast(0) }
        val prevTopPairGap = if (topList.size >= 2) {
            (topList.last().top - topList[topList.lastIndex - 1].bottom).roundToInt().coerceAtLeast(0)
        } else null
        val nextBotPairGap = if (botList.size >= 2) {
            (botList[1].top - botList[0].bottom).roundToInt().coerceAtLeast(0)
        } else null

        val equalBetweenV = topGap != null && bottomGap != null && abs(topGap - bottomGap) <= 2
        val equalTopChain = topGap != null && prevTopPairGap != null && topGap in 2..600 && abs(topGap - prevTopPairGap) <= 2
        val equalBotChain = bottomGap != null && nextBotPairGap != null && bottomGap in 2..600 && abs(bottomGap - nextBotPairGap) <= 2

        if (topNeighbor != null && topGap != null && topGap in 2..600) {
            val midX = (max(sLeft, topNeighbor.left) + min(sRight, topNeighbor.right)) * 0.5f
            callouts.add(SpacingCallout(midX, topNeighbor.bottom, midX, sTop, topGap, equalBetweenV || equalTopChain))
            if (equalTopChain) {
                val prevT = topList[topList.lastIndex - 1]
                val pMidX = (max(prevT.left, topNeighbor.left) + min(prevT.right, topNeighbor.right)) * 0.5f
                callouts.add(SpacingCallout(pMidX, prevT.bottom, pMidX, topNeighbor.top, prevTopPairGap!!, true))
            }
        }
        if (bottomNeighbor != null && bottomGap != null && bottomGap in 2..600) {
            val midX = (max(sLeft, bottomNeighbor.left) + min(sRight, bottomNeighbor.right)) * 0.5f
            callouts.add(SpacingCallout(midX, sBot, midX, bottomNeighbor.top, bottomGap, equalBetweenV || equalBotChain))
            if (equalBotChain) {
                val nextB = botList[1]
                val nMidX = (max(bottomNeighbor.left, nextB.left) + min(bottomNeighbor.right, nextB.right)) * 0.5f
                callouts.add(SpacingCallout(nMidX, bottomNeighbor.bottom, nMidX, nextB.top, nextBotPairGap!!, true))
            }
        }

        return SmartSnapResult(snapX, snapY, guides, callouts)
    }
}
