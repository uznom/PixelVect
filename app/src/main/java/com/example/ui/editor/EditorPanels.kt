package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AlignHorizontalLeft
import androidx.compose.material.icons.automirrored.rounded.AlignHorizontalRight
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.TextAlignment
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LayersPanel(
    layers: List<DesignLayer>,
    selectedIds: Set<String>,
    onSelectLayer: (String, Boolean) -> Unit,
    onToggleVisibility: (String, Boolean) -> Unit,
    onToggleLock: (String, Boolean) -> Unit,
    onArrange: (String, LayerArrange) -> Unit,
    onMoveStep: (String, Boolean) -> Unit,
    onRenameLayer: (String, String) -> Unit,
    onGroupSelected: () -> Unit,
    onUngroupSelected: () -> Unit,
    onMerge: () -> Unit,
    onBooleanOp: (String) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onToggleClippingMask: (String) -> Unit = {},
    onToggleClipToBelow: (String) -> Unit = {},
    onMakeClippingMaskGroup: () -> Unit = {},
    onAlign: (LayerAlignment) -> Unit = {},
    onDistribute: (Boolean) -> Unit = {},
    onFlip: (Boolean) -> Unit = {},
    onFlatten: () -> Unit = {},
    searchQuery: String = "",
    typeFilter: String = "ALL",
    onSearchQueryChange: (String) -> Unit = {},
    onTypeFilterChange: (String) -> Unit = {},
    onAddAdjustmentLayer: () -> Unit = {},
    onSetLayerTagColor: (String, Int) -> Unit = { _, _ -> },
    onReorderLayer: (String, Int, String?) -> Unit = { _, _, _ -> },
    onLiveBooleanGroup: (com.example.data.model.LiveBooleanOperation) -> Unit = {},
    moreToolsExpanded: Boolean? = null,
    onMoreToolsExpandedChange: ((Boolean) -> Unit)? = null,
    showHeader: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    var multiSelectMode by remember { mutableStateOf(false) }
    var showSearchAndFilters by remember { mutableStateOf(false) }
    var localMoreMultiSelectTools by remember { mutableStateOf(moreToolsExpanded ?: false) }
    val showMoreMultiSelectTools = moreToolsExpanded ?: localMoreMultiSelectTools
    var renamingLayer by remember { mutableStateOf<DesignLayer?>(null) }
    var draggingLayerId by remember { mutableStateOf<String?>(null) }
    var dragAccumulatedY by remember { mutableStateOf(0f) }
    var dragTargetDisplayIndex by remember { mutableStateOf<Int?>(null) }
    var dragHoverGroupId by remember { mutableStateOf<String?>(null) }

    val topLevelLayers = remember(layers, searchQuery, typeFilter) {
        val q = searchQuery.trim().lowercase()
        layers
            .filter { it.groupId == null }
            .filter { layer ->
                val matchesQuery = q.isEmpty() ||
                    layer.name.lowercase().contains(q) ||
                    layer.text.lowercase().contains(q) ||
                    layer.type.name.lowercase().contains(q)
                val matchesType = when (typeFilter) {
                    "TEXT" -> layer.type == LayerType.TEXT
                    "IMAGE" -> layer.type == LayerType.IMAGE
                    "FX" -> layer.type == LayerType.ADJUSTMENT ||
                        layer.gaussianBlurRadius > 0.1f ||
                        layer.grainAmount > 0.01f ||
                        layer.sharpenAmount > 0.01f ||
                        layer.motionBlurRadius > 0.5f ||
                        layer.radialBlurAmount > 0.01f ||
                        layer.creativeFilterType != com.example.data.model.CreativeFilterType.NONE ||
                        layer.toneCurveRgb.size >= 2
                    "SHAPES" -> layer.type != LayerType.TEXT &&
                        layer.type != LayerType.IMAGE &&
                        layer.type != LayerType.ADJUSTMENT
                    else -> true
                }
                matchesQuery && matchesType
            }
            .asReversed()
    }
    val selectedSingleLayer = remember(layers, selectedIds) {
        if (selectedIds.size == 1) layers.find { it.id == selectedIds.first() } else null
    }

    Column(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = if (showHeader) 12.dp else 6.dp)
            .testTag("layers_panel")
    ) {
        if (showHeader) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Layers",
                        style = MaterialTheme.typography.titleSmall,
                        color = colorScheme.primary
                    )
                    Text(
                        text = "${topLevelLayers.size}/${layers.size} layers",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isSearchOrFilterActive = showSearchAndFilters || searchQuery.isNotEmpty() || typeFilter != "ALL"
                    FilledTonalIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showSearchAndFilters = !showSearchAndFilters
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (isSearchOrFilterActive) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                            contentColor = if (isSearchOrFilterActive) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("layers_search_filter_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Toggle Layer Search & Filters",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    FilledTonalIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAddAdjustmentLayer()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("add_adjustment_layer_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Add Adjustment Layer",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    FilterChip(
                        selected = multiSelectMode,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            multiSelectMode = !multiSelectMode
                        },
                        label = { Text("Multi", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (multiSelectMode) Icons.Rounded.CheckBox else Icons.Rounded.Checklist,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("layers_multiselect_toggle")
                    )
                }
            }
        } else {
            // Compact utility row when parent sheet already provides the Layers title & + Adj
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${topLevelLayers.size}/${layers.size} layers",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isSearchOrFilterActive = showSearchAndFilters || searchQuery.isNotEmpty() || typeFilter != "ALL"
                    FilledTonalIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showSearchAndFilters = !showSearchAndFilters
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (isSearchOrFilterActive) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                            contentColor = if (isSearchOrFilterActive) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("layers_search_filter_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Toggle Layer Search & Filters",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    FilterChip(
                        selected = multiSelectMode,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            multiSelectMode = !multiSelectMode
                        },
                        label = { Text("Multi", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (multiSelectMode) Icons.Rounded.CheckBox else Icons.Rounded.Checklist,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("layers_multiselect_toggle")
                    )
                }
            }
        }

        // Collapsible Layer Search & Type Filter Bar (auto-shown if query or filter is active)
        androidx.compose.animation.AnimatedVisibility(
            visible = showSearchAndFilters || searchQuery.isNotEmpty() || typeFilter != "ALL"
        ) {
            Column {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    placeholder = { Text("Search layers...", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { onSearchQueryChange("") }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                            }
                        }
                    } else null,
                    textStyle = MaterialTheme.typography.bodySmall,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .testTag("layer_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "ALL" to "All",
                        "TEXT" to "Text",
                        "SHAPES" to "Shapes",
                        "IMAGE" to "Images",
                        "FX" to "FX/Adj"
                    ).forEach { (code, label) ->
                        FilterChip(
                            selected = typeFilter == code,
                            onClick = { onTypeFilterChange(code) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("layer_filter_$code")
                        )
                    }
                }
            }
        }

        if (topLevelLayers.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (layers.isEmpty()) {
                        "No layers yet — pick a tool or shape to draw"
                    } else {
                        "No layers match the current filter"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(topLevelLayers, key = { _, it -> it.id }) { displayIdx, layer ->
                    val isSelected = selectedIds.contains(layer.id)
                    val isDraggingThis = draggingLayerId == layer.id
                    val isGroupDropTarget = dragHoverGroupId == layer.id && (layer.isGroup || layer.type == LayerType.GROUP)
                    val childLayers = if (layer.isGroup || layer.type == LayerType.GROUP) {
                        layers.filter { it.groupId == layer.id }
                    } else emptyList()

                    if (draggingLayerId != null && dragTargetDisplayIndex == displayIdx && !isDraggingThis && dragHoverGroupId == null) {
                        HorizontalDivider(
                            thickness = 2.5.dp,
                            color = colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                        )
                    }

                    LayerRowItem(
                        layer = layer,
                        isSelected = isSelected,
                        multiSelectMode = multiSelectMode,
                        childCount = childLayers.size,
                        isDragging = isDraggingThis,
                        isDropTargetGroup = isGroupDropTarget,
                        dragTranslationY = if (isDraggingThis) dragAccumulatedY else 0f,
                        onDragStart = {
                            draggingLayerId = layer.id
                            dragAccumulatedY = 0f
                            dragTargetDisplayIndex = displayIdx
                            dragHoverGroupId = null
                        },
                        onDragDelta = { dy ->
                            dragAccumulatedY += dy
                            val rowHeightPx = 128f
                            val deltaSlots = (dragAccumulatedY / rowHeightPx).roundToInt()
                            val nextDisplayIdx = (displayIdx + deltaSlots).coerceIn(0, topLevelLayers.lastIndex)
                            dragTargetDisplayIndex = nextDisplayIdx
                            val hovered = topLevelLayers.getOrNull(nextDisplayIdx)
                            dragHoverGroupId = if (hovered != null && hovered.id != layer.id && (hovered.isGroup || hovered.type == LayerType.GROUP) && !(layer.isGroup || layer.type == LayerType.GROUP)) {
                                hovered.id
                            } else null
                        },
                        onDragEnd = {
                            val targetDisp = dragTargetDisplayIndex
                            val hoverGrp = dragHoverGroupId
                            if (hoverGrp != null) {
                                onReorderLayer(layer.id, 0, hoverGrp)
                            } else if (targetDisp != null && targetDisp != displayIdx) {
                                // Convert reversed display index back to bottom-to-top storage index among top-level layers
                                val allTopCount = layers.count { it.groupId == null }
                                val storageIdx = (allTopCount - 1 - targetDisp).coerceIn(0, (allTopCount - 1).coerceAtLeast(0))
                                onReorderLayer(layer.id, storageIdx, null)
                            }
                            draggingLayerId = null
                            dragAccumulatedY = 0f
                            dragTargetDisplayIndex = null
                            dragHoverGroupId = null
                        },
                        onClick = { onSelectLayer(layer.id, multiSelectMode) },
                        onToggleVisibility = { onToggleVisibility(layer.id, !layer.visible) },
                        onToggleLock = { onToggleLock(layer.id, !layer.locked) },
                        onRenameClick = { renamingLayer = layer },
                        onMoveUp = { onMoveStep(layer.id, true) },
                        onMoveDown = { onMoveStep(layer.id, false) },
                        onBringFront = { onArrange(layer.id, LayerArrange.FRONT) },
                        onSendBack = { onArrange(layer.id, LayerArrange.BACK) },
                        onToggleClippingMask = { onToggleClippingMask(layer.id) },
                        onToggleClipToBelow = { onToggleClipToBelow(layer.id) },
                        onSetTagColor = { colorInt -> onSetLayerTagColor(layer.id, colorInt) },
                        onUngroup = {
                            onSelectLayer(layer.id, false)
                            onUngroupSelected()
                        },
                        onDelete = { onDeleteLayer(layer.id) }
                    )

                    // Show grouped children indented cleanly below their group
                    if (childLayers.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, top = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            childLayers.asReversed().forEach { child ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.extraSmall)
                                        .background(colorScheme.surfaceContainerLowest)
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SubdirectoryArrowRight,
                                        contentDescription = null,
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = child.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Single-Layer Reorder & Ungroup Bar
        if (selectedSingleLayer != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
            ) {
                FilledTonalButton(
                    onClick = { onArrange(selectedSingleLayer.id, LayerArrange.FRONT) },
                    shape = ButtonGroupDefaults.connectedLeadingButtonShape,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("layer_arrange_front"),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Text("Top", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(
                    onClick = { onMoveStep(selectedSingleLayer.id, true) },
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("layer_step_up"),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move Layer Up", modifier = Modifier.size(16.dp))
                }
                FilledTonalButton(
                    onClick = { onMoveStep(selectedSingleLayer.id, false) },
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("layer_step_down"),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move Layer Down", modifier = Modifier.size(16.dp))
                }
                FilledTonalButton(
                    onClick = { onArrange(selectedSingleLayer.id, LayerArrange.BACK) },
                    shape = ButtonGroupDefaults.connectedTrailingButtonShape,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("layer_arrange_back"),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Text("Back", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }

            if (selectedSingleLayer.isGroup || selectedSingleLayer.type == LayerType.GROUP) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    val liveOps = com.example.data.model.LiveBooleanOperation.entries
                    liveOps.forEachIndexed { idx, op ->
                        val shape = when (idx) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShape
                            liveOps.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShape
                            else -> RoundedCornerShape(4.dp)
                        }
                        val isActiveOp = selectedSingleLayer.liveBooleanOp == op
                        FilledTonalButton(
                            onClick = { onLiveBooleanGroup(op) },
                            shape = shape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (isActiveOp) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                contentColor = if (isActiveOp) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("layers_group_live_boolean_${op.name.lowercase()}"),
                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
                        ) {
                            Text(op.badge, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
                FilledTonalButton(
                    onClick = onUngroupSelected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .testTag("layers_ungroup_button")
                ) {
                    Icon(Icons.Rounded.Workspaces, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ungroup", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Multi-Select Actions: Group / Merge / Boolean Operations
        if (selectedIds.size >= 2) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
            ) {
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onGroupSelected()
                    },
                    shape = ButtonGroupDefaults.connectedLeadingButtonShape,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("layers_group_button"),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.FolderCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Group", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMerge()
                    },
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("layers_merge_button"),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.CallMerge, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Merge", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFlatten()
                    },
                    shape = ButtonGroupDefaults.connectedTrailingButtonShape,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("layers_flatten_button"),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.LayersClear, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Flatten", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Boolean Operations",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = {
                        val next = !showMoreMultiSelectTools
                        localMoreMultiSelectTools = next
                        onMoreToolsExpandedChange?.invoke(next)
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("layers_more_multiselect_toggle")
                ) {
                    Text(
                        text = if (showMoreMultiSelectTools) "Less" else "More Tools",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.primary
                    )
                    Icon(
                        imageVector = if (showMoreMultiSelectTools) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
            ) {
                val ops = listOf("UNION" to "Union", "INTERSECT" to "Int", "DIFFERENCE" to "Diff", "XOR" to "Xor")
                ops.forEachIndexed { idx, (opCode, label) ->
                    val shape = when (idx) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShape
                        ops.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShape
                        else -> RoundedCornerShape(4.dp)
                    }
                    FilledTonalButton(
                        onClick = { onBooleanOp(opCode) },
                        shape = shape,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("layers_boolean_${opCode.lowercase()}"),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(visible = showMoreMultiSelectTools) {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    FilledTonalButton(
                        onClick = onMakeClippingMaskGroup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .heightIn(min = 48.dp)
                            .testTag("layers_make_clipping_mask_btn"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SubdirectoryArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Make Clipping Mask (${selectedIds.size})",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Text(
                        text = "Live Pathfinder Group (Non-Destructive)",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                    ) {
                        val liveOps = listOf(
                            com.example.data.model.LiveBooleanOperation.UNION to "Unite",
                            com.example.data.model.LiveBooleanOperation.SUBTRACT to "Minus",
                            com.example.data.model.LiveBooleanOperation.INTERSECT to "Int",
                            com.example.data.model.LiveBooleanOperation.EXCLUDE to "Xor"
                        )
                        liveOps.forEachIndexed { idx, (liveOp, label) ->
                            val shape = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShape
                                liveOps.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShape
                                else -> RoundedCornerShape(4.dp)
                            }
                            FilledTonalButton(
                                onClick = { onLiveBooleanGroup(liveOp) },
                                shape = shape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("layers_live_boolean_${liveOp.name.lowercase()}"),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Align, Distribute & Flip",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val alignItems = listOf(
                            Triple(Icons.AutoMirrored.Rounded.AlignHorizontalLeft, "Align Left", LayerAlignment.LEFT),
                            Triple(Icons.Rounded.AlignHorizontalCenter, "Align Center H", LayerAlignment.CENTER_H),
                            Triple(Icons.AutoMirrored.Rounded.AlignHorizontalRight, "Align Right", LayerAlignment.RIGHT),
                            Triple(Icons.Rounded.AlignVerticalTop, "Align Top", LayerAlignment.TOP),
                            Triple(Icons.Rounded.AlignVerticalCenter, "Align Middle V", LayerAlignment.MIDDLE_V),
                            Triple(Icons.Rounded.AlignVerticalBottom, "Align Bottom", LayerAlignment.BOTTOM)
                        )
                        alignItems.forEach { (icon, desc, align) ->
                            FilledTonalIconButton(
                                onClick = { onAlign(align) },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("layers_align_${align.name.lowercase()}")
                            ) {
                                Icon(icon, contentDescription = desc, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onDistribute(true) },
                            enabled = selectedIds.size >= 3,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .testTag("layers_distribute_h")
                        ) {
                            Text("Dist H", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onDistribute(false) },
                            enabled = selectedIds.size >= 3,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .testTag("layers_distribute_v")
                        ) {
                            Text("Dist V", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onFlip(true) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .testTag("layers_flip_h")
                        ) {
                            Text("Flip H", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    renamingLayer?.let { target ->
        var draft by remember(target.id) { mutableStateOf(target.name) }
        val hc = com.example.ui.theme.LocalHyperColors.current
        AlertDialog(
            onDismissRequest = { renamingLayer = null },
            containerColor = hc.cardSurface,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Rename Layer", fontWeight = FontWeight.SemiBold, color = hc.primaryText) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("Layer Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameLayer(target.id, draft)
                        renamingLayer = null
                    },
                    shape = androidx.compose.foundation.shape.CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = hc.primaryAccent, contentColor = Color.White),
                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp)
                ) { Text("Save", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(
                    onClick = { renamingLayer = null },
                    shape = androidx.compose.foundation.shape.CircleShape
                ) { Text("Cancel", color = hc.secondaryText) }
            }
        )
    }
}

@Composable
private fun LayerRowItem(
    layer: DesignLayer,
    isSelected: Boolean,
    multiSelectMode: Boolean,
    childCount: Int,
    isDragging: Boolean = false,
    isDropTargetGroup: Boolean = false,
    dragTranslationY: Float = 0f,
    onDragStart: () -> Unit = {},
    onDragDelta: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
    onClick: () -> Unit,
    onToggleVisibility: () -> Unit,
    onToggleLock: () -> Unit,
    onRenameClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onBringFront: () -> Unit,
    onSendBack: () -> Unit,
    onToggleClippingMask: () -> Unit,
    onToggleClipToBelow: () -> Unit = {},
    onSetTagColor: (Int) -> Unit = {},
    onUngroup: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val layerHc = com.example.ui.theme.LocalHyperColors.current
    val cardBg = when {
        isDropTargetGroup -> colorScheme.tertiaryContainer.copy(alpha = 0.35f)
        isSelected -> layerHc.primaryAccent.copy(alpha = if (layerHc.isDark) 0.20f else 0.10f)
        else -> layerHc.cardSurface
    }
    val textCol = if (isSelected) layerHc.primaryAccent else layerHc.primaryText
    val strokeCol = when {
        isDropTargetGroup -> colorScheme.tertiary
        isDragging -> layerHc.primaryAccent
        isSelected -> layerHc.primaryAccent.copy(alpha = 0.55f)
        else -> layerHc.divider
    }
    var showMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(start = if (layer.clipToBelow) 12.dp else 0.dp)
            .zIndex(if (isDragging) 10f else 0f)
            .graphicsLayer {
                translationY = dragTranslationY
                shadowElevation = 0f
                alpha = if (isDragging) 0.90f else 1f
            }
            .clip(MaterialTheme.shapes.small)
            .background(cardBg)
            .border(BorderStroke(if (isDropTargetGroup || isDragging) 2.dp else 1.dp, strokeCol), MaterialTheme.shapes.small)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(vertical = 6.dp, horizontal = 6.dp)
            .testTag("layer_row_${layer.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (layer.clipToBelow) {
            Icon(
                imageVector = Icons.Rounded.SubdirectoryArrowRight,
                contentDescription = "Clipped to layer below",
                tint = colorScheme.primary,
                modifier = Modifier
                    .size(16.dp)
                    .padding(end = 2.dp)
            )
        }
        // Drag-to-Reorder Handle
        Box(
            modifier = Modifier
                .size(width = 22.dp, height = 32.dp)
                .pointerInput(layer.id) {
                    detectDragGestures(
                        onDragStart = { onDragStart() },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragEnd() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDragDelta(dragAmount.y)
                        }
                    )
                }
                .testTag("layer_drag_handle_${layer.id}"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "Drag to reorder layer",
                tint = if (isDragging) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
        }

        if (layer.tagColor != 0) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(layer.tagColor))
                    .testTag("layer_tag_stripe_${layer.id}")
            )
            Spacer(modifier = Modifier.width(6.dp))
        }

        if (multiSelectMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onClick() },
                modifier = Modifier
                    .size(28.dp)
                    .testTag("layer_checkbox_${layer.id}")
            )
            Spacer(modifier = Modifier.width(6.dp))
        }

        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    when {
                        layer.type == LayerType.ADJUSTMENT -> colorScheme.tertiaryContainer
                        layer.fillColor != 0 -> Color(layer.fillColor)
                        else -> colorScheme.secondaryContainer
                    }
                )
                .border(1.dp, colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            when {
                layer.type == LayerType.ADJUSTMENT -> {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(13.dp)
                    )
                }
                layer.isGroup || layer.type == LayerType.GROUP -> {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = if (layer.fillColor != 0) Color.White else colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = layer.name,
                color = textCol,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val activeFeatures = buildList {
                if (layer.isClippingMask) add("MASK")
                if (layer.clipToBelow) add("↳${layer.clippingMatteMode.badge}")
                if (layer.symbolMasterId != null) add("SYM")
                if (layer.liveBooleanOp != com.example.data.model.LiveBooleanOperation.NONE) add(layer.liveBooleanOp.badge)
                if (layer.intertwineZones.isNotEmpty()) add("WEAVE")
                if (layer.puppetPins.isNotEmpty()) add("PIN")
                if (layer.vectorBrushMode != com.example.data.model.VectorBrushMode.NONE) add("BRUSH")
                if (layer.is3DEnabled && layer.supportsTrue3D) add("3D")
            }
            val baseTypeLabel = when {
                layer.liveBooleanOp != com.example.data.model.LiveBooleanOperation.NONE -> "LIVE · ${layer.liveBooleanOp.badge} ($childCount)"
                layer.booleanOp != null -> "BOOL · ${layer.booleanOp} ($childCount)"
                layer.isGroup || layer.type == LayerType.GROUP -> "GROUP ($childCount)"
                else -> layer.type.name
            }
            val subtitle = if (activeFeatures.isEmpty()) {
                baseTypeLabel
            } else {
                "$baseTypeLabel · ${activeFeatures.take(2).joinToString(" · ")}" +
                    if (activeFeatures.size > 2) " +${activeFeatures.size - 2}" else ""
            }
            Text(
                text = subtitle,
                color = textCol.copy(alpha = 0.72f),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggleVisibility()
            },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = if (layer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                contentDescription = "Toggle visibility",
                tint = if (layer.visible) colorScheme.primary else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        IconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggleLock()
            },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = if (layer.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = "Toggle lock",
                tint = if (layer.locked) colorScheme.error else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        Box {
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showMenu = true
                },
                modifier = Modifier
                    .size(40.dp)
                    .testTag("layer_menu_${layer.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Layer options",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            val menuHc = com.example.ui.theme.LocalHyperColors.current
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                containerColor = menuHc.cardSurface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(0.5.dp, menuHc.divider)
            ) {
                // Color-Coded Layer Tag Picker Row
                Row(
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("layer_tag_picker"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tagColors = listOf(
                        0,
                        0xFFEF5350.toInt(),
                        0xFFFF9800.toInt(),
                        0xFFFFCA28.toInt(),
                        0xFF26A69A.toInt(),
                        0xFF29B6F6.toInt(),
                        0xFF5C6BC0.toInt(),
                        0xFFAB47BC.toInt()
                    )
                    tagColors.forEachIndexed { idx, col ->
                        val active = layer.tagColor == col
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(if (col == 0) colorScheme.surfaceVariant else Color(col))
                                .border(
                                    width = if (active) 2.5.dp else 1.dp,
                                    color = if (active) colorScheme.primary else colorScheme.outlineVariant,
                                    shape = androidx.compose.foundation.shape.CircleShape
                                )
                                .clickable {
                                    onSetTagColor(col)
                                    showMenu = false
                                }
                                .testTag("layer_tag_color_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (col == 0) {
                                Icon(Icons.Rounded.Close, contentDescription = "No Tag", modifier = Modifier.size(11.dp))
                            }
                        }
                    }
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Rename") },
                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                    onClick = { showMenu = false; onRenameClick() }
                )
                DropdownMenuItem(
                    text = { Text("Move Up") },
                    leadingIcon = { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null) },
                    onClick = { showMenu = false; onMoveUp() }
                )
                DropdownMenuItem(
                    text = { Text("Move Down") },
                    leadingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null) },
                    onClick = { showMenu = false; onMoveDown() }
                )
                DropdownMenuItem(
                    text = { Text("Bring to Front") },
                    leadingIcon = { Icon(Icons.Rounded.FlipToFront, contentDescription = null) },
                    onClick = { showMenu = false; onBringFront() }
                )
                DropdownMenuItem(
                    text = { Text("Send to Back") },
                    leadingIcon = { Icon(Icons.Rounded.FlipToBack, contentDescription = null) },
                    onClick = { showMenu = false; onSendBack() }
                )
                DropdownMenuItem(
                    text = { Text(if (layer.clipToBelow) "Release Clip to Layer Below" else "Clip to Layer Below (↳)") },
                    leadingIcon = { Icon(Icons.Rounded.SubdirectoryArrowRight, contentDescription = null) },
                    onClick = { showMenu = false; onToggleClipToBelow() }
                )
                DropdownMenuItem(
                    text = { Text(if (layer.isClippingMask) "Disable Clipping Mask" else "Use as Clipping Mask") },
                    leadingIcon = { Icon(Icons.Rounded.CropFree, contentDescription = null) },
                    onClick = { showMenu = false; onToggleClippingMask() }
                )
                if (layer.isGroup || layer.type == LayerType.GROUP) {
                    DropdownMenuItem(
                        text = { Text("Ungroup") },
                        leadingIcon = { Icon(Icons.Rounded.Workspaces, contentDescription = null) },
                        onClick = { showMenu = false; onUngroup() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete", color = colorScheme.error) },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colorScheme.error) },
                    onClick = { showMenu = false; onDelete() }
                )
            }
        }
    }
}

@Composable
fun ShapeSelectorPopover(
    onSelectDrawTool: (LayerType) -> Unit,
    onDropCentered: (LayerType) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 500.dp)
                .testTag("shape_selector_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Shapes",
                            style = MaterialTheme.typography.titleLarge,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Pick a shape to drag-draw on canvas, or tap + to drop centered",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close shapes")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val shapes = listOf<Triple<LayerType, ImageVector, String>>(
                    Triple(LayerType.RECTANGLE, Icons.Rounded.Rectangle, "Rectangle"),
                    Triple(LayerType.CIRCLE, Icons.Rounded.Circle, "Circle"),
                    Triple(LayerType.TRIANGLE, Icons.Rounded.ChangeHistory, "Triangle"),
                    Triple(LayerType.POLYGON, Icons.Rounded.Hexagon, "Polygon"),
                    Triple(LayerType.STAR, Icons.Rounded.Star, "Star"),
                    Triple(LayerType.COG, Icons.Rounded.Settings, "Cog"),
                    Triple(LayerType.CLOUD, Icons.Rounded.Cloud, "Cloud"),
                    Triple(LayerType.DONUT, Icons.Rounded.DonutLarge, "Donut"),
                    Triple(LayerType.ARROW, Icons.AutoMirrored.Rounded.ArrowForward, "Arrow"),
                    Triple(LayerType.HEART, Icons.Rounded.Favorite, "Heart"),
                    Triple(LayerType.CALLOUT, Icons.Rounded.ChatBubbleOutline, "Callout"),
                    Triple(LayerType.CROSS, Icons.Rounded.Add, "Cross"),
                    Triple(LayerType.SHIELD, Icons.Rounded.Shield, "Shield"),
                    Triple(LayerType.ISOMETRIC_CUBE, Icons.Rounded.ViewInAr, "3D Cube")
                )

                val rows = shapes.chunked(3)
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (lt, icon, label) ->
                            Surface(
                                onClick = { onSelectDrawTool(lt) },
                                color = colorScheme.surfaceContainer,
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("shape_option_${lt.name.lowercase()}")
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = label,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    TextButton(
                                        onClick = { onDropCentered(lt) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("shape_drop_${lt.name.lowercase()}")
                                    ) {
                                        Text("+ Drop", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InsertMediaDialog(
    onImportPhoto: () -> Unit,
    onLaunchVectorizer: () -> Unit,
    onDismiss: () -> Unit,
    onImportSvg: () -> Unit = {},
    onCaptureCamera: () -> Unit = {},
    onOpenVectorGenerators: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 480.dp)
                .testTag("insert_media_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Insert Media & Vectors",
                        style = MaterialTheme.typography.titleLarge,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close media menu")
                    }
                }

                MediaInsertOptionCard(
                    title = "QR Code & Vector Callouts",
                    subtitle = "Offline Reed-Solomon QR generator, speech bubbles, arrows & ribbons",
                    icon = Icons.Rounded.QrCode2,
                    containerColor = colorScheme.tertiaryContainer,
                    contentColor = colorScheme.onTertiaryContainer,
                    onClick = onOpenVectorGenerators,
                    testTag = "insert_vector_generators_btn"
                )
                MediaInsertOptionCard(
                    title = "Import SVG Vector File",
                    subtitle = "Parse local .svg shapes, paths, and text into editable layers",
                    icon = Icons.Rounded.Code,
                    containerColor = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer,
                    onClick = onImportSvg,
                    testTag = "insert_svg_button"
                )
                MediaInsertOptionCard(
                    title = "Import Photo Layer",
                    subtitle = "Pick an image with natural aspect ratio & zero storage permissions",
                    icon = Icons.Rounded.AddPhotoAlternate,
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    onClick = onImportPhoto,
                    testTag = "media_import_photo"
                )
                MediaInsertOptionCard(
                    title = "Capture Photo from Camera",
                    subtitle = "Snap a photo directly into your canvas with zero camera permissions",
                    icon = Icons.Rounded.PhotoCamera,
                    containerColor = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                    onClick = onCaptureCamera,
                    testTag = "insert_camera_photo_btn"
                )
                MediaInsertOptionCard(
                    title = "Vectorize Image into Canvas",
                    subtitle = "Trace photos into crisp multi-layer low-poly or vector paths",
                    icon = Icons.Rounded.AutoFixHigh,
                    containerColor = colorScheme.tertiaryContainer,
                    contentColor = colorScheme.onTertiaryContainer,
                    onClick = onLaunchVectorizer,
                    testTag = "media_launch_vectorizer"
                )
            }
        }
    }
}

@Composable
private fun MediaInsertOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, color = contentColor)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = contentColor.copy(alpha = 0.8f))
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = contentColor)
        }
    }
}

@Composable
fun QuickTextEditDialog(
    layer: DesignLayer,
    onApply: (DesignLayer) -> Unit,
    onDismiss: () -> Unit
) {
    var draftText by remember(layer.id) { mutableStateOf(layer.text) }
    var draftSize by remember(layer.id) { mutableStateOf(layer.textSize) }
    var draftBold by remember(layer.id) { mutableStateOf(layer.isBold) }
    var draftItalic by remember(layer.id) { mutableStateOf(layer.isItalic) }
    var draftAlign by remember(layer.id) { mutableStateOf(layer.textAlignment) }

    val dialogHc = com.example.ui.theme.LocalHyperColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = dialogHc.cardSurface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Edit Text Layer", fontWeight = FontWeight.SemiBold, color = dialogHc.primaryText) },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .testTag("quick_text_edit_dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    label = { Text("Text Content") },
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_text_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draftBold,
                        onClick = { draftBold = !draftBold },
                        label = { Text("Bold", fontWeight = FontWeight.Bold) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = draftItalic,
                        onClick = { draftItalic = !draftItalic },
                        label = { Text("Italic") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Font Size: ${draftSize.roundToInt()}sp",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Box(modifier = Modifier.width(88.dp)) {
                        InspectorNumberInput(
                            value = draftSize,
                            onValueChange = { if (it >= 1f) draftSize = it },
                            modifier = Modifier.testTag("quick_text_size_dialog_input")
                        )
                    }
                }
                StudioSlider(
                    value = draftSize.coerceIn(1f, maxOf(500f, draftSize * 1.5f)),
                    onValueChange = { draftSize = it.coerceAtLeast(1f) },
                    valueRange = 1f..maxOf(500f, draftSize * 1.5f)
                )
                ExpressiveConnectedToggleGroup(
                    options = listOf(TextAlignment.LEFT, TextAlignment.CENTER, TextAlignment.RIGHT),
                    selectedOption = draftAlign,
                    onSelect = { draftAlign = it },
                    labelProvider = {
                        when (it) {
                            TextAlignment.LEFT -> "Left"
                            TextAlignment.CENTER -> "Center"
                            TextAlignment.RIGHT -> "Right"
                        }
                    },
                    testTagPrefix = "quick_text_align"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApply(
                        layer.copy(
                            text = draftText,
                            textSize = draftSize,
                            isBold = draftBold,
                            isItalic = draftItalic,
                            textAlignment = draftAlign
                        )
                    )
                },
                modifier = Modifier.testTag("quick_text_apply_button")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
