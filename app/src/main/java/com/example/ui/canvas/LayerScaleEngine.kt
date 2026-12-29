package com.example.ui.canvas

import com.example.data.model.DesignLayer
import com.example.data.model.EraserStroke
import com.example.data.model.LayerType
import com.example.data.model.PathShapeNode
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Universal 4-corner proportional zoom and edge-resize engine for all PixelVect layer types.
 *
 * Ensures that dragging any of the 4 corner handles (0=TL, 2=TR, 4=BR, 6=BL):
 * 1. Performs true uniform proportional scaling for EVERY layer type (PATH, GROUP, TEXT, IMAGE, shapes).
 * 2. Rotates drag deltas into the layer's local frame and pins the opposite corner in rotated artboard space.
 * 3. Deep-scales internal vector geometry (`pathNodes`, `bezierMaskNodes`, `eraserPaths`, `cornerRadius`,
 *    `strokeWidth`, perspective quad offsets, and `textSize`).
 * 4. Recursively scales all descendants of `GROUP` / compound boolean layers so group contents zoom seamlessly.
 */
object LayerScaleEngine {

    private const val MIN_ROOT_DIM = 20f
    private const val MIN_CHILD_DIM = 4f
    private const val MAX_SCALE_FACTOR = 25f

    data class LayerScaleSnapshot(
        val rootLayer: DesignLayer,
        val descendants: List<DesignLayer>,
        val handleIndex: Int,
        val anchorU: Float,
        val anchorV: Float,
        val anchorArtboardX: Float,
        val anchorArtboardY: Float
    )

    fun isCornerHandle(handleIndex: Int): Boolean {
        return handleIndex == 0 || handleIndex == 2 || handleIndex == 4 || handleIndex == 6
    }

    /**
     * Captures the immutable pre-drag state of the target layer and all its nested descendants,
     * along with the exact rotated artboard-space position of the opposite anchor point.
     */
    fun captureSnapshot(
        rootLayer: DesignLayer,
        allLayers: List<DesignLayer>,
        handleIndex: Int
    ): LayerScaleSnapshot {
        val descendants = collectDescendants(rootLayer.id, allLayers)
        val (anchorU, anchorV) = oppositeNormalizedAnchor(handleIndex)
        val (anchorX, anchorY) = normalizedPointToArtboard(rootLayer, anchorU, anchorV)
        return LayerScaleSnapshot(
            rootLayer = rootLayer,
            descendants = descendants,
            handleIndex = handleIndex,
            anchorU = anchorU,
            anchorV = anchorV,
            anchorArtboardX = anchorX,
            anchorArtboardY = anchorY
        )
    }

