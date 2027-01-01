package com.example.ui.editor

import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.DesignLayer
import com.example.ui.theme.MonoFontFamily
import java.io.File
import kotlin.math.roundToInt

internal class InspectorAccordionController(initialExpandedTitle: String? = null) {
    var activeTitle by mutableStateOf(initialExpandedTitle)
    var initialized by mutableStateOf(initialExpandedTitle != null)
}

internal val LocalInspectorAccordion = staticCompositionLocalOf<InspectorAccordionController?> { null }

@Composable
internal fun InspectorCardSection(
    title: String,
    initiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accordion = LocalInspectorAccordion.current
    var fallbackExpanded by remember(title) { mutableStateOf(initiallyExpanded) }

    SideEffect {
        if (accordion != null && !accordion.initialized && initiallyExpanded) {
            accordion.activeTitle = title
            accordion.initialized = true
        }
    }

    val expanded = if (accordion != null) {
        accordion.activeTitle == title || (!accordion.initialized && initiallyExpanded)
    } else {
        fallbackExpanded
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (expanded) colorScheme.surfaceContainerLowest else colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (accordion != null) {
                            accordion.initialized = true
                            accordion.activeTitle = if (expanded) null else title
                        } else {
                            fallbackExpanded = !fallbackExpanded
                        }
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (expanded) colorScheme.primary else colorScheme.outlineVariant)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (expanded) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (expanded) colorScheme.primary else colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = if (expanded) colorScheme.primary else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(6.dp))
                content()
            }
        }
    }
}

@Composable
internal fun InspectorPropertyLabel(label: String, modifier: Modifier = Modifier) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(bottom = 2.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors()
) {
    val clampedValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val sliderState = remember(valueRange, steps) {
        SliderState(
            value = clampedValue,
            steps = steps,
            trackRange = valueRange
        )
    }
    SideEffect {
        if (!sliderState.isDragging && kotlin.math.abs(sliderState.value - clampedValue) > 1e-4f) {
            sliderState.value = clampedValue
        }
    }
    Slider(
        state = sliderState,
        onValueChange = { next ->
            sliderState.value = next
            latestOnValueChange(next)
        },
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors()
) {
    val clampedStart = value.start.coerceIn(valueRange.start, valueRange.endInclusive)
    val clampedEnd = value.endInclusive.coerceIn(clampedStart, valueRange.endInclusive)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val rangeState = remember(valueRange, steps) {
        RangeSliderState(
            startValue = clampedStart,
            endValue = clampedEnd,
            steps = steps,
            trackRange = valueRange
        )
    }
    SideEffect {
        if (kotlin.math.abs(rangeState.startValue - clampedStart) > 1e-4f) {
            rangeState.startValue = clampedStart
        }
        if (kotlin.math.abs(rangeState.endValue - clampedEnd) > 1e-4f) {
            rangeState.endValue = clampedEnd
        }
    }
    RangeSlider(
        state = rangeState,
        onValueChange = { nextRange ->
            rangeState.startValue = nextRange.start
            rangeState.endValue = nextRange.endInclusive
            latestOnValueChange(nextRange)
        },
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors
    )
}

@Composable
internal fun InspectorSlider(
    value: Float,
    min: Float,
    max: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    StudioSlider(
        value = value.coerceIn(min, max),
        onValueChange = onValueChange,
        valueRange = min..max,
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
    )
}

@Composable
internal fun InspectorNumberInput(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var rawText by remember(value.roundToInt()) { mutableStateOf(value.roundToInt().toString()) }
    OutlinedTextField(
        value = rawText,
        onValueChange = { next ->
            rawText = next
            next.toFloatOrNull()?.let { f -> onValueChange(f) }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodySmall.copy(
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        ),
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun <T> InspectorDropdown(
    label: String,
    selectedLabel: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    testTagPrefix: String = "dropdown"
) {
    val colorScheme = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }

    InspectorPropertyLabel(label = label)
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colorScheme.surfaceContainerHigh,
                contentColor = colorScheme.onSurface
            ),
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(testTagPrefix)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurface
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = "Expand $label",
                    tint = colorScheme.onSurfaceVariant
                )
            }
        }
        val menuHc = com.example.ui.theme.LocalHyperColors.current
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = menuHc.cardSurface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(0.5.dp, menuHc.divider)
        ) {
            options.forEach { (item, itemLabel) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = itemLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurface
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(item)
                    }
                )
            }
        }
    }
}

