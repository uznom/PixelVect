package com.example.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoFixNormal
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.FilterFrames
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.JoinInner
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LineWeight
import androidx.compose.material.icons.rounded.FilterTiltShift
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PanToolAlt
import androidx.compose.material.icons.rounded.Polyline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.CreativeFilterType
import com.example.data.model.CurvePoint
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.SavedCustomLook
import com.example.data.model.TextStylePreset
import com.example.ui.theme.MonoFontFamily

/**
 * Iconic Snapseed-style 3-destination compact phone bottom bar: Looks | Tools | Export.
 * Keeps the canvas maximally open while putting presets, every tool, and export one thumb away.
 */
@Composable
fun SnapseedBottomNavBar(
    looksOpen: Boolean,
    toolsOpen: Boolean,
    onToggleLooks: () -> Unit,
    onToggleTools: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = cs.surfaceContainer,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("editor_horizontal_floating_toolbar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 0.5.dp, color = cs.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                SnapseedBottomTab(
                    label = "LOOKS",
                    icon = Icons.Rounded.AutoAwesome,
                    selected = looksOpen,
                    testTag = "snapseed_tab_looks",
                    onClick = onToggleLooks,
                    modifier = Modifier.weight(1f)
                )
                SnapseedBottomTab(
                    label = "TOOLS",
                    icon = Icons.Rounded.GridView,
                    selected = toolsOpen,
                    testTag = "snapseed_tab_tools",
                    onClick = onToggleTools,
                    modifier = Modifier.weight(1f)
                )
                SnapseedBottomTab(
                    label = "EXPORT",
                    icon = Icons.Rounded.IosShare,
                    selected = false,
                    testTag = "snapseed_tab_export",
                    onClick = onExport,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SnapseedBottomTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val pillColor = if (selected) cs.primaryContainer else Color.Transparent
    val contentColor = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = pillColor,
        contentColor = contentColor,
        modifier = modifier
            .heightIn(min = 52.dp)
            .padding(horizontal = 4.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private data class SnapseedPhotoLook(
    val id: String,
    val label: String,
    val swatchStart: Long,
    val swatchEnd: Long,
    val transform: (DesignLayer) -> DesignLayer
)

private val BuiltInSnapseedPhotoLooks = listOf(
    SnapseedPhotoLook(
        id = "clean",
        label = "Original",
        swatchStart = 0xFFCFD8DC,
        swatchEnd = 0xFF90A4AE
    ) { layer ->
        layer.copy(
            adjExposure = 0f,
            adjTemperature = 0f,
            adjTint = 0f,
            adjVibrance = 0f,
            filterSaturation = 1f,
            filterContrast = 1f,
            filterBrightness = 0f,
            vignetteStrength = 0f,
            grainAmount = 0f,
            sharpenAmount = 0f,
            toneCurveRgb = emptyList(),
            creativeFilterType = CreativeFilterType.NONE
        )
    },
    SnapseedPhotoLook(
        id = "matte",
        label = "Matte",
        swatchStart = 0xFF8D99AE,
        swatchEnd = 0xFF2B2D42
    ) { layer ->
        layer.copy(
            adjExposure = 0.08f,
            adjTemperature = 0.06f,
            adjVibrance = -0.10f,
            filterContrast = 0.94f,
            filterSaturation = 0.90f,
            toneCurveRgb = listOf(
                CurvePoint(0f, 0.11f),
                CurvePoint(0.32f, 0.34f),
                CurvePoint(0.76f, 0.79f),
                CurvePoint(1f, 0.94f)
            ),
            vignetteStrength = 0.18f,
            grainAmount = 14f,
            creativeFilterType = CreativeFilterType.NONE
        )
    },
    SnapseedPhotoLook(
        id = "vivid",
        label = "Pop",
        swatchStart = 0xFF00C6FF,
        swatchEnd = 0xFF0072FF
    ) { layer ->
        layer.copy(
            adjExposure = 0.10f,
            adjVibrance = 0.32f,
            filterContrast = 1.16f,
            filterSaturation = 1.18f,
            sharpenAmount = 22f,
            vignetteStrength = 0.08f,
            toneCurveRgb = listOf(
                CurvePoint(0f, 0f),
                CurvePoint(0.25f, 0.19f),
                CurvePoint(0.75f, 0.83f),
                CurvePoint(1f, 1f)
            ),
            creativeFilterType = CreativeFilterType.NONE
        )
    },
    SnapseedPhotoLook(
        id = "bw_punch",
        label = "Fine B&W",
        swatchStart = 0xFF757575,
        swatchEnd = 0xFF141414
    ) { layer ->
        layer.copy(
            creativeFilterType = CreativeFilterType.BLACK_AND_WHITE,
            filterContrast = 1.24f,
            adjExposure = 0.05f,
            vignetteStrength = 0.28f,
            grainAmount = 18f,
            sharpenAmount = 16f
        )
    },
    SnapseedPhotoLook(
        id = "warm_vintage",
        label = "Vintage",
        swatchStart = 0xFFF6D365,
        swatchEnd = 0xFFFDA085
    ) { layer ->
        layer.copy(
            creativeFilterType = CreativeFilterType.NONE,
            adjTemperature = 0.28f,
            adjTint = 0.06f,
            adjExposure = 0.06f,
            filterSaturation = 0.82f,
            filterContrast = 0.96f,
            vignetteStrength = 0.32f,
            grainAmount = 24f
        )
    },
    SnapseedPhotoLook(
        id = "noir",
        label = "Noir",
        swatchStart = 0xFF434343,
        swatchEnd = 0xFF000000
    ) { layer ->
        layer.copy(
            creativeFilterType = CreativeFilterType.BLACK_AND_WHITE,
            filterContrast = 1.38f,
            adjExposure = -0.10f,
            vignetteStrength = 0.45f,
            grainAmount = 32f,
            toneCurveRgb = listOf(
                CurvePoint(0f, 0f),
                CurvePoint(0.28f, 0.14f),
                CurvePoint(0.72f, 0.86f),
                CurvePoint(1f, 1f)
            )
        )
    },
    SnapseedPhotoLook(
        id = "sepia",
        label = "Sepia",
        swatchStart = 0xFFC8A97E,
        swatchEnd = 0xFF6B4F35
    ) { layer ->
        layer.copy(
            creativeFilterType = CreativeFilterType.SEPIA,
            filterContrast = 1.06f,
            vignetteStrength = 0.26f,
            grainAmount = 16f
        )
    },
    SnapseedPhotoLook(
        id = "halftone",
        label = "Print",
        swatchStart = 0xFFECEFF1,
        swatchEnd = 0xFF263238
    ) { layer ->
        layer.copy(
            creativeFilterType = CreativeFilterType.HALFTONE,
            filterContrast = 1.10f
        )
    }
)

private data class CanvasBgLook(
    val id: String,
    val label: String,
    val bgType: ArtboardBackgroundType,
    val color: Int,
    val colorEnd: Int = color,
    val angle: Float = 135f
)

private val BuiltInCanvasBgLooks = listOf(
    CanvasBgLook("white", "Paper", ArtboardBackgroundType.SOLID, 0xFFFFFFFF.toInt()),
    CanvasBgLook("warm", "Cream", ArtboardBackgroundType.SOLID, 0xFFF7F2E8.toInt()),
    CanvasBgLook("slate", "Slate", ArtboardBackgroundType.SOLID, 0xFF1A1F2B.toInt()),
    CanvasBgLook(
        "indigo_grad",
        "Indigo",
        ArtboardBackgroundType.GRADIENT,
        0xFF3D5AFE.toInt(),
        0xFF00B0FF.toInt(),
        135f
    ),
    CanvasBgLook(
        "sunset_grad",
        "Sunset",
        ArtboardBackgroundType.GRADIENT,
        0xFFFF7043.toInt(),
        0xFFFFCA28.toInt(),
        120f
    ),
    CanvasBgLook("clear", "Check", ArtboardBackgroundType.TRANSPARENT, 0xFFFFFFFF.toInt())
)

/**
 * Context-aware Snapseed Looks carousel strip displayed directly above [SnapseedBottomNavBar]:
 * - Photo/Adjustment layer -> non-destructive Photo Looks
 * - Text layer -> saved & built-in Typography Looks
 * - Shape/Path layer -> saved & built-in Graphic Style Looks
 * - No selection -> Canvas Background Looks
 */
@Composable
fun SnapseedLooksCarousel(
    selectedLayer: DesignLayer?,
    textStylePresets: List<TextStylePreset>,
    graphicStylePresets: List<GraphicStylePreset>,
    beforeAfterSplitEnabled: Boolean,
    onUpdateLayer: (DesignLayer) -> Unit,
    onApplyTextStylePreset: (TextStylePreset) -> Unit,
    onApplyGraphicStylePreset: (GraphicStylePreset) -> Unit,
    onUpdateCanvasBackground: (ArtboardBackgroundType, Int, Int, Float) -> Unit,
    onToggleBeforeAfter: () -> Unit,
    onDismiss: () -> Unit,
    savedCustomLooks: List<SavedCustomLook> = emptyList(),
    onApplyCustomLook: (SavedCustomLook) -> Unit = {},
    onOpenCustomLooksDialog: () -> Unit = {},
    showHeader: Boolean = true,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val title = when (selectedLayer?.type) {
        LayerType.IMAGE, LayerType.ADJUSTMENT -> "Photo Looks"
        LayerType.TEXT -> "Text Looks"
        null -> "Canvas Looks"
        else -> "Style Looks"
    }

    Surface(
        shape = if (showHeader) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) else RoundedCornerShape(18.dp),
        color = cs.surfaceContainer,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(0.5.dp, cs.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("snapseed_looks_carousel")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (showHeader) {
                // Compact Snapseed-style strip header: X | Title | Compare | Check
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("snapseed_looks_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close looks", modifier = Modifier.size(20.dp))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface
                        )
                        if (selectedLayer?.type == LayerType.IMAGE || selectedLayer?.type == LayerType.ADJUSTMENT) {
                            IconButton(
                                onClick = onToggleBeforeAfter,
                                modifier = Modifier.testTag("snapseed_looks_compare_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Compare,
                                    contentDescription = "Compare before and after",
                                    tint = if (beforeAfterSplitEnabled) cs.primary else cs.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("snapseed_looks_done_btn")
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Done applying look",
                            tint = cs.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (selectedLayer?.type) {
                    LayerType.IMAGE, LayerType.ADJUSTMENT -> {
                        SnapseedLookSwatchTile(
                            label = "Save / QR",
                            swatchBrush = Brush.linearGradient(listOf(cs.primary, cs.tertiary)),
                            previewText = "QR",
                            testTag = "snapseed_look_save_qr",
                            onClick = onOpenCustomLooksDialog
                        )
                        savedCustomLooks.forEach { look ->
                            SnapseedLookSwatchTile(
                                label = look.name,
                                swatchBrush = Brush.linearGradient(listOf(cs.secondaryContainer, cs.primaryContainer)),
                                previewText = "★",
                                testTag = "snapseed_saved_look_${look.id}",
                                onClick = { onApplyCustomLook(look) }
                            )
                        }
                        BuiltInSnapseedPhotoLooks.forEach { look ->
                            SnapseedLookSwatchTile(
                                label = look.label,
                                swatchBrush = Brush.linearGradient(
                                    listOf(Color(look.swatchStart), Color(look.swatchEnd))
                                ),
                                previewText = if (look.id == "bw_punch" || look.id == "noir") "B&W" else null,
                                testTag = "snapseed_look_${look.id}",
                                onClick = { onUpdateLayer(look.transform(selectedLayer)) }
                            )
                        }
                    }
                    LayerType.TEXT -> {
                        textStylePresets.take(12).forEach { preset ->
                            SnapseedLookSwatchTile(
                                label = preset.name,
                                swatchBrush = Brush.linearGradient(
                                    listOf(Color(preset.fillColor), Color(preset.fillColorEnd))
                                ),
                                previewText = "Aa",
                                previewTextColor = Color.White,
                                testTag = "snapseed_text_look_${preset.id}",
                                onClick = { onApplyTextStylePreset(preset) }
                            )
                        }
                    }
                    null -> {
                        BuiltInCanvasBgLooks.forEach { look ->
                            SnapseedLookSwatchTile(
                                label = look.label,
                                swatchBrush = Brush.linearGradient(
                                    listOf(Color(look.color), Color(look.colorEnd))
                                ),
                                previewText = if (look.bgType == ArtboardBackgroundType.TRANSPARENT) "▦" else null,
                                testTag = "snapseed_canvas_look_${look.id}",
                                onClick = {
                                    onUpdateCanvasBackground(look.bgType, look.color, look.colorEnd, look.angle)
                                }
                            )
                        }
                    }
                    else -> {
                        graphicStylePresets.take(12).forEach { preset ->
                            SnapseedLookSwatchTile(
                                label = preset.name,
                                swatchBrush = Brush.linearGradient(
                                    listOf(Color(preset.style.fillColor), Color(preset.style.fillColorEnd))
                                ),
                                testTag = "snapseed_style_look_${preset.id}",
                                onClick = { onApplyGraphicStylePreset(preset) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SnapseedLookSwatchTile(
    label: String,
    swatchBrush: Brush,
    previewText: String? = null,
    previewTextColor: Color = Color.White,
    testTag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(min = 64.dp, max = 80.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(swatchBrush)
                .border(1.dp, cs.outlineVariant, RoundedCornerShape(14.dp))
        ) {
            if (!previewText.isNullOrEmpty()) {
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = previewTextColor,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

private data class SnapseedGridToolItem(
    val label: String,
    val icon: ImageVector,
    val testTag: String,
    val isActive: Boolean = false,
    val onClick: () -> Unit
)

private data class SnapseedToolSection(
    val title: String,
    val items: List<SnapseedGridToolItem>
)

/**
 * Full-width Snapseed-style 4-column tool picker sheet.
 * Every tile respects [isToolCompatibleWithLayer] and meets the 48.dp touch target guideline.
 * Tapping any tile immediately dismisses the sheet and closes any open edit panel.
 */
@Composable
fun SnapseedToolsGridSheet(
    visible: Boolean,
    activeTool: ToolType,
    selectedLayer: DesignLayer?,
    marqueeSelectMode: Boolean,
    clipboardCount: Int,
    beforeAfterSplitEnabled: Boolean,
    onDismiss: () -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onToggleMarquee: () -> Unit,
    onQuickPaste: () -> Unit,
    onOpenQuickTray: (String) -> Unit,
    onOpenInspector: () -> Unit,
    onToggleQuickBar: () -> Unit,
    onOpenLayers: () -> Unit,
    onOpenHistoryStack: () -> Unit,
    onOpenMedia: () -> Unit,
    onOpenVectorGenerators: () -> Unit,
    onOpenBrushStudio: () -> Unit,
    onOpenPatternMaker: () -> Unit,
    onToggleBeforeAfter: () -> Unit,
    onOpenMotionTimeline: () -> Unit,
    onFitArtboard: () -> Unit,
    onOpenSwipeTune: () -> Unit = {},
    onOpenSnapseedTray: (String) -> Unit = {},
    onOpenCustomLooksDialog: () -> Unit = {},
    onOpenCommandPalette: () -> Unit = {},
    onOpenBrandKits: () -> Unit = {},
    onOpenVectorizer: () -> Unit = {},
    onToggleArtboards: () -> Unit = {},
    onOpenRepeatDialog: () -> Unit = {},
    onTogglePerspective: () -> Unit = {},
    onTogglePuppetWarp: () -> Unit = {},
    onToggleFreeformGradient: () -> Unit = {},
    onToggleIntertwine: () -> Unit = {},
    onToggle3DGizmo: () -> Unit = {},
    perspectiveEditMode: Boolean = false,
    puppetWarpEditMode: Boolean = false,
    freeformGradientEditMode: Boolean = false,
    intertwineActive: Boolean = false,
    gizmo3DActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val isImage = selectedLayer?.type == LayerType.IMAGE
    val isAdjustment = selectedLayer?.type == LayerType.ADJUSTMENT
    val isText = selectedLayer?.type == LayerType.TEXT
    val isGroup = selectedLayer?.type == LayerType.GROUP
    val isVector = selectedLayer != null && !isImage && !isAdjustment && !isText && !isGroup
    val canDeformLayer = selectedLayer != null && !isGroup && !isAdjustment
    var activeFilter by remember { mutableStateOf("All") }

    val sections = remember(
        activeTool, selectedLayer?.id, selectedLayer?.type, selectedLayer?.supportsTrue3D,
        marqueeSelectMode, clipboardCount, beforeAfterSplitEnabled,
        perspectiveEditMode, puppetWarpEditMode, freeformGradientEditMode, intertwineActive, gizmo3DActive
    ) {
        buildList {
            // 0. Snapseed Photo Suite (all 7 iconic tools when editing a photo/adjustment)
            if (isImage || isAdjustment) {
                add(
                    SnapseedToolSection(
                        title = "Snapseed Photo Suite",
                        items = listOf(
                            SnapseedGridToolItem("Swipe Tune", Icons.Rounded.Swipe, "snapseed_tool_swipe_tune") { onDismiss(); onOpenSwipeTune() },
                            SnapseedGridToolItem("Selective", Icons.Rounded.TouchApp, "snapseed_tool_selective") { onDismiss(); onOpenSnapseedTray("SELECTIVE") },
                            SnapseedGridToolItem("Atmosphere", Icons.Rounded.AutoAwesome, "snapseed_tool_atmosphere") { onDismiss(); onOpenSnapseedTray("ATMOSPHERE") },
                            SnapseedGridToolItem("Lens Blur", Icons.Rounded.FilterTiltShift, "snapseed_tool_lens_blur") { onDismiss(); onOpenSnapseedTray("LENS_BLUR") },
                            SnapseedGridToolItem("Expand", Icons.Rounded.OpenInFull, "snapseed_tool_expand") { onDismiss(); onOpenSnapseedTray("EXPAND") },
                            SnapseedGridToolItem("Double Exp", Icons.Rounded.FilterBAndW, "snapseed_tool_double_exp") { onDismiss(); onOpenSnapseedTray("DOUBLE_EXP") },
                            SnapseedGridToolItem("Frames", Icons.Rounded.FilterFrames, "snapseed_tool_frames") { onDismiss(); onOpenSnapseedTray("FRAMES") },
                            SnapseedGridToolItem("Looks / QR", Icons.Rounded.QrCode2, "snapseed_tool_looks_qr") { onDismiss(); onOpenCustomLooksDialog() }
                        )
                    )
                )
            }
            // 1. Studio Essentials & Adjustments (Snapseed-first top row!)
            add(
                SnapseedToolSection(
                    title = "Adjust & Studio",
                    items = buildList {
                        add(
                            SnapseedGridToolItem(
                                label = "Tune / Edit",
                                icon = Icons.Rounded.Tune,
                                testTag = "snapseed_tool_inspector",
                                onClick = {
                                    onDismiss()
                                    onOpenInspector()
                                }
                            )
                        )
                        if (isImage || isAdjustment) {
                            add(
                                SnapseedGridToolItem(
                                    label = "Adjust",
                                    icon = Icons.Rounded.AutoFixHigh,
                                    testTag = "snapseed_tool_adjust",
                                    onClick = {
                                        onDismiss()
                                        onOpenQuickTray("ADJUST")
                                    }
                                )
                            )
                            add(
                                SnapseedGridToolItem(
                                    label = "Filters",
                                    icon = Icons.Rounded.ColorLens,
                                    testTag = "snapseed_tool_filters",
                                    onClick = {
                                        onDismiss()
                                        onOpenQuickTray("COLOR_FILTER")
                                    }
                                )
                            )
                            add(
                                SnapseedGridToolItem(
                                    label = "Blur / FX",
                                    icon = Icons.Rounded.BlurOn,
                                    testTag = "snapseed_tool_fx",
                                    onClick = {
                                        onDismiss()
                                        onOpenQuickTray("CREATIVE_FX")
                                    }
                                )
                            )
                        }
                        if (isImage) {
                            add(
                                SnapseedGridToolItem(
                                    label = "Crop",
                                    icon = Icons.Rounded.Crop,
                                    testTag = "snapseed_tool_crop",
                                    onClick = {
                                        onDismiss()
                                        onOpenQuickTray("CROP")
                                    }
                                )
                            )
                            add(
                                SnapseedGridToolItem(
                                    label = "BG Cutout",
                                    icon = Icons.Rounded.ContentCut,
                                    testTag = "snapseed_tool_bg_remove",
                                    onClick = {
                                        onDismiss()
                                        onOpenQuickTray("BG_REMOVE")
                                    }
                                )
                            )
                        }
                        if (isText) {
                            add(SnapseedGridToolItem("Styles", Icons.Rounded.AutoAwesome, "snapseed_tool_text_styles") { onDismiss(); onOpenQuickTray("STYLES") })
                            add(SnapseedGridToolItem("Font", Icons.Rounded.FontDownload, "snapseed_tool_font") { onDismiss(); onOpenQuickTray("FONT") })
                            add(SnapseedGridToolItem("Curve", Icons.Rounded.Gesture, "snapseed_tool_curve") { onDismiss(); onOpenQuickTray("CURVE") })
                            add(SnapseedGridToolItem("Stroke", Icons.Rounded.BorderColor, "snapseed_tool_stroke") { onDismiss(); onOpenQuickTray("STROKE") })
                            add(SnapseedGridToolItem("Shadow", Icons.Rounded.BlurOn, "snapseed_tool_shadow") { onDismiss(); onOpenQuickTray("SHADOW") })
                        }
                        if (isVector) {
                            add(SnapseedGridToolItem("Gradient", Icons.Rounded.Gradient, "snapseed_tool_gradient") { onDismiss(); onOpenQuickTray("GRADIENT") })
                            add(SnapseedGridToolItem("Stroke", Icons.Rounded.BorderColor, "snapseed_tool_stroke") { onDismiss(); onOpenQuickTray("STROKE") })
                            add(SnapseedGridToolItem("Shadow", Icons.Rounded.BlurOn, "snapseed_tool_shadow") { onDismiss(); onOpenQuickTray("SHADOW") })
                        }
                        if (!isImage && !isAdjustment) {
                            add(SnapseedGridToolItem("Looks / QR", Icons.Rounded.QrCode2, "snapseed_tool_looks_qr") { onDismiss(); onOpenCustomLooksDialog() })
                        }
                        add(
                            SnapseedGridToolItem(
                                label = "Quick Bar",
                                icon = Icons.Rounded.AutoFixNormal,
                                testTag = "compact_switch_to_quick_bar",
                                onClick = {
                                    onDismiss()
                                    onToggleQuickBar()
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Layers",
                                icon = Icons.Rounded.Layers,
                                testTag = "snapseed_tool_layers",
                                onClick = {
                                    onDismiss()
                                    onOpenLayers()
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Stacks",
                                icon = Icons.Rounded.History,
                                testTag = "snapseed_tool_stacks",
                                onClick = {
                                    onDismiss()
                                    onOpenHistoryStack()
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Compare",
                                icon = Icons.Rounded.Compare,
                                testTag = "snapseed_tool_compare",
                                isActive = beforeAfterSplitEnabled,
                                onClick = {
                                    onDismiss()
                                    onToggleBeforeAfter()
                                }
                            )
                        )
                    }
                )
            )

            // 2. Select & Transform
            add(
                SnapseedToolSection(
                    title = "Select & Transform",
                    items = buildList {
                        add(
                            SnapseedGridToolItem(
                                label = "Select",
                                icon = Icons.Rounded.PanToolAlt,
                                testTag = "snapseed_tool_select",
                                isActive = !marqueeSelectMode && activeTool == ToolType.SELECT,
                                onClick = {
                                    onDismiss()
                                    onSelectTool(ToolType.SELECT)
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Marquee",
                                icon = Icons.Rounded.SelectAll,
                                testTag = "snapseed_tool_marquee",
                                isActive = marqueeSelectMode,
                                onClick = {
                                    onDismiss()
                                    onToggleMarquee()
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Eyedropper",
                                icon = Icons.Rounded.Colorize,
                                testTag = "snapseed_tool_eyedropper",
                                isActive = !marqueeSelectMode && activeTool == ToolType.EYEDROPPER,
                                onClick = {
                                    onDismiss()
                                    onSelectTool(ToolType.EYEDROPPER)
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Fit View",
                                icon = Icons.Rounded.FitScreen,
                                testTag = "snapseed_tool_fit",
                                onClick = {
                                    onDismiss()
                                    onFitArtboard()
                                }
                            )
                        )
                        if (clipboardCount > 0) {
                            add(
                                SnapseedGridToolItem(
                                    label = "Paste ($clipboardCount)",
                                    icon = Icons.Rounded.ContentPaste,
                                    testTag = "snapseed_tool_paste",
                                    onClick = {
                                        onDismiss()
                                        onQuickPaste()
                                    }
                                )
                            )
                        }
                    }
                )
            )

            // 3. Draw, Create & Studios
            add(
                SnapseedToolSection(
                    title = "Create & Vector",
                    items = buildList {
                        add(
                            SnapseedGridToolItem(
                                label = "Text",
                                icon = Icons.Rounded.TextFields,
                                testTag = "snapseed_tool_text",
                                isActive = activeTool == ToolType.TEXT,
                                onClick = {
                                    onDismiss()
                                    onSelectTool(ToolType.TEXT)
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Shapes",
                                icon = Icons.Rounded.Category,
                                testTag = "snapseed_tool_shapes",
                                isActive = activeTool == ToolType.RECTANGLE,
                                onClick = {
                                    onDismiss()
                                    onSelectTool(ToolType.RECTANGLE)
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Pen",
                                icon = Icons.Rounded.Gesture,
                                testTag = "snapseed_tool_pen",
                                isActive = activeTool == ToolType.PEN,
                                onClick = {
                                    onDismiss()
                                    onSelectTool(ToolType.PEN)
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Brush",
                                icon = Icons.Rounded.Edit,
                                testTag = "snapseed_tool_pencil",
                                isActive = activeTool == ToolType.PENCIL,
                                onClick = {
                                    onDismiss()
                                    onSelectTool(ToolType.PENCIL)
                                }
                            )
                        )
                        if (isToolCompatibleWithLayer(ToolType.WIDTH_TOOL, selectedLayer)) {
                            add(
                                SnapseedGridToolItem(
                                    label = "Width",
                                    icon = Icons.Rounded.LineWeight,
                                    testTag = "snapseed_tool_width",
                                    isActive = activeTool == ToolType.WIDTH_TOOL,
                                    onClick = {
                                        onDismiss()
                                        onSelectTool(ToolType.WIDTH_TOOL)
                                    }
                                )
                            )
                        }
                        if (isToolCompatibleWithLayer(ToolType.SHAPE_BUILDER, selectedLayer)) {
                            add(
                                SnapseedGridToolItem(
                                    label = "Builder",
                                    icon = Icons.Rounded.JoinInner,
                                    testTag = "snapseed_tool_shape_builder",
                                    isActive = activeTool == ToolType.SHAPE_BUILDER,
                                    onClick = {
                                        onDismiss()
                                        onSelectTool(ToolType.SHAPE_BUILDER)
                                    }
                                )
                            )
                        }
                        add(
                            SnapseedGridToolItem(
                                label = "Media",
                                icon = Icons.Rounded.AddPhotoAlternate,
                                testTag = "snapseed_tool_media",
                                onClick = {
                                    onDismiss()
                                    onOpenMedia()
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "QR / FX",
                                icon = Icons.Rounded.QrCode2,
                                testTag = "snapseed_tool_generators",
                                onClick = {
                                    onDismiss()
                                    onOpenVectorGenerators()
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Brushes",
                                icon = Icons.Rounded.Brush,
                                testTag = "snapseed_tool_brush_studio",
                                onClick = {
                                    onDismiss()
                                    onOpenBrushStudio()
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Patterns",
                                icon = Icons.Rounded.AutoAwesomeMosaic,
                                testTag = "snapseed_tool_pattern_maker",
                                onClick = {
                                    onDismiss()
                                    onOpenPatternMaker()
                                }
                            )
                        )
                        add(
                            SnapseedGridToolItem(
                                label = "Motion",
                                icon = Icons.Rounded.Movie,
                                testTag = "snapseed_tool_motion",
                                onClick = {
                                    onDismiss()
                                    onOpenMotionTimeline()
                                }
                            )
                        )
                    }
                )
            )

            // 3b. Studio & Transform (every studio tool previously hidden in overflow menus or wide bar!)
            add(
                SnapseedToolSection(
                    title = "Studio & Transform",
                    items = buildList {
                        add(SnapseedGridToolItem("Search", Icons.Rounded.Search, "snapseed_tool_search") { onDismiss(); onOpenCommandPalette() })
                        add(SnapseedGridToolItem("Brand Kits", Icons.Rounded.Palette, "snapseed_tool_brand_kits") { onDismiss(); onOpenBrandKits() })
                        add(SnapseedGridToolItem("Vectorizer", Icons.Rounded.AutoFixHigh, "snapseed_tool_vectorizer") { onDismiss(); onOpenVectorizer() })
                        add(SnapseedGridToolItem("Artboards", Icons.Rounded.ViewCarousel, "snapseed_tool_artboards") { onDismiss(); onToggleArtboards() })
                        if (selectedLayer != null) {
                            add(SnapseedGridToolItem("Repeat", Icons.Rounded.AutoAwesomeMotion, "snapseed_tool_repeat") { onDismiss(); onOpenRepeatDialog() })
                        }
                        if (canDeformLayer) {
                            add(SnapseedGridToolItem("Perspective", Icons.Rounded.Transform, "snapseed_tool_perspective", perspectiveEditMode) { onDismiss(); onTogglePerspective() })
                            add(SnapseedGridToolItem("Puppet", Icons.Rounded.PushPin, "snapseed_tool_puppet", puppetWarpEditMode) { onDismiss(); onTogglePuppetWarp() })
                            add(SnapseedGridToolItem("Freeform", Icons.Rounded.Grain, "snapseed_tool_freeform_grad", freeformGradientEditMode) { onDismiss(); onToggleFreeformGradient() })
                            add(SnapseedGridToolItem("Intertwine", Icons.Rounded.AllInclusive, "snapseed_tool_intertwine", intertwineActive) { onDismiss(); onToggleIntertwine() })
                        }
                        if (selectedLayer?.supportsTrue3D == true) {
                            add(SnapseedGridToolItem("3D Gizmo", Icons.Rounded.ViewInAr, "snapseed_tool_3d_gizmo", gizmo3DActive) { onDismiss(); onToggle3DGizmo() })
                        }
                    }
                )
            )

            // 4. Retouch & Cut (strictly filtered by active layer compatibility)
            val retouchAndCut = buildList {
                if (isToolCompatibleWithLayer(ToolType.CLONE_STAMP, selectedLayer)) {
                    add(SnapseedGridToolItem("Healing", Icons.Rounded.Healing, "snapseed_tool_clone", activeTool == ToolType.CLONE_STAMP) { onDismiss(); onSelectTool(ToolType.CLONE_STAMP) })
                }
                if (isToolCompatibleWithLayer(ToolType.LIQUIFY, selectedLayer)) {
                    add(SnapseedGridToolItem("Liquify", Icons.Rounded.Waves, "snapseed_tool_liquify", activeTool == ToolType.LIQUIFY) { onDismiss(); onSelectTool(ToolType.LIQUIFY) })
                }
                if (isToolCompatibleWithLayer(ToolType.DODGE, selectedLayer)) {
                    add(SnapseedGridToolItem("Dodge", Icons.Rounded.BrightnessHigh, "snapseed_tool_dodge", activeTool == ToolType.DODGE) { onDismiss(); onSelectTool(ToolType.DODGE) })
                }
                if (isToolCompatibleWithLayer(ToolType.BURN, selectedLayer)) {
                    add(SnapseedGridToolItem("Burn", Icons.Rounded.BrightnessLow, "snapseed_tool_burn", activeTool == ToolType.BURN) { onDismiss(); onSelectTool(ToolType.BURN) })
                }
                if (isToolCompatibleWithLayer(ToolType.SMUDGE, selectedLayer)) {
                    add(SnapseedGridToolItem("Smudge", Icons.Rounded.BlurOn, "snapseed_tool_smudge", activeTool == ToolType.SMUDGE) { onDismiss(); onSelectTool(ToolType.SMUDGE) })
                }
                if (isToolCompatibleWithLayer(ToolType.MAGIC_WAND, selectedLayer)) {
                    add(SnapseedGridToolItem("Wand", Icons.Rounded.AutoFixNormal, "snapseed_tool_wand", activeTool == ToolType.MAGIC_WAND) { onDismiss(); onSelectTool(ToolType.MAGIC_WAND) })
                }
                if (isToolCompatibleWithLayer(ToolType.LASSO, selectedLayer)) {
                    add(SnapseedGridToolItem("Lasso", Icons.Rounded.Polyline, "snapseed_tool_lasso", activeTool == ToolType.LASSO) { onDismiss(); onSelectTool(ToolType.LASSO) })
                }
                if (isToolCompatibleWithLayer(ToolType.ERASER, selectedLayer)) {
                    add(SnapseedGridToolItem("Mask Erase", Icons.Rounded.CleaningServices, "snapseed_tool_eraser", activeTool == ToolType.ERASER) { onDismiss(); onSelectTool(ToolType.ERASER) })
                }
                if (isToolCompatibleWithLayer(ToolType.SCISSORS, selectedLayer)) {
                    add(SnapseedGridToolItem("Scissors", Icons.Rounded.ContentCut, "snapseed_tool_scissors", activeTool == ToolType.SCISSORS) { onDismiss(); onSelectTool(ToolType.SCISSORS) })
                }
                if (isToolCompatibleWithLayer(ToolType.KNIFE, selectedLayer)) {
                    add(SnapseedGridToolItem("Knife", Icons.AutoMirrored.Rounded.CallSplit, "snapseed_tool_knife", activeTool == ToolType.KNIFE) { onDismiss(); onSelectTool(ToolType.KNIFE) })
                }
            }
            if (retouchAndCut.isNotEmpty()) {
                add(SnapseedToolSection(title = "Retouch & Cut", items = retouchAndCut))
            }
        }
    }

    val totalToolCount = remember(sections) { sections.sumOf { it.items.size } }
    val filterTabs = remember(sections) {
        listOf("All") + sections.map { sec ->
            when (sec.title) {
                "Snapseed Photo Suite" -> "Photo FX"
                "Adjust & Studio" -> "Adjust"
                "Select & Transform" -> "Select"
                "Create & Vector" -> "Create"
                "Studio & Transform" -> "Studio"
                "Retouch & Cut" -> "Retouch"
                else -> sec.title
            }
        }
    }
    val visibleSections = remember(sections, activeFilter) {
        if (activeFilter == "All" || filterTabs.none { it == activeFilter }) {
            sections
        } else {
            sections.filter { sec ->
                val shortLabel = when (sec.title) {
                    "Snapseed Photo Suite" -> "Photo FX"
                    "Adjust & Studio" -> "Adjust"
                    "Select & Transform" -> "Select"
                    "Create & Vector" -> "Create"
                    "Studio & Transform" -> "Studio"
                    "Retouch & Cut" -> "Retouch"
                    else -> sec.title
                }
                shortLabel == activeFilter
            }
        }
    }

    if (visible) {
        Box(modifier = modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = spring()),
                exit = fadeOut(animationSpec = spring()),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(cs.scrim.copy(alpha = 0.40f))
                        .clickable(onClick = onDismiss)
                        .testTag("snapseed_tools_scrim")
                )
            }

            AnimatedVisibility(
                visible = true,
                enter = slideInVertically(animationSpec = spring()) { it } + fadeIn(),
                exit = slideOutVertically(animationSpec = spring()) { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = cs.surfaceContainerLow,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(0.5.dp, cs.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .navigationBarsPadding()
                .testTag("snapseed_tools_grid_sheet")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Drag Handle Pill
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onDismiss)
                        .padding(top = 10.dp, bottom = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(cs.outlineVariant)
                    )
                }

                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "TOOLS",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            color = cs.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = cs.secondaryContainer
                        ) {
                            Text(
                                text = "${selectedLayer?.type?.name ?: "CANVAS"} • $totalToolCount",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = cs.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("snapseed_tools_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close tools")
                    }
                }

                // Quick section filter strip so every tool group is 1 tap away (no hidden sections below the fold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filterTabs.forEach { tab ->
                        FilterChip(
                            selected = activeFilter == tab || (tab == "All" && filterTabs.none { it == activeFilter }),
                            onClick = { activeFilter = tab },
                            shape = CircleShape,
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = cs.surfaceVariant,
                                labelColor = cs.onSurfaceVariant,
                                selectedContainerColor = cs.primaryContainer,
                                selectedLabelColor = cs.primary
                            ),
                            label = { Text(tab, maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("snapseed_tools_filter_${tab.lowercase().replace(" ", "_")}")
                        )
                    }
                }

                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.55f))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (!isImage && !isAdjustment && activeFilter == "All") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("snapseed_photo_hint_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Select or import a photo for Photo FX & Retouch brushes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                AssistChip(
                                    onClick = { onDismiss(); onOpenMedia() },
                                    label = { Text("Media") },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    visibleSections.forEach { section ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = section.title.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = cs.primary,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            section.items.chunked(4).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    rowItems.forEach { item ->
                                        SnapseedGridTile(
                                            item = item,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(4 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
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
    }
}

@Composable
private fun SnapseedGridTile(
    item: SnapseedGridToolItem,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = item.onClick)
            .heightIn(min = 68.dp)
            .padding(vertical = 6.dp, horizontal = 2.dp)
            .testTag(item.testTag)
    ) {
        Surface(
            shape = CircleShape,
            color = if (item.isActive) cs.primary else cs.surfaceContainerHighest,
            contentColor = if (item.isActive) cs.onPrimary else cs.onSurface,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (item.isActive) FontWeight.Bold else FontWeight.Medium,
            color = if (item.isActive) cs.primary else cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
