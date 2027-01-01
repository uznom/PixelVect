package com.example.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.DrawableRes
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.painterResource
import com.composables.icons.lucide.R as LucideR
import com.example.data.model.PerspectiveGridMode
import com.example.ui.theme.HyperMotion
import com.example.ui.theme.LocalHyperColors
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

/**
 * 100% HyperOS 4 Editor Header:
 * Left: Back | Undo (long-press History) | Redo (40.dp circular pills in 48.dp touch targets)
 * Right: Layers toggle (with badge) | Export CircleShape pill | Workspace Menu.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun MinimalEditorTopBar(
    projectName: String,
    artboardWidth: Float,
    artboardHeight: Float,
    zoom: Float,
    zoomStep: Float,
    canUndo: Boolean,
    canRedo: Boolean,
    isWideLayout: Boolean,
    showRulers: Boolean,
    wireframeMode: Boolean,
    gridEnabled: Boolean,
    snapEnabled: Boolean,
    smartGuidesEnabled: Boolean,
    perspectiveGridMode: PerspectiveGridMode,
    beforeAfterSplitEnabled: Boolean,
    showArtboardStrip: Boolean,
    artboardCount: Int,
    activeArtboardIndex: Int,
    hasGuides: Boolean,
    exportMenuOpen: Boolean,
    workspaceMenuOpen: Boolean,
    isLayersOpen: Boolean = false,
    layersCount: Int = 0,
    selectedCount: Int = 0,
    onToggleLayers: (() -> Unit)? = null,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onOpenHistory: () -> Unit,
    onRedo: () -> Unit,
    onOpenExportStudio: () -> Unit,
    onToggleExportMenu: (Boolean) -> Unit,
    onQuickExportPng: () -> Unit,
    onQuickExportSvg: () -> Unit,
    onQuickBackupPvect: () -> Unit,
    onToggleWorkspaceMenu: (Boolean) -> Unit,
    onOpenCommandPalette: () -> Unit,
    onToggleArtboards: () -> Unit,
    onToggleRulers: () -> Unit,
    onToggleWireframe: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleSnap: () -> Unit,
    onToggleSmartGuides: () -> Unit,
    onCyclePerspectiveGrid: () -> Unit,
    onToggleBeforeAfter: () -> Unit,
    onAddCenterHGuide: () -> Unit,
    onAddCenterVGuide: () -> Unit,
    onClearGuides: () -> Unit,
    onFitArtboard: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenShortcuts: () -> Unit
) {
    val hc = LocalHyperColors.current
    val cs = MaterialTheme.colorScheme
    val hasActiveOverlay = wireframeMode || showRulers || showArtboardStrip || beforeAfterSplitEnabled

    Surface(
        color = hc.background,
        contentColor = hc.primaryText,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag("editor_header_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Back circle button
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(48.dp)
                    .testTag("editor_back_button")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(hc.cardSurface)
                ) {
                    Icon(
                        painter = painterResource(LucideR.drawable.lucide_ic_arrow_left),
                        contentDescription = "Back",
                        tint = hc.primaryText,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            // Undo (long-press opens Visual History Timeline)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(48.dp)
                    .clip(CircleShape)
                    .alpha(if (canUndo) 1f else 0.35f)
                    .combinedClickable(
                        enabled = true,
                        onClick = { if (canUndo) onUndo() },
                        onLongClick = onOpenHistory
                    )
                    .testTag("editor_undo_button")
            ) {
                Icon(
                    painter = painterResource(LucideR.drawable.lucide_ic_undo_2),
                    contentDescription = if (canUndo) "Undo (long press for history)" else "Undo unavailable",
                    tint = hc.primaryText,
                    modifier = Modifier.size(19.dp)
                )
            }

            // Redo
            IconButton(
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(48.dp)
                    .testTag("editor_redo_button")
            ) {
                Icon(
                    painter = painterResource(LucideR.drawable.lucide_ic_redo_2),
                    contentDescription = "Redo",
                    tint = if (canRedo) hc.primaryText else hc.secondaryText.copy(alpha = 0.4f),
                    modifier = Modifier.size(19.dp)
                )
            }

            if (isWideLayout) {
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = projectName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp
                        ),
                        color = hc.primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${artboardWidth.toInt()}×${artboardHeight.toInt()} px • ${(zoom * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = hc.secondaryText,
                        maxLines = 1
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            // Layers button right on the Header (as requested)
            if (onToggleLayers != null) {
                val layersBg by animateColorAsState(
                    targetValue = if (isLayersOpen) {
                        hc.primaryAccent.copy(alpha = if (hc.isDark) 0.24f else 0.14f)
                    } else {
                        hc.cardSurface
                    },
                    animationSpec = HyperMotion.colorSpec,
                    label = "header_layers_bg"
                )
                val layersTint by animateColorAsState(
                    targetValue = if (isLayersOpen) hc.primaryAccent else hc.primaryText,
                    animationSpec = HyperMotion.colorSpec,
                    label = "header_layers_tint"
                )
                IconButton(
                    onClick = onToggleLayers,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .testTag("editor_header_layers_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(layersBg)
                    ) {
                        BadgedBox(
                            badge = {
                                val badgeNum = if (selectedCount >= 2) selectedCount else 0
                                if (badgeNum > 0) {
                                    Badge(
                                        containerColor = hc.primaryAccent,
                                        contentColor = Color.White
                                    ) {
                                        Text("$badgeNum", fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                } else if (layersCount > 0 && isLayersOpen) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(hc.primaryAccent)
                                    )
                                }
                            }
                        ) {
                            Icon(
                                painter = painterResource(LucideR.drawable.lucide_ic_layers),
                                contentDescription = if (isLayersOpen) "Close Layers" else "Open Layers ($layersCount)",
                                tint = layersTint,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // Export HyperOS 4 Split Pill + Quick Export Chevron
            Box(modifier = Modifier.padding(horizontal = 2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .combinedClickable(
                                onClick = onOpenExportStudio,
                                onLongClick = { onToggleExportMenu(true) }
                            )
                            .testTag("editor_export_button")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(topStart = 19.dp, bottomStart = 19.dp),
                            color = hc.primaryAccent,
                            contentColor = Color.White,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .height(38.dp)
                                    .padding(start = 12.dp, end = 8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(LucideR.drawable.lucide_ic_upload),
                                    contentDescription = "Export Artwork",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Export",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(38.dp)
                            .background(hc.primaryAccent)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .width(1.dp)
                                .height(18.dp)
                                .background(Color.White.copy(alpha = 0.28f))
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .combinedClickable(onClick = { onToggleExportMenu(!exportMenuOpen) })
                            .testTag("editor_export_split_menu_button")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(topEnd = 19.dp, bottomEnd = 19.dp),
                            color = hc.primaryAccent,
                            contentColor = Color.White,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .height(38.dp)
                                    .padding(start = 6.dp, end = 9.dp)
                            ) {
                                Icon(
                                    painter = painterResource(LucideR.drawable.lucide_ic_chevron_down),
                                    contentDescription = "Quick Export Options",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                DropdownMenu(
                    expanded = exportMenuOpen,
                    onDismissRequest = { onToggleExportMenu(false) },
                    containerColor = hc.cardSurface,
                    border = BorderStroke(1.dp, if (hc.isDark) Color(0xFF3A3A3D) else Color(0xFFDFE2E8)),
                    tonalElevation = 0.dp,
                    shadowElevation = 8.dp,
                    shape = RoundedCornerShape(22.dp)
                ) {
                    DropdownMenuItem(
                        text = { Text("Export Studio...", color = hc.primaryText, fontWeight = FontWeight.Medium) },
                        leadingIcon = { Icon(painterResource(LucideR.drawable.lucide_ic_upload), contentDescription = null, tint = hc.primaryAccent, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            onToggleExportMenu(false)
                            onOpenExportStudio()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Quick PNG (2x)", color = hc.primaryText) },
                        leadingIcon = { Icon(painterResource(LucideR.drawable.lucide_ic_image), contentDescription = null, tint = hc.primaryText, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            onToggleExportMenu(false)
                            onQuickExportPng()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Quick SVG Vector", color = hc.primaryText) },
                        leadingIcon = { Icon(painterResource(LucideR.drawable.lucide_ic_vector_square), contentDescription = null, tint = hc.primaryText, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            onToggleExportMenu(false)
                            onQuickExportSvg()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Backup .pvect Archive", color = hc.primaryText) },
                        leadingIcon = { Icon(painterResource(LucideR.drawable.lucide_ic_save), contentDescription = null, tint = hc.primaryText, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            onToggleExportMenu(false)
                            onQuickBackupPvect()
                        }
                    )
                }
            }

            // Workspace Menu circle button
            Box {
                IconButton(
                    onClick = { onToggleWorkspaceMenu(true) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .testTag("editor_menu_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (hasActiveOverlay) hc.primaryAccent.copy(alpha = 0.16f) else hc.cardSurface)
                    ) {
                        Icon(
                            painter = painterResource(LucideR.drawable.lucide_ic_ellipsis_vertical),
                            contentDescription = "Workspace Menu",
                            tint = if (hasActiveOverlay) hc.primaryAccent else hc.primaryText,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // Compact HyperOS 4 Control Center Workspace Popover
                val menuBorder = if (hc.isDark) Color(0xFF3A3A3D) else Color(0xFFDADEE6)
                val tileBg = if (hc.isDark) Color(0xFF28282B) else Color(0xFFF1F3F6)
                DropdownMenu(
                    expanded = workspaceMenuOpen,
                    onDismissRequest = { onToggleWorkspaceMenu(false) },
                    containerColor = hc.cardSurface,
                    border = BorderStroke(1.dp, menuBorder),
                    tonalElevation = 0.dp,
                    shadowElevation = 10.dp,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .width(284.dp)
                        .heightIn(max = 620.dp)
                        .testTag("editor_workspace_menu")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Compact Header with Zoom badge
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = projectName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = hc.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${artboardWidth.toInt()} × ${artboardHeight.toInt()} px",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = hc.secondaryText
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = hc.primaryAccent.copy(alpha = if (hc.isDark) 0.22f else 0.12f),
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp
                            ) {
                                Text(
                                    text = "${(zoom * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    color = hc.primaryAccent,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // 3-Column Quick Actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            WorkspaceQuickTile(
                                label = "Search",
                                iconRes = LucideR.drawable.lucide_ic_search,
                                tint = hc.primaryAccent,
                                bgColor = tileBg,
                                onClick = {
                                    onToggleWorkspaceMenu(false)
                                    onOpenCommandPalette()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("menu_command_palette")
                            )
                            WorkspaceQuickTile(
                                label = "History",
                                iconRes = LucideR.drawable.lucide_ic_history,
                                tint = hc.primaryText,
                                bgColor = tileBg,
                                onClick = {
                                    onToggleWorkspaceMenu(false)
                                    onOpenHistory()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("menu_history_timeline")
                            )
                            WorkspaceQuickTile(
                                label = "Pages ${activeArtboardIndex + 1}/$artboardCount",
                                iconRes = LucideR.drawable.lucide_ic_gallery_horizontal,
                                tint = if (showArtboardStrip) hc.primaryAccent else hc.primaryText,
                                bgColor = if (showArtboardStrip) hc.primaryAccent.copy(alpha = if (hc.isDark) 0.24f else 0.14f) else tileBg,
                                onClick = {
                                    onToggleWorkspaceMenu(false)
                                    onToggleArtboards()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("menu_artboards_toggle")
                            )
                        }

                        // Single-Row Zoom Control Strip
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = tileBg,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(
                                    onClick = {
                                        onToggleWorkspaceMenu(false)
                                        onFitArtboard()
                                    },
                                    modifier = Modifier.heightIn(min = 42.dp)
                                ) {
                                    Icon(
                                        painterResource(LucideR.drawable.lucide_ic_maximize_2),
                                        contentDescription = "Fit Artboard",
                                        tint = hc.primaryText,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Fit", fontSize = 12.sp, color = hc.primaryText, fontWeight = FontWeight.Medium)
                                }
                                IconButton(
                                    onClick = { onSetZoom(zoom - zoomStep) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        painterResource(LucideR.drawable.lucide_ic_minus),
                                        contentDescription = "Zoom Out",
                                        tint = hc.primaryText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                TextButton(
                                    onClick = { onSetZoom(1f) },
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Text(
                                        text = "100%",
                                        fontSize = 12.sp,
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        color = hc.primaryText
                                    )
                                }
                                IconButton(
                                    onClick = { onSetZoom(zoom + zoomStep) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        painterResource(LucideR.drawable.lucide_ic_plus),
                                        contentDescription = "Zoom In",
                                        tint = hc.primaryText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        // Canvas Overlays 2x3 Control Center Toggle Grid
                        Text(
                            text = "VIEW & GUIDES",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp
                            ),
                            color = hc.secondaryText,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                WorkspaceToggleTile(
                                    label = "Rulers",
                                    iconRes = LucideR.drawable.lucide_ic_ruler,
                                    active = showRulers,
                                    onClick = {
                                        onToggleWorkspaceMenu(false)
                                        onToggleRulers()
                                    },
                                    modifier = Modifier.weight(1f).testTag("view_toggle_rulers")
                                )
                                WorkspaceToggleTile(
                                    label = "Grid",
                                    iconRes = LucideR.drawable.lucide_ic_grid_3x3,
                                    active = gridEnabled,
                                    onClick = {
                                        onToggleWorkspaceMenu(false)
                                        onToggleGrid()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                WorkspaceToggleTile(
                                    label = "Snap",
                                    iconRes = LucideR.drawable.lucide_ic_magnet,
                                    active = snapEnabled,
                                    onClick = {
                                        onToggleWorkspaceMenu(false)
                                        onToggleSnap()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                WorkspaceToggleTile(
                                    label = "Guides",
                                    iconRes = LucideR.drawable.lucide_ic_scan_line,
                                    active = smartGuidesEnabled,
                                    onClick = {
                                        onToggleWorkspaceMenu(false)
                                        onToggleSmartGuides()
                                    },
                                    modifier = Modifier.weight(1f).testTag("smart_guides_toggle")
                                )
                                WorkspaceToggleTile(
                                    label = "Outline",
                                    iconRes = LucideR.drawable.lucide_ic_square_dashed,
                                    active = wireframeMode,
                                    onClick = {
                                        onToggleWorkspaceMenu(false)
                                        onToggleWireframe()
                                    },
                                    modifier = Modifier.weight(1f).testTag("view_toggle_wireframe")
                                )
                                WorkspaceToggleTile(
                                    label = "Split",
                                    iconRes = LucideR.drawable.lucide_ic_columns_2,
                                    active = beforeAfterSplitEnabled,
                                    onClick = {
                                        onToggleWorkspaceMenu(false)
                                        onToggleBeforeAfter()
                                    },
                                    modifier = Modifier.weight(1f).testTag("view_toggle_before_after")
                                )
                            }
                        }

                        // Perspective Grid Cycle Pill Row
                        Surface(
                            onClick = {
                                onToggleWorkspaceMenu(false)
                                onCyclePerspectiveGrid()
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = tileBg,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .testTag("view_cycle_perspective_grid")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painterResource(LucideR.drawable.lucide_ic_grid_2x2),
                                    contentDescription = null,
                                    tint = hc.primaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Perspective Grid",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = hc.primaryText,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (perspectiveGridMode != PerspectiveGridMode.NONE) {
                                        hc.primaryAccent.copy(alpha = if (hc.isDark) 0.24f else 0.14f)
                                    } else {
                                        hc.cardSurface
                                    },
                                    tonalElevation = 0.dp,
                                    shadowElevation = 0.dp
                                ) {
                                    Text(
                                        text = perspectiveGridMode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (perspectiveGridMode != PerspectiveGridMode.NONE) hc.primaryAccent else hc.secondaryText,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        // Compact Guide Actions Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                onClick = {
                                    onToggleWorkspaceMenu(false)
                                    onAddCenterHGuide()
                                },
                                shape = CircleShape,
                                color = tileBg,
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Icon(painterResource(LucideR.drawable.lucide_ic_separator_horizontal), null, tint = hc.primaryText, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("+ H-Guide", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = hc.primaryText, maxLines = 1)
                                }
                            }
                            Surface(
                                onClick = {
                                    onToggleWorkspaceMenu(false)
                                    onAddCenterVGuide()
                                },
                                shape = CircleShape,
                                color = tileBg,
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Icon(painterResource(LucideR.drawable.lucide_ic_separator_vertical), null, tint = hc.primaryText, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("+ V-Guide", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = hc.primaryText, maxLines = 1)
                                }
                            }
                            if (hasGuides) {
                                Surface(
                                    onClick = {
                                        onToggleWorkspaceMenu(false)
                                        onClearGuides()
                                    },
                                    shape = CircleShape,
                                    color = cs.error.copy(alpha = 0.14f),
                                    tonalElevation = 0.dp,
                                    shadowElevation = 0.dp,
                                    modifier = Modifier.heightIn(min = 38.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 10.dp)
                                    ) {
                                        Icon(painterResource(LucideR.drawable.lucide_ic_trash_2), "Clear Guides", tint = cs.error, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = hc.divider, modifier = Modifier.padding(horizontal = 4.dp))

                        // Footer Row: Shortcuts (wide) + Settings
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isWideLayout) {
                                Surface(
                                    onClick = {
                                        onToggleWorkspaceMenu(false)
                                        onOpenShortcuts()
                                    },
                                    shape = CircleShape,
                                    color = tileBg,
                                    tonalElevation = 0.dp,
                                    shadowElevation = 0.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp)
                                    ) {
                                        Icon(painterResource(LucideR.drawable.lucide_ic_keyboard), null, tint = hc.primaryText, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Shortcuts", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = hc.primaryText)
                                    }
                                }
                            }
                            Surface(
                                onClick = {
                                    onToggleWorkspaceMenu(false)
                                    onOpenSettings()
                                },
                                shape = CircleShape,
                                color = hc.primaryAccent.copy(alpha = if (hc.isDark) 0.22f else 0.12f),
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .testTag("editor_settings_button")
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                ) {
                                    Icon(painterResource(LucideR.drawable.lucide_ic_settings), null, tint = hc.primaryAccent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Settings", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = hc.primaryAccent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceQuickTile(
    label: String,
    @DrawableRes iconRes: Int,
    tint: Color,
    bgColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                fontWeight = FontWeight.Medium,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WorkspaceToggleTile(
    label: String,
    @DrawableRes iconRes: Int,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hc = LocalHyperColors.current
    val bg = when {
        active -> hc.primaryAccent
        hc.isDark -> Color(0xFF28282B)
        else -> Color(0xFFF1F3F6)
    }
    val fg = if (active) Color.White else hc.primaryText
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.heightIn(min = 54.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 100% HyperOS 4 floating stadium/pill bottom navigation bar:
 * Create | Edit | Photo | More (Layers now sits prominently on the Editor Header).
 */
