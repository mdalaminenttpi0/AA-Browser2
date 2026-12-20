package com.example.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import com.example.AABrowseApplication
import com.example.data.BrowserRepository
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal class BrowserDownloadController(
    private val app: AABrowseApplication,
    private val scope: CoroutineScope,
    private val repository: BrowserRepository,
    private val downloads: StateFlow<List<DownloadEntity>>,
    private val snackbarMessages: MutableSharedFlow<String>,
    private val dataController: BrowserDataController
) {
    private var downloadPollerJob: Job? = null
    private val activeDownloadJobs = ConcurrentHashMap<Long, Job>()

    fun startDownload(
        url: String,
        userAgent: String? = null,
        contentDisposition: String? = null,
        mimeType: String? = null
    ) {
        val result = BrowserDownloadHelper.prepareDownloadEntity(
            context = app,
            url = url,
            contentDisposition = contentDisposition,
            mimeType = mimeType
        )
        result.onSuccess { entity ->
            scope.launch(Dispatchers.IO) {
                val id = repository.insertDownload(entity)
                launchInAppDownload(
                    downloadId = id,
                    entity = entity.copy(id = id),
                    userAgent = userAgent
                )
            }
            snackbarMessages.tryEmit("Downloading ${entity.fileName}")
        }.onFailure { err ->
            snackbarMessages.tryEmit("Download failed: ${err.localizedMessage ?: "Invalid URL"}")
        }
    }

    private fun launchInAppDownload(
        downloadId: Long,
        entity: DownloadEntity,
        userAgent: String?
    ) {
        activeDownloadJobs[downloadId]?.cancel()
        val job = scope.launch(Dispatchers.IO) {
            val targetFile = BrowserDownloadHelper.resolveLocalFile(app, entity)
                ?: File(
                    BrowserDownloadHelper.downloadsDir(app),
                    BrowserDownloadHelper.sanitizeFileName(entity.fileName)
                )
            val fileUri = Uri.fromFile(targetFile).toString()
            repository.updateDownloadProgress(
                id = downloadId,
                downloadedBytes = if (targetFile.exists()) targetFile.length() else entity.downloadedBytes,
                totalBytes = entity.totalBytes,
                status = DownloadStatus.RUNNING.name,
                localUri = fileUri
            )

            val outcome = BrowserDownloadHelper.downloadWithResume(
                context = app,
                url = entity.url,
                targetFile = targetFile,
                userAgent = userAgent,
                onProgress = { downloaded, total ->
                    repository.updateDownloadProgress(
                        id = downloadId,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        status = DownloadStatus.RUNNING.name,
                        localUri = fileUri
                    )
                },
                onPaused = { savedBytes, total ->
                    repository.updateDownloadProgress(
                        id = downloadId,
                        downloadedBytes = savedBytes,
                        totalBytes = if (total > 0L) total else entity.totalBytes,
                        status = DownloadStatus.PAUSED.name,
                        localUri = fileUri
                    )
                }
            )

            outcome.onSuccess { (finalBytes, finalTotal) ->
                repository.updateDownloadProgress(
                    id = downloadId,
                    downloadedBytes = finalBytes,
                    totalBytes = finalTotal,
                    status = DownloadStatus.SUCCESSFUL.name,
                    localUri = fileUri
                )
                val latestName = repository.getDownloadByIdOnce(downloadId)?.fileName ?: targetFile.name
                snackbarMessages.tryEmit("Downloaded $latestName")
            }.onFailure { err ->
                if (err !is CancellationException) {
                    val savedBytes = if (targetFile.exists()) targetFile.length() else entity.downloadedBytes
                    repository.updateDownloadProgress(
                        id = downloadId,
                        downloadedBytes = savedBytes,
                        totalBytes = entity.totalBytes,
                        status = DownloadStatus.FAILED.name,
                        localUri = fileUri
                    )
                    snackbarMessages.tryEmit("Download paused/failed: ${err.localizedMessage ?: "Network error"}")
                }
            }
        }
        activeDownloadJobs[downloadId] = job
        job.invokeOnCompletion {
            activeDownloadJobs.remove(downloadId, job)
        }
    }

    fun pauseDownload(item: DownloadEntity) {
        if (item.systemDownloadId > 0L) {
            BrowserDownloadHelper.removeSystemDownload(app, item.systemDownloadId)
            scope.launch(Dispatchers.IO) {
                repository.updateDownloadProgress(
                    id = item.id,
                    downloadedBytes = item.downloadedBytes,
                    totalBytes = item.totalBytes,
                    status = DownloadStatus.PAUSED.name,
                    localUri = item.localUri
                )
            }
            snackbarMessages.tryEmit("Paused ${item.fileName}")
            return
        }
        activeDownloadJobs.remove(item.id)?.cancel()
        scope.launch(Dispatchers.IO) {
            val latest = repository.getDownloadByIdOnce(item.id) ?: item
            val fileLen = BrowserDownloadHelper.resolveLocalFile(app, latest)?.length() ?: latest.downloadedBytes
            repository.updateDownloadProgress(
                id = latest.id,
                downloadedBytes = fileLen,
                totalBytes = latest.totalBytes,
                status = DownloadStatus.PAUSED.name,
                localUri = latest.localUri
            )
        }
        snackbarMessages.tryEmit("Paused ${item.fileName}")
    }

    fun resumeDownload(item: DownloadEntity) {
        if (item.systemDownloadId > 0L) {
            BrowserDownloadHelper.removeSystemDownload(app, item.systemDownloadId)
            scope.launch(Dispatchers.IO) { repository.deleteDownload(item.id) }
            startDownload(url = item.url, mimeType = item.mimeType)
            return
        }
        scope.launch(Dispatchers.IO) {
            val latest = repository.getDownloadByIdOnce(item.id) ?: item
            launchInAppDownload(
                downloadId = latest.id,
                entity = latest,
                userAgent = null
            )
        }
        snackbarMessages.tryEmit("Resuming ${item.fileName}")
    }

    fun renameDownload(item: DownloadEntity, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val runningJob = activeDownloadJobs.remove(item.id)
            val wasRunning = runningJob?.isActive == true
            if (runningJob != null && wasRunning) {
                runningJob.cancelAndJoin()
            }
            val latest = repository.getDownloadByIdOnce(item.id) ?: item
            val (finalName, finalUri) = BrowserDownloadHelper.renameDownloadFile(app, latest, trimmed)
            repository.updateDownloadFileNameAndUri(latest.id, finalName, finalUri)
            snackbarMessages.tryEmit("Renamed to $finalName")
            if (wasRunning) {
                val updated = repository.getDownloadByIdOnce(latest.id) ?: latest.copy(
                    fileName = finalName,
                    localUri = finalUri
                )
                launchInAppDownload(updated.id, updated, null)
            }
        }
    }

    fun deleteDownload(item: DownloadEntity) {
        activeDownloadJobs.remove(item.id)?.cancel()
        scope.launch(Dispatchers.IO) {
            BrowserDownloadHelper.deleteDownloadFiles(app, item)
            repository.deleteDownload(item.id)
            snackbarMessages.tryEmit("Deleted ${item.fileName}")
        }
    }

    fun copyDownloadLink(item: DownloadEntity) {
        val cb = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("Download URL", item.url))
        snackbarMessages.tryEmit("Download link copied to clipboard")
    }

    fun clearCompletedDownloads() {
        scope.launch(Dispatchers.IO) { repository.clearCompletedDownloads() }
    }

    fun openDownload(item: DownloadEntity) {
        val isHtml = HtmlPreviewUtils.isHtmlDocument(item.fileName, item.mimeType)
        if (isHtml || DocumentParser.detectDocumentKind(item.fileName, item.mimeType) != DocumentKind.UNKNOWN) {
            val localFile = BrowserDownloadHelper.resolveLocalFile(app, item)
            if (localFile != null && localFile.exists()) {
                if (isHtml) {
                    dataController.openHtmlPreviewFromUri(Uri.fromFile(localFile), item.fileName)
                } else {
                    dataController.openDocumentUri(
                        uri = Uri.fromFile(localFile),
                        mimeType = item.mimeType,
                        nameHint = item.fileName
                    )
                }
                return
            }
            val parsedUri = item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            if (parsedUri != null) {
                if (isHtml) {
                    dataController.openHtmlPreviewFromUri(parsedUri, item.fileName)
                } else {
                    dataController.openDocumentUri(
                        uri = parsedUri,
                        mimeType = item.mimeType,
                        nameHint = item.fileName
                    )
                }
                return
            }
        }
        if (!BrowserDownloadHelper.openDownloadedFile(app, item)) {
            snackbarMessages.tryEmit("No app found to open ${item.fileName}")
        }
    }

    fun shareDownload(item: DownloadEntity) {
        if (!BrowserDownloadHelper.shareDownloadedFile(app, item)) {
            snackbarMessages.tryEmit("Unable to share ${item.fileName}")
        }
    }

    fun observeDownloadsForPolling() {
        scope.launch {
            downloads.collect { list ->
                val hasActiveLegacy = list.any {
                    it.systemDownloadId > 0L && (
                        it.status == DownloadStatus.PENDING.name ||
                            it.status == DownloadStatus.RUNNING.name ||
                            it.status == DownloadStatus.PAUSED.name
                        )
                }
                if (hasActiveLegacy) startDownloadPollingIfNeeded()
            }
        }
    }

    fun startDownloadPollingIfNeeded() {
        if (downloadPollerJob?.isActive == true) return
        downloadPollerJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val activeLegacy = repository.getActiveDownloadsOnce().filter { it.systemDownloadId > 0L }
                if (activeLegacy.isEmpty()) break
                activeLegacy.forEach { item ->
                    val sysState = BrowserDownloadHelper.queryDownloadState(app, item.systemDownloadId)
                    if (sysState != null) {
                        repository.updateDownloadProgress(
                            id = item.id,
                            downloadedBytes = sysState.downloadedBytes,
                            totalBytes = sysState.totalBytes,
                            status = sysState.status.name,
                            localUri = sysState.localUri
                        )
                    } else {
                        repository.updateDownloadProgress(
                            id = item.id,
                            downloadedBytes = item.downloadedBytes,
                            totalBytes = item.totalBytes,
                            status = DownloadStatus.FAILED.name,
                            localUri = item.localUri
                        )
                    }
                }
                delay(650L)
            }
        }
    }
}
