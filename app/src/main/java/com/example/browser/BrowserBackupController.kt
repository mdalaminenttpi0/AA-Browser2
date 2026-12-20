package com.example.browser

import android.net.Uri
import com.example.AABrowseApplication
import com.example.audio.AudioEffectConfig
import com.example.data.BrowserRepository
import com.example.data.prefs.BrowserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class BrowserBackupController(
    private val app: AABrowseApplication,
    private val scope: CoroutineScope,
    private val repository: BrowserRepository,
    private val prefsRepo: BrowserPreferencesRepository,
    private val audioAndSettingsController: BrowserAudioAndSettingsController,
    private val liveEqOverlay: MutableStateFlow<AudioEffectConfig?>,
    private val pendingImportReview: MutableStateFlow<PendingImportReview?>,
    private val isBackupBusy: MutableStateFlow<Boolean>,
    private val snackbarMessages: MutableSharedFlow<String>
) {
    fun exportBackupToUri(
        uri: Uri,
        categories: Set<BackupCategory>,
        format: BackupFileFormat = BackupFileFormat.AA_BROWSE_JSON
    ) {
        if (categories.isEmpty()) {
            snackbarMessages.tryEmit("Select at least one category to export")
            return
        }
        scope.launch(Dispatchers.IO) {
            isBackupBusy.value = true
            try {
                val bookmarksSnap = if (BackupCategory.BOOKMARKS in categories) repository.getBookmarksOnce() else emptyList()
                val shortcutsSnap = if (BackupCategory.SPEED_DIAL in categories) repository.getShortcutsOnce() else emptyList()
                val credsSnap = if (BackupCategory.PASSWORDS in categories) repository.getCredentialsOnce() else emptyList()
                val historySnap = if (BackupCategory.HISTORY in categories) repository.getHistoryOnce() else emptyList()
                val scriptsSnap = if (BackupCategory.USERSCRIPTS in categories) repository.getUserscriptsOnce() else emptyList()
                val adRulesSnap = if (BackupCategory.AD_RULES in categories) repository.getCustomAdRulesOnce() else emptyList()
                val siteSettingsSnap = if (BackupCategory.SITE_SETTINGS in categories) repository.getSiteSettingsOnce() else emptyList()
                val cosmeticSnap = if (BackupCategory.COSMETIC_RULES in categories) repository.getCosmeticRulesOnce() else emptyList()
                val settingsSnap = if (BackupCategory.SETTINGS in categories) {
                    val base = prefsRepo.settingsFlow.first()
                    liveEqOverlay.value?.let { base.copy(audioEffectConfig = it) } ?: base
                } else null

                val snapshot = BackupExportSnapshot(
                    exportedAtMs = System.currentTimeMillis(),
                    bookmarks = bookmarksSnap,
                    shortcuts = shortcutsSnap,
                    credentials = credsSnap,
                    history = historySnap,
                    userscripts = scriptsSnap,
                    customAdRules = adRulesSnap,
                    siteSettings = siteSettingsSnap,
                    cosmeticRules = cosmeticSnap,
                    settings = settingsSnap
                )

                val content = when (format) {
                    BackupFileFormat.AA_BROWSE_JSON -> BrowserBackupEngine.exportToJson(snapshot, categories)
                    BackupFileFormat.NETSCAPE_HTML -> BrowserBackupEngine.exportBookmarksHtml(bookmarksSnap)
                    BackupFileFormat.PASSWORDS_CSV -> BrowserBackupEngine.exportPasswordsCsv(credsSnap)
                }

                app.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error("Cannot write to selected location")

                val summaryParts = buildList {
                    if (BackupCategory.BOOKMARKS in categories) add("${bookmarksSnap.size} bookmarks")
                    if (BackupCategory.SPEED_DIAL in categories) add("${shortcutsSnap.size} speed dials")
                    if (BackupCategory.PASSWORDS in categories) add("${credsSnap.size} passwords")
                    if (BackupCategory.HISTORY in categories) add("${historySnap.size} history")
                    if (BackupCategory.USERSCRIPTS in categories) add("${scriptsSnap.size} scripts")
                    if (BackupCategory.AD_RULES in categories) add("${adRulesSnap.size} ad rules")
                    if (BackupCategory.SITE_SETTINGS in categories) add("${siteSettingsSnap.size} site rules")
                    if (BackupCategory.COSMETIC_RULES in categories) add("${cosmeticSnap.size} element rules")
                    if (BackupCategory.SETTINGS in categories) add("settings")
                }
                snackbarMessages.tryEmit("Exported ${summaryParts.joinToString(", ")}")
            } catch (err: Throwable) {
                snackbarMessages.tryEmit("Export failed: ${err.localizedMessage ?: "Write error"}")
            } finally {
                isBackupBusy.value = false
            }
        }
    }

    fun inspectImportUri(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            isBackupBusy.value = true
            try {
                val maxBytes = 16 * 1024 * 1024
                val rawBytes = app.contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (total < maxBytes) {
                        val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    out.toByteArray()
                } ?: error("Unable to open selected file")

                val fileName = DocumentParser.resolveDisplayName(app, uri, fallback = "backup.json")
                val rawText = String(rawBytes, Charsets.UTF_8)
                val parsedResult = BrowserBackupEngine.inspectAndParse(rawText, fileName)
                parsedResult.onSuccess { parsed ->
                    pendingImportReview.value = PendingImportReview(
                        fileName = fileName,
                        parsed = parsed
                    )
                }.onFailure { err ->
                    snackbarMessages.tryEmit("Import failed: ${err.localizedMessage ?: "Unsupported file"}")
                }
            } catch (err: Throwable) {
                snackbarMessages.tryEmit("Import failed: ${err.localizedMessage ?: "Read error"}")
            } finally {
                isBackupBusy.value = false
            }
        }
    }

    fun dismissPendingImportReview() {
        pendingImportReview.value = null
    }

    fun confirmImportBackup(categories: Set<BackupCategory>, mode: BackupImportMode) {
        val review = pendingImportReview.value ?: return
        pendingImportReview.value = null
        if (categories.isEmpty()) {
            snackbarMessages.tryEmit("No categories selected to import")
            return
        }
        val parsed = review.parsed
        val replace = mode == BackupImportMode.REPLACE

        scope.launch(Dispatchers.IO) {
            isBackupBusy.value = true
            try {
                val counts = linkedMapOf<BackupCategory, Int>()

                if (BackupCategory.BOOKMARKS in categories && parsed.bookmarks.isNotEmpty()) {
                    counts[BackupCategory.BOOKMARKS] = repository.importBookmarks(parsed.bookmarks, replace)
                }
                if (BackupCategory.SPEED_DIAL in categories && parsed.shortcuts.isNotEmpty()) {
                    counts[BackupCategory.SPEED_DIAL] = repository.importSpeedDialShortcuts(parsed.shortcuts, replace)
                    prefsRepo.setSpeedDialSeeded(true)
                }
                if (BackupCategory.PASSWORDS in categories && parsed.credentials.isNotEmpty()) {
                    counts[BackupCategory.PASSWORDS] = repository.importCredentials(parsed.credentials, replace)
                }
                if (BackupCategory.HISTORY in categories && parsed.history.isNotEmpty()) {
                    counts[BackupCategory.HISTORY] = repository.importHistory(parsed.history, replace)
                }
                if (BackupCategory.USERSCRIPTS in categories && parsed.userscripts.isNotEmpty()) {
                    counts[BackupCategory.USERSCRIPTS] = repository.importUserscripts(parsed.userscripts, replace)
                }
                if (BackupCategory.AD_RULES in categories && parsed.customAdRules.isNotEmpty()) {
                    counts[BackupCategory.AD_RULES] = repository.importCustomAdRules(parsed.customAdRules, replace)
                }
                if (BackupCategory.SITE_SETTINGS in categories && parsed.siteSettings.isNotEmpty()) {
                    counts[BackupCategory.SITE_SETTINGS] = repository.importSiteSettings(parsed.siteSettings, replace)
                }
                if (BackupCategory.COSMETIC_RULES in categories && parsed.cosmeticRules.isNotEmpty()) {
                    counts[BackupCategory.COSMETIC_RULES] = repository.importCosmeticRules(parsed.cosmeticRules, replace)
                }
                if (BackupCategory.SETTINGS in categories && parsed.settings != null) {
                    audioAndSettingsController.clearPendingEqOverlay()
                    prefsRepo.applyImportedSettings(parsed.settings)
                    app.audioEffectManager.applyConfig(parsed.settings.audioEffectConfig)
                    DohHttpTransport.clearHostCache()
                    DohTunnelProxy.syncWithWebView(parsed.settings.dnsProvider, parsed.settings.customDnsUrl)
                    AppIconManager.applyLauncherAppIcon(app, parsed.settings.iconEffect)
                    counts[BackupCategory.SETTINGS] = 1
                }

                snackbarMessages.tryEmit(BackupImportSummary(counts).formatMessage())
            } catch (err: Throwable) {
                snackbarMessages.tryEmit("Import failed: ${err.localizedMessage ?: "Database error"}")
            } finally {
                isBackupBusy.value = false
            }
        }
    }
}
