package com.example.ui.editor

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────────────────────
// 1. Floating On-Canvas Quick Action Bar
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun FloatingSelectionActionBar(
    selectedLayers: List<DesignLayer>,
    onEditText: (DesignLayer) -> Unit,
    onDuplicate: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    onMoveForward: (String) -> Unit,
    onMoveBackward: (String) -> Unit,
    onToggleLock: (DesignLayer) -> Unit,
    onGroup: () -> Unit,
    onUngroup: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (selectedLayers.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    val primary = selectedLayers.first()
    val isSingle = selectedLayers.size == 1
    val isGroup = isSingle && (primary.isGroup || primary.type == LayerType.GROUP)
    var showOpacitySlider by remember(primary.id) { mutableStateOf(false) }

    Column(
        modifier = modifier.testTag("floating_action_bar"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (isSingle && primary.type == LayerType.TEXT) {
                    IconButton(
                        onClick = { onEditText(primary) },
                        modifier = Modifier.size(48.dp).testTag("fab_edit_text")
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Edit text",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onDuplicate,
                    modifier = Modifier.size(48.dp).testTag("fab_duplicate")
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = "Duplicate selection",
                        tint = colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = { showOpacitySlider = !showOpacitySlider },
                    modifier = Modifier.size(48.dp).testTag("fab_opacity")
                ) {
                    Icon(
                        Icons.Rounded.Opacity,
                        contentDescription = "Quick opacity",
                        tint = if (showOpacitySlider) colorScheme.primary else colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (isSingle) {
                    IconButton(
                        onClick = { onMoveForward(primary.id) },
                        modifier = Modifier.size(48.dp).testTag("fab_bring_forward")
                    ) {
                        Icon(
                            Icons.Rounded.FlipToFront,
                            contentDescription = "Move forward",
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { onMoveBackward(primary.id) },
                        modifier = Modifier.size(48.dp).testTag("fab_send_backward")
                    ) {
                        Icon(
                            Icons.Rounded.FlipToBack,
                            contentDescription = "Move backward",
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { onToggleLock(primary) },
                        modifier = Modifier.size(48.dp).testTag("fab_toggle_lock")
                    ) {
                        Icon(
                            if (primary.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = if (primary.locked) "Unlock layer" else "Lock layer",
                            tint = if (primary.locked) colorScheme.error else colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (selectedLayers.size >= 2) {
                    IconButton(
                        onClick = onGroup,
                        modifier = Modifier.size(48.dp).testTag("fab_group")
                    ) {
                        Icon(
                            Icons.Rounded.FolderCopy,
                            contentDescription = "Group layers",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else if (isGroup) {
                    IconButton(
                        onClick = onUngroup,
                        modifier = Modifier.size(48.dp).testTag("fab_ungroup")
                    ) {
                        Icon(
                            Icons.Rounded.Workspaces,
                            contentDescription = "Ungroup layers",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp).testTag("fab_delete")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete selection",
                        tint = colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = showOpacitySlider) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier.width(210.dp).testTag("fab_opacity_popover")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${(primary.opacity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = colorScheme.primary
                    )
                    StudioSlider(
                        value = primary.opacity,
                        onValueChange = onOpacityChange,
                        valueRange = 0.05f..1f,
                        modifier = Modifier.weight(1f).height(28.dp)
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. Fuzzy-Searchable Studio Command Palette (Ctrl+K)
// ─────────────────────────────────────────────────────────────────────────────

data class CommandPaletteAction(
    val id: String,
    val title: String,
    val category: String,
    val shortcut: String = "",
    val icon: ImageVector,
    val keywords: String = "",
    val hintReason: String? = null,
    val onExecute: () -> Unit
)

@Composable
fun CommandPaletteDialog(
    actions: List<CommandPaletteAction>,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }

    val filtered = remember(actions, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            actions
        } else {
            val tokens = q.split(" ").filter { it.isNotBlank() }
            actions.filter { act ->
                val hay = "${act.title} ${act.category} ${act.shortcut} ${act.keywords}".lowercase()
                tokens.all { tok -> hay.contains(tok) }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.background,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .heightIn(max = 580.dp)
                .testTag("command_palette_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = colorScheme.primary)
                        Column {
                            Text("Command Palette", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Search tools, actions & studios",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Command Palette")
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search commands...") },
                    leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear query", modifier = Modifier.size(16.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colorScheme.surfaceVariant,
                        unfocusedContainerColor = colorScheme.surfaceVariant,
                        focusedBorderColor = colorScheme.primary.copy(alpha = 0.45f),
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("command_palette_search")
                )

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colorScheme.outlineVariant
                )

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No commands matching \"$query\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            Surface(
                                onClick = {
                                    onDismiss()
                                    item.onExecute()
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surfaceContainerLowest,
                                border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("cmd_item_${item.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = if (item.hintReason != null) colorScheme.onSurfaceVariant.copy(alpha = 0.55f) else colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (item.hintReason != null) colorScheme.onSurface.copy(alpha = 0.58f) else colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (item.hintReason != null) "${item.category} • ${item.hintReason}" else item.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (item.shortcut.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = colorScheme.surfaceContainerHighest,
                                            border = BorderStroke(1.dp, colorScheme.outlineVariant)
                                        ) {
                                            Text(
                                                text = item.shortcut,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = MonoFontFamily,
                                                color = colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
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

// ─────────────────────────────────────────────────────────────────────────────
// 3. Offline Vector Generators Modal (QR Code & Smart Callouts/Arrows)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun VectorGeneratorsDialog(
    artboardWidth: Float,
    artboardHeight: Float,
    defaultColor: Int,
    onInsertLayer: (DesignLayer) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectedTab by remember { mutableStateOf(0) } // 0 = QR Code, 1 = Callouts & Arrows

    // QR state
    var qrMode by remember { mutableStateOf("URL") }
    var qrContent by remember { mutableStateOf("https://pixelvect.studio") }
    var wifiSsid by remember { mutableStateOf("StudioWiFi") }
    var wifiPass by remember { mutableStateOf("creative2026") }
    var qrRounded by remember { mutableStateOf(false) }
    var qrColor by remember { mutableStateOf(0xFF11131D.toInt()) }

    val effectiveQrPayload = remember(qrMode, qrContent, wifiSsid, wifiPass) {
        when (qrMode) {
            "Wi-Fi" -> "WIFI:T:WPA;S:$wifiSsid;P:$wifiPass;;"
            else -> qrContent.ifBlank { "https://pixelvect.studio" }
        }
    }
    val qrMatrix = remember(effectiveQrPayload) {
        OfflineQrGenerator.encodeToMatrix(effectiveQrPayload)
    }

    // Callouts state
    var calloutFillColor by remember { mutableStateOf(if (defaultColor != 0) defaultColor else 0xFF263CD9.toInt()) }

    val quickSwatches = listOf(
        0xFF11131D.toInt(),
        0xFF263CD9.toInt(),
        0xFF00897B.toInt(),
        0xFFE91E63.toInt(),
        0xFFFF6D00.toInt(),
        0xFF6A1B9A.toInt()
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .heightIn(max = 640.dp)
                .testTag("vector_generators_dialog")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Vector Generators", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "100% offline crisp vector QR codes, callouts & arrows",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Vector Generators")
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.testTag("generator_tab_qr")
                    ) {
                        Text("QR Code")
                    }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.testTag("generator_tab_callouts")
                    ) {
                        Text("Callouts & Arrows")
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedTab == 0) {
                        // QR Code Preset Chips
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("URL", "Text", "Wi-Fi").forEach { mode ->
                                FilterChip(
                                    selected = qrMode == mode,
                                    onClick = { qrMode = mode },
                                    label = { Text(mode, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("qr_mode_${mode.lowercase().replace("-", "")}")
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            FilterChip(
                                selected = qrRounded,
                                onClick = { qrRounded = !qrRounded },
                                label = { Text(if (qrRounded) "Rounded" else "Square", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("qr_rounded_toggle")
                            )
                        }

                        if (qrMode == "Wi-Fi") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = wifiSsid,
                                    onValueChange = { wifiSsid = it },
                                    label = { Text("Network SSID") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = wifiPass,
                                    onValueChange = { wifiPass = it },
                                    label = { Text("Password") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            OutlinedTextField(
                                value = qrContent,
                                onValueChange = { qrContent = it },
                                label = { Text(if (qrMode == "URL") "Website URL" else "Plain Text") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("qr_content_input")
                            )
                        }

                        // Live Vector QR Preview
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White,
                                border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .size(164.dp)
                                        .padding(12.dp)
                                        .testTag("qr_live_preview")
                                ) {
                                    val cell = size.width / qrMatrix.size.toFloat()
                                    val fg = Color(qrColor)
                                    for (r in 0 until qrMatrix.size) {
                                        for (c in 0 until qrMatrix.size) {
                                            if (qrMatrix.modules[r][c]) {
                                                if (qrRounded) {
                                                    drawCircle(
                                                        color = fg,
                                                        radius = cell * 0.45f,
                                                        center = Offset((c + 0.5f) * cell, (r + 0.5f) * cell)
                                                    )
                                                } else {
                                                    drawRect(
                                                        color = fg,
                                                        topLeft = Offset(c * cell, r * cell),
                                                        size = Size(cell + 0.4f, cell + 0.4f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Color swatch picker
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("QR Ink:", style = MaterialTheme.typography.labelMedium, color = colorScheme.onSurfaceVariant)
                            quickSwatches.forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (qrColor == argb) 2.5.dp else 1.dp,
                                            color = if (qrColor == argb) colorScheme.primary else colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                        .clickable { qrColor = argb }
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val sizePx = (minOf(artboardWidth, artboardHeight) * 0.34f).coerceIn(160f, 360f)
                                val layer = OfflineQrGenerator.buildVectorQrLayer(
                                    content = effectiveQrPayload,
                                    centerX = artboardWidth * 0.5f,
                                    centerY = artboardHeight * 0.5f,
                                    sizePx = sizePx,
                                    foregroundColor = qrColor,
                                    roundedModules = qrRounded
                                )
                                onInsertLayer(layer)
                                onDismiss()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("insert_qr_vector_btn")
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Insert Vector QR Code", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        // Callouts & Arrows Tab
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Fill:", style = MaterialTheme.typography.labelMedium, color = colorScheme.onSurfaceVariant)
                            quickSwatches.forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (calloutFillColor == argb) 2.5.dp else 1.dp,
                                            color = if (calloutFillColor == argb) colorScheme.primary else colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                        .clickable { calloutFillColor = argb }
                                )
                            }
                        }

                        VectorCalloutPreset.values().toList().chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { preset ->
                                    val previewLayer = remember(preset, calloutFillColor) {
                                        VectorCalloutGenerator.buildCalloutLayer(
                                            preset = preset,
                                            centerX = 120f,
                                            centerY = 80f,
                                            width = 240f,
                                            height = 160f,
                                            fillColor = calloutFillColor
                                        )
                                    }
                                    Surface(
                                        onClick = {
                                            val layer = VectorCalloutGenerator.buildCalloutLayer(
                                                preset = preset,
                                                centerX = artboardWidth * 0.5f,
                                                centerY = artboardHeight * 0.5f,
                                                width = 260f,
                                                height = 170f,
                                                fillColor = calloutFillColor
                                            )
                                            onInsertLayer(layer)
                                            onDismiss()
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("callout_preset_${preset.name.lowercase()}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Canvas(modifier = Modifier.fillMaxWidth().height(54.dp)) {
                                                val sx = size.width / 240f
                                                val sy = size.height / 160f
                                                val nodes = previewLayer.pathNodes
                                                if (nodes.isNotEmpty()) {
                                                    val p = ComposePath()
                                                    p.moveTo(nodes[0].x * sx, nodes[0].y * sy)
                                                    for (i in 1 until nodes.size) {
                                                        p.lineTo(nodes[i].x * sx, nodes[i].y * sy)
                                                    }
                                                    p.close()
                                                    drawPath(p, color = Color(calloutFillColor))
                                                    drawPath(p, color = Color.White.copy(alpha = 0.7f), style = ComposeStroke(width = 2f))
                                                }
                                            }
                                            Text(
                                                preset.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. Visual Custom Font Manager (.ttf / .otf SAF Importer + Live Typeface Preview)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun FontManagerDialog(
    selectedFont: String,
    customFontRevision: Int,
    onSelectFont: (String) -> Unit,
    onImportCustomFont: () -> Unit,
    onDeleteCustomFont: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val importedFonts = remember(customFontRevision) { CustomFontManager.listImportedFonts(context) }
    val allFonts = remember(importedFonts) {
        importedFonts.map { it to true } + CustomFontManager.builtInFonts.map { it to false }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 480.dp)
                .heightIn(max = 600.dp)
                .testTag("font_manager_dialog")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Font Manager", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "${CustomFontManager.builtInFonts.size} built-in · ${importedFonts.size} imported (.ttf / .otf)",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Font Manager")
                    }
                }

                FilledTonalButton(
                    onClick = onImportCustomFont,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("import_custom_font_btn")
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import Custom Font (.ttf / .otf)", fontWeight = FontWeight.Bold)
                }

                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(allFonts, key = { "${it.second}_${it.first}" }) { (fontName, isCustom) ->
                        val isActive = fontName.equals(selectedFont, ignoreCase = true)
                        val previewTypeface = remember(fontName, customFontRevision) {
                            CustomFontManager.resolvePreviewTypeface(context, fontName)
                        }
                        Surface(
                            onClick = {
                                onSelectFont(fontName)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isActive) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                            border = BorderStroke(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = if (isActive) colorScheme.primary else colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("font_item_${fontName.lowercase().replace(" ", "_")}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = fontName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isActive) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                        )
                                        if (isCustom) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = colorScheme.tertiaryContainer
                                            ) {
                                                Text(
                                                    "CUSTOM",
                                                    fontSize = 9.sp,
                                                    fontFamily = MonoFontFamily,
                                                    color = colorScheme.onTertiaryContainer,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    val textColArgb = (if (isActive) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant).hashCode()
                                    val drawCol = if (isActive) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                    Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
                                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            typeface = previewTypeface
                                            textSize = 15.sp.toPx()
                                            color = android.graphics.Color.argb(
                                                (drawCol.alpha * 255).roundToInt(),
                                                (drawCol.red * 255).roundToInt(),
                                                (drawCol.green * 255).roundToInt(),
                                                (drawCol.blue * 255).roundToInt()
                                            )
                                        }
                                        drawContext.canvas.nativeCanvas.drawText(
                                            "Aa Bb Cc · PixelVect Studio 0123",
                                            0f,
                                            size.height * 0.78f,
                                            paint
                                        )
                                    }
                                }
                                if (isCustom) {
                                    IconButton(
                                        onClick = { onDeleteCustomFont(fontName) },
                                        modifier = Modifier.size(48.dp).testTag("delete_font_$fontName")
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete custom font",
                                            tint = colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else if (isActive) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Selected font",
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
