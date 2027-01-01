package com.example.ui.editor

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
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

private object HyperHomeTokens {
    val LightBg = Color(0xFFF7F7F7)
    val DarkBg = Color(0xFF000000)
    val LightCard = Color(0xFFFFFFFF)
    val DarkCard = Color(0xFF1C1C1E)
    val LightHero = Color(0xFFE5F1FF)
    val DarkHero = Color(0xFF0D2847)
    val LightHeroSubtitle = Color(0xFF3E6C9E)
    val DarkHeroSubtitle = Color(0xFF8AB9EC)
    val LightHeroTitle = Color(0xFF0B2545)
    val DarkHeroTitle = Color(0xFFF2F2F2)
    val XiaomiBlue = Color(0xFF0D84FF)
    val DarkBlueAccent = Color(0xFF3498FF)
    val DarkFabBg = Color(0xFF163354)
    val LightPill = Color(0xFFEBEBEB)
    val DarkPill = Color(0xFF2C2C2E)
    val LightPrimaryText = Color(0xFF1A1A1A)
    val DarkPrimaryText = Color(0xFFF2F2F2)
    val LightSecondaryText = Color(0xFF757575)
    val DarkSecondaryText = Color(0xFF8E8E93)
    val LightDivider = Color(0xFFE6E6E6)
    val DarkDivider = Color(0xFF2C2C2E)

    fun springFloat() = spring<Float>(
        dampingRatio = 0.8f,
        stiffness = Spring.StiffnessMediumLow
    )
}

