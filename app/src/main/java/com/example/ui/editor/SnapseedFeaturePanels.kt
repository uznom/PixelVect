package com.example.ui.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DesignLayer
import com.example.data.model.DoubleExposureBlend
import com.example.data.model.ExpandFillMode
import com.example.data.model.LensBlurShape
import com.example.data.model.SelectiveControlPoint
import com.example.data.model.SnapseedFrameStyle
import com.example.data.model.SwipeTuneParameter
import com.example.ui.theme.MonoFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Compact header shared across every Snapseed bottom tray: X (cancel/close) | Title | Reset | Check (done).
 */
@Composable
private fun SnapseedTrayHeader(
    title: String,
    subtitle: String? = null,
    onClose: () -> Unit,
    onReset: (() -> Unit)? = null,
    onDone: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = onClose,
            modifier = Modifier.testTag("snapseed_tray_close_btn")
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "Cancel", modifier = Modifier.size(20.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onReset != null) {
                IconButton(
                    onClick = onReset,
                    modifier = Modifier.testTag("snapseed_tray_reset_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reset", modifier = Modifier.size(19.dp))
                }
            }
            IconButton(
                onClick = onDone,
                modifier = Modifier.testTag("snapseed_tray_done_btn")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Done", tint = cs.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun CompactValueSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = cs.onSurfaceVariant,
            modifier = Modifier.width(80.dp),
            maxLines = 1
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier
                .weight(1f)
                .testTag(testTag)
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp)
        )
    }
}

/**
 * 1. SNAPSEED VERTICAL/HORIZONTAL SWIPE TUNE OVERLAY
 * Drag UP/DOWN on the canvas to pick a tuning parameter; drag LEFT/RIGHT to dial its value live.
 */
