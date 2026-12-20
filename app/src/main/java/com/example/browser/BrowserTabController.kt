package com.example.browser

import android.graphics.Bitmap
import android.net.Uri
import com.example.adblock.BlockedRequestLog
import com.example.data.BrowserRepository
import com.example.data.local.SiteSettingEntity
import com.example.data.local.TabEntity
import com.example.data.prefs.BrowserPreferencesRepository
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.DnsProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class BrowserTabController(
    private val scope: CoroutineScope,
    private val repository: BrowserRepository,
    private val prefsRepo: BrowserPreferencesRepository,
    private val settings: StateFlow<BrowserSettings>,
    private val siteSettings: StateFlow<List<SiteSettingEntity>>,
    private val tabs: MutableStateFlow<List<BrowserTab>>,
    private val activeTabId: MutableStateFlow<String>,
    private val destination: MutableStateFlow<BrowserDestination>,
    private val snackbarMessages: MutableSharedFlow<String>,
    private val tabClosedEvents: MutableSharedFlow<String>,
    private val canReopenClosedTab: MutableStateFlow<Boolean>,
    private val webViewCommands: MutableSharedFlow<WebViewCommand>,
    private val loginFormTabIds: MutableStateFlow<Set<String>>,
    private val initialBlankTabId: String
) {
    private val recentlyClosedTabs = ArrayDeque<BrowserTab>()
    @Volatile
    private var preferHomeOnColdLaunch = false
    private var lastRecordedHistoryUrl: Pair<String, String>? = null

    fun openHomeTabOnLaunch() {
        preferHomeOnColdLaunch = true
        destination.value = BrowserDestination.BROWSER
        val current = tabs.value
        val existingHome = current.firstOrNull { it.isHome && !it.isIncognito }
            ?: current.firstOrNull { it.isHome }
        if (existingHome != null) {
            activeTabId.value = existingHome.id
        } else {
            val freshHome = BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
            tabs.update { it + freshHome }
            activeTabId.value = freshHome.id
        }
    }

    fun restoreTabs() {
        scope.launch(Dispatchers.IO) {
            val loadedSettings = prefsRepo.settingsFlow.first()
            DohTunnelProxy.syncWithWebView(loadedSettings.dnsProvider, loadedSettings.customDnsUrl)
            updateTab(initialBlankTabId) { tab ->
                if (tab.isHome && !tab.isLoading) {
                    tab.copy(isDesktopMode = loadedSettings.desktopModeDefault)
                } else {
                    tab
                }
            }

            val saved = repository.loadSavedTabs()
            if (saved.isNotEmpty()) {
                val restored = saved.map {
                    val isHomeTab = it.url == HOME_URL || it.url.isBlank()
                    BrowserTab(
                        id = it.id,
                        url = it.url,
                        title = it.title,
                        isDesktopMode = if (isHomeTab) loadedSettings.desktopModeDefault else it.isDesktopMode,
                        lastAccessedAt = it.lastAccessedAt
                    )
                }
                val current = tabs.value
                val startupAddedTabs = current.filter { tab ->
                    tab.id != initialBlankTabId || !tab.isHome || tab.isLoading
                }
                if (preferHomeOnColdLaunch && startupAddedTabs.isEmpty()) {
                    val savedHome = restored
                        .filter { it.isHome }
                        .maxByOrNull { it.lastAccessedAt }
                    if (savedHome != null) {
                        tabs.value = restored
                        activeTabId.value = savedHome.id
                    } else {
                        val initialHome = current.firstOrNull { it.id == initialBlankTabId && it.isHome }
                            ?: BrowserTab(isDesktopMode = loadedSettings.desktopModeDefault)
                        tabs.value = (restored + initialHome).distinctBy { it.id }
                        activeTabId.value = initialHome.id
                    }
                } else {
                    val merged = (restored + startupAddedTabs).distinctBy { it.id }
                    tabs.value = merged
                    if (startupAddedTabs.isEmpty()) {
                        activeTabId.value = restored.maxByOrNull { it.lastAccessedAt }?.id
                            ?: restored.first().id
                    }
                }
            }
        }
    }

    fun persistTabs() {
        val snapshot = tabs.value
            .filterNot { it.isIncognito }
            .mapIndexed { idx, tab ->
                TabEntity(
                    id = tab.id,
                    url = tab.url,
                    title = tab.title,
                    sortOrder = idx,
                    isDesktopMode = tab.isDesktopMode,
                    lastAccessedAt = tab.lastAccessedAt
                )
            }
        scope.launch(Dispatchers.IO) {
            repository.saveTabs(snapshot)
        }
    }

    fun currentTab(): BrowserTab {
        val list = tabs.value
        return list.firstOrNull { it.id == activeTabId.value } ?: list.first()
    }

    fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        tabs.update { list -> list.map { if (it.id == tabId) transform(it) else it } }
    }

    fun submitOmniboxInput(rawInput: String) {
        val rawResolved = resolveInputToUrl(rawInput, settings.value.searchEngine)
        val tab = currentTab()
        val effectiveDesktop = effectiveDesktopModeFor(rawResolved, tab.isDesktopMode)
        val resolved = rewriteUrlForDesktopMode(rawResolved, effectiveDesktop)
        updateTab(tab.id) {
            it.copy(
                url = resolved,
                title = if (resolved == HOME_URL) "New Tab" else it.title,
                isDesktopMode = effectiveDesktop,
                isLoading = resolved != HOME_URL,
                progress = if (resolved == HOME_URL) 0 else 10,
                hasRenderCrash = false,
                webError = null,
                isElementPickerActive = false,
                blockedCount = 0,
                blockedLogs = emptyList(),
                capturedResources = emptyList(),
                lastAccessedAt = System.currentTimeMillis()
            )
        }
        if (resolved != HOME_URL) {
            webViewCommands.tryEmit(WebViewCommand.ApplyDesktopModeAndReload(tab.id, effectiveDesktop, resolved))
        }
        persistTabs()
    }

    fun openUrlInNewTab(url: String, incognito: Boolean = false, switchToTab: Boolean = true) {
        val rawResolved = if (url == HOME_URL) HOME_URL else resolveInputToUrl(url, settings.value.searchEngine)
        val effectiveDesktop = effectiveDesktopModeFor(rawResolved, settings.value.desktopModeDefault)
        val resolved = rewriteUrlForDesktopMode(rawResolved, effectiveDesktop)
        val newTab = BrowserTab(
            url = resolved,
            title = if (resolved == HOME_URL) if (incognito) "Private Tab" else "New Tab" else resolved,
            isIncognito = incognito,
            isDesktopMode = effectiveDesktop,
            isLoading = resolved != HOME_URL,
            progress = if (resolved == HOME_URL) 0 else 10
        )
        tabs.update { it + newTab }
        if (switchToTab) {
            activeTabId.value = newTab.id
            destination.value = BrowserDestination.BROWSER
        }
        if (resolved != HOME_URL) {
            webViewCommands.tryEmit(WebViewCommand.LoadUrl(newTab.id, resolved))
        }
        persistTabs()
    }

    fun openBypassedUrlInTab(tabId: String, url: String) {
        val rawResolved = resolveInputToUrl(url, settings.value.searchEngine)
        val existingTab = tabs.value.firstOrNull { it.id == tabId } ?: return
        val effectiveDesktop = effectiveDesktopModeFor(rawResolved, existingTab.isDesktopMode)
        val resolved = rewriteUrlForDesktopMode(rawResolved, effectiveDesktop)
        updateTab(tabId) {
            it.copy(
                url = resolved,
                title = if (resolved == HOME_URL) "New Tab" else it.title,
                isDesktopMode = effectiveDesktop,
                isLoading = resolved != HOME_URL,
                progress = if (resolved == HOME_URL) 0 else 10,
                hasRenderCrash = false,
                webError = null,
                isElementPickerActive = false,
                lastAccessedAt = System.currentTimeMillis()
            )
        }
        if (resolved != HOME_URL) {
            webViewCommands.tryEmit(WebViewCommand.LoadUrlBypassHiddenGuard(tabId, resolved))
        }
        persistTabs()
    }

    fun cloneCurrentTab() {
        val cur = currentTab()
        val cloned = BrowserTab(
            url = cur.url,
            title = cur.title,
            isIncognito = cur.isIncognito,
            isDesktopMode = cur.isDesktopMode,
            isLoading = !cur.isHome,
            progress = if (cur.isHome) 0 else 10
        )
        tabs.update { it + cloned }
        activeTabId.value = cloned.id
        if (!cloned.isHome) {
            webViewCommands.tryEmit(WebViewCommand.LoadUrl(cloned.id, cloned.url))
        }
        persistTabs()
        snackbarMessages.tryEmit("Cloned tab")
    }

    fun openLinksInNewTabs(urls: List<String>) {
        if (urls.isEmpty()) {
            snackbarMessages.tryEmit("No HTTP/HTTPS links found in clipboard")
            return
        }
        val capped = urls.distinct().take(10)
        val newTabs = capped.map { rawUrl ->
            val effectiveDesktop = effectiveDesktopModeFor(rawUrl, settings.value.desktopModeDefault)
            val resolved = rewriteUrlForDesktopMode(rawUrl, effectiveDesktop)
            BrowserTab(
                url = resolved,
                title = resolved,
                isDesktopMode = effectiveDesktop,
                isLoading = true,
                progress = 10
            )
        }
        tabs.update { it + newTabs }
        activeTabId.value = newTabs.last().id
        newTabs.forEach { webViewCommands.tryEmit(WebViewCommand.LoadUrl(it.id, it.url)) }
        persistTabs()
        snackbarMessages.tryEmit("Opened ${newTabs.size} tab(s) from clipboard")
    }

    private fun effectiveDesktopModeFor(url: String, fallbackDesktopMode: Boolean): Boolean {
        if (url == HOME_URL || url.isBlank()) return fallbackDesktopMode
        val host = runCatching { Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull()
        val override = host?.let { h ->
            siteSettings.value.firstOrNull { it.host.equals(h, ignoreCase = true) }
        }
        return override?.desktopMode ?: fallbackDesktopMode
    }

    fun selectTab(tabId: String) {
        if (tabs.value.any { it.id == tabId }) {
            activeTabId.value = tabId
            updateTab(tabId) { it.copy(lastAccessedAt = System.currentTimeMillis()) }
            destination.value = BrowserDestination.BROWSER
            persistTabs()
        }
    }

    fun moveTab(tabId: String, targetIndex: Int) {
        val current = tabs.value
        val updated = moveTabInList(current, tabId, targetIndex)
        if (updated !== current && updated != current) {
            tabs.value = updated
            persistTabs()
        }
    }

    fun closeTab(tabId: String) {
        val currentList = tabs.value
        val targetIndex = currentList.indexOfFirst { it.id == tabId }
        if (targetIndex == -1) return

        val closedTab = currentList[targetIndex]
        if (!closedTab.isHome && !closedTab.isIncognito) {
            if (recentlyClosedTabs.size >= 10) {
                recentlyClosedTabs.removeFirst()
            }
            recentlyClosedTabs.addLast(closedTab.copy(favicon = null, isLoading = false, progress = 0))
            canReopenClosedTab.value = true
            tabClosedEvents.tryEmit(closedTab.title.ifBlank { closedTab.displayHost })
        }

        loginFormTabIds.update { it - tabId }
        webViewCommands.tryEmit(WebViewCommand.DestroyTab(tabId))
        val remaining = currentList.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fresh = BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
            tabs.value = listOf(fresh)
            activeTabId.value = fresh.id
        } else {
            tabs.value = remaining
            if (activeTabId.value == tabId) {
                val nextIndex = (targetIndex - 1).coerceIn(0, remaining.lastIndex)
                activeTabId.value = remaining[nextIndex].id
            }
        }
        persistTabs()
    }

    fun reopenLastClosedTab() {
        val restored = recentlyClosedTabs.removeLastOrNull() ?: run {
            canReopenClosedTab.value = false
            return
        }
        canReopenClosedTab.value = recentlyClosedTabs.isNotEmpty()
        val reopened = restored.copy(
            isLoading = !restored.isHome,
            progress = if (restored.isHome) 0 else 10,
            lastAccessedAt = System.currentTimeMillis()
        )
        tabs.update { it + reopened }
        activeTabId.value = reopened.id
        destination.value = BrowserDestination.BROWSER
        if (!reopened.isHome) {
            webViewCommands.tryEmit(WebViewCommand.LoadUrl(reopened.id, reopened.url))
        }
        persistTabs()
    }

    fun closeAllTabs(incognitoOnly: Boolean = false) {
        val toDestroy = if (incognitoOnly) tabs.value.filter { it.isIncognito } else tabs.value
        loginFormTabIds.update { it - toDestroy.map { tab -> tab.id }.toSet() }
        toDestroy.forEach { webViewCommands.tryEmit(WebViewCommand.DestroyTab(it.id)) }

        val remaining = if (incognitoOnly) tabs.value.filterNot { it.isIncognito } else emptyList()
        if (remaining.isEmpty()) {
            val fresh = BrowserTab(isDesktopMode = settings.value.desktopModeDefault)
            tabs.value = listOf(fresh)
            activeTabId.value = fresh.id
        } else {
            tabs.value = remaining
            if (remaining.none { it.id == activeTabId.value }) {
                activeTabId.value = remaining.last().id
            }
        }
        persistTabs()
    }

    fun goHome() {
        val tab = currentTab()
        loginFormTabIds.update { it - tab.id }
        webViewCommands.tryEmit(WebViewCommand.DestroyTab(tab.id))
        updateTab(tab.id) {
            it.copy(
                url = HOME_URL,
                title = if (it.isIncognito) "Private Tab" else "New Tab",
                isDesktopMode = settings.value.desktopModeDefault,
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                hasRenderCrash = false,
                webError = null,
                isElementPickerActive = false,
                blockedCount = 0,
                blockedLogs = emptyList(),
                capturedResources = emptyList()
            )
        }
        persistTabs()
    }

    fun goBack() {
        val tab = currentTab()
        if (tab.canGoBack) webViewCommands.tryEmit(WebViewCommand.GoBack(tab.id))
    }

    fun goForward() {
        val tab = currentTab()
        if (tab.canGoForward) webViewCommands.tryEmit(WebViewCommand.GoForward(tab.id))
    }

    fun reloadOrStop() {
        val tab = currentTab()
        if (tab.isHome) return
        if (tab.hasRenderCrash || tab.webError != null) {
            val targetUrl = tab.webError?.failingUrl?.takeIf { it.isNotBlank() } ?: tab.url
            updateTab(tab.id) {
                it.copy(hasRenderCrash = false, webError = null, isLoading = true, progress = 10)
            }
            webViewCommands.tryEmit(WebViewCommand.LoadUrlBypassHiddenGuard(tab.id, targetUrl))
            return
        }
        if (tab.isLoading) {
            webViewCommands.tryEmit(WebViewCommand.StopLoading(tab.id))
        } else {
            webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun reloadPage() {
        val tab = currentTab()
        if (tab.isHome) return
        if (tab.hasRenderCrash || tab.webError != null) {
            val targetUrl = tab.webError?.failingUrl?.takeIf { it.isNotBlank() } ?: tab.url
            updateTab(tab.id) {
                it.copy(hasRenderCrash = false, webError = null, isLoading = true, progress = 15)
            }
            webViewCommands.tryEmit(WebViewCommand.LoadUrlBypassHiddenGuard(tab.id, targetUrl))
        } else {
            updateTab(tab.id) { it.copy(webError = null, isLoading = true, progress = 15) }
            webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun toggleDesktopModeForActiveTab() {
        val tab = currentTab()
        val baseUrl = tab.webError?.failingUrl?.takeIf { it.isNotBlank() } ?: tab.url
        val cleanHost = tab.displayHost.lowercase().removePrefix("www.")
        val existingOverride = if (tab.isHome) null else {
            siteSettings.value.firstOrNull { it.host.equals(cleanHost, ignoreCase = true) }
        }
        val currentEffective = existingOverride?.desktopMode ?: tab.isDesktopMode
        val next = !currentEffective
        val nextUrl = if (tab.isHome) tab.url else rewriteUrlForDesktopMode(baseUrl, next)

        updateTab(tab.id) {
            it.copy(
                isDesktopMode = next,
                url = nextUrl,
                webError = null,
                isLoading = !tab.isHome,
                progress = if (tab.isHome) 0 else 15
            )
        }
        if (!tab.isHome) {
            if (existingOverride?.desktopMode != null) {
                scope.launch(Dispatchers.IO) {
                    repository.upsertSiteSetting(
                        existingOverride.copy(desktopMode = next, updatedAt = System.currentTimeMillis())
                    )
                }
            }
            webViewCommands.tryEmit(
                WebViewCommand.ApplyDesktopModeAndReload(tab.id, next, nextUrl)
            )
        }
        persistTabs()
        snackbarMessages.tryEmit(if (next) "Desktop Mode enabled" else "Mobile Mode enabled")
    }

    fun toggleMuteForActiveTab() {
        val tab = currentTab()
        val next = !tab.isMuted
        updateTab(tab.id) { it.copy(isMuted = next) }
        if (!tab.isHome) {
            webViewCommands.tryEmit(WebViewCommand.SetTabMuted(tab.id, next))
        }
        snackbarMessages.tryEmit(if (next) "Muted audio for ${tab.displayHost}" else "Unmuted ${tab.displayHost}")
    }

    fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {
        loginFormTabIds.update { it - tabId }
        updateTab(tabId) {
            val urlChanged = it.url != url
            it.copy(
                url = url,
                isLoading = true,
                progress = 15,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                webError = null,
                isElementPickerActive = false,
                blockedCount = if (urlChanged) 0 else it.blockedCount,
                blockedLogs = if (urlChanged) emptyList() else it.blockedLogs,
                capturedResources = if (urlChanged) emptyList() else it.capturedResources,
                lastAccessedAt = System.currentTimeMillis()
            )
        }
    }

    fun onPageLoadError(tabId: String, error: WebLoadError) {
        updateTab(tabId) {
            it.copy(
                isLoading = false,
                progress = 0,
                webError = error
            )
        }
    }

    fun retryWithCloudflareDoh(tabId: String) {
        val tab = tabs.value.firstOrNull { it.id == tabId } ?: return
        val targetUrl = tab.webError?.failingUrl?.takeIf { it.isNotBlank() } ?: tab.url
        val host = runCatching { Uri.parse(targetUrl).host }.getOrNull() ?: tab.displayHost
        DohHttpTransport.enableFallbackForHost(host)
        val currentSettings = settings.value
        DohTunnelProxy.syncWithWebView(
            if (currentSettings.dnsProvider == DnsProvider.SYSTEM) DnsProvider.CLOUDFLARE else currentSettings.dnsProvider,
            currentSettings.customDnsUrl
        )
        updateTab(tabId) {
            it.copy(
                hasRenderCrash = false,
                webError = null,
                isLoading = true,
                progress = 15
            )
        }
        if (targetUrl.isNotBlank() && targetUrl != HOME_URL) {
            webViewCommands.tryEmit(WebViewCommand.LoadUrlBypassHiddenGuard(tabId, targetUrl))
        } else {
            webViewCommands.tryEmit(WebViewCommand.Reload(tabId))
        }
        snackbarMessages.tryEmit("Retrying via 1.1.1.1 DNS (IPv4)...")
    }

    fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
        val safeTitle = title?.takeIf { it.isNotBlank() } ?: url
        updateTab(tabId) {
            it.copy(
                url = url,
                title = safeTitle,
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
        persistTabs()

        val tab = tabs.value.firstOrNull { it.id == tabId }
        if (tab != null && tab.webError == null && !tab.isIncognito && !url.startsWith("aa://") && !url.startsWith("file://")) {
            val pair = url to safeTitle
            if (lastRecordedHistoryUrl != pair) {
                lastRecordedHistoryUrl = pair
                scope.launch(Dispatchers.IO) {
                    repository.recordHistory(url, safeTitle)
                }
            }
        }
    }

    fun onProgressChanged(tabId: String, progress: Int) {
        updateTab(tabId) { it.copy(progress = progress, isLoading = progress in 1..99) }
    }

    fun onReceivedTitle(tabId: String, title: String) {
        if (title.isBlank()) return
        updateTab(tabId) { it.copy(title = title) }
    }

    fun onReceivedIcon(tabId: String, icon: Bitmap?) {
        if (icon == null) return
        updateTab(tabId) { it.copy(favicon = icon) }
    }

    fun onNavigationStateChanged(tabId: String, canGoBack: Boolean, canGoForward: Boolean) {
        updateTab(tabId) { it.copy(canGoBack = canGoBack, canGoForward = canGoForward) }
    }

    fun onRequestBlocked(tabId: String, log: BlockedRequestLog) {
        updateTab(tabId) { tab ->
            val updatedLogs = (listOf(log) + tab.blockedLogs).take(40)
            tab.copy(blockedCount = tab.blockedCount + 1, blockedLogs = updatedLogs)
        }
        scope.launch(Dispatchers.IO) {
            prefsRepo.incrementBlockedCount(1L)
        }
    }

    fun onResourceCaptured(tabId: String, resource: CapturedResource) {
        updateTab(tabId) { tab ->
            if (tab.capturedResources.any { it.url == resource.url }) tab
            else tab.copy(capturedResources = (listOf(resource) + tab.capturedResources).take(140))
        }
    }

    fun onBulkMediaDiscovered(tabId: String, mediaUrls: List<CapturedResource>) {
        if (mediaUrls.isEmpty()) return
        updateTab(tabId) { tab ->
            val existingUrls = tab.capturedResources.map { it.url }.toHashSet()
            val fresh = mediaUrls.filterNot { existingUrls.contains(it.url) }
            if (fresh.isEmpty()) tab
            else tab.copy(capturedResources = (fresh + tab.capturedResources).take(160))
        }
    }

    fun recoverFromRendererCrash(tabId: String) {
        updateTab(tabId) {
            it.copy(isLoading = false, progress = 0, webError = null, hasRenderCrash = true)
        }
    }
}
