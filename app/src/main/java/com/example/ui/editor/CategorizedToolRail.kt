package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.ui.theme.MonoFontFamily

/**
 * The 5 clean studio tool categories for the categorized floating toolbar.
 */
enum class ToolCategory(
    val label: String,
    val defaultIcon: ImageVector
) {
    SELECT("Select", Icons.Default.PanToolAlt),
    DRAW("Draw", Icons.Default.Edit),
    CREATE("Create", Icons.Default.Category),
    RETOUCH("Retouch", Icons.Default.AutoFixNormal),
    CUT("Cut", Icons.Default.ContentCut)
}

private val SHAPE_TOOL_TYPES = setOf(
    ToolType.RECTANGLE, ToolType.CIRCLE, ToolType.TRIANGLE, ToolType.POLYGON,
    ToolType.STAR, ToolType.COG, ToolType.CLOUD, ToolType.DONUT,
    ToolType.ARROW, ToolType.HEART, ToolType.CALLOUT, ToolType.CROSS, ToolType.SHIELD,
    ToolType.ISOMETRIC_CUBE
)

/**
 * Single source of truth determining whether a studio [ToolType] is viable for the
 * currently selected [DesignLayer]. Incompatible tools are hidden from the toolbar
 * and automatically fall back to [ToolType.SELECT] when selection changes.
 */
fun isToolCompatibleWithLayer(tool: ToolType, selectedLayer: DesignLayer?): Boolean {
    return when (tool) {
        ToolType.SELECT,
        ToolType.EYEDROPPER,
        ToolType.PEN,
        ToolType.PENCIL,
        ToolType.TEXT,
        in SHAPE_TOOL_TYPES -> true

        // Raster / photo retouching tools require a Photo (IMAGE) layer
        ToolType.MAGIC_WAND,
        ToolType.LASSO,
        ToolType.CLONE_STAMP,
        ToolType.LIQUIFY,
        ToolType.DODGE,
        ToolType.BURN,
        ToolType.SMUDGE -> selectedLayer?.type == LayerType.IMAGE

        // Vector geometry tools require a vector shape or path layer
        ToolType.WIDTH_TOOL,
        ToolType.SHAPE_BUILDER,
        ToolType.SCISSORS,
        ToolType.KNIFE -> selectedLayer != null &&
            selectedLayer.type != LayerType.IMAGE &&
            selectedLayer.type != LayerType.TEXT &&
            selectedLayer.type != LayerType.GROUP &&
            selectedLayer.type != LayerType.ADJUSTMENT

        // Non-destructive mask eraser works on any visual layer (Photo, Shape, Path, Text, Group)
        ToolType.ERASER -> selectedLayer != null && selectedLayer.type != LayerType.ADJUSTMENT

        else -> true
    }
}

/**
 * Maps any active [ToolType] (plus [marqueeSelectMode]) to its owning [ToolCategory].
 */
fun toolCategoryFor(activeTool: ToolType, marqueeSelectMode: Boolean = false): ToolCategory {
    if (marqueeSelectMode) return ToolCategory.SELECT
    return when (activeTool) {
        ToolType.SELECT, ToolType.EYEDROPPER -> ToolCategory.SELECT
        ToolType.PEN, ToolType.PENCIL, ToolType.WIDTH_TOOL, ToolType.SHAPE_BUILDER -> ToolCategory.DRAW
        ToolType.TEXT, in SHAPE_TOOL_TYPES -> ToolCategory.CREATE
        ToolType.MAGIC_WAND, ToolType.LASSO, ToolType.CLONE_STAMP,
        ToolType.LIQUIFY, ToolType.DODGE, ToolType.BURN, ToolType.SMUDGE -> ToolCategory.RETOUCH
        ToolType.ERASER, ToolType.SCISSORS, ToolType.KNIFE -> ToolCategory.CUT
        else -> ToolCategory.SELECT
    }
}

