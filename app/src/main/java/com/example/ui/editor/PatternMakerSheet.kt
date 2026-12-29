package com.example.ui.editor

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesomeMosaic
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatPaint
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.CustomPatternPreset
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.SeamlessPatternLayout
import com.example.data.model.encodeCustomPatternPackJson
import com.example.ui.canvas.CustomBrushAndPatternEngine
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun PatternMakerSheet(
    presets: List<CustomPatternPreset>,
    selectedLayers: List<DesignLayer>,
    onSavePattern: (CustomPatternPreset) -> Unit,
    onDeletePattern: (String) -> Unit,
    onApplyAsLayerFill: (CustomPatternPreset) -> Unit,
    onApplyToCanvas: (CustomPatternPreset) -> Unit,
    onClearFillFromSelected: () -> Unit,
    onImportPatternPack: (String) -> Int = { 0 },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    val initialDraft = remember(presets) {
        presets.firstOrNull() ?: CustomPatternPreset()
    }
    var draft by remember { mutableStateOf(initialDraft) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val exportPatternPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = encodeCustomPatternPackJson(listOf(draft))
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(json.toByteArray(Charsets.UTF_8))
                        }
                        true
                    }.getOrDefault(false)
                }
                Toast.makeText(
                    context,
                    if (ok) "Exported pattern pack" else "Failed to export pattern pack",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val importPatternPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                val count = if (!raw.isNullOrBlank()) onImportPatternPack(raw) else 0
                Toast.makeText(
                    context,
                    if (count > 0) "Imported $count seamless pattern(s)" else "No valid patterns found in file",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val builtInIds = remember {
        setOf(
            "preset_pattern_celestial_drop",
            "preset_pattern_teal_hex",
            "preset_pattern_terrazzo_brick"
        )
    }

    val bgSwatches = remember {
        listOf(
            0 to "Clear",
            0xFFFFFFFF.toInt() to "White",
            0xFFFDF8F0.toInt() to "Cream",
            0xFF1A237E.toInt() to "Navy",
            0xFF004D40.toInt() to "Forest",
            0xFF1E293B.toInt() to "Slate",
            0xFFEF5350.toInt() to "Coral",
            0xFF5C6BC0.toInt() to "Indigo"
        )
    }

    LaunchedEffect(draft) {
        val rendered = withContext(Dispatchers.Default) {
            CustomBrushAndPatternEngine.renderPatternPreviewBitmap(
                context = context,
                preset = draft,
                previewWidthPx = 640,
                previewHeightPx = 300
            )
        }
        val old = previewBitmap
        previewBitmap = rendered
        old?.let { if (!it.isRecycled) it.recycle() }
    }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    val selectedHasCustomPattern = remember(selectedLayers) {
        selectedLayers.any { it.customPatternEnabled }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 580.dp)
                .fillMaxHeight(0.88f)
                .testTag("pattern_maker_sheet"),
            shape = MaterialTheme.shapes.extraLarge,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesomeMosaic,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Seamless Pattern Maker",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Grid, Brick, Half-Drop & Hex live repeat studio",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("pattern_maker_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close Pattern Maker")
                    }
                }

                // Live Seamless Repeat Preview Canvas
                Surface(
                    color = colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(156.dp)
                        .testTag("pattern_maker_live_preview")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        previewBitmap?.let { bmp ->
                            if (!bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Live seamless repeating pattern preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Surface(
                            color = colorScheme.surface.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "LIVE ${draft.layout.label.uppercase()} REPEAT",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Capture Selected Canvas Layers Action
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val captured = CustomPatternPreset.captureFromLayers(
                            sourceLayers = selectedLayers,
                            name = if (selectedLayers.size == 1) "${selectedLayers.first().name} Pattern" else "Artwork Pattern",
                            layout = draft.layout,
                            backgroundColor = draft.backgroundColor
                        ).copy(
                            spacingX = draft.spacingX,
                            spacingY = draft.spacingY,
                            scale = draft.scale,
                            rotationDeg = draft.rotationDeg,
                            opacity = draft.opacity
                        )
                        draft = captured
                        Toast.makeText(context, "Captured ${selectedLayers.size} layer(s) into seamless tile", Toast.LENGTH_SHORT).show()
                    },
                    enabled = selectedLayers.isNotEmpty(),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pattern_capture_selected_button")
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (selectedLayers.isNotEmpty()) {
                            "Capture Selected Layer${if (selectedLayers.size > 1) "s (${selectedLayers.size})" else ""} into Tile"
                        } else {
                            "Select canvas layers to capture as tile"
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Scrollable Controls & Saved Patterns
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Saved Patterns Strip
                    Text(
                        text = "Saved Patterns (${presets.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.primary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { preset ->
                            val isSelected = preset.id == draft.id
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    draft = preset
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerLow,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) colorScheme.primary else colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .widthIn(min = 128.dp, max = 170.dp)
                                    .heightIn(min = 52.dp)
                                    .testTag("pattern_preset_card_${preset.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (preset.backgroundColor != 0) Color(preset.backgroundColor)
                                                else colorScheme.surfaceContainerHighest
                                            )
                                            .border(1.dp, colorScheme.outlineVariant, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.GridView,
                                            contentDescription = null,
                                            tint = if (preset.backgroundColor == 0xFFFFFFFF.toInt() || preset.backgroundColor == 0xFFFDF8F0.toInt() || preset.backgroundColor == 0) {
                                                colorScheme.primary
                                            } else Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = preset.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = preset.layout.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.78f) else colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    if (preset.id !in builtInIds) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete ${preset.name}",
                                            tint = colorScheme.error,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clickable {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onDeletePattern(preset.id)
                                                }
                                                .testTag("pattern_delete_${preset.id}")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Pattern Name
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = { draft = draft.copy(name = it.take(36)) },
                        label = { Text("Pattern Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pattern_name_input")
                    )

                    // Repeat Layout Selector (Grid, Brick, Half-Drop, Hex)
                    Text(
                        text = "Repeat Layout",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SeamlessPatternLayout.entries.forEach { layout ->
                            FilterChip(
                                selected = draft.layout == layout,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    draft = draft.copy(layout = layout)
                                },
                                label = {
                                    Text(
                                        text = layout.label,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("pattern_layout_${layout.name.lowercase()}")
                            )
                        }
                    }

                    // Tile Background Color Swatches
                    Text(
                        text = "Tile Background",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        bgSwatches.forEachIndexed { idx, (argb, label) ->
                            val selected = draft.backgroundColor == argb
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    draft = draft.copy(backgroundColor = argb)
                                },
                                shape = CircleShape,
                                color = if (argb == 0) colorScheme.surfaceContainerHighest else Color(argb),
                                border = BorderStroke(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) colorScheme.primary else colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("pattern_bg_swatch_$idx")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (argb == 0) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = label,
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = label,
                                            tint = if (argb == 0xFFFFFFFF.toInt() || argb == 0xFFFDF8F0.toInt()) Color.Black else Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Geometry Sliders
                    PatternSliderRow(
                        label = "Tile Scale",
                        valueText = "${String.format("%.2f", draft.scale)}x",
                        value = draft.scale,
                        range = 0.25f..3.0f,
                        onValueChange = { draft = draft.copy(scale = it) },
                        testTag = "pattern_slider_scale"
                    )
                    PatternSliderRow(
                        label = "Horizontal Spacing",
                        valueText = "${draft.spacingX.roundToInt()} px",
                        value = draft.spacingX,
                        range = 0f..140f,
                        onValueChange = { draft = draft.copy(spacingX = it) },
                        testTag = "pattern_slider_spacing_x"
                    )
                    PatternSliderRow(
                        label = "Vertical Spacing",
                        valueText = "${draft.spacingY.roundToInt()} px",
                        value = draft.spacingY,
                        range = 0f..140f,
                        onValueChange = { draft = draft.copy(spacingY = it) },
                        testTag = "pattern_slider_spacing_y"
                    )
                    PatternSliderRow(
                        label = "Pattern Rotation",
                        valueText = "${draft.rotationDeg.roundToInt()}°",
                        value = draft.rotationDeg,
                        range = -180f..180f,
                        onValueChange = { draft = draft.copy(rotationDeg = it) },
                        testTag = "pattern_slider_rotation"
                    )
                    PatternSliderRow(
                        label = "Opacity",
                        valueText = "${(draft.opacity * 100).roundToInt()}%",
                        value = draft.opacity,
                        range = 0.1f..1f,
                        onValueChange = { draft = draft.copy(opacity = it) },
                        testTag = "pattern_slider_opacity"
                    )

                    // Direct Tile Composer Strip (add motifs, mirror, rotate directly inside Pattern Maker)
                    Text(
                        text = "Direct Tile Composer (${draft.decodeTileLayers().size} element${if (draft.decodeTileLayers().size == 1) "" else "s"})",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.primary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                draft = draft.addQuickMotifToTile(LayerType.STAR, 0xFFFFB300.toInt())
                            },
                            label = { Text("+ Star") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            modifier = Modifier.heightIn(min = 40.dp).testTag("pattern_tile_add_star")
                        )
                        AssistChip(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                draft = draft.addQuickMotifToTile(LayerType.CIRCLE, 0xFF00BFA5.toInt())
                            },
                            label = { Text("+ Dot") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            modifier = Modifier.heightIn(min = 40.dp).testTag("pattern_tile_add_dot")
                        )
                        AssistChip(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                draft = draft.addQuickMotifToTile(LayerType.POLYGON, 0xFFE91E63.toInt())
                            },
                            label = { Text("+ Poly") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            modifier = Modifier.heightIn(min = 40.dp).testTag("pattern_tile_add_poly")
                        )
                        AssistChip(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                draft = draft.mirrorTileLayers(horizontal = true)
                            },
                            label = { Text("Flip H") },
                            leadingIcon = { Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            modifier = Modifier.heightIn(min = 40.dp).testTag("pattern_tile_flip_h")
                        )
                        AssistChip(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                draft = draft.rotateTileLayers(45f)
                            },
                            label = { Text("Rot 45°") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            modifier = Modifier.heightIn(min = 40.dp).testTag("pattern_tile_rotate_45")
                        )
                    }

                    // Standalone Seamless Tile Export (PNG / SVG) + Pack Share/Import
                    Text(
                        text = "Export Standalone Tile & Packs",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    val uri = withContext(Dispatchers.IO) {
                                        CustomBrushAndPatternEngine.exportStandalonePatternTile(context, draft, asSvg = false)
                                    }
                                    Toast.makeText(
                                        context,
                                        if (uri != null) "Saved seamless PNG tile to Downloads/PixelVectStudio" else "Tile PNG export failed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("pattern_export_tile_png_button"),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Tile PNG", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    val uri = withContext(Dispatchers.IO) {
                                        CustomBrushAndPatternEngine.exportStandalonePatternTile(context, draft, asSvg = true)
                                    }
                                    Toast.makeText(
                                        context,
                                        if (uri != null) "Saved seamless SVG tile to Downloads/PixelVectStudio" else "Tile SVG export failed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("pattern_export_tile_svg_button"),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Tile SVG", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val dup = draft.copy(
                                    id = UUID.randomUUID().toString(),
                                    name = "${draft.name.take(28)} Copy",
                                    createdAt = System.currentTimeMillis()
                                )
                                draft = dup
                                onSavePattern(dup)
                                Toast.makeText(context, "Duplicated '${dup.name}'", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("pattern_duplicate_preset_button"),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Duplicate", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val safeName = draft.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "pattern" }
                                exportPatternPackLauncher.launch("${safeName}.pvpat.json")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("pattern_export_pack_button"),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export Pack", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                importPatternPackLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("pattern_import_pack_button"),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Import", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }

                    if (selectedHasCustomPattern) {
                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClearFillFromSelected()
                                onDismiss()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .testTag("pattern_clear_fill_button")
                        ) {
                            Text("Remove Pattern Fill from Selected Layer")
                        }
                    }
                }

                // Bottom Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val toSave = draft.copy(
                                id = if (draft.id in builtInIds) UUID.randomUUID().toString() else draft.id,
                                name = draft.name.ifBlank { "Custom Pattern" },
                                createdAt = System.currentTimeMillis()
                            )
                            draft = toSave
                            onSavePattern(toSave)
                            Toast.makeText(context, "Saved pattern '${toSave.name}'", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("pattern_save_preset_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save", maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val ready = draft.copy(name = draft.name.ifBlank { "Custom Pattern" })
                            onSavePattern(ready)
                            onApplyToCanvas(ready)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1.1f)
                            .heightIn(min = 48.dp)
                            .testTag("pattern_apply_canvas_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Default.Wallpaper, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Canvas", maxLines = 1)
                    }

                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val ready = draft.copy(name = draft.name.ifBlank { "Custom Pattern" })
                            onSavePattern(ready)
                            onApplyAsLayerFill(ready)
                            onDismiss()
                        },
                        enabled = selectedLayers.isNotEmpty(),
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = 48.dp)
                            .testTag("pattern_apply_fill_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Default.FormatPaint, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Fill Layer", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun PatternSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurface
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = MonoFontFamily,
                color = colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        StudioSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.testTag(testTag)
        )
    }
}
