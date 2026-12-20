package com.example.browser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.core.content.FileProvider
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class SystemDownloadState(
    val status: DownloadStatus,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val localUri: String?
)

object BrowserDownloadHelper {

    fun downloadsDir(context: Context): File {
        return File(context.filesDir, "downloads").apply { mkdirs() }
    }

    fun sanitizeFileName(raw: String, fallback: String = "download_${System.currentTimeMillis()}"): String {
        val base = raw
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .trim()
            .trim('.')
        return if (base.isBlank() || base == "." || base == "..") fallback else base.take(180)
    }

    fun uniqueFileForName(dir: File, desiredName: String): File {
        val clean = sanitizeFileName(desiredName)
        var candidate = File(dir, clean)
        if (!candidate.exists()) return candidate

        val dotIdx = clean.lastIndexOf('.')
        val stem = if (dotIdx > 0) clean.substring(0, dotIdx) else clean
        val ext = if (dotIdx > 0) clean.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists() && counter < 1000) {
            candidate = File(dir, "$stem ($counter)$ext")
            counter++
        }
        return candidate
    }

    fun prepareDownloadEntity(
        context: Context,
        url: String,
        contentDisposition: String? = null,
        mimeType: String? = null
    ): Result<DownloadEntity> {
        return runCatching {
            val trimmed = url.trim()
            require(trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                "Only HTTP/HTTPS downloads are supported"
            }
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: MimeTypeMap.getFileExtensionFromUrl(trimmed)
                    ?.lowercase()
                    ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
                ?: "application/octet-stream"

            val guessed = URLUtil.guessFileName(trimmed, contentDisposition, resolvedMime)
            val targetFile = uniqueFileForName(downloadsDir(context), guessed)
            val localUri = Uri.fromFile(targetFile).toString()

            DownloadEntity(
                systemDownloadId = 0L,
                url = trimmed,
                fileName = targetFile.name,
                mimeType = resolvedMime,
                totalBytes = -1L,
                downloadedBytes = 0L,
                status = DownloadStatus.RUNNING.name,
                localUri = localUri
            )
        }
    }

    suspend fun downloadWithResume(
        context: Context,
        url: String,
        targetFile: File,
        userAgent: String? = null,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit,
        onPaused: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<Pair<Long, Long>> = withContext(Dispatchers.IO) {
        var currentBytes = if (targetFile.exists()) targetFile.length() else 0L
        var totalBytes = -1L
        var conn: HttpURLConnection? = null

        try {
            targetFile.parentFile?.mkdirs()
            val (openedConn, isPartial) = openHttpConnectionWithRedirects(
                url = url,
                userAgent = userAgent,
                rangeStart = currentBytes
            )
            conn = openedConn

            val code = openedConn.responseCode
            if (code == 416 && currentBytes > 0L) {
                openedConn.disconnect()
                currentBytes = 0L
                val (freshConn, _) = openHttpConnectionWithRedirects(
                    url = url,
                    userAgent = userAgent,
                    rangeStart = 0L
                )
                conn = freshConn
                if (freshConn.responseCode !in 200..299) {
                    throw IOException("HTTP ${freshConn.responseCode}")
                }
            } else if (code !in 200..299) {
                throw IOException("HTTP $code")
            }

            val activeConn = conn
            val appendMode = isPartial && activeConn.responseCode == 206 && currentBytes > 0L
            if (!appendMode) {
                currentBytes = 0L
            }

            val contentLen = activeConn.contentLengthLong
            totalBytes = if (appendMode) {
                parseTotalFromContentRange(activeConn.getHeaderField("Content-Range"))
                    ?: if (contentLen > 0L) currentBytes + contentLen else -1L
            } else {
                if (contentLen > 0L) contentLen else -1L
            }

            onProgress(currentBytes, totalBytes)

            val buffer = ByteArray(8192)
            var lastEmitTime = System.currentTimeMillis()
            activeConn.inputStream.use { input ->
                FileOutputStream(targetFile, appendMode).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        currentBytes += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitTime >= 250L) {
                            lastEmitTime = now
                            onProgress(currentBytes, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            val finalBytes = targetFile.length()
            val finalTotal = if (totalBytes > 0L) maxOf(totalBytes, finalBytes) else finalBytes
            Result.success(finalBytes to finalTotal)
        } catch (ce: CancellationException) {
            val savedBytes = if (targetFile.exists()) targetFile.length() else currentBytes
            onPaused(savedBytes, totalBytes)
            throw ce
        } catch (t: Throwable) {
            val savedBytes = if (targetFile.exists()) targetFile.length() else currentBytes
            onPaused(savedBytes, totalBytes)
            Result.failure(t)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun openHttpConnectionWithRedirects(
        url: String,
        userAgent: String?,
        rangeStart: Long
    ): Pair<HttpURLConnection, Boolean> {
        var currentUrl = url
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = "GET"
                if (!userAgent.isNullOrBlank()) {
                    setRequestProperty("User-Agent", userAgent)
                }
                val cookies = runCatching { CookieManager.getInstance().getCookie(currentUrl) }.getOrNull()
                if (!cookies.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
                if (rangeStart > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStart-")
                }
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Empty redirect location")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                redirects++
                continue
            }
            return conn to (rangeStart > 0L && code == 206)
        }
        throw IOException("Too many redirects")
    }

    internal fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.lastIndexOf('/')
        if (slash == -1 || slash == header.lastIndex) return null
        val totalPart = header.substring(slash + 1).trim()
        if (totalPart == "*") return null
        return totalPart.toLongOrNull()
    }

    fun resolveLocalFile(context: Context, item: DownloadEntity): File? {
        val parsed = item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (parsed?.scheme == "file") {
            val path = parsed.path
            if (!path.isNullOrBlank()) return File(path)
        }
        val fallback = File(downloadsDir(context), sanitizeFileName(item.fileName))
        return if (fallback.exists()) fallback else null
    }

    fun renameDownloadFile(
        context: Context,
        item: DownloadEntity,
        requestedNewName: String
    ): Pair<String, String?> {
        val cleanName = sanitizeFileName(requestedNewName, fallback = item.fileName)
        val parsed = item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val existingFile = if (parsed?.scheme == "file" && !parsed.path.isNullOrBlank()) {
            File(parsed.path!!)
        } else null

        if (existingFile != null && existingFile.parentFile != null) {
            if (existingFile.name == cleanName) {
                return cleanName to item.localUri
            }
            val destFile = uniqueFileForName(existingFile.parentFile!!, cleanName)
            if (existingFile.exists()) {
                val moved = existingFile.renameTo(destFile) || runCatching {
                    existingFile.copyTo(destFile, overwrite = true)
                    existingFile.delete()
                }.getOrDefault(false)
                if (moved) {
                    return destFile.name to Uri.fromFile(destFile).toString()
                }
            } else {
                return destFile.name to Uri.fromFile(destFile).toString()
            }
        }
        return cleanName to item.localUri
    }

    fun deleteDownloadFiles(context: Context, item: DownloadEntity) {
        removeSystemDownload(context, item.systemDownloadId)
        val parsed = item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (parsed?.scheme == "file" && !parsed.path.isNullOrBlank()) {
            runCatching { File(parsed.path!!).delete() }
        }
    }

    fun queryDownloadState(context: Context, systemDownloadId: Long): SystemDownloadState? {
        if (systemDownloadId <= 0L) return null
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(systemDownloadId)
        dm.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val bytesIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)

            val rawStatus = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_FAILED
            val downloaded = if (bytesIdx >= 0) cursor.getLong(bytesIdx) else 0L
            val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
            val localUri = if (uriIdx >= 0) cursor.getString(uriIdx) else null

            val status = when (rawStatus) {
                DownloadManager.STATUS_PENDING -> DownloadStatus.PENDING
                DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
                DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.SUCCESSFUL
                else -> DownloadStatus.FAILED
            }

            return SystemDownloadState(
                status = status,
                downloadedBytes = downloaded.coerceAtLeast(0L),
                totalBytes = total,
                localUri = localUri
            )
        }
        return null
    }

    private fun resolveShareableUri(context: Context, item: DownloadEntity): Uri? {
        val parsed = item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (parsed?.scheme == "file" && !parsed.path.isNullOrBlank()) {
            val file = File(parsed.path!!)
            if (file.exists()) {
                return runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull()
            }
        }
        if (item.systemDownloadId > 0L) {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val dmUri = runCatching { dm.getUriForDownloadedFile(item.systemDownloadId) }.getOrNull()
            if (dmUri != null) return dmUri
        }
        return parsed
    }

    fun openDownloadedFile(context: Context, item: DownloadEntity): Boolean {
        val contentUri = resolveShareableUri(context, item) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, item.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun shareDownloadedFile(context: Context, item: DownloadEntity): Boolean {
        val contentUri = resolveShareableUri(context, item) ?: return false
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, item.fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun removeSystemDownload(context: Context, systemDownloadId: Long) {
        if (systemDownloadId <= 0L) return
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        runCatching { dm.remove(systemDownloadId) }
    }
}