    /**
     * Computes updated copies of the root layer and all its descendants from the original
     * drag snapshot and the cumulative canvas-space drag delta `(dxCanvas, dyCanvas)`.
     */
    fun computeScaledLayers(
        snapshot: LayerScaleSnapshot,
        dxCanvas: Float,
        dyCanvas: Float
    ): List<DesignLayer> {
        val root = snapshot.rootLayer
        val startW = root.width.coerceAtLeast(1f)
        val startH = root.height.coerceAtLeast(1f)

        // Transform artboard drag delta into the layer's unrotated local frame
        val invRad = Math.toRadians(-root.rotation.toDouble())
        val cosInv = cos(invRad)
        val sinInv = sin(invRad)
        val dxLocal = (dxCanvas * cosInv - dyCanvas * sinInv).toFloat()
        val dyLocal = (dxCanvas * sinInv + dyCanvas * cosInv).toFloat()

        val minScaleX = MIN_ROOT_DIM / startW
        val minScaleY = MIN_ROOT_DIM / startH

        val sx: Float
        val sy: Float

        if (isCornerHandle(snapshot.handleIndex)) {
            val xSign = if (snapshot.handleIndex == 2 || snapshot.handleIndex == 4) 1f else -1f
            val ySign = if (snapshot.handleIndex == 4 || snapshot.handleIndex == 6) 1f else -1f

            val targetW = startW + xSign * dxLocal
            val targetH = startH + ySign * dyLocal

            if (root.aspectLocked) {
                // Locked aspect ratio: project dragged corner onto the original diagonal
                // for silky-smooth, jitter-free proportional scaling.
                val diagSq = (startW * startW + startH * startH).coerceAtLeast(1f)
                val projectedK = (targetW * startW + targetH * startH) / diagSq
                val minUniformScale = max(minScaleX, minScaleY)
                val k = projectedK.coerceIn(minUniformScale, MAX_SCALE_FACTOR)
                sx = k
                sy = k
            } else {
                // Unlocked aspect ratio: allow independent width & height stretching on corner drags.
                sx = (targetW / startW).coerceIn(minScaleX, MAX_SCALE_FACTOR)
                sy = (targetH / startH).coerceIn(minScaleY, MAX_SCALE_FACTOR)
            }
        } else {
            // Mid-edge handles (1=T, 3=R, 5=B, 7=L)
            when (snapshot.handleIndex) {
                3 -> { // Right edge
                    val k = ((startW + dxLocal) / startW).coerceIn(minScaleX, MAX_SCALE_FACTOR)
                    if (root.aspectLocked) {
                        val uniform = k.coerceAtLeast(max(minScaleX, minScaleY))
                        sx = uniform; sy = uniform
                    } else {
                        sx = k; sy = 1f
                    }
                }
                7 -> { // Left edge
                    val k = ((startW - dxLocal) / startW).coerceIn(minScaleX, MAX_SCALE_FACTOR)
                    if (root.aspectLocked) {
                        val uniform = k.coerceAtLeast(max(minScaleX, minScaleY))
                        sx = uniform; sy = uniform
                    } else {
                        sx = k; sy = 1f
                    }
                }
                5 -> { // Bottom edge
                    val k = ((startH + dyLocal) / startH).coerceIn(minScaleY, MAX_SCALE_FACTOR)
                    if (root.aspectLocked) {
                        val uniform = k.coerceAtLeast(max(minScaleX, minScaleY))
                        sx = uniform; sy = uniform
                    } else {
                        sx = 1f; sy = k
                    }
                }
                1 -> { // Top edge
                    val k = ((startH - dyLocal) / startH).coerceIn(minScaleY, MAX_SCALE_FACTOR)
                    if (root.aspectLocked) {
                        val uniform = k.coerceAtLeast(max(minScaleX, minScaleY))
                        sx = uniform; sy = uniform
                    } else {
                        sx = 1f; sy = k
                    }
                }
                else -> {
                    sx = 1f; sy = 1f
                }
            }
        }

        val newW = (startW * sx).coerceAtLeast(MIN_ROOT_DIM)
        val newH = (startH * sy).coerceAtLeast(MIN_ROOT_DIM)
        val actualSx = newW / startW
        val actualSy = newH / startH

        // Solve for (newX, newY) so that the opposite anchor stays pinned in rotated artboard space
        val rad = Math.toRadians(root.rotation.toDouble())
        val cosR = cos(rad)
        val sinR = sin(rad)
        val anchorOffsetLocalX = (snapshot.anchorU - root.pivotX) * newW
        val anchorOffsetLocalY = (snapshot.anchorV - root.pivotY) * newH
        val rotatedAnchorOffsetX = (anchorOffsetLocalX * cosR - anchorOffsetLocalY * sinR).toFloat()
        val rotatedAnchorOffsetY = (anchorOffsetLocalX * sinR + anchorOffsetLocalY * cosR).toFloat()

        val newPivotAbsX = snapshot.anchorArtboardX - rotatedAnchorOffsetX
        val newPivotAbsY = snapshot.anchorArtboardY - rotatedAnchorOffsetY
        val newX = newPivotAbsX - newW * root.pivotX
        val newY = newPivotAbsY - newH * root.pivotY

        val scaledRoot = scaleLayerGeometry(
            layer = root,
            newX = newX,
            newY = newY,
            newW = newW,
            newH = newH,
            sx = actualSx,
            sy = actualSy
        )

        if (snapshot.descendants.isEmpty()) {
            return listOf(scaledRoot)
        }

        val result = ArrayList<DesignLayer>(1 + snapshot.descendants.size)
        result.add(scaledRoot)

        // Direct and nested descendants store local coordinates relative to their parent group's origin,
        // so scaling each descendant's (x, y, width, height) and internal geometry by (actualSx, actualSy)
        // scales the entire hierarchy cleanly at any nesting depth.
        for (child in snapshot.descendants) {
            val childNewX = child.x * actualSx
            val childNewY = child.y * actualSy
            val childNewW = (child.width * actualSx).coerceAtLeast(MIN_CHILD_DIM)
            val childNewH = (child.height * actualSy).coerceAtLeast(MIN_CHILD_DIM)
            val childActualSx = childNewW / child.width.coerceAtLeast(1f)
            val childActualSy = childNewH / child.height.coerceAtLeast(1f)
            result.add(
                scaleLayerGeometry(
                    layer = child,
                    newX = childNewX,
                    newY = childNewY,
                    newW = childNewW,
                    newH = childNewH,
                    sx = childActualSx,
                    sy = childActualSy
                )
            )
        }

        return result
    }