private fun iconForTool(tool: ToolType): ImageVector = when (tool) {
    ToolType.SELECT -> Icons.Default.PanToolAlt
    ToolType.EYEDROPPER -> Icons.Default.Colorize
    ToolType.PEN -> Icons.Default.Gesture
    ToolType.PENCIL -> Icons.Default.Edit
    ToolType.WIDTH_TOOL -> Icons.Default.LineWeight
    ToolType.SHAPE_BUILDER -> Icons.Default.JoinInner
    ToolType.TEXT -> Icons.Default.TextFields
    in SHAPE_TOOL_TYPES -> Icons.Default.Category
    ToolType.MAGIC_WAND -> Icons.Default.AutoFixNormal
    ToolType.LASSO -> Icons.Default.Polyline
    ToolType.CLONE_STAMP -> Icons.Default.Healing
    ToolType.LIQUIFY -> Icons.Default.Waves
    ToolType.DODGE -> Icons.Default.BrightnessHigh
    ToolType.BURN -> Icons.Default.BrightnessLow
    ToolType.SMUDGE -> Icons.Default.BlurOn
    ToolType.ERASER -> Icons.Default.CleaningServices
    ToolType.SCISSORS -> Icons.Default.ContentCut
    ToolType.KNIFE -> Icons.AutoMirrored.Filled.CallSplit
    else -> Icons.Default.PanToolAlt
}

private data class FlyoutToolEntry(
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val shortcut: String = "",
    val testTag: String,
    val isSelected: Boolean,
    val onClick: () -> Unit
)

/**
 * Categorized 5-group Material 3 Studio Toolbar with anchored tap flyout trays,
 * plus a pinned 1-tap Insert Media button so photo/SVG import is always visible above the fold.
 */
