package com.example.browser

import android.net.Uri
import android.webkit.CookieManager
import com.example.AABrowseApplication
import com.example.data.BrowserRepository
import com.example.data.local.BookmarkEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.SavedPageEntity
import com.example.data.local.ShortcutEntity
import com.example.data.local.SiteSettingEntity
import com.example.data.local.UserscriptEntity
import com.example.data.prefs.BrowserPreferencesRepository
import com.example.data.prefs.BrowserSettings
import com.example.extensions.ChromeExtensionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.URLEncoder

internal class BrowserDataController(
    private val app: AABrowseApplication,
    private val scope: CoroutineScope,
    private val repository: BrowserRepository,
    private val prefsRepo: BrowserPreferencesRepository,
    private val ttsManager: BrowserTtsManager,
    private val tabController: BrowserTabController,
    private val settings: StateFlow<BrowserSettings>,
    private val bookmarks: StateFlow<List<BookmarkEntity>>,
    private val credentials: StateFlow<List<SavedCredentialEntity>>,
    private val tabs: StateFlow<List<BrowserTab>>,
    private val destination: MutableStateFlow<BrowserDestination>,
    private val snackbarMessages: MutableSharedFlow<String>,
    private val webViewCommands: MutableSharedFlow<WebViewCommand>,
    private val findMatchCounts: MutableStateFlow<Pair<Int, Int>>,
    private val pageSource: MutableStateFlow<PageSourceData?>,
    private val readerArticle: MutableStateFlow<ReaderArticle?>,
    private val documentReaderState: MutableStateFlow<DocumentReaderState>,
    private val htmlPreviewState: MutableStateFlow<HtmlPreviewState>,
    private val pendingCredentialPrompt: MutableStateFlow<PendingCredentialPrompt?>,
    private val loginFormTabIds: MutableStateFlow<Set<String>>,
    private val installingExtensionId: MutableStateFlow<String?>
) {
    // Bookmarks, Shortcuts & History
    fun toggleBookmarkForCurrentTab() {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        val existing = bookmarks.value.any { it.url == tab.url }
        scope.launch(Dispatchers.IO) {
            if (existing) {
                repository.removeBookmarkByUrl(tab.url)
                snackbarMessages.tryEmit("Removed bookmark")
            } else {
                repository.addBookmark(tab.url, tab.title)
                snackbarMessages.tryEmit("Bookmarked ${tab.displayHost}")
            }
        }
    }

    fun bookmarkAllOpenTabs() {
        val candidates = tabs.value.filterNot { it.isHome }
        if (candidates.isEmpty()) {
            snackbarMessages.tryEmit("No web pages open to bookmark")
            return
        }
        scope.launch(Dispatchers.IO) {
            repository.addBookmarks(candidates.map { it.url to it.title })
            snackbarMessages.tryEmit("Bookmarked ${candidates.size} tab(s)")
        }
    }

    fun addCurrentTabToShortcuts() {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        scope.launch(Dispatchers.IO) {
            repository.addShortcut(title = tab.title.ifBlank { tab.displayHost }, url = tab.url)
            snackbarMessages.tryEmit("Added ${tab.displayHost} to Home shortcuts")
        }
    }

    fun addCustomShortcut(
        title: String,
        rawUrl: String,
        parentFolderId: Long? = null,
        colorArgb: Long = 0L
    ) {
        val resolved = resolveInputToUrl(rawUrl, settings.value.searchEngine)
        if (resolved == HOME_URL) return
        val cleanTitle = title.trim().ifBlank {
            runCatching { Uri.parse(resolved).host?.removePrefix("www.") }.getOrNull() ?: resolved
        }
        scope.launch(Dispatchers.IO) {
            repository.addShortcut(
                title = cleanTitle,
                url = resolved,
                parentFolderId = parentFolderId,
                colorArgb = colorArgb
            )
            snackbarMessages.tryEmit("Added \"$cleanTitle\" to Speed Dial")
        }
    }

    fun createSpeedDialFolder(title: String, colorArgb: Long = 0L) {
        val cleanTitle = title.trim().ifBlank { "Folder" }
        scope.launch(Dispatchers.IO) {
            repository.createSpeedDialFolder(title = cleanTitle, colorArgb = colorArgb)
            snackbarMessages.tryEmit("Created folder \"$cleanTitle\"")
        }
    }

    fun updateShortcutItem(
        item: ShortcutEntity,
        newTitle: String,
        newRawUrl: String,
        newParentFolderId: Long?,
        newColorArgb: Long
    ) {
        scope.launch(Dispatchers.IO) {
            val resolvedUrl = if (item.isFolder) {
                ""
            } else {
                val candidate = resolveInputToUrl(newRawUrl, settings.value.searchEngine)
                if (candidate == HOME_URL) item.url else candidate
            }
            val cleanTitle = newTitle.trim().ifBlank { item.title }
            repository.updateShortcut(
                item.copy(
                    title = cleanTitle,
                    url = resolvedUrl,
                    parentFolderId = if (item.isFolder) null else newParentFolderId,
                    colorArgb = newColorArgb
                )
            )
            snackbarMessages.tryEmit("Updated \"$cleanTitle\"")
        }
    }

    fun moveShortcutOrder(itemId: Long, delta: Int) {
        scope.launch(Dispatchers.IO) { repository.moveShortcutOrder(itemId, delta) }
    }

    fun reorderTopLevelShortcuts(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            repository.reorderShortcuts(parentFolderId = null, orderedIds = orderedIds)
        }
    }

    fun resetDefaultSpeedDials() {
        scope.launch(Dispatchers.IO) {
            repository.resetDefaultSpeedDials()
            prefsRepo.setSpeedDialSeeded(true)
            snackbarMessages.tryEmit("Speed Dial reset to defaults")
        }
    }

    fun deleteShortcut(id: Long) {
        scope.launch(Dispatchers.IO) {
            repository.deleteShortcut(id)
            snackbarMessages.tryEmit("Removed from Speed Dial")
        }
    }

    fun deleteBookmark(id: Long) {
        scope.launch(Dispatchers.IO) { repository.removeBookmarkById(id) }
    }

    fun deleteHistoryItem(id: Long) {
        scope.launch(Dispatchers.IO) { repository.deleteHistoryItem(id) }
    }

    fun clearHistory() {
        scope.launch(Dispatchers.IO) {
            repository.clearHistory()
            snackbarMessages.tryEmit("Browsing history cleared")
        }
    }

    // Page Source, Reader Mode, Save Page, Print, TTS, Video, Element Picker
    fun requestPageSource() {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        webViewCommands.tryEmit(WebViewCommand.ExtractPageSource(tab.id))
    }

    fun onPageSourceExtracted(tabId: String, html: String) {
        val tab = tabs.value.firstOrNull { it.id == tabId } ?: return
        pageSource.value = PageSourceData(title = tab.title, url = tab.url, html = html)
        destination.value = BrowserDestination.PAGE_SOURCE
    }

    fun requestReaderMode() {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        webViewCommands.tryEmit(WebViewCommand.ExtractReaderMode(tab.id))
    }

    fun onReaderArticleExtracted(article: ReaderArticle) {
        if (article.paragraphs.isEmpty()) {
            snackbarMessages.tryEmit("No readable article detected on this page")
            return
        }
        readerArticle.value = article
        destination.value = BrowserDestination.READER_MODE
    }

    fun requestReadAloud() {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        webViewCommands.tryEmit(WebViewCommand.ExtractTextForTts(tab.id))
    }

    fun onTextExtractedForTts(title: String, text: String) {
        if (text.isBlank()) {
            snackbarMessages.tryEmit("No readable text found on this page")
            return
        }
        ttsManager.speak(title, text)
    }

    fun saveCurrentPageOffline() {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        val dir = File(app.filesDir, "saved_pages").apply { mkdirs() }
        val safeName = tab.displayHost.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val file = File(dir, "${safeName}_${System.currentTimeMillis()}.mht")
        webViewCommands.tryEmit(WebViewCommand.SaveWebArchive(tab.id, file.absolutePath))
    }

    fun onWebArchiveSaved(tabId: String, savedPath: String?) {
        if (savedPath.isNullOrBlank()) {
            snackbarMessages.tryEmit("Could not save offline copy of this page")
            return
        }
        val tab = tabs.value.firstOrNull { it.id == tabId } ?: return
        val size = File(savedPath).length()
        scope.launch(Dispatchers.IO) {
            repository.addSavedPage(
                SavedPageEntity(
                    title = tab.title.ifBlank { tab.displayHost },
                    url = tab.url,
                    filePath = savedPath,
                    fileSizeBytes = size
                )
            )
            snackbarMessages.tryEmit("Page saved for offline reading")
        }
    }

    fun openSavedPage(page: SavedPageEntity) {
        val fileUri = Uri.fromFile(File(page.filePath)).toString()
        tabController.openUrlInNewTab(fileUri, incognito = false, switchToTab = true)
    }

    fun deleteSavedPage(page: SavedPageEntity) {
        scope.launch(Dispatchers.IO) {
            runCatching { File(page.filePath).delete() }
            repository.deleteSavedPage(page.id)
        }
    }

    fun requestPrintCurrentPage() {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        webViewCommands.tryEmit(WebViewCommand.PrintPage(tab.id, tab.title.ifBlank { tab.displayHost }))
    }

    fun forceVideoFullscreen() {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        webViewCommands.tryEmit(WebViewCommand.ForceVideoFullscreen(tab.id))
    }

    fun toggleElementPicker() {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        val next = !tab.isElementPickerActive
        tabController.updateTab(tab.id) { it.copy(isElementPickerActive = next) }
        webViewCommands.tryEmit(WebViewCommand.ToggleElementPicker(tab.id, next))
        if (next) {
            snackbarMessages.tryEmit("Tap any element on the page to hide it")
        }
    }

    fun onElementPickedToHide(tabId: String, host: String, selector: String) {
        val cleanHost = host.lowercase().removePrefix("www.")
        tabController.updateTab(tabId) { it.copy(isElementPickerActive = false) }
        if (cleanHost.isBlank() || selector.isBlank()) return
        scope.launch(Dispatchers.IO) {
            repository.addCosmeticRule(cleanHost, selector)
            snackbarMessages.tryEmit("Element hidden on $cleanHost")
        }
    }

    fun deleteCosmeticRule(id: Long) {
        scope.launch(Dispatchers.IO) { repository.deleteCosmeticRule(id) }
    }

    fun translateCurrentPage(targetLangCode: String) {
        val tab = tabController.currentTab()
        if (tab.isHome) return
        val encoded = URLEncoder.encode(tab.url, "UTF-8")
        val translateUrl = "https://translate.google.com/translate?sl=auto&tl=$targetLangCode&u=$encoded"
        tabController.submitOmniboxInput(translateUrl)
    }

    fun importCookiesForCurrentSite(rawCookieHeader: String) {
        val tab = tabController.currentTab()
        if (tab.isHome) {
            snackbarMessages.tryEmit("Open a website first to import cookies for its domain")
            return
        }
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        val lines = rawCookieHeader.split(';', '\n')
            .map { it.trim() }
            .filter { it.contains('=') && !it.startsWith("#") }
        if (lines.isEmpty()) {
            snackbarMessages.tryEmit("No valid name=value cookies found")
            return
        }
        lines.forEach { cookie -> cm.setCookie(tab.url, cookie) }
        cm.flush()
        webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        snackbarMessages.tryEmit("Imported ${lines.size} cookie(s) for ${tab.displayHost}")
    }

    // Userscripts, Passwords, Custom Ad Rules, Site Settings
    fun saveUserscript(script: UserscriptEntity) {
        scope.launch(Dispatchers.IO) { repository.saveUserscript(script) }
    }

    fun deleteUserscript(id: Long) {
        scope.launch(Dispatchers.IO) { repository.deleteUserscript(id) }
    }

    fun saveCredential(credential: SavedCredentialEntity) {
        scope.launch(Dispatchers.IO) { repository.saveCredential(credential) }
    }

    fun deleteCredential(id: Long) {
        scope.launch(Dispatchers.IO) { repository.deleteCredential(id) }
    }

    fun onLoginFormPresence(tabId: String, hasPasswordField: Boolean) {
        loginFormTabIds.update { set ->
            if (hasPasswordField) set + tabId else set - tabId
        }
    }

    fun onLoginSubmitted(tabId: String, pageUrl: String, username: String, password: String) {
        val tab = tabs.value.firstOrNull { it.id == tabId }
        if (tab?.isIncognito == true) return
        if (password.isBlank()) return
        if (!pageUrl.startsWith("http://", true) && !pageUrl.startsWith("https://", true)) return

        val host = runCatching { Uri.parse(pageUrl).host?.lowercase()?.removePrefix("www.") }.getOrNull()
            ?: return
        if (host.isBlank()) return
        val cleanUser = username.trim()

        val existing = credentials.value.firstOrNull {
            it.host.equals(host, ignoreCase = true) && it.username == cleanUser
        }
        if (existing != null && existing.password == password) {
            return
        }

        pendingCredentialPrompt.value = PendingCredentialPrompt(
            host = host,
            url = pageUrl,
            username = cleanUser,
            password = password,
            existingCredentialId = existing?.id
        )
    }

    fun confirmSavePendingCredential(editedHost: String, editedUsername: String, editedPassword: String) {
        val prompt = pendingCredentialPrompt.value ?: return
        val cleanHost = editedHost.trim().lowercase().removePrefix("www.")
        val cleanUser = editedUsername.trim()
        if (cleanHost.isBlank() || cleanUser.isBlank() || editedPassword.isBlank()) {
            pendingCredentialPrompt.value = null
            return
        }
        val entity = SavedCredentialEntity(
            id = prompt.existingCredentialId ?: 0L,
            host = cleanHost,
            url = prompt.url,
            username = cleanUser,
            password = editedPassword,
            updatedAt = System.currentTimeMillis()
        )
        scope.launch(Dispatchers.IO) { repository.saveCredential(entity) }
        pendingCredentialPrompt.value = null
        snackbarMessages.tryEmit(
            if (prompt.existingCredentialId != null) "Updated password for $cleanHost"
            else "Saved login for $cleanHost"
        )
    }

    fun dismissPendingCredential() {
        pendingCredentialPrompt.value = null
    }

    fun autofillCredentialInActiveTab(credential: SavedCredentialEntity) {
        val tab = tabController.currentTab()
        if (tab.isHome) {
            snackbarMessages.tryEmit("Open a login page first to autofill")
            return
        }
        destination.value = BrowserDestination.BROWSER
        webViewCommands.tryEmit(
            WebViewCommand.AutofillLogin(tab.id, credential.username, credential.password)
        )
        snackbarMessages.tryEmit("Filled credentials for ${credential.host}")
    }

    // Document Reader & HTML Preview
    fun openHtmlPreview(title: String = "HTML Preview", html: String? = null, baseUrl: String? = null) {
        if (html != null) {
            htmlPreviewState.value = HtmlPreviewState(
                title = title.ifBlank { "HTML Preview" },
                html = html,
                baseUrl = baseUrl
            )
        }
        destination.value = BrowserDestination.HTML_PREVIEW
    }

    fun updateHtmlPreviewCode(html: String) {
        htmlPreviewState.update { it.copy(html = html) }
    }

    fun openHtmlPreviewFromUri(uri: Uri, nameHint: String? = null) {
        val displayTitle = nameHint?.takeIf { it.isNotBlank() }
            ?: DocumentParser.resolveDisplayName(app, uri, fallback = "preview.html")
        destination.value = BrowserDestination.HTML_PREVIEW
        scope.launch(Dispatchers.IO) {
            runCatching {
                val maxBytes = 2 * 1024 * 1024
                val rawBytes = app.contentResolver.openInputStream(uri)?.use { stream ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (total < maxBytes) {
                        val read = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    out.toByteArray()
                } ?: error("Cannot read HTML file")
                val htmlContent = String(rawBytes, Charsets.UTF_8)
                htmlPreviewState.value = HtmlPreviewState(
                    title = displayTitle,
                    html = htmlContent,
                    baseUrl = null
                )
            }.onFailure { err ->
                snackbarMessages.tryEmit("Failed to open HTML: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    fun openDocumentUri(uri: Uri, mimeType: String? = null, nameHint: String? = null) {
        val displayTitle = nameHint?.takeIf { it.isNotBlank() }
            ?: DocumentParser.resolveDisplayName(app, uri)
        val resolvedHintMime = mimeType?.takeIf { it.isNotBlank() }
            ?: app.contentResolver.getType(uri)
        if (HtmlPreviewUtils.isHtmlDocument(displayTitle, resolvedHintMime)) {
            openHtmlPreviewFromUri(uri, displayTitle)
            return
        }
        documentReaderState.value = DocumentReaderState.Loading(displayTitle)
        destination.value = BrowserDestination.DOCUMENT_READER

        scope.launch(Dispatchers.IO) {
            val resolvedMime = resolvedHintMime ?: "*/*"
            val parsed = DocumentParser.parseUri(
                context = app,
                uri = uri,
                mimeTypeHint = resolvedMime,
                nameHint = displayTitle
            )
            parsed.onSuccess { doc ->
                documentReaderState.value = DocumentReaderState.Ready(
                    document = doc,
                    sourceUri = uri,
                    mimeType = resolvedMime
                )
            }.onFailure { err ->
                documentReaderState.value = DocumentReaderState.Error(
                    title = displayTitle,
                    message = err.localizedMessage ?: "Unsupported or corrupted document",
                    sourceUri = uri,
                    mimeType = resolvedMime
                )
            }
        }
    }

    fun openDocumentReaderEmpty() {
        destination.value = BrowserDestination.DOCUMENT_READER
    }

    fun addCustomAdRule(pattern: String, isWhitelist: Boolean) {
        if (pattern.isBlank()) return
        scope.launch(Dispatchers.IO) { repository.addCustomAdRule(pattern, isWhitelist) }
    }

    fun deleteCustomAdRule(id: Long) {
        scope.launch(Dispatchers.IO) { repository.deleteCustomAdRule(id) }
    }

    fun upsertSiteSetting(setting: SiteSettingEntity) {
        scope.launch(Dispatchers.IO) {
            repository.upsertSiteSetting(setting)
            if (!setting.allowAds) {
                prefsRepo.removeAllowlistHost(setting.host)
            }
            val tab = tabController.currentTab()
            if (!tab.isHome && tab.displayHost.equals(setting.host, ignoreCase = true)) {
                val targetDesktop = setting.desktopMode ?: tab.isDesktopMode
                val targetUrl = rewriteUrlForDesktopMode(tab.url, targetDesktop)
                tabController.updateTab(tab.id) { it.copy(isDesktopMode = targetDesktop, url = targetUrl) }
                webViewCommands.tryEmit(
                    WebViewCommand.ApplyDesktopModeAndReload(tab.id, targetDesktop, targetUrl)
                )
            }
        }
    }

    fun deleteSiteSetting(host: String) {
        scope.launch(Dispatchers.IO) { repository.deleteSiteSetting(host) }
    }

    // Chrome Extensions
    fun installExtensionFromChromeStore(idOrUrl: String) {
        if (installingExtensionId.value != null) return
        val extracted = ChromeExtensionManager.extractChromeExtensionId(idOrUrl) ?: "custom"
        installingExtensionId.value = extracted
        scope.launch {
            val result = ChromeExtensionManager.installFromChromeWebStore(app, idOrUrl)
            result.onSuccess { entity ->
                launch(Dispatchers.IO) { repository.upsertExtension(entity) }
                snackbarMessages.tryEmit("Installed extension: ${entity.name}")
                val tab = tabController.currentTab()
                if (!tab.isHome) webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
            }.onFailure { err ->
                snackbarMessages.tryEmit("Extension install failed: ${err.localizedMessage ?: "Network error"}")
            }
            installingExtensionId.value = null
        }
    }

    fun installExtensionFromLocalUri(uri: Uri) {
        if (installingExtensionId.value != null) return
        installingExtensionId.value = "local"
        scope.launch {
            val result = ChromeExtensionManager.installFromLocalUri(app, uri)
            result.onSuccess { entity ->
                launch(Dispatchers.IO) { repository.upsertExtension(entity) }
                snackbarMessages.tryEmit("Installed extension: ${entity.name}")
                val tab = tabController.currentTab()
                if (!tab.isHome) webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
            }.onFailure { err ->
                snackbarMessages.tryEmit("Invalid extension package: ${err.localizedMessage ?: "Error"}")
            }
            installingExtensionId.value = null
        }
    }

    fun installExtensionFromCrxUrl(packageUrl: String) {
        if (installingExtensionId.value != null) return
        installingExtensionId.value = ChromeExtensionManager.extractChromeExtensionId(packageUrl) ?: "crx"
        scope.launch {
            val result = ChromeExtensionManager.installFromDirectPackageUrl(app, packageUrl)
            result.onSuccess { entity ->
                launch(Dispatchers.IO) { repository.upsertExtension(entity) }
                snackbarMessages.tryEmit("Installed extension: ${entity.name}")
                val tab = tabController.currentTab()
                if (!tab.isHome) webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
            }.onFailure { err ->
                snackbarMessages.tryEmit("CRX install failed: ${err.localizedMessage ?: "Error"}")
            }
            installingExtensionId.value = null
        }
    }

    fun setExtensionEnabled(id: String, enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            repository.setExtensionEnabled(id, enabled)
            val tab = tabController.currentTab()
            if (!tab.isHome) webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun uninstallExtension(ext: ExtensionEntity) {
        scope.launch(Dispatchers.IO) {
            ChromeExtensionManager.uninstallExtensionFiles(ext.installDir)
            repository.deleteExtension(ext.id)
            snackbarMessages.tryEmit("Removed ${ext.name}")
        }
    }

    fun sendExtensionMessageToActiveTab(extId: String, messageJson: String) {
        val tab = tabController.currentTab()
        if (!tab.isHome) {
            webViewCommands.tryEmit(
                WebViewCommand.DispatchExtensionMessage(tab.id, extId, messageJson)
            )
        }
    }

    // Find in page
    fun findInPage(query: String) {
        webViewCommands.tryEmit(WebViewCommand.FindInPage(tabController.currentTab().id, query))
    }

    fun findNext(forward: Boolean) {
        webViewCommands.tryEmit(WebViewCommand.FindNext(tabController.currentTab().id, forward))
    }

    fun clearFindInPage() {
        findMatchCounts.value = 0 to 0
        webViewCommands.tryEmit(WebViewCommand.ClearFind(tabController.currentTab().id))
    }

    fun onFindMatchesUpdated(activeOrdinal: Int, total: Int) {
        findMatchCounts.value = (if (total > 0) activeOrdinal + 1 else 0) to total
    }
}
