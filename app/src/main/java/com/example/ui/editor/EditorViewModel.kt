package com.example.ui.editor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.database.PixelVectDatabase
import com.example.data.database.ProjectEntity
import com.example.data.model.*
import com.example.data.repository.PixelVectRepository
import com.example.data.security.SafeFileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

enum class ToolType {
    SELECT, TEXT, PEN, PENCIL, SCISSORS, KNIFE, ERASER, EYEDROPPER, SHAPE_BUILDER,
    CLONE_STAMP, LIQUIFY, DODGE, BURN, SMUDGE, MAGIC_WAND, LASSO, WIDTH_TOOL,
    RECTANGLE, CIRCLE, TRIANGLE, POLYGON, STAR, COG, CLOUD, DONUT,
    ARROW, HEART, CALLOUT, CROSS, SHIELD, ISOMETRIC_CUBE
}

@androidx.compose.runtime.Immutable
data class EditorState(
    val projectId: String = "",
    val projectName: String = "Untitled Artwork",
    val layers: List<DesignLayer> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val activeTool: ToolType = ToolType.SELECT,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val artboardWidth: Float = 800f,
    val artboardHeight: Float = 1000f,
    val artboardColor: Int = 0xFFFFFFFF.toInt(),
    val artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    val artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    val artboardGradientAngle: Float = 135f,
    val artboardImageUri: String? = null,
    val gridEnabled: Boolean = true,
    val gridSize: Float = 40f,
    val gridStyle: String = "SQUARE", // "SQUARE", "DOTS", "ISOMETRIC"
    val snapEnabled: Boolean = true,
    val recentColors: List<Int> = emptyList(),
    val isSaved: Boolean = true,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val clipboardCount: Int = 0,
    val viewportFitTrigger: Int = 0,
    val eraserWidth: Float = 24f,
    val showColorPicker: Boolean = false,
    val pickingFillColor: Boolean = true, // true if picked color is for Fill, false for Stroke
    val pickingColorTarget: String = "FILL", // "FILL", "STROKE", "FILL_END", "COLOR_3D", "ARTBOARD_BG", "ARTBOARD_BG_END", "TEXT_BG", "SHADOW", "INNER_SHADOW", "CHROMA_1", "CHROMA_2", "CHROMA_3", "CHROMA_KEY"
    val zoomStep: Float = 0.15f,
    val showExportDialog: Boolean = false,
    val showProjectList: Boolean = true,
    val contrastLevel: String = "default", // "default", "medium", "high"
    val maximizeTextContrast: Boolean = false,
    val useHardwarePipeline: Boolean = true,
    val forceCpuFallback: Boolean = false,
    val themeMode: String = "SYSTEM", // "SYSTEM", "LIGHT", "DARK"
    val dynamicColorEnabled: Boolean = false,
    val uiScale: Float = 1.0f, // 0.80f .. 1.30f scalable UI density multiplier
    val wireframeMode: Boolean = false,
    val showRulers: Boolean = false,
    val horizontalGuides: List<Float> = emptyList(),
    val verticalGuides: List<Float> = emptyList(),
    val customPalettes: List<CustomColorPalette> = defaultCustomPalettes(),
    val perspectiveEditMode: Boolean = false,
    val nudgeStepPx: Float = 4f,
    val activeQuickTray: String? = null,
    val quickBarExpanded: Boolean = false,
    val layersMoreToolsExpanded: Boolean = false,
    val gizmo3DActive: Boolean = false,
    // Illustrator & Photoshop Pro State
    val historyEntries: List<HistoryEntry> = emptyList(),
    val historyIndex: Int = 0,
    val copiedStyle: GraphicStyleData? = null,
    val savedStyles: List<GraphicStylePreset> = builtInGraphicStyles(),
    val activeGradientStopIndex: Int = 0,
    val maskBrushRestoreMode: Boolean = false,
    val maskBrushHardness: Float = 0.75f,
    // Illustrator Pro + GPU Pipeline + PixelLab 1:1 State
    val globalSwatches: List<GlobalSwatch> = emptyList(),
    val symbols: List<SymbolDefinition> = emptyList(),
    val textStylePresets: List<TextStylePreset> = TextStylePreset.builtInPixelLabStyles(),
    val showGpuPerformanceHud: Boolean = false,
    val magnetSnapEnabled: Boolean = false,
    val gridColumns: Int = 4,
    val gridRows: Int = 4,
    val bezierMaskEditMode: Boolean = false,
    // Studio Parity Extensions (Multi-Artboards, On-Canvas Handles, Marquee, Pen Node, Shape Builder, Pro Draw)
    val artboards: List<ArtboardPage> = listOf(ArtboardPage()),
    val activeArtboardIndex: Int = 0,
    val showArtboardStrip: Boolean = false,
    val gradientHandleEditMode: Boolean = false,
    val cropEditMode: Boolean = false,
    val marqueeSelectMode: Boolean = false,
    val selectedPathNodeIndex: Int? = null,
    val shapeBuilderEraseMode: Boolean = false,
    val proDrawSettings: ProDrawSettings = ProDrawSettings(),
    // Next-Tier Pro Studio State (Smart Guides, Overview Grid, Retouch, Mesh, Width Tool, Layer Search/Filter)
    val smartGuidesEnabled: Boolean = true,
    val activeSmartGuides: List<com.example.ui.canvas.SmartGuideLine> = emptyList(),
    val activeSpacingCallouts: List<com.example.ui.canvas.SpacingCallout> = emptyList(),
    val multiArtboardOverviewMode: Boolean = false,
    val retouchSettings: RetouchSettings = RetouchSettings(),
    val cloneSourcePoint: Pair<Float, Float>? = null,
    val magicWandLayerId: String? = null,
    val magicWandMaskWidth: Int = 0,
    val magicWandMaskHeight: Int = 0,
    val magicWandMask: BooleanArray? = null,
    val magicWandContours: List<Pair<Float, Float>> = emptyList(),
    val selectedWidthStopIndex: Int? = null,
    val selectedMeshNodeIndex: Int = 0,
    val layerSearchQuery: String = "",
    val layerTypeFilter: String = "ALL",
    // Precision Vector & Photo Compositing State (Perspective Grid, Lasso Selection, Before/After Wipe)
    val perspectiveGridMode: PerspectiveGridMode = PerspectiveGridMode.NONE,
    val lassoMode: LassoMode = LassoMode.FREEHAND,
    val beforeAfterSplitEnabled: Boolean = false,
    val beforeAfterSplitRatio: Float = 0.5f,
    val lastSelectionPolygon: List<Pair<Float, Float>> = emptyList(),
    // Interactive Keep (+) & Remove (-) Background Cutout Brush State
    val bgCutoutBrushMode: CutoutBrushMode = CutoutBrushMode.NONE,
    val bgCutoutBrushSize: Float = 28f,
    val bgCutoutKeepStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    val bgCutoutRemoveStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    // Live Intertwine & Overlap Weaving State
    val intertwineInputMode: IntertwineInputMode = IntertwineInputMode.OFF,
    val intertwineZoneRadius: Float = 56f,
    // Live On-Canvas Puppet Warp & Freeform Multi-Point Gradient Edit State
    val puppetWarpEditMode: Boolean = false,
    val selectedPuppetPinId: String? = null,
    val freeformGradientEditMode: Boolean = false,
    val selectedFreeformPinIndex: Int = 0,
    // Custom Brush Studio & Seamless Pattern Maker Library State
    val customBrushes: List<CustomBrushPreset> = defaultCustomBrushPresets(),
    val customPatterns: List<CustomPatternPreset> = defaultCustomPatternPresets(),
    val activeCustomBrushId: String? = null,
    // Crash Recovery Autosave Checkpoint (non-null if an unsaved session was interrupted)
    val recoverySnapshot: CrashRecoverySnapshot? = null,
    // Stage 6: Adaptive Workspace Preset (PixelLab Quick / Vector Pro / Photo Retouch)
    val workspacePreset: StudioWorkspacePreset = StudioWorkspacePreset.VECTOR_PRO,
    // Stage 7: Offline Brand Kits & Keyframe Motion Timeline
    val brandKits: List<StudioBrandKit> = StudioBrandKit.builtInStarterKits(),
    val motionTimeline: ArtboardMotionTimeline = ArtboardMotionTimeline(),
    // Offline Snapseed Saved Custom Looks (persisted locally + QR-shareable)
    val savedCustomLooks: List<SavedCustomLook> = emptyList()
)

enum class LayerAlignment { LEFT, CENTER_H, RIGHT, TOP, MIDDLE_V, BOTTOM }

