package com.example.ui.canvas

import android.graphics.*
import android.view.MotionEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.ArtboardPage
import com.example.data.model.BrushNibType
import com.example.data.model.CutoutBrushMode
import com.example.data.model.DesignLayer
import com.example.data.model.EraserStroke
import com.example.data.model.FillType
import com.example.data.model.IntertwineInputMode
import com.example.data.model.LassoMode
import com.example.data.model.LayerType
import com.example.data.model.MeshGradientData
import com.example.data.model.PathHandleMode
import com.example.data.model.PathShapeNode
import com.example.data.model.PerspectiveGridMode
import com.example.data.model.ProDrawSettings
import com.example.data.model.RetouchSettings
import com.example.data.model.StrokeCapStyle
import com.example.data.model.SymmetryMode
import com.example.ui.editor.EditorIntent
import com.example.ui.editor.FloatingSelectionActionBar
import com.example.ui.editor.IllustratorGeometryEngine
import com.example.ui.editor.SymmetryDrawingEngine
import com.example.ui.editor.ToolType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.*

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PixelVectCanvas(
    layers: List<DesignLayer>,
    selectedIds: Set<String>,
    activeTool: ToolType,
    zoom: Float,
    panX: Float,
    panY: Float,
    artboardWidth: Float,
    artboardHeight: Float,
    artboardColor: Int,
    artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    artboardGradientAngle: Float = 135f,
    artboardImageUri: String? = null,
    gridEnabled: Boolean,
    gridSize: Float,
    gridStyle: String,
    snapEnabled: Boolean,
    eraserWidth: Float,
    contrastLevel: String = "default",
    maximizeTextContrast: Boolean = false,
    useHardwarePipeline: Boolean = true,
    forceCpuFallback: Boolean = false,
    viewportFitTrigger: Int = 0,
    wireframeMode: Boolean = false,
    showRulers: Boolean = false,
    horizontalGuides: List<Float> = emptyList(),
    verticalGuides: List<Float> = emptyList(),
    perspectiveEditMode: Boolean = false,
    maskBrushRestoreMode: Boolean = false,
    maskBrushHardness: Float = 0.75f,
    showGpuPerformanceHud: Boolean = false,
    magnetSnapEnabled: Boolean = false,
    gridColumns: Int = 4,
    gridRows: Int = 4,
    bezierMaskEditMode: Boolean = false,
    gradientHandleEditMode: Boolean = false,
    cropEditMode: Boolean = false,
    marqueeSelectMode: Boolean = false,
    selectedPathNodeIndex: Int? = null,
    shapeBuilderEraseMode: Boolean = false,
    proDrawSettings: ProDrawSettings = ProDrawSettings(),
    smartGuidesEnabled: Boolean = true,
    activeSmartGuides: List<SmartGuideLine> = emptyList(),
    activeSpacingCallouts: List<SpacingCallout> = emptyList(),
    retouchSettings: RetouchSettings = RetouchSettings(),
    cloneSourcePoint: Pair<Float, Float>? = null,
    magicWandLayerId: String? = null,
    magicWandContours: List<Pair<Float, Float>> = emptyList(),
    selectedMeshNodeIndex: Int = 0,
    artboards: List<ArtboardPage> = emptyList(),
    activeArtboardIndex: Int = 0,
    multiArtboardOverviewMode: Boolean = false,
    perspectiveGridMode: PerspectiveGridMode = PerspectiveGridMode.NONE,
    lassoMode: LassoMode = LassoMode.FREEHAND,
    beforeAfterSplitEnabled: Boolean = false,
    beforeAfterSplitRatio: Float = 0.5f,
    bgCutoutBrushMode: CutoutBrushMode = CutoutBrushMode.NONE,
    bgCutoutBrushSize: Float = 28f,
    bgCutoutKeepStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    bgCutoutRemoveStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    onAddBgCutoutSeedStroke: (Boolean, List<Pair<Float, Float>>) -> Unit = { _, _ -> },
    intertwineInputMode: IntertwineInputMode = IntertwineInputMode.OFF,
    intertwineZoneRadius: Float = 56f,
    puppetWarpEditMode: Boolean = false,
    selectedPuppetPinId: String? = null,
    freeformGradientEditMode: Boolean = false,
    selectedFreeformPinIndex: Int = 0,
    gizmo3DActive: Boolean = false,
    pathHandleMode: PathHandleMode = PathHandleMode.SMOOTH,
    hideFloatingOverlays: Boolean = false,
    onDoubleTapText: (DesignLayer) -> Unit = {},
    onIntent: (EditorIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val drawingEngine = remember { VectorDrawingEngine(context) }
    val density = LocalDensity.current
    val rulerSizePx = with(density) { 26.dp.toPx() }
    val loupeRadiusPx = with(density) { 54.dp.toPx() }
    val handleHitRadiusPx = with(density) { 26.dp.toPx() }.coerceAtLeast(38f)

    // Always read latest state inside pointerInteropFilter and draw lambdas
    val currentLayers by rememberUpdatedState(layers)
    val currentSelectedIds by rememberUpdatedState(selectedIds)
    val currentActiveTool by rememberUpdatedState(activeTool)
    val currentZoom by rememberUpdatedState(zoom)
    val currentPanX by rememberUpdatedState(panX)
    val currentPanY by rememberUpdatedState(panY)
    val currentEraserWidth by rememberUpdatedState(eraserWidth)
    val currentMaskRestore by rememberUpdatedState(maskBrushRestoreMode)
    val currentMaskHardness by rememberUpdatedState(maskBrushHardness)
    val currentSnapEnabled by rememberUpdatedState(snapEnabled)
    val currentGridSize by rememberUpdatedState(gridSize)
    val currentGridStyle by rememberUpdatedState(gridStyle)
    val currentArtboardWidth by rememberUpdatedState(artboardWidth)
    val currentArtboardHeight by rememberUpdatedState(artboardHeight)
    val currentOnIntent by rememberUpdatedState(onIntent)
    val currentOnDoubleTapText by rememberUpdatedState(onDoubleTapText)
    val currentContrastLevel by rememberUpdatedState(contrastLevel)
    val currentMaximizeTextContrast by rememberUpdatedState(maximizeTextContrast)
    val currentUseHardwarePipeline by rememberUpdatedState(useHardwarePipeline)
    val currentForceCpuFallback by rememberUpdatedState(forceCpuFallback)
    val currentWireframeMode by rememberUpdatedState(wireframeMode)
    val currentShowRulers by rememberUpdatedState(showRulers)
    val currentHorizontalGuides by rememberUpdatedState(horizontalGuides)
    val currentVerticalGuides by rememberUpdatedState(verticalGuides)
    val currentPerspectiveEditMode by rememberUpdatedState(perspectiveEditMode)
    val currentArtboardBgType by rememberUpdatedState(artboardBgType)
    val currentArtboardColorEnd by rememberUpdatedState(artboardColorEnd)
    val currentArtboardGradientAngle by rememberUpdatedState(artboardGradientAngle)
    val currentArtboardImageUri by rememberUpdatedState(artboardImageUri)
    val currentMagnetSnapEnabled by rememberUpdatedState(magnetSnapEnabled)
    val currentGridColumns by rememberUpdatedState(gridColumns)
    val currentGridRows by rememberUpdatedState(gridRows)
    val currentBezierMaskEditMode by rememberUpdatedState(bezierMaskEditMode)
    val currentGradientHandleEditMode by rememberUpdatedState(gradientHandleEditMode)
    val currentCropEditMode by rememberUpdatedState(cropEditMode)
    val currentMarqueeSelectMode by rememberUpdatedState(marqueeSelectMode)
    val currentSelectedPathNodeIndex by rememberUpdatedState(selectedPathNodeIndex)
    val currentShapeBuilderEraseMode by rememberUpdatedState(shapeBuilderEraseMode)
    val currentProDrawSettings by rememberUpdatedState(proDrawSettings)
    val currentSmartGuidesEnabled by rememberUpdatedState(smartGuidesEnabled)
    val currentActiveSmartGuides by rememberUpdatedState(activeSmartGuides)
    val currentActiveSpacingCallouts by rememberUpdatedState(activeSpacingCallouts)
    val currentRetouchSettings by rememberUpdatedState(retouchSettings)
    val currentCloneSourcePoint by rememberUpdatedState(cloneSourcePoint)
    val currentMagicWandLayerId by rememberUpdatedState(magicWandLayerId)
    val currentMagicWandContours by rememberUpdatedState(magicWandContours)
    val currentSelectedMeshNodeIndex by rememberUpdatedState(selectedMeshNodeIndex)
    val currentPerspectiveGridMode by rememberUpdatedState(perspectiveGridMode)
    val currentLassoMode by rememberUpdatedState(lassoMode)
    val currentBeforeAfterSplitEnabled by rememberUpdatedState(beforeAfterSplitEnabled)
    val currentBeforeAfterSplitRatio by rememberUpdatedState(beforeAfterSplitRatio)
    val currentBgCutoutBrushMode by rememberUpdatedState(bgCutoutBrushMode)
    val currentBgCutoutBrushSize by rememberUpdatedState(bgCutoutBrushSize)
    val currentBgCutoutKeepStrokes by rememberUpdatedState(bgCutoutKeepStrokes)
    val currentBgCutoutRemoveStrokes by rememberUpdatedState(bgCutoutRemoveStrokes)
    val currentOnAddBgCutoutSeedStroke by rememberUpdatedState(onAddBgCutoutSeedStroke)
    val currentIntertwineInputMode by rememberUpdatedState(intertwineInputMode)
    val currentIntertwineZoneRadius by rememberUpdatedState(intertwineZoneRadius)
    val currentPuppetWarpEditMode by rememberUpdatedState(puppetWarpEditMode)
    val currentSelectedPuppetPinId by rememberUpdatedState(selectedPuppetPinId)
    val currentFreeformGradientEditMode by rememberUpdatedState(freeformGradientEditMode)
    val currentSelectedFreeformPinIndex by rememberUpdatedState(selectedFreeformPinIndex)
    val currentGizmo3DActive by rememberUpdatedState(gizmo3DActive)
    val currentPathHandleMode by rememberUpdatedState(pathHandleMode)

    // Viewport auto-fit & centering
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var lastFittedTrigger by remember { mutableStateOf(-1) }

    LaunchedEffect(viewportFitTrigger, viewportSize) {
        if (viewportSize.width > 0 && viewportSize.height > 0 && lastFittedTrigger != viewportFitTrigger) {
            val vw = viewportSize.width.toFloat()
            val vh = viewportSize.height.toFloat()
            val pad = minOf(vw, vh) * 0.08f
            val fitZoom = minOf(
                (vw - pad * 2f) / currentArtboardWidth.coerceAtLeast(1f),
                (vh - pad * 2f) / currentArtboardHeight.coerceAtLeast(1f)
            ).coerceIn(0.15f, 4f)
            val fitPanX = (vw - currentArtboardWidth * fitZoom) / 2f
            val fitPanY = (vh - currentArtboardHeight * fitZoom) / 2f
            currentOnIntent(EditorIntent.SetZoom(fitZoom))
            currentOnIntent(EditorIntent.SetPan(fitPanX, fitPanY))
            lastFittedTrigger = viewportFitTrigger
        }
    }

    // Active Smart Snapping Guide lines
    var activeHorizontalGuides by remember { mutableStateOf<List<Float>>(emptyList()) }
    var activeVerticalGuides by remember { mutableStateOf<List<Float>>(emptyList()) }

    // Interactivity States
    var dragMode by remember { mutableStateOf(DragOperation.NONE) }
    var draggingLayerId by remember { mutableStateOf<String?>(null) }
    var activeHandleIndex by remember { mutableStateOf(-1) } // 0..7 scale, 8 rotate
    var activeNodeIndex by remember { mutableStateOf(-1) }
    var activeGuideIndex by remember { mutableStateOf(-1) }
    var activePerspectiveCorner by remember { mutableStateOf(-1) } // 0=TL, 1=TR, 2=BR, 3=BL
    var activeBezierMaskNode by remember { mutableStateOf(-1) }
    var dragStartTouch = remember { PointF() }
    var dragStartCanvas = remember { PointF() }
    var dragStartLayerPosition = remember { PointF() }
    var dragStartLayerSize = remember { PointF() }
    var dragStartLayerRotation = remember { mutableStateOf(0f) }
    var dragStart3DRotX by remember { mutableStateOf(0f) }
    var dragStart3DRotY by remember { mutableStateOf(0f) }
    var dragStart3DRotZ by remember { mutableStateOf(0f) }
    var dragStartTextSize = remember { mutableStateOf(40f) }
    var scaleDragSnapshot by remember { mutableStateOf<LayerScaleEngine.LayerScaleSnapshot?>(null) }
    var preScaleAllLayers by remember { mutableStateOf<List<DesignLayer>?>(null) }
    var lastScaledBatch by remember { mutableStateOf<List<DesignLayer>?>(null) }
    var didMoveDuringDrag by remember { mutableStateOf(false) }

    // Pinch-to-zoom & 2-finger pan tracking
    var prevPinchSpan by remember { mutableStateOf(0f) }
    var prevPinchMidX by remember { mutableStateOf(0f) }
    var prevPinchMidY by remember { mutableStateOf(0f) }
    var liveZoom by remember { mutableStateOf(zoom) }
    var livePanX by remember { mutableStateOf(panX) }
    var livePanY by remember { mutableStateOf(panY) }

    LaunchedEffect(zoom, panX, panY) {
        if (dragMode != DragOperation.PINCH_PAN) {
            liveZoom = zoom
            livePanX = panX
            livePanY = panY
        }
    }

    // Double-tap tracking for Text layers
    var lastTapTimeMs by remember { mutableStateOf(0L) }
    var lastTapX by remember { mutableStateOf(0f) }
    var lastTapY by remember { mutableStateOf(0f) }
    var lastTapLayerId by remember { mutableStateOf<String?>(null) }

    // Eraser active path, Knife slice line, Marquee rect, Shape Builder regions, Crop handle, Touch Loupe
    val activeEraserPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val activeKnifePoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val activeLassoPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val activeBgCutoutPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val activeIntertwineLassoPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    var activeLassoLayerId by remember { mutableStateOf<String?>(null) }
    var stylusDetected by remember { mutableStateOf(false) }
    var activeCropHandle by remember { mutableStateOf(-1) }
    var activeLiveShapeWidgetIndex by remember { mutableStateOf(-1) }
    var marqueeStartCanvas by remember { mutableStateOf<PointF?>(null) }
    var marqueeEndCanvas by remember { mutableStateOf<PointF?>(null) }
    val activeShapeBuilderTouched = remember { mutableStateListOf<String>() }
    val activeShapeBuilderStroke = remember { mutableStateListOf<Pair<Float, Float>>() }
    var activeTouchScreenX by remember { mutableFloatStateOf(-1f) }
    var activeTouchScreenY by remember { mutableFloatStateOf(-1f) }
    var isPointerDown by remember { mutableStateOf(false) }
    var loupeSampledColor by remember { mutableIntStateOf(artboardColor) }
    var activeMeshNodeDragIdx by remember { mutableStateOf(-1) }
    var activePuppetPinId by remember { mutableStateOf<String?>(null) }
    var activeFreeformPinDragIdx by remember { mutableStateOf(-1) }
    var activeWidthStopT by remember { mutableFloatStateOf(-1f) }
    var activeWidthAnchorLocal by remember { mutableStateOf<PointF?>(null) }
    val activeRetouchPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val activePrimaryDrawNodes = remember { mutableStateListOf<PathShapeNode>() }
    var liveRetouchBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var liveRetouchCloneSrcBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var liveRetouchLayerId by remember { mutableStateOf<String?>(null) }
    var liveRetouchTick by remember { mutableIntStateOf(0) }
    var lastLiveRetouchMs by remember { mutableLongStateOf(0L) }

    fun clearLiveRetouchPreview() {
        liveRetouchLayerId = null
        liveRetouchBitmap?.let { if (!it.isRecycled) it.recycle() }
        liveRetouchBitmap = null
        liveRetouchCloneSrcBitmap?.let { if (!it.isRecycled) it.recycle() }
        liveRetouchCloneSrcBitmap = null
    }

    fun startLiveRetouchPreview(targetImg: DesignLayer, needCloneCopy: Boolean) {
        clearLiveRetouchPreview()
        liveRetouchLayerId = targetImg.id
        coroutineScope.launch(Dispatchers.Default) {
            val preview = loadLayerBitmapForRetouch(context, targetImg.imageAssetUri, maxDim = 512) ?: return@launch
            val cloneCopy = if (needCloneCopy) preview.copy(Bitmap.Config.ARGB_8888, false) else null
            withContext(Dispatchers.Main) {
                if (liveRetouchLayerId == targetImg.id && isPointerDown) {
                    liveRetouchBitmap = preview
                    liveRetouchCloneSrcBitmap = cloneCopy
                    liveRetouchTick++
                } else {
                    preview.recycle()
                    cloneCopy?.recycle()
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { clearLiveRetouchPreview() }
    }

    val shapeBuilderRegions = remember(layers, selectedIds, activeTool) {
        if (activeTool == ToolType.SHAPE_BUILDER) {
            val selectedTop = layers.filter { it.id in selectedIds && it.groupId == null && it.visible && !it.locked }
            if (selectedTop.isNotEmpty()) IllustratorGeometryEngine.partitionOverlappingLayers(selectedTop)
            else emptyList()
        } else emptyList()
    }
    val currentShapeBuilderRegions by rememberUpdatedState(shapeBuilderRegions)

    fun sampleCanvasPixelAt(cx: Float, cy: Float): Int {
        return try {
            val tempBmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            val tempCanvas = Canvas(tempBmp)
            tempCanvas.translate(-cx, -cy)
            drawingEngine.drawArtboardBackground(
                canvas = tempCanvas,
                width = currentArtboardWidth,
                height = currentArtboardHeight,
                bgType = currentArtboardBgType,
                color = artboardColor,
                colorEnd = currentArtboardColorEnd,
                gradientAngle = currentArtboardGradientAngle,
                imageUri = currentArtboardImageUri,
                drawCheckerboard = false
            )
            drawingEngine.render(
                tempCanvas,
                currentLayers,
                emptySet(),
                1f,
                ToolType.SELECT,
                false
            )
            val pixel = tempBmp.getPixel(0, 0)
            tempBmp.recycle()
            pixel
        } catch (_: Exception) {
            artboardColor
        }
    }

    // S-Pen Hover State
    var hoverX by remember { mutableStateOf(-1f) }
    var hoverY by remember { mutableStateOf(-1f) }
    var hoverActive by remember { mutableStateOf(false) }

    // Per-Layer GPU Hardware RenderNode Pipeline (API 29+) + Live FPS Telemetry
    val hardwarePipelineEnabled = android.os.Build.VERSION.SDK_INT >= 29 &&
        currentUseHardwarePipeline &&
        !currentForceCpuFallback
    val scratchViewportRect = remember { RectF() }
    val pooledArtboardRect = remember { RectF() }
    val pooledArtboardBorderPaint = remember {
        Paint().apply {
            color = 0xFF2A2B3D.toInt()
            style = Paint.Style.STROKE
        }
    }
    val pooledGridPaint = remember {
        Paint().apply {
            color = 0x332A2B3D
            style = Paint.Style.STROKE
        }
    }
    val pooledSelectionOutlinePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF263CD9.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
    }
    val pooledSelectionBorderPath = remember { Path() }
    val pooledSelectionRodPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF263CD9.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
    }
    val pooledHandleCorePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
    }
    val pooledHandleEdgePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF263CD9.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
    }
    val pooledLiveShapeDiamondFill = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFAB00.toInt()
            style = Paint.Style.FILL
        }
    }
    val pooledLiveShapeDiamondStroke = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
        }
    }
    val pooledDiamondPath = remember { Path() }
    val pooledWidgetCalloutTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
    }
    val pooledWidgetCalloutBgPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6161B2E.toInt()
            style = Paint.Style.FILL
        }
    }
    val pooledWidgetCalloutBorderPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFB300.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
    }
    val pooledWidgetCalloutRect = remember { RectF() }
    val pooledPenRubberPath = remember { Path() }
    val pooledPenRubberPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCC00BCD4.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            pathEffect = DashPathEffect(floatArrayOf(10f, 7f), 0f)
        }
    }
    val pooledStylusCursorPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF00BCD4.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
    }
    val pooledRulerBgPaint = remember {
        Paint().apply {
            color = 0xE61C1D2A.toInt()
            style = Paint.Style.FILL
        }
    }
    val pooledRulerBorderPaint = remember {
        Paint().apply {
            color = 0xFF3A3C52.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
    }
    val pooledRulerTickPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFB0B4CC.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
    }
    val pooledRulerLabelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFDCE0F5.toInt()
            typeface = Typeface.MONOSPACE
        }
    }
    val pooledSymmetryAxisPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xAA00E5FF.toInt()
            style = Paint.Style.STROKE
        }
    }
    val pooledSymmetryPivotPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF00E5FF.toInt()
            style = Paint.Style.FILL
        }
    }
    val pooledQuadOutlinePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF00BCD4.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
    }
    val pooledQuadMeshPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x9900BCD4.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        }
    }
    val pooledQuadPath = remember { Path() }
    val pooledPinHaloPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x4400BCD4
            style = Paint.Style.FILL
        }
    }
    val pooledPinFillPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
    }
    val pooledPinStrokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF00BCD4.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
    }
    val pooledPinActiveFill = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF263CD9.toInt()
            style = Paint.Style.FILL
        }
    }
    // Pre-warm image/texture bitmaps off the UI thread whenever layer assets change
    LaunchedEffect(layers, artboardImageUri) {
        withContext(Dispatchers.IO) {
            drawingEngine.prefetchLayerBitmaps(layers, artboardImageUri)
        }
    }
    val spatialIndex = remember { CanvasSpatialIndex() }
    val strokeOneEuroFilter = remember { OneEuroFilter2D() }
    var lastFrameNanos by remember { mutableLongStateOf(0L) }
    var smoothedFps by remember { mutableFloatStateOf(60f) }
    var smoothedDrawMs by remember { mutableFloatStateOf(4.2f) }
    var hudStatsText by remember { mutableStateOf("60 FPS · GPU · 120Hz OK") }

    fun screenToCanvas(sx: Float, sy: Float): PointF {
        val cx = (sx - currentPanX) / currentZoom
        val cy = (sy - currentPanY) / currentZoom
        return PointF(cx, cy)
    }

    fun getAngleBetweenPoints(cx: Float, cy: Float, tx: Float, ty: Float): Float {
        val rad = atan2((ty - cy).toDouble(), (tx - cx).toDouble())
        return Math.toDegrees(rad).toFloat()
    }

    fun hitTestTopLevelLayer(canvasPt: PointF): DesignLayer? {
        spatialIndex.rebuildIfChanged(currentLayers)
        return spatialIndex.hitTestTopmost(canvasPt.x, canvasPt.y)
    }

    fun toolToShapeLayerType(tool: ToolType): LayerType? = when (tool) {
        ToolType.RECTANGLE -> LayerType.RECTANGLE
        ToolType.CIRCLE -> LayerType.CIRCLE
        ToolType.TRIANGLE -> LayerType.TRIANGLE
        ToolType.POLYGON -> LayerType.POLYGON
        ToolType.STAR -> LayerType.STAR
        ToolType.COG -> LayerType.COG
        ToolType.CLOUD -> LayerType.CLOUD
        ToolType.DONUT -> LayerType.DONUT
        ToolType.ARROW -> LayerType.ARROW
        ToolType.HEART -> LayerType.HEART
        ToolType.CALLOUT -> LayerType.CALLOUT
        ToolType.CROSS -> LayerType.CROSS
        ToolType.SHIELD -> LayerType.SHIELD
        ToolType.ISOMETRIC_CUBE -> LayerType.ISOMETRIC_CUBE
        else -> null
    }

    Box(modifier = modifier.fillMaxSize()) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
            .graphicsLayer()
            .pointerInteropFilter { motionEvent ->
                // Hover tracking for stylus / mouse
                if (motionEvent.action == MotionEvent.ACTION_HOVER_MOVE) {
                    hoverX = motionEvent.x
                    hoverY = motionEvent.y
                    hoverActive = true
                    return@pointerInteropFilter true
                } else if (motionEvent.action == MotionEvent.ACTION_HOVER_EXIT) {
                    hoverActive = false
                    return@pointerInteropFilter true
                }

                val actionMasked = motionEvent.actionMasked

                // Multi-touch Pinch-to-Zoom & Two-Finger Pan
                if (motionEvent.pointerCount >= 2) {
                    val x0 = motionEvent.getX(0)
                    val y0 = motionEvent.getY(0)
                    val x1 = motionEvent.getX(1)
                    val y1 = motionEvent.getY(1)
                    val span = hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat().coerceAtLeast(1f)
                    val midX = (x0 + x1) / 2f
                    val midY = (y0 + y1) / 2f

                    when (actionMasked) {
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            dragMode = DragOperation.PINCH_PAN
                            draggingLayerId = null
                            activeHandleIndex = -1
                            activeNodeIndex = -1
                            activeHorizontalGuides = emptyList()
                            activeVerticalGuides = emptyList()
                            liveZoom = currentZoom
                            livePanX = currentPanX
                            livePanY = currentPanY
                            prevPinchSpan = span
                            prevPinchMidX = midX
                            prevPinchMidY = midY
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (dragMode == DragOperation.PINCH_PAN && prevPinchSpan > 1f) {
                                val scaleFactor = (span / prevPinchSpan).coerceIn(0.6f, 1.6f)
                                val nextZoom = (liveZoom * scaleFactor).coerceIn(0.1f, 32f)
                                val worldFocusX = (prevPinchMidX - livePanX) / liveZoom
                                val worldFocusY = (prevPinchMidY - livePanY) / liveZoom
                                val nextPanX = midX - worldFocusX * nextZoom
                                val nextPanY = midY - worldFocusY * nextZoom

                                liveZoom = nextZoom
                                livePanX = nextPanX
                                livePanY = nextPanY
                                prevPinchSpan = span
                                prevPinchMidX = midX
                                prevPinchMidY = midY

                                currentOnIntent(EditorIntent.SetZoom(nextZoom))
                                currentOnIntent(EditorIntent.SetPan(nextPanX, nextPanY))
                            } else {
                                dragMode = DragOperation.PINCH_PAN
                                liveZoom = currentZoom
                                livePanX = currentPanX
                                livePanY = currentPanY
                                prevPinchSpan = span
                                prevPinchMidX = midX
                                prevPinchMidY = midY
                            }
                        }
                        MotionEvent.ACTION_POINTER_UP -> {
                            // Keep PINCH_PAN locked until all fingers lift so releasing 1 finger doesn't drag a layer
                            prevPinchSpan = 0f
                        }
                    }
                    return@pointerInteropFilter true
                }

                // If we were pinching and one finger remains down until UP, ignore single-finger moves
                if (dragMode == DragOperation.PINCH_PAN) {
                    if (actionMasked == MotionEvent.ACTION_UP || actionMasked == MotionEvent.ACTION_CANCEL) {
                        dragMode = DragOperation.NONE
                        prevPinchSpan = 0f
                    }
                    return@pointerInteropFilter true
                }

                val touchX = motionEvent.x
                val touchY = motionEvent.y
                val canvPoint = screenToCanvas(touchX, touchY)

                val activeSelectedId = currentSelectedIds.firstOrNull()
                val activeSelectedLayer = currentLayers.find { it.id == activeSelectedId }

                when (actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        // Hardware Stylus Detection & Active Palm Rejection
                        val primaryToolType = motionEvent.getToolType(0)
                        if (primaryToolType == MotionEvent.TOOL_TYPE_STYLUS) {
                            stylusDetected = true
                        }
                        if (primaryToolType == MotionEvent.TOOL_TYPE_ERASER) {
                            return@pointerInteropFilter true
                        }
                        if (currentProDrawSettings.palmRejectionEnabled &&
                            stylusDetected &&
                            primaryToolType == MotionEvent.TOOL_TYPE_FINGER &&
                            currentActiveTool in setOf(ToolType.PENCIL, ToolType.PEN, ToolType.ERASER)
                        ) {
                            return@pointerInteropFilter true
                        }

                        isPointerDown = true
                        activeTouchScreenX = touchX
                        activeTouchScreenY = touchY
                        dragStartTouch.set(touchX, touchY)
                        dragStartCanvas.set(canvPoint.x, canvPoint.y)
                        didMoveDuringDrag = false
                        activeNodeIndex = -1
                        activeGuideIndex = -1
                        activeCropHandle = -1

                        // -1.5. Before/After Split Wipe Divider Hit-Test
                        if (currentBeforeAfterSplitEnabled) {
                            val splitScreenX = (currentArtboardWidth * currentBeforeAfterSplitRatio) * currentZoom + currentPanX
                            if (abs(touchX - splitScreenX) <= 34f) {
                                dragMode = DragOperation.SPLIT_WIPE_DRAG
                                return@pointerInteropFilter true
                            }
                        }

                        // -1.25. On-Canvas Interactive 3D Trackball Gizmo Hit-Test (Vector & Text 3D only)
                        if (currentGizmo3DActive &&
                            activeSelectedLayer != null &&
                            activeSelectedLayer.supportsTrue3D &&
                            activeSelectedLayer.is3DEnabled &&
                            !activeSelectedLayer.locked
                        ) {
                            val centerScreen = mapLayerLocalToScreen(
                                activeSelectedLayer.width * 0.5f,
                                activeSelectedLayer.height * 0.5f,
                                activeSelectedLayer,
                                currentZoom,
                                currentPanX,
                                currentPanY
                            )
                            val minGizmoR = with(density) { 58.dp.toPx() }
                            val maxGizmoR = with(density) { 124.dp.toPx() }
                            val gizmoR = (minOf(activeSelectedLayer.width, activeSelectedLayer.height) * currentZoom * 0.52f)
                                .coerceIn(minGizmoR, maxGizmoR)
                            val zRingR = gizmoR + with(density) { 18.dp.toPx() }
                            val distFromCenter = hypot((touchX - centerScreen.x).toDouble(), (touchY - centerScreen.y).toDouble()).toFloat()
                            val zBandTol = with(density) { 20.dp.toPx() }

                            if (abs(distFromCenter - zRingR) <= zBandTol) {
                                dragMode = DragOperation.TRACKBALL_3D_AXIS_Z
                                draggingLayerId = activeSelectedLayer.id
                                dragStart3DRotX = activeSelectedLayer.rotation3dX
                                dragStart3DRotY = activeSelectedLayer.rotation3dY
                                dragStart3DRotZ = activeSelectedLayer.rotation3dZ
                                return@pointerInteropFilter true
                            } else if (distFromCenter <= gizmoR + with(density) { 8.dp.toPx() }) {
                                dragMode = DragOperation.TRACKBALL_3D_ORBIT
                                draggingLayerId = activeSelectedLayer.id
                                dragStart3DRotX = activeSelectedLayer.rotation3dX
                                dragStart3DRotY = activeSelectedLayer.rotation3dY
                                dragStart3DRotZ = activeSelectedLayer.rotation3dZ
                                return@pointerInteropFilter true
                            }
                        }

                        // -1. Rulers & Draggable Guides Hit-Test
                        if (currentShowRulers) {
                            if (touchY <= rulerSizePx && touchX > rulerSizePx) {
                                val newIndex = currentHorizontalGuides.size
                                currentOnIntent(EditorIntent.AddGuide(isHorizontal = true, position = canvPoint.y))
                                dragMode = DragOperation.GUIDE_H_DRAG
                                activeGuideIndex = newIndex
                                return@pointerInteropFilter true
                            }
                            if (touchX <= rulerSizePx && touchY > rulerSizePx) {
                                val newIndex = currentVerticalGuides.size
                                currentOnIntent(EditorIntent.AddGuide(isHorizontal = false, position = canvPoint.x))
                                dragMode = DragOperation.GUIDE_V_DRAG
                                activeGuideIndex = newIndex
                                return@pointerInteropFilter true
                            }
                            if (currentActiveTool == ToolType.SELECT) {
                                val guideHitThresholdPx = 18f
                                val hitHIdx = currentHorizontalGuides.indexOfFirst { gy ->
                                    val screenY = gy * currentZoom + currentPanY
                                    abs(touchY - screenY) <= guideHitThresholdPx
                                }
                                if (hitHIdx >= 0) {
                                    dragMode = DragOperation.GUIDE_H_DRAG
                                    activeGuideIndex = hitHIdx
                                    return@pointerInteropFilter true
                                }
                                val hitVIdx = currentVerticalGuides.indexOfFirst { gx ->
                                    val screenX = gx * currentZoom + currentPanX
                                    abs(touchX - screenX) <= guideHitThresholdPx
                                }
                                if (hitVIdx >= 0) {
                                    dragMode = DragOperation.GUIDE_V_DRAG
                                    activeGuideIndex = hitVIdx
                                    return@pointerInteropFilter true
                                }
                            }
                        }

                        // -0.6 Interactive Keep (+) / Remove (-) Background Cutout Seed Brush
                        if (currentBgCutoutBrushMode != CutoutBrushMode.NONE &&
                            activeSelectedLayer != null &&
                            activeSelectedLayer.type == LayerType.IMAGE &&
                            !activeSelectedLayer.locked
                        ) {
                            val localPt = mapScreenToLayerLocal(
                                touchX,
                                touchY,
                                activeSelectedLayer,
                                currentZoom,
                                currentPanX,
                                currentPanY
                            )
                            val u = (localPt.first / activeSelectedLayer.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val v = (localPt.second / activeSelectedLayer.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            dragMode = DragOperation.BG_CUTOUT_BRUSH_DRAG
                            draggingLayerId = activeSelectedLayer.id
                            activeBgCutoutPoints.clear()
                            activeBgCutoutPoints.add(u to v)
                            return@pointerInteropFilter true
                        }

                        // -0.75 Live Intertwine & Overlap Weaving Gestures (Tap-to-Flip Zone or Freehand Lasso Weave)
                        if (currentIntertwineInputMode != IntertwineInputMode.OFF &&
                            activeSelectedLayer != null &&
                            !activeSelectedLayer.locked
                        ) {
                            if (currentIntertwineInputMode == IntertwineInputMode.TAP_ZONE) {
                                currentOnIntent(
                                    EditorIntent.AddIntertwineTapZone(
                                        layerId = activeSelectedLayer.id,
                                        artboardX = canvPoint.x,
                                        artboardY = canvPoint.y,
                                        radius = currentIntertwineZoneRadius
                                    )
                                )
                                return@pointerInteropFilter true
                            } else if (currentIntertwineInputMode == IntertwineInputMode.FREEHAND_LASSO) {
                                dragMode = DragOperation.INTERTWINE_LASSO_DRAG
                                draggingLayerId = activeSelectedLayer.id
                                activeIntertwineLassoPoints.clear()
                                activeIntertwineLassoPoints.add(canvPoint.x to canvPoint.y)
                                return@pointerInteropFilter true
                            }
                        }

                        // -0.58 Live On-Canvas Puppet Warp Pin Hit-Test & Tap-to-Pin Rigging
                        if (currentPuppetWarpEditMode && activeSelectedLayer != null && !activeSelectedLayer.locked) {
                            val lw = activeSelectedLayer.width.coerceAtLeast(1f)
                            val lh = activeSelectedLayer.height.coerceAtLeast(1f)
                            val pinHitR = 46f
                            val hitPin = activeSelectedLayer.puppetPins.firstOrNull { pin ->
                                val pt = mapLayerLocalToScreen(
                                    pin.currentU * lw,
                                    pin.currentV * lh,
                                    activeSelectedLayer,
                                    currentZoom,
                                    currentPanX,
                                    currentPanY
                                )
                                hypot((touchX - pt.x).toDouble(), (touchY - pt.y).toDouble()) <= pinHitR
                            }
                            if (hitPin != null) {
                                dragMode = DragOperation.PUPPET_PIN_DRAG
                                activePuppetPinId = hitPin.id
                                draggingLayerId = activeSelectedLayer.id
                                currentOnIntent(EditorIntent.SelectPuppetWarpPin(hitPin.id))
                                return@pointerInteropFilter true
                            }
                            val localTap = mapScreenToLayerLocal(touchX, touchY, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                            if (localTap.first in -lw * 0.25f..lw * 1.25f && localTap.second in -lh * 0.25f..lh * 1.25f) {
                                val newId = "pin_${java.util.UUID.randomUUID().toString().take(8)}"
                                val u = (localTap.first / lw).coerceIn(-0.25f, 1.25f)
                                val v = (localTap.second / lh).coerceIn(-0.25f, 1.25f)
                                currentOnIntent(EditorIntent.AddPuppetWarpPin(activeSelectedLayer.id, u, v, newId))
                                dragMode = DragOperation.PUPPET_PIN_DRAG
                                activePuppetPinId = newId
                                draggingLayerId = activeSelectedLayer.id
                                return@pointerInteropFilter true
                            }
                        }

                        // -0.55 Live On-Canvas Freeform Multi-Point Diffusion Gradient Pin Hit-Test
                        val freeformHandlesActive = (currentFreeformGradientEditMode || (currentGradientHandleEditMode && activeSelectedLayer?.freeformGradientEnabled == true))
                        if (freeformHandlesActive && activeSelectedLayer != null && !activeSelectedLayer.locked) {
                            val lw = activeSelectedLayer.width.coerceAtLeast(1f)
                            val lh = activeSelectedLayer.height.coerceAtLeast(1f)
                            val pins = if (activeSelectedLayer.freeformPins.isEmpty()) {
                                com.example.data.model.FreeformGradientPin.defaultQuadPins()
                            } else {
                                activeSelectedLayer.freeformPins
                            }
                            val hitR = 46f
                            val hitPinIdx = pins.indexOfFirst { pin ->
                                val pt = mapLayerLocalToScreen(
                                    pin.u * lw,
                                    pin.v * lh,
                                    activeSelectedLayer,
                                    currentZoom,
                                    currentPanX,
                                    currentPanY
                                )
                                hypot((touchX - pt.x).toDouble(), (touchY - pt.y).toDouble()) <= hitR
                            }
                            if (hitPinIdx >= 0) {
                                dragMode = DragOperation.FREEFORM_PIN_DRAG
                                activeFreeformPinDragIdx = hitPinIdx
                                draggingLayerId = activeSelectedLayer.id
                                currentOnIntent(EditorIntent.SelectFreeformGradientPin(hitPinIdx))
                                return@pointerInteropFilter true
                            }
                            if (currentFreeformGradientEditMode) {
                                val localTap = mapScreenToLayerLocal(touchX, touchY, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                                if (localTap.first in -lw * 0.15f..lw * 1.15f && localTap.second in -lh * 0.15f..lh * 1.15f) {
                                    val u = (localTap.first / lw).coerceIn(-0.15f, 1.15f)
                                    val v = (localTap.second / lh).coerceIn(-0.15f, 1.15f)
                                    val seedColor = pins.getOrNull(currentSelectedFreeformPinIndex.coerceIn(0, pins.lastIndex))?.colorArgb
                                        ?: activeSelectedLayer.fillColor
                                    val newPinIdx = pins.size
                                    currentOnIntent(EditorIntent.AddFreeformGradientPin(activeSelectedLayer.id, u, v, seedColor))
                                    dragMode = DragOperation.FREEFORM_PIN_DRAG
                                    activeFreeformPinDragIdx = newPinIdx
                                    draggingLayerId = activeSelectedLayer.id
                                    return@pointerInteropFilter true
                                }
                            }
                        }

                        // -0.5 On-Canvas Gradient Handle / 2D Gradient Mesh Vertex Hit-Test
                        if (currentGradientHandleEditMode && activeSelectedLayer != null && !activeSelectedLayer.locked) {
                            if (activeSelectedLayer.fillType == FillType.MESH_GRADIENT) {
                                val mesh = activeSelectedLayer.meshGradient ?: MeshGradientData()
                                val hitR = 46f
                                val hitNodeIdx = mesh.points.indexOfFirst { node ->
                                    val pt = mapLayerLocalToScreen(
                                        node.u * activeSelectedLayer.width,
                                        node.v * activeSelectedLayer.height,
                                        activeSelectedLayer,
                                        currentZoom,
                                        currentPanX,
                                        currentPanY
                                    )
                                    hypot((touchX - pt.x).toDouble(), (touchY - pt.y).toDouble()) <= hitR
                                }
                                if (hitNodeIdx >= 0) {
                                    dragMode = DragOperation.MESH_NODE_DRAG
                                    activeMeshNodeDragIdx = hitNodeIdx
                                    draggingLayerId = activeSelectedLayer.id
                                    currentOnIntent(EditorIntent.SelectMeshNode(hitNodeIdx))
                                    return@pointerInteropFilter true
                                }
                            } else {
                                val (gStart, gEnd) = computeGradientHandleLocalPoints(activeSelectedLayer)
                                val pStart = mapLayerLocalToScreen(gStart.x, gStart.y, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                                val pEnd = mapLayerLocalToScreen(gEnd.x, gEnd.y, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                                val hitR = 46f
                                if (hypot((touchX - pStart.x).toDouble(), (touchY - pStart.y).toDouble()) <= hitR) {
                                    dragMode = DragOperation.GRADIENT_START_DRAG
                                    draggingLayerId = activeSelectedLayer.id
                                    return@pointerInteropFilter true
                                }
                                if (hypot((touchX - pEnd.x).toDouble(), (touchY - pEnd.y).toDouble()) <= hitR) {
                                    dragMode = DragOperation.GRADIENT_END_DRAG
                                    draggingLayerId = activeSelectedLayer.id
                                    return@pointerInteropFilter true
                                }
                            }
                        }

                        // -0.4 On-Canvas Image Crop Handle Hit-Test
                        if (currentCropEditMode && activeSelectedLayer != null && activeSelectedLayer.type == LayerType.IMAGE && !activeSelectedLayer.locked) {
                            val cropHandles = computeCropHandleScreenPoints(activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                            val hitR = 44f
                            val hitCropIdx = cropHandles.indexOfFirst { pt ->
                                hypot((touchX - pt.x).toDouble(), (touchY - pt.y).toDouble()) <= hitR
                            }
                            if (hitCropIdx >= 0) {
                                dragMode = DragOperation.CROP_HANDLE_DRAG
                                activeCropHandle = hitCropIdx
                                draggingLayerId = activeSelectedLayer.id
                                return@pointerInteropFilter true
                            }
                        }

                        // -0.3 Drag-Box Marquee Multi-Select Mode
                        if (currentMarqueeSelectMode) {
                            dragMode = DragOperation.MARQUEE_SELECT
                            marqueeStartCanvas = PointF(canvPoint.x, canvPoint.y)
                            marqueeEndCanvas = PointF(canvPoint.x, canvPoint.y)
                            return@pointerInteropFilter true
                        }

                        // 0. Interactive Path Node & Bezier Handle Hit-Test (when a PATH layer is selected)
                        if (activeSelectedLayer != null &&
                            activeSelectedLayer.type == LayerType.PATH &&
                            !activeSelectedLayer.locked &&
                            (currentActiveTool == ToolType.PEN || currentActiveTool == ToolType.SELECT)
                        ) {
                            val nodeHitRadius = 32f
                            var matched = false
                            for (idx in activeSelectedLayer.pathNodes.indices) {
                                val node = activeSelectedLayer.pathNodes[idx]
                                val cp1Screen = mapLayerLocalToScreen(node.cp1x, node.cp1y, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                                val cp2Screen = mapLayerLocalToScreen(node.cp2x, node.cp2y, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                                val anchorScreen = mapLayerLocalToScreen(node.x, node.y, activeSelectedLayer, currentZoom, currentPanX, currentPanY)

                                val hasCp1 = node.cp1x != node.x || node.cp1y != node.y
                                val hasCp2 = node.cp2x != node.x || node.cp2y != node.y

                                if (hasCp1 && hypot((touchX - cp1Screen.x).toDouble(), (touchY - cp1Screen.y).toDouble()) <= nodeHitRadius) {
                                    dragMode = DragOperation.PATH_CP1_DRAG
                                    draggingLayerId = activeSelectedLayer.id
                                    activeNodeIndex = idx
                                    currentOnIntent(EditorIntent.SelectPathNode(idx))
                                    matched = true
                                    break
                                }
                                if (hasCp2 && hypot((touchX - cp2Screen.x).toDouble(), (touchY - cp2Screen.y).toDouble()) <= nodeHitRadius) {
                                    dragMode = DragOperation.PATH_CP2_DRAG
                                    draggingLayerId = activeSelectedLayer.id
                                    activeNodeIndex = idx
                                    currentOnIntent(EditorIntent.SelectPathNode(idx))
                                    matched = true
                                    break
                                }
                                if (hypot((touchX - anchorScreen.x).toDouble(), (touchY - anchorScreen.y).toDouble()) <= nodeHitRadius) {
                                    // If Pen tool taps the first node with >=3 nodes, close the path!
                                    if (currentActiveTool == ToolType.PEN && idx == 0 && activeSelectedLayer.pathNodes.size >= 3 && !activeSelectedLayer.pathClosed) {
                                        val closed = normalizePathLayer(activeSelectedLayer.copy(pathClosed = true))
                                        currentOnIntent(EditorIntent.UpdateLayer(closed, saveUndo = true))
                                        currentOnIntent(EditorIntent.SetTool(ToolType.SELECT))
                                        return@pointerInteropFilter true
                                    }
                                    dragMode = DragOperation.PATH_NODE_DRAG
                                    draggingLayerId = activeSelectedLayer.id
                                    activeNodeIndex = idx
                                    currentOnIntent(EditorIntent.SelectPathNode(idx))
                                    matched = true
                                    break
                                }
                            }
                            if (matched) return@pointerInteropFilter true
                        }

                        // 0.5 Interactive 4-Corner Perspective Dragging (PixelLab-style corner pins)
                        val perspectivePinActiveForLayer = currentPerspectiveEditMode || (activeSelectedLayer?.perspectivePinModeActive == true)
                        if (perspectivePinActiveForLayer && activeSelectedLayer != null && !activeSelectedLayer.locked) {
                            val w = activeSelectedLayer.width
                            val h = activeSelectedLayer.height
                            val pins = listOf(
                                mapLayerLocalToScreen(activeSelectedLayer.quadTopLeftX, activeSelectedLayer.quadTopLeftY, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapLayerLocalToScreen(w + activeSelectedLayer.quadTopRightX, activeSelectedLayer.quadTopRightY, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapLayerLocalToScreen(w + activeSelectedLayer.quadBottomRightX, h + activeSelectedLayer.quadBottomRightY, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapLayerLocalToScreen(activeSelectedLayer.quadBottomLeftX, h + activeSelectedLayer.quadBottomLeftY, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                            )
                            val pinHitRadius = 48f
                            var hitPin = -1
                            for (pIdx in pins.indices) {
                                if (hypot((touchX - pins[pIdx].x).toDouble(), (touchY - pins[pIdx].y).toDouble()) <= pinHitRadius) {
                                    hitPin = pIdx
                                    break
                                }
                            }
                            if (hitPin != -1) {
                                dragMode = DragOperation.PERSPECTIVE_CORNER_DRAG
                                activePerspectiveCorner = hitPin
                                draggingLayerId = activeSelectedLayer.id
                                return@pointerInteropFilter true
                            }
                        }

                        // 0.6 Interactive Bezier Polygon Mask Handle Dragging (PixelLab In/Out Mask)
                        if (currentBezierMaskEditMode && activeSelectedLayer != null && !activeSelectedLayer.locked && activeSelectedLayer.bezierMaskNodes.size >= 3) {
                            val maskHitRadius = 46f
                            var hitMaskIdx = -1
                            for (mIdx in activeSelectedLayer.bezierMaskNodes.indices) {
                                val node = activeSelectedLayer.bezierMaskNodes[mIdx]
                                val sc = mapLayerLocalToScreen(node.x, node.y, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                                if (hypot((touchX - sc.x).toDouble(), (touchY - sc.y).toDouble()) <= maskHitRadius) {
                                    hitMaskIdx = mIdx
                                    break
                                }
                            }
                            if (hitMaskIdx != -1) {
                                dragMode = DragOperation.BEZIER_MASK_NODE_DRAG
                                activeBezierMaskNode = hitMaskIdx
                                draggingLayerId = activeSelectedLayer.id
                                return@pointerInteropFilter true
                            }
                        }

                        // 1. Check Transform Handles & Live Shape Widgets on the currently selected layer (in SELECT mode)
                        if (!perspectivePinActiveForLayer && !currentPuppetWarpEditMode && !currentFreeformGradientEditMode && !currentBezierMaskEditMode && !currentGradientHandleEditMode && !currentCropEditMode && currentActiveTool == ToolType.SELECT && activeSelectedLayer != null && !activeSelectedLayer.locked) {
                            // 1a. Live On-Canvas Shape Widget Handles (Amber Diamonds)
                            val shapeWidgetPts = computeLiveShapeWidgetScreenPoints(
                                layer = activeSelectedLayer,
                                zoom = currentZoom,
                                panX = currentPanX,
                                panY = currentPanY
                            )
                            if (shapeWidgetPts.isNotEmpty()) {
                                val widgetHitRadius = (handleHitRadiusPx * 0.9f).coerceAtLeast(32f)
                                val hitWidgetIdx = shapeWidgetPts.indexOfFirst { pt ->
                                    hypot((touchX - pt.x).toDouble(), (touchY - pt.y).toDouble()) <= widgetHitRadius
                                }
                                if (hitWidgetIdx >= 0) {
                                    dragMode = DragOperation.LIVE_SHAPE_WIDGET_DRAG
                                    activeLiveShapeWidgetIndex = hitWidgetIdx
                                    draggingLayerId = activeSelectedLayer.id
                                    return@pointerInteropFilter true
                                }
                            }

                            val w = activeSelectedLayer.width
                            val h = activeSelectedLayer.height
                            val l = activeSelectedLayer.x
                            val r = l + w
                            val t = activeSelectedLayer.y
                            val b = t + h

                            val handlePoints = listOf(
                                mapArtboardToScreenRotated(l, t, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapArtboardToScreenRotated(l + w / 2f, t, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapArtboardToScreenRotated(r, t, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapArtboardToScreenRotated(r, t + h / 2f, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapArtboardToScreenRotated(r, b, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapArtboardToScreenRotated(l + w / 2f, b, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapArtboardToScreenRotated(l, b, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapArtboardToScreenRotated(l, t + h / 2f, activeSelectedLayer, currentZoom, currentPanX, currentPanY),
                                mapArtboardToScreenRotated(l + w / 2f, t - 40f / currentZoom, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                            )

                            var hitHandle = -1
                            var bestHandleDist = Double.MAX_VALUE
                            for (j in handlePoints.indices) {
                                val dist = hypot((touchX - handlePoints[j].x).toDouble(), (touchY - handlePoints[j].y).toDouble())
                                if (dist <= handleHitRadiusPx) {
                                    // Slightly favor the 4 corner handles when handles are tightly packed on small layers
                                    val weightedDist = if (LayerScaleEngine.isCornerHandle(j)) dist * 0.85 else dist
                                    if (weightedDist < bestHandleDist) {
                                        bestHandleDist = weightedDist
                                        hitHandle = j
                                    }
                                }
                            }

                            if (hitHandle != -1) {
                                dragMode = if (hitHandle == 8) DragOperation.ROTATE else DragOperation.SCALE
                                activeHandleIndex = hitHandle
                                draggingLayerId = activeSelectedId
                                dragStartLayerPosition.set(activeSelectedLayer.x, activeSelectedLayer.y)
                                dragStartLayerSize.set(activeSelectedLayer.width, activeSelectedLayer.height)
                                dragStartLayerRotation.value = activeSelectedLayer.rotation
                                dragStartTextSize.value = activeSelectedLayer.textSize
                                if (hitHandle != 8) {
                                    scaleDragSnapshot = LayerScaleEngine.captureSnapshot(
                                        rootLayer = activeSelectedLayer,
                                        allLayers = currentLayers,
                                        handleIndex = hitHandle
                                    )
                                    preScaleAllLayers = currentLayers
                                    lastScaledBatch = null
                                } else {
                                    scaleDragSnapshot = null
                                    preScaleAllLayers = null
                                    lastScaledBatch = null
                                }
                                return@pointerInteropFilter true
                            }
                        }

                        // 2. Active tool operations
                        val shapeType = toolToShapeLayerType(currentActiveTool)
                        if (shapeType != null) {
                            // Drag-to-draw shape!
                            val newId = java.util.UUID.randomUUID().toString()
                            val defaultFill = currentLayers.lastOrNull { it.fillColor != 0 }?.fillColor ?: 0xFF263CD9.toInt()
                            val label = shapeType.name.lowercase().replace("_", " ").replaceFirstChar { it.uppercase() }
                            val newShape = DesignLayer(
                                id = newId,
                                name = "$label ${currentLayers.size + 1}",
                                type = shapeType,
                                x = canvPoint.x,
                                y = canvPoint.y,
                                width = 2f,
                                height = 2f,
                                fillColor = defaultFill
                            )
                            dragMode = DragOperation.SHAPE_DRAW
                            draggingLayerId = newId
                            currentOnIntent(EditorIntent.AddLayer(shapeType, newShape))
                            return@pointerInteropFilter true
                        }

                        when (currentActiveTool) {
                            ToolType.SELECT -> {
                                val hitLayer = hitTestTopLevelLayer(canvPoint)
                                if (hitLayer != null) {
                                    dragMode = DragOperation.MOVE
                                    draggingLayerId = hitLayer.id
                                    if (hitLayer.id !in currentSelectedIds) {
                                        currentOnIntent(EditorIntent.SelectLayer(hitLayer.id, toggle = false))
                                    }
                                    dragStartLayerPosition.set(hitLayer.x, hitLayer.y)
                                } else {
                                    dragMode = DragOperation.PAN
                                    dragStartLayerPosition.set(currentPanX, currentPanY)
                                }
                            }
                            ToolType.ERASER -> {
                                if (activeSelectedLayer != null && !activeSelectedLayer.locked) {
                                    dragMode = DragOperation.ERASE
                                    activeEraserPoints.clear()
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                                    activeEraserPoints.add(localPt)
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Select a layer first to erase on it",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            ToolType.EYEDROPPER -> {
                                dragMode = DragOperation.EYEDROPPER_DRAG
                                loupeSampledColor = sampleCanvasPixelAt(canvPoint.x, canvPoint.y)
                            }
                            ToolType.SHAPE_BUILDER -> {
                                if (currentShapeBuilderRegions.isNotEmpty()) {
                                    dragMode = DragOperation.SHAPE_BUILDER_DRAG
                                    activeShapeBuilderTouched.clear()
                                    activeShapeBuilderStroke.clear()
                                    activeShapeBuilderStroke.add(canvPoint.x to canvPoint.y)
                                    val hitRegion = currentShapeBuilderRegions.firstOrNull {
                                        IllustratorGeometryEngine.hitTestShapeBuilderRegion(it, canvPoint.x, canvPoint.y)
                                    }
                                    if (hitRegion != null) {
                                        activeShapeBuilderTouched.add(hitRegion.id)
                                    }
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Select 2 or more overlapping shapes to use Shape Builder",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            ToolType.PENCIL -> {
                                val snappedStart = if (currentPerspectiveGridMode != PerspectiveGridMode.NONE) {
                                    com.example.ui.editor.PerspectiveGridEngine.snapPointToGrid(
                                        x = canvPoint.x,
                                        y = canvPoint.y,
                                        mode = currentPerspectiveGridMode,
                                        width = currentArtboardWidth,
                                        height = currentArtboardHeight,
                                        snapRadiusPx = 18f / currentZoom.coerceAtLeast(0.25f)
                                    )
                                } else canvPoint.x to canvPoint.y
                                val isStylus = motionEvent.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
                                strokeOneEuroFilter.reset()
                                strokeOneEuroFilter.filter(
                                    snappedStart.first,
                                    snappedStart.second,
                                    motionEvent.eventTime,
                                    currentProDrawSettings.smoothing
                                )
                                val rawPressure = if (currentProDrawSettings.pressureSensitivityEnabled) {
                                    val p = motionEvent.pressure
                                    val scaled = if (isStylus) p * 1.45f else p
                                    if (scaled > 0.01f) scaled.coerceIn(0.22f, 2.2f) else 1f
                                } else 1f
                                val tiltRad = motionEvent.getAxisValue(MotionEvent.AXIS_TILT)
                                val dynamicBrushAngle = currentProDrawSettings.brushAngle +
                                    Math.toDegrees(tiltRad.toDouble()).toFloat() * 0.45f
                                val initialNode = PathShapeNode(
                                    x = snappedStart.first,
                                    y = snappedStart.second,
                                    cp1x = snappedStart.first,
                                    cp1y = snappedStart.second,
                                    cp2x = snappedStart.first,
                                    cp2y = snappedStart.second,
                                    isSmooth = false,
                                    isMoveTo = true,
                                    pressure = rawPressure
                                )
                                dragMode = DragOperation.PENCIL_DRAW
                                val drawCfg = currentProDrawSettings
                                val dashLen = when {
                                    drawCfg.dottedEnabled -> (drawCfg.brushSize * 0.2f).coerceAtLeast(1f)
                                    drawCfg.dashedEnabled -> (drawCfg.brushSize * 2.5f).coerceAtLeast(8f)
                                    else -> 0f
                                }
                                val dashGap = when {
                                    drawCfg.dottedEnabled -> (drawCfg.brushSize * 1.6f).coerceAtLeast(6f)
                                    drawCfg.dashedEnabled -> (drawCfg.brushSize * 1.5f).coerceAtLeast(6f)
                                    else -> 0f
                                }
                                val newId = java.util.UUID.randomUUID().toString()
                                activePrimaryDrawNodes.clear()
                                activePrimaryDrawNodes.add(initialNode)
                                val pivotX = currentArtboardWidth * drawCfg.symmetryPivotX
                                val pivotY = currentArtboardHeight * drawCfg.symmetryPivotY
                                val startNodes = SymmetryDrawingEngine.buildSymmetricCompoundNodes(
                                    primaryNodes = activePrimaryDrawNodes.toList(),
                                    mode = drawCfg.symmetryMode,
                                    radialAxes = drawCfg.radialAxes,
                                    pivotX = pivotX,
                                    pivotY = pivotY
                                )
                                val pencilLayer = DesignLayer(
                                    id = newId,
                                    name = when {
                                        drawCfg.symmetryMode != SymmetryMode.NONE -> "${drawCfg.symmetryMode.label} Draw ${currentLayers.count { it.type == LayerType.PATH } + 1}"
                                        drawCfg.brushNibType != BrushNibType.STANDARD -> "${drawCfg.brushNibType.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }} ${currentLayers.count { it.type == LayerType.PATH } + 1}"
                                        drawCfg.neonGlowEnabled -> "Neon Draw ${currentLayers.count { it.type == LayerType.PATH } + 1}"
                                        else -> "Draw ${currentLayers.count { it.type == LayerType.PATH } + 1}"
                                    },
                                    type = LayerType.PATH,
                                    x = 0f,
                                    y = 0f,
                                    width = currentArtboardWidth,
                                    height = currentArtboardHeight,
                                    strokeColor = drawCfg.brushColor,
                                    strokeWidth = drawCfg.brushSize,
                                    strokeCap = StrokeCapStyle.ROUND,
                                    strokeDashLength = dashLen,
                                    strokeDashGap = dashGap,
                                    brushNibType = drawCfg.brushNibType,
                                    brushAngle = dynamicBrushAngle,
                                    fillColor = if (drawCfg.fillInsideEnabled) drawCfg.brushColor else 0,
                                    fillEnabled = drawCfg.fillInsideEnabled,
                                    pathClosed = drawCfg.fillInsideEnabled,
                                    shadowEnabled = drawCfg.neonGlowEnabled,
                                    shadowColor = drawCfg.neonGlowColor,
                                    shadowBlur = drawCfg.neonGlowRadius,
                                    shadowOffsetX = 0f,
                                    shadowOffsetY = 0f,
                                    shadowOuterGlow = drawCfg.neonGlowEnabled,
                                    pathNodes = startNodes
                                )
                                draggingLayerId = newId
                                currentOnIntent(EditorIntent.AddLayer(LayerType.PATH, pencilLayer))
                            }
                            ToolType.CLONE_STAMP -> {
                                val targetImg = (activeSelectedLayer?.takeIf { it.type == LayerType.IMAGE && !it.locked }
                                    ?: hitTestTopLevelLayer(canvPoint)?.takeIf { it.type == LayerType.IMAGE && !it.locked })
                                if (targetImg != null) {
                                    if (targetImg.id !in currentSelectedIds) {
                                        currentOnIntent(EditorIntent.SelectLayer(targetImg.id, toggle = false))
                                    }
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, targetImg, currentZoom, currentPanX, currentPanY)
                                    if (currentCloneSourcePoint == null) {
                                        currentOnIntent(EditorIntent.SetCloneSourcePoint(localPt))
                                        android.widget.Toast.makeText(
                                            context,
                                            "Clone source set — drag to heal/clone",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        dragMode = DragOperation.CLONE_STAMP_DRAG
                                        draggingLayerId = targetImg.id
                                        activeRetouchPoints.clear()
                                        activeRetouchPoints.add(localPt)
                                        startLiveRetouchPreview(targetImg, needCloneCopy = true)
                                    }
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Select a photo layer first to use Clone Stamp / Healing",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            ToolType.LIQUIFY -> {
                                val targetImg = (activeSelectedLayer?.takeIf { it.type == LayerType.IMAGE && !it.locked }
                                    ?: hitTestTopLevelLayer(canvPoint)?.takeIf { it.type == LayerType.IMAGE && !it.locked })
                                if (targetImg != null) {
                                    if (targetImg.id !in currentSelectedIds) {
                                        currentOnIntent(EditorIntent.SelectLayer(targetImg.id, toggle = false))
                                    }
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, targetImg, currentZoom, currentPanX, currentPanY)
                                    dragMode = DragOperation.LIQUIFY_DRAG
                                    draggingLayerId = targetImg.id
                                    activeRetouchPoints.clear()
                                    activeRetouchPoints.add(localPt)
                                    startLiveRetouchPreview(targetImg, needCloneCopy = false)
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Select a photo layer first to use Liquify Warp",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            ToolType.DODGE, ToolType.BURN, ToolType.SMUDGE -> {
                                val targetImg = (activeSelectedLayer?.takeIf { it.type == LayerType.IMAGE && !it.locked }
                                    ?: hitTestTopLevelLayer(canvPoint)?.takeIf { it.type == LayerType.IMAGE && !it.locked })
                                if (targetImg != null) {
                                    if (targetImg.id !in currentSelectedIds) {
                                        currentOnIntent(EditorIntent.SelectLayer(targetImg.id, toggle = false))
                                    }
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, targetImg, currentZoom, currentPanX, currentPanY)
                                    dragMode = when (currentActiveTool) {
                                        ToolType.DODGE -> DragOperation.DODGE_DRAG
                                        ToolType.BURN -> DragOperation.BURN_DRAG
                                        else -> DragOperation.SMUDGE_DRAG
                                    }
                                    draggingLayerId = targetImg.id
                                    activeRetouchPoints.clear()
                                    activeRetouchPoints.add(localPt)
                                    startLiveRetouchPreview(targetImg, needCloneCopy = false)
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Select a photo layer first to use ${currentActiveTool.name.lowercase().replaceFirstChar { it.uppercase() }}",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            ToolType.MAGIC_WAND -> {
                                val targetImg = (activeSelectedLayer?.takeIf { it.type == LayerType.IMAGE && !it.locked }
                                    ?: hitTestTopLevelLayer(canvPoint)?.takeIf { it.type == LayerType.IMAGE && !it.locked })
                                if (targetImg != null) {
                                    if (targetImg.id !in currentSelectedIds) {
                                        currentOnIntent(EditorIntent.SelectLayer(targetImg.id, toggle = false))
                                    }
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, targetImg, currentZoom, currentPanX, currentPanY)
                                    val cfg = currentRetouchSettings
                                    coroutineScope.launch(Dispatchers.Default) {
                                        val bmp = loadLayerBitmapForRetouch(context, targetImg.imageAssetUri) ?: return@launch
                                        val px = ((localPt.first / targetImg.width.coerceAtLeast(1f)) * bmp.width)
                                            .roundToInt().coerceIn(0, bmp.width - 1)
                                        val py = ((localPt.second / targetImg.height.coerceAtLeast(1f)) * bmp.height)
                                            .roundToInt().coerceIn(0, bmp.height - 1)
                                        val res = ProRetouchEngine.computeMagicWandMask(
                                            source = bmp,
                                            seedX = px,
                                            seedY = py,
                                            tolerance = cfg.magicWandTolerance,
                                            contiguous = cfg.magicWandContiguous
                                        )
                                        val localContours = res.contourNormalized.map { (nx, ny) ->
                                            (nx * targetImg.width) to (ny * targetImg.height)
                                        }
                                        bmp.recycle()
                                        withContext(Dispatchers.Main) {
                                            currentOnIntent(
                                                EditorIntent.SetMagicWandSelection(
                                                    layerId = targetImg.id,
                                                    maskWidth = res.width,
                                                    maskHeight = res.height,
                                                    mask = res.mask,
                                                    contours = localContours
                                                )
                                            )
                                        }
                                    }
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Tap a photo layer to select matching pixels with Magic Wand",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            ToolType.LASSO -> {
                                val targetImg = (activeSelectedLayer?.takeIf { it.type == LayerType.IMAGE && !it.locked }
                                    ?: hitTestTopLevelLayer(canvPoint)?.takeIf { it.type == LayerType.IMAGE && !it.locked })
                                if (targetImg != null) {
                                    if (targetImg.id !in currentSelectedIds) {
                                        currentOnIntent(EditorIntent.SelectLayer(targetImg.id, toggle = false))
                                    }
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, targetImg, currentZoom, currentPanX, currentPanY)
                                    if (currentLassoMode == LassoMode.FREEHAND) {
                                        activeLassoPoints.clear()
                                        activeLassoPoints.add(localPt)
                                        activeLassoLayerId = targetImg.id
                                        draggingLayerId = targetImg.id
                                        dragMode = DragOperation.LASSO_DRAG
                                    } else {
                                        // Polygonal Lasso: tap vertices, tap near start vertex to close & rasterize
                                        if (activeLassoLayerId != targetImg.id) {
                                            activeLassoPoints.clear()
                                            activeLassoLayerId = targetImg.id
                                        }
                                        val firstPt = activeLassoPoints.firstOrNull()
                                        val closeThresh = 24f / currentZoom.coerceAtLeast(0.25f)
                                        if (firstPt != null && activeLassoPoints.size >= 3 &&
                                            hypot((localPt.first - firstPt.first).toDouble(), (localPt.second - firstPt.second).toDouble()) <= closeThresh
                                        ) {
                                            val polyLocal = activeLassoPoints.toList()
                                            activeLassoPoints.clear()
                                            val normPoly = polyLocal.map { (lx, ly) ->
                                                (lx / targetImg.width.coerceAtLeast(1f)).coerceIn(0f, 1f) to
                                                    (ly / targetImg.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                            }
                                            coroutineScope.launch(Dispatchers.Default) {
                                                val bmp = loadLayerBitmapForRetouch(context, targetImg.imageAssetUri) ?: return@launch
                                                val res = PhotoCompositingEngine.buildLassoSelectionMask(bmp.width, bmp.height, normPoly)
                                                bmp.recycle()
                                                val localContours = res.contourNormalized.map { (nx, ny) ->
                                                    (nx * targetImg.width) to (ny * targetImg.height)
                                                }
                                                withContext(Dispatchers.Main) {
                                                    currentOnIntent(
                                                        EditorIntent.SetLassoSelection(
                                                            layerId = targetImg.id,
                                                            maskWidth = res.width,
                                                            maskHeight = res.height,
                                                            mask = res.mask,
                                                            contours = localContours,
                                                            polygonNorm = normPoly
                                                        )
                                                    )
                                                }
                                            }
                                        } else {
                                            activeLassoPoints.add(localPt)
                                        }
                                    }
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Select or tap a photo layer to draw a Lasso selection",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            ToolType.WIDTH_TOOL -> {
                                val targetVec = (activeSelectedLayer?.takeIf {
                                    !it.locked && it.type != LayerType.IMAGE && it.type != LayerType.TEXT && it.type != LayerType.ADJUSTMENT
                                } ?: hitTestTopLevelLayer(canvPoint)?.takeIf {
                                    !it.locked && it.type != LayerType.IMAGE && it.type != LayerType.TEXT && it.type != LayerType.ADJUSTMENT
                                })
                                if (targetVec != null) {
                                    if (targetVec.id !in currentSelectedIds) {
                                        currentOnIntent(EditorIntent.SelectLayer(targetVec.id, toggle = false))
                                    }
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, targetVec, currentZoom, currentPanX, currentPanY)
                                    val samples = sampleWidthToolHandles(targetVec)
                                    val halfStroke = targetVec.strokeWidth.coerceAtLeast(4f) * 0.5f
                                    val hitIdx = samples.indexOfFirst { s ->
                                        val p1 = mapLayerLocalToScreen(
                                            s.centerX + s.normalX * halfStroke * s.multiplier,
                                            s.centerY + s.normalY * halfStroke * s.multiplier,
                                            targetVec, currentZoom, currentPanX, currentPanY
                                        )
                                        val p2 = mapLayerLocalToScreen(
                                            s.centerX - s.normalX * halfStroke * s.multiplier,
                                            s.centerY - s.normalY * halfStroke * s.multiplier,
                                            targetVec, currentZoom, currentPanX, currentPanY
                                        )
                                        val pc = mapLayerLocalToScreen(s.centerX, s.centerY, targetVec, currentZoom, currentPanX, currentPanY)
                                        hypot((touchX - p1.x).toDouble(), (touchY - p1.y).toDouble()) <= 44.0 ||
                                            hypot((touchX - p2.x).toDouble(), (touchY - p2.y).toDouble()) <= 44.0 ||
                                            hypot((touchX - pc.x).toDouble(), (touchY - pc.y).toDouble()) <= 38.0
                                    }
                                    val hitExisting = if (hitIdx >= 0) samples[hitIdx] else null
                                    val chosen = if (hitExisting != null) {
                                        if (targetVec.customWidthStops.isNotEmpty() && hitIdx in targetVec.customWidthStops.indices) {
                                            currentOnIntent(EditorIntent.SelectWidthStop(hitIdx))
                                        } else {
                                            currentOnIntent(EditorIntent.SelectWidthStop(null))
                                        }
                                        hitExisting.t to PointF(hitExisting.centerX, hitExisting.centerY)
                                    } else {
                                        currentOnIntent(EditorIntent.SelectWidthStop(null))
                                        findNearestPathT(targetVec, localPt.first, localPt.second)
                                    }
                                    if (chosen != null) {
                                        dragMode = DragOperation.WIDTH_STOP_DRAG
                                        draggingLayerId = targetVec.id
                                        activeWidthStopT = chosen.first
                                        activeWidthAnchorLocal = chosen.second
                                    }
                                } else {
                                    currentOnIntent(EditorIntent.SelectWidthStop(null))
                                    android.widget.Toast.makeText(
                                        context,
                                        "Select a vector stroke or path to drag Variable Width handles",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            ToolType.SCISSORS -> {
                                val hit = hitTestTopLevelLayer(canvPoint) ?: activeSelectedLayer
                                if (hit != null && !hit.locked) {
                                    currentOnIntent(EditorIntent.SplitPathWithScissors(hit.id, canvPoint.x, canvPoint.y))
                                    android.widget.Toast.makeText(
                                        context,
                                        "Split '${hit.name}' with Scissors",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Tap a vector shape or path outline to split it",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            ToolType.KNIFE -> {
                                dragMode = DragOperation.KNIFE_SLICE
                                activeKnifePoints.clear()
                                activeKnifePoints.add(canvPoint.x to canvPoint.y)
                            }
                            ToolType.PEN -> {
                                val activePathLayer = if (activeSelectedLayer != null &&
                                    activeSelectedLayer.type == LayerType.PATH &&
                                    !activeSelectedLayer.locked &&
                                    !activeSelectedLayer.pathClosed
                                ) {
                                    activeSelectedLayer
                                } else null

                                if (activePathLayer != null) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, activePathLayer, currentZoom, currentPanX, currentPanY)
                                    val newNode = PathShapeNode(
                                        x = localPt.first,
                                        y = localPt.second,
                                        cp1x = localPt.first,
                                        cp1y = localPt.second,
                                        cp2x = localPt.first,
                                        cp2y = localPt.second,
                                        isSmooth = true,
                                        isMoveTo = activePathLayer.pathNodes.isEmpty()
                                    )
                                    dragMode = DragOperation.DRAW
                                    draggingLayerId = activePathLayer.id
                                    val currentNodes = activePathLayer.pathNodes.toMutableList()
                                    currentNodes.add(newNode)
                                    currentOnIntent(EditorIntent.UpdateLayer(activePathLayer.copy(pathNodes = currentNodes), saveUndo = false))
                                } else {
                                    val initialNode = PathShapeNode(
                                        x = canvPoint.x,
                                        y = canvPoint.y,
                                        cp1x = canvPoint.x,
                                        cp1y = canvPoint.y,
                                        cp2x = canvPoint.x,
                                        cp2y = canvPoint.y,
                                        isSmooth = true,
                                        isMoveTo = true
                                    )
                                    dragMode = DragOperation.DRAW
                                    val activeStrokeColor = if (activeSelectedLayer != null && activeSelectedLayer.strokeColor != 0) {
                                        activeSelectedLayer.strokeColor
                                    } else {
                                        0xFF263CD9.toInt()
                                    }
                                    val activeStrokeWidth = if (activeSelectedLayer != null && activeSelectedLayer.strokeWidth > 0f) {
                                        activeSelectedLayer.strokeWidth
                                    } else {
                                        8f
                                    }
                                    val newId = java.util.UUID.randomUUID().toString()
                                    val pathLayer = DesignLayer(
                                        id = newId,
                                        name = "Path ${currentLayers.count { it.type == LayerType.PATH } + 1}",
                                        type = LayerType.PATH,
                                        x = 0f,
                                        y = 0f,
                                        width = currentArtboardWidth,
                                        height = currentArtboardHeight,
                                        strokeColor = activeStrokeColor,
                                        strokeWidth = activeStrokeWidth,
                                        fillColor = 0,
                                        fillEnabled = false,
                                        pathNodes = listOf(initialNode)
                                    )
                                    draggingLayerId = newId
                                    currentOnIntent(EditorIntent.AddLayer(LayerType.PATH, pathLayer))
                                }
                            }
                            ToolType.TEXT -> {
                                val textId = java.util.UUID.randomUUID().toString()
                                val newTextLayer = DesignLayer(
                                    id = textId,
                                    name = "Text ${currentLayers.count { it.type == LayerType.TEXT } + 1}",
                                    type = LayerType.TEXT,
                                    x = canvPoint.x - 110f,
                                    y = canvPoint.y - 32f,
                                    width = 220f,
                                    height = 64f,
                                    text = "Double Tap to Edit",
                                    textSize = 28f,
                                    fillColor = 0xFF181926.toInt(),
                                    strokeColor = 0
                                )
                                currentOnIntent(EditorIntent.AddLayer(LayerType.TEXT, newTextLayer))
                                currentOnIntent(EditorIntent.SetTool(ToolType.SELECT))
                            }
                            else -> {}
                        }
                    }

                    MotionEvent.ACTION_MOVE -> {
                        activeTouchScreenX = touchX
                        activeTouchScreenY = touchY
                        val dxTouch = touchX - dragStartTouch.x
                        val dyTouch = touchY - dragStartTouch.y
                        if (hypot(dxTouch.toDouble(), dyTouch.toDouble()) > 10.0) {
                            didMoveDuringDrag = true
                        }
                        val dxCanvas = dxTouch / currentZoom
                        val dyCanvas = dyTouch / currentZoom

                        val draggingLayer = currentLayers.find { it.id == draggingLayerId } ?: activeSelectedLayer

                        when (dragMode) {
                            DragOperation.GUIDE_H_DRAG -> {
                                if (activeGuideIndex >= 0) {
                                    currentOnIntent(EditorIntent.UpdateGuide(isHorizontal = true, index = activeGuideIndex, position = canvPoint.y))
                                }
                            }
                            DragOperation.GUIDE_V_DRAG -> {
                                if (activeGuideIndex >= 0) {
                                    currentOnIntent(EditorIntent.UpdateGuide(isHorizontal = false, index = activeGuideIndex, position = canvPoint.x))
                                }
                            }
                            DragOperation.PAN -> {
                                val nx = dragStartLayerPosition.x + dxTouch
                                val ny = dragStartLayerPosition.y + dyTouch
                                currentOnIntent(EditorIntent.SetPan(nx, ny))
                            }
                            DragOperation.SHAPE_DRAW -> {
                                if (draggingLayer != null) {
                                    val x1 = minOf(dragStartCanvas.x, canvPoint.x)
                                    val y1 = minOf(dragStartCanvas.y, canvPoint.y)
                                    val w = abs(canvPoint.x - dragStartCanvas.x).coerceAtLeast(4f)
                                    val h = abs(canvPoint.y - dragStartCanvas.y).coerceAtLeast(4f)
                                    currentOnIntent(
                                        EditorIntent.UpdateLayer(
                                            draggingLayer.copy(x = x1, y = y1, width = w, height = h),
                                            saveUndo = false
                                        )
                                    )
                                }
                            }
                            DragOperation.PATH_NODE_DRAG -> {
                                if (draggingLayer != null && activeNodeIndex in draggingLayer.pathNodes.indices) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val nodes = draggingLayer.pathNodes.toMutableList()
                                    val old = nodes[activeNodeIndex]
                                    val ndx = localPt.first - old.x
                                    val ndy = localPt.second - old.y
                                    nodes[activeNodeIndex] = old.copy(
                                        x = localPt.first,
                                        y = localPt.second,
                                        cp1x = old.cp1x + ndx,
                                        cp1y = old.cp1y + ndy,
                                        cp2x = old.cp2x + ndx,
                                        cp2y = old.cp2y + ndy
                                    )
                                    currentOnIntent(EditorIntent.UpdateLayer(draggingLayer.copy(pathNodes = nodes), saveUndo = false))
                                }
                            }
                            DragOperation.PATH_CP1_DRAG -> {
                                if (draggingLayer != null && activeNodeIndex in draggingLayer.pathNodes.indices) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val nodes = draggingLayer.pathNodes.toMutableList()
                                    val old = nodes[activeNodeIndex]
                                    val effectiveMode = if (currentPathHandleMode == PathHandleMode.SMOOTH && !old.isSmooth) {
                                        PathHandleMode.CUSP
                                    } else {
                                        currentPathHandleMode
                                    }
                                    nodes[activeNodeIndex] = LiveAdjustmentStackEngine.applyHandleModeToNode(
                                        node = old,
                                        draggedControlIndex = 1,
                                        newCtrlX = localPt.first,
                                        newCtrlY = localPt.second,
                                        mode = effectiveMode
                                    )
                                    currentOnIntent(EditorIntent.UpdateLayer(draggingLayer.copy(pathNodes = nodes), saveUndo = false))
                                }
                            }
                            DragOperation.PATH_CP2_DRAG -> {
                                if (draggingLayer != null && activeNodeIndex in draggingLayer.pathNodes.indices) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val nodes = draggingLayer.pathNodes.toMutableList()
                                    val old = nodes[activeNodeIndex]
                                    val effectiveMode = if (currentPathHandleMode == PathHandleMode.SMOOTH && !old.isSmooth) {
                                        PathHandleMode.CUSP
                                    } else {
                                        currentPathHandleMode
                                    }
                                    nodes[activeNodeIndex] = LiveAdjustmentStackEngine.applyHandleModeToNode(
                                        node = old,
                                        draggedControlIndex = 2,
                                        newCtrlX = localPt.first,
                                        newCtrlY = localPt.second,
                                        mode = effectiveMode
                                    )
                                    currentOnIntent(EditorIntent.UpdateLayer(draggingLayer.copy(pathNodes = nodes), saveUndo = false))
                                }
                            }
                            DragOperation.PERSPECTIVE_CORNER_DRAG -> {
                                if (draggingLayer != null && activePerspectiveCorner in 0..3) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val w = draggingLayer.width
                                    val h = draggingLayer.height
                                    val updated = when (activePerspectiveCorner) {
                                        0 -> draggingLayer.copy(
                                            quadTopLeftX = localPt.first.coerceIn(-300f, 300f),
                                            quadTopLeftY = localPt.second.coerceIn(-300f, 300f),
                                            showPerspectiveGrid = true
                                        )
                                        1 -> draggingLayer.copy(
                                            quadTopRightX = (localPt.first - w).coerceIn(-300f, 300f),
                                            quadTopRightY = localPt.second.coerceIn(-300f, 300f),
                                            showPerspectiveGrid = true
                                        )
                                        2 -> draggingLayer.copy(
                                            quadBottomRightX = (localPt.first - w).coerceIn(-300f, 300f),
                                            quadBottomRightY = (localPt.second - h).coerceIn(-300f, 300f),
                                            showPerspectiveGrid = true
                                        )
                                        else -> draggingLayer.copy(
                                            quadBottomLeftX = localPt.first.coerceIn(-300f, 300f),
                                            quadBottomLeftY = (localPt.second - h).coerceIn(-300f, 300f),
                                            showPerspectiveGrid = true
                                        )
                                    }
                                    currentOnIntent(EditorIntent.UpdateLayer(updated, saveUndo = false))
                                }
                            }
                            DragOperation.MOVE -> {
                                if (draggingLayer != null && !draggingLayer.locked && didMoveDuringDrag) {
                                    var nx = dragStartLayerPosition.x + dxCanvas
                                    var ny = dragStartLayerPosition.y + dyCanvas

                                    val guidesX = mutableListOf<Float>()
                                    val guidesY = mutableListOf<Float>()

                                    if (currentSnapEnabled || currentMagnetSnapEnabled) {
                                        val snapThreshold = (if (currentMagnetSnapEnabled) 16f else 10f) / currentZoom
                                        val candidateX = mutableListOf(0f, currentArtboardWidth / 2f, currentArtboardWidth)
                                        val candidateY = mutableListOf(0f, currentArtboardHeight / 2f, currentArtboardHeight)
                                        candidateX.addAll(currentVerticalGuides)
                                        candidateY.addAll(currentHorizontalGuides)
                                        if (currentMagnetSnapEnabled) {
                                            val cols = currentGridColumns.coerceIn(2, 16)
                                            val rows = currentGridRows.coerceIn(2, 16)
                                            for (c in 1 until cols) candidateX.add(currentArtboardWidth * c / cols.toFloat())
                                            for (r in 1 until rows) candidateY.add(currentArtboardHeight * r / rows.toFloat())
                                        }
                                        for (l in currentLayers) {
                                            if (l.groupId == null && l.id != draggingLayer.id && l.visible) {
                                                candidateX.add(l.x)
                                                candidateX.add(l.x + l.width / 2f)
                                                candidateX.add(l.x + l.width)
                                                candidateY.add(l.y)
                                                candidateY.add(l.y + l.height / 2f)
                                                candidateY.add(l.y + l.height)
                                            }
                                        }

                                        var snapXValue: Float? = null
                                        for (cx in candidateX) {
                                            if (abs(nx - cx) < snapThreshold) {
                                                nx = cx; snapXValue = cx; break
                                            }
                                            if (abs((nx + draggingLayer.width / 2f) - cx) < snapThreshold) {
                                                nx = cx - draggingLayer.width / 2f; snapXValue = cx; break
                                            }
                                            if (abs((nx + draggingLayer.width) - cx) < snapThreshold) {
                                                nx = cx - draggingLayer.width; snapXValue = cx; break
                                            }
                                        }

                                        var snapYValue: Float? = null
                                        for (cy in candidateY) {
                                            if (abs(ny - cy) < snapThreshold) {
                                                ny = cy; snapYValue = cy; break
                                            }
                                            if (abs((ny + draggingLayer.height / 2f) - cy) < snapThreshold) {
                                                ny = cy - draggingLayer.height / 2f; snapYValue = cy; break
                                            }
                                            if (abs((ny + draggingLayer.height) - cy) < snapThreshold) {
                                                ny = cy - draggingLayer.height; snapYValue = cy; break
                                            }
                                        }

                                        if (snapXValue != null) guidesX.add(snapXValue)
                                        if (snapYValue != null) guidesY.add(snapYValue)
                                    }

                                    if (currentSmartGuidesEnabled) {
                                        val smart = SmartGuidesEngine.computeSmartSnap(
                                            draggedLayerId = draggingLayer.id,
                                            proposedX = nx,
                                            proposedY = ny,
                                            width = draggingLayer.width,
                                            height = draggingLayer.height,
                                            otherLayers = currentLayers,
                                            artboardWidth = currentArtboardWidth,
                                            artboardHeight = currentArtboardHeight,
                                            threshold = 10f / currentZoom,
                                            horizontalGuides = currentHorizontalGuides,
                                            verticalGuides = currentVerticalGuides,
                                            draggedRotation = draggingLayer.rotation,
                                            draggedScaleX = draggingLayer.scaleX,
                                            draggedScaleY = draggingLayer.scaleY
                                        )
                                        nx = smart.snappedX
                                        ny = smart.snappedY
                                        currentOnIntent(EditorIntent.UpdateSmartGuidesOverlay(smart.guides, smart.spacingCallouts))
                                    }

                                    if (currentPerspectiveGridMode != PerspectiveGridMode.NONE) {
                                        val snappedMove = com.example.ui.editor.PerspectiveGridEngine.snapPointToGrid(
                                            x = nx,
                                            y = ny,
                                            mode = currentPerspectiveGridMode,
                                            width = currentArtboardWidth,
                                            height = currentArtboardHeight,
                                            snapRadiusPx = 18f / currentZoom.coerceAtLeast(0.25f)
                                        )
                                        nx = snappedMove.first
                                        ny = snappedMove.second
                                    }

                                    activeVerticalGuides = guidesX
                                    activeHorizontalGuides = guidesY

                                    currentOnIntent(EditorIntent.UpdateLayer(draggingLayer.copy(x = nx, y = ny), saveUndo = false))
                                }
                            }
                            DragOperation.ROTATE -> {
                                if (draggingLayer != null) {
                                    val cx = draggingLayer.x + draggingLayer.width / 2f
                                    val cy = draggingLayer.y + draggingLayer.height / 2f
                                    val screenCx = (cx * currentZoom) + currentPanX
                                    val screenCy = (cy * currentZoom) + currentPanY

                                    val angleCurrent = getAngleBetweenPoints(screenCx, screenCy, touchX, touchY)
                                    val angleStart = getAngleBetweenPoints(screenCx, screenCy, dragStartTouch.x, dragStartTouch.y)
                                    var newRot = (dragStartLayerRotation.value + (angleCurrent - angleStart)) % 360f
                                    if (newRot < 0f) newRot += 360f

                                    if (currentSnapEnabled) {
                                        val remainder = newRot % 15f
                                        if (abs(remainder) < 4f || abs(15f - remainder) < 4f) {
                                            newRot = ((newRot / 15f).roundToInt() * 15f) % 360f
                                        }
                                    }

                                    currentOnIntent(EditorIntent.UpdateLayer(draggingLayer.copy(rotation = newRot), saveUndo = false))
                                }
                            }
                            DragOperation.TRACKBALL_3D_ORBIT -> {
                                if (draggingLayer != null && draggingLayer.supportsTrue3D) {
                                    val minGizmoR = with(density) { 58.dp.toPx() }
                                    val maxGizmoR = with(density) { 124.dp.toPx() }
                                    val gizmoR = (minOf(draggingLayer.width, draggingLayer.height) * currentZoom * 0.52f)
                                        .coerceIn(minGizmoR, maxGizmoR)
                                    val sens = 180f / gizmoR.coerceAtLeast(50f)
                                    var nextY = True3DStudioEngine.wrapAngle180(dragStart3DRotY + (touchX - dragStartTouch.x) * sens)
                                    var nextX = True3DStudioEngine.wrapAngle180(dragStart3DRotX - (touchY - dragStartTouch.y) * sens)
                                    if (currentSnapEnabled) {
                                        val snapY = (nextY / 15f).roundToInt() * 15f
                                        if (abs(nextY - snapY) < 2.8f) nextY = True3DStudioEngine.wrapAngle180(snapY)
                                        val snapX = (nextX / 15f).roundToInt() * 15f
                                        if (abs(nextX - snapX) < 2.8f) nextX = True3DStudioEngine.wrapAngle180(snapX)
                                    }
                                    currentOnIntent(
                                        EditorIntent.UpdateLayer(
                                            draggingLayer.copy(rotation3dX = nextX, rotation3dY = nextY),
                                            saveUndo = false
                                        )
                                    )
                                }
                            }
                            DragOperation.TRACKBALL_3D_AXIS_Z -> {
                                if (draggingLayer != null && draggingLayer.supportsTrue3D) {
                                    val centerScreen = mapLayerLocalToScreen(
                                        draggingLayer.width * 0.5f,
                                        draggingLayer.height * 0.5f,
                                        draggingLayer,
                                        currentZoom,
                                        currentPanX,
                                        currentPanY
                                    )
                                    val angleCurrent = getAngleBetweenPoints(centerScreen.x, centerScreen.y, touchX, touchY)
                                    val angleStart = getAngleBetweenPoints(centerScreen.x, centerScreen.y, dragStartTouch.x, dragStartTouch.y)
                                    var nextZ = True3DStudioEngine.wrapAngle180(dragStart3DRotZ + (angleCurrent - angleStart))
                                    if (currentSnapEnabled) {
                                        val snapZ = (nextZ / 15f).roundToInt() * 15f
                                        if (abs(nextZ - snapZ) < 2.8f) nextZ = True3DStudioEngine.wrapAngle180(snapZ)
                                    }
                                    currentOnIntent(
                                        EditorIntent.UpdateLayer(
                                            draggingLayer.copy(rotation3dZ = nextZ),
                                            saveUndo = false
                                        )
                                    )
                                }
                            }
                            DragOperation.SCALE -> {
                                val snapshot = scaleDragSnapshot
                                if (snapshot != null) {
                                    val scaledBatch = LayerScaleEngine.computeScaledLayers(
                                        snapshot = snapshot,
                                        dxCanvas = dxCanvas,
                                        dyCanvas = dyCanvas
                                    )
                                    lastScaledBatch = scaledBatch
                                    currentOnIntent(
                                        EditorIntent.ApplyScaledLayersBatch(
                                            updatedLayers = scaledBatch,
                                            saveUndo = false
                                        )
                                    )
                                }
                            }
                            DragOperation.ERASE -> {
                                if (draggingLayer != null) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    activeEraserPoints.add(localPt)
                                }
                            }
                            DragOperation.SPLIT_WIPE_DRAG -> {
                                val nextRatio = (canvPoint.x / currentArtboardWidth.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
                                currentOnIntent(EditorIntent.SetBeforeAfterSplitRatio(nextRatio))
                            }
                            DragOperation.LASSO_DRAG -> {
                                val targetImg = currentLayers.find { it.id == draggingLayerId }
                                if (targetImg != null) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, targetImg, currentZoom, currentPanX, currentPanY)
                                    val last = activeLassoPoints.lastOrNull()
                                    if (last == null || hypot((localPt.first - last.first).toDouble(), (localPt.second - last.second).toDouble()) > 3f / currentZoom.coerceAtLeast(0.25f)) {
                                        activeLassoPoints.add(localPt)
                                    }
                                }
                            }
                            DragOperation.PENCIL_DRAW -> {
                                val targetBrushLayer = currentLayers.find { it.id == draggingLayerId }
                                if (targetBrushLayer != null && activePrimaryDrawNodes.isNotEmpty()) {
                                    val batchedSamples = StylusInputPipeline.extractBatchedSamples(motionEvent, 0)
                                    val drawCfg = currentProDrawSettings
                                    val minStepPx = (3.5f / currentZoom.coerceAtLeast(0.25f)).coerceAtLeast(1.5f)
                                    var addedAny = false
                                    for (sample in batchedSamples) {
                                        val rawCanv = screenToCanvas(sample.screenX, sample.screenY)
                                        val (smoothX, smoothY) = strokeOneEuroFilter.filter(
                                            rawCanv.x,
                                            rawCanv.y,
                                            sample.timestampMs,
                                            drawCfg.smoothing
                                        )
                                        val snappedPt = if (currentPerspectiveGridMode != PerspectiveGridMode.NONE) {
                                            com.example.ui.editor.PerspectiveGridEngine.snapPointToGrid(
                                                x = smoothX,
                                                y = smoothY,
                                                mode = currentPerspectiveGridMode,
                                                width = currentArtboardWidth,
                                                height = currentArtboardHeight,
                                                snapRadiusPx = 18f / currentZoom.coerceAtLeast(0.25f)
                                            )
                                        } else smoothX to smoothY
                                        val lastNode = activePrimaryDrawNodes.last()
                                        val dist = hypot((snappedPt.first - lastNode.x).toDouble(), (snappedPt.second - lastNode.y).toDouble())
                                        if (dist > minStepPx) {
                                            val rawPressure = if (drawCfg.pressureSensitivityEnabled) {
                                                val scaled = if (sample.isStylus) sample.pressure * 1.45f else sample.pressure
                                                if (scaled > 0.01f) scaled.coerceIn(0.22f, 2.2f) else 1f
                                            } else 1f
                                            activePrimaryDrawNodes.add(
                                                PathShapeNode(
                                                    x = snappedPt.first,
                                                    y = snappedPt.second,
                                                    cp1x = snappedPt.first,
                                                    cp1y = snappedPt.second,
                                                    cp2x = snappedPt.first,
                                                    cp2y = snappedPt.second,
                                                    isSmooth = false,
                                                    isMoveTo = false,
                                                    pressure = rawPressure
                                                )
                                            )
                                            addedAny = true
                                        }
                                    }
                                    if (addedAny) {
                                        val renderedNodes = SymmetryDrawingEngine.buildSymmetricCompoundNodes(
                                            primaryNodes = activePrimaryDrawNodes.toList(),
                                            mode = drawCfg.symmetryMode,
                                            radialAxes = drawCfg.radialAxes,
                                            pivotX = currentArtboardWidth * drawCfg.symmetryPivotX,
                                            pivotY = currentArtboardHeight * drawCfg.symmetryPivotY
                                        )
                                        currentOnIntent(EditorIntent.UpdateLayer(targetBrushLayer.copy(pathNodes = renderedNodes), saveUndo = false))
                                    }
                                }
                            }
                            DragOperation.DRAW -> {
                                val targetPathLayer = currentLayers.find { it.id == draggingLayerId }
                                if (targetPathLayer != null && targetPathLayer.pathNodes.isNotEmpty()) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, targetPathLayer, currentZoom, currentPanX, currentPanY)
                                    val currentNodes = targetPathLayer.pathNodes.toMutableList()
                                    val lastIdx = currentNodes.lastIndex
                                    val lastNode = currentNodes[lastIdx]
                                    val dx = localPt.first - lastNode.x
                                    val dy = localPt.second - lastNode.y
                                    currentNodes[lastIdx] = lastNode.copy(
                                        cp2x = localPt.first,
                                        cp2y = localPt.second,
                                        cp1x = lastNode.x - dx,
                                        cp1y = lastNode.y - dy,
                                        isSmooth = true
                                    )
                                    currentOnIntent(EditorIntent.UpdateLayer(targetPathLayer.copy(pathNodes = currentNodes), saveUndo = false))
                                }
                            }
                            DragOperation.KNIFE_SLICE -> {
                                activeKnifePoints.add(canvPoint.x to canvPoint.y)
                            }
                            DragOperation.BEZIER_MASK_NODE_DRAG -> {
                                if (draggingLayer != null && activeBezierMaskNode in draggingLayer.bezierMaskNodes.indices) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    currentOnIntent(
                                        EditorIntent.UpdateBezierMaskNode(
                                            layerId = draggingLayer.id,
                                            nodeIndex = activeBezierMaskNode,
                                            localX = localPt.first,
                                            localY = localPt.second
                                        )
                                    )
                                }
                            }
                            DragOperation.GRADIENT_START_DRAG, DragOperation.GRADIENT_END_DRAG -> {
                                if (draggingLayer != null) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val w = draggingLayer.width.coerceAtLeast(1f)
                                    val h = draggingLayer.height.coerceAtLeast(1f)
                                    val updated = if (draggingLayer.fillType == FillType.LINEAR_GRADIENT) {
                                        val (curStart, curEnd) = computeGradientHandleLocalPoints(draggingLayer)
                                        val newStart = if (dragMode == DragOperation.GRADIENT_START_DRAG) PointF(localPt.first, localPt.second) else curStart
                                        val newEnd = if (dragMode == DragOperation.GRADIENT_END_DRAG) PointF(localPt.first, localPt.second) else curEnd
                                        val midX = ((newStart.x + newEnd.x) / 2f / w).coerceIn(0f, 1f)
                                        val midY = ((newStart.y + newEnd.y) / 2f / h).coerceIn(0f, 1f)
                                        var deg = Math.toDegrees(atan2((newEnd.y - newStart.y).toDouble(), (newEnd.x - newStart.x).toDouble())).toFloat()
                                        if (deg < 0f) deg += 360f
                                        val span = hypot((newEnd.x - newStart.x).toDouble(), (newEnd.y - newStart.y).toDouble()).toFloat()
                                        val radiusScale = (span / (maxOf(w, h) * 0.84f).coerceAtLeast(1f)).coerceIn(0.2f, 2.5f)
                                        draggingLayer.copy(
                                            fillGradientAngle = deg,
                                            gradientCenterX = midX,
                                            gradientCenterY = midY,
                                            gradientRadiusScale = radiusScale
                                        )
                                    } else {
                                        if (dragMode == DragOperation.GRADIENT_START_DRAG) {
                                            draggingLayer.copy(
                                                gradientCenterX = (localPt.first / w).coerceIn(0f, 1f),
                                                gradientCenterY = (localPt.second / h).coerceIn(0f, 1f)
                                            )
                                        } else {
                                            val cx = w * draggingLayer.gradientCenterX
                                            val cy = h * draggingLayer.gradientCenterY
                                            val dist = hypot((localPt.first - cx).toDouble(), (localPt.second - cy).toDouble()).toFloat()
                                            var deg = Math.toDegrees(atan2((localPt.second - cy).toDouble(), (localPt.first - cx).toDouble())).toFloat()
                                            if (deg < 0f) deg += 360f
                                            val radiusScale = (dist / (maxOf(w, h) * 0.5f).coerceAtLeast(1f)).coerceIn(0.15f, 2.5f)
                                            draggingLayer.copy(
                                                gradientRadiusScale = radiusScale,
                                                fillGradientAngle = deg
                                            )
                                        }
                                    }
                                    currentOnIntent(EditorIntent.UpdateLayer(updated, saveUndo = false))
                                }
                            }
                            DragOperation.CROP_HANDLE_DRAG -> {
                                if (draggingLayer != null && activeCropHandle in 0..7) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val nx = (localPt.first / draggingLayer.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val ny = (localPt.second / draggingLayer.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val minGap = 0.08f
                                    var cL = draggingLayer.cropLeft
                                    var cT = draggingLayer.cropTop
                                    var cR = draggingLayer.cropRight
                                    var cB = draggingLayer.cropBottom
                                    when (activeCropHandle) {
                                        0 -> { cL = nx.coerceAtMost(cR - minGap); cT = ny.coerceAtMost(cB - minGap) }
                                        1 -> { cT = ny.coerceAtMost(cB - minGap) }
                                        2 -> { cR = nx.coerceAtLeast(cL + minGap); cT = ny.coerceAtMost(cB - minGap) }
                                        3 -> { cR = nx.coerceAtLeast(cL + minGap) }
                                        4 -> { cR = nx.coerceAtLeast(cL + minGap); cB = ny.coerceAtLeast(cT + minGap) }
                                        5 -> { cB = ny.coerceAtLeast(cT + minGap) }
                                        6 -> { cL = nx.coerceAtMost(cR - minGap); cB = ny.coerceAtLeast(cT + minGap) }
                                        7 -> { cL = nx.coerceAtMost(cR - minGap) }
                                    }
                                    currentOnIntent(
                                        EditorIntent.UpdateLayer(
                                            draggingLayer.copy(cropLeft = cL, cropTop = cT, cropRight = cR, cropBottom = cB),
                                            saveUndo = false
                                        )
                                    )
                                }
                            }
                            DragOperation.LIVE_SHAPE_WIDGET_DRAG -> {
                                if (draggingLayer != null && activeLiveShapeWidgetIndex >= 0) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val w = draggingLayer.width.coerceAtLeast(1f)
                                    val h = draggingLayer.height.coerceAtLeast(1f)
                                    val maxCorner = (minOf(w, h) * 0.5f).coerceAtLeast(1f)
                                    val updated = when (draggingLayer.type) {
                                        LayerType.RECTANGLE -> {
                                            val newR = when (activeLiveShapeWidgetIndex) {
                                                0 -> minOf(localPt.first, localPt.second).coerceIn(0f, maxCorner)
                                                1 -> minOf(w - localPt.first, localPt.second).coerceIn(0f, maxCorner)
                                                2 -> minOf(w - localPt.first, h - localPt.second).coerceIn(0f, maxCorner)
                                                else -> minOf(localPt.first, h - localPt.second).coerceIn(0f, maxCorner)
                                            }
                                            if (draggingLayer.unlinkCorners) {
                                                when (activeLiveShapeWidgetIndex) {
                                                    0 -> draggingLayer.copy(cornerRadiusTL = newR)
                                                    1 -> draggingLayer.copy(cornerRadiusTR = newR)
                                                    2 -> draggingLayer.copy(cornerRadiusBR = newR)
                                                    else -> draggingLayer.copy(cornerRadiusBL = newR)
                                                }
                                            } else {
                                                draggingLayer.copy(
                                                    cornerRadius = newR,
                                                    cornerRadiusTL = newR,
                                                    cornerRadiusTR = newR,
                                                    cornerRadiusBR = newR,
                                                    cornerRadiusBL = newR
                                                )
                                            }
                                        }
                                        LayerType.CIRCLE, LayerType.DONUT -> {
                                            val cx = w * 0.5f
                                            val cy = h * 0.5f
                                            if (draggingLayer.type == LayerType.DONUT && activeLiveShapeWidgetIndex == 1) {
                                                val dist = hypot(((localPt.first - cx) / (cx.coerceAtLeast(1f))).toDouble(), ((localPt.second - cy) / (cy.coerceAtLeast(1f))).toDouble()).toFloat()
                                                draggingLayer.copy(holeRadiusRatio = dist.coerceIn(0.1f, 0.9f))
                                            } else {
                                                var deg = Math.toDegrees(atan2((localPt.second - cy).toDouble(), (localPt.first - cx).toDouble())).toFloat()
                                                if (deg < 0f) deg += 360f
                                                val relSweep = ((deg - draggingLayer.startAngle + 360f) % 360f).let {
                                                    if (it < 8f) 360f else it.coerceIn(15f, 360f)
                                                }
                                                draggingLayer.copy(sweepAngle = relSweep)
                                            }
                                        }
                                        LayerType.STAR -> {
                                            val cx = w * 0.5f
                                            val cy = h * 0.5f
                                            val normDist = hypot(((localPt.first - cx) / cx.coerceAtLeast(1f)).toDouble(), ((localPt.second - cy) / cy.coerceAtLeast(1f)).toDouble()).toFloat()
                                            if (activeLiveShapeWidgetIndex == 0) {
                                                draggingLayer.copy(innerRadiusRatio = normDist.coerceIn(0.12f, 0.88f))
                                            } else {
                                                draggingLayer.copy(vertexRounding = (1f - normDist).coerceIn(0f, 1f))
                                            }
                                        }
                                        LayerType.POLYGON, LayerType.TRIANGLE -> {
                                            val cx = w * 0.5f
                                            val cy = h * 0.5f
                                            val normDist = hypot(((localPt.first - cx) / cx.coerceAtLeast(1f)).toDouble(), ((localPt.second - cy) / cy.coerceAtLeast(1f)).toDouble()).toFloat()
                                            draggingLayer.copy(vertexRounding = ((1f - normDist) * 1.45f).coerceIn(0f, 1f))
                                        }
                                        LayerType.COG -> {
                                            val cx = w * 0.5f
                                            val cy = h * 0.5f
                                            val normDist = hypot(((localPt.first - cx) / cx.coerceAtLeast(1f)).toDouble(), ((localPt.second - cy) / cy.coerceAtLeast(1f)).toDouble()).toFloat()
                                            draggingLayer.copy(toothDepthRatio = (1f - normDist).coerceIn(0.1f, 0.7f))
                                        }
                                        LayerType.CLOUD -> {
                                            val normY = (1f - (localPt.second / h)).coerceIn(0.2f, 1.2f)
                                            draggingLayer.copy(puffiness = normY)
                                        }
                                        else -> draggingLayer
                                    }
                                    currentOnIntent(EditorIntent.UpdateLayer(updated, saveUndo = false))
                                }
                            }
                            DragOperation.MARQUEE_SELECT -> {
                                marqueeEndCanvas = PointF(canvPoint.x, canvPoint.y)
                            }
                            DragOperation.BG_CUTOUT_BRUSH_DRAG -> {
                                if (draggingLayer != null) {
                                    val localPt = mapScreenToLayerLocal(
                                        touchX,
                                        touchY,
                                        draggingLayer,
                                        currentZoom,
                                        currentPanX,
                                        currentPanY
                                    )
                                    val u = (localPt.first / draggingLayer.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val v = (localPt.second / draggingLayer.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val prev = activeBgCutoutPoints.lastOrNull()
                                    if (prev == null || hypot((u - prev.first).toDouble(), (v - prev.second).toDouble()) > 0.004) {
                                        activeBgCutoutPoints.add(u to v)
                                    }
                                }
                            }
                            DragOperation.INTERTWINE_LASSO_DRAG -> {
                                val prev = activeIntertwineLassoPoints.lastOrNull()
                                if (prev == null || hypot((canvPoint.x - prev.first).toDouble(), (canvPoint.y - prev.second).toDouble()) > 3.0) {
                                    activeIntertwineLassoPoints.add(canvPoint.x to canvPoint.y)
                                }
                            }
                            DragOperation.SHAPE_BUILDER_DRAG -> {
                                activeShapeBuilderStroke.add(canvPoint.x to canvPoint.y)
                                val hitRegion = currentShapeBuilderRegions.firstOrNull {
                                    IllustratorGeometryEngine.hitTestShapeBuilderRegion(it, canvPoint.x, canvPoint.y)
                                }
                                if (hitRegion != null && hitRegion.id !in activeShapeBuilderTouched) {
                                    activeShapeBuilderTouched.add(hitRegion.id)
                                }
                            }
                            DragOperation.EYEDROPPER_DRAG -> {
                                loupeSampledColor = sampleCanvasPixelAt(canvPoint.x, canvPoint.y)
                            }
                            DragOperation.MESH_NODE_DRAG -> {
                                if (draggingLayer != null && activeMeshNodeDragIdx >= 0) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val u = (localPt.first / draggingLayer.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val v = (localPt.second / draggingLayer.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    currentOnIntent(
                                        EditorIntent.UpdateMeshNodePosition(
                                            layerId = draggingLayer.id,
                                            nodeIndex = activeMeshNodeDragIdx,
                                            u = u,
                                            v = v,
                                            recordUndo = false
                                        )
                                    )
                                }
                            }
                            DragOperation.PUPPET_PIN_DRAG -> {
                                val pinId = activePuppetPinId
                                if (draggingLayer != null && pinId != null) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val u = (localPt.first / draggingLayer.width.coerceAtLeast(1f)).coerceIn(-1.25f, 2.25f)
                                    val v = (localPt.second / draggingLayer.height.coerceAtLeast(1f)).coerceIn(-1.25f, 2.25f)
                                    currentOnIntent(
                                        EditorIntent.UpdatePuppetWarpPin(
                                            layerId = draggingLayer.id,
                                            pinId = pinId,
                                            currentU = u,
                                            currentV = v,
                                            saveUndo = false
                                        )
                                    )
                                }
                            }
                            DragOperation.FREEFORM_PIN_DRAG -> {
                                if (draggingLayer != null && activeFreeformPinDragIdx >= 0) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val u = (localPt.first / draggingLayer.width.coerceAtLeast(1f)).coerceIn(-0.25f, 1.25f)
                                    val v = (localPt.second / draggingLayer.height.coerceAtLeast(1f)).coerceIn(-0.25f, 1.25f)
                                    currentOnIntent(
                                        EditorIntent.UpdateFreeformGradientPinPosition(
                                            layerId = draggingLayer.id,
                                            index = activeFreeformPinDragIdx,
                                            u = u,
                                            v = v,
                                            saveUndo = false
                                        )
                                    )
                                }
                            }
                            DragOperation.WIDTH_STOP_DRAG -> {
                                val anchor = activeWidthAnchorLocal
                                if (draggingLayer != null && activeWidthStopT >= 0f && anchor != null) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val dist = hypot((localPt.first - anchor.x).toDouble(), (localPt.second - anchor.y).toDouble()).toFloat()
                                    val baseStroke = draggingLayer.strokeWidth.coerceAtLeast(4f)
                                    val mult = ((dist * 2f) / baseStroke).coerceIn(0.15f, 4.0f)
                                    currentOnIntent(
                                        EditorIntent.UpsertWidthStop(
                                            layerId = draggingLayer.id,
                                            index = null,
                                            t = activeWidthStopT,
                                            multiplier = mult,
                                            recordUndo = false
                                        )
                                    )
                                }
                            }
                            DragOperation.CLONE_STAMP_DRAG, DragOperation.LIQUIFY_DRAG, DragOperation.DODGE_DRAG, DragOperation.BURN_DRAG, DragOperation.SMUDGE_DRAG -> {
                                if (draggingLayer != null) {
                                    val localPt = mapScreenToLayerLocal(touchX, touchY, draggingLayer, currentZoom, currentPanX, currentPanY)
                                    val prevPt = activeRetouchPoints.lastOrNull()
                                    if (prevPt == null || hypot((localPt.first - prevPt.first).toDouble(), (localPt.second - prevPt.second).toDouble()) > 2.5) {
                                        activeRetouchPoints.add(localPt)
                                        val workBmp = liveRetouchBitmap
                                        val nowMs = System.currentTimeMillis()
                                        if (workBmp != null && !workBmp.isRecycled && prevPt != null && nowMs - lastLiveRetouchMs >= 20L) {
                                            lastLiveRetouchMs = nowMs
                                            val sx = workBmp.width / draggingLayer.width.coerceAtLeast(1f)
                                            val sy = workBmp.height / draggingLayer.height.coerceAtLeast(1f)
                                            val firstDst = activeRetouchPoints.first()
                                            val srcLocal = currentCloneSourcePoint
                                            val cloneOffX = if (srcLocal != null) (srcLocal.first - firstDst.first) * sx else 0f
                                            val cloneOffY = if (srcLocal != null) (srcLocal.second - firstDst.second) * sy else 0f
                                            val toolCode = when (dragMode) {
                                                DragOperation.CLONE_STAMP_DRAG -> "CLONE"
                                                DragOperation.LIQUIFY_DRAG -> "LIQUIFY"
                                                DragOperation.DODGE_DRAG -> "DODGE"
                                                DragOperation.BURN_DRAG -> "BURN"
                                                else -> "SMUDGE"
                                            }
                                            val scaleAvg = (sx + sy) * 0.5f
                                            val cfg = currentRetouchSettings
                                            val liveBrushRadius = when (dragMode) {
                                                DragOperation.CLONE_STAMP_DRAG -> (cfg.cloneBrushSize * scaleAvg).coerceAtLeast(3f)
                                                DragOperation.LIQUIFY_DRAG -> (cfg.liquifyBrushSize * scaleAvg).coerceAtLeast(6f)
                                                DragOperation.DODGE_DRAG, DragOperation.BURN_DRAG -> (cfg.dodgeBurnBrushSize * scaleAvg).coerceAtLeast(4f)
                                                else -> (cfg.smudgeBrushSize * scaleAvg).coerceAtLeast(4f)
                                            }
                                            val liveStrength = when (dragMode) {
                                                DragOperation.CLONE_STAMP_DRAG -> cfg.cloneHardness
                                                DragOperation.LIQUIFY_DRAG -> cfg.liquifyStrength
                                                DragOperation.DODGE_DRAG, DragOperation.BURN_DRAG -> cfg.dodgeBurnExposure
                                                else -> cfg.smudgeStrength
                                            }
                                            ProRetouchEngine.applyLivePreviewSegmentInPlace(
                                                target = workBmp,
                                                originalForClone = liveRetouchCloneSrcBitmap,
                                                mode = toolCode,
                                                fromPt = (prevPt.first * sx) to (prevPt.second * sy),
                                                toPt = (localPt.first * sx) to (localPt.second * sy),
                                                srcOffsetX = cloneOffX,
                                                srcOffsetY = cloneOffY,
                                                liquifyMode = cfg.liquifyMode,
                                                toneRange = cfg.dodgeBurnRange,
                                                brushRadiusPx = liveBrushRadius,
                                                strengthOrHardness = liveStrength,
                                                healBlend = cfg.cloneHealBlend
                                            )
                                            liveRetouchTick++
                                        }
                                    }
                                }
                            }
                            else -> {}
                        }
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isPointerDown = false
                        val now = System.currentTimeMillis()
                        val wasQuickTap = !didMoveDuringDrag &&
                            hypot((touchX - dragStartTouch.x).toDouble(), (touchY - dragStartTouch.y).toDouble()) < 18.0

                        if (dragMode == DragOperation.GUIDE_H_DRAG && activeGuideIndex >= 0) {
                            if (touchY <= rulerSizePx) {
                                currentOnIntent(EditorIntent.RemoveGuide(isHorizontal = true, index = activeGuideIndex))
                            }
                        } else if (dragMode == DragOperation.GUIDE_V_DRAG && activeGuideIndex >= 0) {
                            if (touchX <= rulerSizePx) {
                                currentOnIntent(EditorIntent.RemoveGuide(isHorizontal = false, index = activeGuideIndex))
                            }
                        } else if (dragMode == DragOperation.EYEDROPPER_DRAG) {
                            val sampled = sampleCanvasPixelAt(canvPoint.x, canvPoint.y)
                            loupeSampledColor = sampled
                            currentOnIntent(EditorIntent.SampleEyedropperColor(sampled))
                            android.widget.Toast.makeText(
                                context,
                                "Sampled #${String.format("%06X", 0xFFFFFF and sampled)} · Saved to swatches",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        } else if (dragMode == DragOperation.MARQUEE_SELECT) {
                            val ms = marqueeStartCanvas
                            val me = marqueeEndCanvas
                            if (ms != null && me != null) {
                                currentOnIntent(EditorIntent.SelectLayersInRect(ms.x, ms.y, me.x, me.y))
                            }
                            marqueeStartCanvas = null
                            marqueeEndCanvas = null
                        } else if (dragMode == DragOperation.BG_CUTOUT_BRUSH_DRAG) {
                            val strokeNorm = activeBgCutoutPoints.toList()
                            activeBgCutoutPoints.clear()
                            if (strokeNorm.isNotEmpty()) {
                                currentOnAddBgCutoutSeedStroke(
                                    currentBgCutoutBrushMode == CutoutBrushMode.KEEP_FOREGROUND,
                                    strokeNorm
                                )
                            }
                        } else if (dragMode == DragOperation.INTERTWINE_LASSO_DRAG) {
                            val pts = activeIntertwineLassoPoints.toList()
                            activeIntertwineLassoPoints.clear()
                            val targetId = draggingLayerId
                            if (targetId != null) {
                                if (pts.size >= 3) {
                                    currentOnIntent(EditorIntent.AddIntertwineLassoZone(targetId, pts))
                                } else if (pts.isNotEmpty()) {
                                    currentOnIntent(
                                        EditorIntent.AddIntertwineTapZone(
                                            layerId = targetId,
                                            artboardX = pts.first().first,
                                            artboardY = pts.first().second,
                                            radius = currentIntertwineZoneRadius
                                        )
                                    )
                                }
                            }
                        } else if (dragMode == DragOperation.SHAPE_BUILDER_DRAG) {
                            if (activeShapeBuilderTouched.isNotEmpty() && currentShapeBuilderRegions.isNotEmpty()) {
                                currentOnIntent(
                                    EditorIntent.CommitShapeBuilder(
                                        touchedRegionIds = activeShapeBuilderTouched.toSet(),
                                        regions = currentShapeBuilderRegions
                                    )
                                )
                            }
                            activeShapeBuilderTouched.clear()
                            activeShapeBuilderStroke.clear()
                        } else if (dragMode == DragOperation.SHAPE_DRAW && draggingLayerId != null) {
                            val drawn = currentLayers.find { it.id == draggingLayerId }
                            if (drawn != null) {
                                val finalShape = if (drawn.width < 12f && drawn.height < 12f) {
                                    drawn.copy(
                                        x = dragStartCanvas.x - 90f,
                                        y = dragStartCanvas.y - 90f,
                                        width = 180f,
                                        height = 180f
                                    )
                                } else drawn
                                currentOnIntent(EditorIntent.UpdateLayer(finalShape, saveUndo = true))
                                currentOnIntent(EditorIntent.SetTool(ToolType.SELECT))
                            }
                        } else if (dragMode == DragOperation.ERASE && activeSelectedLayer != null) {
                            val mutableEraserStrokes = activeSelectedLayer.eraserPaths.toMutableList()
                            mutableEraserStrokes.add(
                                EraserStroke(
                                    points = activeEraserPoints.toList(),
                                    width = currentEraserWidth,
                                    hardness = currentMaskHardness,
                                    isRestore = currentMaskRestore
                                )
                            )
                            currentOnIntent(EditorIntent.UpdateLayer(activeSelectedLayer.copy(eraserPaths = mutableEraserStrokes, maskEnabled = true), saveUndo = true))
                            activeEraserPoints.clear()
                        } else if (dragMode == DragOperation.PENCIL_DRAW && draggingLayerId != null) {
                            val finalLayer = currentLayers.find { it.id == draggingLayerId }
                            val primaryCopy = activePrimaryDrawNodes.toList()
                            activePrimaryDrawNodes.clear()
                            if (finalLayer != null) {
                                val drawCfg = currentProDrawSettings
                                val smoothedPrimary = if (drawCfg.smoothing > 0.05f && primaryCopy.size >= 3) {
                                    val smoothedPts = IllustratorGeometryEngine.smoothFreehandPolyline(
                                        points = primaryCopy.map { it.x to it.y },
                                        smoothing = drawCfg.smoothing,
                                        closed = finalLayer.pathClosed
                                    )
                                    val rawSmoothedNodes = smoothedPts.mapIndexed { idx, (px, py) ->
                                        val frac = if (smoothedPts.size > 1) idx.toFloat() / (smoothedPts.size - 1) else 0f
                                        val origIdx = (frac * (primaryCopy.size - 1)).roundToInt().coerceIn(0, primaryCopy.lastIndex)
                                        PathShapeNode(
                                            x = px, y = py,
                                            cp1x = px, cp1y = py,
                                            cp2x = px, cp2y = py,
                                            isSmooth = true,
                                            isMoveTo = idx == 0,
                                            pressure = primaryCopy[origIdx].pressure
                                        )
                                    }
                                    val bezierTension = (0.16f + drawCfg.smoothing * 0.14f).coerceIn(0.16f, 0.30f)
                                    com.example.ui.editor.smoothPathNodes(
                                        nodes = rawSmoothedNodes,
                                        closed = finalLayer.pathClosed,
                                        tension = bezierTension
                                    )
                                } else primaryCopy
                                val mirroredFinal = SymmetryDrawingEngine.buildSymmetricCompoundNodes(
                                    primaryNodes = smoothedPrimary.ifEmpty { finalLayer.pathNodes },
                                    mode = drawCfg.symmetryMode,
                                    radialAxes = drawCfg.radialAxes,
                                    pivotX = currentArtboardWidth * drawCfg.symmetryPivotX,
                                    pivotY = currentArtboardHeight * drawCfg.symmetryPivotY
                                )
                                val normalized = normalizePathLayer(finalLayer.copy(pathNodes = mirroredFinal))
                                currentOnIntent(EditorIntent.UpdateLayer(normalized, saveUndo = true))
                            }
                        } else if (dragMode == DragOperation.CLONE_STAMP_DRAG && draggingLayerId != null) {
                            val targetLayer = currentLayers.find { it.id == draggingLayerId }
                            val srcLocal = currentCloneSourcePoint
                            val ptsCopy = activeRetouchPoints.toList()
                            activeRetouchPoints.clear()
                            clearLiveRetouchPreview()
                            if (targetLayer != null && srcLocal != null && ptsCopy.isNotEmpty()) {
                                val cfg = currentRetouchSettings
                                coroutineScope.launch(Dispatchers.Default) {
                                    val bmp = loadLayerBitmapForRetouch(context, targetLayer.imageAssetUri) ?: return@launch
                                    val sx = bmp.width / targetLayer.width.coerceAtLeast(1f)
                                    val sy = bmp.height / targetLayer.height.coerceAtLeast(1f)
                                    val bmpPts = ptsCopy.map { (lx, ly) -> (lx * sx) to (ly * sy) }
                                    val firstDst = bmpPts.first()
                                    val srcOffsetX = (srcLocal.first * sx) - firstDst.first
                                    val srcOffsetY = (srcLocal.second * sy) - firstDst.second
                                    val result = ProRetouchEngine.applyCloneStampStroke(
                                        source = bmp,
                                        dstPoints = bmpPts,
                                        srcOffsetX = srcOffsetX,
                                        srcOffsetY = srcOffsetY,
                                        brushRadiusPx = (cfg.cloneBrushSize * ((sx + sy) * 0.5f)).coerceAtLeast(4f),
                                        hardness = cfg.cloneHardness,
                                        healBlend = cfg.cloneHealBlend
                                    )
                                    bmp.recycle()
                                    val savedPath = ProRetouchEngine.persistRetouchedBitmap(context, result)
                                    result.recycle()
                                    if (savedPath != null) {
                                        withContext(Dispatchers.Main) {
                                            currentOnIntent(EditorIntent.CommitRetouchedImage(targetLayer.id, savedPath, "Clone Stamp"))
                                        }
                                    }
                                }
                            }
                        } else if (dragMode == DragOperation.LIQUIFY_DRAG && draggingLayerId != null) {
                            val targetLayer = currentLayers.find { it.id == draggingLayerId }
                            val ptsCopy = activeRetouchPoints.toList()
                            activeRetouchPoints.clear()
                            clearLiveRetouchPreview()
                            if (targetLayer != null && ptsCopy.isNotEmpty()) {
                                val cfg = currentRetouchSettings
                                coroutineScope.launch(Dispatchers.Default) {
                                    val bmp = loadLayerBitmapForRetouch(context, targetLayer.imageAssetUri) ?: return@launch
                                    val sx = bmp.width / targetLayer.width.coerceAtLeast(1f)
                                    val sy = bmp.height / targetLayer.height.coerceAtLeast(1f)
                                    val bmpPts = ptsCopy.map { (lx, ly) -> (lx * sx) to (ly * sy) }
                                    val result = ProRetouchEngine.applyLiquifyStroke(
                                        source = bmp,
                                        strokePoints = bmpPts,
                                        mode = cfg.liquifyMode,
                                        brushRadiusPx = (cfg.liquifyBrushSize * ((sx + sy) * 0.5f)).coerceAtLeast(8f),
                                        strength = cfg.liquifyStrength
                                    )
                                    bmp.recycle()
                                    val savedPath = ProRetouchEngine.persistRetouchedBitmap(context, result)
                                    result.recycle()
                                    if (savedPath != null) {
                                        withContext(Dispatchers.Main) {
                                            currentOnIntent(EditorIntent.CommitRetouchedImage(targetLayer.id, savedPath, "Liquify Warp"))
                                        }
                                    }
                                }
                            }
                        } else if ((dragMode == DragOperation.DODGE_DRAG || dragMode == DragOperation.BURN_DRAG || dragMode == DragOperation.SMUDGE_DRAG) && draggingLayerId != null) {
                            val targetLayer = currentLayers.find { it.id == draggingLayerId }
                            val ptsCopy = activeRetouchPoints.toList()
                            val finishedMode = dragMode
                            activeRetouchPoints.clear()
                            clearLiveRetouchPreview()
                            if (targetLayer != null && ptsCopy.isNotEmpty()) {
                                val cfg = currentRetouchSettings
                                coroutineScope.launch(Dispatchers.Default) {
                                    val bmp = loadLayerBitmapForRetouch(context, targetLayer.imageAssetUri) ?: return@launch
                                    val sx = bmp.width / targetLayer.width.coerceAtLeast(1f)
                                    val sy = bmp.height / targetLayer.height.coerceAtLeast(1f)
                                    val scaleAvg = (sx + sy) * 0.5f
                                    val bmpPts = ptsCopy.map { (lx, ly) -> (lx * sx) to (ly * sy) }
                                    val result = when (finishedMode) {
                                        DragOperation.DODGE_DRAG -> ProRetouchEngine.applyDodgeBurnStroke(
                                            source = bmp,
                                            strokePoints = bmpPts,
                                            isBurn = false,
                                            range = cfg.dodgeBurnRange,
                                            brushRadiusPx = (cfg.dodgeBurnBrushSize * scaleAvg).coerceAtLeast(6f),
                                            exposure = cfg.dodgeBurnExposure
                                        )
                                        DragOperation.BURN_DRAG -> ProRetouchEngine.applyDodgeBurnStroke(
                                            source = bmp,
                                            strokePoints = bmpPts,
                                            isBurn = true,
                                            range = cfg.dodgeBurnRange,
                                            brushRadiusPx = (cfg.dodgeBurnBrushSize * scaleAvg).coerceAtLeast(6f),
                                            exposure = cfg.dodgeBurnExposure
                                        )
                                        else -> ProRetouchEngine.applySmudgeStroke(
                                            source = bmp,
                                            strokePoints = bmpPts,
                                            brushRadiusPx = (cfg.smudgeBrushSize * scaleAvg).coerceAtLeast(6f),
                                            strength = cfg.smudgeStrength
                                        )
                                    }
                                    bmp.recycle()
                                    val savedPath = ProRetouchEngine.persistRetouchedBitmap(context, result)
                                    result.recycle()
                                    if (savedPath != null) {
                                        val label = when (finishedMode) {
                                            DragOperation.DODGE_DRAG -> "Dodge Brush"
                                            DragOperation.BURN_DRAG -> "Burn Brush"
                                            else -> "Smudge Brush"
                                        }
                                        withContext(Dispatchers.Main) {
                                            currentOnIntent(EditorIntent.CommitRetouchedImage(targetLayer.id, savedPath, label))
                                        }
                                    }
                                }
                            }
                        } else if (dragMode == DragOperation.LASSO_DRAG && draggingLayerId != null) {
                            val targetImg = currentLayers.find { it.id == draggingLayerId }
                            val polyLocal = activeLassoPoints.toList()
                            activeLassoPoints.clear()
                            if (targetImg != null && polyLocal.size >= 3) {
                                val normPoly = polyLocal.map { (lx, ly) ->
                                    (lx / targetImg.width.coerceAtLeast(1f)).coerceIn(0f, 1f) to
                                        (ly / targetImg.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                }
                                coroutineScope.launch(Dispatchers.Default) {
                                    val bmp = loadLayerBitmapForRetouch(context, targetImg.imageAssetUri) ?: return@launch
                                    val res = PhotoCompositingEngine.buildLassoSelectionMask(bmp.width, bmp.height, normPoly)
                                    bmp.recycle()
                                    val localContours = res.contourNormalized.map { (nx, ny) ->
                                        (nx * targetImg.width) to (ny * targetImg.height)
                                    }
                                    withContext(Dispatchers.Main) {
                                        currentOnIntent(
                                            EditorIntent.SetLassoSelection(
                                                layerId = targetImg.id,
                                                maskWidth = res.width,
                                                maskHeight = res.height,
                                                mask = res.mask,
                                                contours = localContours,
                                                polygonNorm = normPoly
                                            )
                                        )
                                    }
                                }
                            }
                        } else if (dragMode in listOf(DragOperation.DRAW, DragOperation.PATH_NODE_DRAG, DragOperation.PATH_CP1_DRAG, DragOperation.PATH_CP2_DRAG) && draggingLayerId != null) {
                            val finalLayer = currentLayers.find { it.id == draggingLayerId }
                            if (finalLayer != null) {
                                val normalized = normalizePathLayer(finalLayer)
                                currentOnIntent(EditorIntent.UpdateLayer(normalized, saveUndo = true))
                            }
                        } else if (dragMode == DragOperation.MOVE && wasQuickTap) {
                            // Double-tap text check!
                            val tappedLayer = currentLayers.find { it.id == draggingLayerId }
                            if (tappedLayer != null && tappedLayer.type == LayerType.TEXT) {
                                val isDoubleTap = (now - lastTapTimeMs) <= 350L &&
                                    lastTapLayerId == tappedLayer.id &&
                                    hypot((touchX - lastTapX).toDouble(), (touchY - lastTapY).toDouble()) < 56.0
                                if (isDoubleTap) {
                                    lastTapTimeMs = 0L
                                    lastTapLayerId = null
                                    currentOnDoubleTapText(tappedLayer)
                                } else {
                                    lastTapTimeMs = now
                                    lastTapX = touchX
                                    lastTapY = touchY
                                    lastTapLayerId = tappedLayer.id
                                }
                            } else {
                                lastTapTimeMs = now
                                lastTapX = touchX
                                lastTapY = touchY
                                lastTapLayerId = tappedLayer?.id
                            }
                        } else if (dragMode == DragOperation.PAN && wasQuickTap && currentActiveTool == ToolType.SELECT) {
                            currentOnIntent(EditorIntent.ClearSelection)
                            lastTapLayerId = null
                        } else if (dragMode == DragOperation.KNIFE_SLICE) {
                            if (activeKnifePoints.size >= 2) {
                                currentOnIntent(EditorIntent.SliceLayersWithKnife(activeKnifePoints.toList()))
                            }
                            activeKnifePoints.clear()
                        } else if (dragMode in listOf(
                                DragOperation.BEZIER_MASK_NODE_DRAG,
                                DragOperation.GRADIENT_START_DRAG,
                                DragOperation.GRADIENT_END_DRAG,
                                DragOperation.CROP_HANDLE_DRAG,
                                DragOperation.MESH_NODE_DRAG,
                                DragOperation.PUPPET_PIN_DRAG,
                                DragOperation.FREEFORM_PIN_DRAG,
                                DragOperation.WIDTH_STOP_DRAG,
                                DragOperation.LIVE_SHAPE_WIDGET_DRAG,
                                DragOperation.TRACKBALL_3D_ORBIT,
                                DragOperation.TRACKBALL_3D_AXIS_Z
                            ) && draggingLayerId != null
                        ) {
                            val finalLayer = currentLayers.find { it.id == draggingLayerId }
                            if (finalLayer != null) {
                                currentOnIntent(EditorIntent.UpdateLayer(finalLayer, saveUndo = true))
                            }
                        } else if (dragMode == DragOperation.SCALE && didMoveDuringDrag && lastScaledBatch != null) {
                            currentOnIntent(
                                EditorIntent.ApplyScaledLayersBatch(
                                    updatedLayers = lastScaledBatch!!,
                                    preDragLayers = preScaleAllLayers,
                                    saveUndo = true
                                )
                            )
                        } else if ((dragMode == DragOperation.MOVE || dragMode == DragOperation.ROTATE || dragMode == DragOperation.PERSPECTIVE_CORNER_DRAG) && draggingLayerId != null && didMoveDuringDrag) {
                            val finalLayer = currentLayers.find { it.id == draggingLayerId }
                            if (finalLayer != null) {
                                currentOnIntent(EditorIntent.UpdateLayer(finalLayer, saveUndo = true))
                            }
                        }

                        if (currentActiveSmartGuides.isNotEmpty() || currentActiveSpacingCallouts.isNotEmpty()) {
                            currentOnIntent(EditorIntent.UpdateSmartGuidesOverlay(emptyList(), emptyList()))
                        }
                        activeHorizontalGuides = emptyList()
                        activeVerticalGuides = emptyList()
                        dragMode = DragOperation.NONE
                        draggingLayerId = null
                        activeHandleIndex = -1
                        activeNodeIndex = -1
                        activeGuideIndex = -1
                        activePerspectiveCorner = -1
                        activeBezierMaskNode = -1
                        activeCropHandle = -1
                        activeLiveShapeWidgetIndex = -1
                        activeMeshNodeDragIdx = -1
                        activePuppetPinId = null
                        activeFreeformPinDragIdx = -1
                        activeWidthStopT = -1f
                        activeWidthAnchorLocal = null
                        scaleDragSnapshot = null
                        preScaleAllLayers = null
                        lastScaledBatch = null
                        didMoveDuringDrag = false
                    }
                }
                true
            }
    ) {
        val activeSelectedLayer = currentLayers.find { it.id == currentSelectedIds.firstOrNull() }
        val nativeCanvas = drawContext.canvas.nativeCanvas
        nativeCanvas.save()

        // 1. Apply Pan and Zoom Transforms
        nativeCanvas.translate(currentPanX, currentPanY)
        nativeCanvas.scale(currentZoom, currentZoom)

        // 2. Draw Artboard Background (Solid / Gradient / Photo / Transparent Checkerboard) & Border
        pooledArtboardRect.set(0f, 0f, currentArtboardWidth, currentArtboardHeight)
        drawingEngine.drawArtboardBackground(
            canvas = nativeCanvas,
            width = currentArtboardWidth,
            height = currentArtboardHeight,
            bgType = currentArtboardBgType,
            color = artboardColor,
            colorEnd = currentArtboardColorEnd,
            gradientAngle = currentArtboardGradientAngle,
            imageUri = currentArtboardImageUri,
            drawCheckerboard = true
        )
        pooledArtboardBorderPaint.strokeWidth = 2f / currentZoom
        nativeCanvas.drawRect(pooledArtboardRect, pooledArtboardBorderPaint)

        // 3. Draw Alignment Grid if enabled
        if (gridEnabled) {
            pooledGridPaint.style = Paint.Style.STROKE
            pooledGridPaint.strokeWidth = 0.75f / currentZoom
            val gridPaint = pooledGridPaint
            val step = currentGridSize.coerceAtLeast(10f)
            when (currentGridStyle.uppercase()) {
                "DOTS" -> {
                    gridPaint.style = Paint.Style.FILL
                    var col = step
                    while (col < currentArtboardWidth) {
                        var row = step
                        while (row < currentArtboardHeight) {
                            nativeCanvas.drawCircle(col, row, 1.5f / currentZoom, gridPaint)
                            row += step
                        }
                        col += step
                    }
                }
                "ISOMETRIC" -> {
                    val slope = 0.57735f
                    var startX = -currentArtboardHeight * slope
                    while (startX < currentArtboardWidth) {
                        val xEnd = startX + currentArtboardHeight / slope
                        nativeCanvas.drawLine(startX, 0f, xEnd, currentArtboardHeight, gridPaint)
                        startX += step * 1.5f
                    }
                    startX = 0f
                    while (startX < currentArtboardWidth + currentArtboardHeight * slope) {
                        val xEnd = startX - currentArtboardHeight / slope
                        nativeCanvas.drawLine(startX, 0f, xEnd, currentArtboardHeight, gridPaint)
                        startX += step * 1.5f
                    }
                }
                else -> {
                    var col = step
                    while (col < currentArtboardWidth) {
                        nativeCanvas.drawLine(col, 0f, col, currentArtboardHeight, gridPaint)
                        col += step
                    }
                    var row = step
                    while (row < currentArtboardHeight) {
                        nativeCanvas.drawLine(0f, row, currentArtboardWidth, row, gridPaint)
                        row += step
                    }
                }
            }
        }

        // 3.5 PixelLab Magnet Snap Division Grid (customizable Columns x Rows)
        if (currentMagnetSnapEnabled) {
            val cols = currentGridColumns.coerceIn(2, 16)
            val rows = currentGridRows.coerceIn(2, 16)
            val magnetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x8800BCD4.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.25f / currentZoom
                pathEffect = DashPathEffect(floatArrayOf(10f / currentZoom, 6f / currentZoom), 0f)
            }
            for (c in 1 until cols) {
                val gx = currentArtboardWidth * c / cols.toFloat()
                nativeCanvas.drawLine(gx, 0f, gx, currentArtboardHeight, magnetPaint)
            }
            for (r in 1 until rows) {
                val gy = currentArtboardHeight * r / rows.toFloat()
                nativeCanvas.drawLine(0f, gy, currentArtboardWidth, gy, magnetPaint)
            }
        }

        // Smart Snapping Guidelines
        if ((currentSnapEnabled || currentMagnetSnapEnabled) && (activeHorizontalGuides.isNotEmpty() || activeVerticalGuides.isNotEmpty())) {
            val guidePaint = Paint().apply {
                color = 0xFFFF007F.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.5f / currentZoom
                pathEffect = DashPathEffect(floatArrayOf(10f / currentZoom, 6f / currentZoom), 0f)
            }
            for (gx in activeVerticalGuides) {
                nativeCanvas.drawLine(gx, 0f, gx, currentArtboardHeight, guidePaint)
            }
            for (gy in activeHorizontalGuides) {
                nativeCanvas.drawLine(0f, gy, currentArtboardWidth, gy, guidePaint)
            }
        }

        // User-placed persistent guides (drawn across full canvas span)
        if (currentShowRulers && (currentHorizontalGuides.isNotEmpty() || currentVerticalGuides.isNotEmpty())) {
            val userGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF00BCD4.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.4f / currentZoom
                pathEffect = DashPathEffect(floatArrayOf(8f / currentZoom, 5f / currentZoom), 0f)
            }
            val spanXMin = -currentPanX / currentZoom - 2000f
            val spanXMax = (size.width - currentPanX) / currentZoom + 2000f
            val spanYMin = -currentPanY / currentZoom - 2000f
            val spanYMax = (size.height - currentPanY) / currentZoom + 2000f
            for (gx in currentVerticalGuides) {
                nativeCanvas.drawLine(gx, spanYMin, gx, spanYMax, userGuidePaint)
            }
            for (gy in currentHorizontalGuides) {
                nativeCanvas.drawLine(spanXMin, gy, spanXMax, gy, userGuidePaint)
            }
        }

        // 4. Render Layers with Per-Layer GPU RenderNode Caching & Viewport Frustum Culling
        val safeZoom = currentZoom.coerceAtLeast(0.05f)
        scratchViewportRect.set(
            (-currentPanX) / safeZoom,
            (-currentPanY) / safeZoom,
            (size.width - currentPanX) / safeZoom,
            (size.height - currentPanY) / safeZoom
        )
        val drawStartNs = System.nanoTime()
        drawingEngine.render(
            canvas = nativeCanvas,
            layers = currentLayers,
            selectedIds = currentSelectedIds,
            canvasZoom = currentZoom,
            activeToolType = currentActiveTool,
            gpuShadersEnabled = hardwarePipelineEnabled,
            contrastLevel = currentContrastLevel,
            maximizeTextContrast = currentMaximizeTextContrast,
            wireframeMode = currentWireframeMode,
            viewportRectCanvas = scratchViewportRect,
            beforeAfterSplitX = if (currentBeforeAfterSplitEnabled) currentArtboardWidth * currentBeforeAfterSplitRatio else null
        )
        if (currentPerspectiveGridMode != PerspectiveGridMode.NONE) {
            drawArchitecturalPerspectiveGrid(
                canvas = nativeCanvas,
                mode = currentPerspectiveGridMode,
                artboardWidth = currentArtboardWidth,
                artboardHeight = currentArtboardHeight,
                zoom = safeZoom
            )
        }
        if (currentBeforeAfterSplitEnabled) {
            drawBeforeAfterSplitLine(
                canvas = nativeCanvas,
                splitX = currentArtboardWidth * currentBeforeAfterSplitRatio,
                artboardHeight = currentArtboardHeight,
                zoom = safeZoom
            )
        }
        if (activeLassoPoints.size >= 2 && activeLassoLayerId != null) {
            val lassoTarget = currentLayers.find { it.id == activeLassoLayerId }
            if (lassoTarget != null) {
                nativeCanvas.save()
                val pivX = lassoTarget.x + lassoTarget.width * lassoTarget.pivotX
                val pivY = lassoTarget.y + lassoTarget.height * lassoTarget.pivotY
                nativeCanvas.translate(pivX, pivY)
                nativeCanvas.rotate(lassoTarget.rotation)
                nativeCanvas.scale(lassoTarget.scaleX, lassoTarget.scaleY)
                nativeCanvas.translate(-lassoTarget.width * lassoTarget.pivotX, -lassoTarget.height * lassoTarget.pivotY)
                val lassoPath = Path()
                lassoPath.moveTo(activeLassoPoints.first().first, activeLassoPoints.first().second)
                for (idx in 1 until activeLassoPoints.size) {
                    lassoPath.lineTo(activeLassoPoints[idx].first, activeLassoPoints[idx].second)
                }
                val lassoStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF00E5FF.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 2.4f / safeZoom
                    pathEffect = DashPathEffect(floatArrayOf(10f / safeZoom, 6f / safeZoom), 0f)
                }
                nativeCanvas.drawPath(lassoPath, lassoStroke)
                if (currentLassoMode == LassoMode.POLYGONAL) {
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFFFFFFF.toInt()
                        style = Paint.Style.FILL
                    }
                    activeLassoPoints.forEachIndexed { i, (lx, ly) ->
                        dotPaint.color = if (i == 0) 0xFFFFEA00.toInt() else 0xFFFFFFFF.toInt()
                        nativeCanvas.drawCircle(lx, ly, (if (i == 0) 6f else 4f) / safeZoom, dotPaint)
                    }
                }
                nativeCanvas.restore()
            }
        }
        if (activeSelectedLayer != null &&
            activeSelectedLayer.type == LayerType.IMAGE &&
            (currentBgCutoutKeepStrokes.isNotEmpty() || currentBgCutoutRemoveStrokes.isNotEmpty() || activeBgCutoutPoints.isNotEmpty())
        ) {
            nativeCanvas.save()
            val pivX = activeSelectedLayer.x + activeSelectedLayer.width * activeSelectedLayer.pivotX
            val pivY = activeSelectedLayer.y + activeSelectedLayer.height * activeSelectedLayer.pivotY
            nativeCanvas.translate(pivX, pivY)
            nativeCanvas.rotate(activeSelectedLayer.rotation)
            nativeCanvas.scale(activeSelectedLayer.scaleX, activeSelectedLayer.scaleY)
            nativeCanvas.translate(
                -activeSelectedLayer.width * activeSelectedLayer.pivotX,
                -activeSelectedLayer.height * activeSelectedLayer.pivotY
            )
            val lw = activeSelectedLayer.width.coerceAtLeast(1f)
            val lh = activeSelectedLayer.height.coerceAtLeast(1f)
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (currentBgCutoutBrushSize / safeZoom).coerceAtLeast(4f)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            fun drawNormStrokeList(strokes: List<List<Pair<Float, Float>>>, colorInt: Int) {
                strokePaint.color = colorInt
                for (st in strokes) {
                    if (st.isEmpty()) continue
                    if (st.size == 1) {
                        val (u, v) = st.first()
                        nativeCanvas.drawPoint(u * lw, v * lh, strokePaint)
                    } else {
                        val p = Path()
                        p.moveTo(st.first().first * lw, st.first().second * lh)
                        for (idx in 1 until st.size) {
                            p.lineTo(st[idx].first * lw, st[idx].second * lh)
                        }
                        nativeCanvas.drawPath(p, strokePaint)
                    }
                }
            }
            drawNormStrokeList(currentBgCutoutKeepStrokes, 0xB000E676.toInt())
            drawNormStrokeList(currentBgCutoutRemoveStrokes, 0xB0FF1744.toInt())
            if (activeBgCutoutPoints.isNotEmpty()) {
                val activeColor = if (currentBgCutoutBrushMode == CutoutBrushMode.KEEP_FOREGROUND) {
                    0xCC00E676.toInt()
                } else {
                    0xCCFF1744.toInt()
                }
                drawNormStrokeList(listOf(activeBgCutoutPoints.toList()), activeColor)
            }
            nativeCanvas.restore()
        }

        // Live Intertwine & Overlap Weave Zone Overlay Badges + Active Freehand Lasso Weave Loop
        if (currentIntertwineInputMode != IntertwineInputMode.OFF ||
            (activeSelectedLayer != null && activeSelectedLayer.intertwineZones.isNotEmpty())
        ) {
            val zoneFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x2200E5FF
                style = Paint.Style.FILL
            }
            val zoneStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF00E5FF.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2.5f / currentZoom.coerceAtLeast(0.1f)
                pathEffect = DashPathEffect(
                    floatArrayOf(10f / currentZoom.coerceAtLeast(0.1f), 6f / currentZoom.coerceAtLeast(0.1f)),
                    0f
                )
            }
            val zoneBadgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF0035EA.toInt()
                style = Paint.Style.FILL
            }
            val zoneBadgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 2f / currentZoom.coerceAtLeast(0.1f)
            }
            val allWeaveZones = if (currentIntertwineInputMode != IntertwineInputMode.OFF) {
                currentLayers.flatMap { it.intertwineZones }
            } else {
                activeSelectedLayer?.intertwineZones.orEmpty()
            }
            val showFullZoneOverlay = currentIntertwineInputMode != IntertwineInputMode.OFF
            for (zone in allWeaveZones) {
                if (showFullZoneOverlay) {
                    val clipPath = EnvelopeWarpAndPerspectiveEngine.buildIntertwineZoneClipPath(zone)
                    nativeCanvas.drawPath(clipPath, zoneFillPaint)
                    nativeCanvas.drawPath(clipPath, zoneStrokePaint)
                }
                val badgeR = (if (showFullZoneOverlay) 8f else 5f) / currentZoom.coerceAtLeast(0.1f)
                nativeCanvas.drawCircle(zone.centerX, zone.centerY, badgeR, zoneBadgeFillPaint)
                nativeCanvas.drawCircle(zone.centerX, zone.centerY, badgeR, zoneBadgeBorderPaint)
            }
            if (activeIntertwineLassoPoints.size >= 2) {
                val lassoPath = Path()
                lassoPath.moveTo(activeIntertwineLassoPoints.first().first, activeIntertwineLassoPoints.first().second)
                for (i in 1 until activeIntertwineLassoPoints.size) {
                    val pt = activeIntertwineLassoPoints[i]
                    lassoPath.lineTo(pt.first, pt.second)
                }
                lassoPath.close()
                nativeCanvas.drawPath(lassoPath, zoneFillPaint)
                nativeCanvas.drawPath(lassoPath, zoneStrokePaint)
            }
        }
        if (showGpuPerformanceHud) {
            val nowNs = System.nanoTime()
            val drawMs = ((nowNs - drawStartNs) / 1_000_000f).coerceAtLeast(0.1f)
            smoothedDrawMs = smoothedDrawMs * 0.85f + drawMs * 0.15f
            if (lastFrameNanos > 0L) {
                val dtMs = ((nowNs - lastFrameNanos) / 1_000_000f).coerceAtLeast(1f)
                val instFps = (1000f / dtMs).coerceIn(1f, 120f)
                smoothedFps = smoothedFps * 0.85f + instFps * 0.15f
            }
            lastFrameNanos = nowNs
            val st = drawingEngine.lastFrameStats
            val modeLabel = if (st.gpuRenderNodeActive && hardwarePipelineEnabled) "GPU" else "CPU"
            val drawn = (st.totalLayers - st.culledCount).coerceAtLeast(0)
            val budgetTag = StylusInputPipeline.classifyFrameBudget(smoothedDrawMs)
            hudStatsText = "${smoothedFps.roundToInt()} FPS · ${"%.1f".format(smoothedDrawMs)}ms ($budgetTag) · $modeLabel · Cache ${st.cachedHits}/$drawn · Culled ${st.culledCount}"
        }

        // 4.25 Real-time Knife Tool Freehand Slice Preview Line
        if (dragMode == DragOperation.KNIFE_SLICE && activeKnifePoints.size >= 2) {
            val knifePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFF1744.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 3f / safeZoom
                pathEffect = DashPathEffect(floatArrayOf(14f / safeZoom, 8f / safeZoom), 0f)
            }
            val kp = Path()
            kp.moveTo(activeKnifePoints.first().first, activeKnifePoints.first().second)
            for (idx in 1 until activeKnifePoints.size) {
                kp.lineTo(activeKnifePoints[idx].first, activeKnifePoints[idx].second)
            }
            nativeCanvas.drawPath(kp, knifePaint)
        }

        // 4.5 Interactive Path Nodes & Bezier Control Handles (in Layer Local Space)
        if (activeSelectedLayer != null && activeSelectedLayer.type == LayerType.PATH) {
            nativeCanvas.save()
            val pivotXAbs = activeSelectedLayer.x + activeSelectedLayer.width * activeSelectedLayer.pivotX
            val pivotYAbs = activeSelectedLayer.y + activeSelectedLayer.height * activeSelectedLayer.pivotY
            nativeCanvas.translate(pivotXAbs, pivotYAbs)
            nativeCanvas.rotate(activeSelectedLayer.rotation)
            nativeCanvas.scale(activeSelectedLayer.scaleX, activeSelectedLayer.scaleY)
            nativeCanvas.translate(-activeSelectedLayer.width * activeSelectedLayer.pivotX, -activeSelectedLayer.height * activeSelectedLayer.pivotY)

            val anchorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF263CD9.toInt()
                style = Paint.Style.FILL
            }
            val anchorOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 2f / currentZoom
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF00BCD4.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.2f / currentZoom
            }
            val controlPointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF00BCD4.toInt()
                style = Paint.Style.FILL
            }

            for ((idx, node) in activeSelectedLayer.pathNodes.withIndex()) {
                if (node.cp1x != node.x || node.cp1y != node.y) {
                    nativeCanvas.drawLine(node.x, node.y, node.cp1x, node.cp1y, linePaint)
                    nativeCanvas.drawCircle(node.cp1x, node.cp1y, 4.5f / currentZoom, controlPointPaint)
                }
                if (node.cp2x != node.x || node.cp2y != node.y) {
                    nativeCanvas.drawLine(node.x, node.y, node.cp2x, node.cp2y, linePaint)
                    nativeCanvas.drawCircle(node.cp2x, node.cp2y, 4.5f / currentZoom, controlPointPaint)
                }
                val isSelectedNode = currentSelectedPathNodeIndex == idx
                val r = when {
                    isSelectedNode -> 8.5f / currentZoom
                    idx == 0 && !activeSelectedLayer.pathClosed -> 7.5f / currentZoom
                    else -> 6f / currentZoom
                }
                if (isSelectedNode) {
                    val selNodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFFFAB00.toInt()
                        style = Paint.Style.FILL
                    }
                    nativeCanvas.drawCircle(node.x, node.y, r, selNodePaint)
                } else {
                    nativeCanvas.drawCircle(node.x, node.y, r, anchorPaint)
                }
                nativeCanvas.drawCircle(node.x, node.y, r, anchorOuterPaint)
            }
            nativeCanvas.restore()
        }

        // 4.6 Drag-Box Marquee Multi-Select Rectangle
        val ms = marqueeStartCanvas
        val me = marqueeEndCanvas
        if (dragMode == DragOperation.MARQUEE_SELECT && ms != null && me != null) {
            val mRect = RectF(minOf(ms.x, me.x), minOf(ms.y, me.y), maxOf(ms.x, me.x), maxOf(ms.y, me.y))
            val mFill = Paint().apply { color = 0x26263CD9; style = Paint.Style.FILL }
            val mStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF263CD9.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2f / safeZoom
                pathEffect = DashPathEffect(floatArrayOf(10f / safeZoom, 6f / safeZoom), 0f)
            }
            nativeCanvas.drawRect(mRect, mFill)
            nativeCanvas.drawRect(mRect, mStroke)
        }

        // 4.7 Illustrator Shape Builder Interactive Regions Overlay
        if (currentActiveTool == ToolType.SHAPE_BUILDER && currentShapeBuilderRegions.isNotEmpty()) {
            val baseRegionStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xCC00BCD4.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.8f / safeZoom
                pathEffect = DashPathEffect(floatArrayOf(8f / safeZoom, 5f / safeZoom), 0f)
            }
            val activeRegionFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (currentShapeBuilderEraseMode) 0x66FF1744 else 0x55263CD9
                style = Paint.Style.FILL
            }
            val activeRegionStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (currentShapeBuilderEraseMode) 0xFFFF1744.toInt() else 0xFF263CD9.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 3f / safeZoom
            }
            for (region in currentShapeBuilderRegions) {
                val isTouched = region.id in activeShapeBuilderTouched
                if (isTouched) {
                    nativeCanvas.drawPath(region.path, activeRegionFill)
                    nativeCanvas.drawPath(region.path, activeRegionStroke)
                } else {
                    nativeCanvas.drawPath(region.path, baseRegionStroke)
                }
            }
            if (activeShapeBuilderStroke.size >= 2) {
                val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (currentShapeBuilderEraseMode) 0xFFFF1744.toInt() else 0xFF00E676.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 3.5f / safeZoom
                    strokeCap = Paint.Cap.ROUND
                }
                val tp = Path()
                tp.moveTo(activeShapeBuilderStroke.first().first, activeShapeBuilderStroke.first().second)
                for (i in 1 until activeShapeBuilderStroke.size) {
                    tp.lineTo(activeShapeBuilderStroke[i].first, activeShapeBuilderStroke[i].second)
                }
                nativeCanvas.drawPath(tp, trailPaint)
            }
        }

        // 5. Real-time transient Layer Mask brush preview (Red = Hide/Erase, Emerald = Reveal/Restore)
        if (dragMode == DragOperation.ERASE && activeSelectedLayer != null) {
            nativeCanvas.save()
            nativeCanvas.translate(activeSelectedLayer.x, activeSelectedLayer.y)
            val eraserLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (currentMaskRestore) 0xFF00E676.toInt() else 0xFFFF1744.toInt()
                style = Paint.Style.FILL
                alpha = if (currentMaskHardness < 0.5f) 115 else 155
            }
            for (p in activeEraserPoints) {
                nativeCanvas.drawCircle(p.first, p.second, currentEraserWidth / 2f, eraserLinePaint)
            }
            nativeCanvas.restore()
        }

        // 5.2 Smart Guides & Live Pixel Spacing Callouts (Artboard Coordinates)
        if (currentSmartGuidesEnabled && (currentActiveSmartGuides.isNotEmpty() || currentActiveSpacingCallouts.isNotEmpty())) {
            drawSmartGuidesAndSpacingOverlay(
                canvas = nativeCanvas,
                guides = currentActiveSmartGuides,
                callouts = currentActiveSpacingCallouts,
                zoom = safeZoom
            )
        }

        // 5.3 Magic Wand Marching-Ants Selection Contour Overlay
        val wandLayer = currentLayers.find { it.id == currentMagicWandLayerId && it.visible }
        if (wandLayer != null && currentMagicWandContours.isNotEmpty()) {
            nativeCanvas.save()
            nativeCanvas.translate(wandLayer.x + wandLayer.width * 0.5f, wandLayer.y + wandLayer.height * 0.5f)
            nativeCanvas.rotate(wandLayer.rotation)
            nativeCanvas.translate(-wandLayer.width * 0.5f, -wandLayer.height * 0.5f)
            val dotRadius = (2.2f / safeZoom).coerceIn(0.8f, 4f)
            val whiteDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
            val cyanDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF00E5FF.toInt(); style = Paint.Style.FILL }
            currentMagicWandContours.forEachIndexed { idx, (cx, cy) ->
                nativeCanvas.drawCircle(cx, cy, dotRadius, if (idx % 2 == 0) whiteDot else cyanDot)
            }
            nativeCanvas.restore()
        }

        // 5.4 Live Retouch Interactive Preview Bitmap + Brush Ring + Clone Source Crosshair
        val tickRead = liveRetouchTick // observe live preview updates
        val previewBmp = liveRetouchBitmap
        val previewTarget = if (tickRead >= 0 && previewBmp != null && !previewBmp.isRecycled && liveRetouchLayerId != null) {
            currentLayers.find { it.id == liveRetouchLayerId && it.visible }
        } else null
        if (previewTarget != null && previewBmp != null && !previewBmp.isRecycled) {
            nativeCanvas.save()
            nativeCanvas.translate(previewTarget.x + previewTarget.width * 0.5f, previewTarget.y + previewTarget.height * 0.5f)
            nativeCanvas.rotate(previewTarget.rotation)
            nativeCanvas.translate(-previewTarget.width * 0.5f, -previewTarget.height * 0.5f)
            val dstRect = RectF(0f, 0f, previewTarget.width, previewTarget.height)
            val previewPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (previewTarget.opacity * 255f).roundToInt().coerceIn(0, 255)
            }
            nativeCanvas.drawBitmap(previewBmp, null, dstRect, previewPaint)
            nativeCanvas.restore()
        }

        val isRetouchToolActive = currentActiveTool in listOf(
            ToolType.CLONE_STAMP, ToolType.LIQUIFY, ToolType.DODGE, ToolType.BURN, ToolType.SMUDGE
        )
        if (activeSelectedLayer != null && isRetouchToolActive) {
            nativeCanvas.save()
            nativeCanvas.translate(activeSelectedLayer.x + activeSelectedLayer.width * 0.5f, activeSelectedLayer.y + activeSelectedLayer.height * 0.5f)
            nativeCanvas.rotate(activeSelectedLayer.rotation)
            nativeCanvas.translate(-activeSelectedLayer.width * 0.5f, -activeSelectedLayer.height * 0.5f)

            if (currentActiveTool == ToolType.CLONE_STAMP && currentCloneSourcePoint != null) {
                val (sx, sy) = currentCloneSourcePoint!!
                val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF00E5FF.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 2.2f / safeZoom
                }
                val r = 12f / safeZoom
                nativeCanvas.drawCircle(sx, sy, r, crossPaint)
                nativeCanvas.drawLine(sx - r * 1.5f, sy, sx + r * 1.5f, sy, crossPaint)
                nativeCanvas.drawLine(sx, sy - r * 1.5f, sx, sy + r * 1.5f, crossPaint)
            }
            val isRetouchDragging = dragMode in listOf(
                DragOperation.CLONE_STAMP_DRAG, DragOperation.LIQUIFY_DRAG,
                DragOperation.DODGE_DRAG, DragOperation.BURN_DRAG, DragOperation.SMUDGE_DRAG
            )
            if (isRetouchDragging && activeRetouchPoints.isNotEmpty()) {
                val brushRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = when (dragMode) {
                        DragOperation.LIQUIFY_DRAG -> 0xCCAB47BC.toInt()
                        DragOperation.DODGE_DRAG -> 0xCCFFD740.toInt()
                        DragOperation.BURN_DRAG -> 0xCCFF6D00.toInt()
                        DragOperation.SMUDGE_DRAG -> 0xCC00E676.toInt()
                        else -> 0xCC00E5FF.toInt()
                    }
                    style = Paint.Style.STROKE
                    strokeWidth = 2.2f / safeZoom
                }
                val lastPt = activeRetouchPoints.last()
                val previewRadius = when (dragMode) {
                    DragOperation.LIQUIFY_DRAG -> currentRetouchSettings.liquifyBrushSize
                    DragOperation.DODGE_DRAG, DragOperation.BURN_DRAG -> currentRetouchSettings.dodgeBurnBrushSize
                    DragOperation.SMUDGE_DRAG -> currentRetouchSettings.smudgeBrushSize
                    else -> currentRetouchSettings.cloneBrushSize
                }
                nativeCanvas.drawCircle(lastPt.first, lastPt.second, previewRadius, brushRing)
            }
            nativeCanvas.restore()
        }

        // 5.45 Live Pencil / Custom Brush Stylus Pressure Reticle
        if (dragMode == DragOperation.PENCIL_DRAW && activePrimaryDrawNodes.isNotEmpty()) {
            val activeStrokeLayer = currentLayers.find { it.id == draggingLayerId }
            val tipNode = activePrimaryDrawNodes.last()
            val baseDiameter = (activeStrokeLayer?.strokeWidth ?: currentProDrawSettings.brushSize).coerceAtLeast(4f)
            val pMult = if (activeStrokeLayer != null && activeStrokeLayer.vectorBrushMode != com.example.data.model.VectorBrushMode.NONE) {
                CustomBrushAndPatternEngine.computePressureSizeMultiplier(
                    pressure = tipNode.pressure,
                    sensitivity = activeStrokeLayer.vectorBrushPressureSize
                )
            } else {
                tipNode.pressure.coerceIn(0.35f, 2f)
            }
            val liveRadius = (baseDiameter * 0.5f * pMult).coerceAtLeast(3f / safeZoom)
            val outerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xCCFFFFFF.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2.6f / safeZoom
            }
            val innerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xEE3D5AFE.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.4f / safeZoom
            }
            nativeCanvas.drawCircle(tipNode.x, tipNode.y, liveRadius, outerRing)
            nativeCanvas.drawCircle(tipNode.x, tipNode.y, liveRadius, innerRing)
        }

        // 5.5 Live Symmetry & Mandala Axes Overlay
        val symMode = currentProDrawSettings.symmetryMode
        if (currentActiveTool == ToolType.PENCIL && symMode != SymmetryMode.NONE) {
            val px = currentArtboardWidth * currentProDrawSettings.symmetryPivotX
            val py = currentArtboardHeight * currentProDrawSettings.symmetryPivotY
            pooledSymmetryAxisPaint.strokeWidth = 1.6f / safeZoom
            val axisPaint = pooledSymmetryAxisPaint
            val pivotPaint = pooledSymmetryPivotPaint
            when (symMode) {
                SymmetryMode.VERTICAL -> nativeCanvas.drawLine(px, 0f, px, currentArtboardHeight, axisPaint)
                SymmetryMode.HORIZONTAL -> nativeCanvas.drawLine(0f, py, currentArtboardWidth, py, axisPaint)
                SymmetryMode.QUAD -> {
                    nativeCanvas.drawLine(px, 0f, px, currentArtboardHeight, axisPaint)
                    nativeCanvas.drawLine(0f, py, currentArtboardWidth, py, axisPaint)
                }
                SymmetryMode.RADIAL -> {
                    val axes = currentProDrawSettings.radialAxes.coerceIn(3, 16)
                    val span = hypot(currentArtboardWidth.toDouble(), currentArtboardHeight.toDouble()).toFloat()
                    for (k in 0 until axes) {
                        val a = (2.0 * Math.PI * k) / axes
                        nativeCanvas.drawLine(
                            px, py,
                            px + (cos(a) * span).toFloat(),
                            py + (sin(a) * span).toFloat(),
                            axisPaint
                        )
                    }
                }
                SymmetryMode.NONE -> Unit
            }
            nativeCanvas.drawCircle(px, py, 6f / safeZoom, pivotPaint)
        }

        nativeCanvas.restore()

        // 6. Screen-Space Interactive Transform Handles or 4-Corner Perspective Pins
        val showPerspectiveCornerPins = (currentPerspectiveEditMode || activeSelectedLayer?.perspectivePinModeActive == true)
        if (showPerspectiveCornerPins && activeSelectedLayer != null && !activeSelectedLayer.locked) {
            val w = activeSelectedLayer.width
            val h = activeSelectedLayer.height
            val pTL = mapLayerLocalToScreen(activeSelectedLayer.quadTopLeftX, activeSelectedLayer.quadTopLeftY, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val pTR = mapLayerLocalToScreen(w + activeSelectedLayer.quadTopRightX, activeSelectedLayer.quadTopRightY, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val pBR = mapLayerLocalToScreen(w + activeSelectedLayer.quadBottomRightX, h + activeSelectedLayer.quadBottomRightY, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val pBL = mapLayerLocalToScreen(activeSelectedLayer.quadBottomLeftX, h + activeSelectedLayer.quadBottomLeftY, activeSelectedLayer, currentZoom, currentPanX, currentPanY)

            pooledQuadPath.reset()
            pooledQuadPath.moveTo(pTL.x, pTL.y)
            pooledQuadPath.lineTo(pTR.x, pTR.y)
            pooledQuadPath.lineTo(pBR.x, pBR.y)
            pooledQuadPath.lineTo(pBL.x, pBL.y)
            pooledQuadPath.close()
            nativeCanvas.drawPath(pooledQuadPath, pooledQuadOutlinePaint)

            // 3x3 Bilinear Subdivision Grid lines inside the perspective quad
            for (step in 1..2) {
                val t = step / 3f
                val topX = pTL.x + (pTR.x - pTL.x) * t
                val topY = pTL.y + (pTR.y - pTL.y) * t
                val botX = pBL.x + (pBR.x - pBL.x) * t
                val botY = pBL.y + (pBR.y - pBL.y) * t
                nativeCanvas.drawLine(topX, topY, botX, botY, pooledQuadMeshPaint)

                val leftX = pTL.x + (pBL.x - pTL.x) * t
                val leftY = pTL.y + (pBL.y - pTL.y) * t
                val rightX = pTR.x + (pBR.x - pTR.x) * t
                val rightY = pTR.y + (pBR.y - pTR.y) * t
                nativeCanvas.drawLine(leftX, leftY, rightX, rightY, pooledQuadMeshPaint)
            }

            val pins = arrayOf(pTL, pTR, pBR, pBL)
            for (idx in pins.indices) {
                val pt = pins[idx]
                val isDraggingPin = (dragMode == DragOperation.PERSPECTIVE_CORNER_DRAG && activePerspectiveCorner == idx)
                val r = if (isDraggingPin) 15f else 12f
                nativeCanvas.drawCircle(pt.x, pt.y, r + 8f, pooledPinHaloPaint)
                nativeCanvas.drawCircle(pt.x, pt.y, r, if (isDraggingPin) pooledPinActiveFill else pooledPinFillPaint)
                nativeCanvas.drawCircle(pt.x, pt.y, r, pooledPinStrokePaint)
            }
        } else if (currentGizmo3DActive &&
            activeSelectedLayer != null &&
            activeSelectedLayer.supportsTrue3D &&
            activeSelectedLayer.is3DEnabled &&
            !activeSelectedLayer.locked
        ) {
            drawOnCanvas3DTrackballGizmo(
                canvas = nativeCanvas,
                layer = activeSelectedLayer,
                zoom = currentZoom,
                panX = currentPanX,
                panY = currentPanY,
                density = density.density,
                activeDragMode = dragMode
            )
        } else if (currentPuppetWarpEditMode && activeSelectedLayer != null && !activeSelectedLayer.locked) {
            val lw = activeSelectedLayer.width.coerceAtLeast(1f)
            val lh = activeSelectedLayer.height.coerceAtLeast(1f)
            val pins = activeSelectedLayer.puppetPins
            val screenPts = pins.map { pin ->
                mapLayerLocalToScreen(
                    pin.currentU * lw,
                    pin.currentV * lh,
                    activeSelectedLayer,
                    currentZoom,
                    currentPanX,
                    currentPanY
                )
            }
            val restPts = pins.map { pin ->
                mapLayerLocalToScreen(
                    pin.originU * lw,
                    pin.originV * lh,
                    activeSelectedLayer,
                    currentZoom,
                    currentPanX,
                    currentPanY
                )
            }
            val meshLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x9900E5FF.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2f
                pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
            }
            val displacementPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xAAFFAB00.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
            }
            for (i in screenPts.indices) {
                for (j in i + 1 until screenPts.size) {
                    nativeCanvas.drawLine(screenPts[i].x, screenPts[i].y, screenPts[j].x, screenPts[j].y, meshLinePaint)
                }
                nativeCanvas.drawLine(restPts[i].x, restPts[i].y, screenPts[i].x, screenPts[i].y, displacementPaint)
            }
            val pinHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44FFAB00; style = Paint.Style.FILL }
            val pinCore = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFAB00.toInt(); style = Paint.Style.FILL }
            val pinCoreActive = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF00E5FF.toInt(); style = Paint.Style.FILL }
            val pinRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3.5f }
            val pinCenterDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF141624.toInt(); style = Paint.Style.FILL }
            screenPts.forEachIndexed { idx, pt ->
                val pin = pins[idx]
                val isSel = pin.id == currentSelectedPuppetPinId || (dragMode == DragOperation.PUPPET_PIN_DRAG && activePuppetPinId == pin.id)
                val r = if (isSel) 15f else 12f
                nativeCanvas.drawCircle(pt.x, pt.y, r + 7f, pinHalo)
                nativeCanvas.drawCircle(pt.x, pt.y, r, if (isSel) pinCoreActive else pinCore)
                nativeCanvas.drawCircle(pt.x, pt.y, r, pinRing)
                nativeCanvas.drawCircle(pt.x, pt.y, 3.8f, pinCenterDot)
            }
        } else if ((currentFreeformGradientEditMode || (currentGradientHandleEditMode && activeSelectedLayer?.freeformGradientEnabled == true)) &&
            activeSelectedLayer != null && !activeSelectedLayer.locked
        ) {
            val lw = activeSelectedLayer.width.coerceAtLeast(1f)
            val lh = activeSelectedLayer.height.coerceAtLeast(1f)
            val pins = if (activeSelectedLayer.freeformPins.isEmpty()) {
                com.example.data.model.FreeformGradientPin.defaultQuadPins()
            } else {
                activeSelectedLayer.freeformPins
            }
            val screenPts = pins.map { pin ->
                mapLayerLocalToScreen(
                    pin.u * lw,
                    pin.v * lh,
                    activeSelectedLayer,
                    currentZoom,
                    currentPanX,
                    currentPanY
                )
            }
            val webPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x77FFFFFF
                style = Paint.Style.STROKE
                strokeWidth = 1.8f
                pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
            }
            for (i in screenPts.indices) {
                val next = (i + 1) % screenPts.size
                if (screenPts.size >= 2) {
                    nativeCanvas.drawLine(screenPts[i].x, screenPts[i].y, screenPts[next].x, screenPts[next].y, webPaint)
                }
            }
            val whiteRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3.5f }
            val activeRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFEA00.toInt(); style = Paint.Style.STROKE; strokeWidth = 4.5f }
            val darkOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC11131D.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.8f }
            screenPts.forEachIndexed { idx, pt ->
                val pin = pins[idx]
                val isSel = idx == currentSelectedFreeformPinIndex
                val haloR = (22f * pin.spread.coerceIn(0.4f, 2.2f))
                val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = (pin.colorArgb and 0x00FFFFFF) or 0x44000000
                    style = Paint.Style.FILL
                }
                val colorFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = pin.colorArgb
                    style = Paint.Style.FILL
                }
                val r = if (isSel) 16f else 13f
                nativeCanvas.drawCircle(pt.x, pt.y, haloR, haloPaint)
                nativeCanvas.drawCircle(pt.x, pt.y, r, colorFill)
                nativeCanvas.drawCircle(pt.x, pt.y, r, if (isSel) activeRing else whiteRing)
                nativeCanvas.drawCircle(pt.x, pt.y, r + 2f, darkOutline)
            }
        } else if (currentBezierMaskEditMode && activeSelectedLayer != null && activeSelectedLayer.bezierMaskNodes.size >= 3) {
            val maskScreenPts = activeSelectedLayer.bezierMaskNodes.map { n ->
                mapLayerLocalToScreen(n.x, n.y, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            }
            val maskOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFB300.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 3f
                pathEffect = DashPathEffect(floatArrayOf(10f, 6f), 0f)
            }
            val maskFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x26FFB300
                style = Paint.Style.FILL
            }
            val mp = Path()
            maskScreenPts.forEachIndexed { idx, pt ->
                if (idx == 0) mp.moveTo(pt.x, pt.y) else mp.lineTo(pt.x, pt.y)
            }
            mp.close()
            nativeCanvas.drawPath(mp, maskFill)
            nativeCanvas.drawPath(mp, maskOutline)
            val pinCore = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
            val pinRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFB300.toInt(); style = Paint.Style.STROKE; strokeWidth = 3.5f }
            maskScreenPts.forEachIndexed { idx, pt ->
                val r = if (dragMode == DragOperation.BEZIER_MASK_NODE_DRAG && activeBezierMaskNode == idx) 14f else 11f
                nativeCanvas.drawCircle(pt.x, pt.y, r, pinCore)
                nativeCanvas.drawCircle(pt.x, pt.y, r, pinRing)
            }
        } else if (currentGradientHandleEditMode && activeSelectedLayer != null && !activeSelectedLayer.locked) {
            if (activeSelectedLayer.fillType == FillType.MESH_GRADIENT) {
                val mesh = activeSelectedLayer.meshGradient ?: MeshGradientData()
                val screenNodes = mesh.points.map { n ->
                    mapLayerLocalToScreen(
                        n.u * activeSelectedLayer.width,
                        n.v * activeSelectedLayer.height,
                        activeSelectedLayer, currentZoom, currentPanX, currentPanY
                    )
                }
                val gridLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xAAFFFFFF.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                    pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
                }
                for (r in 0 until mesh.rows) {
                    for (c in 0 until mesh.cols) {
                        val idx = r * mesh.cols + c
                        if (idx >= screenNodes.size) continue
                        val cur = screenNodes[idx]
                        if (c + 1 < mesh.cols && idx + 1 < screenNodes.size) {
                            val right = screenNodes[idx + 1]
                            nativeCanvas.drawLine(cur.x, cur.y, right.x, right.y, gridLine)
                        }
                        if (r + 1 < mesh.rows && idx + mesh.cols < screenNodes.size) {
                            val down = screenNodes[idx + mesh.cols]
                            nativeCanvas.drawLine(cur.x, cur.y, down.x, down.y, gridLine)
                        }
                    }
                }
                val ringW = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3.5f }
                val ringSel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFAB00.toInt(); style = Paint.Style.STROKE; strokeWidth = 4.5f }
                screenNodes.forEachIndexed { idx, pt ->
                    val node = mesh.points[idx]
                    val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = node.color; style = Paint.Style.FILL }
                    val isSel = idx == currentSelectedMeshNodeIndex
                    val rad = if (isSel) 16f else 12.5f
                    nativeCanvas.drawCircle(pt.x, pt.y, rad, fillP)
                    nativeCanvas.drawCircle(pt.x, pt.y, rad, if (isSel) ringSel else ringW)
                }
            } else {
                val (gStart, gEnd) = computeGradientHandleLocalPoints(activeSelectedLayer)
                val pStart = mapLayerLocalToScreen(gStart.x, gStart.y, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                val pEnd = mapLayerLocalToScreen(gEnd.x, gEnd.y, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                val rodShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0x88000000.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 6f
                }
                val rodMain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }
                nativeCanvas.drawLine(pStart.x, pStart.y, pEnd.x, pEnd.y, rodShadow)
                nativeCanvas.drawLine(pStart.x, pStart.y, pEnd.x, pEnd.y, rodMain)
                if (activeSelectedLayer.fillType == FillType.RADIAL_GRADIENT || activeSelectedLayer.fillType == FillType.SWEEP_GRADIENT) {
                    val radiusScreen = hypot((pEnd.x - pStart.x).toDouble(), (pEnd.y - pStart.y).toDouble()).toFloat()
                    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xAAFFFFFF.toInt()
                        style = Paint.Style.STROKE
                        strokeWidth = 2f
                        pathEffect = DashPathEffect(floatArrayOf(10f, 6f), 0f)
                    }
                    nativeCanvas.drawCircle(pStart.x, pStart.y, radiusScreen, ringPaint)
                }
                val startFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = activeSelectedLayer.fillColor; style = Paint.Style.FILL }
                val endFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = activeSelectedLayer.fillColorEnd; style = Paint.Style.FILL }
                val ringW = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 4f }
                val ringB = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1A1C2E.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.5f }
                nativeCanvas.drawCircle(pStart.x, pStart.y, 15f, startFill)
                nativeCanvas.drawCircle(pStart.x, pStart.y, 15f, ringW)
                nativeCanvas.drawCircle(pStart.x, pStart.y, 17f, ringB)
                nativeCanvas.drawCircle(pEnd.x, pEnd.y, 15f, endFill)
                nativeCanvas.drawCircle(pEnd.x, pEnd.y, 15f, ringW)
                nativeCanvas.drawCircle(pEnd.x, pEnd.y, 17f, ringB)
            }
        } else if (currentActiveTool == ToolType.WIDTH_TOOL && activeSelectedLayer != null && !activeSelectedLayer.locked) {
            val samples = sampleWidthToolHandles(activeSelectedLayer)
            val halfStroke = activeSelectedLayer.strokeWidth.coerceAtLeast(4f) * 0.5f
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFF9100.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
            val handleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF6D00.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f }
            samples.forEach { s ->
                val pc = mapLayerLocalToScreen(s.centerX, s.centerY, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
                val p1 = mapLayerLocalToScreen(
                    s.centerX + s.normalX * halfStroke * s.multiplier,
                    s.centerY + s.normalY * halfStroke * s.multiplier,
                    activeSelectedLayer, currentZoom, currentPanX, currentPanY
                )
                val p2 = mapLayerLocalToScreen(
                    s.centerX - s.normalX * halfStroke * s.multiplier,
                    s.centerY - s.normalY * halfStroke * s.multiplier,
                    activeSelectedLayer, currentZoom, currentPanX, currentPanY
                )
                nativeCanvas.drawLine(p1.x, p1.y, p2.x, p2.y, barPaint)
                nativeCanvas.drawCircle(pc.x, pc.y, 6f, handleRing)
                for (pt in listOf(p1, p2)) {
                    val d = Path().apply {
                        moveTo(pt.x, pt.y - 10f)
                        lineTo(pt.x + 10f, pt.y)
                        lineTo(pt.x, pt.y + 10f)
                        lineTo(pt.x - 10f, pt.y)
                        close()
                    }
                    nativeCanvas.drawPath(d, handleFill)
                    nativeCanvas.drawPath(d, handleRing)
                }
            }
        } else if (currentCropEditMode && activeSelectedLayer != null && activeSelectedLayer.type == LayerType.IMAGE && !activeSelectedLayer.locked) {
            val cropPts = computeCropHandleScreenPoints(activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val tl = cropPts[0]; val tr = cropPts[2]; val br = cropPts[4]; val bl = cropPts[6]
            val fullTL = mapLayerLocalToScreen(0f, 0f, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val fullTR = mapLayerLocalToScreen(activeSelectedLayer.width, 0f, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val fullBR = mapLayerLocalToScreen(activeSelectedLayer.width, activeSelectedLayer.height, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val fullBL = mapLayerLocalToScreen(0f, activeSelectedLayer.height, activeSelectedLayer, currentZoom, currentPanX, currentPanY)

            // Dim outside crop area
            val outerPath = Path().apply {
                moveTo(fullTL.x, fullTL.y); lineTo(fullTR.x, fullTR.y); lineTo(fullBR.x, fullBR.y); lineTo(fullBL.x, fullBL.y); close()
                moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close()
                fillType = Path.FillType.EVEN_ODD
            }
            nativeCanvas.drawPath(outerPath, Paint().apply { color = 0x88000000.toInt(); style = Paint.Style.FILL })

            // Crop frame & Rule-of-Thirds grid
            val cropFrame = Path().apply {
                moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close()
            }
            nativeCanvas.drawPath(cropFrame, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3f
            })
            val thirdsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x88FFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.2f
            }
            for (step in 1..2) {
                val t = step / 3f
                nativeCanvas.drawLine(tl.x + (tr.x - tl.x) * t, tl.y + (tr.y - tl.y) * t, bl.x + (br.x - bl.x) * t, bl.y + (br.y - bl.y) * t, thirdsPaint)
                nativeCanvas.drawLine(tl.x + (bl.x - tl.x) * t, tl.y + (bl.y - tl.y) * t, tr.x + (br.x - tr.x) * t, tr.y + (br.y - tr.y) * t, thirdsPaint)
            }
            val cropW = (activeSelectedLayer.cropRight - activeSelectedLayer.cropLeft) * activeSelectedLayer.width
            val cropH = (activeSelectedLayer.cropBottom - activeSelectedLayer.cropTop) * activeSelectedLayer.height
            if (activeSelectedLayer.cornerRadius >= minOf(cropW, cropH) * 0.45f && minOf(cropW, cropH) > 4f) {
                val centerPt = mapLayerLocalToScreen(
                    activeSelectedLayer.width * (activeSelectedLayer.cropLeft + activeSelectedLayer.cropRight) * 0.5f,
                    activeSelectedLayer.height * (activeSelectedLayer.cropTop + activeSelectedLayer.cropBottom) * 0.5f,
                    activeSelectedLayer, currentZoom, currentPanX, currentPanY
                )
                val radPx = (minOf(cropW, cropH) * 0.5f) * currentZoom
                nativeCanvas.drawCircle(centerPt.x, centerPt.y, radPx, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xDD00E5FF.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 2.5f
                })
            }
            val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
            val handleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF263CD9.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f }
            cropPts.forEachIndexed { idx, pt ->
                val r = if (idx % 2 == 0) 11f else 8f
                nativeCanvas.drawCircle(pt.x, pt.y, r, handleFill)
                nativeCanvas.drawCircle(pt.x, pt.y, r, handleRing)
            }
        } else if (currentActiveTool == ToolType.SELECT && activeSelectedLayer != null) {
            val w = activeSelectedLayer.width
            val h = activeSelectedLayer.height
            val l = activeSelectedLayer.x
            val r = l + w
            val t = activeSelectedLayer.y
            val b = t + h

            val tlScreen = mapArtboardToScreenRotated(l, t, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val trScreen = mapArtboardToScreenRotated(r, t, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val brScreen = mapArtboardToScreenRotated(r, b, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val blScreen = mapArtboardToScreenRotated(l, b, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val tmScreen = mapArtboardToScreenRotated(l + w / 2f, t, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val bmScreen = mapArtboardToScreenRotated(l + w / 2f, b, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val rmScreen = mapArtboardToScreenRotated(r, t + h / 2f, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val lmScreen = mapArtboardToScreenRotated(l, t + h / 2f, activeSelectedLayer, currentZoom, currentPanX, currentPanY)
            val rotHandle = mapArtboardToScreenRotated(l + w / 2f, t - 40f / currentZoom, activeSelectedLayer, currentZoom, currentPanX, currentPanY)

            pooledSelectionBorderPath.reset()
            pooledSelectionBorderPath.moveTo(tlScreen.x, tlScreen.y)
            pooledSelectionBorderPath.lineTo(trScreen.x, trScreen.y)
            pooledSelectionBorderPath.lineTo(brScreen.x, brScreen.y)
            pooledSelectionBorderPath.lineTo(blScreen.x, blScreen.y)
            pooledSelectionBorderPath.close()
            nativeCanvas.drawPath(pooledSelectionBorderPath, pooledSelectionOutlinePaint)

            nativeCanvas.drawLine(tmScreen.x, tmScreen.y, rotHandle.x, rotHandle.y, pooledSelectionRodPaint)

            val handlePoints = listOf(
                tlScreen, tmScreen, trScreen, rmScreen, brScreen, bmScreen, blScreen, lmScreen, rotHandle
            )
            for (hIdx in handlePoints.indices) {
                val pt = handlePoints[hIdx]
                if (hIdx == 8) {
                    nativeCanvas.drawCircle(pt.x, pt.y, 8f, pooledHandleCorePaint)
                    nativeCanvas.drawCircle(pt.x, pt.y, 8f, pooledHandleEdgePaint)
                } else {
                    nativeCanvas.drawRect(pt.x - 7f, pt.y - 7f, pt.x + 7f, pt.y + 7f, pooledHandleCorePaint)
                    nativeCanvas.drawRect(pt.x - 7f, pt.y - 7f, pt.x + 7f, pt.y + 7f, pooledHandleEdgePaint)
                }
            }

            // Render Live On-Canvas Shape Widget Handles (Illustrator-style Amber Diamonds)
            val liveWidgets = computeLiveShapeWidgetScreenPoints(
                layer = activeSelectedLayer,
                zoom = currentZoom,
                panX = currentPanX,
                panY = currentPanY
            )
            liveWidgets.forEachIndexed { wIdx, wPt ->
                val isDraggingWidget = dragMode == DragOperation.LIVE_SHAPE_WIDGET_DRAG && activeLiveShapeWidgetIndex == wIdx
                val dRadius = if (isDraggingWidget) 11.5f else 8.5f
                pooledDiamondPath.reset()
                pooledDiamondPath.moveTo(wPt.x, wPt.y - dRadius)
                pooledDiamondPath.lineTo(wPt.x + dRadius, wPt.y)
                pooledDiamondPath.lineTo(wPt.x, wPt.y + dRadius)
                pooledDiamondPath.lineTo(wPt.x - dRadius, wPt.y)
                pooledDiamondPath.close()
                nativeCanvas.drawPath(pooledDiamondPath, pooledLiveShapeDiamondFill)
                nativeCanvas.drawPath(pooledDiamondPath, pooledLiveShapeDiamondStroke)

                // Stage 5: Live numeric radius / geometry callout pill while dragging live widget
                if (isDraggingWidget) {
                    val calloutLabel = when (activeSelectedLayer.type) {
                        LayerType.RECTANGLE -> {
                            val rVal = if (activeSelectedLayer.unlinkCorners) {
                                when (wIdx) {
                                    0 -> "TL ${activeSelectedLayer.cornerRadiusTL.roundToInt()}px"
                                    1 -> "TR ${activeSelectedLayer.cornerRadiusTR.roundToInt()}px"
                                    2 -> "BR ${activeSelectedLayer.cornerRadiusBR.roundToInt()}px"
                                    else -> "BL ${activeSelectedLayer.cornerRadiusBL.roundToInt()}px"
                                }
                            } else {
                                "R ${activeSelectedLayer.cornerRadius.roundToInt()}px"
                            }
                            rVal
                        }
                        LayerType.CIRCLE, LayerType.DONUT -> {
                            if (activeSelectedLayer.type == LayerType.DONUT && wIdx == 1) {
                                "Hole ${(activeSelectedLayer.holeRadiusRatio * 100f).roundToInt()}%"
                            } else {
                                "Arc ${activeSelectedLayer.sweepAngle.roundToInt()}°"
                            }
                        }
                        LayerType.STAR -> {
                            if (wIdx == 0) "Inner ${(activeSelectedLayer.innerRadiusRatio * 100f).roundToInt()}%"
                            else "Round ${(activeSelectedLayer.vertexRounding * 100f).roundToInt()}%"
                        }
                        else -> "Round ${(activeSelectedLayer.vertexRounding * 100f).roundToInt()}%"
                    }
                    val pillW = (pooledWidgetCalloutTextPaint.measureText(calloutLabel) + 28f).coerceAtLeast(88f)
                    val pillH = 38f
                    pooledWidgetCalloutRect.set(
                        wPt.x - pillW * 0.5f,
                        wPt.y - dRadius - pillH - 12f,
                        wPt.x + pillW * 0.5f,
                        wPt.y - dRadius - 12f
                    )
                    nativeCanvas.drawRoundRect(pooledWidgetCalloutRect, 12f, 12f, pooledWidgetCalloutBgPaint)
                    nativeCanvas.drawRoundRect(pooledWidgetCalloutRect, 12f, 12f, pooledWidgetCalloutBorderPaint)
                    nativeCanvas.drawText(calloutLabel, pooledWidgetCalloutRect.centerX(), pooledWidgetCalloutRect.centerY() + 8f, pooledWidgetCalloutTextPaint)
                }
            }
        }

        // 7. Stylus hover reticle & Stage 5 Live Cubic Rubber-Band Preview for Pen tool
        if (hoverActive && currentActiveTool == ToolType.PEN) {
            if (activeSelectedLayer != null &&
                activeSelectedLayer.type == LayerType.PATH &&
                !activeSelectedLayer.pathClosed &&
                activeSelectedLayer.pathNodes.isNotEmpty()
            ) {
                val lastNode = activeSelectedLayer.pathNodes.last()
                val lastAnchorScreen = mapArtboardToScreenRotated(
                    activeSelectedLayer.x + lastNode.x,
                    activeSelectedLayer.y + lastNode.y,
                    activeSelectedLayer,
                    currentZoom,
                    currentPanX,
                    currentPanY
                )
                val lastCp2Screen = mapArtboardToScreenRotated(
                    activeSelectedLayer.x + lastNode.cp2x,
                    activeSelectedLayer.y + lastNode.cp2y,
                    activeSelectedLayer,
                    currentZoom,
                    currentPanX,
                    currentPanY
                )
                pooledPenRubberPath.reset()
                pooledPenRubberPath.moveTo(lastAnchorScreen.x, lastAnchorScreen.y)
                pooledPenRubberPath.cubicTo(
                    lastCp2Screen.x, lastCp2Screen.y,
                    hoverX, hoverY,
                    hoverX, hoverY
                )
                nativeCanvas.drawPath(pooledPenRubberPath, pooledPenRubberPaint)
            }
            nativeCanvas.drawCircle(hoverX, hoverY, 12f, pooledStylusCursorPaint)
            nativeCanvas.drawLine(hoverX - 16f, hoverY, hoverX + 16f, hoverY, pooledStylusCursorPaint)
            nativeCanvas.drawLine(hoverX, hoverY - 16f, hoverX, hoverY + 16f, pooledStylusCursorPaint)
        }

        // 8. Screen-Space Top & Left Pixel Rulers (drag from ruler to spawn guides)
        if (currentShowRulers && size.width > rulerSizePx && size.height > rulerSizePx) {
            val rulerBgPaint = pooledRulerBgPaint
            val rulerBorderPaint = pooledRulerBorderPaint
            val tickPaint = pooledRulerTickPaint
            pooledRulerLabelPaint.textSize = (rulerSizePx * 0.36f).coerceIn(14f, 24f)
            val labelPaint = pooledRulerLabelPaint

            // Ruler strips
            nativeCanvas.drawRect(0f, 0f, size.width, rulerSizePx, rulerBgPaint)
            nativeCanvas.drawRect(0f, 0f, rulerSizePx, size.height, rulerBgPaint)
            nativeCanvas.drawLine(0f, rulerSizePx, size.width, rulerSizePx, rulerBorderPaint)
            nativeCanvas.drawLine(rulerSizePx, 0f, rulerSizePx, size.height, rulerBorderPaint)

            // Pick a clean world-space major tick step based on zoom
            val majorStep = when {
                currentZoom >= 3f -> 20f
                currentZoom >= 1.2f -> 50f
                currentZoom >= 0.5f -> 100f
                currentZoom >= 0.25f -> 200f
                else -> 400f
            }
            val minorStep = majorStep / 5f

            // Horizontal (top) ruler ticks
            val startWorldX = floor((rulerSizePx - currentPanX) / currentZoom / minorStep) * minorStep
            val endWorldX = ceil((size.width - currentPanX) / currentZoom / minorStep) * minorStep
            var wx = startWorldX
            var guard = 0
            while (wx <= endWorldX && guard++ < 600) {
                val sx = wx * currentZoom + currentPanX
                if (sx >= rulerSizePx && sx <= size.width) {
                    val isMajor = abs((wx / majorStep) - (wx / majorStep).roundToInt()) < 0.01f
                    val tickH = if (isMajor) rulerSizePx * 0.45f else rulerSizePx * 0.22f
                    nativeCanvas.drawLine(sx, rulerSizePx - tickH, sx, rulerSizePx, tickPaint)
                    if (isMajor) {
                        nativeCanvas.drawText("${wx.roundToInt()}", sx + 3f, rulerSizePx * 0.48f, labelPaint)
                    }
                }
                wx += minorStep
            }

            // Vertical (left) ruler ticks
            val startWorldY = floor((rulerSizePx - currentPanY) / currentZoom / minorStep) * minorStep
            val endWorldY = ceil((size.height - currentPanY) / currentZoom / minorStep) * minorStep
            var wy = startWorldY
            guard = 0
            while (wy <= endWorldY && guard++ < 600) {
                val sy = wy * currentZoom + currentPanY
                if (sy >= rulerSizePx && sy <= size.height) {
                    val isMajor = abs((wy / majorStep) - (wy / majorStep).roundToInt()) < 0.01f
                    val tickW = if (isMajor) rulerSizePx * 0.45f else rulerSizePx * 0.22f
                    nativeCanvas.drawLine(rulerSizePx - tickW, sy, rulerSizePx, sy, tickPaint)
                    if (isMajor) {
                        nativeCanvas.save()
                        nativeCanvas.rotate(-90f, rulerSizePx * 0.46f, sy - 3f)
                        nativeCanvas.drawText("${wy.roundToInt()}", rulerSizePx * 0.46f, sy - 3f, labelPaint)
                        nativeCanvas.restore()
                    }
                }
                wy += minorStep
            }

            // Corner origin cap
            nativeCanvas.drawRect(0f, 0f, rulerSizePx, rulerSizePx, rulerBgPaint)
            nativeCanvas.drawRect(0f, 0f, rulerSizePx, rulerSizePx, rulerBorderPaint)

            // Floating pixel-coordinate pill while dragging a horizontal or vertical guide
            if (isPointerDown && (dragMode == DragOperation.GUIDE_H_DRAG || dragMode == DragOperation.GUIDE_V_DRAG)) {
                val isHoriz = dragMode == DragOperation.GUIDE_H_DRAG
                val overRulerDelete = if (isHoriz) activeTouchScreenY <= rulerSizePx else activeTouchScreenX <= rulerSizePx
                val coordCanvas = screenToCanvas(activeTouchScreenX, activeTouchScreenY)
                val pillLabel = when {
                    overRulerDelete -> "Release to Delete Guide"
                    isHoriz -> "Y: ${coordCanvas.y.roundToInt()} px"
                    else -> "X: ${coordCanvas.x.roundToInt()} px"
                }
                val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 26f
                    typeface = Typeface.MONOSPACE
                    textAlign = Paint.Align.CENTER
                }
                val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (overRulerDelete) 0xE6D32F2F.toInt() else 0xE61A237E.toInt()
                    style = Paint.Style.FILL
                }
                val pillW = pillTextPaint.measureText(pillLabel) + 32f
                val pillH = 42f
                val pillCx = activeTouchScreenX.coerceIn(rulerSizePx + pillW / 2f + 12f, (size.width - pillW / 2f - 12f).coerceAtLeast(rulerSizePx + pillW / 2f + 12f))
                val pillCy = (activeTouchScreenY - 52f).coerceIn(rulerSizePx + pillH / 2f + 12f, (size.height - pillH / 2f - 12f).coerceAtLeast(rulerSizePx + pillH / 2f + 12f))
                val pillRect = RectF(pillCx - pillW / 2f, pillCy - pillH / 2f, pillCx + pillW / 2f, pillCy + pillH / 2f)
                nativeCanvas.drawRoundRect(pillRect, 20f, 20f, pillBgPaint)
                nativeCanvas.drawText(pillLabel, pillCx, pillCy + 9f, pillTextPaint)
            }
        }

        // 9. 2.5x Precision Touch Magnifier Loupe (Eyedropper, Pen, Scissors, Knife, Bezier Mask, Perspective, Crop, Gradient)
        val shouldShowLoupe = isPointerDown && activeTouchScreenX >= 0f && activeTouchScreenY >= 0f && (
            dragMode == DragOperation.EYEDROPPER_DRAG ||
                dragMode == DragOperation.PATH_NODE_DRAG ||
                dragMode == DragOperation.PATH_CP1_DRAG ||
                dragMode == DragOperation.PATH_CP2_DRAG ||
                dragMode == DragOperation.DRAW ||
                dragMode == DragOperation.KNIFE_SLICE ||
                dragMode == DragOperation.BEZIER_MASK_NODE_DRAG ||
                dragMode == DragOperation.PERSPECTIVE_CORNER_DRAG ||
                dragMode == DragOperation.CROP_HANDLE_DRAG ||
                dragMode == DragOperation.GRADIENT_START_DRAG ||
                dragMode == DragOperation.GRADIENT_END_DRAG ||
                dragMode == DragOperation.PUPPET_PIN_DRAG ||
                dragMode == DragOperation.FREEFORM_PIN_DRAG
            )
        if (shouldShowLoupe) {
            val focusCanvas = screenToCanvas(activeTouchScreenX, activeTouchScreenY)
            val loupeCx = if (activeTouchScreenX < size.width * 0.35f) {
                (activeTouchScreenX + loupeRadiusPx * 1.45f).coerceAtMost(size.width - loupeRadiusPx - 12f)
            } else {
                activeTouchScreenX.coerceIn(loupeRadiusPx + 12f, (size.width - loupeRadiusPx - 12f).coerceAtLeast(loupeRadiusPx + 12f))
            }
            val loupeCy = if (activeTouchScreenY > loupeRadiusPx * 2.4f) {
                activeTouchScreenY - loupeRadiusPx * 1.75f
            } else {
                (activeTouchScreenY + loupeRadiusPx * 1.85f).coerceAtMost(size.height - loupeRadiusPx - 12f)
            }
            val magZoom = (currentZoom * 2.5f).coerceIn(0.4f, 64f)

            // Drop shadow behind loupe
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x55000000
                style = Paint.Style.FILL
            }
            nativeCanvas.drawCircle(loupeCx, loupeCy + 6f, loupeRadiusPx + 4f, shadowPaint)

            // Clipped 2.5x Vector Magnification Rendering
            nativeCanvas.save()
            val clipCircle = Path().apply { addCircle(loupeCx, loupeCy, loupeRadiusPx, Path.Direction.CW) }
            nativeCanvas.clipPath(clipCircle)
            nativeCanvas.drawColor(0xFF14151F.toInt())
            nativeCanvas.translate(loupeCx - focusCanvas.x * magZoom, loupeCy - focusCanvas.y * magZoom)
            nativeCanvas.scale(magZoom, magZoom)
            drawingEngine.drawArtboardBackground(
                canvas = nativeCanvas,
                width = currentArtboardWidth,
                height = currentArtboardHeight,
                bgType = currentArtboardBgType,
                color = artboardColor,
                colorEnd = currentArtboardColorEnd,
                gradientAngle = currentArtboardGradientAngle,
                imageUri = currentArtboardImageUri,
                drawCheckerboard = true
            )
            drawingEngine.render(
                canvas = nativeCanvas,
                layers = currentLayers,
                selectedIds = emptySet(),
                canvasZoom = magZoom,
                activeToolType = ToolType.SELECT,
                gpuShadersEnabled = false,
                contrastLevel = currentContrastLevel,
                maximizeTextContrast = currentMaximizeTextContrast,
                wireframeMode = currentWireframeMode
            )
            nativeCanvas.restore()

            // Center precision crosshair
            val crossOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 3f }
            val crossInner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.5f }
            nativeCanvas.drawLine(loupeCx - 12f, loupeCy, loupeCx + 12f, loupeCy, crossOuter)
            nativeCanvas.drawLine(loupeCx, loupeCy - 12f, loupeCx, loupeCy + 12f, crossOuter)
            nativeCanvas.drawLine(loupeCx - 12f, loupeCy, loupeCx + 12f, loupeCy, crossInner)
            nativeCanvas.drawLine(loupeCx, loupeCy - 12f, loupeCx, loupeCy + 12f, crossInner)

            // Outer ring (shows live sampled color when Eyedropper is active)
            val ringColor = if (dragMode == DragOperation.EYEDROPPER_DRAG) loupeSampledColor else 0xFF263CD9.toInt()
            nativeCanvas.drawCircle(loupeCx, loupeCy, loupeRadiusPx, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ringColor; style = Paint.Style.STROKE; strokeWidth = 8f
            })
            nativeCanvas.drawCircle(loupeCx, loupeCy, loupeRadiusPx + 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f
            })

            // Live readout badge (#HEX or X,Y)
            val badgeText = if (dragMode == DragOperation.EYEDROPPER_DRAG) {
                "#${String.format("%06X", 0xFFFFFF and loupeSampledColor)}"
            } else {
                "${focusCanvas.x.roundToInt()}, ${focusCanvas.y.roundToInt()}"
            }
            val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 24f
                typeface = Typeface.MONOSPACE
                textAlign = Paint.Align.CENTER
            }
            val badgeW = badgeTextPaint.measureText(badgeText) + 22f
            val badgeTop = loupeCy + loupeRadiusPx - 26f
            val badgeRect = RectF(loupeCx - badgeW / 2f, badgeTop, loupeCx + badgeW / 2f, badgeTop + 30f)
            nativeCanvas.drawRoundRect(badgeRect, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xDD11131D.toInt() })
            nativeCanvas.drawText(badgeText, loupeCx, badgeTop + 22f, badgeTextPaint)
        }
    }

    // Floating Pen Node Action Pill (Smooth/Corner, +Node, Delete, Close/Open)
    val selectedPathLayer = layers.firstOrNull { it.id in selectedIds && it.type == LayerType.PATH && !it.locked }
    if (selectedPathLayer != null && selectedPathNodeIndex != null && selectedPathNodeIndex in selectedPathLayer.pathNodes.indices &&
        (activeTool == ToolType.PEN || activeTool == ToolType.SELECT)
    ) {
        val activeNode = selectedPathLayer.pathNodes[selectedPathNodeIndex]
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (showRulers) 34.dp else 10.dp)
                .testTag("pen_node_action_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "Node ${selectedPathNodeIndex + 1}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                TextButton(
                    onClick = { onIntent(EditorIntent.ToggleSelectedPathNodeSmooth) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("node_toggle_smooth_btn")
                ) {
                    Text(if (activeNode.isSmooth) "Corner" else "Smooth", fontSize = 11.sp)
                }
                TextButton(
                    onClick = { onIntent(EditorIntent.InsertPathNodeAfterSelected) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("node_insert_btn")
                ) {
                    Text("+Node", fontSize = 11.sp)
                }
                if (selectedPathLayer.pathNodes.size > 2) {
                    TextButton(
                        onClick = { onIntent(EditorIntent.DeleteSelectedPathNode) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("node_delete_btn")
                    ) {
                        Text("Del", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(
                    onClick = { onIntent(EditorIntent.TogglePathClosed) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(if (selectedPathLayer.pathClosed) "Open" else "Close", fontSize = 11.sp)
                }
            }
        }
    }

    if (showGpuPerformanceHud) {
        Surface(
            color = ComposeColor(0xCC11131D),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = if (showRulers) 34.dp else 10.dp, top = if (showRulers) 34.dp else 10.dp)
                .testTag("gpu_performance_hud")
        ) {
            Text(
                text = hudStatsText,
                color = ComposeColor(0xFF00E676),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }

    // Floating On-Canvas Selection Quick Action Bar
    val selectedTopLayers = remember(layers, selectedIds) {
        layers.filter { it.id in selectedIds && it.groupId == null }
    }
    val showFloatingActionBar = !hideFloatingOverlays &&
        activeTool == ToolType.SELECT &&
        !isPointerDown &&
        !multiArtboardOverviewMode &&
        !perspectiveEditMode &&
        !puppetWarpEditMode &&
        !freeformGradientEditMode &&
        !bezierMaskEditMode &&
        !gradientHandleEditMode &&
        !cropEditMode &&
        !marqueeSelectMode &&
        selectedTopLayers.isNotEmpty() &&
        viewportSize.width > 0 && viewportSize.height > 0

    if (showFloatingActionBar) {
        val minX = selectedTopLayers.minOf { it.x }
        val minY = selectedTopLayers.minOf { it.y }
        val maxX = selectedTopLayers.maxOf { it.x + it.width }
        val maxY = selectedTopLayers.maxOf { it.y + it.height }
        val centerScreenX = ((minX + maxX) * 0.5f) * liveZoom + livePanX
        val topScreenY = minY * liveZoom + livePanY
        val bottomScreenY = maxY * liveZoom + livePanY

        val marginPx = with(density) { 12.dp.toPx() }
        val maxBarWPx = (viewportSize.width - marginPx * 2f).coerceAtLeast(with(density) { 160.dp.toPx() })
        val barEstW = with(density) { 340.dp.toPx() }.coerceAtMost(maxBarWPx)
        val maxBarWDp = with(density) { maxBarWPx.toDp() }
        val barH = with(density) { 52.dp.toPx() }
        val topClearance = with(density) { (if (showRulers) 44.dp else 18.dp).toPx() }

        val targetY = if (topScreenY - barH - marginPx > topClearance) {
            topScreenY - barH - marginPx
        } else {
            (bottomScreenY + marginPx).coerceAtMost((viewportSize.height - barH - marginPx).coerceAtLeast(topClearance))
        }
        val targetX = (centerScreenX - barEstW * 0.5f)
            .coerceIn(marginPx, (viewportSize.width - barEstW - marginPx).coerceAtLeast(marginPx))

        FloatingSelectionActionBar(
            selectedLayers = selectedTopLayers,
            onEditText = onDoubleTapText,
            onDuplicate = { onIntent(EditorIntent.DuplicateSelected) },
            onOpacityChange = { newAlpha ->
                selectedTopLayers.forEach { layer ->
                    onIntent(EditorIntent.UpdateLayer(layer.copy(opacity = newAlpha), saveUndo = false))
                }
            },
            onMoveForward = { id -> onIntent(EditorIntent.MoveLayerStep(id, moveUp = true)) },
            onMoveBackward = { id -> onIntent(EditorIntent.MoveLayerStep(id, moveUp = false)) },
            onToggleLock = { layer -> onIntent(EditorIntent.UpdateLayer(layer.copy(locked = !layer.locked), saveUndo = true)) },
            onGroup = { onIntent(EditorIntent.GroupSelected) },
            onUngroup = { onIntent(EditorIntent.UngroupSelected) },
            onDelete = { onIntent(EditorIntent.DeleteSelected) },
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
                .widthIn(max = maxBarWDp)
        )
    }

    if (multiArtboardOverviewMode && artboards.size > 1) {
        MultiArtboardOverviewOverlay(
            artboards = artboards,
            activeIndex = activeArtboardIndex,
            drawingEngine = drawingEngine,
            onSelectArtboard = { idx -> onIntent(EditorIntent.SwitchArtboard(idx)) },
            onDuplicateArtboard = { idx -> onIntent(EditorIntent.DuplicateArtboard(idx)) },
            onAddArtboard = { onIntent(EditorIntent.AddArtboard) },
            onExitOverview = { onIntent(EditorIntent.ToggleMultiArtboardOverview) },
            modifier = Modifier.matchParentSize()
        )
    }
    }
}

private fun mapArtboardToScreenRotated(
    lx: Float,
    ly: Float,
    layer: DesignLayer,
    zoom: Float,
    panX: Float,
    panY: Float
): PointF {
    val cx = layer.x + layer.width / 2f
    val cy = layer.y + layer.height / 2f
    val dx = lx - cx
    val dy = ly - cy
    val rad = Math.toRadians(layer.rotation.toDouble())
    val rx = cx + dx * cos(rad) - dy * sin(rad)
    val ry = cy + dx * sin(rad) + dy * cos(rad)
    return PointF(rx.toFloat() * zoom + panX, ry.toFloat() * zoom + panY)
}

private fun mapLayerLocalToScreen(
    localX: Float,
    localY: Float,
    layer: DesignLayer,
    zoom: Float,
    panX: Float,
    panY: Float
): PointF {
    return mapArtboardToScreenRotated(layer.x + localX, layer.y + localY, layer, zoom, panX, panY)
}

private fun mapScreenToLayerLocal(
    tx: Float,
    ty: Float,
    layer: DesignLayer,
    zoom: Float,
    panX: Float,
    panY: Float
): Pair<Float, Float> {
    val ax = (tx - panX) / zoom
    val ay = (ty - panY) / zoom
    val cx = layer.x + layer.width / 2f
    val cy = layer.y + layer.height / 2f
    val rad = Math.toRadians(-layer.rotation.toDouble())
    val dx = ax - cx
    val dy = ay - cy
    val ux = cx + dx * cos(rad) - dy * sin(rad)
    val uy = cy + dx * sin(rad) + dy * cos(rad)
    return Pair(ux.toFloat() - layer.x, uy.toFloat() - layer.y)
}

/**
 * Normalizes a PATH layer's bounding box tightly around its anchor/control nodes so
 * path layers never span the entire artboard and block taps on layers beneath them.
 */
internal fun normalizePathLayer(layer: DesignLayer): DesignLayer {
    if (layer.type != LayerType.PATH || layer.pathNodes.isEmpty()) return layer
    val pad = (layer.strokeWidth * 0.75f).coerceAtLeast(12f)
    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE

    for (n in layer.pathNodes) {
        minX = minOf(minX, n.x, n.cp1x, n.cp2x)
        minY = minOf(minY, n.y, n.cp1y, n.cp2y)
        maxX = maxOf(maxX, n.x, n.cp1x, n.cp2x)
        maxY = maxOf(maxY, n.y, n.cp1y, n.cp2y)
    }

    val shiftX = minX - pad
    val shiftY = minY - pad
    val tightW = ((maxX - minX) + pad * 2f).coerceAtLeast(32f)
    val tightH = ((maxY - minY) + pad * 2f).coerceAtLeast(32f)

    val shiftedNodes = layer.pathNodes.map { n ->
        n.copy(
            x = n.x - shiftX,
            y = n.y - shiftY,
            cp1x = n.cp1x - shiftX,
            cp1y = n.cp1y - shiftY,
            cp2x = n.cp2x - shiftX,
            cp2y = n.cp2y - shiftY
        )
    }

    return layer.copy(
        x = layer.x + shiftX,
        y = layer.y + shiftY,
        width = tightW,
        height = tightH,
        pathNodes = shiftedNodes
    )
}

private fun computeGradientHandleLocalPoints(layer: DesignLayer): Pair<PointF, PointF> {
    val w = layer.width.coerceAtLeast(1f)
    val h = layer.height.coerceAtLeast(1f)
    val cx = w * layer.gradientCenterX
    val cy = h * layer.gradientCenterY
    val rad = Math.toRadians(layer.fillGradientAngle.toDouble())
    return if (layer.fillType == FillType.LINEAR_GRADIENT) {
        val halfSpan = maxOf(w, h) * 0.42f * layer.gradientRadiusScale.coerceIn(0.2f, 2.5f)
        val dx = (cos(rad) * halfSpan).toFloat()
        val dy = (sin(rad) * halfSpan).toFloat()
        PointF(cx - dx, cy - dy) to PointF(cx + dx, cy + dy)
    } else {
        val radius = maxOf(w, h) * 0.5f * layer.gradientRadiusScale.coerceIn(0.15f, 2.5f)
        val dx = (cos(rad) * radius).toFloat()
        val dy = (sin(rad) * radius).toFloat()
        PointF(cx, cy) to PointF(cx + dx, cy + dy)
    }
}

private fun computeCropHandleScreenPoints(
    layer: DesignLayer,
    zoom: Float,
    panX: Float,
    panY: Float
): List<PointF> {
    val w = layer.width
    val h = layer.height
    val cl = w * layer.cropLeft
    val ct = h * layer.cropTop
    val cr = w * layer.cropRight
    val cb = h * layer.cropBottom
    val cmx = (cl + cr) / 2f
    val cmy = (ct + cb) / 2f
    return listOf(
        mapLayerLocalToScreen(cl, ct, layer, zoom, panX, panY),
        mapLayerLocalToScreen(cmx, ct, layer, zoom, panX, panY),
        mapLayerLocalToScreen(cr, ct, layer, zoom, panX, panY),
        mapLayerLocalToScreen(cr, cmy, layer, zoom, panX, panY),
        mapLayerLocalToScreen(cr, cb, layer, zoom, panX, panY),
        mapLayerLocalToScreen(cmx, cb, layer, zoom, panX, panY),
        mapLayerLocalToScreen(cl, cb, layer, zoom, panX, panY),
        mapLayerLocalToScreen(cl, cmy, layer, zoom, panX, panY)
    )
}

private fun computeLiveShapeWidgetScreenPoints(
    layer: DesignLayer,
    zoom: Float,
    panX: Float,
    panY: Float
): List<PointF> {
    val w = layer.width.coerceAtLeast(1f)
    val h = layer.height.coerceAtLeast(1f)
    if (w * zoom < 44f || h * zoom < 44f) return emptyList()
    val maxCorner = (minOf(w, h) * 0.5f).coerceAtLeast(1f)
    val minInset = (14f / zoom.coerceAtLeast(0.25f)).coerceAtMost(maxCorner * 0.65f)
    return when (layer.type) {
        LayerType.RECTANGLE -> {
            val (tl, tr, br, bl) = layer.effectiveCornerRadii()
            val dTL = tl.coerceIn(minInset, maxCorner)
            val dTR = tr.coerceIn(minInset, maxCorner)
            val dBR = br.coerceIn(minInset, maxCorner)
            val dBL = bl.coerceIn(minInset, maxCorner)
            listOf(
                mapLayerLocalToScreen(dTL, dTL, layer, zoom, panX, panY),
                mapLayerLocalToScreen(w - dTR, dTR, layer, zoom, panX, panY),
                mapLayerLocalToScreen(w - dBR, h - dBR, layer, zoom, panX, panY),
                mapLayerLocalToScreen(dBL, h - dBL, layer, zoom, panX, panY)
            )
        }
        LayerType.CIRCLE, LayerType.DONUT -> {
            val cx = w * 0.5f
            val cy = h * 0.5f
            val rx = cx * 0.82f
            val ry = cy * 0.82f
            val endRad = Math.toRadians((layer.startAngle + layer.sweepAngle).toDouble())
            val piePt = mapLayerLocalToScreen(
                cx + (cos(endRad) * rx).toFloat(),
                cy + (sin(endRad) * ry).toFloat(),
                layer,
                zoom,
                panX,
                panY
            )
            if (layer.type == LayerType.DONUT) {
                val holeR = layer.holeRadiusRatio.coerceIn(0.1f, 0.9f)
                val innerPt = mapLayerLocalToScreen(cx + cx * holeR, cy, layer, zoom, panX, panY)
                listOf(piePt, innerPt)
            } else {
                listOf(piePt)
            }
        }
        LayerType.STAR -> {
            val cx = w * 0.5f
            val cy = h * 0.5f
            val innerRatio = layer.innerRadiusRatio.coerceIn(0.12f, 0.88f)
            val innerPt = mapLayerLocalToScreen(cx, cy - cy * innerRatio, layer, zoom, panX, panY)
            val roundR = (1f - layer.vertexRounding.coerceIn(0f, 1f) * 0.65f)
            val roundPt = mapLayerLocalToScreen(cx + cx * roundR * 0.7f, cy, layer, zoom, panX, panY)
            listOf(innerPt, roundPt)
        }
        LayerType.POLYGON, LayerType.TRIANGLE -> {
            val cx = w * 0.5f
            val cy = h * 0.5f
            val roundR = (1f - layer.vertexRounding.coerceIn(0f, 1f) * 0.65f)
            listOf(mapLayerLocalToScreen(cx, cy - cy * roundR * 0.78f, layer, zoom, panX, panY))
        }
        LayerType.COG -> {
            val cx = w * 0.5f
            val cy = h * 0.5f
            val depthR = (1f - layer.toothDepthRatio.coerceIn(0.1f, 0.7f))
            listOf(mapLayerLocalToScreen(cx + cx * depthR, cy, layer, zoom, panX, panY))
        }
        LayerType.CLOUD -> {
            val cx = w * 0.5f
            val puffY = (1f - layer.puffiness.coerceIn(0.2f, 1.2f) * 0.65f) * h
            listOf(mapLayerLocalToScreen(cx, puffY.coerceIn(h * 0.12f, h * 0.88f), layer, zoom, panX, panY))
        }
        else -> emptyList()
    }
}

enum class DragOperation {
    NONE, PAN, PINCH_PAN, MOVE, SCALE, ROTATE, ERASE, DRAW, PENCIL_DRAW, SHAPE_DRAW,
    PATH_NODE_DRAG, PATH_CP1_DRAG, PATH_CP2_DRAG, GUIDE_H_DRAG, GUIDE_V_DRAG,
    PERSPECTIVE_CORNER_DRAG, KNIFE_SLICE, BEZIER_MASK_NODE_DRAG,
    GRADIENT_START_DRAG, GRADIENT_END_DRAG, CROP_HANDLE_DRAG,
    MARQUEE_SELECT, SHAPE_BUILDER_DRAG, EYEDROPPER_DRAG,
    MESH_NODE_DRAG, WIDTH_STOP_DRAG, CLONE_STAMP_DRAG, LIQUIFY_DRAG,
    DODGE_DRAG, BURN_DRAG, SMUDGE_DRAG, LASSO_DRAG, SPLIT_WIPE_DRAG,
    LIVE_SHAPE_WIDGET_DRAG, BG_CUTOUT_BRUSH_DRAG, INTERTWINE_LASSO_DRAG,
    PUPPET_PIN_DRAG, FREEFORM_PIN_DRAG,
    TRACKBALL_3D_ORBIT, TRACKBALL_3D_AXIS_Z
}

private fun drawOnCanvas3DTrackballGizmo(
    canvas: android.graphics.Canvas,
    layer: DesignLayer,
    zoom: Float,
    panX: Float,
    panY: Float,
    density: Float,
    activeDragMode: DragOperation
) {
    val center = mapLayerLocalToScreen(
        layer.width * 0.5f,
        layer.height * 0.5f,
        layer,
        zoom,
        panX,
        panY
    )
    val gizmoR = (minOf(layer.width, layer.height) * zoom * 0.52f)
        .coerceIn(58f * density, 124f * density)
    val zRingR = gizmoR + 18f * density

    // 1. Translucent Trackball Sphere Dome
    val sphereFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = if (activeDragMode == DragOperation.TRACKBALL_3D_ORBIT) 0x26263CD9 else 0x161E2438
    }
    canvas.drawCircle(center.x, center.y, gizmoR, sphereFill)

    // 2. Outer Z-Roll Ring (Blue)
    val zRingActive = activeDragMode == DragOperation.TRACKBALL_3D_AXIS_Z
    val zRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (if (zRingActive) 4.2f else 2.6f) * density
        color = if (zRingActive) 0xFF40C4FF.toInt() else 0xCC448AFF.toInt()
    }
    canvas.drawCircle(center.x, center.y, zRingR, zRingPaint)

    // Z-Roll indicator knob positioned at rotation3dZ
    val zRad = Math.toRadians((layer.rotation3dZ - 90f).toDouble())
    val zKnobX = center.x + cos(zRad).toFloat() * zRingR
    val zKnobY = center.y + sin(zRad).toFloat() * zRingR
    val knobFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFF448AFF.toInt() }
    val knobStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * density; color = Color.WHITE }
    canvas.drawCircle(zKnobX, zKnobY, 6.5f * density, knobFill)
    canvas.drawCircle(zKnobX, zKnobY, 6.5f * density, knobStroke)

    // 3. True 3D Projected X-Pitch (Red) & Y-Yaw (Green) Gimbal Rings
    val rotMat = True3DStudioEngine.Mat3.fromEulerXYZ(layer.rotation3dX, layer.rotation3dY, layer.rotation3dZ)
    val segments = 48

    fun drawProjectedRing(colorArgb: Int, pointAt: (Float) -> True3DStudioEngine.Vec3) {
        val frontPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f * density
            color = colorArgb
            strokeCap = Paint.Cap.ROUND
        }
        val backPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f * density
            color = (colorArgb and 0x00FFFFFF) or 0x55000000
            pathEffect = DashPathEffect(floatArrayOf(5f * density, 5f * density), 0f)
        }
        var prev = rotMat.transform(pointAt(0f))
        for (i in 1..segments) {
            val theta = (i.toFloat() / segments.toFloat()) * (2.0 * PI).toFloat()
            val cur = rotMat.transform(pointAt(theta))
            val avgZ = (prev.z + cur.z) * 0.5f
            canvas.drawLine(
                center.x + prev.x * gizmoR,
                center.y + prev.y * gizmoR,
                center.x + cur.x * gizmoR,
                center.y + cur.y * gizmoR,
                if (avgZ >= 0f) frontPaint else backPaint
            )
            prev = cur
        }
    }

    // X-Pitch ring (YZ plane, Red)
    drawProjectedRing(0xEEFF5252.toInt()) { t -> True3DStudioEngine.Vec3(0f, cos(t), sin(t)) }
    // Y-Yaw ring (XZ plane, Green)
    drawProjectedRing(0xEE00E676.toInt()) { t -> True3DStudioEngine.Vec3(cos(t), 0f, sin(t)) }

    // 4. Center 3D Axis Tripod (Red X, Green Y, Blue Z)
    val axisLen = gizmoR * 0.52f
    val axes = listOf(
        Triple(rotMat.transform(True3DStudioEngine.Vec3(1f, 0f, 0f)), 0xFFFF5252.toInt(), "X"),
        Triple(rotMat.transform(True3DStudioEngine.Vec3(0f, 1f, 0f)), 0xFF00E676.toInt(), "Y"),
        Triple(rotMat.transform(True3DStudioEngine.Vec3(0f, 0f, 1f)), 0xFF448AFF.toInt(), "Z")
    ).sortedBy { it.first.z }

    val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeCap = Paint.Cap.ROUND
    }
    val axisLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * density
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    for ((vec, col, lbl) in axes) {
        val ex = center.x + vec.x * axisLen
        val ey = center.y + vec.y * axisLen
        axisPaint.color = col
        canvas.drawLine(center.x, center.y, ex, ey, axisPaint)
        axisLabelPaint.color = col
        canvas.drawCircle(ex, ey, 3.8f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
        canvas.drawText(lbl, ex + vec.x * 11f * density, ey + vec.y * 11f * density + 3.5f * density, axisLabelPaint)
    }

    // Center pivot dot
    canvas.drawCircle(center.x, center.y, 4.5f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    canvas.drawCircle(center.x, center.y, 4.5f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * density; color = 0xFF141624.toInt() })

    // 5. Monospace Live XYZ Degree Readout Badge below Trackball
    val badgeText = "X:${layer.rotation3dX.roundToInt()}° · Y:${layer.rotation3dY.roundToInt()}° · Z:${layer.rotation3dZ.roundToInt()}°"
    val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11f * density
        typeface = android.graphics.Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }
    val tw = txtPaint.measureText(badgeText)
    val badgeW = tw + 18f * density
    val badgeH = 22f * density
    val badgeTop = center.y + zRingR + 10f * density
    val badgeRect = RectF(center.x - badgeW * 0.5f, badgeTop, center.x + badgeW * 0.5f, badgeTop + badgeH)
    canvas.drawRoundRect(
        badgeRect,
        11f * density,
        11f * density,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD9121420.toInt() }
    )
    canvas.drawRoundRect(
        badgeRect,
        11f * density,
        11f * density,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * density; color = 0x66FFFFFF }
    )
    canvas.drawText(badgeText, center.x, badgeRect.centerY() + 4f * density, txtPaint)
}


