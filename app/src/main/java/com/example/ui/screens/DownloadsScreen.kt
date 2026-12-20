package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadStatus
import com.example.ui.theme.LocalBrowserColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DownloadFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Completed")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    downloads: List<DownloadEntity>,
    onOpenDownload: (DownloadEntity) -> Unit,
    onShareDownload: (DownloadEntity) -> Unit,
    onPauseDownload: (DownloadEntity) -> Unit,
    onResumeDownload: (DownloadEntity) -> Unit,
    onRenameDownload: (DownloadEntity, String) -> Unit,
    onCopyDownloadLink: (DownloadEntity) -> Unit,
    onDeleteDownload: (DownloadEntity) -> Unit,
    onClearCompleted: () -> Unit,
    onAddUrlDownload: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var filter by remember { mutableStateOf(DownloadFilter.ALL) }
    var showNewDownloadDialog by remember { mutableStateOf(false) }
    var customUrl by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<DownloadEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<DownloadEntity?>(null) }

    val filtered = remember(downloads, filter) {
        when (filter) {
            DownloadFilter.ALL -> downloads
            DownloadFilter.ACTIVE -> downloads.filter {
                it.status == DownloadStatus.PENDING.name ||
                    it.status == DownloadStatus.RUNNING.name ||
                    it.status == DownloadStatus.PAUSED.name ||
                    it.status == DownloadStatus.FAILED.name
            }
            DownloadFilter.COMPLETED -> downloads.filter {
                it.status == DownloadStatus.SUCCESSFUL.name
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("downloads_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.downloads_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    if (downloads.any {
                            it.status == DownloadStatus.SUCCESSFUL.name ||
                                it.status == DownloadStatus.FAILED.name
                        }
                    ) {
                        IconButton(
                            onClick = onClearCompleted,
                            modifier = Modifier.testTag("clear_completed_downloads_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear completed downloads"
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showNewDownloadDialog = true },
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_download_fab")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Download from URL"
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DownloadFilter.entries.forEach { item ->
                        FilterChip(
                            selected = filter == item,
                            onClick = { filter = item },
                            label = { Text(item.label) },
                            modifier = Modifier.testTag("downloads_filter_${item.name.lowercase()}")
                        )
                    }
                }

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DownloadDone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = stringResource(R.string.no_downloads_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = stringResource(R.string.no_downloads_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 88.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            DownloadRowCard(
                                item = item,
                                onOpen = { onOpenDownload(item) },
                                onShare = { onShareDownload(item) },
                                onPause = { onPauseDownload(item) },
                                onResume = { onResumeDownload(item) },
                                onRename = {
                                    renameInput = item.fileName
                                    renameTarget = item
                                },
                                onCopyLink = { onCopyDownloadLink(item) },
                                onDelete = { deleteTarget = item }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewDownloadDialog) {
        AlertDialog(
            onDismissRequest = { showNewDownloadDialog = false },
            title = { Text("Download File URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a direct HTTP/HTTPS file link to queue it in the download manager.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        singleLine = true,
                        label = { Text("File URL") },
                        placeholder = { Text("https://example.com/file.pdf") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("download_url_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = customUrl.trim()
                        if (trimmed.startsWith("http://", true) ||
                            trimmed.startsWith("https://", true)
                        ) {
                            onAddUrlDownload(trimmed)
                            customUrl = ""
                            showNewDownloadDialog = false
                        }
                    },
                    modifier = Modifier.testTag("confirm_download_url_button")
                ) {
                    Text("Download")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewDownloadDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Download") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("File name") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_download_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = renameInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onRenameDownload(target, trimmed)
                            renameTarget = null
                        }
                    },
                    enabled = renameInput.isNotBlank(),
                    modifier = Modifier.testTag("confirm_rename_download_button")
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Download?") },
            text = {
                Text("Remove \"${target.fileName}\" from downloads and delete its local file?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteDownload(target)
                        deleteTarget = null
                    },
                    modifier = Modifier.testTag("confirm_delete_download_button")
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DownloadRowCard(
    item: DownloadEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRename: () -> Unit,
    onCopyLink: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalBrowserColors.current
    val status = runCatching { DownloadStatus.valueOf(item.status) }
        .getOrDefault(DownloadStatus.PENDING)
    val isInFlight = status == DownloadStatus.RUNNING || status == DownloadStatus.PENDING
    val isPausedOrFailed = status == DownloadStatus.PAUSED || status == DownloadStatus.FAILED
    val showProgress = isInFlight || status == DownloadStatus.PAUSED
    val isCompleted = status == DownloadStatus.SUCCESSFUL

    val fileIcon = when {
        item.mimeType.startsWith("image/") -> Icons.Rounded.Image
        item.mimeType.startsWith("video/") -> Icons.Rounded.VideoFile
        item.mimeType.startsWith("audio/") -> Icons.Rounded.AudioFile
        item.mimeType.contains("pdf") -> Icons.Rounded.PictureAsPdf
        item.mimeType.contains("zip") || item.mimeType.contains("archive") -> Icons.Rounded.FolderZip
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
    }

    val statusColor = when (status) {
        DownloadStatus.SUCCESSFUL -> semantic.shieldGreen
        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
        DownloadStatus.PAUSED -> semantic.warningAmber
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        onClick = { if (isCompleted) onOpen() },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_card_${item.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = statusColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isInFlight) Icons.Rounded.Downloading else fileIcon,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    val statusLabel = when (status) {
                        DownloadStatus.PAUSED -> "Paused"
                        DownloadStatus.FAILED -> "Failed"
                        DownloadStatus.PENDING -> "Queued"
                        DownloadStatus.RUNNING -> "Downloading"
                        DownloadStatus.SUCCESSFUL -> "Completed"
                    }
                    val sizeLine = buildString {
                        append(statusLabel)
                        if (item.totalBytes > 0L) {
                            append(" · ")
                            if (showProgress) {
                                append("${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)}")
                            } else {
                                append(formatBytes(item.totalBytes))
                            }
                        } else if (item.downloadedBytes > 0L) {
                            append(" · ")
                            append(formatBytes(item.downloadedBytes))
                        }
                        append(" · ")
                        append(formatTimestamp(item.createdAt))
                    }
                    Text(
                        text = sizeLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor.takeIf { isPausedOrFailed } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.url,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (showProgress) {
                if (item.totalBytes > 0L) {
                    val progress = (item.downloadedBytes.toFloat() / item.totalBytes.toFloat())
                        .coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (isInFlight) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            // Full control strip: Resume/Pause, Open/Share, Rename, Copy link, Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isInFlight) {
                    IconButton(
                        onClick = onPause,
                        modifier = Modifier.testTag("download_pause_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = "Pause download",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else if (isPausedOrFailed) {
                    IconButton(
                        onClick = onResume,
                        modifier = Modifier.testTag("download_resume_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Resume download",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (isCompleted) {
                    IconButton(
                        onClick = onOpen,
                        modifier = Modifier.testTag("download_open_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open file"
                        )
                    }
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.testTag("download_share_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share file"
                        )
                    }
                }

                IconButton(
                    onClick = onRename,
                    modifier = Modifier.testTag("download_rename_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Rename download"
                    )
                }

                IconButton(
                    onClick = onCopyLink,
                    modifier = Modifier.testTag("download_copy_link_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = "Copy download link"
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("download_delete_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete download",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

private fun formatTimestamp(millis: Long): String {
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(millis))
}