@Composable
fun SnapseedSwipeTuneOverlay(
    layer: DesignLayer,
    initialParameter: SwipeTuneParameter = SwipeTuneParameter.BRIGHTNESS,
    showParameterMenuInitially: Boolean = false,
    onUpdateLayer: (DesignLayer) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var activeParam by remember { mutableStateOf(initialParameter) }
    var showMenu by remember { mutableStateOf(showParameterMenuInitially) }
    var isHorizontalDrag by remember { mutableStateOf(false) }
    var verticalAccum by remember { mutableFloatStateOf(0f) }

    val curVal = activeParam.readValue(layer)
    val normProgress = ((curVal - activeParam.min) / (activeParam.max - activeParam.min)).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(activeParam, layer) {
                detectDragGestures(
                    onDragStart = {
                        verticalAccum = 0f
                        isHorizontalDrag = false
                    },
                    onDragEnd = {
                        showMenu = false
                        isHorizontalDrag = false
                    },
                    onDragCancel = {
                        showMenu = false
                        isHorizontalDrag = false
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (!isHorizontalDrag && abs(dragAmount.y) > abs(dragAmount.x) * 1.15f) {
                            showMenu = true
                            verticalAccum += dragAmount.y
                            val stepPx = 42f
                            if (abs(verticalAccum) >= stepPx) {
                                val deltaIdx = if (verticalAccum > 0f) 1 else -1
                                verticalAccum = 0f
                                val entries = SwipeTuneParameter.entries
                                val nextIdx = (activeParam.ordinal + deltaIdx).coerceIn(0, entries.lastIndex)
                                activeParam = entries[nextIdx]
                            }
                        } else {
                            isHorizontalDrag = true
                            showMenu = false
                            val nextVal = activeParam.readValue(layer) + dragAmount.x * activeParam.stepPerPx
                            onUpdateLayer(activeParam.applyValue(layer, nextVal))
                        }
                    }
                )
            }
            .testTag("snapseed_swipe_tune_overlay")
    ) {
        // Top live parameter readout bar
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cs.surfaceContainerHigh.copy(alpha = 0.94f),
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, cs.outlineVariant),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp, start = 16.dp, end = 16.dp)
                .fillMaxWidth()
                .testTag("snapseed_swipe_readout_bar")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Swipe, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
                        Text(
                            text = activeParam.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface
                        )
                    }
                    Text(
                        text = activeParam.formatValue(curVal),
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        color = cs.primary
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { normProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Swipe up/down to switch • Swipe left/right to adjust",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }
        }

        // Centered floating vertical parameter picker (visible while vertical-swiping or toggled)
        if (showMenu) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surfaceContainerHighest.copy(alpha = 0.88f),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(248.dp)
                    .testTag("snapseed_swipe_param_menu")
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp, horizontal = 6.dp)) {
                    SwipeTuneParameter.entries.forEach { param ->
                        val isActive = param == activeParam
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isActive) cs.primaryContainer else Color.Transparent)
                                .clickable {
                                    activeParam = param
                                    showMenu = false
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = param.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (isActive) cs.onPrimaryContainer else cs.onSurface
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = param.formatValue(param.readValue(layer)),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                color = if (isActive) cs.onPrimaryContainer else cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Bottom compact confirm/switch strip
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = cs.surfaceContainerLow,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, cs.outlineVariant),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SnapseedTrayHeader(
                    title = "Swipe Tune",
                    subtitle = activeParam.label,
                    onClose = onDismiss,
                    onReset = {
                        onUpdateLayer(
                            layer.copy(
                                filterBrightness = 0f,
                                filterContrast = 1f,
                                filterSaturation = 1f,
                                adjExposure = 0f,
                                adjTemperature = 0f,
                                sharpenAmount = 0f,
                                grainAmount = 0f,
                                vignetteStrength = 0f
                            ).withSnapseed(
                                layer.snapseed.copy(structure = 0f, hdrScape = 0f, glamourGlow = 0f, drama = 0f)
                            )
                        )
                    },
                    onDone = onDismiss
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SwipeTuneParameter.entries.forEach { param ->
                        FilterChip(
                            selected = param == activeParam,
                            onClick = { activeParam = param },
                            shape = CircleShape,
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = cs.surfaceVariant,
                                labelColor = cs.onSurfaceVariant,
                                selectedContainerColor = cs.primaryContainer,
                                selectedLabelColor = cs.primary
                            ),
                            label = { Text(param.label, maxLines = 1) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 2. SELECTIVE CONTROL POINTS (U-POINT) OVERLAY & TRAY
 * Displays draggable numbered pins with soft radius rings directly over the image preview.
 */
@Composable
fun SnapseedSelectiveControlTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    selectedPinIndex: Int? = null,
    onSelectedPinIndexChange: ((Int) -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val points = layer.snapseed.selectivePoints
    var internalSelectedIdx by remember(points.size) { mutableIntStateOf(points.lastIndex.coerceAtLeast(0)) }
    val selectedIdx = (selectedPinIndex ?: internalSelectedIdx).coerceIn(0, points.lastIndex.coerceAtLeast(0))
    val setSelectedIdx: (Int) -> Unit = { next ->
        val clamped = next.coerceAtLeast(0)
        internalSelectedIdx = clamped
        onSelectedPinIndexChange?.invoke(clamped)
    }
    val activePin = points.getOrNull(selectedIdx)

    fun replacePin(idx: Int, next: SelectiveControlPoint) {
        val updated = points.toMutableList()
        if (idx in updated.indices) {
            updated[idx] = next
            onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(selectivePoints = updated)))
        }
    }

    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("snapseed_selective_tray")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            SnapseedTrayHeader(
                title = "Selective (U-Point)",
                subtitle = if (activePin != null) "Pin #${selectedIdx + 1} of ${points.size}" else "Tap + to drop a pin",
                onClose = onDismiss,
                onReset = {
                    onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(selectivePoints = emptyList())))
                    setSelectedIdx(0)
                },
                onDone = onDismiss
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = {
                        val nextPt = SelectiveControlPoint(
                            id = "pin-${System.currentTimeMillis()}",
                            normX = (0.35f + (points.size % 3) * 0.16f).coerceIn(0.15f, 0.85f),
                            normY = (0.38f + (points.size % 2) * 0.22f).coerceIn(0.15f, 0.85f),
                            radius = 0.24f,
                            brightness = 28f
                        )
                        val updated = points + nextPt
                        setSelectedIdx(updated.lastIndex)
                        onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(selectivePoints = updated)))
                    },
                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Add Pin") },
                    shape = CircleShape,
                    border = null,
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = cs.surfaceVariant,
                        labelColor = cs.onSurface,
                        leadingIconContentColor = cs.primary
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("snapseed_add_pin_btn")
                )

                points.forEachIndexed { idx, _ ->
                    FilterChip(
                        selected = idx == selectedIdx,
                        onClick = { setSelectedIdx(idx) },
                        shape = CircleShape,
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = cs.surfaceVariant,
                            labelColor = cs.onSurfaceVariant,
                            selectedContainerColor = cs.primaryContainer,
                            selectedLabelColor = cs.primary
                        ),
                        label = { Text("P${idx + 1}", fontFamily = MonoFontFamily) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("snapseed_pin_chip_$idx")
                    )
                }

                if (activePin != null) {
                    IconButton(
                        onClick = {
                            val updated = points.filterIndexed { i, _ -> i != selectedIdx }
                            setSelectedIdx((selectedIdx - 1).coerceAtLeast(0))
                            onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(selectivePoints = updated)))
                        },
                        modifier = Modifier.testTag("snapseed_delete_pin_btn")
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete pin", tint = cs.error)
                    }
                }
            }

            if (activePin != null) {
                CompactValueSlider("Brightness", "${activePin.brightness.roundToInt()}", activePin.brightness, -100f..100f, "selective_brightness_slider") {
                    replacePin(selectedIdx, activePin.copy(brightness = it))
                }
                CompactValueSlider("Contrast", "${activePin.contrast.roundToInt()}", activePin.contrast, -100f..100f, "selective_contrast_slider") {
                    replacePin(selectedIdx, activePin.copy(contrast = it))
                }
                CompactValueSlider("Saturation", "${activePin.saturation.roundToInt()}", activePin.saturation, -100f..100f, "selective_saturation_slider") {
                    replacePin(selectedIdx, activePin.copy(saturation = it))
                }
                CompactValueSlider("Structure", "${activePin.structure.roundToInt()}", activePin.structure, -100f..100f, "selective_structure_slider") {
                    replacePin(selectedIdx, activePin.copy(structure = it))
                }
                CompactValueSlider("Radius", "${(activePin.radius * 100f).roundToInt()}%", activePin.radius, 0.06f..0.70f, "selective_radius_slider") {
                    replacePin(selectedIdx, activePin.copy(radius = it))
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Add edge-aware control points to tune brightness, contrast, saturation & detail locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Draws interactive dashed radius ring and numbered U-Point badges (usable both on canvas & in screenshots).
 */
@Composable
fun SelectivePinsVisualOverlay(
    points: List<SelectiveControlPoint>,
    activeIndex: Int = 0,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val inverseSurface = MaterialTheme.colorScheme.inverseSurface
    val inverseOnSurface = MaterialTheme.colorScheme.inverseOnSurface
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = 26f
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            }
            points.forEachIndexed { idx, pin ->
                val cx = pin.normX * size.width
                val cy = pin.normY * size.height
                val r = pin.radius * minDim
                val isSelected = idx == activeIndex
                drawCircle(
                    color = if (isSelected) primary.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.65f),
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(
                        width = if (isSelected) 3.5f else 2.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    )
                )
                // Soft dark drop halo for legibility over bright skies/sun
                drawCircle(
                    color = Color.Black.copy(alpha = 0.35f),
                    radius = 29f,
                    center = Offset(cx, cy + 2f)
                )
                drawCircle(
                    color = if (isSelected) primary else inverseSurface,
                    radius = 26f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = if (isSelected) onPrimary else inverseOnSurface,
                    radius = 26f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3f)
                )
                textPaint.color = if (isSelected) onPrimary.toArgb() else inverseOnSurface.toArgb()
                val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                drawContext.canvas.nativeCanvas.drawText("${idx + 1}", cx, textY, textPaint)
            }
        }
    }
}

