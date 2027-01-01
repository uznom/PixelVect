package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
    SELECT("Select", Icons.Rounded.PanToolAlt),
    DRAW("Draw", Icons.Rounded.Edit),
    CREATE("Create", Icons.Rounded.Category),
    RETOUCH("Retouch", Icons.Rounded.AutoFixNormal),
    CUT("Cut", Icons.Rounded.ContentCut)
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
    ToolType.SELECT -> Icons.Rounded.PanToolAlt
    ToolType.EYEDROPPER -> Icons.Rounded.Colorize
    ToolType.PEN -> Icons.Rounded.Gesture
    ToolType.PENCIL -> Icons.Rounded.Edit
    ToolType.WIDTH_TOOL -> Icons.Rounded.LineWeight
    ToolType.SHAPE_BUILDER -> Icons.Rounded.JoinInner
    ToolType.TEXT -> Icons.Rounded.TextFields
    in SHAPE_TOOL_TYPES -> Icons.Rounded.Category
    ToolType.MAGIC_WAND -> Icons.Rounded.AutoFixNormal
    ToolType.LASSO -> Icons.Rounded.Polyline
    ToolType.CLONE_STAMP -> Icons.Rounded.Healing
    ToolType.LIQUIFY -> Icons.Rounded.Waves
    ToolType.DODGE -> Icons.Rounded.BrightnessHigh
    ToolType.BURN -> Icons.Rounded.BrightnessLow
    ToolType.SMUDGE -> Icons.Rounded.BlurOn
    ToolType.ERASER -> Icons.Rounded.CleaningServices
    ToolType.SCISSORS -> Icons.Rounded.ContentCut
    ToolType.KNIFE -> Icons.AutoMirrored.Rounded.CallSplit
    else -> Icons.Rounded.PanToolAlt
}

private data class FlyoutToolEntry(
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val shortcut: String = "",
    val testTag: String,
    val isSelected: Boolean,
    val compatibility: ToolCompatibilityResult = ToolCompatibilityResult.Enabled,
    val onClick: () -> Unit
)

/**
 * Categorized Material 3 Studio Toolbar with anchored tap flyout trays,
 * unified dimmed-with-hint compatibility rules, an always-visible Photo FX hub,
 * and a pinned 1-tap Insert Media button.
 */
