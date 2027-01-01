package com.example.ui.editor

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.res.painterResource
import com.composables.icons.lucide.R as LucideR
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoFixNormal
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.FilterFrames
import androidx.compose.material.icons.rounded.FilterTiltShift
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.JoinInner
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LineWeight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanToolAlt
import androidx.compose.material.icons.rounded.Polyline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.SavedCustomLook
import com.example.data.model.TextStylePreset

/**
 * Single-slot bottom sheet router for compact phones: renders at most ONE sheet at a time
 * (Create, Edit, Photo, Layers, or More) cleanly above [UnifiedBottomNavBar].
 */
@Composable
fun UnifiedActiveSheetHost(
    activeSheet: EditorSheetSlot,
    selectedLayer: DesignLayer?,
    allLayers: List<DesignLayer>,
    selectedCount: Int,
    activeTool: ToolType,
    marqueeSelectMode: Boolean,
    clipboardCount: Int,
    artboardCount: Int,
    beforeAfterSplitEnabled: Boolean,
    perspectiveEditMode: Boolean,
    puppetWarpEditMode: Boolean,
    freeformGradientEditMode: Boolean,
    intertwineActive: Boolean,
    gizmo3DActive: Boolean,
    cropEditMode: Boolean,
    artboardBgType: ArtboardBackgroundType,
    magnetSnapEnabled: Boolean,
    textStylePresets: List<TextStylePreset>,
    graphicStylePresets: List<GraphicStylePreset>,
    savedCustomLooks: List<SavedCustomLook>,
    inspectorContent: @Composable (Modifier) -> Unit,
    layersContent: @Composable (Modifier) -> Unit,
    quickBarContent: @Composable () -> Unit,
    onDismiss: () -> Unit,
    onSetEditMode: (EditSheetMode) -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onDimmedClick: (ToolCompatibilityResult.Dimmed) -> Unit,
    onToggleMarquee: () -> Unit,
    onQuickPaste: () -> Unit,
    onPickPhotoDirect: () -> Unit,
    onOpenCamera: () -> Unit,
    onImportSvg: () -> Unit,
    onOpenMediaDialog: () -> Unit,
    onOpenShapePicker: () -> Unit,
    onOpenVectorGenerators: () -> Unit,
    onOpenVectorizer: () -> Unit,
    onOpenBrushStudio: () -> Unit,
    onOpenPatternMaker: () -> Unit,
    onOpenQuickTray: (String) -> Unit,
    onOpenPhotoFx: (String) -> Unit,
    onOpenCustomLooksDialog: () -> Unit,
    onUpdateLayer: (DesignLayer) -> Unit,
    onApplyTextStylePreset: (TextStylePreset) -> Unit,
    onApplyGraphicStylePreset: (GraphicStylePreset) -> Unit,
    onApplyCustomLook: (SavedCustomLook) -> Unit,
    onUpdateCanvasBackground: (ArtboardBackgroundType, Int, Int, Float) -> Unit,
    onToggleBeforeAfter: () -> Unit,
    onTogglePerspective: () -> Unit,
    onTogglePuppetWarp: () -> Unit,
    onToggleFreeformGradient: () -> Unit,
    onToggleIntertwine: () -> Unit,
    onToggle3DGizmo: () -> Unit,
    onToggleCrop: () -> Unit,
    onAddAdjustmentLayer: () -> Unit,
    onGroupSelected: () -> Unit,
    onToggleArtboards: () -> Unit,
    onOpenMotionTimeline: () -> Unit,
    onOpenBrandKits: () -> Unit,
    onOpenRepeatDialog: () -> Unit,
    onOpenHistoryTimeline: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenSettings: () -> Unit,
    onQuickAction: (CompatibilityQuickAction, String?) -> Unit,
    maxSheetHeight: Dp = 460.dp,
    bottomNavOverlap: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val bodyMaxHeight = (maxSheetHeight - bottomNavOverlap - 66.dp).coerceAtLeast(140.dp)

    AnimatedVisibility(
        visible = activeSheet != EditorSheetSlot.None,
        enter = slideInVertically(
            animationSpec = spring(
                dampingRatio = 0.86f,
                stiffness = Spring.StiffnessMediumLow
            )
        ) { it },
        exit = slideOutVertically(animationSpec = tween(170)) { it },
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = activeSheet,
            transitionSpec = { fadeIn(tween(130)) togetherWith fadeOut(tween(100)) },
            label = "unified_sheet_content"
        ) { sheet ->
            when (sheet) {
                EditorSheetSlot.None -> Spacer(Modifier.height(0.dp))
                EditorSheetSlot.CreateTray -> UnifiedCreateSheet(
                    activeTool = activeTool,
                    marqueeSelectMode = marqueeSelectMode,
                    clipboardCount = clipboardCount,
                    bodyMaxHeight = bodyMaxHeight,
                    bottomNavOverlap = bottomNavOverlap,
                    onSelectTool = onSelectTool,
                    onToggleMarquee = onToggleMarquee,
                    onQuickPaste = onQuickPaste,
                    onPickPhotoDirect = onPickPhotoDirect,
                    onOpenCamera = onOpenCamera,
                    onImportSvg = onImportSvg,
                    onOpenShapePicker = onOpenShapePicker,
                    onOpenVectorGenerators = onOpenVectorGenerators,
                    onOpenVectorizer = onOpenVectorizer,
                    onOpenBrushStudio = onOpenBrushStudio,
                    onOpenPatternMaker = onOpenPatternMaker,
                    onOpenMediaDialog = onOpenMediaDialog,
                    onDismiss = onDismiss
                )
                is EditorSheetSlot.EditSheet -> UnifiedEditSheet(
                    mode = sheet.mode,
                    selectedLayer = selectedLayer,
                    allLayers = allLayers,
                    selectedCount = selectedCount,
                    activeTool = activeTool,
                    perspectiveEditMode = perspectiveEditMode,
                    puppetWarpEditMode = puppetWarpEditMode,
                    freeformGradientEditMode = freeformGradientEditMode,
                    intertwineActive = intertwineActive,
                    gizmo3DActive = gizmo3DActive,
                    cropEditMode = cropEditMode,
                    artboardBgType = artboardBgType,
                    magnetSnapEnabled = magnetSnapEnabled,
                    bodyMaxHeight = bodyMaxHeight,
                    bottomNavOverlap = bottomNavOverlap,
                    inspectorContent = inspectorContent,
                    quickBarContent = quickBarContent,
                    onSetMode = onSetEditMode,
                    onSelectTool = onSelectTool,
                    onDimmedClick = onDimmedClick,
                    onOpenQuickTray = onOpenQuickTray,
                    onTogglePerspective = onTogglePerspective,
                    onTogglePuppetWarp = onTogglePuppetWarp,
                    onToggleFreeformGradient = onToggleFreeformGradient,
                    onToggleIntertwine = onToggleIntertwine,
                    onToggle3DGizmo = onToggle3DGizmo,
                    onToggleCrop = onToggleCrop,
                    onOpenPhotoTab = { onOpenPhotoFx("__OPEN_TAB__") },
                    onDismiss = onDismiss
                )
                EditorSheetSlot.PhotoSheet -> UnifiedPhotoSheet(
                    selectedLayer = selectedLayer,
                    allLayers = allLayers,
                    activeTool = activeTool,
                    beforeAfterSplitEnabled = beforeAfterSplitEnabled,
                    textStylePresets = textStylePresets,
                    graphicStylePresets = graphicStylePresets,
                    savedCustomLooks = savedCustomLooks,
                    bodyMaxHeight = bodyMaxHeight,
                    bottomNavOverlap = bottomNavOverlap,
                    onSelectTool = onSelectTool,
                    onDimmedClick = onDimmedClick,
                    onOpenPhotoFx = onOpenPhotoFx,
                    onOpenCustomLooksDialog = onOpenCustomLooksDialog,
                    onUpdateLayer = onUpdateLayer,
                    onApplyTextStylePreset = onApplyTextStylePreset,
                    onApplyGraphicStylePreset = onApplyGraphicStylePreset,
                    onApplyCustomLook = onApplyCustomLook,
                    onUpdateCanvasBackground = onUpdateCanvasBackground,
                    onToggleBeforeAfter = onToggleBeforeAfter,
                    onQuickAction = onQuickAction,
                    onDismiss = onDismiss
                )
                EditorSheetSlot.LayersSheet -> UnifiedLayersSheet(
                    selectedCount = selectedCount,
                    artboardCount = artboardCount,
                    bodyMaxHeight = bodyMaxHeight,
                    bottomNavOverlap = bottomNavOverlap,
                    layersContent = layersContent,
                    onAddAdjustmentLayer = onAddAdjustmentLayer,
                    onGroupSelected = onGroupSelected,
                    onToggleArtboards = onToggleArtboards,
                    onDismiss = onDismiss
                )
                EditorSheetSlot.MoreSheet -> UnifiedMoreSheet(
                    selectedLayer = selectedLayer,
                    bodyMaxHeight = bodyMaxHeight,
                    bottomNavOverlap = bottomNavOverlap,
                    onOpenMotionTimeline = onOpenMotionTimeline,
                    onOpenBrandKits = onOpenBrandKits,
                    onOpenBrushStudio = onOpenBrushStudio,
                    onOpenPatternMaker = onOpenPatternMaker,
                    onOpenCustomLooksDialog = onOpenCustomLooksDialog,
                    onOpenRepeatDialog = onOpenRepeatDialog,
                    onDimmedClick = onDimmedClick,
                    onOpenVectorizer = onOpenVectorizer,
                    onToggleArtboards = onToggleArtboards,
                    onOpenHistoryTimeline = onOpenHistoryTimeline,
                    onOpenCommandPalette = onOpenCommandPalette,
                    onOpenShortcuts = onOpenShortcuts,
                    onOpenSettings = onOpenSettings,
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@Composable
private fun SheetShellContainer(
    title: String,
    subtitle: String? = null,
    testTag: String,
    onDismiss: () -> Unit,
    headerActions: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    val headerDragState = rememberDraggableState { delta ->
        val next = (dragOffsetY.value + delta).coerceAtLeast(0f)
        scope.launch { dragOffsetY.snapTo(next) }
    }

    val hc = com.example.ui.theme.LocalHyperColors.current
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = hc.cardSurface,
        contentColor = hc.primaryText,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, if (hc.isDark) Color(0xFF343438) else Color(0xFFDDE1E8)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .graphicsLayer { translationY = dragOffsetY.value.coerceAtLeast(0f) }
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Fixed header with vertical drag-to-dismiss gesture (never scrolls away)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .draggable(
                        state = headerDragState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (dragOffsetY.value > dismissThresholdPx || velocity > 650f) {
                                onDismiss()
                            } else {
                                scope.launch {
                                    dragOffsetY.animateTo(
                                        0f,
                                        spring(
                                            dampingRatio = 0.78f,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                            }
                        }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onDismiss)
                        .padding(top = 10.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(hc.secondaryPillFill)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.3).sp
                            ),
                            color = hc.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = hc.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    headerActions()
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("${testTag}_close")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(hc.secondaryPillFill)
                        ) {
                            Icon(
                                painter = painterResource(LucideR.drawable.lucide_ic_x),
                                contentDescription = "Close $title",
                                tint = hc.secondaryText,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = hc.divider, modifier = Modifier.padding(horizontal = 16.dp))
            content()
        }
    }
}

@Composable
private fun ScrollableSheetBody(
    maxHeight: Dp,
    bottomNavOverlap: Dp,
    verticalSpacing: Dp = 6.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val scrollState = rememberScrollState()
    val bg = com.example.ui.theme.LocalHyperColors.current.cardSurface

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = bottomNavOverlap)
            .heightIn(max = maxHeight.coerceAtLeast(140.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(
                    start = 14.dp,
                    end = 14.dp,
                    top = 6.dp,
                    bottom = 22.dp
                ),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content
        )
        if (scrollState.canScrollBackward) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(Brush.verticalGradient(listOf(bg, Color.Transparent)))
            )
        }
        if (scrollState.canScrollForward) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(12.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, bg.copy(alpha = 0.85f))))
            )
        }
    }
}