    /**
     * Deep-scales a layer (and all nested descendants if it is a GROUP) to exact target dimensions.
     * Used by Inspector numeric Width/Height inputs and Relative Size sliders so vector path nodes,
     * masks, eraser strokes, text sizes, strokes, and group children scale uniformly everywhere.
     */
    fun resizeLayerToDimensions(
        rootLayer: DesignLayer,
        allLayers: List<DesignLayer>,
        targetWidth: Float,
        targetHeight: Float,
        anchorCenter: Boolean = false
    ): List<DesignLayer> {
        val startW = rootLayer.width.coerceAtLeast(1f)
        val startH = rootLayer.height.coerceAtLeast(1f)
        val newW = targetWidth.coerceAtLeast(8f)
        val newH = targetHeight.coerceAtLeast(8f)
        val sx = newW / startW
        val sy = newH / startH

        val newX = if (anchorCenter) {
            (rootLayer.x + startW * 0.5f) - newW * 0.5f
        } else {
            rootLayer.x
        }
        val newY = if (anchorCenter) {
            (rootLayer.y + startH * 0.5f) - newH * 0.5f
        } else {
            rootLayer.y
        }

        val scaledRoot = scaleLayerGeometry(
            layer = rootLayer,
            newX = newX,
            newY = newY,
            newW = newW,
            newH = newH,
            sx = sx,
            sy = sy
        )

        val descendants = collectDescendants(rootLayer.id, allLayers)
        if (descendants.isEmpty()) return listOf(scaledRoot)

        val result = ArrayList<DesignLayer>(1 + descendants.size)
        result.add(scaledRoot)
        for (child in descendants) {
            val childNewX = child.x * sx
            val childNewY = child.y * sy
            val childNewW = (child.width * sx).coerceAtLeast(MIN_CHILD_DIM)
            val childNewH = (child.height * sy).coerceAtLeast(MIN_CHILD_DIM)
            val childActualSx = childNewW / child.width.coerceAtLeast(1f)
            val childActualSy = childNewH / child.height.coerceAtLeast(1f)
            result.add(
                scaleLayerGeometry(
                    layer = child,
                    newX = childNewX,
                    newY = childNewY,
                    newW = childNewW,
                    newH = childNewH,
                    sx = childActualSx,
                    sy = childActualSy
                )
            )
        }
        return result
    }