class EditorViewModel(
    application: Application,
    private val repository: PixelVectRepository
) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state.asStateFlow()

    private val undoRedoManager = UndoRedoManager()
    private var autoSaveJob: Job? = null
    private val saveMutex = Mutex()
    private val editRevision = AtomicLong(0L)
    private val deletedProjectIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var clipboardLayers: List<DesignLayer> = emptyList()

    private val prefs = application.getSharedPreferences("pixelvect_prefs", android.content.Context.MODE_PRIVATE)

    init {
        // Load all persistent studio preferences
        _state.value = _state.value.copy(
            themeMode = prefs.getString("theme_mode", "SYSTEM") ?: "SYSTEM",
            dynamicColorEnabled = prefs.getBoolean("dynamic_color", false),
            uiScale = prefs.getFloat("ui_scale", 1.0f).coerceIn(0.80f, 1.30f),
            contrastLevel = prefs.getString("contrast_level", "default") ?: "default",
            maximizeTextContrast = prefs.getBoolean("max_text_contrast", false),
            useHardwarePipeline = prefs.getBoolean("use_hw_pipeline", true),
            forceCpuFallback = prefs.getBoolean("force_cpu_fallback", false),
            gridEnabled = prefs.getBoolean("grid_enabled", true),
            snapEnabled = prefs.getBoolean("snap_enabled", true),
            gridSize = prefs.getFloat("grid_size", 40f).coerceIn(10f, 120f),
            gridStyle = prefs.getString("grid_style", "SQUARE") ?: "SQUARE",
            zoomStep = prefs.getFloat("zoom_step", 0.15f).coerceIn(0.05f, 0.50f),
            showRulers = prefs.getBoolean("show_rulers", false),
            customPalettes = deserializePalettesFromJson(prefs.getString("custom_palettes_json", null)),
            savedStyles = builtInGraphicStyles() + deserializeGraphicStylePresets(prefs.getString("custom_graphic_styles_json", null)),
            textStylePresets = TextStylePreset.builtInPixelLabStyles() + deserializeTextStylePresets(prefs.getString("custom_text_styles_json", null)),
            showGpuPerformanceHud = prefs.getBoolean("show_gpu_hud", false),
            magnetSnapEnabled = prefs.getBoolean("magnet_snap_enabled", false),
            gridColumns = prefs.getInt("grid_columns", 4).coerceIn(2, 16),
            gridRows = prefs.getInt("grid_rows", 4).coerceIn(2, 16),
            workspacePreset = StudioWorkspacePreset.fromStoredName(prefs.getString("workspace_preset", null)),
            brandKits = StudioBrandKit.decodeList(prefs.getString("studio_brand_kits_json", null)),
            savedCustomLooks = decodeSavedCustomLooks(prefs.getString("custom_looks_json", null))
        )

        // Load recent colors
        viewModelScope.launch {
            repository.recentColors.collect { colors ->
                _state.value = _state.value.copy(
                    recentColors = colors.map { it.argbValue }
                )
            }
        }

        // Load cross-project Custom Brush presets from Room (merged with built-in starters)
        viewModelScope.launch {
            repository.allCustomBrushes.collect { saved ->
                val savedIds = saved.map { it.id }.toSet()
                val merged = saved + defaultCustomBrushPresets().filterNot { it.id in savedIds }
                _state.value = _state.value.copy(customBrushes = merged)
            }
        }

        // Load cross-project Seamless Pattern presets from Room (merged with built-in starters)
        viewModelScope.launch {
            repository.allCustomPatterns.collect { saved ->
                val savedIds = saved.map { it.id }.toSet()
                val merged = saved + defaultCustomPatternPresets().filterNot { it.id in savedIds }
                _state.value = _state.value.copy(customPatterns = merged)
            }
        }

        // Silent background cleanup of stale temporary camera captures (>24h old) + check crash recovery
        viewModelScope.launch(Dispatchers.IO) {
            cleanupStaleTempFiles()
            val pendingRecovery = CrashRecoveryManager.readSnapshot(getApplication())
            if (pendingRecovery != null) {
                _state.value = _state.value.copy(recoverySnapshot = pendingRecovery)
            }
        }
    }

    fun loadProject(id: String) {
        viewModelScope.launch {
            val project = repository.getProjectById(id)
            if (project != null) {
                val savedArtboardColor = prefs.getInt("artboard_color_${project.id}", 0xFFFFFFFF.toInt())
                val savedBgType = try {
                    ArtboardBackgroundType.valueOf(prefs.getString("artboard_bg_type_${project.id}", ArtboardBackgroundType.SOLID.name) ?: ArtboardBackgroundType.SOLID.name)
                } catch (_: Exception) { ArtboardBackgroundType.SOLID }
                val savedArtboardColorEnd = prefs.getInt("artboard_color_end_${project.id}", 0xFF3D5AFE.toInt())
                val savedGradAngle = prefs.getFloat("artboard_grad_angle_${project.id}", 135f)
                val savedBgImageUri = prefs.getString("artboard_image_uri_${project.id}", null)
                val hGuides = deserializeFloatList(prefs.getString("h_guides_${project.id}", null))
                val vGuides = deserializeFloatList(prefs.getString("v_guides_${project.id}", null))

                val envelope = DocumentEnvelope.decode(
                    rawJson = project.layersJson,
                    fallbackWidth = project.widthPx,
                    fallbackHeight = project.heightPx,
                    fallbackBgType = savedBgType,
                    fallbackBgColor = savedArtboardColor,
                    fallbackBgColorEnd = savedArtboardColorEnd,
                    fallbackBgAngle = savedGradAngle,
                    fallbackBgImageUri = savedBgImageUri,
                    fallbackHGuides = hGuides,
                    fallbackVGuides = vGuides
                )
                val activePage = envelope.artboards[envelope.activeArtboardIndex]
                val list = activePage.layers

                undoRedoManager.reset("Open Canvas")
                val (initTimeline, initHistoryIdx) = undoRedoManager.buildTimeline(list)
                val loadedSwatches = deserializeGlobalSwatches(prefs.getString("global_swatches_${project.id}", null))
                val loadedSymbols = deserializeSymbols(prefs.getString("symbols_${project.id}", null))
                val loadedMotionTimeline = deserializeMotionTimeline(prefs.getString("motion_timeline_${project.id}", null))
                _state.value = _state.value.copy(
                    projectId = project.id,
                    projectName = project.name,
                    layers = list,
                    selectedIds = emptySet(),
                    activeTool = ToolType.SELECT,
                    zoom = 1f,
                    panX = 0f,
                    panY = 0f,
                    artboardWidth = activePage.width,
                    artboardHeight = activePage.height,
                    artboardColor = activePage.backgroundColor,
                    artboardBgType = activePage.backgroundType,
                    artboardColorEnd = activePage.backgroundColorEnd,
                    artboardGradientAngle = activePage.gradientAngle,
                    artboardImageUri = activePage.backgroundImageUri,
                    horizontalGuides = activePage.horizontalGuides,
                    verticalGuides = activePage.verticalGuides,
                    artboards = envelope.artboards,
                    activeArtboardIndex = envelope.activeArtboardIndex,
                    showArtboardStrip = envelope.artboards.size > 1,
                    globalSwatches = loadedSwatches,
                    symbols = loadedSymbols,
                    motionTimeline = loadedMotionTimeline,
                    wireframeMode = false,
                    perspectiveEditMode = false,
                    bezierMaskEditMode = false,
                    gradientHandleEditMode = false,
                    cropEditMode = false,
                    marqueeSelectMode = false,
                    selectedPathNodeIndex = null,
                    shapeBuilderEraseMode = false,
                    activeQuickTray = null,
                    viewportFitTrigger = _state.value.viewportFitTrigger + 1,
                    showProjectList = false,
                    showColorPicker = false,
                    showExportDialog = false,
                    canUndo = false,
                    canRedo = false,
                    historyEntries = initTimeline,
                    historyIndex = initHistoryIdx,
                    isSaved = true
                )
            }
        }
    }

    fun createNewProject(name: String, width: Float, height: Float) {
        val safeW = width.coerceIn(64f, 8192f)
        val safeH = height.coerceIn(64f, 8192f)
        val id = UUID.randomUUID().toString()
        val defaultLayers = listOf(
            DesignLayer(
                id = UUID.randomUUID().toString(),
                name = "Initial Rectangle",
                type = LayerType.RECTANGLE,
                x = safeW / 2f - 100f,
                y = safeH / 2f - 100f,
                width = 200f,
                height = 200f,
                fillColor = 0xFF263CD9.toInt()
            )
        )

        val initialBoard = ArtboardPage(
            name = "Artboard 1",
            width = safeW,
            height = safeH,
            backgroundType = ArtboardBackgroundType.SOLID,
            backgroundColor = 0xFFFFFFFF.toInt(),
            backgroundColorEnd = 0xFF3D5AFE.toInt(),
            gradientAngle = 135f,
            layers = defaultLayers
        )
        undoRedoManager.reset("New Canvas")
        val (initTimeline, initHistoryIdx) = undoRedoManager.buildTimeline(defaultLayers)
        _state.value = _state.value.copy(
            projectId = id,
            projectName = name.ifBlank { "Untitled Artwork" },
            layers = defaultLayers,
            selectedIds = emptySet(),
            activeTool = ToolType.SELECT,
            zoom = 1f,
            panX = 0f,
            panY = 0f,
            artboardWidth = safeW,
            artboardHeight = safeH,
            artboardColor = 0xFFFFFFFF.toInt(),
            artboardBgType = ArtboardBackgroundType.SOLID,
            artboardColorEnd = 0xFF3D5AFE.toInt(),
            artboardGradientAngle = 135f,
            artboardImageUri = null,
            horizontalGuides = emptyList(),
            verticalGuides = emptyList(),
            artboards = listOf(initialBoard),
            activeArtboardIndex = 0,
            showArtboardStrip = false,
            globalSwatches = emptyList(),
            symbols = emptyList(),
            motionTimeline = ArtboardMotionTimeline(),
            wireframeMode = false,
            perspectiveEditMode = false,
            bezierMaskEditMode = false,
            gradientHandleEditMode = false,
            cropEditMode = false,
            marqueeSelectMode = false,
            selectedPathNodeIndex = null,
            shapeBuilderEraseMode = false,
            activeQuickTray = null,
            viewportFitTrigger = _state.value.viewportFitTrigger + 1,
            showProjectList = false,
            showColorPicker = false,
            showExportDialog = false,
            canUndo = false,
            canRedo = false,
            historyEntries = initTimeline,
            historyIndex = initHistoryIdx,
            isSaved = false
        )
        saveProject()
    }

    fun createProjectWithLayers(
        name: String,
        width: Float,
        height: Float,
        layers: List<DesignLayer>,
        artboardColor: Int = 0xFFFFFFFF.toInt(),
        artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
        artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
        artboardGradientAngle: Float = 135f,
        artboardImageUri: String? = null,
        horizontalGuides: List<Float> = emptyList(),
        verticalGuides: List<Float> = emptyList(),
        artboards: List<ArtboardPage>? = null,
        activeArtboardIndex: Int = 0,
        globalSwatches: List<GlobalSwatch> = emptyList(),
        symbols: List<SymbolDefinition> = emptyList()
    ) {
        val safeW = width.coerceIn(64f, 8192f)
        val safeH = height.coerceIn(64f, 8192f)
        val id = UUID.randomUUID().toString()
        val effectiveBoards = if (!artboards.isNullOrEmpty()) artboards else listOf(
            ArtboardPage(
                name = "Artboard 1",
                width = safeW,
                height = safeH,
                backgroundType = artboardBgType,
                backgroundColor = artboardColor,
                backgroundColorEnd = artboardColorEnd,
                gradientAngle = artboardGradientAngle,
                backgroundImageUri = artboardImageUri,
                horizontalGuides = horizontalGuides,
                verticalGuides = verticalGuides,
                layers = layers
            )
        )
        val safeActiveIdx = activeArtboardIndex.coerceIn(0, effectiveBoards.lastIndex)
        val activeBoard = effectiveBoards[safeActiveIdx]

        undoRedoManager.reset("Open Canvas")
        val (initTimeline, initHistoryIdx) = undoRedoManager.buildTimeline(activeBoard.layers)
        if (globalSwatches.isNotEmpty()) persistGlobalSwatches(id, globalSwatches)
        if (symbols.isNotEmpty()) persistSymbols(id, symbols)
        _state.value = _state.value.copy(
            projectId = id,
            projectName = name.ifBlank { "Traced Vector" },
            layers = activeBoard.layers,
            selectedIds = emptySet(),
            activeTool = ToolType.SELECT,
            zoom = 1f,
            panX = 0f,
            panY = 0f,
            artboardWidth = activeBoard.width,
            artboardHeight = activeBoard.height,
            artboardColor = activeBoard.backgroundColor,
            artboardBgType = activeBoard.backgroundType,
            artboardColorEnd = activeBoard.backgroundColorEnd,
            artboardGradientAngle = activeBoard.gradientAngle,
            artboardImageUri = activeBoard.backgroundImageUri,
            horizontalGuides = activeBoard.horizontalGuides,
            verticalGuides = activeBoard.verticalGuides,
            artboards = effectiveBoards,
            activeArtboardIndex = safeActiveIdx,
            showArtboardStrip = effectiveBoards.size > 1,
            globalSwatches = globalSwatches,
            symbols = symbols,
            motionTimeline = ArtboardMotionTimeline(),
            wireframeMode = false,
            perspectiveEditMode = false,
            bezierMaskEditMode = false,
            gradientHandleEditMode = false,
            cropEditMode = false,
            marqueeSelectMode = false,
            selectedPathNodeIndex = null,
            shapeBuilderEraseMode = false,
            activeQuickTray = null,
            viewportFitTrigger = _state.value.viewportFitTrigger + 1,
            showProjectList = false,
            showColorPicker = false,
            showExportDialog = false,
            canUndo = false,
            canRedo = false,
            historyEntries = initTimeline,
            historyIndex = initHistoryIdx,
            isSaved = false
        )
        saveProject()
    }

    fun createProjectFromTemplate(template: StudioTemplate) {
        createProjectWithLayers(
            name = template.title,
            width = template.width,
            height = template.height,
            layers = template.buildLayers(),
            artboardColor = template.artboardColor
        )
    }

    fun importPvectArchive(archive: PvectArchive) {
        val unpacked = unpackPvectEmbeddedAssets(getApplication(), archive)
        createProjectWithLayers(
            name = unpacked.projectName,
            width = unpacked.artboardWidth,
            height = unpacked.artboardHeight,
            layers = unpacked.layers,
            artboardColor = unpacked.artboardColor,
            artboardBgType = unpacked.artboardBgType,
            artboardColorEnd = unpacked.artboardColorEnd,
            artboardGradientAngle = unpacked.artboardGradientAngle,
            artboardImageUri = unpacked.artboardImageUri,
            horizontalGuides = unpacked.horizontalGuides,
            verticalGuides = unpacked.verticalGuides,
            artboards = unpacked.artboards.ifEmpty { null },
            activeArtboardIndex = unpacked.activeArtboardIndex,
            globalSwatches = unpacked.globalSwatches,
            symbols = unpacked.symbols
        )
    }

    fun selectProject(id: String) {
        loadProject(id)
    }

    fun closeProject() {
        autoSaveJob?.cancel()
        if (_state.value.projectId.isNotEmpty()) {
            saveProject()
        }
        _state.value = _state.value.copy(
            showProjectList = true,
            showColorPicker = false,
            showExportDialog = false
        )
    }

    fun deleteProject(id: String) {
        val app = getApplication<Application>()
        deletedProjectIds.add(id)
        if (_state.value.projectId == id) {
            autoSaveJob?.cancel()
            CrashRecoveryManager.clearSnapshot(app)
            _state.value = _state.value.copy(
                projectId = "",
                layers = emptyList(),
                selectedIds = emptySet(),
                motionTimeline = ArtboardMotionTimeline(),
                isSaved = true,
                recoverySnapshot = null,
                showProjectList = true
            )
        }
        prefs.edit()
            .remove("artboard_color_$id")
            .remove("artboard_bg_type_$id")
            .remove("artboard_color_end_$id")
            .remove("artboard_grad_angle_$id")
            .remove("artboard_image_uri_$id")
            .remove("h_guides_$id")
            .remove("v_guides_$id")
            .remove("global_swatches_$id")
            .remove("symbols_$id")
            .remove("motion_timeline_$id")
            .apply()
        ProjectOrganizationStore.removeProjectMeta(app, id)
        viewModelScope.launch {
            saveMutex.withLock {
                val thumbDir = java.io.File(app.filesDir, "thumbnails")
                val slug = SafeFileUtils.sanitizeSlug(id, fallback = "project")
                listOf("$id.png", "$slug.png").distinct().forEach { name ->
                    val thumbFile = SafeFileUtils.resolveConfinedFile(thumbDir, name)
                    if (thumbFile != null && thumbFile.exists()) {
                        thumbFile.delete()
                    }
                }
                repository.deleteProject(id)
            }
        }
    }

    fun renameProject(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        if (_state.value.projectId == id) {
            _state.value = _state.value.copy(projectName = trimmed)
        }
        viewModelScope.launch {
            saveMutex.withLock {
                val existing = repository.getProjectById(id) ?: return@withLock
                repository.saveProject(
                    existing.copy(
                        name = trimmed,
                        modifiedAt = System.currentTimeMillis()
                    )
                )
                if (_state.value.projectId == id) {
                    _state.value = _state.value.copy(projectName = trimmed)
                }
            }
        }
    }

    fun duplicateProject(id: String) {
        viewModelScope.launch {
            saveMutex.withLock {
                val existing = repository.getProjectById(id) ?: return@withLock
                val newId = UUID.randomUUID().toString()
                val now = System.currentTimeMillis()
                val existingBg = prefs.getInt("artboard_color_$id", 0xFFFFFFFF.toInt())
                val existingBgType = prefs.getString("artboard_bg_type_$id", ArtboardBackgroundType.SOLID.name)
                val existingBgEnd = prefs.getInt("artboard_color_end_$id", 0xFF3D5AFE.toInt())
                val existingGradAngle = prefs.getFloat("artboard_grad_angle_$id", 135f)
                val existingBgImage = prefs.getString("artboard_image_uri_$id", null)
                val existingH = prefs.getString("h_guides_$id", null)
                val existingV = prefs.getString("v_guides_$id", null)
                val existingMotion = prefs.getString("motion_timeline_$id", null)
                prefs.edit()
                    .putInt("artboard_color_$newId", existingBg)
                    .putString("artboard_bg_type_$newId", existingBgType)
                    .putInt("artboard_color_end_$newId", existingBgEnd)
                    .putFloat("artboard_grad_angle_$newId", existingGradAngle)
                    .apply {
                        if (existingBgImage != null) putString("artboard_image_uri_$newId", existingBgImage)
                        if (existingH != null) putString("h_guides_$newId", existingH)
                        if (existingV != null) putString("v_guides_$newId", existingV)
                        if (existingMotion != null) putString("motion_timeline_$newId", existingMotion)
                    }
                    .apply()

                var copiedThumbPath: String? = null
                existing.thumbnailPath?.let { srcPath ->
                    val srcFile = java.io.File(srcPath)
                    if (srcFile.exists()) {
                        val dstDir = java.io.File(getApplication<Application>().filesDir, "thumbnails")
                        if (!dstDir.exists()) dstDir.mkdirs()
                        val dstSlug = SafeFileUtils.sanitizeSlug(newId, fallback = "project")
                        val dstFile = SafeFileUtils.resolveConfinedFile(dstDir, "$dstSlug.png")
                        if (dstFile != null) {
                            try {
                                srcFile.copyTo(dstFile, overwrite = true)
                                copiedThumbPath = dstFile.absolutePath
                            } catch (_: Exception) {}
                        }
                    }
                }

                repository.saveProject(
                    existing.copy(
                        id = newId,
                        name = "${existing.name} Copy",
                        createdAt = now,
                        modifiedAt = now,
                        thumbnailPath = copiedThumbPath
                    )
                )
            }
        }
    }

    fun bulkDeleteProjects(ids: Set<String>) {
        if (ids.isEmpty()) return
        ids.forEach { deleteProject(it) }
        if (_state.value.projectId in ids) {
            CrashRecoveryManager.clearSnapshot(getApplication())
            _state.value = _state.value.copy(
                projectId = "",
                layers = emptyList(),
                selectedIds = emptySet(),
                motionTimeline = ArtboardMotionTimeline(),
                showProjectList = true
            )
        }
    }

    fun bulkDuplicateProjects(ids: Set<String>) {
        if (ids.isEmpty()) return
        ids.forEach { duplicateProject(it) }
    }

    fun bulkMoveProjectsToFolder(ids: Set<String>, folder: String) {
        if (ids.isEmpty()) return
        val app = getApplication<Application>()
        val existingMeta = ProjectOrganizationStore.loadAllMeta(app)
        ids.forEach { id ->
            val currentTags = existingMeta[id]?.tags ?: emptyList()
            ProjectOrganizationStore.setProjectMeta(app, id, folder, currentTags)
        }
    }

    fun restoreCrashRecoverySnapshot() {
        val snap = _state.value.recoverySnapshot ?: return
        viewModelScope.launch {
            val decoded = DocumentEnvelope.decode(
                rawJson = snap.layersJson,
                fallbackWidth = snap.artboardWidth,
                fallbackHeight = snap.artboardHeight,
                fallbackBgType = snap.artboardBgType,
                fallbackBgColor = snap.artboardColor,
                fallbackBgColorEnd = snap.artboardColorEnd,
                fallbackBgAngle = snap.artboardGradientAngle,
                fallbackBgImageUri = snap.artboardImageUri
            )
            val pages = decoded.artboards.ifEmpty { listOf(ArtboardPage(width = snap.artboardWidth, height = snap.artboardHeight)) }
            val activeIdx = snap.activeArtboardIndex.coerceIn(0, pages.lastIndex)
            val activePage = pages[activeIdx]
            undoRedoManager.clear()
            _state.value = _state.value.copy(
                projectId = snap.projectId,
                projectName = snap.projectName,
                artboards = pages,
                activeArtboardIndex = activeIdx,
                layers = activePage.layers,
                selectedIds = emptySet(),
                artboardWidth = activePage.width,
                artboardHeight = activePage.height,
                artboardColor = activePage.backgroundColor,
                artboardBgType = activePage.backgroundType,
                artboardColorEnd = activePage.backgroundColorEnd,
                artboardGradientAngle = activePage.gradientAngle,
                artboardImageUri = activePage.backgroundImageUri,
                showProjectList = false,
                isSaved = false,
                recoverySnapshot = null,
                viewportFitTrigger = _state.value.viewportFitTrigger + 1
            )
            saveProject()
        }
    }

    fun dismissCrashRecoverySnapshot() {
        CrashRecoveryManager.clearSnapshot(getApplication())
        _state.value = _state.value.copy(recoverySnapshot = null)
    }

    fun writeRecoveryCheckpointNow() {
        val current = _state.value
        if (current.projectId.isEmpty() || current.showProjectList || current.isSaved) return
        viewModelScope.launch(Dispatchers.IO) {
            writeRecoverySnapshotInternal(current)
        }
    }

    private fun writeRecoverySnapshotInternal(current: EditorState) {
        if (current.projectId.isEmpty()) return
        val syncedArtboards = syncActiveArtboardSnapshot(current)
        val layersString = if (syncedArtboards.size > 1) {
            DocumentEnvelope.encode(syncedArtboards, current.activeArtboardIndex)
        } else {
            val arr = JSONArray()
            current.layers.forEach { arr.put(it.toJson()) }
            arr.toString()
        }
        CrashRecoveryManager.writeSnapshot(
            context = getApplication(),
            snapshot = CrashRecoverySnapshot(
                projectId = current.projectId,
                projectName = current.projectName,
                savedAtMillis = System.currentTimeMillis(),
                artboardWidth = current.artboardWidth,
                artboardHeight = current.artboardHeight,
                artboardColor = current.artboardColor,
                artboardBgType = current.artboardBgType,
                artboardColorEnd = current.artboardColorEnd,
                artboardGradientAngle = current.artboardGradientAngle,
                artboardImageUri = current.artboardImageUri,
                layersJson = layersString,
                activeArtboardIndex = current.activeArtboardIndex
            )
        )
    }

    fun importCustomBrushPackJson(rawJson: String): Int {
        val app = getApplication<Application>()
        val imported = decodeCustomBrushPackJson(rawJson) { b64 ->
            com.example.ui.canvas.CustomBrushAndPatternEngine.restoreStampFromBase64(app, b64)
        }
        if (imported.isEmpty()) return 0
        val current = _state.value
        val importedIds = imported.map { it.id }.toSet()
        _state.value = current.copy(customBrushes = imported + current.customBrushes.filterNot { it.id in importedIds })
        viewModelScope.launch(Dispatchers.IO) {
            imported.forEach { repository.saveCustomBrush(it) }
        }
        return imported.size
    }

    fun importCustomPatternPackJson(rawJson: String): Int {
        val imported = decodeCustomPatternPackJson(rawJson)
        if (imported.isEmpty()) return 0
        val current = _state.value
        val importedIds = imported.map { it.id }.toSet()
        _state.value = current.copy(customPatterns = imported + current.customPatterns.filterNot { it.id in importedIds })
        viewModelScope.launch(Dispatchers.IO) {
            imported.forEach { repository.saveCustomPattern(it) }
        }
        return imported.size
    }

    fun buildPvectBackupJsonForProject(id: String, onReady: (String?, String) -> Unit) {
        viewModelScope.launch {
            val entity = repository.getProjectById(id)
            if (entity == null) {
                onReady(null, "project")
                return@launch
            }
            val savedBgType = try {
                ArtboardBackgroundType.valueOf(prefs.getString("artboard_bg_type_${entity.id}", ArtboardBackgroundType.SOLID.name) ?: ArtboardBackgroundType.SOLID.name)
            } catch (_: Exception) { ArtboardBackgroundType.SOLID }
            val envelope = DocumentEnvelope.decode(
                rawJson = entity.layersJson,
                fallbackWidth = entity.widthPx,
                fallbackHeight = entity.heightPx,
                fallbackBgType = savedBgType,
                fallbackBgColor = prefs.getInt("artboard_color_${entity.id}", 0xFFFFFFFF.toInt()),
                fallbackBgColorEnd = prefs.getInt("artboard_color_end_${entity.id}", 0xFF3D5AFE.toInt()),
                fallbackBgAngle = prefs.getFloat("artboard_grad_angle_${entity.id}", 135f),
                fallbackBgImageUri = prefs.getString("artboard_image_uri_${entity.id}", null),
                fallbackHGuides = deserializeFloatList(prefs.getString("h_guides_${entity.id}", null)),
                fallbackVGuides = deserializeFloatList(prefs.getString("v_guides_${entity.id}", null))
            )
            val activeBoard = envelope.artboards[envelope.activeArtboardIndex]
            val swatches = deserializeGlobalSwatches(prefs.getString("global_swatches_${entity.id}", null))
            val symbols = deserializeSymbols(prefs.getString("symbols_${entity.id}", null))
            val rawArchive = PvectArchive(
                formatVersion = 3,
                projectName = entity.name,
                artboardWidth = activeBoard.width,
                artboardHeight = activeBoard.height,
                artboardColor = activeBoard.backgroundColor,
                artboardBgType = activeBoard.backgroundType,
                artboardColorEnd = activeBoard.backgroundColorEnd,
                artboardGradientAngle = activeBoard.gradientAngle,
                artboardImageUri = activeBoard.backgroundImageUri,
                horizontalGuides = activeBoard.horizontalGuides,
                verticalGuides = activeBoard.verticalGuides,
                layers = activeBoard.layers,
                artboards = envelope.artboards,
                activeArtboardIndex = envelope.activeArtboardIndex,
                globalSwatches = swatches,
                symbols = symbols
            )
            val portableArchive = packPvectWithEmbeddedAssets(getApplication(), rawArchive)
            onReady(encodePvectArchive(portableArchive), entity.name)
        }
    }

    fun handleIntent(intent: EditorIntent) {
        val beforeLayers = _state.value.layers
        val beforeHistoryRev = undoRedoManager.revision
        processIntent(intent)
        val after = _state.value
        if (after.layers !== beforeLayers || undoRedoManager.revision != beforeHistoryRev || after.historyEntries.isEmpty()) {
            val (timeline, activeIdx) = undoRedoManager.buildTimeline(after.layers)
            _state.value = after.copy(
                historyEntries = timeline,
                historyIndex = activeIdx,
                canUndo = undoRedoManager.canUndo(),
                canRedo = undoRedoManager.canRedo()
            )
        }
    }

    private fun resolveToolForSelection(
        currentTool: ToolType,
        layers: List<DesignLayer>,
        selectedIds: Set<String>
    ): ToolType {
        val primary = layers.find { it.id == selectedIds.firstOrNull() }
        return if (isToolCompatibleWithLayer(currentTool, primary)) currentTool else ToolType.SELECT
    }

    private fun autoFitTextLayerBounds(old: DesignLayer, updated: DesignLayer): DesignLayer {
        if (old.type != LayerType.TEXT || updated.type != LayerType.TEXT) return updated
        // Preserve manual drag-resize gestures where width or height already changed
        if (updated.width != old.width || updated.height != old.height) return updated

        val typographyChanged = updated.textSize != old.textSize ||
            updated.text != old.text ||
            updated.isBold != old.isBold ||
            updated.isItalic != old.isItalic ||
            updated.letterSpacing != old.letterSpacing ||
            updated.lineSpacing != old.lineSpacing ||
            updated.textPaddingLeft != old.textPaddingLeft ||
            updated.textPaddingRight != old.textPaddingRight
        if (!typographyChanged) return updated

        val lines = updated.text.ifEmpty { " " }.split("\n")
        val lineMult = updated.lineSpacing.coerceIn(0.7f, 3.0f)
        val safeFontSize = updated.textSize.coerceAtLeast(1f)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = safeFontSize
            val style = when {
                updated.isBold && updated.isItalic -> android.graphics.Typeface.BOLD_ITALIC
                updated.isBold -> android.graphics.Typeface.BOLD
                updated.isItalic -> android.graphics.Typeface.ITALIC
                else -> android.graphics.Typeface.NORMAL
            }
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, style)
            letterSpacing = updated.letterSpacing
        }

        val measuredMaxLine = lines.maxOfOrNull { ln ->
            val raw = try {
                paint.measureText(ln)
            } catch (_: Exception) {
                0f
            }
            if (raw > 0f) raw else ln.length * safeFontSize * (0.58f + updated.letterSpacing.coerceAtLeast(0f))
        } ?: (safeFontSize * 2f)

        val padH = updated.textPaddingLeft.coerceIn(0f, 120f) + updated.textPaddingRight.coerceIn(0f, 120f)
        val strokePad = (updated.strokeWidth * 2f) + (if (updated.outerStrokeEnabled) updated.outerStrokeWidth * 2f else 0f)
        val measuredW = measuredMaxLine + padH + strokePad + safeFontSize * 0.65f + 24f
        val measuredH = (lines.size * safeFontSize * lineMult) + strokePad + safeFontSize * 0.45f + 20f

        val (newW, newH) = if (updated.textSize != old.textSize) {
            val ratio = safeFontSize / old.textSize.coerceAtLeast(1f)
            val scaledW = maxOf(measuredW, old.width * ratio).coerceIn(48f, 16384f)
            val scaledH = maxOf(measuredH, old.height * ratio).coerceIn(36f, 16384f)
            scaledW to scaledH
        } else {
            maxOf(old.width, measuredW).coerceIn(48f, 16384f) to
                maxOf(old.height, measuredH).coerceIn(36f, 16384f)
        }

        val cx = old.x + old.width / 2f
        val cy = old.y + old.height / 2f
        val nextX = if (old.x == updated.x) cx - newW / 2f else updated.x
        val nextY = if (old.y == updated.y) cy - newH / 2f else updated.y
        return updated.copy(x = nextX, y = nextY, width = newW, height = newH)
    }

    private fun processIntent(intent: EditorIntent) {
        val current = _state.value
        when (intent) {
            is EditorIntent.AddLayer -> {
                saveUndoState("Add ${intent.type.name.lowercase().replaceFirstChar { it.uppercase() }}")
                val rawLayer = intent.layer ?: run {
                    val id = UUID.randomUUID().toString()
                    val type = intent.type
                    val name = "Layer ${_state.value.layers.size + 1} (${type.name.lowercase().replaceFirstChar { it.uppercase() }})"
                    DesignLayer(
                        id = id,
                        name = name,
                        type = type,
                        x = current.artboardWidth / 2f - 100f,
                        y = current.artboardHeight / 2f - 100f,
                        width = 200f,
                        height = 200f,
                        aspectLocked = (type == LayerType.IMAGE),
                        fillColor = if (current.layers.isNotEmpty()) current.layers.last().fillColor else 0xFF263CD9.toInt()
                    )
                }
                val activeBrush = current.activeCustomBrushId?.let { brushId ->
                    current.customBrushes.firstOrNull { it.id == brushId }
                }
                val newLayer = if (activeBrush != null && rawLayer.type == LayerType.PATH && rawLayer.vectorBrushMode == VectorBrushMode.NONE) {
                    activeBrush.applyToLayer(rawLayer, overrideStrokeWidth = true)
                } else {
                    rawLayer
                }

                val mutableLayers = current.layers.toMutableList()
                mutableLayers.add(newLayer)

                val newSel = setOf(newLayer.id)
                _state.value = current.copy(
                    layers = mutableLayers,
                    selectedIds = newSel,
                    activeTool = resolveToolForSelection(current.activeTool, mutableLayers, newSel),
                    isSaved = false,
                    canUndo = true,
                    canRedo = false
                )
                triggerAutoSave()
            }
            is EditorIntent.UpdateLayer -> {
                if (intent.saveUndo) {
                    saveUndoState()
                }
                val index = current.layers.indexOfFirst { it.id == intent.layer.id }
                if (index != -1) {
                    val oldLayer = current.layers[index]
                    val rawAdjusted = autoFitTextLayerBounds(oldLayer, intent.layer)
                    val dx = rawAdjusted.x - oldLayer.x
                    val dy = rawAdjusted.y - oldLayer.y
                    val adjustedLayer = if ((dx != 0f || dy != 0f) && oldLayer.intertwineZones == rawAdjusted.intertwineZones) {
                        translateIntertwineZones(rawAdjusted, dx, dy)
                    } else {
                        rawAdjusted
                    }
                    val mutableLayers = current.layers.toMutableList()
                    mutableLayers[index] = adjustedLayer
                    if ((oldLayer.isGroup || oldLayer.type == LayerType.GROUP) && (dx != 0f || dy != 0f)) {
                        for (i in mutableLayers.indices) {
                            val child = mutableLayers[i]
                            if (child.groupId == oldLayer.id && child.intertwineZones.isNotEmpty()) {
                                mutableLayers[i] = translateIntertwineZones(child, dx, dy)
                            }
                        }
                    }
                    _state.value = current.copy(
                        layers = mutableLayers,
                        isSaved = false,
                        canUndo = undoRedoManager.canUndo(),
                        canRedo = false
                    )
                    triggerAutoSave(isContinuousGesture = !intent.saveUndo)
                }
            }
            is EditorIntent.DeleteSelected -> {
                if (current.selectedIds.isNotEmpty()) {
                    saveUndoState()
                    val deleteGroupIds = current.layers
                        .filter { it.id in current.selectedIds && (it.isGroup || it.type == LayerType.GROUP) }
                        .map { it.id }
                        .toSet()
                    val filtered = current.layers.filter {
                        it.id !in current.selectedIds && it.groupId !in deleteGroupIds
                    }
                    _state.value = current.copy(
                        layers = filtered,
                        selectedIds = emptySet(),
                        activeTool = resolveToolForSelection(current.activeTool, filtered, emptySet()),
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.DeleteLayer -> {
                saveUndoState()
                val target = current.layers.find { it.id == intent.id }
                val deleteGroupId = if (target != null && (target.isGroup || target.type == LayerType.GROUP)) target.id else null
                val filtered = current.layers.filter {
                    it.id != intent.id && (deleteGroupId == null || it.groupId != deleteGroupId)
                }
                val newSelection = current.selectedIds.toMutableSet().apply { remove(intent.id) }
                _state.value = current.copy(
                    layers = filtered,
                    selectedIds = newSelection,
                    activeTool = resolveToolForSelection(current.activeTool, filtered, newSelection),
                    isSaved = false,
                    canUndo = true,
                    canRedo = false
                )
                triggerAutoSave()
            }
            is EditorIntent.DuplicateSelected -> {
                val toDuplicate = current.layers.filter { it.id in current.selectedIds }
                if (toDuplicate.isNotEmpty()) {
                    saveUndoState()
                    val (clones, newSelection) = cloneLayersWithGroups(toDuplicate, current.layers, offsetX = 30f, offsetY = 30f)
                    val mutableLayers = current.layers.toMutableList()
                    mutableLayers.addAll(clones)

                    _state.value = current.copy(
                        layers = mutableLayers,
                        selectedIds = newSelection,
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.CopySelected -> {
                val selected = current.layers.filter { it.id in current.selectedIds }
                if (selected.isNotEmpty()) {
                    val selectedGroupIds = selected.filter { it.isGroup || it.type == LayerType.GROUP }.map { it.id }.toSet()
                    val withChildren = current.layers.filter {
                        it.id in current.selectedIds || it.groupId in selectedGroupIds
                    }
                    clipboardLayers = withChildren
                    _state.value = current.copy(clipboardCount = selected.size)
                }
            }
            is EditorIntent.CutSelected -> {
                val toCut = current.layers.filter { it.id in current.selectedIds }
                if (toCut.isNotEmpty()) {
                    saveUndoState()
                    val cutGroupIds = toCut.filter { it.isGroup || it.type == LayerType.GROUP }.map { it.id }.toSet()
                    val withChildren = current.layers.filter {
                        it.id in current.selectedIds || it.groupId in cutGroupIds
                    }
                    clipboardLayers = withChildren
                    val remaining = current.layers.filterNot {
                        it.id in current.selectedIds || it.groupId in cutGroupIds
                    }
                    _state.value = current.copy(
                        layers = remaining,
                        selectedIds = emptySet(),
                        activeTool = resolveToolForSelection(current.activeTool, remaining, emptySet()),
                        clipboardCount = toCut.size,
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.PasteSelected -> {
                if (clipboardLayers.isNotEmpty()) {
                    saveUndoState()
                    val roots = clipboardLayers.filter { l ->
                        l.groupId == null || clipboardLayers.none { it.id == l.groupId }
                    }
                    val (clones, newSelection) = cloneLayersWithGroups(roots, clipboardLayers, offsetX = 24f, offsetY = 24f)
                    val mutableLayers = current.layers.toMutableList()
                    mutableLayers.addAll(clones)
                    _state.value = current.copy(
                        layers = mutableLayers,
                        selectedIds = newSelection,
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.GroupSelected -> {
                val toGroup = current.layers.filter { it.id in current.selectedIds && it.groupId == null }
                if (toGroup.size >= 2) {
                    saveUndoState()
                    val minX = toGroup.minOf { it.x }
                    val minY = toGroup.minOf { it.y }
                    val maxX = toGroup.maxOf { it.x + it.width }
                    val maxY = toGroup.maxOf { it.y + it.height }
                    val groupId = UUID.randomUUID().toString()
                    val groupLayer = DesignLayer(
                        id = groupId,
                        name = "Group ${current.layers.count { it.isGroup } + 1}",
                        type = LayerType.GROUP,
                        isGroup = true,
                        booleanOp = null,
                        x = minX,
                        y = minY,
                        width = (maxX - minX).coerceAtLeast(10f),
                        height = (maxY - minY).coerceAtLeast(10f),
                        childIds = toGroup.map { it.id }
                    )
                    val updated = current.layers.map { layer ->
                        if (layer.id in toGroup.map { it.id }.toSet()) {
                            layer.copy(
                                groupId = groupId,
                                x = layer.x - minX,
                                y = layer.y - minY
                            )
                        } else layer
                    }.toMutableList()
                    updated.add(groupLayer)
                    val groupSel = setOf(groupId)
                    _state.value = current.copy(
                        layers = updated,
                        selectedIds = groupSel,
                        activeTool = resolveToolForSelection(current.activeTool, updated, groupSel),
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.UngroupSelected -> {
                val targetGroups = current.layers.filter {
                    it.id in current.selectedIds && (it.isGroup || it.type == LayerType.GROUP)
                }
                if (targetGroups.isNotEmpty()) {
                    saveUndoState()
                    val groupMap = targetGroups.associateBy { it.id }
                    val releasedIds = mutableSetOf<String>()
                    val updated = current.layers
                        .filterNot { it.id in groupMap.keys }
                        .map { layer ->
                            val parent = groupMap[layer.groupId]
                            if (parent != null) {
                                releasedIds.add(layer.id)
                                layer.copy(
                                    groupId = null,
                                    x = layer.x + parent.x,
                                    y = layer.y + parent.y
                                )
                            } else layer
                        }
                    _state.value = current.copy(
                        layers = updated,
                        selectedIds = releasedIds,
                        activeTool = resolveToolForSelection(current.activeTool, updated, releasedIds),
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.RenameLayer -> {
                val trimmed = intent.name.trim()
                if (trimmed.isNotEmpty()) {
                    val idx = current.layers.indexOfFirst { it.id == intent.id }
                    if (idx != -1 && current.layers[idx].name != trimmed) {
                        saveUndoState()
                        val mutableLayers = current.layers.toMutableList()
                        mutableLayers[idx] = mutableLayers[idx].copy(name = trimmed)
                        _state.value = current.copy(
                            layers = mutableLayers,
                            isSaved = false,
                            canUndo = true,
                            canRedo = false
                        )
                        triggerAutoSave()
                    }
                }
            }
            is EditorIntent.MoveLayerStep -> {
                val topLevelIndices = current.layers.indices.filter { current.layers[it].groupId == null }
                val targetIdx = current.layers.indexOfFirst { it.id == intent.id }
                val posInTop = topLevelIndices.indexOf(targetIdx)
                if (posInTop != -1) {
                    val swapPos = if (intent.moveUp) posInTop + 1 else posInTop - 1
                    if (swapPos in topLevelIndices.indices) {
                        saveUndoState()
                        val mutableLayers = current.layers.toMutableList()
                        val otherIdx = topLevelIndices[swapPos]
                        val tmp = mutableLayers[targetIdx]
                        mutableLayers[targetIdx] = mutableLayers[otherIdx]
                        mutableLayers[otherIdx] = tmp
                        _state.value = current.copy(
                            layers = mutableLayers,
                            isSaved = false,
                            canUndo = true,
                            canRedo = false
                        )
                        triggerAutoSave()
                    }
                }
            }
            is EditorIntent.UpdateArtboard -> {
                val nextW = intent.width?.coerceIn(64f, 8192f) ?: current.artboardWidth
                val nextH = intent.height?.coerceIn(64f, 8192f) ?: current.artboardHeight
                val nextColor = intent.color ?: current.artboardColor
                if (current.projectId.isNotEmpty()) {
                    prefs.edit().putInt("artboard_color_${current.projectId}", nextColor).apply()
                }
                _state.value = current.copy(
                    artboardWidth = nextW,
                    artboardHeight = nextH,
                    artboardColor = nextColor,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.InsertLayers -> {
                if (intent.layers.isNotEmpty()) {
                    saveUndoState()
                    val srcW = intent.sourceWidth.coerceAtLeast(1f)
                    val srcH = intent.sourceHeight.coerceAtLeast(1f)
                    val scale = minOf(
                        (current.artboardWidth * 0.85f) / srcW,
                        (current.artboardHeight * 0.85f) / srcH,
                        1f
                    )
                    val offsetX = (current.artboardWidth - srcW * scale) / 2f
                    val offsetY = (current.artboardHeight - srcH * scale) / 2f

                    val inserted = intent.layers.map { layer ->
                        val scaledNodes = layer.pathNodes.map { n ->
                            n.copy(
                                x = n.x * scale,
                                y = n.y * scale,
                                cp1x = n.cp1x * scale,
                                cp1y = n.cp1y * scale,
                                cp2x = n.cp2x * scale,
                                cp2y = n.cp2y * scale
                            )
                        }
                        val scaledZones = layer.intertwineZones.map { z ->
                            z.copy(
                                centerX = z.centerX * scale + offsetX,
                                centerY = z.centerY * scale + offsetY,
                                radius = (z.radius * scale).coerceIn(10f, 360f),
                                lassoPoints = z.lassoPoints.map { (lx, ly) ->
                                    (lx * scale + offsetX) to (ly * scale + offsetY)
                                }
                            )
                        }
                        layer.copy(
                            id = UUID.randomUUID().toString(),
                            x = layer.x * scale + offsetX,
                            y = layer.y * scale + offsetY,
                            width = (layer.width * scale).coerceAtLeast(16f),
                            height = (layer.height * scale).coerceAtLeast(16f),
                            textSize = (layer.textSize * scale).coerceAtLeast(1f),
                            strokeWidth = if (layer.strokeWidth > 0f) (layer.strokeWidth * scale).coerceAtLeast(0.5f) else 0f,
                            outerStrokeWidth = if (layer.outerStrokeWidth > 0f) (layer.outerStrokeWidth * scale).coerceAtLeast(0.5f) else 0f,
                            cornerRadius = layer.cornerRadius * scale,
                            quadTopLeftX = layer.quadTopLeftX * scale,
                            quadTopLeftY = layer.quadTopLeftY * scale,
                            quadTopRightX = layer.quadTopRightX * scale,
                            quadTopRightY = layer.quadTopRightY * scale,
                            quadBottomRightX = layer.quadBottomRightX * scale,
                            quadBottomRightY = layer.quadBottomRightY * scale,
                            quadBottomLeftX = layer.quadBottomLeftX * scale,
                            quadBottomLeftY = layer.quadBottomLeftY * scale,
                            pathNodes = scaledNodes
                        ).updateProStyle {
                            copy(
                                outerStrokeGap = if (outerStrokeGap > 0f) (outerStrokeGap * scale).coerceIn(0f, 32f) else outerStrokeGap,
                                innerGlowRadius = if (innerGlowEnabled) (innerGlowRadius * scale).coerceIn(1f, 64f) else innerGlowRadius,
                                satinDistance = if (satinEnabled) (satinDistance * scale).coerceIn(1f, 64f) else satinDistance,
                                satinBlur = if (satinEnabled) (satinBlur * scale).coerceIn(1f, 64f) else satinBlur,
                                vectorBrushSpacing = if (vectorBrushMode != com.example.data.model.VectorBrushMode.NONE) {
                                    (vectorBrushSpacing * scale).coerceIn(6f, 120f)
                                } else vectorBrushSpacing,
                                vectorBrushScatterJitter = if (vectorBrushScatterJitter > 0f) {
                                    (vectorBrushScatterJitter * scale).coerceIn(0f, 60f)
                                } else vectorBrushScatterJitter,
                                revolveAxisOffsetPx = if (revolveAxisOffsetPx != 0f) {
                                    (revolveAxisOffsetPx * scale).coerceIn(-160f, 160f)
                                } else revolveAxisOffsetPx,
                                intertwineZones = scaledZones
                            )
                        }
                    }
                    val mutableLayers = current.layers.toMutableList()
                    mutableLayers.addAll(inserted)
                    val insertedSel = setOf(inserted.last().id)
                    _state.value = current.copy(
                        layers = mutableLayers,
                        selectedIds = insertedSel,
                        activeTool = resolveToolForSelection(current.activeTool, mutableLayers, insertedSel),
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.RequestFitArtboard -> {
                _state.value = current.copy(viewportFitTrigger = current.viewportFitTrigger + 1)
            }
            is EditorIntent.MergeSelected -> {
                val toMerge = current.layers.filter { it.id in current.selectedIds }
                if (toMerge.size >= 2) {
                    saveUndoState()
                    
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE
                    var maxY = -Float.MAX_VALUE
                    for (l in toMerge) {
                        minX = minOf(minX, l.x)
                        minY = minOf(minY, l.y)
                        maxX = maxOf(maxX, l.x + l.width)
                        maxY = maxOf(maxY, l.y + l.height)
                    }
                    val unionW = maxX - minX
                    val unionH = maxY - minY
                    
                    val masterNodes = mutableListOf<PathShapeNode>()
                    for (l in toMerge) {
                        val offsetNodes = getNodesForLayer(l).map { node ->
                            val deltaX = l.x - minX
                            val deltaY = l.y - minY
                            node.copy(
                                x = node.x + deltaX,
                                y = node.y + deltaY,
                                cp1x = node.cp1x + deltaX,
                                cp1y = node.cp1y + deltaY,
                                cp2x = node.cp2x + deltaX,
                                cp2y = node.cp2y + deltaY
                            )
                        }
                        if (offsetNodes.isNotEmpty()) {
                            masterNodes.add(offsetNodes[0].copy(isMoveTo = true))
                            for (j in 1 until offsetNodes.size) {
                                masterNodes.add(offsetNodes[j])
                            }
                        }
                    }
                    
                    val firstLayer = toMerge.first()
                    val mergedLayer = DesignLayer(
                        id = UUID.randomUUID().toString(),
                        name = "Merged Path",
                        type = LayerType.PATH,
                        x = minX,
                        y = minY,
                        width = unionW,
                        height = unionH,
                        pathNodes = masterNodes,
                        fillColor = firstLayer.fillColor,
                        fillType = firstLayer.fillType,
                        fillColorEnd = firstLayer.fillColorEnd,
                        strokeColor = firstLayer.strokeColor,
                        strokeWidth = firstLayer.strokeWidth,
                        fillEnabled = firstLayer.fillEnabled,
                        opacity = firstLayer.opacity
                    )
                    
                    val filteredLayers = current.layers.filter { it.id !in current.selectedIds }.toMutableList()
                    filteredLayers.add(mergedLayer)
                    
                    _state.value = current.copy(
                        layers = filteredLayers,
                        selectedIds = setOf(mergedLayer.id),
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.BooleanOpSelected -> {
                val toCombine = current.layers.filter { it.id in current.selectedIds }
                if (toCombine.size >= 2) {
                    saveUndoState()
                    
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE
                    var maxY = -Float.MAX_VALUE
                    for (l in toCombine) {
                        minX = minOf(minX, l.x)
                        minY = minOf(minY, l.y)
                        maxX = maxOf(maxX, l.x + l.width)
                        maxY = maxOf(maxY, l.y + l.height)
                    }
                    val unionW = maxX - minX
                    val unionH = maxY - minY

                    val firstLayer = toCombine.first()
                    val groupId = UUID.randomUUID().toString()
                    
                    val booleanGroup = DesignLayer(
                        id = groupId,
                        name = "Boolean ${intent.op.lowercase().replaceFirstChar { it.uppercase() }}",
                        type = LayerType.GROUP,
                        isGroup = true,
                        booleanOp = intent.op,
                        x = minX,
                        y = minY,
                        width = unionW,
                        height = unionH,
                        fillColor = firstLayer.fillColor,
                        fillType = firstLayer.fillType,
                        fillColorEnd = firstLayer.fillColorEnd,
                        strokeColor = firstLayer.strokeColor,
                        strokeWidth = firstLayer.strokeWidth,
                        fillEnabled = firstLayer.fillEnabled,
                        opacity = firstLayer.opacity,
                        childIds = toCombine.map { it.id }
                    )

                    val updatedLayers = current.layers.map { layer ->
                        if (layer.id in current.selectedIds) {
                            layer.copy(
                                groupId = groupId,
                                x = layer.x - minX,
                                y = layer.y - minY
                            )
                        } else {
                            layer
                        }
                    }.toMutableList()

                    updatedLayers.add(booleanGroup)

                    _state.value = current.copy(
                        layers = updatedLayers,
                        selectedIds = setOf(groupId),
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.SelectLayer -> {
                val newSelection = if (intent.toggle) {
                    val subset = current.selectedIds.toMutableSet()
                    if (subset.contains(intent.id)) {
                        subset.remove(intent.id)
                    } else {
                        subset.add(intent.id)
                    }
                    subset
                } else {
                    setOf(intent.id)
                }
                _state.value = current.copy(
                    selectedIds = newSelection,
                    activeTool = resolveToolForSelection(current.activeTool, current.layers, newSelection),
                    perspectiveEditMode = if (newSelection.size == 1 && newSelection == current.selectedIds) current.perspectiveEditMode else false,
                    bezierMaskEditMode = if (newSelection.size == 1 && newSelection == current.selectedIds) current.bezierMaskEditMode else false,
                    gradientHandleEditMode = if (newSelection.size == 1 && newSelection == current.selectedIds) current.gradientHandleEditMode else false,
                    cropEditMode = if (newSelection.size == 1 && newSelection == current.selectedIds) current.cropEditMode else false,
                    puppetWarpEditMode = if (newSelection.size == 1 && newSelection == current.selectedIds) current.puppetWarpEditMode else false,
                    freeformGradientEditMode = if (newSelection.size == 1 && newSelection == current.selectedIds) current.freeformGradientEditMode else false,
                    selectedPathNodeIndex = if (newSelection.size == 1 && newSelection == current.selectedIds) current.selectedPathNodeIndex else null
                )
            }
            is EditorIntent.ClearSelection -> {
                _state.value = current.copy(
                    selectedIds = emptySet(),
                    activeTool = resolveToolForSelection(current.activeTool, current.layers, emptySet()),
                    perspectiveEditMode = false,
                    bezierMaskEditMode = false,
                    gradientHandleEditMode = false,
                    cropEditMode = false,
                    puppetWarpEditMode = false,
                    freeformGradientEditMode = false,
                    selectedPathNodeIndex = null,
                    activeQuickTray = if (current.activeQuickTray == "CANVAS_BG") "CANVAS_BG" else null
                )
            }
            is EditorIntent.SetTool -> {
                _state.value = current.copy(
                    activeTool = intent.tool,
                    activeQuickTray = null,
                    gizmo3DActive = false,
                    intertwineInputMode = com.example.data.model.IntertwineInputMode.OFF,
                    bgCutoutBrushMode = com.example.data.model.CutoutBrushMode.NONE,
                    gradientHandleEditMode = false,
                    cropEditMode = false,
                    perspectiveEditMode = false,
                    bezierMaskEditMode = false,
                    puppetWarpEditMode = false,
                    freeformGradientEditMode = false,
                    marqueeSelectMode = if (intent.tool == ToolType.SELECT) current.marqueeSelectMode else false,
                    selectedPathNodeIndex = if (intent.tool == ToolType.PEN || intent.tool == ToolType.SELECT) current.selectedPathNodeIndex else null
                )
            }
            is EditorIntent.SetZoom -> {
                val z = intent.zoom.coerceIn(0.05f, 64f)
                _state.value = current.copy(zoom = z)
            }
            is EditorIntent.SetPan -> {
                _state.value = current.copy(panX = intent.x, panY = intent.y)
            }
            is EditorIntent.UpdateProjectName -> {
                _state.value = current.copy(projectName = intent.name, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ToggleGrid -> {
                val next = !current.gridEnabled
                prefs.edit().putBoolean("grid_enabled", next).apply()
                _state.value = current.copy(gridEnabled = next)
            }
            is EditorIntent.SetGridSize -> {
                val clamped = intent.size.coerceIn(10f, 120f)
                prefs.edit().putFloat("grid_size", clamped).apply()
                _state.value = current.copy(gridSize = clamped)
            }
            is EditorIntent.SetGridStyle -> {
                prefs.edit().putString("grid_style", intent.style).apply()
                _state.value = current.copy(gridStyle = intent.style)
            }
            is EditorIntent.ToggleSnap -> {
                val next = !current.snapEnabled
                prefs.edit().putBoolean("snap_enabled", next).apply()
                _state.value = current.copy(snapEnabled = next)
            }
            is EditorIntent.SetEraserWidth -> {
                _state.value = current.copy(eraserWidth = intent.width)
            }
            is EditorIntent.Undo -> {
                val previous = undoRedoManager.undo(current.layers)
                if (previous != null) {
                    val (timeline, activeIdx) = undoRedoManager.buildTimeline(previous)
                    _state.value = current.copy(
                        layers = previous,
                        canUndo = undoRedoManager.canUndo(),
                        canRedo = true,
                        historyEntries = timeline,
                        historyIndex = activeIdx,
                        isSaved = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.Redo -> {
                val next = undoRedoManager.redo(current.layers)
                if (next != null) {
                    val (timeline, activeIdx) = undoRedoManager.buildTimeline(next)
                    _state.value = current.copy(
                        layers = next,
                        canUndo = true,
                        canRedo = undoRedoManager.canRedo(),
                        historyEntries = timeline,
                        historyIndex = activeIdx,
                        isSaved = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.JumpToHistoryStep -> {
                val restored = undoRedoManager.jumpToIndex(intent.index, current.layers)
                if (restored != null) {
                    val (timeline, activeIdx) = undoRedoManager.buildTimeline(restored)
                    val validIds = restored.map { it.id }.toSet()
                    _state.value = current.copy(
                        layers = restored,
                        selectedIds = current.selectedIds.filter { it in validIds }.toSet(),
                        canUndo = undoRedoManager.canUndo(),
                        canRedo = undoRedoManager.canRedo(),
                        historyEntries = timeline,
                        historyIndex = activeIdx,
                        isSaved = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.ShowColorPicker -> {
                _state.value = current.copy(
                    showColorPicker = intent.show,
                    pickingFillColor = intent.fill,
                    pickingColorTarget = intent.target
                )
            }
            is EditorIntent.UpdateColor -> {
                val target = current.pickingColorTarget
                val argb = intent.argb
                viewModelScope.launch {
                    repository.addRecentColor(argb)
                }

                if (target == "ARTBOARD_BG" || target == "ARTBOARD_BG_END") {
                    val nextColor = if (target == "ARTBOARD_BG") argb else current.artboardColor
                    val nextColorEnd = if (target == "ARTBOARD_BG_END") argb else current.artboardColorEnd
                    val nextBgType = when {
                        target == "ARTBOARD_BG_END" -> ArtboardBackgroundType.GRADIENT
                        current.artboardBgType == ArtboardBackgroundType.TRANSPARENT || current.artboardBgType == ArtboardBackgroundType.IMAGE -> ArtboardBackgroundType.SOLID
                        else -> current.artboardBgType
                    }
                    if (current.projectId.isNotEmpty()) {
                        prefs.edit()
                            .putInt("artboard_color_${current.projectId}", nextColor)
                            .putInt("artboard_color_end_${current.projectId}", nextColorEnd)
                            .putString("artboard_bg_type_${current.projectId}", nextBgType.name)
                            .apply()
                    }
                    _state.value = current.copy(
                        artboardColor = nextColor,
                        artboardColorEnd = nextColorEnd,
                        artboardBgType = nextBgType,
                        isSaved = false,
                        showColorPicker = current.activeTool == ToolType.EYEDROPPER,
                        activeTool = if (current.activeTool == ToolType.EYEDROPPER) ToolType.SELECT else current.activeTool
                    )
                    triggerAutoSave()
                    return
                }

                if (target == "DRAW_COLOR" || target == "DRAW_GLOW_COLOR") {
                    val nextDraw = if (target == "DRAW_COLOR") {
                        current.proDrawSettings.copy(brushColor = argb)
                    } else {
                        current.proDrawSettings.copy(neonGlowColor = argb, neonGlowEnabled = true)
                    }
                    _state.value = current.copy(
                        proDrawSettings = nextDraw,
                        showColorPicker = current.activeTool == ToolType.EYEDROPPER,
                        activeTool = if (current.activeTool == ToolType.EYEDROPPER) ToolType.PENCIL else current.activeTool
                    )
                    return
                }

                saveUndoState("Update Color")
                val updatedLayers = current.layers.map {
                    if (it.id in current.selectedIds) {
                        when (target) {
                            "FILL" -> if (it.fillType == FillType.TEXTURE) {
                                it.copy(fillEnabled = true, fillColor = argb)
                            } else {
                                it.copy(fillEnabled = true, fillType = FillType.SOLID, fillColor = argb)
                            }
                            "FILL_SOLID" -> it.copy(fillEnabled = true, fillType = FillType.SOLID, fillColor = argb)
                            "STROKE" -> it.copy(strokeColor = argb, strokeWidth = if (it.strokeWidth == 0f) 4f else it.strokeWidth)
                            "OUTER_STROKE" -> it.copy(outerStrokeColor = argb, outerStrokeEnabled = true)
                            "FILL_END" -> it.copy(fillColorEnd = argb)
                            "GRADIENT_STOP" -> {
                                val stops = effectiveGradientStops(it).toMutableList()
                                val idx = current.activeGradientStopIndex.coerceIn(0, stops.lastIndex)
                                stops[idx] = stops[idx].copy(color = argb)
                                it.copy(
                                    gradientStops = stops,
                                    fillColor = stops.first().color,
                                    fillColorEnd = stops.last().color
                                )
                            }
                            "COLOR_3D" -> it.copy(color3D = argb, extrusionAutoColor = false)
                            "COLOR_3D_END" -> it.copy(extrusionColorEnd = argb, extrusionUseGradient = true, extrusionAutoColor = false)
                            "TEXT_BG" -> it.copy(textBgColor = argb, textBgEnabled = true)
                            "SHADOW" -> it.copy(shadowColor = argb, shadowEnabled = true)
                            "INNER_SHADOW" -> it.copy(innerShadowColor = argb, innerShadowEnabled = true)
                            "COLOR_OVERLAY" -> it.copy(colorOverlayColor = argb, colorOverlayEnabled = true)
                            "DUOTONE_SHADOW" -> it.copy(duotoneShadowColor = argb, creativeFilterType = CreativeFilterType.DUOTONE)
                            "MESH_NODE" -> {
                                val mesh = it.meshGradient ?: MeshGradientData()
                                val idx = current.selectedMeshNodeIndex.coerceIn(0, mesh.points.lastIndex)
                                val pts = mesh.points.toMutableList()
                                pts[idx] = pts[idx].copy(color = argb)
                                it.copy(fillType = FillType.MESH_GRADIENT, meshGradient = mesh.copy(points = pts))
                            }
                            "PATTERN_FG" -> {
                                val pat = it.patternFill ?: PatternFillData(foregroundColor = it.fillColor)
                                it.copy(fillType = FillType.PATTERN, patternFill = pat.copy(foregroundColor = argb))
                            }
                            "PATTERN_BG" -> {
                                val pat = it.patternFill ?: PatternFillData(foregroundColor = it.fillColor)
                                it.copy(fillType = FillType.PATTERN, patternFill = pat.copy(backgroundColor = argb))
                            }
                            "DUOTONE_HIGHLIGHT" -> it.copy(duotoneHighlightColor = argb, creativeFilterType = if (it.creativeFilterType == CreativeFilterType.HALFTONE) CreativeFilterType.HALFTONE else CreativeFilterType.DUOTONE)
                            "GRADIENT_OVERLAY_START" -> it.copy(gradientOverlayStartColor = argb, gradientOverlayEnabled = true)
                            "GRADIENT_OVERLAY_END" -> it.copy(gradientOverlayEndColor = argb, gradientOverlayEnabled = true)
                            "PATTERN_OVERLAY_COLOR" -> it.copy(patternOverlayColor = argb, patternOverlayEnabled = true)
                            "CHROMA_1" -> it.copy(chromaColor1 = argb)
                            "CHROMA_2" -> it.copy(chromaColor2 = argb)
                            "CHROMA_3" -> it.copy(chromaColor3 = argb)
                            "CHROMA_KEY" -> it.copy(eraseColor = argb, eraseColorEnabled = true)
                            "FREEFORM_PIN" -> {
                                val pins = (if (it.freeformPins.isEmpty()) FreeformGradientPin.defaultQuadPins() else it.freeformPins).toMutableList()
                                val idx = current.selectedFreeformPinIndex.coerceIn(0, pins.lastIndex)
                                pins[idx] = pins[idx].copy(colorArgb = argb)
                                it.updateProStyle { copy(freeformGradientEnabled = true, freeformPins = pins) }
                            }
                            "INNER_GLOW" -> {
                                it.updateProStyle { copy(innerGlowColor = argb, innerGlowEnabled = true) }
                            }
                            "SATIN" -> {
                                it.updateProStyle { copy(satinColor = argb, satinEnabled = true) }
                            }
                            else -> it.copy(fillColor = argb)
                        }
                    } else {
                        it
                    }
                }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updatedLayers)
                _state.value = current.copy(
                    layers = updatedLayers,
                    isSaved = false,
                    canUndo = true,
                    canRedo = false,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    showColorPicker = current.activeTool == ToolType.EYEDROPPER,
                    activeTool = if (current.activeTool == ToolType.EYEDROPPER) ToolType.SELECT else current.activeTool
                )
                triggerAutoSave()
            }
            is EditorIntent.SetZoomStep -> {
                val clamped = intent.step.coerceIn(0.05f, 0.50f)
                prefs.edit().putFloat("zoom_step", clamped).apply()
                _state.value = current.copy(zoomStep = clamped)
            }
            is EditorIntent.ArrangeLayer -> {
                saveUndoState()
                val mutableList = current.layers.toMutableList()
                val selectedList = current.layers.filter { it.id in current.selectedIds }
                if (selectedList.isNotEmpty()) {
                    mutableList.removeAll(selectedList)
                    when (intent.position) {
                        LayerArrange.FRONT -> mutableList.addAll(selectedList)
                        LayerArrange.BACK -> mutableList.addAll(0, selectedList)
                    }
                    _state.value = current.copy(
                        layers = mutableList,
                        isSaved = false,
                        canUndo = true,
                        canRedo = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.ShowExport -> {
                _state.value = current.copy(showExportDialog = intent.show)
            }
            is EditorIntent.SetContrastLevel -> {
                prefs.edit().putString("contrast_level", intent.level).apply()
                _state.value = current.copy(contrastLevel = intent.level)
            }
            is EditorIntent.SetMaximizeTextContrast -> {
                prefs.edit().putBoolean("max_text_contrast", intent.enabled).apply()
                _state.value = current.copy(maximizeTextContrast = intent.enabled)
            }
            is EditorIntent.SetUseHardwarePipeline -> {
                prefs.edit().putBoolean("use_hw_pipeline", intent.enabled).apply()
                _state.value = current.copy(useHardwarePipeline = intent.enabled)
            }
            is EditorIntent.SetForceCpuFallback -> {
                prefs.edit().putBoolean("force_cpu_fallback", intent.enabled).apply()
                _state.value = current.copy(forceCpuFallback = intent.enabled)
            }
            is EditorIntent.SetThemeMode -> {
                prefs.edit().putString("theme_mode", intent.mode).apply()
                _state.value = current.copy(themeMode = intent.mode)
            }
            is EditorIntent.SetDynamicColor -> {
                prefs.edit().putBoolean("dynamic_color", intent.enabled).apply()
                _state.value = current.copy(dynamicColorEnabled = intent.enabled)
            }
            is EditorIntent.SetUiScale -> {
                val clamped = intent.scale.coerceIn(0.80f, 1.30f)
                prefs.edit().putFloat("ui_scale", clamped).apply()
                _state.value = current.copy(uiScale = clamped)
            }
            else -> processTransformAndVectorIntent(intent, current)
        }
    }

    private fun processTransformAndVectorIntent(intent: EditorIntent, current: EditorState) {
        when (intent) {
            is EditorIntent.AlignSelected -> {
                val selected = current.layers.filter { it.id in current.selectedIds && it.groupId == null }
                if (selected.isEmpty()) return
                saveUndoState()
                val refLeft = if (selected.size == 1) 0f else selected.minOf { it.x }
                val refTop = if (selected.size == 1) 0f else selected.minOf { it.y }
                val refRight = if (selected.size == 1) current.artboardWidth else selected.maxOf { it.x + it.width }
                val refBottom = if (selected.size == 1) current.artboardHeight else selected.maxOf { it.y + it.height }
                val refCenterX = (refLeft + refRight) / 2f
                val refCenterY = (refTop + refBottom) / 2f

                val groupDeltas = mutableMapOf<String, Pair<Float, Float>>()
                val alignedPass = current.layers.map { layer ->
                    if (layer.id !in current.selectedIds || layer.groupId != null) {
                        layer
                    } else {
                        val moved = when (intent.alignment) {
                            LayerAlignment.LEFT -> layer.copy(x = refLeft)
                            LayerAlignment.CENTER_H -> layer.copy(x = refCenterX - layer.width / 2f)
                            LayerAlignment.RIGHT -> layer.copy(x = refRight - layer.width)
                            LayerAlignment.TOP -> layer.copy(y = refTop)
                            LayerAlignment.MIDDLE_V -> layer.copy(y = refCenterY - layer.height / 2f)
                            LayerAlignment.BOTTOM -> layer.copy(y = refBottom - layer.height)
                        }
                        val dx = moved.x - layer.x
                        val dy = moved.y - layer.y
                        if ((layer.isGroup || layer.type == LayerType.GROUP) && (dx != 0f || dy != 0f)) {
                            groupDeltas[layer.id] = dx to dy
                        }
                        translateIntertwineZones(moved, dx, dy)
                    }
                }
                val updated = if (groupDeltas.isEmpty()) alignedPass else alignedPass.map { layer ->
                    val d = layer.groupId?.let { groupDeltas[it] }
                    if (d != null) translateIntertwineZones(layer, d.first, d.second) else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.DistributeSelected -> {
                val selected = current.layers.filter { it.id in current.selectedIds && it.groupId == null }
                if (selected.size < 3) return
                saveUndoState()
                val posMap = mutableMapOf<String, Pair<Float, Float>>()
                if (intent.horizontal) {
                    val sorted = selected.sortedBy { it.x + it.width / 2f }
                    val minLeft = sorted.first().x
                    val maxRight = sorted.last().x + sorted.last().width
                    val totalLayerW = sorted.sumOf { it.width.toDouble() }.toFloat()
                    val gap = ((maxRight - minLeft) - totalLayerW) / (sorted.size - 1)
                    var cursor = minLeft
                    sorted.forEach { layer ->
                        posMap[layer.id] = cursor to layer.y
                        cursor += layer.width + gap
                    }
                } else {
                    val sorted = selected.sortedBy { it.y + it.height / 2f }
                    val minTop = sorted.first().y
                    val maxBottom = sorted.last().y + sorted.last().height
                    val totalLayerH = sorted.sumOf { it.height.toDouble() }.toFloat()
                    val gap = ((maxBottom - minTop) - totalLayerH) / (sorted.size - 1)
                    var cursor = minTop
                    sorted.forEach { layer ->
                        posMap[layer.id] = layer.x to cursor
                        cursor += layer.height + gap
                    }
                }
                val groupDeltas = mutableMapOf<String, Pair<Float, Float>>()
                val distributedPass = current.layers.map { layer ->
                    val newPos = posMap[layer.id]
                    if (newPos != null) {
                        val dx = newPos.first - layer.x
                        val dy = newPos.second - layer.y
                        if ((layer.isGroup || layer.type == LayerType.GROUP) && (dx != 0f || dy != 0f)) {
                            groupDeltas[layer.id] = dx to dy
                        }
                        translateIntertwineZones(layer.copy(x = newPos.first, y = newPos.second), dx, dy)
                    } else layer
                }
                val updated = if (groupDeltas.isEmpty()) distributedPass else distributedPass.map { layer ->
                    val d = layer.groupId?.let { groupDeltas[it] }
                    if (d != null) translateIntertwineZones(layer, d.first, d.second) else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.FlipSelected -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState()
                val updated = current.layers.map { layer ->
                    if (layer.id in current.selectedIds) {
                        if (intent.horizontal) layer.copy(scaleX = -layer.scaleX)
                        else layer.copy(scaleY = -layer.scaleY)
                    } else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ToggleClippingMask -> {
                saveUndoState("Toggle Clipping Mask")
                val updated = current.layers.map { layer ->
                    if (layer.id == intent.id) layer.copy(isClippingMask = !layer.isClippingMask) else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ToggleClipToBelow -> {
                saveUndoState("Toggle Clip to Layer Below")
                val updated = current.layers.map { layer ->
                    if (layer.id == intent.id) layer.copy(clipToBelow = !layer.clipToBelow) else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.SetClippingMatteMode -> {
                saveUndoState("Set Clipping Matte Mode")
                val updated = current.layers.map { layer ->
                    if (layer.id == intent.id) layer.copy(clippingMatteMode = intent.mode) else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.MakeClippingMaskGroup -> {
                val selectedTop = current.layers.filter { it.id in current.selectedIds && it.groupId == null }
                if (selectedTop.size < 2) return
                saveUndoState("Make Clipping Mask")
                // Illustrator convention: topmost selected object becomes the clipping mask base,
                // and the other selected layers are placed directly above it with clipToBelow = true
                val maskBase = selectedTop.last().copy(isClippingMask = true).copy(clipToBelow = false)
                val clippedChildren = selectedTop.dropLast(1).map {
                    it.copy(isClippingMask = false).copy(clipToBelow = true)
                }
                val selectedSet = selectedTop.map { it.id }.toSet()
                val firstInsertIdx = current.layers.indexOfFirst { it.id in selectedSet }.coerceAtLeast(0)
                val remaining = current.layers.filterNot { it.id in selectedSet }.toMutableList()
                val safeIdx = firstInsertIdx.coerceIn(0, remaining.size)
                remaining.addAll(safeIdx, listOf(maskBase) + clippedChildren)
                _state.value = current.copy(
                    layers = remaining,
                    selectedIds = setOf(clippedChildren.last().id),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SetBgCutoutBrushMode -> {
                _state.value = current.copy(bgCutoutBrushMode = intent.mode)
            }
            is EditorIntent.SetBgCutoutBrushSize -> {
                _state.value = current.copy(bgCutoutBrushSize = intent.sizePx.coerceIn(6f, 96f))
            }
            is EditorIntent.AddBgCutoutSeedStroke -> {
                if (intent.pointsNorm.isEmpty()) return
                _state.value = if (intent.isKeep) {
                    current.copy(bgCutoutKeepStrokes = current.bgCutoutKeepStrokes + listOf(intent.pointsNorm))
                } else {
                    current.copy(bgCutoutRemoveStrokes = current.bgCutoutRemoveStrokes + listOf(intent.pointsNorm))
                }
            }
            is EditorIntent.ClearBgCutoutSeedStrokes -> {
                _state.value = current.copy(
                    bgCutoutKeepStrokes = emptyList(),
                    bgCutoutRemoveStrokes = emptyList()
                )
            }
            is EditorIntent.ToggleWireframeMode -> {
                _state.value = current.copy(wireframeMode = !current.wireframeMode)
            }
            is EditorIntent.ToggleRulers -> {
                val next = !current.showRulers
                prefs.edit().putBoolean("show_rulers", next).apply()
                _state.value = current.copy(showRulers = next)
            }
            is EditorIntent.AddGuide -> {
                val clamped = if (intent.isHorizontal) {
                    intent.position.coerceIn(0f, current.artboardHeight)
                } else {
                    intent.position.coerceIn(0f, current.artboardWidth)
                }
                val newH = if (intent.isHorizontal) current.horizontalGuides + clamped else current.horizontalGuides
                val newV = if (!intent.isHorizontal) current.verticalGuides + clamped else current.verticalGuides
                persistGuides(current.projectId, newH, newV)
                _state.value = current.copy(
                    showRulers = true,
                    horizontalGuides = newH,
                    verticalGuides = newV
                )
            }
            is EditorIntent.UpdateGuide -> {
                if (intent.isHorizontal) {
                    if (intent.index in current.horizontalGuides.indices) {
                        val list = current.horizontalGuides.toMutableList()
                        list[intent.index] = intent.position.coerceIn(0f, current.artboardHeight)
                        persistGuides(current.projectId, list, current.verticalGuides)
                        _state.value = current.copy(horizontalGuides = list)
                    }
                } else {
                    if (intent.index in current.verticalGuides.indices) {
                        val list = current.verticalGuides.toMutableList()
                        list[intent.index] = intent.position.coerceIn(0f, current.artboardWidth)
                        persistGuides(current.projectId, current.horizontalGuides, list)
                        _state.value = current.copy(verticalGuides = list)
                    }
                }
            }
            is EditorIntent.RemoveGuide -> {
                if (intent.isHorizontal) {
                    if (intent.index in current.horizontalGuides.indices) {
                        val list = current.horizontalGuides.toMutableList().apply { removeAt(intent.index) }
                        persistGuides(current.projectId, list, current.verticalGuides)
                        _state.value = current.copy(horizontalGuides = list)
                    }
                } else {
                    if (intent.index in current.verticalGuides.indices) {
                        val list = current.verticalGuides.toMutableList().apply { removeAt(intent.index) }
                        persistGuides(current.projectId, current.horizontalGuides, list)
                        _state.value = current.copy(verticalGuides = list)
                    }
                }
            }
            is EditorIntent.ClearGuides -> {
                persistGuides(current.projectId, emptyList(), emptyList())
                _state.value = current.copy(horizontalGuides = emptyList(), verticalGuides = emptyList())
            }
            is EditorIntent.SampleEyedropperColor -> {
                val sampled = intent.argb
                val updatedRecent = (listOf(sampled) + current.recentColors.filter { it != sampled }).take(12)
                viewModelScope.launch {
                    repository.addRecentColor(sampled)
                }
                val target = current.pickingColorTarget
                if (target == "ARTBOARD_BG" || target == "ARTBOARD_BG_END") {
                    val nextColor = if (target == "ARTBOARD_BG") sampled else current.artboardColor
                    val nextColorEnd = if (target == "ARTBOARD_BG_END") sampled else current.artboardColorEnd
                    if (current.projectId.isNotEmpty()) {
                        prefs.edit()
                            .putInt("artboard_color_${current.projectId}", nextColor)
                            .putInt("artboard_color_end_${current.projectId}", nextColorEnd)
                            .apply()
                    }
                    _state.value = current.copy(
                        artboardColor = nextColor,
                        artboardColorEnd = nextColorEnd,
                        recentColors = updatedRecent,
                        activeTool = ToolType.SELECT,
                        isSaved = false
                    )
                    triggerAutoSave()
                } else if (current.selectedIds.isNotEmpty()) {
                    saveUndoState("Sample Eyedropper")
                    val updated = current.layers.map {
                        if (it.id in current.selectedIds) {
                            when (target) {
                                "STROKE" -> it.copy(strokeColor = sampled)
                                "OUTER_STROKE" -> it.copy(outerStrokeColor = sampled, outerStrokeEnabled = true)
                                "FILL_END" -> it.copy(fillColorEnd = sampled)
                                "GRADIENT_STOP" -> {
                                    val stops = effectiveGradientStops(it).toMutableList()
                                    val idx = current.activeGradientStopIndex.coerceIn(0, stops.lastIndex)
                                    stops[idx] = stops[idx].copy(color = sampled)
                                    it.copy(
                                        gradientStops = stops,
                                        fillColor = stops.first().color,
                                        fillColorEnd = stops.last().color
                                    )
                                }
                                "COLOR_3D" -> it.copy(color3D = sampled, extrusionAutoColor = false)
                                "COLOR_3D_END" -> it.copy(extrusionColorEnd = sampled, extrusionUseGradient = true, extrusionAutoColor = false)
                                "TEXT_BG" -> it.copy(textBgColor = sampled, textBgEnabled = true)
                                "SHADOW" -> it.copy(shadowColor = sampled, shadowEnabled = true)
                                "INNER_SHADOW" -> it.copy(innerShadowColor = sampled, innerShadowEnabled = true)
                                "COLOR_OVERLAY" -> it.copy(colorOverlayColor = sampled, colorOverlayEnabled = true)
                                "GRADIENT_OVERLAY_START" -> it.copy(gradientOverlayStartColor = sampled, gradientOverlayEnabled = true)
                                "GRADIENT_OVERLAY_END" -> it.copy(gradientOverlayEndColor = sampled, gradientOverlayEnabled = true)
                                "PATTERN_OVERLAY_COLOR" -> it.copy(patternOverlayColor = sampled, patternOverlayEnabled = true)
                                "DUOTONE_SHADOW" -> it.copy(duotoneShadowColor = sampled, creativeFilterType = if (it.creativeFilterType == CreativeFilterType.HALFTONE) CreativeFilterType.HALFTONE else CreativeFilterType.DUOTONE)
                                "DUOTONE_HIGHLIGHT" -> it.copy(duotoneHighlightColor = sampled, creativeFilterType = if (it.creativeFilterType == CreativeFilterType.HALFTONE) CreativeFilterType.HALFTONE else CreativeFilterType.DUOTONE)
                                "CHROMA_1" -> it.copy(chromaColor1 = sampled)
                                "CHROMA_2" -> it.copy(chromaColor2 = sampled)
                                "CHROMA_3" -> it.copy(chromaColor3 = sampled)
                                "CHROMA_KEY" -> it.copy(eraseColor = sampled, eraseColorEnabled = true)
                                "MESH_NODE" -> {
                                    val mesh = it.meshGradient ?: MeshGradientData()
                                    val idx = current.selectedMeshNodeIndex.coerceIn(0, mesh.points.lastIndex)
                                    val pts = mesh.points.toMutableList()
                                    pts[idx] = pts[idx].copy(color = sampled)
                                    it.copy(fillType = FillType.MESH_GRADIENT, meshGradient = mesh.copy(points = pts))
                                }
                                "PATTERN_FG" -> {
                                    val pat = it.patternFill ?: PatternFillData(foregroundColor = it.fillColor)
                                    it.copy(fillType = FillType.PATTERN, patternFill = pat.copy(foregroundColor = sampled))
                                }
                                "PATTERN_BG" -> {
                                    val pat = it.patternFill ?: PatternFillData(foregroundColor = it.fillColor)
                                    it.copy(fillType = FillType.PATTERN, patternFill = pat.copy(backgroundColor = sampled))
                                }
                                "FREEFORM_PIN" -> {
                                    val pins = (if (it.freeformPins.isEmpty()) FreeformGradientPin.defaultQuadPins() else it.freeformPins).toMutableList()
                                    val idx = current.selectedFreeformPinIndex.coerceIn(0, pins.lastIndex)
                                    pins[idx] = pins[idx].copy(colorArgb = sampled)
                                    it.updateProStyle { copy(freeformGradientEnabled = true, freeformPins = pins) }
                                }
                                "INNER_GLOW" -> {
                                    it.updateProStyle { copy(innerGlowColor = sampled, innerGlowEnabled = true) }
                                }
                                "SATIN" -> {
                                    it.updateProStyle { copy(satinColor = sampled, satinEnabled = true) }
                                }
                                else -> it.copy(fillColor = sampled)
                            }
                        } else it
                    }
                    val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                    _state.value = current.copy(
                        layers = updated,
                        recentColors = updatedRecent,
                        activeTool = ToolType.SELECT,
                        historyEntries = timeline,
                        historyIndex = activeIdx,
                        isSaved = false
                    )
                    triggerAutoSave()
                } else {
                    _state.value = current.copy(
                        recentColors = updatedRecent,
                        activeTool = ToolType.SELECT
                    )
                }
            }
            is EditorIntent.CreateCustomPalette -> {
                val cleanName = intent.name.trim().ifBlank { "Palette ${current.customPalettes.size + 1}" }
                val initialList = if (intent.initialColor != null) listOf(intent.initialColor) else emptyList()
                val created = CustomColorPalette(
                    id = UUID.randomUUID().toString(),
                    name = cleanName,
                    colors = initialList
                )
                val next = current.customPalettes + created
                prefs.edit().putString("custom_palettes_json", serializePalettesToJson(next)).apply()
                _state.value = current.copy(customPalettes = next)
            }
            is EditorIntent.DeleteCustomPalette -> {
                val next = current.customPalettes.filterNot { it.id == intent.paletteId }
                prefs.edit().putString("custom_palettes_json", serializePalettesToJson(next)).apply()
                _state.value = current.copy(customPalettes = next)
            }
            is EditorIntent.AddColorToPalette -> {
                val next = current.customPalettes.map { p ->
                    if (p.id == intent.paletteId && intent.argb !in p.colors) {
                        p.copy(colors = p.colors + intent.argb)
                    } else p
                }
                prefs.edit().putString("custom_palettes_json", serializePalettesToJson(next)).apply()
                _state.value = current.copy(customPalettes = next)
            }
            is EditorIntent.RemoveColorFromPalette -> {
                val next = current.customPalettes.map { p ->
                    if (p.id == intent.paletteId) {
                        p.copy(colors = p.colors.filterNot { it == intent.argb })
                    } else p
                }
                prefs.edit().putString("custom_palettes_json", serializePalettesToJson(next)).apply()
                _state.value = current.copy(customPalettes = next)
            }
            is EditorIntent.NudgeSelected -> {
                if (current.selectedIds.isEmpty()) return
                val hasUnlocked = current.layers.any { it.id in current.selectedIds && !it.locked }
                if (!hasUnlocked) return
                saveUndoState()
                val nudgedGroupIds = current.layers
                    .filter { it.id in current.selectedIds && !it.locked && (it.isGroup || it.type == LayerType.GROUP) }
                    .map { it.id }
                    .toSet()
                val updated = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        translateIntertwineZones(
                            layer.copy(x = layer.x + intent.dx, y = layer.y + intent.dy),
                            intent.dx,
                            intent.dy
                        )
                    } else if (layer.groupId != null && layer.groupId in nudgedGroupIds) {
                        translateIntertwineZones(layer, intent.dx, intent.dy)
                    } else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.SetNudgeStep -> {
                _state.value = current.copy(nudgeStepPx = intent.stepPx.coerceIn(1f, 40f))
            }
            is EditorIntent.SetPerspectiveEditMode -> {
                val canEnable = intent.enabled && current.selectedIds.size == 1
                _state.value = current.copy(
                    perspectiveEditMode = canEnable,
                    activeTool = if (canEnable) ToolType.SELECT else current.activeTool,
                    activeQuickTray = if (canEnable) null else current.activeQuickTray
                )
            }
            is EditorIntent.SetActiveQuickTray -> {
                val nextTray = if (current.activeQuickTray == intent.tray) null else intent.tray
                val sel = current.layers.find { it.id == current.selectedIds.firstOrNull() }
                val autoGizmo = nextTray == "3D" && sel != null && sel.supportsTrue3D && sel.is3DEnabled
                _state.value = current.copy(
                    activeQuickTray = nextTray,
                    gizmo3DActive = if (nextTray == "3D") autoGizmo else if (current.activeQuickTray == "3D" && nextTray == null) false else current.gizmo3DActive
                )
            }
            is EditorIntent.SetQuickBarExpanded -> {
                _state.value = current.copy(quickBarExpanded = intent.expanded)
            }
            is EditorIntent.SetWorkspacePreset -> {
                prefs.edit()
                    .putString("workspace_preset", intent.preset.name)
                    .putBoolean("show_rulers", intent.preset.defaultShowRulers)
                    .apply()
                _state.value = current.copy(
                    workspacePreset = intent.preset,
                    showRulers = intent.preset.defaultShowRulers,
                    smartGuidesEnabled = intent.preset.defaultSmartGuides,
                    beforeAfterSplitEnabled = if (intent.preset == StudioWorkspacePreset.PHOTO_RETOUCH) {
                        current.beforeAfterSplitEnabled
                    } else {
                        false
                    }
                )
            }
            is EditorIntent.SaveBrandKit -> {
                val updated = listOf(intent.kit) + current.brandKits.filterNot { it.id == intent.kit.id }
                prefs.edit().putString("studio_brand_kits_json", StudioBrandKit.encodeList(updated)).apply()
                _state.value = current.copy(brandKits = updated)
            }
            is EditorIntent.DeleteBrandKit -> {
                val updated = current.brandKits.filterNot { it.id == intent.id }
                prefs.edit().putString("studio_brand_kits_json", StudioBrandKit.encodeList(updated)).apply()
                _state.value = current.copy(brandKits = updated)
            }
            is EditorIntent.UpdateMotionTimeline -> {
                if (current.projectId.isNotEmpty()) {
                    persistMotionTimeline(current.projectId, intent.timeline)
                }
                _state.value = current.copy(motionTimeline = intent.timeline)
            }
            is EditorIntent.SaveCustomLook -> {
                val sel = current.layers.find { it.id == current.selectedIds.firstOrNull() } ?: return
                val look = SavedCustomLook.fromLayer(
                    id = "look-${System.currentTimeMillis()}",
                    name = intent.name,
                    layer = sel
                )
                val updated = listOf(look) + current.savedCustomLooks.filterNot { it.name.equals(look.name, ignoreCase = true) }
                prefs.edit().putString("custom_looks_json", encodeSavedCustomLooks(updated)).apply()
                _state.value = current.copy(savedCustomLooks = updated)
            }
            is EditorIntent.DeleteCustomLook -> {
                val updated = current.savedCustomLooks.filterNot { it.id == intent.id }
                prefs.edit().putString("custom_looks_json", encodeSavedCustomLooks(updated)).apply()
                _state.value = current.copy(savedCustomLooks = updated)
            }
            is EditorIntent.ApplyCustomLook -> {
                val sel = current.layers.find { it.id == current.selectedIds.firstOrNull() } ?: return
                saveUndoState("Apply Look: ${intent.look.name}")
                val updatedLayers = current.layers.map { if (it.id == sel.id) intent.look.applyTo(it) else it }
                _state.value = current.copy(layers = updatedLayers, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ImportCustomLookPayload -> {
                val look = SavedCustomLook.decodeFromQrPayload(intent.payload) ?: return
                val updated = listOf(look) + current.savedCustomLooks.filterNot { it.name.equals(look.name, ignoreCase = true) }
                prefs.edit().putString("custom_looks_json", encodeSavedCustomLooks(updated)).apply()
                val sel = current.layers.find { it.id == current.selectedIds.firstOrNull() }
                if (sel != null && (sel.type == LayerType.IMAGE || sel.type == LayerType.ADJUSTMENT)) {
                    saveUndoState("Import Look: ${look.name}")
                    val updatedLayers = current.layers.map { if (it.id == sel.id) look.applyTo(it) else it }
                    _state.value = current.copy(savedCustomLooks = updated, layers = updatedLayers, isSaved = false)
                    triggerAutoSave()
                } else {
                    _state.value = current.copy(savedCustomLooks = updated)
                }
            }
            is EditorIntent.SetLayersMoreToolsExpanded -> {
                _state.value = current.copy(layersMoreToolsExpanded = intent.expanded)
            }
            is EditorIntent.SetGizmo3DActive -> {
                val sel = current.layers.find { it.id == current.selectedIds.firstOrNull() }
                val canActivate = intent.enabled && sel != null && sel.supportsTrue3D && sel.is3DEnabled
                _state.value = current.copy(
                    gizmo3DActive = canActivate,
                    activeTool = if (canActivate) ToolType.SELECT else current.activeTool
                )
            }
            is EditorIntent.ToggleAspectLockSelected -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Toggle Aspect Ratio Lock")
                val primary = current.layers.find { it.id == current.selectedIds.first() } ?: return
                val nextLocked = !primary.aspectLocked
                val updatedLayers = current.layers.map { layer ->
                    if (layer.id in current.selectedIds) layer.copy(aspectLocked = nextLocked) else layer
                }
                _state.value = current.copy(
                    layers = updatedLayers,
                    isSaved = false,
                    canUndo = true,
                    canRedo = false
                )
                triggerAutoSave()
            }
            is EditorIntent.Apply3DViewPreset -> {
                val sel = current.layers.find { it.id == current.selectedIds.firstOrNull() } ?: return
                if (!sel.supportsTrue3D) return
                saveUndoState("3D View: ${intent.preset.label}")
                val updated = sel.copy(
                    is3DEnabled = true,
                    rotation3dX = intent.preset.rotX,
                    rotation3dY = intent.preset.rotY,
                    rotation3dZ = intent.preset.rotZ
                )
                val updatedLayers = current.layers.map { if (it.id == sel.id) updated else it }
                _state.value = current.copy(
                    layers = updatedLayers,
                    isSaved = false,
                    canUndo = true,
                    canRedo = false
                )
                triggerAutoSave()
            }
            is EditorIntent.UpdateArtboardBackground -> {
                val nextBgType = intent.bgType ?: current.artboardBgType
                val nextColor = intent.color ?: current.artboardColor
                val nextColorEnd = intent.colorEnd ?: current.artboardColorEnd
                val nextAngle = intent.gradientAngle ?: current.artboardGradientAngle
                val nextImageUri = if (intent.clearImageUri) null else (intent.imageUri ?: current.artboardImageUri)
                if (current.projectId.isNotEmpty()) {
                    prefs.edit()
                        .putString("artboard_bg_type_${current.projectId}", nextBgType.name)
                        .putInt("artboard_color_${current.projectId}", nextColor)
                        .putInt("artboard_color_end_${current.projectId}", nextColorEnd)
                        .putFloat("artboard_grad_angle_${current.projectId}", nextAngle)
                        .apply {
                            if (nextImageUri != null) putString("artboard_image_uri_${current.projectId}", nextImageUri)
                            else remove("artboard_image_uri_${current.projectId}")
                        }
                        .apply()
                }
                _state.value = current.copy(
                    artboardBgType = nextBgType,
                    artboardColor = nextColor,
                    artboardColorEnd = nextColorEnd,
                    artboardGradientAngle = nextAngle,
                    artboardImageUri = nextImageUri,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.PickEraseColorFromCanvas -> {
                _state.value = current.copy(
                    pickingColorTarget = "CHROMA_KEY",
                    pickingFillColor = false,
                    showColorPicker = false,
                    activeTool = ToolType.EYEDROPPER,
                    activeQuickTray = null
                )
            }
            // --- Illustrator & Photoshop Pro Intents ---
            is EditorIntent.SetActiveGradientStopIndex -> {
                _state.value = current.copy(activeGradientStopIndex = intent.index.coerceAtLeast(0))
            }
            is EditorIntent.CopyLayerStyle -> {
                val src = current.layers.firstOrNull { it.id in current.selectedIds } ?: return
                _state.value = current.copy(copiedStyle = extractGraphicStyle(src))
            }
            is EditorIntent.PasteLayerStyle -> {
                val style = current.copiedStyle ?: return
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Paste Graphic Style")
                val updated = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        applyGraphicStyle(layer, style)
                    } else layer
                }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SaveGraphicStylePreset -> {
                val src = current.layers.firstOrNull { it.id in current.selectedIds } ?: return
                val cleanName = intent.name.trim().ifBlank { "Style ${current.savedStyles.size + 1}" }
                val newPreset = GraphicStylePreset(
                    id = UUID.randomUUID().toString(),
                    name = cleanName,
                    style = extractGraphicStyle(src),
                    isBuiltIn = false
                )
                val next = current.savedStyles + newPreset
                prefs.edit().putString("custom_graphic_styles_json", serializeGraphicStylePresets(next)).apply()
                _state.value = current.copy(savedStyles = next)
            }
            is EditorIntent.ApplyGraphicStylePreset -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Apply ${intent.preset.name}")
                val updated = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        applyGraphicStyle(layer, intent.preset.style)
                    } else layer
                }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.DeleteGraphicStylePreset -> {
                val next = current.savedStyles.filterNot { !it.isBuiltIn && it.id == intent.presetId }
                prefs.edit().putString("custom_graphic_styles_json", serializeGraphicStylePresets(next)).apply()
                _state.value = current.copy(savedStyles = next)
            }
            is EditorIntent.GenerateRepeatPattern -> {
                val source = current.layers.firstOrNull { it.id in current.selectedIds } ?: return
                val (created, primaryId) = generateRepeatLayers(source, intent.config)
                if (created.isEmpty()) return
                val label = when (intent.config.mode) {
                    RepeatMode.RADIAL -> "Radial Repeat (${intent.config.radialCount}x)"
                    RepeatMode.GRID -> "Grid Repeat (${intent.config.gridRows}×${intent.config.gridCols})"
                    RepeatMode.STEP_BLEND -> "Step Repeat (${intent.config.stepCopies}x)"
                }
                saveUndoState(label)
                val nextLayers = current.layers + created
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(nextLayers)
                _state.value = current.copy(
                    layers = nextLayers,
                    selectedIds = primaryId?.let { setOf(it) } ?: current.selectedIds,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ConvertSelectedToPath -> {
                val target = current.layers.firstOrNull { it.id in current.selectedIds && !it.locked } ?: return
                val converted = convertShapeToEditablePath(target) ?: return
                saveUndoState("Convert to Path")
                val updated = current.layers.map { if (it.id == target.id) converted else it }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SimplifySelectedPath -> {
                val target = current.layers.firstOrNull { it.id in current.selectedIds && !it.locked && it.type == LayerType.PATH } ?: return
                if (target.pathNodes.size <= 3) return
                saveUndoState("Simplify Path")
                val simplified = simplifyPathNodes(target.pathNodes, intent.tolerance, target.pathClosed)
                val updated = current.layers.map { if (it.id == target.id) it.copy(pathNodes = simplified) else it }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SmoothSelectedPath -> {
                val target = current.layers.firstOrNull { it.id in current.selectedIds && !it.locked && it.type == LayerType.PATH } ?: return
                if (target.pathNodes.size < 3) return
                saveUndoState("Smooth Path")
                val smoothed = smoothPathNodes(target.pathNodes, target.pathClosed)
                val updated = current.layers.map { if (it.id == target.id) it.copy(pathNodes = smoothed) else it }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ReverseSelectedPath -> {
                val target = current.layers.firstOrNull { it.id in current.selectedIds && !it.locked && it.type == LayerType.PATH } ?: return
                if (target.pathNodes.size <= 1) return
                saveUndoState("Reverse Path")
                val reversed = reversePathNodes(target.pathNodes)
                val updated = current.layers.map { if (it.id == target.id) it.copy(pathNodes = reversed) else it }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.TogglePathClosed -> {
                val target = current.layers.firstOrNull { it.id in current.selectedIds && !it.locked && it.type == LayerType.PATH } ?: return
                saveUndoState(if (target.pathClosed) "Open Path" else "Close Path")
                val updated = current.layers.map { if (it.id == target.id) it.copy(pathClosed = !it.pathClosed) else it }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SetMaskBrushRestoreMode -> {
                _state.value = current.copy(maskBrushRestoreMode = intent.restore)
            }
            is EditorIntent.SetMaskBrushHardness -> {
                _state.value = current.copy(maskBrushHardness = intent.hardness.coerceIn(0f, 1f))
            }
            is EditorIntent.ToggleLayerMaskEnabled -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Toggle Layer Mask")
                val updated = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        layer.copy(maskEnabled = !layer.maskEnabled)
                    } else layer
                }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ToggleLayerMaskInverted -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Invert Layer Mask")
                val updated = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        layer.copy(maskInverted = !layer.maskInverted, maskEnabled = true)
                    } else layer
                }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ClearLayerMask -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Clear Layer Mask")
                val updated = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        layer.copy(eraserPaths = emptyList(), maskInverted = false, maskEnabled = true)
                    } else layer
                }
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(updated)
                _state.value = current.copy(
                    layers = updated,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            // --- Illustrator Pro Vector Tools, Global Swatches, Symbols, GPU HUD & PixelLab 1:1 ---
            is EditorIntent.ApplyOffsetPath -> {
                val target = current.layers.firstOrNull {
                    it.id in current.selectedIds && !it.locked && it.type != LayerType.IMAGE && it.type != LayerType.GROUP && it.type != LayerType.ADJUSTMENT
                } ?: return
                val offsetLayer = PerspectiveGridEngine.offsetAnyLayer(
                    context = getApplication(),
                    layer = target,
                    offsetPx = intent.offsetPx,
                    joinStyle = intent.joinStyle
                ) ?: return
                saveUndoState("Offset Path (${intent.offsetPx.toInt()}px)")
                val nextLayers = if (intent.keepOriginal) {
                    current.layers + offsetLayer
                } else {
                    current.layers.map { if (it.id == target.id) offsetLayer else it }
                }
                _state.value = current.copy(
                    layers = nextLayers,
                    selectedIds = setOf(offsetLayer.id),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.OutlineSelectedStroke -> {
                val target = current.layers.firstOrNull { it.id in current.selectedIds && !it.locked && it.type != LayerType.TEXT && it.type != LayerType.IMAGE && it.type != LayerType.GROUP } ?: return
                val outlined = IllustratorGeometryEngine.outlineStrokeToPath(target)
                saveUndoState("Outline Stroke")
                val nextLayers = current.layers.map { if (it.id == target.id) outlined else it }
                _state.value = current.copy(
                    layers = nextLayers,
                    selectedIds = setOf(outlined.id),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.GenerateBlendBetweenSelected -> {
                val selected = current.layers.filter { it.id in current.selectedIds && it.groupId == null }
                if (selected.size < 2) return
                val blendLayers = IllustratorGeometryEngine.generateBlendLayers(
                    layerA = selected[0],
                    layerB = selected[1],
                    steps = intent.steps.coerceIn(1, 32),
                    curvedSpine = intent.curvedSpine
                )
                if (blendLayers.isEmpty()) return
                saveUndoState("Object Blend (${intent.steps} steps)")
                val groupId = blendLayers.first().id
                val nextLayers = current.layers + blendLayers
                _state.value = current.copy(
                    layers = nextLayers,
                    selectedIds = setOf(groupId),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SplitPathWithScissors -> {
                val target = current.layers.firstOrNull { it.id == intent.layerId && !it.locked } ?: return
                val pieces = IllustratorGeometryEngine.splitPathWithScissors(target, intent.canvasX, intent.canvasY) ?: return
                saveUndoState("Scissors Cut")
                val nextLayers = mutableListOf<DesignLayer>()
                for (l in current.layers) {
                    if (l.id == target.id) {
                        nextLayers.addAll(pieces)
                    } else {
                        nextLayers.add(l)
                    }
                }
                _state.value = current.copy(
                    layers = nextLayers,
                    selectedIds = pieces.map { it.id }.toSet(),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SliceLayersWithKnife -> {
                if (intent.pointsCanvas.size < 2) return
                val candidates = if (current.selectedIds.isNotEmpty()) {
                    current.layers.filter { it.id in current.selectedIds && !it.locked && it.visible && it.type != LayerType.TEXT && it.type != LayerType.IMAGE && it.type != LayerType.GROUP }
                } else {
                    current.layers.filter { it.groupId == null && !it.locked && it.visible && it.type != LayerType.TEXT && it.type != LayerType.IMAGE && it.type != LayerType.GROUP }
                }
                if (candidates.isEmpty()) return
                val replacements = mutableMapOf<String, List<DesignLayer>>()
                for (layer in candidates) {
                    val sliced = IllustratorGeometryEngine.sliceLayerWithKnife(layer, intent.pointsCanvas)
                    if (sliced != null && sliced.size == 2) {
                        replacements[layer.id] = sliced
                    }
                }
                if (replacements.isEmpty()) return
                saveUndoState("Knife Slice")
                val nextLayers = mutableListOf<DesignLayer>()
                val newSel = mutableSetOf<String>()
                for (l in current.layers) {
                    val rep = replacements[l.id]
                    if (rep != null) {
                        nextLayers.addAll(rep)
                        rep.forEach { newSel.add(it.id) }
                    } else {
                        nextLayers.add(l)
                    }
                }
                _state.value = current.copy(
                    layers = nextLayers,
                    selectedIds = newSel,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.UpsertGlobalSwatch -> {
                val swatchId = intent.id ?: UUID.randomUUID().toString()
                val cleanName = intent.name.trim().ifBlank { "Swatch ${current.globalSwatches.size + 1}" }
                val exists = current.globalSwatches.any { it.id == swatchId }
                val nextSwatches = if (exists) {
                    current.globalSwatches.map { if (it.id == swatchId) it.copy(name = cleanName, colorArgb = intent.colorArgb) else it }
                } else {
                    current.globalSwatches + GlobalSwatch(swatchId, cleanName, intent.colorArgb)
                }
                persistGlobalSwatches(current.projectId, nextSwatches)
                // Reactively propagate updated global swatch color to every linked layer!
                val hasLinked = current.layers.any { it.fillSwatchId == swatchId || it.strokeSwatchId == swatchId }
                val updatedLayers = if (hasLinked) {
                    saveUndoState("Update Global Swatch")
                    current.layers.map { l ->
                        var next = l
                        if (next.fillSwatchId == swatchId) next = next.copy(fillColor = intent.colorArgb)
                        if (next.strokeSwatchId == swatchId) next = next.copy(strokeColor = intent.colorArgb)
                        next
                    }
                } else current.layers
                _state.value = current.copy(
                    globalSwatches = nextSwatches,
                    layers = updatedLayers,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.DeleteGlobalSwatch -> {
                val nextSwatches = current.globalSwatches.filterNot { it.id == intent.swatchId }
                persistGlobalSwatches(current.projectId, nextSwatches)
                val updatedLayers = current.layers.map { l ->
                    l.copy(
                        fillSwatchId = if (l.fillSwatchId == intent.swatchId) null else l.fillSwatchId,
                        strokeSwatchId = if (l.strokeSwatchId == intent.swatchId) null else l.strokeSwatchId
                    )
                }
                _state.value = current.copy(globalSwatches = nextSwatches, layers = updatedLayers)
            }
            is EditorIntent.BindSelectedToGlobalSwatch -> {
                if (current.selectedIds.isEmpty()) return
                val swatch = intent.swatchId?.let { id -> current.globalSwatches.firstOrNull { it.id == id } }
                saveUndoState(if (swatch != null) "Link Swatch ${swatch.name}" else "Unlink Swatch")
                val updated = current.layers.map { l ->
                    if (l.id in current.selectedIds && !l.locked) {
                        if (intent.isFill) {
                            l.copy(fillSwatchId = swatch?.id, fillColor = swatch?.colorArgb ?: l.fillColor)
                        } else {
                            l.copy(
                                strokeSwatchId = swatch?.id,
                                strokeColor = swatch?.colorArgb ?: l.strokeColor,
                                strokeWidth = if (swatch != null && l.strokeWidth == 0f) 4f else l.strokeWidth
                            )
                        }
                    } else l
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            else -> processStudioProIntent(intent, current)
        }
    }

    private fun processStudioProIntent(intent: EditorIntent, current: EditorState) {
        when (intent) {
            is EditorIntent.CreateSymbolFromSelection -> {
                val src = current.layers.firstOrNull { it.id in current.selectedIds } ?: return
                val symbolId = UUID.randomUUID().toString()
                val cleanName = intent.name.trim().ifBlank { "Symbol ${current.symbols.size + 1}" }
                val master = src.copy(id = UUID.randomUUID().toString(), symbolMasterId = symbolId, groupId = null)
                val def = SymbolDefinition(symbolId, cleanName, listOf(master))
                val nextSymbols = current.symbols + def
                persistSymbols(current.projectId, nextSymbols)
                saveUndoState("Create Symbol $cleanName")
                val updatedLayers = current.layers.map { if (it.id == src.id) it.copy(symbolMasterId = symbolId) else it }
                _state.value = current.copy(symbols = nextSymbols, layers = updatedLayers, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.PlaceSymbolInstance -> {
                val def = current.symbols.firstOrNull { it.id == intent.symbolId } ?: return
                val master = def.masterLayers.firstOrNull() ?: return
                saveUndoState("Place Symbol ${def.name}")
                val existingCount = current.layers.count { it.symbolMasterId == def.id }
                val offset = (existingCount * 24f) % 160f
                val instance = master.copy(
                    id = UUID.randomUUID().toString(),
                    name = "${def.name} #${existingCount + 1}",
                    symbolMasterId = def.id,
                    x = (master.x + offset).coerceIn(0f, (current.artboardWidth - master.width).coerceAtLeast(0f)),
                    y = (master.y + offset).coerceIn(0f, (current.artboardHeight - master.height).coerceAtLeast(0f))
                )
                _state.value = current.copy(
                    layers = current.layers + instance,
                    selectedIds = setOf(instance.id),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SyncSymbolMasterFromSelected -> {
                val src = current.layers.firstOrNull { it.id in current.selectedIds && it.symbolMasterId != null } ?: return
                val symId = src.symbolMasterId ?: return
                saveUndoState("Sync Symbol Instances")
                val nextSymbols = current.symbols.map { s ->
                    if (s.id == symId) s.copy(masterLayers = listOf(src)) else s
                }
                persistSymbols(current.projectId, nextSymbols)
                // Propagate appearance, geometry, and text properties to all instances while preserving per-instance transform!
                val updatedLayers = current.layers.map { inst ->
                    if (inst.symbolMasterId == symId && inst.id != src.id) {
                        src.copy(
                            id = inst.id,
                            name = inst.name,
                            x = inst.x,
                            y = inst.y,
                            rotation = inst.rotation,
                            scaleX = inst.scaleX,
                            scaleY = inst.scaleY,
                            opacity = inst.opacity,
                            visible = inst.visible,
                            locked = inst.locked,
                            groupId = inst.groupId
                        )
                    } else inst
                }
                _state.value = current.copy(symbols = nextSymbols, layers = updatedLayers, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.BreakSymbolLink -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Break Symbol Link")
                val updated = current.layers.map { if (it.id in current.selectedIds) it.copy(symbolMasterId = null) else it }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.DeleteSymbol -> {
                val nextSymbols = current.symbols.filterNot { it.id == intent.symbolId }
                persistSymbols(current.projectId, nextSymbols)
                val updated = current.layers.map { if (it.symbolMasterId == intent.symbolId) it.copy(symbolMasterId = null) else it }
                _state.value = current.copy(symbols = nextSymbols, layers = updated)
            }
            is EditorIntent.ApplyRelativePosition -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Relative Position")
                val groupDeltas = mutableMapOf<String, Pair<Float, Float>>()
                val movedPass = current.layers.map { l ->
                    if (l.id in current.selectedIds && !l.locked) {
                        val moved = when (intent.alignment) {
                            LayerAlignment.LEFT -> l.copy(x = 0f)
                            LayerAlignment.CENTER_H -> l.copy(x = (current.artboardWidth - l.width) * 0.5f)
                            LayerAlignment.RIGHT -> l.copy(x = current.artboardWidth - l.width)
                            LayerAlignment.TOP -> l.copy(y = 0f)
                            LayerAlignment.MIDDLE_V -> l.copy(y = (current.artboardHeight - l.height) * 0.5f)
                            LayerAlignment.BOTTOM -> l.copy(y = current.artboardHeight - l.height)
                        }
                        val dx = moved.x - l.x
                        val dy = moved.y - l.y
                        if ((l.isGroup || l.type == LayerType.GROUP) && (dx != 0f || dy != 0f)) {
                            groupDeltas[l.id] = dx to dy
                        }
                        translateIntertwineZones(moved, dx, dy)
                    } else l
                }
                val updated = if (groupDeltas.isEmpty()) movedPass else movedPass.map { layer ->
                    val d = layer.groupId?.let { groupDeltas[it] }
                    if (d != null) translateIntertwineZones(layer, d.first, d.second) else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ApplyRelativeSize -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Relative Size")
                var workingLayers = current.layers
                val selectedTargets = current.layers.filter { it.id in current.selectedIds && !it.locked }
                for (target in selectedTargets) {
                    val liveTarget = workingLayers.find { it.id == target.id } ?: continue
                    val aspect = liveTarget.width / liveTarget.height.coerceAtLeast(1f)
                    var newW = intent.widthPercent?.let { (current.artboardWidth * (it.coerceIn(2f, 150f) / 100f)).coerceAtLeast(12f) } ?: liveTarget.width
                    var newH = intent.heightPercent?.let { (current.artboardHeight * (it.coerceIn(2f, 150f) / 100f)).coerceAtLeast(12f) } ?: liveTarget.height
                    if (liveTarget.aspectLocked) {
                        if (intent.widthPercent != null && intent.heightPercent == null) {
                            newH = (newW / aspect).coerceAtLeast(12f)
                        } else if (intent.heightPercent != null && intent.widthPercent == null) {
                            newW = (newH * aspect).coerceAtLeast(12f)
                        }
                    }
                    val scaledBatch = com.example.ui.canvas.LayerScaleEngine.resizeLayerToDimensions(
                        rootLayer = liveTarget,
                        allLayers = workingLayers,
                        targetWidth = newW,
                        targetHeight = newH,
                        anchorCenter = true
                    ).associateBy { it.id }
                    workingLayers = workingLayers.map { existing -> scaledBatch[existing.id] ?: existing }
                }
                _state.value = current.copy(layers = workingLayers, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.SetBezierMaskEditMode -> {
                val canEnable = intent.enabled && current.selectedIds.size == 1
                var updatedLayers = current.layers
                if (canEnable) {
                    val targetId = current.selectedIds.first()
                    updatedLayers = current.layers.map { l ->
                        if (l.id == targetId && l.bezierMaskNodes.size < 3) {
                            val padX = l.width * 0.14f
                            val padY = l.height * 0.14f
                            val defNodes = listOf(
                                PathShapeNode(padX, padY, padX, padY, padX, padY, isMoveTo = true),
                                PathShapeNode(l.width - padX, padY, l.width - padX, padY, l.width - padX, padY),
                                PathShapeNode(l.width - padX, l.height - padY, l.width - padX, l.height - padY, l.width - padX, l.height - padY),
                                PathShapeNode(padX, l.height - padY, padX, l.height - padY, padX, l.height - padY)
                            )
                            l.copy(bezierMaskEnabled = true, bezierMaskNodes = defNodes)
                        } else if (l.id == targetId) {
                            l.copy(bezierMaskEnabled = true)
                        } else l
                    }
                }
                _state.value = current.copy(
                    layers = updatedLayers,
                    bezierMaskEditMode = canEnable,
                    perspectiveEditMode = if (canEnable) false else current.perspectiveEditMode,
                    activeTool = if (canEnable) ToolType.SELECT else current.activeTool
                )
            }
            is EditorIntent.UpdateBezierMaskNode -> {
                val updated = current.layers.map { l ->
                    if (l.id == intent.layerId && intent.nodeIndex in l.bezierMaskNodes.indices) {
                        val list = l.bezierMaskNodes.toMutableList()
                        val old = list[intent.nodeIndex]
                        list[intent.nodeIndex] = old.copy(
                            x = intent.localX,
                            y = intent.localY,
                            cp1x = intent.localX,
                            cp1y = intent.localY,
                            cp2x = intent.localX,
                            cp2y = intent.localY
                        )
                        l.copy(bezierMaskNodes = list, bezierMaskEnabled = true)
                    } else l
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ApplyTextStylePreset -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Style: ${intent.preset.name}")
                val updated = current.layers.map { l ->
                    if (l.id in current.selectedIds && !l.locked) {
                        intent.preset.applyTo(l)
                    } else l
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.SaveCurrentAsTextStyle -> {
                val src = current.layers.firstOrNull { it.id in current.selectedIds } ?: return
                val cleanName = intent.name.trim().ifBlank { "My Style ${current.textStylePresets.count { !it.isBuiltIn } + 1}" }
                val created = TextStylePreset.fromLayer(UUID.randomUUID().toString(), cleanName, src)
                val next = current.textStylePresets + created
                prefs.edit().putString("custom_text_styles_json", serializeTextStylePresets(next)).apply()
                _state.value = current.copy(textStylePresets = next)
            }
            is EditorIntent.DeleteTextStylePreset -> {
                val next = current.textStylePresets.filterNot { !it.isBuiltIn && it.id == intent.presetId }
                prefs.edit().putString("custom_text_styles_json", serializeTextStylePresets(next)).apply()
                _state.value = current.copy(textStylePresets = next)
            }
            is EditorIntent.FlattenSelectedLayers -> {
                val toFlatten = current.layers.filter { it.id in current.selectedIds && it.groupId == null }
                if (toFlatten.size < 2) return
                saveUndoState("Flatten ${toFlatten.size} Layers")
                var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
                var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
                for (l in toFlatten) {
                    minX = minOf(minX, l.x - 24f)
                    minY = minOf(minY, l.y - 24f)
                    maxX = maxOf(maxX, l.x + l.width + 24f)
                    maxY = maxOf(maxY, l.y + l.height + 24f)
                }
                val padMinX = minX.coerceAtLeast(0f)
                val padMinY = minY.coerceAtLeast(0f)
                val outW = (maxX - padMinX).coerceIn(16f, 2048f)
                val outH = (maxY - padMinY).coerceIn(16f, 2048f)
                val scale = (1024f / maxOf(outW, outH)).coerceIn(1f, 2f)
                val bmpW = (outW * scale).toInt().coerceIn(16, 2048)
                val bmpH = (outH * scale).toInt().coerceIn(16, 2048)

                val flattenedIds = toFlatten.map { it.id }.toSet()
                val includedLayers = current.layers.filter { it.id in flattenedIds || it.groupId in flattenedIds }
                val bmp = android.graphics.Bitmap.createBitmap(bmpW, bmpH, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bmp)
                canvas.scale(scale, scale)
                canvas.translate(-padMinX, -padMinY)
                val engine = com.example.ui.canvas.VectorDrawingEngine(getApplication())
                engine.render(
                    canvas = canvas,
                    layers = includedLayers,
                    selectedIds = emptySet(),
                    canvasZoom = 1f,
                    activeToolType = ToolType.SELECT,
                    gpuShadersEnabled = false
                )

                val outDir = java.io.File(getApplication<Application>().filesDir, "merged")
                if (!outDir.exists()) outDir.mkdirs()
                val outFile = java.io.File(outDir, "flat_${UUID.randomUUID()}.png")
                val savedOk = try {
                    java.io.FileOutputStream(outFile).use { fos ->
                        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos)
                    } && outFile.exists() && outFile.length() > 0L
                } catch (_: Exception) {
                    false
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
                if (!savedOk) {
                    if (outFile.exists()) outFile.delete()
                    return
                }

                val flatLayer = DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Merged Layer (${toFlatten.size})",
                    type = LayerType.IMAGE,
                    x = padMinX,
                    y = padMinY,
                    width = outW,
                    height = outH,
                    imageAssetUri = android.net.Uri.fromFile(outFile).toString(),
                    fillEnabled = false
                )
                val remaining = current.layers.filter { it.id !in flattenedIds && it.groupId !in flattenedIds } + flatLayer
                _state.value = current.copy(
                    layers = remaining,
                    selectedIds = setOf(flatLayer.id),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SetShowGpuHud -> {
                prefs.edit().putBoolean("show_gpu_hud", intent.enabled).apply()
                _state.value = current.copy(showGpuPerformanceHud = intent.enabled)
            }
            is EditorIntent.ToggleMagnetSnap -> {
                val next = !current.magnetSnapEnabled
                prefs.edit().putBoolean("magnet_snap_enabled", next).apply()
                _state.value = current.copy(magnetSnapEnabled = next, gridEnabled = if (next) true else current.gridEnabled)
            }
            is EditorIntent.SetGridDivisions -> {
                val c = intent.cols.coerceIn(2, 16)
                val r = intent.rows.coerceIn(2, 16)
                prefs.edit().putInt("grid_columns", c).putInt("grid_rows", r).apply()
                _state.value = current.copy(gridColumns = c, gridRows = r)
            }
            // --- Studio Parity Extensions ---
            is EditorIntent.SetGradientHandleEditMode -> {
                val canEnable = intent.enabled && current.selectedIds.size == 1
                _state.value = current.copy(
                    gradientHandleEditMode = canEnable,
                    cropEditMode = if (canEnable) false else current.cropEditMode,
                    perspectiveEditMode = if (canEnable) false else current.perspectiveEditMode,
                    bezierMaskEditMode = if (canEnable) false else current.bezierMaskEditMode,
                    marqueeSelectMode = if (canEnable) false else current.marqueeSelectMode,
                    activeTool = if (canEnable) ToolType.SELECT else current.activeTool
                )
            }
            is EditorIntent.SetCropEditMode -> {
                val target = current.layers.firstOrNull { it.id in current.selectedIds }
                val canEnable = intent.enabled && current.selectedIds.size == 1 && target?.type == LayerType.IMAGE
                _state.value = current.copy(
                    cropEditMode = canEnable,
                    gradientHandleEditMode = if (canEnable) false else current.gradientHandleEditMode,
                    perspectiveEditMode = if (canEnable) false else current.perspectiveEditMode,
                    bezierMaskEditMode = if (canEnable) false else current.bezierMaskEditMode,
                    marqueeSelectMode = if (canEnable) false else current.marqueeSelectMode,
                    activeTool = if (canEnable) ToolType.SELECT else current.activeTool
                )
            }
            is EditorIntent.SetMarqueeSelectMode -> {
                _state.value = current.copy(
                    marqueeSelectMode = intent.enabled,
                    activeTool = if (intent.enabled) ToolType.SELECT else current.activeTool,
                    gradientHandleEditMode = if (intent.enabled) false else current.gradientHandleEditMode,
                    cropEditMode = if (intent.enabled) false else current.cropEditMode
                )
            }
            is EditorIntent.SelectPathNode -> {
                _state.value = current.copy(selectedPathNodeIndex = intent.nodeIndex)
            }
            is EditorIntent.ToggleSelectedPathNodeSmooth -> {
                val idx = current.selectedPathNodeIndex ?: return
                val layer = current.layers.firstOrNull { it.id in current.selectedIds && it.type == LayerType.PATH } ?: return
                if (idx !in layer.pathNodes.indices) return
                saveUndoState("Toggle Smooth Node")
                val updatedLayer = IllustratorGeometryEngine.toggleNodeSmoothness(layer, idx)
                _state.value = current.copy(
                    layers = current.layers.map { if (it.id == layer.id) updatedLayer else it },
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.InsertPathNodeAfterSelected -> {
                val idx = current.selectedPathNodeIndex ?: return
                val layer = current.layers.firstOrNull { it.id in current.selectedIds && it.type == LayerType.PATH } ?: return
                if (idx !in layer.pathNodes.indices) return
                saveUndoState("Insert Path Node")
                val (updatedLayer, insertedIdx) = IllustratorGeometryEngine.insertNodeAfter(layer, idx)
                _state.value = current.copy(
                    layers = current.layers.map { if (it.id == layer.id) updatedLayer else it },
                    selectedPathNodeIndex = insertedIdx.coerceIn(0, updatedLayer.pathNodes.lastIndex),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.DeleteSelectedPathNode -> {
                val idx = current.selectedPathNodeIndex ?: return
                val layer = current.layers.firstOrNull { it.id in current.selectedIds && it.type == LayerType.PATH } ?: return
                if (layer.pathNodes.size <= 2 || idx !in layer.pathNodes.indices) return
                saveUndoState("Delete Path Node")
                val (updatedLayer, nextIdx) = IllustratorGeometryEngine.deleteNodeAt(layer, idx)
                _state.value = current.copy(
                    layers = current.layers.map { if (it.id == layer.id) updatedLayer else it },
                    selectedPathNodeIndex = nextIdx,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SelectLayersInRect -> {
                val minX = minOf(intent.left, intent.right)
                val maxX = maxOf(intent.left, intent.right)
                val minY = minOf(intent.top, intent.bottom)
                val maxY = maxOf(intent.top, intent.bottom)
                val hitIds = current.layers
                    .filter { it.visible && !it.locked && it.groupId == null }
                    .filter { l ->
                        val lx2 = l.x + l.width
                        val ly2 = l.y + l.height
                        lx2 >= minX && l.x <= maxX && ly2 >= minY && l.y <= maxY
                    }
                    .map { it.id }
                    .toSet()
                _state.value = current.copy(
                    selectedIds = hitIds,
                    activeTool = resolveToolForSelection(current.activeTool, current.layers, hitIds),
                    marqueeSelectMode = false,
                    perspectiveEditMode = false,
                    bezierMaskEditMode = false,
                    gradientHandleEditMode = false,
                    cropEditMode = false,
                    selectedPathNodeIndex = null
                )
            }
            is EditorIntent.UpdateProDrawSettings -> {
                _state.value = current.copy(proDrawSettings = intent.settings)
            }
            is EditorIntent.SetShapeBuilderEraseMode -> {
                _state.value = current.copy(shapeBuilderEraseMode = intent.erase)
            }
            is EditorIntent.CommitShapeBuilder -> {
                val selected = current.layers.filter { it.id in current.selectedIds && it.groupId == null }
                if (selected.isEmpty() || intent.touchedRegionIds.isEmpty()) return
                val resultLayers = IllustratorGeometryEngine.commitShapeBuilderAction(
                    templateLayer = selected.last(),
                    regions = intent.regions,
                    touchedRegionIds = intent.touchedRegionIds,
                    isEraseMode = current.shapeBuilderEraseMode
                )
                saveUndoState(if (current.shapeBuilderEraseMode) "Shape Builder Erase" else "Shape Builder Merge")
                val selectedIdSet = selected.map { it.id }.toSet()
                val remaining = current.layers.filterNot { it.id in selectedIdSet || it.groupId in selectedIdSet } + resultLayers
                _state.value = current.copy(
                    layers = remaining,
                    selectedIds = resultLayers.map { it.id }.toSet(),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ToggleArtboardStrip -> {
                val synced = syncActiveArtboardSnapshot(current)
                _state.value = current.copy(
                    artboards = synced,
                    showArtboardStrip = !current.showArtboardStrip
                )
            }
            is EditorIntent.SwitchArtboard -> {
                val synced = syncActiveArtboardSnapshot(current)
                val targetIdx = intent.index.coerceIn(0, synced.lastIndex)
                if (targetIdx == current.activeArtboardIndex) return
                val targetPage = synced[targetIdx]
                undoRedoManager.reset("Switch to ${targetPage.name}")
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(targetPage.layers)
                _state.value = current.copy(
                    artboards = synced,
                    activeArtboardIndex = targetIdx,
                    layers = targetPage.layers,
                    selectedIds = emptySet(),
                    activeTool = resolveToolForSelection(current.activeTool, targetPage.layers, emptySet()),
                    artboardWidth = targetPage.width,
                    artboardHeight = targetPage.height,
                    artboardColor = targetPage.backgroundColor,
                    artboardBgType = targetPage.backgroundType,
                    artboardColorEnd = targetPage.backgroundColorEnd,
                    artboardGradientAngle = targetPage.gradientAngle,
                    artboardImageUri = targetPage.backgroundImageUri,
                    horizontalGuides = targetPage.horizontalGuides,
                    verticalGuides = targetPage.verticalGuides,
                    perspectiveEditMode = false,
                    bezierMaskEditMode = false,
                    gradientHandleEditMode = false,
                    cropEditMode = false,
                    marqueeSelectMode = false,
                    selectedPathNodeIndex = null,
                    canUndo = false,
                    canRedo = false,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    viewportFitTrigger = current.viewportFitTrigger + 1,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.AddArtboard -> {
                val synced = syncActiveArtboardSnapshot(current)
                val nextNum = synced.size + 1
                val newPage = ArtboardPage(
                    name = "Artboard $nextNum",
                    width = current.artboardWidth,
                    height = current.artboardHeight,
                    backgroundType = ArtboardBackgroundType.SOLID,
                    backgroundColor = 0xFFFFFFFF.toInt(),
                    backgroundColorEnd = current.artboardColorEnd,
                    gradientAngle = current.artboardGradientAngle,
                    layers = emptyList()
                )
                val updatedBoards = synced + newPage
                val newIdx = updatedBoards.lastIndex
                undoRedoManager.reset("New ${newPage.name}")
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(emptyList())
                _state.value = current.copy(
                    artboards = updatedBoards,
                    activeArtboardIndex = newIdx,
                    showArtboardStrip = true,
                    layers = emptyList(),
                    selectedIds = emptySet(),
                    artboardWidth = newPage.width,
                    artboardHeight = newPage.height,
                    artboardColor = newPage.backgroundColor,
                    artboardBgType = newPage.backgroundType,
                    artboardColorEnd = newPage.backgroundColorEnd,
                    artboardGradientAngle = newPage.gradientAngle,
                    artboardImageUri = null,
                    horizontalGuides = emptyList(),
                    verticalGuides = emptyList(),
                    canUndo = false,
                    canRedo = false,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    viewportFitTrigger = current.viewportFitTrigger + 1,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.DuplicateArtboard -> {
                val synced = syncActiveArtboardSnapshot(current)
                val srcIdx = intent.index.coerceIn(0, synced.lastIndex)
                val src = synced[srcIdx]
                val clonedLayers = src.layers.map { it.copy(id = UUID.randomUUID().toString()) }
                val dupPage = src.copy(
                    id = UUID.randomUUID().toString(),
                    name = "${src.name} Copy",
                    layers = clonedLayers
                )
                val updatedBoards = synced.toMutableList().apply { add(srcIdx + 1, dupPage) }
                val newIdx = srcIdx + 1
                undoRedoManager.reset("Duplicate ${src.name}")
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(clonedLayers)
                _state.value = current.copy(
                    artboards = updatedBoards,
                    activeArtboardIndex = newIdx,
                    showArtboardStrip = true,
                    layers = clonedLayers,
                    selectedIds = emptySet(),
                    artboardWidth = dupPage.width,
                    artboardHeight = dupPage.height,
                    artboardColor = dupPage.backgroundColor,
                    artboardBgType = dupPage.backgroundType,
                    artboardColorEnd = dupPage.backgroundColorEnd,
                    artboardGradientAngle = dupPage.gradientAngle,
                    artboardImageUri = dupPage.backgroundImageUri,
                    horizontalGuides = dupPage.horizontalGuides,
                    verticalGuides = dupPage.verticalGuides,
                    canUndo = false,
                    canRedo = false,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    viewportFitTrigger = current.viewportFitTrigger + 1,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.DeleteArtboard -> {
                val synced = syncActiveArtboardSnapshot(current)
                if (synced.size <= 1) return
                val delIdx = intent.index.coerceIn(0, synced.lastIndex)
                val remaining = synced.toMutableList().apply { removeAt(delIdx) }
                val nextIdx = (delIdx - 1).coerceIn(0, remaining.lastIndex)
                val nextPage = remaining[nextIdx]
                undoRedoManager.reset("Delete Artboard")
                val (timeline, activeIdx) = undoRedoManager.buildTimeline(nextPage.layers)
                _state.value = current.copy(
                    artboards = remaining,
                    activeArtboardIndex = nextIdx,
                    layers = nextPage.layers,
                    selectedIds = emptySet(),
                    artboardWidth = nextPage.width,
                    artboardHeight = nextPage.height,
                    artboardColor = nextPage.backgroundColor,
                    artboardBgType = nextPage.backgroundType,
                    artboardColorEnd = nextPage.backgroundColorEnd,
                    artboardGradientAngle = nextPage.gradientAngle,
                    artboardImageUri = nextPage.backgroundImageUri,
                    horizontalGuides = nextPage.horizontalGuides,
                    verticalGuides = nextPage.verticalGuides,
                    canUndo = false,
                    canRedo = false,
                    historyEntries = timeline,
                    historyIndex = activeIdx,
                    viewportFitTrigger = current.viewportFitTrigger + 1,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.UpdateArtboardPage -> {
                val synced = syncActiveArtboardSnapshot(current)
                val targetIdx = intent.index.coerceIn(0, synced.lastIndex)
                val existing = synced[targetIdx]
                val safeW = intent.width.coerceIn(64f, 8192f)
                val safeH = intent.height.coerceIn(64f, 8192f)
                val safeName = intent.name.trim().ifBlank { existing.name }
                val updatedPage = existing.copy(name = safeName, width = safeW, height = safeH)
                val updatedBoards = synced.toMutableList().apply { this[targetIdx] = updatedPage }
                val isEditingActive = targetIdx == current.activeArtboardIndex
                _state.value = current.copy(
                    artboards = updatedBoards,
                    artboardWidth = if (isEditingActive) safeW else current.artboardWidth,
                    artboardHeight = if (isEditingActive) safeH else current.artboardHeight,
                    viewportFitTrigger = if (isEditingActive) current.viewportFitTrigger + 1 else current.viewportFitTrigger,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.AddAdjustmentLayer -> {
                saveUndoState("Add Adjustment Layer")
                val adj = DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Adjustment Layer ${current.layers.count { it.type == LayerType.ADJUSTMENT } + 1}",
                    type = LayerType.ADJUSTMENT,
                    x = 0f,
                    y = 0f,
                    width = current.artboardWidth,
                    height = current.artboardHeight,
                    opacity = 1f,
                    tagColor = 0xFFAB47BC.toInt()
                )
                _state.value = current.copy(
                    layers = current.layers + adj,
                    selectedIds = setOf(adj.id),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ToggleSmartGuides -> {
                val next = !current.smartGuidesEnabled
                _state.value = current.copy(
                    smartGuidesEnabled = next,
                    activeSmartGuides = if (next) current.activeSmartGuides else emptyList(),
                    activeSpacingCallouts = if (next) current.activeSpacingCallouts else emptyList()
                )
            }
            is EditorIntent.UpdateSmartGuidesOverlay -> {
                _state.value = current.copy(
                    activeSmartGuides = intent.guides,
                    activeSpacingCallouts = intent.callouts
                )
            }
            is EditorIntent.ToggleMultiArtboardOverview -> {
                val synced = syncActiveArtboardSnapshot(current)
                _state.value = current.copy(
                    artboards = synced,
                    multiArtboardOverviewMode = !current.multiArtboardOverviewMode,
                    showArtboardStrip = true
                )
            }
            is EditorIntent.UpdateRetouchSettings -> {
                _state.value = current.copy(retouchSettings = intent.settings)
            }
            is EditorIntent.SetCloneSourcePoint -> {
                _state.value = current.copy(cloneSourcePoint = intent.point)
            }
            is EditorIntent.CommitRetouchedImage -> {
                saveUndoState(intent.actionLabel)
                val updated = current.layers.map { layer ->
                    if (layer.id == intent.layerId) layer.copy(imageAssetUri = intent.newImageUri) else layer
                }
                _state.value = current.copy(
                    layers = updated,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SetMagicWandSelection -> {
                _state.value = current.copy(
                    magicWandLayerId = intent.layerId,
                    magicWandMaskWidth = intent.maskWidth,
                    magicWandMaskHeight = intent.maskHeight,
                    magicWandMask = intent.mask,
                    magicWandContours = intent.contours
                )
            }
            is EditorIntent.ClearMagicWandSelection -> {
                _state.value = current.copy(
                    magicWandLayerId = null,
                    magicWandMaskWidth = 0,
                    magicWandMaskHeight = 0,
                    magicWandMask = null,
                    magicWandContours = emptyList()
                )
            }
            is EditorIntent.InvertMagicWandSelection -> {
                val mask = current.magicWandMask ?: return
                val inv = BooleanArray(mask.size) { !mask[it] }
                val contours = com.example.ui.canvas.ProRetouchEngine.extractContourPoints(
                    inv, current.magicWandMaskWidth, current.magicWandMaskHeight
                )
                _state.value = current.copy(
                    magicWandMask = inv,
                    magicWandContours = contours
                )
            }
            is EditorIntent.SelectWidthStop -> {
                _state.value = current.copy(selectedWidthStopIndex = intent.index)
            }
            is EditorIntent.UpsertWidthStop -> {
                if (intent.recordUndo) saveUndoState("Edit Stroke Width")
                val updated = current.layers.map { layer ->
                    if (layer.id == intent.layerId) {
                        val list = layer.customWidthStops.toMutableList()
                        val idx = intent.index
                        if (idx != null && idx in list.indices) {
                            list[idx] = WidthStop(intent.t.coerceIn(0f, 1f), intent.multiplier.coerceIn(0.1f, 4f))
                        } else {
                            list.add(WidthStop(intent.t.coerceIn(0f, 1f), intent.multiplier.coerceIn(0.1f, 4f)))
                        }
                        layer.copy(
                            strokeWidth = if (layer.strokeWidth <= 0f) 6f else layer.strokeWidth,
                            customWidthStops = list.sortedBy { it.t }
                        )
                    } else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ResetWidthStops -> {
                saveUndoState("Reset Variable Widths")
                val updated = current.layers.map { layer ->
                    if (layer.id == intent.layerId) layer.copy(customWidthStops = emptyList()) else layer
                }
                _state.value = current.copy(layers = updated, selectedWidthStopIndex = null, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.SelectMeshNode -> {
                _state.value = current.copy(selectedMeshNodeIndex = intent.index.coerceAtLeast(0))
            }
            is EditorIntent.UpdateMeshNodePosition -> {
                if (intent.recordUndo) saveUndoState("Move Mesh Node")
                val updated = current.layers.map { layer ->
                    if (layer.id == intent.layerId) {
                        val mesh = layer.meshGradient ?: MeshGradientData()
                        val idx = intent.nodeIndex.coerceIn(0, mesh.points.lastIndex)
                        val pts = mesh.points.toMutableList()
                        pts[idx] = pts[idx].copy(u = intent.u.coerceIn(0f, 1f), v = intent.v.coerceIn(0f, 1f))
                        layer.copy(fillType = FillType.MESH_GRADIENT, meshGradient = mesh.copy(points = pts))
                    } else layer
                }
                _state.value = current.copy(layers = updated, selectedMeshNodeIndex = intent.nodeIndex, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.SetLayerSearchQuery -> {
                _state.value = current.copy(layerSearchQuery = intent.query)
            }
            is EditorIntent.SetLayerTypeFilter -> {
                _state.value = current.copy(layerTypeFilter = intent.filter)
            }
            is EditorIntent.SetLayerTagColor -> {
                saveUndoState("Set Layer Tag")
                val updated = current.layers.map { layer ->
                    if (layer.id == intent.layerId) layer.copy(tagColor = intent.tagColor) else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            else -> processErgonomicsAndGeneratorIntent(intent, current)
        }
    }

    private fun processErgonomicsAndGeneratorIntent(intent: EditorIntent, current: EditorState) {
        when (intent) {
            is EditorIntent.ReorderLayer -> {
                val srcLayer = current.layers.find { it.id == intent.layerId } ?: return
                saveUndoState("Reorder Layer")
                val targetGroupId = intent.targetGroupId?.takeIf { gid ->
                    gid != srcLayer.id &&
                        !(srcLayer.isGroup || srcLayer.type == LayerType.GROUP) &&
                        current.layers.any { it.id == gid && (it.isGroup || it.type == LayerType.GROUP) }
                }

                if (targetGroupId != null && srcLayer.groupId != targetGroupId) {
                    val targetGroup = current.layers.find { it.id == targetGroupId } ?: return
                    val oldGroup = srcLayer.groupId?.let { gid -> current.layers.find { it.id == gid } }
                    val absX = srcLayer.x + (oldGroup?.x ?: 0f)
                    val absY = srcLayer.y + (oldGroup?.y ?: 0f)
                    val moved = srcLayer.copy(
                        groupId = targetGroupId,
                        x = absX - targetGroup.x,
                        y = absY - targetGroup.y
                    )
                    val updated = current.layers.map { l ->
                        when (l.id) {
                            moved.id -> moved
                            targetGroupId -> l.copy(childIds = (l.childIds + moved.id).distinct())
                            oldGroup?.id -> l.copy(childIds = l.childIds.filterNot { it == moved.id })
                            else -> l
                        }
                    }
                    _state.value = current.copy(layers = updated, isSaved = false)
                    triggerAutoSave()
                    return
                }

                // Reorder top-level layers (targetIndex is in bottom-to-top storage order of top-level layers)
                val oldGroup = srcLayer.groupId?.let { gid -> current.layers.find { it.id == gid } }
                val ungroupedSrc = if (oldGroup != null) {
                    srcLayer.copy(groupId = null, x = srcLayer.x + oldGroup.x, y = srcLayer.y + oldGroup.y)
                } else srcLayer

                val nonTopChildren = current.layers.filter { it.groupId != null && it.id != srcLayer.id }
                val topOthers = current.layers
                    .filter { it.groupId == null && it.id != srcLayer.id }
                    .map { l ->
                        if (oldGroup != null && l.id == oldGroup.id) {
                            l.copy(childIds = l.childIds.filterNot { it == srcLayer.id })
                        } else l
                    }
                    .toMutableList()
                val clampedIdx = intent.targetIndex.coerceIn(0, topOthers.size)
                topOthers.add(clampedIdx, ungroupedSrc)
                val rebuilt = nonTopChildren + topOthers
                _state.value = current.copy(layers = rebuilt, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ConvertTextToOutlines -> {
                val target = current.layers.find { it.id == intent.layerId && it.type == LayerType.TEXT } ?: return
                val outlined = TextToOutlinesEngine.convertTextLayerToOutlines(getApplication(), target) ?: return
                saveUndoState("Text to Outlines")
                val updated = current.layers.map { if (it.id == target.id) outlined else it }
                _state.value = current.copy(
                    layers = updated,
                    selectedIds = setOf(outlined.id),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.UpdateArtboardFrameDuration -> {
                val synced = syncActiveArtboardSnapshot(current)
                val idx = intent.artboardIndex.coerceIn(0, synced.lastIndex)
                val clamped = intent.durationMs.coerceIn(100, 3000)
                val updatedBoards = synced.toMutableList().apply {
                    this[idx] = this[idx].copy(frameDurationMs = clamped)
                }
                _state.value = current.copy(artboards = updatedBoards, isSaved = false)
                triggerAutoSave()
            }
            else -> processPrecisionAndCompositingIntent(intent, current)
        }
    }

    private fun processPrecisionAndCompositingIntent(intent: EditorIntent, current: EditorState) {
        when (intent) {
            is EditorIntent.SetPerspectiveGridMode -> {
                _state.value = current.copy(perspectiveGridMode = intent.mode)
            }
            is EditorIntent.SetLassoMode -> {
                _state.value = current.copy(lassoMode = intent.mode)
            }
            is EditorIntent.ToggleBeforeAfterSplit -> {
                _state.value = current.copy(beforeAfterSplitEnabled = !current.beforeAfterSplitEnabled)
            }
            is EditorIntent.SetBeforeAfterSplitRatio -> {
                _state.value = current.copy(beforeAfterSplitRatio = intent.ratio.coerceIn(0.05f, 0.95f))
            }
            is EditorIntent.SetLassoSelection -> {
                _state.value = current.copy(
                    magicWandLayerId = intent.layerId,
                    magicWandMaskWidth = intent.maskWidth,
                    magicWandMaskHeight = intent.maskHeight,
                    magicWandMask = intent.mask,
                    magicWandContours = intent.contours,
                    lastSelectionPolygon = intent.polygonNorm
                )
            }
            is EditorIntent.ConvertSelectionToLayerMask -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                val rawPoly = if (current.lastSelectionPolygon.size >= 3) {
                    current.lastSelectionPolygon
                } else if (current.magicWandContours.size >= 6) {
                    val step = (current.magicWandContours.size / 24).coerceAtLeast(1)
                    current.magicWandContours.filterIndexed { i, _ -> i % step == 0 }
                } else {
                    return
                }
                val maskNodes = rawPoly.mapIndexed { idx, (nx, ny) ->
                    val lx = (nx.coerceIn(0f, 1f) * target.width)
                    val ly = (ny.coerceIn(0f, 1f) * target.height)
                    PathShapeNode(
                        x = lx,
                        y = ly,
                        cp1x = lx,
                        cp1y = ly,
                        cp2x = lx,
                        cp2y = ly,
                        isSmooth = false,
                        isMoveTo = idx == 0
                    )
                }
                saveUndoState("Selection to Layer Mask")
                val updated = current.layers.map { layer ->
                    if (layer.id == target.id) {
                        layer.copy(
                            bezierMaskEnabled = true,
                            bezierMaskNodes = maskNodes
                        )
                    } else layer
                }
                _state.value = current.copy(
                    layers = updated,
                    magicWandLayerId = null,
                    magicWandMask = null,
                    magicWandContours = emptyList(),
                    lastSelectionPolygon = emptyList(),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.AttachTextToPath -> {
                val textLayer = current.layers.find { it.id == intent.textLayerId && it.type == LayerType.TEXT && !it.locked } ?: return
                saveUndoState(if (intent.pathLayerId != null) "Attach Text to Path" else "Detach Text from Path")
                val updated = current.layers.map { layer ->
                    if (layer.id == textLayer.id) {
                        layer.copy(
                            textPathLayerId = intent.pathLayerId,
                            textPathPreset = if (intent.pathLayerId != null) TextPathPreset.NONE else layer.textPathPreset
                        )
                    } else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ApplyScaledLayersBatch -> {
                if (intent.updatedLayers.isEmpty()) return
                if (intent.saveUndo) {
                    val snapshotBefore = intent.preDragLayers ?: current.layers
                    undoRedoManager.pushState(snapshotBefore, "Resize Layer")
                }
                val updatesById = intent.updatedLayers.associateBy { it.id }
                val nextLayers = current.layers.map { existing -> updatesById[existing.id] ?: existing }
                _state.value = current.copy(
                    layers = nextLayers,
                    isSaved = false,
                    canUndo = undoRedoManager.canUndo(),
                    canRedo = if (intent.saveUndo) false else current.canRedo
                )
                if (intent.saveUndo) {
                    triggerAutoSave()
                }
            }
            is EditorIntent.ResizeLayerDimensions -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                saveUndoState("Resize Layer")
                val scaledById = com.example.ui.canvas.LayerScaleEngine.resizeLayerToDimensions(
                    rootLayer = target,
                    allLayers = current.layers,
                    targetWidth = intent.targetWidth,
                    targetHeight = intent.targetHeight,
                    anchorCenter = intent.anchorCenter
                ).associateBy { it.id }
                val nextLayers = current.layers.map { existing -> scaledById[existing.id] ?: existing }
                _state.value = current.copy(
                    layers = nextLayers,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SetIntertwineInputMode -> {
                _state.value = current.copy(intertwineInputMode = intent.mode)
            }
            is EditorIntent.SetIntertwineZoneRadius -> {
                _state.value = current.copy(intertwineZoneRadius = intent.radius.coerceIn(12f, 240f))
            }
            is EditorIntent.AddIntertwineTapZone -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                saveUndoState("Weave Overlap Zone")
                val existingIdx = target.intertwineZones.indexOfFirst { z ->
                    z.lassoPoints.isEmpty() &&
                        kotlin.math.hypot(z.centerX - intent.artboardX, z.centerY - intent.artboardY) <= kotlin.math.max(z.radius, 24f)
                }
                val resolvedTargetOverId = intent.targetOverLayerId ?: run {
                    val abArea = (current.artboardWidth * current.artboardHeight).coerceAtLeast(1f)
                    val tapX = intent.artboardX
                    val tapY = intent.artboardY
                    current.layers
                        .filter { other ->
                            other.id != target.id &&
                                other.visible &&
                                other.groupId == target.groupId &&
                                other.type != LayerType.ADJUSTMENT &&
                                !(other.type == LayerType.RECTANGLE && other.width * other.height >= abArea * 0.80f)
                        }
                        .filter { other ->
                            com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine
                                .computeLayerExpandedArtboardRect(other)
                                .contains(tapX, tapY)
                        }
                        .minByOrNull { other -> other.width * other.height }
                        ?.id
                }
                val nextZones = if (existingIdx >= 0) {
                    target.intertwineZones.toMutableList().apply { removeAt(existingIdx) }
                } else {
                    target.intertwineZones + IntertwineWeaveZone(
                        centerX = intent.artboardX,
                        centerY = intent.artboardY,
                        radius = intent.radius.coerceIn(12f, 240f),
                        invertOrder = true,
                        targetOverLayerId = resolvedTargetOverId
                    )
                }
                val updated = current.layers.map { layer ->
                    if (layer.id == target.id) {
                        layer.updateProStyle { copy(intertwineZones = nextZones) }
                    } else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.AddIntertwineLassoZone -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                if (intent.lassoPointsArtboard.size < 3) return
                saveUndoState("Lasso Intertwine Weave")
                var sumX = 0f
                var sumY = 0f
                for ((px, py) in intent.lassoPointsArtboard) {
                    sumX += px
                    sumY += py
                }
                val cx = sumX / intent.lassoPointsArtboard.size
                val cy = sumY / intent.lassoPointsArtboard.size
                var maxR = 24f
                for ((px, py) in intent.lassoPointsArtboard) {
                    val d = kotlin.math.hypot(px - cx, py - cy)
                    if (d > maxR) maxR = d
                }
                val resolvedTargetOverId = intent.targetOverLayerId ?: run {
                    val abArea = (current.artboardWidth * current.artboardHeight).coerceAtLeast(1f)
                    current.layers
                        .filter { other ->
                            other.id != target.id &&
                                other.visible &&
                                other.groupId == target.groupId &&
                                other.type != LayerType.ADJUSTMENT &&
                                !(other.type == LayerType.RECTANGLE && other.width * other.height >= abArea * 0.80f)
                        }
                        .filter { other ->
                            com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine
                                .computeLayerExpandedArtboardRect(other)
                                .contains(cx, cy)
                        }
                        .minByOrNull { other -> other.width * other.height }
                        ?.id
                }
                val newZone = IntertwineWeaveZone(
                    centerX = cx,
                    centerY = cy,
                    radius = maxR.coerceIn(12f, 400f),
                    lassoPoints = intent.lassoPointsArtboard,
                    invertOrder = true,
                    targetOverLayerId = resolvedTargetOverId
                )
                val updated = current.layers.map { layer ->
                    if (layer.id == target.id) {
                        layer.updateProStyle { copy(intertwineZones = intertwineZones + newZone) }
                    } else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.AutoIntertwineSelectedLayers -> {
                val visibleLayers = current.layers.filter { it.visible && it.type != LayerType.ADJUSTMENT }
                val selectedVisible = visibleLayers.filter { it.id in current.selectedIds }
                if (selectedVisible.isEmpty()) return

                val abArea = (current.artboardWidth * current.artboardHeight).coerceAtLeast(1f)
                val pair: Pair<DesignLayer, DesignLayer> = if (selectedVisible.size >= 2) {
                    val idxA = current.layers.indexOfFirst { it.id == selectedVisible.first().id }
                    val idxB = current.layers.indexOfFirst { it.id == selectedVisible.last().id }
                    if (idxA <= idxB) selectedVisible.first() to selectedVisible.last() else selectedVisible.last() to selectedVisible.first()
                } else {
                    val sel = selectedVisible.first()
                    val selRect = com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine.computeLayerExpandedArtboardRect(sel)
                    val nonBgSiblings = visibleLayers.filter { other ->
                        other.id != sel.id &&
                            other.groupId == sel.groupId &&
                            !(other.type == LayerType.RECTANGLE && other.width * other.height >= abArea * 0.80f)
                    }
                    val overlappingOther = nonBgSiblings.lastOrNull { other ->
                        android.graphics.RectF.intersects(
                            selRect,
                            com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine.computeLayerExpandedArtboardRect(other)
                        )
                    } ?: nonBgSiblings.lastOrNull() ?: visibleLayers.lastOrNull { it.id != sel.id && it.groupId == sel.groupId } ?: return
                    val idxSel = current.layers.indexOfFirst { it.id == sel.id }
                    val idxOther = current.layers.indexOfFirst { it.id == overlappingOther.id }
                    if (idxSel < idxOther) sel to overlappingOther else overlappingOther to sel
                }

                val (lowerLayer, upperLayer) = pair
                saveUndoState("Auto-Weave Overlap")
                val centers = com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine.findAutoOverlapCenters(lowerLayer, upperLayer)
                val addedZones = centers.map { (cx, cy) ->
                    IntertwineWeaveZone(
                        centerX = cx,
                        centerY = cy,
                        radius = intent.radius.coerceIn(16f, 240f),
                        invertOrder = true,
                        targetOverLayerId = upperLayer.id
                    )
                }
                val updated = current.layers.map { layer ->
                    if (layer.id == lowerLayer.id) {
                        layer.updateProStyle { copy(intertwineZones = intertwineZones + addedZones) }
                    } else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ClearIntertwineZones -> {
                val targetIds = if (current.selectedIds.isNotEmpty()) {
                    current.selectedIds + intent.layerId
                } else {
                    setOf(intent.layerId)
                }
                saveUndoState("Clear Intertwine Zones")
                val updated = current.layers.map { layer ->
                    if (layer.id in targetIds) {
                        layer.updateProStyle { copy(intertwineZones = emptyList()) }
                    } else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.ApplyPerspectiveMockupPreset -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                saveUndoState("Apply Perspective Mockup")
                val transformed = com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine.applyMockupPreset(target, intent.preset)
                val updated = current.layers.map { layer ->
                    if (layer.id == target.id) transformed else layer
                }
                _state.value = current.copy(layers = updated, isSaved = false)
                triggerAutoSave()
            }
            is EditorIntent.TraceImageLayerToVector -> {
                val targetIdx = current.layers.indexOfFirst { it.id == intent.layerId }
                if (targetIdx < 0) return
                val target = current.layers[targetIdx]
                val loadedBmp = com.example.ui.canvas.loadLayerBitmapForRetouch(getApplication(), target.imageAssetUri, maxDim = 512)
                    ?: run {
                        val rw = target.width.toInt().coerceIn(32, 512)
                        val rh = target.height.toInt().coerceIn(32, 512)
                        val fallbackBmp = android.graphics.Bitmap.createBitmap(rw, rh, android.graphics.Bitmap.Config.ARGB_8888)
                        val c = android.graphics.Canvas(fallbackBmp)
                        c.translate(-target.x, -target.y)
                        com.example.ui.canvas.VectorDrawingEngine(getApplication()).render(
                            canvas = c,
                            layers = listOf(target.copy(rotation = 0f, scaleX = 1f, scaleY = 1f)),
                            selectedIds = emptySet(),
                            canvasZoom = 1f,
                            activeToolType = ToolType.SELECT,
                            gpuShadersEnabled = false
                        )
                        fallbackBmp
                    }

                val tracedLayers = com.example.ui.canvas.EnvelopeWarpAndPerspectiveEngine.traceBitmapToVectorLayers(
                    source = loadedBmp,
                    targetX = target.x,
                    targetY = target.y,
                    targetWidth = target.width,
                    targetHeight = target.height,
                    colorCount = intent.colorCount,
                    smoothing = intent.smoothing,
                    cornerThreshold = intent.cornerThreshold,
                    ignoreWhiteBackground = intent.ignoreWhite,
                    baseLayerName = "${target.name} Trace"
                )
                if (tracedLayers.isEmpty()) return
                saveUndoState("Image Trace to Vector")
                val nextLayers = current.layers.toMutableList()
                if (intent.hideOriginalImage) {
                    nextLayers[targetIdx] = target.copy(visible = false)
                }
                nextLayers.addAll((targetIdx + 1).coerceAtMost(nextLayers.size), tracedLayers)
                _state.value = current.copy(
                    layers = nextLayers,
                    selectedIds = setOf(tracedLayers.first().id),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SetPuppetWarpEditMode -> {
                val target = current.layers.find { it.id == current.selectedIds.firstOrNull() && !it.locked }
                if (intent.enabled && target != null && target.puppetPins.isEmpty()) {
                    saveUndoState("Init Puppet Warp Rig")
                    val defaultPins = PuppetWarpPin.defaultRig4CornersAndCenter()
                    val updated = current.layers.map { l ->
                        if (l.id == target.id) l.updateProStyle { copy(puppetPins = defaultPins) } else l
                    }
                    _state.value = current.copy(
                        layers = updated,
                        puppetWarpEditMode = true,
                        selectedPuppetPinId = defaultPins.last().id,
                        perspectiveEditMode = false,
                        gradientHandleEditMode = false,
                        freeformGradientEditMode = false,
                        cropEditMode = false,
                        isSaved = false
                    )
                    triggerAutoSave()
                } else {
                    _state.value = current.copy(
                        puppetWarpEditMode = intent.enabled,
                        selectedPuppetPinId = if (intent.enabled) (target?.puppetPins?.firstOrNull()?.id) else null,
                        perspectiveEditMode = if (intent.enabled) false else current.perspectiveEditMode,
                        gradientHandleEditMode = if (intent.enabled) false else current.gradientHandleEditMode,
                        freeformGradientEditMode = if (intent.enabled) false else current.freeformGradientEditMode,
                        cropEditMode = if (intent.enabled) false else current.cropEditMode
                    )
                }
            }
            is EditorIntent.SelectPuppetWarpPin -> {
                _state.value = current.copy(selectedPuppetPinId = intent.pinId)
            }
            is EditorIntent.AddPuppetWarpPin -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                saveUndoState("Add Puppet Pin")
                val u = intent.u.coerceIn(-0.5f, 1.5f)
                val v = intent.v.coerceIn(-0.5f, 1.5f)
                val newPin = PuppetWarpPin(
                    id = intent.pinId ?: "pin_${UUID.randomUUID().toString().take(8)}",
                    originU = u,
                    originV = v,
                    currentU = u,
                    currentV = v
                )
                val updated = current.layers.map { l ->
                    if (l.id == target.id) l.updateProStyle { copy(puppetPins = puppetPins + newPin) } else l
                }
                _state.value = current.copy(
                    layers = updated,
                    selectedPuppetPinId = newPin.id,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.UpdatePuppetWarpPin -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                if (intent.saveUndo) {
                    saveUndoState("Move Puppet Pin")
                }
                val u = intent.currentU.coerceIn(-1.5f, 2.5f)
                val v = intent.currentV.coerceIn(-1.5f, 2.5f)
                val nextPins = target.puppetPins.map { pin ->
                    if (pin.id == intent.pinId) pin.copy(currentU = u, currentV = v) else pin
                }
                val updated = current.layers.map { l ->
                    if (l.id == target.id) l.updateProStyle { copy(puppetPins = nextPins) } else l
                }
                _state.value = current.copy(
                    layers = updated,
                    selectedPuppetPinId = intent.pinId,
                    isSaved = false
                )
                if (intent.saveUndo) triggerAutoSave()
            }
            is EditorIntent.DeleteSelectedPuppetWarpPin -> {
                val selId = current.selectedPuppetPinId ?: return
                val target = current.layers.find { it.id == current.selectedIds.firstOrNull() && !it.locked } ?: return
                saveUndoState("Delete Puppet Pin")
                val nextPins = target.puppetPins.filterNot { it.id == selId }
                val updated = current.layers.map { l ->
                    if (l.id == target.id) l.updateProStyle { copy(puppetPins = nextPins) } else l
                }
                _state.value = current.copy(
                    layers = updated,
                    selectedPuppetPinId = nextPins.firstOrNull()?.id,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ResetPuppetWarpPins -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                saveUndoState("Reset Puppet Warp")
                val nextPins = if (intent.clearAll) {
                    emptyList()
                } else {
                    target.puppetPins.map { it.copy(currentU = it.originU, currentV = it.originV) }
                }
                val updated = current.layers.map { l ->
                    if (l.id == target.id) l.updateProStyle { copy(puppetPins = nextPins) } else l
                }
                _state.value = current.copy(
                    layers = updated,
                    puppetWarpEditMode = if (intent.clearAll) false else current.puppetWarpEditMode,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SetFreeformGradientEditMode -> {
                val target = current.layers.find { it.id == current.selectedIds.firstOrNull() && !it.locked }
                if (intent.enabled && target != null) {
                    val needsSeed = target.freeformPins.isEmpty() || !target.freeformGradientEnabled
                    if (needsSeed) {
                        saveUndoState("Enable Freeform Gradient")
                        val seededPins = if (target.freeformPins.isEmpty()) FreeformGradientPin.defaultQuadPins() else target.freeformPins
                        val updated = current.layers.map { l ->
                            if (l.id == target.id) {
                                l.copy(fillEnabled = true).updateProStyle {
                                    copy(freeformGradientEnabled = true, freeformPins = seededPins)
                                }
                            } else l
                        }
                        _state.value = current.copy(
                            layers = updated,
                            freeformGradientEditMode = true,
                            selectedFreeformPinIndex = 0,
                            puppetWarpEditMode = false,
                            perspectiveEditMode = false,
                            cropEditMode = false,
                            isSaved = false
                        )
                        triggerAutoSave()
                        return
                    }
                }
                _state.value = current.copy(
                    freeformGradientEditMode = intent.enabled,
                    puppetWarpEditMode = if (intent.enabled) false else current.puppetWarpEditMode,
                    perspectiveEditMode = if (intent.enabled) false else current.perspectiveEditMode,
                    cropEditMode = if (intent.enabled) false else current.cropEditMode
                )
            }
            is EditorIntent.SelectFreeformGradientPin -> {
                _state.value = current.copy(selectedFreeformPinIndex = intent.index.coerceAtLeast(0))
            }
            is EditorIntent.AddFreeformGradientPin -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                saveUndoState("Add Freeform Color Pin")
                val basePins = if (target.freeformPins.isEmpty()) FreeformGradientPin.defaultQuadPins() else target.freeformPins
                val newPin = FreeformGradientPin(
                    u = intent.u.coerceIn(0f, 1f),
                    v = intent.v.coerceIn(0f, 1f),
                    colorArgb = intent.colorArgb,
                    spread = 1f
                )
                val nextPins = basePins + newPin
                val updated = current.layers.map { l ->
                    if (l.id == target.id) {
                        l.copy(fillEnabled = true).updateProStyle {
                            copy(freeformGradientEnabled = true, freeformPins = nextPins)
                        }
                    } else l
                }
                _state.value = current.copy(
                    layers = updated,
                    selectedFreeformPinIndex = nextPins.lastIndex,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.UpdateFreeformGradientPinPosition -> {
                val target = current.layers.find { it.id == intent.layerId && !it.locked } ?: return
                val basePins = if (target.freeformPins.isEmpty()) FreeformGradientPin.defaultQuadPins() else target.freeformPins
                if (intent.index !in basePins.indices) return
                if (intent.saveUndo) saveUndoState("Move Freeform Color Pin")
                val nextPins = basePins.toMutableList()
                nextPins[intent.index] = nextPins[intent.index].copy(
                    u = intent.u.coerceIn(-0.25f, 1.25f),
                    v = intent.v.coerceIn(-0.25f, 1.25f)
                )
                val updated = current.layers.map { l ->
                    if (l.id == target.id) l.updateProStyle { copy(freeformPins = nextPins) } else l
                }
                _state.value = current.copy(
                    layers = updated,
                    selectedFreeformPinIndex = intent.index,
                    isSaved = false
                )
                if (intent.saveUndo) triggerAutoSave()
            }
            is EditorIntent.DeleteSelectedFreeformGradientPin -> {
                val target = current.layers.find { it.id == current.selectedIds.firstOrNull() && !it.locked } ?: return
                if (target.freeformPins.size <= 2) return
                val idx = current.selectedFreeformPinIndex.coerceIn(0, target.freeformPins.lastIndex)
                saveUndoState("Delete Freeform Color Pin")
                val nextPins = target.freeformPins.toMutableList().apply { removeAt(idx) }
                val updated = current.layers.map { l ->
                    if (l.id == target.id) l.updateProStyle { copy(freeformPins = nextPins) } else l
                }
                _state.value = current.copy(
                    layers = updated,
                    selectedFreeformPinIndex = (idx - 1).coerceAtLeast(0),
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.CreateOrUpdateLiveBooleanGroup -> {
                val selectedLayers = current.layers.filter { it.id in current.selectedIds }
                if (selectedLayers.size == 1 && (selectedLayers.first().type == LayerType.GROUP || selectedLayers.first().isGroup)) {
                    val grp = selectedLayers.first()
                    saveUndoState("Update Live Boolean Mode")
                    val updated = current.layers.map { l ->
                        if (l.id == grp.id) {
                            l.updateProStyle { copy(liveBooleanOp = intent.op) }
                        } else l
                    }
                    _state.value = current.copy(layers = updated, isSaved = false)
                    triggerAutoSave()
                } else if (selectedLayers.size >= 2) {
                    saveUndoState("Create Live Boolean Group")
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE
                    var maxY = -Float.MAX_VALUE
                    for (l in selectedLayers) {
                        minX = minOf(minX, l.x)
                        minY = minOf(minY, l.y)
                        maxX = maxOf(maxX, l.x + l.width)
                        maxY = maxOf(maxY, l.y + l.height)
                    }
                    val firstLayer = selectedLayers.first()
                    val groupId = UUID.randomUUID().toString()
                    val liveGroup = DesignLayer(
                        id = groupId,
                        name = "Live ${intent.op.label}",
                        type = LayerType.GROUP,
                        isGroup = true,
                        x = minX,
                        y = minY,
                        width = (maxX - minX).coerceAtLeast(20f),
                        height = (maxY - minY).coerceAtLeast(20f),
                        fillColor = firstLayer.fillColor,
                        fillType = firstLayer.fillType,
                        fillColorEnd = firstLayer.fillColorEnd,
                        strokeColor = firstLayer.strokeColor,
                        strokeWidth = firstLayer.strokeWidth,
                        fillEnabled = firstLayer.fillEnabled,
                        opacity = firstLayer.opacity,
                        childIds = selectedLayers.map { it.id }
                    ).updateProStyle { copy(liveBooleanOp = intent.op) }

                    val updatedLayers = current.layers.map { layer ->
                        if (layer.id in current.selectedIds) {
                            layer.copy(
                                groupId = groupId,
                                x = layer.x - minX,
                                y = layer.y - minY
                            )
                        } else layer
                    }.toMutableList()
                    updatedLayers.add(liveGroup)
                    _state.value = current.copy(
                        layers = updatedLayers,
                        selectedIds = setOf(groupId),
                        isSaved = false
                    )
                    triggerAutoSave()
                }
            }
            is EditorIntent.ExpandToEditablePath -> {
                val targetId = intent.layerId ?: current.selectedIds.firstOrNull() ?: return
                val target = current.layers.find { it.id == targetId && !it.locked } ?: return
                val baked = IllustratorGeometryEngine.expandLayerOrBooleanGroupToEditablePath(
                    targetLayer = target,
                    allLayers = current.layers
                ) ?: return
                saveUndoState("Expand to Editable Path")
                val updatedLayers = if (target.isGroup || target.type == LayerType.GROUP) {
                    val childSet = current.layers.filter { it.groupId == target.id }.map { it.id }.toSet()
                    current.layers.filterNot { it.id in childSet }.map { l ->
                        if (l.id == target.id) baked.copy(id = target.id) else l
                    }
                } else {
                    current.layers.map { l ->
                        if (l.id == target.id) baked.copy(id = target.id) else l
                    }
                }
                _state.value = current.copy(
                    layers = updatedLayers,
                    selectedIds = setOf(target.id),
                    puppetWarpEditMode = false,
                    perspectiveEditMode = false,
                    isSaved = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SaveCustomBrush -> {
                val updated = listOf(intent.preset) + current.customBrushes.filterNot { it.id == intent.preset.id }
                _state.value = current.copy(customBrushes = updated)
                viewModelScope.launch(Dispatchers.IO) {
                    repository.saveCustomBrush(intent.preset)
                }
            }
            is EditorIntent.DeleteCustomBrush -> {
                val updated = current.customBrushes.filterNot { it.id == intent.id }
                _state.value = current.copy(
                    customBrushes = updated,
                    activeCustomBrushId = if (current.activeCustomBrushId == intent.id) null else current.activeCustomBrushId
                )
                viewModelScope.launch(Dispatchers.IO) {
                    repository.deleteCustomBrush(intent.id)
                }
            }
            is EditorIntent.SetActiveCustomBrush -> {
                val activePreset = intent.id?.let { id -> current.customBrushes.find { it.id == id } }
                val nextDrawSettings = if (activePreset != null) {
                    current.proDrawSettings.copy(smoothing = activePreset.strokeSmoothing.coerceIn(0f, 1f))
                } else {
                    current.proDrawSettings
                }
                _state.value = current.copy(
                    activeCustomBrushId = intent.id,
                    activeTool = if (intent.switchToPencil && intent.id != null) ToolType.PENCIL else current.activeTool,
                    proDrawSettings = nextDrawSettings
                )
            }
            is EditorIntent.ApplyCustomBrushToSelected -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Apply Brush: ${intent.preset.name}")
                val updatedLayers = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        intent.preset.applyToLayer(layer)
                    } else layer
                }
                _state.value = current.copy(
                    layers = updatedLayers,
                    activeCustomBrushId = intent.preset.id,
                    proDrawSettings = current.proDrawSettings.copy(smoothing = intent.preset.strokeSmoothing.coerceIn(0f, 1f)),
                    isSaved = false,
                    canUndo = true,
                    canRedo = false
                )
                triggerAutoSave()
            }
            is EditorIntent.SaveCustomPattern -> {
                val updated = listOf(intent.preset) + current.customPatterns.filterNot { it.id == intent.preset.id }
                _state.value = current.copy(customPatterns = updated)
                viewModelScope.launch(Dispatchers.IO) {
                    repository.saveCustomPattern(intent.preset)
                }
            }
            is EditorIntent.DeleteCustomPattern -> {
                val updated = current.customPatterns.filterNot { it.id == intent.id }
                _state.value = current.copy(customPatterns = updated)
                viewModelScope.launch(Dispatchers.IO) {
                    repository.deleteCustomPattern(intent.id)
                }
            }
            is EditorIntent.ApplyCustomPatternToSelected -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Apply Pattern: ${intent.preset.name}")
                val updatedLayers = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        intent.preset.applyAsFillToLayer(layer)
                    } else layer
                }
                _state.value = current.copy(
                    layers = updatedLayers,
                    isSaved = false,
                    canUndo = true,
                    canRedo = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ApplyCustomPatternToCanvas -> {
                saveUndoState("Apply Pattern Backdrop: ${intent.preset.name}")
                val baseBackdrop = DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Pattern: ${intent.preset.name}",
                    type = LayerType.RECTANGLE,
                    x = 0f,
                    y = 0f,
                    width = current.artboardWidth,
                    height = current.artboardHeight,
                    fillColor = if (intent.preset.backgroundColor != 0) intent.preset.backgroundColor else 0xFFFFFFFF.toInt(),
                    strokeWidth = 0f
                )
                val styledBackdrop = intent.preset.applyAsFillToLayer(baseBackdrop)
                val updatedLayers = listOf(styledBackdrop) + current.layers
                _state.value = current.copy(
                    layers = updatedLayers,
                    selectedIds = setOf(styledBackdrop.id),
                    isSaved = false,
                    canUndo = true,
                    canRedo = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ClearCustomPatternFromSelected -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Clear Pattern Fill")
                val updatedLayers = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        layer.updateProStyle { copy(customPatternEnabled = false, customPatternId = null) }
                    } else layer
                }
                _state.value = current.copy(
                    layers = updatedLayers,
                    isSaved = false,
                    canUndo = true,
                    canRedo = false
                )
                triggerAutoSave()
            }
            is EditorIntent.ClearCustomBrushFromSelected -> {
                if (current.selectedIds.isEmpty()) return
                saveUndoState("Clear Custom Brush")
                val updatedLayers = current.layers.map { layer ->
                    if (layer.id in current.selectedIds && !layer.locked) {
                        layer.updateProStyle {
                            copy(
                                vectorBrushMode = VectorBrushMode.NONE,
                                customBrushId = null,
                                vectorBrushStampPath = null
                            )
                        }
                    } else layer
                }
                _state.value = current.copy(
                    layers = updatedLayers,
                    isSaved = false,
                    canUndo = true,
                    canRedo = false
                )
                triggerAutoSave()
            }
            else -> Unit
        }
    }

    fun getSyncedArtboards(): List<ArtboardPage> = syncActiveArtboardSnapshot(_state.value)

    private fun syncActiveArtboardSnapshot(current: EditorState): List<ArtboardPage> {
        val baseList = if (current.artboards.isEmpty()) listOf(ArtboardPage()) else current.artboards
        val idx = current.activeArtboardIndex.coerceIn(0, baseList.lastIndex)
        val existing = baseList[idx]
        val updatedActive = existing.copy(
            width = current.artboardWidth,
            height = current.artboardHeight,
            backgroundType = current.artboardBgType,
            backgroundColor = current.artboardColor,
            backgroundColorEnd = current.artboardColorEnd,
            gradientAngle = current.artboardGradientAngle,
            backgroundImageUri = current.artboardImageUri,
            horizontalGuides = current.horizontalGuides,
            verticalGuides = current.verticalGuides,
            layers = current.layers
        )
        return baseList.toMutableList().apply { this[idx] = updatedActive }
    }

    private fun persistGlobalSwatches(projectId: String, list: List<GlobalSwatch>) {
        if (projectId.isEmpty()) return
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("global_swatches_$projectId", arr.toString()).apply()
    }

    private fun deserializeGlobalSwatches(raw: String?): List<GlobalSwatch> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { GlobalSwatch.fromJson(arr.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }

    private fun persistSymbols(projectId: String, list: List<SymbolDefinition>) {
        if (projectId.isEmpty()) return
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("symbols_$projectId", arr.toString()).apply()
    }

    private fun deserializeSymbols(raw: String?): List<SymbolDefinition> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { SymbolDefinition.fromJson(arr.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }

    private fun persistMotionTimeline(projectId: String, timeline: ArtboardMotionTimeline) {
        if (projectId.isEmpty()) return
        if (timeline.hasKeyframes) {
            prefs.edit().putString("motion_timeline_$projectId", timeline.toJson().toString()).apply()
        } else {
            prefs.edit().remove("motion_timeline_$projectId").apply()
        }
    }

    private fun deserializeMotionTimeline(raw: String?): ArtboardMotionTimeline {
        if (raw.isNullOrBlank()) return ArtboardMotionTimeline()
        return try {
            ArtboardMotionTimeline.fromJson(JSONObject(raw))
        } catch (_: Exception) { ArtboardMotionTimeline() }
    }

    private fun serializeTextStylePresets(list: List<TextStylePreset>): String {
        val arr = JSONArray()
        list.filter { !it.isBuiltIn }.forEach { arr.put(it.toJson()) }
        return arr.toString()
    }

    private fun deserializeTextStylePresets(raw: String?): List<TextStylePreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { TextStylePreset.fromJson(arr.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }

    private fun persistGuides(projectId: String, hGuides: List<Float>, vGuides: List<Float>) {
        if (projectId.isEmpty()) return
        prefs.edit()
            .putString("h_guides_$projectId", serializeFloatList(hGuides))
            .putString("v_guides_$projectId", serializeFloatList(vGuides))
            .apply()
    }

    private fun saveUndoState(actionLabel: String = "Edit Layer") {
        val currentLayers = _state.value.layers
        undoRedoManager.pushState(currentLayers, actionLabel)
        _state.value = _state.value.copy(
            canUndo = true,
            canRedo = false
        )
    }

    private fun triggerAutoSave(isContinuousGesture: Boolean = false) {
        autoSaveJob?.cancel()
        editRevision.incrementAndGet()
        autoSaveJob = viewModelScope.launch(Dispatchers.IO) {
            // Debounce crash-recovery JSON serialization so 60–120Hz drag/slider streams never thrash disk or GC.
            // App backgrounding still flushes immediately via writeRecoveryCheckpointNow() on ON_PAUSE.
            delay(if (isContinuousGesture) 350L else 180L)
            val checkpointState = _state.value
            if (checkpointState.projectId.isNotEmpty()) {
                writeRecoverySnapshotInternal(checkpointState)
            }
            delay(750L)
            val latest = _state.value
            val latestRev = editRevision.get()
            if (latest.projectId.isNotEmpty()) {
                saveProjectInternal(latest, latestRev)
            }
        }
    }

    fun saveProject() {
        val snapshot = _state.value
        if (snapshot.projectId.isEmpty()) return
        autoSaveJob?.cancel()
        val revisionAtStart = editRevision.get()
        viewModelScope.launch {
            saveProjectInternal(snapshot, revisionAtStart)
        }
    }

    private suspend fun saveProjectInternal(current: EditorState, revisionAtStart: Long) {
        if (current.projectId.isEmpty() || current.projectId in deletedProjectIds) return
        saveMutex.withLock {
            if (current.projectId.isEmpty() || current.projectId in deletedProjectIds) return@withLock
            val now = System.currentTimeMillis()
            val preservedCreatedAt = repository.getProjectById(current.projectId)?.createdAt ?: now

            prefs.edit()
                .putInt("artboard_color_${current.projectId}", current.artboardColor)
                .putString("artboard_bg_type_${current.projectId}", current.artboardBgType.name)
                .putInt("artboard_color_end_${current.projectId}", current.artboardColorEnd)
                .putFloat("artboard_grad_angle_${current.projectId}", current.artboardGradientAngle)
                .apply {
                    if (current.artboardImageUri != null) putString("artboard_image_uri_${current.projectId}", current.artboardImageUri)
                    else remove("artboard_image_uri_${current.projectId}")
                }
                .putString("h_guides_${current.projectId}", serializeFloatList(current.horizontalGuides))
                .putString("v_guides_${current.projectId}", serializeFloatList(current.verticalGuides))
                .apply()

            val syncedArtboards = syncActiveArtboardSnapshot(current)
            val layersString = if (syncedArtboards.size > 1) {
                DocumentEnvelope.encode(syncedArtboards, current.activeArtboardIndex)
            } else {
                val arr = JSONArray()
                current.layers.forEach { arr.put(it.toJson()) }
                arr.toString()
            }
            val thumbPath = renderProjectThumbnail(
                context = getApplication(),
                projectId = current.projectId,
                layers = current.layers,
                artboardWidth = current.artboardWidth,
                artboardHeight = current.artboardHeight,
                artboardColor = current.artboardColor,
                artboardBgType = current.artboardBgType,
                artboardColorEnd = current.artboardColorEnd,
                artboardGradientAngle = current.artboardGradientAngle,
                artboardImageUri = current.artboardImageUri
            )

            val project = ProjectEntity(
                id = current.projectId,
                name = current.projectName,
                modifiedAt = now,
                createdAt = preservedCreatedAt,
                widthPx = current.artboardWidth,
                heightPx = current.artboardHeight,
                thumbnailPath = thumbPath,
                layersJson = layersString
            )

            repository.saveProject(project)
            val noNewerEdits = _state.value.projectId == current.projectId && editRevision.get() == revisionAtStart
            if (noNewerEdits) {
                CrashRecoveryManager.clearSnapshot(getApplication())
                _state.value = _state.value.copy(artboards = syncedArtboards, isSaved = true, recoverySnapshot = null)
            }
        }
    }

    private fun cleanupStaleTempFiles() {
        try {
            val app = getApplication<Application>()
            val cutoffMs = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
            val camDir = java.io.File(app.cacheDir, "camera_captures")
            if (camDir.exists() && camDir.isDirectory) {
                camDir.listFiles()?.forEach { file ->
                    if (file.isFile && file.lastModified() < cutoffMs) {
                        file.delete()
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun translateIntertwineZones(layer: DesignLayer, dx: Float, dy: Float): DesignLayer {
        if ((dx == 0f && dy == 0f) || layer.intertwineZones.isEmpty()) return layer
        return layer.updateProStyle {
            copy(
                intertwineZones = intertwineZones.map { z ->
                    z.copy(
                        centerX = z.centerX + dx,
                        centerY = z.centerY + dy,
                        lassoPoints = z.lassoPoints.map { (lx, ly) -> (lx + dx) to (ly + dy) }
                    )
                }
            )
        }
    }

    private fun cloneLayersWithGroups(
        roots: List<DesignLayer>,
        sourcePool: List<DesignLayer>,
        offsetX: Float,
        offsetY: Float
    ): Pair<List<DesignLayer>, Set<String>> {
        val result = mutableListOf<DesignLayer>()
        val newRootIds = mutableSetOf<String>()
        for (layer in roots) {
            val newId = UUID.randomUUID().toString()
            val isGroupLayer = layer.isGroup || layer.type == LayerType.GROUP
            if (isGroupLayer) {
                val children = sourcePool.filter { it.groupId == layer.id }
                val clonedChildren = children.map { child ->
                    translateIntertwineZones(
                        child.copy(
                            id = UUID.randomUUID().toString(),
                            groupId = newId
                        ),
                        offsetX,
                        offsetY
                    )
                }
                result.addAll(clonedChildren)
                val clonedGroup = translateIntertwineZones(
                    layer.copy(
                        id = newId,
                        name = if (layer.name.endsWith(" Copy")) layer.name else "${layer.name} Copy",
                        x = layer.x + offsetX,
                        y = layer.y + offsetY,
                        childIds = clonedChildren.map { it.id }
                    ),
                    offsetX,
                    offsetY
                )
                result.add(clonedGroup)
            } else {
                val cloned = translateIntertwineZones(
                    layer.copy(
                        id = newId,
                        groupId = null,
                        name = if (layer.name.endsWith(" Copy")) layer.name else "${layer.name} Copy",
                        x = layer.x + offsetX,
                        y = layer.y + offsetY
                    ),
                    offsetX,
                    offsetY
                )
                result.add(cloned)
            }
            newRootIds.add(newId)
        }
        return Pair(result, newRootIds)
    }

    private fun getNodesForLayer(layer: DesignLayer): List<PathShapeNode> {
        if (layer.type == LayerType.PATH) return layer.pathNodes
        
        val nodes = mutableListOf<PathShapeNode>()
        val w = layer.width
        val h = layer.height
        
        when (layer.type) {
            LayerType.RECTANGLE -> {
                nodes.add(PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isSmooth = false, isMoveTo = true))
                nodes.add(PathShapeNode(w, 0f, w, 0f, w, 0f, isSmooth = false))
                nodes.add(PathShapeNode(w, h, w, h, w, h, isSmooth = false))
                nodes.add(PathShapeNode(0f, h, 0f, h, 0f, h, isSmooth = false))
                nodes.add(PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isSmooth = false))
            }
            LayerType.CIRCLE -> {
                val cx = w / 2f
                val cy = h / 2f
                val rx = w / 2f
                val ry = h / 2f
                val kappa = 0.5522847498f
                val ox = rx * kappa
                val oy = ry * kappa
                
                nodes.add(PathShapeNode(cx - rx, cy, cx - rx, cy - oy, cx - rx, cy + oy, isSmooth = true, isMoveTo = true))
                nodes.add(PathShapeNode(cx, cy + ry, cx - ox, cy + ry, cx + ox, cy + ry, isSmooth = true))
                nodes.add(PathShapeNode(cx + rx, cy, cx + rx, cy + oy, cx + rx, cy - oy, isSmooth = true))
                nodes.add(PathShapeNode(cx, cy - ry, cx + ox, cy - ry, cx - ox, cy - ry, isSmooth = true))
                nodes.add(PathShapeNode(cx - rx, cy, cx - rx, cy + oy, cx - rx, cy - oy, isSmooth = true))
            }
            LayerType.TRIANGLE -> {
                val apexX = w * layer.shapeParams.triangleApexX.coerceIn(0f, 1f)
                nodes.add(PathShapeNode(apexX, 0f, apexX, 0f, apexX, 0f, isSmooth = false, isMoveTo = true))
                nodes.add(PathShapeNode(w, h, w, h, w, h, isSmooth = false))
                nodes.add(PathShapeNode(0f, h, 0f, h, 0f, h, isSmooth = false))
                nodes.add(PathShapeNode(apexX, 0f, apexX, 0f, apexX, 0f, isSmooth = false))
            }
            LayerType.STAR -> {
                val cx = w / 2f
                val cy = h / 2f
                val rx = w / 2f
                val ry = h / 2f
                val pts = layer.polygonSides.coerceIn(3, 40)
                val step = Math.PI / pts
                val angleOff = Math.toRadians(layer.shapeParams.shapeAngleOffset.toDouble())
                val twistRad = Math.toRadians(layer.shapeParams.starTwistDeg.toDouble())
                for (k in 0 until (pts * 2)) {
                    val isInner = (k % 2 == 1)
                    val angle = -Math.PI / 2 + k * step + angleOff + (if (isInner) twistRad else 0.0)
                    val cr = if (isInner) layer.innerRadiusRatio else 1f
                    val px = (cx + rx * cr * Math.cos(angle)).toFloat()
                    val py = (cy + ry * cr * Math.sin(angle)).toFloat()
                    nodes.add(PathShapeNode(px, py, px, py, px, py, isSmooth = false, isMoveTo = (k == 0)))
                }
                if (nodes.isNotEmpty()) {
                    nodes.add(nodes[0].copy(isMoveTo = false))
                }
            }
            LayerType.POLYGON -> {
                val cx = w / 2f
                val cy = h / 2f
                val rx = w / 2f
                val ry = h / 2f
                val pts = layer.polygonSides.coerceIn(3, 40)
                val angleOff = Math.toRadians(layer.shapeParams.shapeAngleOffset.toDouble())
                val step = 2 * Math.PI / pts
                for (k in 0 until pts) {
                    val angle = -Math.PI / 2 + k * step + angleOff
                    val px = (cx + rx * Math.cos(angle)).toFloat()
                    val py = (cy + ry * Math.sin(angle)).toFloat()
                    nodes.add(PathShapeNode(px, py, px, py, px, py, isSmooth = false, isMoveTo = (k == 0)))
                }
                if (nodes.isNotEmpty()) {
                    nodes.add(nodes[0].copy(isMoveTo = false))
                }
            }
            LayerType.ARROW -> {
                val pts = com.example.ui.canvas.ShapeMath.buildArrowPoints(w, h, layer.shapeParams)
                pts.forEachIndexed { idx, (px, py) ->
                    nodes.add(PathShapeNode(px, py, px, py, px, py, isSmooth = false, isMoveTo = (idx == 0)))
                }
                if (nodes.isNotEmpty()) nodes.add(nodes[0].copy(isMoveTo = false))
            }
            LayerType.CROSS -> {
                val pts = com.example.ui.canvas.ShapeMath.buildCrossPoints(w, h, layer.shapeParams)
                pts.forEachIndexed { idx, (px, py) ->
                    nodes.add(PathShapeNode(px, py, px, py, px, py, isSmooth = false, isMoveTo = (idx == 0)))
                }
                if (nodes.isNotEmpty()) nodes.add(nodes[0].copy(isMoveTo = false))
            }
            LayerType.HEART, LayerType.CALLOUT, LayerType.SHIELD -> {
                val pm = android.graphics.PathMeasure(com.example.ui.canvas.ShapeMath.createPathForLayer(layer), true)
                val len = pm.length
                val count = 24
                val pos = FloatArray(2)
                for (i in 0 until count) {
                    if (pm.getPosTan(len * i / count, pos, null)) {
                        nodes.add(PathShapeNode(pos[0], pos[1], pos[0], pos[1], pos[0], pos[1], isSmooth = true, isMoveTo = (i == 0)))
                    }
                }
                if (nodes.isNotEmpty()) nodes.add(nodes[0].copy(isMoveTo = false))
            }
            LayerType.DONUT -> {
                val cx = w / 2f
                val cy = h / 2f
                val rxOuter = w / 2f
                val ryOuter = h / 2f
                val kappa = 0.5522847498f
                val oxO = rxOuter * kappa
                val oyO = ryOuter * kappa
                
                nodes.add(PathShapeNode(cx - rxOuter, cy, cx - rxOuter, cy - oyO, cx - rxOuter, cy + oyO, isSmooth = true, isMoveTo = true))
                nodes.add(PathShapeNode(cx, cy + ryOuter, cx - oxO, cy + ryOuter, cx + oxO, cy + ryOuter, isSmooth = true))
                nodes.add(PathShapeNode(cx + rxOuter, cy, cx + rxOuter, cy + oyO, cx + rxOuter, cy - oyO, isSmooth = true))
                nodes.add(PathShapeNode(cx, cy - ryOuter, cx + oxO, cy - ryOuter, cx - oxO, cy - ryOuter, isSmooth = true))
                nodes.add(PathShapeNode(cx - rxOuter, cy, cx - rxOuter, cy + oyO, cx - rxOuter, cy - oyO, isSmooth = true))
                
                val rxInner = rxOuter * layer.holeRadiusRatio
                val ryInner = ryOuter * layer.holeRadiusRatio
                val oxI = rxInner * kappa
                val oyI = ryInner * kappa
                
                nodes.add(PathShapeNode(cx - rxInner, cy, cx - rxInner, cy - oyI, cx - rxInner, cy + oyI, isSmooth = true, isMoveTo = true))
                nodes.add(PathShapeNode(cx, cy + ryInner, cx - oxI, cy + ryInner, cx + oxI, cy + ryInner, isSmooth = true))
                nodes.add(PathShapeNode(cx + rxInner, cy, cx + rxInner, cy + oyI, cx + rxInner, cy - oyI, isSmooth = true))
                nodes.add(PathShapeNode(cx, cy - ryInner, cx + oxI, cy - ryInner, cx - oxI, cy - ryInner, isSmooth = true))
                nodes.add(PathShapeNode(cx - rxInner, cy, cx - rxInner, cy + oyI, cx - rxInner, cy - oyI, isSmooth = true))
            }
            else -> {
                nodes.add(PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isSmooth = false, isMoveTo = true))
                nodes.add(PathShapeNode(w, 0f, w, 0f, w, 0f, isSmooth = false))
                nodes.add(PathShapeNode(w, h, w, h, w, h, isSmooth = false))
                nodes.add(PathShapeNode(0f, h, 0f, h, 0f, h, isSmooth = false))
                nodes.add(PathShapeNode(0f, 0f, 0f, 0f, 0f, 0f, isSmooth = false))
            }
        }
        return nodes
    }

    override fun onCleared() {
        super.onCleared()
        autoSaveJob?.cancel()
        saveProject() // Ensure final save
    }
}

sealed class EditorIntent {
    data class AddLayer(val type: LayerType, val layer: DesignLayer? = null) : EditorIntent()
    data class UpdateLayer(val layer: DesignLayer, val saveUndo: Boolean = true) : EditorIntent()
    object DeleteSelected : EditorIntent()
    data class DeleteLayer(val id: String) : EditorIntent()
    object DuplicateSelected : EditorIntent()
    object CopySelected : EditorIntent()
    object CutSelected : EditorIntent()
    object PasteSelected : EditorIntent()
    object GroupSelected : EditorIntent()
    object UngroupSelected : EditorIntent()
    data class RenameLayer(val id: String, val name: String) : EditorIntent()
    data class MoveLayerStep(val id: String, val moveUp: Boolean) : EditorIntent()
    data class UpdateArtboard(val width: Float? = null, val height: Float? = null, val color: Int? = null) : EditorIntent()
    data class InsertLayers(val layers: List<DesignLayer>, val sourceWidth: Float, val sourceHeight: Float) : EditorIntent()
    object RequestFitArtboard : EditorIntent()
    object MergeSelected : EditorIntent()
    data class BooleanOpSelected(val op: String) : EditorIntent()
    data class SelectLayer(val id: String, val toggle: Boolean = false) : EditorIntent()
    object ClearSelection : EditorIntent()
    data class SetTool(val tool: ToolType) : EditorIntent()
    data class SetZoom(val zoom: Float) : EditorIntent()
    data class SetPan(val x: Float, val y: Float) : EditorIntent()
    data class UpdateProjectName(val name: String) : EditorIntent()
    object ToggleGrid : EditorIntent()
    data class SetGridSize(val size: Float) : EditorIntent()
    data class SetGridStyle(val style: String) : EditorIntent()
    object ToggleSnap : EditorIntent()
    data class SetEraserWidth(val width: Float) : EditorIntent()
    object Undo : EditorIntent()
    object Redo : EditorIntent()
    data class ShowColorPicker(val show: Boolean, val fill: Boolean = true, val target: String = if (fill) "FILL" else "STROKE") : EditorIntent()
    data class SetZoomStep(val step: Float) : EditorIntent()
    data class UpdateColor(val argb: Int) : EditorIntent()
    data class ArrangeLayer(val position: LayerArrange) : EditorIntent()
    data class ShowExport(val show: Boolean) : EditorIntent()
    data class SetContrastLevel(val level: String) : EditorIntent()
    data class SetMaximizeTextContrast(val enabled: Boolean) : EditorIntent()
    data class SetUseHardwarePipeline(val enabled: Boolean) : EditorIntent()
    data class SetForceCpuFallback(val enabled: Boolean) : EditorIntent()
    data class SetThemeMode(val mode: String) : EditorIntent()
    data class SetDynamicColor(val enabled: Boolean) : EditorIntent()
    data class SetUiScale(val scale: Float) : EditorIntent()
    data class AlignSelected(val alignment: LayerAlignment) : EditorIntent()
    data class DistributeSelected(val horizontal: Boolean) : EditorIntent()
    data class FlipSelected(val horizontal: Boolean) : EditorIntent()
    data class ToggleClippingMask(val id: String) : EditorIntent()
    object ToggleWireframeMode : EditorIntent()
    object ToggleRulers : EditorIntent()
    data class AddGuide(val isHorizontal: Boolean, val position: Float) : EditorIntent()
    data class UpdateGuide(val isHorizontal: Boolean, val index: Int, val position: Float) : EditorIntent()
    data class RemoveGuide(val isHorizontal: Boolean, val index: Int) : EditorIntent()
    object ClearGuides : EditorIntent()
    data class SampleEyedropperColor(val argb: Int) : EditorIntent()
    data class CreateCustomPalette(val name: String, val initialColor: Int? = null) : EditorIntent()
    data class DeleteCustomPalette(val paletteId: String) : EditorIntent()
    data class AddColorToPalette(val paletteId: String, val argb: Int) : EditorIntent()
    data class RemoveColorFromPalette(val paletteId: String, val argb: Int) : EditorIntent()
    data class NudgeSelected(val dx: Float, val dy: Float) : EditorIntent()
    data class SetNudgeStep(val stepPx: Float) : EditorIntent()
    data class SetPerspectiveEditMode(val enabled: Boolean) : EditorIntent()
    data class SetActiveQuickTray(val tray: String?) : EditorIntent()
    data class UpdateArtboardBackground(
        val bgType: ArtboardBackgroundType? = null,
        val color: Int? = null,
        val colorEnd: Int? = null,
        val gradientAngle: Float? = null,
        val imageUri: String? = null,
        val clearImageUri: Boolean = false
    ) : EditorIntent()
    object PickEraseColorFromCanvas : EditorIntent()
    data class JumpToHistoryStep(val index: Int) : EditorIntent()
    data class SetActiveGradientStopIndex(val index: Int) : EditorIntent()
    object CopyLayerStyle : EditorIntent()
    object PasteLayerStyle : EditorIntent()
    data class SaveGraphicStylePreset(val name: String) : EditorIntent()
    data class ApplyGraphicStylePreset(val preset: GraphicStylePreset) : EditorIntent()
    data class DeleteGraphicStylePreset(val presetId: String) : EditorIntent()
    data class GenerateRepeatPattern(val config: RepeatConfig) : EditorIntent()
    object ConvertSelectedToPath : EditorIntent()
    data class SimplifySelectedPath(val tolerance: Float) : EditorIntent()
    object SmoothSelectedPath : EditorIntent()
    object ReverseSelectedPath : EditorIntent()
    object TogglePathClosed : EditorIntent()
    data class SetMaskBrushRestoreMode(val restore: Boolean) : EditorIntent()
    data class SetMaskBrushHardness(val hardness: Float) : EditorIntent()
    object ToggleLayerMaskEnabled : EditorIntent()
    object ToggleLayerMaskInverted : EditorIntent()
    object ClearLayerMask : EditorIntent()
    // Illustrator Pro + PixelLab 1:1 + GPU HUD Intents
    data class ApplyOffsetPath(val offsetPx: Float, val joinStyle: StrokeJoinStyle = StrokeJoinStyle.ROUND, val keepOriginal: Boolean = true) : EditorIntent()
    object OutlineSelectedStroke : EditorIntent()
    data class GenerateBlendBetweenSelected(val steps: Int, val curvedSpine: Boolean = false) : EditorIntent()
    data class SplitPathWithScissors(val layerId: String, val canvasX: Float, val canvasY: Float) : EditorIntent()
    data class SliceLayersWithKnife(val pointsCanvas: List<Pair<Float, Float>>) : EditorIntent()
    data class UpsertGlobalSwatch(val id: String?, val name: String, val colorArgb: Int) : EditorIntent()
    data class DeleteGlobalSwatch(val swatchId: String) : EditorIntent()
    data class BindSelectedToGlobalSwatch(val swatchId: String?, val isFill: Boolean) : EditorIntent()
    data class CreateSymbolFromSelection(val name: String) : EditorIntent()
    data class PlaceSymbolInstance(val symbolId: String) : EditorIntent()
    object SyncSymbolMasterFromSelected : EditorIntent()
    object BreakSymbolLink : EditorIntent()
    data class DeleteSymbol(val symbolId: String) : EditorIntent()
    data class ApplyRelativePosition(val alignment: LayerAlignment) : EditorIntent()
    data class ApplyRelativeSize(val widthPercent: Float? = null, val heightPercent: Float? = null) : EditorIntent()
    data class SetBezierMaskEditMode(val enabled: Boolean) : EditorIntent()
    data class UpdateBezierMaskNode(val layerId: String, val nodeIndex: Int, val localX: Float, val localY: Float) : EditorIntent()
    data class ApplyTextStylePreset(val preset: TextStylePreset) : EditorIntent()
    data class SaveCurrentAsTextStyle(val name: String) : EditorIntent()
    data class DeleteTextStylePreset(val presetId: String) : EditorIntent()
    object FlattenSelectedLayers : EditorIntent()
    data class SetShowGpuHud(val enabled: Boolean) : EditorIntent()
    object ToggleMagnetSnap : EditorIntent()
    data class SetGridDivisions(val cols: Int, val rows: Int) : EditorIntent()
    // Studio Parity Extensions
    data class SetGradientHandleEditMode(val enabled: Boolean) : EditorIntent()
    data class SetCropEditMode(val enabled: Boolean) : EditorIntent()
    data class SetMarqueeSelectMode(val enabled: Boolean) : EditorIntent()
    data class SelectPathNode(val nodeIndex: Int?) : EditorIntent()
    object ToggleSelectedPathNodeSmooth : EditorIntent()
    object InsertPathNodeAfterSelected : EditorIntent()
    object DeleteSelectedPathNode : EditorIntent()
    data class SelectLayersInRect(val left: Float, val top: Float, val right: Float, val bottom: Float) : EditorIntent()
    data class UpdateProDrawSettings(val settings: ProDrawSettings) : EditorIntent()
    data class SetShapeBuilderEraseMode(val erase: Boolean) : EditorIntent()
    data class CommitShapeBuilder(
        val touchedRegionIds: Set<String>,
        val regions: List<IllustratorGeometryEngine.ShapeBuilderRegion>
    ) : EditorIntent()
    object ToggleArtboardStrip : EditorIntent()
    data class SwitchArtboard(val index: Int) : EditorIntent()
    object AddArtboard : EditorIntent()
    data class DuplicateArtboard(val index: Int) : EditorIntent()
    data class DeleteArtboard(val index: Int) : EditorIntent()
    data class UpdateArtboardPage(val index: Int, val name: String, val width: Float, val height: Float) : EditorIntent()
    // Next-Tier Pro Studio Intents
    object AddAdjustmentLayer : EditorIntent()
    object ToggleSmartGuides : EditorIntent()
    data class UpdateSmartGuidesOverlay(
        val guides: List<com.example.ui.canvas.SmartGuideLine>,
        val callouts: List<com.example.ui.canvas.SpacingCallout>
    ) : EditorIntent()
    object ToggleMultiArtboardOverview : EditorIntent()
    data class UpdateRetouchSettings(val settings: RetouchSettings) : EditorIntent()
    data class SetCloneSourcePoint(val point: Pair<Float, Float>?) : EditorIntent()
    data class CommitRetouchedImage(val layerId: String, val newImageUri: String, val actionLabel: String) : EditorIntent()
    data class SetMagicWandSelection(
        val layerId: String,
        val maskWidth: Int,
        val maskHeight: Int,
        val mask: BooleanArray,
        val contours: List<Pair<Float, Float>>
    ) : EditorIntent()
    object ClearMagicWandSelection : EditorIntent()
    object InvertMagicWandSelection : EditorIntent()
    data class SelectWidthStop(val index: Int?) : EditorIntent()
    data class UpsertWidthStop(
        val layerId: String,
        val index: Int?,
        val t: Float,
        val multiplier: Float,
        val recordUndo: Boolean = false
    ) : EditorIntent()
    data class ResetWidthStops(val layerId: String) : EditorIntent()
    data class SelectMeshNode(val index: Int) : EditorIntent()
    data class UpdateMeshNodePosition(
        val layerId: String,
        val nodeIndex: Int,
        val u: Float,
        val v: Float,
        val recordUndo: Boolean = false
    ) : EditorIntent()
    data class SetLayerSearchQuery(val query: String) : EditorIntent()
    data class SetLayerTypeFilter(val filter: String) : EditorIntent()
    data class SetLayerTagColor(val layerId: String, val tagColor: Int) : EditorIntent()
    // Ergonomics & Generators Intents
    data class ReorderLayer(val layerId: String, val targetIndex: Int, val targetGroupId: String? = null) : EditorIntent()
    data class ConvertTextToOutlines(val layerId: String) : EditorIntent()
    data class UpdateArtboardFrameDuration(val artboardIndex: Int, val durationMs: Int) : EditorIntent()
    // Precision Vector & Photo Compositing Intents
    data class SetPerspectiveGridMode(val mode: PerspectiveGridMode) : EditorIntent()
    data class SetLassoMode(val mode: LassoMode) : EditorIntent()
    object ToggleBeforeAfterSplit : EditorIntent()
    data class SetBeforeAfterSplitRatio(val ratio: Float) : EditorIntent()
    data class SetLassoSelection(
        val layerId: String,
        val maskWidth: Int,
        val maskHeight: Int,
        val mask: BooleanArray,
        val contours: List<Pair<Float, Float>>,
        val polygonNorm: List<Pair<Float, Float>>
    ) : EditorIntent()
    data class ConvertSelectionToLayerMask(val layerId: String) : EditorIntent()
    data class AttachTextToPath(val textLayerId: String, val pathLayerId: String?) : EditorIntent()
    data class ApplyScaledLayersBatch(
        val updatedLayers: List<DesignLayer>,
        val preDragLayers: List<DesignLayer>? = null,
        val saveUndo: Boolean = false
    ) : EditorIntent()
    data class ResizeLayerDimensions(
        val layerId: String,
        val targetWidth: Float,
        val targetHeight: Float,
        val anchorCenter: Boolean = false
    ) : EditorIntent()
    // Offline Clipping Masks, Track Mattes & Interactive Cutout Brush Intents
    data class ToggleClipToBelow(val id: String) : EditorIntent()
    data class SetClippingMatteMode(val id: String, val mode: ClippingMatteMode) : EditorIntent()
    object MakeClippingMaskGroup : EditorIntent()
    data class SetBgCutoutBrushMode(val mode: CutoutBrushMode) : EditorIntent()
    data class SetBgCutoutBrushSize(val sizePx: Float) : EditorIntent()
    data class AddBgCutoutSeedStroke(val isKeep: Boolean, val pointsNorm: List<Pair<Float, Float>>) : EditorIntent()
    object ClearBgCutoutSeedStrokes : EditorIntent()
    // Live Intertwine & Overlap Weaving + Perspective Mockup + Multi-Color Image Trace Intents
    data class SetIntertwineInputMode(val mode: IntertwineInputMode) : EditorIntent()
    data class SetIntertwineZoneRadius(val radius: Float) : EditorIntent()
    data class AddIntertwineTapZone(
        val layerId: String,
        val artboardX: Float,
        val artboardY: Float,
        val radius: Float = 56f,
        val targetOverLayerId: String? = null
    ) : EditorIntent()
    data class AddIntertwineLassoZone(
        val layerId: String,
        val lassoPointsArtboard: List<Pair<Float, Float>>,
        val targetOverLayerId: String? = null
    ) : EditorIntent()
    data class AutoIntertwineSelectedLayers(val radius: Float = 56f) : EditorIntent()
    data class ClearIntertwineZones(val layerId: String) : EditorIntent()
    data class ApplyPerspectiveMockupPreset(val layerId: String, val preset: PerspectiveMockupPreset) : EditorIntent()
    data class TraceImageLayerToVector(
        val layerId: String,
        val colorCount: Int = 6,
        val smoothing: Float = 0.65f,
        val cornerThreshold: Float = 1.0f,
        val ignoreWhite: Boolean = true,
        val hideOriginalImage: Boolean = true
    ) : EditorIntent()
    // Live Puppet Warp, Freeform Multi-Point Gradient & Live Boolean Compound Group Intents
    data class SetPuppetWarpEditMode(val enabled: Boolean) : EditorIntent()
    data class SelectPuppetWarpPin(val pinId: String?) : EditorIntent()
    data class AddPuppetWarpPin(val layerId: String, val u: Float, val v: Float, val pinId: String? = null) : EditorIntent()
    data class UpdatePuppetWarpPin(
        val layerId: String,
        val pinId: String,
        val currentU: Float,
        val currentV: Float,
        val saveUndo: Boolean = false
    ) : EditorIntent()
    object DeleteSelectedPuppetWarpPin : EditorIntent()
    data class ResetPuppetWarpPins(val layerId: String, val clearAll: Boolean = false) : EditorIntent()
    data class SetFreeformGradientEditMode(val enabled: Boolean) : EditorIntent()
    data class SelectFreeformGradientPin(val index: Int) : EditorIntent()
    data class AddFreeformGradientPin(val layerId: String, val u: Float, val v: Float, val colorArgb: Int) : EditorIntent()
    data class UpdateFreeformGradientPinPosition(
        val layerId: String,
        val index: Int,
        val u: Float,
        val v: Float,
        val saveUndo: Boolean = false
    ) : EditorIntent()
    object DeleteSelectedFreeformGradientPin : EditorIntent()
    data class CreateOrUpdateLiveBooleanGroup(val op: LiveBooleanOperation) : EditorIntent()
    data class ExpandToEditablePath(val layerId: String? = null) : EditorIntent()
    // Custom Brush Studio & Seamless Pattern Maker Intents
    data class SaveCustomBrush(val preset: CustomBrushPreset) : EditorIntent()
    data class DeleteCustomBrush(val id: String) : EditorIntent()
    data class SetActiveCustomBrush(val id: String?, val switchToPencil: Boolean = false) : EditorIntent()
    data class ApplyCustomBrushToSelected(val preset: CustomBrushPreset) : EditorIntent()
    data class SaveCustomPattern(val preset: CustomPatternPreset) : EditorIntent()
    data class DeleteCustomPattern(val id: String) : EditorIntent()
    data class ApplyCustomPatternToSelected(val preset: CustomPatternPreset) : EditorIntent()
    data class ApplyCustomPatternToCanvas(val preset: CustomPatternPreset) : EditorIntent()
    object ClearCustomPatternFromSelected : EditorIntent()
    object ClearCustomBrushFromSelected : EditorIntent()
    // Persistent More Tools, Aspect Ratio Lock & 3D Studio Gizmo Intents
    data class SetQuickBarExpanded(val expanded: Boolean) : EditorIntent()
    data class SetLayersMoreToolsExpanded(val expanded: Boolean) : EditorIntent()
    data class SetGizmo3DActive(val enabled: Boolean) : EditorIntent()
    object ToggleAspectLockSelected : EditorIntent()
    data class Apply3DViewPreset(val preset: Pro3DViewPreset) : EditorIntent()
    // Stage 6: Adaptive Workspace Preset
    data class SetWorkspacePreset(val preset: StudioWorkspacePreset) : EditorIntent()
    // Stage 7: Offline Brand Kits & Keyframe Motion Timeline
    data class SaveBrandKit(val kit: StudioBrandKit) : EditorIntent()
    data class DeleteBrandKit(val id: String) : EditorIntent()
    data class UpdateMotionTimeline(val timeline: ArtboardMotionTimeline) : EditorIntent()
    // Offline Snapseed Saved Custom Looks & QR Sharing
    data class SaveCustomLook(val name: String) : EditorIntent()
    data class DeleteCustomLook(val id: String) : EditorIntent()
    data class ApplyCustomLook(val look: SavedCustomLook) : EditorIntent()
    data class ImportCustomLookPayload(val payload: String) : EditorIntent()
}

private fun encodeSavedCustomLooks(looks: List<SavedCustomLook>): String {
    val arr = JSONArray()
    looks.take(40).forEach { arr.put(it.toJson()) }
    return arr.toString()
}

private fun decodeSavedCustomLooks(json: String?): List<SavedCustomLook> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(SavedCustomLook.fromJson(it)) }
            }
        }
    }.getOrDefault(emptyList())
}

enum class LayerArrange { FRONT, BACK }

class EditorViewModelFactory(
    private val application: Application,
    private val repository: PixelVectRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(EditorViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return EditorViewModel(application, repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
