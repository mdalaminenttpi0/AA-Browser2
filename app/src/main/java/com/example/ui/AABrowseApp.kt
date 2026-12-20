package com.example.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.BackgroundMediaService
import com.example.browser.BackgroundWebViewParkHost
import com.example.browser.BackupCategory
import com.example.browser.BackupFileFormat
import com.example.browser.BrowserBackupEngine
import com.example.browser.BrowserDestination
import com.example.browser.BrowserViewModel
import com.example.browser.DohTunnelProxy
import com.example.browser.LinkContextAction
import com.example.browser.PageSourceData
import com.example.browser.PendingHiddenLinkPrompt
import com.example.browser.WebViewPool
import com.example.browser.executeWebViewCommand
import com.example.data.local.DownloadStatus
import com.example.data.local.ExtensionEntity
import com.example.data.prefs.AnimationStyle
import com.example.ui.components.LAUNCH_INTRO_EXIT_FADE_MS
import com.example.ui.components.LaunchIntroOverlay
import com.example.ui.components.LocalIconEffectPhase
import com.example.ui.components.rememberSharedIconEffectPhase
import com.example.ui.screens.openSourceWithExternalApp
import com.example.ui.theme.AABrowseTheme
import com.example.ui.theme.LocalBrowserColors

@Composable
fun AABrowseApp(
    viewModel: BrowserViewModel,
    isInPictureInPictureMode: Boolean = false,
    showLaunchIntro: Boolean = false,
    onLaunchIntroFinished: () -> Unit = {},
    onExitApp: (removeTask: Boolean) -> Unit = {}
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val savedPages by viewModel.savedPages.collectAsStateWithLifecycle()
    val userscripts by viewModel.userscripts.collectAsStateWithLifecycle()
    val credentials by viewModel.credentials.collectAsStateWithLifecycle()
    val customAdRules by viewModel.customAdRules.collectAsStateWithLifecycle()
    val siteSettings by viewModel.siteSettings.collectAsStateWithLifecycle()
    val cosmeticRules by viewModel.cosmeticRules.collectAsStateWithLifecycle()
    val extensions by viewModel.extensions.collectAsStateWithLifecycle()
    val installingExtensionId by viewModel.installingExtensionId.collectAsStateWithLifecycle()
    val findCounts by viewModel.findMatchCounts.collectAsStateWithLifecycle()
    val pageSource by viewModel.pageSource.collectAsStateWithLifecycle()
    val readerArticle by viewModel.readerArticle.collectAsStateWithLifecycle()
    val documentReaderState by viewModel.documentReaderState.collectAsStateWithLifecycle()
    val htmlPreviewState by viewModel.htmlPreviewState.collectAsStateWithLifecycle()
    val pendingCredentialPrompt by viewModel.pendingCredentialPrompt.collectAsStateWithLifecycle()
    val loginFormTabIds by viewModel.loginFormTabIds.collectAsStateWithLifecycle()
    val pendingImportReview by viewModel.pendingImportReview.collectAsStateWithLifecycle()
    val ttsState by viewModel.ttsManager.state.collectAsStateWithLifecycle()
    val audioEffectConfig by viewModel.audioEffectConfig.collectAsStateWithLifecycle()
    val audioDspStatus by viewModel.audioDspStatus.collectAsStateWithLifecycle()
    val isStudioSoundTestPlaying by viewModel.isStudioSoundTestPlaying.collectAsStateWithLifecycle()
    val canReopenClosedTab by viewModel.canReopenClosedTab.collectAsStateWithLifecycle()

    val activeTab = remember(tabs, activeTabId) {
        tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    }

    var dismissedAutofillUrl by remember(activeTab.id, activeTab.url) { mutableStateOf(false) }
    val matchingCredentials = remember(credentials, activeTab.url, activeTab.isHome) {
        if (activeTab.isHome) emptyList()
        else {
            val host = activeTab.displayHost.lowercase().removePrefix("www.")
            credentials.filter { cred ->
                val ch = cred.host.lowercase().removePrefix("www.")
                ch.isNotBlank() && (ch == host || host.endsWith(".$ch") || ch.endsWith(".$host"))
            }
        }
    }

    val activeDownloadCount = remember(downloads) {
        downloads.count {
            it.status == DownloadStatus.PENDING.name ||
                it.status == DownloadStatus.RUNNING.name ||
                it.status == DownloadStatus.PAUSED.name
        }
    }

    val isBookmarked = remember(bookmarks, activeTab.url) {
        !activeTab.isHome && bookmarks.any { it.url == activeTab.url }
    }

    val isSiteAllowlisted = remember(settings.allowlistedHosts, siteSettings, activeTab.displayHost) {
        val host = activeTab.displayHost.lowercase().removePrefix("www.")
        !activeTab.isHome && (
            settings.allowlistedHosts.any { host == it || host.endsWith(".$it") } ||
                siteSettings.any { it.host.equals(host, ignoreCase = true) && it.allowAds }
            )
    }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val webViewPool = remember { WebViewPool() }
    LaunchedEffect(webViewPool) {
        webViewPool.onTabWebViewDestroyed = { tabId -> viewModel.onWebTabDisposed(tabId) }
    }
    LaunchedEffect(destination) {
        if (destination != BrowserDestination.EQUALIZER_STUDIO) {
            viewModel.stopStudioSoundTest()
        }
    }

    var showShieldSheet by remember { mutableStateOf(false) }
    var showMenuSheet by remember { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var omniboxFocusTrigger by remember { mutableIntStateOf(0) }
    var pendingLinkAction by remember { mutableStateOf<LinkContextAction?>(null) }
    var pendingHiddenLinkPrompt by remember { mutableStateOf<PendingHiddenLinkPrompt?>(null) }
    var lastHiddenPromptKeyAt by remember { mutableStateOf("" to 0L) }

    var libraryInitialTab by remember { mutableIntStateOf(0) }
    var showResourcesSheet by remember { mutableStateOf(false) }
    var resourcesMediaOnly by remember { mutableStateOf(false) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var showTranslateDialog by remember { mutableStateOf(false) }
    var showCookiesDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showIconEffectSheet by remember { mutableStateOf(false) }
    var pendingExternalSource by remember { mutableStateOf(false) }
    var activeExtensionPopup by remember { mutableStateOf<Pair<ExtensionEntity, Boolean>?>(null) }
    var exportDialogInitialCategories by remember { mutableStateOf<Set<BackupCategory>?>(null) }
    var pendingExportSpec by remember { mutableStateOf<Pair<Set<BackupCategory>, BackupFileFormat>?>(null) }

    val createJsonBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val spec = pendingExportSpec
        pendingExportSpec = null
        if (uri != null && spec != null) {
            viewModel.exportBackupToUri(uri, spec.first, spec.second)
        }
    }

    val createHtmlBookmarksLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        val spec = pendingExportSpec
        pendingExportSpec = null
        if (uri != null && spec != null) {
            viewModel.exportBackupToUri(uri, spec.first, spec.second)
        }
    }

    val createCsvPasswordsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val spec = pendingExportSpec
        pendingExportSpec = null
        if (uri != null && spec != null) {
            viewModel.exportBackupToUri(uri, spec.first, spec.second)
        }
    }

    val openImportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.inspectImportUri(uri)
        }
    }

    val launchImportFilePicker: () -> Unit = {
        openImportBackupLauncher.launch(
            arrayOf(
                "application/json",
                "text/html",
                "text/csv",
                "text/comma-separated-values",
                "text/plain",
                "*/*"
            )
        )
    }

    var fullscreenVideoView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var playingMediaTabIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(tabs) {
        val validIds = tabs.map { it.id }.toSet()
        val pruned = playingMediaTabIds.intersect(validIds)
        if (pruned != playingMediaTabIds) {
            playingMediaTabIds = pruned
        }
    }

    val keepScreenAwake = destination == BrowserDestination.BROWSER &&
        !activeTab.isHome &&
        (fullscreenVideoView != null || playingMediaTabIds.contains(activeTab.id))

    DisposableEffect(context, keepScreenAwake) {
        val window = (context as? Activity)?.window
        if (keepScreenAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val latestTabs by rememberUpdatedState(tabs)
    val latestActiveTab by rememberUpdatedState(activeTab)
    val latestSettings by rememberUpdatedState(settings)
    val lifecycleOwner = LocalLifecycleOwner.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Foreground service continues gracefully even if notification is denied */ }

    val latestPlayingMediaTabIds by rememberUpdatedState(playingMediaTabIds)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    val bgEnabled = latestSettings.backgroundPlayEnabled
                    webViewPool.prepareForBackground(bgEnabled)
                    val playingTab = latestTabs.firstOrNull { !it.isHome && latestPlayingMediaTabIds.contains(it.id) }
                        ?: latestTabs.firstOrNull { !it.isHome && it.id == latestActiveTab.id }
                        ?: latestTabs.firstOrNull { !it.isHome }
                    if (bgEnabled && playingTab != null) {
                        BackgroundMediaService.startOrUpdate(
                            context = context,
                            title = playingTab.title.ifBlank { playingTab.displayHost },
                            host = playingTab.displayHost,
                            isPlaying = latestPlayingMediaTabIds.isNotEmpty()
                        )
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    webViewPool.onAppBackgrounded(latestSettings.backgroundPlayEnabled)
                }
                Lifecycle.Event.ON_START,
                Lifecycle.Event.ON_RESUME -> {
                    webViewPool.onAppForegrounded(
                        activeTabId = latestActiveTab.id,
                        backgroundPlay = latestSettings.backgroundPlayEnabled
                    )
                    viewModel.refreshAudioEffects()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(settings.dnsProvider, settings.customDnsUrl) {
        DohTunnelProxy.syncWithWebView(settings.dnsProvider, settings.customDnsUrl)
    }

    DisposableEffect(context) {
        val mediaReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    BackgroundMediaService.ACTION_BG_PLAY_STOPPED -> {
                        viewModel.setBackgroundPlayEnabled(false)
                        webViewPool.stopBackgroundPlayAndPauseMedia()
                    }
                    BackgroundMediaService.ACTION_BG_MEDIA_COMMAND -> {
                        val cmd = intent.getStringExtra(BackgroundMediaService.EXTRA_COMMAND)
                        if (!cmd.isNullOrBlank()) {
                            webViewPool.controlBackgroundMedia(cmd)
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BackgroundMediaService.ACTION_BG_PLAY_STOPPED)
            addAction(BackgroundMediaService.ACTION_BG_MEDIA_COMMAND)
        }
        ContextCompat.registerReceiver(
            context,
            mediaReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(mediaReceiver) }
        }
    }

    val hasWebTab = tabs.any { !it.isHome }
    LaunchedEffect(
        settings.backgroundPlayEnabled,
        activeTab.id,
        activeTab.isHome,
        activeTab.title,
        hasWebTab,
        playingMediaTabIds
    ) {
        if (settings.backgroundPlayEnabled && hasWebTab) {
            val target = tabs.firstOrNull { !it.isHome && playingMediaTabIds.contains(it.id) }
                ?: if (!activeTab.isHome) activeTab else tabs.first { !it.isHome }
            BackgroundMediaService.startOrUpdate(
                context = context,
                title = target.title.ifBlank { target.displayHost },
                host = target.displayHost,
                isPlaying = playingMediaTabIds.isNotEmpty()
            )
        } else {
            BackgroundMediaService.stop(context)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            BackgroundMediaService.stop(context)
            webViewPool.destroyAll()
        }
    }

    LaunchedEffect(viewModel.webViewCommands) {
        viewModel.webViewCommands.collect { cmd ->
            executeWebViewCommand(
                cmd = cmd,
                pool = webViewPool,
                context = context,
                onSourceReady = { tabId, html ->
                    if (pendingExternalSource) {
                        pendingExternalSource = false
                        val tab = latestTabs.firstOrNull { it.id == tabId } ?: latestActiveTab
                        openSourceWithExternalApp(
                            context = context,
                            sourceData = PageSourceData(title = tab.title, url = tab.url, html = html),
                            onMessage = viewModel::notifyMessage
                        )
                    } else {
                        viewModel.onPageSourceExtracted(tabId, html)
                    }
                },
                onReaderReady = viewModel::onReaderArticleExtracted,
                onTtsTextReady = viewModel::onTextExtractedForTts,
                onArchiveSaved = viewModel::onWebArchiveSaved
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.tabClosedEvents.collect { title ->
            val result = snackbarHostState.showSnackbar(
                message = "Closed $title",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.reopenLastClosedTab()
            }
        }
    }

    AABrowseTheme(
        settings = settings,
        forceDarkSystemBars = false
    ) {
        val sharedIconEffectPhase = rememberSharedIconEffectPhase(settings.iconEffect)
        CompositionLocalProvider(LocalIconEffectPhase provides sharedIconEffectPhase) {
            val isDarkTheme = LocalBrowserColors.current.isDark

            BackHandler(enabled = showLaunchIntro && !isInPictureInPictureMode) {
                // Intentionally blocked so the 3-second intro cannot be skipped
            }

            BackHandler(enabled = !showLaunchIntro && fullscreenVideoView != null) {
                customViewCallback?.onCustomViewHidden()
                fullscreenVideoView = null
                customViewCallback = null
            }

            BackHandler(
                enabled = !showLaunchIntro &&
                    fullscreenVideoView == null &&
                    destination == BrowserDestination.BROWSER &&
                    (showFindBar || activeTab.isElementPickerActive || activeTab.canGoBack)
            ) {
                when {
                    activeTab.isElementPickerActive -> viewModel.toggleElementPicker()
                    showFindBar -> {
                        showFindBar = false
                        findQuery = ""
                        viewModel.clearFindInPage()
                    }
                    activeTab.canGoBack -> viewModel.goBack()
                }
            }

            val menuCallbacks = rememberBrowserMenuCallbacks(
                context = context,
                viewModel = viewModel,
                activeTab = activeTab,
                tabs = tabs,
                settings = settings,
                isDarkTheme = isDarkTheme,
                onRequestNotificationPermission = {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onSetPendingExternalSource = { pendingExternalSource = it },
                onShowFindBar = { showFindBar = true },
                onOpenLibraryTab = { libraryInitialTab = it },
                onOpenExtensionPopup = { ext -> activeExtensionPopup = ext to false },
                onShowAboutDialog = { showAboutDialog = true },
                onShowDnsDialog = { showDnsDialog = true },
                onOpenResources = { mediaOnly ->
                    resourcesMediaOnly = mediaOnly
                    showResourcesSheet = true
                },
                onShowTranslateDialog = { showTranslateDialog = true },
                onShowCookiesDialog = { showCookiesDialog = true },
                onShowClearDataDialog = { showClearDataDialog = true },
                onShowIconEffectSheet = { showIconEffectSheet = true },
                onExitApp = onExitApp
            )

            val visibleWebTabId = if (
                destination == BrowserDestination.BROWSER &&
                !activeTab.isHome &&
                !activeTab.hasRenderCrash
            ) {
                activeTab.id
            } else {
                null
            }

            Box(modifier = Modifier.fillMaxSize()) {
                BackgroundWebViewParkHost(
                    pool = webViewPool,
                    visibleTabId = visibleWebTabId,
                    backgroundPlayEnabled = settings.backgroundPlayEnabled
                )
                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
                ) { scaffoldPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(scaffoldPadding)
                    ) {
                        AnimatedContent(
                            targetState = destination,
                            transitionSpec = {
                                when (settings.animationStyle) {
                                    AnimationStyle.NONE -> EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                                    AnimationStyle.SUBTLE -> fadeIn(tween(200)) togetherWith fadeOut(tween(180))
                                    AnimationStyle.SPRING -> (
                                        fadeIn(tween(240)) + slideInHorizontally(
                                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                                            initialOffsetX = { it / 12 }
                                        )
                                        ) togetherWith fadeOut(tween(180))
                                }
                            },
                            label = "browser_destination"
                        ) { dest ->
                            if (dest == BrowserDestination.BROWSER) {
                                BrowserTabContent(
                                    context = context,
                                    viewModel = viewModel,
                                    webViewPool = webViewPool,
                                    visibleWebTabId = visibleWebTabId,
                                    activeTab = activeTab,
                                    tabs = tabs,
                                    settings = settings,
                                    audioEffectConfig = audioEffectConfig,
                                    bookmarks = bookmarks,
                                    history = history,
                                    shortcuts = shortcuts,
                                    customAdRules = customAdRules,
                                    siteSettings = siteSettings,
                                    cosmeticRules = cosmeticRules,
                                    userscripts = userscripts,
                                    extensions = extensions,
                                    installingExtensionId = installingExtensionId,
                                    findCounts = findCounts,
                                    loginFormTabIds = loginFormTabIds,
                                    matchingCredentials = matchingCredentials,
                                    dismissedAutofillUrl = dismissedAutofillUrl,
                                    onDismissAutofill = { dismissedAutofillUrl = true },
                                    ttsState = ttsState,
                                    isDarkTheme = isDarkTheme,
                                    isSiteAllowlisted = isSiteAllowlisted,
                                    isBookmarked = isBookmarked,
                                    activeDownloadCount = activeDownloadCount,
                                    isInPictureInPictureMode = isInPictureInPictureMode,
                                    showLaunchIntro = showLaunchIntro,
                                    showFindBar = showFindBar,
                                    onShowFindBarChange = { showFindBar = it },
                                    findQuery = findQuery,
                                    onFindQueryChange = { findQuery = it },
                                    omniboxFocusTrigger = omniboxFocusTrigger,
                                    onShowShieldSheet = { showShieldSheet = true },
                                    onShowMenuSheet = { showMenuSheet = true },
                                    onShowIconEffectSheet = { showIconEffectSheet = true },
                                    onPendingLinkAction = { pendingLinkAction = it },
                                    onHiddenLinkRequested = { reqTabId, hiddenUrl, mainUrl ->
                                        val now = System.currentTimeMillis()
                                        val key = "$reqTabId|$hiddenUrl"
                                        val existing = pendingHiddenLinkPrompt
                                        val recentlyPrompted = lastHiddenPromptKeyAt.first == key &&
                                            (now - lastHiddenPromptKeyAt.second) < 1500L
                                        if (existing == null && !recentlyPrompted) {
                                            lastHiddenPromptKeyAt = key to now
                                            pendingHiddenLinkPrompt = PendingHiddenLinkPrompt(
                                                tabId = reqTabId,
                                                hiddenUrl = hiddenUrl,
                                                mainUrl = mainUrl,
                                                triggeredAtMs = now
                                            )
                                        } else if (existing != null &&
                                            existing.tabId == reqTabId &&
                                            existing.hiddenUrl == hiddenUrl &&
                                            existing.mainUrl == null &&
                                            !mainUrl.isNullOrBlank()
                                        ) {
                                            pendingHiddenLinkPrompt = existing.copy(mainUrl = mainUrl)
                                        }
                                    },
                                    onMediaPlayingChanged = { tabId, playing ->
                                        playingMediaTabIds = if (playing) {
                                            playingMediaTabIds + tabId
                                        } else {
                                            playingMediaTabIds - tabId
                                        }
                                    },
                                    onShowFullscreenView = { view, callback ->
                                        fullscreenVideoView = view
                                        customViewCallback = callback
                                    },
                                    onHideFullscreenView = {
                                        fullscreenVideoView = null
                                        customViewCallback = null
                                    },
                                    onExportSpeedDial = { exportDialogInitialCategories = it },
                                    onImportSpeedDial = launchImportFilePicker
                                )
                            } else {
                                SecondaryDestinationContent(
                                    destination = dest,
                                    viewModel = viewModel,
                                    tabs = tabs,
                                    activeTab = activeTab,
                                    canReopenClosedTab = canReopenClosedTab,
                                    downloads = downloads,
                                    bookmarks = bookmarks,
                                    history = history,
                                    libraryInitialTab = libraryInitialTab,
                                    settings = settings,
                                    savedPages = savedPages,
                                    customAdRules = customAdRules,
                                    cosmeticRules = cosmeticRules,
                                    siteSettings = siteSettings,
                                    userscripts = userscripts,
                                    credentials = credentials,
                                    readerArticle = readerArticle,
                                    pageSource = pageSource,
                                    extensions = extensions,
                                    installingExtensionId = installingExtensionId,
                                    audioEffectConfig = audioEffectConfig,
                                    audioDspStatus = audioDspStatus,
                                    isSoundTestPlaying = isStudioSoundTestPlaying,
                                    onToggleSoundTest = viewModel::toggleStudioSoundTest,
                                    onStopSoundTest = viewModel::stopStudioSoundTest,
                                    documentReaderState = documentReaderState,
                                    htmlPreviewState = htmlPreviewState,
                                    onExportCategories = { exportDialogInitialCategories = it },
                                    onLaunchImportFilePicker = launchImportFilePicker,
                                    onOpenExtensionPopup = { activeExtensionPopup = it }
                                )
                            }
                        }

                        fullscreenVideoView?.let { videoView ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black)
                            ) {
                                AndroidView(
                                    factory = { videoView.apply { keepScreenOn = true } },
                                    update = { it.keepScreenOn = true },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showLaunchIntro && !isInPictureInPictureMode,
                    enter = EnterTransition.None,
                    exit = fadeOut(tween(LAUNCH_INTRO_EXIT_FADE_MS))
                ) {
                    LaunchIntroOverlay(onFinished = onLaunchIntroFinished)
                }
            }

            AABrowseDialogsAndPrompts(
                context = context,
                viewModel = viewModel,
                activeTab = activeTab,
                tabs = tabs,
                settings = settings,
                siteSettings = siteSettings,
                extensions = extensions,
                canReopenClosedTab = canReopenClosedTab,
                isDarkTheme = isDarkTheme,
                isBookmarked = isBookmarked,
                isSiteAllowlisted = isSiteAllowlisted,
                menuCallbacks = menuCallbacks,
                showShieldSheet = showShieldSheet,
                onDismissShieldSheet = { showShieldSheet = false },
                showMenuSheet = showMenuSheet,
                onDismissMenuSheet = { showMenuSheet = false },
                activeExtensionPopup = activeExtensionPopup,
                onDismissExtensionPopup = { activeExtensionPopup = null },
                showResourcesSheet = showResourcesSheet,
                resourcesMediaOnly = resourcesMediaOnly,
                onDismissResourcesSheet = { showResourcesSheet = false },
                showDnsDialog = showDnsDialog,
                onDismissDnsDialog = { showDnsDialog = false },
                showTranslateDialog = showTranslateDialog,
                onDismissTranslateDialog = { showTranslateDialog = false },
                showCookiesDialog = showCookiesDialog,
                onDismissCookiesDialog = { showCookiesDialog = false },
                showAboutDialog = showAboutDialog,
                onDismissAboutDialog = { showAboutDialog = false },
                showIconEffectSheet = showIconEffectSheet,
                onDismissIconEffectSheet = { showIconEffectSheet = false },
                showClearDataDialog = showClearDataDialog,
                onDismissClearDataDialog = { showClearDataDialog = false },
                pendingLinkAction = pendingLinkAction,
                onDismissLinkAction = { pendingLinkAction = null },
                pendingCredentialPrompt = pendingCredentialPrompt,
                pendingHiddenLinkPrompt = pendingHiddenLinkPrompt,
                onDismissHiddenLinkPrompt = { pendingHiddenLinkPrompt = null },
                exportDialogInitialCategories = exportDialogInitialCategories,
                onDismissExportDialog = { exportDialogInitialCategories = null },
                onConfirmExport = { chosenCategories, chosenFormat ->
                    exportDialogInitialCategories = null
                    pendingExportSpec = chosenCategories to chosenFormat
                    val prefix = when (chosenCategories) {
                        setOf(BackupCategory.BOOKMARKS) -> "aabrowse_bookmarks"
                        setOf(BackupCategory.SPEED_DIAL) -> "aabrowse_speed_dial"
                        setOf(BackupCategory.PASSWORDS) -> "aabrowse_passwords"
                        else -> "aabrowse_backup"
                    }
                    when (chosenFormat) {
                        BackupFileFormat.AA_BROWSE_JSON -> createJsonBackupLauncher.launch(
                            BrowserBackupEngine.suggestedFileName(prefix, "json")
                        )
                        BackupFileFormat.NETSCAPE_HTML -> createHtmlBookmarksLauncher.launch(
                            BrowserBackupEngine.suggestedFileName("aabrowse_bookmarks", "html")
                        )
                        BackupFileFormat.PASSWORDS_CSV -> createCsvPasswordsLauncher.launch(
                            BrowserBackupEngine.suggestedFileName("aabrowse_passwords", "csv")
                        )
                    }
                },
                bookmarks = bookmarks,
                shortcuts = shortcuts,
                credentials = credentials,
                history = history,
                userscripts = userscripts,
                customAdRules = customAdRules,
                cosmeticRules = cosmeticRules,
                pendingImportReview = pendingImportReview
            )
        }
    }
}
