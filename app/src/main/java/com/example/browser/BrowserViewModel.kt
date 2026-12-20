package com.example.browser

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AABrowseApplication
import com.example.adblock.BlockedRequestLog
import com.example.audio.AudioDspStatus
import com.example.audio.AudioEffectConfig
import com.example.audio.EqBandCount
import com.example.audio.EqPreset
import com.example.audio.ReverbRoom
import com.example.audio.StudioAudioTester
import com.example.audio.SurroundSpeaker
import com.example.data.local.BookmarkEntity
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.DownloadEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.SavedPageEntity
import com.example.data.local.ShortcutEntity
import com.example.data.local.SiteSettingEntity
import com.example.data.local.UserscriptEntity
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.DnsProvider
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.TextStyleOption
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.WallpaperStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AABrowseApplication
    private val repository = app.browserRepository
    private val prefsRepo = app.preferencesRepository
    val adBlockEngine = app.adBlockEngine
    val ttsManager = BrowserTtsManager(application) { sessionId ->
        app.audioEffectManager.attachAudioSession(sessionId)
    }
    private val studioAudioTester = StudioAudioTester(
        context = application,
        audioEffectManager = app.audioEffectManager,
        scope = viewModelScope
    )
    val isStudioSoundTestPlaying: StateFlow<Boolean> = studioAudioTester.isPlaying
    val audioDspStatus: StateFlow<AudioDspStatus> = app.audioEffectManager.status

    val settings: StateFlow<BrowserSettings> = prefsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BrowserSettings()
    )

    private val _liveEqOverlay = MutableStateFlow<AudioEffectConfig?>(null)

    val audioEffectConfig: StateFlow<AudioEffectConfig> = combine(
        settings,
        _liveEqOverlay
    ) { currentSettings, overlay ->
        overlay ?: currentSettings.audioEffectConfig
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AudioEffectConfig(enabled = true)
    )

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarksFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val history: StateFlow<List<HistoryEntity>> = repository.historyFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val downloads: StateFlow<List<DownloadEntity>> = repository.downloadsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val shortcuts: StateFlow<List<ShortcutEntity>> = repository.shortcutsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val savedPages: StateFlow<List<SavedPageEntity>> = repository.savedPagesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val userscripts: StateFlow<List<UserscriptEntity>> = repository.userscriptsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val credentials: StateFlow<List<SavedCredentialEntity>> = repository.credentialsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val customAdRules: StateFlow<List<CustomAdRuleEntity>> = repository.customAdRulesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val siteSettings: StateFlow<List<SiteSettingEntity>> = repository.siteSettingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val cosmeticRules: StateFlow<List<CosmeticRuleEntity>> = repository.cosmeticRulesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val extensions: StateFlow<List<ExtensionEntity>> = repository.extensionsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val _installingExtensionId = MutableStateFlow<String?>(null)
    val installingExtensionId: StateFlow<String?> = _installingExtensionId.asStateFlow()

    private val _tabs = MutableStateFlow(listOf(BrowserTab()))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(_tabs.value.first().id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _destination = MutableStateFlow(BrowserDestination.BROWSER)
    val destination: StateFlow<BrowserDestination> = _destination.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val _tabClosedEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val tabClosedEvents: SharedFlow<String> = _tabClosedEvents.asSharedFlow()

    private val _canReopenClosedTab = MutableStateFlow(false)
    val canReopenClosedTab: StateFlow<Boolean> = _canReopenClosedTab.asStateFlow()

    private val _webViewCommands = MutableSharedFlow<WebViewCommand>(extraBufferCapacity = 32)
    val webViewCommands: SharedFlow<WebViewCommand> = _webViewCommands.asSharedFlow()

    private val _findMatchCounts = MutableStateFlow(0 to 0)
    val findMatchCounts: StateFlow<Pair<Int, Int>> = _findMatchCounts.asStateFlow()

    private val _pageSource = MutableStateFlow<PageSourceData?>(null)
    val pageSource: StateFlow<PageSourceData?> = _pageSource.asStateFlow()

    private val _readerArticle = MutableStateFlow<ReaderArticle?>(null)
    val readerArticle: StateFlow<ReaderArticle?> = _readerArticle.asStateFlow()

    private val _documentReaderState = MutableStateFlow<DocumentReaderState>(DocumentReaderState.Idle)
    val documentReaderState: StateFlow<DocumentReaderState> = _documentReaderState.asStateFlow()

    private val _htmlPreviewState = MutableStateFlow(HtmlPreviewState())
    val htmlPreviewState: StateFlow<HtmlPreviewState> = _htmlPreviewState.asStateFlow()

    private val _pendingCredentialPrompt = MutableStateFlow<PendingCredentialPrompt?>(null)
    val pendingCredentialPrompt: StateFlow<PendingCredentialPrompt?> = _pendingCredentialPrompt.asStateFlow()

    private val _loginFormTabIds = MutableStateFlow<Set<String>>(emptySet())
    val loginFormTabIds: StateFlow<Set<String>> = _loginFormTabIds.asStateFlow()

    private val _pendingImportReview = MutableStateFlow<PendingImportReview?>(null)
    val pendingImportReview: StateFlow<PendingImportReview?> = _pendingImportReview.asStateFlow()

    private val _isBackupBusy = MutableStateFlow(false)
    val isBackupBusy: StateFlow<Boolean> = _isBackupBusy.asStateFlow()

    private val tabController = BrowserTabController(
        scope = viewModelScope,
        repository = repository,
        prefsRepo = prefsRepo,
        settings = settings,
        siteSettings = siteSettings,
        tabs = _tabs,
        activeTabId = _activeTabId,
        destination = _destination,
        snackbarMessages = _snackbarMessages,
        tabClosedEvents = _tabClosedEvents,
        canReopenClosedTab = _canReopenClosedTab,
        webViewCommands = _webViewCommands,
        loginFormTabIds = _loginFormTabIds,
        initialBlankTabId = _tabs.value.first().id
    )

    private val dataController = BrowserDataController(
        app = app,
        scope = viewModelScope,
        repository = repository,
        prefsRepo = prefsRepo,
        ttsManager = ttsManager,
        tabController = tabController,
        settings = settings,
        bookmarks = bookmarks,
        credentials = credentials,
        tabs = _tabs,
        destination = _destination,
        snackbarMessages = _snackbarMessages,
        webViewCommands = _webViewCommands,
        findMatchCounts = _findMatchCounts,
        pageSource = _pageSource,
        readerArticle = _readerArticle,
        documentReaderState = _documentReaderState,
        htmlPreviewState = _htmlPreviewState,
        pendingCredentialPrompt = _pendingCredentialPrompt,
        loginFormTabIds = _loginFormTabIds,
        installingExtensionId = _installingExtensionId
    )

    private val downloadController = BrowserDownloadController(
        app = app,
        scope = viewModelScope,
        repository = repository,
        downloads = downloads,
        snackbarMessages = _snackbarMessages,
        dataController = dataController
    )

    private val audioAndSettingsController = BrowserAudioAndSettingsController(
        app = app,
        scope = viewModelScope,
        repository = repository,
        prefsRepo = prefsRepo,
        tabController = tabController,
        settings = settings,
        siteSettings = siteSettings,
        tabs = _tabs,
        activeTabId = _activeTabId,
        liveEqOverlay = _liveEqOverlay,
        snackbarMessages = _snackbarMessages,
        webViewCommands = _webViewCommands
    )

    private val backupController = BrowserBackupController(
        app = app,
        scope = viewModelScope,
        repository = repository,
        prefsRepo = prefsRepo,
        audioAndSettingsController = audioAndSettingsController,
        liveEqOverlay = _liveEqOverlay,
        pendingImportReview = _pendingImportReview,
        isBackupBusy = _isBackupBusy,
        snackbarMessages = _snackbarMessages
    )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repository.pauseInterruptedInAppDownloads()
        }
        viewModelScope.launch {
            audioEffectConfig.collect { cfg ->
                studioAudioTester.updateConfig(cfg)
            }
        }
        tabController.restoreTabs()
        ensureDefaultSpeedDialsSeeded()
        downloadController.startDownloadPollingIfNeeded()
        downloadController.observeDownloadsForPolling()
    }

    private fun ensureDefaultSpeedDialsSeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            val currentSettings = prefsRepo.settingsFlow.first()
            if (!currentSettings.speedDialSeeded) {
                repository.seedDefaultSpeedDialsIfEmpty()
                prefsRepo.setSpeedDialSeeded(true)
            }
        }
    }

    override fun onCleared() {
        studioAudioTester.stop()
        audioAndSettingsController.cancelEqPersistOnClear()
        ttsManager.shutdown()
        super.onCleared()
    }

    fun currentTab(): BrowserTab = tabController.currentTab()
    fun navigateTo(destination: BrowserDestination) { _destination.value = destination }
    fun openHomeTabOnLaunch() = tabController.openHomeTabOnLaunch()
    fun submitOmniboxInput(rawInput: String) = tabController.submitOmniboxInput(rawInput)
    fun openUrlInNewTab(url: String, incognito: Boolean = false, switchToTab: Boolean = true) =
        tabController.openUrlInNewTab(url, incognito, switchToTab)
    fun openBypassedUrlInTab(tabId: String, url: String) = tabController.openBypassedUrlInTab(tabId, url)
    fun cloneCurrentTab() = tabController.cloneCurrentTab()
    fun openLinksInNewTabs(urls: List<String>) = tabController.openLinksInNewTabs(urls)
    fun selectTab(tabId: String) = tabController.selectTab(tabId)
    fun moveTab(tabId: String, targetIndex: Int) = tabController.moveTab(tabId, targetIndex)
    fun closeTab(tabId: String) = tabController.closeTab(tabId)
    fun reopenLastClosedTab() = tabController.reopenLastClosedTab()
    fun closeAllTabs(incognitoOnly: Boolean = false) = tabController.closeAllTabs(incognitoOnly)
    fun goHome() = tabController.goHome()
    fun goBack() = tabController.goBack()
    fun goForward() = tabController.goForward()
    fun reloadOrStop() = tabController.reloadOrStop()
    fun reloadPage() = tabController.reloadPage()
    fun toggleDesktopModeForActiveTab() = tabController.toggleDesktopModeForActiveTab()
    fun toggleMuteForActiveTab() = tabController.toggleMuteForActiveTab()
    fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) =
        tabController.onPageStarted(tabId, url, canGoBack, canGoForward)
    fun onPageLoadError(tabId: String, error: WebLoadError) = tabController.onPageLoadError(tabId, error)
    fun retryWithCloudflareDoh(tabId: String) = tabController.retryWithCloudflareDoh(tabId)
    fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) =
        tabController.onPageFinished(tabId, url, title, canGoBack, canGoForward)
    fun onProgressChanged(tabId: String, progress: Int) = tabController.onProgressChanged(tabId, progress)
    fun onReceivedTitle(tabId: String, title: String) = tabController.onReceivedTitle(tabId, title)
    fun onReceivedIcon(tabId: String, icon: Bitmap?) = tabController.onReceivedIcon(tabId, icon)
    fun onNavigationStateChanged(tabId: String, canGoBack: Boolean, canGoForward: Boolean) =
        tabController.onNavigationStateChanged(tabId, canGoBack, canGoForward)
    fun onRequestBlocked(tabId: String, log: BlockedRequestLog) = tabController.onRequestBlocked(tabId, log)
    fun onResourceCaptured(tabId: String, resource: CapturedResource) = tabController.onResourceCaptured(tabId, resource)
    fun onBulkMediaDiscovered(tabId: String, mediaUrls: List<CapturedResource>) =
        tabController.onBulkMediaDiscovered(tabId, mediaUrls)
    fun recoverFromRendererCrash(tabId: String) = tabController.recoverFromRendererCrash(tabId)

    fun toggleBookmarkForCurrentTab() = dataController.toggleBookmarkForCurrentTab()
    fun bookmarkAllOpenTabs() = dataController.bookmarkAllOpenTabs()
    fun addCurrentTabToShortcuts() = dataController.addCurrentTabToShortcuts()
    fun addCustomShortcut(title: String, rawUrl: String, parentFolderId: Long? = null, colorArgb: Long = 0L) =
        dataController.addCustomShortcut(title, rawUrl, parentFolderId, colorArgb)
    fun createSpeedDialFolder(title: String, colorArgb: Long = 0L) =
        dataController.createSpeedDialFolder(title, colorArgb)
    fun updateShortcutItem(item: ShortcutEntity, newTitle: String, newRawUrl: String, newParentFolderId: Long?, newColorArgb: Long) =
        dataController.updateShortcutItem(item, newTitle, newRawUrl, newParentFolderId, newColorArgb)
    fun moveShortcutOrder(itemId: Long, delta: Int) = dataController.moveShortcutOrder(itemId, delta)
    fun reorderTopLevelShortcuts(orderedIds: List<Long>) = dataController.reorderTopLevelShortcuts(orderedIds)
    fun resetDefaultSpeedDials() = dataController.resetDefaultSpeedDials()
    fun deleteShortcut(id: Long) = dataController.deleteShortcut(id)
    fun deleteBookmark(id: Long) = dataController.deleteBookmark(id)
    fun deleteHistoryItem(id: Long) = dataController.deleteHistoryItem(id)
    fun clearHistory() = dataController.clearHistory()
    fun requestPageSource() = dataController.requestPageSource()
    fun onPageSourceExtracted(tabId: String, html: String) = dataController.onPageSourceExtracted(tabId, html)
    fun requestReaderMode() = dataController.requestReaderMode()
    fun onReaderArticleExtracted(article: ReaderArticle) = dataController.onReaderArticleExtracted(article)
    fun requestReadAloud() = dataController.requestReadAloud()
    fun onTextExtractedForTts(title: String, text: String) = dataController.onTextExtractedForTts(title, text)
    fun saveCurrentPageOffline() = dataController.saveCurrentPageOffline()
    fun onWebArchiveSaved(tabId: String, savedPath: String?) = dataController.onWebArchiveSaved(tabId, savedPath)
    fun openSavedPage(page: SavedPageEntity) = dataController.openSavedPage(page)
    fun deleteSavedPage(page: SavedPageEntity) = dataController.deleteSavedPage(page)
    fun requestPrintCurrentPage() = dataController.requestPrintCurrentPage()
    fun forceVideoFullscreen() = dataController.forceVideoFullscreen()
    fun toggleElementPicker() = dataController.toggleElementPicker()
    fun onElementPickedToHide(tabId: String, host: String, selector: String) =
        dataController.onElementPickedToHide(tabId, host, selector)
    fun deleteCosmeticRule(id: Long) = dataController.deleteCosmeticRule(id)
    fun translateCurrentPage(targetLangCode: String) = dataController.translateCurrentPage(targetLangCode)
    fun importCookiesForCurrentSite(rawCookieHeader: String) = dataController.importCookiesForCurrentSite(rawCookieHeader)
    fun saveUserscript(script: UserscriptEntity) = dataController.saveUserscript(script)
    fun deleteUserscript(id: Long) = dataController.deleteUserscript(id)
    fun saveCredential(credential: SavedCredentialEntity) = dataController.saveCredential(credential)
    fun deleteCredential(id: Long) = dataController.deleteCredential(id)
    fun onLoginFormPresence(tabId: String, hasPasswordField: Boolean) =
        dataController.onLoginFormPresence(tabId, hasPasswordField)
    fun onLoginSubmitted(tabId: String, pageUrl: String, username: String, password: String) =
        dataController.onLoginSubmitted(tabId, pageUrl, username, password)
    fun confirmSavePendingCredential(editedHost: String, editedUsername: String, editedPassword: String) =
        dataController.confirmSavePendingCredential(editedHost, editedUsername, editedPassword)
    fun dismissPendingCredential() = dataController.dismissPendingCredential()
    fun autofillCredentialInActiveTab(credential: SavedCredentialEntity) =
        dataController.autofillCredentialInActiveTab(credential)
    fun openHtmlPreview(title: String = "HTML Preview", html: String? = null, baseUrl: String? = null) =
        dataController.openHtmlPreview(title, html, baseUrl)
    fun updateHtmlPreviewCode(html: String) = dataController.updateHtmlPreviewCode(html)
    fun openHtmlPreviewFromUri(uri: Uri, nameHint: String? = null) = dataController.openHtmlPreviewFromUri(uri, nameHint)
    fun openDocumentUri(uri: Uri, mimeType: String? = null, nameHint: String? = null) =
        dataController.openDocumentUri(uri, mimeType, nameHint)
    fun openDocumentReaderEmpty() = dataController.openDocumentReaderEmpty()
    fun addCustomAdRule(pattern: String, isWhitelist: Boolean) = dataController.addCustomAdRule(pattern, isWhitelist)
    fun deleteCustomAdRule(id: Long) = dataController.deleteCustomAdRule(id)
    fun upsertSiteSetting(setting: SiteSettingEntity) = dataController.upsertSiteSetting(setting)
    fun deleteSiteSetting(host: String) = dataController.deleteSiteSetting(host)
    fun installExtensionFromChromeStore(idOrUrl: String) = dataController.installExtensionFromChromeStore(idOrUrl)
    fun installExtensionFromLocalUri(uri: Uri) = dataController.installExtensionFromLocalUri(uri)
    fun installExtensionFromCrxUrl(packageUrl: String) = dataController.installExtensionFromCrxUrl(packageUrl)
    fun setExtensionEnabled(id: String, enabled: Boolean) = dataController.setExtensionEnabled(id, enabled)
    fun uninstallExtension(ext: ExtensionEntity) = dataController.uninstallExtension(ext)
    fun sendExtensionMessageToActiveTab(extId: String, messageJson: String) =
        dataController.sendExtensionMessageToActiveTab(extId, messageJson)
    fun findInPage(query: String) = dataController.findInPage(query)
    fun findNext(forward: Boolean) = dataController.findNext(forward)
    fun clearFindInPage() = dataController.clearFindInPage()
    fun onFindMatchesUpdated(activeOrdinal: Int, total: Int) = dataController.onFindMatchesUpdated(activeOrdinal, total)

    fun startDownload(url: String, userAgent: String? = null, contentDisposition: String? = null, mimeType: String? = null) =
        downloadController.startDownload(url, userAgent, contentDisposition, mimeType)
    fun pauseDownload(item: DownloadEntity) = downloadController.pauseDownload(item)
    fun resumeDownload(item: DownloadEntity) = downloadController.resumeDownload(item)
    fun retryDownload(item: DownloadEntity) = downloadController.resumeDownload(item)
    fun renameDownload(item: DownloadEntity, newName: String) = downloadController.renameDownload(item, newName)
    fun deleteDownload(item: DownloadEntity) = downloadController.deleteDownload(item)
    fun copyDownloadLink(item: DownloadEntity) = downloadController.copyDownloadLink(item)
    fun clearCompletedDownloads() = downloadController.clearCompletedDownloads()
    fun openDownload(item: DownloadEntity) = downloadController.openDownload(item)
    fun shareDownload(item: DownloadEntity) = downloadController.shareDownload(item)

    fun setThemeMode(mode: ThemeMode) = audioAndSettingsController.setThemeMode(mode)
    fun setOledBlackMode(enabled: Boolean) = audioAndSettingsController.setOledBlackMode(enabled)
    fun setThemeAccent(accent: ThemeAccent) = audioAndSettingsController.setThemeAccent(accent)
    fun setCustomAccentArgb(argb: Long) = audioAndSettingsController.setCustomAccentArgb(argb)
    fun setWallpaperStyle(style: WallpaperStyle) = audioAndSettingsController.setWallpaperStyle(style)
    fun setWallpaperDim(dim: Float) = audioAndSettingsController.setWallpaperDim(dim)
    fun setWallpaperBlur(blur: Float) = audioAndSettingsController.setWallpaperBlur(blur)
    fun setAnimatedWallpaper(enabled: Boolean) = audioAndSettingsController.setAnimatedWallpaper(enabled)
    fun setAnimationStyle(style: AnimationStyle) = audioAndSettingsController.setAnimationStyle(style)
    fun setIconEffect(effect: BrowserIconEffect) = audioAndSettingsController.setIconEffect(effect)
    fun setUiTextScale(scale: Float) = audioAndSettingsController.setUiTextScale(scale)
    fun setWebTextZoom(zoom: Int) = audioAndSettingsController.setWebTextZoom(zoom)
    fun setTextStyleOption(option: TextStyleOption) = audioAndSettingsController.setTextStyleOption(option)
    fun setCornerStyle(style: CornerStyle) = audioAndSettingsController.setCornerStyle(style)
    fun setSurfaceOpacity(opacity: Float) = audioAndSettingsController.setSurfaceOpacity(opacity)
    fun setBottomAddressBar(enabled: Boolean) = audioAndSettingsController.setBottomAddressBar(enabled)
    fun setSingleLineToolbar(enabled: Boolean) = audioAndSettingsController.setSingleLineToolbar(enabled)
    fun setShowNavBack(enabled: Boolean) = audioAndSettingsController.setShowNavBack(enabled)
    fun setShowNavForward(enabled: Boolean) = audioAndSettingsController.setShowNavForward(enabled)
    fun setShowNavHome(enabled: Boolean) = audioAndSettingsController.setShowNavHome(enabled)
    fun setShowNavDownload(enabled: Boolean) = audioAndSettingsController.setShowNavDownload(enabled)
    fun setCustomWallpaperFromUri(uri: Uri) = audioAndSettingsController.setCustomWallpaperFromUri(uri)
    fun applyThemePreset(
        themeMode: ThemeMode,
        oledBlackMode: Boolean,
        themeAccent: ThemeAccent,
        wallpaperStyle: WallpaperStyle,
        animatedWallpaper: Boolean,
        animationStyle: AnimationStyle,
        textStyleOption: TextStyleOption,
        cornerStyle: CornerStyle
    ) = audioAndSettingsController.applyThemePreset(
        themeMode, oledBlackMode, themeAccent, wallpaperStyle, animatedWallpaper, animationStyle, textStyleOption, cornerStyle
    )
    fun resetThemeToDefaults() = audioAndSettingsController.resetThemeToDefaults()
    fun refreshAudioEffects() = audioAndSettingsController.refreshAudioEffects()
    fun toggleStudioSoundTest() = studioAudioTester.toggle(audioEffectConfig.value)
    fun stopStudioSoundTest() = studioAudioTester.stop()
    fun onWebAudioHookCountChanged(tabId: String, count: Int) =
        app.audioEffectManager.reportWebAudioHookCount(tabId, count)
    fun onWebTabDisposed(tabId: String) =
        app.audioEffectManager.clearWebAudioTab(tabId)
    fun setEqEnabled(enabled: Boolean) = audioAndSettingsController.setEqEnabled(enabled)
    fun setEqBandCount(bandCount: EqBandCount) = audioAndSettingsController.setEqBandCount(bandCount)
    fun updateEqBandGain(bandIndex: Int, gainDb: Float) = audioAndSettingsController.updateEqBandGain(bandIndex, gainDb)
    fun selectEqPreset(preset: EqPreset) = audioAndSettingsController.selectEqPreset(preset)
    fun saveCustomEqPreset(name: String) = audioAndSettingsController.saveCustomEqPreset(name)
    fun deleteCustomEqPreset(presetId: String) = audioAndSettingsController.deleteCustomEqPreset(presetId)
    fun toggleSurroundSpeaker(speaker: SurroundSpeaker) = audioAndSettingsController.toggleSurroundSpeaker(speaker)
    fun setSurroundSpeakerMask(mask: Int) = audioAndSettingsController.setSurroundSpeakerMask(mask)
    fun setEqBassBoost(value: Float) = audioAndSettingsController.setEqBassBoost(value)
    fun setEqVirtualizer3D(value: Float) = audioAndSettingsController.setEqVirtualizer3D(value)
    fun setEqLoudnessGain(value: Float) = audioAndSettingsController.setEqLoudnessGain(value)
    fun setEqReverbRoom(room: ReverbRoom) = audioAndSettingsController.setEqReverbRoom(room)
    fun resetEqAnd3D() = audioAndSettingsController.resetEqAnd3D()
    fun setSearchEngine(engine: SearchEngine) = audioAndSettingsController.setSearchEngine(engine)
    fun setAdBlockEnabled(enabled: Boolean) = audioAndSettingsController.setAdBlockEnabled(enabled)
    fun setCosmeticFilterEnabled(enabled: Boolean) = audioAndSettingsController.setCosmeticFilterEnabled(enabled)
    fun setJavaScriptEnabled(enabled: Boolean) = audioAndSettingsController.setJavaScriptEnabled(enabled)
    fun setForceDarkWebContent(enabled: Boolean) = audioAndSettingsController.setForceDarkWebContent(enabled)
    fun setDesktopModeDefault(enabled: Boolean) = audioAndSettingsController.setDesktopModeDefault(enabled)
    fun setBackgroundPlayEnabled(enabled: Boolean) = audioAndSettingsController.setBackgroundPlayEnabled(enabled)
    fun setForceContextMenuEnabled(enabled: Boolean) = audioAndSettingsController.setForceContextMenuEnabled(enabled)
    fun setCaptureMediaEnabled(enabled: Boolean) = audioAndSettingsController.setCaptureMediaEnabled(enabled)
    fun setDnsConfig(provider: DnsProvider, customUrl: String) = audioAndSettingsController.setDnsConfig(provider, customUrl)
    fun toggleAllowlistForHost(host: String) = audioAndSettingsController.toggleAllowlistForHost(host)
    fun removeAllowlistHost(host: String) = audioAndSettingsController.removeAllowlistHost(host)
    fun clearAllBrowsingData() = audioAndSettingsController.clearAllBrowsingData()
    fun prepareExit(rememberTabs: Boolean) = audioAndSettingsController.prepareExit(rememberTabs)

    fun notifyMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    fun exportBackupToUri(
        uri: Uri,
        categories: Set<BackupCategory>,
        format: BackupFileFormat = BackupFileFormat.AA_BROWSE_JSON
    ) = backupController.exportBackupToUri(uri, categories, format)
    fun inspectImportUri(uri: Uri) = backupController.inspectImportUri(uri)
    fun dismissPendingImportReview() = backupController.dismissPendingImportReview()
    fun confirmImportBackup(categories: Set<BackupCategory>, mode: BackupImportMode) =
        backupController.confirmImportBackup(categories, mode)

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
            return BrowserViewModel(application) as T
        }
    }
}
