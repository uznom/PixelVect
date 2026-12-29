package com.example.ui.editor

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.database.ProjectEntity
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.ui.theme.LocalStudioLayoutClass
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioLayoutClass
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ProjectSortMode { RECENT, NAME, SIZE }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProjectBrowserPanel(
    projects: List<ProjectEntity>,
    onCreateProject: (String, Float, Float) -> Unit,
    onCreateProjectWithLayers: (String, Float, Float, List<DesignLayer>) -> Unit,
    onSelectProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit = { _, _ -> },
    onDuplicateProject: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onSelectTemplate: (StudioTemplate) -> Unit = {},
    onImportFile: () -> Unit = {},
    onBackupProject: (String) -> Unit = {},
    recoverySnapshot: CrashRecoverySnapshot? = null,
    onRestoreRecovery: () -> Unit = {},
    onDismissRecovery: () -> Unit = {},
    onBulkDeleteProjects: (Set<String>) -> Unit = {},
    onBulkDuplicateProjects: (Set<String>) -> Unit = {},
    onBulkMoveProjectsToFolder: (Set<String>, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val layoutClass = LocalStudioLayoutClass.current

    var showWizard by remember { mutableStateOf(false) }
    var showVectorizer by remember { mutableStateOf(false) }
    var renamingProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var organizingProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var orgRevision by remember { mutableStateOf(0) }
    var selectedFolderFilter by rememberSaveable { mutableStateOf("All") }
    var fabMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortMode by rememberSaveable { mutableStateOf(ProjectSortMode.RECENT) }
    var multiSelectMode by rememberSaveable { mutableStateOf(false) }
    var selectedProjectIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showBulkMoveFolderDialog by remember { mutableStateOf(false) }

    LaunchedEffect(projects) {
        val validIds = projects.map { it.id }.toSet()
        selectedProjectIds = selectedProjectIds.intersect(validIds)
        if (projects.isEmpty()) multiSelectMode = false
    }

    val editPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            var artW = 1080f
            var artH = 1080f
            try {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    val rawW = opts.outWidth.toFloat()
                    val rawH = opts.outHeight.toFloat()
                    val maxEdge = 1440f
                    val scale = if (maxOf(rawW, rawH) > maxEdge) maxEdge / maxOf(rawW, rawH) else 1f
                    artW = (rawW * scale).coerceIn(300f, maxEdge)
                    artH = (rawH * scale).coerceIn(300f, maxEdge)
                }
            } catch (_: Exception) {
                // Fallback to 1080x1080
            }
            val photoLayer = DesignLayer(
                id = UUID.randomUUID().toString(),
                name = "Photo",
                type = LayerType.IMAGE,
                x = 0f,
                y = 0f,
                width = artW,
                height = artH,
                aspectLocked = true,
                imageAssetUri = uri.toString()
            )
            onCreateProjectWithLayers("Photo Edit", artW, artH, listOf(photoLayer))
        }
    }

    val projectMetaMap = remember(orgRevision, projects.size) {
        ProjectOrganizationStore.loadAllMeta(context)
    }
    val allFolders = remember(orgRevision) {
        ProjectOrganizationStore.listAllFolders(context)
    }

    val starterTemplates = remember { offlineStarterTemplates() }

    val visibleProjects = remember(projects, searchQuery, sortMode, selectedFolderFilter, projectMetaMap) {
        val q = searchQuery.trim().lowercase(Locale.getDefault())
        val folderFiltered = if (selectedFolderFilter == "All") {
            projects
        } else {
            projects.filter { p -> projectMetaMap[p.id]?.folder == selectedFolderFilter }
        }
        val filtered = if (q.isEmpty()) {
            folderFiltered
        } else {
            folderFiltered.filter { p ->
                val meta = projectMetaMap[p.id]
                p.name.lowercase(Locale.getDefault()).contains(q) ||
                    "${p.widthPx.toInt()}x${p.heightPx.toInt()}".contains(q) ||
                    (meta?.folder?.lowercase(Locale.getDefault())?.contains(q) == true) ||
                    (meta?.tags?.any { it.lowercase(Locale.getDefault()).contains(q) } == true)
            }
        }
        when (sortMode) {
            ProjectSortMode.RECENT -> filtered.sortedByDescending { it.modifiedAt }
            ProjectSortMode.NAME -> filtered.sortedBy { it.name.lowercase(Locale.getDefault()) }
            ProjectSortMode.SIZE -> filtered.sortedByDescending { it.widthPx * it.heightPx }
        }
    }

    val studioTips = remember {
        listOf(
            "Pro Tip: Select two or more layers in the Layers panel to run Boolean Union, Intersect, Diff, or Xor.",
            "Pro Tip: Adjust the UI Scale slider in Settings to tailor panel density for phones or tablets.",
            "Pro Tip: Use the Export Split Button in the top bar for one-tap 2x PNG or SVG sharing.",
            "Pro Tip: Import custom .ttf fonts in Settings to style vector typography with your own brand faces.",
            "Pro Tip: Turn on Smart Alignment Snapping to align vector nodes cleanly to artboard edges."
        )
    }
    var tipIndex by rememberSaveable { mutableStateOf(0) }

    BackHandler(enabled = fabMenuExpanded) {
        fabMenuExpanded = false
    }
    BackHandler(enabled = multiSelectMode) {
        multiSelectMode = false
        selectedProjectIds = emptySet()
    }

    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when {
        hour < 12 -> "Good Morning"
        hour < 18 -> "Good Afternoon"
        else -> "Good Evening"
    }
    val todayStr = remember {
        SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(Date())
    }

    val totalColumns = when (layoutClass) {
        StudioLayoutClass.COMPACT -> 4
        StudioLayoutClass.MEDIUM -> 6
        StudioLayoutClass.EXPANDED -> 8
    }
    val halfSpan = totalColumns / 2
    val cardSpan = 2

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1200.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = if (layoutClass == StudioLayoutClass.COMPACT) 16.dp else 24.dp)
        ) {
            // Bento Studio Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = todayStr.uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.primary
                    )
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.headlineLarge,
                        color = colorScheme.onBackground
                    )
                }

                FilledTonalIconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("browser_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Open Studio Settings"
                    )
                }
            }

            // Adaptive Bento Grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(totalColumns),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 112.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("project_browser_grid")
            ) {
                // UNSAVED SESSION CRASH RECOVERY BANNER
                if (recoverySnapshot != null) {
                    item(span = { GridItemSpan(totalColumns) }) {
                        val savedTimeStr = remember(recoverySnapshot.savedAtMillis) {
                            SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                                .format(Date(recoverySnapshot.savedAtMillis))
                        }
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = colorScheme.tertiaryContainer,
                            border = BorderStroke(1.dp, colorScheme.tertiary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("crash_recovery_banner")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Restore,
                                        contentDescription = null,
                                        tint = colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Unsaved Session Found",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.onTertiaryContainer
                                        )
                                        Text(
                                            text = "${recoverySnapshot.projectName} · Autosaved $savedTimeStr",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                                ) {
                                    OutlinedButton(
                                        onClick = onDismissRecovery,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("crash_recovery_dismiss_button")
                                    ) {
                                        Text("Discard")
                                    }
                                    Button(
                                        onClick = onRestoreRecovery,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colorScheme.tertiary,
                                            contentColor = colorScheme.onTertiary
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("crash_recovery_restore_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.History,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Restore", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                // COMPACT HERO BANNER CARD
                item(span = { GridItemSpan(totalColumns) }) {
                    Surface(
                        onClick = { showWizard = true },
                        shape = MaterialTheme.shapes.extraLarge,
                        color = colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hero_new_canvas_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${projects.size} SAVED · 100% VECTOR",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                )
                                Text(
                                    text = "Create Vector Art",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Presets or custom sizes",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Button(
                                onClick = { showWizard = true },
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("hero_new_canvas_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("New Canvas", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // COMPACT CREATIVE TOOLS ROW: Vectorize & Edit Photo
                item(span = { GridItemSpan(halfSpan) }) {
                    Surface(
                        onClick = { showVectorizer = true },
                        shape = MaterialTheme.shapes.large,
                        color = colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("launch_vectorizer_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoFixHigh,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Vectorize",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                            FilledTonalButton(
                                onClick = { showVectorizer = true },
                                shape = MaterialTheme.shapes.medium,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("launch_vectorizer_button")
                            ) {
                                Text("Trace", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                item(span = { GridItemSpan(halfSpan) }) {
                    Surface(
                        onClick = {
                            editPhotoLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = MaterialTheme.shapes.large,
                        color = colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("launch_edit_photo_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PhotoLibrary,
                                    contentDescription = null,
                                    tint = colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Edit Photo",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    editPhotoLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = MaterialTheme.shapes.medium,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("launch_edit_photo_button")
                            ) {
                                Text("Open", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // OFFLINE STARTER TEMPLATES CAROUSEL
                item(span = { GridItemSpan(totalColumns) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Offline Starter Templates",
                                style = MaterialTheme.typography.titleMedium,
                                color = colorScheme.onBackground
                            )
                            Text(
                                text = "${starterTemplates.size} ready",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily,
                                color = colorScheme.primary
                            )
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("browser_templates_row")
                        ) {
                            lazyRowItems(starterTemplates, key = { it.id }) { tpl ->
                                Surface(
                                    onClick = { onSelectTemplate(tpl) },
                                    shape = MaterialTheme.shapes.large,
                                    color = colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .width(172.dp)
                                        .testTag("template_card_${tpl.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(54.dp)
                                                .clip(MaterialTheme.shapes.medium)
                                                .background(
                                                    Brush.linearGradient(
                                                        colors = listOf(
                                                            Color(tpl.artboardColor),
                                                            Color(tpl.accentColor)
                                                        )
                                                    )
                                                )
                                                .border(1.dp, colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                                                .padding(8.dp)
                                        ) {
                                            Surface(
                                                color = Color.Black.copy(alpha = 0.55f),
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier.align(Alignment.TopStart)
                                            ) {
                                                Text(
                                                    text = tpl.subtitle,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .align(Alignment.BottomEnd)
                                                    .clip(CircleShape)
                                                    .background(Color(tpl.accentColor))
                                                    .border(1.5.dp, Color.White, CircleShape)
                                            )
                                        }
                                        val tplLayerCount = remember(tpl.id) { tpl.buildLayers().size }
                                        Text(
                                            text = tpl.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "$tplLayerCount vector layers",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // GALLERY HEADER + IMPORT CHIP + SEARCH & SORT CONTROLS
                item(span = { GridItemSpan(totalColumns) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "My Vector Canvas Library",
                                style = MaterialTheme.typography.titleMedium,
                                color = colorScheme.onBackground,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (projects.isNotEmpty()) {
                                    FilterChip(
                                        selected = multiSelectMode,
                                        onClick = {
                                            multiSelectMode = !multiSelectMode
                                            if (!multiSelectMode) selectedProjectIds = emptySet()
                                        },
                                        label = {
                                            Text(
                                                if (multiSelectMode) "Cancel" else "Select",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (multiSelectMode) Icons.Default.Close else Icons.Default.Checklist,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("project_browser_multiselect_toggle")
                                    )
                                }
                                AssistChip(
                                    onClick = onImportFile,
                                    label = { Text("Import", style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = {
                                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    modifier = Modifier.testTag("browser_import_chip")
                                )
                            }
                        }

                        if (multiSelectMode) {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = colorScheme.secondaryContainer,
                                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("project_browser_bulk_bar")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${selectedProjectIds.size} selected",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.onSecondaryContainer
                                        )
                                        TextButton(
                                            onClick = {
                                                val visibleIds = visibleProjects.map { it.id }.toSet()
                                                selectedProjectIds = if (selectedProjectIds.containsAll(visibleIds) && visibleIds.isNotEmpty()) {
                                                    emptySet()
                                                } else {
                                                    visibleIds
                                                }
                                            },
                                            modifier = Modifier.testTag("bulk_select_all_button")
                                        ) {
                                            val allVisibleSelected = visibleProjects.isNotEmpty() &&
                                                visibleProjects.all { it.id in selectedProjectIds }
                                            Text(if (allVisibleSelected) "Deselect All" else "Select All")
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilledTonalButton(
                                            onClick = { showBulkMoveFolderDialog = true },
                                            enabled = selectedProjectIds.isNotEmpty(),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("bulk_move_folder_button")
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Folder", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                val ids = selectedProjectIds
                                                if (ids.isNotEmpty()) {
                                                    onBulkDuplicateProjects(ids)
                                                    multiSelectMode = false
                                                    selectedProjectIds = emptySet()
                                                }
                                            },
                                            enabled = selectedProjectIds.isNotEmpty(),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("bulk_duplicate_button")
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Duplicate", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                        }
                                        Button(
                                            onClick = { showBulkDeleteConfirm = true },
                                            enabled = selectedProjectIds.isNotEmpty(),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colorScheme.error,
                                                contentColor = colorScheme.onError
                                            ),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("bulk_delete_button")
                                        ) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Delete", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }

                        if (projects.isNotEmpty() || searchQuery.isNotEmpty()) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search artboards by name or size...") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.large,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("browser_search_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(
                                    ProjectSortMode.RECENT to "Recent",
                                    ProjectSortMode.NAME to "Name",
                                    ProjectSortMode.SIZE to "Size"
                                ).forEach { (mode, label) ->
                                    FilterChip(
                                        selected = sortMode == mode,
                                        onClick = { sortMode = mode },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("browser_sort_${mode.name.lowercase()}")
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                Text(
                                    text = "${visibleProjects.size}/${projects.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }

                            // Folder Organization Filter Strip
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("project_folder_filter_row")
                            ) {
                                item {
                                    FilterChip(
                                        selected = selectedFolderFilter == "All",
                                        onClick = { selectedFolderFilter = "All" },
                                        label = { Text("All Folders", style = MaterialTheme.typography.labelSmall) },
                                        leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                        modifier = Modifier.testTag("folder_chip_all")
                                    )
                                }
                                lazyRowItems(allFolders) { folder ->
                                    FilterChip(
                                        selected = selectedFolderFilter == folder,
                                        onClick = { selectedFolderFilter = folder },
                                        label = { Text(folder, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("folder_chip_${folder.lowercase().replace(" ", "_")}")
                                    )
                                }
                            }
                        }
                    }
                }

                if (projects.isEmpty()) {
                    item(span = { GridItemSpan(totalColumns) }) {
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FilterFrames,
                                    contentDescription = null,
                                    tint = colorScheme.outline,
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No vector artwork yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Pick an offline template above, import an .svg/.pvect file, or tap New Canvas.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else if (visibleProjects.isEmpty()) {
                    item(span = { GridItemSpan(totalColumns) }) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "No artboards match \"$searchQuery\"",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colorScheme.onSurface
                                )
                                OutlinedButton(onClick = { searchQuery = "" }) {
                                    Text("Clear Search")
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = visibleProjects,
                        key = { it.id },
                        span = { GridItemSpan(cardSpan) }
                    ) { project ->
                        val meta = projectMetaMap[project.id]
                        val isCardSelected = project.id in selectedProjectIds
                        ProjectCard(
                            project = project,
                            folderName = meta?.folder.orEmpty(),
                            tags = meta?.tags.orEmpty(),
                            multiSelectMode = multiSelectMode,
                            isSelected = isCardSelected,
                            onSelect = {
                                if (multiSelectMode) {
                                    selectedProjectIds = if (isCardSelected) {
                                        selectedProjectIds - project.id
                                    } else {
                                        selectedProjectIds + project.id
                                    }
                                } else {
                                    onSelectProject(project.id)
                                }
                            },
                            onLongClick = {
                                multiSelectMode = true
                                selectedProjectIds = selectedProjectIds + project.id
                            },
                            onRename = { renamingProject = project },
                            onOrganize = { organizingProject = project },
                            onDuplicate = { onDuplicateProject(project.id) },
                            onBackup = { onBackupProject(project.id) },
                            onDelete = { onDeleteProject(project.id) }
                        )
                    }
                }
            }
        }

        // Material 3 Expressive FloatingActionButtonMenu
        FloatingActionButtonMenu(
            expanded = fabMenuExpanded,
            button = {
                ToggleFloatingActionButton(
                    checked = fabMenuExpanded,
                    onCheckedChange = { fabMenuExpanded = it },
                    modifier = Modifier.testTag("browser_fab_menu_toggle")
                ) {
                    Icon(
                        imageVector = if (fabMenuExpanded) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = if (fabMenuExpanded) "Close create menu" else "Open create menu"
                    )
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 8.dp, bottom = 8.dp)
        ) {
            FloatingActionButtonMenuItem(
                onClick = {
                    fabMenuExpanded = false
                    showWizard = true
                },
                icon = { Icon(Icons.Default.AddBox, contentDescription = null) },
                text = { Text("New Canvas") },
                modifier = Modifier.testTag("fab_menu_new_canvas")
            )
            FloatingActionButtonMenuItem(
                onClick = {
                    fabMenuExpanded = false
                    showVectorizer = true
                },
                icon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null) },
                text = { Text("Vectorize Image") },
                modifier = Modifier.testTag("fab_menu_vectorizer")
            )
            FloatingActionButtonMenuItem(
                onClick = {
                    fabMenuExpanded = false
                    editPhotoLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                text = { Text("Edit Photo") },
                modifier = Modifier.testTag("fab_menu_edit_photo")
            )
            FloatingActionButtonMenuItem(
                onClick = {
                    fabMenuExpanded = false
                    onImportFile()
                },
                icon = { Icon(Icons.Default.FileOpen, contentDescription = null) },
                text = { Text("Import .pvect / .svg") },
                modifier = Modifier.testTag("fab_menu_import_file")
            )
        }

        if (showWizard) {
            NewCanvasWizardDialog(
                onCreate = { name, w, h ->
                    showWizard = false
                    onCreateProject(name, w, h)
                },
                onDismiss = { showWizard = false }
            )
        }

        if (showVectorizer) {
            VectorizerDialog(
                onCreateProjectWithLayers = { name, w, h, layers ->
                    showVectorizer = false
                    onCreateProjectWithLayers(name, w, h, layers)
                },
                onDismiss = { showVectorizer = false }
            )
        }

        renamingProject?.let { target ->
            var draftName by remember(target.id) { mutableStateOf(target.name) }
            AlertDialog(
                onDismissRequest = { renamingProject = null },
                icon = {
                    Icon(
                        imageVector = Icons.Default.DriveFileRenameOutline,
                        contentDescription = null,
                        tint = colorScheme.primary
                    )
                },
                title = { Text("Rename Project") },
                text = {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        label = { Text("Project Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rename_project_input")
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val trimmed = draftName.trim()
                            if (trimmed.isNotEmpty()) {
                                onRenameProject(target.id, trimmed)
                            }
                            renamingProject = null
                        },
                        modifier = Modifier.testTag("confirm_rename_project_button")
                    ) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { renamingProject = null }) {
                        Text("Cancel")
                    }
                },
                shape = MaterialTheme.shapes.extraLarge
            )
        }

        organizingProject?.let { target ->
            val currentMeta = projectMetaMap[target.id] ?: ProjectFolderMeta()
            var draftFolder by remember(target.id) { mutableStateOf(currentMeta.folder) }
            var draftTagsText by remember(target.id) { mutableStateOf(currentMeta.tags.joinToString(", ")) }
            AlertDialog(
                onDismissRequest = { organizingProject = null },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = colorScheme.primary
                    )
                },
                title = { Text("Folder & Tags") },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("project_org_dialog")
                    ) {
                        Text(
                            "Quick Folders",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = draftFolder.isBlank(),
                                    onClick = { draftFolder = "" },
                                    label = { Text("None", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            lazyRowItems(allFolders) { f ->
                                FilterChip(
                                    selected = draftFolder == f,
                                    onClick = { draftFolder = f },
                                    label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = draftFolder,
                            onValueChange = { draftFolder = it },
                            label = { Text("Folder Name (or new folder)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("project_org_folder_input")
                        )
                        OutlinedTextField(
                            value = draftTagsText,
                            onValueChange = { draftTagsText = it },
                            label = { Text("Tags (comma separated)") },
                            placeholder = { Text("client, logo, v2") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("project_org_tags_input")
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val tags = draftTagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            ProjectOrganizationStore.setProjectMeta(context, target.id, draftFolder, tags)
                            orgRevision++
                            organizingProject = null
                        },
                        modifier = Modifier.testTag("project_org_save_btn")
                    ) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { organizingProject = null }) { Text("Cancel") }
                },
                shape = MaterialTheme.shapes.extraLarge
            )
        }

        if (showBulkDeleteConfirm && selectedProjectIds.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { showBulkDeleteConfirm = false },
                icon = {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = colorScheme.error
                    )
                },
                title = { Text("Delete ${selectedProjectIds.size} Projects?") },
                text = {
                    Text(
                        "This will permanently remove the selected projects from your device.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val ids = selectedProjectIds
                            showBulkDeleteConfirm = false
                            multiSelectMode = false
                            selectedProjectIds = emptySet()
                            onBulkDeleteProjects(ids)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.error,
                            contentColor = colorScheme.onError
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("confirm_bulk_delete_button")
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showBulkDeleteConfirm = false },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                },
                shape = MaterialTheme.shapes.extraLarge
            )
        }

        if (showBulkMoveFolderDialog && selectedProjectIds.isNotEmpty()) {
            var draftBulkFolder by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showBulkMoveFolderDialog = false },
                icon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                        contentDescription = null,
                        tint = colorScheme.primary
                    )
                },
                title = { Text("Move ${selectedProjectIds.size} Projects") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = draftBulkFolder.isBlank(),
                                    onClick = { draftBulkFolder = "" },
                                    label = { Text("None", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            lazyRowItems(allFolders) { f ->
                                FilterChip(
                                    selected = draftBulkFolder == f,
                                    onClick = { draftBulkFolder = f },
                                    label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = draftBulkFolder,
                            onValueChange = { draftBulkFolder = it },
                            label = { Text("Folder Name") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bulk_folder_input")
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val ids = selectedProjectIds
                            onBulkMoveProjectsToFolder(ids, draftBulkFolder.trim())
                            orgRevision++
                            showBulkMoveFolderDialog = false
                            multiSelectMode = false
                            selectedProjectIds = emptySet()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("confirm_bulk_move_folder_button")
                    ) {
                        Text("Move")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showBulkMoveFolderDialog = false },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                },
                shape = MaterialTheme.shapes.extraLarge
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProjectCard(
    project: ProjectEntity,
    folderName: String = "",
    tags: List<String> = emptyList(),
    multiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    onSelect: () -> Unit,
    onLongClick: () -> Unit = {},
    onRename: () -> Unit = {},
    onOrganize: () -> Unit = {},
    onDuplicate: () -> Unit = {},
    onBackup: () -> Unit = {},
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbnailBitmap = remember(project.thumbnailPath, project.modifiedAt) {
        val path = project.thumbnailPath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists() && file.length() > 0L) {
                runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
            } else null
        } else null
    }

    Card(
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) colorScheme.primary else colorScheme.outlineVariant
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.25f) else colorScheme.surfaceContainerLow
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(
                onClick = onSelect,
                onLongClick = onLongClick
            )
            .testTag("project_card_${project.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(
                        if (thumbnailBitmap != null) {
                            Brush.linearGradient(
                                colors = listOf(
                                    colorScheme.surfaceContainerHighest,
                                    colorScheme.surfaceContainer
                                )
                            )
                        } else {
                            Brush.linearGradient(
                                colors = listOf(
                                    colorScheme.primaryContainer.copy(alpha = 0.85f),
                                    colorScheme.tertiaryContainer.copy(alpha = 0.85f)
                                )
                            )
                        }
                    )
                    .border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f), MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnailBitmap != null) {
                    Image(
                        bitmap = thumbnailBitmap,
                        contentDescription = "${project.name} preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                            .testTag("project_thumbnail_${project.id}")
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Palette,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier.size(34.dp)
                    )
                }
                if (multiSelectMode) {
                    Surface(
                        shape = CircleShape,
                        color = if (isSelected) colorScheme.primary else colorScheme.surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.5.dp, if (isSelected) colorScheme.primary else colorScheme.outline),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(24.dp)
                            .testTag("project_select_badge_${project.id}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = project.name,
                style = MaterialTheme.typography.titleSmall,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${project.widthPx.toInt()} × ${project.heightPx.toInt()} px",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFontFamily,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )

            if (folderName.isNotBlank() || tags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (folderName.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = folderName,
                                fontSize = 10.sp,
                                color = colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    tags.take(2).forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = "#$tag",
                                fontSize = 10.sp,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val dateStr = remember(project.modifiedAt) {
                    SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(project.modifiedAt))
                }
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("project_menu_${project.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Project options",
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = {
                                Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            },
                            modifier = Modifier.testTag("rename_project_${project.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Folder & Tags") },
                            leadingIcon = {
                                Icon(Icons.Default.Folder, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onOrganize()
                            },
                            modifier = Modifier.testTag("organize_project_${project.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate") },
                            leadingIcon = {
                                Icon(Icons.Default.ContentCopy, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onDuplicate()
                            },
                            modifier = Modifier.testTag("duplicate_project_${project.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Backup (.pvect)") },
                            leadingIcon = {
                                Icon(Icons.Default.SaveAlt, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onBackup()
                            },
                            modifier = Modifier.testTag("backup_project_${project.id}")
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Delete", color = colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                            modifier = Modifier.testTag("delete_project_${project.id}")
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NewCanvasWizardDialog(
    onCreate: (String, Float, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf("New Project Design") }
    var widthText by remember { mutableStateOf("800") }
    var heightText by remember { mutableStateOf("1000") }
    var activePreset by remember { mutableStateOf("A4") }

    val presets = remember {
        listOf(
            Triple("Square", "1080", "1080"),
            Triple("A4", "800", "1100"),
            Triple("FHD", "1920", "1080"),
            Triple("Mobile", "1080", "2400")
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 520.dp)
                .testTag("new_canvas_wizard_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "New Design Canvas",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close wizard",
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wizard_project_name_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Artboard Presets",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    ExpressiveConnectedToggleGroup(
                        options = presets.map { it.first },
                        selectedOption = activePreset,
                        onSelect = { chosen ->
                            activePreset = chosen
                            presets.find { it.first == chosen }?.let {
                                widthText = it.second
                                heightText = it.third
                            }
                        },
                        labelProvider = { it },
                        testTagPrefix = "wizard_preset"
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { widthText = it },
                        label = { Text("Width (px)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("wizard_width_input")
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = { Text("Height (px)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("wizard_height_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("wizard_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val w = widthText.toFloatOrNull()?.coerceIn(64f, 8192f) ?: 800f
                            val h = heightText.toFloatOrNull()?.coerceIn(64f, 8192f) ?: 1000f
                            onCreate(name, w, h)
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("wizard_create_button")
                    ) {
                        Text("Create Artboard", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