@Composable
private fun SheetSectionHeader(label: String) {
    Text(
        text = label.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp,
        color = com.example.ui.theme.LocalHyperColors.current.secondaryText,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
    )
}

/**
 * Reusable tile supporting active state AND dimmed-with-hint state (never hides incompatible tools).
 */
@Composable
fun UnifiedToolTile(
    label: String,
    icon: ImageVector? = null,
    testTag: String,
    compatibility: ToolCompatibilityResult = ToolCompatibilityResult.Enabled,
    isActive: Boolean = false,
    onClick: () -> Unit,
    onDimmedClick: (ToolCompatibilityResult.Dimmed) -> Unit = {},
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null
) {
    val hc = com.example.ui.theme.LocalHyperColors.current
    val isDimmed = compatibility is ToolCompatibilityResult.Dimmed
    val dimmedReason = (compatibility as? ToolCompatibilityResult.Dimmed)?.reason
    val baseFill = if (hc.isDark) Color(0xFF27272A) else Color(0xFFF0F2F6)
    val baseBorder = if (hc.isDark) Color(0xFF343439) else Color(0xFFE0E4EC)
    val containerColor = when {
        isActive -> hc.primaryAccent.copy(alpha = if (hc.isDark) 0.24f else 0.14f)
        isDimmed -> baseFill.copy(alpha = 0.50f)
        else -> baseFill
    }
    val contentColor = when {
        isActive -> hc.primaryAccent
        isDimmed -> hc.secondaryText
        else -> hc.primaryText
    }
    val borderStroke = when {
        isActive -> BorderStroke(1.dp, hc.primaryAccent.copy(alpha = 0.60f))
        isDimmed -> BorderStroke(0.5.dp, baseBorder.copy(alpha = 0.5f))
        else -> BorderStroke(0.5.dp, baseBorder)
    }

    Surface(
        onClick = {
            if (compatibility is ToolCompatibilityResult.Dimmed) {
                onDimmedClick(compatibility)
            } else {
                onClick()
            }
        },
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        contentColor = contentColor,
        border = borderStroke,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .heightIn(min = 62.dp)
            .alpha(if (isDimmed) 0.54f else 1f)
            .semantics {
                contentDescription = if (dimmedReason != null) {
                    "$label, unavailable. $dimmedReason"
                } else {
                    label
                }
                if (isDimmed) {
                    stateDescription = "Unavailable for current layer"
                }
            }
            .testTag(testTag)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (iconRes != null) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(21.dp)
                    )
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isDimmed) {
                Icon(
                    painter = painterResource(LucideR.drawable.lucide_ic_lock),
                    contentDescription = null,
                    tint = hc.secondaryText,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(11.dp)
                )
            }
        }
    }
}

