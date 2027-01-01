package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AlignHorizontalLeft
import androidx.compose.material.icons.automirrored.rounded.AlignHorizontalRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AlignHorizontalCenter
import androidx.compose.material.icons.rounded.AlignVerticalCenter
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DesignLayer
import com.example.data.model.FoldPosture
import com.example.data.model.StudioPostureInfo
import com.example.data.model.StudioWorkspacePreset
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

/**
 * Desktop-class slim contextual numeric strip displayed on Tablet / Medium / Expanded / Foldable
 * layouts directly beneath the TopAppBar. Exposes Workspace Presets, live X/Y/W/H/Rotation/Opacity
 * steppers, one-tap alignment, active foldable posture badge, and the Keyboard Shortcut cheat sheet.
 */
@Composable
fun TabletContextualNumericBar(
    workspacePreset: StudioWorkspacePreset,
    selectedLayer: DesignLayer?,
    postureInfo: StudioPostureInfo,
    onSelectWorkspacePreset: (StudioWorkspacePreset) -> Unit,
    onUpdateLayer: (DesignLayer) -> Unit,
    onAlignSelected: (LayerAlignment) -> Unit,
    onOpenShortcuts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.surfaceContainerLow,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("tablet_contextual_numeric_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // One-tap Workspace Presets
                StudioWorkspacePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = workspacePreset == preset,
                        onClick = { onSelectWorkspacePreset(preset) },
                        label = {
                            Text(
                                text = preset.shortLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (workspacePreset == preset) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("workspace_preset_${preset.name.lowercase()}")
                    )
                }

                if (postureInfo.posture != FoldPosture.FLAT) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.tertiaryContainer,
                        contentColor = cs.onTertiaryContainer,
                        modifier = Modifier.testTag("fold_posture_badge")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ViewAgenda,
                                contentDescription = "Active fold posture",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = postureInfo.posture.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                VerticalDivider(
                    modifier = Modifier.height(22.dp),
                    color = cs.outlineVariant.copy(alpha = 0.55f)
                )

                if (selectedLayer != null) {
                    NumericStepperPill(
                        label = "X",
                        valueText = "${selectedLayer.x.roundToInt()}",
                        minusTag = "contextual_x_minus",
                        plusTag = "contextual_x_plus",
                        onMinus = { onUpdateLayer(selectedLayer.copy(x = selectedLayer.x - 10f)) },
                        onPlus = { onUpdateLayer(selectedLayer.copy(x = selectedLayer.x + 10f)) }
                    )
                    NumericStepperPill(
                        label = "Y",
                        valueText = "${selectedLayer.y.roundToInt()}",
                        minusTag = "contextual_y_minus",
                        plusTag = "contextual_y_plus",
                        onMinus = { onUpdateLayer(selectedLayer.copy(y = selectedLayer.y - 10f)) },
                        onPlus = { onUpdateLayer(selectedLayer.copy(y = selectedLayer.y + 10f)) }
                    )
                    NumericStepperPill(
                        label = "W",
                        valueText = "${selectedLayer.width.roundToInt()}",
                        minusTag = "contextual_w_minus",
                        plusTag = "contextual_w_plus",
                        onMinus = { onUpdateLayer(selectedLayer.copy(width = (selectedLayer.width - 12f).coerceAtLeast(16f))) },
                        onPlus = { onUpdateLayer(selectedLayer.copy(width = (selectedLayer.width + 12f).coerceAtMost(4096f))) }
                    )
                    NumericStepperPill(
                        label = "H",
                        valueText = "${selectedLayer.height.roundToInt()}",
                        minusTag = "contextual_h_minus",
                        plusTag = "contextual_h_plus",
                        onMinus = { onUpdateLayer(selectedLayer.copy(height = (selectedLayer.height - 12f).coerceAtLeast(16f))) },
                        onPlus = { onUpdateLayer(selectedLayer.copy(height = (selectedLayer.height + 12f).coerceAtMost(4096f))) }
                    )
                    NumericStepperPill(
                        label = "R",
                        valueText = "${selectedLayer.rotation.roundToInt()}°",
                        minusTag = "contextual_rot_minus",
                        plusTag = "contextual_rot_plus",
                        onMinus = { onUpdateLayer(selectedLayer.copy(rotation = (selectedLayer.rotation - 15f) % 360f)) },
                        onPlus = { onUpdateLayer(selectedLayer.copy(rotation = (selectedLayer.rotation + 15f) % 360f)) }
                    )
                    NumericStepperPill(
                        label = "Op",
                        valueText = "${(selectedLayer.opacity * 100f).roundToInt()}%",
                        minusTag = "contextual_opacity_minus",
                        plusTag = "contextual_opacity_plus",
                        onMinus = { onUpdateLayer(selectedLayer.copy(opacity = (selectedLayer.opacity - 0.1f).coerceIn(0.05f, 1f))) },
                        onPlus = { onUpdateLayer(selectedLayer.copy(opacity = (selectedLayer.opacity + 0.1f).coerceIn(0.05f, 1f))) }
                    )

                    VerticalDivider(
                        modifier = Modifier.height(22.dp),
                        color = cs.outlineVariant.copy(alpha = 0.55f)
                    )

                    IconButton(
                        onClick = { onAlignSelected(LayerAlignment.LEFT) },
                        modifier = Modifier.testTag("contextual_align_left")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.AlignHorizontalLeft, contentDescription = "Align Left", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onAlignSelected(LayerAlignment.CENTER_H) },
                        modifier = Modifier.testTag("contextual_align_center_h")
                    ) {
                        Icon(Icons.Rounded.AlignHorizontalCenter, contentDescription = "Align Horizontal Center", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onAlignSelected(LayerAlignment.RIGHT) },
                        modifier = Modifier.testTag("contextual_align_right")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.AlignHorizontalRight, contentDescription = "Align Right", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onAlignSelected(LayerAlignment.MIDDLE_V) },
                        modifier = Modifier.testTag("contextual_align_middle_v")
                    ) {
                        Icon(Icons.Rounded.AlignVerticalCenter, contentDescription = "Align Vertical Center", modifier = Modifier.size(18.dp))
                    }
                } else {
                    Text(
                        text = workspacePreset.tagline,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }

                VerticalDivider(
                    modifier = Modifier.height(22.dp),
                    color = cs.outlineVariant.copy(alpha = 0.55f)
                )

                IconButton(
                    onClick = onOpenShortcuts,
                    modifier = Modifier.testTag("open_shortcuts_sheet_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Keyboard,
                        contentDescription = "Keyboard Shortcuts",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            HorizontalDivider(thickness = 0.75.dp, color = cs.outlineVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun NumericStepperPill(
    label: String,
    valueText: String,
    minusTag: String,
    plusTag: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = cs.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, cs.outlineVariant.copy(alpha = 0.65f))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onMinus,
                modifier = Modifier.testTag(minusTag)
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label", modifier = Modifier.size(16.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface
                )
            }
            IconButton(
                onClick = onPlus,
                modifier = Modifier.testTag(plusTag)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase $label", modifier = Modifier.size(16.dp))
            }
        }
    }
}

