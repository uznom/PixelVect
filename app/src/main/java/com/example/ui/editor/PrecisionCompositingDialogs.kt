package com.example.ui.editor

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CutoutBrushMode
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.ui.canvas.PhotoCompositingEngine
import com.example.ui.canvas.ProRetouchEngine
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.canvas.loadLayerBitmapForRetouch
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Live 64-bin RGB + Luminance Histogram Card with one-tap Before/After Split Wipe toggle.
 * Evaluates the live graded layer offscreen so sliders update the histogram in real time.
 */
@Composable
fun LiveHistogramCard(
    layer: DesignLayer,
    beforeAfterEnabled: Boolean,
    onToggleBeforeAfter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var histogram by remember { mutableStateOf<PhotoCompositingEngine.RgbHistogramData?>(null) }

    val gradeKey = remember(
        layer.id,
        layer.imageAssetUri,
        layer.adjExposure,
        layer.adjTemperature,
        layer.adjTint,
        layer.adjVibrance,
        layer.levelsBlack,
        layer.levelsGamma,
        layer.levelsWhite,
        layer.toneCurveRgb,
        layer.colorBalanceShadows,
        layer.colorBalanceMidtones,
        layer.colorBalanceHighlights,
        layer.filterHue,
        layer.filterSaturation,
        layer.filterBrightness,
        layer.filterContrast,
        layer.creativeFilterType
    ) {
        listOf(
            layer.id,
            layer.imageAssetUri,
            layer.adjExposure,
            layer.adjTemperature,
            layer.adjTint,
            layer.adjVibrance,
            layer.levelsBlack,
            layer.levelsGamma,
            layer.levelsWhite,
            layer.toneCurveRgb,
            layer.colorBalanceShadows,
            layer.colorBalanceMidtones,
            layer.colorBalanceHighlights,
            layer.filterHue,
            layer.filterSaturation,
            layer.filterBrightness,
            layer.filterContrast,
            layer.creativeFilterType
        ).hashCode()
    }

    LaunchedEffect(gradeKey) {
        val computed = withContext(Dispatchers.Default) {
            val w = 144
            val h = 144
            val previewBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(previewBmp)
            val engine = VectorDrawingEngine(context)
            val normalizedLayer = layer.copy(
                x = 0f,
                y = 0f,
                width = w.toFloat(),
                height = h.toFloat(),
                rotation = 0f,
                scaleX = 1f,
                scaleY = 1f,
                opacity = 1f
            )
            engine.render(canvas, listOf(normalizedLayer), emptySet(), 1f, ToolType.SELECT)
            val hist = PhotoCompositingEngine.computeRgbHistogram(previewBmp, bins = 64)
            previewBmp.recycle()
            hist
        }
        histogram = computed
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_histogram_card"),
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Live RGB Histogram", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    val h = histogram
                    if (h != null) {
                        Text(
                            "Luma ${(h.meanBrightness * 100f).roundToInt()}%  •  Shd ${h.clippedShadowsPct.roundToInt()}%  •  Hlt ${h.clippedHighlightsPct.roundToInt()}%",
                            fontSize = 10.sp,
                            fontFamily = MonoFontFamily,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
                FilterChip(
                    selected = beforeAfterEnabled,
                    onClick = onToggleBeforeAfter,
                    label = { Text(if (beforeAfterEnabled) "Wipe On" else "Before/After", fontSize = 11.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Compare, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("toggle_before_after_btn")
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colorScheme.surfaceContainerLowest)
                    .border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            ) {
                val gridColor = colorScheme.outlineVariant.copy(alpha = 0.4f)
                val lumaFill = colorScheme.onSurface.copy(alpha = 0.16f)
                val lumaStroke = colorScheme.onSurface.copy(alpha = 0.80f)
                Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp)) {
                    // Subtle quarter-tone reference grid
                    for (q in 1..3) {
                        val gx = size.width * (q / 4f)
                        drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                    }

                    val data = histogram ?: return@Canvas
                    fun drawChannel(bins: FloatArray, fill: Color, stroke: Color) {
                        if (bins.size < 2) return
                        val path = Path().apply {
                            moveTo(0f, size.height)
                            bins.forEachIndexed { idx, v ->
                                val x = (idx.toFloat() / (bins.size - 1)) * size.width
                                val y = size.height - (v.coerceIn(0f, 1f) * size.height * 0.94f)
                                lineTo(x, y)
                            }
                            lineTo(size.width, size.height)
                            close()
                        }
                        drawPath(path, color = fill)
                        val linePath = Path().apply {
                            bins.forEachIndexed { idx, v ->
                                val x = (idx.toFloat() / (bins.size - 1)) * size.width
                                val y = size.height - (v.coerceIn(0f, 1f) * size.height * 0.94f)
                                if (idx == 0) moveTo(x, y) else lineTo(x, y)
                            }
                        }
                        drawPath(linePath, color = stroke, style = Stroke(width = 1.6f))
                    }

                    drawChannel(data.red, Color(0x45FF5252), Color(0xCCFF5252))
                    drawChannel(data.green, Color(0x454CAF50), Color(0xCC4CAF50))
                    drawChannel(data.blue, Color(0x45448AFF), Color(0xCC448AFF))
                    drawChannel(data.luma, lumaFill, lumaStroke)
                }
            }
        }
    }
}

/**
 * One-Tap Offline Subject Background Removal Card for Image Layers.
 * Runs multi-cue border K-Means + exterior flood segmentation with soft edge feathering.
 */