/**
 * 3. ATMOSPHERE & DETAIL TRAY (Structure, HDR Scape, Glamour Glow, Drama)
 */
@Composable
fun SnapseedAtmosphereTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val sn = layer.snapseed
    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("snapseed_atmosphere_tray")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            SnapseedTrayHeader(
                title = "Atmosphere & Detail",
                subtitle = "Structure • HDR • Glow • Drama",
                onClose = onDismiss,
                onReset = {
                    onUpdateLayer(layer.withSnapseed(sn.copy(structure = 0f, hdrScape = 0f, glamourGlow = 0f, drama = 0f)))
                },
                onDone = onDismiss
            )
            Spacer(Modifier.height(4.dp))
            CompactValueSlider("Structure", "${sn.structure.roundToInt()}", sn.structure, -100f..100f, "snapseed_structure_slider") {
                onUpdateLayer(layer.withSnapseed(sn.copy(structure = it)))
            }
            CompactValueSlider("HDR Scape", "${sn.hdrScape.roundToInt()}", sn.hdrScape, 0f..100f, "snapseed_hdr_slider") {
                onUpdateLayer(layer.withSnapseed(sn.copy(hdrScape = it)))
            }
            CompactValueSlider("Glow", "${sn.glamourGlow.roundToInt()}", sn.glamourGlow, 0f..100f, "snapseed_glow_slider") {
                onUpdateLayer(layer.withSnapseed(sn.copy(glamourGlow = it)))
            }
            CompactValueSlider("Drama", "${sn.drama.roundToInt()}", sn.drama, 0f..100f, "snapseed_drama_slider") {
                onUpdateLayer(layer.withSnapseed(sn.copy(drama = it)))
            }
        }
    }
}

