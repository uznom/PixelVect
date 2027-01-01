package com.example.ui.editor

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ArtboardMotionTimeline
import com.example.data.model.DesignLayer
import com.example.data.model.MotionEasing
import com.example.data.model.MotionProperty
import com.example.data.model.MotionTimelineEngine
import com.example.data.model.StudioBrandKit
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Stage 7 Keyframe Motion Timeline Drawer: real-time playhead scrubbing, cubic-bezier
 * easing presets, per-layer property keyframing, and one-tap Motion GIF rendering.
 */
@Composable
fun MotionTimelineDrawer(
    timeline: ArtboardMotionTimeline,
    playheadMs: Int,
    isPlaying: Boolean,
    selectedLayer: DesignLayer?,
    onPlayheadChange: (Int) -> Unit,
    onTogglePlaying: () -> Unit,
    onUpdateTimeline: (ArtboardMotionTimeline) -> Unit,
    onExportMotionGif: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var activeProperty by remember { mutableStateOf(MotionProperty.POS_X) }
    var activeEasing by remember { mutableStateOf(MotionEasing.EASE_IN_OUT) }

    val currentPlayhead by rememberUpdatedState(playheadMs)
    val currentLoop by rememberUpdatedState(timeline.loop)
    val currentOnPlayheadChange by rememberUpdatedState(onPlayheadChange)
    val currentOnTogglePlaying by rememberUpdatedState(onTogglePlaying)

    // Deterministic real-time playback loop that tracks scrubbing and stops when loop is off
    LaunchedEffect(isPlaying, timeline.durationMs, timeline.fps) {
        if (!isPlaying) return@LaunchedEffect
        val stepMs = (1000 / timeline.fps.coerceIn(6, 30)).coerceAtLeast(33)
        while (true) {
            delay(stepMs.toLong())
            val next = currentPlayhead + stepMs
            if (next >= timeline.durationMs) {
                if (currentLoop) {
                    currentOnPlayheadChange(0)
                } else {
                    currentOnPlayheadChange(timeline.durationMs)
                    currentOnTogglePlaying()
                    break
                }
            } else {
                currentOnPlayheadChange(next)
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, cs.outlineVariant),
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("motion_timeline_drawer")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Keyframe Motion",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${playheadMs}ms / ${timeline.durationMs}ms",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onTogglePlaying,
                        modifier = Modifier.testTag("motion_play_btn")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause motion preview" else "Play motion preview",
                            tint = cs.primary
                        )
                    }
                    IconButton(
                        onClick = { onPlayheadChange(0) },
                        modifier = Modifier.testTag("motion_reset_playhead_btn")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset playhead to start")
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("motion_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close motion timeline")
                    }
                }
            }

            // Timeline Playhead Scrubber
            StudioSlider(
                value = playheadMs.toFloat(),
                onValueChange = { onPlayheadChange(it.roundToInt()) },
                valueRange = 0f..timeline.durationMs.toFloat().coerceAtLeast(500f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("motion_scrubber")
            )

            // Animatable Property Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MotionProperty.entries.forEach { prop ->
                    val keyCount = if (selectedLayer != null) {
                        timeline.tracks
                            .firstOrNull { it.layerId == selectedLayer.id && it.property == prop }
                            ?.keyframes?.size ?: 0
                    } else 0
                    FilterChip(
                        selected = activeProperty == prop,
                        onClick = { activeProperty = prop },
                        label = {
                            Text(
                                text = if (keyCount > 0) "${prop.label} ($keyCount)" else prop.label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("motion_prop_${prop.name.lowercase()}")
                    )
                }
            }

            // Cubic-Bezier Easing Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MotionEasing.entries.forEach { easing ->
                    FilterChip(
                        selected = activeEasing == easing,
                        onClick = { activeEasing = easing },
                        label = { Text(easing.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("motion_easing_${easing.name.lowercase()}")
                    )
                }
            }

            // Keyframe Actions + Export GIF
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = {
                        if (selectedLayer != null) {
                            onUpdateTimeline(
                                MotionTimelineEngine.upsertKeyframe(
                                    timeline = timeline,
                                    layer = selectedLayer,
                                    property = activeProperty,
                                    timeMs = playheadMs,
                                    easing = activeEasing
                                )
                            )
                        }
                    },
                    enabled = selectedLayer != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("motion_add_keyframe_btn"),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Keyframe", style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = {
                        if (selectedLayer != null) {
                            val remaining = timeline.tracks.filterNot {
                                it.layerId == selectedLayer.id && it.property == activeProperty
                            }
                            onUpdateTimeline(timeline.copy(tracks = remaining))
                        }
                    },
                    enabled = selectedLayer != null && timeline.tracks.any {
                        it.layerId == selectedLayer.id && it.property == activeProperty && it.keyframes.isNotEmpty()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("motion_clear_btn"),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear track keyframes", modifier = Modifier.size(16.dp))
                }
                Button(
                    onClick = onExportMotionGif,
                    enabled = timeline.hasKeyframes,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("motion_export_gif_btn"),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Text("Export GIF", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Stage 7 Offline Brand Kit Manager Dialog: extract a palette + font kit from the active
 * project, apply brand colors directly to the selected layer, and manage local offline kits.
 */
@Composable
fun BrandKitManagerDialog(
    kits: List<StudioBrandKit>,
    projectName: String,
    layers: List<DesignLayer>,
    onSaveKit: (StudioBrandKit) -> Unit,
    onDeleteKit: (String) -> Unit,
    onApplySwatchColor: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(0.5.dp, cs.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 580.dp)
                .testTag("brand_kit_dialog")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Offline Brand Kits",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("brand_kit_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close brand kits")
                    }
                }

                FilledTonalButton(
                    onClick = {
                        onSaveKit(StudioBrandKit.extractFromProject(projectName, layers))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("brand_kit_extract_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Extract Brand Kit from Current Artboard", style = MaterialTheme.typography.labelLarge)
                }

                HorizontalDivider(color = cs.outlineVariant)

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(kits, key = { it.id }) { kit ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("brand_kit_card_${kit.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = kit.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (kit.tagline.isNotBlank()) {
                                            Text(
                                                text = kit.tagline,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = cs.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteKit(kit.id) },
                                        modifier = Modifier.testTag("brand_kit_delete_${kit.id}")
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete brand kit")
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    kit.colors.forEachIndexed { idx, argb ->
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .clickable { onApplySwatchColor(argb) }
                                                .testTag("brand_kit_swatch_${kit.id}_$idx")
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(argb))
                                                    .border(1.5.dp, cs.outline, CircleShape)
                                            )
                                        }
                                    }
                                }

                                if (kit.fontNames.isNotEmpty()) {
                                    Text(
                                        text = "Fonts: ${kit.fontNames.joinToString(" · ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFontFamily,
                                        color = cs.onSurfaceVariant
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