private data class ShortcutGroup(
    val category: String,
    val items: List<Pair<String, String>>
)

private val StudioShortcutGroups = listOf(
    ShortcutGroup(
        category = "Navigation & Command",
        items = listOf(
            "Ctrl + K" to "Open Command Palette",
            "Ctrl + /" to "Show Keyboard Shortcuts",
            "Ctrl + Z" to "Undo",
            "Ctrl + Shift + Z" to "Redo"
        )
    ),
    ShortcutGroup(
        category = "Selection & Clipboard",
        items = listOf(
            "Ctrl + C / X / V" to "Copy / Cut / Paste Selection",
            "Ctrl + D" to "Duplicate Selected Layers",
            "Ctrl + G / Shift+G" to "Group / Ungroup Selection",
            "Arrow Keys" to "Nudge Selected Layer",
            "Delete / Backspace" to "Delete Selected Layers"
        )
    ),
    ShortcutGroup(
        category = "Vector & Drawing Tools",
        items = listOf(
            "V" to "Select / Transform Tool",
            "P" to "Bezier Pen Tool",
            "B" to "Pro Draw / Textured Brush",
            "T / R" to "Text Tool / Rectangle Tool",
            "Shift + W" to "Variable Stroke Width Tool",
            "Shift + M" to "Shape Builder Tool",
            "C / K" to "Scissors / Knife Slice Tool"
        )
    ),
    ShortcutGroup(
        category = "Photo Retouch & Selection",
        items = listOf(
            "M / L / W" to "Marquee / Lasso / Magic Wand",
            "E / I" to "Mask Eraser / Eyedropper",
            "S / Q" to "Clone Stamp / Liquify Mesh"
        )
    )
)

/**
 * Desktop & Tablet Keyboard Shortcut Cheat Sheet modal dialog (triggered via Ctrl+/ or top bar).
 */
@Composable
fun KeyboardShortcutsDialog(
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
            tonalElevation = 0.dp,
            border = BorderStroke(0.5.dp, cs.outlineVariant),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 560.dp)
                .testTag("keyboard_shortcuts_dialog")
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Keyboard,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Studio Keyboard Shortcuts",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("shortcuts_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close shortcuts")
                    }
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = cs.outlineVariant)
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(StudioShortcutGroups) { group ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = group.category,
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.primary,
                                fontWeight = FontWeight.Bold
                            )
                            group.items.forEach { (keys, desc) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = desc,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Box(
                                        modifier = Modifier
                                            .background(cs.surfaceContainerHighest, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = keys,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.onSurface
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
