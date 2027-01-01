package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.canvas.ColorGradingEngine
import com.example.ui.theme.MonoFontFamily
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Interactive Photoshop RGB Tone Curves Editor (Master RGB, Red, Green, Blue channels).
 * Tap to add control points (up to 5), drag to sculpt monotone S-curves, or apply 1-tap film presets.
 */
@Composable
fun RgbToneCurvesEditor(
    layer: DesignLayer,
    onUpdate: (DesignLayer) -> Unit,
    histogram: ColorGradingEngine.RgbHistogram? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    var channelIdx by remember { mutableStateOf(0) } // 0=RGB, 1=R, 2=G, 3=B
    val currentPoints = remember(layer, channelIdx) {
        val raw = when (channelIdx) {
            1 -> layer.toneCurveR
            2 -> layer.toneCurveG
            3 -> layer.toneCurveB
            else -> layer.toneCurveRgb
        }
        if (raw.size >= 2) raw.sortedBy { it.x } else CurvePoint.defaultLinear()
    }
    val latestPoints by rememberUpdatedState(currentPoints)
    val latestLayer by rememberUpdatedState(layer)
    val latestChannel by rememberUpdatedState(channelIdx)

    fun commitChannel(pts: List<CurvePoint>) {
        val sorted = pts.sortedBy { it.x }
        val updated = when (latestChannel) {
            1 -> latestLayer.copy(toneCurveR = sorted)
            2 -> latestLayer.copy(toneCurveG = sorted)
            3 -> latestLayer.copy(toneCurveB = sorted)
            else -> latestLayer.copy(toneCurveRgb = sorted)
        }
        onUpdate(updated)
    }

    val channelColor = when (channelIdx) {
        1 -> Color(0xFFFF5252)
        2 -> Color(0xFF00E676)
        3 -> Color(0xFF448AFF)
        else -> colorScheme.primary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rgb_tone_curves_editor"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("RGB", "Red", "Green", "Blue").forEachIndexed { idx, label ->
                FilterChip(
                    selected = channelIdx == idx,
                    onClick = { channelIdx = idx },
                    label = { Text(label, fontSize = 11.sp) },
                    modifier = Modifier.weight(1f).testTag("curve_channel_$label")
                )
            }
        }

        // Interactive Curve Graph Box
        var activeDragIdx by remember { mutableStateOf<Int?>(null) }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                RgbHistogramOverlay(
                    histogram = histogram,
                    modifier = Modifier.matchParentSize().padding(12.dp)
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val pts = latestPoints.toMutableList()
                                // Double-tap interior point to remove it
                                val hitIdx = pts.indices.firstOrNull { idx ->
                                    if (idx == 0 || idx == pts.lastIndex) return@firstOrNull false
                                    val px = pts[idx].x * w
                                    val py = (1f - pts[idx].y) * h
                                    hypot(offset.x - px, offset.y - py) < 36f
                                }
                                if (hitIdx != null) {
                                    pts.removeAt(hitIdx)
                                    commitChannel(pts)
                                }
                            },
                            onTap = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val nx = (offset.x / w).coerceIn(0.05f, 0.95f)
                                val ny = (1f - offset.y / h).coerceIn(0f, 1f)
                                val pts = latestPoints.toMutableList()
                                if (pts.size < 6 && pts.none { kotlin.math.abs(it.x - nx) < 0.06f }) {
                                    pts.add(CurvePoint(nx, ny))
                                    commitChannel(pts)
                                }
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val pts = latestPoints
                                var best = -1
                                var bestD = 44f
                                pts.forEachIndexed { idx, p ->
                                    val d = hypot(start.x - p.x * w, start.y - (1f - p.y) * h)
                                    if (d < bestD) {
                                        bestD = d
                                        best = idx
                                    }
                                }
                                activeDragIdx = if (best >= 0) best else {
                                    // Spawn a new point right under drag start if < 6 points
                                    if (pts.size < 6) {
                                        val nx = (start.x / w).coerceIn(0.05f, 0.95f)
                                        val ny = (1f - start.y / h).coerceIn(0f, 1f)
                                        val next = (pts + CurvePoint(nx, ny)).sortedBy { it.x }
                                        commitChannel(next)
                                        next.indexOfFirst { it.x == nx && it.y == ny }.takeIf { it >= 0 }
                                    } else null
                                }
                            },
                            onDragEnd = { activeDragIdx = null },
                            onDragCancel = { activeDragIdx = null },
                            onDrag = { change, _ ->
                                val idx = activeDragIdx ?: return@detectDragGestures
                                val pts = latestPoints.toMutableList()
                                if (idx !in pts.indices) return@detectDragGestures
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val ny = (1f - change.position.y / h).coerceIn(0f, 1f)
                                val nx = when (idx) {
                                    0 -> 0f
                                    pts.lastIndex -> 1f
                                    else -> {
                                        val minX = pts[idx - 1].x + 0.04f
                                        val maxX = pts[idx + 1].x - 0.04f
                                        (change.position.x / w).coerceIn(minX, maxX)
                                    }
                                }
                                pts[idx] = CurvePoint(nx, ny)
                                commitChannel(pts)
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                // 4x4 studio reference grid
                for (i in 1..3) {
                    val x = w * (i / 4f)
                    val y = h * (i / 4f)
                    drawLine(colorScheme.outlineVariant.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, h), 1f)
                    drawLine(colorScheme.outlineVariant.copy(alpha = 0.45f), Offset(0f, y), Offset(w, y), 1f)
                }
                // Diagonal identity guide
                drawLine(colorScheme.outline.copy(alpha = 0.35f), Offset(0f, h), Offset(w, 0f), 1.5f)

                // Evaluated smooth monotone spline via ColorGradingEngine LUT
                val lut = ColorGradingEngine.buildCurveLut(currentPoints)
                val curvePath = Path()
                for (i in 0..255 step 4) {
                    val px = (i / 255f) * w
                    val py = (1f - lut[i] / 255f) * h
                    if (i == 0) curvePath.moveTo(px, py) else curvePath.lineTo(px, py)
                }
                curvePath.lineTo(w, (1f - lut[255] / 255f) * h)
                drawPath(curvePath, color = channelColor, style = Stroke(width = 3.5f, cap = StrokeCap.Round))

                // Control point handles
                currentPoints.forEachIndexed { idx, pt ->
                    val cx = pt.x * w
                    val cy = (1f - pt.y) * h
                    val isDragging = activeDragIdx == idx
                    drawCircle(color = Color.White, radius = if (isDragging) 9.5f else 7.5f, center = Offset(cx, cy))
                    drawCircle(color = channelColor, radius = if (isDragging) 6.5f else 5f, center = Offset(cx, cy))
                }
            }
            }
        }

        // 1-Tap Curve Presets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = {
                    onUpdate(
                        layer.copy(
                            toneCurveRgb = emptyList(),
                            toneCurveR = emptyList(),
                            toneCurveG = emptyList(),
                            toneCurveB = emptyList()
                        )
                    )
                },
                label = { Text("Reset", fontSize = 11.sp) }
            )
            AssistChip(
                onClick = {
                    commitChannel(
                        listOf(
                            CurvePoint(0f, 0f),
                            CurvePoint(0.25f, 0.17f),
                            CurvePoint(0.75f, 0.85f),
                            CurvePoint(1f, 1f)
                        )
                    )
                },
                label = { Text("S-Contrast", fontSize = 11.sp) }
            )
            AssistChip(
                onClick = {
                    commitChannel(
                        listOf(
                            CurvePoint(0f, 0.12f),
                            CurvePoint(0.35f, 0.34f),
                            CurvePoint(0.75f, 0.78f),
                            CurvePoint(1f, 0.94f)
                        )
                    )
                },
                label = { Text("Matte Film", fontSize = 11.sp) }
            )
            AssistChip(
                onClick = {
                    commitChannel(
                        listOf(
                            CurvePoint(0f, 0.05f),
                            CurvePoint(0.5f, 0.65f),
                            CurvePoint(1f, 1f)
                        )
                    )
                },
                label = { Text("Bright Lift", fontSize = 11.sp) }
            )
            AssistChip(
                onClick = {
                    commitChannel(listOf(CurvePoint(0f, 1f), CurvePoint(1f, 0f)))
                },
                label = { Text("Negative", fontSize = 11.sp) }
            )
        }
    }
}