@Composable
fun CategorizedStudioToolbar(
    activeTool: ToolType,
    clipboardCount: Int,
    selectedLayer: DesignLayer? = null,
    allLayers: List<DesignLayer> = emptyList(),
    marqueeSelectMode: Boolean = false,
    isVertical: Boolean = true,
    onToolSelect: (ToolType) -> Unit,
    onDimmedClick: (ToolCompatibilityResult.Dimmed) -> Unit = {},
    onToggleMarquee: () -> Unit = {},
    onOpenStickers: () -> Unit = {},
    onOpenVectorGenerators: () -> Unit = {},
    onOpenMedia: () -> Unit,
    onQuickPaste: () -> Unit,
    onOpenSwipeTune: (() -> Unit)? = null,
    onOpenSnapseedTray: ((String) -> Unit)? = null,
    onOpenCustomLooksDialog: (() -> Unit)? = null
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
                Icons.Rounded.SelectAll
            } else {
                iconForTool(activeTool)
            }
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
                    icon = Icons.Rounded.PanToolAlt,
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
                    icon = Icons.Rounded.SelectAll,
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
                    icon = Icons.Rounded.Colorize,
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
                        icon = Icons.Rounded.ContentPaste,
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
                    icon = Icons.Rounded.Gesture,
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
                    icon = Icons.Rounded.Edit,
                    shortcut = "B",
                    testTag = "tool_pencil",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.PENCIL,
                    onClick = { selectToolAndClose(ToolType.PENCIL) }
                )
            )
            val widthCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.WIDTH_TOOL, selectedLayer, allLayers)
            add(
                FlyoutToolEntry(
                    label = "Variable Width",
                    subtitle = if (widthCompat is ToolCompatibilityResult.Dimmed) "Select a vector path" else "Pinch & swell stroke profiles",
                    icon = Icons.Rounded.LineWeight,
                    shortcut = "Shift+W",
                    testTag = "tool_width_tool",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.WIDTH_TOOL,
                    compatibility = widthCompat,
                    onClick = { selectToolAndClose(ToolType.WIDTH_TOOL) }
                )
            )
            val builderCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.SHAPE_BUILDER, selectedLayer, allLayers)
            add(
                FlyoutToolEntry(
                    label = "Shape Builder",
                    subtitle = if (builderCompat is ToolCompatibilityResult.Dimmed) "Select a vector shape" else "Merge or erase overlapping regions",
                    icon = Icons.Rounded.JoinInner,
                    shortcut = "Shift+M",
                    testTag = "tool_shape_builder",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.SHAPE_BUILDER,
                    compatibility = builderCompat,
                    onClick = { selectToolAndClose(ToolType.SHAPE_BUILDER) }
                )
            )
        }

        ToolCategory.CREATE -> listOf(
            FlyoutToolEntry(
                label = "Typography",
                subtitle = "Add & style custom text",
                icon = Icons.Rounded.TextFields,
                shortcut = "T",
                testTag = "tool_text",
                isSelected = !marqueeSelectMode && activeTool == ToolType.TEXT,
                onClick = { selectToolAndClose(ToolType.TEXT) }
            ),
            FlyoutToolEntry(
                label = "Shapes",
                subtitle = "Rect, circle, star, arrow, heart & more",
                icon = Icons.Rounded.Category,
                shortcut = "R",
                testTag = "tool_rectangle",
                isSelected = !marqueeSelectMode && activeTool in SHAPE_TOOL_TYPES,
                onClick = { selectToolAndClose(ToolType.RECTANGLE) }
            ),
            FlyoutToolEntry(
                label = "QR & Callouts",
                subtitle = "Offline QR codes, arrows & bubbles",
                icon = Icons.Rounded.QrCode2,
                testTag = "tool_vector_generators",
                isSelected = false,
                onClick = {
                    openCategory = null
                    onOpenVectorGenerators()
                }
            )
        )

        ToolCategory.RETOUCH -> buildList {
            fun addRetouchTool(tool: ToolType, label: String, subtitle: String, icon: ImageVector, shortcut: String = "", tag: String) {
                val compat = ToolCompatibilityMatrix.evaluateTool(tool, selectedLayer, allLayers)
                add(
                    FlyoutToolEntry(
                        label = label,
                        subtitle = if (compat is ToolCompatibilityResult.Dimmed) "Photo layer needed" else subtitle,
                        icon = icon,
                        shortcut = shortcut,
                        testTag = tag,
                        isSelected = !marqueeSelectMode && activeTool == tool,
                        compatibility = compat,
                        onClick = { selectToolAndClose(tool) }
                    )
                )
            }
            addRetouchTool(ToolType.MAGIC_WAND, "Magic Wand", "Color-tolerance selection", Icons.Rounded.AutoFixNormal, "W", "tool_magic_wand")
            addRetouchTool(ToolType.LASSO, "Lasso Select", "Freehand, polygon & magnetic", Icons.Rounded.Polyline, "L", "tool_lasso")
            addRetouchTool(ToolType.CLONE_STAMP, "Clone / Heal", "Paint over blemishes & spots", Icons.Rounded.Healing, "S", "tool_clone_stamp")
            addRetouchTool(ToolType.LIQUIFY, "Liquify Warp", "Push, bloat & pinch pixels", Icons.Rounded.Waves, "Q", "tool_liquify")
            addRetouchTool(ToolType.DODGE, "Dodge (Lighten)", "Brighten highlights locally", Icons.Rounded.BrightnessHigh, "", "tool_dodge")
            addRetouchTool(ToolType.BURN, "Burn (Darken)", "Deepen shadows locally", Icons.Rounded.BrightnessLow, "", "tool_burn")
            addRetouchTool(ToolType.SMUDGE, "Smudge Brush", "Softly blend & smear tones", Icons.Rounded.BlurOn, "", "tool_smudge")
        }

        ToolCategory.CUT -> buildList {
            val eraserCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.ERASER, selectedLayer, allLayers)
            add(
                FlyoutToolEntry(
                    label = "Mask Eraser",
                    subtitle = if (eraserCompat is ToolCompatibilityResult.Dimmed) "Visual layer needed" else "Non-destructive brush masking",
                    icon = Icons.Rounded.CleaningServices,
                    shortcut = "E",
                    testTag = "tool_eraser",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.ERASER,
                    compatibility = eraserCompat,
                    onClick = { selectToolAndClose(ToolType.ERASER) }
                )
            )
            val scissorsCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.SCISSORS, selectedLayer, allLayers)
            add(
                FlyoutToolEntry(
                    label = "Scissors Split",
                    subtitle = if (scissorsCompat is ToolCompatibilityResult.Dimmed) "Vector path needed" else "Snip vector path at anchor point",
                    icon = Icons.Rounded.ContentCut,
                    shortcut = "C",
                    testTag = "tool_scissors",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.SCISSORS,
                    compatibility = scissorsCompat,
                    onClick = { selectToolAndClose(ToolType.SCISSORS) }
                )
            )
            val knifeCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.KNIFE, selectedLayer, allLayers)
            add(
                FlyoutToolEntry(
                    label = "Knife Slice",
                    subtitle = if (knifeCompat is ToolCompatibilityResult.Dimmed) "Vector shape needed" else "Freehand slice across shapes",
                    icon = Icons.AutoMirrored.Rounded.CallSplit,
                    shortcut = "K",
                    testTag = "tool_knife",
                    isSelected = !marqueeSelectMode && activeTool == ToolType.KNIFE,
                    compatibility = knifeCompat,
                    onClick = { selectToolAndClose(ToolType.KNIFE) }
                )
            )
        }
    }

    ToolCategory.entries.forEach { category ->
        val entries = buildEntriesFor(category)
        val hasAnyEnabled = entries.any { it.compatibility.isEnabled }
        val isCategoryActive = activeCategory == category
        val isTrayOpen = openCategory == category
        val displayIcon = lastIconByCategory[category] ?: category.defaultIcon

        Box(contentAlignment = Alignment.Center) {
            CategoryButtonWithBadge(
                category = category,
                icon = displayIcon,
                isActive = isCategoryActive,
                isOpen = isTrayOpen,
                isDimmed = !hasAnyEnabled,
                hasClipboardBadge = category == ToolCategory.SELECT && clipboardCount > 0,
                onClick = {
                    openCategory = if (isTrayOpen) null else category
                }
            )

            DropdownMenu(
                expanded = isTrayOpen,
                onDismissRequest = { openCategory = null },
                offset = if (isVertical) DpOffset(64.dp, (-12).dp) else DpOffset(0.dp, (-8).dp),
                shape = RoundedCornerShape(20.dp),
                containerColor = com.example.ui.theme.LocalHyperColors.current.cardSurface,
                border = BorderStroke(0.5.dp, com.example.ui.theme.LocalHyperColors.current.divider),
                tonalElevation = 0.dp,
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
                    FlyoutToolRow(entry = entry, onDimmedClick = { openCategory = null; onDimmedClick(it) })
                }
            }
        }
    }

    // Unified Photo FX hub (always visible on wide/tablet/foldable layouts; dimmed when not editing a photo/adjustment)
    val hasPhotoFxCallbacks = onOpenSwipeTune != null || onOpenSnapseedTray != null || onOpenCustomLooksDialog != null
    val isPhotoActive = selectedLayer?.type == LayerType.IMAGE || selectedLayer?.type == LayerType.ADJUSTMENT
    var photoFxMenuOpen by remember { mutableStateOf(false) }

    if (hasPhotoFxCallbacks) {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                onClick = {
                    openCategory = null
                    photoFxMenuOpen = !photoFxMenuOpen
                },
                shape = RoundedCornerShape(14.dp),
                color = if (photoFxMenuOpen) MaterialTheme.colorScheme.surface else androidx.compose.ui.graphics.Color.Transparent,
                contentColor = if (photoFxMenuOpen) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                modifier = Modifier
                    .widthIn(min = 50.dp)
                    .heightIn(min = 48.dp)
                    .alpha(if (isPhotoActive || photoFxMenuOpen) 1f else 0.56f)
                    .testTag("tool_snapseed_photo_fx")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Snapseed Photo FX tools",
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Photo FX",
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (photoFxMenuOpen) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            DropdownMenu(
                expanded = photoFxMenuOpen,
                onDismissRequest = { photoFxMenuOpen = false },
                offset = if (isVertical) DpOffset(64.dp, (-12).dp) else DpOffset(0.dp, (-8).dp),
                shape = RoundedCornerShape(20.dp),
                containerColor = com.example.ui.theme.LocalHyperColors.current.cardSurface,
                border = BorderStroke(0.5.dp, com.example.ui.theme.LocalHyperColors.current.divider),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .widthIn(min = 244.dp, max = 284.dp)
                    .testTag("tool_flyout_photo_fx")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "PHOTO SUITE",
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
                            text = "8",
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
                val photoFxEntries = buildList {
                    if (onOpenSwipeTune != null) {
                        val c = ToolCompatibilityMatrix.evaluatePhotoFx("SWIPE_TUNE", selectedLayer, allLayers)
                        add(FlyoutToolEntry("Swipe Tune", if (c.isEnabled) "Drag to switch & tune live" else "Photo or adjustment needed", Icons.Rounded.Swipe, testTag = "wide_snapseed_swipe_tune", isSelected = false, compatibility = c) { photoFxMenuOpen = false; onOpenSwipeTune() })
                    }
                    if (onOpenSnapseedTray != null) {
                        listOf(
                            Triple("SELECTIVE", "Selective (U-Point)", "Edge-aware local control pins") to (Icons.Rounded.TouchApp to "wide_snapseed_selective"),
                            Triple("ATMOSPHERE", "Atmosphere", "Structure, HDR, Glow & Drama") to (Icons.Rounded.AutoAwesome to "wide_snapseed_atmosphere"),
                            Triple("LENS_BLUR", "Lens Blur", "Radial bokeh & tilt-shift") to (Icons.Rounded.FilterTiltShift to "wide_snapseed_lens_blur"),
                            Triple("EXPAND", "Expand Canvas", "Mirror, edge fade & matte") to (Icons.Rounded.OpenInFull to "wide_snapseed_expand"),
                            Triple("DOUBLE_EXP", "Double Exposure", "Blend 2nd photo offline") to (Icons.Rounded.FilterBAndW to "wide_snapseed_double_exp"),
                            Triple("FRAMES", "Photo Frames", "Polaroid, film, gallery & grunge") to (Icons.Rounded.FilterFrames to "wide_snapseed_frames")
                        ).forEach { (meta, ui) ->
                            val (key, label, sub) = meta
                            val (icon, tag) = ui
                            val c = ToolCompatibilityMatrix.evaluatePhotoFx(key, selectedLayer, allLayers)
                            add(FlyoutToolEntry(label, if (c.isEnabled) sub else "Photo layer needed", icon, testTag = tag, isSelected = false, compatibility = c) { photoFxMenuOpen = false; onOpenSnapseedTray(key) })
                        }
                    }
                    if (onOpenCustomLooksDialog != null) {
                        add(FlyoutToolEntry("Custom Looks & QR", "Save & share looks offline", Icons.Rounded.QrCode2, testTag = "wide_snapseed_looks_qr", isSelected = false) { photoFxMenuOpen = false; onOpenCustomLooksDialog() })
                    }
                }
                photoFxEntries.forEach { entry ->
                    FlyoutToolRow(entry = entry, onDimmedClick = { photoFxMenuOpen = false; onDimmedClick(it) })
                }
            }
        }
    }

    // Subtle separator between the categories and the pinned 1-tap Insert Media button
    if (isVertical) {
        HorizontalDivider(
            modifier = Modifier
                .width(28.dp)
                .padding(vertical = 2.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        )
    } else {
        VerticalDivider(
            modifier = Modifier
                .height(28.dp)
                .padding(horizontal = 2.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        )
    }

    // Pinned 1-tap Insert Media button (always immediately visible above the fold with matching compact label)
    Surface(
        onClick = {
            openCategory = null
            photoFxMenuOpen = false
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
                imageVector = Icons.Rounded.AddPhotoAlternate,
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
    isDimmed: Boolean = false,
    hasClipboardBadge: Boolean,
    onClick: () -> Unit
) {
    val containerColor = when {
        isActive -> MaterialTheme.colorScheme.primaryContainer
        isOpen -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    val contentColor = when {
        isActive -> MaterialTheme.colorScheme.onPrimaryContainer
        isOpen -> MaterialTheme.colorScheme.primary
        else -> LocalContentColor.current
    }
    val borderStroke = when {
        isActive -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        isOpen -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        else -> null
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
                .alpha(if (isDimmed && !isOpen && !isActive) 0.50f else 1f)
                .semantics {
                    if (isDimmed) {
                        stateDescription = "Requires matching layer"
                    }
                }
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
private fun FlyoutToolRow(
    entry: FlyoutToolEntry,
    onDimmedClick: (ToolCompatibilityResult.Dimmed) -> Unit = {}
) {
    val isDimmed = entry.compatibility is ToolCompatibilityResult.Dimmed
    val dimmedReason = (entry.compatibility as? ToolCompatibilityResult.Dimmed)?.reason
    val containerColor = if (entry.isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        entry.isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        isDimmed -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .alpha(if (isDimmed) 0.48f else 1f)
            .semantics {
                if (dimmedReason != null) {
                    contentDescription = "${entry.label}, unavailable. $dimmedReason"
                }
            }
            .clickable {
                if (entry.compatibility is ToolCompatibilityResult.Dimmed) {
                    onDimmedClick(entry.compatibility)
                } else {
                    entry.onClick()
                }
            }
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
                imageVector = Icons.Rounded.Check,
                contentDescription = "Active tool",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
