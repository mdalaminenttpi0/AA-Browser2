package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.local.ShortcutEntity
import com.example.data.prefs.BrowserIconEffect
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDSphere
import kotlin.math.absoluteValue

val SPEED_DIAL_SWATCHES: List<Long> = listOf(
    0xFF4285F4,
    0xFFFF0000,
    0xFF25D366,
    0xFFFF6600,
    0xFF7C3AED,
    0xFF0F9D58,
    0xFFEA4335,
    0xFF24292E
)

fun resolveDialColor(item: ShortcutEntity): Color {
    if (item.colorArgb != 0L) return Color(item.colorArgb)
    val palette = SPEED_DIAL_SWATCHES
    val hash = (item.url.ifBlank { item.title }).hashCode().absoluteValue
    return Color(palette[hash % palette.size])
}

fun resolveDialGlyph(url: String): ImageVector? {
    val lower = url.lowercase()
    return when {
        "youtube.com" in lower || "youtu.be" in lower -> Icons.Rounded.PlayArrow
        "github.com" in lower || "codepen.io" in lower -> Icons.Rounded.Code
        "translate.google" in lower -> Icons.Rounded.Translate
        "whatsapp.com" in lower -> Icons.AutoMirrored.Rounded.Chat
        "openstreetmap.org" in lower || "maps.google" in lower -> Icons.Rounded.Map
        "mail.google" in lower || "proton.me" in lower -> Icons.Rounded.Mail
        "chromewebstore" in lower -> Icons.Rounded.Extension
        "bbc.com" in lower || "news." in lower -> Icons.AutoMirrored.Rounded.Article
        else -> null
    }
}

fun resolveDialMonogram(title: String, url: String): String {
    val cleanTitle = title.trim()
    if (cleanTitle.isNotEmpty()) {
        return cleanTitle.take(1).uppercase()
    }
    val host = url.removePrefix("https://").removePrefix("http://").removePrefix("www.")
    return host.take(1).uppercase().ifBlank { "?" }
}

