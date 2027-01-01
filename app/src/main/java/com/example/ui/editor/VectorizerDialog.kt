package com.example.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DesignLayer
import com.example.ui.canvas.VectorDrawingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.math.roundToInt

@Composable
fun VectorizerDialog(
    onCreateProjectWithLayers: (String, Float, Float, List<DesignLayer>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedPresetIndex by remember { mutableStateOf(0) }
    var tracingMode by remember { mutableStateOf(VectorizerEngine.MODE_COLOR_CONTOURS) }
    var detailDensity by remember { mutableStateOf(28f) }
    var colorBuckets by remember { mutableStateOf(10f) }
    var cornerSmoothness by remember { mutableStateOf(0.55f) }
    var speckleFilter by remember { mutableStateOf(4f) }
    var ignoreWhite by remember { mutableStateOf(false) }
    var qualityTier by remember { mutableStateOf(VectorizerEngine.QualityTier.BALANCED) }
    var antiAliasCleanup by remember { mutableStateOf(true) }
    var gapFreeOverlap by remember { mutableStateOf(true) }
    var previewWireframe by remember { mutableStateOf(false) }

    var isProcessing by remember { mutableStateOf(false) }
    var progressVal by remember { mutableStateOf(0f) }
    var stepText by remember { mutableStateOf("") }
    var showResults by remember { mutableStateOf(false) }
    var splitSliderPos by remember { mutableStateOf(0.5f) }

    var traceResult by remember { mutableStateOf<VectorizerEngine.TraceResult?>(null) }
    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val tracingModes = VectorizerEngine.ALL_MODES

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedUri = uri
            selectedPresetIndex = -1
            showResults = false
            traceResult = null
            sourceBitmap = null
        }
    }

    LaunchedEffect(selectedPresetIndex, selectedUri) {
        val bmp = withContext(Dispatchers.IO) {
            if (selectedPresetIndex >= 0) {
                generatePresetBitmap(selectedPresetIndex)
            } else if (selectedUri != null) {
                loadBitmapFromUri(context, selectedUri!!)
            } else {
                null
            }
        }
        sourceBitmap = bmp
    }

    val runTraceAction = {
        val bmp = sourceBitmap
        if (bmp != null && !isProcessing) {
            scope.launch {
                isProcessing = true
                showResults = false
                progressVal = 0.05f
                stepText = "Analyzing pixels..."
                val result = withContext(Dispatchers.Default) {
                    VectorizerEngine.traceBitmap(
                        source = bmp,
                        config = VectorizerEngine.TraceConfig(
                            mode = tracingMode,
                            detailDensity = detailDensity.roundToInt(),
                            colorCount = colorBuckets.roundToInt(),
                            cornerSmoothness = cornerSmoothness,
                            speckleFilter = speckleFilter.roundToInt(),
                            ignoreWhite = ignoreWhite,
                            targetCanvasSize = 512f,
                            groupResult = true,
                            qualityTier = qualityTier,
                            antiAliasCleanup = antiAliasCleanup,
                            gapFreeOverlap = gapFreeOverlap
                        ),
                        onProgress = { p, label ->
                            progressVal = p
                            stepText = label
                        }
                    )
                }
                traceResult = result
                progressVal = 1.0f
                stepText = "Trace complete!"
                isProcessing = false
                showResults = true
            }
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val textPrimary = colorScheme.onSurface
    val textSecondary = colorScheme.onSurfaceVariant
    val greyBorder = colorScheme.outlineVariant

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f)
                .border(1.dp, greyBorder, RoundedCornerShape(24.dp))
                .testTag("vectorizer_dialog"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainerHigh)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isPortrait = maxHeight > maxWidth
                val useVerticalLayout = isPortrait || maxWidth < 720.dp

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.secondary
                                            )
                                        ),
                                        CircleShape
                                    )
                                    .padding(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Pro Vectorizer",
                                    color = textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "Oklab sub-pixel splines, B&W silhouettes, and low-poly",
                                    color = textSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("vectorizer_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close vectorizer dialog", tint = textSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    if (useVerticalLayout) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(290.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(colorScheme.surfaceContainerLowest)
                                    .border(1.dp, greyBorder, RoundedCornerShape(20.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                PreviewPanelContent(
                                    isProcessing = isProcessing,
                                    showResults = showResults,
                                    sourceBitmap = sourceBitmap,
                                    traceResult = traceResult,
                                    previewWireframe = previewWireframe,
                                    onToggleWireframe = { previewWireframe = !previewWireframe },
                                    splitSliderPos = splitSliderPos,
                                    onSplitSliderChange = { splitSliderPos = it },
                                    stepText = stepText,
                                    progressVal = progressVal,
                                    selectedPresetIndex = selectedPresetIndex,
                                    onCreateProjectWithLayers = onCreateProjectWithLayers,
                                    onReset = {
                                        showResults = false
                                        traceResult = null
                                    }
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SettingsPanelContent(
                                    selectedPresetIndex = selectedPresetIndex,
                                    selectedUri = selectedUri,
                                    tracingMode = tracingMode,
                                    detailDensity = detailDensity,
                                    colorBuckets = colorBuckets,
                                    cornerSmoothness = cornerSmoothness,
                                    speckleFilter = speckleFilter,
                                    ignoreWhite = ignoreWhite,
                                    qualityTier = qualityTier,
                                    antiAliasCleanup = antiAliasCleanup,
                                    gapFreeOverlap = gapFreeOverlap,
                                    tracingModes = tracingModes,
                                    isProcessing = isProcessing,
                                    sourceBitmap = sourceBitmap,
                                    onPresetSelected = { idx ->
                                        selectedPresetIndex = idx
                                        selectedUri = null
                                        showResults = false
                                        traceResult = null
                                    },
                                    onFilePick = {
                                        pickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onModeSelected = { tracingMode = it },
                                    onDensityChanged = { detailDensity = it },
                                    onColorBucketsChanged = { colorBuckets = it },
                                    onSmoothnessChanged = { cornerSmoothness = it },
                                    onSpeckleChanged = { speckleFilter = it },
                                    onIgnoreWhiteChanged = { ignoreWhite = it },
                                    onQualityTierSelected = { qualityTier = it },
                                    onAntiAliasCleanupChanged = { antiAliasCleanup = it },
                                    onGapFreeOverlapChanged = { gapFreeOverlap = it },
                                    onGenerateTrace = runTraceAction
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SettingsPanelContent(
                                    selectedPresetIndex = selectedPresetIndex,
                                    selectedUri = selectedUri,
                                    tracingMode = tracingMode,
                                    detailDensity = detailDensity,
                                    colorBuckets = colorBuckets,
                                    cornerSmoothness = cornerSmoothness,
                                    speckleFilter = speckleFilter,
                                    ignoreWhite = ignoreWhite,
                                    qualityTier = qualityTier,
                                    antiAliasCleanup = antiAliasCleanup,
                                    gapFreeOverlap = gapFreeOverlap,
                                    tracingModes = tracingModes,
                                    isProcessing = isProcessing,
                                    sourceBitmap = sourceBitmap,
                                    onPresetSelected = { idx ->
                                        selectedPresetIndex = idx
                                        selectedUri = null
                                        showResults = false
                                        traceResult = null
                                    },
                                    onFilePick = {
                                        pickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onModeSelected = { tracingMode = it },
                                    onDensityChanged = { detailDensity = it },
                                    onColorBucketsChanged = { colorBuckets = it },
                                    onSmoothnessChanged = { cornerSmoothness = it },
                                    onSpeckleChanged = { speckleFilter = it },
                                    onIgnoreWhiteChanged = { ignoreWhite = it },
                                    onQualityTierSelected = { qualityTier = it },
                                    onAntiAliasCleanupChanged = { antiAliasCleanup = it },
                                    onGapFreeOverlapChanged = { gapFreeOverlap = it },
                                    onGenerateTrace = runTraceAction
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1.3f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(colorScheme.surfaceContainerLowest)
                                    .border(1.dp, greyBorder, RoundedCornerShape(20.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                PreviewPanelContent(
                                    isProcessing = isProcessing,
                                    showResults = showResults,
                                    sourceBitmap = sourceBitmap,
                                    traceResult = traceResult,
                                    previewWireframe = previewWireframe,
                                    onToggleWireframe = { previewWireframe = !previewWireframe },
                                    splitSliderPos = splitSliderPos,
                                    onSplitSliderChange = { splitSliderPos = it },
                                    stepText = stepText,
                                    progressVal = progressVal,
                                    selectedPresetIndex = selectedPresetIndex,
                                    onCreateProjectWithLayers = onCreateProjectWithLayers,
                                    onReset = {
                                        showResults = false
                                        traceResult = null
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PreviewPanelContent(
    isProcessing: Boolean,
    showResults: Boolean,
    sourceBitmap: Bitmap?,
    traceResult: VectorizerEngine.TraceResult?,
    previewWireframe: Boolean,
    onToggleWireframe: () -> Unit,
    splitSliderPos: Float,
    onSplitSliderChange: (Float) -> Unit,
    stepText: String,
    progressVal: Float,
    selectedPresetIndex: Int,
    onCreateProjectWithLayers: (String, Float, Float, List<DesignLayer>) -> Unit,
    onReset: () -> Unit
) {
    val context = LocalContext.current
    val previewEngine = remember { VectorDrawingEngine(context) }
    val colorScheme = MaterialTheme.colorScheme
    val textPrimary = colorScheme.onSurface
    val textSecondary = colorScheme.onSurfaceVariant
    val greyBg = colorScheme.surfaceVariant
    val greyBorder = colorScheme.outlineVariant
    val vectorPreviewBgInt = colorScheme.surfaceContainerLow.toArgb()
    val dividerColorInt = colorScheme.primary.toArgb()

    val animatedProgress by animateFloatAsState(
        targetValue = progressVal,
        animationSpec = WavyProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "VectorizerWavyProgress"
    )

    if (isProcessing) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .wrapContentSize(Alignment.Center)
                .padding(horizontal = 24.dp)
        ) {
            LoadingIndicator(
                color = colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Text(stepText, color = colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            LinearWavyProgressIndicator(
                progress = { animatedProgress },
                color = colorScheme.primary,
                trackColor = greyBg,
                modifier = Modifier.width(220.dp)
            )
        }
    } else if (showResults && sourceBitmap != null && traceResult != null) {
        val tracedLayers = traceResult.layers
        Box(modifier = Modifier.fillMaxSize()) {
            TransparentGridPatternBackdrop()

            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val bmp = sourceBitmap
                val aspect = bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat()
                val parentAspect = maxHeight.value / maxWidth.value.coerceAtLeast(1f)
                val previewW: androidx.compose.ui.unit.Dp
                val previewH: androidx.compose.ui.unit.Dp
                if (aspect >= parentAspect) {
                    previewH = maxHeight
                    previewW = maxHeight / aspect
                } else {
                    previewW = maxWidth
                    previewH = maxWidth * aspect
                }

                Box(
                    modifier = Modifier.size(previewW, previewH),
                    contentAlignment = Alignment.Center
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val canvasW = maxWidth
                        val canvasH = maxHeight
                        val divPx = constraints.maxWidth * splitSliderPos

                        ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height

                            drawIntoCanvas { canvas ->
                                val nativeCanvas = canvas.nativeCanvas
                                // 1. Original raster clipped to left
                                nativeCanvas.save()
                                nativeCanvas.clipRect(0f, 0f, divPx, h)
                                val srcRect = Rect(0, 0, bmp.width, bmp.height)
                                val destRect = android.graphics.RectF(0f, 0f, w, h)
                                val paint = Paint().apply { isFilterBitmap = false }
                                nativeCanvas.drawBitmap(bmp, srcRect, destRect, paint)
                                nativeCanvas.restore()

                                // 2. Vectorized layers clipped to right using VectorDrawingEngine (supports EVEN_ODD holes & groups 1:1!)
                                nativeCanvas.save()
                                nativeCanvas.clipRect(divPx, 0f, w, h)
                                nativeCanvas.drawColor(vectorPreviewBgInt)
                                val scaleX = w / traceResult.targetWidth.coerceAtLeast(1f)
                                val scaleY = h / traceResult.targetHeight.coerceAtLeast(1f)
                                nativeCanvas.scale(scaleX, scaleY)
                                previewEngine.render(
                                    canvas = nativeCanvas,
                                    layers = tracedLayers,
                                    selectedIds = emptySet(),
                                    canvasZoom = scaleX,
                                    activeToolType = ToolType.SELECT,
                                    gpuShadersEnabled = false,
                                    wireframeMode = previewWireframe
                                )
                                nativeCanvas.restore()

                                // Crisp divider line
                                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = dividerColorInt
                                    strokeWidth = 2.5f
                                }
                                nativeCanvas.drawLine(divPx, 0f, divPx, h, linePaint)
                            }
                        }

                        // Draggable split handle
                        Box(
                            modifier = Modifier
                                .offset(x = canvasW * splitSliderPos - 14.dp, y = (canvasH / 2f) - 28.dp)
                                .size(28.dp, 56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val deltaFrac = dragAmount.x / constraints.maxWidth.coerceAtLeast(1)
                                        onSplitSliderChange((splitSliderPos + deltaFrac).coerceIn(0.04f, 0.96f))
                                    }
                                }
                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = "Drag to compare original and vector",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Top overlay badges + Wireframe toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = colorScheme.errorContainer.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        "ORIGINAL",
                        color = colorScheme.onErrorContainer,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    color = colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("vectorizer_stats_badge")
                ) {
                    Text(
                        "${traceResult.vectorPathCount} paths • ${traceResult.totalNodeCount} nodes",
                        color = colorScheme.onSurface,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = if (previewWireframe) colorScheme.primary else colorScheme.primaryContainer.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onToggleWireframe() }
                            .testTag("vectorizer_wireframe_toggle")
                    ) {
                        Text(
                            if (previewWireframe) "WIREFRAME" else "VECTOR",
                            color = if (previewWireframe) colorScheme.onPrimary else colorScheme.onPrimaryContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Bottom action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val projName = when (selectedPresetIndex) {
                            0 -> "Traced Sunrise"
                            1 -> "Traced Neon Rocket"
                            2 -> "Traced Emblem Badge"
                            else -> "Traced Vector Art"
                        }
                        onCreateProjectWithLayers(
                            projName,
                            traceResult.targetWidth,
                            traceResult.targetHeight,
                            traceResult.layers
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("vectorizer_open_canvas_button")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open as Vector Canvas", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                Button(
                    onClick = onReset,
                    colors = ButtonDefaults.buttonColors(containerColor = greyBg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Reset", color = textPrimary, fontSize = 12.sp)
                }
            }
        }
    } else if (sourceBitmap != null) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(164.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, greyBorder, RoundedCornerShape(16.dp))
            ) {
                Image(
                    bitmap = sourceBitmap.asImageBitmap(),
                    contentDescription = "Original image preview",
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text("Ready to Vectorize", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "Pick a trace engine mode below and tap\n\"Generate Vector Trace\".",
                color = textSecondary,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    } else {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .wrapContentSize(Alignment.Center)
        ) {
            Icon(Icons.Rounded.Filter, contentDescription = null, tint = textSecondary, modifier = Modifier.size(48.dp))
            Text("Loading Asset Profile...", color = textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SettingsPanelContent(
    selectedPresetIndex: Int,
    selectedUri: Uri?,
    tracingMode: String,
    detailDensity: Float,
    colorBuckets: Float,
    cornerSmoothness: Float,
    speckleFilter: Float,
    ignoreWhite: Boolean,
    qualityTier: VectorizerEngine.QualityTier,
    antiAliasCleanup: Boolean,
    gapFreeOverlap: Boolean,
    tracingModes: List<String>,
    isProcessing: Boolean,
    sourceBitmap: Bitmap?,
    onPresetSelected: (Int) -> Unit,
    onFilePick: () -> Unit,
    onModeSelected: (String) -> Unit,
    onDensityChanged: (Float) -> Unit,
    onColorBucketsChanged: (Float) -> Unit,
    onSmoothnessChanged: (Float) -> Unit,
    onSpeckleChanged: (Float) -> Unit,
    onIgnoreWhiteChanged: (Boolean) -> Unit,
    onQualityTierSelected: (VectorizerEngine.QualityTier) -> Unit,
    onAntiAliasCleanupChanged: (Boolean) -> Unit,
    onGapFreeOverlapChanged: (Boolean) -> Unit,
    onGenerateTrace: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val textPrimary = colorScheme.onSurface
    val textSecondary = colorScheme.onSurfaceVariant
    val greyBg = colorScheme.surfaceContainerHighest
    val greyBorder = colorScheme.outlineVariant

    Card(
        colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, greyBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("Select Source Image", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Sunrise", "Neon Rocket", "Badge").forEachIndexed { idx, name ->
                    val isSel = selectedPresetIndex == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) MaterialTheme.colorScheme.primary else greyBg)
                            .clickable { onPresetSelected(idx) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            name,
                            color = if (isSel) MaterialTheme.colorScheme.onPrimary else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(
                        1.dp,
                        if (selectedPresetIndex < 0) MaterialTheme.colorScheme.primary else greyBorder,
                        RoundedCornerShape(10.dp)
                    )
                    .background(greyBg)
                    .clickable { onFilePick() }
                    .padding(12.dp)
                    .testTag("vectorizer_pick_photo_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = textSecondary, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (selectedUri != null) "Custom Image Selected (Tap to Change)" else "Choose Photo From Library...",
                        color = textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, greyBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("Vectorization Engine", color = textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(10.dp))

            tracingModes.forEach { mode ->
                val isSel = tracingMode == mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) greyBg else Color.Transparent)
                        .clickable { onModeSelected(mode) }
                        .border(1.dp, if (isSel) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isSel,
                        onClick = { onModeSelected(mode) },
                        colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(mode, color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quality Tier selector
            Text("Trace Precision Tier", color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VectorizerEngine.QualityTier.entries.forEach { tier ->
                    val isSel = qualityTier == tier
                    val tag = when (tier) {
                        VectorizerEngine.QualityTier.FAST -> "vectorizer_tier_fast"
                        VectorizerEngine.QualityTier.BALANCED -> "vectorizer_tier_balanced"
                        VectorizerEngine.QualityTier.ULTRA -> "vectorizer_tier_ultra"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) colorScheme.primary else greyBg)
                            .border(
                                1.dp,
                                if (isSel) colorScheme.primary else greyBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onQualityTierSelected(tier) }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag(tag),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tier.label,
                            color = if (isSel) colorScheme.onPrimary else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Detail / Precision
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Path Detail & Density", color = textSecondary, fontSize = 11.sp)
                Text("${detailDensity.roundToInt()}", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            StudioSlider(
                value = detailDensity,
                onValueChange = onDensityChanged,
                valueRange = 12f..48f
            )

            // Palette Color Count
            if (tracingMode != VectorizerEngine.MODE_BW_SILHOUETTE) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Oklab K-Means++ Palette", color = textSecondary, fontSize = 11.sp)
                    Text("${colorBuckets.roundToInt()} Colors", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                StudioSlider(
                    value = colorBuckets,
                    onValueChange = onColorBucketsChanged,
                    valueRange = 2f..32f
                )
            }

            // Corner / Curve Smoothness (or Threshold Bias for B&W)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (tracingMode == VectorizerEngine.MODE_BW_SILHOUETTE) "Threshold Bias (Otsu)" else "Bezier Curve Smoothness",
                    color = textSecondary,
                    fontSize = 11.sp
                )
                Text("${(cornerSmoothness * 100).roundToInt()}%", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            StudioSlider(
                value = cornerSmoothness,
                onValueChange = onSmoothnessChanged,
                valueRange = 0f..1f
            )

            // Speckle Noise Filter
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Noise Speckle Filter (Min Area)", color = textSecondary, fontSize = 11.sp)
                Text("${speckleFilter.roundToInt()} px", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            StudioSlider(
                value = speckleFilter,
                onValueChange = onSpeckleChanged,
                valueRange = 0f..20f
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(greyBg)
                    .clickable { onAntiAliasCleanupChanged(!antiAliasCleanup) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AA Halo Cleanup", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Edge-preserving bilateral filter removes fringe colors", color = textSecondary, fontSize = 9.sp)
                }
                Switch(
                    checked = antiAliasCleanup,
                    onCheckedChange = onAntiAliasCleanupChanged,
                    modifier = Modifier.testTag("vectorizer_aa_cleanup_switch")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(greyBg)
                    .clickable { onGapFreeOverlapChanged(!gapFreeOverlap) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Gap-Free Seams", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Sub-pixel contour overlap seals hairline gaps between colors", color = textSecondary, fontSize = 9.sp)
                }
                Switch(
                    checked = gapFreeOverlap,
                    onCheckedChange = onGapFreeOverlapChanged,
                    modifier = Modifier.testTag("vectorizer_gap_free_switch")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(greyBg)
                    .clickable { onIgnoreWhiteChanged(!ignoreWhite) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ignore White (Transparent Background)", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Skip tracing pure white background regions", color = textSecondary, fontSize = 9.sp)
                }
                Switch(
                    checked = ignoreWhite,
                    onCheckedChange = onIgnoreWhiteChanged
                )
            }
        }
    }

    Button(
        onClick = onGenerateTrace,
        enabled = sourceBitmap != null && !isProcessing,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = greyBg
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("vectorizer_generate_button")
    ) {
        Icon(Icons.Rounded.FlashOn, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Generate Vector Trace", fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TransparentGridPatternBackdrop() {
    val cellA = MaterialTheme.colorScheme.surfaceContainerLow
    val cellB = MaterialTheme.colorScheme.surfaceContainerHighest
    ComposeCanvas(modifier = Modifier.fillMaxSize()) {
        val sizeVal = 14f
        val rows = (size.height / sizeVal).toInt() + 1
        val cols = (size.width / sizeVal).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val isAlt = (r + c) % 2 == 0
                drawRect(
                    color = if (isAlt) cellA else cellB,
                    topLeft = androidx.compose.ui.geometry.Offset(c * sizeVal, r * sizeVal),
                    size = androidx.compose.ui.geometry.Size(sizeVal, sizeVal)
                )
            }
        }
    }
}

private fun generatePresetBitmap(presetIdx: Int): Bitmap {
    val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    c.scale(2f, 2f)

    when (presetIdx) {
        0 -> {
            for (y in 0 until 128) {
                val ratio = y.toFloat() / 128f
                val r = (0x31 + ratio * (0xE6 - 0x31)).toInt()
                val g = (0x1B + ratio * (0x51 - 0x1B)).toInt()
                val dbVal = (0x92 + ratio * (0x00 - 0x92)).toInt()
                p.color = android.graphics.Color.rgb(r, g, dbVal)
                c.drawRect(0f, y.toFloat(), 128f, y + 1f, p)
            }
            p.color = 0xFFFFD54F.toInt()
            c.drawCircle(64f, 74f, 32f, p)
            p.color = 0xFF311B92.toInt()
            p.strokeWidth = 2.5f
            for (sy in listOf(56f, 64f, 72f, 80f)) {
                c.drawLine(24f, sy, 104f, sy, p)
            }
            p.color = 0xFF1A1B2F.toInt()
            val m1 = android.graphics.Path().apply {
                moveTo(0f, 128f); lineTo(40f, 80f); lineTo(80f, 128f); close()
            }
            c.drawPath(m1, p)
            val m2 = android.graphics.Path().apply {
                moveTo(50f, 128f); lineTo(90f, 65f); lineTo(128f, 128f); close()
            }
            c.drawPath(m2, p)
        }
        1 -> {
            p.color = 0xFF0B1220.toInt()
            c.drawRect(0f, 0f, 128f, 128f, p)
            p.color = 0xFF40C4FF.toInt()
            c.drawCircle(20f, 30f, 3f, p)
            c.drawCircle(100f, 40f, 4f, p)
            p.color = 0xFFFF3D00.toInt()
            val flame = android.graphics.Path().apply {
                moveTo(64f, 102f); lineTo(54f, 118f); lineTo(64f, 126f); lineTo(74f, 118f); close()
            }
            c.drawPath(flame, p)
            p.color = 0xFFB0BEC5.toInt()
            val body = android.graphics.Path().apply {
                moveTo(64f, 20f); lineTo(48f, 76f); lineTo(80f, 76f); close()
            }
            c.drawPath(body, p)
            p.color = 0xFFFF007F.toInt()
            val leftFin = android.graphics.Path().apply {
                moveTo(48f, 74f); lineTo(36f, 98f); lineTo(55f, 98f); close()
            }
            c.drawPath(leftFin, p)
            val rightFin = android.graphics.Path().apply {
                moveTo(80f, 74f); lineTo(92f, 98f); lineTo(73f, 98f); close()
            }
            c.drawPath(rightFin, p)
            p.color = 0xFF40C4FF.toInt()
            c.drawCircle(64f, 54f, 9f, p)
        }
        else -> {
            p.color = 0xFF212121.toInt()
            c.drawRect(0f, 0f, 128f, 128f, p)
            p.color = 0xFFE040FB.toInt()
            c.drawCircle(64f, 64f, 54f, p)
            p.color = 0xFF212121.toInt()
            c.drawCircle(64f, 64f, 44f, p)
            p.color = 0xFFFFD700.toInt()
            val star = android.graphics.Path().apply {
                moveTo(64f, 25f); lineTo(74f, 48f); lineTo(100f, 52f); lineTo(81f, 70f)
                lineTo(86f, 96f); lineTo(64f, 83f); lineTo(42f, 96f); lineTo(47f, 70f)
                lineTo(28f, 52f); lineTo(54f, 48f); close()
            }
            c.drawPath(star, p)
        }
    }
    return b
}

private fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? {
    return try {
        val stream: InputStream? = context.contentResolver.openInputStream(uri)
        val bmp = android.graphics.BitmapFactory.decodeStream(stream)
        stream?.close()
        if (bmp != null) {
            val maxSide = 384
            val w = bmp.width.coerceAtLeast(1)
            val h = bmp.height.coerceAtLeast(1)
            if (maxOf(w, h) <= maxSide) {
                bmp
            } else {
                val scale = maxSide.toFloat() / maxOf(w, h).toFloat()
                Bitmap.createScaledBitmap(bmp, (w * scale).roundToInt().coerceAtLeast(32), (h * scale).roundToInt().coerceAtLeast(32), true)
            }
        } else null
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}
