package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.GradientStop
import com.example.ui.theme.MonoFontFamily
import kotlin.math.pow
import kotlin.math.roundToInt

// MultiStopGradientEditor moved to dedicated MultiStopGradientEditor.kt


/**
 * Photoshop-style Levels Tonal Transfer Curve preview showing Black, Gamma, and White point mapping.
 */
@Composable
fun LevelsCurvePreview(
    blackPoint: Float,
    gamma: Float,
    whitePoint: Float,
    modifier: Modifier = Modifier,
    histogram: com.example.ui.canvas.ColorGradingEngine.RgbHistogram? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val gridColor = colorScheme.outlineVariant.copy(alpha = 0.5f)
    val curveColor = colorScheme.primary
    val fillTint = colorScheme.primary.copy(alpha = 0.16f)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
            .testTag("levels_curve_preview")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            RgbHistogramOverlay(
                histogram = histogram,
                modifier = Modifier.matchParentSize().padding(8.dp)
            )
            Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                val w = size.width
                val h = size.height
                // 4x4 reference grid
                for (i in 1..3) {
                    val gx = w * (i / 4f)
                    val gy = h * (i / 4f)
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                }
                // Diagonal neutral line
                drawLine(gridColor, Offset(0f, h), Offset(w, 0f), strokeWidth = 1.2f)

                val blk = blackPoint.coerceIn(0f, 240f)
                val wht = whitePoint.coerceIn(blk + 5f, 255f)
                val invGamma = 1.0 / gamma.coerceIn(0.25f, 3.0f).toDouble()

                val curvePath = Path()
                val fillPath = Path()
                val samples = 48
                for (s in 0..samples) {
                    val input = (s.toFloat() / samples) * 255f
                    val normalized = ((input - blk) / (wht - blk)).coerceIn(0f, 1f)
                    val out = normalized.toDouble().pow(invGamma).toFloat().coerceIn(0f, 1f)
                    val px = (s.toFloat() / samples) * w
                    val py = h - out * h
                    if (s == 0) {
                        curvePath.moveTo(px, py)
                        fillPath.moveTo(px, h)
                        fillPath.lineTo(px, py)
                    } else {
                        curvePath.lineTo(px, py)
                        fillPath.lineTo(px, py)
                    }
                }
                fillPath.lineTo(w, h)
                fillPath.close()

                drawPath(fillPath, color = fillTint)
                drawPath(curvePath, color = curveColor, style = Stroke(width = 3f))
            }
        }
    }
}