@Composable
fun SpeedDialCircleAvatar(
    item: ShortcutEntity,
    folderChildren: List<ShortcutEntity>,
    size: Dp = 50.dp,
    iconEffect: BrowserIconEffect = BrowserIconEffect.NORMAL,
    effectSeed: Int = item.id.toInt()
) {
    BrowserIconEffectWrapper(
        effect = iconEffect,
        seed = effectSeed,
        modifier = Modifier.size(size)
    ) {
        if (item.isFolder) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .threeDSphere(baseColor = Color(0xBB1E293B), isDark = true, shadowOffsetFactor = 0.14f)
                    .clip(CircleShape)
                    .padding(7.dp),
                contentAlignment = Alignment.Center
            ) {
                val preview = folderChildren.take(4)
                if (preview.isEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.size(size * 0.44f)
                    )
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            MiniSiteDot(preview.getOrNull(0), size * 0.30f)
                            MiniSiteDot(preview.getOrNull(1), size * 0.30f)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            MiniSiteDot(preview.getOrNull(2), size * 0.30f)
                            MiniSiteDot(preview.getOrNull(3), size * 0.30f)
                        }
                    }
                }
            }
        } else {
            val bg = resolveDialColor(item)
            val glyph = resolveDialGlyph(item.url)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .threeDSphere(
                        baseColor = bg,
                        isDark = LocalBrowserColors.current.isDark,
                        shadowOffsetFactor = 0.15f
                    )
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (glyph != null) {
                    Icon(
                        imageVector = glyph,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.48f)
                    )
                } else {
                    Text(
                        text = resolveDialMonogram(item.title, item.url),
                        color = Color.White,
                        fontSize = (size.value * 0.40f).sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniSiteDot(item: ShortcutEntity?, dotSize: Dp) {
    if (item == null) {
        Spacer(modifier = Modifier.size(dotSize))
        return
    }
    val bg = resolveDialColor(item)
    val glyph = resolveDialGlyph(item.url)
    Box(
        modifier = Modifier
            .size(dotSize)
            .threeDSphere(baseColor = bg, isDark = true, shadowOffsetFactor = 0.08f)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (glyph != null) {
            Icon(
                imageVector = glyph,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(dotSize * 0.62f)
            )
        } else {
            Text(
                text = resolveDialMonogram(item.title, item.url),
                color = Color.White,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderContentsDialog(
    folder: ShortcutEntity,
    children: List<ShortcutEntity>,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onAddSiteToFolder: (Long) -> Unit,
    onEditShortcut: (ShortcutEntity) -> Unit,
    onEditFolder: (ShortcutEntity) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("speed_dial_folder_dialog")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = folder.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onEditFolder(folder) }) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit folder"
                        )
                    }
                }

                val rows = (children + listOf<ShortcutEntity?>(null)).chunked(4)
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { child ->
                                if (child == null) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onAddSiteToFolder(folder.id) }
                                            .padding(vertical = 4.dp)
                                            .testTag("folder_add_site_button")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(50.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "Add site to folder"
                                            )
                                        }
                                        Text(
                                            text = "Add",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    }
                                } else {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .combinedClickable(
                                                onClick = {
                                                    onDismiss()
                                                    onOpenUrl(child.url)
                                                },
                                                onLongClick = { onEditShortcut(child) }
                                            )
                                            .padding(vertical = 4.dp)
                                    ) {
                                        SpeedDialCircleAvatar(
                                            item = child,
                                            folderChildren = emptyList(),
                                            size = 50.dp
                                        )
                                        Text(
                                            text = child.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                            repeat(4 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                Text(
                    text = "Long-press any icon inside to edit, move, or remove it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun AddOrEditSpeedDialDialog(
    editingItem: ShortcutEntity?,
    initialParentFolderId: Long?,
    initialCreateFolder: Boolean,
    folders: List<ShortcutEntity>,
    onDismiss: () -> Unit,
    onCreateSite: (title: String, url: String, parentFolderId: Long?, colorArgb: Long) -> Unit,
    onCreateFolder: (title: String, colorArgb: Long) -> Unit,
    onUpdateItem: (item: ShortcutEntity, title: String, url: String, parentFolderId: Long?, colorArgb: Long) -> Unit,
    onMoveOrder: (itemId: Long, delta: Int) -> Unit,
    onDeleteItem: (Long) -> Unit
) {
    val isEditing = editingItem != null
    var createAsFolder by remember(editingItem, initialCreateFolder) {
        mutableStateOf(editingItem?.isFolder ?: initialCreateFolder)
    }
    var titleInput by remember(editingItem) { mutableStateOf(editingItem?.title ?: "") }
    var urlInput by remember(editingItem) { mutableStateOf(editingItem?.url ?: "") }
    var selectedFolderId by remember(editingItem, initialParentFolderId) {
        mutableStateOf(editingItem?.parentFolderId ?: initialParentFolderId)
    }
    var selectedColorArgb by remember(editingItem) {
        mutableLongStateOf(editingItem?.colorArgb ?: SPEED_DIAL_SWATCHES.first())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    editingItem != null && editingItem.isFolder -> "Edit Speed Dial Folder"
                    isEditing -> "Edit Quick Access"
                    createAsFolder -> "New Speed Dial Folder"
                    else -> "Add to Speed Dial"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!isEditing) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !createAsFolder,
                            onClick = { createAsFolder = false },
                            label = { Text("Website") },
                            leadingIcon = { Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = createAsFolder,
                            onClick = { createAsFolder = true },
                            label = { Text("Folder") },
                            leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }

                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    singleLine = true,
                    label = { Text(if (createAsFolder) "Folder name" else "Title (e.g. YouTube)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speed_dial_title_input")
                )

                if (!createAsFolder) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        label = { Text("Website URL") },
                        placeholder = { Text("https://example.com") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("speed_dial_url_input")
                    )

                    Text(
                        text = "Badge Color",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SPEED_DIAL_SWATCHES.forEach { argb ->
                            val selected = selectedColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .threeDSphere(baseColor = Color(argb), isDark = LocalBrowserColors.current.isDark)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (selected) 2.5.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColorArgb = argb },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (folders.isNotEmpty()) {
                        Text(
                            text = "Location",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedFolderId == null,
                                onClick = { selectedFolderId = null },
                                label = { Text("Home Grid") }
                            )
                            folders.forEach { folder ->
                                FilterChip(
                                    selected = selectedFolderId == folder.id,
                                    onClick = { selectedFolderId = folder.id },
                                    label = { Text(folder.title) }
                                )
                            }
                        }
                    }
                }

                if (editingItem != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(onClick = { onMoveOrder(editingItem.id, -1) }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Move earlier")
                            }
                            IconButton(onClick = { onMoveOrder(editingItem.id, 1) }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Move later")
                            }
                        }
                        TextButton(
                            onClick = {
                                onDeleteItem(editingItem.id)
                                onDismiss()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(" Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (editingItem != null) {
                        onUpdateItem(
                            editingItem,
                            titleInput,
                            urlInput,
                            selectedFolderId,
                            selectedColorArgb
                        )
                        onDismiss()
                    } else if (createAsFolder) {
                        if (titleInput.isNotBlank()) {
                            onCreateFolder(titleInput, selectedColorArgb)
                            onDismiss()
                        }
                    } else if (urlInput.isNotBlank()) {
                        onCreateSite(titleInput, urlInput, selectedFolderId, selectedColorArgb)
                        onDismiss()
                    }
                },
                enabled = if (createAsFolder) titleInput.isNotBlank() else urlInput.isNotBlank(),
                modifier = Modifier.testTag("speed_dial_save_button")
            ) {
                Text(if (isEditing) "Save" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

val SpeedDialLabelShadow = Shadow(
    color = Color(0xCC000000),
    offset = Offset(0f, 1.5f),
    blurRadius = 6f
)
