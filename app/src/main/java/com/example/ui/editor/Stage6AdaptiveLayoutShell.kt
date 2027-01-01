package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ControlPointDuplicate
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.DesignLayer
import com.example.data.model.FoldPosture
import com.example.data.model.StudioPostureInfo
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

/**
 * Compact phone thumb-zone floating mini-inspector pill that provides instant access to
 * fill color, opacity nudges, +15° rotation, duplicate, and full inspector expansion
 * while keeping >= 78% of the canvas unobstructed.
 */
@Composable
fun PhoneThumbMiniInspectorPill(
    layer: DesignLayer,
    onOpenColorPicker: () -> Unit,
    onUpdateLayer: (DesignLayer) -> Unit,
    onDuplicate: () -> Unit,
    onOpenFullInspector: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, cs.outlineVariant),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.testTag("phone_mini_inspector_pill")
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Color swatch quick tap (>= 48.dp touch target)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenColorPicker)
                    .testTag("mini_inspector_color_btn")
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(layer.fillColor))
                        .border(2.dp, cs.onSurface.copy(alpha = 0.7f), CircleShape)
                )
            }

            IconButton(
                onClick = {
                    onUpdateLayer(layer.copy(opacity = (layer.opacity - 0.1f).coerceIn(0.05f, 1f)))
                },
                modifier = Modifier.testTag("mini_inspector_opacity_minus")
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease opacity", modifier = Modifier.size(16.dp))
            }

            Text(
                text = "${(layer.opacity * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface
            )

            IconButton(
                onClick = {
                    onUpdateLayer(layer.copy(opacity = (layer.opacity + 0.1f).coerceIn(0.05f, 1f)))
                },
                modifier = Modifier.testTag("mini_inspector_opacity_plus")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase opacity", modifier = Modifier.size(16.dp))
            }

            VerticalDivider(modifier = Modifier.height(22.dp))

            IconButton(
                onClick = {
                    onUpdateLayer(layer.copy(rotation = (layer.rotation + 15f) % 360f))
                },
                modifier = Modifier.testTag("mini_inspector_rotate_btn")
            ) {
                Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate 15 degrees", modifier = Modifier.size(18.dp))
            }

            IconButton(
                onClick = onDuplicate,
                modifier = Modifier.testTag("mini_inspector_duplicate_btn")
            ) {
                Icon(Icons.Rounded.ControlPointDuplicate, contentDescription = "Duplicate layer", modifier = Modifier.size(18.dp))
            }

            IconButton(
                onClick = onOpenFullInspector,
                modifier = Modifier.testTag("mini_inspector_edit_btn")
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = "Open full inspector", tint = cs.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * Synchronized dual-tabbed Layers | Inspector workbench dock designed for Foldable secondary
 * display segments (Book Split right pane / Tabletop Flex bottom deck).
 */
@Composable
fun DualTabbedStudioDock(
    layersContent: @Composable (Modifier) -> Unit,
    inspectorContent: @Composable (Modifier) -> Unit,
    photoContent: (@Composable (Modifier) -> Unit)? = null,
    initialTab: Int = 1,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val maxTabIndex = if (photoContent != null) 2 else 1
    var activeTab by remember(initialTab, maxTabIndex) { mutableIntStateOf(initialTab.coerceIn(0, maxTabIndex)) }

    Column(
        modifier = modifier
            .background(cs.surfaceContainerLow)
            .testTag("dual_studio_dock")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                leadingIcon = {
                    Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Layers", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("dual_dock_tab_layers")
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                leadingIcon = {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Edit", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("dual_dock_tab_inspector")
            )
            if (photoContent != null) {
                FilterChip(
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    label = { Text("Photo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("dual_dock_tab_photo")
                )
            }
        }
        HorizontalDivider(color = cs.outlineVariant)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (activeTab) {
                0 -> layersContent(Modifier.fillMaxSize())
                2 -> photoContent?.invoke(Modifier.fillMaxSize()) ?: inspectorContent(Modifier.fillMaxSize())
                else -> inspectorContent(Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * Hinge-aware dual-pane layout for foldable devices:
 * - [FoldPosture.BOOK_VERTICAL]: Canvas left, explicit crease-clearance spacer, synchronized dock right.
 * - [FoldPosture.TABLETOP_HORIZONTAL]: Canvas top easel, explicit crease-clearance spacer, tactile studio dock bottom.
 */
@Composable
fun FoldableHingeSplitLayout(
    postureInfo: StudioPostureInfo,
    canvasPane: @Composable () -> Unit,
    studioDockPane: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val hingeGapDp = postureInfo.hingeSizeDp.coerceIn(8f, 64f).dp

    when (postureInfo.posture) {
        FoldPosture.BOOK_VERTICAL -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("foldable_book_split_layout")
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    canvasPane()
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(hingeGapDp)
                        .fillMaxHeight()
                        .background(cs.surfaceContainerLowest)
                        .testTag("foldable_hinge_spacer")
                ) {
                    VerticalDivider(color = cs.outlineVariant)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    studioDockPane()
                }
            }
        }
        FoldPosture.TABLETOP_HORIZONTAL -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .testTag("foldable_tabletop_split_layout")
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    canvasPane()
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(hingeGapDp)
                        .fillMaxWidth()
                        .background(cs.surfaceContainerLowest)
                        .testTag("foldable_hinge_spacer")
                ) {
                    HorizontalDivider(color = cs.outlineVariant)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    studioDockPane()
                }
            }
        }
        FoldPosture.FLAT -> {
            Box(modifier = modifier.fillMaxSize()) {
                canvasPane()
            }
        }
    }
}