/**
 * Illustrator-style Radial, Grid, & Step-and-Repeat Object Generator Dialog.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RepeatGeneratorDialog(
    sourceLayerName: String,
    onGenerate: (RepeatConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var config by remember { mutableStateOf(RepeatConfig()) }

    val previewCount = when (config.mode) {
        RepeatMode.RADIAL -> config.radialCount
        RepeatMode.GRID -> config.gridRows * config.gridCols
        RepeatMode.STEP_BLEND -> config.stepCopies
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .heightIn(max = 600.dp)
                .testTag("repeat_generator_dialog")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Repeat Object",
                            style = MaterialTheme.typography.titleMedium,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "$sourceLayerName · Creates $previewCount copies",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.primary,
                            fontFamily = MonoFontFamily
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Repeat Generator")
                    }
                }

                ExpressiveConnectedToggleGroup(
                    options = listOf(RepeatMode.RADIAL, RepeatMode.GRID, RepeatMode.STEP_BLEND),
                    selectedOption = config.mode,
                    onSelect = { config = config.copy(mode = it) },
                    labelProvider = {
                        when (it) {
                            RepeatMode.RADIAL -> "Radial"
                            RepeatMode.GRID -> "Grid"
                            RepeatMode.STEP_BLEND -> "Step Blend"
                        }
                    },
                    testTagPrefix = "repeat_mode"
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (config.mode) {
                        RepeatMode.RADIAL -> {
                            InspectorPropertyLabel("Instances (${config.radialCount})")
                            InspectorSlider(config.radialCount.toFloat(), 3f, 24f, { config = config.copy(radialCount = it.roundToInt()) })
                            InspectorPropertyLabel("Circle Radius (${config.radialRadius.roundToInt()}px)")
                            InspectorSlider(config.radialRadius, 20f, 450f, { config = config.copy(radialRadius = it) })
                            InspectorPropertyLabel("Start Angle (${config.radialStartAngle.roundToInt()}°)")
                            InspectorSlider(config.radialStartAngle, 0f, 360f, { config = config.copy(radialStartAngle = it) })
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                InspectorPropertyLabel("Auto-Rotate Around Circle", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = config.radialAutoRotate,
                                    onCheckedChange = { config = config.copy(radialAutoRotate = it) }
                                )
                            }
                        }
                        RepeatMode.GRID -> {
                            InspectorPropertyLabel("Rows (${config.gridRows})")
                            InspectorSlider(config.gridRows.toFloat(), 1f, 8f, { config = config.copy(gridRows = it.roundToInt()) })
                            InspectorPropertyLabel("Columns (${config.gridCols})")
                            InspectorSlider(config.gridCols.toFloat(), 1f, 8f, { config = config.copy(gridCols = it.roundToInt()) })
                            InspectorPropertyLabel("Horizontal Gap (${config.gridSpacingX.roundToInt()}px)")
                            InspectorSlider(config.gridSpacingX, -40f, 160f, { config = config.copy(gridSpacingX = it) })
                            InspectorPropertyLabel("Vertical Gap (${config.gridSpacingY.roundToInt()}px)")
                            InspectorSlider(config.gridSpacingY, -40f, 160f, { config = config.copy(gridSpacingY = it) })
                            InspectorPropertyLabel("Brick Row Stagger (${config.gridStaggerX.roundToInt()}px)")
                            InspectorSlider(config.gridStaggerX, 0f, 160f, { config = config.copy(gridStaggerX = it) })
                        }
                        RepeatMode.STEP_BLEND -> {
                            InspectorPropertyLabel("Step Copies (${config.stepCopies})")
                            InspectorSlider(config.stepCopies.toFloat(), 1f, 20f, { config = config.copy(stepCopies = it.roundToInt()) })
                            InspectorPropertyLabel("Offset X per Step (${config.stepDeltaX.roundToInt()}px)")
                            InspectorSlider(config.stepDeltaX, -120f, 120f, { config = config.copy(stepDeltaX = it) })
                            InspectorPropertyLabel("Offset Y per Step (${config.stepDeltaY.roundToInt()}px)")
                            InspectorSlider(config.stepDeltaY, -120f, 120f, { config = config.copy(stepDeltaY = it) })
                            InspectorPropertyLabel("Rotation per Step (${config.stepDeltaRotation.roundToInt()}°)")
                            InspectorSlider(config.stepDeltaRotation, -45f, 45f, { config = config.copy(stepDeltaRotation = it) })
                            InspectorPropertyLabel("Scale Factor (${(config.stepScaleFactor * 100).roundToInt()}%)")
                            InspectorSlider(config.stepScaleFactor, 0.7f, 1.25f, { config = config.copy(stepScaleFactor = it) })
                            InspectorPropertyLabel("Opacity Falloff (${(config.stepOpacityFactor * 100).roundToInt()}%)")
                            InspectorSlider(config.stepOpacityFactor, 0.55f, 1f, { config = config.copy(stepOpacityFactor = it) })
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InspectorPropertyLabel("Group Generated Layers", modifier = Modifier.weight(1f))
                        Switch(
                            checked = config.groupResult,
                            onCheckedChange = { config = config.copy(groupResult = it) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onGenerate(config) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("repeat_generate_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesomeMotion, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Generate")
                    }
                }
            }
        }
    }
}

/**
 * Photoshop-style Visual History Timeline Sheet allowing one-tap time-travel to any past or future state.
 */
