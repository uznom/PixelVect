package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.canvas.ColorGradingEngine
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

/**
 * Live translucent RGB + Luminance Histogram backdrop for Photoshop Levels and Tone Curves.
 */
@Composable
fun RgbHistogramOverlay(
    histogram: ColorGradingEngine.RgbHistogram?,
    modifier: Modifier = Modifier
) {
    if (histogram == null) return
    Canvas(modifier = modifier.testTag("rgb_histogram_canvas")) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        fun drawChannel(bins: FloatArray, fillCol: Color, strokeCol: Color) {
            if (bins.size < 2) return
            val path = Path()
            val stepX = w / (bins.size - 1).toFloat()
            path.moveTo(0f, h)
            for (i in bins.indices) {
                val x = i * stepX
                val y = h - bins[i].coerceIn(0f, 1f) * h * 0.92f
                path.lineTo(x, y)
            }
            path.lineTo(w, h)
            path.close()
            drawPath(path, color = fillCol)
            drawPath(path, color = strokeCol, style = Stroke(width = 1.2f))
        }

        drawChannel(histogram.luma, Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.25f))
        drawChannel(histogram.red, Color(0xFFFF5252).copy(alpha = 0.22f), Color(0xFFFF5252).copy(alpha = 0.55f))
        drawChannel(histogram.green, Color(0xFF00E676).copy(alpha = 0.20f), Color(0xFF00E676).copy(alpha = 0.50f))
        drawChannel(histogram.blue, Color(0xFF448AFF).copy(alpha = 0.22f), Color(0xFF448AFF).copy(alpha = 0.55f))
    }
}

/**
 * Illustrator 2D Gradient Mesh Inspector Editor (grid size, presets, per-node color selection & on-canvas handle toggle).
 */
