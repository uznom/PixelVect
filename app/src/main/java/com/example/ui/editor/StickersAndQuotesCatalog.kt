package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.*
import com.example.ui.canvas.ShapeMath
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class VectorStickerItem(
    val id: String,
    val name: String,
    val category: String,
    val accentColor: Int,
    val buildLayer: (centerX: Float, centerY: Float) -> DesignLayer
)

private fun polyNodes(points: List<Pair<Float, Float>>): List<PathShapeNode> {
    return points.mapIndexed { idx, (x, y) ->
        PathShapeNode(x = x, y = y, cp1x = x, cp1y = y, cp2x = x, cp2y = y, isSmooth = false, isMoveTo = idx == 0)
    }
}

private fun makeVectorSticker(
    name: String,
    cx: Float,
    cy: Float,
    w: Float,
    h: Float,
    fillColor: Int,
    strokeColor: Int = 0,
    strokeWidth: Float = 0f,
    nodes: List<PathShapeNode>,
    fillType: FillType = FillType.SOLID,
    fillColorEnd: Int = fillColor
): DesignLayer = DesignLayer(
    id = UUID.randomUUID().toString(),
    name = name,
    type = LayerType.PATH,
    x = (cx - w / 2f).coerceAtLeast(12f),
    y = (cy - h / 2f).coerceAtLeast(12f),
    width = w,
    height = h,
    fillEnabled = true,
    fillType = fillType,
    fillColor = fillColor,
    fillColorEnd = fillColorEnd,
    fillGradientAngle = 135f,
    strokeColor = strokeColor,
    strokeWidth = strokeWidth,
    pathClosed = true,
    pathNodes = nodes
)

