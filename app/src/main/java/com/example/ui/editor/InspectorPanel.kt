package com.example.ui.editor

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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.ui.theme.MonoFontFamily
import java.io.File
import kotlin.math.roundToInt

private enum class InspectorTab { LAYOUT, STYLE, FX, CONTEXTUAL }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InspectorPanel(
    selectedLayer: DesignLayer?,
    recentColors: List<Int>,
    onUpdate: (DesignLayer) -> Unit,
    onColorPickerRequest: (String) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    artboardWidth: Float = 800f,
    artboardHeight: Float = 800f,
    artboardColor: Int = 0xFFFFFFFF.toInt(),
    artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    artboardGradientAngle: Float = 135f,
    artboardImageUri: String? = null,
    projectName: String = "Untitled Artwork",
    clipboardCount: Int = 0,
    selectedCount: Int = if (selectedLayer != null) 1 else 0,
    nudgeStepPx: Float = 4f,
    perspectiveEditMode: Boolean = false,
    activeGradientStopIndex: Int = 0,
    copiedStyle: GraphicStyleData? = null,
    savedStyles: List<GraphicStylePreset> = builtInGraphicStyles(),
    allLayers: List<DesignLayer> = emptyList(),
    symbols: List<SymbolDefinition> = emptyList(),
    bezierMaskEditMode: Boolean = false,
    textStylePresets: List<TextStylePreset> = TextStylePreset.builtInPixelLabStyles(),
    gradientHandleEditMode: Boolean = false,
    cropEditMode: Boolean = false,
    selectedMeshNodeIndex: Int = 0,
    onOpenRepeatDialog: () -> Unit = {},
    onPickPhotoTexture: () -> Unit = {},
    onPickArtboardPhoto: () -> Unit = {},
    onCaptureArtboardCamera: () -> Unit = {},
    customFontRevision: Int = 0,
    onImportCustomFont: () -> Unit = {},
    onDeleteCustomFont: (String) -> Unit = {},
    beforeAfterSplitEnabled: Boolean = false,
    bgCutoutBrushMode: CutoutBrushMode = CutoutBrushMode.NONE,
    bgCutoutBrushSize: Float = 28f,
    bgCutoutKeepStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    bgCutoutRemoveStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    puppetWarpEditMode: Boolean = false,
    selectedPuppetPinId: String? = null,
    freeformGradientEditMode: Boolean = false,
    selectedFreeformPinIndex: Int = 0,
    intertwineWeaveMode: IntertwineInputMode = IntertwineInputMode.OFF,
    intertwineTapRadius: Float = 44f,
    onOpenBrushStudio: () -> Unit = {},
    onOpenPatternMaker: () -> Unit = {},
    gizmo3DActive: Boolean = false,
    showHeader: Boolean = true,
    onIntent: (EditorIntent) -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()

    if (selectedLayer == null) {
        ArtboardInspector(
            projectName = projectName,
            artboardWidth = artboardWidth,
            artboardHeight = artboardHeight,
            artboardColor = artboardColor,
            artboardBgType = artboardBgType,
            artboardColorEnd = artboardColorEnd,
            artboardGradientAngle = artboardGradientAngle,
            artboardImageUri = artboardImageUri,
            clipboardCount = clipboardCount,
            onColorPickerRequest = onColorPickerRequest,
            onPickArtboardPhoto = onPickArtboardPhoto,
            onCaptureArtboardCamera = onCaptureArtboardCamera,
            onIntent = onIntent,
            modifier = modifier.verticalScroll(scrollState)
        )
        return
    }

    var activeTab by remember(selectedLayer.id) {
        mutableStateOf(if (selectedLayer.type == LayerType.ADJUSTMENT) InspectorTab.FX else InspectorTab.LAYOUT)
    }
    var showRenameDialog by remember { mutableStateOf(false) }

    val contextualTabLabel = when (selectedLayer.type) {
        LayerType.TEXT -> "Type"
        LayerType.IMAGE -> "Crop"
        LayerType.PATH -> "Path"
        LayerType.GROUP -> "Group"
        LayerType.ADJUSTMENT -> "Grade"
        else -> "Shape"
    }

    val accordionController = remember(selectedLayer.id, activeTab) {
        InspectorAccordionController(initialExpandedTitle = null)
    }

    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(horizontal = 12.dp, vertical = if (showHeader) 10.dp else 6.dp)
            .testTag("inspector_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showHeader) {
            // Compact Layer Header with Inline Rename Trigger & Quick Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = selectedLayer.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = colorScheme.primaryContainer,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = selectedLayer.type.name.replace("_", " "),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                IconButton(
                    onClick = { showRenameDialog = true },
                    modifier = Modifier.size(48.dp).testTag("inspector_rename_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DriveFileRenameOutline,
                        contentDescription = "Rename Layer",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Connected Quick Action Bar: Copy / Duplicate / Delete (+ Rename when embedded)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.CopySelected) },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colorScheme.surfaceContainerHigh,
                    contentColor = colorScheme.onSurface
                ),
                border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                shape = ButtonGroupDefaults.connectedLeadingButtonShape,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("inspector_copy_button"),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Copy", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            }
            FilledTonalButton(
                onClick = onDuplicate,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colorScheme.surfaceContainerHigh,
                    contentColor = colorScheme.onSurface
                ),
                border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("inspector_duplicate_button"),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Rounded.ControlPointDuplicate, contentDescription = "Duplicate", modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Dup", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            }
            FilledTonalButton(
                onClick = onDelete,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colorScheme.errorContainer.copy(alpha = 0.45f),
                    contentColor = colorScheme.error
                ),
                border = BorderStroke(0.75.dp, colorScheme.error.copy(alpha = 0.25f)),
                shape = ButtonGroupDefaults.connectedTrailingButtonShape,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("inspector_delete_button"),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete", modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Del", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            }
            if (!showHeader) {
                Spacer(modifier = Modifier.width(4.dp))
                FilledTonalIconButton(
                    onClick = { showRenameDialog = true },
                    modifier = Modifier.size(48.dp).testTag("inspector_rename_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DriveFileRenameOutline,
                        contentDescription = "Rename Layer",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Custom Brush & Seamless Pattern Status Cards (visible whenever active on selected layer, plus quick launch)
        if (selectedLayer.vectorBrushMode != VectorBrushMode.NONE || selectedLayer.customPatternEnabled) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (selectedLayer.vectorBrushMode != VectorBrushMode.NONE) {
                    Surface(
                        color = colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inspector_custom_brush_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Brush,
                                contentDescription = null,
                                tint = colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Custom Brush: ${selectedLayer.vectorBrushMotif.label}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Spacing ${selectedLayer.vectorBrushSpacing.toInt()}px · Pressure ${(selectedLayer.vectorBrushPressureSize * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                )
                            }
                            TextButton(
                                onClick = onOpenBrushStudio,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("inspector_edit_brush_button")
                            ) {
                                Text("Edit", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { onIntent(EditorIntent.ClearCustomBrushFromSelected) },
                                modifier = Modifier.size(48.dp).testTag("inspector_clear_brush_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear Custom Brush", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                if (selectedLayer.customPatternEnabled) {
                    Surface(
                        color = colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inspector_custom_pattern_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesomeMosaic,
                                contentDescription = null,
                                tint = colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Seamless Pattern: ${selectedLayer.customPatternLayout.label}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onTertiaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Scale ${String.format("%.2f", selectedLayer.customPatternScale)}x · Rot ${selectedLayer.customPatternRotation.toInt()}°",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                                )
                            }
                            TextButton(
                                onClick = onOpenPatternMaker,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("inspector_edit_pattern_button")
                            ) {
                                Text("Edit", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { onIntent(EditorIntent.ClearCustomPatternFromSelected) },
                                modifier = Modifier.size(48.dp).testTag("inspector_clear_pattern_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear Pattern Fill", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Material 3 Expressive Tabbed Category Switcher
        ExpressiveConnectedToggleGroup(
            options = listOf(
                InspectorTab.LAYOUT,
                InspectorTab.STYLE,
                InspectorTab.FX,
                InspectorTab.CONTEXTUAL
            ),
            selectedOption = activeTab,
            onSelect = { activeTab = it },
            labelProvider = { tab ->
                when (tab) {
                    InspectorTab.LAYOUT -> "Layout"
                    InspectorTab.STYLE -> "Style"
                    InspectorTab.FX -> "FX"
                    InspectorTab.CONTEXTUAL -> contextualTabLabel
                }
            },
            testTagPrefix = "inspector_tab"
        )

        // Active Tab Body wrapped in Single-Accordion Provider
        CompositionLocalProvider(LocalInspectorAccordion provides accordionController) {
            when (activeTab) {
                InspectorTab.LAYOUT -> LayoutTabContent(
                    selectedLayer = selectedLayer,
                    selectedCount = selectedCount,
                    artboardWidth = artboardWidth,
                    artboardHeight = artboardHeight,
                    nudgeStepPx = nudgeStepPx,
                    symbols = symbols,
                    onOpenRepeatDialog = onOpenRepeatDialog,
                    onUpdate = onUpdate,
                    onIntent = onIntent
                )
                InspectorTab.STYLE -> StyleTabContent(
                    selectedLayer = selectedLayer,
                    allLayers = allLayers,
                    activeGradientStopIndex = activeGradientStopIndex,
                    copiedStyle = copiedStyle,
                    savedStyles = savedStyles,
                    gradientHandleEditMode = gradientHandleEditMode,
                    selectedMeshNodeIndex = selectedMeshNodeIndex,
                    freeformGradientEditMode = freeformGradientEditMode,
                    selectedFreeformPinIndex = selectedFreeformPinIndex,
                    onUpdate = onUpdate,
                    onColorPickerRequest = onColorPickerRequest,
                    onPickPhotoTexture = onPickPhotoTexture,
                    onIntent = onIntent
                )
                InspectorTab.FX -> EffectsTabContent(
                    selectedLayer = selectedLayer,
                    allLayers = allLayers,
                    perspectiveEditMode = perspectiveEditMode,
                    bezierMaskEditMode = bezierMaskEditMode,
                    beforeAfterSplitEnabled = beforeAfterSplitEnabled,
                    gizmo3DActive = gizmo3DActive,
                    onUpdate = onUpdate,
                    onColorPickerRequest = onColorPickerRequest,
                    onIntent = onIntent
                )
                InspectorTab.CONTEXTUAL -> ContextualTabContent(
                    selectedLayer = selectedLayer,
                    allLayers = allLayers,
                    textStylePresets = textStylePresets,
                    cropEditMode = cropEditMode,
                    customFontRevision = customFontRevision,
                    onImportCustomFont = onImportCustomFont,
                    onDeleteCustomFont = onDeleteCustomFont,
                    bgCutoutBrushMode = bgCutoutBrushMode,
                    bgCutoutBrushSize = bgCutoutBrushSize,
                    bgCutoutKeepStrokes = bgCutoutKeepStrokes,
                    bgCutoutRemoveStrokes = bgCutoutRemoveStrokes,
                    puppetWarpEditMode = puppetWarpEditMode,
                    selectedPuppetPinId = selectedPuppetPinId,
                    intertwineWeaveMode = intertwineWeaveMode,
                    intertwineTapRadius = intertwineTapRadius,
                    onUpdate = onUpdate,
                    onColorPickerRequest = onColorPickerRequest,
                    onIntent = onIntent
                )
            }
        }
    }

    if (showRenameDialog) {
        var draftName by remember(selectedLayer.id) { mutableStateOf(selectedLayer.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = com.example.ui.theme.LocalHyperColors.current.cardSurface,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Rename Layer") },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    label = { Text("Layer Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onIntent(EditorIntent.RenameLayer(selectedLayer.id, draftName))
                        showRenameDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun LayoutTabContent(
    selectedLayer: DesignLayer,
    selectedCount: Int,
    artboardWidth: Float,
    artboardHeight: Float,
    nudgeStepPx: Float,
    symbols: List<SymbolDefinition>,
    onOpenRepeatDialog: () -> Unit,
    onUpdate: (DesignLayer) -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var blendSteps by remember { mutableStateOf(6f) }
    var blendCurvedSpine by remember { mutableStateOf(false) }
    var showSaveSymbolDialog by remember { mutableStateOf(false) }

    InspectorCardSection(title = "Precision Position D-Pad", initiallyExpanded = false) {
        PositionDPadPanel(
            layer = selectedLayer,
            nudgeStepPx = nudgeStepPx,
            onNudge = { dx, dy -> onIntent(EditorIntent.NudgeSelected(dx, dy)) },
            onStepChange = { onIntent(EditorIntent.SetNudgeStep(it)) }
        )
    }

    InspectorCardSection(title = "Position & Dimensions") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("X Position")
                InspectorNumberInput(
                    value = selectedLayer.x,
                    onValueChange = { onUpdate(selectedLayer.copy(x = it)) }
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Y Position")
                InspectorNumberInput(
                    value = selectedLayer.y,
                    onValueChange = { onUpdate(selectedLayer.copy(y = it)) }
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Width")
                InspectorNumberInput(
                    value = selectedLayer.width,
                    onValueChange = { newW ->
                        val clampedW = newW.coerceAtLeast(8f)
                        val targetH = if (selectedLayer.aspectLocked && selectedLayer.width > 0f) {
                            (clampedW * (selectedLayer.height / selectedLayer.width)).coerceAtLeast(8f)
                        } else {
                            selectedLayer.height
                        }
                        onIntent(
                            EditorIntent.ResizeLayerDimensions(
                                layerId = selectedLayer.id,
                                targetWidth = clampedW,
                                targetHeight = targetH,
                                anchorCenter = false
                            )
                        )
                    }
                )
            }
            FilledTonalIconButton(
                onClick = {
                    onUpdate(selectedLayer.copy(aspectLocked = !selectedLayer.aspectLocked))
                },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (selectedLayer.aspectLocked) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                    contentColor = if (selectedLayer.aspectLocked) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("inspector_aspect_lock_chain_button")
            ) {
                Icon(
                    imageVector = if (selectedLayer.aspectLocked) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                    contentDescription = if (selectedLayer.aspectLocked) "Unlock Aspect Ratio" else "Lock Aspect Ratio",
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Height")
                InspectorNumberInput(
                    value = selectedLayer.height,
                    onValueChange = { newH ->
                        val clampedH = newH.coerceAtLeast(8f)
                        val targetW = if (selectedLayer.aspectLocked && selectedLayer.height > 0f) {
                            (clampedH * (selectedLayer.width / selectedLayer.height)).coerceAtLeast(8f)
                        } else {
                            selectedLayer.width
                        }
                        onIntent(
                            EditorIntent.ResizeLayerDimensions(
                                layerId = selectedLayer.id,
                                targetWidth = targetW,
                                targetHeight = clampedH,
                                anchorCenter = false
                            )
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        InspectorPropertyLabel("Rotation (${selectedLayer.rotation.roundToInt()}°)")
        InspectorSlider(
            value = selectedLayer.rotation,
            min = 0f,
            max = 360f,
            onValueChange = { onUpdate(selectedLayer.copy(rotation = it)) }
        )

        Spacer(modifier = Modifier.height(6.dp))
        InspectorPropertyLabel("Opacity (${(selectedLayer.opacity * 100).roundToInt()}%)")
        InspectorSlider(
            value = selectedLayer.opacity,
            min = 0f,
            max = 1f,
            onValueChange = { onUpdate(selectedLayer.copy(opacity = it)) }
        )

        Spacer(modifier = Modifier.height(8.dp))
        val hyperSwitchColors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = colorScheme.primary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = colorScheme.surfaceVariant,
            uncheckedBorderColor = Color.Transparent
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel(
                    if (selectedLayer.aspectLocked) "Aspect Ratio: Locked (Proportional)" else "Aspect Ratio: Unlocked (Free Stretch)"
                )
                Text(
                    text = if (selectedLayer.aspectLocked) "Corner handles preserve width/height ratio" else "Corner handles stretch width and height freely",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = selectedLayer.aspectLocked,
                onCheckedChange = { onUpdate(selectedLayer.copy(aspectLocked = it)) },
                colors = hyperSwitchColors,
                modifier = Modifier.testTag("inspector_aspect_lock_switch")
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Clip to Layer Below (↳)")
                Text(
                    text = "Masks this layer inside the base layer below",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = selectedLayer.clipToBelow,
                onCheckedChange = { onIntent(EditorIntent.ToggleClipToBelow(selectedLayer.id)) },
                colors = hyperSwitchColors,
                modifier = Modifier.testTag("inspector_clip_to_below_switch")
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Base Clipping Mask")
                Text(
                    text = "Clips the layer directly above to this layer",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = selectedLayer.isClippingMask,
                onCheckedChange = { onIntent(EditorIntent.ToggleClippingMask(selectedLayer.id)) },
                colors = hyperSwitchColors,
                modifier = Modifier.testTag("inspector_clipping_mask_switch")
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        InspectorPropertyLabel("Track Matte Mode (${selectedLayer.clippingMatteMode.label})")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ClippingMatteMode.entries.forEach { mode ->
                FilterChip(
                    selected = selectedLayer.clippingMatteMode == mode,
                    onClick = { onIntent(EditorIntent.SetClippingMatteMode(selectedLayer.id, mode)) },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("inspector_matte_mode_${mode.name}")
                )
            }
        }
        if (selectedCount >= 2) {
            Spacer(modifier = Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.MakeClippingMaskGroup) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .testTag("inspector_make_clipping_mask_group")
            ) {
                Icon(Icons.Rounded.SubdirectoryArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Make Clipping Mask (Top Object Clips Selection)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
    }

    InspectorCardSection(title = "Flip & Transform") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.FlipSelected(horizontal = true)) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .testTag("inspector_flip_h")
            ) {
                Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Flip H", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.FlipSelected(horizontal = false)) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .testTag("inspector_flip_v")
            ) {
                Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Flip V", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        FilledTonalButton(
            onClick = onOpenRepeatDialog,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("inspector_repeat_button")
        ) {
            Icon(Icons.Rounded.AutoAwesomeMotion, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Repeat Object (Radial / Grid / Step)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }

    InspectorCardSection(title = if (selectedCount >= 2) "Multi-Layer Align & Distribute ($selectedCount)" else "Artboard Alignment") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val alignActions = listOf(
                Triple(Icons.AutoMirrored.Rounded.AlignHorizontalLeft, "Align Left", LayerAlignment.LEFT),
                Triple(Icons.Rounded.AlignHorizontalCenter, "Center Horizontally", LayerAlignment.CENTER_H),
                Triple(Icons.AutoMirrored.Rounded.AlignHorizontalRight, "Align Right", LayerAlignment.RIGHT),
                Triple(Icons.Rounded.AlignVerticalTop, "Align Top", LayerAlignment.TOP),
                Triple(Icons.Rounded.AlignVerticalCenter, "Center Vertically", LayerAlignment.MIDDLE_V),
                Triple(Icons.Rounded.AlignVerticalBottom, "Align Bottom", LayerAlignment.BOTTOM)
            )
            alignActions.forEach { (icon, desc, alignment) ->
                FilledTonalIconButton(
                    onClick = { onIntent(EditorIntent.AlignSelected(alignment)) },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colorScheme.surfaceContainerHigh,
                        contentColor = colorScheme.primary
                    ),
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("inspector_align_${alignment.name.lowercase()}")
                ) {
                    Icon(icon, contentDescription = desc, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (selectedCount >= 2) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onIntent(EditorIntent.DistributeSelected(horizontal = true)) },
                    enabled = selectedCount >= 3,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .testTag("inspector_distribute_h")
                ) {
                    Text("Distribute H", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = { onIntent(EditorIntent.DistributeSelected(horizontal = false)) },
                    enabled = selectedCount >= 3,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .testTag("inspector_distribute_v")
                ) {
                    Text("Distribute V", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }

    // PixelLab 1:1 Relative Size (% of Artboard)
    val relW = ((selectedLayer.width / artboardWidth.coerceAtLeast(1f)) * 100f).coerceIn(5f, 100f)
    val relH = ((selectedLayer.height / artboardHeight.coerceAtLeast(1f)) * 100f).coerceIn(5f, 100f)
    InspectorCardSection(title = "Relative Size (% of Artboard)", initiallyExpanded = false) {
        InspectorPropertyLabel("Width (${relW.roundToInt()}%)")
        InspectorSlider(
            value = relW,
            min = 5f,
            max = 100f,
            onValueChange = { onIntent(EditorIntent.ApplyRelativeSize(widthPercent = it)) }
        )
        InspectorPropertyLabel("Height (${relH.roundToInt()}%)")
        InspectorSlider(
            value = relH,
            min = 5f,
            max = 100f,
            onValueChange = { onIntent(EditorIntent.ApplyRelativeSize(heightPercent = it)) }
        )
    }

    // Illustrator Object Blend Tool (Shape & Color Morphing)
    if (selectedCount >= 2) {
        InspectorCardSection(title = "Object Blend (Shape & Color Morph)", initiallyExpanded = false) {
            InspectorPropertyLabel("Blend Steps (${blendSteps.roundToInt()})")
            InspectorSlider(
                value = blendSteps,
                min = 2f,
                max = 24f,
                onValueChange = { blendSteps = it }
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                InspectorPropertyLabel("Curved Arc Spine", modifier = Modifier.weight(1f))
                Switch(
                    checked = blendCurvedSpine,
                    onCheckedChange = { blendCurvedSpine = it }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            FilledTonalButton(
                onClick = {
                    onIntent(EditorIntent.GenerateBlendBetweenSelected(blendSteps.roundToInt(), blendCurvedSpine))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("inspector_blend_generate")
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Generate Blend (${blendSteps.roundToInt()} Steps)", fontWeight = FontWeight.Bold)
            }
        }

        InspectorCardSection(title = "Live Non-Destructive Pathfinder Group", initiallyExpanded = false) {
            Text(
                text = "Combine selected layers into a live compound shape while keeping child layers editable.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LiveBooleanOperation.entries.filter { it != LiveBooleanOperation.NONE }.forEach { op ->
                    FilledTonalButton(
                        onClick = { onIntent(EditorIntent.CreateOrUpdateLiveBooleanGroup(op)) },
                        modifier = Modifier.testTag("inspector_live_boolean_${op.name.lowercase()}")
                    ) {
                        Text(op.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Illustrator Reusable Live Symbols
    InspectorCardSection(
        title = "Reusable Live Symbols (${symbols.size})",
        initiallyExpanded = selectedLayer.symbolMasterId != null || symbols.isNotEmpty()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = { showSaveSymbolDialog = true },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .testTag("inspector_make_symbol_button"),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Icon(Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Make Symbol", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
            if (selectedLayer.symbolMasterId != null) {
                FilledTonalButton(
                    onClick = { onIntent(EditorIntent.SyncSymbolMasterFromSelected) },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colorScheme.tertiaryContainer,
                        contentColor = colorScheme.onTertiaryContainer
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("inspector_sync_symbol_button"),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sync All", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (selectedLayer.symbolMasterId != null) {
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = { onIntent(EditorIntent.BreakSymbolLink) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .testTag("inspector_break_symbol_button")
            ) {
                Text("Break Symbol Link", style = MaterialTheme.typography.labelSmall)
            }
        }
        if (symbols.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorPropertyLabel("Tap to Place Instance")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                symbols.forEach { sym ->
                    InputChip(
                        selected = selectedLayer.symbolMasterId == sym.id,
                        onClick = { onIntent(EditorIntent.PlaceSymbolInstance(sym.id)) },
                        label = { Text(sym.name, style = MaterialTheme.typography.labelSmall) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Delete symbol",
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onIntent(EditorIntent.DeleteSymbol(sym.id)) }
                            )
                        },
                        modifier = Modifier.testTag("symbol_chip_${sym.id}")
                    )
                }
            }
        }
    }

    if (showSaveSymbolDialog) {
        var symName by remember { mutableStateOf(selectedLayer.name) }
        AlertDialog(
            onDismissRequest = { showSaveSymbolDialog = false },
            containerColor = com.example.ui.theme.LocalHyperColors.current.cardSurface,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Create Reusable Symbol") },
            text = {
                OutlinedTextField(
                    value = symName,
                    onValueChange = { symName = it },
                    label = { Text("Symbol Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onIntent(EditorIntent.CreateSymbolFromSelection(symName.trim().ifEmpty { "Symbol ${symbols.size + 1}" }))
                        showSaveSymbolDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveSymbolDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StyleTabContent(
    selectedLayer: DesignLayer,
    allLayers: List<DesignLayer>,
    activeGradientStopIndex: Int,
    copiedStyle: GraphicStyleData?,
    savedStyles: List<GraphicStylePreset>,
    gradientHandleEditMode: Boolean,
    selectedMeshNodeIndex: Int = 0,
    freeformGradientEditMode: Boolean = false,
    selectedFreeformPinIndex: Int = 0,
    onUpdate: (DesignLayer) -> Unit,
    onColorPickerRequest: (String) -> Unit,
    onPickPhotoTexture: () -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var showSaveStyleDialog by remember { mutableStateOf(false) }

    fun formatEnumLabel(name: String): String =
        name.split("_").joinToString(" ") { part ->
            part.lowercase().replaceFirstChar { ch -> ch.uppercase() }
        }

    InspectorCardSection(title = "Compositing & Blend Mode") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Clip to Layer Below (↳)")
                Text(
                    text = "Clip inside the base layer below",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = selectedLayer.clipToBelow,
                onCheckedChange = { onIntent(EditorIntent.ToggleClipToBelow(selectedLayer.id)) }
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Base Clipping Mask")
                Text(
                    text = "Use this layer to mask the layer above",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = selectedLayer.isClippingMask,
                onCheckedChange = { onIntent(EditorIntent.ToggleClippingMask(selectedLayer.id)) }
            )
        }
        InspectorDropdown(
            label = "Track Matte Mode",
            selectedLabel = selectedLayer.clippingMatteMode.label,
            options = ClippingMatteMode.entries.map { it to it.label },
            onSelect = { onIntent(EditorIntent.SetClippingMatteMode(selectedLayer.id, it)) },
            testTagPrefix = "inspector_style_matte_dropdown"
        )
        Spacer(modifier = Modifier.height(8.dp))
        InspectorDropdown(
            label = "Layer Blend Mode (${CustomBlendMode.entries.size} Modes)",
            selectedLabel = formatEnumLabel(selectedLayer.blendMode.name),
            options = CustomBlendMode.entries.map {
                it to formatEnumLabel(it.name)
            },
            onSelect = { onUpdate(selectedLayer.copy(blendMode = it)) },
            testTagPrefix = "inspector_blend_mode_dropdown"
        )
    }

    InspectorCardSection(title = "Fill & Multi-Stop Gradient") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Enable Fill", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.fillEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(fillEnabled = it)) }
            )
        }

        if (selectedLayer.fillEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorDropdown(
                label = "Fill Style",
                selectedLabel = when (selectedLayer.fillType) {
                    FillType.SOLID -> "Solid Color"
                    FillType.LINEAR_GRADIENT -> "Linear Gradient"
                    FillType.RADIAL_GRADIENT -> "Radial Gradient"
                    FillType.SWEEP_GRADIENT -> "Sweep (Conic) Gradient"
                    FillType.TEXTURE -> "Texture Fill"
                    FillType.MESH_GRADIENT -> "2D Gradient Mesh"
                    FillType.PATTERN -> "Seamless Pattern Tile"
                },
                options = listOf(
                    FillType.SOLID to "Solid Color",
                    FillType.LINEAR_GRADIENT to "Linear Gradient",
                    FillType.RADIAL_GRADIENT to "Radial Gradient",
                    FillType.SWEEP_GRADIENT to "Sweep (Conic) Gradient",
                    FillType.MESH_GRADIENT to "2D Gradient Mesh",
                    FillType.PATTERN to "Seamless Pattern Tile",
                    FillType.TEXTURE to "Texture Fill"
                ),
                onSelect = { newType ->
                    val nextStops = if ((newType == FillType.LINEAR_GRADIENT || newType == FillType.RADIAL_GRADIENT || newType == FillType.SWEEP_GRADIENT) && selectedLayer.gradientStops.size < 2) {
                        effectiveGradientStops(selectedLayer)
                    } else selectedLayer.gradientStops
                    val nextMesh = if (newType == FillType.MESH_GRADIENT && selectedLayer.meshGradient == null) {
                        MeshGradientData()
                    } else selectedLayer.meshGradient
                    val nextPattern = if (newType == FillType.PATTERN && selectedLayer.patternFill == null) {
                        PatternFillData(foregroundColor = selectedLayer.fillColor)
                    } else selectedLayer.patternFill
                    onUpdate(
                        selectedLayer.copy(
                            fillType = newType,
                            gradientStops = nextStops,
                            meshGradient = nextMesh,
                            patternFill = nextPattern
                        )
                    )
                },
                testTagPrefix = "inspector_fill_type_dropdown"
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (selectedLayer.fillType == FillType.TEXTURE) {
                FilledTonalButton(
                    onClick = onPickPhotoTexture,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("inspector_pick_photo_texture")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (selectedLayer.textureType == "image" && !selectedLayer.textureImageUri.isNullOrEmpty()) {
                            "Replace Photo Texture"
                        } else {
                            "Pick Photo Texture"
                        }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                InspectorDropdown(
                    label = "Texture Pattern",
                    selectedLabel = if (selectedLayer.textureType == "image") "CUSTOM PHOTO" else selectedLayer.textureType.replace("_", " ").uppercase(),
                    options = listOf("stripes", "grid", "dots", "chevron", "carbon_fiber").map {
                        it to it.replace("_", " ").uppercase()
                    },
                    onSelect = { onUpdate(selectedLayer.copy(textureType = it)) },
                    testTagPrefix = "inspector_texture_dropdown"
                )
                Spacer(modifier = Modifier.height(8.dp))
                InspectorPropertyLabel("Texture Scale (${String.format("%.1f", selectedLayer.textureScale)}x)")
                InspectorSlider(
                    value = selectedLayer.textureScale,
                    min = 0.2f,
                    max = 4.0f,
                    onValueChange = { onUpdate(selectedLayer.copy(textureScale = it)) }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            val isGradient = selectedLayer.fillType == FillType.LINEAR_GRADIENT ||
                selectedLayer.fillType == FillType.RADIAL_GRADIENT ||
                selectedLayer.fillType == FillType.SWEEP_GRADIENT

            when {
                isGradient -> {
                    MultiStopGradientEditor(
                        layer = selectedLayer,
                        activeStopIndex = activeGradientStopIndex,
                        onSelectStopIndex = { onIntent(EditorIntent.SetActiveGradientStopIndex(it)) },
                        onUpdateLayer = onUpdate,
                        onPickStopColor = { stopIdx ->
                            onIntent(EditorIntent.SetActiveGradientStopIndex(stopIdx))
                            onColorPickerRequest("GRADIENT_STOP")
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = { onIntent(EditorIntent.SetGradientHandleEditMode(!gradientHandleEditMode)) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (gradientHandleEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            contentColor = if (gradientHandleEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .testTag("inspector_gradient_handles_button")
                    ) {
                        Icon(Icons.Rounded.Gradient, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (gradientHandleEditMode) "Done Editing Gradient Handles" else "Drag Gradient Handles on Canvas")
                    }
                }
                selectedLayer.fillType == FillType.MESH_GRADIENT -> {
                    GradientMeshInspectorEditor(
                        layer = selectedLayer,
                        selectedNodeIndex = selectedMeshNodeIndex,
                        meshHandlesActive = gradientHandleEditMode,
                        onSelectNode = { onIntent(EditorIntent.SelectMeshNode(it)) },
                        onPickNodeColor = { onColorPickerRequest("MESH_NODE") },
                        onUpdateLayer = onUpdate,
                        onToggleMeshHandles = { onIntent(EditorIntent.SetGradientHandleEditMode(!gradientHandleEditMode)) }
                    )
                }
                selectedLayer.fillType == FillType.PATTERN -> {
                    SeamlessPatternInspectorEditor(
                        layer = selectedLayer,
                        onUpdateLayer = onUpdate,
                        onPickFgColor = { onColorPickerRequest("PATTERN_FG") },
                        onPickBgColor = { onColorPickerRequest("PATTERN_BG") }
                    )
                }
                else -> {
                    InspectorColorRow(
                        label = if (selectedLayer.fillType == FillType.TEXTURE) "Texture Tint" else "Fill Color",
                        colorInt = selectedLayer.fillColor,
                        onClick = { onColorPickerRequest("FILL") },
                        testTag = "inspector_fill_color_button"
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    InspectorPropertyLabel("Freeform Multi-Point Gradient")
                    Text(
                        text = "Organic color diffusion from arbitrary on-canvas pins",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = selectedLayer.freeformGradientEnabled,
                    onCheckedChange = { en ->
                        val seededPins = if (en && selectedLayer.freeformPins.isEmpty()) {
                            FreeformGradientPin.defaultQuadPins()
                        } else selectedLayer.freeformPins
                        onUpdate(
                            selectedLayer.updateProStyle {
                                copy(freeformGradientEnabled = en, freeformPins = seededPins)
                            }
                        )
                    },
                    modifier = Modifier.testTag("inspector_freeform_gradient_switch")
                )
            }
            if (selectedLayer.freeformGradientEnabled) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onIntent(EditorIntent.SetFreeformGradientEditMode(!freeformGradientEditMode)) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (freeformGradientEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            contentColor = if (freeformGradientEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("inspector_freeform_pins_toggle")
                    ) {
                        Icon(Icons.Rounded.Grain, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (freeformGradientEditMode) "Done Pin Drag" else "Drag Color Pins",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onIntent(
                                EditorIntent.AddFreeformGradientPin(
                                    layerId = selectedLayer.id,
                                    u = 0.5f,
                                    v = 0.5f,
                                    colorArgb = 0xFF00E5FF.toInt()
                                )
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("inspector_freeform_add_pin")
                    ) {
                        Text("+ Pin", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
                val pins = selectedLayer.freeformPins
                if (pins.isNotEmpty()) {
                    val activePinIdx = selectedFreeformPinIndex.coerceIn(0, pins.lastIndex)
                    val activePin = pins[activePinIdx]
                    Spacer(modifier = Modifier.height(6.dp))
                    InspectorColorRow(
                        label = "Pin #${activePinIdx + 1} Color (${pins.size} Pins)",
                        colorInt = activePin.colorArgb,
                        onClick = { onColorPickerRequest("FREEFORM_PIN") },
                        testTag = "inspector_freeform_pin_color"
                    )
                    InspectorPropertyLabel("Pin Spread (${(activePin.spread * 100).roundToInt()}%)")
                    InspectorSlider(
                        value = activePin.spread,
                        min = 0.15f,
                        max = 1.5f,
                        onValueChange = { sp ->
                            val nextPins = pins.mapIndexed { idx, p ->
                                if (idx == activePinIdx) p.copy(spread = sp) else p
                            }
                            onUpdate(selectedLayer.updateProStyle { copy(freeformPins = nextPins) })
                        }
                    )
                    if (pins.size > 2) {
                        TextButton(
                            onClick = { onIntent(EditorIntent.DeleteSelectedFreeformGradientPin) },
                            modifier = Modifier.testTag("inspector_freeform_delete_pin")
                        ) {
                            Text("Remove Pin #${activePinIdx + 1}", color = colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    InspectorCardSection(title = "Pro Stroke & Double Outline") {
        val hasStroke = selectedLayer.strokeWidth > 0f
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Enable Stroke", modifier = Modifier.weight(1f))
            Switch(
                checked = hasStroke,
                onCheckedChange = { enabled ->
                    onUpdate(
                        selectedLayer.copy(
                            strokeWidth = if (enabled) (if (selectedLayer.strokeWidth > 0f) selectedLayer.strokeWidth else 4f) else 0f,
                            strokeColor = if (enabled && selectedLayer.strokeColor == 0) 0xFF181926.toInt() else selectedLayer.strokeColor
                        )
                    )
                }
            )
        }
        if (hasStroke) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorColorRow(
                label = "Stroke Color",
                colorInt = selectedLayer.strokeColor,
                onClick = { onColorPickerRequest("STROKE") },
                testTag = "inspector_stroke_color_button"
            )
            Spacer(modifier = Modifier.height(8.dp))
            InspectorPropertyLabel("Stroke Width (${selectedLayer.strokeWidth.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.strokeWidth,
                min = 1f,
                max = 40f,
                onValueChange = { onUpdate(selectedLayer.copy(strokeWidth = it)) }
            )
            Spacer(modifier = Modifier.height(6.dp))
            InspectorPropertyLabel("Line Cap")
            ExpressiveConnectedToggleGroup(
                options = listOf(StrokeCapStyle.ROUND, StrokeCapStyle.BUTT, StrokeCapStyle.SQUARE),
                selectedOption = selectedLayer.strokeCap,
                onSelect = { onUpdate(selectedLayer.copy(strokeCap = it)) },
                labelProvider = { it.name.lowercase().replaceFirstChar { ch -> ch.uppercase() } },
                testTagPrefix = "inspector_stroke_cap"
            )
            Spacer(modifier = Modifier.height(6.dp))
            InspectorPropertyLabel("Corner Join")
            ExpressiveConnectedToggleGroup(
                options = listOf(StrokeJoinStyle.ROUND, StrokeJoinStyle.MITER, StrokeJoinStyle.BEVEL),
                selectedOption = selectedLayer.strokeJoin,
                onSelect = { onUpdate(selectedLayer.copy(strokeJoin = it)) },
                labelProvider = { it.name.lowercase().replaceFirstChar { ch -> ch.uppercase() } },
                testTagPrefix = "inspector_stroke_join"
            )
            Spacer(modifier = Modifier.height(6.dp))
            InspectorPropertyLabel("Stroke Alignment")
            ExpressiveConnectedToggleGroup(
                options = listOf(StrokeAlignMode.CENTER, StrokeAlignMode.INSIDE, StrokeAlignMode.OUTSIDE),
                selectedOption = selectedLayer.strokeAlignment,
                onSelect = { onUpdate(selectedLayer.copy(strokeAlignment = it)) },
                labelProvider = { it.name.lowercase().replaceFirstChar { ch -> ch.uppercase() } },
                testTagPrefix = "inspector_stroke_align"
            )
            Spacer(modifier = Modifier.height(8.dp))
            InspectorPropertyLabel("Dash Length (${selectedLayer.strokeDashLength.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.strokeDashLength,
                min = 0f,
                max = 40f,
                onValueChange = { onUpdate(selectedLayer.copy(strokeDashLength = it)) }
            )
            if (selectedLayer.strokeDashLength > 0.5f) {
                InspectorPropertyLabel("Dash Gap (${selectedLayer.strokeDashGap.roundToInt()}px)")
                InspectorSlider(
                    value = selectedLayer.strokeDashGap,
                    min = 2f,
                    max = 40f,
                    onValueChange = { onUpdate(selectedLayer.copy(strokeDashGap = it)) }
                )
                InspectorPropertyLabel("Dash Offset (${selectedLayer.strokeDashOffset.roundToInt()}px)")
                InspectorSlider(
                    value = selectedLayer.strokeDashOffset,
                    min = 0f,
                    max = 60f,
                    onValueChange = { onUpdate(selectedLayer.copy(strokeDashOffset = it)) }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            InspectorDropdown(
                label = "Variable Width Profile",
                selectedLabel = formatEnumLabel(selectedLayer.strokeWidthProfile.name),
                options = StrokeWidthProfile.entries.map { it to formatEnumLabel(it.name) },
                onSelect = { onUpdate(selectedLayer.copy(strokeWidthProfile = it)) },
                testTagPrefix = "inspector_stroke_profile"
            )
            Spacer(modifier = Modifier.height(6.dp))
            InspectorDropdown(
                label = "Calligraphic Brush Nib",
                selectedLabel = formatEnumLabel(selectedLayer.brushNibType.name),
                options = BrushNibType.entries.map { it to formatEnumLabel(it.name) },
                onSelect = { onUpdate(selectedLayer.copy(brushNibType = it)) },
                testTagPrefix = "inspector_brush_nib"
            )
            if (selectedLayer.brushNibType != BrushNibType.STANDARD) {
                InspectorPropertyLabel("Nib Angle (${selectedLayer.brushAngle.roundToInt()}°)")
                InspectorSlider(
                    value = selectedLayer.brushAngle,
                    min = 0f,
                    max = 180f,
                    onValueChange = { onUpdate(selectedLayer.copy(brushAngle = it)) }
                )
                InspectorPropertyLabel("Nib Roundness (${(selectedLayer.brushRoundness * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.brushRoundness,
                    min = 0.12f,
                    max = 1f,
                    onValueChange = { onUpdate(selectedLayer.copy(brushRoundness = it)) }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { onIntent(EditorIntent.OutlineSelectedStroke) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .testTag("inspector_outline_stroke_button")
            ) {
                Icon(Icons.Rounded.BorderOuter, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Outline Stroke to Editable Path", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                InspectorPropertyLabel("Double Outer Outline")
                Text(
                    text = "Sticker / badge secondary halo stroke",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = selectedLayer.outerStrokeEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(outerStrokeEnabled = it)) },
                modifier = Modifier.testTag("inspector_outer_stroke_switch")
            )
        }
        if (selectedLayer.outerStrokeEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            InspectorColorRow(
                label = "Outer Outline Color",
                colorInt = selectedLayer.outerStrokeColor,
                onClick = { onColorPickerRequest("OUTER_STROKE") },
                testTag = "inspector_outer_stroke_color_button"
            )
            InspectorPropertyLabel("Outer Outline Width (${selectedLayer.outerStrokeWidth.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.outerStrokeWidth,
                min = 2f,
                max = 40f,
                onValueChange = { onUpdate(selectedLayer.copy(outerStrokeWidth = it)) }
            )
            InspectorPropertyLabel("Outer Stroke Gap (${selectedLayer.outerStrokeGap.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.outerStrokeGap,
                min = 0f,
                max = 24f,
                onValueChange = { gap -> onUpdate(selectedLayer.updateProStyle { copy(outerStrokeGap = gap) }) }
            )
            InspectorPropertyLabel("Outer Stroke Opacity (${(selectedLayer.outerStrokeOpacity * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.outerStrokeOpacity,
                min = 0.1f,
                max = 1f,
                onValueChange = { op -> onUpdate(selectedLayer.updateProStyle { copy(outerStrokeOpacity = op) }) }
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        InspectorPropertyLabel("Illustrator Vector Brush Along Path")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VectorBrushMode.entries.forEach { mode ->
                FilterChip(
                    selected = selectedLayer.vectorBrushMode == mode,
                    onClick = {
                        val nextStrokeW = if (mode != VectorBrushMode.NONE && selectedLayer.strokeWidth <= 0f) 10f else selectedLayer.strokeWidth
                        onUpdate(
                            selectedLayer.copy(strokeWidth = nextStrokeW).updateProStyle {
                                copy(vectorBrushMode = mode)
                            }
                        )
                    },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("inspector_vector_brush_mode_${mode.name.lowercase()}")
                )
            }
        }
        if (selectedLayer.vectorBrushMode != VectorBrushMode.NONE) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VectorBrushMotif.entries.forEach { motif ->
                    FilterChip(
                        selected = selectedLayer.vectorBrushMotif == motif,
                        onClick = {
                            val customId = if (motif == VectorBrushMotif.CUSTOM_LAYER && selectedLayer.vectorBrushSourceLayerId == null) {
                                allLayers.firstOrNull { it.id != selectedLayer.id && it.visible && !it.isGroup }?.id
                            } else selectedLayer.vectorBrushSourceLayerId
                            onUpdate(
                                selectedLayer.updateProStyle {
                                    copy(
                                        vectorBrushMotif = motif,
                                        vectorBrushSourceLayerId = customId
                                    )
                                }
                            )
                        },
                        label = { Text(motif.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("inspector_vector_brush_motif_${motif.name.lowercase()}")
                    )
                }
            }
            if (selectedLayer.vectorBrushMotif == VectorBrushMotif.CUSTOM_LAYER) {
                val candidateLayers = allLayers.filter {
                    it.id != selectedLayer.id && it.visible && !it.isGroup && it.type != LayerType.IMAGE && it.type != LayerType.ADJUSTMENT
                }
                if (candidateLayers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        candidateLayers.forEach { src ->
                            FilterChip(
                                selected = selectedLayer.vectorBrushSourceLayerId == src.id,
                                onClick = {
                                    onUpdate(selectedLayer.updateProStyle { copy(vectorBrushSourceLayerId = src.id) })
                                },
                                label = { Text("Source: ${src.name}", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
            InspectorPropertyLabel("Brush Spacing (${selectedLayer.vectorBrushSpacing.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.vectorBrushSpacing,
                min = 8f,
                max = 80f,
                onValueChange = { sp -> onUpdate(selectedLayer.updateProStyle { copy(vectorBrushSpacing = sp) }) }
            )
            InspectorPropertyLabel("Scatter Jitter (${selectedLayer.vectorBrushScatterJitter.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.vectorBrushScatterJitter,
                min = 0f,
                max = 40f,
                onValueChange = { sc -> onUpdate(selectedLayer.updateProStyle { copy(vectorBrushScatterJitter = sc) }) }
            )
            InspectorPropertyLabel("Scale Jitter (${(selectedLayer.vectorBrushScaleJitter * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.vectorBrushScaleJitter,
                min = 0f,
                max = 0.75f,
                onValueChange = { sj -> onUpdate(selectedLayer.updateProStyle { copy(vectorBrushScaleJitter = sj) }) }
            )
            InspectorPropertyLabel("Angle Jitter (${selectedLayer.vectorBrushAngleJitter.roundToInt()}°)")
            InspectorSlider(
                value = selectedLayer.vectorBrushAngleJitter,
                min = 0f,
                max = 180f,
                onValueChange = { aj -> onUpdate(selectedLayer.updateProStyle { copy(vectorBrushAngleJitter = aj) }) }
            )
        }
    }

    InspectorCardSection(
        title = "Appearance Stack & Live Path FX",
        initiallyExpanded = selectedLayer.appearanceStack.isNotEmpty() || selectedLayer.livePathEffect.isActive()
    ) {
        AppearanceStackAndPathEffectsEditor(
            layer = selectedLayer,
            onUpdate = onUpdate
        )
    }

    InspectorCardSection(title = "Graphic Styles & Presets", initiallyExpanded = false) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.CopyLayerStyle) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .testTag("inspector_copy_style_button"),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy Style", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.PasteLayerStyle) },
                enabled = copiedStyle != null,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .testTag("inspector_paste_style_button"),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Icon(Icons.Rounded.FormatPaint, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Paste Style", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            savedStyles.forEach { preset ->
                Surface(
                    onClick = { onIntent(EditorIntent.ApplyGraphicStylePreset(preset)) },
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("graphic_style_preset_${preset.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(preset.style.fillColor))
                                .border(
                                    width = if (preset.style.strokeWidth > 0f) 2.dp else 1.dp,
                                    color = if (preset.style.strokeWidth > 0f) Color(preset.style.strokeColor) else colorScheme.outline,
                                    shape = CircleShape
                                )
                        )
                        Text(preset.name, style = MaterialTheme.typography.labelSmall)
                        if (!preset.isBuiltIn) {
                            IconButton(
                                onClick = { onIntent(EditorIntent.DeleteGraphicStylePreset(preset.id)) },
                                modifier = Modifier.size(20.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Delete Preset", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = { showSaveStyleDialog = true },
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("inspector_save_style_preset_button"),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Save", style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    if (showSaveStyleDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveStyleDialog = false },
            containerColor = com.example.ui.theme.LocalHyperColors.current.cardSurface,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Save Graphic Style") },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Style Name") },
                    placeholder = { Text("e.g. Neon Badge") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onIntent(EditorIntent.SaveGraphicStylePreset(presetName))
                        showSaveStyleDialog = false
                    }
                ) {
                    Text("Save Preset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveStyleDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EffectsTabContent(
    selectedLayer: DesignLayer,
    allLayers: List<DesignLayer> = emptyList(),
    perspectiveEditMode: Boolean,
    bezierMaskEditMode: Boolean,
    beforeAfterSplitEnabled: Boolean = false,
    gizmo3DActive: Boolean = false,
    onUpdate: (DesignLayer) -> Unit,
    onColorPickerRequest: (String) -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    // Compute live RGB + Luminance histogram for selected image layer (or underlying image for Adjustment Layers)
    val liveHistogram by produceState<com.example.ui.canvas.ColorGradingEngine.RgbHistogram?>(
        initialValue = null,
        selectedLayer.id,
        selectedLayer.imageAssetUri,
        selectedLayer.type,
        selectedLayer.fillColor,
        allLayers.size
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val targetUri = when {
                selectedLayer.type == LayerType.IMAGE && !selectedLayer.imageAssetUri.isNullOrEmpty() -> selectedLayer.imageAssetUri
                selectedLayer.type == LayerType.ADJUSTMENT -> {
                    val idx = allLayers.indexOfFirst { it.id == selectedLayer.id }
                    val below = if (idx > 0) allLayers.subList(0, idx) else allLayers
                    below.lastOrNull { it.visible && it.type == LayerType.IMAGE && !it.imageAssetUri.isNullOrEmpty() }?.imageAssetUri
                }
                else -> null
            }
            if (!targetUri.isNullOrEmpty()) {
                val bmp = try {
                    val parsed = android.net.Uri.parse(targetUri)
                    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
                    when (parsed.scheme) {
                        "content" -> context.contentResolver.openInputStream(parsed)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
                        "file" -> parsed.path?.let { android.graphics.BitmapFactory.decodeFile(it, opts) }
                        else -> if (File(targetUri).exists()) android.graphics.BitmapFactory.decodeFile(targetUri, opts) else null
                    }
                } catch (_: Exception) { null }
                if (bmp != null) {
                    val h = com.example.ui.canvas.ColorGradingEngine.computeHistogram(bmp)
                    bmp.recycle()
                    return@withContext h
                }
            }
            // Fallback synthetic tonal preview from layer fill color for non-image vector/adjustment layers
            val sampleBmp = android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888)
            sampleBmp.eraseColor(selectedLayer.fillColor)
            val h = com.example.ui.canvas.ColorGradingEngine.computeHistogram(sampleBmp)
            sampleBmp.recycle()
            h
        }
    }

    if (selectedLayer.type == LayerType.ADJUSTMENT) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    "Adjustment Layer: color grading, curves, levels, and filters below apply non-destructively to all layers underneath.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onPrimaryContainer
                )
            }
        }
    }

    if (selectedLayer.type == LayerType.IMAGE || selectedLayer.type == LayerType.ADJUSTMENT) {
        LiveHistogramCard(
            layer = selectedLayer,
            beforeAfterEnabled = beforeAfterSplitEnabled,
            onToggleBeforeAfter = { onIntent(EditorIntent.ToggleBeforeAfterSplit) }
        )
    }

    InspectorCardSection(title = "Drop Shadow & Outer Glow", initiallyExpanded = selectedLayer.shadowEnabled) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Enable Drop Shadow", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.shadowEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(shadowEnabled = it)) },
                modifier = Modifier.testTag("inspector_shadow_switch")
            )
        }
        if (selectedLayer.shadowEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorColorRow(
                label = "Shadow Color",
                colorInt = selectedLayer.shadowColor,
                onClick = { onColorPickerRequest("SHADOW") },
                testTag = "inspector_shadow_color_button"
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                InspectorPropertyLabel("Outer Glow Boost", modifier = Modifier.weight(1f))
                Switch(
                    checked = selectedLayer.shadowOuterGlow,
                    onCheckedChange = { onUpdate(selectedLayer.copy(shadowOuterGlow = it)) }
                )
            }
            InspectorPropertyLabel("Blur Radius (${selectedLayer.shadowBlur.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.shadowBlur,
                min = 0f,
                max = 50f,
                onValueChange = { onUpdate(selectedLayer.copy(shadowBlur = it)) }
            )
            InspectorPropertyLabel("Offset X (${selectedLayer.shadowOffsetX.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.shadowOffsetX,
                min = -50f,
                max = 50f,
                onValueChange = { onUpdate(selectedLayer.copy(shadowOffsetX = it)) }
            )
            InspectorPropertyLabel("Offset Y (${selectedLayer.shadowOffsetY.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.shadowOffsetY,
                min = -50f,
                max = 50f,
                onValueChange = { onUpdate(selectedLayer.copy(shadowOffsetY = it)) }
            )
        }
    }

    InspectorCardSection(
        title = "Inner Shadow, Inner Glow & Satin Sheen",
        initiallyExpanded = selectedLayer.innerShadowEnabled || selectedLayer.innerGlowEnabled || selectedLayer.satinEnabled
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Enable Inner Shadow", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.innerShadowEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(innerShadowEnabled = it)) },
                modifier = Modifier.testTag("inspector_inner_shadow_switch")
            )
        }
        if (selectedLayer.innerShadowEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorColorRow(
                label = "Inner Shadow Color",
                colorInt = selectedLayer.innerShadowColor,
                onClick = { onColorPickerRequest("INNER_SHADOW") },
                testTag = "inspector_inner_shadow_color_button"
            )
            InspectorPropertyLabel("Blur Radius (${selectedLayer.innerShadowBlur.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.innerShadowBlur,
                min = 1f,
                max = 40f,
                onValueChange = { onUpdate(selectedLayer.copy(innerShadowBlur = it)) }
            )
            InspectorPropertyLabel("Offset X (${selectedLayer.innerShadowOffsetX.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.innerShadowOffsetX,
                min = -30f,
                max = 30f,
                onValueChange = { onUpdate(selectedLayer.copy(innerShadowOffsetX = it)) }
            )
            InspectorPropertyLabel("Offset Y (${selectedLayer.innerShadowOffsetY.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.innerShadowOffsetY,
                min = -30f,
                max = 30f,
                onValueChange = { onUpdate(selectedLayer.copy(innerShadowOffsetY = it)) }
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Photoshop Inner Glow", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.innerGlowEnabled,
                onCheckedChange = { en -> onUpdate(selectedLayer.updateProStyle { copy(innerGlowEnabled = en) }) },
                modifier = Modifier.testTag("inspector_inner_glow_switch")
            )
        }
        if (selectedLayer.innerGlowEnabled) {
            InspectorColorRow(
                label = "Inner Glow Color",
                colorInt = selectedLayer.innerGlowColor,
                onClick = { onColorPickerRequest("INNER_GLOW") },
                testTag = "inspector_inner_glow_color"
            )
            InspectorPropertyLabel("Inner Glow Radius (${selectedLayer.innerGlowRadius.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.innerGlowRadius,
                min = 1f,
                max = 48f,
                onValueChange = { r -> onUpdate(selectedLayer.updateProStyle { copy(innerGlowRadius = r) }) }
            )
            InspectorPropertyLabel("Choke (${(selectedLayer.innerGlowChoke * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.innerGlowChoke,
                min = 0f,
                max = 0.85f,
                onValueChange = { ch -> onUpdate(selectedLayer.updateProStyle { copy(innerGlowChoke = ch) }) }
            )
            InspectorPropertyLabel("Glow Opacity (${(selectedLayer.innerGlowOpacity * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.innerGlowOpacity,
                min = 0.05f,
                max = 1f,
                onValueChange = { op -> onUpdate(selectedLayer.updateProStyle { copy(innerGlowOpacity = op) }) }
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Photoshop Satin Sheen", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.satinEnabled,
                onCheckedChange = { en -> onUpdate(selectedLayer.updateProStyle { copy(satinEnabled = en) }) },
                modifier = Modifier.testTag("inspector_satin_switch")
            )
        }
        if (selectedLayer.satinEnabled) {
            InspectorColorRow(
                label = "Satin Sheen Color",
                colorInt = selectedLayer.satinColor,
                onClick = { onColorPickerRequest("SATIN") },
                testTag = "inspector_satin_color"
            )
            InspectorPropertyLabel("Satin Angle (${selectedLayer.satinAngle.roundToInt()}°)")
            InspectorSlider(
                value = selectedLayer.satinAngle,
                min = 0f,
                max = 360f,
                onValueChange = { ang -> onUpdate(selectedLayer.updateProStyle { copy(satinAngle = ang) }) }
            )
            InspectorPropertyLabel("Satin Distance (${selectedLayer.satinDistance.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.satinDistance,
                min = 1f,
                max = 40f,
                onValueChange = { dist -> onUpdate(selectedLayer.updateProStyle { copy(satinDistance = dist) }) }
            )
            InspectorPropertyLabel("Satin Softness (${selectedLayer.satinBlur.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.satinBlur,
                min = 1f,
                max = 36f,
                onValueChange = { bl -> onUpdate(selectedLayer.updateProStyle { copy(satinBlur = bl) }) }
            )
            InspectorPropertyLabel("Satin Opacity (${(selectedLayer.satinOpacity * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.satinOpacity,
                min = 0.05f,
                max = 1f,
                onValueChange = { op -> onUpdate(selectedLayer.updateProStyle { copy(satinOpacity = op) }) }
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                InspectorPropertyLabel("Invert Satin Contour", modifier = Modifier.weight(1f))
                Switch(
                    checked = selectedLayer.satinInvert,
                    onCheckedChange = { inv -> onUpdate(selectedLayer.updateProStyle { copy(satinInvert = inv) }) }
                )
            }
        }
    }

    if (selectedLayer.supportsTrue3D) {
        InspectorCardSection(title = "True 3D Studio Engine (Vector & Text)", initiallyExpanded = false) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InspectorPropertyLabel("Enable True 3D Studio Engine", modifier = Modifier.weight(1f))
                Switch(
                    checked = selectedLayer.is3DEnabled,
                    onCheckedChange = { enabled ->
                        onUpdate(selectedLayer.copy(is3DEnabled = enabled))
                        onIntent(EditorIntent.SetGizmo3DActive(enabled))
                    },
                    modifier = Modifier.testTag("inspector_3d_switch")
                )
            }
            if (selectedLayer.is3DEnabled) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onIntent(EditorIntent.SetGizmo3DActive(!gizmo3DActive)) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (gizmo3DActive) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            contentColor = if (gizmo3DActive) colorScheme.onPrimaryContainer else colorScheme.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("inspector_3d_gizmo_toggle")
                    ) {
                        Icon(Icons.Rounded.ViewInAr, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (gizmo3DActive) "Hide 3D Trackball" else "On-Canvas 3D Trackball", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { onUpdate(selectedLayer.copy(rotation3dX = 0f, rotation3dY = 0f, rotation3dZ = 0f)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("inspector_3d_reset_xyz")
                    ) {
                        Text("Reset XYZ", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                InspectorPropertyLabel("3D Geometry Mode")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Pro3DGeometryMode.entries.forEach { gMode ->
                        FilterChip(
                            selected = selectedLayer.mode3DType == gMode,
                            onClick = { onUpdate(selectedLayer.updateProStyle { copy(mode3DType = gMode) }) },
                            label = { Text(gMode.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("inspector_3d_geom_${gMode.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                InspectorPropertyLabel("Illustrator 3D Camera Presets")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Pro3DViewPreset.entries.forEach { preset ->
                        val isMatch = kotlin.math.abs(selectedLayer.rotation3dX - preset.rotX) < 1f &&
                            kotlin.math.abs(selectedLayer.rotation3dY - preset.rotY) < 1f &&
                            kotlin.math.abs(selectedLayer.rotation3dZ - preset.rotZ) < 1f
                        FilterChip(
                            selected = isMatch,
                            onClick = { onIntent(EditorIntent.Apply3DViewPreset(preset)) },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("inspector_3d_preset_${preset.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                InspectorPropertyLabel("X-Axis Pitch (${selectedLayer.rotation3dX.roundToInt()}°)")
                InspectorSlider(selectedLayer.rotation3dX, -180f, 180f, { onUpdate(selectedLayer.copy(rotation3dX = it)) })
                InspectorPropertyLabel("Y-Axis Yaw (${selectedLayer.rotation3dY.roundToInt()}°)")
                InspectorSlider(selectedLayer.rotation3dY, -180f, 180f, { onUpdate(selectedLayer.copy(rotation3dY = it)) })
                InspectorPropertyLabel("Z-Axis Roll (${selectedLayer.rotation3dZ.roundToInt()}°)")
                InspectorSlider(selectedLayer.rotation3dZ, -180f, 180f, { onUpdate(selectedLayer.copy(rotation3dZ = it)) })

                when (selectedLayer.mode3DType) {
                    Pro3DGeometryMode.EXTRUDE -> {
                        InspectorPropertyLabel("Extrusion Depth (${selectedLayer.depth3D.roundToInt()}px)")
                        InspectorSlider(selectedLayer.depth3D, 2f, 180f, { onUpdate(selectedLayer.copy(depth3D = it)) })
                        InspectorPropertyLabel("Bevel Shape")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Pro3DBevelStyle.entries.forEach { bStyle ->
                                FilterChip(
                                    selected = selectedLayer.bevel3DStyle == bStyle,
                                    onClick = { onUpdate(selectedLayer.updateProStyle { copy(bevel3DStyle = bStyle) }) },
                                    label = { Text(bStyle.label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("inspector_3d_bevel_${bStyle.name.lowercase()}")
                                )
                            }
                        }
                        if (selectedLayer.bevel3DStyle != Pro3DBevelStyle.NONE) {
                            InspectorPropertyLabel("Bevel Size (${selectedLayer.bevel3DSize.roundToInt()}px)")
                            InspectorSlider(
                                value = selectedLayer.bevel3DSize,
                                min = 0f,
                                max = 24f,
                                onValueChange = { sz -> onUpdate(selectedLayer.updateProStyle { copy(bevel3DSize = sz) }) }
                            )
                        }
                    }
                    Pro3DGeometryMode.INFLATE_BALLOON -> {
                        InspectorPropertyLabel("Balloon Inflate Volume (${(selectedLayer.inflateVolume * 100).roundToInt()}%)")
                        InspectorSlider(
                            value = selectedLayer.inflateVolume,
                            min = 0.1f,
                            max = 2.0f,
                            onValueChange = { vol -> onUpdate(selectedLayer.updateProStyle { copy(inflateVolume = vol) }) }
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0.5f to "Soft", 1.0f to "Plump", 1.5f to "Balloon", 2.0f to "Mega").forEach { (preset, lbl) ->
                                FilterChip(
                                    selected = kotlin.math.abs(selectedLayer.inflateVolume - preset) < 0.08f,
                                    onClick = { onUpdate(selectedLayer.updateProStyle { copy(inflateVolume = preset) }) },
                                    label = { Text("$lbl ${(preset * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("inspector_3d_inflate_preset_${(preset * 100).roundToInt()}")
                                )
                            }
                        }
                        InspectorPropertyLabel("Pillow Depth (${selectedLayer.depth3D.roundToInt()}px)")
                        InspectorSlider(selectedLayer.depth3D, 4f, 140f, { onUpdate(selectedLayer.copy(depth3D = it)) })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InspectorPropertyLabel("Inflate Both Sides (Full 3D Pillow)", modifier = Modifier.weight(1f))
                            Switch(
                                checked = selectedLayer.inflateBothSides,
                                onCheckedChange = { both -> onUpdate(selectedLayer.updateProStyle { copy(inflateBothSides = both) }) },
                                modifier = Modifier.testTag("inspector_3d_inflate_both_sides")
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
                                    selected = selectedLayer.revolveAxisSide == side,
                                    onClick = { onUpdate(selectedLayer.updateProStyle { copy(revolveAxisSide = side) }) },
                                    label = { Text(side.label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("inspector_3d_axis_${side.name.lowercase()}")
                                )
                            }
                        }
                        InspectorPropertyLabel("Revolve Sweep (${selectedLayer.revolveSweepDeg.roundToInt()}°)")
                        InspectorSlider(
                            value = selectedLayer.revolveSweepDeg,
                            min = 30f,
                            max = 360f,
                            onValueChange = { sw -> onUpdate(selectedLayer.updateProStyle { copy(revolveSweepDeg = sw) }) }
                        )
                        InspectorPropertyLabel("Lathe Axis Offset (${selectedLayer.revolveAxisOffsetPx.roundToInt()}px)")
                        InspectorSlider(
                            value = selectedLayer.revolveAxisOffsetPx,
                            min = -120f,
                            max = 140f,
                            onValueChange = { ax -> onUpdate(selectedLayer.updateProStyle { copy(revolveAxisOffsetPx = ax) }) }
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                InspectorPropertyLabel("Perspective Camera FOV (${(selectedLayer.perspective3DFov * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.perspective3DFov,
                    min = 0f,
                    max = 1f,
                    onValueChange = { fov -> onUpdate(selectedLayer.updateProStyle { copy(perspective3DFov = fov) }) }
                )
                InspectorPropertyLabel("Physically Based 3D Material Shader")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Pro3DMaterialPreset.entries.forEach { mat ->
                        FilterChip(
                            selected = selectedLayer.material3DType == mat,
                            onClick = { onUpdate(selectedLayer.updateProStyle { copy(material3DType = mat) }) },
                            label = { Text(mat.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("inspector_3d_mat_${mat.name.lowercase()}")
                        )
                    }
                }
                InspectorPropertyLabel("Surface Roughness (${(selectedLayer.materialRoughness * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.materialRoughness,
                    min = 0.05f,
                    max = 1f,
                    onValueChange = { r -> onUpdate(selectedLayer.updateProStyle { copy(materialRoughness = r) }) }
                )
                InspectorPropertyLabel("Metallic Sheen (${(selectedLayer.materialMetallic * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.materialMetallic,
                    min = 0f,
                    max = 1f,
                    onValueChange = { m -> onUpdate(selectedLayer.updateProStyle { copy(materialMetallic = m) }) }
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InspectorPropertyLabel("Auto Color from Fill", modifier = Modifier.weight(1f))
                    Switch(
                        checked = selectedLayer.extrusionAutoColor,
                        onCheckedChange = { onUpdate(selectedLayer.copy(extrusionAutoColor = it)) }
                    )
                }
                if (!selectedLayer.extrusionAutoColor) {
                    Spacer(modifier = Modifier.height(6.dp))
                    InspectorColorRow(
                        label = "Extrusion Shading Color",
                        colorInt = selectedLayer.color3D,
                        onClick = { onColorPickerRequest("COLOR_3D") },
                        testTag = "inspector_color_3d_button"
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InspectorPropertyLabel("3D Gradient Depth", modifier = Modifier.weight(1f))
                        Switch(
                            checked = selectedLayer.extrusionUseGradient,
                            onCheckedChange = { onUpdate(selectedLayer.copy(extrusionUseGradient = it)) },
                            modifier = Modifier.testTag("inspector_3d_gradient_switch")
                        )
                    }
                    if (selectedLayer.extrusionUseGradient) {
                        InspectorColorRow(
                            label = "Depth End Color",
                            colorInt = selectedLayer.extrusionColorEnd,
                            onClick = { onColorPickerRequest("COLOR_3D_END") },
                            testTag = "inspector_color_3d_end_button"
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InspectorPropertyLabel("PBR 3D Lighting", modifier = Modifier.weight(1f))
                    Switch(
                        checked = selectedLayer.extrusionSimulateLighting,
                        onCheckedChange = { onUpdate(selectedLayer.copy(extrusionSimulateLighting = it)) },
                        modifier = Modifier.testTag("inspector_3d_lighting_switch")
                    )
                }
                if (selectedLayer.extrusionSimulateLighting) {
                    InspectorPropertyLabel("Light Azimuth (${selectedLayer.extrusionLightAngle.roundToInt()}°)")
                    InspectorSlider(selectedLayer.extrusionLightAngle, 0f, 360f, { onUpdate(selectedLayer.copy(extrusionLightAngle = it)) })
                    InspectorPropertyLabel("Light Height / Elevation (${selectedLayer.light3DElevation.roundToInt()}°)")
                    InspectorSlider(
                        value = selectedLayer.light3DElevation,
                        min = 5f,
                        max = 85f,
                        onValueChange = { el -> onUpdate(selectedLayer.updateProStyle { copy(light3DElevation = el) }) }
                    )
                    InspectorPropertyLabel("Light Intensity (${selectedLayer.extrusionLightIntensity.roundToInt()}%)")
                    InspectorSlider(selectedLayer.extrusionLightIntensity, 0f, 100f, { onUpdate(selectedLayer.copy(extrusionLightIntensity = it)) })
                    InspectorPropertyLabel("Light Specular (${selectedLayer.extrusionLightSpecular.roundToInt()}%)")
                    InspectorSlider(selectedLayer.extrusionLightSpecular, 0f, 100f, { onUpdate(selectedLayer.copy(extrusionLightSpecular = it)) })
                    InspectorPropertyLabel("Ambient Light (${(selectedLayer.ambient3DIntensity * 100).roundToInt()}%)")
                    InspectorSlider(
                        value = selectedLayer.ambient3DIntensity,
                        min = 0.05f,
                        max = 0.9f,
                        onValueChange = { amb -> onUpdate(selectedLayer.updateProStyle { copy(ambient3DIntensity = amb) }) }
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                InspectorPropertyLabel("3D Cast Ground Shadow", modifier = Modifier.weight(1f))
                Switch(
                    checked = selectedLayer.shadow3DEnabled,
                    onCheckedChange = { onUpdate(selectedLayer.copy(shadow3DEnabled = it)) },
                    modifier = Modifier.testTag("inspector_3d_shadow_switch")
                )
            }
            if (selectedLayer.shadow3DEnabled) {
                InspectorPropertyLabel("Shadow Opacity (${(selectedLayer.shadow3DOpacity * 100).roundToInt()}%)")
                InspectorSlider(selectedLayer.shadow3DOpacity, 0.05f, 1f, { onUpdate(selectedLayer.copy(shadow3DOpacity = it)) })
                InspectorPropertyLabel("Shadow Blur (${selectedLayer.shadow3DBlur.roundToInt()}px)")
                InspectorSlider(selectedLayer.shadow3DBlur, 2f, 40f, { onUpdate(selectedLayer.copy(shadow3DBlur = it)) })
                InspectorPropertyLabel("Expand (${selectedLayer.shadow3DExpand.roundToInt()}px)")
                InspectorSlider(selectedLayer.shadow3DExpand, -30f, 60f, { onUpdate(selectedLayer.copy(shadow3DExpand = it)) })
                InspectorPropertyLabel("Vertical Offset (${selectedLayer.shadow3DOffsetY.roundToInt()}px)")
                InspectorSlider(selectedLayer.shadow3DOffsetY, -20f, 80f, { onUpdate(selectedLayer.copy(shadow3DOffsetY = it)) })
            }
        }
    }

    InspectorCardSection(title = "Glossy Floor Reflection", initiallyExpanded = selectedLayer.reflectionEnabled) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Enable Floor Reflection", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.reflectionEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(reflectionEnabled = it)) },
                modifier = Modifier.testTag("inspector_reflection_switch")
            )
        }
        if (selectedLayer.reflectionEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorPropertyLabel("Vertical Offset (${selectedLayer.reflectionOffset.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.reflectionOffset,
                min = -40f,
                max = 80f,
                onValueChange = { onUpdate(selectedLayer.copy(reflectionOffset = it)) }
            )
            InspectorPropertyLabel("Reflection Opacity (${(selectedLayer.reflectionOpacity * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.reflectionOpacity,
                min = 0.05f,
                max = 0.9f,
                onValueChange = { onUpdate(selectedLayer.copy(reflectionOpacity = it)) }
            )
        }
    }

    InspectorCardSection(title = "Emboss Lighting Relief", initiallyExpanded = selectedLayer.embossEnabled) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Enable Relief", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.embossEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(embossEnabled = it)) },
                modifier = Modifier.testTag("inspector_emboss_switch")
            )
        }
        if (selectedLayer.embossEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorPropertyLabel("Light Angle (${selectedLayer.embossAngle.roundToInt()}°)")
            InspectorSlider(
                value = selectedLayer.embossAngle,
                min = 0f,
                max = 360f,
                onValueChange = { onUpdate(selectedLayer.copy(embossAngle = it)) }
            )
            InspectorPropertyLabel("Bevel Thickness (${selectedLayer.embossBevel.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.embossBevel,
                min = 1f,
                max = 30f,
                onValueChange = { onUpdate(selectedLayer.copy(embossBevel = it)) }
            )
            InspectorPropertyLabel("Intensity (${selectedLayer.embossIntensity.roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.embossIntensity.coerceIn(0f, 100f),
                min = 0f,
                max = 100f,
                onValueChange = { onUpdate(selectedLayer.copy(embossIntensity = it)) }
            )
            InspectorPropertyLabel("Ambient Light (${selectedLayer.embossAmbient.roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.embossAmbient.coerceIn(0f, 100f),
                min = 0f,
                max = 100f,
                onValueChange = { onUpdate(selectedLayer.copy(embossAmbient = it)) }
            )
            InspectorPropertyLabel("Specular Hardness (${selectedLayer.embossSpecular.roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.embossSpecular.coerceIn(0f, 100f),
                min = 0f,
                max = 100f,
                onValueChange = { onUpdate(selectedLayer.copy(embossSpecular = it)) }
            )
        }
    }

    val hasColorFilter = selectedLayer.filterHue != 0f ||
        selectedLayer.filterSaturation != 1f ||
        selectedLayer.filterBrightness != 0f ||
        selectedLayer.filterContrast != 1f
    InspectorCardSection(title = "Color Filters", initiallyExpanded = hasColorFilter) {
        InspectorPropertyLabel("Hue (${selectedLayer.filterHue.roundToInt()}°)")
        InspectorSlider(
            value = selectedLayer.filterHue,
            min = -180f,
            max = 180f,
            onValueChange = { onUpdate(selectedLayer.copy(filterHue = it)) }
        )
        InspectorPropertyLabel("Saturation (${(selectedLayer.filterSaturation * 100).roundToInt()}%)")
        InspectorSlider(
            value = selectedLayer.filterSaturation,
            min = 0f,
            max = 2f,
            onValueChange = { onUpdate(selectedLayer.copy(filterSaturation = it)) }
        )
        InspectorPropertyLabel("Brightness (${selectedLayer.filterBrightness.roundToInt()})")
        InspectorSlider(
            value = selectedLayer.filterBrightness,
            min = -100f,
            max = 100f,
            onValueChange = { onUpdate(selectedLayer.copy(filterBrightness = it)) }
        )
        InspectorPropertyLabel("Contrast (${(selectedLayer.filterContrast * 100).roundToInt()}%)")
        InspectorSlider(
            value = selectedLayer.filterContrast,
            min = 0.2f,
            max = 2f,
            onValueChange = { onUpdate(selectedLayer.copy(filterContrast = it)) }
        )
        if (hasColorFilter) {
            TextButton(
                onClick = {
                    onUpdate(
                        selectedLayer.copy(
                            filterHue = 0f,
                            filterSaturation = 1f,
                            filterBrightness = 0f,
                            filterContrast = 1f
                        )
                    )
                },
                modifier = Modifier.testTag("inspector_reset_color_filters")
            ) {
                Text("Reset Color Filters")
            }
        }
    }

    val hasProAdjustments = selectedLayer.adjExposure != 0f ||
        selectedLayer.adjTemperature != 0f ||
        selectedLayer.adjTint != 0f ||
        selectedLayer.adjVibrance != 0f ||
        selectedLayer.levelsBlack != 0f ||
        selectedLayer.levelsGamma != 1f ||
        selectedLayer.levelsWhite != 255f ||
        selectedLayer.vignetteStrength > 0.01f

    InspectorCardSection(title = "Photoshop Adjustments & Levels", initiallyExpanded = hasProAdjustments) {
        InspectorPropertyLabel("Exposure (${String.format("%+.2f", selectedLayer.adjExposure)} EV)")
        InspectorSlider(selectedLayer.adjExposure, -2f, 2f, { onUpdate(selectedLayer.copy(adjExposure = it)) })
        InspectorPropertyLabel("Temperature (${selectedLayer.adjTemperature.roundToInt()})")
        InspectorSlider(selectedLayer.adjTemperature, -100f, 100f, { onUpdate(selectedLayer.copy(adjTemperature = it)) })
        InspectorPropertyLabel("Tint (${selectedLayer.adjTint.roundToInt()})")
        InspectorSlider(selectedLayer.adjTint, -100f, 100f, { onUpdate(selectedLayer.copy(adjTint = it)) })
        InspectorPropertyLabel("Vibrance (${(selectedLayer.adjVibrance * 100).roundToInt()}%)")
        InspectorSlider(selectedLayer.adjVibrance, -1f, 1f, { onUpdate(selectedLayer.copy(adjVibrance = it)) })

        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        InspectorPropertyLabel("Levels Tonal Curve")
        Spacer(modifier = Modifier.height(4.dp))
        LevelsCurvePreview(
            blackPoint = selectedLayer.levelsBlack,
            gamma = selectedLayer.levelsGamma,
            whitePoint = selectedLayer.levelsWhite,
            histogram = liveHistogram
        )
        Spacer(modifier = Modifier.height(6.dp))
        InspectorPropertyLabel("Black Input (${selectedLayer.levelsBlack.roundToInt()})")
        InspectorSlider(
            value = selectedLayer.levelsBlack,
            min = 0f,
            max = (selectedLayer.levelsWhite - 10f).coerceAtLeast(10f),
            onValueChange = { onUpdate(selectedLayer.copy(levelsBlack = it)) }
        )
        InspectorPropertyLabel("Midtone Gamma (${String.format("%.2f", selectedLayer.levelsGamma)})")
        InspectorSlider(selectedLayer.levelsGamma, 0.25f, 3.0f, { onUpdate(selectedLayer.copy(levelsGamma = it)) })
        InspectorPropertyLabel("White Input (${selectedLayer.levelsWhite.roundToInt()})")
        InspectorSlider(
            value = selectedLayer.levelsWhite,
            min = (selectedLayer.levelsBlack + 10f).coerceAtMost(245f),
            max = 255f,
            onValueChange = { onUpdate(selectedLayer.copy(levelsWhite = it)) }
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        InspectorPropertyLabel("Vignette Strength (${(selectedLayer.vignetteStrength * 100).roundToInt()}%)")
        InspectorSlider(selectedLayer.vignetteStrength, 0f, 1f, { onUpdate(selectedLayer.copy(vignetteStrength = it)) })
        if (selectedLayer.vignetteStrength > 0.01f) {
            InspectorPropertyLabel("Vignette Radius (${(selectedLayer.vignetteRadius * 100).roundToInt()}%)")
            InspectorSlider(selectedLayer.vignetteRadius, 0.2f, 1f, { onUpdate(selectedLayer.copy(vignetteRadius = it)) })
        }

        if (hasProAdjustments) {
            TextButton(
                onClick = {
                    onUpdate(
                        selectedLayer.copy(
                            adjExposure = 0f,
                            adjTemperature = 0f,
                            adjTint = 0f,
                            adjVibrance = 0f,
                            levelsBlack = 0f,
                            levelsGamma = 1f,
                            levelsWhite = 255f,
                            vignetteStrength = 0f,
                            vignetteRadius = 0.72f
                        )
                    )
                },
                modifier = Modifier.testTag("inspector_reset_pro_adjustments")
            ) {
                Text("Reset Adjustments & Levels")
            }
        }
    }

    val hasToneCurves = selectedLayer.toneCurveRgb.size >= 2 ||
        selectedLayer.toneCurveR.size >= 2 ||
        selectedLayer.toneCurveG.size >= 2 ||
        selectedLayer.toneCurveB.size >= 2
    InspectorCardSection(title = "Photoshop RGB Tone Curves", initiallyExpanded = hasToneCurves || selectedLayer.type == LayerType.ADJUSTMENT) {
        RgbToneCurvesEditor(
            layer = selectedLayer,
            onUpdate = onUpdate,
            histogram = liveHistogram
        )
    }

    InspectorCardSection(
        title = "8-Channel HSL, Split-Tone & Clarity",
        initiallyExpanded = selectedLayer.liveHslTone.isActive() || selectedLayer.type == LayerType.ADJUSTMENT
    ) {
        HslSplitToneAndClarityEditor(
            layer = selectedLayer,
            onUpdate = onUpdate
        )
    }

    val hasColorBalance = !selectedLayer.colorBalanceShadows.isNeutral() ||
        !selectedLayer.colorBalanceMidtones.isNeutral() ||
        !selectedLayer.colorBalanceHighlights.isNeutral()
    InspectorCardSection(title = "Photoshop Color Balance", initiallyExpanded = hasColorBalance) {
        ColorBalanceEditor(
            layer = selectedLayer,
            onUpdate = onUpdate
        )
    }

    InspectorCardSection(
        title = "Creative Filters",
        initiallyExpanded = selectedLayer.creativeFilterType != CreativeFilterType.NONE
    ) {
        InspectorDropdown(
            label = "Filter Look",
            selectedLabel = selectedLayer.creativeFilterType.name.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() },
            options = CreativeFilterType.entries.map {
                it to it.name.replace("_", " ").lowercase().replaceFirstChar { ch -> ch.uppercase() }
            },
            onSelect = { onUpdate(selectedLayer.copy(creativeFilterType = it)) },
            testTagPrefix = "inspector_creative_filter_dropdown"
        )
        when (selectedLayer.creativeFilterType) {
            CreativeFilterType.POSTERIZE -> {
                Spacer(modifier = Modifier.height(6.dp))
                InspectorPropertyLabel("Color Bands (${selectedLayer.posterizeLevels})")
                InspectorSlider(
                    value = selectedLayer.posterizeLevels.toFloat(),
                    min = 2f,
                    max = 16f,
                    onValueChange = { onUpdate(selectedLayer.copy(posterizeLevels = it.roundToInt())) }
                )
            }
            CreativeFilterType.THRESHOLD -> {
                Spacer(modifier = Modifier.height(6.dp))
                InspectorPropertyLabel("Cutoff Threshold (${selectedLayer.thresholdValue})")
                InspectorSlider(
                    value = selectedLayer.thresholdValue.toFloat(),
                    min = 0f,
                    max = 255f,
                    onValueChange = { onUpdate(selectedLayer.copy(thresholdValue = it.roundToInt())) }
                )
            }
            CreativeFilterType.DUOTONE -> {
                Spacer(modifier = Modifier.height(6.dp))
                InspectorColorRow(
                    label = "Shadow Tone",
                    colorInt = selectedLayer.duotoneShadowColor,
                    onClick = { onColorPickerRequest("DUOTONE_SHADOW") },
                    testTag = "inspector_duotone_shadow_button"
                )
                Spacer(modifier = Modifier.height(6.dp))
                InspectorColorRow(
                    label = "Highlight Tone",
                    colorInt = selectedLayer.duotoneHighlightColor,
                    onClick = { onColorPickerRequest("DUOTONE_HIGHLIGHT") },
                    testTag = "inspector_duotone_highlight_button"
                )
            }
            CreativeFilterType.HALFTONE -> {
                Spacer(modifier = Modifier.height(6.dp))
                InspectorPropertyLabel("Dot Pitch (${selectedLayer.filterCellSize.roundToInt()}px)")
                InspectorSlider(
                    value = selectedLayer.filterCellSize,
                    min = 4f,
                    max = 48f,
                    onValueChange = { onUpdate(selectedLayer.copy(filterCellSize = it)) }
                )
                InspectorPropertyLabel("Screen Angle (${selectedLayer.filterAngle.roundToInt()}°)")
                InspectorSlider(
                    value = selectedLayer.filterAngle,
                    min = 0f,
                    max = 180f,
                    onValueChange = { onUpdate(selectedLayer.copy(filterAngle = it)) }
                )
                InspectorColorRow(
                    label = "Ink Dot Color",
                    colorInt = selectedLayer.duotoneShadowColor,
                    onClick = { onColorPickerRequest("DUOTONE_SHADOW") },
                    testTag = "inspector_halftone_ink_color_button"
                )
                Spacer(modifier = Modifier.height(4.dp))
                InspectorColorRow(
                    label = "Paper Tone",
                    colorInt = selectedLayer.duotoneHighlightColor,
                    onClick = { onColorPickerRequest("DUOTONE_HIGHLIGHT") },
                    testTag = "inspector_halftone_paper_color_button"
                )
            }
            CreativeFilterType.PIXELATE, CreativeFilterType.CRYSTALLIZE -> {
                Spacer(modifier = Modifier.height(6.dp))
                InspectorPropertyLabel("Cell Size (${selectedLayer.filterCellSize.roundToInt()}px)")
                InspectorSlider(
                    value = selectedLayer.filterCellSize,
                    min = 2f,
                    max = 64f,
                    onValueChange = { onUpdate(selectedLayer.copy(filterCellSize = it)) }
                )
            }
            CreativeFilterType.CHROMATIC_ABERRATION -> {
                Spacer(modifier = Modifier.height(6.dp))
                InspectorPropertyLabel("RGB Shift (${selectedLayer.aberrationShiftPx.roundToInt()}px)")
                InspectorSlider(
                    value = selectedLayer.aberrationShiftPx,
                    min = 1f,
                    max = 36f,
                    onValueChange = { onUpdate(selectedLayer.copy(aberrationShiftPx = it)) }
                )
                InspectorPropertyLabel("Shift Angle (${selectedLayer.filterAngle.roundToInt()}°)")
                InspectorSlider(
                    value = selectedLayer.filterAngle,
                    min = 0f,
                    max = 360f,
                    onValueChange = { onUpdate(selectedLayer.copy(filterAngle = it)) }
                )
            }
            else -> Unit
        }
    }

    InspectorCardSection(
        title = "Blur, Noise & Layer Overlays",
        initiallyExpanded = selectedLayer.gaussianBlurRadius > 0.1f ||
            selectedLayer.grainAmount > 0.5f ||
            selectedLayer.colorOverlayEnabled ||
            selectedLayer.gradientOverlayEnabled ||
            selectedLayer.patternOverlayEnabled
    ) {
        InspectorPropertyLabel("Gaussian Blur (${selectedLayer.gaussianBlurRadius.roundToInt()}px)")
        InspectorSlider(
            value = selectedLayer.gaussianBlurRadius,
            min = 0f,
            max = 48f,
            onValueChange = { onUpdate(selectedLayer.copy(gaussianBlurRadius = it)) }
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        InspectorDropdown(
            label = "Noise Type",
            selectedLabel = selectedLayer.noiseType.label,
            options = com.example.data.model.NoiseType.entries.map { it to it.label },
            onSelect = { nType ->
                onUpdate(
                    selectedLayer.copy(
                        grainAmount = if (selectedLayer.grainAmount < 1f) 28f else selectedLayer.grainAmount
                    ).updateProStyle {
                        copy(
                            noiseType = nType,
                            noiseMonochrome = if (nType == com.example.data.model.NoiseType.RGB_COLOR) false else noiseMonochrome
                        )
                    }
                )
            },
            testTagPrefix = "inspector_noise_type_dropdown"
        )
        InspectorPropertyLabel("Noise Amount (${selectedLayer.grainAmount.roundToInt()}%)")
        InspectorSlider(
            value = selectedLayer.grainAmount,
            min = 0f,
            max = 100f,
            onValueChange = { onUpdate(selectedLayer.copy(grainAmount = it)) }
        )
        if (selectedLayer.grainAmount > 0.5f) {
            InspectorPropertyLabel("Noise Scale (${String.format(java.util.Locale.US, "%.2f", selectedLayer.noiseScale)}x)")
            InspectorSlider(
                value = selectedLayer.noiseScale,
                min = 0.25f,
                max = 4f,
                onValueChange = { s -> onUpdate(selectedLayer.updateProStyle { copy(noiseScale = s) }) }
            )
            if (selectedLayer.noiseType != com.example.data.model.NoiseType.RGB_COLOR) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InspectorPropertyLabel("Monochrome", modifier = Modifier.weight(1f))
                    Switch(
                        checked = selectedLayer.noiseMonochrome,
                        onCheckedChange = { mono ->
                            onUpdate(selectedLayer.updateProStyle { copy(noiseMonochrome = mono) })
                        },
                        modifier = Modifier.testTag("inspector_noise_mono_switch")
                    )
                }
            }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Color Overlay Tint", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.colorOverlayEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(colorOverlayEnabled = it)) },
                modifier = Modifier.testTag("inspector_color_overlay_switch")
            )
        }
        if (selectedLayer.colorOverlayEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            InspectorColorRow(
                label = "Overlay Color",
                colorInt = selectedLayer.colorOverlayColor,
                onClick = { onColorPickerRequest("COLOR_OVERLAY") },
                testTag = "inspector_color_overlay_button"
            )
            InspectorPropertyLabel("Overlay Opacity (${(selectedLayer.colorOverlayOpacity * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.colorOverlayOpacity,
                min = 0f,
                max = 1f,
                onValueChange = { onUpdate(selectedLayer.copy(colorOverlayOpacity = it)) }
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Gradient Overlay", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.gradientOverlayEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(gradientOverlayEnabled = it)) },
                modifier = Modifier.testTag("inspector_gradient_overlay_switch")
            )
        }
        if (selectedLayer.gradientOverlayEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    FillType.LINEAR_GRADIENT to "Linear",
                    FillType.RADIAL_GRADIENT to "Radial",
                    FillType.SWEEP_GRADIENT to "Sweep"
                ).forEach { (gType, gLabel) ->
                    FilterChip(
                        selected = selectedLayer.gradientOverlayType == gType,
                        onClick = { onUpdate(selectedLayer.copy(gradientOverlayType = gType)) },
                        label = { Text(gLabel, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            InspectorColorRow(
                label = "Start Color",
                colorInt = selectedLayer.gradientOverlayStartColor,
                onClick = { onColorPickerRequest("GRADIENT_OVERLAY_START") },
                testTag = "inspector_gradient_overlay_start_btn"
            )
            Spacer(modifier = Modifier.height(4.dp))
            InspectorColorRow(
                label = "End Color",
                colorInt = selectedLayer.gradientOverlayEndColor,
                onClick = { onColorPickerRequest("GRADIENT_OVERLAY_END") },
                testTag = "inspector_gradient_overlay_end_btn"
            )
            InspectorPropertyLabel("Angle (${selectedLayer.gradientOverlayAngle.roundToInt()}°)")
            InspectorSlider(
                value = selectedLayer.gradientOverlayAngle,
                min = 0f,
                max = 360f,
                onValueChange = { onUpdate(selectedLayer.copy(gradientOverlayAngle = it)) }
            )
            InspectorPropertyLabel("Gradient Opacity (${(selectedLayer.gradientOverlayOpacity * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.gradientOverlayOpacity,
                min = 0f,
                max = 1f,
                onValueChange = { onUpdate(selectedLayer.copy(gradientOverlayOpacity = it)) }
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Pattern Overlay", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.patternOverlayEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(patternOverlayEnabled = it)) },
                modifier = Modifier.testTag("inspector_pattern_overlay_switch")
            )
        }
        if (selectedLayer.patternOverlayEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PatternMotif.entries.forEach { motif ->
                    FilterChip(
                        selected = selectedLayer.patternOverlayMotif == motif,
                        onClick = { onUpdate(selectedLayer.copy(patternOverlayMotif = motif)) },
                        label = { Text(motif.name.replace("_", " "), style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("inspector_pattern_overlay_motif_${motif.name}")
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            InspectorColorRow(
                label = "Pattern Color",
                colorInt = selectedLayer.patternOverlayColor,
                onClick = { onColorPickerRequest("PATTERN_OVERLAY_COLOR") },
                testTag = "inspector_pattern_overlay_color_btn"
            )
            InspectorPropertyLabel("Pattern Scale (${selectedLayer.patternOverlayScale.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.patternOverlayScale,
                min = 8f,
                max = 80f,
                onValueChange = { onUpdate(selectedLayer.copy(patternOverlayScale = it)) }
            )
            InspectorPropertyLabel("Pattern Opacity (${(selectedLayer.patternOverlayOpacity * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.patternOverlayOpacity,
                min = 0f,
                max = 1f,
                onValueChange = { onUpdate(selectedLayer.copy(patternOverlayOpacity = it)) }
            )
        }
    }

    ExtraPhotoFiltersCard(
        layer = selectedLayer,
        onUpdateLayer = onUpdate
    )

    InspectorCardSection(title = "Post Shader VFX", initiallyExpanded = selectedLayer.shaderFXType != ShaderFXType.NONE) {
        InspectorDropdown(
            label = "Shader Filter",
            selectedLabel = selectedLayer.shaderFXType.name.replace("_", " "),
            options = ShaderFXType.entries.map { it to it.name.replace("_", " ") },
            onSelect = { onUpdate(selectedLayer.copy(shaderFXType = it)) },
            testTagPrefix = "inspector_shader_fx_dropdown"
        )
        if (selectedLayer.shaderFXType != ShaderFXType.NONE) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorPropertyLabel("Intensity (${(selectedLayer.shaderFXIntensity * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.shaderFXIntensity,
                min = 0.1f,
                max = 1f,
                onValueChange = { onUpdate(selectedLayer.copy(shaderFXIntensity = it)) }
            )
        }
    }

    InspectorCardSection(title = "Chroma Extrude Trail", initiallyExpanded = selectedLayer.chromaTrailEnabled) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Enable Chroma Trail", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.chromaTrailEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(chromaTrailEnabled = it)) }
            )
        }
        if (selectedLayer.chromaTrailEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorPropertyLabel("3-Stop Color Trail")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                listOf(
                    Triple("Key 1", selectedLayer.chromaColor1, "CHROMA_1"),
                    Triple("Key 2", selectedLayer.chromaColor2, "CHROMA_2"),
                    Triple("Key 3", selectedLayer.chromaColor3, "CHROMA_3")
                ).forEach { (label, col, target) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(col))
                                .border(1.5.dp, colorScheme.outline, CircleShape)
                                .clickable { onColorPickerRequest(target) }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(label, style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant)
                    }
                }
            }
            InspectorPropertyLabel("Trail Depth (${selectedLayer.chromaTrailDepth.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.chromaTrailDepth,
                min = 0f,
                max = 300f,
                onValueChange = { onUpdate(selectedLayer.copy(chromaTrailDepth = it)) }
            )
            InspectorPropertyLabel("Trail Angle (${selectedLayer.chromaTrailAngle.roundToInt()}°)")
            InspectorSlider(
                value = selectedLayer.chromaTrailAngle,
                min = 0f,
                max = 360f,
                onValueChange = { onUpdate(selectedLayer.copy(chromaTrailAngle = it)) }
            )
            InspectorPropertyLabel("Band Steps (${selectedLayer.chromaTrailPoints})")
            InspectorSlider(
                value = selectedLayer.chromaTrailPoints.toFloat(),
                min = 1f,
                max = 10f,
                onValueChange = { onUpdate(selectedLayer.copy(chromaTrailPoints = it.roundToInt())) }
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                InspectorPropertyLabel("Smooth Blending", modifier = Modifier.weight(1f))
                Switch(
                    checked = selectedLayer.chromaTrailSmooth,
                    onCheckedChange = { onUpdate(selectedLayer.copy(chromaTrailSmooth = it)) },
                    modifier = Modifier.testTag("inspector_chroma_trail_smooth")
                )
            }
        }
    }

    val has3dRot = selectedLayer.rotation3dX != 0f || selectedLayer.rotation3dY != 0f || selectedLayer.rotation3dZ != 0f
    InspectorCardSection(title = "3D Rotate Transform", initiallyExpanded = has3dRot) {
        InspectorPropertyLabel("X-Axis Tilt (${selectedLayer.rotation3dX.roundToInt()}°)")
        InspectorSlider(
            value = selectedLayer.rotation3dX,
            min = -180f,
            max = 180f,
            onValueChange = { onUpdate(selectedLayer.copy(rotation3dX = it)) }
        )
        InspectorPropertyLabel("Y-Axis Swivel (${selectedLayer.rotation3dY.roundToInt()}°)")
        InspectorSlider(
            value = selectedLayer.rotation3dY,
            min = -180f,
            max = 180f,
            onValueChange = { onUpdate(selectedLayer.copy(rotation3dY = it)) }
        )
        InspectorPropertyLabel("Z-Axis Spin (${selectedLayer.rotation3dZ.roundToInt()}°)")
        InspectorSlider(
            value = selectedLayer.rotation3dZ,
            min = -180f,
            max = 180f,
            onValueChange = { onUpdate(selectedLayer.copy(rotation3dZ = it)) }
        )
        if (has3dRot) {
            TextButton(
                onClick = { onUpdate(selectedLayer.copy(rotation3dX = 0f, rotation3dY = 0f, rotation3dZ = 0f)) }
            ) {
                Text("Reset 3D Rotation")
            }
        }
    }

    val hasWarp = selectedLayer.quadTopLeftX != 0f || selectedLayer.quadTopLeftY != 0f ||
        selectedLayer.quadTopRightX != 0f || selectedLayer.quadTopRightY != 0f ||
        selectedLayer.quadBottomRightX != 0f || selectedLayer.quadBottomRightY != 0f ||
        selectedLayer.quadBottomLeftX != 0f || selectedLayer.quadBottomLeftY != 0f
    InspectorCardSection(title = "Perspective Quad Warp", initiallyExpanded = hasWarp || perspectiveEditMode) {
        FilledTonalButton(
            onClick = { onIntent(EditorIntent.SetPerspectiveEditMode(!perspectiveEditMode)) },
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (perspectiveEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                contentColor = if (perspectiveEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("inspector_perspective_drag_button")
        ) {
            Icon(Icons.Rounded.Transform, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (perspectiveEditMode) "Done Dragging 4 Corners" else "Drag 4 Corners on Canvas")
        }
        Spacer(modifier = Modifier.height(8.dp))
        InspectorPropertyLabel("Mockup Presets")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PerspectiveMockupPreset.entries.forEach { preset ->
                FilterChip(
                    selected = selectedLayer.mockupPreset == preset && (preset != PerspectiveMockupPreset.FREEFORM || hasWarp),
                    onClick = { onIntent(EditorIntent.ApplyPerspectiveMockupPreset(selectedLayer.id, preset)) },
                    label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("inspector_mockup_preset_${preset.name.lowercase()}")
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        InspectorPropertyLabel("Surface Shading (${(selectedLayer.mockupSurfaceShading * 100).roundToInt()}%)")
        InspectorSlider(
            value = selectedLayer.mockupSurfaceShading,
            min = 0f,
            max = 1f,
            onValueChange = { shading ->
                onUpdate(selectedLayer.updateProStyle { copy(mockupSurfaceShading = shading) })
            }
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Perspective Grid Overlay", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.showPerspectiveGrid,
                onCheckedChange = { onUpdate(selectedLayer.copy(showPerspectiveGrid = it)) }
            )
        }
        InspectorPropertyLabel("Top-Left (${selectedLayer.quadTopLeftX.roundToInt()}, ${selectedLayer.quadTopLeftY.roundToInt()})")
        InspectorSlider(selectedLayer.quadTopLeftX, -150f, 150f, { onUpdate(selectedLayer.copy(quadTopLeftX = it)) })
        InspectorSlider(selectedLayer.quadTopLeftY, -150f, 150f, { onUpdate(selectedLayer.copy(quadTopLeftY = it)) })
        InspectorPropertyLabel("Top-Right (${selectedLayer.quadTopRightX.roundToInt()}, ${selectedLayer.quadTopRightY.roundToInt()})")
        InspectorSlider(selectedLayer.quadTopRightX, -150f, 150f, { onUpdate(selectedLayer.copy(quadTopRightX = it)) })
        InspectorSlider(selectedLayer.quadTopRightY, -150f, 150f, { onUpdate(selectedLayer.copy(quadTopRightY = it)) })
        InspectorPropertyLabel("Bottom-Right (${selectedLayer.quadBottomRightX.roundToInt()}, ${selectedLayer.quadBottomRightY.roundToInt()})")
        InspectorSlider(selectedLayer.quadBottomRightX, -150f, 150f, { onUpdate(selectedLayer.copy(quadBottomRightX = it)) })
        InspectorSlider(selectedLayer.quadBottomRightY, -150f, 150f, { onUpdate(selectedLayer.copy(quadBottomRightY = it)) })
        InspectorPropertyLabel("Bottom-Left (${selectedLayer.quadBottomLeftX.roundToInt()}, ${selectedLayer.quadBottomLeftY.roundToInt()})")
        InspectorSlider(selectedLayer.quadBottomLeftX, -150f, 150f, { onUpdate(selectedLayer.copy(quadBottomLeftX = it)) })
        InspectorSlider(selectedLayer.quadBottomLeftY, -150f, 150f, { onUpdate(selectedLayer.copy(quadBottomLeftY = it)) })
        if (hasWarp || selectedLayer.mockupSurfaceShading > 0.01f) {
            TextButton(
                onClick = {
                    onUpdate(
                        selectedLayer.copy(
                            quadTopLeftX = 0f, quadTopLeftY = 0f,
                            quadTopRightX = 0f, quadTopRightY = 0f,
                            quadBottomRightX = 0f, quadBottomRightY = 0f,
                            quadBottomLeftX = 0f, quadBottomLeftY = 0f
                        ).updateProStyle {
                            copy(
                                perspectivePinModeActive = false,
                                mockupPreset = PerspectiveMockupPreset.FREEFORM,
                                mockupSurfaceShading = 0f
                            )
                        }
                    )
                }
            ) {
                Text("Reset Quad Warp")
            }
        }
    }

    InspectorCardSection(title = "Chroma Key Color Erase", initiallyExpanded = selectedLayer.eraseColorEnabled) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Enable Color Erase", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.eraseColorEnabled,
                onCheckedChange = { onUpdate(selectedLayer.copy(eraseColorEnabled = it)) }
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        FilledTonalButton(
            onClick = { onIntent(EditorIntent.PickEraseColorFromCanvas) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .testTag("inspector_erase_color_eyedropper")
        ) {
            Icon(Icons.Rounded.Colorize, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Pick Color from Canvas")
        }
        if (selectedLayer.eraseColorEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            InspectorColorRow(
                label = "Key Color Target",
                colorInt = selectedLayer.eraseColor,
                onClick = { onColorPickerRequest("CHROMA_KEY") },
                testTag = "inspector_chroma_key_button"
            )
            InspectorPropertyLabel("Tolerance (${selectedLayer.eraseColorTolerance.roundToInt()})")
            InspectorSlider(
                value = selectedLayer.eraseColorTolerance,
                min = 0f,
                max = 100f,
                onValueChange = { onUpdate(selectedLayer.copy(eraseColorTolerance = it)) }
            )
            InspectorPropertyLabel("Smooth Edges (${selectedLayer.eraseColorSmoothness.roundToInt()})")
            InspectorSlider(
                value = selectedLayer.eraseColorSmoothness,
                min = 0f,
                max = 40f,
                onValueChange = { onUpdate(selectedLayer.copy(eraseColorSmoothness = it)) }
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    InspectorPropertyLabel("Contiguous Flood Only")
                    Text(
                        text = "Protects enclosed interior pixels of the same color",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = selectedLayer.eraseColorContiguous,
                    onCheckedChange = { onUpdate(selectedLayer.copy(eraseColorContiguous = it)) },
                    modifier = Modifier.testTag("inspector_erase_color_contiguous_switch")
                )
            }
            InspectorPropertyLabel("Spill Suppression (${(selectedLayer.eraseColorSpillSuppression * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.eraseColorSpillSuppression,
                min = 0f,
                max = 1f,
                onValueChange = { onUpdate(selectedLayer.copy(eraseColorSpillSuppression = it)) }
            )
        }
    }

    InspectorCardSection(
        title = "Non-Destructive Layer Mask",
        initiallyExpanded = selectedLayer.eraserPaths.isNotEmpty() || selectedLayer.maskInverted
    ) {
        Text(
            text = if (selectedLayer.eraserPaths.isEmpty()) {
                "Paint soft hide/reveal strokes on this layer without permanently erasing pixels."
            } else {
                "${selectedLayer.eraserPaths.size} non-destructive mask strokes applied."
            },
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))
        FilledTonalButton(
            onClick = { onIntent(EditorIntent.SetTool(ToolType.ERASER)) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("inspector_open_mask_brush")
        ) {
            Icon(Icons.Rounded.Brush, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Paint Layer Mask on Canvas")
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Mask Active", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.maskEnabled,
                onCheckedChange = { onIntent(EditorIntent.ToggleLayerMaskEnabled) },
                modifier = Modifier.testTag("inspector_mask_enabled_switch")
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Invert Mask (Reveal Painted Area)", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.maskInverted,
                onCheckedChange = { onIntent(EditorIntent.ToggleLayerMaskInverted) },
                modifier = Modifier.testTag("inspector_mask_invert_switch")
            )
        }
        InspectorPropertyLabel("Global Mask Feather (${selectedLayer.maskFeather.roundToInt()}px)")
        InspectorSlider(
            value = selectedLayer.maskFeather,
            min = 0f,
            max = 30f,
            onValueChange = { onUpdate(selectedLayer.copy(maskFeather = it)) }
        )
        if (selectedLayer.eraserPaths.isNotEmpty() || selectedLayer.maskInverted) {
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = { onIntent(EditorIntent.ClearLayerMask) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inspector_clear_eraser_button")
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Reset & Clear Layer Mask")
            }
        }
    }

    // PixelLab 1:1 Bezier In/Out Polygon Mask
    InspectorCardSection(
        title = "Bezier In/Out Mask",
        initiallyExpanded = selectedLayer.bezierMaskEnabled || bezierMaskEditMode
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InspectorPropertyLabel("Enable Bezier Mask", modifier = Modifier.weight(1f))
            Switch(
                checked = selectedLayer.bezierMaskEnabled,
                onCheckedChange = { enabled ->
                    val defaultNodes = if (enabled && selectedLayer.bezierMaskNodes.size < 3) {
                        val w = selectedLayer.width.coerceAtLeast(40f)
                        val h = selectedLayer.height.coerceAtLeast(40f)
                        listOf(
                            PathShapeNode(w * 0.1f, h * 0.1f, w * 0.1f, h * 0.1f, w * 0.1f, h * 0.1f, isMoveTo = true),
                            PathShapeNode(w * 0.9f, h * 0.1f, w * 0.9f, h * 0.1f, w * 0.9f, h * 0.1f),
                            PathShapeNode(w * 0.9f, h * 0.9f, w * 0.9f, h * 0.9f, w * 0.9f, h * 0.9f),
                            PathShapeNode(w * 0.1f, h * 0.9f, w * 0.1f, h * 0.9f, w * 0.1f, h * 0.9f)
                        )
                    } else selectedLayer.bezierMaskNodes
                    onUpdate(selectedLayer.copy(bezierMaskEnabled = enabled, bezierMaskNodes = defaultNodes))
                },
                modifier = Modifier.testTag("inspector_bezier_mask_switch")
            )
        }
        if (selectedLayer.bezierMaskEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            ExpressiveConnectedToggleGroup(
                options = listOf(false, true),
                selectedOption = selectedLayer.bezierMaskInvert,
                onSelect = { onUpdate(selectedLayer.copy(bezierMaskInvert = it)) },
                labelProvider = { if (!it) "Mask In (Cut Inside)" else "Mask Out (Keep Inside)" },
                testTagPrefix = "inspector_bezier_mask_mode"
            )
            Spacer(modifier = Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.SetBezierMaskEditMode(!bezierMaskEditMode)) },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (bezierMaskEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                    contentColor = if (bezierMaskEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("inspector_bezier_mask_edit_button")
            ) {
                Icon(Icons.Rounded.CropFree, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (bezierMaskEditMode) "Done Editing Mask Handles" else "Drag Mask Handles on Canvas")
            }
            Spacer(modifier = Modifier.height(6.dp))
            InspectorPropertyLabel("Edge Feather (${selectedLayer.bezierMaskFeather.roundToInt()}px)")
            InspectorSlider(
                value = selectedLayer.bezierMaskFeather,
                min = 0f,
                max = 30f,
                onValueChange = { onUpdate(selectedLayer.copy(bezierMaskFeather = it)) }
            )
        }
    }
}

@Composable
private fun ContextualTabContent(
    selectedLayer: DesignLayer,
    allLayers: List<DesignLayer>,
    textStylePresets: List<TextStylePreset>,
    cropEditMode: Boolean,
    customFontRevision: Int = 0,
    onImportCustomFont: () -> Unit = {},
    onDeleteCustomFont: (String) -> Unit = {},
    bgCutoutBrushMode: CutoutBrushMode = CutoutBrushMode.NONE,
    bgCutoutBrushSize: Float = 28f,
    bgCutoutKeepStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    bgCutoutRemoveStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    puppetWarpEditMode: Boolean = false,
    selectedPuppetPinId: String? = null,
    intertwineWeaveMode: IntertwineInputMode = IntertwineInputMode.OFF,
    intertwineTapRadius: Float = 44f,
    onUpdate: (DesignLayer) -> Unit,
    onColorPickerRequest: (String) -> Unit,
    onIntent: (EditorIntent) -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var offsetDistance by remember(selectedLayer.id) { mutableStateOf(16f) }
    var offsetKeepOriginal by remember(selectedLayer.id) { mutableStateOf(true) }
    var showSaveTextStyleDialog by remember { mutableStateOf(false) }

    when (selectedLayer.type) {
        LayerType.TEXT -> {
            val fonts = remember(selectedLayer.id, customFontRevision) {
                CustomFontManager.builtInFonts + CustomFontManager.listImportedFonts(context)
            }
            var showFontDialog by remember { mutableStateOf(false) }

            InspectorCardSection(title = "Typography") {
                InspectorPropertyLabel("Text Content")
                OutlinedTextField(
                    value = selectedLayer.text,
                    onValueChange = { onUpdate(selectedLayer.copy(text = it)) },
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inspector_text_content_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                InspectorPropertyLabel("Typeface & Custom Fonts (.ttf / .otf)")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { showFontDialog = true },
                        modifier = Modifier.weight(1f).testTag("inspector_open_font_manager_btn")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selectedLayer.fontName.ifEmpty { "Inter" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Rounded.FontDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    FilledTonalIconButton(
                        onClick = onImportCustomFont,
                        modifier = Modifier.size(48.dp).testTag("inspector_quick_import_font_btn")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = "Import .ttf / .otf font", modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { onIntent(EditorIntent.ConvertTextToOutlines(selectedLayer.id)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inspector_text_to_outlines_btn")
                ) {
                    Icon(Icons.Rounded.Polyline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Convert Text to Editable Outlines", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(10.dp))

                // Bold, Italic, Underline & Strikethrough toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedLayer.isBold,
                        onClick = { onUpdate(selectedLayer.copy(isBold = !selectedLayer.isBold)) },
                        label = { Text("B", fontWeight = FontWeight.Bold) },
                        modifier = Modifier.weight(1f).testTag("inspector_text_bold")
                    )
                    FilterChip(
                        selected = selectedLayer.isItalic,
                        onClick = { onUpdate(selectedLayer.copy(isItalic = !selectedLayer.isItalic)) },
                        label = { Text("I") },
                        modifier = Modifier.weight(1f).testTag("inspector_text_italic")
                    )
                    FilterChip(
                        selected = selectedLayer.isUnderline,
                        onClick = { onUpdate(selectedLayer.copy(isUnderline = !selectedLayer.isUnderline)) },
                        label = { Text("U") },
                        modifier = Modifier.weight(1f).testTag("inspector_text_underline")
                    )
                    FilterChip(
                        selected = selectedLayer.isStrikethrough,
                        onClick = { onUpdate(selectedLayer.copy(isStrikethrough = !selectedLayer.isStrikethrough)) },
                        label = { Text("S") },
                        modifier = Modifier.weight(1f).testTag("inspector_text_strike")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InspectorPropertyLabel(
                        "Font Size (${selectedLayer.textSize.roundToInt()}sp)",
                        modifier = Modifier.weight(1f)
                    )
                    Box(modifier = Modifier.width(88.dp)) {
                        InspectorNumberInput(
                            value = selectedLayer.textSize,
                            onValueChange = { nextSize ->
                                if (nextSize >= 1f) {
                                    onUpdate(selectedLayer.copy(textSize = nextSize))
                                }
                            },
                            modifier = Modifier.testTag("inspector_text_size_input")
                        )
                    }
                }
                InspectorSlider(
                    value = selectedLayer.textSize,
                    min = 1f,
                    max = maxOf(500f, selectedLayer.textSize * 1.5f),
                    onValueChange = { onUpdate(selectedLayer.copy(textSize = it.coerceAtLeast(1f))) },
                    modifier = Modifier.testTag("inspector_text_size_slider")
                )

                InspectorPropertyLabel("Letter Spacing (${String.format("%.2f", selectedLayer.letterSpacing)})")
                InspectorSlider(
                    value = selectedLayer.letterSpacing,
                    min = -0.1f,
                    max = 0.6f,
                    onValueChange = { onUpdate(selectedLayer.copy(letterSpacing = it)) }
                )

                InspectorPropertyLabel("Line Spacing (${String.format("%.2f", selectedLayer.lineSpacing)}x)")
                InspectorSlider(
                    value = selectedLayer.lineSpacing,
                    min = 0.6f,
                    max = 2.5f,
                    onValueChange = { onUpdate(selectedLayer.copy(lineSpacing = it)) }
                )

                InspectorPropertyLabel("Left Padding (${selectedLayer.textPaddingLeft.roundToInt()}px)")
                InspectorSlider(
                    value = selectedLayer.textPaddingLeft,
                    min = 0f,
                    max = 80f,
                    onValueChange = { onUpdate(selectedLayer.copy(textPaddingLeft = it)) }
                )
                InspectorPropertyLabel("Right Padding (${selectedLayer.textPaddingRight.roundToInt()}px)")
                InspectorSlider(
                    value = selectedLayer.textPaddingRight,
                    min = 0f,
                    max = 80f,
                    onValueChange = { onUpdate(selectedLayer.copy(textPaddingRight = it)) }
                )

                Spacer(modifier = Modifier.height(8.dp))
                InspectorPropertyLabel("Alignment")
                ExpressiveConnectedToggleGroup(
                    options = listOf(TextAlignment.LEFT, TextAlignment.CENTER, TextAlignment.RIGHT),
                    selectedOption = selectedLayer.textAlignment,
                    onSelect = { onUpdate(selectedLayer.copy(textAlignment = it)) },
                    labelProvider = {
                        when (it) {
                            TextAlignment.LEFT -> "Left"
                            TextAlignment.CENTER -> "Center"
                            TextAlignment.RIGHT -> "Right"
                        }
                    },
                    testTagPrefix = "text_align"
                )
            }

            InspectorCardSection(title = "Illustrator Character & Case") {
                InspectorPropertyLabel("Text Case Transformation")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextCaseMode.entries.forEach { caseMode ->
                        FilterChip(
                            selected = selectedLayer.textCase == caseMode,
                            onClick = { onUpdate(selectedLayer.copy(textCase = caseMode)) },
                            label = { Text(caseMode.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("inspector_text_case_${caseMode.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                InspectorPropertyLabel("Horizontal Glyph Scale (${(selectedLayer.textScaleX * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.textScaleX,
                    min = 0.5f,
                    max = 2.0f,
                    onValueChange = { onUpdate(selectedLayer.copy(textScaleX = it)) }
                )
                InspectorPropertyLabel("Vertical Glyph Scale (${(selectedLayer.textScaleY * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.textScaleY,
                    min = 0.5f,
                    max = 2.0f,
                    onValueChange = { onUpdate(selectedLayer.copy(textScaleY = it)) }
                )
                InspectorPropertyLabel("Baseline Shift (${selectedLayer.baselineShift.roundToInt()}px)")
                InspectorSlider(
                    value = selectedLayer.baselineShift,
                    min = -40f,
                    max = 40f,
                    onValueChange = { onUpdate(selectedLayer.copy(baselineShift = it)) }
                )
            }

            // PixelLab 1-Tap Quick Styles & My Styles
            InspectorCardSection(title = "PixelLab Quick Styles (${textStylePresets.size})", initiallyExpanded = false) {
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
                                .heightIn(min = 42.dp)
                                .testTag("text_style_preset_${preset.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                                if (!preset.isBuiltIn) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Delete style",
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { onIntent(EditorIntent.DeleteTextStylePreset(preset.id)) }
                                    )
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { showSaveTextStyleDialog = true },
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .testTag("inspector_save_text_style_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            InspectorCardSection(
                title = "Per-Word Rich Text Styling (${selectedLayer.textSpans.size})",
                initiallyExpanded = selectedLayer.textSpans.isNotEmpty()
            ) {
                RichTextSpanEditor(
                    layer = selectedLayer,
                    availableFonts = fonts,
                    onUpdate = onUpdate
                )
            }

            InspectorCardSection(title = "Text Background Box", initiallyExpanded = selectedLayer.textBgEnabled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InspectorPropertyLabel("Enable Background Box", modifier = Modifier.weight(1f))
                    Switch(
                        checked = selectedLayer.textBgEnabled,
                        onCheckedChange = { onUpdate(selectedLayer.copy(textBgEnabled = it)) },
                        modifier = Modifier.testTag("inspector_text_bg_switch")
                    )
                }
                if (selectedLayer.textBgEnabled) {
                    Spacer(modifier = Modifier.height(8.dp))
                    InspectorColorRow(
                        label = "Box Fill Color",
                        colorInt = selectedLayer.textBgColor,
                        onClick = { onColorPickerRequest("TEXT_BG") },
                        testTag = "inspector_text_bg_color_button"
                    )
                    InspectorPropertyLabel("Corner Radius (${selectedLayer.textBgCornerRadius.roundToInt()}px)")
                    InspectorSlider(selectedLayer.textBgCornerRadius, 0f, 60f, { onUpdate(selectedLayer.copy(textBgCornerRadius = it)) })
                    InspectorPropertyLabel("Left Padding (${selectedLayer.textBgPaddingLeft.roundToInt()}px)")
                    InspectorSlider(selectedLayer.textBgPaddingLeft, 0f, 80f, { onUpdate(selectedLayer.copy(textBgPaddingLeft = it)) })
                    InspectorPropertyLabel("Right Padding (${selectedLayer.textBgPaddingRight.roundToInt()}px)")
                    InspectorSlider(selectedLayer.textBgPaddingRight, 0f, 80f, { onUpdate(selectedLayer.copy(textBgPaddingRight = it)) })
                    InspectorPropertyLabel("Top Padding (${selectedLayer.textBgPaddingTop.roundToInt()}px)")
                    InspectorSlider(selectedLayer.textBgPaddingTop, 0f, 80f, { onUpdate(selectedLayer.copy(textBgPaddingTop = it)) })
                    InspectorPropertyLabel("Bottom Padding (${selectedLayer.textBgPaddingBottom.roundToInt()}px)")
                    InspectorSlider(selectedLayer.textBgPaddingBottom, 0f, 80f, { onUpdate(selectedLayer.copy(textBgPaddingBottom = it)) })
                }
            }

            InspectorCardSection(title = "Curve, Type on a Path & Warp") {
                InspectorPropertyLabel("PixelLab Arc Curve (${selectedLayer.curveValue.roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.curveValue,
                    min = -100f,
                    max = 100f,
                    onValueChange = { onUpdate(selectedLayer.copy(curveValue = it)) }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                InspectorPropertyLabel("Type on a Path Preset")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextPathPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedLayer.textPathPreset == preset && selectedLayer.textPathLayerId == null,
                            onClick = { onUpdate(selectedLayer.copy(textPathPreset = preset, textPathLayerId = null)) },
                            label = { Text(preset.name.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("text_path_preset_${preset.name.lowercase()}")
                        )
                    }
                }
                val pathLayers = allLayers.filter { it.type == LayerType.PATH && it.pathNodes.size >= 2 }
                if (pathLayers.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    InspectorPropertyLabel("Or Bind to Canvas Path Layer")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pathLayers.forEach { pathLayer ->
                            FilterChip(
                                selected = selectedLayer.textPathLayerId == pathLayer.id,
                                onClick = {
                                    val nextId = if (selectedLayer.textPathLayerId == pathLayer.id) null else pathLayer.id
                                    onUpdate(selectedLayer.copy(textPathLayerId = nextId, textPathPreset = TextPathPreset.NONE))
                                },
                                label = { Text(pathLayer.name, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
                if (selectedLayer.textPathPreset != TextPathPreset.NONE || !selectedLayer.textPathLayerId.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    InspectorPropertyLabel("Path Offset (${(selectedLayer.textPathOffset * 100).roundToInt()}%)")
                    InspectorSlider(
                        value = selectedLayer.textPathOffset,
                        min = 0f,
                        max = 1f,
                        onValueChange = { onUpdate(selectedLayer.copy(textPathOffset = it)) }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InspectorPropertyLabel("Flip Text Across Path", modifier = Modifier.weight(1f))
                        Switch(
                            checked = selectedLayer.textPathFlipSide,
                            onCheckedChange = { onUpdate(selectedLayer.copy(textPathFlipSide = it)) }
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                InspectorDropdown(
                    label = "Legacy Character Warp",
                    selectedLabel = selectedLayer.warpType.name,
                    options = WarpType.entries.map { it to it.name },
                    onSelect = { warp ->
                        onUpdate(selectedLayer.copy(warpType = warp, warpValue = if (warp == WarpType.NONE) 0f else 0.4f))
                    },
                    testTagPrefix = "inspector_text_warp_dropdown"
                )
                if (selectedLayer.warpType != WarpType.NONE) {
                    Spacer(modifier = Modifier.height(8.dp))
                    InspectorPropertyLabel("Warp Intensity (${(selectedLayer.warpValue * 100).roundToInt()}%)")
                    InspectorSlider(
                        value = selectedLayer.warpValue,
                        min = -1f,
                        max = 1f,
                        onValueChange = { onUpdate(selectedLayer.copy(warpValue = it)) }
                    )
                }
            }

            if (showFontDialog) {
                FontManagerDialog(
                    selectedFont = selectedLayer.fontName.ifEmpty { "Inter" },
                    customFontRevision = customFontRevision,
                    onSelectFont = { font ->
                        onUpdate(selectedLayer.copy(fontName = font))
                        showFontDialog = false
                    },
                    onImportCustomFont = onImportCustomFont,
                    onDeleteCustomFont = onDeleteCustomFont,
                    onDismiss = { showFontDialog = false }
                )
            }
        }

        LayerType.RECTANGLE,
        LayerType.CIRCLE,
        LayerType.TRIANGLE,
        LayerType.POLYGON,
        LayerType.STAR,
        LayerType.COG,
        LayerType.CLOUD,
        LayerType.DONUT,
        LayerType.ARROW,
        LayerType.HEART,
        LayerType.CALLOUT,
        LayerType.CROSS,
        LayerType.SHIELD -> {
            ShapeInspectorSection(
                selectedLayer = selectedLayer,
                onUpdate = onUpdate
            )
        }

        LayerType.IMAGE -> {
            BackgroundRemovalCard(
                layer = selectedLayer,
                onCommitCutout = { newUri ->
                    onIntent(EditorIntent.CommitRetouchedImage(selectedLayer.id, newUri, "Remove Background"))
                },
                bgCutoutBrushMode = bgCutoutBrushMode,
                bgCutoutBrushSize = bgCutoutBrushSize,
                bgCutoutKeepStrokes = bgCutoutKeepStrokes,
                bgCutoutRemoveStrokes = bgCutoutRemoveStrokes,
                onIntent = onIntent
            )
            InspectorCardSection(title = "Image Crop & Framing") {
                FilledTonalButton(
                    onClick = { onIntent(EditorIntent.SetCropEditMode(!cropEditMode)) },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (cropEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                        contentColor = if (cropEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .testTag("inspector_interactive_crop_button")
                ) {
                    Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (cropEditMode) "Done Cropping on Canvas" else "Interactive Crop on Canvas")
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    fun applyAspectCrop(targetRatio: Float, makeCircle: Boolean = false) {
                        val w = selectedLayer.width.coerceAtLeast(1f)
                        val h = selectedLayer.height.coerceAtLeast(1f)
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
                        onUpdate(
                            selectedLayer.copy(
                                cropLeft = cL,
                                cropTop = cT,
                                cropRight = cR,
                                cropBottom = cB,
                                cornerRadius = if (makeCircle) cropDim * 0.5f else 0f
                            )
                        )
                    }
                    OutlinedButton(
                        onClick = { onUpdate(selectedLayer.copy(cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f, cornerRadius = 0f)) },
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.weight(1f).testTag("crop_preset_free")
                    ) { Text("Free", style = MaterialTheme.typography.labelSmall) }
                    OutlinedButton(
                        onClick = { applyAspectCrop(1f) },
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.weight(1f).testTag("crop_preset_1_1")
                    ) { Text("1:1", style = MaterialTheme.typography.labelSmall) }
                    OutlinedButton(
                        onClick = { applyAspectCrop(4f / 3f) },
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.weight(1f).testTag("crop_preset_4_3")
                    ) { Text("4:3", style = MaterialTheme.typography.labelSmall) }
                    OutlinedButton(
                        onClick = { applyAspectCrop(16f / 9f) },
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.weight(1f).testTag("crop_preset_16_9")
                    ) { Text("16:9", style = MaterialTheme.typography.labelSmall) }
                    OutlinedButton(
                        onClick = { applyAspectCrop(1f, makeCircle = true) },
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.weight(1.1f).testTag("crop_preset_circle")
                    ) { Text("Circle", style = MaterialTheme.typography.labelSmall) }
                }
                Spacer(modifier = Modifier.height(8.dp))
                InspectorPropertyLabel("Left Crop (${(selectedLayer.cropLeft * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.cropLeft,
                    min = 0f,
                    max = (selectedLayer.cropRight - 0.05f).coerceAtLeast(0.05f),
                    onValueChange = { onUpdate(selectedLayer.copy(cropLeft = it)) }
                )
                InspectorPropertyLabel("Right Crop (${((1f - selectedLayer.cropRight) * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.cropRight,
                    min = (selectedLayer.cropLeft + 0.05f).coerceAtMost(0.95f),
                    max = 1f,
                    onValueChange = { onUpdate(selectedLayer.copy(cropRight = it)) }
                )
                InspectorPropertyLabel("Top Crop (${(selectedLayer.cropTop * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.cropTop,
                    min = 0f,
                    max = (selectedLayer.cropBottom - 0.05f).coerceAtLeast(0.05f),
                    onValueChange = { onUpdate(selectedLayer.copy(cropTop = it)) }
                )
                InspectorPropertyLabel("Bottom Crop (${((1f - selectedLayer.cropBottom) * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.cropBottom,
                    min = (selectedLayer.cropTop + 0.05f).coerceAtMost(0.95f),
                    max = 1f,
                    onValueChange = { onUpdate(selectedLayer.copy(cropBottom = it)) }
                )
            }

            var tracePreset by remember(selectedLayer.id) { mutableStateOf(ImageTracePreset.VECTOR_6_COLOR) }
            var traceColorCount by remember(selectedLayer.id) { mutableStateOf(6f) }
            var traceSmoothing by remember(selectedLayer.id) { mutableStateOf(0.6f) }
            var traceIgnoreWhite by remember(selectedLayer.id) { mutableStateOf(true) }
            InspectorCardSection(title = "Illustrator Multi-Color Image Trace") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ImageTracePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = tracePreset == preset,
                            onClick = {
                                tracePreset = preset
                                traceColorCount = preset.defaultColors.toFloat()
                                traceSmoothing = preset.defaultSmoothing
                                traceIgnoreWhite = preset.ignoreWhite
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("inspector_trace_preset_${preset.name.lowercase()}")
                        )
                    }
                }
                InspectorPropertyLabel("Palette Colors (${traceColorCount.roundToInt()})")
                InspectorSlider(
                    value = traceColorCount,
                    min = 1f,
                    max = 16f,
                    onValueChange = { traceColorCount = it }
                )
                InspectorPropertyLabel("Path Smoothing (${(traceSmoothing * 100).roundToInt()}%)")
                InspectorSlider(
                    value = traceSmoothing,
                    min = 0.1f,
                    max = 1f,
                    onValueChange = { traceSmoothing = it }
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InspectorPropertyLabel("Ignore White Background", modifier = Modifier.weight(1f))
                    Switch(
                        checked = traceIgnoreWhite,
                        onCheckedChange = { traceIgnoreWhite = it }
                    )
                }
                FilledTonalButton(
                    onClick = {
                        onIntent(
                            EditorIntent.TraceImageLayerToVector(
                                layerId = selectedLayer.id,
                                colorCount = traceColorCount.roundToInt(),
                                smoothing = traceSmoothing,
                                cornerThreshold = tracePreset.defaultCornerThreshold,
                                ignoreWhite = traceIgnoreWhite,
                                hideOriginalImage = true
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .testTag("inspector_image_trace_run")
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Trace Image to Editable Vector Paths", fontWeight = FontWeight.Bold)
                }
            }
        }

        LayerType.PATH -> {
            var simplifyTolerance by remember(selectedLayer.id) { mutableStateOf(4f) }
            InspectorCardSection(title = "Vector Path & Pro Nodes") {
                Text(
                    text = "${selectedLayer.pathNodes.size} anchor points — drag blue nodes or cyan Bezier handles directly on canvas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InspectorPropertyLabel("Close Path Loop", modifier = Modifier.weight(1f))
                    Switch(
                        checked = selectedLayer.pathClosed,
                        onCheckedChange = { onIntent(EditorIntent.TogglePathClosed) },
                        modifier = Modifier.testTag("inspector_path_closed_switch")
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (selectedLayer.pathNodes.size > 2) {
                                onUpdate(selectedLayer.copy(pathNodes = selectedLayer.pathNodes.dropLast(1)))
                            }
                        },
                        enabled = selectedLayer.pathNodes.size > 2,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Remove Last")
                    }
                    FilledTonalButton(
                        onClick = { onIntent(EditorIntent.SetTool(ToolType.PEN)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Edit Nodes")
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                InspectorPropertyLabel("Path Simplify Tolerance (${simplifyTolerance.roundToInt()}px)")
                InspectorSlider(
                    value = simplifyTolerance,
                    min = 1f,
                    max = 20f,
                    onValueChange = { simplifyTolerance = it }
                )
                FilledTonalButton(
                    onClick = { onIntent(EditorIntent.SimplifySelectedPath(simplifyTolerance)) },
                    enabled = selectedLayer.pathNodes.size > 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .testTag("inspector_simplify_path_button")
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Simplify Vector Path")
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onIntent(EditorIntent.SmoothSelectedPath) },
                        enabled = selectedLayer.pathNodes.size >= 3,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("inspector_smooth_path_button")
                    ) {
                        Text("Smooth Handles", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { onIntent(EditorIntent.ReverseSelectedPath) },
                        enabled = selectedLayer.pathNodes.size >= 2,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("inspector_reverse_path_button")
                    ) {
                        Text("Reverse", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        LayerType.GROUP -> {
            InspectorCardSection(title = if (selectedLayer.booleanOp != null) "Boolean Composite" else "Layer Group") {
                Text(
                    text = if (selectedLayer.booleanOp != null) {
                        "Active Boolean Operation: ${selectedLayer.booleanOp}"
                    } else {
                        "Contains ${selectedLayer.childIds.size} grouped layers."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (selectedLayer.booleanOp == null) {
                    InspectorPropertyLabel("Live Non-Destructive Boolean Pathfinder")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LiveBooleanOperation.entries.forEach { op ->
                            FilterChip(
                                selected = selectedLayer.liveBooleanOp == op,
                                onClick = { onIntent(EditorIntent.CreateOrUpdateLiveBooleanGroup(op)) },
                                label = { Text(op.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("inspector_group_live_boolean_${op.name.lowercase()}")
                            )
                        }
                    }
                    if (selectedLayer.liveBooleanOp != LiveBooleanOperation.NONE) {
                        Spacer(modifier = Modifier.height(6.dp))
                        FilledTonalButton(
                            onClick = { onIntent(EditorIntent.ExpandToEditablePath(selectedLayer.id)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .testTag("inspector_expand_boolean_to_path_button")
                        ) {
                            Icon(Icons.Rounded.Timeline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Expand Live Boolean to Editable Bezier Path", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InspectorPropertyLabel("Clip Children to Group Bounds", modifier = Modifier.weight(1f))
                        Switch(
                            checked = selectedLayer.clipToGroup,
                            onCheckedChange = { onUpdate(selectedLayer.copy(clipToGroup = it)) }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
                FilledTonalButton(
                    onClick = { onIntent(EditorIntent.UngroupSelected) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inspector_ungroup_button")
                ) {
                    Icon(Icons.Rounded.Workspaces, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ungroup Layers")
                }
            }
        }

        else -> {
            InspectorCardSection(title = "Shape Info") {
                Text(
                    text = "Use the Layout, Style, and FX tabs to customize position, fills, strokes, blend modes, and 3D effects for this ${selectedLayer.type.name.lowercase().replace("_", " ")}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }
    }

    val convertibleTypes = PARAMETRIC_SHAPE_TYPES
    if (selectedLayer.type in convertibleTypes) {
        InspectorCardSection(title = "Convert to Editable Path") {
            Text(
                text = "Expand this procedural shape into editable cubic Bezier anchor points so you can sculpt individual corners and curves with the Pen tool.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.ConvertSelectedToPath) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("inspector_convert_to_path_button")
            ) {
                Icon(Icons.Rounded.Gesture, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Convert Shape to Editable Path")
            }
        }
    }

    // Illustrator Offset Path (Vector Paths, Shapes & Text)
    val offsettableTypes = convertibleTypes + LayerType.PATH + LayerType.TEXT
    if (selectedLayer.type in offsettableTypes) {
        InspectorCardSection(title = "Offset Path (Expand / Inset)", initiallyExpanded = false) {
            InspectorPropertyLabel("Offset Distance (${if (offsetDistance >= 0f) "+" else ""}${offsetDistance.roundToInt()}px)")
            InspectorSlider(
                value = offsetDistance,
                min = -60f,
                max = 60f,
                onValueChange = { offsetDistance = it }
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                InspectorPropertyLabel("Keep Original Layer", modifier = Modifier.weight(1f))
                Switch(
                    checked = offsetKeepOriginal,
                    onCheckedChange = { offsetKeepOriginal = it }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            FilledTonalButton(
                onClick = {
                    onIntent(
                        EditorIntent.ApplyOffsetPath(
                            offsetPx = offsetDistance,
                            joinStyle = selectedLayer.strokeJoin,
                            keepOriginal = offsetKeepOriginal
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("inspector_offset_path_apply")
            ) {
                Icon(Icons.Rounded.ControlCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Apply Offset Path", fontWeight = FontWeight.Bold)
            }
        }
    }

    // Illustrator Free Transform Skew & Envelope Warp Distort (Text, Paths & Shapes)
    if (selectedLayer.type in offsettableTypes || selectedLayer.type == LayerType.TEXT) {
        InspectorCardSection(
            title = "Free Transform Skew & Envelope Warp",
            initiallyExpanded = selectedLayer.envelopeWarpType != EnvelopeWarpType.NONE ||
                kotlin.math.abs(selectedLayer.skewX) > 0.5f ||
                kotlin.math.abs(selectedLayer.skewY) > 0.5f
        ) {
            InspectorPropertyLabel("Horizontal Skew (${selectedLayer.skewX.roundToInt()}°)")
            InspectorSlider(
                value = selectedLayer.skewX,
                min = -45f,
                max = 45f,
                onValueChange = { onUpdate(selectedLayer.copy(skewX = it)) }
            )
            InspectorPropertyLabel("Vertical Skew (${selectedLayer.skewY.roundToInt()}°)")
            InspectorSlider(
                value = selectedLayer.skewY,
                min = -45f,
                max = 45f,
                onValueChange = { onUpdate(selectedLayer.copy(skewY = it)) }
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            InspectorDropdown(
                label = "Envelope Preset",
                selectedLabel = selectedLayer.envelopeWarpType.label,
                options = EnvelopeWarpType.entries.map {
                    it to it.label
                },
                onSelect = { warp ->
                    onUpdate(
                        selectedLayer.copy(
                            envelopeWarpType = warp,
                            envelopeBend = if (warp == EnvelopeWarpType.NONE) 0f else if (selectedLayer.envelopeBend == 0f) 0.45f else selectedLayer.envelopeBend
                        )
                    )
                },
                testTagPrefix = "inspector_envelope_warp_dropdown"
            )
            if (selectedLayer.envelopeWarpType != EnvelopeWarpType.NONE) {
                Spacer(modifier = Modifier.height(6.dp))
                InspectorPropertyLabel("Bend (${(selectedLayer.envelopeBend * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.envelopeBend,
                    min = -1f,
                    max = 1f,
                    onValueChange = { onUpdate(selectedLayer.copy(envelopeBend = it)) }
                )
                InspectorPropertyLabel("Horizontal Distort (${(selectedLayer.envelopeDistortH * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.envelopeDistortH,
                    min = -1f,
                    max = 1f,
                    onValueChange = { onUpdate(selectedLayer.copy(envelopeDistortH = it)) }
                )
                InspectorPropertyLabel("Vertical Distort (${(selectedLayer.envelopeDistortV * 100).roundToInt()}%)")
                InspectorSlider(
                    value = selectedLayer.envelopeDistortV,
                    min = -1f,
                    max = 1f,
                    onValueChange = { onUpdate(selectedLayer.copy(envelopeDistortV = it)) }
                )
            }
        }
    }

    // Live On-Canvas Puppet Warp Rigging & Live Intertwine Weaving
    if (!selectedLayer.isGroup && selectedLayer.type != LayerType.ADJUSTMENT) {
        InspectorCardSection(
            title = "Puppet Warp Pin Rig",
            initiallyExpanded = puppetWarpEditMode || selectedLayer.puppetPins.isNotEmpty()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { onIntent(EditorIntent.SetPuppetWarpEditMode(!puppetWarpEditMode)) },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (puppetWarpEditMode) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                        contentColor = if (puppetWarpEditMode) colorScheme.onPrimaryContainer else colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("inspector_puppet_warp_toggle")
                ) {
                    Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (puppetWarpEditMode) "Done Pin Rig (${selectedLayer.puppetPins.size})" else "On-Canvas Pin Rig",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (selectedLayer.puppetPins.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onIntent(EditorIntent.ResetPuppetWarpPins(selectedLayer.id, clearAll = false)) },
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("inspector_puppet_warp_reset")
                    ) {
                        Text("Reset", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { onIntent(EditorIntent.ResetPuppetWarpPins(selectedLayer.id, clearAll = true)) },
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("inspector_puppet_warp_clear")
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (puppetWarpEditMode && selectedPuppetPinId != null && selectedLayer.puppetPins.size > 1) {
                TextButton(
                    onClick = { onIntent(EditorIntent.DeleteSelectedPuppetWarpPin) },
                    modifier = Modifier.testTag("inspector_puppet_delete_pin")
                ) {
                    Text("Remove Selected Puppet Pin", color = colorScheme.error)
                }
            }
        }

        InspectorCardSection(
            title = "Live Intertwine & Overlap Weaving",
            initiallyExpanded = intertwineWeaveMode != IntertwineInputMode.OFF || selectedLayer.intertwineZones.isNotEmpty()
        ) {
            Text(
                text = "Tap an overlap crossing or draw a freehand lasso to locally weave this layer over upper layers.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IntertwineInputMode.entries.forEach { mode ->
                    FilterChip(
                        selected = intertwineWeaveMode == mode,
                        onClick = { onIntent(EditorIntent.SetIntertwineInputMode(mode)) },
                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("inspector_intertwine_mode_${mode.name.lowercase()}")
                    )
                }
            }
            if (intertwineWeaveMode == IntertwineInputMode.TAP_ZONE) {
                InspectorPropertyLabel("Tap Weave Radius (${intertwineTapRadius.roundToInt()}px)")
                InspectorSlider(
                    value = intertwineTapRadius,
                    min = 16f,
                    max = 180f,
                    onValueChange = { onIntent(EditorIntent.SetIntertwineZoneRadius(it)) }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.AutoIntertwineSelectedLayers(intertwineTapRadius)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("inspector_intertwine_auto")
            ) {
                Icon(Icons.Rounded.AllInclusive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Auto-Weave Crossing")
            }
            InspectorPropertyLabel("Crossing Contact Shadow (${(selectedLayer.intertwineContactShadow * 100).roundToInt()}%)")
            InspectorSlider(
                value = selectedLayer.intertwineContactShadow,
                min = 0f,
                max = 1f,
                onValueChange = { sh -> onUpdate(selectedLayer.updateProStyle { copy(intertwineContactShadow = sh) }) }
            )
            if (selectedLayer.intertwineZones.isNotEmpty()) {
                OutlinedButton(
                    onClick = { onIntent(EditorIntent.ClearIntertwineZones(selectedLayer.id)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("inspector_intertwine_clear")
                ) {
                    Text("Clear Weave Zones (${selectedLayer.intertwineZones.size})")
                }
            }
        }

        if (selectedLayer.type != LayerType.IMAGE && selectedLayer.type != LayerType.TEXT) {
            InspectorCardSection(
                title = "Expand / Bake Appearance to Bezier Path",
                initiallyExpanded = IllustratorGeometryEngine.hasActiveProceduralWarpOrBrush(selectedLayer)
            ) {
                Text(
                    text = "Permanently bake Envelope Warp, 4-Corner Perspective, Puppet Warp pins, Vector Brushes, or parametric shape geometry into editable Bezier path nodes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { onIntent(EditorIntent.ExpandToEditablePath(selectedLayer.id)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .testTag("inspector_expand_to_editable_path_button")
                ) {
                    Icon(Icons.Rounded.Timeline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Expand / Bake to Editable Bezier Path", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showSaveTextStyleDialog) {
        var styleName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveTextStyleDialog = false },
            containerColor = com.example.ui.theme.LocalHyperColors.current.cardSurface,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Save to My Styles") },
            text = {
                OutlinedTextField(
                    value = styleName,
                    onValueChange = { styleName = it },
                    label = { Text("Style Name") },
                    placeholder = { Text("e.g. Sunset 3D") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onIntent(EditorIntent.SaveCurrentAsTextStyle(styleName.trim().ifEmpty { "My Style" }))
                        showSaveTextStyleDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveTextStyleDialog = false }) { Text("Cancel") }
            }
        )
    }
}
