package com.example.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AlignHorizontalLeft
import androidx.compose.material.icons.automirrored.rounded.AlignHorizontalRight
import androidx.compose.material.icons.automirrored.rounded.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

private data class QuickBarItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val isActiveEffect: Boolean = false
)

/**
 * PixelLab-style horizontal scrollable contextual bar.
 * Adapts to the selected layer type (Text, Shape, Image, Path, or Canvas-only when unselected)
 * and opens compact floating quick property trays synced with the full Inspector.
 */
@Composable
fun PixelLabQuickBar(
    selectedLayer: DesignLayer?,
    activeTray: String?,
    perspectiveEditMode: Boolean,
    artboardBgType: ArtboardBackgroundType,
    onSelectTray: (String?) -> Unit,
    onTogglePerspective: () -> Unit,
    onIntent: (EditorIntent) -> Unit,
    modifier: Modifier = Modifier,
    onOpenRepeatDialog: () -> Unit = {},
    magnetSnapEnabled: Boolean = false,
    bezierMaskEditMode: Boolean = false,
    cropEditMode: Boolean = false,
    selectedCount: Int = if (selectedLayer != null) 1 else 0,
    onOpenStickers: () -> Unit = {},
    onOpenBrushStudio: () -> Unit = {},
    onOpenPatternMaker: () -> Unit = {},
    isMoreExpanded: Boolean? = null,
    onToggleMoreExpanded: ((Boolean) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme

    val items = if (selectedLayer == null) {
        listOf(
            QuickBarItem("BRUSH_STUDIO", "Brushes", Icons.Rounded.Brush),
            QuickBarItem("PATTERN_MAKER", "Patterns", Icons.Rounded.AutoAwesomeMosaic),
            QuickBarItem("CANVAS_BG", "Canvas BG", Icons.Rounded.Wallpaper, artboardBgType != ArtboardBackgroundType.SOLID),
            QuickBarItem("MAGNET", "Magnet", Icons.Rounded.GridOn, magnetSnapEnabled),
            QuickBarItem("ACTION_FIT", "Fit", Icons.Rounded.FitScreen),
            QuickBarItem("ACTION_GRID", "Grid", Icons.Rounded.Grid4x4),
            QuickBarItem("ACTION_RULERS", "Rulers", Icons.Rounded.Straighten)
        )
    } else {
        val layerType = selectedLayer.type
        val isImage = layerType == LayerType.IMAGE
        val isText = layerType == LayerType.TEXT
        val isGroup = layerType == LayerType.GROUP
        val isAdjustment = layerType == LayerType.ADJUSTMENT
        val isVectorShapeOrPath = !isImage && !isText && !isGroup && !isAdjustment

        val hasProAdjust = selectedLayer.adjExposure != 0f ||
            selectedLayer.adjTemperature != 0f ||
            selectedLayer.adjTint != 0f ||
            selectedLayer.adjVibrance != 0f ||
            selectedLayer.levelsBlack != 0f ||
            selectedLayer.levelsGamma != 1f ||
            selectedLayer.levelsWhite != 255f ||
            selectedLayer.vignetteStrength > 0.01f
        val hasCreativeFx = selectedLayer.creativeFilterType != CreativeFilterType.NONE ||
            selectedLayer.gaussianBlurRadius > 0.1f ||
            selectedLayer.colorOverlayEnabled ||
            selectedLayer.gradientOverlayEnabled ||
            selectedLayer.patternOverlayEnabled
        val hasOverlayFx = selectedLayer.colorOverlayEnabled ||
            selectedLayer.gradientOverlayEnabled ||
            selectedLayer.patternOverlayEnabled
        val hasClipMatte = selectedLayer.clipToBelow || selectedLayer.isClippingMask
        val hasColorFilter = selectedLayer.filterHue != 0f ||
            selectedLayer.filterSaturation != 1f ||
            selectedLayer.filterBrightness != 0f ||
            selectedLayer.filterContrast != 1f

        buildList {
            if (isAdjustment) {
                add(QuickBarItem("ADJUST", "Adjust", Icons.Rounded.Tune, hasProAdjust))
                add(QuickBarItem("COLOR_FILTER", "Filters", Icons.Rounded.ColorLens, hasColorFilter))
                add(QuickBarItem("CREATIVE_FX", "Blur / FX", Icons.Rounded.AutoFixNormal, hasCreativeFx))
            } else if (isImage) {
                add(
                    QuickBarItem(
                        "CROP",
                        "Crop",
                        Icons.Rounded.Crop,
                        cropEditMode || selectedLayer.cropLeft > 0f || selectedLayer.cropTop > 0f || selectedLayer.cropRight < 1f || selectedLayer.cropBottom < 1f
                    )
                )
                add(QuickBarItem("ADJUST", "Adjust", Icons.Rounded.Tune, hasProAdjust))
                add(QuickBarItem("BG_REMOVE", "BG Remove", Icons.Rounded.ContentCut, false))
                add(QuickBarItem("COLOR_FILTER", "Filters", Icons.Rounded.ColorLens, hasColorFilter))
                add(QuickBarItem("MASK", "Mask", Icons.Rounded.Brush, selectedLayer.eraserPaths.isNotEmpty() || selectedLayer.maskInverted))
                add(QuickBarItem("POSITION", "Position", Icons.Rounded.OpenWith))
                add(QuickBarItem("IMAGE_TRACE", "Trace SVG", Icons.Rounded.Polyline, false))
                add(QuickBarItem("ERASE_COLOR", "Erase Col", Icons.Rounded.AutoFixHigh, selectedLayer.eraseColorEnabled))
                add(QuickBarItem("INTERTWINE", "Intertwine", Icons.Rounded.AllInclusive, selectedLayer.intertwineZones.isNotEmpty()))
                add(
                    QuickBarItem(
                        "WARP_SKEW",
                        "Warp & Skew",
                        Icons.Rounded.Waves,
                        selectedLayer.envelopeWarpType != EnvelopeWarpType.NONE ||
                            selectedLayer.puppetPins.isNotEmpty()
                    )
                )
                add(QuickBarItem("CLIP_MATTE", "Clip", Icons.Rounded.SubdirectoryArrowRight, hasClipMatte))
                add(QuickBarItem("OVERLAY_FX", "Overlay", Icons.Rounded.Layers, hasOverlayFx))
                add(QuickBarItem("CREATIVE_FX", "Blur / FX", Icons.Rounded.AutoFixNormal, hasCreativeFx))
                add(QuickBarItem("BEZIER_MASK", "Poly Mask", Icons.Rounded.CropFree, selectedLayer.bezierMaskEnabled || bezierMaskEditMode))
                add(QuickBarItem("PERSPECTIVE", "Persp.", Icons.Rounded.Transform, perspectiveEditMode || selectedLayer.perspectivePinModeActive))
                add(QuickBarItem("STROKE", "Stroke", Icons.Rounded.BorderColor, selectedLayer.strokeWidth > 0f || selectedLayer.outerStrokeEnabled))
                add(QuickBarItem("SHADOW", "Shadow", Icons.Rounded.BlurOn, selectedLayer.shadowEnabled))
                add(QuickBarItem("REFLECTION", "Reflect", Icons.Rounded.Flip, selectedLayer.reflectionEnabled))
                add(QuickBarItem("RELATIVE", "Rel Pos", Icons.Rounded.AlignHorizontalCenter))
                add(QuickBarItem("REL_SIZE", "Rel Size", Icons.Rounded.AspectRatio))
                add(QuickBarItem("REPEAT", "Repeat", Icons.Rounded.AutoAwesomeMotion))
                add(QuickBarItem("MAGNET", "Magnet", Icons.Rounded.GridOn, magnetSnapEnabled))
                add(QuickBarItem("CANVAS_BG", "Canvas BG", Icons.Rounded.Wallpaper, artboardBgType != ArtboardBackgroundType.SOLID))
            } else if (isGroup) {
                add(QuickBarItem("LIVE_BOOLEAN", "Pathfinder", Icons.Rounded.JoinInner, selectedLayer.liveBooleanOp != LiveBooleanOperation.NONE))
                add(QuickBarItem("CLIP_MATTE", "Clip", Icons.Rounded.SubdirectoryArrowRight, hasClipMatte))
                add(QuickBarItem("POSITION", "Position", Icons.Rounded.OpenWith))
                add(QuickBarItem("RELATIVE", "Rel Pos", Icons.Rounded.AlignHorizontalCenter))
                add(QuickBarItem("REL_SIZE", "Rel Size", Icons.Rounded.AspectRatio))
                add(QuickBarItem("SHADOW", "Shadow", Icons.Rounded.BlurOn, selectedLayer.shadowEnabled))
                add(QuickBarItem("REFLECTION", "Reflect", Icons.Rounded.Flip, selectedLayer.reflectionEnabled))
                add(QuickBarItem("REPEAT", "Repeat", Icons.Rounded.AutoAwesomeMotion))
                add(QuickBarItem("MASK", "Mask", Icons.Rounded.Brush, selectedLayer.eraserPaths.isNotEmpty() || selectedLayer.maskInverted))
                add(QuickBarItem("MAGNET", "Magnet", Icons.Rounded.GridOn, magnetSnapEnabled))
                add(QuickBarItem("CANVAS_BG", "Canvas BG", Icons.Rounded.Wallpaper, artboardBgType != ArtboardBackgroundType.SOLID))
            } else {
                // Vector Shapes, Paths, and Text
                val isProceduralShape = isVectorShapeOrPath && layerType != LayerType.PATH
                val hasWarpOrSkew = selectedLayer.envelopeWarpType != EnvelopeWarpType.NONE ||
                    kotlin.math.abs(selectedLayer.skewX) > 0.5f ||
                    kotlin.math.abs(selectedLayer.skewY) > 0.5f ||
                    selectedLayer.puppetPins.isNotEmpty()
                if (isText) {
                    add(QuickBarItem("STYLES", "Styles", Icons.Rounded.AutoAwesome))
                }
                if (isProceduralShape) {
                    val hasShapeCustom = selectedLayer.cornerRadius > 0.5f ||
                        selectedLayer.unlinkCorners ||
                        selectedLayer.sweepAngle < 359.5f ||
                        selectedLayer.vertexRounding > 0.01f ||
                        !selectedLayer.shapeParams.isDefault()
                    add(QuickBarItem("SHAPE_GEOMETRY", "Shape", Icons.Rounded.RoundedCorner, hasShapeCustom))
                } else if (layerType == LayerType.PATH) {
                    add(QuickBarItem("PATH_NODES", "Nodes", Icons.Rounded.Timeline, selectedLayer.pathNodes.isNotEmpty()))
                }
                add(
                    QuickBarItem(
                        "FILL_COLOR",
                        "Color",
                        Icons.Rounded.Palette,
                        selectedLayer.fillEnabled && selectedLayer.fillType == FillType.SOLID
                    )
                )
                add(
                    QuickBarItem(
                        "GRADIENT",
                        "Gradient",
                        Icons.Rounded.Gradient,
                        selectedLayer.freeformGradientEnabled ||
                            selectedLayer.fillType == FillType.LINEAR_GRADIENT ||
                            selectedLayer.fillType == FillType.RADIAL_GRADIENT ||
                            selectedLayer.fillType == FillType.SWEEP_GRADIENT
                    )
                )
                add(QuickBarItem("POSITION", "Position", Icons.Rounded.OpenWith))
                if (isText) {
                    add(QuickBarItem("FONT", "Font", Icons.Rounded.FontDownload, selectedLayer.fontName != "Inter"))
                    add(QuickBarItem("TEXT_SIZE", "Size", Icons.Rounded.TextFields))
                    val hasCharacterFx = selectedLayer.letterSpacing != 0f ||
                        selectedLayer.lineSpacing != 1.15f ||
                        selectedLayer.textCase != TextCaseMode.NORMAL ||
                        selectedLayer.textScaleX != 1f ||
                        selectedLayer.textScaleY != 1f ||
                        selectedLayer.baselineShift != 0f
                    add(QuickBarItem("CHARACTER", "Character", Icons.Rounded.SpaceBar, hasCharacterFx))
                    add(
                        QuickBarItem(
                            "WORD_STYLE",
                            "Word Style",
                            Icons.Rounded.FormatColorText,
                            selectedLayer.textSpans.isNotEmpty()
                        )
                    )
                    add(
                        QuickBarItem(
                            "TEXT_STYLE",
                            "Style",
                            Icons.Rounded.FormatSize,
                            selectedLayer.isBold || selectedLayer.isItalic || selectedLayer.isUnderline || selectedLayer.textBgEnabled
                        )
                    )
                    add(
                        QuickBarItem(
                            "PADDING",
                            "Padding",
                            Icons.AutoMirrored.Rounded.FormatIndentIncrease,
                            selectedLayer.textPaddingLeft > 0f || selectedLayer.textPaddingRight > 0f
                        )
                    )
                    add(
                        QuickBarItem(
                            "CURVE",
                            "Curve",
                            Icons.Rounded.Gesture,
                            kotlin.math.abs(selectedLayer.curveValue) > 0.5f || selectedLayer.textPathPreset != TextPathPreset.NONE
                        )
                    )
                }
                add(QuickBarItem("WARP_SKEW", "Warp & Skew", Icons.Rounded.Waves, hasWarpOrSkew))
                add(QuickBarItem("INTERTWINE", "Intertwine", Icons.Rounded.AllInclusive, selectedLayer.intertwineZones.isNotEmpty()))
                add(
                    QuickBarItem(
                        "TEXTURE",
                        "Texture",
                        Icons.Rounded.Texture,
                        selectedLayer.fillType == FillType.TEXTURE
                    )
                )
                add(
                    QuickBarItem(
                        "STROKE",
                        "Stroke/Brush",
                        Icons.Rounded.BorderColor,
                        selectedLayer.strokeWidth > 0f || selectedLayer.outerStrokeEnabled || selectedLayer.vectorBrushMode != VectorBrushMode.NONE
                    )
                )
                add(
                    QuickBarItem(
                        "BRUSH_STUDIO",
                        "Brushes",
                        Icons.Rounded.Brush,
                        selectedLayer.vectorBrushMode != VectorBrushMode.NONE
                    )
                )
                add(
                    QuickBarItem(
                        "PATTERN_MAKER",
                        "Patterns",
                        Icons.Rounded.AutoAwesomeMosaic,
                        selectedLayer.customPatternEnabled
                    )
                )
                add(QuickBarItem("RELATIVE", "Rel Pos", Icons.Rounded.AlignHorizontalCenter))
                add(QuickBarItem("REL_SIZE", "Rel Size", Icons.Rounded.AspectRatio))
                add(QuickBarItem("SHADOW", "Shadow", Icons.Rounded.BlurOn, selectedLayer.shadowEnabled))
                add(QuickBarItem("INNER_SHADOW", "Inner FX", Icons.Rounded.FilterTiltShift, selectedLayer.innerShadowEnabled || selectedLayer.innerGlowEnabled || selectedLayer.satinEnabled))
                if (selectedLayer.supportsTrue3D) {
                    add(QuickBarItem("3D", "3D", Icons.Rounded.ViewInAr, selectedLayer.is3DEnabled))
                    add(QuickBarItem("3D_SHADOW", "3D Shd", Icons.Rounded.WbShade, selectedLayer.shadow3DEnabled))
                }
                add(QuickBarItem("EMBOSS", "Emboss", Icons.Rounded.LightMode, selectedLayer.embossEnabled))
                add(QuickBarItem("REFLECTION", "Reflect", Icons.Rounded.Flip, selectedLayer.reflectionEnabled))
                add(QuickBarItem("CLIP_MATTE", "Clip", Icons.Rounded.SubdirectoryArrowRight, hasClipMatte))
                add(QuickBarItem("OVERLAY_FX", "Overlay", Icons.Rounded.Layers, hasOverlayFx))
                if (isVectorShapeOrPath) {
                    add(QuickBarItem("LIVE_BOOLEAN", "Pathfinder", Icons.Rounded.JoinInner, selectedCount >= 2))
                    add(QuickBarItem("VECTOR_BLEND", "Blend", Icons.Rounded.AutoAwesome, false))
                }
                add(QuickBarItem("REPEAT", "Repeat", Icons.Rounded.AutoAwesomeMotion))
                add(QuickBarItem("CREATIVE_FX", "Blur / FX", Icons.Rounded.AutoFixNormal, hasCreativeFx))
                add(QuickBarItem("MASK", "Mask", Icons.Rounded.Brush, selectedLayer.eraserPaths.isNotEmpty() || selectedLayer.maskInverted))
                if (isVectorShapeOrPath) {
                    add(QuickBarItem("BEZIER_MASK", "Poly Mask", Icons.Rounded.CropFree, selectedLayer.bezierMaskEnabled || bezierMaskEditMode))
                }
                add(QuickBarItem("PERSPECTIVE", "Persp.", Icons.Rounded.Transform, perspectiveEditMode))
                add(QuickBarItem("MAGNET", "Magnet", Icons.Rounded.GridOn, magnetSnapEnabled))
                add(QuickBarItem("CANVAS_BG", "Canvas BG", Icons.Rounded.Wallpaper, artboardBgType != ArtboardBackgroundType.SOLID))
            }
        }
    }

    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var localShowAllActions by remember { mutableStateOf(isMoreExpanded ?: false) }
    val showAllActions = isMoreExpanded ?: localShowAllActions
    val primaryChunkLimit = 6
    val hiddenCount = (items.size - primaryChunkLimit).coerceAtLeast(0)
    val isOverflowTrayActive = activeTray != null && items.indexOfFirst { it.id == activeTray } >= primaryChunkLimit
    val isExpanded = showAllActions || isOverflowTrayActive || hiddenCount == 0
    val visibleItems = if (isExpanded) items else items.take(primaryChunkLimit)

    LaunchedEffect(selectedLayer?.id, selectedLayer?.type, activeTray) {
        if (activeTray != null && items.none { it.id == activeTray }) {
            onSelectTray(null)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
        tonalElevation = 0.dp,
        modifier = modifier
            .widthIn(max = 640.dp)
            .testTag("pixellab_quick_bar")
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            visibleItems.forEach { item ->
                val isSelected = when (item.id) {
                    "PERSPECTIVE" -> perspectiveEditMode
                    else -> activeTray == item.id
                }
                val containerColor = if (isSelected) colorScheme.primary else colorScheme.surfaceContainer
                val contentColor = if (isSelected) colorScheme.onPrimary else colorScheme.onSurface

                Surface(
                    onClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        when (item.id) {
                            "PERSPECTIVE" -> onTogglePerspective()
                            "REPEAT" -> onOpenRepeatDialog()
                            "BRUSH_STUDIO" -> onOpenBrushStudio()
                            "PATTERN_MAKER" -> onOpenPatternMaker()
                            "ACTION_FIT" -> onIntent(EditorIntent.RequestFitArtboard)
                            "ACTION_GRID" -> onIntent(EditorIntent.ToggleGrid)
                            "ACTION_RULERS" -> onIntent(EditorIntent.ToggleRulers)
                            else -> onSelectTray(item.id)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = containerColor,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pixellab_chip_${item.id.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = contentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            if (item.isActiveEffect) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(if (isSelected) colorScheme.onPrimary else colorScheme.tertiary)
                                )
                            }
                        }
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected || item.isActiveEffect) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor
                        )
                    }
                }
            }

            if (hiddenCount > 0) {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        val next = !showAllActions
                        localShowAllActions = next
                        onToggleMoreExpanded?.invoke(next)
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (showAllActions) colorScheme.secondaryContainer else colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pixellab_chip_more_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Rounded.UnfoldLess else Icons.Rounded.MoreHoriz,
                            contentDescription = if (isExpanded) "Show Fewer Quick Actions" else "Show More Quick Actions",
                            tint = if (showAllActions) colorScheme.onSecondaryContainer else colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isExpanded) "Less" else "More +$hiddenCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (showAllActions) colorScheme.onSecondaryContainer else colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Precision 4-Way Position D-Pad with step-pixel slider and live (X, Y) readout.
 * Shared between PixelLab Quick Tray and Inspector Layout tab.
 */