    /**
     * Maps a normalized local point `(u, v)` in `[0, 1] x [0, 1]` on [layer] to rotated artboard coordinates,
     * matching `PixelVectCanvas.mapArtboardToScreenRotated` and `VectorDrawingEngine`.
     */
    fun normalizedPointToArtboard(layer: DesignLayer, u: Float, v: Float): Pair<Float, Float> {
        val pivotXAbs = layer.x + layer.width * layer.pivotX
        val pivotYAbs = layer.y + layer.height * layer.pivotY
        val localDx = (u - layer.pivotX) * layer.width
        val localDy = (v - layer.pivotY) * layer.height
        val rad = Math.toRadians(layer.rotation.toDouble())
        val cosR = cos(rad)
        val sinR = sin(rad)
        val rx = pivotXAbs + (localDx * cosR - localDy * sinR).toFloat()
        val ry = pivotYAbs + (localDx * sinR + localDy * cosR).toFloat()
        return Pair(rx, ry)
    }

    private fun oppositeNormalizedAnchor(handleIndex: Int): Pair<Float, Float> {
        return when (handleIndex) {
            0 -> 1f to 1f      // TL dragged -> BR pinned
            1 -> 0.5f to 1f    // T dragged  -> B-mid pinned
            2 -> 0f to 1f      // TR dragged -> BL pinned
            3 -> 0f to 0.5f    // R dragged  -> L-mid pinned
            4 -> 0f to 0f      // BR dragged -> TL pinned
            5 -> 0.5f to 0f    // B dragged  -> T-mid pinned
            6 -> 1f to 0f      // BL dragged -> TR pinned
            7 -> 1f to 0.5f    // L dragged  -> R-mid pinned
            else -> 0.5f to 0.5f
        }
    }

    private fun collectDescendants(rootId: String, allLayers: List<DesignLayer>): List<DesignLayer> {
        val byGroup = allLayers.groupBy { it.groupId }
        val collected = mutableListOf<DesignLayer>()
        val visited = HashSet<String>()
        visited.add(rootId)

        val queue = ArrayDeque<String>()
        queue.add(rootId)
        while (queue.isNotEmpty()) {
            val parentId = queue.removeFirst()
            val children = byGroup[parentId].orEmpty()
            for (child in children) {
                if (visited.add(child.id)) {
                    collected.add(child)
                    queue.add(child.id)
                }
            }
        }
        return collected
    }