@Composable
internal fun InspectorColorRow(
    label: String,
    colorInt: Int,
    onClick: () -> Unit,
    testTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurface
            )
            Text(
                text = "#${String.format("%06X", 0xFFFFFF and colorInt)}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFontFamily,
                color = colorScheme.onSurfaceVariant
            )
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(colorInt))
                .border(1.5.dp, colorScheme.outline, CircleShape)
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ArtboardInspector(
    projectName: String,
    artboardWidth: Float,
    artboardHeight: Float,
    artboardColor: Int,
    artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    artboardGradientAngle: Float = 135f,
    artboardImageUri: String? = null,
    clipboardCount: Int,
    onColorPickerRequest: (String) -> Unit,
    onPickArtboardPhoto: () -> Unit = {},
    onCaptureArtboardCamera: () -> Unit = {},
    onIntent: (EditorIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    var editableTitle by remember(projectName) { mutableStateOf(projectName) }

    Column(
        modifier = modifier
            .padding(14.dp)
            .testTag("artboard_inspector"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Artboard Setup",
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "Tap any layer to inspect its properties",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            FilledTonalIconButton(
                onClick = { onIntent(EditorIntent.RequestFitArtboard) },
                modifier = Modifier.testTag("artboard_fit_button")
            ) {
                Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Fit Artboard to Screen")
            }
        }

        if (clipboardCount > 0) {
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.PasteSelected) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("artboard_paste_button")
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Paste Clipboard ($clipboardCount)")
            }
        }

        InspectorCardSection(title = "Artwork Title") {
            OutlinedTextField(
                value = editableTitle,
                onValueChange = {
                    editableTitle = it
                    onIntent(EditorIntent.UpdateProjectName(it))
                },
                singleLine = true,
                label = { Text("Project Name") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("artboard_project_name_input")
            )
        }

        InspectorCardSection(title = "Canvas Dimensions") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    InspectorPropertyLabel("Width (px)")
                    InspectorNumberInput(
                        value = artboardWidth,
                        onValueChange = { onIntent(EditorIntent.UpdateArtboard(width = it)) }
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    InspectorPropertyLabel("Height (px)")
                    InspectorNumberInput(
                        value = artboardHeight,
                        onValueChange = { onIntent(EditorIntent.UpdateArtboard(height = it)) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            InspectorPropertyLabel("Quick Presets")
            val presets = listOf(
                Triple("1:1", 1080f, 1080f),
                Triple("4:5", 1080f, 1350f),
                Triple("16:9", 1920f, 1080f),
                Triple("9:16", 1080f, 1920f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { (label, pw, ph) ->
                    FilledTonalButton(
                        onClick = {
                            onIntent(EditorIntent.UpdateArtboard(width = pw, height = ph))
                            onIntent(EditorIntent.RequestFitArtboard)
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        InspectorCardSection(title = "Artboard Background") {
            InspectorPropertyLabel("Background Mode")
            ExpressiveConnectedToggleGroup(
                options = listOf(
                    ArtboardBackgroundType.SOLID,
                    ArtboardBackgroundType.GRADIENT,
                    ArtboardBackgroundType.IMAGE,
                    ArtboardBackgroundType.TRANSPARENT
                ),
                selectedOption = artboardBgType,
                onSelect = { mode ->
                    onIntent(EditorIntent.UpdateArtboardBackground(bgType = mode))
                },
                labelProvider = { mode ->
                    when (mode) {
                        ArtboardBackgroundType.SOLID -> "Solid"
                        ArtboardBackgroundType.GRADIENT -> "Grad"
                        ArtboardBackgroundType.IMAGE -> "Photo"
                        ArtboardBackgroundType.TRANSPARENT -> "Alpha"
                    }
                },
                testTagPrefix = "artboard_bg_mode"
            )
            Spacer(modifier = Modifier.height(10.dp))

            when (artboardBgType) {
                ArtboardBackgroundType.SOLID -> {
                    InspectorColorRow(
                        label = "Background Color",
                        colorInt = artboardColor,
                        onClick = { onColorPickerRequest("ARTBOARD_BG") },
                        testTag = "artboard_bg_color_picker"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val quickBg = listOf(
                        0xFFFFFFFF.toInt() to "White",
                        0xFFF5F3EE.toInt() to "Paper",
                        0xFF1A1B26.toInt() to "Slate",
                        0xFF000000.toInt() to "Black"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickBg.forEach { (c, name) ->
                            Surface(
                                onClick = {
                                    onIntent(
                                        EditorIntent.UpdateArtboardBackground(
                                            bgType = ArtboardBackgroundType.SOLID,
                                            color = c
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color(c),
                                border = BorderStroke(
                                    width = if (artboardColor == c) 2.dp else 1.dp,
                                    color = if (artboardColor == c) colorScheme.primary else colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .testTag("artboard_bg_preset_${name.lowercase()}")
                            ) {}
                        }
                    }
                }
                ArtboardBackgroundType.GRADIENT -> {
                    InspectorColorRow(
                        label = "Gradient Start",
                        colorInt = artboardColor,
                        onClick = { onColorPickerRequest("ARTBOARD_BG") },
                        testTag = "artboard_bg_color_picker"
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    InspectorColorRow(
                        label = "Gradient End",
                        colorInt = artboardColorEnd,
                        onClick = { onColorPickerRequest("ARTBOARD_BG_END") },
                        testTag = "artboard_bg_end_color_picker"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    InspectorPropertyLabel("Gradient Angle (${artboardGradientAngle.roundToInt()}°)")
                    InspectorSlider(
                        value = artboardGradientAngle,
                        min = 0f,
                        max = 360f,
                        onValueChange = {
                            onIntent(EditorIntent.UpdateArtboardBackground(gradientAngle = it))
                        }
                    )
                }
                ArtboardBackgroundType.IMAGE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onPickArtboardPhoto,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("artboard_pick_photo_button")
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (artboardImageUri.isNullOrEmpty()) "Gallery" else "Replace")
                        }
                        FilledTonalButton(
                            onClick = onCaptureArtboardCamera,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("artboard_camera_photo_button")
                        ) {
                            Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Camera")
                        }
                    }
                    if (!artboardImageUri.isNullOrEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                onIntent(
                                    EditorIntent.UpdateArtboardBackground(
                                        bgType = ArtboardBackgroundType.SOLID,
                                        clearImageUri = true
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Remove Background Photo")
                        }
                    }
                }
                ArtboardBackgroundType.TRANSPARENT -> {
                    Surface(
                        color = colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridOn,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Checkerboard preview active. PNG and SVG exports will preserve full alpha transparency.",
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

@Composable
internal fun TypefaceGalleryDialog(
    selectedLayer: DesignLayer,
    fonts: List<String>,
    onSelectFont: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var trialText by remember { mutableStateOf(selectedLayer.text.ifEmpty { "PixelVect Studio" }) }

    val dialogHc = com.example.ui.theme.LocalHyperColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = dialogHc.cardSurface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column {
                Text(
                    text = "Typeface Gallery",
                    style = MaterialTheme.typography.titleLarge,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "Preview your copy across system and imported .ttf fonts",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        },
        text = {
            Column {
                OutlinedTextField(
                    value = trialText,
                    onValueChange = { trialText = it },
                    label = { Text("Preview Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        if (trialText != selectedLayer.text) {
                            IconButton(onClick = { trialText = selectedLayer.text.ifEmpty { "PixelVect Studio" } }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Reset preview text")
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier
                        .height(260.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(fonts) { font ->
                        val isSelected = selectedLayer.fontName == font
                        val tf = remember(font) {
                            try {
                                val customFontFile = listOfNotNull(
                                    com.example.data.security.SafeFileUtils.resolveConfinedFontFile(context, font, "ttf"),
                                    com.example.data.security.SafeFileUtils.resolveConfinedFontFile(context, font, "otf")
                                ).firstOrNull { it.exists() }
                                if (customFontFile != null) {
                                    Typeface.createFromFile(customFontFile)
                                } else {
                                    val base = when (font.lowercase()) {
                                        "serif", "lora" -> Typeface.SERIF
                                        "monospace", "jetbrains mono" -> Typeface.MONOSPACE
                                        "sans", "inter" -> Typeface.SANS_SERIF
                                        else -> Typeface.DEFAULT
                                    }
                                    Typeface.create(base, Typeface.NORMAL)
                                }
                            } catch (e: Exception) {
                                Typeface.DEFAULT
                            }
                        }
                        val fontFamily = remember(tf) { FontFamily(tf) }

                        Card(
                            onClick = { onSelectFont(font, trialText) },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                                contentColor = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                            ),
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) colorScheme.primary else colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = font,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = trialText,
                                    fontFamily = fontFamily,
                                    fontSize = 18.sp,
                                    color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