@Composable
private fun rememberHyperPressScale(interactionSource: MutableInteractionSource, pressedScale: Float = 0.965f): Float {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = HyperHomeTokens.springFloat(),
        label = "hyper_press_scale"
    )
    return scale
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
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
    var showLibraryFilters by rememberSaveable { mutableStateOf(false) }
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

    val isDark = colorScheme.background.luminance() < 0.2f
    val bgColor = if (isDark) HyperHomeTokens.DarkBg else HyperHomeTokens.LightBg
    val cardColor = if (isDark) HyperHomeTokens.DarkCard else HyperHomeTokens.LightCard
    val pillColor = if (isDark) HyperHomeTokens.DarkPill else HyperHomeTokens.LightPill
    val heroBg = if (isDark) HyperHomeTokens.DarkHero else HyperHomeTokens.LightHero
    val heroTitle = if (isDark) HyperHomeTokens.DarkHeroTitle else HyperHomeTokens.LightHeroTitle
    val heroSubtitle = if (isDark) HyperHomeTokens.DarkHeroSubtitle else HyperHomeTokens.LightHeroSubtitle
    val primaryText = if (isDark) HyperHomeTokens.DarkPrimaryText else HyperHomeTokens.LightPrimaryText
    val secondaryText = if (isDark) HyperHomeTokens.DarkSecondaryText else HyperHomeTokens.LightSecondaryText
    val dividerColor = if (isDark) HyperHomeTokens.DarkDivider else HyperHomeTokens.LightDivider
    val accentBlue = HyperHomeTokens.XiaomiBlue
    val darkAccentBlue = if (isDark) HyperHomeTokens.DarkBlueAccent else HyperHomeTokens.XiaomiBlue

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1200.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = if (layoutClass == StudioLayoutClass.COMPACT) 16.dp else 24.dp)
        ) {
            // 1. HyperOS Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = todayStr.uppercase(Locale.getDefault()),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        color = if (isDark) HyperHomeTokens.DarkSecondaryText else HyperHomeTokens.XiaomiBlue
                    )
                    Text(
                        text = greeting,
                        fontSize = 28.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.5).sp,
                        color = primaryText
                    )
                }

                val settingsInteraction = remember { MutableInteractionSource() }
                val settingsScale = rememberHyperPressScale(settingsInteraction, 0.92f)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .graphicsLayer {
                            scaleX = settingsScale
                            scaleY = settingsScale
                        }
                        .testTag("browser_settings_button_wrapper")
                ) {
                    IconButton(
                        onClick = onOpenSettings,
                        interactionSource = settingsInteraction,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("browser_settings_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(cardColor)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Open Studio Settings",
                                tint = primaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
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
                            shape = RoundedCornerShape(18.dp),
                            color = colorScheme.tertiaryContainer,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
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
                                        imageVector = Icons.Rounded.Restore,
                                        contentDescription = null,
                                        tint = colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Unsaved Session Found",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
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
                                        shape = CircleShape,
                                        border = BorderStroke(0.5.dp, dividerColor),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("crash_recovery_dismiss_button")
                                    ) {
                                        Text("Discard")
                                    }
                                    Button(
                                        onClick = onRestoreRecovery,
                                        shape = CircleShape,
                                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colorScheme.tertiary,
                                            contentColor = colorScheme.onTertiary
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("crash_recovery_restore_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.History,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Restore", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Hero Action Banner ("New Canvas")
                item(span = { GridItemSpan(totalColumns) }) {
                    val heroInteraction = remember { MutableInteractionSource() }
                    val heroScale = rememberHyperPressScale(heroInteraction, 0.98f)
                    Surface(
                        onClick = { showWizard = true },
                        interactionSource = heroInteraction,
                        shape = RoundedCornerShape(22.dp),
                        color = heroBg,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = heroScale
                                scaleY = heroScale
                            }
                            .testTag("hero_new_canvas_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "New Canvas",
                                    fontSize = 18.sp,
                                    lineHeight = 23.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.2).sp,
                                    color = heroTitle
                                )
                                Text(
                                    text = if (projects.isEmpty()) {
                                        "Presets or custom size"
                                    } else {
                                        "${projects.size} saved • Presets or custom size"
                                    },
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = heroSubtitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            IconButton(
                                onClick = { showWizard = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("hero_new_canvas_button")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(accentBlue)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Create new canvas",
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Quick Tool Pills (2-Column Stadium Pill Row)
                item(span = { GridItemSpan(halfSpan) }) {
                    val vecInteraction = remember { MutableInteractionSource() }
                    val vecScale = rememberHyperPressScale(vecInteraction)
                    Surface(
                        onClick = { showVectorizer = true },
                        interactionSource = vecInteraction,
                        shape = CircleShape,
                        color = cardColor,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .graphicsLayer {
                                scaleX = vecScale
                                scaleY = vecScale
                            }
                            .testTag("launch_vectorizer_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                tint = darkAccentBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Vectorize",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                item(span = { GridItemSpan(halfSpan) }) {
                    val photoInteraction = remember { MutableInteractionSource() }
                    val photoScale = rememberHyperPressScale(photoInteraction)
                    Surface(
                        onClick = {
                            editPhotoLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        interactionSource = photoInteraction,
                        shape = CircleShape,
                        color = cardColor,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .graphicsLayer {
                                scaleX = photoScale
                                scaleY = photoScale
                            }
                            .testTag("launch_edit_photo_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                tint = darkAccentBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Edit Photo",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // 4. Starter Templates Carousel (LazyRow)
                item(span = { GridItemSpan(totalColumns) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Starter Templates",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                            color = primaryText,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("browser_templates_row")
                        ) {
                            lazyRowItems(starterTemplates, key = { it.id }) { tpl ->
                                val ratioBadge = remember(tpl.width, tpl.height) {
                                    val w = tpl.width.toInt().coerceAtLeast(1)
                                    val h = tpl.height.toInt().coerceAtLeast(1)
                                    var a = w
                                    var b = h
                                    while (b != 0) {
                                        val t = a % b
                                        a = b
                                        b = t
                                    }
                                    val rw = w / a
                                    val rh = h / a
                                    if (rw <= 21 && rh <= 21) "$rw:$rh" else "${w}×${h}"
                                }
                                val tplInteraction = remember { MutableInteractionSource() }
                                val tplScale = rememberHyperPressScale(tplInteraction, 0.96f)
                                Surface(
                                    onClick = { onSelectTemplate(tpl) },
                                    interactionSource = tplInteraction,
                                    shape = RoundedCornerShape(18.dp),
                                    color = cardColor,
                                    tonalElevation = 0.dp,
                                    shadowElevation = 0.dp,
                                    modifier = Modifier
                                        .width(180.dp)
                                        .graphicsLayer {
                                            scaleX = tplScale
                                            scaleY = tplScale
                                        }
                                        .testTag("template_card_${tpl.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(92.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    Brush.linearGradient(
                                                        colors = listOf(
                                                            Color(tpl.artboardColor),
                                                            Color(tpl.accentColor)
                                                        )
                                                    )
                                                )
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = accentBlue,
                                                tonalElevation = 0.dp,
                                                shadowElevation = 0.dp,
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(6.dp)
                                            ) {
                                                Text(
                                                    text = ratioBadge,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = MonoFontFamily,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Column(
                                            modifier = Modifier.padding(horizontal = 2.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = tpl.title,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = primaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = tpl.subtitle,
                                                fontSize = 12.sp,
                                                color = secondaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. Library Header + Search Circle + Select/Import Pills
                item(span = { GridItemSpan(totalColumns) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Library",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.2).sp,
                                color = primaryText,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { showLibraryFilters = !showLibraryFilters },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("browser_filter_toggle")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(if (showLibraryFilters) accentBlue.copy(alpha = if (isDark) 0.22f else 0.14f) else cardColor)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = "Search and filter library",
                                            tint = if (showLibraryFilters) darkAccentBlue else primaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (projects.isNotEmpty()) {
                                    val selInteraction = remember { MutableInteractionSource() }
                                    val selScale = rememberHyperPressScale(selInteraction, 0.94f)
                                    Surface(
                                        onClick = {
                                            multiSelectMode = !multiSelectMode
                                            if (!multiSelectMode) selectedProjectIds = emptySet()
                                        },
                                        interactionSource = selInteraction,
                                        shape = CircleShape,
                                        color = if (multiSelectMode) accentBlue else cardColor,
                                        tonalElevation = 0.dp,
                                        shadowElevation = 0.dp,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .graphicsLayer {
                                                scaleX = selScale
                                                scaleY = selScale
                                            }
                                            .testTag("project_browser_multiselect_toggle")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (multiSelectMode) Icons.Rounded.Close else Icons.Rounded.CheckCircleOutline,
                                                contentDescription = null,
                                                tint = if (multiSelectMode) Color.White else primaryText,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = if (multiSelectMode) "Cancel" else "Select",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (multiSelectMode) Color.White else primaryText,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                val impInteraction = remember { MutableInteractionSource() }
                                val impScale = rememberHyperPressScale(impInteraction, 0.94f)
                                Surface(
                                    onClick = onImportFile,
                                    interactionSource = impInteraction,
                                    shape = CircleShape,
                                    color = cardColor,
                                    tonalElevation = 0.dp,
                                    shadowElevation = 0.dp,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .graphicsLayer {
                                            scaleX = impScale
                                            scaleY = impScale
                                        }
                                        .testTag("browser_import_chip")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FileOpen,
                                            contentDescription = null,
                                            tint = darkAccentBlue,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Import",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = primaryText,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        if (multiSelectMode) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = cardColor,
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("project_browser_bulk_bar")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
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
                                            fontWeight = FontWeight.SemiBold,
                                            color = primaryText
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
                                            Text(if (allVisibleSelected) "Deselect All" else "Select All", color = darkAccentBlue)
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
                                            shape = CircleShape,
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = pillColor,
                                                contentColor = primaryText
                                            ),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("bulk_move_folder_button")
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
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
                                            shape = CircleShape,
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = pillColor,
                                                contentColor = primaryText
                                            ),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("bulk_duplicate_button")
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Duplicate", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                        }
                                        Button(
                                            onClick = { showBulkDeleteConfirm = true },
                                            enabled = selectedProjectIds.isNotEmpty(),
                                            shape = CircleShape,
                                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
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
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Delete", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }

                        val filtersVisible = showLibraryFilters ||
                            searchQuery.isNotEmpty() ||
                            selectedFolderFilter != "All"
                        if (filtersVisible) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search artboards by name or size...", color = secondaryText) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = secondaryText) },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = secondaryText)
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = CircleShape,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = cardColor,
                                    unfocusedContainerColor = cardColor,
                                    focusedBorderColor = darkAccentBlue.copy(alpha = 0.55f),
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedTextColor = primaryText,
                                    unfocusedTextColor = primaryText
                                ),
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
                                        shape = CircleShape,
                                        border = null,
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = cardColor,
                                            labelColor = secondaryText,
                                            selectedContainerColor = accentBlue.copy(alpha = if (isDark) 0.22f else 0.14f),
                                            selectedLabelColor = darkAccentBlue
                                        ),
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium) },
                                        modifier = Modifier.testTag("browser_sort_${mode.name.lowercase()}")
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                Text(
                                    text = "${visibleProjects.size}/${projects.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = secondaryText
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
                                        shape = CircleShape,
                                        border = null,
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = cardColor,
                                            labelColor = secondaryText,
                                            iconColor = secondaryText,
                                            selectedContainerColor = accentBlue.copy(alpha = if (isDark) 0.22f else 0.14f),
                                            selectedLabelColor = darkAccentBlue,
                                            selectedLeadingIconColor = darkAccentBlue
                                        ),
                                        label = { Text("All Folders", style = MaterialTheme.typography.labelSmall) },
                                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                        modifier = Modifier.testTag("folder_chip_all")
                                    )
                                }
                                lazyRowItems(allFolders) { folder ->
                                    FilterChip(
                                        selected = selectedFolderFilter == folder,
                                        onClick = { selectedFolderFilter = folder },
                                        shape = CircleShape,
                                        border = null,
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = cardColor,
                                            labelColor = secondaryText,
                                            selectedContainerColor = accentBlue.copy(alpha = if (isDark) 0.22f else 0.14f),
                                            selectedLabelColor = darkAccentBlue
                                        ),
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
                            shape = RoundedCornerShape(18.dp),
                            color = cardColor,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterFrames,
                                    contentDescription = null,
                                    tint = secondaryText.copy(alpha = 0.65f),
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No vector artwork yet",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryText
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Pick an offline template above, import an .svg/.pvect file, or tap New Canvas.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryText,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else if (visibleProjects.isEmpty()) {
                    item(span = { GridItemSpan(totalColumns) }) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cardColor,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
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
                                    color = primaryText
                                )
                                OutlinedButton(
                                    onClick = { searchQuery = "" },
                                    shape = CircleShape,
                                    border = BorderStroke(0.5.dp, dividerColor)
                                ) {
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

        // Scrim when FAB menu is expanded so tapping outside dismisses cleanly
        AnimatedVisibility(
            visible = fabMenuExpanded,
            enter = fadeIn(HyperHomeTokens.springFloat()),
            exit = fadeOut(HyperHomeTokens.springFloat())
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (isDark) 0.45f else 0.18f))
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { fabMenuExpanded = false }
                    )
            )
        }

        // 6. HyperOS Squircle Floating Action Button + Expandable Pill Menu
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 16.dp)
        ) {
            AnimatedVisibility(
                visible = fabMenuExpanded,
                enter = fadeIn(HyperHomeTokens.springFloat()) + slideInVertically(
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
                ) { it / 2 } + scaleIn(initialScale = 0.92f, animationSpec = HyperHomeTokens.springFloat()),
                exit = fadeOut(HyperHomeTokens.springFloat()) + slideOutVertically(
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
                ) { it / 2 } + scaleOut(targetScale = 0.92f, animationSpec = HyperHomeTokens.springFloat())
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HyperFabMenuPill(
                        label = "New Canvas",
                        icon = Icons.Rounded.AddBox,
                        cardColor = cardColor,
                        borderColor = dividerColor,
                        contentColor = primaryText,
                        iconTint = darkAccentBlue,
                        testTag = "fab_menu_new_canvas",
                        onClick = {
                            fabMenuExpanded = false
                            showWizard = true
                        }
                    )
                    HyperFabMenuPill(
                        label = "Vectorize Image",
                        icon = Icons.Rounded.AutoFixHigh,
                        cardColor = cardColor,
                        borderColor = dividerColor,
                        contentColor = primaryText,
                        iconTint = darkAccentBlue,
                        testTag = "fab_menu_vectorizer",
                        onClick = {
                            fabMenuExpanded = false
                            showVectorizer = true
                        }
                    )
                    HyperFabMenuPill(
                        label = "Edit Photo",
                        icon = Icons.Rounded.PhotoLibrary,
                        cardColor = cardColor,
                        borderColor = dividerColor,
                        contentColor = primaryText,
                        iconTint = darkAccentBlue,
                        testTag = "fab_menu_edit_photo",
                        onClick = {
                            fabMenuExpanded = false
                            editPhotoLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                    HyperFabMenuPill(
                        label = "Import .pvect / .svg",
                        icon = Icons.Rounded.FileOpen,
                        cardColor = cardColor,
                        borderColor = dividerColor,
                        contentColor = primaryText,
                        iconTint = darkAccentBlue,
                        testTag = "fab_menu_import_file",
                        onClick = {
                            fabMenuExpanded = false
                            onImportFile()
                        }
                    )
                }
            }

            val fabInteraction = remember { MutableInteractionSource() }
            val fabScale = rememberHyperPressScale(fabInteraction, 0.92f)
            val fabRotation by animateFloatAsState(
                targetValue = if (fabMenuExpanded) 45f else 0f,
                animationSpec = HyperHomeTokens.springFloat(),
                label = "hyper_fab_rotation"
            )
            FloatingActionButton(
                onClick = { fabMenuExpanded = !fabMenuExpanded },
                interactionSource = fabInteraction,
                shape = RoundedCornerShape(18.dp),
                containerColor = if (isDark) HyperHomeTokens.DarkFabBg else HyperHomeTokens.XiaomiBlue,
                contentColor = if (isDark) HyperHomeTokens.DarkBlueAccent else Color.White,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                    focusedElevation = 0.dp,
                    hoveredElevation = 0.dp
                ),
                modifier = Modifier
                    .size(56.dp)
                    .graphicsLayer {
                        scaleX = fabScale
                        scaleY = fabScale
                    }
                    .testTag("browser_fab_menu_toggle")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = if (fabMenuExpanded) "Close create menu" else "Open create menu",
                    modifier = Modifier
                        .size(26.dp)
                        .graphicsLayer { rotationZ = fabRotation }
                )
            }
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
                containerColor = cardColor,
                tonalElevation = 0.dp,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.DriveFileRenameOutline,
                        contentDescription = null,
                        tint = darkAccentBlue
                    )
                },
                title = { Text("Rename Project", color = primaryText, fontWeight = FontWeight.SemiBold) },
                text = {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        label = { Text("Project Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = darkAccentBlue,
                            unfocusedBorderColor = dividerColor,
                            focusedTextColor = primaryText,
                            unfocusedTextColor = primaryText
                        ),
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
                        shape = CircleShape,
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("confirm_rename_project_button")
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { renamingProject = null },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancel", color = secondaryText)
                    }
                },
                shape = RoundedCornerShape(24.dp)
            )
        }

        organizingProject?.let { target ->
            val currentMeta = projectMetaMap[target.id] ?: ProjectFolderMeta()
            var draftFolder by remember(target.id) { mutableStateOf(currentMeta.folder) }
            var draftTagsText by remember(target.id) { mutableStateOf(currentMeta.tags.joinToString(", ")) }
            AlertDialog(
                onDismissRequest = { organizingProject = null },
                containerColor = cardColor,
                tonalElevation = 0.dp,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = darkAccentBlue
                    )
                },
                title = { Text("Folder & Tags", color = primaryText, fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("project_org_dialog")
                    ) {
                        Text(
                            "Quick Folders",
                            style = MaterialTheme.typography.labelMedium,
                            color = secondaryText
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = draftFolder.isBlank(),
                                    onClick = { draftFolder = "" },
                                    shape = CircleShape,
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = pillColor,
                                        labelColor = secondaryText,
                                        selectedContainerColor = accentBlue.copy(alpha = if (isDark) 0.24f else 0.14f),
                                        selectedLabelColor = darkAccentBlue
                                    ),
                                    label = { Text("None", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            lazyRowItems(allFolders) { f ->
                                FilterChip(
                                    selected = draftFolder == f,
                                    onClick = { draftFolder = f },
                                    shape = CircleShape,
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = pillColor,
                                        labelColor = secondaryText,
                                        selectedContainerColor = accentBlue.copy(alpha = if (isDark) 0.24f else 0.14f),
                                        selectedLabelColor = darkAccentBlue
                                    ),
                                    label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = draftFolder,
                            onValueChange = { draftFolder = it },
                            label = { Text("Folder Name (or new folder)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = darkAccentBlue,
                                unfocusedBorderColor = dividerColor,
                                focusedTextColor = primaryText,
                                unfocusedTextColor = primaryText
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("project_org_folder_input")
                        )
                        OutlinedTextField(
                            value = draftTagsText,
                            onValueChange = { draftTagsText = it },
                            label = { Text("Tags (comma separated)") },
                            placeholder = { Text("client, logo, v2") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = darkAccentBlue,
                                unfocusedBorderColor = dividerColor,
                                focusedTextColor = primaryText,
                                unfocusedTextColor = primaryText
                            ),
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
                        shape = CircleShape,
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("project_org_save_btn")
                    ) { Text("Save", fontWeight = FontWeight.SemiBold) }
                },
                dismissButton = {
                    TextButton(
                        onClick = { organizingProject = null },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Cancel", color = secondaryText) }
                },
                shape = RoundedCornerShape(24.dp)
            )
        }

        if (showBulkDeleteConfirm && selectedProjectIds.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { showBulkDeleteConfirm = false },
                containerColor = cardColor,
                tonalElevation = 0.dp,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        tint = colorScheme.error
                    )
                },
                title = { Text("Delete ${selectedProjectIds.size} Projects?", color = primaryText, fontWeight = FontWeight.SemiBold) },
                text = {
                    Text(
                        "This will permanently remove the selected projects from your device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryText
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
                        shape = CircleShape,
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.error,
                            contentColor = colorScheme.onError
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("confirm_bulk_delete_button")
                    ) {
                        Text("Delete", fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showBulkDeleteConfirm = false },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancel", color = secondaryText)
                    }
                },
                shape = RoundedCornerShape(24.dp)
            )
        }

        if (showBulkMoveFolderDialog && selectedProjectIds.isNotEmpty()) {
            var draftBulkFolder by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showBulkMoveFolderDialog = false },
                containerColor = cardColor,
                tonalElevation = 0.dp,
                icon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                        contentDescription = null,
                        tint = darkAccentBlue
                    )
                },
                title = { Text("Move ${selectedProjectIds.size} Projects", color = primaryText, fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = draftBulkFolder.isBlank(),
                                    onClick = { draftBulkFolder = "" },
                                    shape = CircleShape,
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = pillColor,
                                        labelColor = secondaryText,
                                        selectedContainerColor = accentBlue.copy(alpha = if (isDark) 0.24f else 0.14f),
                                        selectedLabelColor = darkAccentBlue
                                    ),
                                    label = { Text("None", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            lazyRowItems(allFolders) { f ->
                                FilterChip(
                                    selected = draftBulkFolder == f,
                                    onClick = { draftBulkFolder = f },
                                    shape = CircleShape,
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = pillColor,
                                        labelColor = secondaryText,
                                        selectedContainerColor = accentBlue.copy(alpha = if (isDark) 0.24f else 0.14f),
                                        selectedLabelColor = darkAccentBlue
                                    ),
                                    label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = draftBulkFolder,
                            onValueChange = { draftBulkFolder = it },
                            label = { Text("Folder Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = darkAccentBlue,
                                unfocusedBorderColor = dividerColor,
                                focusedTextColor = primaryText,
                                unfocusedTextColor = primaryText
                            ),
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
                        shape = CircleShape,
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("confirm_bulk_move_folder_button")
                    ) {
                        Text("Move", fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showBulkMoveFolderDialog = false },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancel", color = secondaryText)
                    }
                },
                shape = RoundedCornerShape(24.dp)
            )
        }
    }
}

@Composable
private fun HyperFabMenuPill(
    label: String,
    icon: ImageVector,
    cardColor: Color,
    borderColor: Color,
    contentColor: Color,
    iconTint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val scale = rememberHyperPressScale(interactionSource, 0.95f)
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = CircleShape,
        color = cardColor,
        border = BorderStroke(0.5.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1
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
    val isDark = colorScheme.background.luminance() < 0.2f
    val cardColor = if (isDark) HyperHomeTokens.DarkCard else HyperHomeTokens.LightCard
    val pillColor = if (isDark) HyperHomeTokens.DarkPill else HyperHomeTokens.LightPill
    val primaryText = if (isDark) HyperHomeTokens.DarkPrimaryText else HyperHomeTokens.LightPrimaryText
    val secondaryText = if (isDark) HyperHomeTokens.DarkSecondaryText else HyperHomeTokens.LightSecondaryText
    val dividerColor = if (isDark) HyperHomeTokens.DarkDivider else HyperHomeTokens.LightDivider
    val accentBlue = HyperHomeTokens.XiaomiBlue
    val darkAccentBlue = if (isDark) HyperHomeTokens.DarkBlueAccent else HyperHomeTokens.XiaomiBlue

    var menuExpanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val scale = rememberHyperPressScale(interactionSource, 0.965f)

    val thumbnailBitmap = remember(project.thumbnailPath, project.modifiedAt) {
        val path = project.thumbnailPath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists() && file.length() > 0L) {
                runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
            } else null
        } else null
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            if (isDark) HyperHomeTokens.DarkHero else HyperHomeTokens.LightHero
        } else {
            cardColor
        },
        border = if (isSelected) BorderStroke(1.5.dp, accentBlue) else null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onSelect,
                onLongClick = onLongClick
            )
            .testTag("project_card_${project.id}")
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (thumbnailBitmap != null) {
                            Brush.linearGradient(
                                colors = if (isDark) {
                                    listOf(Color(0xFF262629), Color(0xFF1E1E21))
                                } else {
                                    listOf(Color(0xFFF2F4F8), Color(0xFFE9EDF5))
                                }
                            )
                        } else {
                            Brush.linearGradient(
                                colors = if (isDark) {
                                    listOf(Color(0xFF132D4C), Color(0xFF1D3A5F))
                                } else {
                                    listOf(Color(0xFFE8F2FF), Color(0xFFDCEBFF))
                                }
                            )
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnailBitmap != null) {
                    Image(
                        bitmap = thumbnailBitmap,
                        contentDescription = "${project.name} preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp)
                            .testTag("project_thumbnail_${project.id}")
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = darkAccentBlue.copy(alpha = if (isDark) 0.85f else 0.72f),
                        modifier = Modifier.size(38.dp)
                    )
                }
                if (multiSelectMode) {
                    Surface(
                        shape = CircleShape,
                        color = if (isSelected) accentBlue else cardColor.copy(alpha = 0.88f),
                        border = BorderStroke(1.5.dp, if (isSelected) accentBlue else secondaryText.copy(alpha = 0.5f)),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(24.dp)
                            .testTag("project_select_badge_${project.id}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp)
            ) {
                Text(
                    text = project.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "${project.widthPx.toInt()} × ${project.heightPx.toInt()} px",
                    fontSize = 11.5.sp,
                    fontFamily = MonoFontFamily,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )

                if (folderName.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = pillColor,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Text(
                            text = folderName,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = darkAccentBlue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dateStr = remember(project.modifiedAt) {
                        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(project.modifiedAt))
                    }
                    Text(
                        text = dateStr,
                        fontSize = 11.sp,
                        color = secondaryText.copy(alpha = 0.85f),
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
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Project options",
                                tint = secondaryText,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = cardColor,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Rename", color = primaryText) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null, tint = primaryText)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                },
                                modifier = Modifier.testTag("rename_project_${project.id}")
                            )
                            DropdownMenuItem(
                                text = { Text("Folder & Tags", color = primaryText) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = primaryText)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOrganize()
                                },
                                modifier = Modifier.testTag("organize_project_${project.id}")
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate", color = primaryText) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = primaryText)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDuplicate()
                                },
                                modifier = Modifier.testTag("duplicate_project_${project.id}")
                            )
                            DropdownMenuItem(
                                text = { Text("Backup (.pvect)", color = primaryText) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.SaveAlt, contentDescription = null, tint = primaryText)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onBackup()
                                },
                                modifier = Modifier.testTag("backup_project_${project.id}")
                            )
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = dividerColor,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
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
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NewCanvasWizardDialog(
    onCreate: (String, Float, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.2f
    val cardColor = if (isDark) HyperHomeTokens.DarkCard else HyperHomeTokens.LightCard
    val pillColor = if (isDark) HyperHomeTokens.DarkPill else HyperHomeTokens.LightPill
    val primaryText = if (isDark) HyperHomeTokens.DarkPrimaryText else HyperHomeTokens.LightPrimaryText
    val secondaryText = if (isDark) HyperHomeTokens.DarkSecondaryText else HyperHomeTokens.LightSecondaryText
    val dividerColor = if (isDark) HyperHomeTokens.DarkDivider else HyperHomeTokens.LightDivider
    val accentBlue = HyperHomeTokens.XiaomiBlue
    val darkAccentBlue = if (isDark) HyperHomeTokens.DarkBlueAccent else HyperHomeTokens.XiaomiBlue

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
            shape = RoundedCornerShape(24.dp),
            color = cardColor,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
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
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        color = primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(pillColor)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close wizard",
                                tint = secondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = darkAccentBlue,
                        unfocusedBorderColor = dividerColor,
                        focusedTextColor = primaryText,
                        unfocusedTextColor = primaryText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wizard_project_name_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Artboard Presets",
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryText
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
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = darkAccentBlue,
                            unfocusedBorderColor = dividerColor,
                            focusedTextColor = primaryText,
                            unfocusedTextColor = primaryText
                        ),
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
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = darkAccentBlue,
                            unfocusedBorderColor = dividerColor,
                            focusedTextColor = primaryText,
                            unfocusedTextColor = primaryText
                        ),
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
                    FilledTonalButton(
                        onClick = onDismiss,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = pillColor,
                            contentColor = primaryText
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("wizard_cancel_button")
                    ) {
                        Text("Cancel", fontWeight = FontWeight.Medium)
                    }
                    Button(
                        onClick = {
                            val w = widthText.toFloatOrNull()?.coerceIn(64f, 8192f) ?: 800f
                            val h = heightText.toFloatOrNull()?.coerceIn(64f, 8192f) ?: 1000f
                            onCreate(name, w, h)
                        },
                        shape = CircleShape,
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("wizard_create_button")
                    ) {
                        Text("Create Artboard", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
