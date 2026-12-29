package com.example.ui.editor

import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.FileProvider
import com.example.data.model.*
import com.example.ui.canvas.PixelVectCanvas
import com.example.ui.canvas.ProRetouchEngine
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.canvas.loadLayerBitmapForRetouch
import com.example.ui.theme.LocalNativeDensity
import com.example.ui.theme.LocalStudioLayoutClass
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioLayoutClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val layoutClass = LocalStudioLayoutClass.current
    val postureInfo = com.example.ui.theme.LocalStudioPosture.current
    val isWideLayout = layoutClass != StudioLayoutClass.COMPACT
    val nativeDensity = LocalNativeDensity.current

    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Persist an atomic crash-recovery checkpoint whenever the app backgrounds
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                viewModel.writeRecoveryCheckpointNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Zero-permission Android Photo Picker for importing image layers (preserves natural aspect ratio, off-main-thread I/O)
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val artboardW = state.artboardWidth
            val artboardH = state.artboardHeight
            val imgCount = state.layers.count { it.type == LayerType.IMAGE } + 1
            scope.launch(Dispatchers.IO) {
                try {
                    val contentResolver = context.contentResolver
                    val imagesDir = File(context.filesDir, "images")
                    if (!imagesDir.exists()) imagesDir.mkdirs()

                    val targetFile = File(imagesDir, "img_${System.currentTimeMillis()}.png")
                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(targetFile).use { output -> input.copyTo(output) }
                    }

                    // Decode natural dimensions without loading full bitmap into RAM
                    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(targetFile.absolutePath, opts)
                    val natW = opts.outWidth.takeIf { it > 0 }?.toFloat() ?: 300f
                    val natH = opts.outHeight.takeIf { it > 0 }?.toFloat() ?: 300f
                    val maxW = (artboardW * 0.65f).coerceAtLeast(180f)
                    val maxH = (artboardH * 0.65f).coerceAtLeast(180f)
                    val scale = minOf(maxW / natW, maxH / natH, 1f).let {
                        if (natW < 120f && natH < 120f) minOf(maxW / natW, maxH / natH) else it
                    }
                    val finalW = (natW * scale).coerceAtLeast(48f)
                    val finalH = (natH * scale).coerceAtLeast(48f)

                    val localUri = Uri.fromFile(targetFile).toString()
                    val newImgLayer = DesignLayer(
                        id = java.util.UUID.randomUUID().toString(),
                        name = "Photo Layer $imgCount",
                        type = LayerType.IMAGE,
                        x = (artboardW - finalW) / 2f,
                        y = (artboardH - finalH) / 2f,
                        width = finalW,
                        height = finalH,
                        aspectLocked = true,
                        imageAssetUri = localUri
                    )
                    withContext(Dispatchers.Main) {
                        viewModel.handleIntent(EditorIntent.AddLayer(LayerType.IMAGE, newImgLayer))
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT))
                        Toast.makeText(context, "Image layer added (${natW.toInt()}×${natH.toInt()})", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Failed to load image", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // Zero-permission Android Photo Picker for custom photo Texture Fill inside Text/Shapes
    val texturePhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val selectedId = state.selectedIds.firstOrNull()
            scope.launch(Dispatchers.IO) {
                try {
                    val texturesDir = File(context.filesDir, "textures")
                    if (!texturesDir.exists()) texturesDir.mkdirs()
                    val targetFile = File(texturesDir, "tex_${System.currentTimeMillis()}.png")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(targetFile).use { output -> input.copyTo(output) }
                    }
                    val localUri = Uri.fromFile(targetFile).toString()
                    withContext(Dispatchers.Main) {
                        val targetLayer = viewModel.state.value.layers.find { it.id == selectedId }
                        if (targetLayer != null) {
                            viewModel.handleIntent(
                                EditorIntent.UpdateLayer(
                                    targetLayer.copy(
                                        fillEnabled = true,
                                        fillType = FillType.TEXTURE,
                                        textureType = "image",
                                        textureImageUri = localUri
                                    ),
                                    saveUndo = true
                                )
                            )
                            Toast.makeText(context, "Photo texture applied", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Failed to apply photo texture", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // Zero-permission Android Photo Picker for Canvas Photo Background
    val artboardPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val bgDir = File(context.filesDir, "backgrounds")
                    if (!bgDir.exists()) bgDir.mkdirs()
                    val targetFile = File(bgDir, "bg_${System.currentTimeMillis()}.png")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(targetFile).use { output -> input.copyTo(output) }
                    }
                    val localUri = Uri.fromFile(targetFile).toString()
                    withContext(Dispatchers.Main) {
                        viewModel.handleIntent(
                            EditorIntent.UpdateArtboardBackground(
                                bgType = ArtboardBackgroundType.IMAGE,
                                imageUri = localUri
                            )
                        )
                        Toast.makeText(context, "Canvas photo background set", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Failed to load background photo", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // Zero-permission Direct In-App Camera Capture via system TakePicture + FileProvider
    val retouchScope = rememberCoroutineScope()
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraTarget by remember { mutableStateOf("LAYER") }
    var activePathHandleMode by remember { mutableStateOf(com.example.data.model.PathHandleMode.SMOOTH) }

    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val srcFile = pendingCameraFile
        if (success && srcFile != null && srcFile.exists() && srcFile.length() > 0L) {
            val captureTarget = pendingCameraTarget
            val artboardW = state.artboardWidth
            val artboardH = state.artboardHeight
            val imgCount = state.layers.count { it.type == LayerType.IMAGE } + 1
            scope.launch(Dispatchers.IO) {
                try {
                    if (captureTarget == "BACKGROUND") {
                        val bgDir = File(context.filesDir, "backgrounds").apply { mkdirs() }
                        val targetFile = File(bgDir, "cam_bg_${System.currentTimeMillis()}.jpg")
                        srcFile.copyTo(targetFile, overwrite = true)
                        val localUri = Uri.fromFile(targetFile).toString()
                        withContext(Dispatchers.Main) {
                            viewModel.handleIntent(
                                EditorIntent.UpdateArtboardBackground(
                                    bgType = ArtboardBackgroundType.IMAGE,
                                    imageUri = localUri
                                )
                            )
                            Toast.makeText(context, "Camera photo applied as background", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        val importsDir = File(context.filesDir, "imports").apply { mkdirs() }
                        val targetFile = File(importsDir, "cam_${System.currentTimeMillis()}.jpg")
                        srcFile.copyTo(targetFile, overwrite = true)
                        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeFile(targetFile.absolutePath, opts)
                        val ratio = if (opts.outWidth > 0 && opts.outHeight > 0) {
                            opts.outWidth.toFloat() / opts.outHeight.toFloat()
                        } else 1f
                        val baseW = (artboardW * 0.55f).coerceIn(180f, 540f)
                        val baseH = (baseW / ratio).coerceIn(120f, artboardH * 0.75f)
                        val layer = DesignLayer(
                            id = java.util.UUID.randomUUID().toString(),
                            name = "Camera Photo $imgCount",
                            type = LayerType.IMAGE,
                            x = (artboardW - baseW) * 0.5f,
                            y = (artboardH - baseH) * 0.5f,
                            width = baseW,
                            height = baseH,
                            aspectLocked = true,
                            imageAssetUri = Uri.fromFile(targetFile).toString()
                        )
                        withContext(Dispatchers.Main) {
                            viewModel.handleIntent(EditorIntent.AddLayer(LayerType.IMAGE, layer))
                            Toast.makeText(context, "Camera photo added to canvas", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Failed to import captured photo", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun launchCameraCapture(target: String) {
        try {
            val camDir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
            val tempFile = File(camDir, "capture_${System.currentTimeMillis()}.jpg")
            pendingCameraFile = tempFile
            pendingCameraTarget = target
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                tempFile
            )
            cameraCaptureLauncher.launch(contentUri)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Camera unavailable on this device", Toast.LENGTH_SHORT).show()
        }
    }

    // Zero-permission SAF SVG Vector File Importer
    val svgImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val svgXml = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (svgXml.isNullOrBlank()) {
                    Toast.makeText(context, "Empty SVG file", Toast.LENGTH_SHORT).show()
                } else {
                    val result = parseSvgToLayers(svgXml)
                    if (result.layers.isEmpty()) {
                        Toast.makeText(context, "No supported vector shapes found in SVG", Toast.LENGTH_LONG).show()
                    } else {
                        viewModel.handleIntent(EditorIntent.InsertLayers(result.layers, result.width, result.height))
                        Toast.makeText(context, "Imported ${result.layers.size} SVG vector layers", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "SVG import failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    var customFontsCount by remember { mutableStateOf(0) }
    var fontScanTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(fontScanTrigger) {
        customFontsCount = CustomFontManager.listImportedFonts(context).size
    }

    val singleFontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val importedName = CustomFontManager.importFontFromUri(context, uri)
            if (importedName != null) {
                fontScanTrigger++
                val currentSel = state.layers.find { it.id == state.selectedIds.firstOrNull() }
                if (currentSel != null && currentSel.type == LayerType.TEXT) {
                    viewModel.handleIntent(
                        EditorIntent.UpdateLayer(currentSel.copy(fontName = importedName), saveUndo = true)
                    )
                }
                Toast.makeText(context, "Imported font '$importedName'", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Please select a valid .ttf or .otf font file", Toast.LENGTH_LONG).show()
            }
        }
    }

    val folderFontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                val contentResolver = context.contentResolver
                val fontsDir = File(context.filesDir, "fonts")
                if (!fontsDir.exists()) fontsDir.mkdirs()
                val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
                var copied = 0
                contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME
                    ),
                    null, null, null
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(idCol)
                        val name = cursor.getString(nameCol) ?: ""
                        val lower = name.lowercase()
                        if (lower.endsWith(".ttf") || lower.endsWith(".otf")) {
                            val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val targetFile = File(fontsDir, name)
                            contentResolver.openInputStream(fileUri)?.use { input ->
                                FileOutputStream(targetFile).use { output -> input.copyTo(output) }
                            }
                            copied++
                        }
                    }
                }
                fontScanTrigger++
                Toast.makeText(context, "Imported $copied .ttf/.otf fonts", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Font folder scan failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Adaptive panel visibility & dialog states
    var showLayersPanel by remember(layoutClass) { mutableStateOf(layoutClass == StudioLayoutClass.EXPANDED) }
    var showInspectorPanel by remember(layoutClass) { mutableStateOf(isWideLayout) }
    var showShapePickerMenu by remember { mutableStateOf(false) }
    var showInsertMediaDialog by remember { mutableStateOf(false) }
    var showVectorGenerators by remember { mutableStateOf(false) }
    var showCommandPalette by remember { mutableStateOf(false) }
    var showKeyboardShortcutsDialog by remember { mutableStateOf(false) }
    var showInEditorVectorizer by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showExportSplitMenu by remember { mutableStateOf(false) }
    var showClipboardMenu by remember { mutableStateOf(false) }
    var showZoomMenu by remember { mutableStateOf(false) }
    var showViewOptionsMenu by remember { mutableStateOf(false) }
    var showCompactOverflowMenu by remember { mutableStateOf(false) }
    var showCompactQuickBar by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showRepeatDialog by remember { mutableStateOf(false) }
    var showCustomBrushStudio by remember { mutableStateOf(false) }
    var showPatternMaker by remember { mutableStateOf(false) }
    var showMotionTimeline by remember { mutableStateOf(false) }
    var motionPlayheadMs by remember { mutableIntStateOf(0) }
    var motionIsPlaying by remember { mutableStateOf(false) }
    var showBrandKitDialog by remember { mutableStateOf(false) }
    var editingTextLayer by remember { mutableStateOf<DesignLayer?>(null) }

    val selectedLayer = remember(state.layers, state.selectedIds) {
        state.layers.find { it.id == state.selectedIds.firstOrNull() }
    }
    val shapeTools = remember {
        setOf(
            ToolType.RECTANGLE, ToolType.CIRCLE, ToolType.TRIANGLE, ToolType.POLYGON,
            ToolType.STAR, ToolType.COG, ToolType.CLOUD, ToolType.DONUT,
            ToolType.ARROW, ToolType.HEART, ToolType.CALLOUT, ToolType.CROSS, ToolType.SHIELD,
            ToolType.ISOMETRIC_CUBE
        )
    }

    val handleToolSelection: (ToolType) -> Unit = { tool ->
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        if (tool == ToolType.RECTANGLE) {
            showShapePickerMenu = true
        } else {
            viewModel.handleIntent(EditorIntent.SetTool(tool))
        }
    }

    val hasModalDialogOpen = editingTextLayer != null ||
        showCommandPalette ||
        showKeyboardShortcutsDialog ||
        showVectorGenerators ||
        state.showExportDialog ||
        state.showColorPicker ||
        showSettingsDialog ||
        showRepeatDialog ||
        showInsertMediaDialog ||
        showCustomBrushStudio ||
        showPatternMaker ||
        showBrandKitDialog

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (keyEvent.isCtrlPressed && keyEvent.key == Key.K) {
                    showCommandPalette = !showCommandPalette
                    return@onPreviewKeyEvent true
                }
                if (keyEvent.isCtrlPressed && keyEvent.key == Key.Slash) {
                    showKeyboardShortcutsDialog = !showKeyboardShortcutsDialog
                    return@onPreviewKeyEvent true
                }
                if (hasModalDialogOpen) return@onPreviewKeyEvent false

                when {
                    keyEvent.isCtrlPressed && keyEvent.isShiftPressed && keyEvent.key == Key.Z -> {
                        viewModel.handleIntent(EditorIntent.Redo); true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.Y -> {
                        viewModel.handleIntent(EditorIntent.Redo); true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.Z -> {
                        viewModel.handleIntent(EditorIntent.Undo); true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.C -> {
                        if (state.selectedIds.isNotEmpty()) viewModel.handleIntent(EditorIntent.CopySelected); true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.X -> {
                        if (state.selectedIds.isNotEmpty()) viewModel.handleIntent(EditorIntent.CutSelected); true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.V -> {
                        if (state.clipboardCount > 0) viewModel.handleIntent(EditorIntent.PasteSelected); true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.D -> {
                        if (state.selectedIds.isNotEmpty()) viewModel.handleIntent(EditorIntent.DuplicateSelected); true
                    }
                    keyEvent.isCtrlPressed && keyEvent.isShiftPressed && keyEvent.key == Key.G -> {
                        viewModel.handleIntent(EditorIntent.UngroupSelected); true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.G -> {
                        if (state.selectedIds.size >= 2) viewModel.handleIntent(EditorIntent.GroupSelected); true
                    }
                    !keyEvent.isCtrlPressed && keyEvent.isShiftPressed && keyEvent.key == Key.W -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.WIDTH_TOOL)); true
                    }
                    !keyEvent.isCtrlPressed && keyEvent.isShiftPressed && keyEvent.key == Key.M -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.SHAPE_BUILDER)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.V -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.M -> {
                        viewModel.handleIntent(EditorIntent.SetMarqueeSelectMode(!state.marqueeSelectMode)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.I -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.EYEDROPPER)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.P -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.PEN)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.T -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.TEXT)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.R -> {
                        handleToolSelection(ToolType.RECTANGLE); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.B -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.PENCIL)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.E -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.ERASER)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.W -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.MAGIC_WAND)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.L -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.LASSO)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.S -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.CLONE_STAMP)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.Q -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.LIQUIFY)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.C -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.SCISSORS)); true
                    }
                    !keyEvent.isCtrlPressed && !keyEvent.isShiftPressed && keyEvent.key == Key.K -> {
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.KNIFE)); true
                    }
                    (keyEvent.key == Key.Delete || keyEvent.key == Key.Backspace) && state.selectedIds.isNotEmpty() -> {
                        viewModel.handleIntent(EditorIntent.DeleteSelected); true
                    }
                    keyEvent.key == Key.DirectionLeft && state.selectedIds.isNotEmpty() -> {
                        viewModel.handleIntent(EditorIntent.NudgeSelected(-state.nudgeStepPx, 0f)); true
                    }
                    keyEvent.key == Key.DirectionRight && state.selectedIds.isNotEmpty() -> {
                        viewModel.handleIntent(EditorIntent.NudgeSelected(state.nudgeStepPx, 0f)); true
                    }
                    keyEvent.key == Key.DirectionUp && state.selectedIds.isNotEmpty() -> {
                        viewModel.handleIntent(EditorIntent.NudgeSelected(0f, -state.nudgeStepPx)); true
                    }
                    keyEvent.key == Key.DirectionDown && state.selectedIds.isNotEmpty() -> {
                        viewModel.handleIntent(EditorIntent.NudgeSelected(0f, state.nudgeStepPx)); true
                    }
                    else -> false
                }
            },
        containerColor = colorScheme.surfaceVariant,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colorScheme.surfaceContainer,
                    titleContentColor = colorScheme.onSurface,
                    navigationIconContentColor = colorScheme.onSurface,
                    actionIconContentColor = colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Dashboard"
                        )
                    }
                },
                title = {
                    Column(
                        modifier = Modifier
                            .clickable {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                viewModel.handleIntent(EditorIntent.ClearSelection)
                                showInspectorPanel = true
                            }
                            .testTag("editor_artboard_title")
                    ) {
                        Text(
                            text = state.projectName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isWideLayout) {
                                "${state.artboardWidth.toInt()} × ${state.artboardHeight.toInt()} px"
                            } else {
                                "${state.artboardWidth.toInt()}×${state.artboardHeight.toInt()}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            val next = !showLayersPanel
                            showLayersPanel = next
                            if (next && layoutClass != StudioLayoutClass.EXPANDED) {
                                showInspectorPanel = false
                            }
                        },
                        modifier = Modifier.testTag("editor_layers_toggle")
                    ) {
                        Icon(
                            imageVector = if (showLayersPanel) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Layers,
                            contentDescription = "Toggle Layers Panel",
                            tint = if (showLayersPanel) colorScheme.primary else colorScheme.onSurface
                        )
                    }

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            viewModel.handleIntent(EditorIntent.Undo)
                        },
                        enabled = state.canUndo,
                        modifier = Modifier.testTag("editor_undo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            viewModel.handleIntent(EditorIntent.Redo)
                        },
                        enabled = state.canRedo,
                        modifier = Modifier.testTag("editor_redo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }

                    if (isWideLayout) {
                        // Dedicated Clipboard Menu (Copy / Cut / Paste / Duplicate)
                        Box {
                            IconButton(
                                onClick = { showClipboardMenu = true },
                                modifier = Modifier.testTag("editor_clipboard_button")
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (state.clipboardCount > 0) {
                                            Badge { Text("${state.clipboardCount}") }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Clipboard Actions")
                                }
                            }
                            DropdownMenu(
                                expanded = showClipboardMenu,
                                onDismissRequest = { showClipboardMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Copy Selection") },
                                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                    enabled = state.selectedIds.isNotEmpty(),
                                    onClick = {
                                        showClipboardMenu = false
                                        viewModel.handleIntent(EditorIntent.CopySelected)
                                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Cut Selection") },
                                    leadingIcon = { Icon(Icons.Default.ContentCut, contentDescription = null) },
                                    enabled = state.selectedIds.isNotEmpty(),
                                    onClick = {
                                        showClipboardMenu = false
                                        viewModel.handleIntent(EditorIntent.CutSelected)
                                        Toast.makeText(context, "Cut to clipboard", Toast.LENGTH_SHORT).show()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Paste (${state.clipboardCount})") },
                                    leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null) },
                                    enabled = state.clipboardCount > 0,
                                    onClick = {
                                        showClipboardMenu = false
                                        viewModel.handleIntent(EditorIntent.PasteSelected)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Duplicate Selection") },
                                    leadingIcon = { Icon(Icons.Default.ControlPointDuplicate, contentDescription = null) },
                                    enabled = state.selectedIds.isNotEmpty(),
                                    onClick = {
                                        showClipboardMenu = false
                                        viewModel.handleIntent(EditorIntent.DuplicateSelected)
                                    }
                                )
                            }
                        }

                        // Zoom Pill + Fit to Screen menu
                        Box {
                            Surface(
                                onClick = { showZoomMenu = true },
                                color = colorScheme.surfaceContainerHighest,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("editor_zoom_pill")
                            ) {
                                Text(
                                    text = "${(state.zoom * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily,
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showZoomMenu,
                                onDismissRequest = { showZoomMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Fit Artboard to Screen") },
                                    leadingIcon = { Icon(Icons.Default.FitScreen, contentDescription = null) },
                                    onClick = {
                                        showZoomMenu = false
                                        viewModel.handleIntent(EditorIntent.RequestFitArtboard)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Zoom In (+${(state.zoomStep * 100).roundToInt()}%)") },
                                    leadingIcon = { Icon(Icons.Default.ZoomIn, contentDescription = null) },
                                    onClick = {
                                        showZoomMenu = false
                                        viewModel.handleIntent(EditorIntent.SetZoom(state.zoom + state.zoomStep))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Zoom Out (-${(state.zoomStep * 100).roundToInt()}%)") },
                                    leadingIcon = { Icon(Icons.Default.ZoomOut, contentDescription = null) },
                                    onClick = {
                                        showZoomMenu = false
                                        viewModel.handleIntent(EditorIntent.SetZoom(state.zoom - state.zoomStep))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Actual Size (100%)") },
                                    leadingIcon = { Icon(Icons.Default.CenterFocusStrong, contentDescription = null) },
                                    onClick = {
                                        showZoomMenu = false
                                        viewModel.handleIntent(EditorIntent.SetZoom(1f))
                                    }
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                val next = !showInspectorPanel
                                showInspectorPanel = next
                                if (next && layoutClass != StudioLayoutClass.EXPANDED) {
                                    showLayersPanel = false
                                }
                            },
                            modifier = Modifier.testTag("editor_inspector_toggle_top")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Toggle Inspector",
                                tint = if (showInspectorPanel) colorScheme.primary else colorScheme.onSurface
                            )
                        }

                        // Unified Studio & View Menu (keeps TopAppBar clean without losing any feature)
                        Box {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    showViewOptionsMenu = true
                                },
                                modifier = Modifier.testTag("editor_view_options_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Studio & View Menu",
                                    tint = if (state.wireframeMode || state.showRulers || state.showArtboardStrip) colorScheme.primary else colorScheme.onSurface
                                )
                            }
                            DropdownMenu(
                                expanded = showViewOptionsMenu,
                                onDismissRequest = { showViewOptionsMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Command Palette (Ctrl+K)") },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        showCommandPalette = true
                                    },
                                    modifier = Modifier.testTag("editor_command_palette_button")
                                )
                                DropdownMenuItem(
                                    text = { Text("Custom Brush Studio") },
                                    leadingIcon = { Icon(Icons.Default.Brush, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        showCustomBrushStudio = true
                                    },
                                    modifier = Modifier.testTag("editor_custom_brush_studio_menu")
                                )
                                DropdownMenuItem(
                                    text = { Text("Seamless Pattern Maker") },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesomeMosaic, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        showPatternMaker = true
                                    },
                                    modifier = Modifier.testTag("editor_pattern_maker_menu")
                                )
                                DropdownMenuItem(
                                    text = { Text("Visual History Timeline") },
                                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        showHistorySheet = true
                                    },
                                    modifier = Modifier.testTag("editor_history_button")
                                )
                                DropdownMenuItem(
                                    text = { Text(if (showMotionTimeline) "✓ Keyframe Motion Timeline" else "Keyframe Motion Timeline") },
                                    leadingIcon = { Icon(Icons.Default.Movie, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        showMotionTimeline = !showMotionTimeline
                                        if (!showMotionTimeline) motionIsPlaying = false
                                    },
                                    modifier = Modifier.testTag("editor_motion_timeline_menu")
                                )
                                DropdownMenuItem(
                                    text = { Text("Offline Brand Kits") },
                                    leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        showBrandKitDialog = true
                                    },
                                    modifier = Modifier.testTag("editor_brand_kits_menu")
                                )
                                DropdownMenuItem(
                                    text = { Text("Artboards / Pages (P${state.activeArtboardIndex + 1}/${state.artboards.size})") },
                                    leadingIcon = { Icon(Icons.Default.ViewCarousel, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleArtboardStrip)
                                    },
                                    modifier = Modifier.testTag("editor_artboards_pill")
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (state.showRulers) "✓ Rulers & Guides" else "Rulers & Guides") },
                                    leadingIcon = { Icon(Icons.Default.Straighten, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleRulers)
                                    },
                                    modifier = Modifier.testTag("view_toggle_rulers")
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.wireframeMode) "✓ Wireframe Outline" else "Wireframe Outline") },
                                    leadingIcon = { Icon(Icons.Default.BorderClear, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleWireframeMode)
                                    },
                                    modifier = Modifier.testTag("view_toggle_wireframe")
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.gridEnabled) "✓ Alignment Grid" else "Alignment Grid") },
                                    leadingIcon = { Icon(Icons.Default.Grid4x4, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleGrid)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.snapEnabled) "✓ Smart Snap" else "Smart Snap") },
                                    leadingIcon = { Icon(Icons.Default.CenterFocusWeak, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleSnap)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.smartGuidesEnabled) "✓ Smart Guides & Spacing" else "Smart Guides & Spacing") },
                                    leadingIcon = { Icon(Icons.Default.Straighten, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleSmartGuides)
                                    },
                                    modifier = Modifier.testTag("smart_guides_toggle")
                                )
                                DropdownMenuItem(
                                    text = { Text("Perspective Grid: ${state.perspectiveGridMode.label}") },
                                    leadingIcon = { Icon(Icons.Default.GridOn, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        val all = PerspectiveGridMode.values()
                                        val next = all[(state.perspectiveGridMode.ordinal + 1) % all.size]
                                        viewModel.handleIntent(EditorIntent.SetPerspectiveGridMode(next))
                                    },
                                    modifier = Modifier.testTag("view_cycle_perspective_grid")
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.beforeAfterSplitEnabled) "✓ Before / After Split Wipe" else "Before / After Split Wipe") },
                                    leadingIcon = { Icon(Icons.Default.Compare, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleBeforeAfterSplit)
                                    },
                                    modifier = Modifier.testTag("view_toggle_before_after")
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Add Center H-Guide") },
                                    leadingIcon = { Icon(Icons.Default.HorizontalRule, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        if (!state.showRulers) viewModel.handleIntent(EditorIntent.ToggleRulers)
                                        viewModel.handleIntent(EditorIntent.AddGuide(true, state.artboardHeight / 2f))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Add Center V-Guide") },
                                    leadingIcon = { Icon(Icons.Default.MoreVert, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        if (!state.showRulers) viewModel.handleIntent(EditorIntent.ToggleRulers)
                                        viewModel.handleIntent(EditorIntent.AddGuide(false, state.artboardWidth / 2f))
                                    }
                                )
                                if (state.horizontalGuides.isNotEmpty() || state.verticalGuides.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Clear All Guides", color = colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Default.ClearAll, contentDescription = null, tint = colorScheme.error) },
                                        onClick = {
                                            showViewOptionsMenu = false
                                            viewModel.handleIntent(EditorIntent.ClearGuides)
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Studio Settings") },
                                    leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                    onClick = {
                                        showViewOptionsMenu = false
                                        showSettingsDialog = true
                                    },
                                    modifier = Modifier.testTag("editor_settings_button")
                                )
                            }
                        }
                    } else {
                        // Compact Phone Overflow Menu (keeps Layers, Undo/Redo, Export, & More cleanly uncrowded)
                        Box {
                            IconButton(
                                onClick = { showCompactOverflowMenu = true },
                                modifier = Modifier.testTag("editor_more_menu_button")
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Canvas & Studio Menu")
                            }
                            DropdownMenu(
                                expanded = showCompactOverflowMenu,
                                onDismissRequest = { showCompactOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Visual History Timeline") },
                                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        showHistorySheet = true
                                    },
                                    modifier = Modifier.testTag("editor_history_button")
                                )
                                DropdownMenuItem(
                                    text = { Text("Command Palette (Ctrl+K)") },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        showCommandPalette = true
                                    },
                                    modifier = Modifier.testTag("compact_command_palette_item")
                                )
                                DropdownMenuItem(
                                    text = { Text(if (showMotionTimeline) "✓ Keyframe Motion Timeline" else "Keyframe Motion Timeline") },
                                    leadingIcon = { Icon(Icons.Default.Movie, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        showMotionTimeline = !showMotionTimeline
                                        if (!showMotionTimeline) motionIsPlaying = false
                                    },
                                    modifier = Modifier.testTag("compact_motion_timeline_item")
                                )
                                DropdownMenuItem(
                                    text = { Text("Offline Brand Kits") },
                                    leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        showBrandKitDialog = true
                                    },
                                    modifier = Modifier.testTag("compact_brand_kits_item")
                                )
                                DropdownMenuItem(
                                    text = { Text("QR Code & Vector Callouts...") },
                                    leadingIcon = { Icon(Icons.Default.QrCode2, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        showVectorGenerators = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Perspective Grid: ${state.perspectiveGridMode.label}") },
                                    leadingIcon = { Icon(Icons.Default.GridOn, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        val all = PerspectiveGridMode.values()
                                        val next = all[(state.perspectiveGridMode.ordinal + 1) % all.size]
                                        viewModel.handleIntent(EditorIntent.SetPerspectiveGridMode(next))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.beforeAfterSplitEnabled) "✓ Before / After Wipe" else "Before / After Wipe") },
                                    leadingIcon = { Icon(Icons.Default.Compare, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleBeforeAfterSplit)
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Artboards / Pages (${state.artboards.size})") },
                                    leadingIcon = { Icon(Icons.Default.ViewCarousel, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleArtboardStrip)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Fit Artboard (${(state.zoom * 100).roundToInt()}%)") },
                                    leadingIcon = { Icon(Icons.Default.FitScreen, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        viewModel.handleIntent(EditorIntent.RequestFitArtboard)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.showRulers) "✓ Rulers & Guides" else "Rulers & Guides") },
                                    leadingIcon = { Icon(Icons.Default.Straighten, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleRulers)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.wireframeMode) "✓ Wireframe Outline" else "Wireframe Outline") },
                                    leadingIcon = { Icon(Icons.Default.BorderClear, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleWireframeMode)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.gridEnabled) "✓ Alignment Grid" else "Alignment Grid") },
                                    leadingIcon = { Icon(Icons.Default.Grid4x4, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleGrid)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.snapEnabled) "✓ Smart Snap" else "Smart Snap") },
                                    leadingIcon = { Icon(Icons.Default.CenterFocusWeak, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        viewModel.handleIntent(EditorIntent.ToggleSnap)
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Copy Selection") },
                                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                    enabled = state.selectedIds.isNotEmpty(),
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        viewModel.handleIntent(EditorIntent.CopySelected)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Paste (${state.clipboardCount})") },
                                    leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null) },
                                    enabled = state.clipboardCount > 0,
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        viewModel.handleIntent(EditorIntent.PasteSelected)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Repeat Object...") },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesomeMotion, contentDescription = null) },
                                    enabled = selectedLayer != null,
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        showRepeatDialog = true
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Studio Settings") },
                                    leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                    onClick = {
                                        showCompactOverflowMenu = false
                                        showSettingsDialog = true
                                    }
                                )
                            }
                        }
                    }

                    // Material 3 Expressive SplitButton for Export + Quick Export Menu
                    Box(modifier = Modifier.padding(end = if (isWideLayout) 8.dp else 4.dp)) {
                        SplitButtonLayout(
                            leadingButton = {
                                SplitButtonDefaults.LeadingButton(
                                    onClick = { viewModel.handleIntent(EditorIntent.ShowExport(true)) },
                                    contentPadding = PaddingValues(horizontal = if (isWideLayout) 16.dp else 10.dp),
                                    modifier = Modifier.testTag("editor_export_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.IosShare,
                                        contentDescription = "Export Artwork",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    if (isWideLayout) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Export", fontWeight = FontWeight.Bold)
                                    }
                                }
                            },
                            trailingButton = {
                                SplitButtonDefaults.TrailingButton(
                                    checked = showExportSplitMenu,
                                    onCheckedChange = { showExportSplitMenu = it },
                                    contentPadding = PaddingValues(horizontal = if (isWideLayout) 12.dp else 4.dp),
                                    modifier = Modifier.testTag("editor_export_split_menu_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Quick Export Options",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        )

                        DropdownMenu(
                            expanded = showExportSplitMenu,
                            onDismissRequest = { showExportSplitMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Export Studio...") },
                                leadingIcon = { Icon(Icons.Default.IosShare, contentDescription = null) },
                                onClick = {
                                    showExportSplitMenu = false
                                    viewModel.handleIntent(EditorIntent.ShowExport(true))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Quick Export PNG (2x)") },
                                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                                onClick = {
                                    showExportSplitMenu = false
                                    scope.launch {
                                        val ok = quickExportArtwork(
                                            context = context,
                                            layers = state.layers,
                                            artboardWidth = state.artboardWidth,
                                            artboardHeight = state.artboardHeight,
                                            artboardColor = state.artboardColor,
                                            artboardBgType = state.artboardBgType,
                                            artboardColorEnd = state.artboardColorEnd,
                                            artboardGradientAngle = state.artboardGradientAngle,
                                            artboardImageUri = state.artboardImageUri,
                                            projectName = state.projectName,
                                            format = "PNG",
                                            scale = 2f,
                                            transparentBg = state.artboardBgType == ArtboardBackgroundType.TRANSPARENT
                                        )
                                        Toast.makeText(
                                            context,
                                            if (ok) "Saved 2x PNG to Pictures/PixelVect" else "Quick PNG export failed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Quick Export JPG (90%)") },
                                leadingIcon = { Icon(Icons.Default.Photo, contentDescription = null) },
                                onClick = {
                                    showExportSplitMenu = false
                                    scope.launch {
                                        val ok = quickExportArtwork(
                                            context = context,
                                            layers = state.layers,
                                            artboardWidth = state.artboardWidth,
                                            artboardHeight = state.artboardHeight,
                                            artboardColor = state.artboardColor,
                                            artboardBgType = state.artboardBgType,
                                            artboardColorEnd = state.artboardColorEnd,
                                            artboardGradientAngle = state.artboardGradientAngle,
                                            artboardImageUri = state.artboardImageUri,
                                            projectName = state.projectName,
                                            format = "JPG",
                                            scale = 2f,
                                            transparentBg = false
                                        )
                                        Toast.makeText(
                                            context,
                                            if (ok) "Saved 2x JPG to Pictures/PixelVectStudio" else "Quick JPG export failed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Quick Export WebP (90%)") },
                                leadingIcon = { Icon(Icons.Default.HighQuality, contentDescription = null) },
                                onClick = {
                                    showExportSplitMenu = false
                                    scope.launch {
                                        val ok = quickExportArtwork(
                                            context = context,
                                            layers = state.layers,
                                            artboardWidth = state.artboardWidth,
                                            artboardHeight = state.artboardHeight,
                                            artboardColor = state.artboardColor,
                                            artboardBgType = state.artboardBgType,
                                            artboardColorEnd = state.artboardColorEnd,
                                            artboardGradientAngle = state.artboardGradientAngle,
                                            artboardImageUri = state.artboardImageUri,
                                            projectName = state.projectName,
                                            format = "WEBP",
                                            scale = 2f,
                                            transparentBg = state.artboardBgType == ArtboardBackgroundType.TRANSPARENT
                                        )
                                        Toast.makeText(
                                            context,
                                            if (ok) "Saved 2x WebP to Pictures/PixelVectStudio" else "Quick WebP export failed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Quick Export SVG") },
                                leadingIcon = { Icon(Icons.Default.Code, contentDescription = null) },
                                onClick = {
                                    showExportSplitMenu = false
                                    scope.launch {
                                        val ok = quickExportArtwork(
                                            context = context,
                                            layers = state.layers,
                                            artboardWidth = state.artboardWidth,
                                            artboardHeight = state.artboardHeight,
                                            artboardColor = state.artboardColor,
                                            artboardBgType = state.artboardBgType,
                                            artboardColorEnd = state.artboardColorEnd,
                                            artboardGradientAngle = state.artboardGradientAngle,
                                            artboardImageUri = state.artboardImageUri,
                                            projectName = state.projectName,
                                            format = "SVG",
                                            scale = 1f,
                                            transparentBg = state.artboardBgType == ArtboardBackgroundType.TRANSPARENT
                                        )
                                        Toast.makeText(
                                            context,
                                            if (ok) "Saved SVG to Downloads/PixelVectStudio" else "Quick SVG export failed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        val displayedLayers = remember(state.layers, state.motionTimeline, showMotionTimeline, motionPlayheadMs) {
            if (showMotionTimeline && state.motionTimeline.hasKeyframes) {
                MotionTimelineEngine.evaluateLayersAtTime(state.layers, state.motionTimeline, motionPlayheadMs)
            } else {
                state.layers
            }
        }
        val canvasContent: @Composable BoxScope.() -> Unit = {
            CompositionLocalProvider(LocalDensity provides nativeDensity) {
                PixelVectCanvas(
                    layers = displayedLayers,
                    selectedIds = state.selectedIds,
                    activeTool = state.activeTool,
                    zoom = state.zoom,
                    panX = state.panX,
                    panY = state.panY,
                    artboardWidth = state.artboardWidth,
                    artboardHeight = state.artboardHeight,
                    artboardColor = state.artboardColor,
                    artboardBgType = state.artboardBgType,
                    artboardColorEnd = state.artboardColorEnd,
                    artboardGradientAngle = state.artboardGradientAngle,
                    artboardImageUri = state.artboardImageUri,
                    gridEnabled = state.gridEnabled,
                    gridSize = state.gridSize,
                    gridStyle = state.gridStyle,
                    snapEnabled = state.snapEnabled,
                    eraserWidth = state.eraserWidth,
                    maskBrushRestoreMode = state.maskBrushRestoreMode,
                    maskBrushHardness = state.maskBrushHardness,
                    contrastLevel = state.contrastLevel,
                    maximizeTextContrast = state.maximizeTextContrast,
                    useHardwarePipeline = state.useHardwarePipeline,
                    forceCpuFallback = state.forceCpuFallback,
                    viewportFitTrigger = state.viewportFitTrigger,
                    wireframeMode = state.wireframeMode,
                    showRulers = state.showRulers,
                    horizontalGuides = state.horizontalGuides,
                    verticalGuides = state.verticalGuides,
                    perspectiveEditMode = state.perspectiveEditMode,
                    showGpuPerformanceHud = state.showGpuPerformanceHud,
                    magnetSnapEnabled = state.magnetSnapEnabled,
                    gridColumns = state.gridColumns,
                    gridRows = state.gridRows,
                    bezierMaskEditMode = state.bezierMaskEditMode,
                    gradientHandleEditMode = state.gradientHandleEditMode,
                    cropEditMode = state.cropEditMode,
                    marqueeSelectMode = state.marqueeSelectMode,
                    selectedPathNodeIndex = state.selectedPathNodeIndex,
                    shapeBuilderEraseMode = state.shapeBuilderEraseMode,
                    proDrawSettings = state.proDrawSettings,
                    smartGuidesEnabled = state.smartGuidesEnabled,
                    activeSmartGuides = state.activeSmartGuides,
                    activeSpacingCallouts = state.activeSpacingCallouts,
                    retouchSettings = state.retouchSettings,
                    cloneSourcePoint = state.cloneSourcePoint,
                    magicWandLayerId = state.magicWandLayerId,
                    magicWandContours = state.magicWandContours,
                    selectedMeshNodeIndex = state.selectedMeshNodeIndex,
                    artboards = viewModel.getSyncedArtboards(),
                    activeArtboardIndex = state.activeArtboardIndex,
                    multiArtboardOverviewMode = state.multiArtboardOverviewMode,
                    perspectiveGridMode = state.perspectiveGridMode,
                    lassoMode = state.lassoMode,
                    beforeAfterSplitEnabled = state.beforeAfterSplitEnabled,
                    beforeAfterSplitRatio = state.beforeAfterSplitRatio,
                    bgCutoutBrushMode = state.bgCutoutBrushMode,
                    bgCutoutBrushSize = state.bgCutoutBrushSize,
                    bgCutoutKeepStrokes = state.bgCutoutKeepStrokes,
                    bgCutoutRemoveStrokes = state.bgCutoutRemoveStrokes,
                    onAddBgCutoutSeedStroke = { isKeep, pts ->
                        viewModel.handleIntent(EditorIntent.AddBgCutoutSeedStroke(isKeep, pts))
                    },
                    intertwineInputMode = state.intertwineInputMode,
                    intertwineZoneRadius = state.intertwineZoneRadius,
                    puppetWarpEditMode = state.puppetWarpEditMode,
                    selectedPuppetPinId = state.selectedPuppetPinId,
                    freeformGradientEditMode = state.freeformGradientEditMode,
                    selectedFreeformPinIndex = state.selectedFreeformPinIndex,
                    gizmo3DActive = state.gizmo3DActive,
                    pathHandleMode = activePathHandleMode,
                    onDoubleTapText = { textLayer -> editingTextLayer = textLayer },
                    onIntent = { viewModel.handleIntent(it) },
                    modifier = Modifier.fillMaxSize().clipToBounds()
                )
            }

            // Contextual Active Tool Hint Pill
            val toolHint = when {
                state.gizmo3DActive && selectedLayer != null && selectedLayer.supportsTrue3D && selectedLayer.is3DEnabled ->
                    "3D TRACKBALL · Drag sphere for 360° X/Y orbit · Drag outer blue ring for Z roll"
                state.intertwineInputMode == com.example.data.model.IntertwineInputMode.TAP_ZONE && selectedLayer != null ->
                    "INTERTWINE (TAP ZONE) · Tap any overlap crossing on canvas to flip over/under weave"
                state.intertwineInputMode == com.example.data.model.IntertwineInputMode.FREEHAND_LASSO && selectedLayer != null ->
                    "INTERTWINE (LASSO WEAVE) · Draw a freehand loop around an overlap crossing to weave"
                state.bgCutoutBrushMode != com.example.data.model.CutoutBrushMode.NONE && selectedLayer?.type == LayerType.IMAGE ->
                    "BG CUTOUT (${state.bgCutoutBrushMode.label.uppercase()}) · Paint on photo, then tap Remove Background"
                state.puppetWarpEditMode && selectedLayer != null ->
                    "PUPPET WARP · Drag pins to bend layer · Tap inside layer to drop a new pin"
                state.freeformGradientEditMode && selectedLayer != null ->
                    "FREEFORM GRADIENT · Drag multi-point color pins on canvas to diffuse colors"
                state.gradientHandleEditMode && selectedLayer?.fillType == FillType.MESH_GRADIENT -> "GRADIENT MESH · Drag color vertices directly on canvas"
                state.gradientHandleEditMode && selectedLayer != null -> "GRADIENT · Drag handles on canvas to adjust angle & span"
                state.cropEditMode && selectedLayer != null -> "CROP IMAGE · Drag corner or edge handles on canvas"
                state.marqueeSelectMode -> "MARQUEE SELECT · Drag box over layers to multi-select"
                state.bezierMaskEditMode && selectedLayer != null -> "BEZIER MASK · Drag polygon handles on canvas"
                state.perspectiveEditMode && selectedLayer != null -> "PERSPECTIVE WARP · Drag the 4 corner pins on canvas"
                state.activeTool == ToolType.CLONE_STAMP -> if (state.cloneSourcePoint == null) "CLONE / HEAL · Tap photo to set source point" else "CLONE / HEAL · Drag across photo to heal or clone"
                state.activeTool == ToolType.LIQUIFY -> "LIQUIFY (${state.retouchSettings.liquifyMode.name}) · Drag on photo to warp pixels"
                state.activeTool == ToolType.DODGE -> "DODGE (${state.retouchSettings.dodgeBurnRange.label}) · Drag across photo to brighten"
                state.activeTool == ToolType.BURN -> "BURN (${state.retouchSettings.dodgeBurnRange.label}) · Drag across photo to deepen shadows"
                state.activeTool == ToolType.SMUDGE -> "SMUDGE · Drag across photo to blend & smear pigment"
                state.activeTool == ToolType.PENCIL && state.proDrawSettings.symmetryMode != SymmetryMode.NONE ->
                    "SYMMETRY DRAW · ${state.proDrawSettings.symmetryMode.label}" +
                        if (state.proDrawSettings.symmetryMode == SymmetryMode.RADIAL) " (${state.proDrawSettings.radialAxes}×)" else ""
                state.activeTool == ToolType.MAGIC_WAND -> "MAGIC WAND · Tap photo region to select matching pixels"
                state.activeTool == ToolType.LASSO -> if (state.lassoMode == LassoMode.FREEHAND) "LASSO (FREEHAND) · Draw a loop on a photo to select or mask" else "LASSO (POLYGONAL) · Tap vertices on photo; tap start point to close"
                state.activeTool == ToolType.WIDTH_TOOL -> "WIDTH TOOL · Drag orange diamonds perpendicular to taper stroke"
                state.activeTool == ToolType.SHAPE_BUILDER -> if (state.shapeBuilderEraseMode) "SHAPE BUILDER (−) · Drag regions to erase" else "SHAPE BUILDER (+) · Drag overlapping regions to merge"
                state.activeTool == ToolType.SCISSORS -> "SCISSORS · Tap any vector path segment to split into 2 open paths"
                state.activeTool == ToolType.KNIFE -> "KNIFE · Drag a slice line across any shape or path to cut in two"
                state.activeTool in shapeTools -> "Drag to draw ${state.activeTool.name.lowercase().replace("_", " ")} · Tap to drop"
                state.activeTool == ToolType.PEN -> "Tap to add nodes · Drag handles to curve · Tap 1st node to close"
                state.activeTool == ToolType.TEXT -> "Tap canvas to place text · Double-tap text anytime to edit"
                state.activeTool == ToolType.EYEDROPPER -> if (state.pickingColorTarget == "CHROMA_KEY") "Drag & lift to pick color to erase" else "Drag loupe & lift to sample color"
                state.beforeAfterSplitEnabled -> "BEFORE / AFTER WIPE · Drag white divider left or right to compare grading"
                state.perspectiveGridMode != PerspectiveGridMode.NONE -> "${state.perspectiveGridMode.label.uppercase()} GRID · Live perspective snapping active"
                state.wireframeMode -> "WIREFRAME OUTLINE MODE · Tap Exit to restore full fills"
                else -> null
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = toolHint != null,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (state.showRulers) 34.dp else 10.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (state.perspectiveEditMode || state.bezierMaskEditMode || state.gradientHandleEditMode || state.cropEditMode || state.marqueeSelectMode) colorScheme.primaryContainer else if (state.wireframeMode && state.activeTool == ToolType.SELECT) colorScheme.tertiaryContainer else colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    tonalElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = toolHint.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                            color = if (state.perspectiveEditMode || state.bezierMaskEditMode || state.gradientHandleEditMode || state.cropEditMode || state.marqueeSelectMode) colorScheme.onPrimaryContainer else if (state.wireframeMode && state.activeTool == ToolType.SELECT) colorScheme.onTertiaryContainer else colorScheme.onSecondaryContainer
                        )
                        if (state.activeTool == ToolType.SHAPE_BUILDER) {
                            TextButton(
                                onClick = { viewModel.handleIntent(EditorIntent.SetShapeBuilderEraseMode(!state.shapeBuilderEraseMode)) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("shape_builder_mode_toggle")
                            ) {
                                Text(
                                    if (state.shapeBuilderEraseMode) "Switch to +Merge" else "Switch to −Erase",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (state.perspectiveEditMode && selectedLayer != null) {
                            TextButton(
                                onClick = {
                                    viewModel.handleIntent(
                                        EditorIntent.UpdateLayer(
                                            selectedLayer.copy(
                                                quadTopLeftX = 0f, quadTopLeftY = 0f,
                                                quadTopRightX = 0f, quadTopRightY = 0f,
                                                quadBottomRightX = 0f, quadBottomRightY = 0f,
                                                quadBottomLeftX = 0f, quadBottomLeftY = 0f,
                                                showPerspectiveGrid = false
                                            ),
                                            saveUndo = true
                                        )
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("perspective_reset_pill")
                            ) {
                                Text("Reset", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                        TextButton(
                            onClick = {
                                when {
                                    state.gizmo3DActive -> viewModel.handleIntent(EditorIntent.SetGizmo3DActive(false))
                                    state.intertwineInputMode != com.example.data.model.IntertwineInputMode.OFF && selectedLayer != null ->
                                        viewModel.handleIntent(EditorIntent.SetIntertwineInputMode(com.example.data.model.IntertwineInputMode.OFF))
                                    state.puppetWarpEditMode -> viewModel.handleIntent(EditorIntent.SetPuppetWarpEditMode(false))
                                    state.freeformGradientEditMode -> viewModel.handleIntent(EditorIntent.SetFreeformGradientEditMode(false))
                                    state.bgCutoutBrushMode != com.example.data.model.CutoutBrushMode.NONE ->
                                        viewModel.handleIntent(EditorIntent.SetBgCutoutBrushMode(com.example.data.model.CutoutBrushMode.NONE))
                                    state.gradientHandleEditMode -> viewModel.handleIntent(EditorIntent.SetGradientHandleEditMode(false))
                                    state.cropEditMode -> viewModel.handleIntent(EditorIntent.SetCropEditMode(false))
                                    state.marqueeSelectMode -> viewModel.handleIntent(EditorIntent.SetMarqueeSelectMode(false))
                                    state.bezierMaskEditMode -> viewModel.handleIntent(EditorIntent.SetBezierMaskEditMode(false))
                                    state.perspectiveEditMode -> viewModel.handleIntent(EditorIntent.SetPerspectiveEditMode(false))
                                    state.activeTool != ToolType.SELECT -> viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT))
                                    state.beforeAfterSplitEnabled -> viewModel.handleIntent(EditorIntent.ToggleBeforeAfterSplit)
                                    state.perspectiveGridMode != PerspectiveGridMode.NONE ->
                                        viewModel.handleIntent(EditorIntent.SetPerspectiveGridMode(PerspectiveGridMode.NONE))
                                    state.wireframeMode -> viewModel.handleIntent(EditorIntent.ToggleWireframeMode)
                                    else -> viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT))
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("tool_hint_done_button")
                        ) {
                            Text(
                                text = if ((state.wireframeMode || state.beforeAfterSplitEnabled || state.perspectiveGridMode != PerspectiveGridMode.NONE) && state.activeTool == ToolType.SELECT && !state.perspectiveEditMode && !state.bezierMaskEditMode && !state.gradientHandleEditMode && !state.cropEditMode && !state.marqueeSelectMode) "Exit" else "Done",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Floating 1-Tap Aspect Ratio Lock / Unlock HUD Pill (Shapes, Photos, Text, Paths, Groups)
            val showAspectLockHud = selectedLayer != null &&
                state.selectedIds.size == 1 &&
                selectedLayer.type != LayerType.ADJUSTMENT &&
                state.activeTool == ToolType.SELECT &&
                !state.gizmo3DActive &&
                !state.perspectiveEditMode &&
                !state.cropEditMode &&
                !state.gradientHandleEditMode
            androidx.compose.animation.AnimatedVisibility(
                visible = showAspectLockHud,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        top = if (state.showRulers) 34.dp else 10.dp,
                        start = if (state.showRulers) 34.dp else 12.dp
                    )
            ) {
                selectedLayer?.let { activeLayer ->
                    val isLocked = activeLayer.aspectLocked
                    Surface(
                        onClick = { viewModel.handleIntent(EditorIntent.ToggleAspectLockSelected) },
                        shape = RoundedCornerShape(20.dp),
                        color = if (isLocked) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                        contentColor = if (isLocked) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isLocked) colorScheme.primary.copy(alpha = 0.55f) else colorScheme.outlineVariant
                        ),
                        tonalElevation = 4.dp,
                        shadowElevation = 3.dp,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("canvas_aspect_lock_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isLocked) Icons.Default.Link else Icons.Default.LinkOff,
                                contentDescription = if (isLocked) "Unlock Aspect Ratio" else "Lock Aspect Ratio",
                                tint = if (isLocked) colorScheme.primary else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isLocked) "Ratio Locked" else "Ratio Free",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Floating Active Custom Brush HUD Pill
            val activeCustomBrush = remember(state.activeCustomBrushId, state.customBrushes) {
                val id = state.activeCustomBrushId
                if (id != null) state.customBrushes.find { it.id == id } else null
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = activeCustomBrush != null,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(
                        top = if (state.showRulers) 34.dp else 10.dp,
                        end = 12.dp
                    )
            ) {
                activeCustomBrush?.let { armed ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer,
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.55f)),
                        tonalElevation = 5.dp,
                        shadowElevation = 4.dp,
                        modifier = Modifier.testTag("active_brush_hud_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Brush,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = armed.name,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp)
                            )
                            TextButton(
                                onClick = { showCustomBrushStudio = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .heightIn(min = 32.dp)
                                    .testTag("active_brush_hud_edit")
                            ) {
                                Text("Edit", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = {
                                    viewModel.handleIntent(EditorIntent.SetActiveCustomBrush(null, switchToPencil = false))
                                },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("active_brush_hud_clear")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Disarm Custom Brush",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        val layersPanelComposable: @Composable (Modifier) -> Unit = { mod ->
            LayersPanel(
                layers = state.layers,
                selectedIds = state.selectedIds,
                onSelectLayer = { id, toggle -> viewModel.handleIntent(EditorIntent.SelectLayer(id, toggle)) },
                onToggleVisibility = { id, vis ->
                    state.layers.find { it.id == id }?.let {
                        viewModel.handleIntent(EditorIntent.UpdateLayer(it.copy(visible = vis)))
                    }
                },
                onToggleLock = { id, lock ->
                    state.layers.find { it.id == id }?.let {
                        viewModel.handleIntent(EditorIntent.UpdateLayer(it.copy(locked = lock)))
                    }
                },
                onArrange = { id, arrange ->
                    viewModel.handleIntent(EditorIntent.SelectLayer(id))
                    viewModel.handleIntent(EditorIntent.ArrangeLayer(arrange))
                },
                onMoveStep = { id, moveUp ->
                    viewModel.handleIntent(EditorIntent.MoveLayerStep(id, moveUp))
                },
                onRenameLayer = { id, newName ->
                    viewModel.handleIntent(EditorIntent.RenameLayer(id, newName))
                },
                onGroupSelected = { viewModel.handleIntent(EditorIntent.GroupSelected) },
                onUngroupSelected = { viewModel.handleIntent(EditorIntent.UngroupSelected) },
                onMerge = { viewModel.handleIntent(EditorIntent.MergeSelected) },
                onBooleanOp = { op -> viewModel.handleIntent(EditorIntent.BooleanOpSelected(op)) },
                onDeleteLayer = { id -> viewModel.handleIntent(EditorIntent.DeleteLayer(id)) },
                onToggleClippingMask = { id -> viewModel.handleIntent(EditorIntent.ToggleClippingMask(id)) },
                onToggleClipToBelow = { id -> viewModel.handleIntent(EditorIntent.ToggleClipToBelow(id)) },
                onMakeClippingMaskGroup = { viewModel.handleIntent(EditorIntent.MakeClippingMaskGroup) },
                onAlign = { align -> viewModel.handleIntent(EditorIntent.AlignSelected(align)) },
                onDistribute = { horiz -> viewModel.handleIntent(EditorIntent.DistributeSelected(horiz)) },
                onFlip = { horiz -> viewModel.handleIntent(EditorIntent.FlipSelected(horiz)) },
                onFlatten = { viewModel.handleIntent(EditorIntent.FlattenSelectedLayers) },
                searchQuery = state.layerSearchQuery,
                typeFilter = state.layerTypeFilter,
                onSearchQueryChange = { viewModel.handleIntent(EditorIntent.SetLayerSearchQuery(it)) },
                onTypeFilterChange = { viewModel.handleIntent(EditorIntent.SetLayerTypeFilter(it)) },
                onAddAdjustmentLayer = { viewModel.handleIntent(EditorIntent.AddAdjustmentLayer) },
                onSetLayerTagColor = { id, col -> viewModel.handleIntent(EditorIntent.SetLayerTagColor(id, col)) },
                onReorderLayer = { layerId, targetIndex, targetGroupId ->
                    viewModel.handleIntent(EditorIntent.ReorderLayer(layerId, targetIndex, targetGroupId))
                },
                onLiveBooleanGroup = { op ->
                    viewModel.handleIntent(EditorIntent.CreateOrUpdateLiveBooleanGroup(op))
                },
                moreToolsExpanded = state.layersMoreToolsExpanded,
                onMoreToolsExpandedChange = { expanded ->
                    viewModel.handleIntent(EditorIntent.SetLayersMoreToolsExpanded(expanded))
                },
                modifier = mod
            )
        }

        val inspectorPanelComposable: @Composable (Modifier) -> Unit = { mod ->
            InspectorPanel(
                selectedLayer = selectedLayer,
                recentColors = state.recentColors,
                onUpdate = { viewModel.handleIntent(EditorIntent.UpdateLayer(it)) },
                onColorPickerRequest = { target ->
                    viewModel.handleIntent(EditorIntent.ShowColorPicker(true, fill = (target == "FILL"), target = target))
                },
                onDuplicate = { viewModel.handleIntent(EditorIntent.DuplicateSelected) },
                onDelete = { viewModel.handleIntent(EditorIntent.DeleteSelected) },
                artboardWidth = state.artboardWidth,
                artboardHeight = state.artboardHeight,
                artboardColor = state.artboardColor,
                artboardBgType = state.artboardBgType,
                artboardColorEnd = state.artboardColorEnd,
                artboardGradientAngle = state.artboardGradientAngle,
                artboardImageUri = state.artboardImageUri,
                projectName = state.projectName,
                clipboardCount = state.clipboardCount,
                selectedCount = state.selectedIds.size,
                nudgeStepPx = state.nudgeStepPx,
                perspectiveEditMode = state.perspectiveEditMode,
                activeGradientStopIndex = state.activeGradientStopIndex,
                copiedStyle = state.copiedStyle,
                savedStyles = state.savedStyles,
                allLayers = state.layers,
                symbols = state.symbols,
                bezierMaskEditMode = state.bezierMaskEditMode,
                textStylePresets = state.textStylePresets,
                gradientHandleEditMode = state.gradientHandleEditMode,
                cropEditMode = state.cropEditMode,
                selectedMeshNodeIndex = state.selectedMeshNodeIndex,
                onOpenRepeatDialog = {
                    if (selectedLayer != null) showRepeatDialog = true
                },
                onPickPhotoTexture = {
                    texturePhotoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onPickArtboardPhoto = {
                    artboardPhotoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onCaptureArtboardCamera = { launchCameraCapture("BACKGROUND") },
                customFontRevision = fontScanTrigger,
                onImportCustomFont = {
                    singleFontPickerLauncher.launch(
                        arrayOf(
                            "font/ttf",
                            "font/otf",
                            "application/x-font-ttf",
                            "application/x-font-opentype",
                            "application/octet-stream",
                            "*/*"
                        )
                    )
                },
                onDeleteCustomFont = { fontName ->
                    if (CustomFontManager.deleteImportedFont(context, fontName)) {
                        fontScanTrigger++
                        Toast.makeText(context, "Removed font '$fontName'", Toast.LENGTH_SHORT).show()
                    }
                },
                beforeAfterSplitEnabled = state.beforeAfterSplitEnabled,
                bgCutoutBrushMode = state.bgCutoutBrushMode,
                bgCutoutBrushSize = state.bgCutoutBrushSize,
                bgCutoutKeepStrokes = state.bgCutoutKeepStrokes,
                bgCutoutRemoveStrokes = state.bgCutoutRemoveStrokes,
                puppetWarpEditMode = state.puppetWarpEditMode,
                selectedPuppetPinId = state.selectedPuppetPinId,
                freeformGradientEditMode = state.freeformGradientEditMode,
                selectedFreeformPinIndex = state.selectedFreeformPinIndex,
                intertwineWeaveMode = state.intertwineInputMode,
                intertwineTapRadius = state.intertwineZoneRadius,
                onOpenBrushStudio = { showCustomBrushStudio = true },
                onOpenPatternMaker = { showPatternMaker = true },
                gizmo3DActive = state.gizmo3DActive,
                onIntent = { viewModel.handleIntent(it) },
                modifier = mod
            )
        }

        val isRetouchOrWidthToolActive = state.activeTool in setOf(
            ToolType.CLONE_STAMP,
            ToolType.LIQUIFY,
            ToolType.DODGE,
            ToolType.BURN,
            ToolType.SMUDGE,
            ToolType.MAGIC_WAND,
            ToolType.LASSO,
            ToolType.WIDTH_TOOL
        )

        val retouchAndWidthDockComposable: @Composable () -> Unit = {
            val runMagicWandAction: (ProRetouchEngine.MagicWandAction, String) -> Unit = { wandAction, actionLabel ->
                val wandId = state.magicWandLayerId
                val mask = state.magicWandMask
                val targetImg = state.layers.find { it.id == wandId && it.type == LayerType.IMAGE }
                if (targetImg != null && mask != null) {
                    retouchScope.launch(Dispatchers.Default) {
                        val bmp = loadLayerBitmapForRetouch(context, targetImg.imageAssetUri) ?: return@launch
                        val out = ProRetouchEngine.applyMagicWandAction(
                            source = bmp,
                            mask = mask,
                            maskWidth = state.magicWandMaskWidth,
                            maskHeight = state.magicWandMaskHeight,
                            action = wandAction,
                            featherPx = state.retouchSettings.magicWandFeather,
                            fillColor = state.proDrawSettings.brushColor
                        )
                        bmp.recycle()
                        val savedPath = ProRetouchEngine.persistRetouchedBitmap(context, out)
                        out.recycle()
                        if (savedPath != null) {
                            withContext(Dispatchers.Main) {
                                viewModel.handleIntent(EditorIntent.CommitRetouchedImage(targetImg.id, savedPath, actionLabel))
                                viewModel.handleIntent(EditorIntent.ClearMagicWandSelection)
                            }
                        }
                    }
                }
            }
            RetouchAndWidthFloatingDock(
                activeTool = state.activeTool,
                settings = state.retouchSettings,
                cloneSourceSet = state.cloneSourcePoint != null,
                hasMagicSelection = state.magicWandMask != null && state.magicWandLayerId != null,
                widthStopCount = selectedLayer?.customWidthStops?.size ?: 0,
                onUpdateSettings = { viewModel.handleIntent(EditorIntent.UpdateRetouchSettings(it)) },
                onResetCloneSource = { viewModel.handleIntent(EditorIntent.SetCloneSourcePoint(null)) },
                onMagicErase = { runMagicWandAction(ProRetouchEngine.MagicWandAction.ERASE, "Magic Wand Erase") },
                onMagicExtract = { runMagicWandAction(ProRetouchEngine.MagicWandAction.EXTRACT, "Magic Wand Extract") },
                onMagicInvert = { viewModel.handleIntent(EditorIntent.InvertMagicWandSelection) },
                onMagicFill = { runMagicWandAction(ProRetouchEngine.MagicWandAction.FILL, "Magic Wand Fill") },
                onMagicClear = { viewModel.handleIntent(EditorIntent.ClearMagicWandSelection) },
                onAddCenterWidthStop = {
                    selectedLayer?.let {
                        viewModel.handleIntent(EditorIntent.UpsertWidthStop(it.id, null, 0.5f, 2.2f, recordUndo = true))
                    }
                },
                onResetWidthStops = {
                    selectedLayer?.let { viewModel.handleIntent(EditorIntent.ResetWidthStops(it.id)) }
                },
                onClose = { viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT)) },
                lassoMode = state.lassoMode,
                onSetLassoMode = { viewModel.handleIntent(EditorIntent.SetLassoMode(it)) },
                onConvertSelectionToMask = {
                    state.magicWandLayerId?.let { id ->
                        viewModel.handleIntent(EditorIntent.ConvertSelectionToLayerMask(id))
                    }
                }
            )
        }

        val quickTrayComposable: @Composable () -> Unit = {
            PixelLabQuickTray(
                activeTray = state.activeQuickTray,
                selectedLayer = selectedLayer,
                selectedCount = state.selectedIds.size,
                bgCutoutBrushMode = state.bgCutoutBrushMode,
                bgCutoutBrushSize = state.bgCutoutBrushSize,
                bgCutoutKeepStrokes = state.bgCutoutKeepStrokes,
                bgCutoutRemoveStrokes = state.bgCutoutRemoveStrokes,
                intertwineInputMode = state.intertwineInputMode,
                intertwineZoneRadius = state.intertwineZoneRadius,
                puppetWarpEditMode = state.puppetWarpEditMode,
                selectedPuppetPinId = state.selectedPuppetPinId,
                freeformGradientEditMode = state.freeformGradientEditMode,
                selectedFreeformPinIndex = state.selectedFreeformPinIndex,
                allLayers = state.layers,
                gizmo3DActive = state.gizmo3DActive,
                nudgeStepPx = state.nudgeStepPx,
                artboardColor = state.artboardColor,
                artboardBgType = state.artboardBgType,
                artboardColorEnd = state.artboardColorEnd,
                artboardGradientAngle = state.artboardGradientAngle,
                artboardImageUri = state.artboardImageUri,
                activeGradientStopIndex = state.activeGradientStopIndex,
                artboardWidth = state.artboardWidth,
                artboardHeight = state.artboardHeight,
                bezierMaskEditMode = state.bezierMaskEditMode,
                magnetSnapEnabled = state.magnetSnapEnabled,
                gridColumns = state.gridColumns,
                gridRows = state.gridRows,
                textStylePresets = state.textStylePresets,
                gradientHandleEditMode = state.gradientHandleEditMode,
                cropEditMode = state.cropEditMode,
                customFontRevision = fontScanTrigger,
                onImportCustomFont = {
                    singleFontPickerLauncher.launch(
                        arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/octet-stream")
                    )
                },
                onUpdateLayer = { viewModel.handleIntent(EditorIntent.UpdateLayer(it)) },
                onColorPickerRequest = { target ->
                    viewModel.handleIntent(EditorIntent.ShowColorPicker(true, fill = (target == "FILL"), target = target))
                },
                onPickPhotoTexture = {
                    texturePhotoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onPickArtboardPhoto = {
                    artboardPhotoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onIntent = { viewModel.handleIntent(it) },
                onDismiss = { viewModel.handleIntent(EditorIntent.SetActiveQuickTray(null)) }
            )
        }

        val quickBarComposable: @Composable () -> Unit = {
            PixelLabQuickBar(
                selectedLayer = selectedLayer,
                activeTray = state.activeQuickTray,
                perspectiveEditMode = state.perspectiveEditMode,
                artboardBgType = state.artboardBgType,
                magnetSnapEnabled = state.magnetSnapEnabled,
                bezierMaskEditMode = state.bezierMaskEditMode,
                cropEditMode = state.cropEditMode,
                selectedCount = state.selectedIds.size,
                onSelectTray = { tray -> viewModel.handleIntent(EditorIntent.SetActiveQuickTray(tray)) },
                onTogglePerspective = {
                    viewModel.handleIntent(EditorIntent.SetPerspectiveEditMode(!state.perspectiveEditMode))
                },
                onOpenRepeatDialog = {
                    if (selectedLayer != null) showRepeatDialog = true
                },
                onOpenBrushStudio = { showCustomBrushStudio = true },
                onOpenPatternMaker = { showPatternMaker = true },
                isMoreExpanded = state.quickBarExpanded,
                onToggleMoreExpanded = { expanded ->
                    viewModel.handleIntent(EditorIntent.SetQuickBarExpanded(expanded))
                },
                onIntent = { viewModel.handleIntent(it) }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(visible = state.showArtboardStrip) {
                ArtboardStripBar(
                    artboards = viewModel.getSyncedArtboards(),
                    activeIndex = state.activeArtboardIndex,
                    onSwitch = { viewModel.handleIntent(EditorIntent.SwitchArtboard(it)) },
                    onAdd = { viewModel.handleIntent(EditorIntent.AddArtboard) },
                    onDuplicate = { viewModel.handleIntent(EditorIntent.DuplicateArtboard(it)) },
                    onDelete = { viewModel.handleIntent(EditorIntent.DeleteArtboard(it)) },
                    onUpdatePage = { idx, name, w, h ->
                        viewModel.handleIntent(EditorIntent.UpdateArtboardPage(idx, name, w, h))
                    },
                    overviewMode = state.multiArtboardOverviewMode,
                    onToggleOverview = { viewModel.handleIntent(EditorIntent.ToggleMultiArtboardOverview) },
                    onClose = { viewModel.handleIntent(EditorIntent.ToggleArtboardStrip) }
                )
            }
            if (isWideLayout || postureInfo.isFoldedSplit) {
                TabletContextualNumericBar(
                    workspacePreset = state.workspacePreset,
                    selectedLayer = selectedLayer,
                    postureInfo = postureInfo,
                    onSelectWorkspacePreset = { preset ->
                        viewModel.handleIntent(EditorIntent.SetWorkspacePreset(preset))
                        when (preset) {
                            com.example.data.model.StudioWorkspacePreset.QUICK_CREATOR -> {
                                showLayersPanel = false
                                showInspectorPanel = false
                            }
                            com.example.data.model.StudioWorkspacePreset.VECTOR_PRO -> {
                                showLayersPanel = layoutClass == StudioLayoutClass.EXPANDED
                                showInspectorPanel = true
                            }
                            com.example.data.model.StudioWorkspacePreset.PHOTO_RETOUCH -> {
                                showLayersPanel = false
                                showInspectorPanel = true
                            }
                        }
                    },
                    onUpdateLayer = { updated ->
                        viewModel.handleIntent(EditorIntent.UpdateLayer(updated, saveUndo = true))
                    },
                    onAlignSelected = { align ->
                        viewModel.handleIntent(EditorIntent.AlignSelected(align))
                    },
                    onOpenShortcuts = { showKeyboardShortcutsDialog = true }
                )
            }
            if (postureInfo.isFoldedSplit) {
                // STAGE 6: FOLDABLE HINGE-AWARE DUAL-PANE WORKSPACE (Book Split / Tabletop Flex)
                FoldableHingeSplitLayout(
                    postureInfo = postureInfo,
                    canvasPane = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .background(colorScheme.surfaceVariant)
                        ) {
                            canvasContent()
                        }
                    },
                    studioDockPane = {
                        DualTabbedStudioDock(
                            layersContent = { dockMod -> layersPanelComposable(dockMod) },
                            inspectorContent = { dockMod -> inspectorPanelComposable(dockMod) },
                            initialTab = if (state.workspacePreset == com.example.data.model.StudioWorkspacePreset.PHOTO_RETOUCH) 1 else 0
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else if (isWideLayout) {
                // MEDIUM / EXPANDED MULTI-PANE STUDIO LAYOUT
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AnimatedVisibility(
                        visible = showLayersPanel,
                        enter = expandHorizontally() + fadeIn(),
                        exit = shrinkHorizontally() + fadeOut()
                    ) {
                        layersPanelComposable(
                            Modifier
                                .width(292.dp)
                                .fillMaxHeight()
                                .background(colorScheme.surfaceContainerLow)
                                .border(BorderStroke(1.dp, colorScheme.outlineVariant))
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds()
                            .background(colorScheme.surfaceVariant)
                    ) {
                        canvasContent()

                        // Material 3 Expressive VerticalFloatingToolbar
                        VerticalFloatingToolbar(
                            expanded = true,
                            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 12.dp)
                                .testTag("editor_vertical_floating_toolbar")
                        ) {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CategorizedStudioToolbar(
                                    activeTool = state.activeTool,
                                    clipboardCount = state.clipboardCount,
                                    selectedLayer = selectedLayer,
                                    marqueeSelectMode = state.marqueeSelectMode,
                                    isVertical = true,
                                    onToolSelect = handleToolSelection,
                                    onToggleMarquee = { viewModel.handleIntent(EditorIntent.SetMarqueeSelectMode(!state.marqueeSelectMode)) },
                                    onOpenVectorGenerators = { showVectorGenerators = true },
                                    onOpenMedia = { showInsertMediaDialog = true },
                                    onQuickPaste = { viewModel.handleIntent(EditorIntent.PasteSelected) }
                                )
                            }
                        }

                        // Single primary bottom dock slot (mutually exclusive — never stacks multiple bars, with start clearance for VerticalFloatingToolbar)
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(start = 76.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)
                        ) {
                            when {
                                state.activeTool == ToolType.PENCIL -> {
                                    ProDrawFloatingDock(
                                        settings = state.proDrawSettings,
                                        onUpdateSettings = { viewModel.handleIntent(EditorIntent.UpdateProDrawSettings(it)) },
                                        onPickDrawColor = { viewModel.handleIntent(EditorIntent.ShowColorPicker(true, fill = false, target = "DRAW_COLOR")) },
                                        onPickGlowColor = { viewModel.handleIntent(EditorIntent.ShowColorPicker(true, fill = false, target = "DRAW_GLOW_COLOR")) },
                                        onDone = { viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT)) }
                                    )
                                }
                                state.activeTool == ToolType.PEN -> {
                                    PenHandleModeFloatingDock(
                                        selectedMode = activePathHandleMode,
                                        onSelectMode = { activePathHandleMode = it },
                                        onDone = { viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT)) }
                                    )
                                }
                                state.activeTool == ToolType.ERASER -> {
                                    FloatingMaskBrushBar(
                                        selectedLayer = selectedLayer,
                                        brushSize = state.eraserWidth,
                                        brushHardness = state.maskBrushHardness,
                                        restoreMode = state.maskBrushRestoreMode,
                                        onIntent = { viewModel.handleIntent(it) }
                                    )
                                }
                                isRetouchOrWidthToolActive -> {
                                    retouchAndWidthDockComposable()
                                }
                                state.activeQuickTray != null -> {
                                    quickTrayComposable()
                                }
                                else -> {
                                    quickBarComposable()
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showInspectorPanel,
                        enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                        exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut()
                    ) {
                        inspectorPanelComposable(
                            Modifier
                                .width(if (layoutClass == StudioLayoutClass.EXPANDED) 340.dp else 300.dp)
                                .fillMaxHeight()
                                .background(colorScheme.surfaceContainerLow)
                                .border(BorderStroke(1.dp, colorScheme.outlineVariant))
                        )
                    }
                }
            } else {
                // COMPACT PHONE LAYOUT
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .background(colorScheme.surfaceVariant)
                    ) {
                        canvasContent()
                    }

                    // Single primary bottom dock slot on compact layout (rendered beneath sidebar drawer and auto-hidden while Layers sidebar is open)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !showLayersPanel,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(if (!showInspectorPanel) Modifier.navigationBarsPadding() else Modifier)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (selectedLayer != null &&
                                !showInspectorPanel &&
                                state.activeTool == ToolType.SELECT &&
                                state.activeQuickTray == null &&
                                !isRetouchOrWidthToolActive
                            ) {
                                PhoneThumbMiniInspectorPill(
                                    layer = selectedLayer,
                                    onOpenColorPicker = {
                                        viewModel.handleIntent(EditorIntent.ShowColorPicker(true, fill = true, target = "FILL"))
                                    },
                                    onUpdateLayer = { updated ->
                                        viewModel.handleIntent(EditorIntent.UpdateLayer(updated, saveUndo = true))
                                    },
                                    onDuplicate = {
                                        viewModel.handleIntent(EditorIntent.DuplicateSelected)
                                    },
                                    onOpenFullInspector = {
                                        showInspectorPanel = true
                                    }
                                )
                            }
                            Box(contentAlignment = Alignment.BottomCenter) {
                            when {
                                state.activeTool == ToolType.PENCIL -> {
                                    ProDrawFloatingDock(
                                        settings = state.proDrawSettings,
                                        onUpdateSettings = { viewModel.handleIntent(EditorIntent.UpdateProDrawSettings(it)) },
                                        onPickDrawColor = { viewModel.handleIntent(EditorIntent.ShowColorPicker(true, fill = false, target = "DRAW_COLOR")) },
                                        onPickGlowColor = { viewModel.handleIntent(EditorIntent.ShowColorPicker(true, fill = false, target = "DRAW_GLOW_COLOR")) },
                                        onDone = { viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT)) }
                                    )
                                }
                                state.activeTool == ToolType.PEN -> {
                                    PenHandleModeFloatingDock(
                                        selectedMode = activePathHandleMode,
                                        onSelectMode = { activePathHandleMode = it },
                                        onDone = { viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT)) }
                                    )
                                }
                                state.activeTool == ToolType.ERASER -> {
                                    FloatingMaskBrushBar(
                                        selectedLayer = selectedLayer,
                                        brushSize = state.eraserWidth,
                                        brushHardness = state.maskBrushHardness,
                                        restoreMode = state.maskBrushRestoreMode,
                                        onIntent = { viewModel.handleIntent(it) }
                                    )
                                }
                                isRetouchOrWidthToolActive -> {
                                    retouchAndWidthDockComposable()
                                }
                                state.activeQuickTray != null -> {
                                    quickTrayComposable()
                                }
                                showCompactQuickBar -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            onClick = { showCompactQuickBar = false },
                                            shape = RoundedCornerShape(16.dp),
                                            color = colorScheme.primaryContainer,
                                            contentColor = colorScheme.onPrimaryContainer,
                                            tonalElevation = 4.dp,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("compact_switch_to_tools_bar")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Handyman,
                                                    contentDescription = "Switch to Tools Bar",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Tools",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Box(modifier = Modifier.weight(1f, fill = false)) {
                                            quickBarComposable()
                                        }
                                    }
                                }
                                else -> {
                                    HorizontalFloatingToolbar(
                                        expanded = true,
                                        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                                        modifier = Modifier.testTag("editor_horizontal_floating_toolbar")
                                    ) {
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            CategorizedStudioToolbar(
                                                activeTool = state.activeTool,
                                                clipboardCount = state.clipboardCount,
                                                selectedLayer = selectedLayer,
                                                marqueeSelectMode = state.marqueeSelectMode,
                                                isVertical = false,
                                                onToolSelect = handleToolSelection,
                                                onToggleMarquee = { viewModel.handleIntent(EditorIntent.SetMarqueeSelectMode(!state.marqueeSelectMode)) },
                                                onOpenVectorGenerators = { showVectorGenerators = true },
                                                onOpenMedia = { showInsertMediaDialog = true },
                                                onQuickPaste = { viewModel.handleIntent(EditorIntent.PasteSelected) }
                                            )
                                            Surface(
                                                onClick = { showCompactQuickBar = true },
                                                shape = RoundedCornerShape(14.dp),
                                                color = Color.Transparent,
                                                contentColor = LocalContentColor.current,
                                                modifier = Modifier
                                                    .widthIn(min = 48.dp)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("compact_switch_to_quick_bar")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.AutoFixHigh,
                                                        contentDescription = "Quick Actions Bar",
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Text(
                                                        text = "Quick",
                                                        fontSize = 10.sp,
                                                        lineHeight = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                            Surface(
                                                onClick = {
                                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                    val next = !showInspectorPanel
                                                    showInspectorPanel = next
                                                    if (next) showLayersPanel = false
                                                },
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (showInspectorPanel) colorScheme.surface else Color.Transparent,
                                                contentColor = if (showInspectorPanel) colorScheme.primary else LocalContentColor.current,
                                                modifier = Modifier
                                                    .widthIn(min = 48.dp)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("editor_inspector_toggle_compact")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (showInspectorPanel) Icons.Default.KeyboardArrowDown else Icons.Default.Tune,
                                                        contentDescription = "Toggle Inspector Panel",
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Text(
                                                        text = "Edit",
                                                        fontSize = 10.sp,
                                                        lineHeight = 12.sp,
                                                        fontWeight = if (showInspectorPanel) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        softWrap = false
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

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showLayersPanel,
                        enter = fadeIn(animationSpec = tween(180)),
                        exit = fadeOut(animationSpec = tween(160))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colorScheme.scrim.copy(alpha = 0.32f))
                                .clickable { showLayersPanel = false }
                                .testTag("compact_layers_scrim")
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showLayersPanel,
                        enter = slideInHorizontally(animationSpec = tween(180)) { -it } + fadeIn(animationSpec = tween(160)),
                        exit = slideOutHorizontally(animationSpec = tween(160)) { -it } + fadeOut(animationSpec = tween(140)),
                        modifier = Modifier.align(Alignment.CenterStart)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                            color = colorScheme.surfaceContainerLow,
                            tonalElevation = 6.dp,
                            shadowElevation = 10.dp,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                            modifier = Modifier
                                .width(300.dp)
                                .fillMaxHeight()
                                .testTag("compact_layers_drawer")
                        ) {
                            layersPanelComposable(Modifier.fillMaxSize())
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showInspectorPanel,
                    enter = slideInVertically(animationSpec = tween(180)) { it } + fadeIn(animationSpec = tween(160)),
                    exit = slideOutVertically(animationSpec = tween(160)) { it } + fadeOut(animationSpec = tween(140))
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        color = colorScheme.surfaceContainerLow,
                        tonalElevation = 6.dp,
                        shadowElevation = 12.dp,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(324.dp)
                            .navigationBarsPadding()
                            .testTag("compact_inspector_sheet")
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Material 3 Bottom Sheet Drag Handle Pill (tap to collapse)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showInspectorPanel = false }
                                    .padding(vertical = 8.dp)
                                    .testTag("compact_inspector_drag_handle"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(36.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(colorScheme.outlineVariant)
                                )
                            }
                            inspectorPanelComposable(
                                Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }
                }
            }

            // Stage 7: Keyframe Motion Timeline Drawer (scrubbing, bezier easing, & offline Motion GIF render)
            AnimatedVisibility(
                visible = showMotionTimeline,
                enter = slideInVertically(animationSpec = tween(180)) { it } + fadeIn(animationSpec = tween(160)),
                exit = slideOutVertically(animationSpec = tween(160)) { it } + fadeOut(animationSpec = tween(140))
            ) {
                MotionTimelineDrawer(
                    timeline = state.motionTimeline,
                    playheadMs = motionPlayheadMs,
                    isPlaying = motionIsPlaying,
                    selectedLayer = selectedLayer,
                    onPlayheadChange = { motionPlayheadMs = it },
                    onTogglePlaying = { motionIsPlaying = !motionIsPlaying },
                    onUpdateTimeline = { viewModel.handleIntent(EditorIntent.UpdateMotionTimeline(it)) },
                    onExportMotionGif = {
                        motionIsPlaying = false
                        val timelineSnapshot = state.motionTimeline
                        val baseLayers = state.layers
                        val boardW = state.artboardWidth.coerceAtLeast(1f)
                        val boardH = state.artboardHeight.coerceAtLeast(1f)
                        val bgType = if (state.artboardBgType == ArtboardBackgroundType.TRANSPARENT) {
                            ArtboardBackgroundType.SOLID
                        } else {
                            state.artboardBgType
                        }
                        val bgColor = state.artboardColor
                        val bgColorEnd = state.artboardColorEnd
                        val bgAngle = state.artboardGradientAngle
                        val bgImage = state.artboardImageUri
                        val safeName = state.projectName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "PixelVect" }
                        scope.launch {
                            Toast.makeText(context, "Rendering Keyframe Motion GIF...", Toast.LENGTH_SHORT).show()
                            val savedUri = withContext(Dispatchers.IO) {
                                try {
                                    val timestamps = MotionTimelineEngine.sampleFrameTimestamps(timelineSnapshot)
                                    val maxDim = 640f
                                    val scale = (maxDim / maxOf(boardW, boardH)).coerceAtMost(1f)
                                    val outW = (boardW * scale).roundToInt().coerceAtLeast(64)
                                    val outH = (boardH * scale).roundToInt().coerceAtLeast(64)
                                    val drawingEngine = VectorDrawingEngine(context)
                                    val frames = ArrayList<android.graphics.Bitmap>(timestamps.size)
                                    val gifBytes = try {
                                        for (tMs in timestamps) {
                                            val frameLayers = MotionTimelineEngine.evaluateLayersAtTime(baseLayers, timelineSnapshot, tMs)
                                            val bmp = android.graphics.Bitmap.createBitmap(outW, outH, android.graphics.Bitmap.Config.ARGB_8888)
                                            val c = android.graphics.Canvas(bmp)
                                            c.drawColor(android.graphics.Color.WHITE)
                                            c.scale(outW / boardW, outH / boardH)
                                            drawingEngine.drawArtboardBackground(
                                                canvas = c,
                                                width = boardW,
                                                height = boardH,
                                                bgType = bgType,
                                                color = bgColor,
                                                colorEnd = bgColorEnd,
                                                gradientAngle = bgAngle,
                                                imageUri = bgImage,
                                                drawCheckerboard = false
                                            )
                                            drawingEngine.render(c, frameLayers, emptySet(), scale, ToolType.SELECT)
                                            frames.add(bmp)
                                        }
                                        val delayMs = (1000 / timelineSnapshot.fps.coerceIn(6, 30)).coerceIn(33, 500)
                                        OfflineGifEncoder.encodeWithFrameDelays(
                                            frames = frames,
                                            frameDelaysMs = List(frames.size) { delayMs },
                                            loopForever = timelineSnapshot.loop,
                                            crossFadeSteps = 0
                                        )
                                    } finally {
                                        frames.forEach { if (!it.isRecycled) it.recycle() }
                                    }
                                    saveFileToDownloads(context, gifBytes, "image/gif", "${safeName}_motion.gif")
                                } catch (ce: kotlinx.coroutines.CancellationException) {
                                    throw ce
                                } catch (_: Exception) {
                                    null
                                }
                            }
                            Toast.makeText(
                                context,
                                if (savedUri != null) "Saved ${safeName}_motion.gif to Downloads/PixelVectStudio" else "Motion GIF export failed",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onClose = {
                        motionIsPlaying = false
                        showMotionTimeline = false
                    },
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        }

        // MODALS
        if (showShapePickerMenu) {
            ShapeSelectorPopover(
                onSelectDrawTool = { lt ->
                    showShapePickerMenu = false
                    val drawTool = when (lt) {
                        LayerType.RECTANGLE -> ToolType.RECTANGLE
                        LayerType.CIRCLE -> ToolType.CIRCLE
                        LayerType.TRIANGLE -> ToolType.TRIANGLE
                        LayerType.POLYGON -> ToolType.POLYGON
                        LayerType.STAR -> ToolType.STAR
                        LayerType.COG -> ToolType.COG
                        LayerType.CLOUD -> ToolType.CLOUD
                        LayerType.DONUT -> ToolType.DONUT
                        LayerType.ARROW -> ToolType.ARROW
                        LayerType.HEART -> ToolType.HEART
                        LayerType.CALLOUT -> ToolType.CALLOUT
                        LayerType.CROSS -> ToolType.CROSS
                        LayerType.SHIELD -> ToolType.SHIELD
                        LayerType.ISOMETRIC_CUBE -> ToolType.ISOMETRIC_CUBE
                        else -> ToolType.RECTANGLE
                    }
                    viewModel.handleIntent(EditorIntent.SetTool(drawTool))
                },
                onDropCentered = { lt ->
                    showShapePickerMenu = false
                    viewModel.handleIntent(EditorIntent.AddLayer(lt))
                    viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT))
                },
                onDismiss = { showShapePickerMenu = false }
            )
        }

        if (showInsertMediaDialog) {
            InsertMediaDialog(
                onImportPhoto = {
                    showInsertMediaDialog = false
                    imagePickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onLaunchVectorizer = {
                    showInsertMediaDialog = false
                    showInEditorVectorizer = true
                },
                onImportSvg = {
                    showInsertMediaDialog = false
                    svgImportLauncher.launch(arrayOf("image/svg+xml", "text/xml", "*/*"))
                },
                onCaptureCamera = {
                    showInsertMediaDialog = false
                    launchCameraCapture("LAYER")
                },
                onOpenVectorGenerators = {
                    showInsertMediaDialog = false
                    showVectorGenerators = true
                },
                onDismiss = { showInsertMediaDialog = false }
            )
        }

        if (showVectorGenerators) {
            VectorGeneratorsDialog(
                artboardWidth = state.artboardWidth,
                artboardHeight = state.artboardHeight,
                defaultColor = selectedLayer?.fillColor ?: 0xFF11131D.toInt(),
                onInsertLayer = { layer ->
                    showVectorGenerators = false
                    viewModel.handleIntent(EditorIntent.AddLayer(layer.type, layer))
                    viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT))
                },
                onDismiss = { showVectorGenerators = false }
            )
        }

        if (showCommandPalette) {
            val paletteActions = remember(
                state.selectedIds, state.clipboardCount, state.showRulers, state.wireframeMode,
                state.gridEnabled, state.snapEnabled, state.proDrawSettings.symmetryMode,
                state.perspectiveGridMode, state.beforeAfterSplitEnabled, selectedLayer?.type
            ) {
                val selectedLayersList = state.layers.filter { it.id in state.selectedIds }
                val selText = selectedLayersList.firstOrNull { it.type == LayerType.TEXT }
                val selPathTarget = selectedLayersList.firstOrNull { it.type != LayerType.TEXT && it.type != LayerType.IMAGE && it.type != LayerType.GROUP && it.type != LayerType.ADJUSTMENT }
                buildList {
                    add(CommandPaletteAction("tool_select", "Select & Transform Tool", "Tools", "V", Icons.Default.PanToolAlt) { viewModel.handleIntent(EditorIntent.SetTool(ToolType.SELECT)) })
                    add(CommandPaletteAction("studio_motion_timeline", "Keyframe Motion Timeline", "Animation", "", Icons.Default.Movie, "animate keyframe gif bezier timeline") {
                        showMotionTimeline = !showMotionTimeline
                        if (!showMotionTimeline) motionIsPlaying = false
                    })
                    add(CommandPaletteAction("studio_brand_kits", "Offline Brand Kits", "Studio", "", Icons.Default.Palette, "brand kit colors fonts swatch identity") {
                        showBrandKitDialog = true
                    })
                    add(CommandPaletteAction("tool_pen", "Bezier Pen Tool", "Tools", "P", Icons.Default.Gesture) { viewModel.handleIntent(EditorIntent.SetTool(ToolType.PEN)) })
                    add(CommandPaletteAction("tool_text", "Text Tool", "Tools", "T", Icons.Default.TextFields) { viewModel.handleIntent(EditorIntent.SetTool(ToolType.TEXT)) })
                    add(CommandPaletteAction("tool_pencil", "Pro Draw / Textured Brushes", "Tools", "B", Icons.Default.Edit, "charcoal spray watercolor stylus") { viewModel.handleIntent(EditorIntent.SetTool(ToolType.PENCIL)) })
                    add(CommandPaletteAction("tool_symmetry", "Symmetry & Mandala Draw (Radial 6x)", "Tools", "", Icons.Default.AutoAwesome, "mandala mirror kaleidoscope") {
                        viewModel.handleIntent(EditorIntent.UpdateProDrawSettings(state.proDrawSettings.copy(symmetryMode = SymmetryMode.RADIAL, radialAxes = 6)))
                        viewModel.handleIntent(EditorIntent.SetTool(ToolType.PENCIL))
                    })
                    if (isToolCompatibleWithLayer(ToolType.LASSO, selectedLayer)) {
                        add(CommandPaletteAction("tool_lasso", "Lasso Selection (Freehand & Polygonal)", "Retouch", "L", Icons.Default.Polyline, "selection cutout mask polygon") { viewModel.handleIntent(EditorIntent.SetTool(ToolType.LASSO)) })
                    }
                    if (isToolCompatibleWithLayer(ToolType.DODGE, selectedLayer)) {
                        add(CommandPaletteAction("tool_dodge", "Dodge Brush (Lighten Photo)", "Retouch", "", Icons.Default.BrightnessHigh, "brighten highlight") { viewModel.handleIntent(EditorIntent.SetTool(ToolType.DODGE)) })
                    }
                    if (isToolCompatibleWithLayer(ToolType.BURN, selectedLayer)) {
                        add(CommandPaletteAction("tool_burn", "Burn Brush (Darken Photo)", "Retouch", "", Icons.Default.BrightnessLow, "darken shadow") { viewModel.handleIntent(EditorIntent.SetTool(ToolType.BURN)) })
                    }
                    if (isToolCompatibleWithLayer(ToolType.SMUDGE, selectedLayer)) {
                        add(CommandPaletteAction("tool_smudge", "Smudge Brush (Blend Pigment)", "Retouch", "", Icons.Default.BlurOn, "smear blend") { viewModel.handleIntent(EditorIntent.SetTool(ToolType.SMUDGE)) })
                    }
                    if (isToolCompatibleWithLayer(ToolType.LIQUIFY, selectedLayer)) {
                        add(CommandPaletteAction("tool_liquify", "Liquify Warp Brush", "Retouch", "", Icons.Default.Waves, "warp push bloat") { viewModel.handleIntent(EditorIntent.SetTool(ToolType.LIQUIFY)) })
                    }
                    if (isToolCompatibleWithLayer(ToolType.CLONE_STAMP, selectedLayer)) {
                        add(CommandPaletteAction("tool_clone", "Clone / Heal Stamp", "Retouch", "", Icons.Default.Healing, "stamp heal") { viewModel.handleIntent(EditorIntent.SetTool(ToolType.CLONE_STAMP)) })
                    }
                    if (isToolCompatibleWithLayer(ToolType.MAGIC_WAND, selectedLayer)) {
                        add(CommandPaletteAction("tool_wand", "Magic Wand Selection", "Retouch", "W", Icons.Default.AutoFixNormal) { viewModel.handleIntent(EditorIntent.SetTool(ToolType.MAGIC_WAND)) })
                    }
                    if (isToolCompatibleWithLayer(ToolType.ERASER, selectedLayer)) {
                        add(CommandPaletteAction("tool_eraser", "Mask Eraser Brush", "Retouch", "E", Icons.Default.CleaningServices) { viewModel.handleIntent(EditorIntent.SetTool(ToolType.ERASER)) })
                    }
                    if (isToolCompatibleWithLayer(ToolType.SHAPE_BUILDER, selectedLayer)) {
                        add(CommandPaletteAction("tool_shape_builder", "Shape Builder Tool", "Vector", "", Icons.Default.JoinInner) { viewModel.handleIntent(EditorIntent.SetTool(ToolType.SHAPE_BUILDER)) })
                    }
                    if (isToolCompatibleWithLayer(ToolType.WIDTH_TOOL, selectedLayer)) {
                        add(CommandPaletteAction("tool_width", "Variable Stroke Width Tool", "Vector", "", Icons.Default.LineWeight) { viewModel.handleIntent(EditorIntent.SetTool(ToolType.WIDTH_TOOL)) })
                    }
                    if (selectedLayer != null && selectedLayer.type != LayerType.IMAGE && selectedLayer.type != LayerType.GROUP && selectedLayer.type != LayerType.ADJUSTMENT) {
                        add(CommandPaletteAction("vec_offset_path", "Offset Path (+12px Expand)", "Vector", "", Icons.Default.ControlCamera, "expand inset outline sticker") {
                            viewModel.handleIntent(EditorIntent.ApplyOffsetPath(12f, selectedLayer.strokeJoin, keepOriginal = true))
                        })
                    }
                    if (selectedLayer != null && selectedLayer.type != LayerType.TEXT && selectedLayer.type != LayerType.IMAGE && selectedLayer.type != LayerType.GROUP && selectedLayer.type != LayerType.ADJUSTMENT) {
                        add(CommandPaletteAction("vec_outline_stroke", "Outline Stroke to Editable Path", "Vector", "", Icons.Default.Gesture, "expand stroke convert") {
                            viewModel.handleIntent(EditorIntent.OutlineSelectedStroke)
                        })
                    }
                    if (state.selectedIds.size >= 2) {
                        add(CommandPaletteAction("vec_blend_morph", "Vector Blend / Morph Between Selected (6 steps)", "Vector", "", Icons.Default.AutoAwesome, "interpolate tween shape color") {
                            viewModel.handleIntent(EditorIntent.GenerateBlendBetweenSelected(steps = 6, curvedSpine = false))
                        })
                        add(CommandPaletteAction("vec_live_bool_unite", "Live Pathfinder Group: Unite", "Vector", "", Icons.Default.JoinInner, "boolean compound non-destructive union") {
                            viewModel.handleIntent(EditorIntent.CreateOrUpdateLiveBooleanGroup(LiveBooleanOperation.UNION))
                        })
                        add(CommandPaletteAction("vec_live_bool_subtract", "Live Pathfinder Group: Minus Front", "Vector", "", Icons.Default.JoinInner, "boolean compound non-destructive subtract") {
                            viewModel.handleIntent(EditorIntent.CreateOrUpdateLiveBooleanGroup(LiveBooleanOperation.SUBTRACT))
                        })
                    }
                    if (selectedLayer != null && selectedLayer.type != LayerType.TEXT && selectedLayer.type != LayerType.IMAGE && selectedLayer.type != LayerType.ADJUSTMENT) {
                        add(CommandPaletteAction("vec_expand_to_path", "Expand / Bake Appearance to Editable Bezier Path", "Vector", "", Icons.Default.Timeline, "bake expand appearance boolean warp puppet envelope brush path nodes") {
                            viewModel.handleIntent(EditorIntent.ExpandToEditablePath(selectedLayer.id))
                        })
                    }
                    if (selectedLayer != null && !selectedLayer.isGroup && selectedLayer.type != LayerType.ADJUSTMENT) {
                        add(CommandPaletteAction("aspect_lock_toggle", if (selectedLayer.aspectLocked) "Unlock Aspect Ratio (Free Resize)" else "Lock Aspect Ratio (Proportional)", "Transform", "", if (selectedLayer.aspectLocked) Icons.Default.LinkOff else Icons.Default.Link, "aspect ratio lock unlock proportional stretch") {
                            viewModel.handleIntent(EditorIntent.ToggleAspectLockSelected)
                        })
                        add(CommandPaletteAction("warp_puppet_rig", if (state.puppetWarpEditMode) "Exit Puppet Warp Pin Rig" else "Live On-Canvas Puppet Warp Pin Rig", "Warp", "", Icons.Default.PushPin, "deform mesh pin rig") {
                            viewModel.handleIntent(EditorIntent.SetPuppetWarpEditMode(!state.puppetWarpEditMode))
                        })
                        add(CommandPaletteAction("warp_perspective_4pin", if (state.perspectiveEditMode) "Exit 4-Corner Perspective Pin" else "4-Corner Perspective Pin", "Warp", "", Icons.Default.Transform, "quad perspective billboard screen") {
                            viewModel.handleIntent(EditorIntent.SetPerspectiveEditMode(!state.perspectiveEditMode))
                        })
                        add(CommandPaletteAction("style_freeform_grad", if (state.freeformGradientEditMode) "Exit Freeform Gradient Pins" else "Live Freeform Multi-Point Color Gradient Pins", "Style & 3D", "", Icons.Default.Grain, "mesh diffusion multi point color pins") {
                            viewModel.handleIntent(EditorIntent.SetFreeformGradientEditMode(!state.freeformGradientEditMode))
                        })
                        add(CommandPaletteAction("weave_intertwine_tap", "Live Intertwine: Tap Overlap Weave Mode", "Vector", "", Icons.Default.AllInclusive, "overlap over under weave intertwine") {
                            viewModel.handleIntent(EditorIntent.SetIntertwineInputMode(if (state.intertwineInputMode == IntertwineInputMode.TAP_ZONE) IntertwineInputMode.OFF else IntertwineInputMode.TAP_ZONE))
                        })
                        add(CommandPaletteAction("weave_intertwine_lasso", "Live Intertwine: Freehand Lasso Weave Mode", "Vector", "", Icons.Default.AllInclusive, "overlap over under lasso weave intertwine") {
                            viewModel.handleIntent(EditorIntent.SetIntertwineInputMode(if (state.intertwineInputMode == IntertwineInputMode.FREEHAND_LASSO) IntertwineInputMode.OFF else IntertwineInputMode.FREEHAND_LASSO))
                        })
                        if (selectedLayer.supportsTrue3D) {
                            add(CommandPaletteAction("style_3d_trackball", if (state.gizmo3DActive) "Hide On-Canvas 3D Trackball Gizmo" else "Show On-Canvas 3D Trackball Gizmo", "Style & 3D", "", Icons.Default.ViewInAr, "3d trackball gizmo orbit xyz 360") {
                                if (!selectedLayer.is3DEnabled) {
                                    viewModel.handleIntent(EditorIntent.UpdateLayer(selectedLayer.copy(is3DEnabled = true)))
                                }
                                viewModel.handleIntent(EditorIntent.SetGizmo3DActive(!state.gizmo3DActive))
                            })
                            add(CommandPaletteAction("style_3d_revolve", "True 3D 360° Lathe Revolve & Brushed Gold", "Style & 3D", "", Icons.Default.ViewInAr, "3d revolve lathe gold metallic") {
                                viewModel.handleIntent(
                                    EditorIntent.UpdateLayer(
                                        selectedLayer.copy(is3DEnabled = true).updateProStyle {
                                            copy(mode3DType = Pro3DGeometryMode.REVOLVE_LATHE, material3DType = Pro3DMaterialPreset.BRUSHED_GOLD)
                                        }
                                    )
                                )
                                viewModel.handleIntent(EditorIntent.SetGizmo3DActive(true))
                            })
                            add(CommandPaletteAction("style_3d_inflate", "True 3D Balloon Inflate (SDF Volumetric)", "Style & 3D", "", Icons.Default.ViewInAr, "3d balloon inflate dome puffy") {
                                viewModel.handleIntent(
                                    EditorIntent.UpdateLayer(
                                        selectedLayer.copy(is3DEnabled = true).updateProStyle {
                                            copy(mode3DType = Pro3DGeometryMode.INFLATE_BALLOON)
                                        }
                                    )
                                )
                                viewModel.handleIntent(EditorIntent.SetGizmo3DActive(true))
                            })
                        }
                        add(CommandPaletteAction("style_vector_brush", "Illustrator Vector Pattern Brush (Laurel Leaf)", "Vector", "", Icons.Default.Brush, "scatter pattern art brush along path") {
                            val nextStrokeW = if (selectedLayer.strokeWidth <= 0f) 10f else selectedLayer.strokeWidth
                            viewModel.handleIntent(
                                EditorIntent.UpdateLayer(
                                    selectedLayer.copy(strokeWidth = nextStrokeW).updateProStyle {
                                        copy(vectorBrushMode = VectorBrushMode.PATTERN_REPEAT, vectorBrushMotif = VectorBrushMotif.LAUREL_LEAF)
                                    }
                                )
                            )
                        })
                    }
                    if (selectedLayer?.type == LayerType.IMAGE) {
                        add(CommandPaletteAction("img_multi_trace", "Multi-Color Image Trace to Editable Vectors (6 Colors)", "Vector", "", Icons.Default.AutoFixHigh, "bitmap raster vectorize image trace") {
                            viewModel.handleIntent(
                                EditorIntent.TraceImageLayerToVector(
                                    layerId = selectedLayer.id,
                                    colorCount = 6,
                                    smoothing = 0.6f,
                                    cornerThreshold = 0.95f,
                                    ignoreWhite = true
                                )
                            )
                        })
                    }
                    if (selText != null && selPathTarget != null) {
                        add(CommandPaletteAction("text_attach_path", "Attach Text to Selected Path", "Typography", "", Icons.Default.TextFields, "curve wrap type on path") {
                            viewModel.handleIntent(EditorIntent.AttachTextToPath(selText.id, selPathTarget.id))
                        })
                    }
                    add(CommandPaletteAction("gen_qr_callout", "Generate QR Code or Vector Callout", "Generators", "", Icons.Default.QrCode2, "arrow bubble badge") { showVectorGenerators = true })
                    add(CommandPaletteAction("gen_vectorizer", "Trace Photo to Vector (Vectorizer)", "Generators", "", Icons.Default.AutoFixHigh) { showInEditorVectorizer = true })
                    add(CommandPaletteAction("import_font", "Import Custom .TTF / .OTF Font", "Typography", "", Icons.Default.FontDownload, "typeface ttf otf") {
                        singleFontPickerLauncher.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*"))
                    })
                    if (selectedLayer?.type == LayerType.TEXT) {
                        add(CommandPaletteAction("text_to_outlines", "Convert Text to Editable Vector Outlines", "Typography", "", Icons.Default.Polyline, "expand vectorize glyph") {
                            viewModel.handleIntent(EditorIntent.ConvertTextToOutlines(selectedLayer.id))
                        })
                    }
                    add(CommandPaletteAction("edit_undo", "Undo Last Action", "Edit", "Ctrl+Z", Icons.AutoMirrored.Filled.Undo) { viewModel.handleIntent(EditorIntent.Undo) })
                    add(CommandPaletteAction("edit_redo", "Redo Action", "Edit", "Ctrl+Shift+Z", Icons.AutoMirrored.Filled.Redo) { viewModel.handleIntent(EditorIntent.Redo) })
                    if (state.selectedIds.isNotEmpty()) {
                        add(CommandPaletteAction("edit_duplicate", "Duplicate Selection", "Edit", "Ctrl+D", Icons.Default.ControlPointDuplicate) { viewModel.handleIntent(EditorIntent.DuplicateSelected) })
                        add(CommandPaletteAction("edit_copy", "Copy Selection", "Edit", "Ctrl+C", Icons.Default.ContentCopy) { viewModel.handleIntent(EditorIntent.CopySelected) })
                        add(CommandPaletteAction("edit_delete", "Delete Selection", "Edit", "Del", Icons.Default.Delete) { viewModel.handleIntent(EditorIntent.DeleteSelected) })
                    }
                    if (state.clipboardCount > 0) {
                        add(CommandPaletteAction("edit_paste", "Paste from Clipboard", "Edit", "Ctrl+V", Icons.Default.ContentPaste) { viewModel.handleIntent(EditorIntent.PasteSelected) })
                    }
                    if (state.selectedIds.size >= 2) {
                        add(CommandPaletteAction("arrange_group", "Group Selected Layers", "Arrange", "Ctrl+G", Icons.Default.Folder) { viewModel.handleIntent(EditorIntent.GroupSelected) })
                    }
                    add(CommandPaletteAction("view_before_after", if (state.beforeAfterSplitEnabled) "Exit Before / After Split Wipe" else "Before / After Split Wipe", "View", "", Icons.Default.Compare, "compare grading original") { viewModel.handleIntent(EditorIntent.ToggleBeforeAfterSplit) })
                    add(CommandPaletteAction("view_iso_grid", "Isometric 30° Grid & Snap", "View", "", Icons.Default.GridOn, "isometric architecture cube") { viewModel.handleIntent(EditorIntent.SetPerspectiveGridMode(if (state.perspectiveGridMode == PerspectiveGridMode.ISOMETRIC_30) PerspectiveGridMode.NONE else PerspectiveGridMode.ISOMETRIC_30)) })
                    add(CommandPaletteAction("view_1pt_grid", "1-Point Perspective Grid & Snap", "View", "", Icons.Default.GridOn, "vanishing point horizon") { viewModel.handleIntent(EditorIntent.SetPerspectiveGridMode(if (state.perspectiveGridMode == PerspectiveGridMode.PERSPECTIVE_1PT) PerspectiveGridMode.NONE else PerspectiveGridMode.PERSPECTIVE_1PT)) })
                    add(CommandPaletteAction("view_2pt_grid", "2-Point Perspective Grid & Snap", "View", "", Icons.Default.GridOn, "vanishing point architecture") { viewModel.handleIntent(EditorIntent.SetPerspectiveGridMode(if (state.perspectiveGridMode == PerspectiveGridMode.PERSPECTIVE_2PT) PerspectiveGridMode.NONE else PerspectiveGridMode.PERSPECTIVE_2PT)) })
                    add(CommandPaletteAction("view_fit", "Fit Artboard to Screen", "View", "", Icons.Default.FitScreen) { viewModel.handleIntent(EditorIntent.RequestFitArtboard) })
                    add(CommandPaletteAction("view_rulers", if (state.showRulers) "Hide Rulers & Guides" else "Show Rulers & Guides", "View", "", Icons.Default.Straighten) { viewModel.handleIntent(EditorIntent.ToggleRulers) })
                    add(CommandPaletteAction("view_wireframe", if (state.wireframeMode) "Exit Wireframe Outline Mode" else "Enter Wireframe Outline Mode", "View", "", Icons.Default.BorderClear) { viewModel.handleIntent(EditorIntent.ToggleWireframeMode) })
                    add(CommandPaletteAction("view_grid", if (state.gridEnabled) "Hide Alignment Grid" else "Show Alignment Grid", "View", "", Icons.Default.Grid4x4) { viewModel.handleIntent(EditorIntent.ToggleGrid) })
                    add(CommandPaletteAction("view_artboards", "Toggle Multi-Artboard Strip", "View", "", Icons.Default.ViewCarousel) { viewModel.handleIntent(EditorIntent.ToggleArtboardStrip) })
                    add(CommandPaletteAction("studio_custom_brush", "Open Custom Brush Studio (PNG Stamps, Taper & Presets)", "Vector", "", Icons.Default.Brush, "custom brush stamp png taper scatter jitter") { showCustomBrushStudio = true })
                    add(CommandPaletteAction("studio_pattern_maker", "Open Seamless Pattern Maker (Grid, Brick, Half-Drop, Hex)", "Vector", "", Icons.Default.AutoAwesomeMosaic, "pattern seamless tile brick half drop hex wallpaper") { showPatternMaker = true })
                    add(CommandPaletteAction("export_studio", "Open Export Studio (PNG, WebP, GIF, ZIP, SVG, PDF)", "Export", "", Icons.Default.IosShare, "gif zip multiscale batch") { viewModel.handleIntent(EditorIntent.ShowExport(true)) })
                }
            }
            CommandPaletteDialog(
                actions = paletteActions,
                onDismiss = { showCommandPalette = false }
            )
        }

        if (showCustomBrushStudio) {
            CustomBrushStudioSheet(
                presets = state.customBrushes,
                activeBrushId = state.activeCustomBrushId,
                selectedLayer = selectedLayer,
                onSavePreset = { preset -> viewModel.handleIntent(EditorIntent.SaveCustomBrush(preset)) },
                onDeletePreset = { id -> viewModel.handleIntent(EditorIntent.DeleteCustomBrush(id)) },
                onApplyToSelected = { preset -> viewModel.handleIntent(EditorIntent.ApplyCustomBrushToSelected(preset)) },
                onDrawWithBrush = { preset ->
                    viewModel.handleIntent(EditorIntent.SetActiveCustomBrush(preset.id, switchToPencil = true))
                },
                onImportBrushPack = { raw -> viewModel.importCustomBrushPackJson(raw) },
                onDismiss = { showCustomBrushStudio = false }
            )
        }

        if (showPatternMaker) {
            val selectedLayersList = remember(state.layers, state.selectedIds) {
                state.layers.filter { it.id in state.selectedIds }
            }
            PatternMakerSheet(
                presets = state.customPatterns,
                selectedLayers = selectedLayersList,
                onSavePattern = { preset -> viewModel.handleIntent(EditorIntent.SaveCustomPattern(preset)) },
                onDeletePattern = { id -> viewModel.handleIntent(EditorIntent.DeleteCustomPattern(id)) },
                onApplyAsLayerFill = { preset -> viewModel.handleIntent(EditorIntent.ApplyCustomPatternToSelected(preset)) },
                onApplyToCanvas = { preset -> viewModel.handleIntent(EditorIntent.ApplyCustomPatternToCanvas(preset)) },
                onClearFillFromSelected = { viewModel.handleIntent(EditorIntent.ClearCustomPatternFromSelected) },
                onImportPatternPack = { raw -> viewModel.importCustomPatternPackJson(raw) },
                onDismiss = { showPatternMaker = false }
            )
        }

        if (showInEditorVectorizer) {
            VectorizerDialog(
                onCreateProjectWithLayers = { _, w, h, tracedLayers ->
                    showInEditorVectorizer = false
                    viewModel.handleIntent(EditorIntent.InsertLayers(tracedLayers, w, h))
                    Toast.makeText(context, "Inserted ${tracedLayers.size} traced vector layers", Toast.LENGTH_SHORT).show()
                },
                onDismiss = { showInEditorVectorizer = false }
            )
        }

        editingTextLayer?.let { textLayer ->
            QuickTextEditDialog(
                layer = textLayer,
                onApply = { updated ->
                    viewModel.handleIntent(EditorIntent.UpdateLayer(updated, saveUndo = true))
                    editingTextLayer = null
                },
                onDismiss = { editingTextLayer = null }
            )
        }

        if (state.showColorPicker) {
            val seedColor = when (state.pickingColorTarget) {
                "ARTBOARD_BG" -> state.artboardColor
                "ARTBOARD_BG_END" -> state.artboardColorEnd
                "STROKE" -> selectedLayer?.strokeColor ?: 0xFF181926.toInt()
                "OUTER_STROKE" -> selectedLayer?.outerStrokeColor ?: 0xFFFFFFFF.toInt()
                "FILL_END" -> selectedLayer?.fillColorEnd ?: 0xFF1E88E5.toInt()
                "GRADIENT_STOP" -> {
                    val stops = selectedLayer?.let { effectiveGradientStops(it) }.orEmpty()
                    val idx = state.activeGradientStopIndex.coerceIn(0, (stops.lastIndex).coerceAtLeast(0))
                    stops.getOrNull(idx)?.color ?: (selectedLayer?.fillColor ?: 0xFF263CD9.toInt())
                }
                "COLOR_3D" -> selectedLayer?.color3D ?: 0xFF1A237E.toInt()
                "COLOR_3D_END" -> selectedLayer?.extrusionColorEnd ?: 0xFF12082A.toInt()
                "TEXT_BG" -> selectedLayer?.textBgColor ?: 0xCC181926.toInt()
                "SHADOW" -> selectedLayer?.shadowColor ?: 0xAA000000.toInt()
                "INNER_SHADOW" -> selectedLayer?.innerShadowColor ?: 0xCC000000.toInt()
                "INNER_GLOW" -> selectedLayer?.innerGlowColor ?: 0xFF00E5FF.toInt()
                "SATIN" -> selectedLayer?.satinColor ?: 0xFF1A1C2E.toInt()
                "COLOR_OVERLAY" -> selectedLayer?.colorOverlayColor ?: 0xFF263CD9.toInt()
                "GRADIENT_OVERLAY_START" -> selectedLayer?.gradientOverlayStartColor ?: 0xFF00E5FF.toInt()
                "GRADIENT_OVERLAY_END" -> selectedLayer?.gradientOverlayEndColor ?: 0xFF7C4DFF.toInt()
                "PATTERN_OVERLAY_COLOR" -> selectedLayer?.patternOverlayColor ?: 0xFFFFFFFF.toInt()
                "DUOTONE_SHADOW" -> selectedLayer?.duotoneShadowColor ?: 0xFF1A1040.toInt()
                "DUOTONE_HIGHLIGHT" -> selectedLayer?.duotoneHighlightColor ?: 0xFFFFD54F.toInt()
                "CHROMA_KEY" -> selectedLayer?.eraseColor ?: 0xFFFFFFFF.toInt()
                "CHROMA_1" -> selectedLayer?.chromaColor1 ?: 0xFF00E5FF.toInt()
                "CHROMA_2" -> selectedLayer?.chromaColor2 ?: 0xFFFF007F.toInt()
                "CHROMA_3" -> selectedLayer?.chromaColor3 ?: 0xFFFFEA00.toInt()
                "DRAW_COLOR" -> state.proDrawSettings.brushColor
                "DRAW_GLOW_COLOR" -> state.proDrawSettings.neonGlowColor
                "MESH_NODE" -> {
                    val mesh = selectedLayer?.meshGradient ?: MeshGradientData()
                    mesh.points.getOrNull(state.selectedMeshNodeIndex)?.color ?: 0xFF263CD9.toInt()
                }
                "FREEFORM_PIN" -> {
                    val pins = selectedLayer?.freeformPins?.ifEmpty { FreeformGradientPin.defaultQuadPins() }
                        ?: FreeformGradientPin.defaultQuadPins()
                    val idx = state.selectedFreeformPinIndex.coerceIn(0, pins.lastIndex)
                    pins[idx].colorArgb
                }
                "PATTERN_FG" -> (selectedLayer?.patternFill ?: PatternFillData()).foregroundColor
                "PATTERN_BG" -> (selectedLayer?.patternFill ?: PatternFillData()).backgroundColor
                else -> selectedLayer?.fillColor ?: 0xFF263CD9.toInt()
            }
            val isStrokeTarget = state.pickingColorTarget == "STROKE"
            val activeSwatchId = if (isStrokeTarget) selectedLayer?.strokeSwatchId else selectedLayer?.fillSwatchId
            ColorPickerDialog(
                recentColors = state.recentColors,
                initialColor = seedColor,
                artboardBackgroundColor = state.artboardColor,
                imageLayers = state.layers.filter { it.type == LayerType.IMAGE },
                customPalettes = state.customPalettes,
                globalSwatches = state.globalSwatches,
                activeSwatchId = activeSwatchId,
                onUpsertGlobalSwatch = { id, name, col ->
                    viewModel.handleIntent(EditorIntent.UpsertGlobalSwatch(id, name, col))
                },
                onBindGlobalSwatch = { swatchId ->
                    viewModel.handleIntent(EditorIntent.BindSelectedToGlobalSwatch(swatchId, isFill = !isStrokeTarget))
                },
                onDeleteGlobalSwatch = { swatchId ->
                    viewModel.handleIntent(EditorIntent.DeleteGlobalSwatch(swatchId))
                },
                onCreatePalette = { name, col ->
                    viewModel.handleIntent(EditorIntent.CreateCustomPalette(name, col))
                },
                onDeletePalette = { id ->
                    viewModel.handleIntent(EditorIntent.DeleteCustomPalette(id))
                },
                onAddColorToPalette = { id, col ->
                    viewModel.handleIntent(EditorIntent.AddColorToPalette(id, col))
                },
                onRemoveColorFromPalette = { id, col ->
                    viewModel.handleIntent(EditorIntent.RemoveColorFromPalette(id, col))
                },
                onColorSelected = { colorInt ->
                    viewModel.handleIntent(EditorIntent.UpdateColor(colorInt))
                },
                onDismiss = {
                    viewModel.handleIntent(
                        EditorIntent.ShowColorPicker(false, state.pickingFillColor, state.pickingColorTarget)
                    )
                },
                onEyedropperClick = {
                    viewModel.handleIntent(
                        EditorIntent.ShowColorPicker(false, state.pickingFillColor, state.pickingColorTarget)
                    )
                    viewModel.handleIntent(EditorIntent.SetTool(ToolType.EYEDROPPER))
                }
            )
        }

        if (state.showExportDialog) {
            ExportDialog(
                layers = state.layers,
                artboardWidth = state.artboardWidth,
                artboardHeight = state.artboardHeight,
                artboardColor = state.artboardColor,
                artboardBgType = state.artboardBgType,
                artboardColorEnd = state.artboardColorEnd,
                artboardGradientAngle = state.artboardGradientAngle,
                artboardImageUri = state.artboardImageUri,
                projectName = state.projectName,
                horizontalGuides = state.horizontalGuides,
                verticalGuides = state.verticalGuides,
                artboards = viewModel.getSyncedArtboards(),
                activeArtboardIndex = state.activeArtboardIndex,
                globalSwatches = state.globalSwatches,
                symbols = state.symbols,
                onUpdateArtboardFrameDuration = { idx, ms ->
                    viewModel.handleIntent(EditorIntent.UpdateArtboardFrameDuration(idx, ms))
                },
                onDismiss = {
                    viewModel.handleIntent(EditorIntent.ShowExport(false))
                }
            )
        }

        if (showHistorySheet) {
            VisualHistorySheet(
                entries = state.historyEntries,
                activeIndex = state.historyIndex,
                onJumpToStep = { stepIdx ->
                    viewModel.handleIntent(EditorIntent.JumpToHistoryStep(stepIdx))
                },
                onDismiss = { showHistorySheet = false }
            )
        }

        if (showRepeatDialog && selectedLayer != null) {
            RepeatGeneratorDialog(
                sourceLayerName = selectedLayer.name,
                onGenerate = { config ->
                    viewModel.handleIntent(EditorIntent.GenerateRepeatPattern(config))
                    showRepeatDialog = false
                },
                onDismiss = { showRepeatDialog = false }
            )
        }

        if (showSettingsDialog) {
            SettingsDialog(
                state = state,
                onDismiss = { showSettingsDialog = false },
                onIntent = { viewModel.handleIntent(it) },
                onImportFontsClick = { folderFontPickerLauncher.launch(null) },
                onImportSingleFontClick = { singleFontPickerLauncher.launch(arrayOf("*/*")) },
                fontFilesCount = customFontsCount
            )
        }

        if (showKeyboardShortcutsDialog) {
            KeyboardShortcutsDialog(
                onDismiss = { showKeyboardShortcutsDialog = false }
            )
        }

        if (showBrandKitDialog) {
            BrandKitManagerDialog(
                kits = state.brandKits,
                projectName = state.projectName,
                layers = state.layers,
                onSaveKit = { kit ->
                    viewModel.handleIntent(EditorIntent.SaveBrandKit(kit))
                    Toast.makeText(context, "Saved offline Brand Kit: ${kit.name}", Toast.LENGTH_SHORT).show()
                },
                onDeleteKit = { id ->
                    viewModel.handleIntent(EditorIntent.DeleteBrandKit(id))
                },
                onApplySwatchColor = { argb ->
                    val target = selectedLayer
                    if (target != null) {
                        viewModel.handleIntent(
                            EditorIntent.UpdateLayer(
                                layer = target.copy(fillColor = argb, fillType = FillType.SOLID),
                                saveUndo = true
                            )
                        )
                        Toast.makeText(context, "Applied Brand Kit color to ${target.name}", Toast.LENGTH_SHORT).show()
                    } else {
                        viewModel.handleIntent(EditorIntent.UpdateArtboard(color = argb))
                        Toast.makeText(context, "Applied Brand Kit color to Artboard", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { showBrandKitDialog = false }
            )
        }
    }
}