    private fun scaleLayerGeometry(
        layer: DesignLayer,
        newX: Float,
        newY: Float,
        newW: Float,
        newH: Float,
        sx: Float,
        sy: Float
    ): DesignLayer {
        val uniformFactor = min(sx, sy).coerceAtLeast(0.01f)

        val scaledPathNodes = if (layer.pathNodes.isNotEmpty()) {
            layer.pathNodes.map { node -> scaleNode(node, sx, sy) }
        } else {
            layer.pathNodes
        }

        val scaledBezierMask = if (layer.bezierMaskNodes.isNotEmpty()) {
            layer.bezierMaskNodes.map { node -> scaleNode(node, sx, sy) }
        } else {
            layer.bezierMaskNodes
        }

        val scaledEraserPaths = if (layer.eraserPaths.isNotEmpty()) {
            layer.eraserPaths.map { stroke ->
                EraserStroke(
                    points = stroke.points.map { (px, py) -> Pair(px * sx, py * sy) },
                    width = (stroke.width * uniformFactor).coerceIn(1f, 300f),
                    hardness = stroke.hardness,
                    isRestore = stroke.isRestore
                )
            }
        } else {
            layer.eraserPaths
        }

        val scaledTextSize = if (layer.type == LayerType.TEXT) {
            (layer.textSize * uniformFactor).coerceIn(8f, 420f)
        } else {
            layer.textSize
        }

        val scaledCornerRadius = if (layer.cornerRadius > 0f) {
            (layer.cornerRadius * uniformFactor).coerceAtLeast(0f)
        } else {
            0f
        }

        val scaledStrokeWidth = if (layer.strokeWidth > 0f) {
            (layer.strokeWidth * uniformFactor).coerceIn(0.5f, 200f)
        } else {
            layer.strokeWidth
        }

        val scaledOuterStrokeWidth = if (layer.outerStrokeEnabled && layer.outerStrokeWidth > 0f) {
            (layer.outerStrokeWidth * uniformFactor).coerceIn(0.5f, 200f)
        } else {
            layer.outerStrokeWidth
        }

        val scaledDashLength = if (layer.strokeDashLength > 0f) {
            (layer.strokeDashLength * uniformFactor).coerceAtLeast(0.5f)
        } else {
            layer.strokeDashLength
        }

        val scaledDashGap = if (layer.strokeDashGap > 0f) {
            (layer.strokeDashGap * uniformFactor).coerceAtLeast(0.5f)
        } else {
            layer.strokeDashGap
        }

        val scaledIntertwineZones = if (layer.intertwineZones.isNotEmpty()) {
            layer.intertwineZones.map { zone ->
                val relCx = (zone.centerX - layer.x) * sx + newX
                val relCy = (zone.centerY - layer.y) * sy + newY
                val scaledLasso = zone.lassoPoints.map { (lx, ly) ->
                    ((lx - layer.x) * sx + newX) to ((ly - layer.y) * sy + newY)
                }
                zone.copy(
                    centerX = relCx,
                    centerY = relCy,
                    radius = (zone.radius * uniformFactor).coerceIn(10f, 360f),
                    lassoPoints = scaledLasso
                )
            }
        } else {
            layer.intertwineZones
        }

        return layer.copy(
            x = newX,
            y = newY,
            width = newW,
            height = newH,
            pathNodes = scaledPathNodes,
            bezierMaskNodes = scaledBezierMask,
            eraserPaths = scaledEraserPaths,
            textSize = scaledTextSize,
            cornerRadius = scaledCornerRadius,
            strokeWidth = scaledStrokeWidth,
            outerStrokeWidth = scaledOuterStrokeWidth,
            strokeDashLength = scaledDashLength,
            strokeDashGap = scaledDashGap,
            quadTopLeftX = layer.quadTopLeftX * sx,
            quadTopLeftY = layer.quadTopLeftY * sy,
            quadTopRightX = layer.quadTopRightX * sx,
            quadTopRightY = layer.quadTopRightY * sy,
            quadBottomRightX = layer.quadBottomRightX * sx,
            quadBottomRightY = layer.quadBottomRightY * sy,
            quadBottomLeftX = layer.quadBottomLeftX * sx,
            quadBottomLeftY = layer.quadBottomLeftY * sy
        ).updateProStyle {
            copy(
                outerStrokeGap = if (outerStrokeGap > 0f) (outerStrokeGap * uniformFactor).coerceIn(0f, 32f) else outerStrokeGap,
                innerGlowRadius = if (innerGlowEnabled) (innerGlowRadius * uniformFactor).coerceIn(1f, 64f) else innerGlowRadius,
                satinDistance = if (satinEnabled) (satinDistance * uniformFactor).coerceIn(1f, 64f) else satinDistance,
                satinBlur = if (satinEnabled) (satinBlur * uniformFactor).coerceIn(1f, 64f) else satinBlur,
                vectorBrushSpacing = if (vectorBrushMode != com.example.data.model.VectorBrushMode.NONE) {
                    (vectorBrushSpacing * uniformFactor).coerceIn(6f, 120f)
                } else vectorBrushSpacing,
                vectorBrushScatterJitter = if (vectorBrushScatterJitter > 0f) {
                    (vectorBrushScatterJitter * uniformFactor).coerceIn(0f, 60f)
                } else vectorBrushScatterJitter,
                revolveAxisOffsetPx = if (revolveAxisOffsetPx != 0f) {
                    (revolveAxisOffsetPx * sx).coerceIn(-160f, 160f)
                } else revolveAxisOffsetPx,
                intertwineZones = scaledIntertwineZones
            )
        }
    }

    private fun scaleNode(node: PathShapeNode, sx: Float, sy: Float): PathShapeNode {
        return node.copy(
            x = node.x * sx,
            y = node.y * sy,
            cp1x = node.cp1x * sx,
            cp1y = node.cp1y * sy,
            cp2x = node.cp2x * sx,
            cp2y = node.cp2y * sy
        )
    }
}
