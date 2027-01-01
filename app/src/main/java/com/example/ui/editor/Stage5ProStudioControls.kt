package com.example.ui.editor

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppearanceEntryType
import com.example.data.model.AppearanceStackEntry
import com.example.data.model.DesignLayer
import com.example.data.model.HslChannelAdjustment
import com.example.data.model.HslColorChannel
import com.example.data.model.LiveHslAndToneConfig
import com.example.data.model.LivePathEffectConfig
import com.example.data.model.LivePathEffectType
import com.example.data.model.PathHandleMode
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

private val AppearanceQuickSwatches = listOf(
    AndroidColor.WHITE,
    AndroidColor.BLACK,
    0xFFE53935.toInt(),
    0xFFFB8C00.toInt(),
    0xFFFDD835.toInt(),
    0xFF43A047.toInt(),
    0xFF00ACC1.toInt(),
    0xFF1E88E5.toInt(),
    0xFF8E24AA.toInt()
)

/**
 * Stage 5 Inspector module: Non-destructive Multi-Fill & Multi-Stroke Appearance Stack
 * plus Live Path Effects (ZigZag, Roughen, Offset/Expand).
 */
@Composable
fun AppearanceStackAndPathEffectsEditor(
    layer: DesignLayer,
    onUpdate: (DesignLayer) -> Unit,
    modifier: Modifier = Modifier
) {
    val stack = layer.appearanceStack
    val pathEffect = layer.livePathEffect
    val cs = MaterialTheme.colorScheme

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    val next = stack + AppearanceStackEntry(
                        type = AppearanceEntryType.FILL,
                        color = 0xFF00ACC1.toInt(),
                        opacity = 0.65f
                    )
                    onUpdate(layer.updateProStyle { copy(appearanceStack = next) })
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("appearance_add_fill_btn"),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Fill", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
            FilledTonalButton(
                onClick = {
                    val next = stack + AppearanceStackEntry(
                        type = AppearanceEntryType.STROKE,
                        color = AndroidColor.WHITE,
                        strokeWidth = 6f,
                        opacity = 1f
                    )
                    onUpdate(layer.updateProStyle { copy(appearanceStack = next) })
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("appearance_add_stroke_btn"),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Stroke", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }

        if (stack.isEmpty()) {
            Text(
                text = "Stack extra strokes, outlines, or offset fills non-destructively above the base vector.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
        } else {
            stack.forEachIndexed { idx, entry ->
                AppearanceStackEntryCard(
                    index = idx,
                    total = stack.size,
                    entry = entry,
                    onUpdateEntry = { updated ->
                        val mutable = stack.toMutableList()
                        mutable[idx] = updated
                        onUpdate(layer.updateProStyle { copy(appearanceStack = mutable) })
                    },
                    onMoveUp = {
                        if (idx > 0) {
                            val mutable = stack.toMutableList()
                            val item = mutable.removeAt(idx)
                            mutable.add(idx - 1, item)
                            onUpdate(layer.updateProStyle { copy(appearanceStack = mutable) })
                        }
                    },
                    onMoveDown = {
                        if (idx < stack.lastIndex) {
                            val mutable = stack.toMutableList()
                            val item = mutable.removeAt(idx)
                            mutable.add(idx + 1, item)
                            onUpdate(layer.updateProStyle { copy(appearanceStack = mutable) })
                        }
                    },
                    onDelete = {
                        val mutable = stack.toMutableList()
                        mutable.removeAt(idx)
                        onUpdate(layer.updateProStyle { copy(appearanceStack = mutable) })
                    }
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text(
            text = "Live Path Effects",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LivePathEffectType.entries.forEach { effectType ->
                FilterChip(
                    selected = pathEffect.type == effectType,
                    onClick = {
                        val nextCfg = pathEffect.copy(
                            type = effectType,
                            offsetPx = if (effectType == LivePathEffectType.OFFSET_EXPAND && pathEffect.offsetPx == 0f) 12f else pathEffect.offsetPx
                        )
                        onUpdate(layer.updateProStyle { copy(livePathEffect = nextCfg) })
                    },
                    label = { Text(effectType.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("live_path_effect_${effectType.name.lowercase()}")
                )
            }
        }

        when (pathEffect.type) {
            LivePathEffectType.ZIGZAG -> {
                Stage5SliderRow(
                    label = "Amplitude",
                    valueText = "${pathEffect.amplitudePx.roundToInt()}px",
                    value = pathEffect.amplitudePx,
                    range = 1f..40f,
                    testTag = "live_path_amplitude_slider",
                    onValueChange = { v ->
                        onUpdate(layer.updateProStyle { copy(livePathEffect = pathEffect.copy(amplitudePx = v)) })
                    }
                )
                Stage5SliderRow(
                    label = "Segment",
                    valueText = "${pathEffect.segmentLengthPx.roundToInt()}px",
                    value = pathEffect.segmentLengthPx,
                    range = 6f..60f,
                    testTag = "live_path_segment_slider",
                    onValueChange = { v ->
                        onUpdate(layer.updateProStyle { copy(livePathEffect = pathEffect.copy(segmentLengthPx = v)) })
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Smooth Waves", style = MaterialTheme.typography.labelMedium)
                    Switch(
                        checked = pathEffect.smoothCorners,
                        onCheckedChange = { s ->
                            onUpdate(layer.updateProStyle { copy(livePathEffect = pathEffect.copy(smoothCorners = s)) })
                        },
                        modifier = Modifier.testTag("live_path_smooth_switch")
                    )
                }
            }
            LivePathEffectType.ROUGHEN -> {
                Stage5SliderRow(
                    label = "Jitter",
                    valueText = "${pathEffect.amplitudePx.roundToInt()}px",
                    value = pathEffect.amplitudePx,
                    range = 1f..32f,
                    testTag = "live_path_amplitude_slider",
                    onValueChange = { v ->
                        onUpdate(layer.updateProStyle { copy(livePathEffect = pathEffect.copy(amplitudePx = v)) })
                    }
                )
                Stage5SliderRow(
                    label = "Detail Step",
                    valueText = "${pathEffect.segmentLengthPx.roundToInt()}px",
                    value = pathEffect.segmentLengthPx,
                    range = 5f..48f,
                    testTag = "live_path_segment_slider",
                    onValueChange = { v ->
                        onUpdate(layer.updateProStyle { copy(livePathEffect = pathEffect.copy(segmentLengthPx = v)) })
                    }
                )
            }
            LivePathEffectType.OFFSET_EXPAND -> {
                Stage5SliderRow(
                    label = "Offset",
                    valueText = "${pathEffect.offsetPx.roundToInt()}px",
                    value = pathEffect.offsetPx,
                    range = -36f..48f,
                    testTag = "live_path_offset_slider",
                    onValueChange = { v ->
                        onUpdate(layer.updateProStyle { copy(livePathEffect = pathEffect.copy(offsetPx = v)) })
                    }
                )
            }
            LivePathEffectType.NONE -> Unit
        }
    }
}

@Composable
private fun AppearanceStackEntryCard(
    index: Int,
    total: Int,
    entry: AppearanceStackEntry,
    onUpdateEntry: (AppearanceStackEntry) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appearance_entry_card_$index")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(entry.color))
                        .border(1.dp, cs.outline, CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (entry.type == AppearanceEntryType.FILL) "Fill #${index + 1}" else "Stroke #${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { onUpdateEntry(entry.copy(enabled = !entry.enabled)) },
                    modifier = Modifier.testTag("appearance_toggle_$index")
                ) {
                    Icon(
                        imageVector = if (entry.enabled) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = if (entry.enabled) "Hide appearance item" else "Show appearance item",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onMoveUp,
                    enabled = index > 0,
                    modifier = Modifier.testTag("appearance_up_$index")
                ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move appearance up", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = index < total - 1,
                    modifier = Modifier.testTag("appearance_down_$index")
                ) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move appearance down", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("appearance_delete_$index")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove appearance item", modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                AppearanceQuickSwatches.forEachIndexed { swIdx, swatchInt ->
                    val selected = entry.color == swatchInt
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { onUpdateEntry(entry.copy(color = swatchInt)) }
                            .testTag("appearance_swatch_${index}_$swIdx")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (selected) 24.dp else 20.dp)
                                .clip(CircleShape)
                                .background(Color(swatchInt))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) cs.primary else cs.outlineVariant,
                                    shape = CircleShape
                                )
                        )
                    }
                }
            }

            Stage5SliderRow(
                label = "Opacity",
                valueText = "${(entry.opacity * 100f).roundToInt()}%",
                value = entry.opacity,
                range = 0.05f..1f,
                testTag = "appearance_opacity_$index",
                onValueChange = { op -> onUpdateEntry(entry.copy(opacity = op)) }
            )

            if (entry.type == AppearanceEntryType.STROKE) {
                Stage5SliderRow(
                    label = "Width",
                    valueText = "${entry.strokeWidth.roundToInt()}px",
                    value = entry.strokeWidth,
                    range = 1f..48f,
                    testTag = "appearance_stroke_width_$index",
                    onValueChange = { sw -> onUpdateEntry(entry.copy(strokeWidth = sw)) }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = entry.dashLength > 0.5f,
                        onClick = {
                            onUpdateEntry(
                                entry.copy(
                                    dashLength = if (entry.dashLength > 0.5f) 0f else 14f,
                                    dashGap = if (entry.dashLength > 0.5f) 0f else 8f
                                )
                            )
                        },
                        label = { Text(if (entry.dashLength > 0.5f) "Dashed" else "Solid") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("appearance_dash_$index")
                    )
                    Text(
                        text = "Offset ${entry.offsetX.roundToInt()},${entry.offsetY.roundToInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Stage 5 Inspector module: Non-Destructive 8-Channel Targeted HSL, Split-Toning & Clarity.
 */
@Composable
fun HslSplitToneAndClarityEditor(
    layer: DesignLayer,
    onUpdate: (DesignLayer) -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = layer.liveHslTone
    val cs = MaterialTheme.colorScheme
    var selectedChannel by remember { mutableStateOf(HslColorChannel.RED) }
    val normalized = cfg.normalizedChannels()
    val activeAdj = normalized[selectedChannel.ordinal]

    fun updateChannel(transform: HslChannelAdjustment.() -> HslChannelAdjustment) {
        val nextList = normalized.toMutableList()
        nextList[selectedChannel.ordinal] = activeAdj.transform()
        onUpdate(layer.updateProStyle { copy(liveHslTone = cfg.copy(hslChannels = nextList)) })
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "HSL Target: ${selectedChannel.label}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            if (cfg.isActive()) {
                FilledTonalButton(
                    onClick = {
                        onUpdate(layer.updateProStyle { copy(liveHslTone = LiveHslAndToneConfig()) })
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("hsl_reset_all_btn"),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset HSL and toning", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // 8-Channel Color Selector Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            HslColorChannel.entries.forEach { ch ->
                val isSelected = selectedChannel == ch
                val hasEdit = !normalized[ch.ordinal].isNeutral()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { selectedChannel = ch }
                        .testTag("hsl_channel_${ch.name}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isSelected) 28.dp else 22.dp)
                            .clip(CircleShape)
                            .background(Color(ch.swatchColor))
                            .border(
                                width = if (isSelected) 2.5.dp else if (hasEdit) 1.5.dp else 1.dp,
                                color = if (isSelected) cs.onSurface else if (hasEdit) cs.primary else cs.outlineVariant,
                                shape = CircleShape
                            )
                    )
                }
            }
        }

        Stage5SliderRow(
            label = "Hue",
            valueText = "${activeAdj.hueShift.roundToInt()}°",
            value = activeAdj.hueShift,
            range = -180f..180f,
            testTag = "hsl_hue_slider",
            onValueChange = { v -> updateChannel { copy(hueShift = v) } }
        )
        Stage5SliderRow(
            label = "Saturation",
            valueText = "${activeAdj.satShift.roundToInt()}%",
            value = activeAdj.satShift,
            range = -100f..100f,
            testTag = "hsl_sat_slider",
            onValueChange = { v -> updateChannel { copy(satShift = v) } }
        )
        Stage5SliderRow(
            label = "Luminance",
            valueText = "${activeAdj.lumShift.roundToInt()}%",
            value = activeAdj.lumShift,
            range = -100f..100f,
            testTag = "hsl_lum_slider",
            onValueChange = { v -> updateChannel { copy(lumShift = v) } }
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text(
            text = "Split-Toning & Clarity",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Stage5SliderRow(
            label = "Highlights Hue",
            valueText = "${cfg.splitToning.highlightHue.roundToInt()}°",
            value = cfg.splitToning.highlightHue,
            range = 0f..360f,
            testTag = "split_tone_hi_hue_slider",
            onValueChange = { v ->
                onUpdate(layer.updateProStyle {
                    copy(liveHslTone = cfg.copy(splitToning = cfg.splitToning.copy(highlightHue = v)))
                })
            }
        )
        Stage5SliderRow(
            label = "Highlights Tint",
            valueText = "${cfg.splitToning.highlightSat.roundToInt()}%",
            value = cfg.splitToning.highlightSat,
            range = 0f..100f,
            testTag = "split_tone_hi_sat_slider",
            onValueChange = { v ->
                onUpdate(layer.updateProStyle {
                    copy(liveHslTone = cfg.copy(splitToning = cfg.splitToning.copy(highlightSat = v)))
                })
            }
        )
        Stage5SliderRow(
            label = "Shadows Hue",
            valueText = "${cfg.splitToning.shadowHue.roundToInt()}°",
            value = cfg.splitToning.shadowHue,
            range = 0f..360f,
            testTag = "split_tone_sh_hue_slider",
            onValueChange = { v ->
                onUpdate(layer.updateProStyle {
                    copy(liveHslTone = cfg.copy(splitToning = cfg.splitToning.copy(shadowHue = v)))
                })
            }
        )
        Stage5SliderRow(
            label = "Shadows Tint",
            valueText = "${cfg.splitToning.shadowSat.roundToInt()}%",
            value = cfg.splitToning.shadowSat,
            range = 0f..100f,
            testTag = "split_tone_sh_sat_slider",
            onValueChange = { v ->
                onUpdate(layer.updateProStyle {
                    copy(liveHslTone = cfg.copy(splitToning = cfg.splitToning.copy(shadowSat = v)))
                })
            }
        )
        Stage5SliderRow(
            label = "Balance",
            valueText = "${cfg.splitToning.balance.roundToInt()}",
            value = cfg.splitToning.balance,
            range = -100f..100f,
            testTag = "split_tone_balance_slider",
            onValueChange = { v ->
                onUpdate(layer.updateProStyle {
                    copy(liveHslTone = cfg.copy(splitToning = cfg.splitToning.copy(balance = v)))
                })
            }
        )
        Stage5SliderRow(
            label = "Clarity",
            valueText = "${cfg.clarityAmount.roundToInt()}%",
            value = cfg.clarityAmount,
            range = -100f..100f,
            testTag = "clarity_slider",
            onValueChange = { v ->
                onUpdate(layer.updateProStyle { copy(liveHslTone = cfg.copy(clarityAmount = v)) })
            }
        )
    }
}

/**
 * Floating Pen Tool handle-mode dock allowing instant switching between
 * Smooth, Symmetric, and Cusp Bezier tangent modes while editing paths.
 */
@Composable
fun PenHandleModeFloatingDock(
    selectedMode: PathHandleMode,
    onSelectMode: (PathHandleMode) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, cs.outlineVariant),
        tonalElevation = 0.dp,
        modifier = modifier.testTag("pen_handle_mode_dock")
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PathHandleMode.entries.forEach { mode ->
                FilterChip(
                    selected = selectedMode == mode,
                    onClick = { onSelectMode(mode) },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pen_handle_mode_${mode.name.lowercase()}")
                )
            }
            FilledTonalButton(
                onClick = onDone,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("pen_dock_done_btn"),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Finish pen editing", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Done", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun Stage5SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        StudioSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}
