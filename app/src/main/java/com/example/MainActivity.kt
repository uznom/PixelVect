package com.example

import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import com.example.data.security.SafeFileUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.database.PixelVectDatabase
import com.example.data.repository.PixelVectRepository
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.EditorViewModelFactory
import com.example.ui.editor.ProjectBrowserPanel
import com.example.ui.hyperos.HyperOSSettingsScreen
import com.example.ui.editor.decodePvectArchive
import com.example.ui.editor.parseSvgToLayers
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ScalableStudioProvider
import java.io.File
import java.io.FileOutputStream

class MainActivity : ComponentActivity() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            com.example.ui.canvas.StudioMemoryPool.trimAll()
            com.example.ui.canvas.True3DStudioEngine.clearCache()
            com.example.ui.canvas.VectorDrawingEngine.clearSharedBitmapCache()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        val db = PixelVectDatabase.getDatabase(this)
        val repository = PixelVectRepository(db.dao())
        val factory = EditorViewModelFactory(application, repository)
        val viewModel = ViewModelProvider(this, factory)[EditorViewModel::class.java]

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val isDarkTheme = when (state.themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> isSystemInDarkTheme()
            }

            MyApplicationTheme(
                darkTheme = isDarkTheme,
                dynamicColor = state.dynamicColorEnabled,
                contrastLevel = state.contrastLevel
            ) {
                ScalableStudioProvider(uiScale = state.uiScale) {
                    val context = LocalContext.current
                    val projects by repository.projectSummaries.collectAsStateWithLifecycle(initialValue = emptyList())

                    var showWelcomeSettingsDialog by remember { mutableStateOf(false) }
                    var showExitCanvasDialog by remember { mutableStateOf(false) }
                    var showExitAppDialog by remember { mutableStateOf(false) }
                    var pendingUpdateInfo by remember { mutableStateOf<com.example.ui.editor.AppUpdateInfo?>(null) }

                    var fontFilesCount by remember { mutableStateOf(0) }
                    var fontScanTrigger by remember { mutableStateOf(0) }

                    LaunchedEffect(Unit) {
                        if (com.example.ui.editor.AppUpdater.shouldAutoCheckNow(context)) {
                            val result = com.example.ui.editor.AppUpdater.checkForUpdates(context)
                            if (result is com.example.ui.editor.UpdateCheckState.UpdateAvailable) {
                                val dismissed = com.example.ui.editor.AppUpdater.getDismissedTag(context)
                                if (result.info.tagName != dismissed) {
                                    pendingUpdateInfo = result.info
                                }
                            }
                        }
                    }

                    LaunchedEffect(fontScanTrigger, state.showProjectList) {
                        val fontDir = File(context.filesDir, "fonts")
                        fontFilesCount = if (fontDir.exists()) {
                            fontDir.listFiles { _, name ->
                                val lower = name.lowercase()
                                lower.endsWith(".ttf") || lower.endsWith(".otf")
                            }?.size ?: 0
                        } else 0
                    }

                    // Single .ttf/.otf font file picker
                    val welcomeSingleFontLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.OpenDocument()
                    ) { uri ->
                        if (uri != null) {
                            try {
                                val contentResolver = context.contentResolver
                                var displayName = "custom_typeface.ttf"
                                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                                    if (cursor.moveToFirst()) {
                                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                        if (nameIdx >= 0) {
                                            displayName = cursor.getString(nameIdx) ?: displayName
                                        }
                                    }
                                }
                                val ext = displayName.substringAfterLast(".", "").lowercase()
                                val baseName = SafeFileUtils.sanitizeFontBaseName(
                                    rawDisplayName = displayName,
                                    fallback = "CustomFont_${System.currentTimeMillis() % 10000}"
                                )
                                if (ext == "ttf" || ext == "otf") {
                                    val targetDir = File(context.filesDir, "fonts")
                                    if (!targetDir.exists()) targetDir.mkdirs()
                                    val targetFile = SafeFileUtils.resolveConfinedFontFile(context, baseName, ext)
                                    if (targetFile == null) {
                                        Toast.makeText(context, "Invalid font file name", Toast.LENGTH_LONG).show()
                                    } else {
                                        val copiedBytes = contentResolver.openInputStream(uri)?.use { input ->
                                            FileOutputStream(targetFile).use { output ->
                                                SafeFileUtils.copyStreamBounded(input, output)
                                            }
                                        } ?: -1L
                                        val validTypeface = if (copiedBytes >= 64L) {
                                            runCatching { android.graphics.Typeface.createFromFile(targetFile) }.getOrNull()
                                        } else null
                                        if (copiedBytes < 64L || validTypeface == null) {
                                            targetFile.delete()
                                            Toast.makeText(context, "Font file is invalid or exceeds size limit", Toast.LENGTH_LONG).show()
                                        } else {
                                            fontScanTrigger++
                                            Toast.makeText(context, "Imported font '$baseName'", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else {
                                    Toast.makeText(context, "Please select a .ttf or .otf font file", Toast.LENGTH_LONG).show()
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                                Toast.makeText(context, "Font import failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    // Documents scan folder launcher
                    val welcomeFontFolderLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.OpenDocumentTree()
                    ) { uri ->
                        if (uri != null) {
                            try {
                                val contentResolver = context.contentResolver
                                val treeId = DocumentsContract.getTreeDocumentId(uri)
                                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(uri, treeId)
                                val projection = arrayOf(
                                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                                )
                                contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                                    val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                                    val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                                    var importedCount = 0
                                    val maxBatchFonts = 100
                                    while (cursor.moveToNext() && importedCount < maxBatchFonts) {
                                        val docId = cursor.getString(idIndex)
                                        val displayName = cursor.getString(nameIndex) ?: continue
                                        val lower = displayName.lowercase()
                                        val ext = when {
                                            lower.endsWith(".ttf") -> "ttf"
                                            lower.endsWith(".otf") -> "otf"
                                            else -> null
                                        } ?: continue
                                        val fileUri = DocumentsContract.buildDocumentUriUsingTree(uri, docId)
                                        val baseName = SafeFileUtils.sanitizeFontBaseName(
                                            rawDisplayName = displayName,
                                            fallback = "Font_${importedCount + 1}"
                                        )

                                        val targetDir = File(context.filesDir, "fonts")
                                        if (!targetDir.exists()) targetDir.mkdirs()
                                        val targetFile = SafeFileUtils.resolveConfinedFontFile(context, baseName, ext) ?: continue

                                        val copiedBytes = contentResolver.openInputStream(fileUri)?.use { input ->
                                            FileOutputStream(targetFile).use { output ->
                                                SafeFileUtils.copyStreamBounded(input, output)
                                            }
                                        } ?: -1L
                                        val validTypeface = if (copiedBytes >= 64L) {
                                            runCatching { android.graphics.Typeface.createFromFile(targetFile) }.getOrNull()
                                        } else null
                                        if (copiedBytes >= 64L && validTypeface != null) {
                                            importedCount++
                                        } else {
                                            targetFile.delete()
                                        }
                                    }
                                    if (importedCount > 0) {
                                        fontScanTrigger++
                                        Toast.makeText(context, "Successfully imported $importedCount fonts!", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "No valid .ttf/.otf font files found in selected folder", Toast.LENGTH_LONG).show()
                                    }
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                                Toast.makeText(context, "Folder scan failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    // Zero-permission SAF importer for .pvect backups and .svg vector files
                    val importProjectFileLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.OpenDocument()
                    ) { uri ->
                        if (uri != null) {
                            try {
                                val contentResolver = context.contentResolver
                                var displayName = "Imported Vector"
                                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                                    if (cursor.moveToFirst()) {
                                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                        if (nameIdx >= 0) {
                                            displayName = cursor.getString(nameIdx) ?: displayName
                                        }
                                    }
                                }
                                val rawText = contentResolver.openInputStream(uri)?.use { input ->
                                    SafeFileUtils.readTextBounded(input)
                                }
                                if (rawText == null) {
                                    Toast.makeText(context, "Selected file is unreadable or exceeds 24 MB limit", Toast.LENGTH_LONG).show()
                                } else if (rawText.isBlank()) {
                                    Toast.makeText(context, "Selected file is empty", Toast.LENGTH_SHORT).show()
                                } else {
                                    val trimmed = rawText.trimStart()
                                    if (trimmed.startsWith("{")) {
                                        val archive = decodePvectArchive(rawText)
                                        if (archive != null) {
                                            viewModel.importPvectArchive(archive)
                                            Toast.makeText(context, "Restored '${archive.projectName}' (${archive.layers.size} layers)", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Unrecognized .pvect project archive", Toast.LENGTH_LONG).show()
                                        }
                                    } else if (trimmed.startsWith("<")) {
                                        val svgResult = parseSvgToLayers(rawText)
                                        if (svgResult.layers.isNotEmpty()) {
                                            val title = SafeFileUtils.sanitizeFileName(
                                                displayName.substringBeforeLast("."),
                                                fallback = "Imported SVG"
                                            )
                                            viewModel.createProjectWithLayers(
                                                name = title,
                                                width = svgResult.width,
                                                height = svgResult.height,
                                                layers = svgResult.layers
                                            )
                                            Toast.makeText(context, "Imported SVG '$title' (${svgResult.layers.size} layers)", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "No supported vector shapes found in SVG", Toast.LENGTH_LONG).show()
                                        }
                                    } else {
                                        Toast.makeText(context, "Please select a .pvect or .svg file", Toast.LENGTH_LONG).show()
                                    }
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                                Toast.makeText(context, "Import failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    var pendingBackupJson by remember { mutableStateOf<String?>(null) }
                    val backupProjectLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.CreateDocument("application/json")
                    ) { uri ->
                        val payload = pendingBackupJson
                        pendingBackupJson = null
                        if (uri != null && payload != null) {
                            try {
                                context.contentResolver.openOutputStream(uri)?.use { out ->
                                    out.write(payload.toByteArray(Charsets.UTF_8))
                                }
                                Toast.makeText(context, "Saved .pvect project backup!", Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                e.printStackTrace()
                                Toast.makeText(context, "Backup failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    // BackHandlers to intercept gestures and prevent accidental exits on both canvas and app
                    BackHandler(enabled = !state.showProjectList && !showExitCanvasDialog) {
                        showExitCanvasDialog = true
                    }
                    BackHandler(enabled = state.showProjectList && !showExitAppDialog) {
                        showExitAppDialog = true
                    }

                    // Themed M3 Expressive Confirmation Dialogs (locked against accidental outside tap / double-back)
                    if (showExitCanvasDialog) {
                        AlertDialog(
                            onDismissRequest = { showExitCanvasDialog = false },
                            properties = DialogProperties(
                                dismissOnBackPress = false,
                                dismissOnClickOutside = false
                            ),
                            modifier = Modifier.testTag("exit_canvas_confirmation_dialog"),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                            },
                            title = {
                                Text(
                                    text = "Close Drawing Canvas?",
                                    style = MaterialTheme.typography.headlineSmall
                                )
                            },
                            text = {
                                Text(
                                    text = "Return to the PixelVect studio dashboard? Your latest changes will be saved automatically.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showExitCanvasDialog = false
                                        viewModel.closeProject()
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("confirm_close_canvas_button")
                                ) {
                                    Text("Close Canvas")
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { showExitCanvasDialog = false },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("cancel_close_canvas_button")
                                ) {
                                    Text("Keep Editing")
                                }
                            },
                            shape = MaterialTheme.shapes.extraLarge
                        )
                    }

                    if (showExitAppDialog) {
                        AlertDialog(
                            onDismissRequest = { showExitAppDialog = false },
                            properties = DialogProperties(
                                dismissOnBackPress = false,
                                dismissOnClickOutside = false
                            ),
                            modifier = Modifier.testTag("exit_app_confirmation_dialog"),
                            icon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            title = {
                                Text(
                                    text = "Exit PixelVect?",
                                    style = MaterialTheme.typography.headlineSmall
                                )
                            },
                            text = {
                                Text(
                                    text = "Are you sure you want to close PixelVect? Tap Cancel to stay in the studio.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showExitAppDialog = false
                                        finishAndRemoveTask()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("confirm_exit_app_button")
                                ) {
                                    Text("Exit App")
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { showExitAppDialog = false },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("cancel_exit_app_button")
                                ) {
                                    Text("Cancel")
                                }
                            },
                            shape = MaterialTheme.shapes.extraLarge
                        )
                    }

                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0)
                    ) { innerPadding ->
                        if (state.showProjectList) {
                            Box(modifier = Modifier.padding(innerPadding)) {
                                ProjectBrowserPanel(
                                    projects = projects,
                                    onCreateProject = { name, w, h ->
                                        viewModel.createNewProject(name, w, h)
                                    },
                                    onCreateProjectWithLayers = { name, w, h, layers ->
                                        viewModel.createProjectWithLayers(name, w, h, layers)
                                    },
                                    onSelectProject = { id ->
                                        viewModel.selectProject(id)
                                    },
                                    onDeleteProject = { id ->
                                        viewModel.deleteProject(id)
                                    },
                                    onRenameProject = { id, newName ->
                                        viewModel.renameProject(id, newName)
                                    },
                                    onDuplicateProject = { id ->
                                        viewModel.duplicateProject(id)
                                    },
                                    onOpenSettings = {
                                        showWelcomeSettingsDialog = true
                                    },
                                    onSelectTemplate = { template ->
                                        viewModel.createProjectFromTemplate(template)
                                    },
                                    onImportFile = {
                                        importProjectFileLauncher.launch(arrayOf("*/*"))
                                    },
                                    onBackupProject = { id ->
                                        viewModel.buildPvectBackupJsonForProject(id) { jsonPayload, suggestedName ->
                                            if (jsonPayload != null) {
                                                pendingBackupJson = jsonPayload
                                                val safeName = if (suggestedName.endsWith(".pvect")) suggestedName else "$suggestedName.pvect"
                                                backupProjectLauncher.launch(safeName)
                                            } else {
                                                Toast.makeText(context, "Could not prepare project backup", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    recoverySnapshot = state.recoverySnapshot,
                                    onRestoreRecovery = {
                                        viewModel.restoreCrashRecoverySnapshot()
                                    },
                                    onDismissRecovery = {
                                        viewModel.dismissCrashRecoverySnapshot()
                                    },
                                    onBulkDeleteProjects = { ids ->
                                        viewModel.bulkDeleteProjects(ids)
                                    },
                                    onBulkDuplicateProjects = { ids ->
                                        viewModel.bulkDuplicateProjects(ids)
                                    },
                                    onBulkMoveProjectsToFolder = { ids, folder ->
                                        viewModel.bulkMoveProjectsToFolder(ids, folder)
                                    }
                                )

                                if (showWelcomeSettingsDialog) {
                                    val isDarkSettings = when (state.themeMode) {
                                        "DARK" -> true
                                        "LIGHT" -> false
                                        else -> androidx.compose.foundation.isSystemInDarkTheme()
                                    }
                                    androidx.compose.ui.window.Dialog(
                                        onDismissRequest = { showWelcomeSettingsDialog = false },
                                        properties = androidx.compose.ui.window.DialogProperties(
                                            usePlatformDefaultWidth = false,
                                            decorFitsSystemWindows = false
                                        )
                                    ) {
                                        HyperOSSettingsScreen(
                                            onBack = { showWelcomeSettingsDialog = false },
                                            darkTheme = isDarkSettings,
                                            editorState = state,
                                            onIntent = { viewModel.handleIntent(it) },
                                            onImportFontsClick = { welcomeFontFolderLauncher.launch(null) },
                                            onImportSingleFontClick = { welcomeSingleFontLauncher.launch(arrayOf("*/*")) },
                                            fontFilesCount = fontFilesCount
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(modifier = Modifier.padding(innerPadding)) {
                                EditorScreen(
                                    viewModel = viewModel,
                                    onBack = { showExitCanvasDialog = true }
                                )
                            }
                        }

                        pendingUpdateInfo?.let { info ->
                            com.example.ui.editor.UpdateAvailableDialog(
                                info = info,
                                onDismiss = { pendingUpdateInfo = null },
                                onSkipVersion = {
                                    com.example.ui.editor.AppUpdater.dismissTag(context, info.tagName)
                                    pendingUpdateInfo = null
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