@Composable
fun VisualHistorySheet(
    entries: List<HistoryEntry>,
    activeIndex: Int,
    onJumpToStep: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .heightIn(max = 520.dp)
                .testTag("visual_history_sheet")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = colorScheme.primary)
                        Column {
                            Text("History Timeline", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Step ${activeIndex + 1} of ${entries.size.coerceAtLeast(1)} · Tap any step to jump",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("history_sheet_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close History")
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant)

                if (entries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Make edits on the canvas to build your visual history.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        itemsIndexed(entries) { idx, entry ->
                            val isActive = idx == activeIndex
                            val isFutureRedo = idx > activeIndex
                            Surface(
                                onClick = { onJumpToStep(idx) },
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    isActive -> colorScheme.primaryContainer
                                    isFutureRedo -> colorScheme.surfaceContainerLowest.copy(alpha = 0.65f)
                                    else -> colorScheme.surfaceContainer
                                },
                                border = BorderStroke(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("history_step_$idx")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isActive) colorScheme.primary else colorScheme.surfaceContainerHighest
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily,
                                            color = if (isActive) colorScheme.onPrimary else colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isFutureRedo) colorScheme.onSurfaceVariant else colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${entry.layers.size} layers" + if (isFutureRedo) " · Redo step" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isActive) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = "Current Step",
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Floating Photoshop-style Layer Mask Brush Bar docked above the canvas when the Mask/Eraser tool is active.
 */
@Composable
fun FloatingMaskBrushBar(
    selectedLayer: DesignLayer?,
    brushSize: Float,
    brushHardness: Float,
    restoreMode: Boolean,
    onIntent: (EditorIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.5f)),
        tonalElevation = 0.dp,
        modifier = modifier
            .widthIn(max = 520.dp)
            .testTag("floating_mask_brush_bar")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = !restoreMode,
                    onClick = { onIntent(EditorIntent.SetMaskBrushRestoreMode(false)) },
                    label = { Text("Hide", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = { Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("mask_mode_hide")
                )
                FilterChip(
                    selected = restoreMode,
                    onClick = { onIntent(EditorIntent.SetMaskBrushRestoreMode(true)) },
                    label = { Text("Reveal", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = { Icon(Icons.Rounded.Brush, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("mask_mode_reveal")
                )
                Spacer(modifier = Modifier.weight(1f))
                if (selectedLayer != null) {
                    IconButton(
                        onClick = { onIntent(EditorIntent.ToggleLayerMaskInverted) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mask_invert_button")
                    ) {
                        Icon(
                            Icons.Rounded.InvertColors,
                            contentDescription = "Invert Layer Mask",
                            tint = if (selectedLayer.maskInverted) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { onIntent(EditorIntent.ToggleLayerMaskEnabled) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mask_toggle_visibility_button")
                    ) {
                        Icon(
                            if (selectedLayer.maskEnabled) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = "Toggle Mask Active",
                            tint = if (selectedLayer.maskEnabled) colorScheme.primary else colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { onIntent(EditorIntent.ClearLayerMask) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mask_clear_button")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear Layer Mask",
                            tint = colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                FilledTonalButton(
                    onClick = { onIntent(EditorIntent.SetTool(ToolType.SELECT)) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Done", style = MaterialTheme.typography.labelSmall)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Size ${brushSize.roundToInt()}px",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = colorScheme.onSurfaceVariant
                    )
                    StudioSlider(
                        value = brushSize,
                        onValueChange = { onIntent(EditorIntent.SetEraserWidth(it)) },
                        valueRange = 6f..120f
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Hardness ${(brushHardness * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = colorScheme.onSurfaceVariant
                    )
                    StudioSlider(
                        value = brushHardness,
                        onValueChange = { onIntent(EditorIntent.SetMaskBrushHardness(it)) },
                        valueRange = 0f..1f
                    )
                }
            }
        }
    }
}