@Composable
fun UnifiedBottomNavBar(
    activeSheet: EditorSheetSlot,
    selectedCount: Int,
    hasActiveLayerContext: Boolean,
    isPhotoLayerSelected: Boolean,
    onSelectTab: (EditorBottomTab) -> Unit,
    onBarHeightPxChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val hc = LocalHyperColors.current
    val openTab = activeSheet.owningTab()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size ->
                if (size.height > 0) onBarHeightPxChanged(size.height)
            }
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("editor_bottom_nav_bar"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = hc.cardSurface,
            border = BorderStroke(1.dp, if (hc.isDark) Color(0xFF3A3A3D) else Color(0xFFDADEE6)),
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                EditorBottomTab.bottomBarTabs.forEach { tab ->
                    val isSelected = openTab == tab
                    val showDot = when (tab) {
                        EditorBottomTab.EDIT -> hasActiveLayerContext && !isSelected
                        EditorBottomTab.PHOTO -> isPhotoLayerSelected && !isSelected
                        else -> false
                    }

                    UnifiedBottomTabItem(
                        tab = tab,
                        selected = isSelected,
                        showAccentDot = showDot,
                        badgeCount = 0,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun UnifiedBottomTabItem(
    tab: EditorBottomTab,
    selected: Boolean,
    showAccentDot: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hc = LocalHyperColors.current
    val pillColor by animateColorAsState(
        targetValue = if (selected) hc.primaryAccent.copy(alpha = if (hc.isDark) 0.24f else 0.14f) else Color.Transparent,
        animationSpec = HyperMotion.colorSpec,
        label = "tab_pill_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) hc.primaryAccent else hc.secondaryText,
        animationSpec = HyperMotion.colorSpec,
        label = "tab_content_color"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(CircleShape)
            .background(pillColor)
            .semantics {
                this.selected = selected
                this.role = Role.Tab
            }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag(tab.testTag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            BadgedBox(
                badge = {
                    when {
                        badgeCount > 0 -> Badge(
                            containerColor = hc.primaryAccent,
                            contentColor = Color.White
                        ) {
                            Text(text = "$badgeCount", fontSize = 9.sp)
                        }
                        showAccentDot -> Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(hc.primaryAccent)
                        )
                    }
                }
            ) {
                Icon(
                    painter = painterResource(tab.lucideIconRes),
                    contentDescription = tab.label,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = tab.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 10.5.sp
                ),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
    }
}

/**
 * Slim floating HyperOS 4 commit bar replacing the pill bar during active precision canvas focus modes.
 */
@Composable
fun CanvasFocusCommitBar(
    title: String,
    subtitle: String? = null,
    onReset: (() -> Unit)? = null,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hc = LocalHyperColors.current
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = hc.cardSurface,
        border = BorderStroke(0.5.dp, hc.divider),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .navigationBarsPadding()
            .testTag("canvas_focus_commit_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = hc.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = hc.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (onReset != null) {
                TextButton(
                    onClick = onReset,
                    shape = CircleShape,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("focus_bar_reset")
                ) {
                    Text("Reset", color = hc.secondaryText, fontWeight = FontWeight.SemiBold)
                }
            }
            Surface(
                onClick = onDone,
                shape = CircleShape,
                color = hc.primaryAccent,
                contentColor = Color.White,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("focus_bar_done")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 20.dp)
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Floating HyperOS 4 snackbar positioned above the bottom pill bar when tapping a dimmed tool.
 */
@Composable
fun CompatibilityHintSnackbar(
    hint: CompatibilityHintEvent?,
    onQuickAction: (CompatibilityQuickAction, String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = hint != null,
        enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
        modifier = modifier
    ) {
        hint?.let { activeHint ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.inverseSurface,
                contentColor = cs.inverseOnSurface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("compatibility_hint_snackbar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(LucideR.drawable.lucide_ic_info),
                        contentDescription = null,
                        tint = cs.inversePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = activeHint.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.inverseOnSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activeHint.quickAction != null) {
                        TextButton(
                            onClick = { onQuickAction(activeHint.quickAction, activeHint.targetLayerId) },
                            shape = CircleShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("compatibility_hint_action")
                        ) {
                            Text(
                                text = activeHint.quickAction.label,
                                color = cs.inversePrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("compatibility_hint_dismiss")
                    ) {
                        Icon(
                            painter = painterResource(LucideR.drawable.lucide_ic_x),
                            contentDescription = "Dismiss hint",
                            tint = cs.inverseOnSurface.copy(alpha = 0.78f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
