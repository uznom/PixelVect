package com.example.ui.canvas

import android.graphics.RectF
import com.example.data.model.DesignLayer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Stage 4 Allocation-Minimal 2D Spatial Quadtree Index for 120fps Canvas Hit-Testing & Frustum Culling.
 *
 * Indexes visible top-level layers by their rotated axis-aligned bounding boxes (AABB) so pointer
 * hit-testing and viewport culling run in `O(log N + K)` instead of scanning every layer on large
 * 60–200+ layer artboards. Preserves exact Z-order (highest `zIndex` wins on hit-test).
 */
class CanvasSpatialIndex(
    private val maxEntriesPerNode: Int = 8,
    private val maxDepth: Int = 6
) {
    private data class Entry(
        val layer: DesignLayer,
        val zIndex: Int,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        fun contains(x: Float, y: Float): Boolean = x >= left && x <= right && y >= top && y <= bottom
        fun intersects(l: Float, t: Float, r: Float, b: Float): Boolean =
            !(right < l || left > r || bottom < t || top > b)
    }

    private class QuadNode(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val depth: Int
    ) {
        val entries = ArrayList<Entry>()
        var children: Array<QuadNode>? = null

        fun intersects(l: Float, t: Float, r: Float, b: Float): Boolean =
            !(right < l || left > r || bottom < t || top > b)

        fun containsPoint(x: Float, y: Float): Boolean =
            x >= left && x <= right && y >= top && y <= bottom
    }

    private var root: QuadNode? = null
    private var indexedLayerCount: Int = 0
    private var lastSignature: Int = 0

    val size: Int get() = indexedLayerCount

    /**
     * Rebuilds the spatial quadtree only when layer geometry/visibility/order actually changes.
     */
    fun rebuildIfChanged(layers: List<DesignLayer>) {
        var sig = layers.size * 31
        for (i in layers.indices) {
            val l = layers[i]
            sig = sig * 31 + l.id.hashCode()
            sig = sig * 31 + l.x.toBits()
            sig = sig * 31 + l.y.toBits()
            sig = sig * 31 + l.width.toBits()
            sig = sig * 31 + l.height.toBits()
            sig = sig * 31 + l.rotation.toBits()
            sig = sig * 31 + l.scaleX.toBits()
            sig = sig * 31 + l.scaleY.toBits()
            sig = sig * 31 + (if (l.visible) 1 else 0) + (if (l.locked) 2 else 0) + (if (l.groupId == null) 4 else 0)
        }
        if (sig == lastSignature && root != null) return
        lastSignature = sig
        rebuild(layers)
    }

    fun rebuild(layers: List<DesignLayer>) {
        val entries = ArrayList<Entry>(layers.size)
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        for (i in layers.indices) {
            val layer = layers[i]
            if (layer.groupId != null || !layer.visible) continue
            val (l, t, r, b) = computeLayerAabb(layer)
            entries.add(Entry(layer, i, l, t, r, b))
            if (l < minX) minX = l
            if (t < minY) minY = t
            if (r > maxX) maxX = r
            if (b > maxY) maxY = b
        }

        indexedLayerCount = entries.size
        if (entries.isEmpty()) {
            root = null
            return
        }

        val pad = 32f
        val rootNode = QuadNode(minX - pad, minY - pad, maxX + pad, maxY + pad, 0)
        for (e in entries) {
            insert(rootNode, e)
        }
        root = rootNode
    }

    /**
     * Returns the topmost (highest Z-order) unlocked, visible top-level layer whose exact
     * local-space bounding box contains `(canvasX, canvasY)`.
     */
    fun hitTestTopmost(canvasX: Float, canvasY: Float): DesignLayer? {
        val r = root ?: return null
        if (!r.containsPoint(canvasX, canvasY)) return null
        var best: Entry? = null
        queryPoint(r, canvasX, canvasY) { entry ->
            if (!entry.layer.locked && (best == null || entry.zIndex > best!!.zIndex)) {
                if (pointInLayerExact(entry.layer, canvasX, canvasY)) {
                    best = entry
                }
            }
        }
        return best?.layer
    }

    /**
     * Returns all visible top-level layers intersecting [viewportRect] in ascending Z-order.
     */
    fun queryVisibleInRect(viewportRect: RectF): List<DesignLayer> {
        val r = root ?: return emptyList()
        if (!r.intersects(viewportRect.left, viewportRect.top, viewportRect.right, viewportRect.bottom)) {
            return emptyList()
        }
        val hits = ArrayList<Entry>()
        queryRect(r, viewportRect.left, viewportRect.top, viewportRect.right, viewportRect.bottom, hits)
        if (hits.size > 1) {
            hits.sortBy { it.zIndex }
        }
        val out = ArrayList<DesignLayer>(hits.size)
        for (h in hits) out.add(h.layer)
        return out
    }

    private fun insert(node: QuadNode, entry: Entry) {
        val kids = node.children
        if (kids != null) {
            val childIdx = findSingleChildIndex(node, entry)
            if (childIdx >= 0) {
                insert(kids[childIdx], entry)
            } else {
                node.entries.add(entry)
            }
            return
        }

        node.entries.add(entry)
        if (node.entries.size > maxEntriesPerNode && node.depth < maxDepth) {
            subdivide(node)
        }
    }

    private fun subdivide(node: QuadNode) {
        val midX = (node.left + node.right) * 0.5f
        val midY = (node.top + node.bottom) * 0.5f
        val nextDepth = node.depth + 1
        val kids = arrayOf(
            QuadNode(node.left, node.top, midX, midY, nextDepth),
            QuadNode(midX, node.top, node.right, midY, nextDepth),
            QuadNode(node.left, midY, midX, node.bottom, nextDepth),
            QuadNode(midX, midY, node.right, node.bottom, nextDepth)
        )
        node.children = kids

        val stay = ArrayList<Entry>(node.entries.size)
        for (e in node.entries) {
            val idx = findSingleChildIndex(node, e)
            if (idx >= 0) {
                insert(kids[idx], e)
            } else {
                stay.add(e)
            }
        }
        node.entries.clear()
        node.entries.addAll(stay)
    }

    private fun findSingleChildIndex(node: QuadNode, e: Entry): Int {
        val midX = (node.left + node.right) * 0.5f
        val midY = (node.top + node.bottom) * 0.5f
        val inLeft = e.right <= midX
        val inRight = e.left >= midX
        val inTop = e.bottom <= midY
        val inBottom = e.top >= midY
        return when {
            inTop && inLeft -> 0
            inTop && inRight -> 1
            inBottom && inLeft -> 2
            inBottom && inRight -> 3
            else -> -1
        }
    }

    private fun queryPoint(node: QuadNode, x: Float, y: Float, visitor: (Entry) -> Unit) {
        if (!node.containsPoint(x, y)) return
        for (i in node.entries.indices) {
            val e = node.entries[i]
            if (e.contains(x, y)) visitor(e)
        }
        val kids = node.children ?: return
        for (k in kids) {
            if (k.containsPoint(x, y)) {
                queryPoint(k, x, y, visitor)
            }
        }
    }

    private fun queryRect(
        node: QuadNode,
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        out: MutableList<Entry>
    ) {
        if (!node.intersects(l, t, r, b)) return
        for (i in node.entries.indices) {
            val e = node.entries[i]
            if (e.intersects(l, t, r, b)) out.add(e)
        }
        val kids = node.children ?: return
        for (k in kids) {
            if (k.intersects(l, t, r, b)) {
                queryRect(k, l, t, r, b, out)
            }
        }
    }

    companion object {
        private data class Bounds4(val l: Float, val t: Float, val r: Float, val b: Float)

        private fun computeLayerAabb(layer: DesignLayer): Bounds4 {
            val w = layer.width.coerceAtLeast(1f)
            val h = layer.height.coerceAtLeast(1f)
            if (abs(layer.rotation) < 0.05f && abs(layer.scaleX - 1f) < 1e-3f && abs(layer.scaleY - 1f) < 1e-3f) {
                val pad = (layer.strokeWidth * 0.5f).coerceAtLeast(0f)
                return Bounds4(layer.x - pad, layer.y - pad, layer.x + w + pad, layer.y + h + pad)
            }
            val pivX = layer.x + w * layer.pivotX
            val pivY = layer.y + h * layer.pivotY
            val rad = Math.toRadians(layer.rotation.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val sx = layer.scaleX
            val sy = layer.scaleY

            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY

            val lx0 = -w * layer.pivotX
            val ly0 = -h * layer.pivotY
            val lx1 = lx0 + w
            val ly1 = ly0 + h

            val cornersX = floatArrayOf(lx0, lx1, lx1, lx0)
            val cornersY = floatArrayOf(ly0, ly0, ly1, ly1)
            for (i in 0..3) {
                val cx = cornersX[i] * sx
                val cy = cornersY[i] * sy
                val rx = pivX + cx * cosA - cy * sinA
                val ry = pivY + cx * sinA + cy * cosA
                minX = min(minX, rx)
                minY = min(minY, ry)
                maxX = max(maxX, rx)
                maxY = max(maxY, ry)
            }
            val pad = (layer.strokeWidth * 0.5f).coerceAtLeast(0f)
            return Bounds4(minX - pad, minY - pad, maxX + pad, maxY + pad)
        }

        private fun pointInLayerExact(layer: DesignLayer, canvasX: Float, canvasY: Float): Boolean {
            val w = layer.width.coerceAtLeast(1f)
            val h = layer.height.coerceAtLeast(1f)
            if (abs(layer.rotation) < 0.05f && abs(layer.scaleX - 1f) < 1e-3f && abs(layer.scaleY - 1f) < 1e-3f) {
                return canvasX in layer.x..(layer.x + w) && canvasY in layer.y..(layer.y + h)
            }
            // Transform canvas point into layer local space
            val pivX = layer.x + w * layer.pivotX
            val pivY = layer.y + h * layer.pivotY
            val dx = canvasX - pivX
            val dy = canvasY - pivY
            val rad = Math.toRadians((-layer.rotation).toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val sx = if (abs(layer.scaleX) > 1e-3f) layer.scaleX else 1f
            val sy = if (abs(layer.scaleY) > 1e-3f) layer.scaleY else 1f
            val localX = (dx * cosA - dy * sinA) / sx + w * layer.pivotX
            val localY = (dx * sinA + dy * cosA) / sy + h * layer.pivotY
            return localX in 0f..w && localY in 0f..h
        }
    }
}
