package com.example.ui.editor

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.GradientStop
import com.example.ui.theme.MonoFontFamily
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Full-featured Adobe Illustrator-style Multi-Stop Gradient Editor supporting:
 * - Linear, Radial, and Sweep (Conic) gradient modes with live 2D shader preview
 * - Direct touch-draggable Color Stop pins and per-segment Mid-Point diamonds (◆)
 * - Tap-to-insert stops on the gradient ramp with midpoint-aware color sampling
 * - Per-stop color picker, position (0..100%), opacity (0..100%), and segment mid-point (5..95%)
 * - Focal center (X/Y), radial radius scale, linear/sweep rotation angle, Reverse, Distribute, and Studio Presets
 */
@Composable
fun MultiStopGradientEditor(
    layer: DesignLayer,
    activeStopIndex: Int,
    onSelectStopIndex: (Int) -> Unit,
    onUpdateLayer: (DesignLayer) -> Unit,
    onPickStopColor: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val stops = remember(layer.gradientStops, layer.fillColor, layer.fillColorEnd) {
        effectiveGradientStops(layer)
    }
    val expandedStops = remember(stops) {
        expandGradientStopsWithMidpoints(stops)
    }
    val safeIndex = activeStopIndex.coerceIn(0, stops.lastIndex)
    val selectedStop = stops[safeIndex]

    // null = editing Color Stop [safeIndex]; non-null = editing Mid-Point diamond between stop[i] and stop[i+1]
    var selectedMidpointIndex by remember(layer.id) { mutableStateOf<Int?>(null) }
    val activeMidpointIndex = selectedMidpointIndex?.takeIf { it in 0 until stops.lastIndex }

    val effectiveGradientType = when (layer.fillType) {
        FillType.RADIAL_GRADIENT -> FillType.RADIAL_GRADIENT
        FillType.SWEEP_GRADIENT -> FillType.SWEEP_GRADIENT
        else -> FillType.LINEAR_GRADIENT
    }

    fun commitStops(
        nextStops: List<GradientStop>,
        selectIdx: Int = safeIndex,
        keepMidpointSelection: Int? = activeMidpointIndex
    ) {
        val sorted = nextStops.sortedBy { it.offset }
        val clampedIdx = selectIdx.coerceIn(0, sorted.lastIndex)
        selectedMidpointIndex = keepMidpointSelection?.takeIf { it in 0 until sorted.lastIndex }
        onSelectStopIndex(clampedIdx)
        onUpdateLayer(
            layer.copy(
                fillEnabled = true,
                fillType = effectiveGradientType,
                gradientStops = sorted,
                fillColor = sorted.first().color,
                fillColorEnd = sorted.last().color
            )
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("multi_stop_gradient_editor"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Live 2D Shader Preview + Gradient Type Switcher + Utility Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GradientLivePreviewSwatch(
                fillType = effectiveGradientType,
                expandedStops = expandedStops,
                angleDegrees = layer.fillGradientAngle,
                centerX = layer.gradientCenterX,
                centerY = layer.gradientCenterY,
                radiusScale = layer.gradientRadiusScale,
                modifier = Modifier
                    .size(68.dp)
                    .testTag("gradient_live_preview")
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExpressiveConnectedToggleGroup(
                    options = listOf(
                        FillType.LINEAR_GRADIENT,
                        FillType.RADIAL_GRADIENT,
                        FillType.SWEEP_GRADIENT
                    ),
                    selectedOption = effectiveGradientType,
                    onSelect = { nextMode ->
                        onUpdateLayer(
                            layer.copy(
                                fillEnabled = true,
                                fillType = nextMode,
                                gradientStops = stops,
                                fillColor = stops.first().color,
                                fillColorEnd = stops.last().color
                            )
                        )
                    },
                    labelProvider = {
                        when (it) {
                            FillType.RADIAL_GRADIENT -> "Radial"
                            FillType.SWEEP_GRADIENT -> "Sweep"
                            else -> "Linear"
                        }
                    },
                    testTagPrefix = "gradient_editor_type"
                )

                // Quick Ramp Actions: Reverse, Distribute, Reset Mid-Points
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GradientMiniActionChip(
                        label = "Reverse",
                        icon = Icons.Rounded.SwapHoriz,
                        onClick = {
                            val n = stops.size
                            val reversed = List(n) { k ->
                                val oldIdx = n - 1 - k
                                val mirroredMid = if (k < n - 1) {
                                    (1f - stops[oldIdx - 1].midpoint).coerceIn(0.05f, 0.95f)
                                } else {
                                    0.5f
                                }
                                GradientStop(
                                    offset = (1f - stops[oldIdx].offset).coerceIn(0f, 1f),
                                    color = stops[oldIdx].color,
                                    midpoint = mirroredMid
                                )
                            }
                            commitStops(
                                nextStops = reversed,
                                selectIdx = (n - 1 - safeIndex).coerceIn(0, n - 1),
                                keepMidpointSelection = null
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gradient_reverse_button")
                    )

                    GradientMiniActionChip(
                        label = "Even",
                        icon = Icons.Rounded.AlignHorizontalCenter,
                        onClick = {
                            val denom = (stops.size - 1).coerceAtLeast(1).toFloat()
                            val distributed = stops.mapIndexed { idx, s ->
                                s.copy(offset = (idx / denom).coerceIn(0f, 1f))
                            }
                            commitStops(distributed, safeIndex, activeMidpointIndex)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gradient_distribute_button")
                    )

                    GradientMiniActionChip(
                        label = "Mid 50%",
                        icon = Icons.Rounded.RestartAlt,
                        onClick = {
                            val reset = stops.map { it.copy(midpoint = 0.5f) }
                            commitStops(reset, safeIndex, activeMidpointIndex)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gradient_reset_midpoints_button")
                    )
                }
            }
        }

        // 2. Interactive Touch-Draggable Ramp (Mid-Point Diamonds + Gradient Bar + Stop Pins)
        InteractiveGradientRampCanvas(
            stops = stops,
            expandedStops = expandedStops,
            selectedStopIndex = safeIndex,
            selectedMidpointIndex = activeMidpointIndex,
            onSelectStop = { idx ->
                selectedMidpointIndex = null
                onSelectStopIndex(idx)
            },
            onSelectMidpoint = { mIdx ->
                selectedMidpointIndex = mIdx
            },
            onInsertStopAt = { tapOffset ->
                val sampledColor = sampleGradientColorAt(stops, tapOffset)
                val inserted = GradientStop(
                    offset = tapOffset.coerceIn(0f, 1f),
                    color = sampledColor,
                    midpoint = 0.5f
                )
                val next = (stops + inserted).sortedBy { it.offset }
                val newIdx = next.indexOfFirst { abs(it.offset - inserted.offset) < 0.0005f && it.color == sampledColor }
                    .coerceAtLeast(0)
                commitStops(next, newIdx, keepMidpointSelection = null)
            },
            onDragStop = { draggedIdx, newOffset ->
                val targetStop = stops.getOrNull(draggedIdx) ?: return@InteractiveGradientRampCanvas draggedIdx
                val updatedStop = targetStop.copy(offset = newOffset.coerceIn(0f, 1f))
                val indexed = stops.mapIndexed { i, s -> i to (if (i == draggedIdx) updatedStop else s) }
                val sorted = indexed.sortedBy { it.second.offset }
                val newIndex = sorted.indexOfFirst { it.first == draggedIdx }.coerceAtLeast(0)
                commitStops(sorted.map { it.second }, newIndex, keepMidpointSelection = null)
                newIndex
            },
            onDragMidpoint = { mIdx, newMidpoint ->
                if (mIdx !in 0 until stops.lastIndex) return@InteractiveGradientRampCanvas
                val mutable = stops.toMutableList()
                mutable[mIdx] = mutable[mIdx].copy(midpoint = newMidpoint.coerceIn(0.05f, 0.95f))
                commitStops(mutable, safeIndex, keepMidpointSelection = mIdx)
            }
        )

        // 3. Interleaved Accessible Stop & Mid-Point Chip Strip + Add / Delete
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            stops.forEachIndexed { idx, stop ->
                val isStopSelected = activeMidpointIndex == null && idx == safeIndex
                Surface(
                    onClick = {
                        selectedMidpointIndex = null
                        onSelectStopIndex(idx)
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isStopSelected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                    border = BorderStroke(
                        width = if (isStopSelected) 2.dp else 1.dp,
                        color = if (isStopSelected) colorScheme.primary else colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("gradient_stop_pin_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color(stop.color))
                                .border(1.dp, colorScheme.outline, CircleShape)
                        )
                        Text(
                            text = "${(stop.offset * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            fontWeight = if (isStopSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }

                // Interleaved Mid-Point Diamond selector between stop[idx] and stop[idx + 1]
                if (idx < stops.lastIndex) {
                    val isMidSelected = activeMidpointIndex == idx
                    Surface(
                        onClick = { selectedMidpointIndex = idx },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isMidSelected) colorScheme.tertiaryContainer else colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            width = if (isMidSelected) 2.dp else 1.dp,
                            color = if (isMidSelected) colorScheme.tertiary else colorScheme.outlineVariant.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("gradient_midpoint_pin_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "◆",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isMidSelected) colorScheme.onTertiaryContainer else colorScheme.primary
                            )
                            Text(
                                text = "${(stop.midpoint * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                fontWeight = if (isMidSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isMidSelected) colorScheme.onTertiaryContainer else colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            FilledTonalIconButton(
                onClick = {
                    val midOffset = if (safeIndex < stops.lastIndex) {
                        (stops[safeIndex].offset + stops[safeIndex + 1].offset) / 2f
                    } else {
                        ((stops[safeIndex].offset + stops[(safeIndex - 1).coerceAtLeast(0)].offset) / 2f)
                            .coerceIn(0.05f, 0.95f)
                    }
                    val sampledColor = sampleGradientColorAt(stops, midOffset)
                    val next = (stops + GradientStop(midOffset, sampledColor, 0.5f)).sortedBy { it.offset }
                    val newIdx = next.indexOfFirst { abs(it.offset - midOffset) < 0.001f }.coerceAtLeast(0)
                    commitStops(next, newIdx, keepMidpointSelection = null)
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("gradient_add_stop_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Gradient Stop", modifier = Modifier.size(20.dp))
            }

            if (stops.size > 2) {
                IconButton(
                    onClick = {
                        val next = stops.filterIndexed { i, _ -> i != safeIndex }
                        commitStops(next, (safeIndex - 1).coerceAtLeast(0), keepMidpointSelection = null)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("gradient_remove_stop_button")
                ) {
                    Icon(
                        Icons.Rounded.RemoveCircleOutline,
                        contentDescription = "Remove Gradient Stop",
                        tint = colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // 4. Contextual Detail Panel (Mid-Point Diamond vs. Color Stop)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (activeMidpointIndex != null) {
                    val leftStop = stops[activeMidpointIndex]
                    val rightStop = stops[activeMidpointIndex + 1]
                    GradientMidpointDetailControls(
                        segmentIndex = activeMidpointIndex,
                        leftColor = leftStop.color,
                        rightColor = rightStop.color,
                        midpoint = leftStop.midpoint,
                        onMidpointChange = { newMid ->
                            val mutable = stops.toMutableList()
                            mutable[activeMidpointIndex] = leftStop.copy(midpoint = newMid.coerceIn(0.05f, 0.95f))
                            commitStops(mutable, safeIndex, keepMidpointSelection = activeMidpointIndex)
                        },
                        onDone = { selectedMidpointIndex = null }
                    )
                } else {
                    GradientStopDetailControls(
                        stopIndex = safeIndex,
                        stop = selectedStop,
                        hasNextSegment = safeIndex < stops.lastIndex,
                        onPickColor = { onPickStopColor(safeIndex) },
                        onOffsetChange = { newOff ->
                            val updatedStop = selectedStop.copy(offset = newOff.coerceIn(0f, 1f))
                            val indexed = stops.mapIndexed { i, s -> i to (if (i == safeIndex) updatedStop else s) }
                            val sorted = indexed.sortedBy { it.second.offset }
                            val newIdx = sorted.indexOfFirst { it.first == safeIndex }.coerceAtLeast(0)
                            commitStops(sorted.map { it.second }, newIdx, keepMidpointSelection = null)
                        },
                        onOpacityChange = { newAlphaFraction ->
                            val alphaByte = (newAlphaFraction.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                            val updatedColor = (alphaByte shl 24) or (selectedStop.color and 0x00FFFFFF)
                            val mutable = stops.toMutableList()
                            mutable[safeIndex] = selectedStop.copy(color = updatedColor)
                            commitStops(mutable, safeIndex, keepMidpointSelection = null)
                        },
                        onMidpointChange = { newMid ->
                            val mutable = stops.toMutableList()
                            mutable[safeIndex] = selectedStop.copy(midpoint = newMid.coerceIn(0.05f, 0.95f))
                            commitStops(mutable, safeIndex, keepMidpointSelection = null)
                        }
                    )
                }
            }
        }

        // 5. Type-Specific Geometry Controls (Angle / Focal Center X & Y / Radius Scale)
        GradientGeometryControls(
            fillType = effectiveGradientType,
            angle = layer.fillGradientAngle,
            centerX = layer.gradientCenterX,
            centerY = layer.gradientCenterY,
            radiusScale = layer.gradientRadiusScale,
            onAngleChange = { onUpdateLayer(layer.copy(fillGradientAngle = it)) },
            onCenterXChange = { onUpdateLayer(layer.copy(gradientCenterX = it.coerceIn(0f, 1f))) },
            onCenterYChange = { onUpdateLayer(layer.copy(gradientCenterY = it.coerceIn(0f, 1f))) },
            onRadiusScaleChange = { onUpdateLayer(layer.copy(gradientRadiusScale = it.coerceIn(0.15f, 1.60f))) },
            onResetGeometry = {
                onUpdateLayer(
                    layer.copy(
                        fillGradientAngle = if (effectiveGradientType == FillType.SWEEP_GRADIENT) 0f else layer.fillGradientAngle,
                        gradientCenterX = 0.5f,
                        gradientCenterY = 0.5f,
                        gradientRadiusScale = 0.67f
                    )
                )
            }
        )

        // 6. One-Tap Curated Studio Multi-Stop Presets
        InspectorPropertyLabel("Studio Gradient Presets")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            studioGradientPresets().forEach { preset ->
                val presetExpanded = remember(preset.id) {
                    expandGradientStopsWithMidpoints(preset.stops).map { it.first to Color(it.second) }.toTypedArray()
                }
                Surface(
                    onClick = {
                        selectedMidpointIndex = null
                        onSelectStopIndex(0)
                        onUpdateLayer(
                            layer.copy(
                                fillEnabled = true,
                                fillType = effectiveGradientType,
                                gradientStops = preset.stops,
                                fillColor = preset.stops.first().color,
                                fillColorEnd = preset.stops.last().color
                            )
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("gradient_preset_${preset.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Brush.horizontalGradient(colorStops = presetExpanded))
                                .border(1.dp, colorScheme.outlineVariant, CircleShape)
                        )
                        Text(preset.name, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun GradientMiniActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

/**
 * Live 2D Gradient Shader preview matching VectorDrawingEngine's Linear, Radial, and Sweep geometry.
 */
@Composable
private fun GradientLivePreviewSwatch(
    fillType: FillType,
    expandedStops: List<Pair<Float, Int>>,
    angleDegrees: Float,
    centerX: Float,
    centerY: Float,
    radiusScale: Float,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val checkerLight = colorScheme.surfaceContainerHighest
    val checkerDark = colorScheme.surfaceContainerLow
    val indicatorColor = colorScheme.onPrimary

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.5.dp, colorScheme.outlineVariant, RoundedCornerShape(14.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCheckerboardBackground(checkerLight, checkerDark, tilePx = 7.dp.toPx())

            val colors = expandedStops.map { it.second }.toIntArray()
            val positions = expandedStops.map { it.first }.toFloatArray()
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val focalX = w * centerX.coerceIn(0f, 1f)
            val focalY = h * centerY.coerceIn(0f, 1f)

            val nativeShader: Shader = when (fillType) {
                FillType.RADIAL_GRADIENT -> {
                    val radius = (maxOf(w, h) * radiusScale.coerceIn(0.15f, 1.6f)).coerceAtLeast(1f)
                    android.graphics.RadialGradient(
                        focalX, focalY, radius,
                        colors, positions, Shader.TileMode.CLAMP
                    )
                }
                FillType.SWEEP_GRADIENT -> {
                    val sweep = android.graphics.SweepGradient(focalX, focalY, colors, positions)
                    if (angleDegrees != 0f) {
                        val matrix = Matrix()
                        matrix.postRotate(angleDegrees, focalX, focalY)
                        sweep.setLocalMatrix(matrix)
                    }
                    sweep
                }
                else -> {
                    val rad = Math.toRadians(angleDegrees.toDouble())
                    val dx = (cos(rad) * w * 0.5).toFloat()
                    val dy = (sin(rad) * h * 0.5).toFloat()
                    android.graphics.LinearGradient(
                        w * 0.5f - dx, h * 0.5f - dy,
                        w * 0.5f + dx, h * 0.5f + dy,
                        colors, positions, Shader.TileMode.CLAMP
                    )
                }
            }

            drawIntoCanvas { canvas ->
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = nativeShader
                }
                canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint)
            }

            // Subtle geometry indicator overlay
            when (fillType) {
                FillType.LINEAR_GRADIENT -> {
                    val rad = Math.toRadians(angleDegrees.toDouble())
                    val r = minOf(w, h) * 0.30f
                    val start = Offset(w * 0.5f - cos(rad).toFloat() * r, h * 0.5f - sin(rad).toFloat() * r)
                    val end = Offset(w * 0.5f + cos(rad).toFloat() * r, h * 0.5f + sin(rad).toFloat() * r)
                    drawLine(Color.Black.copy(alpha = 0.45f), start, end, strokeWidth = 3.dp.toPx())
                    drawLine(indicatorColor, start, end, strokeWidth = 1.5.dp.toPx())
                    drawCircle(Color.Black.copy(alpha = 0.45f), radius = 3.5.dp.toPx(), center = end)
                    drawCircle(indicatorColor, radius = 2.2.dp.toPx(), center = end)
                }
                FillType.RADIAL_GRADIENT -> {
                    val c = Offset(focalX, focalY)
                    drawCircle(Color.Black.copy(alpha = 0.45f), radius = 4.5.dp.toPx(), center = c)
                    drawCircle(indicatorColor, radius = 3.dp.toPx(), center = c)
                }
                FillType.SWEEP_GRADIENT -> {
                    val c = Offset(focalX, focalY)
                    val rad = Math.toRadians(angleDegrees.toDouble())
                    val tip = Offset(focalX + cos(rad).toFloat() * w * 0.34f, focalY + sin(rad).toFloat() * h * 0.34f)
                    drawLine(Color.Black.copy(alpha = 0.45f), c, tip, strokeWidth = 3.dp.toPx())
                    drawLine(indicatorColor, c, tip, strokeWidth = 1.5.dp.toPx())
                    drawCircle(Color.Black.copy(alpha = 0.45f), radius = 4.dp.toPx(), center = c)
                    drawCircle(indicatorColor, radius = 2.5.dp.toPx(), center = c)
                }
                else -> {}
            }
        }
    }
}

/**
 * Interactive 3-track Gradient Ramp:
 * - Top Track: draggable Mid-Point Diamonds (◆)
 * - Middle Bar: alpha checkerboard + live midpoint-expanded gradient bar (tap anywhere to insert a stop)
 * - Bottom Track: draggable Color Stop teardrop pins
 */
@Composable
private fun InteractiveGradientRampCanvas(
    stops: List<GradientStop>,
    expandedStops: List<Pair<Float, Int>>,
    selectedStopIndex: Int,
    selectedMidpointIndex: Int?,
    onSelectStop: (Int) -> Unit,
    onSelectMidpoint: (Int) -> Unit,
    onInsertStopAt: (Float) -> Unit,
    onDragStop: (Int, Float) -> Int,
    onDragMidpoint: (Int, Float) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current

    val currentStops by rememberUpdatedState(stops)
    val currentOnSelectStop by rememberUpdatedState(onSelectStop)
    val currentOnSelectMidpoint by rememberUpdatedState(onSelectMidpoint)
    val currentOnInsertStopAt by rememberUpdatedState(onInsertStopAt)
    val currentOnDragStop by rememberUpdatedState(onDragStop)
    val currentOnDragMidpoint by rememberUpdatedState(onDragMidpoint)

    val padDp = 14.dp
    val topTrackHeightDp = 24.dp
    val barHeightDp = 34.dp
    val bottomTrackHeightDp = 28.dp
    val totalHeightDp = topTrackHeightDp + barHeightDp + bottomTrackHeightDp

    val checkerLight = colorScheme.surfaceContainerHighest
    val checkerDark = colorScheme.surfaceContainerLow

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeightDp)
                .testTag("gradient_interactive_ramp")
        ) {
            val widthPx = with(density) { maxWidth.toPx() }
            val padPx = with(density) { padDp.toPx() }
            val usableWidthPx = (widthPx - padPx * 2f).coerceAtLeast(1f)
            val topTrackPx = with(density) { topTrackHeightDp.toPx() }
            val barHeightPx = with(density) { barHeightDp.toPx() }
            val barBottomPx = topTrackPx + barHeightPx
            val hitRadiusPx = with(density) { 26.dp.toPx() }

            val brushStops = remember(expandedStops) {
                expandedStops.map { it.first to Color(it.second) }.toTypedArray()
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(widthPx) {
                        detectTapGestures { pos ->
                            val list = currentStops
                            // 1. Check top track Mid-Point diamonds
                            if (pos.y <= topTrackPx + 6f && list.size >= 2) {
                                var bestMid = -1
                                var bestDist = hitRadiusPx
                                for (i in 0 until list.lastIndex) {
                                    val midOffset = list[i].offset + (list[i + 1].offset - list[i].offset) * list[i].midpoint
                                    val mx = padPx + midOffset * usableWidthPx
                                    val d = abs(pos.x - mx)
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestMid = i
                                    }
                                }
                                if (bestMid >= 0) {
                                    currentOnSelectMidpoint(bestMid)
                                    return@detectTapGestures
                                }
                            }

                            // 2. Check bottom track Color Stop pins
                            if (pos.y >= barBottomPx - 6f) {
                                var bestStop = -1
                                var bestDist = hitRadiusPx
                                list.forEachIndexed { idx, s ->
                                    val sx = padPx + s.offset * usableWidthPx
                                    val d = abs(pos.x - sx)
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestStop = idx
                                    }
                                }
                                if (bestStop >= 0) {
                                    currentOnSelectStop(bestStop)
                                    return@detectTapGestures
                                }
                            }

                            // 3. Tap directly on gradient bar -> insert a new stop with sampled color
                            if (pos.y in (topTrackPx - 2f)..(barBottomPx + 2f)) {
                                val tapOffset = ((pos.x - padPx) / usableWidthPx).coerceIn(0f, 1f)
                                currentOnInsertStopAt(tapOffset)
                            }
                        }
                    }
                    .pointerInput(widthPx) {
                        var activeDragMode = 0 // 0 = none, 1 = stop, 2 = midpoint
                        var draggingIdx = -1

                        detectHorizontalDragGestures(
                            onDragStart = { startPos ->
                                val list = currentStops
                                activeDragMode = 0
                                draggingIdx = -1

                                if (startPos.y <= topTrackPx + 10f && list.size >= 2) {
                                    var bestMid = -1
                                    var bestDist = hitRadiusPx
                                    for (i in 0 until list.lastIndex) {
                                        val midOffset = list[i].offset + (list[i + 1].offset - list[i].offset) * list[i].midpoint
                                        val mx = padPx + midOffset * usableWidthPx
                                        val d = abs(startPos.x - mx)
                                        if (d < bestDist) {
                                            bestDist = d
                                            bestMid = i
                                        }
                                    }
                                    if (bestMid >= 0) {
                                        activeDragMode = 2
                                        draggingIdx = bestMid
                                        currentOnSelectMidpoint(bestMid)
                                        return@detectHorizontalDragGestures
                                    }
                                }

                                // Otherwise find nearest color stop pin
                                var bestStop = -1
                                var bestDist = hitRadiusPx * 1.25f
                                list.forEachIndexed { idx, s ->
                                    val sx = padPx + s.offset * usableWidthPx
                                    val d = abs(startPos.x - sx)
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestStop = idx
                                    }
                                }
                                if (bestStop >= 0) {
                                    activeDragMode = 1
                                    draggingIdx = bestStop
                                    currentOnSelectStop(bestStop)
                                }
                            },
                            onDragEnd = {
                                activeDragMode = 0
                                draggingIdx = -1
                            },
                            onDragCancel = {
                                activeDragMode = 0
                                draggingIdx = -1
                            },
                            onHorizontalDrag = { change, _ ->
                                val list = currentStops
                                val rampOffset = ((change.position.x - padPx) / usableWidthPx).coerceIn(0f, 1f)
                                when (activeDragMode) {
                                    1 -> {
                                        if (draggingIdx in list.indices) {
                                            change.consume()
                                            draggingIdx = currentOnDragStop(draggingIdx, rampOffset)
                                        }
                                    }
                                    2 -> {
                                        if (draggingIdx in 0 until list.lastIndex) {
                                            val a = list[draggingIdx]
                                            val b = list[draggingIdx + 1]
                                            val span = (b.offset - a.offset)
                                            if (span > 0.005f) {
                                                change.consume()
                                                val newMid = ((rampOffset - a.offset) / span).coerceIn(0.05f, 0.95f)
                                                currentOnDragMidpoint(draggingIdx, newMid)
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    }
            ) {
                val barRectTopLeft = Offset(padPx, topTrackPx)
                val barRectSize = Size(usableWidthPx, barHeightPx)
                val corner = CornerRadius(10.dp.toPx(), 10.dp.toPx())

                // Draw checkerboard alpha backing inside the gradient bar
                val tile = 6.dp.toPx()
                val cols = (usableWidthPx / tile).toInt() + 1
                val rows = (barHeightPx / tile).toInt() + 1
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val x = padPx + c * tile
                        val y = topTrackPx + r * tile
                        val rw = minOf(tile, padPx + usableWidthPx - x)
                        val rh = minOf(tile, topTrackPx + barHeightPx - y)
                        if (rw > 0f && rh > 0f) {
                            drawRect(
                                color = if ((r + c) % 2 == 0) checkerLight else checkerDark,
                                topLeft = Offset(x, y),
                                size = Size(rw, rh)
                            )
                        }
                    }
                }

                // Draw actual midpoint-expanded gradient ramp bar
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colorStops = brushStops,
                        startX = padPx,
                        endX = padPx + usableWidthPx
                    ),
                    topLeft = barRectTopLeft,
                    size = barRectSize,
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = colorScheme.outlineVariant,
                    topLeft = barRectTopLeft,
                    size = barRectSize,
                    cornerRadius = corner,
                    style = Stroke(width = 1.2.dp.toPx())
                )

                // Draw Mid-Point Diamonds (◆) on Top Track
                val diamondCy = topTrackPx * 0.48f
                val diamondRadius = 6.5.dp.toPx()
                for (i in 0 until stops.lastIndex) {
                    val a = stops[i]
                    val b = stops[i + 1]
                    val midOffset = a.offset + (b.offset - a.offset) * a.midpoint
                    val cx = padPx + midOffset * usableWidthPx
                    val isSelected = selectedMidpointIndex == i

                    val r = if (isSelected) diamondRadius * 1.2f else diamondRadius
                    val diamond = Path().apply {
                        moveTo(cx, diamondCy - r)
                        lineTo(cx + r, diamondCy)
                        lineTo(cx, diamondCy + r)
                        lineTo(cx - r, diamondCy)
                        close()
                    }
                    // Connecting stem down to bar
                    drawLine(
                        color = if (isSelected) colorScheme.tertiary else colorScheme.outlineVariant,
                        start = Offset(cx, diamondCy + r),
                        end = Offset(cx, topTrackPx),
                        strokeWidth = if (isSelected) 2.dp.toPx() else 1.dp.toPx()
                    )
                    drawPath(
                        path = diamond,
                        color = if (isSelected) colorScheme.tertiary else colorScheme.surface
                    )
                    drawPath(
                        path = diamond,
                        color = if (isSelected) colorScheme.onTertiary else colorScheme.onSurfaceVariant,
                        style = Stroke(width = if (isSelected) 1.8.dp.toPx() else 1.2.dp.toPx())
                    )
                }

                // Draw Color Stop Pins on Bottom Track
                val pinCy = barBottomPx + (totalHeightDp.toPx() - barBottomPx) * 0.56f
                stops.forEachIndexed { idx, stop ->
                    val cx = padPx + stop.offset * usableWidthPx
                    val isSelected = selectedMidpointIndex == null && idx == selectedStopIndex
                    val pinRadius = if (isSelected) 9.5.dp.toPx() else 7.5.dp.toPx()

                    // Pointer triangle connecting up to bar
                    val pointer = Path().apply {
                        moveTo(cx, barBottomPx - 1.dp.toPx())
                        lineTo(cx - 4.5.dp.toPx(), pinCy - pinRadius * 0.6f)
                        lineTo(cx + 4.5.dp.toPx(), pinCy - pinRadius * 0.6f)
                        close()
                    }
                    drawPath(
                        path = pointer,
                        color = if (isSelected) colorScheme.primary else colorScheme.outline
                    )

                    // Outer ring + alpha backing + stop color fill
                    drawCircle(
                        color = if (isSelected) colorScheme.primary else colorScheme.outline,
                        radius = pinRadius + 2.dp.toPx(),
                        center = Offset(cx, pinCy)
                    )
                    drawCircle(
                        color = colorScheme.surface,
                        radius = pinRadius,
                        center = Offset(cx, pinCy)
                    )
                    drawCircle(
                        color = Color(stop.color),
                        radius = pinRadius - 1.dp.toPx(),
                        center = Offset(cx, pinCy)
                    )
                }
            }
        }

        Text(
            text = "Tap ramp to add stop  •  Drag pins & ◆ mid-points",
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GradientStopDetailControls(
    stopIndex: Int,
    stop: GradientStop,
    hasNextSegment: Boolean,
    onPickColor: () -> Unit,
    onOffsetChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onMidpointChange: (Float) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val stopAlpha = remember(stop.color) { ((stop.color ushr 24) and 0xFF) / 255f }

    InspectorColorRow(
        label = "Stop #${stopIndex + 1} Color",
        colorInt = stop.color,
        onClick = onPickColor,
        testTag = "gradient_stop_color_button"
    )

    InspectorPropertyLabel("Position (${(stop.offset * 100).roundToInt()}%)")
    InspectorSlider(
        value = stop.offset,
        min = 0f,
        max = 1f,
        onValueChange = onOffsetChange,
        modifier = Modifier.testTag("gradient_stop_position_slider")
    )

    InspectorPropertyLabel("Stop Opacity (${(stopAlpha * 100).roundToInt()}%)")
    InspectorSlider(
        value = stopAlpha,
        min = 0f,
        max = 1f,
        onValueChange = onOpacityChange,
        modifier = Modifier.testTag("gradient_stop_opacity_slider")
    )

    if (hasNextSegment) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InspectorPropertyLabel(
                label = "Mid-Point ◆ #${stopIndex + 1}→#${stopIndex + 2} (${(stop.midpoint * 100).roundToInt()}%)",
                modifier = Modifier.weight(1f)
            )
            if (abs(stop.midpoint - 0.5f) > 0.01f) {
                TextButton(
                    onClick = { onMidpointChange(0.5f) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("50%", style = MaterialTheme.typography.labelSmall, color = colorScheme.primary)
                }
            }
        }
        InspectorSlider(
            value = stop.midpoint,
            min = 0.05f,
            max = 0.95f,
            onValueChange = onMidpointChange,
            modifier = Modifier.testTag("gradient_inline_midpoint_slider")
        )
    }
}

@Composable
private fun GradientMidpointDetailControls(
    segmentIndex: Int,
    leftColor: Int,
    rightColor: Int,
    midpoint: Float,
    onMidpointChange: (Float) -> Unit,
    onDone: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(Color(leftColor))
                .border(1.dp, colorScheme.outline, CircleShape)
        )
        Text("◆", style = MaterialTheme.typography.labelMedium, color = colorScheme.tertiary)
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(Color(rightColor))
                .border(1.dp, colorScheme.outline, CircleShape)
        )
        Text(
            text = "Mid-Point #${segmentIndex + 1}→#${segmentIndex + 2} (${(midpoint * 100).roundToInt()}%)",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = onDone,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            modifier = Modifier.testTag("gradient_midpoint_done_button")
        ) {
            Text("Stop", style = MaterialTheme.typography.labelSmall)
        }
    }

    InspectorSlider(
        value = midpoint,
        min = 0.05f,
        max = 0.95f,
        onValueChange = onMidpointChange,
        modifier = Modifier.testTag("gradient_midpoint_slider")
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(0.25f to "25%", 0.50f to "50%", 0.75f to "75%").forEach { (target, label) ->
            val selected = abs(midpoint - target) < 0.02f
            FilterChip(
                selected = selected,
                onClick = { onMidpointChange(target) },
                label = { Text(label, fontFamily = MonoFontFamily) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("gradient_midpoint_preset_${(target * 100).roundToInt()}")
            )
        }
    }
}

@Composable
private fun GradientGeometryControls(
    fillType: FillType,
    angle: Float,
    centerX: Float,
    centerY: Float,
    radiusScale: Float,
    onAngleChange: (Float) -> Unit,
    onCenterXChange: (Float) -> Unit,
    onCenterYChange: (Float) -> Unit,
    onRadiusScaleChange: (Float) -> Unit,
    onResetGeometry: () -> Unit
) {
    when (fillType) {
        FillType.LINEAR_GRADIENT -> {
            InspectorPropertyLabel("Gradient Angle (${angle.roundToInt()}°)")
            InspectorSlider(
                value = angle,
                min = 0f,
                max = 360f,
                onValueChange = onAngleChange,
                modifier = Modifier.testTag("gradient_angle_slider")
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0f, 45f, 90f, 135f, 180f, 270f).forEach { presetAngle ->
                    FilterChip(
                        selected = abs(angle - presetAngle) < 2f,
                        onClick = { onAngleChange(presetAngle) },
                        label = { Text("${presetAngle.toInt()}°", fontFamily = MonoFontFamily) },
                        modifier = Modifier.testTag("gradient_angle_preset_${presetAngle.toInt()}")
                    )
                }
            }
        }

        FillType.RADIAL_GRADIENT -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InspectorPropertyLabel("Radial Focal & Radius", modifier = Modifier.weight(1f))
                TextButton(
                    onClick = onResetGeometry,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("gradient_reset_center_button")
                ) {
                    Text("Reset Center", style = MaterialTheme.typography.labelSmall)
                }
            }
            InspectorPropertyLabel("Center X (${(centerX * 100).roundToInt()}%)")
            InspectorSlider(
                value = centerX,
                min = 0f,
                max = 1f,
                onValueChange = onCenterXChange,
                modifier = Modifier.testTag("gradient_center_x_slider")
            )
            InspectorPropertyLabel("Center Y (${(centerY * 100).roundToInt()}%)")
            InspectorSlider(
                value = centerY,
                min = 0f,
                max = 1f,
                onValueChange = onCenterYChange,
                modifier = Modifier.testTag("gradient_center_y_slider")
            )
            InspectorPropertyLabel("Radius Scale (${(radiusScale * 100).roundToInt()}%)")
            InspectorSlider(
                value = radiusScale,
                min = 0.15f,
                max = 1.60f,
                onValueChange = onRadiusScaleChange,
                modifier = Modifier.testTag("gradient_radius_slider")
            )
        }

        FillType.SWEEP_GRADIENT -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InspectorPropertyLabel("Sweep Angle & Origin", modifier = Modifier.weight(1f))
                TextButton(
                    onClick = onResetGeometry,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("gradient_reset_center_button")
                ) {
                    Text("Reset Center", style = MaterialTheme.typography.labelSmall)
                }
            }
            InspectorPropertyLabel("Start Angle (${angle.roundToInt()}°)")
            InspectorSlider(
                value = angle,
                min = 0f,
                max = 360f,
                onValueChange = onAngleChange,
                modifier = Modifier.testTag("gradient_angle_slider")
            )
            InspectorPropertyLabel("Center X (${(centerX * 100).roundToInt()}%)")
            InspectorSlider(
                value = centerX,
                min = 0f,
                max = 1f,
                onValueChange = onCenterXChange,
                modifier = Modifier.testTag("gradient_center_x_slider")
            )
            InspectorPropertyLabel("Center Y (${(centerY * 100).roundToInt()}%)")
            InspectorSlider(
                value = centerY,
                min = 0f,
                max = 1f,
                onValueChange = onCenterYChange,
                modifier = Modifier.testTag("gradient_center_y_slider")
            )
        }

        else -> {}
    }
}

private fun DrawScope.drawCheckerboardBackground(
    lightColor: Color,
    darkColor: Color,
    tilePx: Float
) {
    val cols = (size.width / tilePx).toInt() + 1
    val rows = (size.height / tilePx).toInt() + 1
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            drawRect(
                color = if ((r + c) % 2 == 0) lightColor else darkColor,
                topLeft = Offset(c * tilePx, r * tilePx),
                size = Size(tilePx, tilePx)
            )
        }
    }
}
