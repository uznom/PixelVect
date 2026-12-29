package com.example.ui.canvas

import android.content.Context
import android.graphics.*
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.editor.ToolType
import com.example.ui.theme.MonoFontFamily
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Loads a layer's bitmap safely (content://, file://, or absolute path) scaled to maxDim for smooth offline retouching.
 */
internal fun loadLayerBitmapForRetouch(
    context: Context,
    imageUri: String?,
    maxDim: Int = 1400
): Bitmap? {
    if (imageUri.isNullOrBlank()) return null
    return try {
        val parsed = Uri.parse(imageUri)
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        fun openStream() = when (parsed.scheme) {
            "content" -> context.contentResolver.openInputStream(parsed)
            "file" -> com.example.data.security.SafeFileUtils
                .resolveAllowedLocalAssetFile(context, imageUri)
                ?.inputStream()
            else -> com.example.data.security.SafeFileUtils
                .resolveAllowedLocalAssetFile(context, imageUri)
                ?.inputStream()
        }
        openStream()?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
        var sample = 1
        while (boundsOpts.outWidth / sample > maxDim || boundsOpts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?.copy(Bitmap.Config.ARGB_8888, true)
    } catch (_: Exception) {
        null
    }
}

/**
 * Builds a layer's local vector path suitable for PathMeasure centerline inspection by the Width Tool.
 */
internal fun buildLayerLocalVectorPath(layer: DesignLayer): Path {
    val path = Path()
    val w = layer.width.coerceAtLeast(1f)
    val h = layer.height.coerceAtLeast(1f)
    when (layer.type) {
        LayerType.PATH -> {
            if (layer.pathNodes.isNotEmpty()) {
                val nodes = layer.pathNodes
                path.moveTo(nodes[0].x, nodes[0].y)
                for (i in 1 until nodes.size) {
                    val prev = nodes[i - 1]
                    val curr = nodes[i]
                    if (curr.isMoveTo) {
                        path.moveTo(curr.x, curr.y)
                    } else {
                        path.cubicTo(prev.cp2x, prev.cp2y, curr.cp1x, curr.cp1y, curr.x, curr.y)
                    }
                }
                if (layer.pathClosed && nodes.size >= 3) {
                    val last = nodes.last()
                    val first = nodes.first()
                    path.cubicTo(last.cp2x, last.cp2y, first.cp1x, first.cp1y, first.x, first.y)
                    path.close()
                }
            }
        }
        LayerType.CIRCLE -> path.addOval(RectF(0f, 0f, w, h), Path.Direction.CW)
        LayerType.RECTANGLE -> path.addRoundRect(RectF(0f, 0f, w, h), layer.cornerRadius, layer.cornerRadius, Path.Direction.CW)
        else -> path.addRect(0f, 0f, w, h, Path.Direction.CW)
    }
    return path
}

data class WidthHandleSample(
    val t: Float,
    val centerX: Float,
    val centerY: Float,
    val normalX: Float,
    val normalY: Float,
    val multiplier: Float
)

/**
 * Samples local-space position, normal vector, and width multiplier for every WidthStop on a layer.
 */
internal fun sampleWidthToolHandles(layer: DesignLayer): List<WidthHandleSample> {
    val path = buildLayerLocalVectorPath(layer)
    val pm = PathMeasure(path, false)
    val totalLen = pm.length
    if (totalLen < 2f) return emptyList()

    val stops = if (layer.customWidthStops.isNotEmpty()) {
        layer.customWidthStops
    } else {
        listOf(WidthStop(0.5f, 1.0f))
    }
    val pos = FloatArray(2)
    val tan = FloatArray(2)
    return stops.map { stop ->
        val dist = stop.t.coerceIn(0f, 1f) * totalLen
        pm.getPosTan(dist, pos, tan)
        val tLen = hypot(tan[0].toDouble(), tan[1].toDouble()).toFloat().coerceAtLeast(0.001f)
        WidthHandleSample(
            t = stop.t.coerceIn(0f, 1f),
            centerX = pos[0],
            centerY = pos[1],
            normalX = -tan[1] / tLen,
            normalY = tan[0] / tLen,
            multiplier = stop.multiplier.coerceIn(0.15f, 4.0f)
        )
    }
}

/**
 * Finds the nearest normalized position t in [0..1] along a layer's path to local coordinates (lx, ly).
 */
internal fun findNearestPathT(layer: DesignLayer, lx: Float, ly: Float, samples: Int = 48): Pair<Float, PointF>? {
    val path = buildLayerLocalVectorPath(layer)
    val pm = PathMeasure(path, false)
    val totalLen = pm.length
    if (totalLen < 2f) return null
    val pos = FloatArray(2)
    var bestT = 0.5f
    var bestDist = Float.MAX_VALUE
    var bestPt = PointF(lx, ly)
    for (i in 0..samples) {
        val t = i.toFloat() / samples
        pm.getPosTan(t * totalLen, pos, null)
        val d = hypot((pos[0] - lx).toDouble(), (pos[1] - ly).toDouble()).toFloat()
        if (d < bestDist) {
            bestDist = d
            bestT = t
            bestPt = PointF(pos[0], pos[1])
        }
    }
    return bestT to bestPt
}

/**
 * Draws Illustrator-style Smart Guide alignment lines and live pixel spacing callout pills
 * onto the native Canvas (in artboard coordinates).
 */
internal fun drawSmartGuidesAndSpacingOverlay(
    canvas: android.graphics.Canvas,
    guides: List<SmartGuideLine>,
    callouts: List<SpacingCallout>,
    zoom: Float
) {
    val safeZoom = zoom.coerceAtLeast(0.1f)
    if (guides.isNotEmpty()) {
        val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF2E93.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.6f / safeZoom
            pathEffect = DashPathEffect(floatArrayOf(8f / safeZoom, 4f / safeZoom), 0f)
        }
        val equalGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF00BFA5.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.8f / safeZoom
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF2E93.toInt()
            style = Paint.Style.FILL
        }
        for (g in guides) {
            val paint = if (g.isEqualSpacing) equalGuidePaint else guidePaint
            canvas.drawLine(g.x1, g.y1, g.x2, g.y2, paint)
            canvas.drawCircle(g.x1, g.y1, 3f / safeZoom, dotPaint)
            canvas.drawCircle(g.x2, g.y2, 3f / safeZoom, dotPaint)
        }
    }

    if (callouts.isNotEmpty()) {
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF2E93.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.6f / safeZoom
        }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xEEFF2E93.toInt()
            style = Paint.Style.FILL
        }
        val equalPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xEE00BFA5.toInt()
            style = Paint.Style.FILL
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f / safeZoom
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val cap = 5f / safeZoom
        for (c in callouts) {
            val isHorizontal = abs(c.y2 - c.y1) <= abs(c.x2 - c.x1)
            val label = if (c.isEqualGap) "= ${c.distancePx}px" else "${c.distancePx}px"
            canvas.drawLine(c.x1, c.y1, c.x2, c.y2, linePaint)
            if (isHorizontal) {
                canvas.drawLine(c.x1, c.y1 - cap, c.x1, c.y1 + cap, linePaint)
                canvas.drawLine(c.x2, c.y2 - cap, c.x2, c.y2 + cap, linePaint)
            } else {
                canvas.drawLine(c.x1 - cap, c.y1, c.x1 + cap, c.y1, linePaint)
                canvas.drawLine(c.x2 - cap, c.y2, c.x2 + cap, c.y2, linePaint)
            }
            val mx = (c.x1 + c.x2) * 0.5f
            val my = (c.y1 + c.y2) * 0.5f
            val tw = textPaint.measureText(label)
            val padX = 6f / safeZoom
            val padY = 4f / safeZoom
            val halfH = (textPaint.textSize * 0.55f) + padY
            val pillRect = RectF(
                mx - tw * 0.5f - padX,
                my - halfH,
                mx + tw * 0.5f + padX,
                my + halfH
            )
            canvas.drawRoundRect(pillRect, 6f / safeZoom, 6f / safeZoom, if (c.isEqualGap) equalPillPaint else pillPaint)
            canvas.drawText(label, mx, my + textPaint.textSize * 0.35f, textPaint)
        }
    }
}

