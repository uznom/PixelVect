package com.example.ui.hyperos

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.EditorState
import com.example.ui.editor.SettingsUpdatesSectionCard
import com.example.ui.editor.UndoRedoManager
import com.example.ui.theme.HyperMotion
import com.example.ui.theme.HyperOSPalette
import com.example.ui.theme.HyperOSTheme
import com.example.ui.theme.LocalHyperColors
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class HyperSheetType { NONE, THEME_MODE, UI_SCALE, CONTRAST }

/**
 * Unified Xiaomi HyperOS 4 Settings screen replacing the old Studio & System Settings dialog.
 * Contains Display & Appearance, Canvas & Precision, Engine & Diagnostics (GPU profile,
 * buffer pool, heap, Trim RAM, micro-benchmark), Custom Fonts, Updates, and About.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HyperOSSettingsScreen(
    onBack: () -> Unit,
    darkTheme: Boolean,
    editorState: EditorState? = null,
    onIntent: ((EditorIntent) -> Unit)? = null,
    fontFilesCount: Int = 0,
    onImportFontsClick: (() -> Unit)? = null,
    onImportSingleFontClick: (() -> Unit)? = null,
    showUpdatesSection: Boolean = true,
    initialSheetPreview: Boolean = false
) {
    // Local fallbacks when rendered standalone outside the editor ViewModel
    var localDarkMode by rememberSaveable(darkTheme) { mutableStateOf(darkTheme) }
    var localDynamicColor by rememberSaveable { mutableStateOf(false) }
    var localMaximizeText by rememberSaveable { mutableStateOf(false) }
    var localContrastLevel by rememberSaveable { mutableStateOf("default") }
    var localGridEnabled by rememberSaveable { mutableStateOf(true) }
    var localGridStyle by rememberSaveable { mutableStateOf("SQUARE") }
    var localGridSize by rememberSaveable { mutableStateOf(40f) }
    var localSnapEnabled by rememberSaveable { mutableStateOf(true) }
    var localZoomStep by rememberSaveable { mutableStateOf(0.15f) }
    var localHwPipeline by rememberSaveable { mutableStateOf(true) }
    var localCpuFallback by rememberSaveable { mutableStateOf(false) }
    var localGpuHud by rememberSaveable { mutableStateOf(false) }
    var localThemeMode by rememberSaveable { mutableStateOf(if (darkTheme) "DARK" else "LIGHT") }
    var localUiScale by rememberSaveable { mutableStateOf(1.0f) }

    val activeThemeMode = editorState?.themeMode ?: localThemeMode
    val effectiveDark = when (activeThemeMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> localDarkMode
    }
    val dynamicColor = editorState?.dynamicColorEnabled ?: localDynamicColor
    val maxTextContrast = editorState?.maximizeTextContrast ?: localMaximizeText
    val contrastLevel = editorState?.contrastLevel ?: localContrastLevel
    val gridEnabled = editorState?.gridEnabled ?: localGridEnabled
    val gridStyle = (editorState?.gridStyle ?: localGridStyle).uppercase()
    val gridSize = editorState?.gridSize ?: localGridSize
    val snapEnabled = editorState?.snapEnabled ?: localSnapEnabled
    val zoomStep = editorState?.zoomStep ?: localZoomStep
    val hwPipeline = editorState?.useHardwarePipeline ?: localHwPipeline
    val cpuFallback = editorState?.forceCpuFallback ?: localCpuFallback
    val gpuHud = editorState?.showGpuPerformanceHud ?: localGpuHud
    val uiScale = editorState?.uiScale ?: localUiScale

    BackHandler(onBack = onBack)

    HyperOSTheme(darkTheme = effectiveDark) {
        val hc = LocalHyperColors.current
        val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

        var searchQuery by rememberSaveable { mutableStateOf("") }
        var selectedNavTab by rememberSaveable { mutableStateOf("all") }
        var activeSheet by remember {
            mutableStateOf(if (initialSheetPreview) HyperSheetType.THEME_MODE else HyperSheetType.NONE)
        }
        var showClearCacheDialog by remember { mutableStateOf(false) }
        var cacheClearedBadge by remember { mutableStateOf(false) }
        var diagnosticsRefreshTick by remember { mutableIntStateOf(0) }
        var isBenchmarkRunning by remember { mutableStateOf(false) }
        var benchmarkReport by remember {
            mutableStateOf<com.example.ui.canvas.StudioBenchmarkReport?>(null)
        }
        val scope = rememberCoroutineScope()

        val navTabs = remember {
            listOf(
                HyperNavTab("all", "All", Icons.Rounded.ViewQuilt),
                HyperNavTab("display", "Display", Icons.Rounded.Palette),
                HyperNavTab("canvas", "Canvas", Icons.Rounded.GridOn),
                HyperNavTab("engine", "Engine", Icons.Rounded.Memory),
                HyperNavTab("more", "More", Icons.Rounded.MoreHoriz)
            )
        }

        val q = searchQuery.trim().lowercase()
        val matches: (String) -> Boolean = { keywords ->
            q.isEmpty() || keywords.lowercase().contains(q)
        }

        val showDisplay = (selectedNavTab == "all" || selectedNavTab == "display") &&
            matches("display theme dark oled light color scale contrast accessibility dynamic")
        val showCanvas = (selectedNavTab == "all" || selectedNavTab == "canvas") &&
            matches("canvas grid snap alignment rulers zoom style size dots isometric square")
        val showEngine = (selectedNavTab == "all" || selectedNavTab == "engine") &&
            matches("engine gpu hardware performance hud cache benchmark ram memory cpu fallback diagnostics")
        val showFonts = (selectedNavTab == "all" || selectedNavTab == "more") &&
            matches("fonts typography ttf otf library import")
        val showUpdates = showUpdatesSection && (selectedNavTab == "all" || selectedNavTab == "more") &&
            matches("updates release channel github apk check version")
        val showAbout = (selectedNavTab == "all" || selectedNavTab == "more") &&
            matches("about version pixelvect hyperos offline build")

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .testTag("hyperos_settings_screen"),
            containerColor = hc.background,
            contentColor = hc.primaryText,
            topBar = {
                LargeTopAppBar(
                    title = {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.5).sp
                            ),
                            color = hc.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("hyperos_back_button")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(hc.cardSurface)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = hc.primaryText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = hc.background,
                        scrolledContainerColor = hc.background,
                        navigationIconContentColor = hc.primaryText,
                        titleContentColor = hc.primaryText
                    )
                )
            },
            bottomBar = {
                HyperFloatingNavBar(
                    tabs = navTabs,
                    selectedTabId = selectedNavTab,
                    onSelectTab = { selectedNavTab = it }
                )
            }
        ) { innerPadding ->
            AnimatedContent(
                targetState = selectedNavTab,
                transitionSpec = {
                    fadeIn(HyperMotion.floatSpec) togetherWith fadeOut(HyperMotion.floatSpec)
                },
                label = "hyperos_tab_content",
                modifier = Modifier
                    .fillMaxSize()
                    .background(hc.background)
                    .padding(innerPadding)
            ) { _ ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("hyperos_settings_list"),
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Search Pill Bar
                    item {
                        HyperSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            placeholder = "Search settings",
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .testTag("hyperos_search_bar")
                        )
                    }

                    // Studio Identity Card
                    if (selectedNavTab == "all" && q.isEmpty()) {
                        item {
                            HyperCardGroup {
                                HyperRow(
                                    title = "PixelVect Studio",
                                    subtitle = "HyperOS 4 UI · v${BuildConfig.VERSION_NAME}",
                                    icon = Icons.Rounded.Verified,
                                    iconTint = Color.White,
                                    iconContainerColor = hc.primaryAccent,
                                    showChevron = true,
                                    onClick = { activeSheet = HyperSheetType.THEME_MODE },
                                    trailing = {
                                        Surface(
                                            shape = CircleShape,
                                            color = hc.secondaryPillFill,
                                            tonalElevation = 0.dp,
                                            shadowElevation = 0.dp
                                        ) {
                                            Text(
                                                text = if (effectiveDark) "OLED" else "Light",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = hc.primaryText,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Display & Appearance Group
                    if (showDisplay) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HyperSectionHeader("Display & Appearance")
                                HyperCardGroup {
                                    HyperRow(
                                        title = "Appearance",
                                        subtitle = "Choose Light, OLED Dark, or follow system",
                                        valueText = when (activeThemeMode) {
                                            "DARK" -> "Dark"
                                            "LIGHT" -> "Light"
                                            else -> "System"
                                        },
                                        icon = Icons.Rounded.DarkMode,
                                        iconTint = HyperOSPalette.AccentPurple,
                                        iconContainerColor = HyperOSPalette.AccentPurple.copy(alpha = 0.14f),
                                        showChevron = true,
                                        onClick = { activeSheet = HyperSheetType.THEME_MODE },
                                        modifier = Modifier.testTag("hyperos_row_theme_mode")
                                    )
                                    HyperDivider()
                                    HyperRow(
                                        title = "Interface Scale",
                                        subtitle = "Keep artboard coordinates 1:1",
                                        valueText = "${(uiScale * 100).roundToInt()}%",
                                        icon = Icons.Rounded.ZoomIn,
                                        iconTint = hc.primaryAccent,
                                        showChevron = true,
                                        onClick = { activeSheet = HyperSheetType.UI_SCALE },
                                        modifier = Modifier.testTag("hyperos_row_ui_scale")
                                    )
                                    HyperDivider()
                                    HyperRow(
                                        title = "Color Contrast",
                                        subtitle = "Enhance outline and label readability",
                                        valueText = contrastLevel.replaceFirstChar { it.uppercase() },
                                        icon = Icons.Rounded.Contrast,
                                        iconTint = HyperOSPalette.AccentGreen,
                                        iconContainerColor = HyperOSPalette.AccentGreen.copy(alpha = 0.14f),
                                        showChevron = true,
                                        onClick = { activeSheet = HyperSheetType.CONTRAST },
                                        modifier = Modifier.testTag("hyperos_row_contrast")
                                    )
                                    HyperDivider()
                                    HyperRow(
                                        title = "Dynamic Color",
                                        subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            "Match accents with wallpaper colors"
                                        } else {
                                            "Android 12+ feature"
                                        },
                                        icon = Icons.Rounded.AutoAwesome,
                                        iconTint = HyperOSPalette.AccentOrange,
                                        iconContainerColor = HyperOSPalette.AccentOrange.copy(alpha = 0.14f),
                                        trailing = {
                                            HyperSwitch(
                                                checked = dynamicColor,
                                                onCheckedChange = { enabled ->
                                                    if (onIntent != null) {
                                                        onIntent(EditorIntent.SetDynamicColor(enabled))
                                                    } else {
                                                        localDynamicColor = enabled
                                                    }
                                                },
                                                modifier = Modifier.testTag("hyperos_switch_dynamic_color")
                                            )
                                        }
                                    )
                                    HyperDivider()
                                    HyperRow(
                                        title = "High-Contrast Text",
                                        subtitle = "Add crisp backing behind canvas labels",
                                        icon = Icons.Rounded.Contrast,
                                        iconTint = hc.primaryAccent,
                                        trailing = {
                                            HyperSwitch(
                                                checked = maxTextContrast,
                                                onCheckedChange = { enabled ->
                                                    if (onIntent != null) {
                                                        onIntent(EditorIntent.SetMaximizeTextContrast(enabled))
                                                    } else {
                                                        localMaximizeText = enabled
                                                    }
                                                },
                                                modifier = Modifier.testTag("hyperos_switch_text_contrast")
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Canvas & Precision Group
                    if (showCanvas) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HyperSectionHeader("Canvas & Precision")
                                HyperCardGroup {
                                    HyperRow(
                                        title = "Canvas Grid",
                                        subtitle = "Display subtle alignment grid behind layers",
                                        icon = Icons.Rounded.GridOn,
                                        iconTint = hc.primaryAccent,
                                        trailing = {
                                            HyperSwitch(
                                                checked = gridEnabled,
                                                onCheckedChange = { enabled ->
                                                    if (onIntent != null) {
                                                        if (enabled != gridEnabled) onIntent(EditorIntent.ToggleGrid)
                                                    } else {
                                                        localGridEnabled = enabled
                                                    }
                                                },
                                                modifier = Modifier.testTag("hyperos_switch_grid")
                                            )
                                        }
                                    )
                                    if (gridEnabled) {
                                        HyperDivider()
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = "Grid Pattern Style",
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = hc.primaryText
                                            )
                                            HyperSegmentedPillRow(
                                                options = listOf("SQUARE" to "Square", "DOTS" to "Dots", "ISOMETRIC" to "Iso"),
                                                selectedKey = gridStyle,
                                                onSelect = { style ->
                                                    if (onIntent != null) {
                                                        onIntent(EditorIntent.SetGridStyle(style))
                                                    } else {
                                                        localGridStyle = style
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
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                    color = hc.primaryText
                                                )
                                                Text(
                                                    text = "${gridSize.roundToInt()} px",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontFamily = MonoFontFamily,
                                                    color = hc.primaryAccent
                                                )
                                            }
                                            Slider(
                                                value = gridSize,
                                                onValueChange = { next ->
                                                    if (onIntent != null) {
                                                        onIntent(EditorIntent.SetGridSize(next))
                                                    } else {
                                                        localGridSize = next
                                                    }
                                                },
                                                valueRange = 10f..120f,
                                                colors = SliderDefaults.colors(
                                                    thumbColor = Color.White,
                                                    activeTrackColor = hc.primaryAccent,
                                                    inactiveTrackColor = hc.secondaryPillFill
                                                ),
                                                modifier = Modifier.testTag("grid_size_slider")
                                            )
                                        }
                                    }
                                    HyperDivider()
                                    HyperRow(
                                        title = "Smart Snapping",
                                        subtitle = "Snap edges and centers to guides",
                                        icon = Icons.Rounded.Straighten,
                                        iconTint = HyperOSPalette.AccentGreen,
                                        iconContainerColor = HyperOSPalette.AccentGreen.copy(alpha = 0.14f),
                                        trailing = {
                                            HyperSwitch(
                                                checked = snapEnabled,
                                                onCheckedChange = { enabled ->
                                                    if (onIntent != null) {
                                                        if (enabled != snapEnabled) onIntent(EditorIntent.ToggleSnap)
                                                    } else {
                                                        localSnapEnabled = enabled
                                                    }
                                                },
                                                modifier = Modifier.testTag("hyperos_switch_snap")
                                            )
                                        }
                                    )
                                    HyperDivider()
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Zoom Step Increment",
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = hc.primaryText
                                            )
                                            Text(
                                                text = "${(zoomStep * 100).roundToInt()}%",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontFamily = MonoFontFamily,
                                                color = hc.primaryAccent
                                            )
                                        }
                                        val zoomSteps = listOf(0.05f, 0.15f, 0.25f, 0.50f)
                                        val activeZoomKey = zoomSteps.minByOrNull { abs(it - zoomStep) } ?: 0.15f
                                        HyperSegmentedPillRow(
                                            options = zoomSteps.map { it.toString() to "${(it * 100).roundToInt()}%" },
                                            selectedKey = activeZoomKey.toString(),
                                            onSelect = { raw ->
                                                val chosen = raw.toFloatOrNull() ?: 0.15f
                                                if (onIntent != null) {
                                                    onIntent(EditorIntent.SetZoomStep(chosen))
                                                } else {
                                                    localZoomStep = chosen
                                                }
                                            },
                                            testTagPrefix = "zoom_step"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Engine & Diagnostics Group
                    if (showEngine) {
                        item {
                            val gpuProfile = remember {
                                com.example.ui.canvas.GpuHardwareAccelerator.detectHardwareProfile()
                            }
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
                            val nativeAvailable = remember {
                                com.example.nativecore.NativePixelVectBridge.isNativeAvailable
                            }
                            val backendLabel = remember {
                                com.example.nativecore.NativePixelVectBridge.activeBackendLabel
                            }
                            val agslActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                hwPipeline && !cpuFallback
                            val undoStats = remember(diagnosticsRefreshTick) {
                                UndoRedoManager.latestMemoryStats()
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HyperSectionHeader("Engine & Diagnostics")
                                HyperCardGroup {
                                    // GPU Hardware Profile
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp)
                                            .testTag("gpu_hardware_profile_card"),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = gpuProfile.architecture.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = hc.primaryText
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = if (hwPipeline && !cpuFallback) {
                                                    hc.primaryAccent.copy(alpha = if (hc.isDark) 0.22f else 0.14f)
                                                } else {
                                                    hc.secondaryPillFill
                                                },
                                                tonalElevation = 0.dp,
                                                shadowElevation = 0.dp
                                            ) {
                                                Text(
                                                    text = "${gpuProfile.architecture.preferredTileAlignmentPx}×${gpuProfile.architecture.preferredTileAlignmentPx} Tile",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = MonoFontFamily,
                                                    color = if (hwPipeline && !cpuFallback) hc.primaryAccent else hc.secondaryText,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${gpuProfile.rendererName} · ${gpuProfile.apiTierLabel}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = MonoFontFamily,
                                            color = hc.primaryAccent
                                        )
                                        Text(
                                            text = gpuProfile.architecture.pipelineStrategy,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = hc.secondaryText
                                        )
                                    }

                                    HyperDivider()

                                    // Compute & Memory Diagnostics
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp)
                                            .testTag("engine_diagnostics_card"),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Compute & Memory",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = hc.primaryText
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = hc.secondaryPillFill,
                                                tonalElevation = 0.dp,
                                                shadowElevation = 0.dp
                                            ) {
                                                Text(
                                                    text = if (nativeAvailable) "RUST SIMD" else "KOTLIN + AGSL",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = MonoFontFamily,
                                                    color = hc.primaryAccent,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Backend: $backendLabel · AGSL: ${if (agslActive) "Active" else "CPU Fallback"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily,
                                            color = hc.secondaryText
                                        )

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
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = hc.primaryText
                                                )
                                                Text(
                                                    text = "Hit $hitRatePct%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = MonoFontFamily,
                                                    color = hc.primaryAccent
                                                )
                                            }
                                            LinearProgressIndicator(
                                                progress = { poolFrac },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(CircleShape),
                                                color = hc.primaryAccent,
                                                trackColor = hc.secondaryPillFill
                                            )
                                        }

                                        val heapFrac = (heapInfo.first.toFloat() / heapInfo.second.toFloat()).coerceIn(0f, 1f)
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "JVM Heap (${heapInfo.first} / ${heapInfo.second} MB)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = hc.primaryText
                                                )
                                                Text(
                                                    text = "${(heapFrac * 100f).roundToInt()}%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = MonoFontFamily,
                                                    color = hc.secondaryText
                                                )
                                            }
                                            LinearProgressIndicator(
                                                progress = { heapFrac },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(CircleShape),
                                                color = if (heapFrac > 0.80f) HyperOSPalette.AccentRed else HyperOSPalette.AccentGreen,
                                                trackColor = hc.secondaryPillFill
                                            )
                                        }

                                        Text(
                                            text = "Cache: ${bitmapCacheKb.first}/${bitmapCacheKb.second} KB · SDF Hits: $sdfCacheHits · Undo saved ~${undoStats.estimatedSavedKb} KB",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily,
                                            color = hc.secondaryText
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            HyperSecondaryPillButton(
                                                text = "Trim RAM",
                                                icon = Icons.Rounded.CleaningServices,
                                                onClick = {
                                                    com.example.ui.canvas.StudioMemoryPool.trimAll()
                                                    com.example.ui.canvas.True3DStudioEngine.clearCache()
                                                    com.example.ui.canvas.VectorDrawingEngine.clearSharedBitmapCache()
                                                    diagnosticsRefreshTick++
                                                    cacheClearedBadge = true
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("settings_trim_memory_button")
                                            )
                                            HyperPillButton(
                                                text = if (isBenchmarkRunning) "Running..." else "Benchmark",
                                                icon = Icons.Rounded.Speed,
                                                enabled = !isBenchmarkRunning,
                                                onClick = {
                                                    isBenchmarkRunning = true
                                                    scope.launch {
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
                                                    .testTag("settings_run_benchmark_button")
                                            )
                                        }

                                        if (cacheClearedBadge) {
                                            Text(
                                                text = "Memory pool & render caches cleared",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = hc.primaryAccent,
                                                modifier = Modifier.testTag("settings_trim_memory_notice")
                                            )
                                        }

                                        benchmarkReport?.let { report ->
                                            Surface(
                                                color = hc.background,
                                                shape = RoundedCornerShape(14.dp),
                                                tonalElevation = 0.dp,
                                                shadowElevation = 0.dp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("settings_benchmark_report")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = "Micro-Benchmark",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = hc.primaryText
                                                        )
                                                        Text(
                                                            text = "${"%.1f".format(report.totalMs)} ms",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontFamily = MonoFontFamily,
                                                            color = hc.primaryAccent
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
                                                                color = hc.secondaryText
                                                            )
                                                            Text(
                                                                text = "${"%.2f".format(k.durationMs)} ms",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontFamily = MonoFontFamily,
                                                                color = hc.primaryText
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    HyperDivider()
                                    HyperRow(
                                        title = "Hardware Acceleration",
                                        subtitle = "Render vectors and filters on GPU",
                                        icon = Icons.Rounded.Memory,
                                        iconTint = HyperOSPalette.AccentOrange,
                                        iconContainerColor = HyperOSPalette.AccentOrange.copy(alpha = 0.14f),
                                        trailing = {
                                            HyperSwitch(
                                                checked = hwPipeline,
                                                onCheckedChange = { enabled ->
                                                    if (onIntent != null) {
                                                        onIntent(EditorIntent.SetUseHardwarePipeline(enabled))
                                                    } else {
                                                        localHwPipeline = enabled
                                                    }
                                                },
                                                modifier = Modifier.testTag("hyperos_switch_hw")
                                            )
                                        }
                                    )
                                    HyperDivider()
                                    HyperRow(
                                        title = "Safe CPU Fallback",
                                        subtitle = "Bypass GPU shaders if artifacts occur",
                                        icon = Icons.Rounded.Shield,
                                        iconTint = HyperOSPalette.AccentGreen,
                                        iconContainerColor = HyperOSPalette.AccentGreen.copy(alpha = 0.14f),
                                        trailing = {
                                            HyperSwitch(
                                                checked = cpuFallback,
                                                onCheckedChange = { enabled ->
                                                    if (onIntent != null) {
                                                        onIntent(EditorIntent.SetForceCpuFallback(enabled))
                                                    } else {
                                                        localCpuFallback = enabled
                                                    }
                                                },
                                                modifier = Modifier.testTag("cpu_fallback_switch")
                                            )
                                        }
                                    )
                                    HyperDivider()
                                    HyperRow(
                                        title = "Performance Overlay",
                                        subtitle = "Show live frame timing HUD on canvas",
                                        icon = Icons.Rounded.Tune,
                                        iconTint = HyperOSPalette.AccentPurple,
                                        iconContainerColor = HyperOSPalette.AccentPurple.copy(alpha = 0.14f),
                                        trailing = {
                                            HyperSwitch(
                                                checked = gpuHud,
                                                onCheckedChange = { enabled ->
                                                    if (onIntent != null) {
                                                        onIntent(EditorIntent.SetShowGpuHud(enabled))
                                                    } else {
                                                        localGpuHud = enabled
                                                    }
                                                },
                                                modifier = Modifier.testTag("hyperos_switch_hud")
                                            )
                                        }
                                    )
                                    HyperDivider()
                                    HyperRow(
                                        title = "Clear Render Cache",
                                        subtitle = if (cacheClearedBadge) "Cache cleared" else "Free temporary bitmap memory",
                                        icon = Icons.Rounded.CleaningServices,
                                        iconTint = HyperOSPalette.AccentRed,
                                        iconContainerColor = HyperOSPalette.AccentRed.copy(alpha = 0.14f),
                                        showChevron = true,
                                        onClick = { showClearCacheDialog = true },
                                        modifier = Modifier.testTag("hyperos_row_clear_cache")
                                    )
                                }
                            }
                        }
                    }

                    // Custom Fonts Group
                    if (showFonts) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HyperSectionHeader("Fonts")
                                HyperCardGroup {
                                    HyperRow(
                                        title = "Custom TTF / OTF Library",
                                        subtitle = if (fontFilesCount > 0) {
                                            "$fontFilesCount installed alongside 17 bundled families"
                                        } else {
                                            "Import offline fonts for typography layers"
                                        },
                                        icon = Icons.Rounded.FontDownload,
                                        iconTint = hc.primaryAccent
                                    )
                                    HyperDivider()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (onImportSingleFontClick != null) {
                                            HyperSecondaryPillButton(
                                                text = "Add Font",
                                                icon = Icons.Rounded.UploadFile,
                                                onClick = onImportSingleFontClick,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("import_single_font_button")
                                            )
                                        }
                                        HyperPillButton(
                                            text = if (fontFilesCount > 0) "Folder ($fontFilesCount)" else "Scan Folder",
                                            icon = Icons.Rounded.FolderOpen,
                                            onClick = { onImportFontsClick?.invoke() },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("import_fonts_folder_button")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Updates Group
                    if (showUpdates) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HyperSectionHeader("Updates")
                                SettingsUpdatesSectionCard(horizontalMargin = true)
                            }
                        }
                    }

                    // About Group
                    if (showAbout) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HyperSectionHeader("About")
                                HyperCardGroup {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.ic_pixelvect_brand_logo),
                                            contentDescription = "PixelVect Studio App Icon",
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .testTag("about_app_icon")
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = "PixelVect Studio",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = hc.primaryText
                                            )
                                            Text(
                                                text = "Offline vector illustration, photo editing, and True 3D studio.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = hc.secondaryText
                                            )
                                            Text(
                                                text = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = MonoFontFamily,
                                                color = hc.primaryAccent,
                                                modifier = Modifier.testTag("about_app_version")
                                            )
                                        }
                                    }
                                    HyperDivider()
                                    HyperRow(
                                        title = "Design System",
                                        subtitle = "Flat OLED, 18/24/28dp geometry, spring motion",
                                        valueText = "HyperOS 4",
                                        icon = Icons.Rounded.Info,
                                        iconTint = hc.secondaryText,
                                        iconContainerColor = hc.secondaryPillFill
                                    )
                                }
                            }
                        }
                    }

                    if (!showDisplay && !showCanvas && !showEngine && !showFonts && !showUpdates && !showAbout) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No settings match \"$searchQuery\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = hc.secondaryText
                                )
                            }
                        }
                    }
                }
            }

            // Floating Bottom Sheet: Theme Mode
            if (activeSheet == HyperSheetType.THEME_MODE) {
                HyperFloatingBottomSheet(
                    onDismissRequest = { activeSheet = HyperSheetType.NONE },
                    title = "Appearance",
                    subtitle = "Select flat surface theme mode"
                ) {
                    val options = listOf(
                        Triple("SYSTEM", "Follow System", "Match device light or OLED dark mode"),
                        Triple("LIGHT", "Light", "#F7F7F7 canvas with pure white cards"),
                        Triple("DARK", "OLED Dark", "True #000000 black with #1C1C1E cards")
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = hc.background,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            options.forEachIndexed { idx, (key, label, desc) ->
                                val selected = activeThemeMode == key
                                HyperRow(
                                    title = label,
                                    subtitle = desc,
                                    onClick = {
                                        if (onIntent != null) {
                                            onIntent(EditorIntent.SetThemeMode(key))
                                        } else {
                                            localThemeMode = key
                                            if (key == "DARK") localDarkMode = true
                                            if (key == "LIGHT") localDarkMode = false
                                        }
                                        activeSheet = HyperSheetType.NONE
                                    },
                                    trailing = {
                                        if (selected) {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(hc.primaryAccent),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "Selected",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("theme_mode_${key.lowercase()}")
                                )
                                if (idx < options.lastIndex) HyperDivider()
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    HyperPillButton(
                        text = "Done",
                        onClick = { activeSheet = HyperSheetType.NONE },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Floating Bottom Sheet: Interface Scale
            if (activeSheet == HyperSheetType.UI_SCALE) {
                HyperFloatingBottomSheet(
                    onDismissRequest = { activeSheet = HyperSheetType.NONE },
                    title = "Interface Scale",
                    subtitle = "Keeps canvas units strictly 1:1"
                ) {
                    val scales = listOf(0.85f to "Compact (85%)", 1.0f to "Default (100%)", 1.15f to "Large (115%)", 1.30f to "Extra Large (130%)")
                    Slider(
                        value = uiScale,
                        onValueChange = { raw ->
                            val snapped = (raw * 20f).roundToInt() / 20f
                            if (onIntent != null) onIntent(EditorIntent.SetUiScale(snapped))
                            else localUiScale = snapped
                        },
                        valueRange = 0.80f..1.30f,
                        steps = 9,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = hc.primaryAccent,
                            inactiveTrackColor = hc.secondaryPillFill
                        ),
                        modifier = Modifier.testTag("ui_scale_slider")
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = hc.background,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            scales.forEachIndexed { idx, (value, label) ->
                                val selected = abs(uiScale - value) < 0.03f
                                HyperRow(
                                    title = label,
                                    modifier = Modifier.testTag("ui_scale_preset_${(value * 100).roundToInt()}%"),
                                    onClick = {
                                        if (onIntent != null) {
                                            onIntent(EditorIntent.SetUiScale(value))
                                        } else {
                                            localUiScale = value
                                        }
                                        activeSheet = HyperSheetType.NONE
                                    },
                                    trailing = {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = hc.primaryAccent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                )
                                if (idx < scales.lastIndex) HyperDivider()
                            }
                        }
                    }
                    HyperSecondaryPillButton(
                        text = "Close",
                        onClick = { activeSheet = HyperSheetType.NONE },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Floating Bottom Sheet: Color Contrast Level
            if (activeSheet == HyperSheetType.CONTRAST) {
                HyperFloatingBottomSheet(
                    onDismissRequest = { activeSheet = HyperSheetType.NONE },
                    title = "Color Contrast",
                    subtitle = "Strengthen outlines and subtle labels"
                ) {
                    val levels = listOf(
                        "default" to "Default",
                        "medium" to "Medium",
                        "high" to "High"
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = hc.background,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            levels.forEachIndexed { idx, (key, label) ->
                                val selected = contrastLevel.equals(key, ignoreCase = true)
                                HyperRow(
                                    title = label,
                                    onClick = {
                                        if (onIntent != null) {
                                            onIntent(EditorIntent.SetContrastLevel(key))
                                        } else {
                                            localContrastLevel = key
                                        }
                                        activeSheet = HyperSheetType.NONE
                                    },
                                    trailing = {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = hc.primaryAccent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    },
                                    modifier = Modifier.testTag("contrast_level_$key")
                                )
                                if (idx < levels.lastIndex) HyperDivider()
                            }
                        }
                    }
                    HyperSecondaryPillButton(
                        text = "Close",
                        onClick = { activeSheet = HyperSheetType.NONE },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Floating 24.dp Dialog: Clear Cache
            if (showClearCacheDialog) {
                HyperDialog(
                    onDismissRequest = { showClearCacheDialog = false },
                    title = "Clear Render Cache?",
                    message = "Temporary GPU and bitmap caches will be flushed immediately. Your saved projects are never affected.",
                    confirmLabel = "Clear",
                    isDestructive = true,
                    onConfirm = {
                        com.example.ui.canvas.StudioMemoryPool.trimAll()
                        com.example.ui.canvas.True3DStudioEngine.clearCache()
                        com.example.ui.canvas.VectorDrawingEngine.clearSharedBitmapCache()
                        cacheClearedBadge = true
                        diagnosticsRefreshTick++
                        showClearCacheDialog = false
                    }
                )
            }
        }
    }
}

@Composable
private fun HyperSegmentedPillRow(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    testTagPrefix: String
) {
    val hc = LocalHyperColors.current
    Surface(
        shape = CircleShape,
        color = hc.secondaryPillFill,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (key, label) ->
                val selected = selectedKey == key
                Surface(
                    onClick = { onSelect(key) },
                    shape = CircleShape,
                    color = if (selected) hc.cardSurface else Color.Transparent,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .testTag("${testTagPrefix}_${key.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) hc.primaryText else hc.secondaryText,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