@Composable
fun GradientMeshInspectorEditor(
    layer: DesignLayer,
    selectedNodeIndex: Int,
    meshHandlesActive: Boolean,
    onSelectNode: (Int) -> Unit,
    onPickNodeColor: () -> Unit,
    onUpdateLayer: (DesignLayer) -> Unit,
    onToggleMeshHandles: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val mesh = layer.meshGradient ?: MeshGradientData()
    val safeSelected = selectedNodeIndex.coerceIn(0, mesh.points.lastIndex.coerceAtLeast(0))

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("gradient_mesh_editor")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Gradient Mesh (${mesh.rows}×${mesh.cols})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FilterChip(
                    selected = meshHandlesActive,
                    onClick = onToggleMeshHandles,
                    label = { Text(if (meshHandlesActive) "Handles ON" else "Edit On Canvas", fontSize = 11.sp) },
                    modifier = Modifier.testTag("mesh_handles_toggle")
                )
            }

            // Grid density selector
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(2 to "2×2", 3 to "3×3", 4 to "4×4").forEach { (dim, label) ->
                    FilterChip(
                        selected = mesh.rows == dim && mesh.cols == dim,
                        onClick = {
                            val nextPts = MeshGradientData.defaultPreset("Aurora", dim, dim)
                            onSelectNode(0)
                            onUpdateLayer(layer.copy(fillType = FillType.MESH_GRADIENT, meshGradient = MeshGradientData(dim, dim, nextPts)))
                        },
                        label = { Text(label, fontSize = 11.sp) },
                        modifier = Modifier.testTag("mesh_grid_${dim}x${dim}")
                    )
                }
            }

            // Presets
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Aurora", "Sunset", "Cyber", "Ocean").forEach { preset ->
                    AssistChip(
                        onClick = {
                            val nextPts = MeshGradientData.defaultPreset(preset, mesh.rows, mesh.cols)
                            onUpdateLayer(layer.copy(fillType = FillType.MESH_GRADIENT, meshGradient = mesh.copy(points = nextPts)))
                        },
                        label = { Text(preset, fontSize = 11.sp) },
                        modifier = Modifier.testTag("mesh_preset_${preset.lowercase()}")
                    )
                }
            }

            // Interactive node color grid
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (r in 0 until mesh.rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        for (c in 0 until mesh.cols) {
                            val idx = r * mesh.cols + c
                            val pt = mesh.points.getOrNull(idx) ?: continue
                            val isSel = idx == safeSelected
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(pt.color))
                                    .border(
                                        width = if (isSel) 3.dp else 1.dp,
                                        color = if (isSel) colorScheme.primary else Color.White.copy(alpha = 0.8f),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        onSelectNode(idx)
                                        onPickNodeColor()
                                    }
                                    .testTag("mesh_node_$idx")
                            )
                        }
                    }
                }
            }

            Text(
                text = "Tap any mesh node above to pick its color, or enable Edit On Canvas to drag vertices.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Illustrator Seamless Pattern / Tile Maker Inspector Editor.
 */
@Composable
fun SeamlessPatternInspectorEditor(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onPickFgColor: () -> Unit,
    onPickBgColor: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val pat = layer.patternFill ?: PatternFillData(foregroundColor = layer.fillColor)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("seamless_pattern_editor")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Seamless Pattern Maker", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)

            // Motif chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PatternMotif.values().forEach { motif ->
                    FilterChip(
                        selected = pat.motif == motif,
                        onClick = { onUpdateLayer(layer.copy(fillType = FillType.PATTERN, patternFill = pat.copy(motif = motif))) },
                        label = { Text(motif.label, fontSize = 11.sp) },
                        modifier = Modifier.testTag("pattern_motif_${motif.name.lowercase()}")
                    )
                }
            }

            // Tile mode chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PatternTileMode.values().forEach { mode ->
                    FilterChip(
                        selected = pat.tileMode == mode,
                        onClick = { onUpdateLayer(layer.copy(fillType = FillType.PATTERN, patternFill = pat.copy(tileMode = mode))) },
                        label = { Text(mode.label, fontSize = 11.sp) },
                        modifier = Modifier.testTag("pattern_tile_${mode.name.lowercase()}")
                    )
                }
            }

            // Foreground & Background color wells
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPickFgColor,
                    modifier = Modifier.weight(1f).testTag("pattern_fg_color_btn"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(Color(pat.foregroundColor)).border(1.dp, colorScheme.outline, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text("Motif", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onPickBgColor,
                    modifier = Modifier.weight(1f).testTag("pattern_bg_color_btn"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(Color(pat.backgroundColor)).border(1.dp, colorScheme.outline, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text("Tile BG", fontSize = 12.sp)
                }
            }

            // Scale, Spacing, Rotation sliders
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Tile Scale", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    Text("${(pat.scale * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                StudioSlider(
                    value = pat.scale,
                    onValueChange = { onUpdateLayer(layer.copy(fillType = FillType.PATTERN, patternFill = pat.copy(scale = it))) },
                    valueRange = 0.35f..3f,
                    modifier = Modifier.fillMaxWidth().testTag("pattern_scale_slider")
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Gap Spacing", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    Text("${(pat.spacing * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                StudioSlider(
                    value = pat.spacing,
                    onValueChange = { onUpdateLayer(layer.copy(fillType = FillType.PATTERN, patternFill = pat.copy(spacing = it))) },
                    valueRange = 0f..1.2f,
                    modifier = Modifier.fillMaxWidth().testTag("pattern_spacing_slider")
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Tile Rotation", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    Text("${pat.rotation.roundToInt()}°", fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                StudioSlider(
                    value = pat.rotation,
                    onValueChange = { onUpdateLayer(layer.copy(fillType = FillType.PATTERN, patternFill = pat.copy(rotation = it))) },
                    valueRange = 0f..360f,
                    modifier = Modifier.fillMaxWidth().testTag("pattern_rotation_slider")
                )
            }
        }
    }
}

/**
 * Extra Photoshop Filters Card: Film Grain, Sharpen (Unsharp Mask), Motion Blur (+ Angle), and Radial/Zoom Blur.
 */
@Composable
fun ExtraPhotoFiltersCard(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("extra_photo_filters_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Optical & Grain Filters", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                if (ColorGradingEngine.hasExtraPhotoFilters(layer)) {
                    TextButton(
                        onClick = {
                            onUpdateLayer(
                                layer.copy(
                                    grainAmount = 0f,
                                    sharpenAmount = 0f,
                                    motionBlurRadius = 0f,
                                    radialBlurAmount = 0f
                                )
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("Reset", fontSize = 11.sp) }
                }
            }

            // Sharpen
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sharpen (Unsharp)", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                Text("${layer.sharpenAmount.roundToInt()}%", fontSize = 11.sp, fontFamily = MonoFontFamily)
            }
            StudioSlider(
                value = layer.sharpenAmount,
                onValueChange = { onUpdateLayer(layer.copy(sharpenAmount = it)) },
                valueRange = 0f..100f,
                modifier = Modifier.fillMaxWidth().testTag("filter_sharpen_slider")
            )

            // Film Grain & Procedural Noise Types
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Noise / Grain Amount", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                Text("${layer.grainAmount.roundToInt()}%", fontSize = 11.sp, fontFamily = MonoFontFamily)
            }
            StudioSlider(
                value = layer.grainAmount,
                onValueChange = { onUpdateLayer(layer.copy(grainAmount = it)) },
                valueRange = 0f..100f,
                modifier = Modifier.fillMaxWidth().testTag("filter_grain_slider")
            )
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                com.example.data.model.NoiseType.entries.forEach { nType ->
                    FilterChip(
                        selected = layer.noiseType == nType,
                        onClick = {
                            onUpdateLayer(
                                layer.copy(
                                    grainAmount = if (layer.grainAmount < 1f) 32f else layer.grainAmount
                                ).updateProStyle {
                                    copy(
                                        noiseType = nType,
                                        noiseMonochrome = if (nType == com.example.data.model.NoiseType.RGB_COLOR) false else noiseMonochrome
                                    )
                                }
                            )
                        },
                        label = { Text(nType.label, fontSize = 10.sp, maxLines = 1) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("noise_type_chip_${nType.name.lowercase()}")
                    )
                }
            }
            if (layer.grainAmount > 0.5f) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Noise Scale", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    Text("${String.format(java.util.Locale.US, "%.2f", layer.noiseScale)}x", fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                StudioSlider(
                    value = layer.noiseScale,
                    onValueChange = { s ->
                        onUpdateLayer(layer.updateProStyle { copy(noiseScale = s) })
                    },
                    valueRange = 0.25f..4f,
                    modifier = Modifier.fillMaxWidth().testTag("filter_noise_scale_slider")
                )
                if (layer.noiseType != com.example.data.model.NoiseType.RGB_COLOR) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Monochrome Noise", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                        Switch(
                            checked = layer.noiseMonochrome,
                            onCheckedChange = { mono ->
                                onUpdateLayer(layer.updateProStyle { copy(noiseMonochrome = mono) })
                            },
                            modifier = Modifier.testTag("filter_noise_mono_switch")
                        )
                    }
                }
            }

            // Motion Blur
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Motion Blur", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                Text("${layer.motionBlurRadius.roundToInt()} px", fontSize = 11.sp, fontFamily = MonoFontFamily)
            }
            StudioSlider(
                value = layer.motionBlurRadius,
                onValueChange = { onUpdateLayer(layer.copy(motionBlurRadius = it)) },
                valueRange = 0f..32f,
                modifier = Modifier.fillMaxWidth().testTag("filter_motion_blur_slider")
            )
            if (layer.motionBlurRadius > 0.5f) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Motion Angle", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    Text("${layer.motionBlurAngle.roundToInt()}°", fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                StudioSlider(
                    value = layer.motionBlurAngle,
                    onValueChange = { onUpdateLayer(layer.copy(motionBlurAngle = it)) },
                    valueRange = 0f..360f,
                    modifier = Modifier.fillMaxWidth().testTag("filter_motion_angle_slider")
                )
            }

            // Radial / Zoom Blur
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Radial / Zoom Blur", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                Text("${layer.radialBlurAmount.roundToInt()}", fontSize = 11.sp, fontFamily = MonoFontFamily)
            }
            StudioSlider(
                value = layer.radialBlurAmount,
                onValueChange = { onUpdateLayer(layer.copy(radialBlurAmount = it)) },
                valueRange = 0f..40f,
                modifier = Modifier.fillMaxWidth().testTag("filter_radial_blur_slider")
            )
        }
    }
}