/**
 * Illustrator-style Side-by-Side Multi-Artboard Overview Canvas Mode.
 * Displays every artboard page rendered live side-by-side so users can compare pages,
 * switch active pages with a tap, duplicate, or add new pages.
 */
@Composable
internal fun MultiArtboardOverviewOverlay(
    artboards: List<ArtboardPage>,
    activeIndex: Int,
    drawingEngine: VectorDrawingEngine,
    onSelectArtboard: (Int) -> Unit,
    onDuplicateArtboard: (Int) -> Unit,
    onAddArtboard: () -> Unit,
    onExitOverview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.surfaceContainerLowest.copy(alpha = 0.96f))
            .padding(16.dp)
            .testTag("multi_artboard_overview"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Multi-Artboard Overview (${artboards.size} Pages)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    "Tap any artboard to edit it, or compare layout consistency side-by-side",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onAddArtboard,
                    modifier = Modifier.testTag("overview_add_artboard_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Page", fontSize = 12.sp)
                }
                Button(
                    onClick = onExitOverview,
                    modifier = Modifier.testTag("overview_exit_btn")
                ) {
                    Icon(Icons.Default.CloseFullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit Active", fontSize = 12.sp)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            artboards.forEachIndexed { idx, page ->
                val isActive = idx == activeIndex
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(
                        width = if (isActive) 2.5.dp else 1.dp,
                        color = if (isActive) colorScheme.primary else colorScheme.outlineVariant
                    ),
                    tonalElevation = if (isActive) 4.dp else 1.dp,
                    modifier = Modifier
                        .width(260.dp)
                        .fillMaxHeight(0.88f)
                        .clickable { onSelectArtboard(idx) }
                        .testTag("overview_artboard_card_$idx")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${idx + 1}. ${page.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isActive) colorScheme.primary else colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${page.width.roundToInt()} × ${page.height.roundToInt()} px · ${page.layers.size} layers",
                                    fontSize = 10.sp,
                                    fontFamily = MonoFontFamily,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onDuplicateArtboard(idx) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Duplicate Page",
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        // Live rendered miniature of the artboard
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ComposeColor(0xFF1A1C26)),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                                val aw = page.width.coerceAtLeast(1f)
                                val ah = page.height.coerceAtLeast(1f)
                                val scale = minOf(size.width / aw, size.height / ah).coerceAtLeast(0.02f)
                                val dx = (size.width - aw * scale) * 0.5f
                                val dy = (size.height - ah * scale) * 0.5f
                                val nc = drawContext.canvas.nativeCanvas
                                nc.save()
                                nc.translate(dx, dy)
                                nc.scale(scale, scale)
                                nc.clipRect(0f, 0f, aw, ah)
                                drawingEngine.drawArtboardBackground(
                                    canvas = nc,
                                    width = aw,
                                    height = ah,
                                    bgType = page.backgroundType,
                                    color = page.backgroundColor,
                                    colorEnd = page.backgroundColorEnd,
                                    gradientAngle = page.gradientAngle,
                                    imageUri = page.backgroundImageUri,
                                    drawCheckerboard = true
                                )
                                drawingEngine.render(
                                    canvas = nc,
                                    layers = page.layers,
                                    selectedIds = emptySet(),
                                    canvasZoom = scale,
                                    activeToolType = ToolType.SELECT,
                                    gpuShadersEnabled = false,
                                    contrastLevel = "DEFAULT",
                                    maximizeTextContrast = false,
                                    wireframeMode = false
                                )
                                nc.restore()
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                onSelectArtboard(idx)
                                onExitOverview()
                            },
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(if (isActive) "Open Active Page" else "Switch & Edit", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Draws an Isometric (30°), 1-Point, or 2-Point architectural perspective grid overlay
 * on the artboard in canvas coordinate space.
 */
internal fun drawArchitecturalPerspectiveGrid(
    canvas: android.graphics.Canvas,
    mode: com.example.data.model.PerspectiveGridMode,
    artboardWidth: Float,
    artboardHeight: Float,
    zoom: Float
) {
    if (mode == com.example.data.model.PerspectiveGridMode.NONE) return
    val lines = com.example.ui.editor.PerspectiveGridEngine.buildGridLines(
        mode = mode,
        width = artboardWidth,
        height = artboardHeight
    )
    val invZ = 1f / zoom.coerceAtLeast(0.15f)
    val regularPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x7029B6F6
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 1.15f * invZ
    }
    val horizonPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCFF9100.toInt()
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 1.85f * invZ
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f * invZ, 6f * invZ), 0f)
    }

    canvas.save()
    canvas.clipRect(0f, 0f, artboardWidth, artboardHeight)
    for (line in lines) {
        canvas.drawLine(line.x1, line.y1, line.x2, line.y2, if (line.accent) horizonPaint else regularPaint)
    }
    canvas.restore()

    // Draw vanishing point markers for 1-pt / 2-pt perspective
    val vpPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF9100.toInt()
        style = android.graphics.Paint.Style.FILL
    }
    val r = 5.5f * invZ
    when (mode) {
        com.example.data.model.PerspectiveGridMode.PERSPECTIVE_1PT -> {
            canvas.drawCircle(artboardWidth * 0.5f, artboardHeight * 0.36f, r, vpPaint)
        }
        com.example.data.model.PerspectiveGridMode.PERSPECTIVE_2PT -> {
            val hy = artboardHeight * 0.40f
            canvas.drawCircle(0f, hy, r, vpPaint)
            canvas.drawCircle(artboardWidth, hy, r, vpPaint)
        }
        else -> Unit
    }
}