@Composable
private fun TileRow(tiles: List<@Composable (Modifier) -> Unit>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tiles.forEach { render -> render(Modifier.weight(1f)) }
        repeat((4 - tiles.size).coerceAtLeast(0)) {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun UnifiedCreateSheet(
    activeTool: ToolType,
    marqueeSelectMode: Boolean,
    clipboardCount: Int,
    bodyMaxHeight: Dp,
    bottomNavOverlap: Dp,
    onSelectTool: (ToolType) -> Unit,
    onToggleMarquee: () -> Unit,
    onQuickPaste: () -> Unit,
    onPickPhotoDirect: () -> Unit,
    onOpenCamera: () -> Unit,
    onImportSvg: () -> Unit,
    onOpenShapePicker: () -> Unit,
    onOpenVectorGenerators: () -> Unit,
    onOpenVectorizer: () -> Unit,
    onOpenBrushStudio: () -> Unit,
    onOpenPatternMaker: () -> Unit,
    onOpenMediaDialog: () -> Unit,
    onDismiss: () -> Unit
) {
    SheetShellContainer(
        title = "Create & Draw",
        subtitle = "Add layers, shapes, photos & generators",
        testTag = "sheet_create",
        onDismiss = onDismiss
    ) {
        ScrollableSheetBody(
            maxHeight = bodyMaxHeight,
            bottomNavOverlap = bottomNavOverlap
        ) {
            SheetSectionHeader("Basic")
            TileRow(
                listOf(
                    { m -> UnifiedToolTile("Text", iconRes = LucideR.drawable.lucide_ic_type, testTag = "create_tool_text", isActive = activeTool == ToolType.TEXT, onClick = { onSelectTool(ToolType.TEXT) }, modifier = m) },
                    { m -> UnifiedToolTile("Shapes", iconRes = LucideR.drawable.lucide_ic_shapes, testTag = "create_tool_shapes", onClick = onOpenShapePicker, modifier = m) },
                    { m -> UnifiedToolTile("Pen", iconRes = LucideR.drawable.lucide_ic_pen_tool, testTag = "create_tool_pen", isActive = activeTool == ToolType.PEN, onClick = { onSelectTool(ToolType.PEN) }, modifier = m) },
                    { m -> UnifiedToolTile("Brush", iconRes = LucideR.drawable.lucide_ic_brush, testTag = "create_tool_brush", isActive = activeTool == ToolType.PENCIL, onClick = { onSelectTool(ToolType.PENCIL) }, modifier = m) }
                )
            )
            TileRow(
                listOf(
                    { m -> UnifiedToolTile("Select", iconRes = LucideR.drawable.lucide_ic_mouse_pointer_2, testTag = "create_tool_select", isActive = activeTool == ToolType.SELECT && !marqueeSelectMode, onClick = { onSelectTool(ToolType.SELECT) }, modifier = m) },
                    { m -> UnifiedToolTile("Box Select", iconRes = LucideR.drawable.lucide_ic_square_dashed_mouse_pointer, testTag = "create_tool_marquee", isActive = marqueeSelectMode, onClick = onToggleMarquee, modifier = m) },
                    { m -> UnifiedToolTile("Eyedrop", iconRes = LucideR.drawable.lucide_ic_pipette, testTag = "create_tool_eyedropper", isActive = activeTool == ToolType.EYEDROPPER, onClick = { onSelectTool(ToolType.EYEDROPPER) }, modifier = m) },
                    { m ->
                        val pasteCompat = if (clipboardCount > 0) {
                            ToolCompatibilityResult.Enabled
                        } else {
                            ToolCompatibilityResult.Dimmed("Copy a layer first to paste.")
                        }
                        UnifiedToolTile(
                            label = if (clipboardCount > 0) "Paste ($clipboardCount)" else "Paste",
                            iconRes = LucideR.drawable.lucide_ic_clipboard_paste,
                            testTag = "create_tool_paste",
                            compatibility = pasteCompat,
                            onClick = onQuickPaste,
                            modifier = m
                        )
                    }
                )
            )

            SheetSectionHeader("Media")
            TileRow(
                listOf(
                    { m -> UnifiedToolTile("Photo", iconRes = LucideR.drawable.lucide_ic_image_plus, testTag = "create_media_photo", onClick = onPickPhotoDirect, modifier = m) },
                    { m -> UnifiedToolTile("Camera", iconRes = LucideR.drawable.lucide_ic_camera, testTag = "create_media_camera", onClick = onOpenCamera, modifier = m) },
                    { m -> UnifiedToolTile("Import SVG", iconRes = LucideR.drawable.lucide_ic_file_up, testTag = "create_media_svg", onClick = onImportSvg, modifier = m) },
                    { m -> UnifiedToolTile("All Media", iconRes = LucideR.drawable.lucide_ic_folder, testTag = "create_media_all", onClick = onOpenMediaDialog, modifier = m) }
                )
            )

            SheetSectionHeader("Generators & Studio")
            TileRow(
                listOf(
                    { m -> UnifiedToolTile("QR / Badge", iconRes = LucideR.drawable.lucide_ic_qr_code, testTag = "create_gen_qr", onClick = onOpenVectorGenerators, modifier = m) },
                    { m -> UnifiedToolTile("Vectorizer", iconRes = LucideR.drawable.lucide_ic_wand_sparkles, testTag = "create_gen_vectorizer", onClick = onOpenVectorizer, modifier = m) },
                    { m -> UnifiedToolTile("Brush Lab", iconRes = LucideR.drawable.lucide_ic_paintbrush, testTag = "create_studio_brush", onClick = onOpenBrushStudio, modifier = m) },
                    { m -> UnifiedToolTile("Patterns", iconRes = LucideR.drawable.lucide_ic_swatch_book, testTag = "create_studio_pattern", onClick = onOpenPatternMaker, modifier = m) }
                )
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun UnifiedEditSheet(
    mode: EditSheetMode,
    selectedLayer: DesignLayer?,
    allLayers: List<DesignLayer>,
    selectedCount: Int,
    activeTool: ToolType,
    perspectiveEditMode: Boolean,
    puppetWarpEditMode: Boolean,
    freeformGradientEditMode: Boolean,
    intertwineActive: Boolean,
    gizmo3DActive: Boolean,
    cropEditMode: Boolean,
    artboardBgType: ArtboardBackgroundType,
    magnetSnapEnabled: Boolean,
    bodyMaxHeight: Dp,
    bottomNavOverlap: Dp,
    inspectorContent: @Composable (Modifier) -> Unit,
    quickBarContent: @Composable () -> Unit,
    onSetMode: (EditSheetMode) -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onDimmedClick: (ToolCompatibilityResult.Dimmed) -> Unit,
    onOpenQuickTray: (String) -> Unit,
    onTogglePerspective: () -> Unit,
    onTogglePuppetWarp: () -> Unit,
    onToggleFreeformGradient: () -> Unit,
    onToggleIntertwine: () -> Unit,
    onToggle3DGizmo: () -> Unit,
    onToggleCrop: () -> Unit,
    onOpenPhotoTab: () -> Unit,
    onDismiss: () -> Unit
) {
    val contextLabel = when (selectedLayer?.type) {
        null -> "Artboard • No layer selected"
        LayerType.TEXT -> "Text • ${selectedLayer.name}"
        LayerType.IMAGE -> "Photo • ${selectedLayer.name}"
        LayerType.ADJUSTMENT -> "Adjustment • ${selectedLayer.name}"
        LayerType.GROUP -> "Group • ${selectedLayer.name}"
        LayerType.PATH -> "Path • ${selectedLayer.name}"
        else -> "Vector • ${selectedLayer.name}"
    }

    SheetShellContainer(
        title = "Edit",
        subtitle = contextLabel,
        testTag = "sheet_edit",
        onDismiss = onDismiss,
        headerActions = {
            val cs = MaterialTheme.colorScheme
            Surface(
                shape = CircleShape,
                color = cs.surfaceVariant,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(
                        Triple(EditSheetMode.QUICK, "Quick", "edit_mode_quick"),
                        Triple(EditSheetMode.FULL, "Full", "edit_mode_full")
                    ).forEach { (option, label, tag) ->
                        val isSelected = mode == option
                        Surface(
                            onClick = { onSetMode(option) },
                            shape = CircleShape,
                            color = if (isSelected) cs.surfaceContainerLowest else Color.Transparent,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(tag)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) cs.primary else cs.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    ) {
        if (mode == EditSheetMode.FULL) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bodyMaxHeight + bottomNavOverlap)
                    .padding(bottom = bottomNavOverlap)
                    .testTag("compact_inspector_sheet")
            ) {
                inspectorContent(Modifier.fillMaxSize())
            }
        } else {
            ScrollableSheetBody(
                maxHeight = bodyMaxHeight,
                bottomNavOverlap = bottomNavOverlap
            ) {
                // Contextual horizontal quick bar adapted to selected layer
                quickBarContent()

                // Actionable vector/transform/3D/mask tools with dimmed-with-hint compatibility
                val eraserCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.ERASER, selectedLayer, allLayers)
                val widthCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.WIDTH_TOOL, selectedLayer, allLayers)
                val builderCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.SHAPE_BUILDER, selectedLayer, allLayers)
                val scissorsCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.SCISSORS, selectedLayer, allLayers)
                val knifeCompat = ToolCompatibilityMatrix.evaluateTool(ToolType.KNIFE, selectedLayer, allLayers)
                val warpCompat = ToolCompatibilityMatrix.evaluateVectorOr3D("Warp & Pin", selectedLayer, allowImage = true, allLayers = allLayers)
                val freeformCompat = ToolCompatibilityMatrix.evaluateVectorOr3D("Freeform Grad", selectedLayer, allowImage = false, allLayers = allLayers)
                val intertwineCompat = ToolCompatibilityMatrix.evaluateVectorOr3D("Intertwine", selectedLayer, allowImage = true, allLayers = allLayers)
                val gizmo3DCompat = ToolCompatibilityMatrix.evaluateVectorOr3D("3D Gizmo", selectedLayer, allowImage = false, allLayers = allLayers)

                SheetSectionHeader("Geometry & Transform")
                TileRow(
                    listOf(
                        { m -> UnifiedToolTile("Mask Erase", iconRes = LucideR.drawable.lucide_ic_eraser, testTag = "edit_tool_eraser", compatibility = eraserCompat, isActive = activeTool == ToolType.ERASER, onClick = { onSelectTool(ToolType.ERASER) }, onDimmedClick = onDimmedClick, modifier = m) },
                        { m -> UnifiedToolTile("Width", iconRes = LucideR.drawable.lucide_ic_move_horizontal, testTag = "edit_tool_width", compatibility = widthCompat, isActive = activeTool == ToolType.WIDTH_TOOL, onClick = { onSelectTool(ToolType.WIDTH_TOOL) }, onDimmedClick = onDimmedClick, modifier = m) },
                        { m -> UnifiedToolTile("Builder", iconRes = LucideR.drawable.lucide_ic_combine, testTag = "edit_tool_shape_builder", compatibility = builderCompat, isActive = activeTool == ToolType.SHAPE_BUILDER, onClick = { onSelectTool(ToolType.SHAPE_BUILDER) }, onDimmedClick = onDimmedClick, modifier = m) },
                        { m -> UnifiedToolTile("Scissors", iconRes = LucideR.drawable.lucide_ic_scissors, testTag = "edit_tool_scissors", compatibility = scissorsCompat, isActive = activeTool == ToolType.SCISSORS, onClick = { onSelectTool(ToolType.SCISSORS) }, onDimmedClick = onDimmedClick, modifier = m) }
                    )
                )
                TileRow(
                    listOf(
                        { m -> UnifiedToolTile("Knife", iconRes = LucideR.drawable.lucide_ic_slice, testTag = "edit_tool_knife", compatibility = knifeCompat, isActive = activeTool == ToolType.KNIFE, onClick = { onSelectTool(ToolType.KNIFE) }, onDimmedClick = onDimmedClick, modifier = m) },
                        { m -> UnifiedToolTile("Persp. Pin", iconRes = LucideR.drawable.lucide_ic_scan, testTag = "edit_tool_perspective", compatibility = warpCompat, isActive = perspectiveEditMode, onClick = onTogglePerspective, onDimmedClick = onDimmedClick, modifier = m) },
                        { m -> UnifiedToolTile("Puppet", iconRes = LucideR.drawable.lucide_ic_pin, testTag = "edit_tool_puppet", compatibility = warpCompat, isActive = puppetWarpEditMode, onClick = onTogglePuppetWarp, onDimmedClick = onDimmedClick, modifier = m) },
                        { m -> UnifiedToolTile("Intertwine", iconRes = LucideR.drawable.lucide_ic_infinity, testTag = "edit_tool_intertwine", compatibility = intertwineCompat, isActive = intertwineActive, onClick = onToggleIntertwine, onDimmedClick = onDimmedClick, modifier = m) }
                    )
                )
                TileRow(
                    listOf(
                        { m -> UnifiedToolTile("3D Gizmo", iconRes = LucideR.drawable.lucide_ic_box, testTag = "edit_tool_3d_gizmo", compatibility = gizmo3DCompat, isActive = gizmo3DActive, onClick = onToggle3DGizmo, onDimmedClick = onDimmedClick, modifier = m) },
                        { m -> UnifiedToolTile("Freeform", iconRes = LucideR.drawable.lucide_ic_droplets, testTag = "edit_tool_freeform_grad", compatibility = freeformCompat, isActive = freeformGradientEditMode, onClick = onToggleFreeformGradient, onDimmedClick = onDimmedClick, modifier = m) },
                        { m ->
                            val cropCompat = if (selectedLayer?.type == LayerType.IMAGE) {
                                ToolCompatibilityResult.Enabled
                            } else {
                                ToolCompatibilityResult.Dimmed("Crop applies to photo layers.", CompatibilityQuickAction.ADD_PHOTO)
                            }
                            UnifiedToolTile("Crop", iconRes = LucideR.drawable.lucide_ic_crop, testTag = "edit_tool_crop", compatibility = cropCompat, isActive = cropEditMode, onClick = onToggleCrop, onDimmedClick = onDimmedClick, modifier = m)
                        },
                        { m ->
                            if (selectedLayer?.type == LayerType.IMAGE || selectedLayer?.type == LayerType.ADJUSTMENT) {
                                UnifiedToolTile("Photo FX", iconRes = LucideR.drawable.lucide_ic_sparkles, testTag = "edit_bridge_photo", onClick = onOpenPhotoTab, modifier = m)
                            } else {
                                UnifiedToolTile("Canvas BG", iconRes = LucideR.drawable.lucide_ic_palette, testTag = "edit_tool_canvas_bg", isActive = artboardBgType != ArtboardBackgroundType.SOLID, onClick = { onOpenQuickTray("CANVAS_BG") }, modifier = m)
                            }
                        }
                    )
                )
                if (selectedCount >= 2 || magnetSnapEnabled) {
                    Spacer(Modifier.height(2.dp))
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun UnifiedPhotoSheet(
    selectedLayer: DesignLayer?,
    allLayers: List<DesignLayer>,
    activeTool: ToolType,
    beforeAfterSplitEnabled: Boolean,
    textStylePresets: List<TextStylePreset>,
    graphicStylePresets: List<GraphicStylePreset>,
    savedCustomLooks: List<SavedCustomLook>,
    bodyMaxHeight: Dp,
    bottomNavOverlap: Dp,
    onSelectTool: (ToolType) -> Unit,
    onDimmedClick: (ToolCompatibilityResult.Dimmed) -> Unit,
    onOpenPhotoFx: (String) -> Unit,
    onOpenCustomLooksDialog: () -> Unit,
    onUpdateLayer: (DesignLayer) -> Unit,
    onApplyTextStylePreset: (TextStylePreset) -> Unit,
    onApplyGraphicStylePreset: (GraphicStylePreset) -> Unit,
    onApplyCustomLook: (SavedCustomLook) -> Unit,
    onUpdateCanvasBackground: (ArtboardBackgroundType, Int, Int, Float) -> Unit,
    onToggleBeforeAfter: () -> Unit,
    onQuickAction: (CompatibilityQuickAction, String?) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isPhotoOrAdj = selectedLayer?.type == LayerType.IMAGE || selectedLayer?.type == LayerType.ADJUSTMENT
    val existingPhotoId = allLayers.firstOrNull { it.type == LayerType.IMAGE }?.id

    SheetShellContainer(
        title = "Photo & Looks",
        subtitle = if (isPhotoOrAdj) "Adjustments, Looks & retouch brushes" else "Looks & photo tools",
        testTag = "sheet_photo",
        onDismiss = onDismiss,
        headerActions = {
            IconButton(
                onClick = onToggleBeforeAfter,
                modifier = Modifier.testTag("photo_sheet_compare_btn")
            ) {
                Icon(
                    painter = painterResource(LucideR.drawable.lucide_ic_columns_2),
                    contentDescription = "Toggle Before / After Compare",
                    tint = if (beforeAfterSplitEnabled) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    ) {
        UnifiedPhotoDockContent(
            selectedLayer = selectedLayer,
            allLayers = allLayers,
            activeTool = activeTool,
            beforeAfterSplitEnabled = beforeAfterSplitEnabled,
            textStylePresets = textStylePresets,
            graphicStylePresets = graphicStylePresets,
            savedCustomLooks = savedCustomLooks,
            onSelectTool = onSelectTool,
            onDimmedClick = onDimmedClick,
            onOpenPhotoFx = onOpenPhotoFx,
            onOpenCustomLooksDialog = onOpenCustomLooksDialog,
            onUpdateLayer = onUpdateLayer,
            onApplyTextStylePreset = onApplyTextStylePreset,
            onApplyGraphicStylePreset = onApplyGraphicStylePreset,
            onApplyCustomLook = onApplyCustomLook,
            onUpdateCanvasBackground = onUpdateCanvasBackground,
            onToggleBeforeAfter = onToggleBeforeAfter,
            onQuickAction = onQuickAction,
            onDismiss = onDismiss,
            bottomPadding = 12.dp,
            bottomFadeOffset = 0.dp,
            showScrollFades = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = bottomNavOverlap)
                .heightIn(max = bodyMaxHeight.coerceAtLeast(140.dp))
        )
    }
}

/**
 * Reusable Photo & Looks dock body shared between the compact phone Photo sheet
 * and the foldable Book/Tabletop dual-tab dock's Photo tab.
 */
@Composable
fun UnifiedPhotoDockContent(
    selectedLayer: DesignLayer?,
    allLayers: List<DesignLayer>,
    activeTool: ToolType,
    beforeAfterSplitEnabled: Boolean,
    textStylePresets: List<TextStylePreset>,
    graphicStylePresets: List<GraphicStylePreset>,
    savedCustomLooks: List<SavedCustomLook>,
    onSelectTool: (ToolType) -> Unit,
    onDimmedClick: (ToolCompatibilityResult.Dimmed) -> Unit,
    onOpenPhotoFx: (String) -> Unit,
    onOpenCustomLooksDialog: () -> Unit,
    onUpdateLayer: (DesignLayer) -> Unit,
    onApplyTextStylePreset: (TextStylePreset) -> Unit,
    onApplyGraphicStylePreset: (GraphicStylePreset) -> Unit,
    onApplyCustomLook: (SavedCustomLook) -> Unit,
    onUpdateCanvasBackground: (ArtboardBackgroundType, Int, Int, Float) -> Unit,
    onToggleBeforeAfter: () -> Unit,
    onQuickAction: (CompatibilityQuickAction, String?) -> Unit,
    onDismiss: () -> Unit = {},
    bottomPadding: Dp = 6.dp,
    bottomFadeOffset: Dp = 0.dp,
    showScrollFades: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val isPhotoOrAdj = selectedLayer?.type == LayerType.IMAGE || selectedLayer?.type == LayerType.ADJUSTMENT
    val existingPhotoId = allLayers.firstOrNull { it.type == LayerType.IMAGE }?.id
    val scrollState = rememberScrollState()
    val fadeBg = cs.surfaceContainer

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
        // Non-blocking contextual banner when no photo or adjustment layer is selected
        if (!isPhotoOrAdj) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.secondaryContainer.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("photo_sheet_hint_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (existingPhotoId != null) {
                            "Select your photo layer to unlock Retouch & Photo FX."
                        } else {
                            "Add a photo to unlock Retouch & Photo FX."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (existingPhotoId != null) {
                                onQuickAction(CompatibilityQuickAction.SELECT_EXISTING_PHOTO, existingPhotoId)
                            } else {
                                onQuickAction(CompatibilityQuickAction.ADD_PHOTO, null)
                            }
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = cs.primary),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("photo_sheet_hint_action")
                    ) {
                        Text(
                            text = if (existingPhotoId != null) "Select Photo" else "Add Photo",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Looks carousel (adapts to Photo, Text, Shape, or Canvas + offline QR)
        SnapseedLooksCarousel(
            selectedLayer = selectedLayer,
            textStylePresets = textStylePresets,
            graphicStylePresets = graphicStylePresets,
            beforeAfterSplitEnabled = beforeAfterSplitEnabled,
            onUpdateLayer = onUpdateLayer,
            onApplyTextStylePreset = onApplyTextStylePreset,
            onApplyGraphicStylePreset = onApplyGraphicStylePreset,
            onUpdateCanvasBackground = onUpdateCanvasBackground,
            onToggleBeforeAfter = onToggleBeforeAfter,
            onDismiss = onDismiss,
            savedCustomLooks = savedCustomLooks,
            onApplyCustomLook = onApplyCustomLook,
            onOpenCustomLooksDialog = onOpenCustomLooksDialog,
            showHeader = false
        )

        SheetSectionHeader("Photo Adjust")
        TileRow(
            listOf(
                { m -> UnifiedToolTile("Swipe Tune", iconRes = LucideR.drawable.lucide_ic_sun_medium, testTag = "photo_fx_swipe_tune", compatibility = ToolCompatibilityMatrix.evaluatePhotoFx("SWIPE_TUNE", selectedLayer, allLayers), onClick = { onOpenPhotoFx("SWIPE_TUNE") }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Selective", iconRes = LucideR.drawable.lucide_ic_hand, testTag = "photo_fx_selective", compatibility = ToolCompatibilityMatrix.evaluatePhotoFx("SELECTIVE", selectedLayer, allLayers), onClick = { onOpenPhotoFx("SELECTIVE") }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Atmosphere", iconRes = LucideR.drawable.lucide_ic_cloud_fog, testTag = "photo_fx_atmosphere", compatibility = ToolCompatibilityMatrix.evaluatePhotoFx("ATMOSPHERE", selectedLayer, allLayers), onClick = { onOpenPhotoFx("ATMOSPHERE") }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Lens Blur", iconRes = LucideR.drawable.lucide_ic_aperture, testTag = "photo_fx_lens_blur", compatibility = ToolCompatibilityMatrix.evaluatePhotoFx("LENS_BLUR", selectedLayer, allLayers), onClick = { onOpenPhotoFx("LENS_BLUR") }, onDimmedClick = onDimmedClick, modifier = m) }
            )
        )
        TileRow(
            listOf(
                { m -> UnifiedToolTile("Expand", iconRes = LucideR.drawable.lucide_ic_expand, testTag = "photo_fx_expand", compatibility = ToolCompatibilityMatrix.evaluatePhotoFx("EXPAND", selectedLayer, allLayers), onClick = { onOpenPhotoFx("EXPAND") }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Double Exp", iconRes = LucideR.drawable.lucide_ic_blend, testTag = "photo_fx_double_exp", compatibility = ToolCompatibilityMatrix.evaluatePhotoFx("DOUBLE_EXP", selectedLayer, allLayers), onClick = { onOpenPhotoFx("DOUBLE_EXP") }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Frames", iconRes = LucideR.drawable.lucide_ic_frame, testTag = "photo_fx_frames", compatibility = ToolCompatibilityMatrix.evaluatePhotoFx("FRAMES", selectedLayer, allLayers), onClick = { onOpenPhotoFx("FRAMES") }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("All Looks", iconRes = LucideR.drawable.lucide_ic_qr_code, testTag = "photo_fx_looks_qr", onClick = onOpenCustomLooksDialog, modifier = m) }
            )
        )

        SheetSectionHeader("Retouch Brushes")
        TileRow(
            listOf(
                { m -> UnifiedToolTile("Magic Wand", iconRes = LucideR.drawable.lucide_ic_wand, testTag = "photo_tool_magic_wand", compatibility = ToolCompatibilityMatrix.evaluateTool(ToolType.MAGIC_WAND, selectedLayer, allLayers), isActive = activeTool == ToolType.MAGIC_WAND, onClick = { onSelectTool(ToolType.MAGIC_WAND) }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Lasso", iconRes = LucideR.drawable.lucide_ic_lasso, testTag = "photo_tool_lasso", compatibility = ToolCompatibilityMatrix.evaluateTool(ToolType.LASSO, selectedLayer, allLayers), isActive = activeTool == ToolType.LASSO, onClick = { onSelectTool(ToolType.LASSO) }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Clone", iconRes = LucideR.drawable.lucide_ic_bandage, testTag = "photo_tool_clone", compatibility = ToolCompatibilityMatrix.evaluateTool(ToolType.CLONE_STAMP, selectedLayer, allLayers), isActive = activeTool == ToolType.CLONE_STAMP, onClick = { onSelectTool(ToolType.CLONE_STAMP) }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Liquify", iconRes = LucideR.drawable.lucide_ic_waves, testTag = "photo_tool_liquify", compatibility = ToolCompatibilityMatrix.evaluateTool(ToolType.LIQUIFY, selectedLayer, allLayers), isActive = activeTool == ToolType.LIQUIFY, onClick = { onSelectTool(ToolType.LIQUIFY) }, onDimmedClick = onDimmedClick, modifier = m) }
            )
        )
        TileRow(
            listOf(
                { m -> UnifiedToolTile("Dodge", iconRes = LucideR.drawable.lucide_ic_sun, testTag = "photo_tool_dodge", compatibility = ToolCompatibilityMatrix.evaluateTool(ToolType.DODGE, selectedLayer, allLayers), isActive = activeTool == ToolType.DODGE, onClick = { onSelectTool(ToolType.DODGE) }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Burn", iconRes = LucideR.drawable.lucide_ic_moon, testTag = "photo_tool_burn", compatibility = ToolCompatibilityMatrix.evaluateTool(ToolType.BURN, selectedLayer, allLayers), isActive = activeTool == ToolType.BURN, onClick = { onSelectTool(ToolType.BURN) }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Smudge", iconRes = LucideR.drawable.lucide_ic_droplets, testTag = "photo_tool_smudge", compatibility = ToolCompatibilityMatrix.evaluateTool(ToolType.SMUDGE, selectedLayer, allLayers), isActive = activeTool == ToolType.SMUDGE, onClick = { onSelectTool(ToolType.SMUDGE) }, onDimmedClick = onDimmedClick, modifier = m) },
                { m -> UnifiedToolTile("Compare", iconRes = LucideR.drawable.lucide_ic_columns_2, testTag = "photo_tool_compare", isActive = beforeAfterSplitEnabled, onClick = onToggleBeforeAfter, modifier = m) }
            )
        )
        Spacer(Modifier.height(6.dp))
        }
        if (showScrollFades && scrollState.canScrollBackward) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(Brush.verticalGradient(listOf(fadeBg.copy(alpha = 0.85f), Color.Transparent)))
            )
        }
        if (showScrollFades && scrollState.canScrollForward) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomFadeOffset)
                    .fillMaxWidth()
                    .height(12.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, fadeBg.copy(alpha = 0.85f))))
            )
        }
    }
}

@Composable
private fun UnifiedLayersSheet(
    selectedCount: Int,
    artboardCount: Int,
    bodyMaxHeight: Dp,
    bottomNavOverlap: Dp,
    layersContent: @Composable (Modifier) -> Unit,
    onAddAdjustmentLayer: () -> Unit,
    onGroupSelected: () -> Unit,
    onToggleArtboards: () -> Unit,
    onDismiss: () -> Unit
) {
    SheetShellContainer(
        title = "Layers",
        subtitle = if (selectedCount >= 2) "$selectedCount selected" else null,
        testTag = "sheet_layers",
        onDismiss = onDismiss,
        headerActions = {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TextButton(
                    onClick = onAddAdjustmentLayer,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("layers_add_adjustment_btn")
                ) {
                    Text("+ Adj", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                if (selectedCount >= 2) {
                    TextButton(
                        onClick = onGroupSelected,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("layers_group_selected_btn")
                    ) {
                        Text("Group", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(
                    onClick = onToggleArtboards,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("layers_artboards_btn")
                ) {
                    Icon(painterResource(LucideR.drawable.lucide_ic_gallery_horizontal), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("$artboardCount", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bodyMaxHeight + bottomNavOverlap)
                .padding(bottom = bottomNavOverlap)
                .testTag("compact_layers_drawer")
        ) {
            layersContent(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun UnifiedMoreSheet(
    selectedLayer: DesignLayer?,
    bodyMaxHeight: Dp,
    bottomNavOverlap: Dp,
    onOpenMotionTimeline: () -> Unit,
    onOpenBrandKits: () -> Unit,
    onOpenBrushStudio: () -> Unit,
    onOpenPatternMaker: () -> Unit,
    onOpenCustomLooksDialog: () -> Unit,
    onOpenRepeatDialog: () -> Unit,
    onDimmedClick: (ToolCompatibilityResult.Dimmed) -> Unit,
    onOpenVectorizer: () -> Unit,
    onToggleArtboards: () -> Unit,
    onOpenHistoryTimeline: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val repeatCompat = ToolCompatibilityMatrix.evaluateRepeat(selectedLayer)

    SheetShellContainer(
        title = "More Studios & Tools",
        subtitle = "Motion, brand assets, history & settings",
        testTag = "sheet_more",
        onDismiss = onDismiss
    ) {
        ScrollableSheetBody(
            maxHeight = bodyMaxHeight,
            bottomNavOverlap = bottomNavOverlap
        ) {
            SheetSectionHeader("Studios")
            TileRow(
                listOf(
                    { m -> UnifiedToolTile("Motion", iconRes = LucideR.drawable.lucide_ic_film, testTag = "more_studio_motion", onClick = onOpenMotionTimeline, modifier = m) },
                    { m -> UnifiedToolTile("Brand Kits", iconRes = LucideR.drawable.lucide_ic_palette, testTag = "more_studio_brand_kits", onClick = onOpenBrandKits, modifier = m) },
                    { m -> UnifiedToolTile("Brush Lab", iconRes = LucideR.drawable.lucide_ic_paintbrush, testTag = "more_studio_brush_lab", onClick = onOpenBrushStudio, modifier = m) },
                    { m -> UnifiedToolTile("Patterns", iconRes = LucideR.drawable.lucide_ic_swatch_book, testTag = "more_studio_patterns", onClick = onOpenPatternMaker, modifier = m) }
                )
            )

            SheetSectionHeader("Transform & History")
            TileRow(
                listOf(
                    { m -> UnifiedToolTile("Looks / QR", iconRes = LucideR.drawable.lucide_ic_qr_code, testTag = "more_looks_qr", onClick = onOpenCustomLooksDialog, modifier = m) },
                    { m -> UnifiedToolTile("Repeat", iconRes = LucideR.drawable.lucide_ic_repeat, testTag = "more_repeat", compatibility = repeatCompat, onClick = onOpenRepeatDialog, onDimmedClick = onDimmedClick, modifier = m) },
                    { m -> UnifiedToolTile("Vectorizer", iconRes = LucideR.drawable.lucide_ic_wand_sparkles, testTag = "more_vectorizer", onClick = onOpenVectorizer, modifier = m) },
                    { m -> UnifiedToolTile("Artboards", iconRes = LucideR.drawable.lucide_ic_gallery_horizontal, testTag = "more_artboards", onClick = onToggleArtboards, modifier = m) }
                )
            )

            SheetSectionHeader("Utilities")
            TileRow(
                listOf(
                    { m -> UnifiedToolTile("History", iconRes = LucideR.drawable.lucide_ic_history, testTag = "more_history", onClick = onOpenHistoryTimeline, modifier = m) },
                    { m -> UnifiedToolTile("Search", iconRes = LucideR.drawable.lucide_ic_search, testTag = "more_search", onClick = onOpenCommandPalette, modifier = m) },
                    { m -> UnifiedToolTile("Shortcuts", iconRes = LucideR.drawable.lucide_ic_keyboard, testTag = "more_shortcuts", onClick = onOpenShortcuts, modifier = m) },
                    { m -> UnifiedToolTile("Settings", iconRes = LucideR.drawable.lucide_ic_settings, testTag = "more_settings", onClick = onOpenSettings, modifier = m) }
                )
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}
