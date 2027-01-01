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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DesignLayer
import com.example.data.model.GlobalSwatch
import com.example.data.model.LayerType
import com.example.ui.canvas.loadLayerBitmapForRetouch
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun ColorPickerDialog(
    recentColors: List<Int>,
    onColorSelected: (Int) -> Unit,
    onDismiss: () -> Unit,
    onEyedropperClick: () -> Unit,
    initialColor: Int = 0xFF263CD9.toInt(),
    customPalettes: List<CustomColorPalette> = emptyList(),
    onCreatePalette: (String, Int) -> Unit = { _, _ -> },
    onDeletePalette: (String) -> Unit = {},
    onAddColorToPalette: (String, Int) -> Unit = { _, _ -> },
    onRemoveColorFromPalette: (String, Int) -> Unit = { _, _ -> },
    globalSwatches: List<GlobalSwatch> = emptyList(),
    activeSwatchId: String? = null,
    onUpsertGlobalSwatch: (String?, String, Int) -> Unit = { _, _, _ -> },
    onBindGlobalSwatch: (String?) -> Unit = {},
    onDeleteGlobalSwatch: (String) -> Unit = {},
    artboardBackgroundColor: Int = 0xFFFFFFFF.toInt(),
    imageLayers: List<DesignLayer> = emptyList()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    var pickerTab by remember { mutableStateOf(0) } // 0 = Picker & Swatches, 1 = Harmony & Photo Extract
    var extractedPhotoColors by remember { mutableStateOf<List<Int>>(emptyList()) }
    var isExtractingPhoto by remember { mutableStateOf(false) }
    val seedColor = if (initialColor == 0) 0xFF263CD9.toInt() else initialColor

    var r by remember(seedColor) { mutableStateOf(android.graphics.Color.red(seedColor).toFloat()) }
    var g by remember(seedColor) { mutableStateOf(android.graphics.Color.green(seedColor).toFloat()) }
    var b by remember(seedColor) { mutableStateOf(android.graphics.Color.blue(seedColor).toFloat()) }
    var a by remember(seedColor) { mutableStateOf(android.graphics.Color.alpha(seedColor).toFloat().coerceAtLeast(1f)) }

    val currentColor = Color(r.roundToInt(), g.roundToInt(), b.roundToInt(), a.roundToInt())
    val currentArgb = currentColor.toArgb()

    var hexDraft by remember(seedColor) {
        mutableStateOf(String.format("#%02X%02X%02X%02X", a.roundToInt(), r.roundToInt(), g.roundToInt(), b.roundToInt()))
    }
    var hexEditing by remember { mutableStateOf(false) }

    LaunchedEffect(r, g, b, a) {
        if (!hexEditing) {
            hexDraft = String.format("#%02X%02X%02X%02X", a.roundToInt(), r.roundToInt(), g.roundToInt(), b.roundToInt())
        }
    }

    var activePaletteId by remember(customPalettes.size) {
        mutableStateOf(customPalettes.firstOrNull()?.id)
    }
    val activePalette = customPalettes.find { it.id == activePaletteId } ?: customPalettes.firstOrNull()
    var showNewPaletteDialog by remember { mutableStateOf(false) }
    var showNewGlobalSwatchDialog by remember { mutableStateOf(false) }
    val linkedGlobalSwatch = globalSwatches.find { it.id == activeSwatchId }

    val presetPalettes = listOf(
        Color(0xFF263CD9), Color(0xFF3D5AFE), Color(0xFF00BCD4), Color(0xFF4CAF50),
        Color(0xFFFFEB3B), Color(0xFFFF9800), Color(0xFFE91E63), Color(0xFF9C27B0),
        Color(0xFFFFFFFF), Color(0xFFB0BEC5), Color(0xFF37474F), Color(0xFF000000)
    )

    fun applyColorInt(argb: Int) {
        hexEditing = false
        r = android.graphics.Color.red(argb).toFloat()
        g = android.graphics.Color.green(argb).toFloat()
        b = android.graphics.Color.blue(argb).toFloat()
        a = android.graphics.Color.alpha(argb).toFloat()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp)
                .testTag("color_picker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Custom Palette Studio",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close color picker",
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Tab switcher: Picker vs Harmony & Photo Extract
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = pickerTab == 0,
                        onClick = { pickerTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.testTag("color_picker_tab_picker")
                    ) { Text("Picker & Swatches", style = MaterialTheme.typography.labelSmall) }
                    SegmentedButton(
                        selected = pickerTab == 1,
                        onClick = { pickerTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.testTag("color_picker_tab_harmony")
                    ) { Text("Harmony & Extract", style = MaterialTheme.typography.labelSmall) }
                }

                // Active visual swatch, Hex Input & Eyedropper button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(currentColor)
                            .border(1.dp, colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                    )

                    OutlinedTextField(
                        value = hexDraft,
                        onValueChange = { raw ->
                            hexEditing = true
                            hexDraft = raw.uppercase()
                            val clean = raw.trim().removePrefix("#")
                            if (clean.length == 6 || clean.length == 8) {
                                runCatching {
                                    val parsed = if (clean.length == 6) {
                                        (0xFF000000L or clean.toLong(16)).toInt()
                                    } else {
                                        clean.toLong(16).toInt()
                                    }
                                    r = android.graphics.Color.red(parsed).toFloat()
                                    g = android.graphics.Color.green(parsed).toFloat()
                                    b = android.graphics.Color.blue(parsed).toFloat()
                                    a = android.graphics.Color.alpha(parsed).toFloat()
                                }
                            }
                        },
                        label = { Text("HEX (#AARRGGBB)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("color_picker_hex_input")
                    )

                    FilledTonalIconButton(
                        onClick = onEyedropperClick,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("color_picker_eyedropper_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Colorize,
                            contentDescription = "Eyedropper Sampler"
                        )
                    }
                }

                // WCAG Contrast Badge against active Artboard Background
                val contrastRatio = remember(currentArgb, artboardBackgroundColor) {
                    ColorHarmonyEngine.computeContrastRatio(currentArgb, artboardBackgroundColor)
                }
                val contrastGrade = remember(contrastRatio) {
                    ColorHarmonyEngine.contrastGradeLabel(contrastRatio)
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("wcag_contrast_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(artboardBackgroundColor))
                                    .border(1.dp, colorScheme.outline, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Aa", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = currentColor)
                            }
                            Text(
                                "WCAG Contrast vs Artboard",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                String.format("%.2f:1", contrastRatio),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (contrastRatio >= 4.5f) colorScheme.primaryContainer else colorScheme.errorContainer
                            ) {
                                Text(
                                    contrastGrade,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (contrastRatio >= 4.5f) colorScheme.onPrimaryContainer else colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                if (pickerTab == 1) {
                    // Color Harmonies Section
                    val harmonies = remember(currentArgb) { ColorHarmonyEngine.computeHarmonies(currentArgb) }
                    Column(
                        modifier = Modifier.fillMaxWidth().testTag("color_harmony_section"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Color Harmonies",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        harmonies.forEach { set ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        set.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurface,
                                        modifier = Modifier.width(88.dp)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        set.colors.forEach { argb ->
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(argb))
                                                    .border(
                                                        width = if (argb == currentArgb) 2.5.dp else 1.dp,
                                                        color = if (argb == currentArgb) colorScheme.primary else colorScheme.outlineVariant,
                                                        shape = CircleShape
                                                    )
                                                    .clickable { applyColorInt(argb) }
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            val palName = "${set.name} Harmony"
                                            onCreatePalette(palName, set.colors.first())
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text("+Save", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    // Photo Palette Extractor (K-Means)
                    Column(
                        modifier = Modifier.fillMaxWidth().testTag("photo_palette_extractor_section"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Extract Palette from Photo Layer",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.tertiary,
                            fontWeight = FontWeight.Bold
                        )
                        val validPhotos = remember(imageLayers) {
                            imageLayers.filter { it.type == LayerType.IMAGE && !it.imageAssetUri.isNullOrBlank() }
                        }
                        if (validPhotos.isEmpty()) {
                            Text(
                                "Import a Photo layer onto your canvas to extract its dominant color palette automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                validPhotos.forEach { imgLayer ->
                                    AssistChip(
                                        onClick = {
                                            isExtractingPhoto = true
                                            scope.launch {
                                                val palette = withContext(Dispatchers.Default) {
                                                    val bmp = loadLayerBitmapForRetouch(context, imgLayer.imageAssetUri, maxDim = 320)
                                                    if (bmp != null) {
                                                        val res = ColorHarmonyEngine.extractPhotoPalette(bmp, colorCount = 6)
                                                        bmp.recycle()
                                                        res
                                                    } else emptyList()
                                                }
                                                extractedPhotoColors = palette
                                                isExtractingPhoto = false
                                            }
                                        },
                                        label = { Text(imgLayer.name, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("extract_photo_btn_${imgLayer.id}")
                                    )
                                }
                            }
                            if (isExtractingPhoto) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            } else if (extractedPhotoColors.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    extractedPhotoColors.forEach { argb ->
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(Color(argb))
                                                .border(1.5.dp, colorScheme.outlineVariant, CircleShape)
                                                .clickable { applyColorInt(argb) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                // RGBA Sliders
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ColorSliderRow(label = "Red (R)", value = r, color = Color(0xFFE53935), onValueChange = { hexEditing = false; r = it })
                    ColorSliderRow(label = "Green (G)", value = g, color = Color(0xFF43A047), onValueChange = { hexEditing = false; g = it })
                    ColorSliderRow(label = "Blue (B)", value = b, color = Color(0xFF1E88E5), onValueChange = { hexEditing = false; b = it })
                    ColorSliderRow(label = "Alpha", value = a, color = colorScheme.onSurface, onValueChange = { hexEditing = false; a = it })
                }

                HorizontalDivider(color = colorScheme.outlineVariant)

                // Illustrator-Style Linked Global Color Swatches
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                tint = colorScheme.tertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Global Linked Swatches",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.tertiary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (linkedGlobalSwatch != null) {
                                TextButton(
                                    onClick = {
                                        onUpsertGlobalSwatch(linkedGlobalSwatch.id, linkedGlobalSwatch.name, currentArgb)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier
                                        .height(32.dp)
                                        .testTag("global_swatch_update_linked_button")
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("Update Linked", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton(
                                onClick = { showNewGlobalSwatchDialog = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("global_swatch_new_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text("Global", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    if (globalSwatches.isEmpty()) {
                        Text(
                            text = "Create a Global Swatch to link multiple layers—editing it updates every linked layer live.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            globalSwatches.forEach { swatch ->
                                val isBound = swatch.id == activeSwatchId
                                InputChip(
                                    selected = isBound,
                                    onClick = {
                                        applyColorInt(swatch.colorArgb)
                                        onBindGlobalSwatch(swatch.id)
                                    },
                                    label = { Text(swatch.name, style = MaterialTheme.typography.labelSmall) },
                                    avatar = {
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(Color(swatch.colorArgb))
                                                .border(1.dp, colorScheme.outlineVariant, CircleShape)
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Delete global swatch",
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable { onDeleteGlobalSwatch(swatch.id) }
                                        )
                                    },
                                    modifier = Modifier.testTag("global_swatch_chip_${swatch.id}")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant)

                // Saved Custom Offline Palettes
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Offline Brand Palettes",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (activePalette != null) {
                                TextButton(
                                    onClick = { onAddColorToPalette(activePalette.id, currentArgb) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier
                                        .height(32.dp)
                                        .testTag("color_picker_save_swatch_button")
                                ) {
                                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Save", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton(
                                onClick = { showNewPaletteDialog = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("color_picker_new_palette_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text("New", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    if (customPalettes.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            customPalettes.forEach { pal ->
                                FilterChip(
                                    selected = pal.id == activePalette?.id,
                                    onClick = { activePaletteId = pal.id },
                                    label = { Text(pal.name, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("palette_chip_${pal.id}")
                                )
                            }
                        }
                    }

                    if (activePalette != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            activePalette.colors.forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (argb == currentArgb) 2.5.dp else 1.5.dp,
                                            color = if (argb == currentArgb) colorScheme.primary else colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                        .clickable { applyColorInt(argb) }
                                )
                            }
                            if (customPalettes.size > 1) {
                                IconButton(
                                    onClick = { onDeletePalette(activePalette.id) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete palette",
                                        tint = colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant)

                // Preset Swatches
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Studio Swatches",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    presetPalettes.chunked(6).forEach { rowSwatches ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            rowSwatches.forEach { swatch ->
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(1.5.dp, colorScheme.outlineVariant, CircleShape)
                                        .clickable { applyColorInt(swatch.toArgb()) }
                                )
                            }
                        }
                    }
                }

                if (recentColors.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Recent & Sampled Colors",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            recentColors.take(8).forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(1.5.dp, colorScheme.outlineVariant, CircleShape)
                                        .clickable { applyColorInt(argb) }
                                )
                            }
                        }
                    }
                }
                } // end pickerTab == 0

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("color_picker_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onColorSelected(currentArgb) },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("color_picker_apply_button")
                    ) {
                        Text("Apply Color", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showNewPaletteDialog) {
        var paletteName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewPaletteDialog = false },
            containerColor = com.example.ui.theme.LocalHyperColors.current.cardSurface,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(24.dp),
            title = { Text("New Offline Palette") },
            text = {
                OutlinedTextField(
                    value = paletteName,
                    onValueChange = { paletteName = it },
                    label = { Text("Palette Name (e.g. Brand 2026)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_palette_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = paletteName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreatePalette(trimmed, currentArgb)
                        }
                        showNewPaletteDialog = false
                    },
                    modifier = Modifier.testTag("confirm_new_palette_button")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewPaletteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showNewGlobalSwatchDialog) {
        var swatchName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewGlobalSwatchDialog = false },
            containerColor = com.example.ui.theme.LocalHyperColors.current.cardSurface,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(24.dp),
            title = { Text("New Global Linked Swatch") },
            text = {
                OutlinedTextField(
                    value = swatchName,
                    onValueChange = { swatchName = it },
                    label = { Text("Swatch Name (e.g. Brand Accent)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_global_swatch_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = swatchName.trim().ifEmpty { "Global ${globalSwatches.size + 1}" }
                        onUpsertGlobalSwatch(null, trimmed, currentArgb)
                        showNewGlobalSwatchDialog = false
                    },
                    modifier = Modifier.testTag("confirm_new_global_swatch_button")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewGlobalSwatchDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun ColorSliderRow(
    label: String,
    value: Float,
    color: Color,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value.roundToInt().toString(),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFontFamily,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        StudioSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier.height(30.dp)
        )
    }
}