@Composable
fun PositionDPadPanel(
    layer: DesignLayer,
    nudgeStepPx: Float,
    onNudge: (Float, Float) -> Unit,
    onStepChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("position_dpad_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "X: ${layer.x.roundToInt()}px  ·  Y: ${layer.y.roundToInt()}px",
                style = MaterialTheme.typography.labelMedium,
                fontFamily = MonoFontFamily,
                color = colorScheme.primary
            )
            Text(
                text = "Step ${nudgeStepPx.roundToInt()}px",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFontFamily,
                color = colorScheme.onSurfaceVariant
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Compact tactile 4-way D-Pad
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilledTonalIconButton(
                    onClick = { onNudge(0f, -nudgeStepPx) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("dpad_up")
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move Up")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilledTonalIconButton(
                        onClick = { onNudge(-nudgeStepPx, 0f) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("dpad_left")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Move Left")
                    }
                    FilledTonalIconButton(
                        onClick = { onNudge(0f, nudgeStepPx) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("dpad_down")
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move Down")
                    }
                    FilledTonalIconButton(
                        onClick = { onNudge(nudgeStepPx, 0f) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("dpad_right")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Move Right")
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Move Step (${nudgeStepPx.roundToInt()} px)",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant
                )
                StudioSlider(
                    value = nudgeStepPx,
                    onValueChange = onStepChange,
                    valueRange = 1f..40f,
                    modifier = Modifier.testTag("dpad_step_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1f, 5f, 15f).forEach { preset ->
                        FilterChip(
                            selected = nudgeStepPx.roundToInt() == preset.toInt(),
                            onClick = { onStepChange(preset) },
                            label = {
                                Text(
                                    text = "${preset.toInt()}px",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating PixelLab-style quick property tray docked directly above PixelLabQuickBar.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PixelLabQuickTray(
    activeTray: String?,
    selectedLayer: DesignLayer?,
    nudgeStepPx: Float,
    artboardColor: Int,
    artboardBgType: ArtboardBackgroundType,
    artboardColorEnd: Int,
    artboardGradientAngle: Float,
    artboardImageUri: String?,
    onUpdateLayer: (DesignLayer) -> Unit,
    onColorPickerRequest: (String) -> Unit,
    onPickPhotoTexture: () -> Unit,
    onPickArtboardPhoto: () -> Unit,
    onIntent: (EditorIntent) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    activeGradientStopIndex: Int = 0,
    artboardWidth: Float = 800f,
    artboardHeight: Float = 1000f,
    bezierMaskEditMode: Boolean = false,
    magnetSnapEnabled: Boolean = false,
    gridColumns: Int = 4,
    gridRows: Int = 4,
    textStylePresets: List<TextStylePreset> = TextStylePreset.builtInPixelLabStyles(),
    gradientHandleEditMode: Boolean = false,
    cropEditMode: Boolean = false,
    customFontRevision: Int = 0,
    onImportCustomFont: () -> Unit = {},
    selectedCount: Int = 1,
    bgCutoutBrushMode: CutoutBrushMode = CutoutBrushMode.NONE,
    bgCutoutBrushSize: Float = 28f,
    bgCutoutKeepStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    bgCutoutRemoveStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    intertwineInputMode: IntertwineInputMode = IntertwineInputMode.OFF,
    intertwineZoneRadius: Float = 56f,
    puppetWarpEditMode: Boolean = false,
    selectedPuppetPinId: String? = null,
    freeformGradientEditMode: Boolean = false,
    selectedFreeformPinIndex: Int = 0,
    allLayers: List<DesignLayer> = emptyList(),
    gizmo3DActive: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val visible = activeTray != null && (activeTray == "CANVAS_BG" || activeTray == "MAGNET" || selectedLayer != null)

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .heightIn(max = 260.dp)
                .testTag("pixellab_quick_tray")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header row
                val title = when (activeTray) {
                    "STYLES" -> "Quick Styles & My Styles"
                    "SHAPE_GEOMETRY" -> "Photoshop & Illustrator Shape Geometry"
                    "PATH_NODES" -> "Bezier Path Anchor Points & Handles"
                    "WARP_SKEW" -> "Envelope Warp, Puppet Rig & 4-Corner Perspective"
                    "INTERTWINE" -> "Live Intertwine & Overlap Weaving"
                    "IMAGE_TRACE" -> "In-Canvas Multi-Color Image Trace (SVG)"
                    "LIVE_BOOLEAN" -> "Live Non-Destructive Boolean Pathfinder"
                    "FONT" -> "Illustrator Typeface Library"
                    "TEXT_SIZE" -> "Font Size & Bounding Box"
                    "CHARACTER" -> "Character Tracking, Leading & Scale"
                    "WORD_STYLE" -> "Per-Word Rich Text Styling"
                    "CROP" -> "Interactive Image Crop"
                    "BG_REMOVE" -> "Offline Background Removal & Cutout Brushes"
                    "CLIP_MATTE" -> "Clipping Mask & Alpha / Luma Track Mattes"
                    "OVERLAY_FX" -> "Color, Gradient & Pattern Layer Overlays"
                    "VECTOR_BLEND" -> "Illustrator Vector Shape & Color Blend"
                    "POSITION" -> "Precision Position & Aspect Ratio"
                    "RELATIVE" -> "Relative Position"
                    "REL_SIZE" -> "Relative Size & Aspect Ratio"
                    "TEXT_STYLE" -> "Text Style & Background"
                    "PADDING" -> "Text Left / Right Padding"
                    "CURVE" -> "Curved Arc & Type on Path"
                    "FILL_COLOR" -> "Solid Fill Color"
                    "GRADIENT" -> "Multi-Stop & Freeform Diffusion Gradient"
                    "TEXTURE" -> "Photo & Pattern Texture"
                    "STROKE" -> "Pro Stroke, Double Outline & Vector Brushes"
                    "SHADOW" -> "Drop Shadow & Glow"
                    "INNER_SHADOW" -> "Inner Shadow, Inner Glow & Satin Sheen"
                    "3D" -> "True 3D Studio Engine (360° XYZ, Inflate & Revolve)"
                    "3D_SHADOW" -> "3D Cast Ground Shadow"
                    "EMBOSS" -> "Emboss Lighting"
                    "REFLECTION" -> "Floor Reflection"
                    "ADJUST" -> "Exposure, Levels & Vignette"
                    "CREATIVE_FX" -> "Blur, Overlay & Creative Filters"
                    "COLOR_FILTER" -> "Color Filters"
                    "MASK" -> "Non-Destructive Layer Mask"
                    "BEZIER_MASK" -> "Bezier In/Out Mask"
                    "ERASE_COLOR" -> "Erase Color (Chroma Key)"
                    "MAGNET" -> "Snap Magnet Grid"
                    "CANVAS_BG" -> "Canvas Background"
                    else -> "Quick Adjust"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = colorScheme.primary
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("pixellab_tray_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Quick Tray",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                when (activeTray) {
                    "STYLES" -> selectedLayer?.let {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            textStylePresets.forEach { preset ->
                                Surface(
                                    onClick = { onIntent(EditorIntent.ApplyTextStylePreset(preset)) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .testTag("quick_style_${preset.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(Color(preset.fillColor))
                                                .border(1.5.dp, Color(preset.strokeColor), CircleShape)
                                        )
                                        Text(preset.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            FilledTonalButton(
                                onClick = { onIntent(EditorIntent.SaveCurrentAsTextStyle("Style ${textStylePresets.size + 1}")) },
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .testTag("quick_save_my_style")
                            ) {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save Current", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    "WORD_STYLE" -> selectedLayer?.let { layer ->
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val trayFonts = androidx.compose.runtime.remember(layer.id) {
                            val base = listOf("Inter", "Lora", "JetBrains Mono", "SansSerif", "Serif", "Monospace")
                            val fontsDir = java.io.File(context.filesDir, "fonts")
                            val custom = if (fontsDir.exists() && fontsDir.isDirectory) {
                                fontsDir.listFiles()
                                    ?.filter { it.name.lowercase().endsWith(".ttf") }
                                    ?.map { it.name.substringBeforeLast(".") }
                                    ?: emptyList()
                            } else emptyList()
                            base + custom
                        }
                        RichTextSpanEditor(
                            layer = layer,
                            availableFonts = trayFonts,
                            onUpdate = onUpdateLayer
                        )
                    }

                    "CROP" -> selectedLayer?.let { layer ->
                        FilledTonalButton(
                            onClick = { onIntent(EditorIntent.SetCropEditMode(!cropEditMode)) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (cropEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                                contentColor = if (cropEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .testTag("quick_crop_handles_button")
                        ) {
                            Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (cropEditMode) "Done Cropping on Canvas" else "Drag Crop Handles on Canvas")
                        }
                        fun applyQuickAspectCrop(targetRatio: Float, makeCircle: Boolean = false) {
                            val w = layer.width.coerceAtLeast(1f)
                            val h = layer.height.coerceAtLeast(1f)
                            val currentRatio = w / h
                            val (cL, cT, cR, cB) = if (currentRatio >= targetRatio) {
                                val frac = (targetRatio / currentRatio).coerceIn(0.1f, 1f)
                                val pad = (1f - frac) / 2f
                                listOf(pad, 0f, 1f - pad, 1f)
                            } else {
                                val frac = (currentRatio / targetRatio).coerceIn(0.1f, 1f)
                                val pad = (1f - frac) / 2f
                                listOf(0f, pad, 1f, 1f - pad)
                            }
                            val cropDim = minOf((cR - cL) * w, (cB - cT) * h)
                            onUpdateLayer(
                                layer.copy(
                                    cropLeft = cL,
                                    cropTop = cT,
                                    cropRight = cR,
                                    cropBottom = cB,
                                    cornerRadius = if (makeCircle) cropDim * 0.5f else 0f
                                )
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onUpdateLayer(layer.copy(cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f, cornerRadius = 0f)) },
                                contentPadding = PaddingValues(horizontal = 2.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Free", style = MaterialTheme.typography.labelSmall) }
                            OutlinedButton(
                                onClick = { applyQuickAspectCrop(1f) },
                                contentPadding = PaddingValues(horizontal = 2.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("1:1", style = MaterialTheme.typography.labelSmall) }
                            OutlinedButton(
                                onClick = { applyQuickAspectCrop(4f / 3f) },
                                contentPadding = PaddingValues(horizontal = 2.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("4:3", style = MaterialTheme.typography.labelSmall) }
                            OutlinedButton(
                                onClick = { applyQuickAspectCrop(16f / 9f) },
                                contentPadding = PaddingValues(horizontal = 2.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("16:9", style = MaterialTheme.typography.labelSmall) }
                            OutlinedButton(
                                onClick = { applyQuickAspectCrop(1f, makeCircle = true) },
                                contentPadding = PaddingValues(horizontal = 2.dp),
                                modifier = Modifier.weight(1.1f).testTag("quick_crop_circle_btn")
                            ) { Text("Circle", style = MaterialTheme.typography.labelSmall) }
                        }
                    }

                    "POSITION" -> selectedLayer?.let { layer ->
                        PositionDPadPanel(
                            layer = layer,
                            nudgeStepPx = nudgeStepPx,
                            onNudge = { dx, dy -> onIntent(EditorIntent.NudgeSelected(dx, dy)) },
                            onStepChange = { onIntent(EditorIntent.SetNudgeStep(it)) }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            InspectorPropertyLabel(
                                if (layer.aspectLocked) "Aspect Ratio: Locked (Proportional)" else "Aspect Ratio: Unlocked (Free Stretch)"
                            )
                            FilterChip(
                                selected = layer.aspectLocked,
                                onClick = { onIntent(EditorIntent.ToggleAspectLockSelected) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (layer.aspectLocked) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(if (layer.aspectLocked) "Locked" else "Unlocked", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("quick_position_aspect_lock_toggle")
                            )
                        }
                    }

                    "RELATIVE" -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            listOf(
                                Triple(Icons.AutoMirrored.Rounded.AlignHorizontalLeft, "Left", LayerAlignment.LEFT),
                                Triple(Icons.Rounded.AlignHorizontalCenter, "Center H", LayerAlignment.CENTER_H),
                                Triple(Icons.AutoMirrored.Rounded.AlignHorizontalRight, "Right", LayerAlignment.RIGHT),
                                Triple(Icons.Rounded.AlignVerticalTop, "Top", LayerAlignment.TOP),
                                Triple(Icons.Rounded.AlignVerticalCenter, "Middle V", LayerAlignment.MIDDLE_V),
                                Triple(Icons.Rounded.AlignVerticalBottom, "Bottom", LayerAlignment.BOTTOM)
                            ).forEach { (icon, desc, align) ->
                                FilledTonalIconButton(
                                    onClick = { onIntent(EditorIntent.ApplyRelativePosition(align)) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("quick_rel_pos_${align.name.lowercase()}")
                                ) {
                                    Icon(icon, contentDescription = desc, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }

                    "REL_SIZE" -> selectedLayer?.let { layer ->
                        val relW = ((layer.width / artboardWidth.coerceAtLeast(1f)) * 100f).coerceIn(5f, 100f)
                        val relH = ((layer.height / artboardHeight.coerceAtLeast(1f)) * 100f).coerceIn(5f, 100f)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            InspectorPropertyLabel(
                                if (layer.aspectLocked) "Aspect Ratio Locked" else "Aspect Ratio Unlocked"
                            )
                            FilterChip(
                                selected = layer.aspectLocked,
                                onClick = { onIntent(EditorIntent.ToggleAspectLockSelected) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (layer.aspectLocked) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(if (layer.aspectLocked) "Locked" else "Free", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("quick_aspect_lock_toggle")
                            )
                        }
                        InspectorPropertyLabel("Width (${relW.roundToInt()}%)")
                        InspectorSlider(relW, 5f, 100f, { onIntent(EditorIntent.ApplyRelativeSize(widthPercent = it)) })
                        InspectorPropertyLabel("Height (${relH.roundToInt()}%)")
                        InspectorSlider(relH, 5f, 100f, { onIntent(EditorIntent.ApplyRelativeSize(heightPercent = it)) })
                    }

                    "PADDING" -> selectedLayer?.let { layer ->
                        InspectorPropertyLabel("Left Padding (${layer.textPaddingLeft.roundToInt()}px)")
                        InspectorSlider(layer.textPaddingLeft, 0f, 80f, { onUpdateLayer(layer.copy(textPaddingLeft = it)) })
                        InspectorPropertyLabel("Right Padding (${layer.textPaddingRight.roundToInt()}px)")
                        InspectorSlider(layer.textPaddingRight, 0f, 80f, { onUpdateLayer(layer.copy(textPaddingRight = it)) })
                    }

                    "CURVE" -> selectedLayer?.let { layer ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            InspectorPropertyLabel("Arc Bending (${layer.curveValue.roundToInt()}%)")
                            TextButton(
                                onClick = { onUpdateLayer(layer.copy(curveValue = 0f, textPathPreset = TextPathPreset.NONE)) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) { Text("Reset", style = MaterialTheme.typography.labelSmall) }
                        }
                        InspectorSlider(layer.curveValue, -100f, 100f, { onUpdateLayer(layer.copy(curveValue = it)) })
                        InspectorPropertyLabel("Illustrator Type-on-Path Preset")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TextPathPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = layer.textPathPreset == preset,
                                    onClick = { onUpdateLayer(layer.copy(textPathPreset = preset, textPathLayerId = null)) },
                                    label = { Text(preset.name.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("quick_text_path_${preset.name.lowercase()}")
                                )
                            }
                        }
                        if (layer.textPathPreset != TextPathPreset.NONE) {
                            InspectorPropertyLabel("Path Offset (${(layer.textPathOffset * 100).roundToInt()}%)")
                            InspectorSlider(layer.textPathOffset, 0f, 1f, { onUpdateLayer(layer.copy(textPathOffset = it)) })
                        }
                    }

                    "SHAPE_GEOMETRY" -> selectedLayer?.let { layer ->
                        QuickShapeGeometryTray(layer = layer, onUpdateLayer = onUpdateLayer, onIntent = onIntent)
                    }

                    "PATH_NODES" -> selectedLayer?.let { layer ->
                        QuickPathNodesTray(layer = layer, onUpdateLayer = onUpdateLayer, onIntent = onIntent)
                    }

                    "WARP_SKEW" -> selectedLayer?.let { layer ->
                        QuickWarpSkewTray(
                            layer = layer,
                            puppetWarpEditMode = puppetWarpEditMode,
                            selectedPuppetPinId = selectedPuppetPinId,
                            onUpdateLayer = onUpdateLayer,
                            onColorPickerRequest = onColorPickerRequest,
                            onIntent = onIntent
                        )
                    }

                    "LIVE_BOOLEAN" -> selectedLayer?.let { layer ->
                        QuickLiveBooleanTray(
                            layer = layer,
                            selectedCount = selectedCount,
                            onIntent = onIntent
                        )
                    }

                    "INTERTWINE" -> selectedLayer?.let { layer ->
                        QuickIntertwineWeaveTray(
                            layer = layer,
                            intertwineInputMode = intertwineInputMode,
                            intertwineZoneRadius = intertwineZoneRadius,
                            onUpdateLayer = onUpdateLayer,
                            onIntent = onIntent
                        )
                    }

                    "IMAGE_TRACE" -> selectedLayer?.let { layer ->
                        QuickImageTraceTray(
                            layer = layer,
                            onIntent = onIntent
                        )
                    }

                    "FONT" -> selectedLayer?.let { layer ->
                        QuickFontTray(
                            layer = layer,
                            customFontRevision = customFontRevision,
                            onImportCustomFont = onImportCustomFont,
                            onUpdateLayer = onUpdateLayer,
                            onIntent = onIntent
                        )
                    }

                    "TEXT_SIZE" -> selectedLayer?.let { layer ->
                        QuickTextSizeTray(layer = layer, onUpdateLayer = onUpdateLayer)
                    }

                    "CHARACTER" -> selectedLayer?.let { layer ->
                        QuickCharacterTray(layer = layer, onUpdateLayer = onUpdateLayer)
                    }

                    "TEXT_STYLE" -> selectedLayer?.let { layer ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = layer.isBold,
                                onClick = { onUpdateLayer(layer.copy(isBold = !layer.isBold)) },
                                label = { Text("B", fontWeight = FontWeight.Bold) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = layer.isItalic,
                                onClick = { onUpdateLayer(layer.copy(isItalic = !layer.isItalic)) },
                                label = { Text("I") },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = layer.isUnderline,
                                onClick = { onUpdateLayer(layer.copy(isUnderline = !layer.isUnderline)) },
                                label = { Text("U") },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = layer.isStrikethrough,
                                onClick = { onUpdateLayer(layer.copy(isStrikethrough = !layer.isStrikethrough)) },
                                label = { Text("S") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        InspectorPropertyLabel("Line Spacing (${String.format("%.2f", layer.lineSpacing)}x)")
                        InspectorSlider(
                            value = layer.lineSpacing,
                            min = 0.6f,
                            max = 2.5f,
                            onValueChange = { onUpdateLayer(layer.copy(lineSpacing = it)) }
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Text Background Box", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.textBgEnabled,
                                onCheckedChange = { onUpdateLayer(layer.copy(textBgEnabled = it)) }
                            )
                        }
                        if (layer.textBgEnabled) {
                            InspectorColorRow(
                                label = "Box Color",
                                colorInt = layer.textBgColor,
                                onClick = { onColorPickerRequest("TEXT_BG") },
                                testTag = "quick_text_bg_color"
                            )
                            InspectorPropertyLabel("Corner Radius (${layer.textBgCornerRadius.roundToInt()}px)")
                            InspectorSlider(
                                value = layer.textBgCornerRadius,
                                min = 0f,
                                max = 60f,
                                onValueChange = { onUpdateLayer(layer.copy(textBgCornerRadius = it)) }
                            )
                        }
                    }

                    "FILL_COLOR" -> selectedLayer?.let { layer ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Enable Solid Fill", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.fillEnabled,
                                onCheckedChange = { enabled ->
                                    onUpdateLayer(
                                        layer.copy(
                                            fillEnabled = enabled,
                                            fillType = if (enabled) FillType.SOLID else layer.fillType
                                        )
                                    )
                                },
                                modifier = Modifier.testTag("quick_solid_fill_switch")
                            )
                        }
                        val quickSwatches = listOf(
                            0xFF263CD9.toInt(),
                            0xFFE53935.toInt(),
                            0xFFFB8C00.toInt(),
                            0xFFFDD835.toInt(),
                            0xFF43A047.toInt(),
                            0xFF00ACC1.toInt(),
                            0xFF8E24AA.toInt(),
                            0xFFEC407A.toInt(),
                            0xFF181926.toInt(),
                            0xFFFFFFFF.toInt()
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            quickSwatches.forEachIndexed { idx, argb ->
                                val isChosen = layer.fillEnabled && layer.fillType == FillType.SOLID && layer.fillColor == argb
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            onUpdateLayer(
                                                layer.copy(
                                                    fillEnabled = true,
                                                    fillType = FillType.SOLID,
                                                    fillColor = argb
                                                )
                                            )
                                        }
                                        .testTag("quick_solid_swatch_$idx"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (isChosen) 3.dp else 1.dp,
                                                color = if (isChosen) colorScheme.primary else colorScheme.outline,
                                                shape = CircleShape
                                            )
                                    )
                                }
                            }
                        }
                        FilledTonalButton(
                            onClick = { onColorPickerRequest("FILL_SOLID") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("quick_solid_custom_color_btn")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color(layer.fillColor))
                                    .border(1.dp, colorScheme.outline, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Custom Color & Palette Studio")
                        }
                    }

                    "TEXTURE" -> selectedLayer?.let { layer ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onPickPhotoTexture,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("quick_pick_photo_texture")
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pick Photo")
                            }
                            if (layer.fillType == FillType.TEXTURE) {
                                OutlinedButton(
                                    onClick = { onUpdateLayer(layer.copy(fillType = FillType.SOLID, textureImageUri = null)) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("stripes", "grid", "dots", "chevron", "carbon_fiber").forEach { pattern ->
                                FilterChip(
                                    selected = layer.fillType == FillType.TEXTURE && layer.textureType == pattern,
                                    onClick = {
                                        onUpdateLayer(layer.copy(fillEnabled = true, fillType = FillType.TEXTURE, textureType = pattern))
                                    },
                                    label = { Text(pattern.replace("_", " ").replaceFirstChar { it.uppercase() }) }
                                )
                            }
                        }
                        if (layer.fillType == FillType.TEXTURE) {
                            InspectorPropertyLabel("Texture Scale (${String.format("%.1f", layer.textureScale)}x)")
                            InspectorSlider(
                                value = layer.textureScale,
                                min = 0.2f,
                                max = 4.0f,
                                onValueChange = { onUpdateLayer(layer.copy(textureScale = it)) }
                            )
                        }
                    }

                    "GRADIENT" -> selectedLayer?.let { layer ->
                        MultiStopGradientEditor(
                            layer = layer,
                            activeStopIndex = activeGradientStopIndex,
                            onSelectStopIndex = { onIntent(EditorIntent.SetActiveGradientStopIndex(it)) },
                            onUpdateLayer = { updated ->
                                val nextType = if (updated.fillType == FillType.SOLID || updated.fillType == FillType.TEXTURE) FillType.LINEAR_GRADIENT else updated.fillType
                                onUpdateLayer(updated.copy(fillEnabled = true, fillType = nextType))
                            },
                            onPickStopColor = { stopIdx ->
                                onIntent(EditorIntent.SetActiveGradientStopIndex(stopIdx))
                                onColorPickerRequest("GRADIENT_STOP")
                            }
                        )
                        FilledTonalButton(
                            onClick = { onIntent(EditorIntent.SetGradientHandleEditMode(!gradientHandleEditMode)) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (gradientHandleEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                                contentColor = if (gradientHandleEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .testTag("quick_gradient_handles_button")
                        ) {
                            Icon(Icons.Rounded.Gradient, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (gradientHandleEditMode) "Done Gradient Handles" else "Drag Gradient on Canvas",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Freeform Multi-Point Color Diffusion", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.freeformGradientEnabled,
                                onCheckedChange = { en ->
                                    val seededPins = if (layer.freeformPins.isEmpty()) FreeformGradientPin.defaultQuadPins() else layer.freeformPins
                                    onUpdateLayer(
                                        layer.copy(fillEnabled = true).updateProStyle {
                                            copy(freeformGradientEnabled = en, freeformPins = seededPins)
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("quick_freeform_gradient_switch")
                            )
                        }
                        if (layer.freeformGradientEnabled) {
                            val pins = if (layer.freeformPins.isEmpty()) FreeformGradientPin.defaultQuadPins() else layer.freeformPins
                            val activePinIdx = selectedFreeformPinIndex.coerceIn(0, pins.lastIndex)
                            val activePin = pins[activePinIdx]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { onIntent(EditorIntent.SetFreeformGradientEditMode(!freeformGradientEditMode)) },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = if (freeformGradientEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                                        contentColor = if (freeformGradientEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
                                    ),
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .heightIn(min = 40.dp)
                                        .testTag("quick_freeform_edit_pins_btn")
                                ) {
                                    Text(
                                        if (freeformGradientEditMode) "Done Pins" else "Drag Pins (${pins.size})",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        onIntent(
                                            EditorIntent.AddFreeformGradientPin(
                                                layerId = layer.id,
                                                u = 0.5f,
                                                v = 0.5f,
                                                colorArgb = 0xFF00E5FF.toInt()
                                            )
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(0.9f)
                                        .heightIn(min = 40.dp)
                                        .testTag("quick_freeform_add_pin_btn")
                                ) {
                                    Text("+ Pin", style = MaterialTheme.typography.labelSmall)
                                }
                                if (pins.size > 2) {
                                    OutlinedButton(
                                        onClick = { onIntent(EditorIntent.DeleteSelectedFreeformGradientPin) },
                                        modifier = Modifier
                                            .weight(0.8f)
                                            .heightIn(min = 40.dp)
                                            .testTag("quick_freeform_delete_pin_btn")
                                    ) {
                                        Text("Del", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                pins.forEachIndexed { idx, pin ->
                                    val isChosen = idx == activePinIdx
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color(pin.colorArgb))
                                            .border(
                                                width = if (isChosen) 3.dp else 1.dp,
                                                color = if (isChosen) colorScheme.primary else colorScheme.outline,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                onIntent(EditorIntent.SelectFreeformGradientPin(idx))
                                            }
                                            .testTag("quick_freeform_pin_chip_$idx")
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onColorPickerRequest("FREEFORM_PIN") },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("quick_freeform_pick_color_btn")
                                ) {
                                    Text("Recolor Pin #${activePinIdx + 1}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            InspectorPropertyLabel("Pin #${activePinIdx + 1} Spread (${(activePin.spread * 100).roundToInt()}%)")
                            InspectorSlider(
                                value = activePin.spread,
                                min = 0.35f,
                                max = 2.5f,
                                onValueChange = { sp ->
                                    val updatedPins = pins.toMutableList()
                                    updatedPins[activePinIdx] = activePin.copy(spread = sp)
                                    onUpdateLayer(layer.updateProStyle { copy(freeformPins = updatedPins) })
                                }
                            )
                        }
                    }

                    "STROKE" -> selectedLayer?.let { layer ->
                        val enabled = layer.strokeWidth > 0f
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Enable Stroke", modifier = Modifier.weight(1f))
                            Switch(
                                checked = enabled,
                                onCheckedChange = {
                                    onUpdateLayer(
                                        layer.copy(
                                            strokeWidth = if (it) (if (layer.strokeWidth > 0f) layer.strokeWidth else 4f) else 0f,
                                            strokeColor = if (it && layer.strokeColor == 0) 0xFF181926.toInt() else layer.strokeColor
                                        )
                                    )
                                }
                            )
                        }
                        if (enabled) {
                            InspectorColorRow("Stroke Color", layer.strokeColor, { onColorPickerRequest("STROKE") }, "quick_stroke_color")
                            InspectorPropertyLabel("Width (${layer.strokeWidth.roundToInt()}px)")
                            InspectorSlider(layer.strokeWidth, 1f, 40f, { onUpdateLayer(layer.copy(strokeWidth = it)) })
                            InspectorPropertyLabel("Dash Length (${layer.strokeDashLength.roundToInt()}px)")
                            InspectorSlider(layer.strokeDashLength, 0f, 40f, { onUpdateLayer(layer.copy(strokeDashLength = it)) })
                            if (layer.strokeDashLength > 0.5f) {
                                InspectorPropertyLabel("Dash Gap (${layer.strokeDashGap.roundToInt()}px)")
                                InspectorSlider(layer.strokeDashGap, 2f, 40f, { onUpdateLayer(layer.copy(strokeDashGap = it)) })
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Double Outer Outline", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.outerStrokeEnabled,
                                onCheckedChange = { onUpdateLayer(layer.copy(outerStrokeEnabled = it)) },
                                modifier = Modifier.testTag("quick_outer_stroke_switch")
                            )
                        }
                        if (layer.outerStrokeEnabled) {
                            InspectorColorRow("Outer Color", layer.outerStrokeColor, { onColorPickerRequest("OUTER_STROKE") }, "quick_outer_stroke_color")
                            InspectorPropertyLabel("Outer Width (${layer.outerStrokeWidth.roundToInt()}px)")
                            InspectorSlider(layer.outerStrokeWidth, 2f, 40f, { onUpdateLayer(layer.copy(outerStrokeWidth = it)) })
                            InspectorPropertyLabel("Double Stroke Gap (${layer.outerStrokeGap.roundToInt()}px)")
                            InspectorSlider(
                                value = layer.outerStrokeGap,
                                min = 0f,
                                max = 24f,
                                onValueChange = { gap -> onUpdateLayer(layer.updateProStyle { copy(outerStrokeGap = gap) }) }
                            )
                            InspectorPropertyLabel("Outer Opacity (${(layer.outerStrokeOpacity * 100).roundToInt()}%)")
                            InspectorSlider(
                                value = layer.outerStrokeOpacity,
                                min = 0.05f,
                                max = 1f,
                                onValueChange = { op -> onUpdateLayer(layer.updateProStyle { copy(outerStrokeOpacity = op) }) }
                            )
                        }

                        if (layer.type != LayerType.IMAGE && layer.type != LayerType.GROUP && layer.type != LayerType.ADJUSTMENT) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            InspectorPropertyLabel("Illustrator Vector Brush Along Path")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                VectorBrushMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = layer.vectorBrushMode == mode,
                                        onClick = {
                                            val nextStrokeW = if (mode != VectorBrushMode.NONE && layer.strokeWidth <= 0f) 10f else layer.strokeWidth
                                            onUpdateLayer(
                                                layer.copy(strokeWidth = nextStrokeW).updateProStyle {
                                                    copy(vectorBrushMode = mode)
                                                }
                                            )
                                        },
                                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("quick_vector_brush_mode_${mode.name.lowercase()}")
                                    )
                                }
                            }
                            if (layer.vectorBrushMode != VectorBrushMode.NONE) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    VectorBrushMotif.entries.forEach { motif ->
                                        FilterChip(
                                            selected = layer.vectorBrushMotif == motif,
                                            onClick = {
                                                val customId = if (motif == VectorBrushMotif.CUSTOM_LAYER && layer.vectorBrushSourceLayerId == null) {
                                                    allLayers.firstOrNull { it.id != layer.id && it.visible && !it.isGroup }?.id
                                                } else layer.vectorBrushSourceLayerId
                                                onUpdateLayer(
                                                    layer.updateProStyle {
                                                        copy(
                                                            vectorBrushMotif = motif,
                                                            vectorBrushSourceLayerId = customId
                                                        )
                                                    }
                                                )
                                            },
                                            label = { Text(motif.label, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag("quick_vector_brush_motif_${motif.name.lowercase()}")
                                        )
                                    }
                                }
                                if (layer.vectorBrushMotif == VectorBrushMotif.CUSTOM_LAYER) {
                                    val candidateLayers = allLayers.filter { it.id != layer.id && it.visible && !it.isGroup && it.type != LayerType.IMAGE && it.type != LayerType.ADJUSTMENT }
                                    if (candidateLayers.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            candidateLayers.forEach { src ->
                                                FilterChip(
                                                    selected = layer.vectorBrushSourceLayerId == src.id,
                                                    onClick = {
                                                        onUpdateLayer(layer.updateProStyle { copy(vectorBrushSourceLayerId = src.id) })
                                                    },
                                                    label = { Text("Source: ${src.name}", style = MaterialTheme.typography.labelSmall) }
                                                )
                                            }
                                        }
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        InspectorPropertyLabel("Spacing (${layer.vectorBrushSpacing.roundToInt()}px)")
                                        InspectorSlider(
                                            value = layer.vectorBrushSpacing,
                                            min = 8f,
                                            max = 80f,
                                            onValueChange = { sp -> onUpdateLayer(layer.updateProStyle { copy(vectorBrushSpacing = sp) }) }
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        InspectorPropertyLabel("Scatter (${layer.vectorBrushScatterJitter.roundToInt()}px)")
                                        InspectorSlider(
                                            value = layer.vectorBrushScatterJitter,
                                            min = 0f,
                                            max = 40f,
                                            onValueChange = { sc -> onUpdateLayer(layer.updateProStyle { copy(vectorBrushScatterJitter = sc) }) }
                                        )
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        InspectorPropertyLabel("Scale Jitter (${(layer.vectorBrushScaleJitter * 100).roundToInt()}%)")
                                        InspectorSlider(
                                            value = layer.vectorBrushScaleJitter,
                                            min = 0f,
                                            max = 0.75f,
                                            onValueChange = { sj -> onUpdateLayer(layer.updateProStyle { copy(vectorBrushScaleJitter = sj) }) }
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        InspectorPropertyLabel("Angle Jitter (${layer.vectorBrushAngleJitter.roundToInt()}°)")
                                        InspectorSlider(
                                            value = layer.vectorBrushAngleJitter,
                                            min = 0f,
                                            max = 180f,
                                            onValueChange = { aj -> onUpdateLayer(layer.updateProStyle { copy(vectorBrushAngleJitter = aj) }) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    "SHADOW" -> selectedLayer?.let { layer ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Enable Drop Shadow", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.shadowEnabled,
                                onCheckedChange = { onUpdateLayer(layer.copy(shadowEnabled = it)) },
                                modifier = Modifier.testTag("quick_shadow_switch")
                            )
                        }
                        if (layer.shadowEnabled) {
                            InspectorColorRow("Shadow Color", layer.shadowColor, { onColorPickerRequest("SHADOW") }, "quick_shadow_color")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                InspectorPropertyLabel("Outer Glow Mode", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = layer.shadowOuterGlow,
                                    onCheckedChange = { onUpdateLayer(layer.copy(shadowOuterGlow = it)) }
                                )
                            }
                            InspectorPropertyLabel("Blur Radius (${layer.shadowBlur.roundToInt()}px)")
                            InspectorSlider(layer.shadowBlur, 0f, 50f, { onUpdateLayer(layer.copy(shadowBlur = it)) })
                            InspectorPropertyLabel("Offset X (${layer.shadowOffsetX.roundToInt()}px)")
                            InspectorSlider(layer.shadowOffsetX, -50f, 50f, { onUpdateLayer(layer.copy(shadowOffsetX = it)) })
                            InspectorPropertyLabel("Offset Y (${layer.shadowOffsetY.roundToInt()}px)")
                            InspectorSlider(layer.shadowOffsetY, -50f, 50f, { onUpdateLayer(layer.copy(shadowOffsetY = it)) })
                        }
                    }

                    "INNER_SHADOW" -> selectedLayer?.let { layer ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Enable Inner Shadow", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.innerShadowEnabled,
                                onCheckedChange = { onUpdateLayer(layer.copy(innerShadowEnabled = it)) },
                                modifier = Modifier.testTag("quick_inner_shadow_switch")
                            )
                        }
                        if (layer.innerShadowEnabled) {
                            InspectorColorRow("Inner Color", layer.innerShadowColor, { onColorPickerRequest("INNER_SHADOW") }, "quick_inner_shadow_color")
                            InspectorPropertyLabel("Blur Radius (${layer.innerShadowBlur.roundToInt()}px)")
                            InspectorSlider(layer.innerShadowBlur, 1f, 40f, { onUpdateLayer(layer.copy(innerShadowBlur = it)) })
                            InspectorPropertyLabel("Offset X (${layer.innerShadowOffsetX.roundToInt()}px)")
                            InspectorSlider(layer.innerShadowOffsetX, -30f, 30f, { onUpdateLayer(layer.copy(innerShadowOffsetX = it)) })
                            InspectorPropertyLabel("Offset Y (${layer.innerShadowOffsetY.roundToInt()}px)")
                            InspectorSlider(layer.innerShadowOffsetY, -30f, 30f, { onUpdateLayer(layer.copy(innerShadowOffsetY = it)) })
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Photoshop Inner Glow", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.innerGlowEnabled,
                                onCheckedChange = { en -> onUpdateLayer(layer.updateProStyle { copy(innerGlowEnabled = en) }) },
                                modifier = Modifier.testTag("quick_inner_glow_switch")
                            )
                        }
                        if (layer.innerGlowEnabled) {
                            InspectorColorRow("Glow Color", layer.innerGlowColor, { onColorPickerRequest("INNER_GLOW") }, "quick_inner_glow_color")
                            InspectorPropertyLabel("Inner Glow Radius (${layer.innerGlowRadius.roundToInt()}px)")
                            InspectorSlider(
                                value = layer.innerGlowRadius,
                                min = 1f,
                                max = 48f,
                                onValueChange = { r -> onUpdateLayer(layer.updateProStyle { copy(innerGlowRadius = r) }) }
                            )
                            InspectorPropertyLabel("Choke (${(layer.innerGlowChoke * 100).roundToInt()}%)")
                            InspectorSlider(
                                value = layer.innerGlowChoke,
                                min = 0f,
                                max = 0.85f,
                                onValueChange = { ch -> onUpdateLayer(layer.updateProStyle { copy(innerGlowChoke = ch) }) }
                            )
                            InspectorPropertyLabel("Glow Opacity (${(layer.innerGlowOpacity * 100).roundToInt()}%)")
                            InspectorSlider(
                                value = layer.innerGlowOpacity,
                                min = 0.05f,
                                max = 1f,
                                onValueChange = { op -> onUpdateLayer(layer.updateProStyle { copy(innerGlowOpacity = op) }) }
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Photoshop Satin Sheen", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.satinEnabled,
                                onCheckedChange = { en -> onUpdateLayer(layer.updateProStyle { copy(satinEnabled = en) }) },
                                modifier = Modifier.testTag("quick_satin_switch")
                            )
                        }
                        if (layer.satinEnabled) {
                            InspectorColorRow("Satin Color", layer.satinColor, { onColorPickerRequest("SATIN") }, "quick_satin_color")
                            InspectorPropertyLabel("Satin Angle (${layer.satinAngle.roundToInt()}°)")
                            InspectorSlider(
                                value = layer.satinAngle,
                                min = 0f,
                                max = 360f,
                                onValueChange = { ang -> onUpdateLayer(layer.updateProStyle { copy(satinAngle = ang) }) }
                            )
                            InspectorPropertyLabel("Satin Distance (${layer.satinDistance.roundToInt()}px)")
                            InspectorSlider(
                                value = layer.satinDistance,
                                min = 1f,
                                max = 40f,
                                onValueChange = { dist -> onUpdateLayer(layer.updateProStyle { copy(satinDistance = dist) }) }
                            )
                            InspectorPropertyLabel("Satin Softness (${layer.satinBlur.roundToInt()}px)")
                            InspectorSlider(
                                value = layer.satinBlur,
                                min = 1f,
                                max = 36f,
                                onValueChange = { bl -> onUpdateLayer(layer.updateProStyle { copy(satinBlur = bl) }) }
                            )
                            InspectorPropertyLabel("Satin Opacity (${(layer.satinOpacity * 100).roundToInt()}%)")
                            InspectorSlider(
                                value = layer.satinOpacity,
                                min = 0.05f,
                                max = 1f,
                                onValueChange = { op -> onUpdateLayer(layer.updateProStyle { copy(satinOpacity = op) }) }
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                InspectorPropertyLabel("Invert Satin Contour", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = layer.satinInvert,
                                    onCheckedChange = { inv -> onUpdateLayer(layer.updateProStyle { copy(satinInvert = inv) }) }
                                )
                            }
                        }
                    }

                    "3D" -> selectedLayer?.takeIf { it.supportsTrue3D }?.let { layer ->
                        QuickTrue3DStudioTray(
                            layer = layer,
                            gizmo3DActive = gizmo3DActive,
                            onUpdateLayer = onUpdateLayer,
                            onColorPickerRequest = onColorPickerRequest,
                            onIntent = onIntent
                        )
                    }

                    "3D_SHADOW" -> selectedLayer?.let { layer ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Enable 3D Ground Shadow", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.shadow3DEnabled,
                                onCheckedChange = { onUpdateLayer(layer.copy(shadow3DEnabled = it)) },
                                modifier = Modifier.testTag("quick_3d_shadow_switch")
                            )
                        }
                        if (layer.shadow3DEnabled) {
                            InspectorPropertyLabel("Opacity (${(layer.shadow3DOpacity * 100).roundToInt()}%)")
                            InspectorSlider(layer.shadow3DOpacity, 0.05f, 1f, { onUpdateLayer(layer.copy(shadow3DOpacity = it)) })
                            InspectorPropertyLabel("Blur (${layer.shadow3DBlur.roundToInt()}px)")
                            InspectorSlider(layer.shadow3DBlur, 2f, 40f, { onUpdateLayer(layer.copy(shadow3DBlur = it)) })
                            InspectorPropertyLabel("Expand (${layer.shadow3DExpand.roundToInt()}px)")
                            InspectorSlider(layer.shadow3DExpand, -30f, 60f, { onUpdateLayer(layer.copy(shadow3DExpand = it)) })
                        }
                    }

                    "EMBOSS" -> selectedLayer?.let { layer ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Enable Emboss", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.embossEnabled,
                                onCheckedChange = { onUpdateLayer(layer.copy(embossEnabled = it)) },
                                modifier = Modifier.testTag("quick_emboss_switch")
                            )
                        }
                        if (layer.embossEnabled) {
                            InspectorPropertyLabel("Light Angle (${layer.embossAngle.roundToInt()}°)")
                            InspectorSlider(layer.embossAngle, 0f, 360f, { onUpdateLayer(layer.copy(embossAngle = it)) })
                            InspectorPropertyLabel("Bevel (${layer.embossBevel.roundToInt()}px)")
                            InspectorSlider(layer.embossBevel, 1f, 30f, { onUpdateLayer(layer.copy(embossBevel = it)) })
                            InspectorPropertyLabel("Intensity (${layer.embossIntensity.roundToInt()}%)")
                            InspectorSlider(layer.embossIntensity.coerceIn(0f, 100f), 0f, 100f, { onUpdateLayer(layer.copy(embossIntensity = it)) })
                            InspectorPropertyLabel("Specular (${layer.embossSpecular.roundToInt()}%)")
                            InspectorSlider(layer.embossSpecular.coerceIn(0f, 100f), 0f, 100f, { onUpdateLayer(layer.copy(embossSpecular = it)) })
                        }
                    }

                    "REFLECTION" -> selectedLayer?.let { layer ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Enable Floor Reflection", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.reflectionEnabled,
                                onCheckedChange = { onUpdateLayer(layer.copy(reflectionEnabled = it)) },
                                modifier = Modifier.testTag("quick_reflection_switch")
                            )
                        }
                        if (layer.reflectionEnabled) {
                            InspectorPropertyLabel("Vertical Offset (${layer.reflectionOffset.roundToInt()}px)")
                            InspectorSlider(layer.reflectionOffset, -40f, 80f, { onUpdateLayer(layer.copy(reflectionOffset = it)) })
                            InspectorPropertyLabel("Opacity (${(layer.reflectionOpacity * 100).roundToInt()}%)")
                            InspectorSlider(layer.reflectionOpacity, 0.05f, 0.9f, { onUpdateLayer(layer.copy(reflectionOpacity = it)) })
                        }
                    }

                    "ADJUST" -> selectedLayer?.let { layer ->
                        InspectorPropertyLabel("Exposure (${String.format("%+.2f", layer.adjExposure)} EV)")
                        InspectorSlider(layer.adjExposure, -2f, 2f, { onUpdateLayer(layer.copy(adjExposure = it)) })
                        InspectorPropertyLabel("Temperature (${layer.adjTemperature.roundToInt()})")
                        InspectorSlider(layer.adjTemperature, -100f, 100f, { onUpdateLayer(layer.copy(adjTemperature = it)) })
                        InspectorPropertyLabel("Vibrance (${(layer.adjVibrance * 100).roundToInt()}%)")
                        InspectorSlider(layer.adjVibrance, -1f, 1f, { onUpdateLayer(layer.copy(adjVibrance = it)) })
                        LevelsCurvePreview(layer.levelsBlack, layer.levelsGamma, layer.levelsWhite)
                        InspectorPropertyLabel("Midtone Gamma (${String.format("%.2f", layer.levelsGamma)})")
                        InspectorSlider(layer.levelsGamma, 0.25f, 3f, { onUpdateLayer(layer.copy(levelsGamma = it)) })
                        InspectorPropertyLabel("Vignette (${(layer.vignetteStrength * 100).roundToInt()}%)")
                        InspectorSlider(layer.vignetteStrength, 0f, 1f, { onUpdateLayer(layer.copy(vignetteStrength = it)) })
                    }

                    "CREATIVE_FX" -> selectedLayer?.let { layer ->
                        InspectorPropertyLabel("Gaussian Blur (${layer.gaussianBlurRadius.roundToInt()}px)")
                        InspectorSlider(layer.gaussianBlurRadius, 0f, 32f, { onUpdateLayer(layer.copy(gaussianBlurRadius = it)) })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Color Overlay", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.colorOverlayEnabled,
                                onCheckedChange = { onUpdateLayer(layer.copy(colorOverlayEnabled = it)) }
                            )
                        }
                        if (layer.colorOverlayEnabled) {
                            InspectorColorRow("Overlay Tint", layer.colorOverlayColor, { onColorPickerRequest("COLOR_OVERLAY") }, "quick_overlay_color")
                            InspectorPropertyLabel("Overlay Opacity (${(layer.colorOverlayOpacity * 100).roundToInt()}%)")
                            InspectorSlider(layer.colorOverlayOpacity, 0f, 1f, { onUpdateLayer(layer.copy(colorOverlayOpacity = it)) })
                        }
                        InspectorDropdown(
                            label = "Creative Filter",
                            selectedLabel = layer.creativeFilterType.name.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() },
                            options = CreativeFilterType.entries.map {
                                it to it.name.replace("_", " ").lowercase().replaceFirstChar { ch -> ch.uppercase() }
                            },
                            onSelect = { onUpdateLayer(layer.copy(creativeFilterType = it)) },
                            testTagPrefix = "quick_creative_filter_dropdown"
                        )
                        if (layer.creativeFilterType == CreativeFilterType.POSTERIZE) {
                            InspectorPropertyLabel("Posterize Levels (${layer.posterizeLevels})")
                            InspectorSlider(layer.posterizeLevels.toFloat(), 2f, 16f, { onUpdateLayer(layer.copy(posterizeLevels = it.roundToInt())) })
                        } else if (layer.creativeFilterType == CreativeFilterType.THRESHOLD) {
                            InspectorPropertyLabel("Threshold Cutoff (${layer.thresholdValue})")
                            InspectorSlider(layer.thresholdValue.toFloat(), 0f, 255f, { onUpdateLayer(layer.copy(thresholdValue = it.roundToInt())) })
                        } else if (layer.creativeFilterType == CreativeFilterType.DUOTONE) {
                            InspectorColorRow("Duotone Shadow", layer.duotoneShadowColor, { onColorPickerRequest("DUOTONE_SHADOW") }, "quick_duotone_shadow")
                            InspectorColorRow("Duotone Highlight", layer.duotoneHighlightColor, { onColorPickerRequest("DUOTONE_HIGHLIGHT") }, "quick_duotone_highlight")
                        } else if (layer.creativeFilterType == CreativeFilterType.HALFTONE) {
                            InspectorPropertyLabel("Halftone Dot Pitch (${layer.filterCellSize.roundToInt()}px)")
                            InspectorSlider(layer.filterCellSize, 4f, 48f, { onUpdateLayer(layer.copy(filterCellSize = it)) })
                            InspectorPropertyLabel("Screen Angle (${layer.filterAngle.roundToInt()}°)")
                            InspectorSlider(layer.filterAngle, 0f, 180f, { onUpdateLayer(layer.copy(filterAngle = it)) })
                            InspectorColorRow("Dot Ink Color", layer.duotoneShadowColor, { onColorPickerRequest("DUOTONE_SHADOW") }, "quick_halftone_dot_color")
                            InspectorColorRow("Paper Tone", layer.duotoneHighlightColor, { onColorPickerRequest("DUOTONE_HIGHLIGHT") }, "quick_halftone_paper_color")
                        } else if (layer.creativeFilterType == CreativeFilterType.PIXELATE || layer.creativeFilterType == CreativeFilterType.CRYSTALLIZE) {
                            InspectorPropertyLabel("Cell Size (${layer.filterCellSize.roundToInt()}px)")
                            InspectorSlider(layer.filterCellSize, 4f, 64f, { onUpdateLayer(layer.copy(filterCellSize = it)) })
                        } else if (layer.creativeFilterType == CreativeFilterType.CHROMATIC_ABERRATION) {
                            InspectorPropertyLabel("RGB Channel Shift (${layer.aberrationShiftPx.roundToInt()}px)")
                            InspectorSlider(layer.aberrationShiftPx, 0f, 40f, { onUpdateLayer(layer.copy(aberrationShiftPx = it)) })
                            InspectorPropertyLabel("Shift Angle (${layer.filterAngle.roundToInt()}°)")
                            InspectorSlider(layer.filterAngle, 0f, 180f, { onUpdateLayer(layer.copy(filterAngle = it)) })
                        }
                    }

                    "BG_REMOVE" -> selectedLayer?.let { layer ->
                        QuickBgRemoveTray(
                            layer = layer,
                            bgCutoutBrushMode = bgCutoutBrushMode,
                            bgCutoutBrushSize = bgCutoutBrushSize,
                            bgCutoutKeepStrokes = bgCutoutKeepStrokes,
                            bgCutoutRemoveStrokes = bgCutoutRemoveStrokes,
                            onIntent = onIntent
                        )
                    }

                    "CLIP_MATTE" -> selectedLayer?.let { layer ->
                        QuickClipMatteTray(
                            layer = layer,
                            selectedCount = selectedCount,
                            onIntent = onIntent
                        )
                    }

                    "OVERLAY_FX" -> selectedLayer?.let { layer ->
                        QuickOverlayFxTray(
                            layer = layer,
                            onUpdateLayer = onUpdateLayer,
                            onColorPickerRequest = onColorPickerRequest
                        )
                    }

                    "VECTOR_BLEND" -> {
                        QuickVectorBlendTray(
                            selectedCount = selectedCount,
                            onIntent = onIntent
                        )
                    }

                    "MASK" -> selectedLayer?.let { layer ->
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onIntent(EditorIntent.SetTool(ToolType.ERASER))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("quick_open_mask_brush")
                        ) {
                            Icon(Icons.Rounded.Brush, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Launch Mask Brush Bar")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Mask Active", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.maskEnabled,
                                onCheckedChange = { onIntent(EditorIntent.ToggleLayerMaskEnabled) }
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Invert Mask", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.maskInverted,
                                onCheckedChange = { onIntent(EditorIntent.ToggleLayerMaskInverted) }
                            )
                        }
                        InspectorPropertyLabel("Mask Feather (${layer.maskFeather.roundToInt()}px)")
                        InspectorSlider(layer.maskFeather, 0f, 30f, { onUpdateLayer(layer.copy(maskFeather = it)) })
                    }

                    "COLOR_FILTER" -> selectedLayer?.let { layer ->
                        InspectorPropertyLabel("Hue (${layer.filterHue.roundToInt()}°)")
                        InspectorSlider(layer.filterHue, -180f, 180f, { onUpdateLayer(layer.copy(filterHue = it)) })
                        InspectorPropertyLabel("Saturation (${(layer.filterSaturation * 100).roundToInt()}%)")
                        InspectorSlider(layer.filterSaturation, 0f, 2f, { onUpdateLayer(layer.copy(filterSaturation = it)) })
                        InspectorPropertyLabel("Brightness (${layer.filterBrightness.roundToInt()})")
                        InspectorSlider(layer.filterBrightness, -100f, 100f, { onUpdateLayer(layer.copy(filterBrightness = it)) })
                        InspectorPropertyLabel("Contrast (${(layer.filterContrast * 100).roundToInt()}%)")
                        InspectorSlider(layer.filterContrast, 0.2f, 2f, { onUpdateLayer(layer.copy(filterContrast = it)) })
                        TextButton(
                            onClick = {
                                onUpdateLayer(
                                    layer.copy(
                                        filterHue = 0f,
                                        filterSaturation = 1f,
                                        filterBrightness = 0f,
                                        filterContrast = 1f
                                    )
                                )
                            }
                        ) {
                            Text("Reset Color Filters")
                        }
                    }

                    "ERASE_COLOR" -> selectedLayer?.let { layer ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Enable Erase Color", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.eraseColorEnabled,
                                onCheckedChange = { onUpdateLayer(layer.copy(eraseColorEnabled = it)) }
                            )
                        }
                        FilledTonalButton(
                            onClick = { onIntent(EditorIntent.PickEraseColorFromCanvas) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .testTag("quick_erase_color_eyedropper")
                        ) {
                            Icon(Icons.Rounded.Colorize, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Pick Target Color from Canvas")
                        }
                        if (layer.eraseColorEnabled) {
                            InspectorColorRow("Target Color", layer.eraseColor, { onColorPickerRequest("CHROMA_KEY") }, "quick_erase_color_swatch")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                InspectorPropertyLabel("Contiguous Flood Only (Keep Interior)", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = layer.eraseColorContiguous,
                                    onCheckedChange = { onUpdateLayer(layer.copy(eraseColorContiguous = it)) },
                                    modifier = Modifier.testTag("quick_erase_color_contiguous")
                                )
                            }
                            InspectorPropertyLabel("Tolerance (${layer.eraseColorTolerance.roundToInt()})")
                            InspectorSlider(layer.eraseColorTolerance, 0f, 100f, { onUpdateLayer(layer.copy(eraseColorTolerance = it)) })
                            InspectorPropertyLabel("Smooth Edges (${layer.eraseColorSmoothness.roundToInt()})")
                            InspectorSlider(layer.eraseColorSmoothness, 0f, 40f, { onUpdateLayer(layer.copy(eraseColorSmoothness = it)) })
                            InspectorPropertyLabel("Spill Suppression (${(layer.eraseColorSpillSuppression * 100).roundToInt()}%)")
                            InspectorSlider(layer.eraseColorSpillSuppression, 0f, 1f, { onUpdateLayer(layer.copy(eraseColorSpillSuppression = it)) })
                        }
                    }

                    "BEZIER_MASK" -> selectedLayer?.let { layer ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Enable Bezier Mask", modifier = Modifier.weight(1f))
                            Switch(
                                checked = layer.bezierMaskEnabled,
                                onCheckedChange = { enabled ->
                                    val nodes = if (enabled && layer.bezierMaskNodes.size < 3) {
                                        val w = layer.width.coerceAtLeast(40f)
                                        val h = layer.height.coerceAtLeast(40f)
                                        listOf(
                                            PathShapeNode(w * 0.1f, h * 0.1f, w * 0.1f, h * 0.1f, w * 0.1f, h * 0.1f, isMoveTo = true),
                                            PathShapeNode(w * 0.9f, h * 0.1f, w * 0.9f, h * 0.1f, w * 0.9f, h * 0.1f),
                                            PathShapeNode(w * 0.9f, h * 0.9f, w * 0.9f, h * 0.9f, w * 0.9f, h * 0.9f),
                                            PathShapeNode(w * 0.1f, h * 0.9f, w * 0.1f, h * 0.9f, w * 0.1f, h * 0.9f)
                                        )
                                    } else layer.bezierMaskNodes
                                    onUpdateLayer(layer.copy(bezierMaskEnabled = enabled, bezierMaskNodes = nodes))
                                }
                            )
                        }
                        if (layer.bezierMaskEnabled) {
                            ExpressiveConnectedToggleGroup(
                                options = listOf(false, true),
                                selectedOption = layer.bezierMaskInvert,
                                onSelect = { onUpdateLayer(layer.copy(bezierMaskInvert = it)) },
                                labelProvider = { if (!it) "In (Cut)" else "Out (Keep)" },
                                testTagPrefix = "quick_bezier_mask_mode"
                            )
                            FilledTonalButton(
                                onClick = { onIntent(EditorIntent.SetBezierMaskEditMode(!bezierMaskEditMode)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .testTag("quick_bezier_mask_handles")
                            ) {
                                Text(if (bezierMaskEditMode) "Done Editing Handles" else "Edit Polygon Handles")
                            }
                            InspectorPropertyLabel("Feather (${layer.bezierMaskFeather.roundToInt()}px)")
                            InspectorSlider(layer.bezierMaskFeather, 0f, 30f, { onUpdateLayer(layer.copy(bezierMaskFeather = it)) })
                        }
                    }

                    "MAGNET" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Snap Magnet Grid", modifier = Modifier.weight(1f))
                            Switch(
                                checked = magnetSnapEnabled,
                                onCheckedChange = { onIntent(EditorIntent.ToggleMagnetSnap) },
                                modifier = Modifier.testTag("quick_magnet_snap_switch")
                            )
                        }
                        InspectorPropertyLabel("Columns ($gridColumns)")
                        InspectorSlider(
                            value = gridColumns.toFloat(),
                            min = 2f,
                            max = 12f,
                            onValueChange = { onIntent(EditorIntent.SetGridDivisions(it.roundToInt(), gridRows)) }
                        )
                        InspectorPropertyLabel("Rows ($gridRows)")
                        InspectorSlider(
                            value = gridRows.toFloat(),
                            min = 2f,
                            max = 12f,
                            onValueChange = { onIntent(EditorIntent.SetGridDivisions(gridColumns, it.roundToInt())) }
                        )
                    }

                    "CANVAS_BG" -> {
                        ExpressiveConnectedToggleGroup(
                            options = listOf(
                                ArtboardBackgroundType.SOLID,
                                ArtboardBackgroundType.GRADIENT,
                                ArtboardBackgroundType.IMAGE,
                                ArtboardBackgroundType.TRANSPARENT
                            ),
                            selectedOption = artboardBgType,
                            onSelect = { onIntent(EditorIntent.UpdateArtboardBackground(bgType = it)) },
                            labelProvider = {
                                when (it) {
                                    ArtboardBackgroundType.SOLID -> "Solid"
                                    ArtboardBackgroundType.GRADIENT -> "Grad"
                                    ArtboardBackgroundType.IMAGE -> "Photo"
                                    ArtboardBackgroundType.TRANSPARENT -> "Alpha"
                                }
                            },
                            testTagPrefix = "quick_canvas_bg_mode"
                        )
                        when (artboardBgType) {
                            ArtboardBackgroundType.SOLID -> {
                                InspectorColorRow("Background Color", artboardColor, { onColorPickerRequest("ARTBOARD_BG") }, "quick_canvas_bg_solid")
                            }
                            ArtboardBackgroundType.GRADIENT -> {
                                InspectorColorRow("Start Color", artboardColor, { onColorPickerRequest("ARTBOARD_BG") }, "quick_canvas_bg_grad_start")
                                InspectorColorRow("End Color", artboardColorEnd, { onColorPickerRequest("ARTBOARD_BG_END") }, "quick_canvas_bg_grad_end")
                                InspectorPropertyLabel("Angle (${artboardGradientAngle.roundToInt()}°)")
                                InspectorSlider(artboardGradientAngle, 0f, 360f, {
                                    onIntent(EditorIntent.UpdateArtboardBackground(gradientAngle = it))
                                })
                            }
                            ArtboardBackgroundType.IMAGE -> {
                                FilledTonalButton(
                                    onClick = onPickArtboardPhoto,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("quick_canvas_bg_pick_photo")
                                ) {
                                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (artboardImageUri.isNullOrEmpty()) "Pick Canvas Photo" else "Change Canvas Photo")
                                }
                            }
                            ArtboardBackgroundType.TRANSPARENT -> {
                                Text(
                                    text = "Transparent artboard active (checkerboard preview).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickShapeGeometryTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    if (layer.type in PARAMETRIC_SHAPE_TYPES) {
        ShapePresetsRow(layer = layer, onUpdate = onUpdateLayer)
        LiveShapeGeometryControls(layer = layer, onUpdate = onUpdateLayer, compact = true)
    }
    FilledTonalButton(
        onClick = { onIntent(EditorIntent.ConvertSelectedToPath) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("quick_convert_shape_to_path")
    ) {
        Icon(Icons.Rounded.Timeline, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Convert Shape to Editable Path", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun QuickPathNodesTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Text(
        text = "${layer.pathNodes.size} anchor points — drag blue anchors or cyan Bezier curve handles directly on the canvas.",
        style = MaterialTheme.typography.labelSmall,
        color = colorScheme.onSurfaceVariant
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterChip(
            selected = layer.pathClosed,
            onClick = { onIntent(EditorIntent.TogglePathClosed) },
            label = { Text(if (layer.pathClosed) "Closed Loop" else "Open Path", style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.weight(1f)
        )
        OutlinedButton(
            onClick = { onIntent(EditorIntent.SmoothSelectedPath) },
            enabled = layer.pathNodes.size >= 3,
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.weight(1f)
        ) { Text("Smooth Curves", style = MaterialTheme.typography.labelSmall) }
        OutlinedButton(
            onClick = { onIntent(EditorIntent.SimplifySelectedPath(4f)) },
            enabled = layer.pathNodes.size > 3,
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.weight(1f)
        ) { Text("Simplify", style = MaterialTheme.typography.labelSmall) }
    }
}

@Composable
private fun QuickWarpSkewTray(
    layer: DesignLayer,
    puppetWarpEditMode: Boolean,
    selectedPuppetPinId: String?,
    onUpdateLayer: (DesignLayer) -> Unit,
    onColorPickerRequest: (String) -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Skew X (${layer.skewX.roundToInt()}°)")
            InspectorSlider(layer.skewX, -45f, 45f, { onUpdateLayer(layer.copy(skewX = it)) })
        }
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Skew Y (${layer.skewY.roundToInt()}°)")
            InspectorSlider(layer.skewY, -45f, 45f, { onUpdateLayer(layer.copy(skewY = it)) })
        }
    }
    InspectorPropertyLabel("Illustrator Envelope Warp Preset")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        EnvelopeWarpType.entries.forEach { warp ->
            FilterChip(
                selected = layer.envelopeWarpType == warp,
                onClick = {
                    onUpdateLayer(
                        layer.copy(
                            envelopeWarpType = warp,
                            envelopeBend = if (warp == EnvelopeWarpType.NONE) 0f else if (layer.envelopeBend == 0f) 0.45f else layer.envelopeBend
                        )
                    )
                },
                label = { Text(warp.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("quick_envelope_warp_${warp.name.lowercase()}")
            )
        }
    }
    if (layer.envelopeWarpType != EnvelopeWarpType.NONE) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Bend (${(layer.envelopeBend * 100).roundToInt()}%)")
                InspectorSlider(layer.envelopeBend, -1f, 1f, { onUpdateLayer(layer.copy(envelopeBend = it)) })
            }
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("H Distort (${(layer.envelopeDistortH * 100).roundToInt()}%)")
                InspectorSlider(layer.envelopeDistortH, -1f, 1f, { onUpdateLayer(layer.copy(envelopeDistortH = it)) })
            }
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("V Distort (${(layer.envelopeDistortV * 100).roundToInt()}%)")
                InspectorSlider(layer.envelopeDistortV, -1f, 1f, { onUpdateLayer(layer.copy(envelopeDistortV = it)) })
            }
        }
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    InspectorPropertyLabel("Live On-Canvas Puppet Warp & Pin Mesh Rig")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilledTonalButton(
            onClick = { onIntent(EditorIntent.SetPuppetWarpEditMode(!puppetWarpEditMode)) },
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (puppetWarpEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                contentColor = if (puppetWarpEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
            ),
            modifier = Modifier
                .weight(1.4f)
                .heightIn(min = 40.dp)
                .testTag("quick_puppet_warp_toggle_btn")
        ) {
            Text(
                if (puppetWarpEditMode) "Done Pin Rig (${layer.puppetPins.size})" else "On-Canvas Pin Rig",
                style = MaterialTheme.typography.labelSmall
            )
        }
        if (layer.puppetPins.isNotEmpty()) {
            OutlinedButton(
                onClick = { onIntent(EditorIntent.ResetPuppetWarpPins(layer.id, clearAll = false)) },
                modifier = Modifier
                    .weight(0.8f)
                    .heightIn(min = 40.dp)
                    .testTag("quick_puppet_warp_reset_btn")
            ) {
                Text("Rest Pose", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = { onIntent(EditorIntent.ResetPuppetWarpPins(layer.id, clearAll = true)) },
                modifier = Modifier
                    .weight(0.75f)
                    .heightIn(min = 40.dp)
                    .testTag("quick_puppet_warp_clear_btn")
            ) {
                Text("Clear", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    if (puppetWarpEditMode && selectedPuppetPinId != null) {
        OutlinedButton(
            onClick = { onIntent(EditorIntent.DeleteSelectedPuppetWarpPin) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .testTag("quick_puppet_delete_pin_btn")
        ) {
            Text("Delete Selected Pin ($selectedPuppetPinId)", style = MaterialTheme.typography.labelSmall)
        }
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        InspectorPropertyLabel("4-Corner Perspective Pin", modifier = Modifier.weight(1f))
        Switch(
            checked = layer.perspectivePinModeActive,
            onCheckedChange = { active ->
                onUpdateLayer(layer.updateProStyle { copy(perspectivePinModeActive = active) })
                onIntent(EditorIntent.SetPerspectiveEditMode(active))
            },
            modifier = Modifier.testTag("quick_perspective_pin_switch")
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PerspectiveMockupPreset.entries.forEach { preset ->
            FilterChip(
                selected = layer.mockupPreset == preset && preset != PerspectiveMockupPreset.FREEFORM,
                onClick = { onIntent(EditorIntent.ApplyPerspectiveMockupPreset(layer.id, preset)) },
                label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("quick_mockup_preset_${preset.name.lowercase()}")
            )
        }
    }
    if (layer.mockupSurfaceShading > 0.01f || layer.mockupPreset != PerspectiveMockupPreset.FREEFORM) {
        InspectorPropertyLabel("Surface Shading (${(layer.mockupSurfaceShading * 100).roundToInt()}%)")
        InspectorSlider(
            value = layer.mockupSurfaceShading,
            min = 0f,
            max = 1f,
            onValueChange = { shading ->
                onUpdateLayer(layer.updateProStyle { copy(mockupSurfaceShading = shading) })
            }
        )
    }
}

@Composable
private fun QuickLiveBooleanTray(
    layer: DesignLayer,
    selectedCount: Int,
    onIntent: (EditorIntent) -> Unit
) {
    val isExistingGroup = layer.type == LayerType.GROUP || layer.isGroup
    Text(
        text = if (isExistingGroup) {
            "Switch non-destructive Pathfinder operation live on this compound group. Child layers remain independently editable."
        } else {
            "Select 2 or more overlapping shapes in the Layers panel to combine them into a live non-destructive Pathfinder compound group."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LiveBooleanOperation.entries.forEach { op ->
            val enabled = isExistingGroup || (selectedCount >= 2 && op != LiveBooleanOperation.NONE)
            FilterChip(
                selected = isExistingGroup && layer.liveBooleanOp == op,
                enabled = enabled,
                onClick = { onIntent(EditorIntent.CreateOrUpdateLiveBooleanGroup(op)) },
                label = { Text(op.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("quick_live_boolean_${op.name.lowercase()}")
            )
        }
    }
    if (isExistingGroup && layer.liveBooleanOp != LiveBooleanOperation.NONE) {
        Spacer(modifier = Modifier.height(6.dp))
        FilledTonalButton(
            onClick = { onIntent(EditorIntent.ExpandToEditablePath(layer.id)) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp)
                .testTag("quick_expand_boolean_to_path_button")
        ) {
            Icon(Icons.Rounded.Timeline, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Expand Live Boolean to Editable Path", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun QuickIntertwineWeaveTray(
    layer: DesignLayer,
    intertwineInputMode: IntertwineInputMode,
    intertwineZoneRadius: Float,
    onUpdateLayer: (DesignLayer) -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    Text(
        text = "Weave text, vector shapes, and brush strokes over & under each other non-destructively. Tap a crossing or draw a freehand lasso loop on the canvas.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IntertwineInputMode.entries.forEach { mode ->
            FilterChip(
                selected = intertwineInputMode == mode,
                onClick = { onIntent(EditorIntent.SetIntertwineInputMode(mode)) },
                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("quick_intertwine_mode_${mode.name.lowercase()}")
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalButton(
            onClick = { onIntent(EditorIntent.AutoIntertwineSelectedLayers(intertwineZoneRadius)) },
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 42.dp)
                .testTag("quick_auto_intertwine_btn")
        ) {
            Icon(Icons.Rounded.AllInclusive, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Auto-Weave Crossing", style = MaterialTheme.typography.labelSmall)
        }
        if (layer.intertwineZones.isNotEmpty()) {
            OutlinedButton(
                onClick = { onIntent(EditorIntent.ClearIntertwineZones(layer.id)) },
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .testTag("quick_clear_intertwine_btn")
            ) {
                Text("Clear (${layer.intertwineZones.size})", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Weave Zone Radius (${intertwineZoneRadius.roundToInt()}px)")
            InspectorSlider(
                value = intertwineZoneRadius,
                min = 16f,
                max = 180f,
                onValueChange = { onIntent(EditorIntent.SetIntertwineZoneRadius(it)) }
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("3D Contact Shadow (${(layer.intertwineContactShadow * 100).roundToInt()}%)")
            InspectorSlider(
                value = layer.intertwineContactShadow,
                min = 0f,
                max = 1f,
                onValueChange = { sh -> onUpdateLayer(layer.updateProStyle { copy(intertwineContactShadow = sh) }) }
            )
        }
    }
}

@Composable
private fun QuickImageTraceTray(
    layer: DesignLayer,
    onIntent: (EditorIntent) -> Unit
) {
    var selectedPreset by remember { mutableStateOf(ImageTracePreset.SIX_COLORS) }
    var colorCount by remember { mutableFloatStateOf(selectedPreset.defaultColors.toFloat()) }
    var smoothing by remember { mutableFloatStateOf(selectedPreset.defaultSmoothing) }
    var ignoreWhite by remember { mutableStateOf(selectedPreset.ignoreWhite) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ImageTracePreset.entries.forEach { preset ->
            FilterChip(
                selected = selectedPreset == preset,
                onClick = {
                    selectedPreset = preset
                    colorCount = preset.defaultColors.toFloat()
                    smoothing = preset.defaultSmoothing
                    ignoreWhite = preset.ignoreWhite
                },
                label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("quick_trace_preset_${preset.name.lowercase()}")
            )
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Colors (${colorCount.roundToInt()})")
            InspectorSlider(colorCount, 1f, 16f, { colorCount = it })
        }
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Smoothing (${(smoothing * 100).roundToInt()}%)")
            InspectorSlider(smoothing, 0.1f, 1f, { smoothing = it })
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        InspectorPropertyLabel("Ignore White Background", modifier = Modifier.weight(1f))
        Switch(
            checked = ignoreWhite,
            onCheckedChange = { ignoreWhite = it },
            modifier = Modifier.testTag("quick_trace_ignore_white_switch")
        )
    }
    FilledTonalButton(
        onClick = {
            onIntent(
                EditorIntent.TraceImageLayerToVector(
                    layerId = layer.id,
                    colorCount = colorCount.roundToInt().coerceIn(1, 16),
                    smoothing = smoothing,
                    cornerThreshold = selectedPreset.defaultCornerThreshold,
                    ignoreWhite = ignoreWhite,
                    hideOriginalImage = true
                )
            )
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .testTag("quick_run_image_trace_btn")
    ) {
        Icon(Icons.Rounded.Polyline, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Trace Bitmap to Editable Vector Paths (${colorCount.roundToInt()} Colors)")
    }
}

@Composable
private fun QuickFontTray(
    layer: DesignLayer,
    customFontRevision: Int,
    onImportCustomFont: () -> Unit,
    onUpdateLayer: (DesignLayer) -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = androidx.compose.ui.platform.LocalContext.current
    val allFonts = remember(customFontRevision) {
        (CustomFontManager.builtInFonts + CustomFontManager.listImportedFonts(context)).distinct()
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        InspectorPropertyLabel("Active Font: ${layer.fontName.ifEmpty { "Inter" }}")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = onImportCustomFont,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Import .TTF", style = MaterialTheme.typography.labelSmall)
            }
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.ConvertTextToOutlines(layer.id)) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier
                    .height(32.dp)
                    .testTag("quick_font_create_outlines")
            ) {
                Text("Create Outlines", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        allFonts.forEach { font: String ->
            val isSelected = layer.fontName.equals(font, ignoreCase = true)
            val previewFamily = CustomFontManager.composeFontFamilyFor(font)
            Surface(
                onClick = { onUpdateLayer(layer.copy(fontName = font)) },
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) colorScheme.primary else colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .testTag("quick_font_chip_${font.lowercase().replace(" ", "_")}")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = font,
                        fontFamily = previewFamily,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTextSizeTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit
) {
    fun resizeTextWithBounds(newFontSize: Float) {
        val coerced = newFontSize.coerceAtLeast(1f)
        val oldFont = layer.textSize.coerceAtLeast(1f)
        val ratio = coerced / oldFont
        val scaledWidth = (layer.width * ratio).coerceIn(48f, 16384f)
        val scaledHeight = (layer.height * ratio).coerceIn(28f, 16384f)
        onUpdateLayer(
            layer.copy(
                textSize = coerced,
                width = scaledWidth,
                height = scaledHeight
            )
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Font Size (${layer.textSize.roundToInt()}pt · Uncapped)")
        }
        Box(modifier = Modifier.width(88.dp)) {
            InspectorNumberInput(
                value = layer.textSize,
                onValueChange = { if (it >= 1f) resizeTextWithBounds(it) },
                modifier = Modifier.testTag("quick_text_size_input")
            )
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(24f, 48f, 96f, 160f, 280f, 420f).forEach { presetSize ->
            FilterChip(
                selected = layer.textSize.roundToInt() == presetSize.toInt(),
                onClick = { resizeTextWithBounds(presetSize) },
                label = { Text("${presetSize.toInt()}", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("quick_text_size_preset_${presetSize.toInt()}")
            )
        }
    }
    val dynamicMax = maxOf(500f, layer.textSize * 1.5f)
    InspectorSlider(
        value = layer.textSize,
        min = 1f,
        max = dynamicMax,
        onValueChange = { resizeTextWithBounds(it) },
        modifier = Modifier.testTag("quick_text_size_slider")
    )
}

@Composable
private fun QuickCharacterTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TextCaseMode.entries.forEach { caseMode ->
            FilterChip(
                selected = layer.textCase == caseMode,
                onClick = { onUpdateLayer(layer.copy(textCase = caseMode)) },
                label = { Text(caseMode.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("quick_text_case_${caseMode.name.lowercase()}")
            )
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Tracking (${String.format("%.2f", layer.letterSpacing)}em)")
            InspectorSlider(layer.letterSpacing, -0.15f, 1.0f, { onUpdateLayer(layer.copy(letterSpacing = it)) })
        }
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Leading (${String.format("%.2f", layer.lineSpacing)}x)")
            InspectorSlider(layer.lineSpacing, 0.6f, 2.5f, { onUpdateLayer(layer.copy(lineSpacing = it)) })
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("H-Scale (${(layer.textScaleX * 100).roundToInt()}%)")
            InspectorSlider(layer.textScaleX, 0.5f, 2.0f, { onUpdateLayer(layer.copy(textScaleX = it)) })
        }
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("V-Scale (${(layer.textScaleY * 100).roundToInt()}%)")
            InspectorSlider(layer.textScaleY, 0.5f, 2.0f, { onUpdateLayer(layer.copy(textScaleY = it)) })
        }
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Baseline (${layer.baselineShift.roundToInt()}px)")
            InspectorSlider(layer.baselineShift, -40f, 40f, { onUpdateLayer(layer.copy(baselineShift = it)) })
        }
    }
}

@Composable
private fun QuickBgRemoveTray(
    layer: DesignLayer,
    bgCutoutBrushMode: CutoutBrushMode,
    bgCutoutBrushSize: Float,
    bgCutoutKeepStrokes: List<List<Pair<Float, Float>>>,
    bgCutoutRemoveStrokes: List<List<Pair<Float, Float>>>,
    onIntent: (EditorIntent) -> Unit
) {
    BackgroundRemovalCard(
        layer = layer,
        onCommitCutout = { newUri ->
            onIntent(EditorIntent.CommitRetouchedImage(layer.id, newUri, "Remove Background"))
        },
        bgCutoutBrushMode = bgCutoutBrushMode,
        bgCutoutBrushSize = bgCutoutBrushSize,
        bgCutoutKeepStrokes = bgCutoutKeepStrokes,
        bgCutoutRemoveStrokes = bgCutoutRemoveStrokes,
        onIntent = onIntent
    )
}

@Composable
private fun QuickClipMatteTray(
    layer: DesignLayer,
    selectedCount: Int,
    onIntent: (EditorIntent) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            InspectorPropertyLabel("Clip to Layer Below (↳)")
            Text(
                text = "Clips this layer into the layer or clipping chain directly underneath",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = layer.clipToBelow,
            onCheckedChange = { onIntent(EditorIntent.ToggleClipToBelow(layer.id)) },
            modifier = Modifier.testTag("quick_clip_to_below_switch")
        )
    }
    InspectorPropertyLabel("Track Matte Mode")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ClippingMatteMode.entries.forEach { mode ->
            FilterChip(
                selected = layer.clippingMatteMode == mode,
                onClick = { onIntent(EditorIntent.SetClippingMatteMode(layer.id, mode)) },
                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("quick_matte_mode_${mode.name.lowercase()}")
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        InspectorPropertyLabel("Use This Layer as Clipping Base", modifier = Modifier.weight(1f))
        Switch(
            checked = layer.isClippingMask,
            onCheckedChange = { onIntent(EditorIntent.ToggleClippingMask(layer.id)) },
            modifier = Modifier.testTag("quick_is_clipping_mask_switch")
        )
    }
    if (selectedCount >= 2) {
        FilledTonalButton(
            onClick = { onIntent(EditorIntent.MakeClippingMaskGroup) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .testTag("quick_make_clipping_mask_group")
        ) {
            Icon(Icons.Rounded.CropFree, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Make Clipping Mask (Top Object Clips Selection)")
        }
    }
}

@Composable
private fun QuickOverlayFxTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onColorPickerRequest: (String) -> Unit
) {
    // 1. Color Overlay
    Row(verticalAlignment = Alignment.CenterVertically) {
        InspectorPropertyLabel("Color Overlay", modifier = Modifier.weight(1f))
        Switch(
            checked = layer.colorOverlayEnabled,
            onCheckedChange = { onUpdateLayer(layer.copy(colorOverlayEnabled = it)) },
            modifier = Modifier.testTag("quick_color_overlay_switch")
        )
    }
    if (layer.colorOverlayEnabled) {
        InspectorColorRow("Color Tint", layer.colorOverlayColor, { onColorPickerRequest("COLOR_OVERLAY") }, "quick_color_overlay_swatch")
        InspectorPropertyLabel("Color Opacity (${(layer.colorOverlayOpacity * 100).roundToInt()}%)")
        InspectorSlider(layer.colorOverlayOpacity, 0f, 1f, { onUpdateLayer(layer.copy(colorOverlayOpacity = it)) })
    }

    // 2. Gradient Overlay
    Row(verticalAlignment = Alignment.CenterVertically) {
        InspectorPropertyLabel("Gradient Overlay", modifier = Modifier.weight(1f))
        Switch(
            checked = layer.gradientOverlayEnabled,
            onCheckedChange = { onUpdateLayer(layer.copy(gradientOverlayEnabled = it)) },
            modifier = Modifier.testTag("quick_gradient_overlay_switch")
        )
    }
    if (layer.gradientOverlayEnabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                FillType.LINEAR_GRADIENT to "Linear",
                FillType.RADIAL_GRADIENT to "Radial",
                FillType.SWEEP_GRADIENT to "Sweep"
            ).forEach { (gType, label) ->
                FilterChip(
                    selected = layer.gradientOverlayType == gType,
                    onClick = { onUpdateLayer(layer.copy(gradientOverlayType = gType)) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        InspectorColorRow("Start Color", layer.gradientOverlayStartColor, { onColorPickerRequest("GRADIENT_OVERLAY_START") }, "quick_grad_overlay_start")
        InspectorColorRow("End Color", layer.gradientOverlayEndColor, { onColorPickerRequest("GRADIENT_OVERLAY_END") }, "quick_grad_overlay_end")
        InspectorPropertyLabel("Angle (${layer.gradientOverlayAngle.roundToInt()}°)")
        InspectorSlider(layer.gradientOverlayAngle, 0f, 360f, { onUpdateLayer(layer.copy(gradientOverlayAngle = it)) })
        InspectorPropertyLabel("Gradient Opacity (${(layer.gradientOverlayOpacity * 100).roundToInt()}%)")
        InspectorSlider(layer.gradientOverlayOpacity, 0f, 1f, { onUpdateLayer(layer.copy(gradientOverlayOpacity = it)) })
    }

    // 3. Pattern Overlay
    Row(verticalAlignment = Alignment.CenterVertically) {
        InspectorPropertyLabel("Pattern Overlay", modifier = Modifier.weight(1f))
        Switch(
            checked = layer.patternOverlayEnabled,
            onCheckedChange = { onUpdateLayer(layer.copy(patternOverlayEnabled = it)) },
            modifier = Modifier.testTag("quick_pattern_overlay_switch")
        )
    }
    if (layer.patternOverlayEnabled) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PatternMotif.entries.forEach { motif ->
                FilterChip(
                    selected = layer.patternOverlayMotif == motif,
                    onClick = { onUpdateLayer(layer.copy(patternOverlayMotif = motif)) },
                    label = { Text(motif.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("quick_pattern_motif_${motif.name.lowercase()}")
                )
            }
        }
        InspectorColorRow("Pattern Color", layer.patternOverlayColor, { onColorPickerRequest("PATTERN_OVERLAY_COLOR") }, "quick_pattern_overlay_color")
        InspectorPropertyLabel("Pattern Scale (${String.format("%.1f", layer.patternOverlayScale)}x)")
        InspectorSlider(layer.patternOverlayScale, 0.35f, 3.0f, { onUpdateLayer(layer.copy(patternOverlayScale = it)) })
        InspectorPropertyLabel("Pattern Opacity (${(layer.patternOverlayOpacity * 100).roundToInt()}%)")
        InspectorSlider(layer.patternOverlayOpacity, 0f, 1f, { onUpdateLayer(layer.copy(patternOverlayOpacity = it)) })
    }
}

@Composable
private fun QuickVectorBlendTray(
    selectedCount: Int,
    onIntent: (EditorIntent) -> Unit
) {
    var steps by remember { mutableFloatStateOf(6f) }
    var curvedSpine by remember { mutableStateOf(false) }

    if (selectedCount < 2) {
        Text(
            text = "Select 2 vector shapes or paths in the Layers panel (Multi-Select) to morph geometry, position, and colors between them.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    InspectorPropertyLabel("Blend Steps (${steps.roundToInt()})")
    InspectorSlider(steps, 1f, 24f, { steps = it })
    Row(verticalAlignment = Alignment.CenterVertically) {
        InspectorPropertyLabel("Curved Arc Spine", modifier = Modifier.weight(1f))
        Switch(checked = curvedSpine, onCheckedChange = { curvedSpine = it })
    }
    FilledTonalButton(
        onClick = { onIntent(EditorIntent.GenerateBlendBetweenSelected(steps.roundToInt(), curvedSpine)) },
        enabled = selectedCount >= 2,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .testTag("quick_generate_vector_blend")
    ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Generate Vector Blend (${steps.roundToInt()} Steps)")
    }
}

@Composable
private fun QuickTrue3DStudioTray(
    layer: DesignLayer,
    gizmo3DActive: Boolean,
    onUpdateLayer: (DesignLayer) -> Unit,
    onColorPickerRequest: (String) -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        InspectorPropertyLabel("Enable True 3D Studio Engine", modifier = Modifier.weight(1f))
        Switch(
            checked = layer.is3DEnabled,
            onCheckedChange = { enabled ->
                onUpdateLayer(layer.copy(is3DEnabled = enabled))
                onIntent(EditorIntent.SetGizmo3DActive(enabled))
            },
            modifier = Modifier.testTag("quick_3d_switch")
        )
    }
    if (layer.is3DEnabled) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.SetGizmo3DActive(!gizmo3DActive)) },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (gizmo3DActive) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                    contentColor = if (gizmo3DActive) colorScheme.onPrimaryContainer else colorScheme.primary
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("quick_3d_gizmo_toggle")
            ) {
                Icon(Icons.Rounded.ViewInAr, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    if (gizmo3DActive) "Hide 3D Trackball" else "3D Trackball Gizmo",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = {
                    onUpdateLayer(layer.copy(rotation3dX = 0f, rotation3dY = 0f, rotation3dZ = 0f))
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("quick_3d_reset_angles")
            ) {
                Text("Reset XYZ", style = MaterialTheme.typography.labelSmall)
            }
        }

        InspectorPropertyLabel("3D Geometry Mode")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Pro3DGeometryMode.entries.forEach { gMode ->
                FilterChip(
                    selected = layer.mode3DType == gMode,
                    onClick = {
                        onUpdateLayer(layer.updateProStyle { copy(mode3DType = gMode) })
                    },
                    label = { Text(gMode.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("quick_3d_geom_${gMode.name.lowercase()}")
                )
            }
        }

        InspectorPropertyLabel("3D Camera View Presets")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Pro3DViewPreset.entries.forEach { preset ->
                val isPresetMatch = kotlin.math.abs(layer.rotation3dX - preset.rotX) < 1f &&
                    kotlin.math.abs(layer.rotation3dY - preset.rotY) < 1f &&
                    kotlin.math.abs(layer.rotation3dZ - preset.rotZ) < 1f
                FilterChip(
                    selected = isPresetMatch,
                    onClick = { onIntent(EditorIntent.Apply3DViewPreset(preset)) },
                    label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("quick_3d_preset_${preset.name.lowercase()}")
                )
            }
        }

        InspectorPropertyLabel("X-Axis Pitch (${layer.rotation3dX.roundToInt()}°)")
        InspectorSlider(layer.rotation3dX, -180f, 180f, { onUpdateLayer(layer.copy(rotation3dX = it)) })
        InspectorPropertyLabel("Y-Axis Yaw (${layer.rotation3dY.roundToInt()}°)")
        InspectorSlider(layer.rotation3dY, -180f, 180f, { onUpdateLayer(layer.copy(rotation3dY = it)) })
        InspectorPropertyLabel("Z-Axis Roll (${layer.rotation3dZ.roundToInt()}°)")
        InspectorSlider(layer.rotation3dZ, -180f, 180f, { onUpdateLayer(layer.copy(rotation3dZ = it)) })

        when (layer.mode3DType) {
            Pro3DGeometryMode.EXTRUDE -> {
                InspectorPropertyLabel("Extrusion Depth (${layer.depth3D.roundToInt()}px)")
                InspectorSlider(layer.depth3D, 2f, 180f, { onUpdateLayer(layer.copy(depth3D = it)) })
                InspectorPropertyLabel("Bevel Profile")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Pro3DBevelStyle.entries.forEach { bStyle ->
                        FilterChip(
                            selected = layer.bevel3DStyle == bStyle,
                            onClick = { onUpdateLayer(layer.updateProStyle { copy(bevel3DStyle = bStyle) }) },
                            label = { Text(bStyle.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("quick_3d_bevel_${bStyle.name.lowercase()}")
                        )
                    }
                }
                if (layer.bevel3DStyle != Pro3DBevelStyle.NONE) {
                    InspectorPropertyLabel("Bevel Size (${layer.bevel3DSize.roundToInt()}px)")
                    InspectorSlider(
                        value = layer.bevel3DSize,
                        min = 0f,
                        max = 24f,
                        onValueChange = { sz -> onUpdateLayer(layer.updateProStyle { copy(bevel3DSize = sz) }) }
                    )
                }
            }
            Pro3DGeometryMode.INFLATE_BALLOON -> {
                InspectorPropertyLabel("Balloon Inflate Volume (${(layer.inflateVolume * 100).roundToInt()}%)")
                InspectorSlider(
                    value = layer.inflateVolume,
                    min = 0.1f,
                    max = 2.0f,
                    onValueChange = { vol -> onUpdateLayer(layer.updateProStyle { copy(inflateVolume = vol) }) }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0.5f to "Soft", 1.0f to "Plump", 1.5f to "Balloon", 2.0f to "Mega").forEach { (preset, lbl) ->
                        FilterChip(
                            selected = kotlin.math.abs(layer.inflateVolume - preset) < 0.08f,
                            onClick = { onUpdateLayer(layer.updateProStyle { copy(inflateVolume = preset) }) },
                            label = { Text("$lbl ${(preset * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("quick_3d_inflate_preset_${(preset * 100).roundToInt()}")
                        )
                    }
                }
                InspectorPropertyLabel("Pillow Thickness (${layer.depth3D.roundToInt()}px)")
                InspectorSlider(layer.depth3D, 4f, 140f, { onUpdateLayer(layer.copy(depth3D = it)) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InspectorPropertyLabel("Inflate Both Sides (Full 3D Pillow)", modifier = Modifier.weight(1f))
                    Switch(
                        checked = layer.inflateBothSides,
                        onCheckedChange = { both -> onUpdateLayer(layer.updateProStyle { copy(inflateBothSides = both) }) },
                        modifier = Modifier.testTag("quick_3d_inflate_both_sides")
                    )
                }
            }
            Pro3DGeometryMode.REVOLVE_LATHE -> {
                InspectorPropertyLabel("Revolve Axis Side")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Pro3DRevolveAxisSide.entries.forEach { side ->
                        FilterChip(
                            selected = layer.revolveAxisSide == side,
                            onClick = { onUpdateLayer(layer.updateProStyle { copy(revolveAxisSide = side) }) },
                            label = { Text(side.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("quick_3d_axis_${side.name.lowercase()}")
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        InspectorPropertyLabel("Sweep (${layer.revolveSweepDeg.roundToInt()}°)")
                        InspectorSlider(
                            value = layer.revolveSweepDeg,
                            min = 30f,
                            max = 360f,
                            onValueChange = { sw -> onUpdateLayer(layer.updateProStyle { copy(revolveSweepDeg = sw) }) }
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        InspectorPropertyLabel("Axis Offset (${layer.revolveAxisOffsetPx.roundToInt()}px)")
                        InspectorSlider(
                            value = layer.revolveAxisOffsetPx,
                            min = -120f,
                            max = 140f,
                            onValueChange = { ax -> onUpdateLayer(layer.updateProStyle { copy(revolveAxisOffsetPx = ax) }) }
                        )
                    }
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        InspectorPropertyLabel("Perspective Camera FOV (${(layer.perspective3DFov * 100).roundToInt()}%)")
        InspectorSlider(
            value = layer.perspective3DFov,
            min = 0f,
            max = 1f,
            onValueChange = { fov -> onUpdateLayer(layer.updateProStyle { copy(perspective3DFov = fov) }) }
        )

        InspectorPropertyLabel("Physically Based 3D Material")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Pro3DMaterialPreset.entries.forEach { mat ->
                FilterChip(
                    selected = layer.material3DType == mat,
                    onClick = {
                        onUpdateLayer(layer.updateProStyle { copy(material3DType = mat) })
                    },
                    label = { Text(mat.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("quick_3d_mat_${mat.name.lowercase()}")
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Roughness (${(layer.materialRoughness * 100).roundToInt()}%)")
                InspectorSlider(
                    value = layer.materialRoughness,
                    min = 0.05f,
                    max = 1f,
                    onValueChange = { r -> onUpdateLayer(layer.updateProStyle { copy(materialRoughness = r) }) }
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Metallic (${(layer.materialMetallic * 100).roundToInt()}%)")
                InspectorSlider(
                    value = layer.materialMetallic,
                    min = 0f,
                    max = 1f,
                    onValueChange = { m -> onUpdateLayer(layer.updateProStyle { copy(materialMetallic = m) }) }
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Light Azimuth (${layer.extrusionLightAngle.roundToInt()}°)")
                InspectorSlider(layer.extrusionLightAngle, 0f, 360f, { onUpdateLayer(layer.copy(extrusionLightAngle = it)) })
            }
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Light Height (${layer.light3DElevation.roundToInt()}°)")
                InspectorSlider(
                    value = layer.light3DElevation,
                    min = 5f,
                    max = 85f,
                    onValueChange = { el -> onUpdateLayer(layer.updateProStyle { copy(light3DElevation = el) }) }
                )
            }
        }
        InspectorPropertyLabel("Ambient Light (${(layer.ambient3DIntensity * 100).roundToInt()}%)")
        InspectorSlider(
            value = layer.ambient3DIntensity,
            min = 0.05f,
            max = 0.9f,
            onValueChange = { amb -> onUpdateLayer(layer.updateProStyle { copy(ambient3DIntensity = amb) }) }
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Auto Shade from Fill", modifier = Modifier.weight(1f))
            Switch(
                checked = layer.extrusionAutoColor,
                onCheckedChange = { onUpdateLayer(layer.copy(extrusionAutoColor = it)) }
            )
        }
        if (!layer.extrusionAutoColor) {
            InspectorColorRow("3D Side Color", layer.color3D, { onColorPickerRequest("COLOR_3D") }, "quick_3d_color")
            Row(verticalAlignment = Alignment.CenterVertically) {
                InspectorPropertyLabel("Gradient Depth", modifier = Modifier.weight(1f))
                Switch(
                    checked = layer.extrusionUseGradient,
                    onCheckedChange = { onUpdateLayer(layer.copy(extrusionUseGradient = it)) }
                )
            }
            if (layer.extrusionUseGradient) {
                InspectorColorRow("Depth End Color", layer.extrusionColorEnd, { onColorPickerRequest("COLOR_3D_END") }, "quick_3d_end_color")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Cast 3D Ground Shadow", modifier = Modifier.weight(1f))
            Switch(
                checked = layer.shadow3DEnabled,
                onCheckedChange = { onUpdateLayer(layer.copy(shadow3DEnabled = it)) },
                modifier = Modifier.testTag("quick_3d_cast_shadow_switch")
            )
        }
    }
}