@Composable
fun BackgroundRemovalCard(
    layer: DesignLayer,
    onCommitCutout: (String) -> Unit,
    modifier: Modifier = Modifier,
    bgCutoutBrushMode: CutoutBrushMode = CutoutBrushMode.NONE,
    bgCutoutBrushSize: Float = 28f,
    bgCutoutKeepStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    bgCutoutRemoveStrokes: List<List<Pair<Float, Float>>> = emptyList(),
    onIntent: (EditorIntent) -> Unit = {}
) {
    if (layer.type != LayerType.IMAGE || layer.imageAssetUri.isNullOrBlank()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    var sensitivity by remember(layer.id) { mutableFloatStateOf(0.55f) }
    var featherPx by remember(layer.id) { mutableFloatStateOf(2.0f) }
    var decontaminate by remember(layer.id) { mutableFloatStateOf(0.35f) }
    var isProcessing by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("background_removal_card"),
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text("Offline Cutout (BG Removal)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text("100% Local", fontSize = 10.sp, color = colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }

            // Interactive Keep (+) & Remove (-) Canvas Refinement Brushes
            Text(
                text = "Interactive Canvas Cutout Brushes (Paint Guide Seeds)",
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CutoutBrushMode.entries.forEach { mode ->
                    FilterChip(
                        selected = bgCutoutBrushMode == mode,
                        onClick = {
                            val next = if (bgCutoutBrushMode == mode && mode != CutoutBrushMode.NONE) CutoutBrushMode.NONE else mode
                            onIntent(EditorIntent.SetBgCutoutBrushMode(next))
                        },
                        label = { Text(mode.label, fontSize = 11.sp) },
                        modifier = Modifier.testTag("bg_cutout_brush_${mode.name.lowercase()}")
                    )
                }
                if (bgCutoutKeepStrokes.isNotEmpty() || bgCutoutRemoveStrokes.isNotEmpty()) {
                    TextButton(
                        onClick = { onIntent(EditorIntent.ClearBgCutoutSeedStrokes) },
                        modifier = Modifier.testTag("bg_cutout_clear_strokes")
                    ) {
                        Text(
                            text = "Clear (${bgCutoutKeepStrokes.size + bgCutoutRemoveStrokes.size})",
                            fontSize = 11.sp
                        )
                    }
                }
            }
            if (bgCutoutBrushMode != CutoutBrushMode.NONE) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Seed Brush Size", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    Text("${bgCutoutBrushSize.roundToInt()} px", fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                StudioSlider(
                    value = bgCutoutBrushSize,
                    onValueChange = { onIntent(EditorIntent.SetBgCutoutBrushSize(it)) },
                    valueRange = 8f..72f,
                    modifier = Modifier.fillMaxWidth().testTag("bg_cutout_brush_size_slider")
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sensitivity", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                Text("${(sensitivity * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = MonoFontFamily)
            }
            StudioSlider(
                value = sensitivity,
                onValueChange = { sensitivity = it },
                valueRange = 0.15f..0.95f,
                modifier = Modifier.fillMaxWidth().testTag("bg_remove_sensitivity_slider")
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Edge Feather", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                Text("${"%.1f".format(featherPx)} px", fontSize = 11.sp, fontFamily = MonoFontFamily)
            }
            StudioSlider(
                value = featherPx,
                onValueChange = { featherPx = it },
                valueRange = 0f..6f,
                modifier = Modifier.fillMaxWidth().testTag("bg_remove_feather_slider")
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Halo Decontamination", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                Text("${(decontaminate * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = MonoFontFamily)
            }
            StudioSlider(
                value = decontaminate,
                onValueChange = { decontaminate = it },
                valueRange = 0f..1f,
                modifier = Modifier.fillMaxWidth().testTag("bg_remove_decontaminate_slider")
            )

            Button(
                onClick = {
                    if (isProcessing) return@Button
                    isProcessing = true
                    val keepSnap = bgCutoutKeepStrokes
                    val removeSnap = bgCutoutRemoveStrokes
                    val radiusNorm = (bgCutoutBrushSize / maxOf(layer.width, layer.height).coerceAtLeast(100f)).coerceIn(0.015f, 0.12f)
                    scope.launch {
                        val newUri = withContext(Dispatchers.Default) {
                            val src = loadLayerBitmapForRetouch(context, layer.imageAssetUri, maxDim = 1024) ?: return@withContext null
                            val cutout = PhotoCompositingEngine.removeBackgroundWithSeedStrokes(
                                source = src,
                                sensitivity = sensitivity,
                                featherPx = featherPx,
                                decontaminate = decontaminate,
                                keepStrokesNorm = keepSnap,
                                removeStrokesNorm = removeSnap,
                                brushRadiusNorm = radiusNorm
                            )
                            val saved = ProRetouchEngine.persistRetouchedBitmap(context, cutout)
                            cutout.recycle()
                            src.recycle()
                            saved
                        }
                        isProcessing = false
                        if (newUri != null) {
                            onIntent(EditorIntent.SetBgCutoutBrushMode(CutoutBrushMode.NONE))
                            onIntent(EditorIntent.ClearBgCutoutSeedStrokes)
                            onCommitCutout(newUri)
                            Toast.makeText(context, "Background removed (Undoable)", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Could not load image for cutout", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isProcessing,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("remove_bg_offline_btn")
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Segmenting Subject...", fontSize = 12.sp)
                } else {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (bgCutoutKeepStrokes.isNotEmpty() || bgCutoutRemoveStrokes.isNotEmpty()) {
                            "Apply Guided Cutout"
                        } else {
                            "One-Tap Remove Background"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