fun studioVectorStickers(): List<VectorStickerItem> = listOf(
    VectorStickerItem("stk_crown", "Royal Crown", "Badges", 0xFFFFB300.toInt()) { cx, cy ->
        val w = 220f; val h = 150f
        makeVectorSticker(
            "Royal Crown", cx, cy, w, h,
            fillColor = 0xFFFFD54F.toInt(), fillColorEnd = 0xFFFF8F00.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFF5D4037.toInt(), strokeWidth = 4f,
            nodes = polyNodes(
                listOf(
                    20f to 132f, 8f to 36f, 66f to 82f, 110f to 14f,
                    154f to 82f, 212f to 36f, 200f to 132f
                )
            )
        )
    },
    VectorStickerItem("stk_ribbon", "Award Ribbon", "Ribbons", 0xFFE91E63.toInt()) { cx, cy ->
        val w = 280f; val h = 92f
        makeVectorSticker(
            "Award Ribbon", cx, cy, w, h,
            fillColor = 0xFFE91E63.toInt(), fillColorEnd = 0xFFAD1457.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFFFFFFFF.toInt(), strokeWidth = 3f,
            nodes = polyNodes(
                listOf(
                    0f to 14f, 280f to 14f, 252f to 46f, 280f to 78f,
                    0f to 78f, 28f to 46f
                )
            )
        )
    },
    VectorStickerItem("stk_shield", "Pro Shield", "Badges", 0xFF263CD9.toInt()) { cx, cy ->
        val w = 180f; val h = 210f
        makeVectorSticker(
            "Pro Shield", cx, cy, w, h,
            fillColor = 0xFF3D5AFE.toInt(), fillColorEnd = 0xFF1A237E.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFFFFFFFF.toInt(), strokeWidth = 5f,
            nodes = polyNodes(
                listOf(
                    90f to 6f, 172f to 36f, 162f to 126f, 90f to 204f,
                    18f to 126f, 8f to 36f
                )
            )
        )
    },
    VectorStickerItem("stk_bolt", "Lightning Bolt", "Icons", 0xFFFFC107.toInt()) { cx, cy ->
        val w = 140f; val h = 220f
        makeVectorSticker(
            "Lightning Bolt", cx, cy, w, h,
            fillColor = 0xFFFFEA00.toInt(), fillColorEnd = 0xFFFF9100.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFF212121.toInt(), strokeWidth = 4f,
            nodes = polyNodes(
                listOf(
                    86f to 4f, 16f to 118f, 68f to 118f,
                    48f to 216f, 128f to 94f, 76f to 94f
                )
            )
        )
    },
    VectorStickerItem("stk_starburst", "Promo Burst", "Social", 0xFFFF5722.toInt()) { cx, cy ->
        val w = 210f; val h = 210f
        val pts = mutableListOf<Pair<Float, Float>>()
        val spikes = 14
        for (i in 0 until spikes * 2) {
            val a = (i * PI / spikes) - PI / 2.0
            val r = if (i % 2 == 0) 102f else 74f
            pts.add((105f + r * cos(a).toFloat()) to (105f + r * sin(a).toFloat()))
        }
        makeVectorSticker(
            "Promo Burst", cx, cy, w, h,
            fillColor = 0xFFFF5722.toInt(), fillColorEnd = 0xFFD50000.toInt(),
            fillType = FillType.RADIAL_GRADIENT, strokeColor = 0xFFFFF59D.toInt(), strokeWidth = 4f,
            nodes = polyNodes(pts)
        )
    },
    VectorStickerItem("stk_tag", "Price Tag", "Social", 0xFF00BFA5.toInt()) { cx, cy ->
        val w = 240f; val h = 110f
        makeVectorSticker(
            "Price Tag", cx, cy, w, h,
            fillColor = 0xFF00BFA5.toInt(), fillColorEnd = 0xFF00695C.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFFFFFFFF.toInt(), strokeWidth = 3f,
            nodes = polyNodes(
                listOf(
                    42f to 10f, 230f to 10f, 230f to 100f, 42f to 100f, 8f to 55f
                )
            )
        )
    },
    VectorStickerItem("stk_arrow", "Bold Arrow", "Icons", 0xFF00B0FF.toInt()) { cx, cy ->
        val w = 240f; val h = 130f
        makeVectorSticker(
            "Bold Arrow", cx, cy, w, h,
            fillColor = 0xFF00B0FF.toInt(), fillColorEnd = 0xFF2962FF.toInt(),
            fillType = FillType.LINEAR_GRADIENT,
            nodes = polyNodes(
                listOf(
                    8f to 42f, 146f to 42f, 146f to 8f, 234f to 65f,
                    146f to 122f, 146f to 88f, 8f to 88f
                )
            )
        )
    },
    VectorStickerItem("stk_speech", "Speech Bubble", "Social", 0xFF651FFF.toInt()) { cx, cy ->
        val w = 230f; val h = 170f
        makeVectorSticker(
            "Speech Bubble", cx, cy, w, h,
            fillColor = 0xFF7C4DFF.toInt(), fillColorEnd = 0xFF651FFF.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFFFFFFFF.toInt(), strokeWidth = 4f,
            nodes = polyNodes(
                listOf(
                    18f to 12f, 212f to 12f, 222f to 24f, 222f to 118f,
                    210f to 130f, 86f to 130f, 44f to 164f, 52f to 130f,
                    18f to 130f, 8f to 118f, 8f to 24f
                )
            )
        )
    },
    VectorStickerItem("stk_diamond", "Gem Diamond", "Badges", 0xFF00E5FF.toInt()) { cx, cy ->
        val w = 200f; val h = 160f
        makeVectorSticker(
            "Gem Diamond", cx, cy, w, h,
            fillColor = 0xFF18FFFF.toInt(), fillColorEnd = 0xFF0091EA.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFFFFFFFF.toInt(), strokeWidth = 4f,
            nodes = polyNodes(
                listOf(
                    44f to 10f, 156f to 10f, 194f to 58f, 100f to 154f, 6f to 58f
                )
            )
        )
    },
    VectorStickerItem("stk_heart", "Vector Heart", "Icons", 0xFFFF1744.toInt()) { cx, cy ->
        val w = 190f; val h = 175f
        val pts = mutableListOf<Pair<Float, Float>>()
        for (i in 0 until 32) {
            val t = (i / 32.0) * 2.0 * PI
            val hx = 16.0 * sin(t) * sin(t) * sin(t)
            val hy = -(13.0 * cos(t) - 5.0 * cos(2 * t) - 2.0 * cos(3 * t) - cos(4 * t))
            pts.add((95f + hx.toFloat() * 5.2f) to (82f + hy.toFloat() * 5.2f))
        }
        makeVectorSticker(
            "Vector Heart", cx, cy, w, h,
            fillColor = 0xFFFF5252.toInt(), fillColorEnd = 0xFFD50000.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFFFFFFFF.toInt(), strokeWidth = 3f,
            nodes = polyNodes(pts)
        )
    },
    VectorStickerItem("stk_sparkle", "4-Point Sparkle", "Icons", 0xFFFFD600.toInt()) { cx, cy ->
        val w = 180f; val h = 180f
        makeVectorSticker(
            "4-Point Sparkle", cx, cy, w, h,
            fillColor = 0xFFFFF176.toInt(), fillColorEnd = 0xFFFFB300.toInt(),
            fillType = FillType.RADIAL_GRADIENT,
            nodes = polyNodes(
                listOf(
                    90f to 4f, 112f to 68f, 176f to 90f, 112f to 112f,
                    90f to 176f, 68f to 112f, 4f to 90f, 68f to 68f
                )
            )
        )
    },
    VectorStickerItem("stk_banner_flag", "Folded Flag", "Ribbons", 0xFF4CAF50.toInt()) { cx, cy ->
        val w = 170f; val h = 210f
        makeVectorSticker(
            "Folded Flag", cx, cy, w, h,
            fillColor = 0xFF43A047.toInt(), fillColorEnd = 0xFF1B5E20.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFFFFFFFF.toInt(), strokeWidth = 4f,
            nodes = polyNodes(
                listOf(
                    14f to 8f, 156f to 8f, 156f to 202f, 85f to 156f, 14f to 202f
                )
            )
        )
    },
    VectorStickerItem("stk_verified", "Verified Seal", "Social", 0xFF2979FF.toInt()) { cx, cy ->
        val w = 190f; val h = 190f
        val pts = mutableListOf<Pair<Float, Float>>()
        val lobes = 10
        for (i in 0 until lobes * 2) {
            val a = (i * PI / lobes)
            val r = if (i % 2 == 0) 90f else 74f
            pts.add((95f + r * cos(a).toFloat()) to (95f + r * sin(a).toFloat()))
        }
        makeVectorSticker(
            "Verified Seal", cx, cy, w, h,
            fillColor = 0xFF2979FF.toInt(), fillColorEnd = 0xFF00B0FF.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFFFFFFFF.toInt(), strokeWidth = 4f,
            nodes = polyNodes(pts)
        )
    },
    VectorStickerItem("stk_hexagon_badge", "Tech Crest", "Badges", 0xFF26A69A.toInt()) { cx, cy ->
        val w = 190f; val h = 210f
        makeVectorSticker(
            "Tech Crest", cx, cy, w, h,
            fillColor = 0xFF26A69A.toInt(), fillColorEnd = 0xFF004D40.toInt(),
            fillType = FillType.LINEAR_GRADIENT, strokeColor = 0xFF80CBC4.toInt(), strokeWidth = 5f,
            nodes = polyNodes(
                listOf(
                    95f to 6f, 182f to 56f, 182f to 154f, 95f to 204f, 8f to 154f, 8f to 56f
                )
            )
        )
    }
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StickersAndQuotesDialog(
    artboardWidth: Float,
    artboardHeight: Float,
    onInsertLayer: (DesignLayer) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }

    val stickers = remember { studioVectorStickers() }
    val categories = remember { listOf("All", "Badges", "Ribbons", "Icons", "Social") }

    val filteredStickers = remember(stickers, searchQuery, selectedCategory) {
        stickers.filter { s ->
            (selectedCategory == "All" || s.category == selectedCategory) &&
                (searchQuery.isBlank() || s.name.contains(searchQuery, ignoreCase = true) || s.category.contains(searchQuery, ignoreCase = true))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.82f)
                .widthIn(max = 560.dp)
                .testTag("stickers_quotes_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colorScheme.primary
                        )
                        Text(
                            "Badges & Elements",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("stickers_quotes_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search badges, ribbons, icons...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredStickers, key = { it.id }) { item ->
                        val previewLayer = remember(item.id) { item.buildLayer(120f, 120f) }
                        val composePath = remember(item.id) {
                            ShapeMath.createPathForLayer(previewLayer).asComposePath()
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(118.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onInsertLayer(item.buildLayer(artboardWidth / 2f, artboardHeight / 2f))
                                    onDismiss()
                                }
                                .testTag("sticker_item_${item.id}")
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(modifier = Modifier.size(64.dp)) {
                                        val sx = (size.width * 0.85f) / previewLayer.width.coerceAtLeast(1f)
                                        val sy = (size.height * 0.85f) / previewLayer.height.coerceAtLeast(1f)
                                        val s = minOf(sx, sy)
                                        val dx = (size.width - previewLayer.width * s) / 2f
                                        val dy = (size.height - previewLayer.height * s) / 2f
                                        withTransform({
                                            translate(dx, dy)
                                            scale(s, s, pivot = androidx.compose.ui.geometry.Offset.Zero)
                                        }) {
                                            drawPath(composePath, color = Color(item.accentColor))
                                            drawPath(composePath, color = Color.White.copy(alpha = 0.7f), style = Stroke(width = 3f))
                                        }
                                    }
                                }
                                Text(
                                    item.name,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
