package com.example.ui.editor

import android.graphics.Bitmap
import android.graphics.Path as AndroidPath
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.CustomBrushPreset
import com.example.data.model.CustomBrushTipType
import com.example.data.model.DesignLayer
import com.example.data.model.VectorBrushMode
import com.example.data.model.VectorBrushMotif
import com.example.data.model.encodeCustomBrushPackJson
import com.example.ui.canvas.CustomBrushAndPatternEngine
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun CustomBrushStudioSheet(
    presets: List<CustomBrushPreset>,
    activeBrushId: String?,
    selectedLayer: DesignLayer?,
    onSavePreset: (CustomBrushPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onApplyToSelected: (CustomBrushPreset) -> Unit,
    onDrawWithBrush: (CustomBrushPreset) -> Unit,
    onImportBrushPack: (String) -> Int = { 0 },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    val initialDraft = remember(activeBrushId, presets) {
        presets.firstOrNull { it.id == activeBrushId }
            ?: presets.firstOrNull()
            ?: CustomBrushPreset()
    }
    var draft by remember { mutableStateOf(initialDraft) }
    var testPoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var previewBoxSize by remember { mutableStateOf(IntSize(560, 170)) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var stampThumbBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val previewStrokeColor = remember(selectedLayer, colorScheme.primary) {
        when {
            selectedLayer != null && selectedLayer.strokeColor != 0 -> selectedLayer.strokeColor
            selectedLayer != null && selectedLayer.fillColor != 0 -> selectedLayer.fillColor
            else -> 0xFF3D5AFE.toInt()
        }
    }

    // Zero-permission Android Photo Picker for importing PNG stamps
    val pngPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    CustomBrushAndPatternEngine.importPngBrushStamp(context, uri)
                }
                if (savedPath != null) {
                    draft = draft.copy(
                        tipType = CustomBrushTipType.PNG_STAMP,
                        motif = VectorBrushMotif.PNG_STAMP,
                        stampImagePath = savedPath,
                        brushMode = if (draft.brushMode == VectorBrushMode.ART_STRETCH) VectorBrushMode.PATTERN_REPEAT else draft.brushMode
                    )
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    Toast.makeText(context, "PNG brush stamp imported", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Could not decode selected PNG stamp", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val exportPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = encodeCustomBrushPackJson(listOf(draft)) { path ->
                            CustomBrushAndPatternEngine.encodeStampToBase64(path)
                        }
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(json.toByteArray(Charsets.UTF_8))
                        }
                        true
                    }.getOrDefault(false)
                }
                Toast.makeText(
                    context,
                    if (ok) "Exported brush pack" else "Failed to export brush pack",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val importPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                val count = if (!raw.isNullOrBlank()) onImportBrushPack(raw) else 0
                Toast.makeText(
                    context,
                    if (count > 0) "Imported $count custom brush(es)" else "No valid brushes found in file",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    LaunchedEffect(draft.stampImagePath) {
        stampThumbBitmap = withContext(Dispatchers.IO) {
            CustomBrushAndPatternEngine.loadStampBitmap(draft.stampImagePath)
        }
    }

    LaunchedEffect(draft, testPoints, previewBoxSize, previewStrokeColor) {
        val w = previewBoxSize.width.coerceIn(240, 800)
        val h = previewBoxSize.height.coerceIn(110, 260)
        val customPath = if (testPoints.size >= 2) {
            CustomBrushAndPatternEngine.buildSmoothQuadraticPath(testPoints)
        } else null

        val rendered = withContext(Dispatchers.Default) {
            CustomBrushAndPatternEngine.renderBrushPreviewBitmap(
                preset = draft,
                widthPx = w,
                heightPx = h,
                strokeColor = previewStrokeColor,
                customTestPath = customPath,
                customTestPoints = testPoints.takeIf { it.size >= 2 }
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

    val builtInIds = remember {
        setOf(
            "preset_brush_ink_taper",
            "preset_brush_botanical_laurel",
            "preset_brush_sparkle_confetti",
            "preset_brush_neon_pulse"
        )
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
                .testTag("custom_brush_studio_sheet"),
            shape = MaterialTheme.shapes.extraLarge,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp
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
                        imageVector = Icons.Rounded.Brush,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Custom Brush Studio",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Create reusable vector & PNG stamp brushes",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("brush_studio_close_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Brush Studio")
                    }
                }

                // Live Interactive Stroke Preview Pad
                Surface(
                    color = colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .onSizeChanged { if (it.width > 0 && it.height > 0) previewBoxSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    testPoints = listOf(offset.x to offset.y)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val p = change.position
                                    testPoints = testPoints + (p.x to p.y)
                                }
                            )
                        }
                        .testTag("brush_studio_preview_pad")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        previewBitmap?.let { bmp ->
                            if (!bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Live custom brush stroke preview",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Surface(
                            color = colorScheme.surface.copy(alpha = 0.82f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = if (testPoints.isEmpty()) "Drag here to test stroke" else "Live Test Stroke",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        if (testPoints.isNotEmpty()) {
                            IconButton(
                                onClick = { testPoints = emptyList() },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .testTag("brush_preview_reset_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Reset preview curve",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Scrollable Editor & Preset Library
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Saved Presets Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Saved Brushes (${presets.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = colorScheme.primary
                        )
                        TextButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                draft = CustomBrushPreset(
                                    id = UUID.randomUUID().toString(),
                                    name = "My Brush ${presets.size + 1}"
                                )
                            },
                            modifier = Modifier.testTag("brush_new_draft_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New")
                        }
                    }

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
                                    .widthIn(min = 122.dp, max = 160.dp)
                                    .heightIn(min = 52.dp)
                                    .testTag("brush_preset_card_${preset.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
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
                                            text = if (preset.tipType == CustomBrushTipType.PNG_STAMP) "PNG Stamp" else preset.motif.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.78f) else colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    if (preset.id !in builtInIds) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete ${preset.name}",
                                            tint = colorScheme.error,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clickable {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onDeletePreset(preset.id)
                                                }
                                                .testTag("brush_delete_${preset.id}")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Brush Name Input
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = { draft = draft.copy(name = it.take(36)) },
                        label = { Text("Brush Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("brush_name_input")
                    )

                    // Tip Source Selector (Vector Motif vs PNG Stamp)
                    Text(
                        text = "Brush Tip Source",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = draft.tipType == CustomBrushTipType.BUILT_IN_MOTIF,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val nextMotif = if (draft.motif == VectorBrushMotif.PNG_STAMP) VectorBrushMotif.LAUREL_LEAF else draft.motif
                                draft = draft.copy(tipType = CustomBrushTipType.BUILT_IN_MOTIF, motif = nextMotif)
                            },
                            label = { Text("Vector Motif") },
                            leadingIcon = { Icon(Icons.Rounded.Brush, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("brush_tip_motif")
                        )
                        FilterChip(
                            selected = draft.tipType == CustomBrushTipType.PNG_STAMP,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                draft = draft.copy(
                                    tipType = CustomBrushTipType.PNG_STAMP,
                                    motif = VectorBrushMotif.PNG_STAMP,
                                    brushMode = if (draft.brushMode == VectorBrushMode.ART_STRETCH) VectorBrushMode.PATTERN_REPEAT else draft.brushMode
                                )
                            },
                            label = { Text("PNG Stamp") },
                            leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("brush_tip_png")
                        )
                    }

                    if (draft.tipType == CustomBrushTipType.PNG_STAMP) {
                        Surface(
                            color = colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colorScheme.surfaceContainerHighest)
                                            .border(1.dp, colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val bmp = stampThumbBitmap
                                        if (bmp != null && !bmp.isRecycled) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = "Imported PNG brush stamp",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(4.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Image,
                                                contentDescription = null,
                                                tint = colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            pngPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("brush_import_png_button")
                                    ) {
                                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (draft.stampImagePath == null) "Import PNG Stamp" else "Replace PNG Stamp",
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Tint stamp with stroke color",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurface
                                    )
                                    Switch(
                                        checked = draft.tintWithStrokeColor,
                                        onCheckedChange = { draft = draft.copy(tintWithStrokeColor = it) },
                                        modifier = Modifier.testTag("brush_tint_stamp_switch")
                                    )
                                }
                            }
                        }
                    } else {
                        val selectableMotifs = remember {
                            VectorBrushMotif.entries.filterNot {
                                it == VectorBrushMotif.CUSTOM_LAYER || it == VectorBrushMotif.PNG_STAMP
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            selectableMotifs.forEach { motif ->
                                FilterChip(
                                    selected = draft.motif == motif,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        draft = draft.copy(motif = motif)
                                    },
                                    label = { Text(motif.label) },
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .testTag("brush_motif_${motif.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Brush Flow Mode
                    Text(
                        text = "Stroke Distribution Mode",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val modes = listOf(
                            VectorBrushMode.PATTERN_REPEAT,
                            VectorBrushMode.SCATTER,
                            VectorBrushMode.ART_STRETCH
                        )
                        modes.forEach { mode ->
                            val enabled = !(draft.tipType == CustomBrushTipType.PNG_STAMP && mode == VectorBrushMode.ART_STRETCH)
                            FilterChip(
                                selected = draft.brushMode == mode,
                                enabled = enabled,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    draft = draft.copy(brushMode = mode)
                                },
                                label = { Text(mode.label, maxLines = 1) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .testTag("brush_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    // Stroke Smoothing / Stabilizer (Live & Preview)
                    Surface(
                        color = colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BrushSliderRow(
                                label = "Smooth Brush Stroke (Stabilizer)",
                                valueText = if (draft.strokeSmoothing <= 0.02f) "Off" else "${(draft.strokeSmoothing * 100).roundToInt()}%",
                                value = draft.strokeSmoothing,
                                range = 0f..1f,
                                onValueChange = { draft = draft.copy(strokeSmoothing = it) },
                                testTag = "brush_slider_smoothing"
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    0f to "Off",
                                    0.35f to "Light",
                                    0.65f to "Smooth",
                                    0.92f to "Ultra"
                                ).forEach { (level, label) ->
                                    val selected = kotlin.math.abs(draft.strokeSmoothing - level) < 0.06f
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            draft = draft.copy(strokeSmoothing = level)
                                        },
                                        label = { Text(label, maxLines = 1) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("brush_smooth_preset_${label.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    // Dynamics Sliders
                    BrushSliderRow(
                        label = "Brush Size",
                        valueText = "${draft.strokeWidth.roundToInt()} px",
                        value = draft.strokeWidth,
                        range = 4f..64f,
                        onValueChange = { draft = draft.copy(strokeWidth = it) },
                        testTag = "brush_slider_size"
                    )
                    BrushSliderRow(
                        label = "Spacing",
                        valueText = "${draft.spacingPx.roundToInt()} px",
                        value = draft.spacingPx,
                        range = 6f..100f,
                        onValueChange = { draft = draft.copy(spacingPx = it) },
                        testTag = "brush_slider_spacing"
                    )
                    BrushSliderRow(
                        label = "Scatter Jitter",
                        valueText = "${draft.scatterJitterPx.roundToInt()} px",
                        value = draft.scatterJitterPx,
                        range = 0f..80f,
                        onValueChange = { draft = draft.copy(scatterJitterPx = it) },
                        testTag = "brush_slider_scatter"
                    )
                    BrushSliderRow(
                        label = "Scale Jitter",
                        valueText = "${(draft.scaleJitter * 100).roundToInt()}%",
                        value = draft.scaleJitter,
                        range = 0f..0.85f,
                        onValueChange = { draft = draft.copy(scaleJitter = it) },
                        testTag = "brush_slider_scale_jitter"
                    )
                    BrushSliderRow(
                        label = "Base Rotation",
                        valueText = "${draft.baseRotationDeg.roundToInt()}°",
                        value = draft.baseRotationDeg,
                        range = 0f..360f,
                        onValueChange = { draft = draft.copy(baseRotationDeg = it) },
                        testTag = "brush_slider_rotation"
                    )
                    BrushSliderRow(
                        label = "Angle Jitter",
                        valueText = "${draft.angleJitterDeg.roundToInt()}°",
                        value = draft.angleJitterDeg,
                        range = 0f..180f,
                        onValueChange = { draft = draft.copy(angleJitterDeg = it) },
                        testTag = "brush_slider_angle_jitter"
                    )
                    BrushSliderRow(
                        label = "Start Taper",
                        valueText = "${(draft.taperStart * 100).roundToInt()}%",
                        value = draft.taperStart,
                        range = 0f..1f,
                        onValueChange = { draft = draft.copy(taperStart = it) },
                        testTag = "brush_slider_taper_start"
                    )
                    BrushSliderRow(
                        label = "End Taper",
                        valueText = "${(draft.taperEnd * 100).roundToInt()}%",
                        value = draft.taperEnd,
                        range = 0f..1f,
                        onValueChange = { draft = draft.copy(taperEnd = it) },
                        testTag = "brush_slider_taper_end"
                    )
                    BrushSliderRow(
                        label = "Opacity",
                        valueText = "${(draft.opacity * 100).roundToInt()}%",
                        value = draft.opacity,
                        range = 0.1f..1f,
                        onValueChange = { draft = draft.copy(opacity = it) },
                        testTag = "brush_slider_opacity"
                    )

                    // Stylus Pressure Dynamics
                    Text(
                        text = "Stylus Pressure Dynamics",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.primary
                    )
                    BrushSliderRow(
                        label = "Pressure → Size",
                        valueText = "${(draft.pressureSizeSensitivity * 100).roundToInt()}%",
                        value = draft.pressureSizeSensitivity,
                        range = 0f..1f,
                        onValueChange = { draft = draft.copy(pressureSizeSensitivity = it) },
                        testTag = "brush_slider_pressure_size"
                    )
                    BrushSliderRow(
                        label = "Pressure → Opacity",
                        valueText = "${(draft.pressureOpacitySensitivity * 100).roundToInt()}%",
                        value = draft.pressureOpacitySensitivity,
                        range = 0f..1f,
                        onValueChange = { draft = draft.copy(pressureOpacitySensitivity = it) },
                        testTag = "brush_slider_pressure_opacity"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Follow stroke direction (tangent)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurface
                        )
                        Switch(
                            checked = draft.followTangent,
                            onCheckedChange = { draft = draft.copy(followTangent = it) },
                            modifier = Modifier.testTag("brush_follow_tangent_switch")
                        )
                    }

                    // Preset Management: Duplicate & Shareable Pack Import/Export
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
                                onSavePreset(dup)
                                Toast.makeText(context, "Duplicated '${dup.name}'", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("brush_duplicate_preset_button"),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Duplicate", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val safeName = draft.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "brush" }
                                exportPackLauncher.launch("${safeName}.pvbrush.json")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("brush_export_pack_button"),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export Pack", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                importPackLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("brush_import_pack_button"),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Import", style = MaterialTheme.typography.labelSmall, maxLines = 1)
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
                                name = draft.name.ifBlank { "Custom Brush" },
                                createdAt = System.currentTimeMillis()
                            )
                            draft = toSave
                            onSavePreset(toSave)
                            Toast.makeText(context, "Saved brush '${toSave.name}'", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("brush_save_preset_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save", maxLines = 1)
                    }

                    if (selectedLayer != null) {
                        FilledTonalButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSavePreset(draft.copy(name = draft.name.ifBlank { "Custom Brush" }))
                                onApplyToSelected(draft)
                                onDismiss()
                            },
                            modifier = Modifier
                                .weight(1.1f)
                                .heightIn(min = 48.dp)
                                .testTag("brush_apply_layer_button"),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Apply", maxLines = 1)
                        }
                    }

                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val ready = draft.copy(name = draft.name.ifBlank { "Custom Brush" })
                            onSavePreset(ready)
                            onDrawWithBrush(ready)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = 48.dp)
                            .testTag("brush_draw_active_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Draw", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun BrushSliderRow(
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
