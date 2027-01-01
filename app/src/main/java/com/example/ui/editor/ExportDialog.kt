package com.example.ui.editor

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.example.data.model.*
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExportDialog(
    layers: List<DesignLayer>,
    artboardWidth: Float,
    artboardHeight: Float,
    artboardColor: Int,
    projectName: String,
    artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    artboardGradientAngle: Float = 135f,
    artboardImageUri: String? = null,
    horizontalGuides: List<Float> = emptyList(),
    verticalGuides: List<Float> = emptyList(),
    artboards: List<ArtboardPage> = emptyList(),
    activeArtboardIndex: Int = 0,
    globalSwatches: List<GlobalSwatch> = emptyList(),
    symbols: List<SymbolDefinition> = emptyList(),
    onUpdateArtboardFrameDuration: (Int, Int) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme

    var selectedFormat by remember { mutableStateOf("PNG") }
    var scaleDpi by remember { mutableStateOf(2f) }
    var compressionQuality by remember { mutableStateOf(90) }
    var exportAllPages by remember { mutableStateOf(false) }
    var bundlePagesAsZip by remember { mutableStateOf(true) }
    var batchMultiScale by remember { mutableStateOf(false) }
    var pdfCropMarks by remember { mutableStateOf(false) }
    var pdfBleedPx by remember { mutableStateOf(12f) }
    var exportDpi by remember { mutableIntStateOf(300) }
    var cmykSoftProof by remember { mutableStateOf(false) }
    var tacInkLimitCheck by remember { mutableStateOf(false) }
    var preflightReport by remember { mutableStateOf<PrintPreflightReport?>(null) }
    var preflightPreviewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var lowRamTiledPng by remember {
        mutableStateOf((artboardWidth * 2f) >= 2048f || (artboardHeight * 2f) >= 2048f)
    }
    var showAdvancedOptions by remember { mutableStateOf(false) }
    var gifFrameDelayMs by remember { mutableStateOf(450) }
    var gifLoopForever by remember { mutableStateOf(true) }
    var gifCrossFadeSteps by remember { mutableStateOf(0) }
    var gifPlaying by remember { mutableStateOf(true) }
    var gifPreviewFrames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var gifPreviewIndex by remember { mutableIntStateOf(0) }

    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableStateOf(0f) }
    var exportStatusText by remember { mutableStateOf("") }
    var exportOutcome by remember { mutableStateOf<ExportOutcome?>(null) }
    var exportPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Render lightweight miniature preview bitmaps when GIF tab is active
    LaunchedEffect(selectedFormat, artboards, layers, artboardWidth, artboardHeight, artboardColor, artboardBgType) {
        if (selectedFormat != "GIF") {
            val old = gifPreviewFrames
            gifPreviewFrames = emptyList()
            old.forEach { if (!it.isRecycled) it.recycle() }
            return@LaunchedEffect
        }
        val rendered = withContext(Dispatchers.Default) {
            val drawingEngine = VectorDrawingEngine(context)
            val previewPages = if (artboards.size > 1) {
                artboards
            } else {
                listOf(
                    ArtboardPage(
                        name = "Page 1",
                        width = artboardWidth,
                        height = artboardHeight,
                        backgroundType = artboardBgType,
                        backgroundColor = artboardColor,
                        backgroundColorEnd = artboardColorEnd,
                        gradientAngle = artboardGradientAngle,
                        backgroundImageUri = artboardImageUri,
                        layers = layers,
                        frameDurationMs = gifFrameDelayMs
                    )
                )
            }
            val maxDim = 220f
            val baseW = previewPages.first().width.coerceAtLeast(1f)
            val baseH = previewPages.first().height.coerceAtLeast(1f)
            val previewScale = (maxDim / maxOf(baseW, baseH)).coerceAtMost(1f)
            val outW = (baseW * previewScale).roundToInt().coerceAtLeast(24)
            val outH = (baseH * previewScale).roundToInt().coerceAtLeast(24)
            previewPages.map { page ->
                val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.drawColor(android.graphics.Color.WHITE)
                c.scale(outW / page.width.coerceAtLeast(1f), outH / page.height.coerceAtLeast(1f))
                drawingEngine.drawArtboardBackground(
                    canvas = c,
                    width = page.width,
                    height = page.height,
                    bgType = if (page.backgroundType == ArtboardBackgroundType.TRANSPARENT) ArtboardBackgroundType.SOLID else page.backgroundType,
                    color = page.backgroundColor,
                    colorEnd = page.backgroundColorEnd,
                    gradientAngle = page.gradientAngle,
                    imageUri = page.backgroundImageUri,
                    drawCheckerboard = false
                )
                drawingEngine.render(c, page.layers, emptySet(), previewScale, ToolType.SELECT)
                bmp
            }
        }
        val previous = gifPreviewFrames
        gifPreviewFrames = rendered
        gifPreviewIndex = 0
        previous.forEach { if (!it.isRecycled) it.recycle() }
    }

    // Stage 7: Live Offline Pre-Press CMYK Soft-Proof & >300% TAC Ink-Limit Preflight
    LaunchedEffect(selectedFormat, cmykSoftProof, tacInkLimitCheck, exportDpi, layers, artboardWidth, artboardHeight) {
        if ((selectedFormat != "PDF" && selectedFormat != "PNG") || (!cmykSoftProof && !tacInkLimitCheck)) {
            preflightReport = null
            preflightPreviewBmp?.let { if (!it.isRecycled) it.recycle() }
            preflightPreviewBmp = null
            return@LaunchedEffect
        }
        val (outBmp, report) = withContext(Dispatchers.Default) {
            val maxDim = 240f
            val pScale = (maxDim / maxOf(artboardWidth, artboardHeight, 1f)).coerceAtMost(1f)
            val pw = (artboardWidth * pScale).roundToInt().coerceAtLeast(24)
            val ph = (artboardHeight * pScale).roundToInt().coerceAtLeast(24)
            val rawBmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
            val c = Canvas(rawBmp)
            val eng = VectorDrawingEngine(context)
            c.scale(pw / artboardWidth.coerceAtLeast(1f), ph / artboardHeight.coerceAtLeast(1f))
            eng.drawArtboardBackground(
                canvas = c,
                width = artboardWidth,
                height = artboardHeight,
                bgType = if (artboardBgType == ArtboardBackgroundType.TRANSPARENT) ArtboardBackgroundType.SOLID else artboardBgType,
                color = artboardColor,
                colorEnd = artboardColorEnd,
                gradientAngle = artboardGradientAngle,
                imageUri = artboardImageUri,
                drawCheckerboard = false
            )
            eng.render(c, layers, emptySet(), pScale, ToolType.SELECT, gpuShadersEnabled = false)
            val res = PrePressPreflightEngine.analyzeAndSoftProof(
                source = rawBmp,
                layers = layers,
                targetDpi = exportDpi,
                tacLimitPercent = 300f,
                applySoftProof = cmykSoftProof,
                highlightOverTac = tacInkLimitCheck
            )
            rawBmp.recycle()
            res
        }
        val old = preflightPreviewBmp
        preflightPreviewBmp = outBmp
        preflightReport = report
        old?.let { if (!it.isRecycled) it.recycle() }
    }

    DisposableEffect(Unit) {
        onDispose {
            gifPreviewFrames.forEach { if (!it.isRecycled) it.recycle() }
            exportPreviewBitmap?.let { if (!it.isRecycled) it.recycle() }
            preflightPreviewBmp?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    LaunchedEffect(selectedFormat, gifPlaying, gifPreviewFrames, artboards, gifFrameDelayMs) {
        if (selectedFormat != "GIF" || !gifPlaying || gifPreviewFrames.size <= 1) return@LaunchedEffect
        while (true) {
            val frameDelay = if (artboards.size > 1) {
                artboards.getOrNull(gifPreviewIndex)?.frameDurationMs ?: gifFrameDelayMs
            } else {
                gifFrameDelayMs
            }
            delay(frameDelay.toLong().coerceIn(80L, 3000L))
            gifPreviewIndex = (gifPreviewIndex + 1) % gifPreviewFrames.size
        }
    }

    val animatedProgress by animateFloatAsState(
        targetValue = exportProgress,
        animationSpec = WavyProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "ExportWavyProgress"
    )

    var transparentBg by remember(artboardBgType) {
        mutableStateOf(artboardBgType == ArtboardBackgroundType.TRANSPARENT)
    }

    var customWidthText by remember { mutableStateOf((artboardWidth * scaleDpi).roundToInt().toString()) }
    var customHeightText by remember { mutableStateOf((artboardHeight * scaleDpi).roundToInt().toString()) }

    val onWidthChanged: (String) -> Unit = { input ->
        customWidthText = input
        val parsedW = input.replace(",", "").toFloatOrNull()
        if (parsedW != null && parsedW > 0f && artboardWidth > 0f) {
            val ratio = artboardHeight / artboardWidth
            val computedH = parsedW * ratio
            customHeightText = computedH.roundToInt().toString()
            scaleDpi = (parsedW / artboardWidth).coerceIn(0.25f, 8f)
        }
    }

    val onHeightChanged: (String) -> Unit = { input ->
        customHeightText = input
        val parsedH = input.replace(",", "").toFloatOrNull()
        if (parsedH != null && parsedH > 0f && artboardHeight > 0f) {
            val ratio = artboardHeight / artboardWidth
            val computedW = parsedH / ratio
            customWidthText = computedW.roundToInt().toString()
            scaleDpi = (computedW / artboardWidth).coerceIn(0.25f, 8f)
        }
    }

    Dialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 520.dp)
                .testTag("export_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.background,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.IosShare,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (exportOutcome != null && !isExporting) "Export Complete" else "Export Studio",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isExporting && exportOutcome == null && selectedFormat != "PVECT" && selectedFormat != "SVG") {
                        val headerOutW = (artboardWidth * scaleDpi).roundToInt().coerceAtLeast(1)
                        val headerOutH = (artboardHeight * scaleDpi).roundToInt().coerceAtLeast(1)
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Text(
                                text = "${headerOutW}×${headerOutH} px",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (!isExporting) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("export_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close export dialog",
                                tint = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.55f)
                )

                val completedOutcome = exportOutcome
                if (completedOutcome != null && !isExporting) {
                    ExportCompleteCard(
                        outcome = completedOutcome,
                        previewBitmap = exportPreviewBitmap,
                        onShare = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            completedOutcome.shareUri?.let { uri ->
                                launchShareChooser(context, uri, completedOutcome.mimeType)
                            }
                        },
                        onExportAnother = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            exportOutcome = null
                        },
                        onDone = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        }
                    )
                } else if (!isExporting) {
                    // Expressive Format Selector (PNG/JPG/WEBP/GIF + SVG/PDF/.pvect)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Format",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                        ExpressiveConnectedToggleGroup(
                            options = listOf("PNG", "JPG", "WEBP", "GIF"),
                            selectedOption = selectedFormat,
                            onSelect = { selectedFormat = it },
                            labelProvider = { it },
                            testTagPrefix = "export_format"
                        )
                        ExpressiveConnectedToggleGroup(
                            options = listOf("SVG", "PDF", "PSD", "PVECT"),
                            selectedOption = selectedFormat,
                            onSelect = { selectedFormat = it },
                            labelProvider = { if (it == "PVECT") ".pvect" else it },
                            testTagPrefix = "export_format"
                        )
                    }

                    if (artboards.size > 1 && selectedFormat != "PVECT" && selectedFormat != "GIF") {
                        Surface(
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Export All ${artboards.size} Artboards",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = when (selectedFormat) {
                                            "PDF" -> "Creates a single multi-page PDF document."
                                            "SVG" -> if (bundlePagesAsZip) "Packages all SVG pages into one ZIP archive." else "Exports each artboard page as an individual SVG file."
                                            else -> if (bundlePagesAsZip) "Packages all artboard images into one ZIP archive." else "Exports each artboard page sequentially."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = exportAllPages,
                                    onCheckedChange = { exportAllPages = it },
                                    modifier = Modifier.testTag("export_all_pages_switch")
                                )
                            }
                        }
                        if (exportAllPages && selectedFormat != "PDF") {
                            Surface(
                                color = colorScheme.surfaceContainerLowest,
                                border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Bundle All Pages as ZIP",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = "One shareable .zip containing all ${artboards.size} artboards.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = bundlePagesAsZip,
                                        onCheckedChange = { bundlePagesAsZip = it },
                                        modifier = Modifier.testTag("export_bundle_zip_switch")
                                    )
                                }
                            }
                        }
                    }

                    if (selectedFormat == "GIF") {
                        Surface(
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Animated GIF (${artboards.size.coerceAtLeast(1)} frame${if (artboards.size > 1) "s" else ""})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.onSurface
                                    )
                                    if (gifPreviewFrames.size > 1) {
                                        FilledTonalIconButton(
                                            onClick = { gifPlaying = !gifPlaying },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("export_gif_play_pause_btn")
                                        ) {
                                            Icon(
                                                imageVector = if (gifPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (gifPlaying) "Pause GIF preview" else "Play GIF preview",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                // Live animated preview frame box
                                val currentPreviewBmp = gifPreviewFrames.getOrNull(
                                    gifPreviewIndex.coerceIn(0, (gifPreviewFrames.lastIndex).coerceAtLeast(0))
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(144.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colorScheme.surfaceContainerHighest)
                                        .testTag("gif_live_preview_box"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (currentPreviewBmp != null && !currentPreviewBmp.isRecycled) {
                                        Image(
                                            bitmap = currentPreviewBmp.asImageBitmap(),
                                            contentDescription = "Animated GIF live preview",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(6.dp)
                                        )
                                        val activeMs = if (artboards.size > 1) {
                                            artboards.getOrNull(gifPreviewIndex)?.frameDurationMs ?: gifFrameDelayMs
                                        } else {
                                            gifFrameDelayMs
                                        }
                                        Surface(
                                            color = colorScheme.scrim.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(8.dp)
                                        ) {
                                            Text(
                                                text = "F${gifPreviewIndex + 1}/${gifPreviewFrames.size} · ${activeMs}ms",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = MonoFontFamily,
                                                color = androidx.compose.ui.graphics.Color.White,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "Rendering GIF preview...",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (artboards.size > 1) "Default Frame Delay" else "Frame Delay",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(
                                        text = "${gifFrameDelayMs} ms",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = MonoFontFamily,
                                        color = colorScheme.primary
                                    )
                                }
                                StudioSlider(
                                    value = gifFrameDelayMs.toFloat(),
                                    onValueChange = { gifFrameDelayMs = it.roundToInt().coerceIn(100, 1500) },
                                    valueRange = 100f..1500f,
                                    modifier = Modifier.fillMaxWidth().testTag("export_gif_delay_slider")
                                )

                                // Per-artboard frame timing controls when multiple artboards exist
                                if (artboards.size > 1) {
                                    Text(
                                        text = "Per-Frame Timing",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        artboards.forEachIndexed { idx, page ->
                                            val isCurrent = idx == gifPreviewIndex
                                            Surface(
                                                color = if (isCurrent) colorScheme.primaryContainer.copy(alpha = 0.55f) else colorScheme.surfaceContainer,
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("export_gif_frame_duration_$idx")
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = "${idx + 1}. ${page.name}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                        color = colorScheme.onSurface,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        TextButton(
                                                            onClick = {
                                                                onUpdateArtboardFrameDuration(idx, (page.frameDurationMs - 100).coerceIn(80, 3000))
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                                            modifier = Modifier.height(28.dp)
                                                        ) { Text("−100") }
                                                        Text(
                                                            text = "${page.frameDurationMs}ms",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontFamily = MonoFontFamily,
                                                            color = colorScheme.primary
                                                        )
                                                        TextButton(
                                                            onClick = {
                                                                onUpdateArtboardFrameDuration(idx, (page.frameDurationMs + 100).coerceIn(80, 3000))
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                                            modifier = Modifier.height(28.dp)
                                                        ) { Text("+100") }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Smooth Cross-Fade Tweens", style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            text = "Blends intermediate transition frames between slides.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = gifCrossFadeSteps > 0,
                                        onCheckedChange = { gifCrossFadeSteps = if (it) 2 else 0 },
                                        modifier = Modifier.testTag("export_gif_crossfade_switch")
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Loop Forever", style = MaterialTheme.typography.labelMedium)
                                    Switch(
                                        checked = gifLoopForever,
                                        onCheckedChange = { gifLoopForever = it },
                                        modifier = Modifier.testTag("export_gif_loop_switch")
                                    )
                                }
                            }
                        }
                    }

                    if (selectedFormat == "PVECT") {
                        Surface(
                            color = colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Portable Studio Archive (.pvect v3)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Bundles ${artboards.size.coerceAtLeast(1)} artboard(s), ${layers.size} layers, ${globalSwatches.size} global swatches, ${symbols.size} symbols, guides, and embedded local images into one self-contained file.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    } else if (selectedFormat != "JPG" && selectedFormat != "GIF") {
                        // Transparent Background Switch Card (JPG does not support alpha)
                        Surface(
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Transparent Background",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Preserve alpha transparency on export.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = transparentBg,
                                    onCheckedChange = { transparentBg = it },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = colorScheme.primary,
                                        checkedBorderColor = Color.Transparent,
                                        uncheckedThumbColor = Color.White,
                                        uncheckedTrackColor = colorScheme.surfaceVariant,
                                        uncheckedBorderColor = Color.Transparent
                                    ),
                                    modifier = Modifier.testTag("export_transparent_switch")
                                )
                            }
                        }
                    }

                    if (selectedFormat == "JPG" || selectedFormat == "WEBP") {
                        val outW = (artboardWidth * scaleDpi).roundToInt().coerceAtLeast(1)
                        val outH = (artboardHeight * scaleDpi).roundToInt().coerceAtLeast(1)
                        val estLabel = estimateExportFileSizeLabel(outW, outH, selectedFormat, compressionQuality)
                        Surface(
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$selectedFormat Compression Quality",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "$compressionQuality%",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontFamily = MonoFontFamily,
                                        color = colorScheme.primary
                                    )
                                }
                                StudioSlider(
                                    value = compressionQuality.toFloat(),
                                    onValueChange = { compressionQuality = it.roundToInt().coerceIn(50, 100) },
                                    valueRange = 50f..100f,
                                    modifier = Modifier.fillMaxWidth().testTag("export_quality_slider")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${outW} × ${outH} px",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFontFamily,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "Est. $estLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFontFamily,
                                        color = colorScheme.secondary,
                                        modifier = Modifier.testTag("export_estimated_size")
                                    )
                                }
                            }
                        }
                    }

                    if (selectedFormat == "PNG" || selectedFormat == "JPG" || selectedFormat == "WEBP") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Resolution Scale Presets",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            ExpressiveConnectedToggleGroup(
                                options = listOf(1f, 2f, 3f, 4f),
                                selectedOption = scaleDpi.roundToInt().coerceIn(1, 4).toFloat(),
                                onSelect = { preset ->
                                    scaleDpi = preset
                                    val nw = (artboardWidth * preset).roundToInt()
                                    val nh = (artboardHeight * preset).roundToInt()
                                    customWidthText = nw.toString()
                                    customHeightText = nh.toString()
                                    if (nw >= 2048 || nh >= 2048) {
                                        lowRamTiledPng = true
                                    }
                                },
                                labelProvider = { "${it.toInt()}x" },
                                testTagPrefix = "export_scale"
                            )
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Custom Dimensions (Aspect Ratio Locked)",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = customWidthText,
                                    onValueChange = onWidthChanged,
                                    label = { Text("Width (px)") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_width_input")
                                )

                                Icon(
                                    imageVector = Icons.Rounded.Link,
                                    contentDescription = "Aspect Ratio Locked",
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )

                                OutlinedTextField(
                                    value = customHeightText,
                                    onValueChange = onHeightChanged,
                                    label = { Text("Height (px)") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_height_input")
                                )
                            }
                        }
                    }

                    if (selectedFormat == "PNG" || selectedFormat == "WEBP" || selectedFormat == "PDF") {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { showAdvancedOptions = !showAdvancedOptions }
                                .testTag("export_advanced_options_toggle")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Advanced Export Options",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = when (selectedFormat) {
                                            "PDF" -> "Bleed, crop marks, CMYK proof & ink check"
                                            "WEBP" -> "Multi-scale 1x / 2x / 3x .zip bundle"
                                            else -> "Print DPI, tiled 4K PNG, batch & preflight"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = if (showAdvancedOptions) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showAdvancedOptions) "Collapse advanced export options" else "Expand advanced export options",
                                    tint = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (showAdvancedOptions && (selectedFormat == "PDF" || selectedFormat == "PNG")) {
                        Surface(
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Print Bleed & Crop Marks",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Adds press-ready trim marks and bleed area.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = pdfCropMarks,
                                        onCheckedChange = { pdfCropMarks = it },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = colorScheme.primary,
                                            checkedBorderColor = Color.Transparent,
                                            uncheckedThumbColor = Color.White,
                                            uncheckedTrackColor = colorScheme.surfaceVariant,
                                            uncheckedBorderColor = Color.Transparent
                                        ),
                                        modifier = Modifier.testTag("export_pdf_crop_marks_switch")
                                    )
                                }
                                if (pdfCropMarks) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Bleed Margin", style = MaterialTheme.typography.labelMedium)
                                        Text("${pdfBleedPx.roundToInt()} px", style = MaterialTheme.typography.labelMedium, fontFamily = MonoFontFamily, color = colorScheme.primary)
                                    }
                                    StudioSlider(
                                        value = pdfBleedPx,
                                        onValueChange = { pdfBleedPx = it },
                                        valueRange = 0f..36f,
                                        modifier = Modifier.fillMaxWidth().testTag("export_pdf_bleed_slider")
                                    )
                                }
                            }
                        }
                    }

                    val exportSwitchColors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = colorScheme.primary,
                        checkedBorderColor = Color.Transparent,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = colorScheme.surfaceVariant,
                        uncheckedBorderColor = Color.Transparent
                    )

                    if (selectedFormat != "SVG" && selectedFormat != "PDF" && selectedFormat != "PVECT" && selectedFormat != "GIF") {
                        if (showAdvancedOptions && (selectedFormat == "PNG" || selectedFormat == "WEBP")) {
                            Surface(
                                color = colorScheme.surfaceContainerLowest,
                                border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
                                shape = RoundedCornerShape(18.dp),
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Batch Multi-Scale (1x, 2x, 3x .zip)",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Exports @1x, @2x, and @3x $selectedFormat assets to Gallery and a bundled .zip archive.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = batchMultiScale,
                                        onCheckedChange = { batchMultiScale = it },
                                        colors = exportSwitchColors,
                                        modifier = Modifier.testTag("export_batch_multiscale_switch")
                                    )
                                }
                            }
                        }

                        if (showAdvancedOptions && selectedFormat == "PNG") {
                            val estOutW = (artboardWidth * scaleDpi).roundToInt().coerceAtLeast(1)
                            val estOutH = (artboardHeight * scaleDpi).roundToInt().coerceAtLeast(1)
                            val estStripH = TiledExportEngine.computeSafeStripHeight(estOutW, estOutH)
                            val estPeakMb = ((estOutW.toLong() * estStripH.toLong() * 4L) / (1024f * 1024f))
                            Surface(
                                color = colorScheme.surfaceContainerLowest,
                                border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
                                shape = RoundedCornerShape(18.dp),
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Low-RAM 4K Tiled PNG",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Streams ${estStripH}px strips (~${"%.1f".format(estPeakMb)} MB peak RAM) with ${exportDpi} DPI metadata.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = lowRamTiledPng,
                                            onCheckedChange = { lowRamTiledPng = it },
                                            colors = exportSwitchColors,
                                            modifier = Modifier.testTag("export_tiled_png_switch")
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Print DPI Metadata",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                        ExpressiveConnectedToggleGroup(
                                            options = listOf(72, 150, 300),
                                            selectedOption = exportDpi,
                                            onSelect = { dpiOpt ->
                                                exportDpi = dpiOpt
                                                if (dpiOpt == 300) lowRamTiledPng = true
                                            },
                                            labelProvider = { "$it DPI" },
                                            testTagPrefix = "export_dpi"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (showAdvancedOptions && (selectedFormat == "PNG" || selectedFormat == "PDF")) {
                        Surface(
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
                            shape = RoundedCornerShape(18.dp),
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "CMYK Press Soft-Proof",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (selectedFormat == "PDF") {
                                                "Previews coated CMYK press gamut & ink black point (PDF export stays vector)."
                                            } else {
                                                "Simulates coated CMYK press gamut & ink black point on export."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = cmykSoftProof,
                                        onCheckedChange = {
                                            cmykSoftProof = it
                                            if (it && selectedFormat == "PNG") lowRamTiledPng = true
                                        },
                                        colors = exportSwitchColors,
                                        modifier = Modifier.testTag("export_cmyk_softproof_switch")
                                    )
                                }

                                HorizontalDivider(thickness = 0.5.dp, color = colorScheme.outlineVariant)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Ink Limit Check (>300% TAC)",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Highlights over-saturated ink regions in magenta & runs print preflight.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = tacInkLimitCheck,
                                        onCheckedChange = { tacInkLimitCheck = it },
                                        colors = exportSwitchColors,
                                        modifier = Modifier.testTag("export_tac_check_switch")
                                    )
                                }

                                val pf = preflightReport
                                if (pf != null) {
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = if (pf.passed) colorScheme.secondaryContainer else colorScheme.errorContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("export_preflight_report_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = pf.statusHeadline,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (pf.passed) colorScheme.onSecondaryContainer else colorScheme.onErrorContainer
                                            )
                                            Text(
                                                text = "Max TAC ${pf.maxTacPercent.roundToInt()}% · Over-Limit ${(pf.overLimitPixelRatio * 100f).roundToInt()}% · Out-of-Gamut ${(pf.outOfGamutPixelRatio * 100f).roundToInt()}%",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = MonoFontFamily,
                                                color = if (pf.passed) colorScheme.onSecondaryContainer else colorScheme.onErrorContainer
                                            )
                                            val prevBmp = preflightPreviewBmp
                                            if (prevBmp != null && !prevBmp.isRecycled) {
                                                androidx.compose.foundation.Image(
                                                    bitmap = prevBmp.asImageBitmap(),
                                                    contentDescription = "Pre-press CMYK and TAC preflight preview",
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(110.dp)
                                                        .clip(MaterialTheme.shapes.small)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colorScheme.outlineVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = CircleShape,
                            border = BorderStroke(0.5.dp, colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("export_cancel_button")
                        ) {
                            Text("Cancel")
                        }

                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch {
                                    isExporting = true
                                    exportProgress = 0.35f
                                    exportStatusText = "Rendering & saving $selectedFormat..."

                                    val outcome = withContext(Dispatchers.IO) {
                                        performExport(
                                            context = context,
                                            format = selectedFormat,
                                            layers = layers,
                                            w = artboardWidth,
                                            h = artboardHeight,
                                            color = artboardColor,
                                            artboardBgType = artboardBgType,
                                            artboardColorEnd = artboardColorEnd,
                                            artboardGradientAngle = artboardGradientAngle,
                                            artboardImageUri = artboardImageUri,
                                            scale = scaleDpi,
                                            projectName = projectName,
                                            transparentBg = transparentBg,
                                            horizontalGuides = horizontalGuides,
                                            verticalGuides = verticalGuides,
                                            quality = compressionQuality,
                                            artboards = artboards,
                                            activeArtboardIndex = activeArtboardIndex,
                                            exportAllPages = exportAllPages,
                                            globalSwatches = globalSwatches,
                                            symbols = symbols,
                                            pdfCropMarks = pdfCropMarks,
                                            pdfBleedPx = pdfBleedPx,
                                            useTiledPngExport = lowRamTiledPng,
                                            exportDpi = exportDpi,
                                            cmykSoftProof = cmykSoftProof,
                                            gifFrameDelayMs = gifFrameDelayMs,
                                            gifLoopForever = gifLoopForever,
                                            gifCrossFadeSteps = gifCrossFadeSteps,
                                            batchMultiScale = batchMultiScale,
                                            bundlePagesAsZip = exportAllPages && bundlePagesAsZip && artboards.size > 1,
                                            autoLaunchShareChooser = false
                                        )
                                    }

                                    if (outcome.success) {
                                        exportProgress = 0.9f
                                        val preview = withContext(Dispatchers.Default) {
                                            renderExportPreviewBitmap(
                                                context = context,
                                                layers = layers,
                                                w = artboardWidth,
                                                h = artboardHeight,
                                                color = artboardColor,
                                                artboardBgType = if (transparentBg && selectedFormat != "JPG") ArtboardBackgroundType.TRANSPARENT else artboardBgType,
                                                artboardColorEnd = artboardColorEnd,
                                                artboardGradientAngle = artboardGradientAngle,
                                                artboardImageUri = artboardImageUri
                                            )
                                        }
                                        val previousBitmap = exportPreviewBitmap
                                        exportPreviewBitmap = preview
                                        previousBitmap?.let { if (!it.isRecycled) it.recycle() }

                                        exportProgress = 1.0f
                                        exportStatusText = "Exported successfully!"
                                        isExporting = false
                                        exportOutcome = outcome
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    } else {
                                        exportProgress = 0f
                                        exportStatusText = "Export failed"
                                        isExporting = false
                                        Toast.makeText(
                                            context,
                                            "Could not export $selectedFormat artwork",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            },
                            shape = CircleShape,
                            elevation = ButtonDefaults.buttonElevation(
                                defaultElevation = 0.dp,
                                pressedElevation = 0.dp
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("export_confirm_button")
                        ) {
                            Text("Export $selectedFormat", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    // Material 3 Expressive LoadingIndicator + LinearWavyProgressIndicator
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        LoadingIndicator(
                            modifier = Modifier.size(56.dp),
                            color = colorScheme.primary
                        )

                        Text(
                            text = exportStatusText,
                            style = MaterialTheme.typography.titleMedium,
                            color = colorScheme.onSurface
                        )

                        LinearWavyProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier.fillMaxWidth(),
                            color = colorScheme.primary,
                            trackColor = colorScheme.surfaceVariant
                        )

                        Text(
                            text = "${(exportProgress * 100).roundToInt()}% Completed",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private data class ExportOutcome(
    val success: Boolean,
    val format: String = "",
    val fileName: String = "",
    val destinationLabel: String = "",
    val resolutionLabel: String = "",
    val shareUri: Uri? = null,
    val mimeType: String = "*/*"
)

@Composable
private fun ExportCompleteCard(
    outcome: ExportOutcome,
    previewBitmap: Bitmap?,
    onShare: () -> Unit,
    onExportAnother: () -> Unit,
    onDone: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var badgeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(outcome.fileName) {
        badgeVisible = true
    }
    val badgeScale by animateFloatAsState(
        targetValue = if (badgeVisible) 1f else 0.72f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "ExportCompleteBadgeScale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("export_complete_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Celebratory Peak-End header
        Box(
            modifier = Modifier
                .size(56.dp)
                .scale(badgeScale)
                .clip(CircleShape)
                .background(colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Export succeeded",
                tint = colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Artwork Ready to Share",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Text(
                text = outcome.fileName,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = MonoFontFamily,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Rendered Artwork Preview Frame
        Surface(
            color = colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .height(188.dp)
                .testTag("export_complete_preview")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (previewBitmap != null && !previewBitmap.isRecycled) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Exported artwork preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                    )
                } else {
                    Text(
                        text = outcome.format,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary
                    )
                }
            }
        }

        // Concise 3-item summary strip (Miller's Law)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "FORMAT",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = outcome.format,
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                color = colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1.3f)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "OUTPUT",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = outcome.resolutionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Surface(
            color = colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Saved to ${outcome.destinationLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Von Restorff Primary CTA: Share Artwork
        Button(
            onClick = onShare,
            enabled = outcome.shareUri != null,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("export_share_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Share Artwork", fontWeight = FontWeight.Bold)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onExportAnother,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("export_another_button")
            ) {
                Text("Export Another", maxLines = 1)
            }
            FilledTonalButton(
                onClick = onDone,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("export_done_button")
            ) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun launchShareChooser(context: Context, uri: Uri, mimeType: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(intent, "Share Vector Artwork via...")
    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}

private fun renderExportPreviewBitmap(
    context: Context,
    layers: List<DesignLayer>,
    w: Float,
    h: Float,
    color: Int,
    artboardBgType: ArtboardBackgroundType,
    artboardColorEnd: Int,
    artboardGradientAngle: Float,
    artboardImageUri: String?
): Bitmap? = try {
    val safeW = w.coerceAtLeast(1f)
    val safeH = h.coerceAtLeast(1f)
    val maxDim = 512f
    val scale = (maxDim / maxOf(safeW, safeH)).coerceAtMost(1f)
    val outW = (safeW * scale).roundToInt().coerceAtLeast(16)
    val outH = (safeH * scale).roundToInt().coerceAtLeast(16)
    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.scale(outW / safeW, outH / safeH)
    val drawingEngine = VectorDrawingEngine(context)
    drawingEngine.drawArtboardBackground(
        canvas = canvas,
        width = safeW,
        height = safeH,
        bgType = artboardBgType,
        color = color,
        colorEnd = artboardColorEnd,
        gradientAngle = artboardGradientAngle,
        imageUri = artboardImageUri,
        drawCheckerboard = (artboardBgType == ArtboardBackgroundType.TRANSPARENT)
    )
    drawingEngine.render(canvas, layers, emptySet(), scale, ToolType.SELECT)
    bmp
} catch (_: Exception) {
    null
}

/**
 * Direct export helper used by Expressive SplitButton quick-export actions.
 */
suspend fun quickExportArtwork(
    context: Context,
    format: String,
    layers: List<DesignLayer>,
    artboardWidth: Float,
    artboardHeight: Float,
    artboardColor: Int,
    projectName: String,
    artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    artboardGradientAngle: Float = 135f,
    artboardImageUri: String? = null,
    scale: Float = 2f,
    transparentBg: Boolean = (artboardBgType == ArtboardBackgroundType.TRANSPARENT)
): Boolean = withContext(Dispatchers.IO) {
    performExport(
        context = context,
        format = format,
        layers = layers,
        w = artboardWidth,
        h = artboardHeight,
        color = artboardColor,
        artboardBgType = artboardBgType,
        artboardColorEnd = artboardColorEnd,
        artboardGradientAngle = artboardGradientAngle,
        artboardImageUri = artboardImageUri,
        scale = scale,
        projectName = projectName,
        transparentBg = transparentBg,
        autoLaunchShareChooser = true
    ).success
}

private fun performExport(
    context: Context,
    format: String,
    layers: List<DesignLayer>,
    w: Float,
    h: Float,
    color: Int,
    artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    artboardGradientAngle: Float = 135f,
    artboardImageUri: String? = null,
    scale: Float,
    projectName: String,
    transparentBg: Boolean,
    horizontalGuides: List<Float> = emptyList(),
    verticalGuides: List<Float> = emptyList(),
    quality: Int = 90,
    artboards: List<ArtboardPage> = emptyList(),
    activeArtboardIndex: Int = 0,
    exportAllPages: Boolean = false,
    globalSwatches: List<GlobalSwatch> = emptyList(),
    symbols: List<SymbolDefinition> = emptyList(),
    pdfCropMarks: Boolean = false,
    pdfBleedPx: Float = 12f,
    useTiledPngExport: Boolean = false,
    exportDpi: Int = 300,
    cmykSoftProof: Boolean = false,
    gifFrameDelayMs: Int = 450,
    gifLoopForever: Boolean = true,
    gifCrossFadeSteps: Int = 0,
    batchMultiScale: Boolean = false,
    bundlePagesAsZip: Boolean = false,
    autoLaunchShareChooser: Boolean = false
): ExportOutcome {
    return try {
        val cleanName = com.example.data.security.SafeFileUtils.sanitizeSlug(projectName, fallback = "pixelvect").lowercase()
        val timestamp = System.currentTimeMillis()
        val finalFileName = "${cleanName}_$timestamp"

        val cacheDir = File(context.cacheDir, "exports")
        if (!cacheDir.exists()) cacheDir.mkdirs()

        val effectiveBgType = if (transparentBg && format != "JPG") ArtboardBackgroundType.TRANSPARENT else artboardBgType

        val pagesToExport = if (exportAllPages && artboards.size > 1) {
            artboards
        } else {
            listOf(
                ArtboardPage(
                    name = "Page 1",
                    width = w,
                    height = h,
                    backgroundType = effectiveBgType,
                    backgroundColor = color,
                    backgroundColorEnd = artboardColorEnd,
                    gradientAngle = artboardGradientAngle,
                    backgroundImageUri = artboardImageUri,
                    horizontalGuides = horizontalGuides,
                    verticalGuides = verticalGuides,
                    layers = layers
                )
            )
        }

        val shareFile = when (format) {
            "PNG", "JPG", "WEBP" -> {
                val ext = when (format) {
                    "JPG" -> "jpg"
                    "WEBP" -> "webp"
                    else -> "png"
                }
                val mime = when (format) {
                    "JPG" -> "image/jpeg"
                    "WEBP" -> "image/webp"
                    else -> "image/png"
                }
                val drawingEngine = VectorDrawingEngine(context, isHighResExportPass = true)
                if (batchMultiScale && (format == "PNG" || format == "WEBP")) {
                    val scales = listOf(1f, 2f, 3f)
                    val zipFile = File(cacheDir, "${finalFileName}_1x_2x_3x.zip")
                    ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                        pagesToExport.forEachIndexed { pageIdx, page ->
                            val pagePrefix = if (pagesToExport.size > 1) "${finalFileName}_p${pageIdx + 1}" else finalFileName
                            scales.forEach { s ->
                                val outW = (page.width * s).toInt().coerceAtLeast(1)
                                val outH = (page.height * s).toInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                val canvas = Canvas(bitmap)
                                canvas.scale(s, s)
                                val pageBg = if (transparentBg) ArtboardBackgroundType.TRANSPARENT else page.backgroundType
                                drawingEngine.drawArtboardBackground(
                                    canvas = canvas,
                                    width = page.width,
                                    height = page.height,
                                    bgType = pageBg,
                                    color = page.backgroundColor,
                                    colorEnd = page.backgroundColorEnd,
                                    gradientAngle = page.gradientAngle,
                                    imageUri = page.backgroundImageUri,
                                    drawCheckerboard = false
                                )
                                drawingEngine.render(canvas, page.layers, emptySet(), s, ToolType.SELECT)

                                val scaleFileName = "${pagePrefix}_${s.toInt()}x"
                                saveToGallery(context, bitmap, scaleFileName, format, quality, ext, mime)
                                val baos = ByteArrayOutputStream()
                                compressBitmapToFormat(bitmap, format, quality, baos)
                                bitmap.recycle()

                                zos.putNextEntry(ZipEntry("$scaleFileName.$ext"))
                                zos.write(baos.toByteArray())
                                zos.closeEntry()
                            }
                        }
                    }
                    saveFileToDownloads(context, zipFile.readBytes(), "application/zip", "${finalFileName}_1x_2x_3x.zip")
                    zipFile
                } else if (bundlePagesAsZip && pagesToExport.size > 1) {
                    val zipBytes = buildMultiArtboardZipBytes(
                        context = context,
                        pages = pagesToExport,
                        format = format,
                        scale = scale,
                        quality = quality,
                        transparentBg = transparentBg,
                        baseFileName = cleanName
                    )
                    val zipFile = File(cacheDir, "${finalFileName}_all_artboards.zip")
                    FileOutputStream(zipFile).use { it.write(zipBytes) }
                    saveFileToDownloads(context, zipBytes, "application/zip", "${finalFileName}_all_artboards.zip")
                    zipFile
                } else {
                    var firstFile: File? = null
                    pagesToExport.forEachIndexed { pageIdx, page ->
                        val outW = (page.width * scale).toInt().coerceAtLeast(1)
                        val outH = (page.height * scale).toInt().coerceAtLeast(1)
                        val pageFileName = if (pagesToExport.size > 1) "${finalFileName}_p${pageIdx + 1}" else finalFileName
                        val exportFile = File(cacheDir, "$pageFileName.$ext")

                        val shouldStreamTiledPng = format == "PNG" &&
                            (useTiledPngExport || pdfCropMarks || cmykSoftProof || outW >= 2048 || outH >= 2048)

                        if (shouldStreamTiledPng) {
                            java.io.BufferedOutputStream(FileOutputStream(exportFile), 64 * 1024).use { bos ->
                                TiledExportEngine.encodeTiledPngToStream(
                                    context = context,
                                    page = page,
                                    scale = scale,
                                    transparentBg = transparentBg,
                                    printConfig = TiledExportEngine.PrintExportConfig(
                                        dpi = exportDpi,
                                        includeCropMarks = pdfCropMarks,
                                        bleedPx = pdfBleedPx,
                                        cmykSoftProof = cmykSoftProof
                                    ),
                                    output = bos
                                )
                            }
                            saveFileToGallery(context, exportFile, pageFileName, ext, mime)
                        } else {
                            val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                            try {
                                val canvas = Canvas(bitmap)
                                if (format == "JPG") {
                                    canvas.drawColor(android.graphics.Color.WHITE)
                                }
                                canvas.scale(scale, scale)
                                val pageBg = if (transparentBg && format != "JPG") ArtboardBackgroundType.TRANSPARENT else page.backgroundType
                                drawingEngine.drawArtboardBackground(
                                    canvas = canvas,
                                    width = page.width,
                                    height = page.height,
                                    bgType = pageBg,
                                    color = page.backgroundColor,
                                    colorEnd = page.backgroundColorEnd,
                                    gradientAngle = page.gradientAngle,
                                    imageUri = page.backgroundImageUri,
                                    drawCheckerboard = false
                                )
                                drawingEngine.render(canvas, page.layers, emptySet(), scale, ToolType.SELECT)

                                saveToGallery(context, bitmap, pageFileName, format, quality, ext, mime)

                                FileOutputStream(exportFile).use { fos ->
                                    compressBitmapToFormat(bitmap, format, quality, fos)
                                }
                            } finally {
                                if (!bitmap.isRecycled) bitmap.recycle()
                            }
                        }
                        if (firstFile == null) firstFile = exportFile
                    }
                    firstFile!!
                }
            }
            "GIF" -> {
                val drawingEngine = VectorDrawingEngine(context)
                val gifPages = if (artboards.size > 1) artboards else pagesToExport
                val maxDim = 640f
                val baseW = gifPages.first().width.coerceAtLeast(1f)
                val baseH = gifPages.first().height.coerceAtLeast(1f)
                val gifScale = (maxDim / maxOf(baseW, baseH)).coerceAtMost(1f)
                val outW = (baseW * gifScale).roundToInt().coerceAtLeast(16)
                val outH = (baseH * gifScale).roundToInt().coerceAtLeast(16)
                val frames = ArrayList<Bitmap>(gifPages.size)
                val gifBytes = try {
                    for (page in gifPages) {
                        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                        val c = Canvas(bmp)
                        c.drawColor(android.graphics.Color.WHITE)
                        c.scale(outW / page.width.coerceAtLeast(1f), outH / page.height.coerceAtLeast(1f))
                        drawingEngine.drawArtboardBackground(
                            canvas = c,
                            width = page.width,
                            height = page.height,
                            bgType = if (page.backgroundType == ArtboardBackgroundType.TRANSPARENT) ArtboardBackgroundType.SOLID else page.backgroundType,
                            color = page.backgroundColor,
                            colorEnd = page.backgroundColorEnd,
                            gradientAngle = page.gradientAngle,
                            imageUri = page.backgroundImageUri,
                            drawCheckerboard = false
                        )
                        drawingEngine.render(c, page.layers, emptySet(), gifScale, ToolType.SELECT)
                        frames.add(bmp)
                    }
                    val frameDelays = if (artboards.size > 1) {
                        gifPages.map { it.frameDurationMs.coerceIn(50, 3000) }
                    } else {
                        listOf(gifFrameDelayMs)
                    }
                    OfflineGifEncoder.encodeWithFrameDelays(
                        frames = frames,
                        frameDelaysMs = frameDelays,
                        loopForever = gifLoopForever,
                        crossFadeSteps = gifCrossFadeSteps
                    )
                } finally {
                    frames.forEach { if (!it.isRecycled) it.recycle() }
                }
                val exportFile = File(cacheDir, "$finalFileName.gif")
                FileOutputStream(exportFile).use { it.write(gifBytes) }
                saveFileToDownloads(context, gifBytes, "image/gif", "$finalFileName.gif")
                exportFile
            }
            "PDF" -> {
                val doc = PdfDocument()
                val drawingEngine = VectorDrawingEngine(context, isHighResExportPass = true)
                val markMargin = if (pdfCropMarks) 28f else 0f
                val bleed = if (pdfCropMarks) pdfBleedPx.coerceIn(0f, 36f) else 0f
                val pad = markMargin + bleed
                pagesToExport.forEachIndexed { pageIdx, page ->
                    val pageW = (page.width + pad * 2f).toInt().coerceAtLeast(1)
                    val pageH = (page.height + pad * 2f).toInt().coerceAtLeast(1)
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageIdx + 1).create()
                    val pdfPage = doc.startPage(pageInfo)
                    val canvas = pdfPage.canvas
                    val pageBg = if (transparentBg) ArtboardBackgroundType.TRANSPARENT else page.backgroundType

                    canvas.save()
                    if (pdfCropMarks && bleed > 0f && pageBg != ArtboardBackgroundType.TRANSPARENT) {
                        // Extend background into print bleed box
                        canvas.save()
                        canvas.translate(markMargin, markMargin)
                        drawingEngine.drawArtboardBackground(
                            canvas = canvas,
                            width = page.width + bleed * 2f,
                            height = page.height + bleed * 2f,
                            bgType = pageBg,
                            color = page.backgroundColor,
                            colorEnd = page.backgroundColorEnd,
                            gradientAngle = page.gradientAngle,
                            imageUri = page.backgroundImageUri,
                            drawCheckerboard = false
                        )
                        canvas.restore()
                    }
                    canvas.translate(pad, pad)
                    if (!pdfCropMarks || bleed <= 0f) {
                        drawingEngine.drawArtboardBackground(
                            canvas = canvas,
                            width = page.width,
                            height = page.height,
                            bgType = pageBg,
                            color = page.backgroundColor,
                            colorEnd = page.backgroundColorEnd,
                            gradientAngle = page.gradientAngle,
                            imageUri = page.backgroundImageUri,
                            drawCheckerboard = false
                        )
                    }
                    drawingEngine.render(canvas, page.layers, emptySet(), 1f, ToolType.SELECT)
                    canvas.restore()

                    if (pdfCropMarks) {
                        drawPdfCropMarks(canvas, trimLeft = pad, trimTop = pad, trimRight = pad + page.width, trimBottom = pad + page.height, bleed = bleed)
                    }
                    doc.finishPage(pdfPage)
                }

                val exportFile = File(cacheDir, "$finalFileName.pdf")
                FileOutputStream(exportFile).use { fos ->
                    doc.writeTo(fos)
                }
                doc.close()

                val fileBytes = exportFile.readBytes()
                saveFileToDownloads(context, fileBytes, "application/pdf", "$finalFileName.pdf")

                exportFile
            }
            "PVECT" -> {
                val rawArchive = PvectArchive(
                    formatVersion = 3,
                    projectName = projectName,
                    artboardWidth = w,
                    artboardHeight = h,
                    artboardColor = color,
                    artboardBgType = artboardBgType,
                    artboardColorEnd = artboardColorEnd,
                    artboardGradientAngle = artboardGradientAngle,
                    artboardImageUri = artboardImageUri,
                    horizontalGuides = horizontalGuides,
                    verticalGuides = verticalGuides,
                    layers = layers,
                    artboards = if (artboards.isNotEmpty()) artboards else pagesToExport,
                    activeArtboardIndex = activeArtboardIndex,
                    globalSwatches = globalSwatches,
                    symbols = symbols
                )
                val packedArchive = packPvectWithEmbeddedAssets(context, rawArchive)
                val pvectJson = encodePvectArchive(packedArchive)
                val exportFile = File(cacheDir, "$finalFileName.pvect")
                FileOutputStream(exportFile).use { fos ->
                    fos.write(pvectJson.toByteArray(Charsets.UTF_8))
                }
                saveFileToDownloads(context, pvectJson.toByteArray(Charsets.UTF_8), "application/json", "$finalFileName.pvect")
                exportFile
            }
            "PSD" -> {
                val outW = (w * scale).roundToInt().coerceIn(1, 2048)
                val outH = (h * scale).roundToInt().coerceIn(1, 2048)
                val compBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val psdBytes = try {
                    val compCanvas = Canvas(compBmp)
                    val effScaleX = outW / w.coerceAtLeast(1f)
                    val effScaleY = outH / h.coerceAtLeast(1f)
                    compCanvas.scale(effScaleX, effScaleY)
                    val drawingEngine = VectorDrawingEngine(context, isHighResExportPass = true)
                    drawingEngine.drawArtboardBackground(
                        canvas = compCanvas,
                        width = w,
                        height = h,
                        bgType = if (transparentBg) ArtboardBackgroundType.TRANSPARENT else artboardBgType,
                        color = color,
                        colorEnd = artboardColorEnd,
                        gradientAngle = artboardGradientAngle,
                        imageUri = artboardImageUri,
                        drawCheckerboard = false
                    )
                    drawingEngine.render(compCanvas, layers, emptySet(), maxOf(effScaleX, effScaleY), ToolType.SELECT)
                    LayeredPsdCodec.encodeLayeredPsd(
                        context = context,
                        artboardWidth = w,
                        artboardHeight = h,
                        outputWidth = outW,
                        outputHeight = outH,
                        layers = layers,
                        compositeBitmap = compBmp
                    )
                } finally {
                    if (!compBmp.isRecycled) compBmp.recycle()
                }
                val exportFile = File(cacheDir, "$finalFileName.psd")
                FileOutputStream(exportFile).use { fos -> fos.write(psdBytes) }
                saveFileToDownloads(context, psdBytes, "image/vnd.adobe.photoshop", "$finalFileName.psd")
                exportFile
            }
            else -> {
                if (bundlePagesAsZip && pagesToExport.size > 1) {
                    val zipBytes = buildMultiArtboardZipBytes(
                        context = context,
                        pages = pagesToExport,
                        format = "SVG",
                        scale = 1f,
                        quality = quality,
                        transparentBg = transparentBg,
                        baseFileName = cleanName
                    )
                    val zipFile = File(cacheDir, "${finalFileName}_svg_pages.zip")
                    FileOutputStream(zipFile).use { it.write(zipBytes) }
                    saveFileToDownloads(context, zipBytes, "application/zip", "${finalFileName}_svg_pages.zip")
                    zipFile
                } else {
                    var firstSvgFile: File? = null
                    pagesToExport.forEachIndexed { pageIdx, page ->
                        val svgContent = generateSVGString(
                            context = context,
                            layers = page.layers,
                            w = page.width,
                            h = page.height,
                            bgColor = page.backgroundColor,
                            transparentBg = transparentBg || page.backgroundType == ArtboardBackgroundType.TRANSPARENT,
                            artboardBgType = page.backgroundType,
                            artboardColorEnd = page.backgroundColorEnd,
                            artboardGradientAngle = page.gradientAngle
                        )
                        val pageFileName = if (pagesToExport.size > 1) "${finalFileName}_p${pageIdx + 1}" else finalFileName
                        val exportFile = File(cacheDir, "$pageFileName.svg")
                        FileOutputStream(exportFile).use { fos ->
                            fos.write(svgContent.toByteArray())
                        }
                        saveFileToDownloads(context, svgContent.toByteArray(), "image/svg+xml", "$pageFileName.svg")
                        if (firstSvgFile == null) firstSvgFile = exportFile
                    }
                    firstSvgFile!!
                }
            }
        }

        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, shareFile)

        val isZipOutput = (batchMultiScale && (format == "PNG" || format == "WEBP")) ||
            (bundlePagesAsZip && pagesToExport.size > 1 && format in setOf("PNG", "JPG", "WEBP", "SVG"))

        val mimeType = if (isZipOutput) {
            "application/zip"
        } else {
            when (format) {
                "PNG" -> "image/png"
                "JPG" -> "image/jpeg"
                "WEBP" -> "image/webp"
                "GIF" -> "image/gif"
                "PDF" -> "application/pdf"
                "PSD" -> "image/vnd.adobe.photoshop"
                "PVECT" -> "application/json"
                else -> "image/svg+xml"
            }
        }

        if (autoLaunchShareChooser) {
            launchShareChooser(context, contentUri, mimeType)
        }

        val destinationLabel = when {
            batchMultiScale && (format == "PNG" || format == "WEBP") -> "Pictures & Downloads/PixelVectStudio"
            isZipOutput -> "Downloads/PixelVectStudio (ZIP)"
            format == "PNG" || format == "JPG" || format == "WEBP" -> "Pictures/PixelVectStudio"
            else -> "Downloads/PixelVectStudio"
        }
        val resolutionLabel = when {
            batchMultiScale && (format == "PNG" || format == "WEBP") -> "1x, 2x, 3x Bundle"
            bundlePagesAsZip && pagesToExport.size > 1 -> "${pagesToExport.size} Pages ZIP Bundle"
            format == "SVG" || format == "PDF" -> if (pagesToExport.size > 1) "${pagesToExport.size} Vector Pages" else "Scalable Vector"
            format == "PSD" -> "Layered Photoshop (${layers.count { !it.isGroup }} layers)"
            format == "PVECT" -> "Editable Project v3"
            format == "GIF" -> if (artboards.size > 1) "${artboards.size} Animated Frames" else "Animated GIF"
            else -> "${(w * scale).roundToInt()} × ${(h * scale).roundToInt()} px"
        }

        ExportOutcome(
            success = true,
            format = if (format == "PVECT") ".pvect v3" else format,
            fileName = shareFile.name,
            destinationLabel = destinationLabel,
            resolutionLabel = resolutionLabel,
            shareUri = contentUri,
            mimeType = mimeType
        )
    } catch (e: Exception) {
        e.printStackTrace()
        ExportOutcome(success = false)
    }
}

fun estimateExportFileSizeLabel(
    widthPx: Int,
    heightPx: Int,
    format: String,
    quality: Int
): String {
    val pixels = widthPx.toLong().coerceAtLeast(1L) * heightPx.toLong().coerceAtLeast(1L)
    val qNorm = ((quality.coerceIn(50, 100) - 50) / 50.0)
    val bytesPerPixel = when (format.uppercase()) {
        "JPG", "JPEG" -> 0.14 + 0.58 * (qNorm * qNorm)
        "WEBP" -> 0.09 + 0.36 * (qNorm * qNorm)
        else -> 0.85
    }
    val estBytes = (pixels * bytesPerPixel).toLong().coerceAtLeast(4096L)
    return if (estBytes >= 1024L * 1024L) {
        String.format("~%.1f MB", estBytes / (1024.0 * 1024.0))
    } else {
        "~${(estBytes / 1024L).coerceAtLeast(1L)} KB"
    }
}

fun compressBitmapToFormat(
    bitmap: Bitmap,
    format: String,
    quality: Int,
    out: OutputStream
): Boolean {
    val q = quality.coerceIn(50, 100)
    return when (format.uppercase()) {
        "JPG", "JPEG" -> bitmap.compress(Bitmap.CompressFormat.JPEG, q, out)
        "WEBP" -> {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                val fmt = if (q >= 100) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
                bitmap.compress(fmt, q, out)
            } else {
                @Suppress("DEPRECATION")
                bitmap.compress(Bitmap.CompressFormat.WEBP, q, out)
            }
        }
        else -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
}

private fun saveToGallery(
    context: Context,
    bitmap: Bitmap,
    fileName: String,
    format: String = "PNG",
    quality: Int = 100,
    ext: String = "png",
    mimeType: String = "image/png"
): Uri? {
    val resolver = context.contentResolver
    val imageDetails = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.$ext")
        put(MediaStore.Images.Media.MIME_TYPE, mimeType)
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PixelVectStudio")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }

    val imageUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageDetails)
    if (imageUri != null) {
        try {
            val outputStream: OutputStream? = resolver.openOutputStream(imageUri)
            if (outputStream != null) {
                compressBitmapToFormat(bitmap, format, quality, outputStream)
                outputStream.flush()
                outputStream.close()
            }
            imageDetails.clear()
            imageDetails.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(imageUri, imageDetails, null, null)
            return imageUri
        } catch (e: Exception) {
            e.printStackTrace()
            resolver.delete(imageUri, null, null)
        }
    }
    return null
}

private fun saveFileToGallery(
    context: Context,
    sourceFile: File,
    fileName: String,
    ext: String = "png",
    mimeType: String = "image/png"
): Uri? {
    val resolver = context.contentResolver
    val imageDetails = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.$ext")
        put(MediaStore.Images.Media.MIME_TYPE, mimeType)
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PixelVectStudio")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val imageUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageDetails) ?: return null
    return try {
        resolver.openOutputStream(imageUri)?.use { os ->
            sourceFile.inputStream().use { input -> input.copyTo(os) }
            os.flush()
        }
        imageDetails.clear()
        imageDetails.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(imageUri, imageDetails, null, null)
        imageUri
    } catch (e: Exception) {
        e.printStackTrace()
        resolver.delete(imageUri, null, null)
        null
    }
}

internal fun saveFileToDownloads(context: Context, fileBytes: ByteArray, mimeType: String, fileName: String): Uri? {
    val resolver = context.contentResolver
    val contentValues = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, mimeType)
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PixelVectStudio")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }

    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
    if (uri != null) {
        try {
            resolver.openOutputStream(uri)?.use { os ->
                os.write(fileBytes)
                os.flush()
            }
            contentValues.clear()
            contentValues.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, contentValues, null, null)
            return uri
        } catch (e: Exception) {
            e.printStackTrace()
            resolver.delete(uri, null, null)
        }
    }
    return null
}

internal fun generateSVGString(
    context: Context,
    layers: List<DesignLayer>,
    w: Float,
    h: Float,
    bgColor: Int,
    transparentBg: Boolean,
    artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    artboardGradientAngle: Float = 135f
): String {
    val sb = java.lang.StringBuilder()
    val defsSb = java.lang.StringBuilder()

    if (!transparentBg && artboardBgType == ArtboardBackgroundType.GRADIENT) {
        val startHex = String.format("#%06X", 0xFFFFFF and bgColor)
        val endHex = String.format("#%06X", 0xFFFFFF and artboardColorEnd)
        val rad = Math.toRadians(artboardGradientAngle.toDouble())
        val x1 = (50.0 - 50.0 * Math.cos(rad)).coerceIn(0.0, 100.0)
        val y1 = (50.0 - 50.0 * Math.sin(rad)).coerceIn(0.0, 100.0)
        val x2 = (50.0 + 50.0 * Math.cos(rad)).coerceIn(0.0, 100.0)
        val y2 = (50.0 + 50.0 * Math.sin(rad)).coerceIn(0.0, 100.0)
        defsSb.append("    <linearGradient id=\"artboard_bg_grad\" x1=\"${String.format("%.1f", x1)}%\" y1=\"${String.format("%.1f", y1)}%\" x2=\"${String.format("%.1f", x2)}%\" y2=\"${String.format("%.1f", y2)}%\">\n")
        defsSb.append("      <stop offset=\"0%\" stop-color=\"$startHex\" />\n")
        defsSb.append("      <stop offset=\"100%\" stop-color=\"$endHex\" />\n")
        defsSb.append("    </linearGradient>\n")
    }

    // Pre-build <defs> for Linear, Radial, and Sweep (fallback linear) multi-stop gradients across all visible layers
    val gradIds = mutableMapOf<String, String>()
    layers.forEachIndexed { idx, layer ->
        if (!layer.visible) return@forEachIndexed
        if (layer.freeformGradientEnabled && layer.freeformPins.isNotEmpty()) {
            val fgId = "freeform_${idx}_${layer.id.take(6).replace(Regex("[^a-zA-Z0-9_]"), "")}"
            gradIds[layer.id] = fgId
            defsSb.append(buildSvgFreeformPatternDef(fgId, layer.freeformPins, layer.width, layer.height))
        } else if (layer.fillType == FillType.LINEAR_GRADIENT ||
            layer.fillType == FillType.RADIAL_GRADIENT ||
            layer.fillType == FillType.SWEEP_GRADIENT
        ) {
            val gid = "grad_${idx}_${layer.id.take(6).replace(Regex("[^a-zA-Z0-9_]"), "")}"
            gradIds[layer.id] = gid
            val expandedStops = expandGradientStopsWithMidpoints(effectiveGradientStops(layer))
            if (layer.fillType == FillType.RADIAL_GRADIENT) {
                val cxPct = String.format("%.1f", layer.gradientCenterX.coerceIn(0f, 1f) * 100f)
                val cyPct = String.format("%.1f", layer.gradientCenterY.coerceIn(0f, 1f) * 100f)
                val rPct = String.format("%.1f", layer.gradientRadiusScale.coerceIn(0.15f, 1.6f) * 100f)
                defsSb.append("    <radialGradient id=\"$gid\" cx=\"$cxPct%\" cy=\"$cyPct%\" r=\"$rPct%\">\n")
                expandedStops.forEach { (offset, col) ->
                    val hex = String.format("#%06X", 0xFFFFFF and col)
                    val op = ((col ushr 24) and 0xFF) / 255f
                    val pct = String.format("%.1f", offset.coerceIn(0f, 1f) * 100f)
                    defsSb.append("      <stop offset=\"$pct%\" stop-color=\"$hex\" stop-opacity=\"$op\" />\n")
                }
                defsSb.append("    </radialGradient>\n")
            } else {
                val rad = Math.toRadians(layer.fillGradientAngle.toDouble())
                val x1 = (50.0 - 50.0 * Math.cos(rad)).coerceIn(0.0, 100.0)
                val y1 = (50.0 - 50.0 * Math.sin(rad)).coerceIn(0.0, 100.0)
                val x2 = (50.0 + 50.0 * Math.cos(rad)).coerceIn(0.0, 100.0)
                val y2 = (50.0 + 50.0 * Math.sin(rad)).coerceIn(0.0, 100.0)
                defsSb.append("    <linearGradient id=\"$gid\" x1=\"${String.format("%.1f", x1)}%\" y1=\"${String.format("%.1f", y1)}%\" x2=\"${String.format("%.1f", x2)}%\" y2=\"${String.format("%.1f", y2)}%\">\n")
                expandedStops.forEach { (offset, col) ->
                    val hex = String.format("#%06X", 0xFFFFFF and col)
                    val op = ((col ushr 24) and 0xFF) / 255f
                    val pct = String.format("%.1f", offset.coerceIn(0f, 1f) * 100f)
                    defsSb.append("      <stop offset=\"$pct%\" stop-color=\"$hex\" stop-opacity=\"$op\" />\n")
                }
                defsSb.append("    </linearGradient>\n")
            }
        } else if (layer.fillType == FillType.PATTERN) {
            val pat = layer.patternFill ?: PatternFillData(foregroundColor = layer.fillColor)
            val pid = "pat_${idx}_${layer.id.take(6).replace(Regex("[^a-zA-Z0-9_]"), "")}"
            gradIds[layer.id] = pid
            defsSb.append(buildSvgPatternDef(pid, pat))
        } else if (layer.fillType == FillType.MESH_GRADIENT) {
            val mesh = layer.meshGradient ?: MeshGradientData()
            val mid = "mesh_${idx}_${layer.id.take(6).replace(Regex("[^a-zA-Z0-9_]"), "")}"
            gradIds[layer.id] = mid
            defsSb.append(buildSvgMeshPatternDef(mid, mesh, layer.width, layer.height))
        }
        if (layer.customPatternEnabled) {
            val tileData = com.example.ui.canvas.CustomBrushAndPatternEngine.renderSuperTileDataUri(
                context = context,
                layout = layer.customPatternLayout,
                tileLayers = com.example.data.model.decodePatternTileLayersJson(layer.customPatternTileLayersJson),
                tileWidth = layer.customPatternTileWidth,
                tileHeight = layer.customPatternTileHeight,
                spacingX = layer.customPatternSpacingX,
                spacingY = layer.customPatternSpacingY,
                backgroundColor = layer.customPatternBackgroundColor
            )
            if (tileData != null) {
                val cpatId = "cpat_${idx}_${layer.id.take(6).replace(Regex("[^a-zA-Z0-9_]"), "")}"
                val (dataUri, tw, th) = tileData
                val pScale = layer.customPatternScale.coerceIn(0.25f, 3.5f)
                val pRot = layer.customPatternRotation
                val pTransform = "scale($pScale) rotate($pRot)"
                gradIds[layer.id] = cpatId
                defsSb.append("    <pattern id=\"$cpatId\" patternUnits=\"userSpaceOnUse\" width=\"$tw\" height=\"$th\" patternTransform=\"$pTransform\">\n")
                defsSb.append("      <image href=\"$dataUri\" width=\"$tw\" height=\"$th\" opacity=\"${layer.customPatternOpacity}\" preserveAspectRatio=\"none\" />\n")
                defsSb.append("    </pattern>\n")
            }
        }
    }

    // Pre-build <defs> path curves for Type on a Path AND PixelLab Curved Text layers
    val textPathIds = mutableMapOf<String, String>()
    val filterIds = mutableMapOf<String, String>()
    val bezierClipIds = mutableMapOf<String, String>()
    val bezierInvMaskIds = mutableMapOf<String, String>()
    var hasReflectionMask = false

    layers.forEachIndexed { idx, layer ->
        if (!layer.visible) return@forEachIndexed
        val safeKey = "${idx}_${layer.id.take(6).replace(Regex("[^a-zA-Z0-9_]"), "")}"

        // 1. Type on a Path + PixelLab Curved Text (<textPath>)
        if (layer.type == LayerType.TEXT) {
            val hasPathText = layer.textPathPreset != TextPathPreset.NONE || !layer.textPathLayerId.isNullOrEmpty()
            val hasCurveText = kotlin.math.abs(layer.curveValue) > 0.5f
            if (hasPathText || hasCurveText) {
                val pid = "tpath_$safeKey"
                val boundPathLayer = layer.textPathLayerId?.let { id -> layers.find { it.id == id } }
                val dStr = when {
                    boundPathLayer != null && boundPathLayer.pathNodes.size >= 2 -> buildSvgPathFromNodes(
                        nodes = boundPathLayer.pathNodes,
                        closed = boundPathLayer.pathClosed,
                        offsetX = boundPathLayer.x - layer.x,
                        offsetY = boundPathLayer.y - layer.y
                    )
                    layer.textPathPreset != TextPathPreset.NONE -> buildSvgPresetTextPath(layer.textPathPreset, layer.width, layer.height)
                    else -> buildSvgCurvedTextArcPath(layer.width, layer.height, layer.curveValue)
                }
                if (dStr.isNotEmpty()) {
                    textPathIds[layer.id] = pid
                    defsSb.append("    <path id=\"$pid\" d=\"$dStr\" />\n")
                }
            }
        }

        // 2. SVG <filter> (Gaussian Blur, Drop Shadow, Inner Shadow, Inner Glow, Satin Sheen, Emboss, + Color Grading / Adjustments / Creative Filters)
        val hasBlur = layer.gaussianBlurRadius > 0.5f
        val hasShadow = layer.shadowEnabled
        val hasInnerShadow = layer.innerShadowEnabled
        val hasInnerGlow = layer.innerGlowEnabled && layer.innerGlowOpacity > 0.01f
        val hasSatin = layer.satinEnabled && layer.satinOpacity > 0.01f
        val hasEmboss = layer.embossEnabled
        val colorGradingSvg = com.example.ui.canvas.ColorGradingEngine.buildSvgColorFilterPrimitives(layer)
        val hasColorGrading = colorGradingSvg.isNotEmpty()
        if (hasBlur || hasShadow || hasInnerShadow || hasInnerGlow || hasSatin || hasEmboss || hasColorGrading) {
            val fid = "fx_$safeKey"
            filterIds[layer.id] = fid
            defsSb.append("    <filter id=\"$fid\" x=\"-45%\" y=\"-45%\" width=\"190%\" height=\"190%\">\n")
            var lastResult = "SourceGraphic"
            if (hasColorGrading) {
                defsSb.append(colorGradingSvg)
                // Wrap into a named output via identity feOffset so downstream filters chain cleanly
                defsSb.append("      <feOffset dx=\"0\" dy=\"0\" result=\"graded\" />\n")
                lastResult = "graded"
            }
            if (hasBlur) {
                val stdDev = (layer.gaussianBlurRadius * 0.55f).coerceIn(0.5f, 30f)
                defsSb.append("      <feGaussianBlur in=\"$lastResult\" stdDeviation=\"$stdDev\" result=\"blurred\" />\n")
                lastResult = "blurred"
            }
            if (hasShadow) {
                val shHex = String.format("#%06X", 0xFFFFFF and layer.shadowColor)
                val shOp = ((layer.shadowColor ushr 24) and 0xFF) / 255f
                val dx = if (layer.shadowOuterGlow) 0f else layer.shadowOffsetX
                val dy = if (layer.shadowOuterGlow) 0f else layer.shadowOffsetY
                val dev = (layer.shadowBlur * 0.5f).coerceIn(0.5f, 32f)
                defsSb.append("      <feDropShadow in=\"$lastResult\" dx=\"$dx\" dy=\"$dy\" stdDeviation=\"$dev\" flood-color=\"$shHex\" flood-opacity=\"$shOp\" result=\"shadowed\" />\n")
                lastResult = "shadowed"
            }
            if (hasInnerShadow) {
                val isHex = String.format("#%06X", 0xFFFFFF and layer.innerShadowColor)
                val isOp = ((layer.innerShadowColor ushr 24) and 0xFF) / 255f
                val dev = (layer.innerShadowBlur * 0.5f).coerceIn(0.5f, 24f)
                defsSb.append("      <feOffset dx=\"${layer.innerShadowOffsetX}\" dy=\"${layer.innerShadowOffsetY}\" in=\"SourceAlpha\" result=\"isOff\" />\n")
                defsSb.append("      <feGaussianBlur stdDeviation=\"$dev\" in=\"isOff\" result=\"isBlur\" />\n")
                defsSb.append("      <feComposite operator=\"out\" in=\"SourceAlpha\" in2=\"isBlur\" result=\"isCut\" />\n")
                defsSb.append("      <feFlood flood-color=\"$isHex\" flood-opacity=\"$isOp\" result=\"isCol\" />\n")
                defsSb.append("      <feComposite operator=\"in\" in=\"isCol\" in2=\"isCut\" result=\"isFinal\" />\n")
                defsSb.append("      <feComposite operator=\"over\" in=\"isFinal\" in2=\"$lastResult\" result=\"withInnerShadow\" />\n")
                lastResult = "withInnerShadow"
            }
            if (hasInnerGlow) {
                val igHex = String.format("#%06X", 0xFFFFFF and layer.innerGlowColor)
                val igOp = layer.innerGlowOpacity.coerceIn(0.02f, 1f)
                val dev = (layer.innerGlowRadius * (1f - layer.innerGlowChoke * 0.45f) * 0.55f).coerceIn(0.6f, 28f)
                defsSb.append("      <feGaussianBlur stdDeviation=\"$dev\" in=\"SourceAlpha\" result=\"igBlur\" />\n")
                defsSb.append("      <feComposite operator=\"out\" in=\"SourceAlpha\" in2=\"igBlur\" result=\"igEdge\" />\n")
                defsSb.append("      <feFlood flood-color=\"$igHex\" flood-opacity=\"$igOp\" result=\"igCol\" />\n")
                defsSb.append("      <feComposite operator=\"in\" in=\"igCol\" in2=\"igEdge\" result=\"igFinal\" />\n")
                defsSb.append("      <feComposite operator=\"over\" in=\"igFinal\" in2=\"$lastResult\" result=\"withInnerGlow\" />\n")
                lastResult = "withInnerGlow"
            }
            if (hasSatin) {
                val satHex = String.format("#%06X", 0xFFFFFF and layer.satinColor)
                val satOp = layer.satinOpacity.coerceIn(0.02f, 1f)
                val rad = Math.toRadians(layer.satinAngle.toDouble())
                val dx = (layer.satinDistance * kotlin.math.cos(rad)).toFloat()
                val dy = (layer.satinDistance * kotlin.math.sin(rad)).toFloat()
                val dev = (layer.satinBlur * 0.5f).coerceIn(0.8f, 24f)
                val opMode = if (layer.satinInvert) "out" else "xor"
                defsSb.append("      <feOffset dx=\"$dx\" dy=\"$dy\" in=\"SourceAlpha\" result=\"satOff1\" />\n")
                defsSb.append("      <feOffset dx=\"${-dx}\" dy=\"${-dy}\" in=\"SourceAlpha\" result=\"satOff2\" />\n")
                defsSb.append("      <feComposite operator=\"$opMode\" in=\"satOff1\" in2=\"satOff2\" result=\"satWave\" />\n")
                defsSb.append("      <feGaussianBlur stdDeviation=\"$dev\" in=\"satWave\" result=\"satBlur\" />\n")
                defsSb.append("      <feComposite operator=\"in\" in=\"satBlur\" in2=\"SourceAlpha\" result=\"satClipped\" />\n")
                defsSb.append("      <feFlood flood-color=\"$satHex\" flood-opacity=\"$satOp\" result=\"satCol\" />\n")
                defsSb.append("      <feComposite operator=\"in\" in=\"satCol\" in2=\"satClipped\" result=\"satFinal\" />\n")
                defsSb.append("      <feComposite operator=\"over\" in=\"satFinal\" in2=\"$lastResult\" result=\"withSatin\" />\n")
                lastResult = "withSatin"
            }
            if (hasEmboss) {
                val az = layer.embossAngle.toInt()
                val surf = (layer.embossBevel * 0.55f).coerceIn(1f, 16f)
                val intensityNorm = (layer.embossIntensity / 100f).coerceIn(0.05f, 1f)
                val specNorm = (layer.embossSpecular / 100f).coerceIn(0.05f, 1f)
                val blurStd = (layer.embossBevel * 0.42f).coerceIn(1.0f, 12f)
                defsSb.append("      <feGaussianBlur in=\"SourceAlpha\" stdDeviation=\"$blurStd\" result=\"embBlur\" />\n")
                defsSb.append("      <feDiffuseLighting in=\"embBlur\" surfaceScale=\"${surf * 0.65f}\" diffuseConstant=\"${(intensityNorm * 0.9f).coerceIn(0.15f, 1.2f)}\" lighting-color=\"#FFFFFF\" result=\"embDiff\">\n")
                defsSb.append("        <feDistantLight azimuth=\"$az\" elevation=\"48\" />\n")
                defsSb.append("      </feDiffuseLighting>\n")
                defsSb.append("      <feSpecularLighting in=\"embBlur\" surfaceScale=\"$surf\" specularConstant=\"${(specNorm * 1.15f).coerceIn(0.1f, 1.5f)}\" specularExponent=\"20\" lighting-color=\"#FFFFFF\" result=\"embLight\">\n")
                defsSb.append("        <feDistantLight azimuth=\"$az\" elevation=\"44\" />\n")
                defsSb.append("      </feSpecularLighting>\n")
                defsSb.append("      <feComposite in=\"embDiff\" in2=\"embLight\" operator=\"arithmetic\" k1=\"0\" k2=\"0.55\" k3=\"0.85\" k4=\"0\" result=\"embComb\" />\n")
                defsSb.append("      <feComposite in=\"embComb\" in2=\"SourceAlpha\" operator=\"in\" result=\"embClip\" />\n")
                defsSb.append("      <feComposite in=\"$lastResult\" in2=\"embClip\" operator=\"arithmetic\" k1=\"0\" k2=\"1\" k3=\"${(intensityNorm * 0.65f).coerceIn(0.15f, 0.85f)}\" k4=\"0\" />\n")
            }
            defsSb.append("    </filter>\n")
        }

        // 3. Bezier In / Out Polygon Mask + Soft-Brush Layer Mask (<mask id="brushmask_...">)
        if (layer.bezierMaskEnabled && layer.bezierMaskNodes.size >= 3) {
            val maskD = buildSvgPathFromNodes(layer.bezierMaskNodes, closed = true)
            if (maskD.isNotEmpty()) {
                if (layer.bezierMaskInvert) {
                    val cid = "bclip_$safeKey"
                    bezierClipIds[layer.id] = cid
                    defsSb.append("    <clipPath id=\"$cid\"><path d=\"$maskD\" /></clipPath>\n")
                } else {
                    val mid = "bmask_$safeKey"
                    bezierInvMaskIds[layer.id] = mid
                    defsSb.append("    <mask id=\"$mid\">\n")
                    defsSb.append("      <rect x=\"-200\" y=\"-200\" width=\"${layer.width + 400f}\" height=\"${layer.height + 400f}\" fill=\"#FFFFFF\" />\n")
                    defsSb.append("      <path d=\"$maskD\" fill=\"#000000\" />\n")
                    defsSb.append("    </mask>\n")
                }
            }
        } else if (layer.maskEnabled && layer.eraserPaths.isNotEmpty()) {
            val mid = "brushmask_$safeKey"
            bezierInvMaskIds[layer.id] = mid
            val baseFill = if (layer.maskInverted) "#000000" else "#FFFFFF"
            defsSb.append("    <mask id=\"$mid\">\n")
            defsSb.append("      <rect x=\"-200\" y=\"-200\" width=\"${layer.width + 400f}\" height=\"${layer.height + 400f}\" fill=\"$baseFill\" />\n")
            layer.eraserPaths.forEach { stroke ->
                if (stroke.points.size >= 2) {
                    val dPath = stroke.points.mapIndexed { sIdx, pt ->
                        "${if (sIdx == 0) "M" else "L"} ${pt.first} ${pt.second}"
                    }.joinToString(" ")
                    val strokeColor = if (stroke.isRestore != layer.maskInverted) "#FFFFFF" else "#000000"
                    defsSb.append("      <path d=\"$dPath\" fill=\"none\" stroke=\"$strokeColor\" stroke-width=\"${stroke.width}\" stroke-linecap=\"round\" stroke-linejoin=\"round\" />\n")
                }
            }
            defsSb.append("    </mask>\n")
        }

        // 3.5 Image Crop / Circular Crop (<clipPath>)
        if (layer.type == LayerType.IMAGE && (layer.cropLeft > 0.001f || layer.cropTop > 0.001f || layer.cropRight < 0.999f || layer.cropBottom < 0.999f || layer.cornerRadius > 0.5f)) {
            val cid = "imgcrop_$safeKey"
            val cx = layer.cropLeft * layer.width
            val cy = layer.cropTop * layer.height
            val cw = ((layer.cropRight - layer.cropLeft) * layer.width).coerceAtLeast(1f)
            val ch = ((layer.cropBottom - layer.cropTop) * layer.height).coerceAtLeast(1f)
            val rx = layer.cornerRadius.coerceIn(0f, minOf(cw, ch) * 0.5f)
            defsSb.append("    <clipPath id=\"$cid\"><rect x=\"$cx\" y=\"$cy\" width=\"$cw\" height=\"$ch\" rx=\"$rx\" ry=\"$rx\" /></clipPath>\n")
        }

        if (layer.reflectionEnabled && layer.reflectionOpacity > 0.01f) {
            hasReflectionMask = true
        }
    }

    if (hasReflectionMask) {
        defsSb.append("    <linearGradient id=\"pixelvect_refl_grad\" x1=\"0%\" y1=\"0%\" x2=\"0%\" y2=\"100%\">\n")
        defsSb.append("      <stop offset=\"0%\" stop-color=\"#FFFFFF\" stop-opacity=\"0.85\" />\n")
        defsSb.append("      <stop offset=\"65%\" stop-color=\"#FFFFFF\" stop-opacity=\"0.12\" />\n")
        defsSb.append("      <stop offset=\"100%\" stop-color=\"#FFFFFF\" stop-opacity=\"0\" />\n")
        defsSb.append("    </linearGradient>\n")
        defsSb.append("    <mask id=\"pixelvect_refl_mask\"><rect x=\"0\" y=\"0\" width=\"100%\" height=\"100%\" fill=\"url(#pixelvect_refl_grad)\" /></mask>\n")
    }

    sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
    sb.append("<svg width=\"$w\" height=\"$h\" viewBox=\"0 0 $w $h\" xmlns=\"http://www.w3.org/2000/svg\">\n")
    if (defsSb.isNotEmpty()) {
        sb.append("  <defs>\n")
        sb.append(defsSb)
        sb.append("  </defs>\n")
    }
    if (!transparentBg) {
        if (artboardBgType == ArtboardBackgroundType.GRADIENT) {
            sb.append("  <rect width=\"$w\" height=\"$h\" fill=\"url(#artboard_bg_grad)\" />\n")
        } else {
            val bgHex = String.format("#%06X", 0xFFFFFF and bgColor)
            sb.append("  <rect width=\"$w\" height=\"$h\" fill=\"$bgHex\" />\n")
        }
    }

    fun buildTransform(layer: DesignLayer): String {
        val px = layer.width * layer.pivotX
        val py = layer.height * layer.pivotY
        return if (layer.scaleX == 1f && layer.scaleY == 1f) {
            "translate(${layer.x}, ${layer.y}) rotate(${layer.rotation}, $px, $py)"
        } else {
            "translate(${layer.x + px}, ${layer.y + py}) rotate(${layer.rotation}) scale(${layer.scaleX}, ${layer.scaleY}) translate(${-px}, ${-py})"
        }
    }

    fun emitLayer(layer: DesignLayer, indent: String) {
        if (!layer.visible) return
        val transMatrixStr = buildTransform(layer)

        if (layer.isGroup || layer.type == LayerType.GROUP) {
            val children = layers.filter { it.groupId == layer.id && it.visible }
            val blendStyle = svgBlendModeStyle(layer.blendMode)
            if (layer.liveBooleanOp != LiveBooleanOperation.NONE && children.isNotEmpty()) {
                val compoundPath = com.example.ui.canvas.PuppetWarpAndMockupStudioEngine.computeLiveBooleanGroupPath(
                    groupLayer = layer,
                    allLayers = layers,
                    buildLayerLocalPath = { child ->
                        IllustratorGeometryEngine.buildUnifiedWarpedLocalPath(child)
                    }
                )
                if (compoundPath != null && !compoundPath.isEmpty) {
                    val styleChild = children.lastOrNull() ?: layer
                    val cFillAlpha = ((styleChild.fillColor ushr 24) and 0xFF) / 255f
                    val cFillAttr = when {
                        !styleChild.fillEnabled || cFillAlpha <= 0.001f -> "none"
                        gradIds.containsKey(styleChild.id) -> "url(#${gradIds[styleChild.id]})"
                        else -> String.format("#%06X", 0xFFFFFF and styleChild.fillColor)
                    }
                    val cStrokeAlpha = ((styleChild.strokeColor ushr 24) and 0xFF) / 255f
                    val cStrokePart = if (styleChild.strokeWidth <= 0f || cStrokeAlpha <= 0.001f) {
                        "stroke=\"none\""
                    } else {
                        val sHex = String.format("#%06X", 0xFFFFFF and styleChild.strokeColor)
                        "stroke=\"$sHex\" stroke-width=\"${styleChild.strokeWidth}\" stroke-linecap=\"round\" stroke-linejoin=\"round\""
                    }
                    val compoundD = buildSvgPathFromAndroidPath(compoundPath)
                    val safeLayerId = com.example.data.security.SafeFileUtils.sanitizeSvgId(layer.id)
                    sb.append("$indent<path id=\"$safeLayerId\" d=\"$compoundD\" fill=\"$cFillAttr\" $cStrokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\"$blendStyle />\n")
                    return
                }
            }
            val safeGroupId = com.example.data.security.SafeFileUtils.sanitizeSvgId(layer.id)
            sb.append("$indent<g id=\"$safeGroupId\" transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\"$blendStyle>\n")
            children.forEach { child -> emitLayer(child, "$indent  ") }
            sb.append("$indent</g>\n")
            return
        }

        val fxId = filterIds[layer.id]
        val clipId = bezierClipIds[layer.id]
        val invMaskId = bezierInvMaskIds[layer.id]
        val blendStyle = svgBlendModeStyle(layer.blendMode)
        val needsWrapperGroup = fxId != null || clipId != null || invMaskId != null || blendStyle.isNotEmpty()
        val innerIndent = if (needsWrapperGroup) "$indent  " else indent
        if (needsWrapperGroup) {
            val fxAttr = if (fxId != null) " filter=\"url(#$fxId)\"" else ""
            val clipAttr = if (clipId != null) " clip-path=\"url(#$clipId)\"" else ""
            val maskAttr = if (invMaskId != null) " mask=\"url(#$invMaskId)\"" else ""
            sb.append("$indent<g$fxAttr$clipAttr$maskAttr$blendStyle>\n")
        }

        val bodyStartIdx = sb.length

        val fillAlpha = ((layer.fillColor ushr 24) and 0xFF) / 255f
        val fillAttr = when {
            gradIds.containsKey(layer.id) -> "url(#${gradIds[layer.id]})"
            fillAlpha <= 0.001f -> "none"
            else -> String.format("#%06X", 0xFFFFFF and layer.fillColor)
        }
        val strokeAlpha = ((layer.strokeColor ushr 24) and 0xFF) / 255f
        val strokeAttr = if (layer.strokeWidth <= 0f || strokeAlpha <= 0.001f) {
            "none"
        } else {
            String.format("#%06X", 0xFFFFFF and layer.strokeColor)
        }
        val lineCapAttr = when (layer.strokeCap) {
            StrokeCapStyle.BUTT -> "butt"
            StrokeCapStyle.SQUARE -> "square"
            StrokeCapStyle.ROUND -> "round"
        }
        val lineJoinAttr = when (layer.strokeJoin) {
            StrokeJoinStyle.MITER -> "miter"
            StrokeJoinStyle.BEVEL -> "bevel"
            StrokeJoinStyle.ROUND -> "round"
        }
        val dashAttrs = if (layer.strokeDashLength > 0.5f) {
            val gap = layer.strokeDashGap.coerceAtLeast(1f)
            val off = if (layer.strokeDashOffset != 0f) " stroke-dashoffset=\"${layer.strokeDashOffset}\"" else ""
            " stroke-dasharray=\"${layer.strokeDashLength},$gap\"$off"
        } else ""
        val hasActiveVectorBrush = layer.vectorBrushMode != VectorBrushMode.NONE &&
            layer.type != LayerType.IMAGE &&
            layer.type != LayerType.TEXT &&
            layer.type != LayerType.ADJUSTMENT
        val strokePart = if (strokeAttr == "none" || hasActiveVectorBrush) {
            "stroke=\"none\""
        } else {
            "stroke=\"$strokeAttr\" stroke-width=\"${layer.strokeWidth}\" stroke-linecap=\"$lineCapAttr\" stroke-linejoin=\"$lineJoinAttr\"$dashAttrs"
        }
        val outerStrokePart = if (layer.outerStrokeEnabled && layer.outerStrokeWidth > 0f) {
            val outerHex = String.format("#%06X", 0xFFFFFF and layer.outerStrokeColor)
            val totalOuterW = layer.strokeWidth + (layer.outerStrokeWidth + layer.outerStrokeGap) * 2f
            "fill=\"none\" stroke=\"$outerHex\" stroke-width=\"$totalOuterW\" stroke-opacity=\"${layer.outerStrokeOpacity}\" stroke-linecap=\"round\" stroke-linejoin=\"round\""
        } else null

        val hasTrue3DRasterGeometry = layer.is3DEnabled && layer.supportsTrue3D && (
            layer.mode3DType != Pro3DGeometryMode.EXTRUDE ||
                kotlin.math.abs(layer.rotation3dX) > 0.5f ||
                kotlin.math.abs(layer.rotation3dY) > 0.5f ||
                kotlin.math.abs(layer.rotation3dZ) > 0.5f ||
                layer.textSpans.isEmpty()
            )
        val needsHybridRasterFallback =
            (layer.vectorBrushMode != VectorBrushMode.NONE && layer.vectorBrushMotif == VectorBrushMotif.PNG_STAMP) ||
                hasTrue3DRasterGeometry ||
                (layer.type == LayerType.IMAGE && layer.puppetPins.isNotEmpty())

        val hasActiveVectorWarp = layer.type != LayerType.IMAGE &&
            layer.type != LayerType.TEXT &&
            layer.type != LayerType.ADJUSTMENT &&
            (IllustratorGeometryEngine.hasActivePuppetWarp(layer) ||
                IllustratorGeometryEngine.hasActiveQuadPerspective(layer) ||
                (layer.envelopeWarpType != EnvelopeWarpType.NONE &&
                    (kotlin.math.abs(layer.envelopeBend) > 0.005f ||
                        kotlin.math.abs(layer.envelopeDistortH) > 0.005f ||
                        kotlin.math.abs(layer.envelopeDistortV) > 0.005f)))

        when {
            layer.type == LayerType.ADJUSTMENT -> {
                val safeCommentName = com.example.data.security.SafeFileUtils.escapeXmlComment(layer.name)
                sb.append("$indent<!-- Adjustment Layer: $safeCommentName -->\n")
            }
            needsHybridRasterFallback -> {
                val fallbackImgTag = buildHybridSvgLayerRasterImageTag(
                    context = context,
                    layer = layer,
                    allLayers = layers,
                    artboardW = w,
                    artboardH = h,
                    indent = innerIndent
                )
                if (fallbackImgTag != null) {
                    sb.append(fallbackImgTag)
                }
            }
            hasActiveVectorWarp -> {
                val warpedPath = IllustratorGeometryEngine.buildUnifiedWarpedLocalPath(layer)
                val bakedD = buildSvgPathFromAndroidPath(warpedPath)
                if (outerStrokePart != null) {
                    sb.append("$indent<path d=\"$bakedD\" $outerStrokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                }
                val safeWarpId = com.example.data.security.SafeFileUtils.sanitizeSvgId(layer.id)
                sb.append("$indent<path id=\"$safeWarpId\" d=\"$bakedD\" fill=\"$fillAttr\" $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
            }
            layer.type == LayerType.RECTANGLE -> {
                val rx = layer.cornerRadius
                val r = layer.cornerRadius.coerceIn(0f, minOf(layer.width, layer.height) / 2f)
                val style = layer.cornerStyle
                if (r > 0f && style != CornerStyle.NONE) {
                    val pathSb = java.lang.StringBuilder()
                    val lw = layer.width
                    val lh = layer.height
                    pathSb.append("M $r 0 L ${lw - r} 0")
                    when (style) {
                        CornerStyle.ROUNDED -> pathSb.append(" A $r $r 0 0 1 $lw $r")
                        CornerStyle.STRAIGHT -> pathSb.append(" L $lw $r")
                        CornerStyle.CONCAVE -> pathSb.append(" A $r $r 0 0 0 $lw $r")
                        CornerStyle.CUTOUT -> pathSb.append(" L ${lw - r} $r L $lw $r")
                        else -> pathSb.append(" L $lw $r")
                    }
                    pathSb.append(" L $lw ${lh - r}")
                    when (style) {
                        CornerStyle.ROUNDED -> pathSb.append(" A $r $r 0 0 1 ${lw - r} $lh")
                        CornerStyle.STRAIGHT -> pathSb.append(" L ${lw - r} $lh")
                        CornerStyle.CONCAVE -> pathSb.append(" A $r $r 0 0 0 ${lw - r} $lh")
                        CornerStyle.CUTOUT -> pathSb.append(" L ${lw - r} ${lh - r} L ${lw - r} $lh")
                        else -> pathSb.append(" L ${lw - r} $lh")
                    }
                    pathSb.append(" L $r $lh")
                    when (style) {
                        CornerStyle.ROUNDED -> pathSb.append(" A $r $r 0 0 1 0 ${lh - r}")
                        CornerStyle.STRAIGHT -> pathSb.append(" L 0 ${lh - r}")
                        CornerStyle.CONCAVE -> pathSb.append(" A $r $r 0 0 0 0 ${lh - r}")
                        CornerStyle.CUTOUT -> pathSb.append(" L $r ${lh - r} L 0 ${lh - r}")
                        else -> pathSb.append(" L 0 ${lh - r}")
                    }
                    pathSb.append(" L 0 $r")
                    when (style) {
                        CornerStyle.ROUNDED -> pathSb.append(" A $r $r 0 0 1 $r 0")
                        CornerStyle.STRAIGHT -> pathSb.append(" L $r 0")
                        CornerStyle.CONCAVE -> pathSb.append(" A $r $r 0 0 0 $r 0")
                        CornerStyle.CUTOUT -> pathSb.append(" L $r $r L $r 0")
                        else -> pathSb.append(" L $r 0")
                    }
                    pathSb.append(" Z")
                    if (layer.chromaTrailEnabled && layer.chromaTrailDepth > 0.5f) {
                        sb.append("$indent<g transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">\n")
                        for ((dx, dy, hex) in computeChromaTrailSamples(layer)) {
                            sb.append("$indent  <path d=\"$pathSb\" fill=\"$hex\" stroke=\"none\" transform=\"translate($dx, $dy)\" />\n")
                        }
                        sb.append("$indent</g>\n")
                    }
                    if (outerStrokePart != null) {
                        sb.append("$indent<path d=\"$pathSb\" $outerStrokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                    }
                    sb.append("$indent<path d=\"$pathSb\" fill=\"$fillAttr\" $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                } else {
                    if (layer.chromaTrailEnabled && layer.chromaTrailDepth > 0.5f) {
                        sb.append("$indent<g transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">\n")
                        for ((dx, dy, hex) in computeChromaTrailSamples(layer)) {
                            sb.append("$indent  <rect x=\"$dx\" y=\"$dy\" width=\"${layer.width}\" height=\"${layer.height}\" rx=\"$rx\" ry=\"$rx\" fill=\"$hex\" stroke=\"none\" />\n")
                        }
                        sb.append("$indent</g>\n")
                    }
                    if (outerStrokePart != null) {
                        sb.append("$indent<rect width=\"${layer.width}\" height=\"${layer.height}\" rx=\"$rx\" ry=\"$rx\" $outerStrokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                    }
                    sb.append("$indent<rect width=\"${layer.width}\" height=\"${layer.height}\" rx=\"$rx\" ry=\"$rx\" fill=\"$fillAttr\" $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                }
            }
            layer.type == LayerType.CIRCLE -> {
                val cx = layer.width / 2f
                val cy = layer.height / 2f
                if (layer.chromaTrailEnabled && layer.chromaTrailDepth > 0.5f) {
                    sb.append("$indent<g transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">\n")
                    for ((dx, dy, hex) in computeChromaTrailSamples(layer)) {
                        sb.append("$indent  <ellipse cx=\"${cx + dx}\" cy=\"${cy + dy}\" rx=\"$cx\" ry=\"$cy\" fill=\"$hex\" stroke=\"none\" />\n")
                    }
                    sb.append("$indent</g>\n")
                }
                if (outerStrokePart != null) {
                    sb.append("$indent<ellipse cx=\"$cx\" cy=\"$cy\" rx=\"$cx\" ry=\"$cy\" $outerStrokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                }
                sb.append("$indent<ellipse cx=\"$cx\" cy=\"$cy\" rx=\"$cx\" ry=\"$cy\" fill=\"$fillAttr\" $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
            }
            layer.type == LayerType.TEXT -> {
                val align = when (layer.textAlignment) {
                    TextAlignment.LEFT -> "start"
                    TextAlignment.CENTER -> "middle"
                    TextAlignment.RIGHT -> "end"
                }
                val tx = when (layer.textAlignment) {
                    TextAlignment.LEFT -> 0f
                    TextAlignment.CENTER -> layer.width / 2f
                    TextAlignment.RIGHT -> layer.width
                }
                val lines = layer.text.split("\n")
                val lineHeight = layer.textSize * layer.lineSpacing.coerceIn(0.6f, 2.5f)
                val startY = (layer.height / 2f) - ((lines.size - 1) * lineHeight / 2f) + (layer.textSize * 0.35f)
                val fontWeightAttr = if (layer.isBold) " font-weight=\"bold\"" else ""
                val fontStyleAttr = if (layer.isItalic) " font-style=\"italic\"" else ""
                val letterSpacingAttr = if (layer.letterSpacing != 0f) " letter-spacing=\"${layer.letterSpacing}em\"" else ""
                val decorations = buildList {
                    if (layer.isUnderline) add("underline")
                    if (layer.isStrikethrough) add("line-through")
                }
                val decorationAttr = if (decorations.isNotEmpty()) " text-decoration=\"${decorations.joinToString(" ")}\"" else ""
                val escapeXml = { s: String -> com.example.data.security.SafeFileUtils.escapeXml(s) }
                val safeFontName = escapeXml(layer.fontName)
                if (layer.textBgEnabled) {
                    val boxHex = String.format("#%06X", 0xFFFFFF and layer.textBgColor)
                    val boxOp = ((layer.textBgColor ushr 24) and 0xFF) / 255f
                    val bx = -layer.textBgPaddingLeft
                    val by = -layer.textBgPaddingTop
                    val bw = layer.width + layer.textBgPaddingLeft + layer.textBgPaddingRight
                    val bh = layer.height + layer.textBgPaddingTop + layer.textBgPaddingBottom
                    val br = layer.textBgCornerRadius
                    sb.append("$indent<rect x=\"$bx\" y=\"$by\" width=\"$bw\" height=\"$bh\" rx=\"$br\" ry=\"$br\" fill=\"$boxHex\" fill-opacity=\"$boxOp\" transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                }
                val tPathId = textPathIds[layer.id]
                // 3D Extrusion Stepped Vector Copies
                if (layer.is3DEnabled && layer.depth3D > 0.5f && tPathId == null) {
                    val steps = layer.depth3D.toInt().coerceIn(2, 18)
                    val rad = Math.toRadians(layer.extrusionAngle.toDouble())
                    val stepScale = layer.depth3D / steps.toFloat()
                    val extHex = String.format("#%06X", 0xFFFFFF and layer.color3D)
                    sb.append("$innerIndent<g transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">\n")
                    for (s in steps downTo 1) {
                        val dx = (s * stepScale * kotlin.math.cos(rad)).toFloat()
                        val dy = (s * stepScale * kotlin.math.sin(rad)).toFloat()
                        sb.append("$innerIndent  <text x=\"${tx + dx}\" y=\"${startY + dy}\" font-family=\"$safeFontName\" font-size=\"${layer.textSize}\"$fontWeightAttr$fontStyleAttr$letterSpacingAttr text-anchor=\"$align\" fill=\"$extHex\">${escapeXml(lines.firstOrNull().orEmpty())}</text>\n")
                    }
                    sb.append("$innerIndent</g>\n")
                }

                // Chroma Extrude Trail for Text (smooth interpolated or discrete stepped bands)
                if (layer.chromaTrailEnabled && layer.chromaTrailDepth > 0.5f && tPathId == null) {
                    val trailSamples = computeChromaTrailSamples(layer)
                    sb.append("$innerIndent<g transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">\n")
                    for ((dx, dy, hex) in trailSamples) {
                        sb.append("$innerIndent  <text x=\"${tx + dx}\" y=\"${startY + dy}\" font-family=\"$safeFontName\" font-size=\"${layer.textSize}\"$fontWeightAttr$fontStyleAttr$letterSpacingAttr text-anchor=\"$align\" fill=\"$hex\">${escapeXml(lines.firstOrNull().orEmpty())}</text>\n")
                    }
                    sb.append("$innerIndent</g>\n")
                }

                if (tPathId != null) {
                    val startOffPct = if (layer.textPathPreset == TextPathPreset.NONE && layer.textPathLayerId.isNullOrEmpty()) {
                        "50.0"
                    } else {
                        String.format("%.1f", (layer.textPathOffset.coerceIn(0f, 1f) * 100f))
                    }
                    val sideAttr = if (layer.textPathFlipSide) " side=\"right\"" else ""
                    val anchorAttr = if (layer.textPathPreset == TextPathPreset.NONE && layer.textPathLayerId.isNullOrEmpty()) " text-anchor=\"middle\"" else ""
                    sb.append("$innerIndent<text font-family=\"$safeFontName\" font-size=\"${layer.textSize}\"$fontWeightAttr$fontStyleAttr$letterSpacingAttr$decorationAttr$anchorAttr fill=\"$fillAttr\" $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">")
                    sb.append("<textPath href=\"#$tPathId\" startOffset=\"$startOffPct%\"$sideAttr>${escapeXml(layer.text.replace("\n", " "))}</textPath></text>\n")
                } else if (layer.textSpans.isNotEmpty()) {
                    sb.append("$innerIndent<text x=\"$tx\" y=\"$startY\" font-family=\"$safeFontName\" font-size=\"${layer.textSize}\"$fontWeightAttr$fontStyleAttr$letterSpacingAttr$decorationAttr text-anchor=\"$align\" fill=\"$fillAttr\" $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">\n")
                    var globalIdx = 0
                    lines.forEachIndexed { lineIdx, lineText ->
                        val dy = if (lineIdx == 0) "0" else "$lineHeight"
                        sb.append("$innerIndent  <tspan x=\"$tx\" dy=\"$dy\">")
                        var i = 0
                        while (i < lineText.length) {
                            val gPos = globalIdx + i
                            val span = layer.textSpans.lastOrNull { gPos >= it.start && gPos < it.end }
                            var j = i + 1
                            while (j < lineText.length) {
                                val nextSpan = layer.textSpans.lastOrNull { (globalIdx + j) >= it.start && (globalIdx + j) < it.end }
                                if (nextSpan != span) break
                                j++
                            }
                            val chunk = escapeXml(lineText.substring(i, j))
                            if (span == null) {
                                sb.append(chunk)
                            } else {
                                val sFill = span.color?.let { " fill=\"${String.format("#%06X", 0xFFFFFF and it)}\"" } ?: ""
                                val sFont = span.fontName?.let { " font-family=\"${escapeXml(it)}\"" } ?: ""
                                val sBold = span.isBold?.let { if (it) " font-weight=\"bold\"" else " font-weight=\"normal\"" } ?: ""
                                val sItalic = span.isItalic?.let { if (it) " font-style=\"italic\"" else " font-style=\"normal\"" } ?: ""
                                val sDeco = if (span.isUnderline == true) " text-decoration=\"underline\"" else ""
                                sb.append("<tspan$sFill$sFont$sBold$sItalic$sDeco>$chunk</tspan>")
                            }
                            i = j
                        }
                        sb.append("</tspan>\n")
                        globalIdx += lineText.length + 1
                    }
                    sb.append("$innerIndent</text>\n")
                } else if (lines.size <= 1) {
                    sb.append("$innerIndent<text x=\"$tx\" y=\"$startY\" font-family=\"$safeFontName\" font-size=\"${layer.textSize}\"$fontWeightAttr$fontStyleAttr$letterSpacingAttr$decorationAttr text-anchor=\"$align\" fill=\"$fillAttr\" $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">${escapeXml(layer.text)}</text>\n")
                } else {
                    sb.append("$innerIndent<text x=\"$tx\" y=\"$startY\" font-family=\"$safeFontName\" font-size=\"${layer.textSize}\"$fontWeightAttr$fontStyleAttr$letterSpacingAttr$decorationAttr text-anchor=\"$align\" fill=\"$fillAttr\" $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">\n")
                    lines.forEachIndexed { lineIdx, lineText ->
                        val dy = if (lineIdx == 0) "0" else "$lineHeight"
                        sb.append("$innerIndent  <tspan x=\"$tx\" dy=\"$dy\">${escapeXml(lineText)}</tspan>\n")
                    }
                    sb.append("$innerIndent</text>\n")
                }
            }
            layer.type == LayerType.IMAGE -> {
                val base64Str = if (!layer.imageAssetUri.isNullOrEmpty()) {
                    try {
                        val rawRef = layer.imageAssetUri
                        val bytes = if (rawRef.startsWith("/") || rawRef.startsWith("file://", ignoreCase = true)) {
                            com.example.data.security.SafeFileUtils
                                .resolveAllowedLocalAssetFile(context, rawRef)
                                ?.inputStream()
                                ?.use { com.example.data.security.SafeFileUtils.readBytesBounded(it, com.example.data.security.SafeFileUtils.MAX_IMAGE_EMBED_BYTES) }
                        } else {
                            val uri = Uri.parse(rawRef)
                            if (uri.scheme == "content") {
                                context.contentResolver.openInputStream(uri)?.use { stream ->
                                    com.example.data.security.SafeFileUtils.readBytesBounded(stream, com.example.data.security.SafeFileUtils.MAX_IMAGE_EMBED_BYTES)
                                }
                            } else null
                        }
                        if (bytes != null) android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP) else null
                    } catch (_: Exception) {
                        null
                    }
                } else null

                val hasCrop = layer.cropLeft > 0.001f || layer.cropTop > 0.001f || layer.cropRight < 0.999f || layer.cropBottom < 0.999f || layer.cornerRadius > 0.5f
                val safeImgKey = "${layers.indexOf(layer)}_${layer.id.take(6).replace(Regex("[^a-zA-Z0-9_]"), "")}"
                val clipAttr = if (hasCrop) " clip-path=\"url(#imgcrop_$safeImgKey)\"" else ""

                if (base64Str != null) {
                    sb.append("$innerIndent<image width=\"${layer.width}\" height=\"${layer.height}\" href=\"data:image/png;base64,$base64Str\" transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\"$clipAttr />\n")
                } else {
                    sb.append("$innerIndent<rect width=\"${layer.width}\" height=\"${layer.height}\" fill=\"#222533\" $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\"$clipAttr />\n")
                }
            }
            layer.type == LayerType.ISOMETRIC_CUBE -> {
                val lw = layer.width
                val lh = layer.height
                val topPath = "M ${lw / 2f} 0 L 0 ${lh / 4f} L ${lw / 2f} ${lh / 2f} L $lw ${lh / 4f} Z"
                val leftPath = "M 0 ${lh / 4f} L ${lw / 2f} ${lh / 2f} L ${lw / 2f} $lh L 0 ${3f * lh / 4f} Z"
                val rightPath = "M ${lw / 2f} ${lh / 2f} L $lw ${lh / 4f} L $lw ${3f * lh / 4f} L ${lw / 2f} $lh Z"
                val baseColor = layer.fillColor
                val blendWithShade = { col: Int, factor: Float ->
                    val a = (col shr 24) and 0xFF
                    val r = (((col shr 16) and 0xFF) * factor).coerceIn(0f, 255f).toInt()
                    val g = (((col shr 8) and 0xFF) * factor).coerceIn(0f, 255f).toInt()
                    val b = ((col and 0xFF) * factor).coerceIn(0f, 255f).toInt()
                    (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                val topHex = String.format("#%06X", 0xFFFFFF and baseColor)
                val leftHex = String.format("#%06X", 0xFFFFFF and blendWithShade(baseColor, 0.7f))
                val rightHex = String.format("#%06X", 0xFFFFFF and blendWithShade(baseColor, 0.85f))

                sb.append("$indent<g transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">\n")
                sb.append("$indent  <path d=\"$leftPath\" fill=\"$leftHex\" $strokePart />\n")
                sb.append("$indent  <path d=\"$rightPath\" fill=\"$rightHex\" $strokePart />\n")
                sb.append("$indent  <path d=\"$topPath\" fill=\"$topHex\" $strokePart />\n")
                sb.append("$indent</g>\n")
            }
            else -> {
                val lw = layer.width
                val lh = layer.height
                val pathPoints = when (layer.type) {
                    LayerType.TRIANGLE -> {
                        val apexX = lw * layer.shapeParams.triangleApexX.coerceIn(0f, 1f)
                        "M $apexX 0 L $lw $lh L 0 $lh Z"
                    }
                    LayerType.POLYGON -> {
                        val sides = layer.polygonSides.coerceIn(3, 30)
                        val cx = lw / 2f
                        val cy = lh / 2f
                        val angleOff = Math.toRadians(layer.shapeParams.shapeAngleOffset.toDouble())
                        val pathSb = java.lang.StringBuilder()
                        for (idx in 0 until sides) {
                            val angle = (idx * 2 * Math.PI / sides) - Math.PI / 2 + angleOff
                            val px = (cx + cx * Math.cos(angle)).toFloat()
                            val py = (cy + cy * Math.sin(angle)).toFloat()
                            if (idx == 0) pathSb.append("M $px $py") else pathSb.append(" L $px $py")
                        }
                        pathSb.append(" Z")
                        pathSb.toString()
                    }
                    LayerType.STAR -> {
                        val sides = layer.polygonSides.coerceIn(3, 30) * 2
                        val cx = lw / 2f
                        val cy = lh / 2f
                        val innerRatio = layer.innerRadiusRatio.coerceIn(0.05f, 0.95f)
                        val angleOff = Math.toRadians(layer.shapeParams.shapeAngleOffset.toDouble())
                        val twistRad = Math.toRadians(layer.shapeParams.starTwistDeg.toDouble())
                        val pathSb = java.lang.StringBuilder()
                        for (idx in 0 until sides) {
                            val isInner = (idx % 2 == 1)
                            val angle = (idx * 2 * Math.PI / sides) - Math.PI / 2 + angleOff + (if (isInner) twistRad else 0.0)
                            val currentRx = if (isInner) cx * innerRatio else cx
                            val currentRy = if (isInner) cy * innerRatio else cy
                            val px = (cx + currentRx * Math.cos(angle)).toFloat()
                            val py = (cy + currentRy * Math.sin(angle)).toFloat()
                            if (idx == 0) pathSb.append("M $px $py") else pathSb.append(" L $px $py")
                        }
                        pathSb.append(" Z")
                        pathSb.toString()
                    }
                    LayerType.COG -> {
                        val teeth = layer.teethCount.coerceIn(4, 50)
                        val cx = lw / 2f
                        val cy = lh / 2f
                        val toothRatio = layer.toothDepthRatio.coerceIn(0.05f, 0.7f)
                        val rix = cx * (1f - toothRatio)
                        val riy = cy * (1f - toothRatio)
                        val sp = layer.shapeParams
                        val widthFrac = sp.toothWidthRatio.coerceIn(0.2f, 0.8f)
                        val taper = sp.toothTaper.coerceIn(0f, 1f)
                        val step = 2 * Math.PI / teeth
                        val outerHalf = step * widthFrac * 0.5 * (1.0 - taper * 0.68)
                        val baseHalf = step * widthFrac * 0.5 * (1.0 + taper * 0.28)
                        val angleOff = Math.toRadians(sp.shapeAngleOffset.toDouble())
                        val pathSb = java.lang.StringBuilder()
                        for (idx in 0 until teeth) {
                            val baseAngle = idx * step - Math.PI / 2 + angleOff
                            val a1 = baseAngle - outerHalf
                            val a2 = baseAngle + outerHalf
                            val a3 = baseAngle + baseHalf
                            val a4 = (idx + 1) * step - Math.PI / 2 + angleOff - baseHalf
                            val p1x = (cx + cx * Math.cos(a1)).toFloat()
                            val p1y = (cy + cy * Math.sin(a1)).toFloat()
                            val p2x = (cx + cx * Math.cos(a2)).toFloat()
                            val p2y = (cy + cy * Math.sin(a2)).toFloat()
                            val p3x = (cx + rix * Math.cos(a3)).toFloat()
                            val p3y = (cy + riy * Math.sin(a3)).toFloat()
                            val p4x = (cx + rix * Math.cos(a4)).toFloat()
                            val p4y = (cy + riy * Math.sin(a4)).toFloat()
                            if (idx == 0) pathSb.append("M $p1x $p1y") else pathSb.append(" L $p1x $p1y")
                            pathSb.append(" L $p2x $p2y L $p3x $p3y L $p4x $p4y")
                        }
                        pathSb.append(" Z")
                        val holeRatio = layer.holeRadiusRatio.coerceIn(0f, 0.85f)
                        if (holeRatio > 0.01f) {
                            val hrx = cx * holeRatio
                            val hry = cy * holeRatio
                            val xStart = cx - hrx
                            pathSb.append(" M $xStart $cy A $hrx $hry 0 1 0 $xStart ${cy - 0.01f} Z")
                        }
                        pathSb.toString()
                    }
                    LayerType.ARROW -> {
                        val pts = com.example.ui.canvas.ShapeMath.buildArrowPoints(lw, lh, layer.shapeParams)
                        pts.mapIndexed { idx, (px, py) -> if (idx == 0) "M $px $py" else "L $px $py" }.joinToString(" ") + " Z"
                    }
                    LayerType.CROSS -> {
                        val pts = com.example.ui.canvas.ShapeMath.buildCrossPoints(lw, lh, layer.shapeParams)
                        pts.mapIndexed { idx, (px, py) -> if (idx == 0) "M $px $py" else "L $px $py" }.joinToString(" ") + " Z"
                    }
                    LayerType.HEART -> {
                        val sp = layer.shapeParams
                        val lobeY = lh * sp.heartLobeHeight.coerceIn(0.18f, 0.60f)
                        val pinchY = lh * sp.heartWaistPinch.coerceIn(0.08f, 0.55f)
                        "M ${lw * 0.5f} $lh C ${lw * 0.08f} ${lh * 0.72f} 0 $lobeY ${lw * 0.25f} ${lh * 0.04f} C ${lw * 0.38f} ${-lh * 0.02f} ${lw * 0.48f} ${pinchY * 0.55f} ${lw * 0.5f} $pinchY C ${lw * 0.52f} ${pinchY * 0.55f} ${lw * 0.62f} ${-lh * 0.02f} ${lw * 0.75f} ${lh * 0.04f} C $lw $lobeY ${lw * 0.92f} ${lh * 0.72f} ${lw * 0.5f} $lh Z"
                    }
                    LayerType.CALLOUT -> {
                        val sp = layer.shapeParams
                        val tailLen = lh * sp.calloutTailLength.coerceIn(0.08f, 0.48f)
                        val bodyH = (lh - tailLen).coerceAtLeast(lh * 0.35f)
                        val r = sp.calloutCornerRadius.coerceIn(0f, minOf(lw, bodyH) * 0.48f)
                        val tailPos = lw * sp.calloutTailPos.coerceIn(0.12f, 0.88f)
                        val tailHalfW = lw * sp.calloutTailWidth.coerceIn(0.08f, 0.40f) * 0.5f
                        val tailLeft = (tailPos - tailHalfW).coerceIn(r + 2f, (lw - r - 4f).coerceAtLeast(r + 2f))
                        val tailRight = (tailPos + tailHalfW).coerceIn(tailLeft + 2f, (lw - r).coerceAtLeast(tailLeft + 2f))
                        val tailTipX = (tailLeft + tailHalfW * 0.4f).coerceIn(0f, lw)
                        "M $r 0 L ${lw - r} 0 A $r $r 0 0 1 $lw $r L $lw ${bodyH - r} A $r $r 0 0 1 ${lw - r} $bodyH L $tailRight $bodyH L $tailTipX $lh L $tailLeft $bodyH L $r $bodyH A $r $r 0 0 1 0 ${bodyH - r} L 0 $r A $r $r 0 0 1 $r 0 Z"
                    }
                    LayerType.SHIELD -> {
                        val sp = layer.shapeParams
                        val archDip = lh * sp.shieldArch.coerceIn(0f, 0.38f)
                        val curve = sp.shieldCurve.coerceIn(0.15f, 1.0f)
                        val midY = lh * (0.34f + (1f - curve) * 0.25f)
                        "M ${lw * 0.5f} 0 C ${lw * 0.72f} ${archDip * 0.85f} ${lw * 0.88f} $archDip $lw ${archDip * 0.65f} L $lw $midY C $lw ${lh * (0.64f + curve * 0.16f)} ${lw * (0.82f - curve * 0.18f)} ${lh * 0.90f} ${lw * 0.5f} $lh C ${lw * (0.18f + curve * 0.18f)} ${lh * 0.90f} 0 ${lh * (0.64f + curve * 0.16f)} 0 $midY L 0 ${archDip * 0.65f} C ${lw * 0.12f} $archDip ${lw * 0.28f} ${archDip * 0.85f} ${lw * 0.5f} 0 Z"
                    }
                    LayerType.DONUT -> {
                        val cx = lw / 2f
                        val cy = lh / 2f
                        val pathSb = java.lang.StringBuilder()
                        pathSb.append("M 0 $cy A $cx $cy 0 1 1 0 ${cy + 0.01f} Z")
                        val holeRatio = layer.holeRadiusRatio.coerceIn(0.1f, 0.9f)
                        val irx = cx * holeRatio
                        val iry = cy * holeRatio
                        val ixStart = cx - irx
                        pathSb.append(" M $ixStart $cy A $irx $iry 0 1 0 $ixStart ${cy - 0.01f} Z")
                        pathSb.toString()
                    }
                    LayerType.CLOUD -> {
                        val scallops = layer.scallopCount.coerceIn(4, 25)
                        val cx = lw / 2f
                        val cy = lh / 2f
                        val puff = layer.puffiness.coerceIn(0.2f, 1.2f)
                        val pathSb = java.lang.StringBuilder()
                        val step = 2 * Math.PI / scallops
                        for (idx in 0 until scallops) {
                            val angle = idx * step - Math.PI / 2
                            val nextAngle = (idx + 1) * step - Math.PI / 2
                            val px1 = (cx + cx * Math.cos(angle)).toFloat()
                            val py1 = (cy + cy * Math.sin(angle)).toFloat()
                            val px2 = (cx + cx * Math.cos(nextAngle)).toFloat()
                            val py2 = (cy + cy * Math.sin(nextAngle)).toFloat()
                            val midAngle = angle + step / 2
                            val cxScallop = (cx + cx * (1f + 0.3f * puff) * Math.cos(midAngle)).toFloat()
                            val cyScallop = (cy + cy * (1f + 0.3f * puff) * Math.sin(midAngle)).toFloat()
                            if (idx == 0) pathSb.append("M $px1 $py1")
                            pathSb.append(" Q $cxScallop $cyScallop $px2 $py2")
                        }
                        pathSb.append(" Z")
                        pathSb.toString()
                    }
                    LayerType.PATH -> {
                        val effectiveNodes = if (layer.envelopeWarpType != EnvelopeWarpType.NONE) {
                            layer.pathNodes.map { node ->
                                val n = IllustratorGeometryEngine.deformPointByEnvelope(
                                    node.x, node.y, layer.width, layer.height,
                                    layer.envelopeWarpType, layer.envelopeBend,
                                    layer.envelopeDistortH, layer.envelopeDistortV
                                )
                                val c1 = IllustratorGeometryEngine.deformPointByEnvelope(
                                    node.cp1x, node.cp1y, layer.width, layer.height,
                                    layer.envelopeWarpType, layer.envelopeBend,
                                    layer.envelopeDistortH, layer.envelopeDistortV
                                )
                                val c2 = IllustratorGeometryEngine.deformPointByEnvelope(
                                    node.cp2x, node.cp2y, layer.width, layer.height,
                                    layer.envelopeWarpType, layer.envelopeBend,
                                    layer.envelopeDistortH, layer.envelopeDistortV
                                )
                                node.copy(x = n.x, y = n.y, cp1x = c1.x, cp1y = c1.y, cp2x = c2.x, cp2y = c2.y)
                            }
                        } else {
                            layer.pathNodes
                        }
                        buildSvgPathFromNodes(effectiveNodes, layer.pathClosed)
                    }
                    else -> "M 0 0 L $lw 0 L $lw $lh L 0 $lh Z"
                }
                val isEvenOdd = layer.type == LayerType.DONUT ||
                    layer.type == LayerType.COG ||
                    layer.pathFillRule == PathFillRule.EVEN_ODD
                val fillRule = if (isEvenOdd) " fill-rule=\"evenodd\"" else ""
                val hasCustomWidths = layer.customWidthStops.isNotEmpty()
                val hasStylusPressure = layer.type == LayerType.PATH &&
                    layer.pathNodes.size >= 2 &&
                    layer.pathNodes.any { kotlin.math.abs(it.pressure - 1f) > 0.04f }
                val hasVariableRibbon = !hasActiveVectorBrush && layer.strokeWidth > 0f && strokeAttr != "none" &&
                    (hasCustomWidths || hasStylusPressure || layer.strokeWidthProfile != StrokeWidthProfile.UNIFORM || layer.brushNibType != BrushNibType.STANDARD)
                if (layer.chromaTrailEnabled && layer.chromaTrailDepth > 0.5f && pathPoints.isNotEmpty()) {
                    val trailSamples = computeChromaTrailSamples(layer)
                    sb.append("$indent<g transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\">\n")
                    for ((dx, dy, hex) in trailSamples) {
                        sb.append("$indent  <path d=\"$pathPoints\" fill=\"$hex\"$fillRule stroke=\"none\" transform=\"translate($dx, $dy)\" />\n")
                    }
                    sb.append("$indent</g>\n")
                }
                if (outerStrokePart != null) {
                    sb.append("$indent<path d=\"$pathPoints\" $outerStrokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                }
                if (hasVariableRibbon) {
                    if (fillAttr != "none" && layer.fillEnabled) {
                        sb.append("$indent<path d=\"$pathPoints\" fill=\"$fillAttr\"$fillRule stroke=\"none\" transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                    }
                    val basePath = com.example.ui.canvas.ShapeMath.createPathForLayer(layer)
                    val ribbonPath = if (hasCustomWidths || hasStylusPressure) {
                        com.example.ui.canvas.ProFillAndStrokeShaders.buildCustomWidthRibbonPath(
                            sourcePath = basePath,
                            baseStrokeWidth = layer.strokeWidth,
                            widthStops = layer.customWidthStops,
                            nodePressures = if (hasStylusPressure) layer.pathNodes.map { it.pressure } else emptyList()
                        )
                    } else {
                        IllustratorGeometryEngine.buildVariableWidthStrokePath(
                            sourcePath = basePath,
                            baseStrokeWidth = layer.strokeWidth,
                            profile = layer.strokeWidthProfile,
                            nibType = layer.brushNibType,
                            brushAngleDeg = layer.brushAngle,
                            brushRoundness = layer.brushRoundness
                        )
                    }
                    val ribD = buildSvgPathFromAndroidPath(ribbonPath)
                    if (ribD.isNotEmpty()) {
                        sb.append("$indent<path d=\"$ribD\" fill=\"$strokeAttr\" stroke=\"none\" transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                    }
                } else if (!hasActiveVectorBrush || (fillAttr != "none" && layer.fillEnabled)) {
                    sb.append("$indent<path d=\"$pathPoints\" fill=\"$fillAttr\"$fillRule $strokePart transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
                }
            }
        }

        if (layer.vectorBrushMode != VectorBrushMode.NONE &&
            layer.type != LayerType.IMAGE &&
            layer.type != LayerType.TEXT &&
            layer.type != LayerType.ADJUSTMENT
        ) {
            val brushContour = IllustratorGeometryEngine.buildUnifiedWarpedLocalPath(layer)
            val brushStampedPath = com.example.ui.canvas.ProVectorBrushAnd3DEngine.buildVectorBrushStampedPath(
                layer = layer,
                path = brushContour,
                allLayers = layers,
                buildLayerLocalPath = { IllustratorGeometryEngine.buildUnifiedWarpedLocalPath(it) }
            )
            val brushD = buildSvgPathFromAndroidPath(brushStampedPath)
            if (brushD.isNotEmpty()) {
                val brushFill = if (strokeAttr != "none") strokeAttr else if (fillAttr != "none") fillAttr else String.format("#%06X", 0xFFFFFF and layer.fillColor)
                sb.append("$innerIndent<path class=\"vector-brush\" d=\"$brushD\" fill=\"$brushFill\" stroke=\"none\" transform=\"$transMatrixStr\" opacity=\"${layer.opacity}\" />\n")
            }
        }

        val emittedBody = sb.substring(bodyStartIdx)
        if (needsWrapperGroup) {
            sb.append("$indent</g>\n")
        }
        // Glossy Floor Reflection in SVG
        if (layer.reflectionEnabled && layer.reflectionOpacity > 0.01f && emittedBody.isNotBlank()) {
            val reflY = layer.y + layer.height * 2f + layer.reflectionOffset
            val reflOp = (layer.reflectionOpacity * layer.opacity).coerceIn(0.05f, 0.9f)
            sb.append("$indent<g opacity=\"$reflOp\" mask=\"url(#pixelvect_refl_mask)\" transform=\"translate(0, $reflY) scale(1, -1) translate(0, ${-layer.y})\">\n")
            sb.append(emittedBody)
            sb.append("$indent</g>\n")
        }
    }

    layers.filter { it.groupId == null }.forEach { topLayer ->
        emitLayer(topLayer, "  ")
    }
    sb.append("</svg>\n")
    return sb.toString()
}

private fun buildSvgPatternDef(pid: String, pat: PatternFillData): String {
    val cell = (36f * pat.scale.coerceIn(0.25f, 4f) * (1f + pat.spacing.coerceIn(0f, 1.5f))).coerceIn(10f, 220f)
    val fgHex = String.format("#%06X", 0xFFFFFF and pat.foregroundColor)
    val bgHex = String.format("#%06X", 0xFFFFFF and pat.backgroundColor)
    val bgOp = ((pat.backgroundColor ushr 24) and 0xFF) / 255f
    val tileW = if (pat.tileMode == PatternTileMode.BRICK || pat.tileMode == PatternTileMode.MIRROR) cell * 2f else cell
    val tileH = if (pat.tileMode == PatternTileMode.HALF_DROP || pat.tileMode == PatternTileMode.MIRROR) cell * 2f else cell
    val rotAttr = if (kotlin.math.abs(pat.rotation) > 0.1f) " patternTransform=\"rotate(${pat.rotation})\"" else ""

    fun motifAt(ox: Float, oy: Float): String {
        val c = cell * 0.5f
        val r = cell * 0.22f
        val sw = (cell * 0.14f).coerceAtLeast(1.2f)
        return when (pat.motif) {
            PatternMotif.DOTS -> "      <circle cx=\"${ox + c}\" cy=\"${oy + c}\" r=\"$r\" fill=\"$fgHex\" />\n"
            PatternMotif.STRIPES -> "      <rect x=\"$ox\" y=\"${oy + cell * 0.25f}\" width=\"$cell\" height=\"${cell * 0.35f}\" fill=\"$fgHex\" />\n"
            PatternMotif.DIAGONAL -> "      <path d=\"M $ox ${oy + cell} L ${ox + cell} $oy M ${ox - cell * 0.5f} ${oy + cell * 0.5f} L ${ox + cell * 0.5f} ${oy - cell * 0.5f} M ${ox + cell * 0.5f} ${oy + cell * 1.5f} L ${ox + cell * 1.5f} ${oy + cell * 0.5f}\" stroke=\"$fgHex\" stroke-width=\"$sw\" fill=\"none\" />\n"
            PatternMotif.CHEVRON -> "      <path d=\"M $ox ${oy + cell * 0.65f} L ${ox + c} ${oy + cell * 0.25f} L ${ox + cell} ${oy + cell * 0.65f}\" stroke=\"$fgHex\" stroke-width=\"$sw\" fill=\"none\" stroke-linecap=\"round\" stroke-linejoin=\"round\" />\n"
            PatternMotif.WAVES -> "      <path d=\"M $ox ${oy + c} Q ${ox + cell * 0.25f} ${oy + cell * 0.15f} ${ox + c} ${oy + c} T ${ox + cell} ${oy + c}\" stroke=\"$fgHex\" stroke-width=\"$sw\" fill=\"none\" stroke-linecap=\"round\" />\n"
            PatternMotif.STARS -> {
                val sb = java.lang.StringBuilder("      <polygon points=\"")
                for (i in 0 until 10) {
                    val a = i * Math.PI / 5.0 - Math.PI / 2.0
                    val rad = if (i % 2 == 0) cell * 0.34f else cell * 0.14f
                    val px = ox + c + (rad * kotlin.math.cos(a)).toFloat()
                    val py = oy + c + (rad * kotlin.math.sin(a)).toFloat()
                    if (i > 0) sb.append(" ")
                    sb.append("$px,$py")
                }
                sb.append("\" fill=\"$fgHex\" />\n")
                sb.toString()
            }
            PatternMotif.HEXAGONS -> {
                val sb = java.lang.StringBuilder("      <polygon points=\"")
                for (i in 0 until 6) {
                    val a = i * Math.PI / 3.0 - Math.PI / 6.0
                    val rad = cell * 0.36f
                    val px = ox + c + (rad * kotlin.math.cos(a)).toFloat()
                    val py = oy + c + (rad * kotlin.math.sin(a)).toFloat()
                    if (i > 0) sb.append(" ")
                    sb.append("$px,$py")
                }
                sb.append("\" fill=\"none\" stroke=\"$fgHex\" stroke-width=\"${(sw * 0.8f).coerceAtLeast(1f)}\" />\n")
                sb.toString()
            }
            PatternMotif.CHECKER -> "      <rect x=\"$ox\" y=\"$oy\" width=\"$c\" height=\"$c\" fill=\"$fgHex\" /><rect x=\"${ox + c}\" y=\"${oy + c}\" width=\"$c\" height=\"$c\" fill=\"$fgHex\" />\n"
        }
    }

    val sb = java.lang.StringBuilder()
    sb.append("    <pattern id=\"$pid\" patternUnits=\"userSpaceOnUse\" width=\"$tileW\" height=\"$tileH\"$rotAttr>\n")
    if (bgOp > 0.001f) {
        sb.append("      <rect width=\"$tileW\" height=\"$tileH\" fill=\"$bgHex\" fill-opacity=\"$bgOp\" />\n")
    }
    when (pat.tileMode) {
        PatternTileMode.GRID -> sb.append(motifAt(0f, 0f))
        PatternTileMode.BRICK -> {
            sb.append(motifAt(0f, 0f))
            sb.append(motifAt(cell, 0f))
            sb.append(motifAt(cell * 0.5f, cell * 0.5f))
        }
        PatternTileMode.HALF_DROP -> {
            sb.append(motifAt(0f, 0f))
            sb.append(motifAt(0f, cell))
            sb.append(motifAt(cell * 0.5f, cell * 0.5f))
        }
        PatternTileMode.MIRROR -> {
            sb.append(motifAt(0f, 0f))
            sb.append(motifAt(cell, 0f))
            sb.append(motifAt(0f, cell))
            sb.append(motifAt(cell, cell))
        }
    }
    sb.append("    </pattern>\n")
    return sb.toString()
}

private fun buildSvgMeshPatternDef(mid: String, mesh: MeshGradientData, w: Float, h: Float): String {
    val safeW = w.coerceAtLeast(16f)
    val safeH = h.coerceAtLeast(16f)
    val sb = java.lang.StringBuilder()
    val pts = mesh.points
    val baseColor = pts.firstOrNull()?.color ?: 0xFF263CD9.toInt()
    val baseHex = String.format("#%06X", 0xFFFFFF and baseColor)

    pts.forEachIndexed { i, pt ->
        val hex = String.format("#%06X", 0xFFFFFF and pt.color)
        val cxPct = String.format("%.1f", pt.u.coerceIn(0f, 1f) * 100f)
        val cyPct = String.format("%.1f", pt.v.coerceIn(0f, 1f) * 100f)
        sb.append("    <radialGradient id=\"${mid}_pt_$i\" cx=\"$cxPct%\" cy=\"$cyPct%\" r=\"68%\">\n")
        sb.append("      <stop offset=\"0%\" stop-color=\"$hex\" stop-opacity=\"0.92\" />\n")
        sb.append("      <stop offset=\"55%\" stop-color=\"$hex\" stop-opacity=\"0.42\" />\n")
        sb.append("      <stop offset=\"100%\" stop-color=\"$hex\" stop-opacity=\"0\" />\n")
        sb.append("    </radialGradient>\n")
    }
    sb.append("    <pattern id=\"$mid\" patternUnits=\"userSpaceOnUse\" width=\"$safeW\" height=\"$safeH\">\n")
    sb.append("      <rect width=\"$safeW\" height=\"$safeH\" fill=\"$baseHex\" />\n")
    pts.indices.forEach { i ->
        sb.append("      <rect width=\"$safeW\" height=\"$safeH\" fill=\"url(#${mid}_pt_$i)\" />\n")
    }
    sb.append("    </pattern>\n")
    return sb.toString()
}

private fun buildSvgFreeformPatternDef(
    fid: String,
    pins: List<FreeformGradientPin>,
    w: Float,
    h: Float
): String {
    val safeW = w.coerceAtLeast(16f)
    val safeH = h.coerceAtLeast(16f)
    val sb = java.lang.StringBuilder()
    val baseColor = pins.firstOrNull()?.colorArgb ?: 0xFF0035EA.toInt()
    val baseHex = String.format("#%06X", 0xFFFFFF and baseColor)

    pins.forEachIndexed { i, pin ->
        val hex = String.format("#%06X", 0xFFFFFF and pin.colorArgb)
        val cxPct = String.format("%.1f", pin.u.coerceIn(0f, 1f) * 100f)
        val cyPct = String.format("%.1f", pin.v.coerceIn(0f, 1f) * 100f)
        val rPct = String.format("%.1f", (pin.spread.coerceIn(0.15f, 1.5f) * 85f).coerceIn(20f, 125f))
        sb.append("    <radialGradient id=\"${fid}_pin_$i\" cx=\"$cxPct%\" cy=\"$cyPct%\" r=\"$rPct%\">\n")
        sb.append("      <stop offset=\"0%\" stop-color=\"$hex\" stop-opacity=\"0.95\" />\n")
        sb.append("      <stop offset=\"55%\" stop-color=\"$hex\" stop-opacity=\"0.48\" />\n")
        sb.append("      <stop offset=\"100%\" stop-color=\"$hex\" stop-opacity=\"0\" />\n")
        sb.append("    </radialGradient>\n")
    }
    sb.append("    <pattern id=\"$fid\" patternUnits=\"userSpaceOnUse\" width=\"$safeW\" height=\"$safeH\">\n")
    sb.append("      <rect width=\"$safeW\" height=\"$safeH\" fill=\"$baseHex\" />\n")
    pins.indices.forEach { i ->
        sb.append("      <rect width=\"$safeW\" height=\"$safeH\" fill=\"url(#${fid}_pin_$i)\" />\n")
    }
    sb.append("    </pattern>\n")
    return sb.toString()
}

private fun computeChromaTrailSamples(layer: DesignLayer): List<Triple<Float, Float, String>> {
    val pointsCount = layer.chromaTrailPoints.coerceIn(1, 10)
    val rad = Math.toRadians(layer.chromaTrailAngle.toDouble())
    val cosA = kotlin.math.cos(rad).toFloat()
    val sinA = kotlin.math.sin(rad).toFloat()
    val out = mutableListOf<Triple<Float, Float, String>>()
    if (layer.chromaTrailSmooth) {
        val totalSteps = (pointsCount * 4).coerceIn(8, 28)
        for (s in totalSteps downTo 1) {
            val t = s.toFloat() / totalSteps.toFloat()
            val col = interpolateChroma3(layer.chromaColor1, layer.chromaColor2, layer.chromaColor3, t)
            val dist = t * layer.chromaTrailDepth
            out.add(Triple(dist * cosA, dist * sinA, String.format("#%06X", 0xFFFFFF and col)))
        }
    } else {
        for (p in pointsCount downTo 1) {
            val t = if (pointsCount <= 1) 1f else (p - 1).toFloat() / (pointsCount - 1).toFloat()
            val col = interpolateChroma3(layer.chromaColor1, layer.chromaColor2, layer.chromaColor3, t)
            val dist = (p.toFloat() / pointsCount.toFloat()) * layer.chromaTrailDepth
            out.add(Triple(dist * cosA, dist * sinA, String.format("#%06X", 0xFFFFFF and col)))
        }
    }
    return out
}

private fun interpolateChroma3(c1: Int, c2: Int, c3: Int, tRaw: Float): Int {
    val t = tRaw.coerceIn(0f, 1f)
    val (a, b, f) = if (t <= 0.5f) Triple(c1, c2, t * 2f) else Triple(c2, c3, (t - 0.5f) * 2f)
    val r = (((a shr 16) and 0xFF) + (((b shr 16) and 0xFF) - ((a shr 16) and 0xFF)) * f).toInt().coerceIn(0, 255)
    val g = (((a shr 8) and 0xFF) + (((b shr 8) and 0xFF) - ((a shr 8) and 0xFF)) * f).toInt().coerceIn(0, 255)
    val bl = ((a and 0xFF) + ((b and 0xFF) - (a and 0xFF)) * f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
}

private fun svgBlendModeStyle(mode: CustomBlendMode): String {
    val css = when (mode) {
        CustomBlendMode.NORMAL -> return ""
        CustomBlendMode.MULTIPLY -> "multiply"
        CustomBlendMode.SCREEN -> "screen"
        CustomBlendMode.OVERLAY -> "overlay"
        CustomBlendMode.DARKEN -> "darken"
        CustomBlendMode.LIGHTEN -> "lighten"
        CustomBlendMode.DIFFERENCE -> "difference"
        CustomBlendMode.COLOR_DODGE -> "color-dodge"
        CustomBlendMode.COLOR_BURN -> "color-burn"
        CustomBlendMode.HARD_LIGHT -> "hard-light"
        CustomBlendMode.SOFT_LIGHT -> "soft-light"
        CustomBlendMode.EXCLUSION -> "exclusion"
        CustomBlendMode.HUE -> "hue"
        CustomBlendMode.SATURATION -> "saturation"
        CustomBlendMode.COLOR -> "color"
        CustomBlendMode.LUMINOSITY -> "luminosity"
    }
    return " style=\"mix-blend-mode:$css\""
}

private fun buildSvgCurvedTextArcPath(w: Float, h: Float, curveValue: Float): String {
    val safeW = w.coerceAtLeast(40f)
    val safeH = h.coerceAtLeast(40f)
    val bend = (curveValue.coerceIn(-100f, 100f) / 100f) * (safeH * 0.85f)
    val cy = safeH / 2f
    return "M 0 ${cy + bend * 0.45f} Q ${safeW / 2f} ${cy - bend} $safeW ${cy + bend * 0.45f}"
}

private fun buildSvgPathFromNodes(
    nodes: List<PathShapeNode>,
    closed: Boolean,
    offsetX: Float = 0f,
    offsetY: Float = 0f
): String {
    if (nodes.isEmpty()) return ""
    val pathSb = java.lang.StringBuilder()
    var subpathStartIdx = 0
    for (idx in nodes.indices) {
        val curr = nodes[idx]
        if (idx == 0 || curr.isMoveTo) {
            if (idx > 0 && closed && idx - 1 > subpathStartIdx) {
                val subFirst = nodes[subpathStartIdx]
                val subLast = nodes[idx - 1]
                pathSb.append(
                    " C ${subLast.cp2x + offsetX} ${subLast.cp2y + offsetY} " +
                        "${subFirst.cp1x + offsetX} ${subFirst.cp1y + offsetY} " +
                        "${subFirst.x + offsetX} ${subFirst.y + offsetY} Z "
                )
            } else if (idx > 0) {
                pathSb.append(" ")
            }
            subpathStartIdx = idx
            pathSb.append("M ${curr.x + offsetX} ${curr.y + offsetY}")
        } else {
            val prev = nodes[idx - 1]
            pathSb.append(
                " C ${prev.cp2x + offsetX} ${prev.cp2y + offsetY} " +
                    "${curr.cp1x + offsetX} ${curr.cp1y + offsetY} " +
                    "${curr.x + offsetX} ${curr.y + offsetY}"
            )
        }
    }
    if (closed && nodes.size - 1 > subpathStartIdx) {
        val subFirst = nodes[subpathStartIdx]
        val subLast = nodes.last()
        pathSb.append(
            " C ${subLast.cp2x + offsetX} ${subLast.cp2y + offsetY} " +
                "${subFirst.cp1x + offsetX} ${subFirst.cp1y + offsetY} " +
                "${subFirst.x + offsetX} ${subFirst.y + offsetY} Z"
        )
    }
    return pathSb.toString()
}

private fun buildSvgPresetTextPath(preset: TextPathPreset, w: Float, h: Float): String {
    val safeW = w.coerceAtLeast(40f)
    val safeH = h.coerceAtLeast(40f)
    val cy = safeH / 2f
    return when (preset) {
        TextPathPreset.ARC -> "M 0 ${safeH * 0.75f} Q ${safeW / 2f} ${-safeH * 0.15f} $safeW ${safeH * 0.75f}"
        TextPathPreset.WAVE -> "M 0 $cy Q ${safeW * 0.25f} ${cy - safeH * 0.4f} ${safeW * 0.5f} $cy T $safeW $cy"
        TextPathPreset.CIRCLE -> {
            val r = minOf(safeW, safeH) * 0.42f
            val cx = safeW / 2f
            "M ${cx - r} $cy A $r $r 0 1 1 ${cx + r} $cy A $r $r 0 1 1 ${cx - r} $cy"
        }
        TextPathPreset.SPIRAL -> "M ${safeW * 0.1f} ${safeH * 0.8f} C ${safeW * 0.1f} ${safeH * 0.1f} ${safeW * 0.9f} ${safeH * 0.1f} ${safeW * 0.85f} ${safeH * 0.65f} C ${safeW * 0.8f} ${safeH * 0.95f} ${safeW * 0.35f} ${safeH * 0.85f} ${safeW * 0.45f} ${safeH * 0.5f}"
        else -> ""
    }
}

private fun buildSvgPathFromAndroidPath(path: android.graphics.Path): String {
    val sb = java.lang.StringBuilder()
    val pm = android.graphics.PathMeasure(path, false)
    val pos = FloatArray(2)
    do {
        val len = pm.length
        if (len < 1f) continue
        val steps = (len / 4f).toInt().coerceIn(16, 200)
        for (i in 0..steps) {
            pm.getPosTan(len * i / steps.toFloat(), pos, null)
            if (i == 0) sb.append("M ${pos[0]} ${pos[1]}") else sb.append(" L ${pos[0]} ${pos[1]}")
        }
        if (pm.isClosed) sb.append(" Z ")
    } while (pm.nextContour())
    return sb.toString().trim()
}

/**
 * Draws press-ready corner crop marks, bleed frame ticks, and registration targets on a PDF Canvas.
 */
internal fun drawPdfCropMarks(
    canvas: Canvas,
    trimLeft: Float,
    trimTop: Float,
    trimRight: Float,
    trimBottom: Float,
    bleed: Float
) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 0.75f
    }
    val gap = (bleed + 4f).coerceAtLeast(6f)
    val len = 18f

    // Top-Left corner
    canvas.drawLine(trimLeft - gap - len, trimTop, trimLeft - gap, trimTop, paint)
    canvas.drawLine(trimLeft, trimTop - gap - len, trimLeft, trimTop - gap, paint)
    // Top-Right corner
    canvas.drawLine(trimRight + gap, trimTop, trimRight + gap + len, trimTop, paint)
    canvas.drawLine(trimRight, trimTop - gap - len, trimRight, trimTop - gap, paint)
    // Bottom-Left corner
    canvas.drawLine(trimLeft - gap - len, trimBottom, trimLeft - gap, trimBottom, paint)
    canvas.drawLine(trimLeft, trimBottom + gap, trimLeft, trimBottom + gap + len, paint)
    // Bottom-Right corner
    canvas.drawLine(trimRight + gap, trimBottom, trimRight + gap + len, trimBottom, paint)
    canvas.drawLine(trimRight, trimBottom + gap, trimRight, trimBottom + gap + len, paint)

    // Center registration target (top & bottom)
    val midX = (trimLeft + trimRight) * 0.5f
    val topRegY = (trimTop - gap - len * 0.5f).coerceAtLeast(6f)
    val botRegY = trimBottom + gap + len * 0.5f
    for (ry in listOf(topRegY, botRegY)) {
        canvas.drawCircle(midX, ry, 4.5f, paint)
        canvas.drawLine(midX - 7f, ry, midX + 7f, ry, paint)
        canvas.drawLine(midX, ry - 7f, midX, ry + 7f, paint)
    }
}

/**
 * Renders a single layer with non-SVG effects (PNG Stamp Brush, 3D Revolve/Inflate, Image Puppet Warp,
 * Smart Mockup) into a crisp embedded PNG `<image>` fallback so exported SVGs match the canvas 1:1.
 */
internal fun buildHybridSvgLayerRasterImageTag(
    context: Context,
    layer: DesignLayer,
    allLayers: List<DesignLayer>,
    artboardW: Float,
    artboardH: Float,
    indent: String
): String? {
    val maxCanvas = 2400f
    val fitScale = (maxCanvas / maxOf(artboardW, artboardH).coerceAtLeast(1f)).coerceIn(0.25f, 3.5f)
    val bmpW = (artboardW * fitScale).roundToInt().coerceIn(32, 2400)
    val bmpH = (artboardH * fitScale).roundToInt().coerceIn(32, 2400)
    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    return try {
        val canvas = Canvas(bmp)
        canvas.scale(fitScale, fitScale)
        val engine = VectorDrawingEngine(context, isHighResExportPass = true)
        engine.render(canvas, listOf(layer), emptySet(), fitScale, ToolType.SELECT)
        val baos = java.io.ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 95, baos)
        val b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
        val safeHybridId = com.example.data.security.SafeFileUtils.sanitizeSvgId(layer.id)
        "$indent<image id=\"$safeHybridId\" data-hybrid-fallback=\"true\" x=\"0\" y=\"0\" width=\"$artboardW\" height=\"$artboardH\" href=\"data:image/png;base64,$b64\" preserveAspectRatio=\"none\" />\n"
    } catch (_: Exception) {
        null
    } finally {
        bmp.recycle()
    }
}

/**
 * Packages multiple artboard pages (PNG, JPG, WEBP, or SVG) into a single ZIP byte array.
 */
internal fun buildMultiArtboardZipBytes(
    context: Context,
    pages: List<ArtboardPage>,
    format: String,
    scale: Float = 1f,
    quality: Int = 90,
    transparentBg: Boolean = false,
    baseFileName: String = "pixelvect"
): ByteArray {
    val baos = java.io.ByteArrayOutputStream()
    val drawingEngine = VectorDrawingEngine(context, isHighResExportPass = true)
    val safeBaseName = com.example.data.security.SafeFileUtils.sanitizeSlug(baseFileName, fallback = "pixelvect")
    ZipOutputStream(baos).use { zos ->
        pages.forEachIndexed { idx, page ->
            val safePageName = com.example.data.security.SafeFileUtils.sanitizeSlug(page.name, fallback = "page_${idx + 1}")
            val prefix = "${safeBaseName}_${idx + 1}_$safePageName"
            if (format.equals("SVG", ignoreCase = true)) {
                val svg = generateSVGString(
                    context = context,
                    layers = page.layers,
                    w = page.width,
                    h = page.height,
                    bgColor = page.backgroundColor,
                    transparentBg = transparentBg || page.backgroundType == ArtboardBackgroundType.TRANSPARENT,
                    artboardBgType = page.backgroundType,
                    artboardColorEnd = page.backgroundColorEnd,
                    artboardGradientAngle = page.gradientAngle
                )
                zos.putNextEntry(ZipEntry("$prefix.svg"))
                zos.write(svg.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            } else {
                val ext = when (format.uppercase()) {
                    "JPG" -> "jpg"
                    "WEBP" -> "webp"
                    else -> "png"
                }
                val outW = (page.width * scale).roundToInt().coerceIn(16, 4096)
                val outH = (page.height * scale).roundToInt().coerceIn(16, 4096)
                val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bitmap)
                    if (format.equals("JPG", ignoreCase = true)) {
                        canvas.drawColor(android.graphics.Color.WHITE)
                    }
                    canvas.scale(scale, scale)
                    val pageBg = if (transparentBg && !format.equals("JPG", ignoreCase = true)) {
                        ArtboardBackgroundType.TRANSPARENT
                    } else {
                        page.backgroundType
                    }
                    drawingEngine.drawArtboardBackground(
                        canvas = canvas,
                        width = page.width,
                        height = page.height,
                        bgType = pageBg,
                        color = page.backgroundColor,
                        colorEnd = page.backgroundColorEnd,
                        gradientAngle = page.gradientAngle,
                        imageUri = page.backgroundImageUri,
                        drawCheckerboard = false
                    )
                    drawingEngine.render(canvas, page.layers, emptySet(), scale, ToolType.SELECT)
                    val entryBytes = java.io.ByteArrayOutputStream()
                    compressBitmapToFormat(bitmap, format.uppercase(), quality, entryBytes)
                    zos.putNextEntry(ZipEntry("$prefix.$ext"))
                    zos.write(entryBytes.toByteArray())
                    zos.closeEntry()
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }
    return baos.toByteArray()
}
