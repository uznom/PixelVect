package com.example.ui.editor

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsDialog(
    state: EditorState,
    onDismiss: () -> Unit,
    onIntent: (EditorIntent) -> Unit,
    onImportFontsClick: () -> Unit,
    onImportSingleFontClick: (() -> Unit)? = null,
    fontFilesCount: Int = 0
) {
    val colorScheme = MaterialTheme.colorScheme

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 580.dp)
                .fillMaxHeight(0.88f)
                .testTag("settings_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = colorScheme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = null,
                                tint = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Studio & System Settings",
                            style = MaterialTheme.typography.titleLarge,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Text(
                            text = "Material 3 Expressive • Scalable UI",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("settings_close_button")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close settings",
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // SECTION 1: Scalable UI & Density
                    SettingsSectionHeader(
                        icon = Icons.Default.AspectRatio,
                        title = "Scalable UI & Display"
                    )

                    Surface(
                        color = colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Interface Scale",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Scales studio panels and toolbars while keeping canvas coordinates 1:1.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "${(state.uiScale * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontFamily = MonoFontFamily,
                                        color = colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                            .testTag("ui_scale_value_label")
                                    )
                                }
                            }

                            StudioSlider(
                                value = state.uiScale,
                                onValueChange = { raw ->
                                    val snapped = (raw * 20f).roundToInt() / 20f
                                    onIntent(EditorIntent.SetUiScale(snapped))
                                },
                                valueRange = 0.80f..1.30f,
                                steps = 9,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ui_scale_slider")
                            )

                            val scalePresets = listOf(0.85f, 1.0f, 1.15f, 1.30f)
                            val nearestPreset = scalePresets.minByOrNull { kotlin.math.abs(it - state.uiScale) }
                                ?.takeIf { kotlin.math.abs(it - state.uiScale) < 0.03f } ?: -1f

                            ExpressiveConnectedToggleGroup(
                                options = scalePresets,
                                selectedOption = nearestPreset,
                                onSelect = { onIntent(EditorIntent.SetUiScale(it)) },
                                labelProvider = { "${(it * 100).roundToInt()}%" },
                                testTagPrefix = "ui_scale_preset"
                            )
                        }
                    }

                    // SECTION 2: Theme, Palette & Contrast
                    SettingsSectionHeader(
                        icon = Icons.Default.Palette,
                        title = "Theme & Contrast"
                    )

                    Text(
                        text = "Application Theme Mode",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    ExpressiveConnectedToggleGroup(
                        options = listOf("SYSTEM", "LIGHT", "DARK"),
                        selectedOption = state.themeMode,
                        onSelect = { onIntent(EditorIntent.SetThemeMode(it)) },
                        labelProvider = {
                            when (it) {
                                "SYSTEM" -> "System"
                                "LIGHT" -> "Light"
                                "DARK" -> "Dark"
                                else -> it
                            }
                        },
                        testTagPrefix = "theme_mode"
                    )

                    SettingsSwitchCard(
                        title = "Material You Dynamic Color",
                        subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            "Blend PixelVect with your wallpaper palette (turn off for classic Bento colors)."
                        } else {
                            "Available on Android 12+ devices; using curated Bento Studio palette."
                        },
                        checked = state.dynamicColorEnabled,
                        onCheckedChange = { onIntent(EditorIntent.SetDynamicColor(it)) },
                        testTag = "dynamic_color_switch"
                    )

                    Text(
                        text = "Color Contrast Enhancement",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    ExpressiveConnectedToggleGroup(
                        options = listOf("default", "medium", "high"),
                        selectedOption = state.contrastLevel,
                        onSelect = { onIntent(EditorIntent.SetContrastLevel(it)) },
                        labelProvider = { it.replaceFirstChar { c -> c.uppercase() } },
                        testTagPrefix = "contrast_level"
                    )

                    SettingsSwitchCard(
                        title = "Maximize Text Contrast Overlay",
                        subtitle = "Add a solid backing behind canvas text layers to guarantee legibility.",
                        checked = state.maximizeTextContrast,
                        onCheckedChange = { onIntent(EditorIntent.SetMaximizeTextContrast(it)) },
                        testTag = "maximize_text_contrast_switch"
                    )

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    // SECTION 3: Hardware Render Pipeline
                    SettingsSectionHeader(
                        icon = Icons.Default.Memory,
                        title = "Hardware Render Pipeline"
                    )

                    val gpuProfile = remember { com.example.ui.canvas.GpuHardwareAccelerator.detectHardwareProfile() }
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = colorScheme.surfaceContainerLow
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gpu_hardware_profile_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = gpuProfile.architecture.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colorScheme.onSurface
                                )
                                Surface(
                                    color = if (state.useHardwarePipeline && !state.forceCpuFallback) {
                                        colorScheme.primaryContainer
                                    } else {
                                        colorScheme.surfaceContainerHighest
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "${gpuProfile.architecture.preferredTileAlignmentPx}×${gpuProfile.architecture.preferredTileAlignmentPx} Tile",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFontFamily,
                                        color = if (state.useHardwarePipeline && !state.forceCpuFallback) {
                                            colorScheme.onPrimaryContainer
                                        } else {
                                            colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${gpuProfile.rendererName} · ${gpuProfile.apiTierLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = MonoFontFamily,
                                color = colorScheme.primary
                            )
                            Text(
                                text = gpuProfile.architecture.pipelineStrategy,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Live Compute & Memory Diagnostics Card
                    var diagnosticsRefreshTick by remember { mutableIntStateOf(0) }
                    var trimmedNotice by remember { mutableStateOf(false) }
                    val poolStats = remember(diagnosticsRefreshTick) {
                        com.example.ui.canvas.StudioMemoryPool.getStats()
                    }
                    val heapInfo = remember(diagnosticsRefreshTick) {
                        val rt = Runtime.getRuntime()
                        val usedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).coerceAtLeast(1L)
                        val maxMb = (rt.maxMemory() / (1024L * 1024L)).coerceAtLeast(1L)
                        usedMb to maxMb
                    }
                    val bitmapCacheKb = remember(diagnosticsRefreshTick) {
                        com.example.ui.canvas.VectorDrawingEngine.sharedBitmapCacheSizeKb() to
                            com.example.ui.canvas.VectorDrawingEngine.sharedBitmapCacheMaxKb()
                    }
                    val sdfCacheHits = remember(diagnosticsRefreshTick) {
                        com.example.ui.canvas.True3DStudioEngine.sdfFieldCacheHits
                    }
                    val nativeAvailable = remember { com.example.nativecore.NativePixelVectBridge.isNativeAvailable }
                    val backendLabel = remember { com.example.nativecore.NativePixelVectBridge.activeBackendLabel }
                    val agslActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        state.useHardwarePipeline && !state.forceCpuFallback

                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = colorScheme.surfaceContainerLow
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("engine_diagnostics_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Compute & Memory Diagnostics",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colorScheme.onSurface
                                )
                                Surface(
                                    color = if (nativeAvailable) {
                                        colorScheme.tertiaryContainer
                                    } else {
                                        colorScheme.secondaryContainer
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = if (nativeAvailable) "RUST SIMD" else "KOTLIN + AGSL",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFontFamily,
                                        color = if (nativeAvailable) {
                                            colorScheme.onTertiaryContainer
                                        } else {
                                            colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Text(
                                text = "Backend: $backendLabel · AGSL: ${if (agslActive) "Active (API 33+)" else "CPU/ColorMatrix"}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = MonoFontFamily,
                                color = colorScheme.onSurfaceVariant
                            )

                            // StudioMemoryPool Bar
                            val poolMaxBytes = com.example.ui.canvas.StudioMemoryPool.MAX_POOL_BYTES.toFloat()
                            val poolFrac = (poolStats.pooledBytes / poolMaxBytes).coerceIn(0f, 1f)
                            val totalReq = poolStats.totalHits + poolStats.totalMisses
                            val hitRatePct = if (totalReq > 0) ((poolStats.totalHits * 100f) / totalReq).roundToInt() else 100
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Buffer Pool (${poolStats.pooledBytes / 1024L} KB / 16 MB)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Hit $hitRatePct%",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = MonoFontFamily,
                                        color = colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { poolFrac },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = colorScheme.primary,
                                    trackColor = colorScheme.surfaceContainerHighest
                                )
                            }

                            // JVM Heap Bar
                            val heapFrac = (heapInfo.first.toFloat() / heapInfo.second.toFloat()).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "JVM Heap (${heapInfo.first} MB / ${heapInfo.second} MB)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${(heapFrac * 100f).roundToInt()}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = MonoFontFamily,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { heapFrac },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = if (heapFrac > 0.80f) colorScheme.error else colorScheme.secondary,
                                    trackColor = colorScheme.surfaceContainerHighest
                                )
                            }

                            val undoStats = remember(diagnosticsRefreshTick) {
                                UndoRedoManager.latestMemoryStats()
                            }
                            Text(
                                text = "Bitmap Cache: ${bitmapCacheKb.first} / ${bitmapCacheKb.second} KB · 3D SDF Hits: $sdfCacheHits",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Delta Undo: ${undoStats.undoSteps} steps · Saved ~${undoStats.estimatedSavedKb} KB (${undoStats.savingsPercent}%)",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = colorScheme.onSurfaceVariant
                            )

                            val benchScope = rememberCoroutineScope()
                            var isBenchmarkRunning by remember { mutableStateOf(false) }
                            var benchmarkReport by remember {
                                mutableStateOf<com.example.ui.canvas.StudioBenchmarkReport?>(null)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        com.example.ui.canvas.StudioMemoryPool.trimAll()
                                        com.example.ui.canvas.True3DStudioEngine.clearCache()
                                        com.example.ui.canvas.VectorDrawingEngine.clearSharedBitmapCache()
                                        diagnosticsRefreshTick++
                                        trimmedNotice = true
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_trim_memory_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CleaningServices,
                                        contentDescription = "Trim memory and clear caches",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Trim RAM", maxLines = 1)
                                }

                                OutlinedButton(
                                    enabled = !isBenchmarkRunning,
                                    onClick = {
                                        isBenchmarkRunning = true
                                        benchScope.launch {
                                            val report = withContext(Dispatchers.Default) {
                                                com.example.ui.canvas.StudioMicroBenchmark.runDeterministicSuite()
                                            }
                                            benchmarkReport = report
                                            isBenchmarkRunning = false
                                            diagnosticsRefreshTick++
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_run_benchmark_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Speed,
                                        contentDescription = "Run studio engine benchmark",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isBenchmarkRunning) "Running..." else "Benchmark", maxLines = 1)
                                }
                            }

                            if (trimmedNotice) {
                                Text(
                                    text = "Memory pool & render caches cleared",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.primary,
                                    modifier = Modifier.testTag("settings_trim_memory_notice")
                                )
                            }

                            benchmarkReport?.let { report ->
                                Surface(
                                    color = colorScheme.surfaceContainerHighest,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_benchmark_report")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Studio Micro-Benchmark",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Total ${"%.1f".format(report.totalMs)} ms",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontFamily = MonoFontFamily,
                                                color = colorScheme.primary
                                            )
                                        }
                                        report.kernels.forEach { k ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = k.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = "${"%.2f".format(k.durationMs)} ms · ${k.detail}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = MonoFontFamily,
                                                    color = colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsSwitchCard(
                        title = "RenderNode GPU Pipeline",
                        subtitle = "Use hardware display-list caching (API 29+) for smooth panning and zooming.",
                        checked = state.useHardwarePipeline,
                        onCheckedChange = { onIntent(EditorIntent.SetUseHardwarePipeline(it)) },
                        testTag = "hardware_pipeline_switch"
                    )

                    SettingsSwitchCard(
                        title = "Force Safe CPU Renderer Fallback",
                        subtitle = "Disable GPU shaders and caching if you encounter device-specific rendering artifacts.",
                        checked = state.forceCpuFallback,
                        onCheckedChange = { onIntent(EditorIntent.SetForceCpuFallback(it)) },
                        testTag = "cpu_fallback_switch"
                    )

                    SettingsSwitchCard(
                        title = "Live FPS & GPU Pipeline HUD",
                        subtitle = "Overlay real-time frame rate, active RenderNode caches, and culled offscreen layers on canvas.",
                        checked = state.showGpuPerformanceHud,
                        onCheckedChange = { onIntent(EditorIntent.SetShowGpuHud(it)) },
                        testTag = "settings_gpu_hud_switch"
                    )

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    // SECTION 4: Grid, Snapping & Zoom Step
                    SettingsSectionHeader(
                        icon = Icons.Default.GridOn,
                        title = "Grid, Snapping & Zoom"
                    )

                    SettingsSwitchCard(
                        title = "Show Canvas Grid Overlay",
                        subtitle = "Display alignment guides over the infinite drawing workbench.",
                        checked = state.gridEnabled,
                        onCheckedChange = { onIntent(EditorIntent.ToggleGrid) },
                        testTag = "grid_enabled_switch"
                    )

                    SettingsSwitchCard(
                        title = "Smart Alignment Snapping",
                        subtitle = "Magnetically snap shapes to artboard edges, centers, and grid cells.",
                        checked = state.snapEnabled,
                        onCheckedChange = { onIntent(EditorIntent.ToggleSnap) },
                        testTag = "snap_enabled_switch"
                    )

                    if (state.gridEnabled) {
                        Text(
                            text = "Grid Pattern Style",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                        ExpressiveConnectedToggleGroup(
                            options = listOf("SQUARE", "DOTS", "ISOMETRIC"),
                            selectedOption = state.gridStyle.uppercase(),
                            onSelect = { onIntent(EditorIntent.SetGridStyle(it)) },
                            labelProvider = {
                                when (it) {
                                    "SQUARE" -> "Square"
                                    "DOTS" -> "Dots"
                                    "ISOMETRIC" -> "Iso"
                                    else -> it
                                }
                            },
                            testTagPrefix = "grid_style"
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Grid Resolution",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${state.gridSize.roundToInt()} px",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily,
                                color = colorScheme.primary
                            )
                        }
                        StudioSlider(
                            value = state.gridSize,
                            onValueChange = { onIntent(EditorIntent.SetGridSize(it)) },
                            valueRange = 10f..120f,
                            modifier = Modifier.testTag("grid_size_slider")
                        )
                    }

                    Text(
                        text = "Zoom Step Increment (${(state.zoomStep * 100).roundToInt()}%)",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    val zoomSteps = listOf(0.05f, 0.15f, 0.25f, 0.50f)
                    val activeZoomStep = zoomSteps.minByOrNull { kotlin.math.abs(it - state.zoomStep) } ?: 0.15f
                    ExpressiveConnectedToggleGroup(
                        options = zoomSteps,
                        selectedOption = activeZoomStep,
                        onSelect = { onIntent(EditorIntent.SetZoomStep(it)) },
                        labelProvider = { "${(it * 100).roundToInt()}%" },
                        testTagPrefix = "zoom_step"
                    )

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    // SECTION 5: Custom TTF Font Importer
                    SettingsSectionHeader(
                        icon = Icons.Default.FontDownload,
                        title = "Custom TTF Font Importer"
                    )

                    Text(
                        text = if (fontFilesCount > 0) {
                            "$fontFilesCount custom TrueType font(s) installed in your studio library."
                        } else {
                            "Import TrueType (*.ttf) fonts from your device to use inside text layers."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (onImportSingleFontClick != null) {
                            OutlinedButton(
                                onClick = onImportSingleFontClick,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("import_single_font_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.UploadFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add .TTF", fontWeight = FontWeight.Bold)
                            }
                        }

                        FilledTonalButton(
                            onClick = onImportFontsClick,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("import_fonts_folder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (fontFilesCount > 0) "Folder ($fontFilesCount)" else "Scan Folder",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    // SECTION 6: About (Exclusive in-app location for the App Icon)
                    SettingsSectionHeader(
                        icon = Icons.Default.Info,
                        title = "About"
                    )

                    Surface(
                        color = colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_about_section")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.ic_pixelvect_brand_logo),
                                contentDescription = "PixelVect Studio App Icon",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .testTag("about_app_icon")
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "PixelVect Studio",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface
                                    )
                                    Surface(
                                        color = colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.testTag("about_app_version")
                                    ) {
                                        Text(
                                            text = "v${com.example.BuildConfig.VERSION_NAME} (#${com.example.BuildConfig.VERSION_CODE})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily,
                                            color = colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Offline vector illustration, photo compositing, and precision SVG/PNG/PDF export studio.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                                val buildMeta = buildString {
                                    append("Build ${com.example.BuildConfig.VERSION_CODE}")
                                    if (com.example.BuildConfig.GIT_SHA.isNotBlank() && com.example.BuildConfig.GIT_SHA != "local") {
                                        append(" · ${com.example.BuildConfig.GIT_SHA}")
                                    }
                                    if (com.example.BuildConfig.BUILD_TIME_UTC.isNotBlank() && com.example.BuildConfig.BUILD_TIME_UTC != "dev") {
                                        append(" · ${com.example.BuildConfig.BUILD_TIME_UTC}")
                                    }
                                }
                                Text(
                                    text = buildMeta,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    modifier = Modifier.testTag("about_build_metadata")
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(
    icon: ImageVector,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SettingsSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}