/**
 * Draws the interactive Before / After Split Wipe vertical divider bar, handle thumb, and pill labels.
 */
internal fun drawBeforeAfterSplitLine(
    canvas: android.graphics.Canvas,
    splitX: Float,
    artboardHeight: Float,
    zoom: Float
) {
    val invZ = 1f / zoom.coerceAtLeast(0.15f)
    val shadowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x88000000.toInt()
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 5f * invZ
    }
    val linePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 2.4f * invZ
    }
    canvas.drawLine(splitX, 0f, splitX, artboardHeight, shadowPaint)
    canvas.drawLine(splitX, 0f, splitX, artboardHeight, linePaint)

    // Center draggable circular thumb
    val cy = artboardHeight * 0.5f
    val thumbR = 16f * invZ
    val thumbBg = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xE6151926.toInt()
        style = android.graphics.Paint.Style.FILL
    }
    canvas.drawCircle(splitX, cy, thumbR, thumbBg)
    canvas.drawCircle(splitX, cy, thumbR, linePaint)

    // Left / right chevrons inside thumb
    val arrowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 2f * invZ
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    val a = 4.5f * invZ
    canvas.drawLine(splitX - 3f * invZ, cy - a, splitX - 7.5f * invZ, cy, arrowPaint)
    canvas.drawLine(splitX - 7.5f * invZ, cy, splitX - 3f * invZ, cy + a, arrowPaint)
    canvas.drawLine(splitX + 3f * invZ, cy - a, splitX + 7.5f * invZ, cy, arrowPaint)
    canvas.drawLine(splitX + 7.5f * invZ, cy, splitX + 3f * invZ, cy + a, arrowPaint)

    // Top BEFORE | AFTER badges
    val badgePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC101420.toInt()
        style = android.graphics.Paint.Style.FILL
    }
    val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 11f * invZ
        isFakeBoldText = true
        textAlign = android.graphics.Paint.Align.CENTER
    }
    val padX = 28f * invZ
    val badgeW = 54f * invZ
    val badgeH = 20f * invZ
    val topY = 14f * invZ
    val leftRect = android.graphics.RectF(splitX - padX - badgeW * 0.5f, topY, splitX - padX + badgeW * 0.5f, topY + badgeH)
    val rightRect = android.graphics.RectF(splitX + padX - badgeW * 0.5f, topY, splitX + padX + badgeW * 0.5f, topY + badgeH)
    canvas.drawRoundRect(leftRect, 6f * invZ, 6f * invZ, badgePaint)
    canvas.drawRoundRect(rightRect, 6f * invZ, 6f * invZ, badgePaint)
    canvas.drawText("BEFORE", leftRect.centerX(), leftRect.centerY() + 4f * invZ, labelPaint)
    canvas.drawText("AFTER", rightRect.centerX(), rightRect.centerY() + 4f * invZ, labelPaint)
}