/**
 * Floating bottom dock for Photoshop Retouching (Clone Stamp/Heal, Liquify, Magic Wand)
 * and Illustrator Direct Variable Width Tool.
 */
@Composable
fun RetouchAndWidthFloatingDock(
    activeTool: ToolType,
    settings: RetouchSettings,
    cloneSourceSet: Boolean,
    hasMagicSelection: Boolean,
    widthStopCount: Int,
    onUpdateSettings: (RetouchSettings) -> Unit,
    onResetCloneSource: () -> Unit,
    onMagicErase: () -> Unit,
    onMagicExtract: () -> Unit,
    onMagicInvert: () -> Unit,
    onMagicFill: () -> Unit,
    onMagicClear: () -> Unit,
    onAddCenterWidthStop: () -> Unit,
    onResetWidthStops: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    lassoMode: LassoMode = LassoMode.FREEHAND,
    onSetLassoMode: (LassoMode) -> Unit = {},
    onConvertSelectionToMask: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
        tonalElevation = 0.dp,
        modifier = modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth(0.94f)
            .testTag("retouch_floating_dock")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val title = when (activeTool) {
                    ToolType.CLONE_STAMP -> if (settings.cloneHealBlend) "Healing / Clone Stamp" else "Clone Stamp"
                    ToolType.LIQUIFY -> "Liquify Warp (${settings.liquifyMode.label})"
                    ToolType.DODGE -> "Dodge Lighten (${settings.dodgeBurnRange.label})"
                    ToolType.BURN -> "Burn Darken (${settings.dodgeBurnRange.label})"
                    ToolType.SMUDGE -> "Smudge Push Brush"
                    ToolType.MAGIC_WAND -> "Magic Wand Selection"
                    ToolType.LASSO -> "Lasso Selection (${lassoMode.label})"
                    ToolType.WIDTH_TOOL -> "Variable Width Tool ($widthStopCount stops)"
                    else -> "Pro Tool"
                }
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Exit tool", modifier = Modifier.size(18.dp))
                }
            }

            when (activeTool) {
                ToolType.CLONE_STAMP -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = settings.cloneHealBlend,
                            onClick = { onUpdateSettings(settings.copy(cloneHealBlend = !settings.cloneHealBlend)) },
                            label = { Text("Heal Blend", fontSize = 11.sp) },
                            modifier = Modifier.testTag("clone_heal_toggle")
                        )
                        OutlinedButton(
                            onClick = onResetCloneSource,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("clone_set_source_btn")
                        ) {
                            Text(if (cloneSourceSet) "Repick Source" else "Tap Image to Pick Source", fontSize = 11.sp)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Size ${settings.cloneBrushSize.roundToInt()}", fontSize = 11.sp, fontFamily = MonoFontFamily, modifier = Modifier.width(64.dp))
                        StudioSlider(
                            value = settings.cloneBrushSize,
                            onValueChange = { onUpdateSettings(settings.copy(cloneBrushSize = it)) },
                            valueRange = 12f..140f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                ToolType.LIQUIFY -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LiquifyMode.values().forEach { mode ->
                            FilterChip(
                                selected = settings.liquifyMode == mode,
                                onClick = { onUpdateSettings(settings.copy(liquifyMode = mode)) },
                                label = { Text(mode.label, fontSize = 11.sp) },
                                modifier = Modifier.testTag("liquify_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Size ${settings.liquifyBrushSize.roundToInt()}", fontSize = 11.sp, fontFamily = MonoFontFamily)
                        StudioSlider(
                            value = settings.liquifyBrushSize,
                            onValueChange = { onUpdateSettings(settings.copy(liquifyBrushSize = it)) },
                            valueRange = 20f..180f,
                            modifier = Modifier.weight(1f)
                        )
                        Text("Str ${(settings.liquifyStrength * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = MonoFontFamily)
                        StudioSlider(
                            value = settings.liquifyStrength,
                            onValueChange = { onUpdateSettings(settings.copy(liquifyStrength = it)) },
                            valueRange = 0.1f..1f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                ToolType.DODGE, ToolType.BURN -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RetouchToneRange.values().forEach { range ->
                            FilterChip(
                                selected = settings.dodgeBurnRange == range,
                                onClick = { onUpdateSettings(settings.copy(dodgeBurnRange = range)) },
                                label = { Text(range.label, fontSize = 11.sp) },
                                modifier = Modifier.testTag("dodge_burn_range_${range.name.lowercase()}")
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Size ${settings.dodgeBurnBrushSize.roundToInt()}", fontSize = 11.sp, fontFamily = MonoFontFamily)
                        StudioSlider(
                            value = settings.dodgeBurnBrushSize,
                            onValueChange = { onUpdateSettings(settings.copy(dodgeBurnBrushSize = it)) },
                            valueRange = 16f..160f,
                            modifier = Modifier.weight(1f).testTag("dodge_burn_size_slider")
                        )
                        Text("Exp ${(settings.dodgeBurnExposure * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = MonoFontFamily)
                        StudioSlider(
                            value = settings.dodgeBurnExposure,
                            onValueChange = { onUpdateSettings(settings.copy(dodgeBurnExposure = it)) },
                            valueRange = 0.05f..0.95f,
                            modifier = Modifier.weight(1f).testTag("dodge_burn_exposure_slider")
                        )
                    }
                }
                ToolType.SMUDGE -> {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Size ${settings.smudgeBrushSize.roundToInt()}", fontSize = 11.sp, fontFamily = MonoFontFamily)
                        StudioSlider(
                            value = settings.smudgeBrushSize,
                            onValueChange = { onUpdateSettings(settings.copy(smudgeBrushSize = it)) },
                            valueRange = 14f..140f,
                            modifier = Modifier.weight(1f).testTag("smudge_size_slider")
                        )
                        Text("Str ${(settings.smudgeStrength * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = MonoFontFamily)
                        StudioSlider(
                            value = settings.smudgeStrength,
                            onValueChange = { onUpdateSettings(settings.copy(smudgeStrength = it)) },
                            valueRange = 0.1f..0.95f,
                            modifier = Modifier.weight(1f).testTag("smudge_strength_slider")
                        )
                    }
                }
                ToolType.MAGIC_WAND -> {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Tol ${settings.magicWandTolerance.roundToInt()}", fontSize = 11.sp, fontFamily = MonoFontFamily)
                        StudioSlider(
                            value = settings.magicWandTolerance,
                            onValueChange = { onUpdateSettings(settings.copy(magicWandTolerance = it)) },
                            valueRange = 2f..85f,
                            modifier = Modifier.weight(1f).testTag("magic_wand_tolerance_slider")
                        )
                        FilterChip(
                            selected = settings.magicWandContiguous,
                            onClick = { onUpdateSettings(settings.copy(magicWandContiguous = !settings.magicWandContiguous)) },
                            label = { Text(if (settings.magicWandContiguous) "Contiguous" else "Global", fontSize = 11.sp) }
                        )
                    }
                    if (hasMagicSelection) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilledTonalButton(onClick = onMagicErase, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("magic_wand_erase_btn")) {
                                Text("Magic Erase", fontSize = 11.sp)
                            }
                            FilledTonalButton(onClick = onMagicExtract, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("magic_wand_extract_btn")) {
                                Text("Keep Only", fontSize = 11.sp)
                            }
                            FilledTonalButton(onClick = onConvertSelectionToMask, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("magic_wand_to_mask_btn")) {
                                Text("To Mask", fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = onMagicInvert, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("magic_wand_invert_btn")) {
                                Text("Invert", fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = onMagicFill, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("magic_wand_fill_btn")) {
                                Text("Fill", fontSize = 11.sp)
                            }
                            TextButton(onClick = onMagicClear, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                                Text("Clear", fontSize = 11.sp)
                            }
                        }
                    } else {
                        Text("Tap any region on an Image layer to select matching colors.", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                }
                ToolType.LASSO -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LassoMode.values().forEach { mode ->
                            FilterChip(
                                selected = lassoMode == mode,
                                onClick = { onSetLassoMode(mode) },
                                label = { Text(mode.label, fontSize = 11.sp) },
                                modifier = Modifier.testTag("lasso_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                    if (hasMagicSelection) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilledTonalButton(onClick = onConvertSelectionToMask, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("lasso_to_mask_btn")) {
                                Text("To Layer Mask", fontSize = 11.sp)
                            }
                            FilledTonalButton(onClick = onMagicErase, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("lasso_erase_btn")) {
                                Text("Erase", fontSize = 11.sp)
                            }
                            FilledTonalButton(onClick = onMagicExtract, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("lasso_extract_btn")) {
                                Text("Keep Only", fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = onMagicFill, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("lasso_fill_btn")) {
                                Text("Fill", fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = onMagicInvert, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("lasso_invert_btn")) {
                                Text("Invert", fontSize = 11.sp)
                            }
                            TextButton(onClick = onMagicClear, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), modifier = Modifier.testTag("lasso_clear_btn")) {
                                Text("Clear", fontSize = 11.sp)
                            }
                        }
                    } else {
                        Text(
                            if (lassoMode == LassoMode.FREEHAND) {
                                "Draw a freehand loop on an Image layer to select & mask."
                            } else {
                                "Tap points on an Image layer; tap near start point to close polygon."
                            },
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
                ToolType.WIDTH_TOOL -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Drag handles on path to sculpt width.", fontSize = 11.sp, color = colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        FilledTonalButton(onClick = onAddCenterWidthStop, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("width_add_stop_btn")) {
                            Text("+ Bulge", fontSize = 11.sp)
                        }
                        if (widthStopCount > 0) {
                            TextButton(onClick = onResetWidthStops, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), modifier = Modifier.testTag("width_reset_btn")) {
                                Text("Reset", fontSize = 11.sp)
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}