/**
 * 4. LENS BLUR & TILT-SHIFT TRAY
 */
@Composable
fun SnapseedLensBlurTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val lb = layer.snapseed.lensBlur
    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("snapseed_lens_blur_tray")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            SnapseedTrayHeader(
                title = "Lens Blur & Tilt-Shift",
                onClose = onDismiss,
                onReset = {
                    onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(lensBlur = lb.copy(enabled = false, blurStrength = 0f))))
                },
                onDone = onDismiss
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LensBlurShape.entries.forEach { shape ->
                    FilterChip(
                        selected = lb.enabled && lb.shape == shape,
                        onClick = {
                            onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(lensBlur = lb.copy(enabled = true, shape = shape, blurStrength = lb.blurStrength.coerceAtLeast(45f)))))
                        },
                        shape = CircleShape,
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = cs.surfaceVariant,
                            labelColor = cs.onSurfaceVariant,
                            selectedContainerColor = cs.primaryContainer,
                            selectedLabelColor = cs.primary
                        ),
                        label = { Text(shape.label) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    )
                }
            }
            CompactValueSlider("Blur", "${lb.blurStrength.roundToInt()}", lb.blurStrength, 0f..100f, "snapseed_lens_blur_strength") {
                onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(lensBlur = lb.copy(enabled = it > 0.5f, blurStrength = it))))
            }
            CompactValueSlider("Focus Size", "${(lb.focusRadius * 100f).roundToInt()}%", lb.focusRadius, 0.08f..0.75f, "snapseed_lens_blur_radius") {
                onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(lensBlur = lb.copy(enabled = true, focusRadius = it))))
            }
            CompactValueSlider("Transition", "${(lb.transitionWidth * 100f).roundToInt()}%", lb.transitionWidth, 0.06f..0.60f, "snapseed_lens_blur_trans") {
                onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(lensBlur = lb.copy(enabled = true, transitionWidth = it))))
            }
            if (lb.shape == LensBlurShape.LINEAR) {
                CompactValueSlider("Angle", "${lb.angleDeg.roundToInt()}°", lb.angleDeg, -90f..90f, "snapseed_lens_blur_angle") {
                    onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(lensBlur = lb.copy(enabled = true, angleDeg = it))))
                }
            }
            CompactValueSlider("Vignette", "${lb.vignetteStrength.roundToInt()}", lb.vignetteStrength, 0f..100f, "snapseed_lens_blur_vig") {
                onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(lensBlur = lb.copy(enabled = true, vignetteStrength = it))))
            }
        }
    }
}

/**
 * 5. EXPAND / SMART OUTPAINTING TRAY
 */
@Composable
fun SnapseedExpandTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val ex = layer.snapseed.expand
    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("snapseed_expand_tray")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            SnapseedTrayHeader(
                title = "Expand Canvas",
                subtitle = "Offline mirror / edge / matte fill",
                onClose = onDismiss,
                onReset = {
                    onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(expand = ex.copy(topRatio = 0f, bottomRatio = 0f, leftRatio = 0f, rightRatio = 0f))))
                },
                onDone = onDismiss
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExpandFillMode.entries.forEach { mode ->
                    FilterChip(
                        selected = ex.fillMode == mode,
                        onClick = { onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(expand = ex.copy(fillMode = mode)))) },
                        shape = CircleShape,
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = cs.surfaceVariant,
                            labelColor = cs.onSurfaceVariant,
                            selectedContainerColor = cs.primaryContainer,
                            selectedLabelColor = cs.primary
                        ),
                        label = { Text(mode.label, maxLines = 1) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    )
                }
            }
            CompactValueSlider("All Sides", "${(ex.leftRatio * 100f).roundToInt()}%", ex.leftRatio, 0f..0.40f, "snapseed_expand_all") {
                onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(expand = ex.copy(topRatio = it, bottomRatio = it, leftRatio = it, rightRatio = it))))
            }
            CompactValueSlider("Top / Bot", "${(ex.topRatio * 100f).roundToInt()}%", ex.topRatio, 0f..0.40f, "snapseed_expand_tb") {
                onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(expand = ex.copy(topRatio = it, bottomRatio = it))))
            }
            CompactValueSlider("Left / Right", "${(ex.rightRatio * 100f).roundToInt()}%", ex.rightRatio, 0f..0.40f, "snapseed_expand_lr") {
                onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(expand = ex.copy(leftRatio = it, rightRatio = it))))
            }
        }
    }
}