/**
 * Photoshop Color Balance Editor (Shadows / Midtones / Highlights x Cyan-Red, Magenta-Green, Yellow-Blue).
 */
@Composable
fun ColorBalanceEditor(
    layer: DesignLayer,
    onUpdate: (DesignLayer) -> Unit
) {
    var rangeIdx by remember { mutableStateOf(1) } // 0=Shadows, 1=Midtones, 2=Highlights
    val activeTriple = when (rangeIdx) {
        0 -> layer.colorBalanceShadows
        2 -> layer.colorBalanceHighlights
        else -> layer.colorBalanceMidtones
    }

    fun updateTriple(next: ColorBalanceTriple) {
        onUpdate(
            when (rangeIdx) {
                0 -> layer.copy(colorBalanceShadows = next)
                2 -> layer.copy(colorBalanceHighlights = next)
                else -> layer.copy(colorBalanceMidtones = next)
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("color_balance_editor"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Shadows", "Midtones", "Highlights").forEachIndexed { idx, label ->
                FilterChip(
                    selected = rangeIdx == idx,
                    onClick = { rangeIdx = idx },
                    label = { Text(label, fontSize = 11.sp) },
                    modifier = Modifier.weight(1f).testTag("balance_range_$label")
                )
            }
        }

        BalanceAxisSlider("Cyan", "Red", activeTriple.cyanRed) {
            updateTriple(activeTriple.copy(cyanRed = it))
        }
        BalanceAxisSlider("Magenta", "Green", activeTriple.magentaGreen) {
            updateTriple(activeTriple.copy(magentaGreen = it))
        }
        BalanceAxisSlider("Yellow", "Blue", activeTriple.yellowBlue) {
            updateTriple(activeTriple.copy(yellowBlue = it))
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(
                onClick = {
                    onUpdate(
                        layer.copy(
                            colorBalanceShadows = ColorBalanceTriple(),
                            colorBalanceMidtones = ColorBalanceTriple(),
                            colorBalanceHighlights = ColorBalanceTriple()
                        )
                    )
                }
            ) {
                Text("Reset Color Balance", fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun BalanceAxisSlider(
    leftLabel: String,
    rightLabel: String,
    value: Float,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(leftLabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = if (value >= 0f) "+${value.roundToInt()}" else "${value.roundToInt()}",
                fontSize = 11.sp,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold
            )
            Text(rightLabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        StudioSlider(
            value = value,
            onValueChange = onChange,
            valueRange = -100f..100f,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * PixelLab Per-Word / Per-Range Rich Text Span Editor.
 */
@Composable
fun RichTextSpanEditor(
    layer: DesignLayer,
    availableFonts: List<String>,
    onUpdate: (DesignLayer) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val text = layer.text
    if (text.isEmpty()) return

    // Parse word ranges from layer.text
    val wordRanges = remember(text) {
        val list = mutableListOf<Triple<String, Int, Int>>()
        val regex = Regex("\\S+")
        regex.findAll(text).forEach { m ->
            list.add(Triple(m.value, m.range.first, m.range.last + 1))
        }
        list
    }

    var startIdx by remember(layer.id, text.length) {
        mutableStateOf(wordRanges.firstOrNull()?.second ?: 0)
    }
    var endIdx by remember(layer.id, text.length) {
        mutableStateOf((wordRanges.firstOrNull()?.third ?: text.length).coerceAtMost(text.length))
    }

    val safeStart = startIdx.coerceIn(0, (text.length - 1).coerceAtLeast(0))
    val safeEnd = endIdx.coerceIn(safeStart + 1, text.length)
    val selectedPreview = text.substring(safeStart, safeEnd)

    fun upsertSpan(transform: (TextStyleSpan) -> TextStyleSpan) {
        val existing = layer.textSpans.firstOrNull { it.start == safeStart && it.end == safeEnd }
            ?: TextStyleSpan(start = safeStart, end = safeEnd)
        val updated = transform(existing)
        val filtered = layer.textSpans.filterNot { it.start == safeStart && it.end == safeEnd }
        onUpdate(layer.copy(textSpans = filtered + updated))
    }

    val activeSpan = layer.textSpans.firstOrNull { it.start == safeStart && it.end == safeEnd }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rich_text_span_editor"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Word chips for instant 1-tap selection
        if (wordRanges.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                wordRanges.forEachIndexed { idx, (word, s, e) ->
                    val isSelected = safeStart == s && safeEnd == e
                    FilterChip(
                        selected = isSelected,
                        onClick = { startIdx = s; endIdx = e },
                        label = { Text(word, fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.testTag("word_span_chip_$idx")
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Selected: \"$selectedPreview\"",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "[$safeStart..$safeEnd]",
                        fontSize = 11.sp,
                        fontFamily = MonoFontFamily,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                if (text.length > 1) {
                    StudioRangeSlider(
                        value = safeStart.toFloat()..safeEnd.toFloat(),
                        onValueChange = { range ->
                            val s = range.start.roundToInt().coerceIn(0, text.length - 1)
                            val e = range.endInclusive.roundToInt().coerceIn(s + 1, text.length)
                            startIdx = s
                            endIdx = e
                        },
                        valueRange = 0f..text.length.toFloat(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rich_text_range_slider")
                    )
                }
            }
        }

        // Quick Accent Color Swatches + Full Custom HSV Color Picker for selected word/range
        var showCustomSpanColorPicker by remember { mutableStateOf(false) }
        if (showCustomSpanColorPicker) {
            ColorPickerDialog(
                initialColor = activeSpan?.color ?: layer.fillColor,
                recentColors = emptyList(),
                onColorSelected = { picked ->
                    upsertSpan { it.copy(color = picked) }
                    showCustomSpanColorPicker = false
                },
                onDismiss = { showCustomSpanColorPicker = false },
                onEyedropperClick = { showCustomSpanColorPicker = false }
            )
        }
        val quickColors = listOf(
            0xFFFF5252.toInt(), 0xFFFFAB00.toInt(), 0xFFFFEA00.toInt(),
            0xFF00E676.toInt(), 0xFF00E5FF.toInt(), 0xFF448AFF.toInt(),
            0xFFE040FB.toInt(), 0xFFFFFFFF.toInt(), 0xFF111111.toInt()
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = { showCustomSpanColorPicker = true },
                modifier = Modifier.size(48.dp).testTag("rich_text_custom_color_btn")
            ) {
                Icon(Icons.Rounded.Colorize, contentDescription = "Custom Span Color", modifier = Modifier.size(20.dp))
            }
            quickColors.forEachIndexed { idx, argb ->
                val isSelected = activeSpan?.color == argb
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (isSelected) 3.dp else 1.dp,
                            color = if (isSelected) colorScheme.primary else colorScheme.outline,
                            shape = CircleShape
                        )
                        .clickable { upsertSpan { it.copy(color = argb) } }
                        .testTag("span_color_$idx")
                )
            }
        }

        // Bold / Italic / Underline / Highlight Bg toggles for selected range
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = activeSpan?.isBold == true,
                onClick = { upsertSpan { it.copy(isBold = !(it.isBold ?: layer.isBold)) } },
                label = { Text("B", fontWeight = FontWeight.ExtraBold) }
            )
            FilterChip(
                selected = activeSpan?.isItalic == true,
                onClick = { upsertSpan { it.copy(isItalic = !(it.isItalic ?: layer.isItalic)) } },
                label = { Text("I") }
            )
            FilterChip(
                selected = activeSpan?.isUnderline == true,
                onClick = { upsertSpan { it.copy(isUnderline = !(it.isUnderline ?: layer.isUnderline)) } },
                label = { Text("U") }
            )
            FilterChip(
                selected = activeSpan?.bgColor != null,
                onClick = {
                    upsertSpan {
                        it.copy(bgColor = if (it.bgColor == null) 0x55FFD600 else null)
                    }
                },
                label = { Text("Highlight", fontSize = 11.sp) }
            )
        }

        // Per-Word Font Override Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            availableFonts.take(8).forEach { font ->
                FilterChip(
                    selected = activeSpan?.fontName == font,
                    onClick = { upsertSpan { it.copy(fontName = font) } },
                    label = { Text(font, fontSize = 11.sp) }
                )
            }
        }

        if (layer.textSpans.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (activeSpan != null) {
                    TextButton(
                        onClick = {
                            onUpdate(layer.copy(textSpans = layer.textSpans.filterNot { it.start == safeStart && it.end == safeEnd }))
                        },
                        modifier = Modifier.testTag("clear_active_span_btn")
                    ) {
                        Text("Reset Range", fontSize = 11.sp)
                    }
                }
                TextButton(
                    onClick = { onUpdate(layer.copy(textSpans = emptyList())) },
                    modifier = Modifier.testTag("clear_all_spans_btn")
                ) {
                    Text("Clear All (${layer.textSpans.size})", fontSize = 11.sp)
                }
            }
        }
    }
}

/**
 * PixelLab Pro Draw Floating Dock (Brush Size, Smoothness, Neon Glow, Dashed/Dotted, Fill Inside).
 */
@Composable
fun ProDrawFloatingDock(
    settings: ProDrawSettings,
    onUpdateSettings: (ProDrawSettings) -> Unit,
    onPickDrawColor: () -> Unit,
    onPickGlowColor: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .testTag("pro_draw_dock"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(settings.brushColor))
                            .border(2.dp, colorScheme.outline, CircleShape)
                            .clickable(onClick = onPickDrawColor)
                            .testTag("draw_color_dot")
                    )
                    Text("Pro Draw", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(
                        "${settings.brushSize.roundToInt()}px",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onDone, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Size", fontSize = 11.sp, color = colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(min = 42.dp))
                StudioSlider(
                    value = settings.brushSize,
                    onValueChange = { onUpdateSettings(settings.copy(brushSize = it)) },
                    valueRange = 2f..64f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${settings.brushSize.roundToInt()}px",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = colorScheme.primary,
                    modifier = Modifier.widthIn(min = 38.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Smooth", fontSize = 11.sp, color = colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(min = 42.dp))
                StudioSlider(
                    value = settings.smoothing,
                    onValueChange = { onUpdateSettings(settings.copy(smoothing = it)) },
                    valueRange = 0f..1f,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pro_draw_smoothing_slider")
                )
                Text(
                    if (settings.smoothing <= 0.02f) "Off" else "${(settings.smoothing * 100).roundToInt()}%",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = colorScheme.primary,
                    modifier = Modifier.widthIn(min = 38.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Stabilizer:", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                listOf(
                    0f to "Off",
                    0.35f to "Light",
                    0.65f to "Smooth",
                    0.92f to "Ultra"
                ).forEach { (level, label) ->
                    FilterChip(
                        selected = kotlin.math.abs(settings.smoothing - level) < 0.06f,
                        onClick = { onUpdateSettings(settings.copy(smoothing = level)) },
                        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pro_draw_smooth_chip_${label.lowercase()}")
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = settings.neonGlowEnabled,
                    onClick = { onUpdateSettings(settings.copy(neonGlowEnabled = !settings.neonGlowEnabled)) },
                    label = { Text("Neon Glow", fontSize = 11.sp) },
                    modifier = Modifier.testTag("draw_neon_toggle")
                )
                if (settings.neonGlowEnabled) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(settings.neonGlowColor))
                            .border(2.dp, colorScheme.primary, CircleShape)
                            .clickable(onClick = onPickGlowColor)
                    )
                }
                FilterChip(
                    selected = settings.dashedEnabled,
                    onClick = {
                        onUpdateSettings(
                            settings.copy(
                                dashedEnabled = !settings.dashedEnabled,
                                dottedEnabled = false
                            )
                        )
                    },
                    label = { Text("Dashed", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = settings.dottedEnabled,
                    onClick = {
                        onUpdateSettings(
                            settings.copy(
                                dottedEnabled = !settings.dottedEnabled,
                                dashedEnabled = false
                            )
                        )
                    },
                    label = { Text("Dotted", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = settings.fillInsideEnabled,
                    onClick = { onUpdateSettings(settings.copy(fillInsideEnabled = !settings.fillInsideEnabled)) },
                    label = { Text("Fill Inside", fontSize = 11.sp) },
                    modifier = Modifier.testTag("draw_fill_inside_toggle")
                )
                FilterChip(
                    selected = settings.pressureSensitivityEnabled,
                    onClick = { onUpdateSettings(settings.copy(pressureSensitivityEnabled = !settings.pressureSensitivityEnabled)) },
                    label = { Text("Stylus Pressure", fontSize = 11.sp) },
                    modifier = Modifier.testTag("pro_draw_pressure_chip")
                )
                FilterChip(
                    selected = settings.palmRejectionEnabled,
                    onClick = { onUpdateSettings(settings.copy(palmRejectionEnabled = !settings.palmRejectionEnabled)) },
                    label = { Text("Palm Reject", fontSize = 11.sp) },
                    modifier = Modifier.testTag("pro_draw_palm_rejection_chip")
                )
            }

            // Brush Tip / Textured Brush Engine Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("pro_draw_nib_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Brush:", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                val nibLabels = listOf(
                    BrushNibType.STANDARD to "Smooth",
                    BrushNibType.CALLIGRAPHIC_FLAT to "Flat",
                    BrushNibType.CALLIGRAPHIC_ANGLED to "Calligraphy",
                    BrushNibType.ARTISTIC_TAPER to "Taper",
                    BrushNibType.CHARCOAL_TEXTURE to "Charcoal",
                    BrushNibType.SPRAY_MIST to "Spray Mist",
                    BrushNibType.WATERCOLOR_WASH to "Watercolor"
                )
                nibLabels.forEach { (nib, label) ->
                    FilterChip(
                        selected = settings.brushNibType == nib,
                        onClick = { onUpdateSettings(settings.copy(brushNibType = nib)) },
                        label = { Text(label, fontSize = 11.sp) },
                        modifier = Modifier.testTag("pro_draw_nib_${nib.name.lowercase()}")
                    )
                }
            }

            if (settings.neonGlowEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Glow Radius", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    StudioSlider(
                        value = settings.neonGlowRadius,
                        onValueChange = { onUpdateSettings(settings.copy(neonGlowRadius = it)) },
                        valueRange = 4f..40f,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("draw_glow_radius_slider")
                    )
                    Text(
                        "${settings.neonGlowRadius.roundToInt()}px",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = colorScheme.primary
                    )
                }
            }

            // Live Symmetry & Mandala Drawing Mode Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("symmetry_mode_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Symmetry:", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                SymmetryMode.values().forEach { mode ->
                    FilterChip(
                        selected = settings.symmetryMode == mode,
                        onClick = { onUpdateSettings(settings.copy(symmetryMode = mode)) },
                        label = { Text(mode.label, fontSize = 11.sp) },
                        modifier = Modifier.testTag("symmetry_mode_${mode.name.lowercase()}")
                    )
                }
                if (settings.symmetryMode == SymmetryMode.RADIAL) {
                    listOf(4, 6, 8, 12).forEach { axes ->
                        FilterChip(
                            selected = settings.radialAxes == axes,
                            onClick = { onUpdateSettings(settings.copy(radialAxes = axes)) },
                            label = { Text("${axes}x", fontSize = 11.sp) },
                            modifier = Modifier.testTag("symmetry_axes_$axes")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Illustrator Multi-Artboard / Multi-Page Strip Bar.
 */
@Composable
fun ArtboardStripBar(
    artboards: List<ArtboardPage>,
    activeIndex: Int,
    onSwitch: (Int) -> Unit,
    onAdd: () -> Unit,
    onDuplicate: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onUpdatePage: (index: Int, name: String, width: Float, height: Float) -> Unit = { _, _, _, _ -> },
    overviewMode: Boolean = false,
    onToggleOverview: () -> Unit = {},
    onClose: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    editingIndex?.let { idx ->
        val page = artboards.getOrNull(idx)
        if (page != null) {
            var nameText by remember(idx, page.name) { mutableStateOf(page.name) }
            var widthText by remember(idx, page.width) { mutableStateOf(page.width.roundToInt().toString()) }
            var heightText by remember(idx, page.height) { mutableStateOf(page.height.roundToInt().toString()) }
            AlertDialog(
                onDismissRequest = { editingIndex = null },
                containerColor = com.example.ui.theme.LocalHyperColors.current.cardSurface,
                tonalElevation = 0.dp,
                shape = RoundedCornerShape(24.dp),
                title = { Text("Edit Artboard Page") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = nameText,
                            onValueChange = { nameText = it },
                            label = { Text("Page Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("artboard_edit_name_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = widthText,
                                onValueChange = { widthText = it.filter(Char::isDigit) },
                                label = { Text("Width") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("artboard_edit_width_input")
                            )
                            OutlinedTextField(
                                value = heightText,
                                onValueChange = { heightText = it.filter(Char::isDigit) },
                                label = { Text("Height") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("artboard_edit_height_input")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                Triple("1:1", 1080, 1080),
                                Triple("Story", 1080, 1920),
                                Triple("YT 16:9", 1920, 1080),
                                Triple("Poster", 800, 1000)
                            ).forEach { (lbl, pw, ph) ->
                                AssistChip(
                                    onClick = {
                                        widthText = pw.toString()
                                        heightText = ph.toString()
                                    },
                                    label = { Text(lbl, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val w = widthText.toFloatOrNull()?.coerceIn(64f, 8192f) ?: page.width
                            val h = heightText.toFloatOrNull()?.coerceIn(64f, 8192f) ?: page.height
                            onUpdatePage(idx, nameText.ifBlank { page.name }, w, h)
                            editingIndex = null
                        },
                        modifier = Modifier.testTag("artboard_edit_save_btn")
                    ) { Text("Apply") }
                },
                dismissButton = {
                    TextButton(onClick = { editingIndex = null }) { Text("Cancel") }
                }
            )
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("artboard_strip_bar"),
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                artboards.forEachIndexed { idx, page ->
                    val isSelected = idx == activeIndex
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerLowest,
                        border = BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) colorScheme.primary else colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .clickable { onSwitch(idx) }
                            .testTag("artboard_page_chip_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column {
                                Text(
                                    page.name,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                )
                                Text(
                                    "${page.width.toInt()}×${page.height.toInt()} • ${page.layers.size}L",
                                    fontSize = 9.sp,
                                    fontFamily = MonoFontFamily,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                IconButton(
                                    onClick = { editingIndex = idx },
                                    modifier = Modifier.size(48.dp).testTag("edit_artboard_page_btn")
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit Artboard Size & Name", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onDuplicate(idx) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate Artboard", modifier = Modifier.size(18.dp))
                                }
                                if (artboards.size > 1) {
                                    IconButton(
                                        onClick = { onDelete(idx) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete Artboard", tint = colorScheme.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            FilledTonalIconButton(
                onClick = onToggleOverview,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (overviewMode) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest
                ),
                modifier = Modifier.size(48.dp).testTag("artboard_overview_toggle")
            ) {
                Icon(Icons.Rounded.GridView, contentDescription = "Side-by-Side Artboard Overview", modifier = Modifier.size(20.dp))
            }
            FilledTonalIconButton(
                onClick = onAdd,
                modifier = Modifier.size(48.dp).testTag("add_artboard_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Artboard")
            }
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Close Artboards", modifier = Modifier.size(20.dp))
            }
        }
    }
}