@Composable
fun CategorizedStudioToolbar(
    activeTool: ToolType,
    clipboardCount: Int,
    selectedLayer: DesignLayer? = null,
    marqueeSelectMode: Boolean = false,
    isVertical: Boolean = true,
    onToolSelect: (ToolType) -> Unit,
    onToggleMarquee: () -> Unit = {},
    onOpenStickers: () -> Unit = {},
    onOpenVectorGenerators: () -> Unit = {},
    onOpenMedia: () -> Unit,
    onQuickPaste: () -> Unit
) {
    val activeCategory = toolCategoryFor(activeTool, marqueeSelectMode)
    var openCategory by remember { mutableStateOf<ToolCategory?>(null) }

    // Remember the last used icon per category so each category button reflects the active sub-tool
    val lastIconByCategory = remember {
        mutableStateMapOf<ToolCategory, ImageVector>().apply {
            ToolCategory.entries.forEach { put(it, it.defaultIcon) }
        }
    }

    LaunchedEffect(activeTool, marqueeSelectMode, selectedLayer?.id, selectedLayer?.type) {
        val cat = toolCategoryFor(activeTool, marqueeSelectMode)
        if (isToolCompatibleWithLayer(activeTool, selectedLayer)) {
            lastIconByCategory[cat] = if (marqueeSelectMode) {
                Icons.Default.SelectAll
            } else {
                iconForTool(activeTool)
            }
        }
        if (openCategory != null && openCategory == ToolCategory.RETOUCH && selectedLayer?.type != LayerType.IMAGE) {
            openCategory = null
        }
        if (openCategory == ToolCategory.CUT && (selectedLayer == null || selectedLayer.type == LayerType.ADJUSTMENT)) {
            openCategory = null
        }
    }

    val selectToolAndClose: (ToolType) -> Unit = { tool ->
        if (marqueeSelectMode) {
            onToggleMarquee()
        }
        onToolSelect(tool)
        openCategory = null
    }

    fun buildEntriesFor(category: ToolCategory): List<FlyoutToolEntry> = when (category) {
        ToolCategory.SELECT -> buildList {
            add(
                FlyoutToolEntry(
                    label = "Select & Transform",
                    subtitle = "Move, rotate & 4-corner zoom",
                    icon = Icons.Default.PanToolAlt,
                    shortcut = "V",
                    testTag = "tool_select",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.SELECT,
                    onClick = { selectToolAndClose(ToolType.SELECT) }
                )
            )
            add(
                FlyoutToolEntry(
                    label = "Marquee Box Select",
                    subtitle = "Drag to multi-select layers",
                    icon = Icons.Default.SelectAll,
                    shortcut = "M",
                    testTag = "tool_marquee_select",
                    isSelected = marqueeSelectMode,
                    onClick = {
                        onToggleMarquee()
                        openCategory = null
                    }
                )
            )
            add(
                FlyoutToolEntry(
                    label = "Eyedropper",
                    subtitle = "Sample color from canvas",
                    icon = Icons.Default.Colorize,
                    shortcut = "I",
                    testTag = "tool_eyedropper",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.EYEDROPPER,
                    onClick = { selectToolAndClose(ToolType.EYEDROPPER) }
                )
            )
            if (clipboardCount > 0) {
                add(
                    FlyoutToolEntry(
                        label = "Paste Clipboard ($clipboardCount)",
                        subtitle = "Insert copied layers",
                        icon = Icons.Default.ContentPaste,
                        shortcut = "Ctrl+V",
                        testTag = "tool_quick_paste",
                        isSelected = false,
                        onClick = {
                            onQuickPaste()
                            openCategory = null
                        }
                    )
                )
            }
        }

        ToolCategory.DRAW -> buildList {
            add(
                FlyoutToolEntry(
                    label = "Bezier Pen",
                    subtitle = "Precision anchor & curve nodes",
                    icon = Icons.Default.Gesture,
                    shortcut = "P",
                    testTag = "tool_pen",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.PEN,
                    onClick = { selectToolAndClose(ToolType.PEN) }
                )
            )
            add(
                FlyoutToolEntry(
                    label = "Pro Draw Brush",
                    subtitle = "Freehand, calligraphy & symmetry",
                    icon = Icons.Default.Edit,
                    shortcut = "B",
                    testTag = "tool_pencil",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.PENCIL,
                    onClick = { selectToolAndClose(ToolType.PENCIL) }
                )
            )
            if (isToolCompatibleWithLayer(ToolType.WIDTH_TOOL, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Variable Width",
                        subtitle = "Pinch & swell stroke profiles",
                        icon = Icons.Default.LineWeight,
                        shortcut = "Shift+W",
                        testTag = "tool_width_tool",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.WIDTH_TOOL,
                        onClick = { selectToolAndClose(ToolType.WIDTH_TOOL) }
                    )
                )
            }
            if (isToolCompatibleWithLayer(ToolType.SHAPE_BUILDER, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Shape Builder",
                        subtitle = "Merge or erase overlapping regions",
                        icon = Icons.Default.JoinInner,
                        shortcut = "Shift+M",
                        testTag = "tool_shape_builder",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.SHAPE_BUILDER,
                        onClick = { selectToolAndClose(ToolType.SHAPE_BUILDER) }
                    )
                )
            }
        }

        ToolCategory.CREATE -> listOf(
            FlyoutToolEntry(
                label = "Typography",
                subtitle = "Add & style custom text",
                icon = Icons.Default.TextFields,
                shortcut = "T",
                testTag = "tool_text",
                isSelected = !marqueeSelectMode && activeTool == ToolType.TEXT,
                onClick = { selectToolAndClose(ToolType.TEXT) }
            ),
            FlyoutToolEntry(
                label = "Shapes",
                subtitle = "Rect, circle, star, arrow, heart & more",
                icon = Icons.Default.Category,
                shortcut = "R",
                testTag = "tool_rectangle",
                isSelected = !marqueeSelectMode && activeTool in SHAPE_TOOL_TYPES,
                onClick = { selectToolAndClose(ToolType.RECTANGLE) }
            ),
            FlyoutToolEntry(
                label = "QR & Callouts",
                subtitle = "Offline QR codes, arrows & bubbles",
                icon = Icons.Default.QrCode2,
                testTag = "tool_vector_generators",
                isSelected = false,
                onClick = {
                    openCategory = null
                    onOpenVectorGenerators()
                }
            )
        )

        ToolCategory.RETOUCH -> buildList {
            if (isToolCompatibleWithLayer(ToolType.MAGIC_WAND, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Magic Wand",
                        subtitle = "Color-tolerance selection",
                        icon = Icons.Default.AutoFixNormal,
                        shortcut = "W",
                        testTag = "tool_magic_wand",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.MAGIC_WAND,
                        onClick = { selectToolAndClose(ToolType.MAGIC_WAND) }
                    )
                )
            }
            if (isToolCompatibleWithLayer(ToolType.LASSO, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Lasso Select",
                        subtitle = "Freehand, polygon & magnetic",
                        icon = Icons.Default.Polyline,
                        shortcut = "L",
                        testTag = "tool_lasso",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.LASSO,
                        onClick = { selectToolAndClose(ToolType.LASSO) }
                    )
                )
            }
            if (isToolCompatibleWithLayer(ToolType.CLONE_STAMP, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Clone / Heal",
                        subtitle = "Paint over blemishes & spots",
                        icon = Icons.Default.Healing,
                        shortcut = "S",
                        testTag = "tool_clone_stamp",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.CLONE_STAMP,
                        onClick = { selectToolAndClose(ToolType.CLONE_STAMP) }
                    )
                )
            }
            if (isToolCompatibleWithLayer(ToolType.LIQUIFY, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Liquify Warp",
                        subtitle = "Push, bloat & pinch pixels",
                        icon = Icons.Default.Waves,
                        shortcut = "Q",
                        testTag = "tool_liquify",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.LIQUIFY,
                        onClick = { selectToolAndClose(ToolType.LIQUIFY) }
                    )
                )
            }
            if (isToolCompatibleWithLayer(ToolType.DODGE, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Dodge (Lighten)",
                        subtitle = "Brighten highlights locally",
                        icon = Icons.Default.BrightnessHigh,
                        testTag = "tool_dodge",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.DODGE,
                        onClick = { selectToolAndClose(ToolType.DODGE) }
                    )
                )
            }
            if (isToolCompatibleWithLayer(ToolType.BURN, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Burn (Darken)",
                        subtitle = "Deepen shadows locally",
                        icon = Icons.Default.BrightnessLow,
                        testTag = "tool_burn",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.BURN,
                        onClick = { selectToolAndClose(ToolType.BURN) }
                    )
                )
            }
            if (isToolCompatibleWithLayer(ToolType.SMUDGE, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Smudge Brush",
                        subtitle = "Softly blend & smear tones",
                        icon = Icons.Default.BlurOn,
                        testTag = "tool_smudge",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.SMUDGE,
                        onClick = { selectToolAndClose(ToolType.SMUDGE) }
                    )
                )
            }
        }

        ToolCategory.CUT -> buildList {
            if (isToolCompatibleWithLayer(ToolType.ERASER, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Mask Eraser",
                        subtitle = "Non-destructive brush masking",
                        icon = Icons.Default.CleaningServices,
                        shortcut = "E",
                        testTag = "tool_eraser",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.ERASER,
                        onClick = { selectToolAndClose(ToolType.ERASER) }
                    )
                )
            }
            if (isToolCompatibleWithLayer(ToolType.SCISSORS, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Scissors Split",
                        subtitle = "Snip vector path at anchor point",
                        icon = Icons.Default.ContentCut,
                        shortcut = "C",
                        testTag = "tool_scissors",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.SCISSORS,
                        onClick = { selectToolAndClose(ToolType.SCISSORS) }
                    )
                )
            }
            if (isToolCompatibleWithLayer(ToolType.KNIFE, selectedLayer)) {
                add(
                    FlyoutToolEntry(
                        label = "Knife Slice",
                        subtitle = "Freehand slice across shapes",
                        icon = Icons.AutoMirrored.Filled.CallSplit,
                        shortcut = "K",
                        testTag = "tool_knife",
                        isSelected = !marqueeSelectMode && activeTool == ToolType.KNIFE,
                        onClick = { selectToolAndClose(ToolType.KNIFE) }
                    )
                )
            }
        }
    }

    ToolCategory.entries.forEach { category ->
        val entries = buildEntriesFor(category)
        if (entries.isEmpty()) return@forEach

        val isCategoryActive = activeCategory == category
        val isTrayOpen = openCategory == category
        val displayIcon = lastIconByCategory[category] ?: category.defaultIcon

        Box(contentAlignment = Alignment.Center) {
            CategoryButtonWithBadge(
                category = category,
                icon = displayIcon,
                isActive = isCategoryActive,
                isOpen = isTrayOpen,
                hasClipboardBadge = category == ToolCategory.SELECT && clipboardCount > 0,
                onClick = {
                    openCategory = if (isTrayOpen) null else category
                }
            )

            DropdownMenu(
                expanded = isTrayOpen,
                onDismissRequest = { openCategory = null },
                offset = if (isVertical) DpOffset(64.dp, (-12).dp) else DpOffset(0.dp, (-8).dp),
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 8.dp,
                modifier = Modifier
                    .widthIn(min = 236.dp, max = 276.dp)
                    .testTag("tool_flyout_${category.name.lowercase()}")
            ) {
                // Category Flyout Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = category.label.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "${entries.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )

                entries.forEach { entry ->
                    FlyoutToolRow(entry = entry)
                }
            }
        }
    }

    // Subtle separator between the 5 categories and the pinned 1-tap Insert Media button
    if (isVertical) {
        HorizontalDivider(
            modifier = Modifier
                .width(28.dp)
                .padding(vertical = 2.dp),
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f)
        )
    } else {
        VerticalDivider(
            modifier = Modifier
                .height(28.dp)
                .padding(horizontal = 2.dp),
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f)
        )
    }

    // Pinned 1-tap Insert Media button (always immediately visible above the fold with matching compact label)
    Surface(
        onClick = {
            openCategory = null
            onOpenMedia()
        },
        shape = RoundedCornerShape(14.dp),
        color = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = LocalContentColor.current,
        modifier = Modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .testTag("tool_insert_media")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AddPhotoAlternate,
                contentDescription = "Insert Media & Generators",
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Media",
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun CategoryButtonWithBadge(
    category: ToolCategory,
    icon: ImageVector,
    isActive: Boolean,
    isOpen: Boolean,
    hasClipboardBadge: Boolean,
    onClick: () -> Unit
) {
    val containerColor = when {
        isActive -> MaterialTheme.colorScheme.surface
        isOpen -> MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    val contentColor = when {
        isActive || isOpen -> MaterialTheme.colorScheme.primary
        else -> LocalContentColor.current
    }
    val borderStroke = if (isActive) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
    } else {
        null
    }

    Box(contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(14.dp),
            color = containerColor,
            contentColor = contentColor,
            border = borderStroke,
            modifier = Modifier
                .widthIn(min = 50.dp)
                .heightIn(min = 48.dp)
                .testTag("tool_category_${category.name.lowercase()}")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "${category.label} tools",
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = category.label,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Subtle flyout / clipboard indicator dot at top-end corner
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 5.dp, end = 6.dp)
                .size(if (hasClipboardBadge) 6.dp else 4.5.dp)
                .clip(CircleShape)
                .background(
                    when {
                        hasClipboardBadge -> MaterialTheme.colorScheme.tertiary
                        isActive -> MaterialTheme.colorScheme.primary
                        else -> LocalContentColor.current.copy(alpha = 0.55f)
                    }
                )
        )
    }
}

@Composable
private fun FlyoutToolRow(entry: FlyoutToolEntry) {
    val containerColor = if (entry.isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (entry.isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .clickable(onClick = entry.onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(entry.testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (entry.isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = entry.icon,
                    contentDescription = null,
                    tint = if (entry.isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (entry.isSelected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
            Text(
                text = entry.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.72f),
                maxLines = 1
            )
        }

        if (entry.shortcut.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                Text(
                    text = entry.shortcut,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }

        if (entry.isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Active tool",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
