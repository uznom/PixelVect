package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.ui.hyperos.HyperCardGroup
import com.example.ui.hyperos.HyperDivider
import com.example.ui.hyperos.HyperPillButton
import com.example.ui.hyperos.HyperRow
import com.example.ui.hyperos.HyperSecondaryPillButton
import com.example.ui.hyperos.HyperSwitch
import com.example.ui.theme.LocalHyperColors
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun UpdateAvailableDialog(
    info: AppUpdateInfo,
    onDismiss: () -> Unit,
    onSkipVersion: () -> Unit
) {
    val context = LocalContext.current
    val hc = LocalHyperColors.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 480.dp)
                .testTag("update_available_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = hc.cardSurface,
            contentColor = hc.primaryText,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(hc.primaryAccent.copy(alpha = if (hc.isDark) 0.22f else 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = hc.primaryAccent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (info.isPreRelease) "Pre-Release Available" else "Update Available",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.3).sp
                            ),
                            color = hc.primaryText
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} → v${info.versionName}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = hc.primaryAccent
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("update_dialog_close_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(hc.secondaryPillFill)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close update dialog",
                                tint = hc.secondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Surface(
                    color = hc.background,
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = info.releaseName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = hc.primaryText
                            )
                            val dateStr = AppUpdater.formatPublishedDate(info.publishedAt)
                            if (dateStr.isNotBlank()) {
                                Text(
                                    text = dateStr,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = hc.secondaryText
                                )
                            }
                        }
                        if (info.apkSizeBytes > 0L) {
                            Text(
                                text = "${info.apkName ?: "APK"} · ${AppUpdater.formatBytes(info.apkSizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = hc.primaryAccent
                            )
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = hc.divider)
                        Text(
                            text = info.bodyNotes.ifBlank { "Bug fixes, performance optimizations, and studio refinements." },
                            style = MaterialTheme.typography.bodySmall,
                            color = hc.secondaryText
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onSkipVersion,
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("update_dialog_skip_button")
                    ) {
                        Text("Skip", color = hc.secondaryText)
                    }
                    HyperSecondaryPillButton(
                        text = "Notes",
                        onClick = { AppUpdater.openUpdateUrl(context, info.releasePageUrl) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("update_dialog_release_page_button")
                    )
                    HyperPillButton(
                        text = "Download",
                        icon = Icons.Rounded.Download,
                        onClick = {
                            AppUpdater.openUpdateUrl(context, info.apkDownloadUrl ?: info.releasePageUrl)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("update_dialog_download_button")
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsUpdatesSectionCard(horizontalMargin: Boolean = true) {
    val context = LocalContext.current
    val hc = LocalHyperColors.current
    val scope = rememberCoroutineScope()

    var channel by remember { mutableStateOf(AppUpdater.getChannel(context)) }
    var autoCheck by remember { mutableStateOf(AppUpdater.isAutoCheckEnabled(context)) }
    var lastCheckedMs by remember { mutableLongStateOf(AppUpdater.getLastCheckedMillis(context)) }
    var updateState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }

    HyperCardGroup(
        horizontalMargin = horizontalMargin,
        modifier = Modifier.testTag("settings_updates_section")
    ) {
        HyperRow(
            title = "Installed Version",
            subtitle = "Checks GitHub Releases over HTTPS",
            valueText = "v${BuildConfig.VERSION_NAME}",
            icon = Icons.Rounded.SystemUpdate,
            iconTint = hc.primaryAccent
        )

        HyperDivider()

        // Status & Channel selector
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Release Channel",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = hc.primaryText
                )
                Surface(
                    color = when (updateState) {
                        is UpdateCheckState.UpdateAvailable -> hc.primaryAccent.copy(alpha = 0.16f)
                        is UpdateCheckState.UpToDate -> Color(0xFF34C759).copy(alpha = 0.16f)
                        is UpdateCheckState.Error -> Color(0xFFFF3B30).copy(alpha = 0.16f)
                        else -> hc.secondaryPillFill
                    },
                    shape = CircleShape,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp
                ) {
                    Text(
                        text = when (updateState) {
                            UpdateCheckState.Checking -> "Checking..."
                            is UpdateCheckState.UpdateAvailable -> "New Update"
                            is UpdateCheckState.UpToDate -> "Up to Date"
                            is UpdateCheckState.Error -> "Offline"
                            UpdateCheckState.Idle -> AppUpdater.formatTimestamp(lastCheckedMs)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = when (updateState) {
                            is UpdateCheckState.UpdateAvailable -> hc.primaryAccent
                            is UpdateCheckState.UpToDate -> Color(0xFF34C759)
                            is UpdateCheckState.Error -> Color(0xFFFF3B30)
                            else -> hc.secondaryText
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // HyperOS segmented pill channel toggle
            Surface(
                shape = CircleShape,
                color = hc.secondaryPillFill,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    UpdateChannel.entries.forEach { option ->
                        val selected = channel == option
                        Surface(
                            onClick = {
                                channel = option
                                AppUpdater.setChannel(context, option)
                                updateState = UpdateCheckState.Idle
                            },
                            shape = CircleShape,
                            color = if (selected) hc.cardSurface else Color.Transparent,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .testTag("update_channel_${option.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) hc.primaryText else hc.secondaryText,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        HyperDivider()

        HyperRow(
            title = "Auto-Check on Launch",
            subtitle = "Quietly check every 24h when online (off by default)",
            icon = Icons.Rounded.Sync,
            iconTint = Color(0xFF34C759),
            iconContainerColor = Color(0xFF34C759).copy(alpha = 0.14f),
            trailing = {
                HyperSwitch(
                    checked = autoCheck,
                    onCheckedChange = { enabled ->
                        autoCheck = enabled
                        AppUpdater.setAutoCheckEnabled(context, enabled)
                    },
                    modifier = Modifier.testTag("auto_check_updates_switch")
                )
            }
        )

        HyperDivider()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HyperPillButton(
                    text = if (updateState is UpdateCheckState.Checking) "Checking..." else "Check Now",
                    icon = Icons.Rounded.Refresh,
                    enabled = updateState !is UpdateCheckState.Checking,
                    onClick = {
                        updateState = UpdateCheckState.Checking
                        scope.launch {
                            val result = AppUpdater.checkForUpdates(context, channel = channel)
                            updateState = result
                            lastCheckedMs = AppUpdater.getLastCheckedMillis(context)
                        }
                    },
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("check_for_updates_button")
                )

                HyperSecondaryPillButton(
                    text = "Releases",
                    icon = Icons.Rounded.OpenInNew,
                    onClick = { AppUpdater.openUpdateUrl(context, AppUpdater.RELEASES_PAGE_URL) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_releases_page_button")
                )
            }

            when (val st = updateState) {
                is UpdateCheckState.UpdateAvailable -> {
                    Surface(
                        color = hc.primaryAccent.copy(alpha = if (hc.isDark) 0.16f else 0.10f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(0.5.dp, hc.primaryAccent.copy(alpha = 0.35f)),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_available_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "v${st.info.versionName} Available",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = hc.primaryText
                                )
                                val sizeLabel = AppUpdater.formatBytes(st.info.apkSizeBytes)
                                if (sizeLabel.isNotEmpty()) {
                                    Text(
                                        text = sizeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFontFamily,
                                        color = hc.primaryAccent
                                    )
                                }
                            }
                            if (st.info.bodyNotes.isNotBlank()) {
                                Text(
                                    text = st.info.bodyNotes.take(260),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = hc.secondaryText,
                                    maxLines = 5
                                )
                            }
                            HyperPillButton(
                                text = if (st.info.apkDownloadUrl != null) "Download APK" else "Open Release",
                                icon = Icons.Rounded.Download,
                                onClick = {
                                    AppUpdater.openUpdateUrl(
                                        context,
                                        st.info.apkDownloadUrl ?: st.info.releasePageUrl
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_download_update_button")
                            )
                        }
                    }
                }
                is UpdateCheckState.UpToDate -> {
                    Text(
                        text = "You're running the latest ${channel.label.lowercase()} release (v${st.currentVersion}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = hc.primaryAccent,
                        modifier = Modifier.testTag("update_status_uptodate")
                    )
                }
                is UpdateCheckState.Error -> {
                    Text(
                        text = st.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF3B30),
                        modifier = Modifier.testTag("update_status_error")
                    )
                }
                else -> Unit
            }
        }
    }
}
