package com.example.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DesignLayer
import com.example.data.model.SavedCustomLook
import com.example.ui.theme.MonoFontFamily

/**
 * 100% Offline Custom Looks Manager & ISO/IEC 18004 QR Look Sharing Dialog.
 * Uses [OfflineQrGenerator.encodeToMatrix] directly—no cloud, no API key, no internet required.
 */
@Composable
fun SnapseedCustomLookDialog(
    activeLayer: DesignLayer?,
    savedLooks: List<SavedCustomLook>,
    onSaveLook: (String) -> Unit,
    onApplyLook: (SavedCustomLook) -> Unit,
    onDeleteLook: (String) -> Unit,
    onImportPayload: (String) -> Boolean,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var lookName by remember { mutableStateOf("") }
    var importCode by remember { mutableStateOf("") }
    var selectedForQr by remember(savedLooks, activeLayer) {
        mutableStateOf(
            savedLooks.firstOrNull() ?: activeLayer?.let { SavedCustomLook.fromLayer("preview", "Current Look", it) }
        )
    }

    val qrPayload = remember(selectedForQr) {
        selectedForQr?.encodeToQrPayload() ?: ""
    }
    val qrMatrix = remember(qrPayload) {
        if (qrPayload.isNotBlank()) OfflineQrGenerator.encodeToMatrix(qrPayload) else null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainer,
            tonalElevation = 0.dp,
            border = BorderStroke(0.5.dp, cs.outlineVariant),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .testTag("snapseed_custom_look_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = cs.primary)
                        Column {
                            Text("Custom Looks & QR", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("100% offline • Share via scannable QR code", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("custom_look_close_btn")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                HorizontalDivider(color = cs.outlineVariant)

                // Save current layer adjustments as a reusable Look
                if (activeLayer != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = lookName,
                            onValueChange = { lookName = it.take(24) },
                            label = { Text("Look Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("custom_look_name_input")
                        )
                        Button(
                            onClick = {
                                val title = lookName.trim().ifBlank { "My Look ${savedLooks.size + 1}" }
                                onSaveLook(title)
                                selectedForQr = SavedCustomLook.fromLayer("new-${System.currentTimeMillis()}", title, activeLayer)
                                lookName = ""
                            },
                            modifier = Modifier.heightIn(min = 52.dp).testTag("custom_look_save_btn")
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save")
                        }
                    }
                }

                // Saved Looks strip
                if (savedLooks.isNotEmpty()) {
                    Text("SAVED LOOKS (${savedLooks.size})", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = cs.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        savedLooks.forEach { look ->
                            Surface(
                                onClick = {
                                    selectedForQr = look
                                    onApplyLook(look)
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selectedForQr?.id == look.id) cs.primaryContainer else cs.surfaceContainerHigh,
                                border = BorderStroke(1.dp, if (selectedForQr?.id == look.id) cs.primary else cs.outlineVariant),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 12.dp, end = 2.dp)
                                ) {
                                    Text(look.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    IconButton(
                                        onClick = { onDeleteLook(look.id) },
                                        modifier = Modifier.testTag("custom_look_delete_${look.id}")
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete look", tint = cs.error, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // Offline Scannable QR Preview Card
                if (qrMatrix != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(vertical = 4.dp)
                            .testTag("custom_look_qr_card")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Canvas(modifier = Modifier.size(176.dp)) {
                                val quiet = 2
                                val total = qrMatrix.size + quiet * 2
                                val cell = size.width / total
                                for (y in 0 until qrMatrix.size) {
                                    for (x in 0 until qrMatrix.size) {
                                        if (qrMatrix.modules[y][x]) {
                                            drawRect(
                                                color = Color(0xFF111318),
                                                topLeft = Offset((x + quiet) * cell, (y + quiet) * cell),
                                                size = Size(cell + 0.5f, cell + 0.5f)
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = selectedForQr?.name ?: "Look QR",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF111318)
                            )
                            Text(
                                text = "${qrPayload.toByteArray(Charsets.UTF_8).size} bytes • ISO/IEC 18004 Level M",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = Color(0xFF474E5A)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cb.setPrimaryClip(ClipData.newPlainText("PixelVect Look", qrPayload))
                                Toast.makeText(context, "Copied offline look code", Toast.LENGTH_SHORT).show()
                            },
                            shape = CircleShape,
                            border = BorderStroke(0.5.dp, cs.outlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = cs.surfaceVariant,
                                contentColor = cs.onSurface
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("custom_look_copy_btn")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Code")
                        }
                    }
                }

                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))

                // Paste/Import Look Code
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = importCode,
                        onValueChange = { importCode = it },
                        label = { Text("Paste PVL1|... Look Code") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("custom_look_import_input")
                    )
                    Button(
                        onClick = {
                            if (onImportPayload(importCode)) {
                                Toast.makeText(context, "Look imported & saved offline", Toast.LENGTH_SHORT).show()
                                importCode = ""
                            } else {
                                Toast.makeText(context, "Invalid PVL1 look code", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.heightIn(min = 52.dp).testTag("custom_look_import_btn")
                    ) {
                        Text("Import")
                    }
                }
            }
        }
    }
}