/**
 * 6. DOUBLE EXPOSURE TRAY (uses zero-permission Android Photo Picker)
 */
@Composable
fun SnapseedDoubleExposureTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val de = layer.snapseed.doubleExposure
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            onUpdateLayer(
                layer.withSnapseed(
                    layer.snapseed.copy(
                        doubleExposure = de.copy(enabled = true, overlayImageUri = uri.toString())
                    )
                )
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("snapseed_double_exp_tray")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            SnapseedTrayHeader(
                title = "Double Exposure",
                subtitle = if (de.overlayImageUri != null) "2nd image active" else "Pick an overlay photo",
                onClose = onDismiss,
                onReset = {
                    onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(doubleExposure = de.copy(enabled = false, overlayImageUri = null))))
                },
                onDone = onDismiss
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(if (de.overlayImageUri == null) "Pick Image" else "Change Image") },
                    shape = CircleShape,
                    border = null,
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = cs.surfaceVariant,
                        labelColor = cs.onSurface,
                        leadingIconContentColor = cs.primary
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("snapseed_double_exp_pick_btn")
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DoubleExposureBlend.entries.forEach { mode ->
                    FilterChip(
                        selected = de.blendMode == mode,
                        onClick = {
                            onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(doubleExposure = de.copy(enabled = de.overlayImageUri != null, blendMode = mode))))
                        },
                        shape = CircleShape,
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = cs.surfaceVariant,
                            labelColor = cs.onSurfaceVariant,
                            selectedContainerColor = cs.primaryContainer,
                            selectedLabelColor = cs.primary
                        ),
                        label = { Text(mode.label) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
            CompactValueSlider("Opacity", "${(de.opacity * 100f).roundToInt()}%", de.opacity, 0f..1f, "snapseed_double_exp_opacity") {
                onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(doubleExposure = de.copy(enabled = de.overlayImageUri != null, opacity = it))))
            }
        }
    }
}

/**
 * 7. FRAMES TRAY (Classic, Polaroid + Caption, Film Sprockets, Dark Gallery, Rounded Matte, Grunge)
 */
@Composable
fun SnapseedFramesTray(
    layer: DesignLayer,
    onUpdateLayer: (DesignLayer) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val fr = layer.snapseed.frame
    val palette = listOf(
        0xFFFFFFFF.toInt(),
        0xFFF6F1E7.toInt(),
        0xFF14161B.toInt(),
        0xFFD8CAB2.toInt(),
        0xFF283044.toInt()
    )

    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("snapseed_frames_tray")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            SnapseedTrayHeader(
                title = "Photo Frames",
                onClose = onDismiss,
                onReset = {
                    onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(frame = fr.copy(style = SnapseedFrameStyle.NONE))))
                },
                onDone = onDismiss
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SnapseedFrameStyle.entries.forEach { style ->
                    FilterChip(
                        selected = fr.style == style,
                        onClick = { onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(frame = fr.copy(style = style)))) },
                        shape = CircleShape,
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = cs.surfaceVariant,
                            labelColor = cs.onSurfaceVariant,
                            selectedContainerColor = cs.primaryContainer,
                            selectedLabelColor = cs.primary
                        ),
                        label = { Text(style.label) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("snapseed_frame_chip_${style.name.lowercase()}")
                    )
                }
            }
            if (fr.style != SnapseedFrameStyle.NONE) {
                CompactValueSlider("Width", "${(fr.thickness * 100f).roundToInt()}%", fr.thickness, 0.02f..0.20f, "snapseed_frame_width") {
                    onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(frame = fr.copy(thickness = it))))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Matte", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    palette.forEach { col ->
                        val selected = fr.colorArgb == col
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(col))
                                .border(
                                    if (selected) 2.5.dp else 1.5.dp,
                                    if (selected) cs.primary else cs.outline,
                                    CircleShape
                                )
                                .clickable {
                                    onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(frame = fr.copy(colorArgb = col))))
                                }
                        )
                    }
                }
                if (fr.style == SnapseedFrameStyle.POLAROID) {
                    OutlinedTextField(
                        value = fr.caption,
                        onValueChange = {
                            onUpdateLayer(layer.withSnapseed(layer.snapseed.copy(frame = fr.copy(caption = it.take(40)))))
                        },
                        label = { Text("Polaroid Caption") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .testTag("snapseed_frame_caption_input")
                    )
                }
            }
        }
    }
}
