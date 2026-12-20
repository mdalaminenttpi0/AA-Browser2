package com.example.ui

import android.content.Context
import android.view.View
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioEffectConfig
import com.example.browser.BackupCategory
import com.example.browser.BrowserDestination
import com.example.browser.BrowserTab
import com.example.browser.BrowserViewModel
import com.example.browser.BrowserWebViewHost
import com.example.browser.HOME_URL
import com.example.browser.LinkContextAction
import com.example.browser.TtsUiState
import com.example.browser.WebLoadError
import com.example.browser.WebViewPool
import com.example.data.local.BookmarkEntity
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.ShortcutEntity
import com.example.data.local.SiteSettingEntity
import com.example.data.local.UserscriptEntity
import com.example.data.prefs.BrowserSettings
import com.example.extensions.ChromeExtensionManager
import com.example.ui.components.BrowserTopBar
import com.example.ui.components.FindInPageBar
import com.example.ui.components.OmniboxSuggestionOverlay
import com.example.ui.components.TtsMiniPlayerBar
import com.example.ui.screens.NewTabHomePage

@Composable
internal fun BrowserTabContent(
    context: Context,
    viewModel: BrowserViewModel,
    webViewPool: WebViewPool,
    visibleWebTabId: String?,
    activeTab: BrowserTab,
    tabs: List<BrowserTab>,
    settings: BrowserSettings,
    audioEffectConfig: AudioEffectConfig = settings.audioEffectConfig,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    shortcuts: List<ShortcutEntity>,
    customAdRules: List<CustomAdRuleEntity>,
    siteSettings: List<SiteSettingEntity>,
    cosmeticRules: List<CosmeticRuleEntity>,
    userscripts: List<UserscriptEntity>,
    extensions: List<ExtensionEntity>,
    installingExtensionId: String?,
    findCounts: Pair<Int, Int>,
    loginFormTabIds: Set<String>,
    matchingCredentials: List<SavedCredentialEntity>,
    dismissedAutofillUrl: Boolean,
    onDismissAutofill: () -> Unit,
    ttsState: TtsUiState,
    isDarkTheme: Boolean,
    isSiteAllowlisted: Boolean,
    isBookmarked: Boolean,
    activeDownloadCount: Int,
    isInPictureInPictureMode: Boolean,
    showLaunchIntro: Boolean,
    showFindBar: Boolean,
    onShowFindBarChange: (Boolean) -> Unit,
    findQuery: String,
    onFindQueryChange: (String) -> Unit,
    omniboxFocusTrigger: Int,
    onShowShieldSheet: () -> Unit,
    onShowMenuSheet: () -> Unit,
    onShowIconEffectSheet: () -> Unit,
    onPendingLinkAction: (LinkContextAction) -> Unit,
    onHiddenLinkRequested: (tabId: String, hiddenUrl: String, mainUrl: String?) -> Unit,
    onMediaPlayingChanged: (tabId: String, playing: Boolean) -> Unit,
    onShowFullscreenView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onHideFullscreenView: () -> Unit,
    onExportSpeedDial: (Set<BackupCategory>) -> Unit,
    onImportSpeedDial: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 700.dp
        val bottomOmnibox = settings.bottomAddressBar
        val introActive = showLaunchIntro && !isInPictureInPictureMode
        val focusManager = LocalFocusManager.current
        var isOmniboxFocused by remember { mutableStateOf(false) }
        var omniboxText by remember(activeTab.id, activeTab.url) {
            mutableStateOf(if (activeTab.isHome) "" else activeTab.url)
        }

        BackHandler(enabled = isOmniboxFocused && !isInPictureInPictureMode) {
            focusManager.clearFocus()
            isOmniboxFocused = false
        }

        val renderAddressBar: @Composable () -> Unit = {
            Box(modifier = Modifier.fillMaxWidth()) {
                BrowserTopBar(
                    activeTab = activeTab,
                    tabs = tabs,
                    searchEngine = settings.searchEngine,
                    isWideLayout = isWideLayout,
                    isBottomToolbar = bottomOmnibox,
                    singleLineToolbar = settings.singleLineToolbar,
                    showNavBack = settings.showNavBack,
                    showNavForward = settings.showNavForward,
                    showNavHome = settings.showNavHome,
                    showNavDownload = settings.showNavDownload,
                    adBlockEnabled = settings.adBlockEnabled,
                    isSiteAllowlisted = isSiteAllowlisted,
                    isBookmarked = isBookmarked,
                    activeDownloadCount = activeDownloadCount,
                    focusTrigger = omniboxFocusTrigger,
                    isOmniboxFocused = isOmniboxFocused,
                    omniboxText = omniboxText,
                    iconEffect = settings.iconEffect,
                    onOmniboxFocusChanged = { isOmniboxFocused = it },
                    onOmniboxTextChanged = { omniboxText = it },
                    onSubmitInput = { viewModel.submitOmniboxInput(it) },
                    onShieldClick = onShowShieldSheet,
                    onToggleBookmark = { viewModel.toggleBookmarkForCurrentTab() },
                    onReloadOrStop = { viewModel.reloadOrStop() },
                    onBack = { viewModel.goBack() },
                    onForward = { viewModel.goForward() },
                    onHome = { viewModel.goHome() },
                    onSelectTab = { viewModel.selectTab(it) },
                    onCloseTab = { viewModel.closeTab(it) },
                    onMoveTab = viewModel::moveTab,
                    onNewTab = { viewModel.openUrlInNewTab(HOME_URL) },
                    onOpenTabSwitcher = {
                        viewModel.navigateTo(BrowserDestination.TAB_SWITCHER)
                    },
                    onOpenDownloads = {
                        viewModel.navigateTo(BrowserDestination.DOWNLOADS)
                    },
                    onOpenQrScanner = {
                        viewModel.navigateTo(BrowserDestination.QR_SCANNER)
                    },
                    onOpenThemeStudio = {
                        viewModel.navigateTo(BrowserDestination.THEME_STUDIO)
                    },
                    onOpenMenu = onShowMenuSheet
                )
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            if (!isInPictureInPictureMode && !introActive && bottomOmnibox) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = settings.surfaceOpacity))
                        .statusBarsPadding()
                )
            }

            AnimatedVisibility(
                visible = !isInPictureInPictureMode && !introActive && !bottomOmnibox,
                enter = fadeIn(tween(380)),
                exit = ExitTransition.None
            ) {
                renderAddressBar()
            }

            if (!isInPictureInPictureMode) {
                if (showFindBar && !activeTab.isHome) {
                    FindInPageBar(
                        query = findQuery,
                        activeMatch = findCounts.first,
                        totalMatches = findCounts.second,
                        onQueryChange = { q ->
                            onFindQueryChange(q)
                            if (q.isNotEmpty()) {
                                viewModel.findInPage(q)
                            } else {
                                viewModel.clearFindInPage()
                            }
                        },
                        onPrev = { viewModel.findNext(false) },
                        onNext = { viewModel.findNext(true) },
                        onClose = {
                            onShowFindBarChange(false)
                            onFindQueryChange("")
                            viewModel.clearFindInPage()
                        }
                    )
                }

                if (activeTab.isElementPickerActive && !activeTab.isHome) {
                    ElementPickerBanner(onCancel = { viewModel.toggleElementPicker() })
                }

                val cwsDetectedId = remember(activeTab.url) {
                    if (ChromeExtensionManager.isChromeWebStoreUrl(activeTab.url)) {
                        ChromeExtensionManager.extractChromeExtensionId(activeTab.url)
                    } else null
                }
                if (cwsDetectedId != null) {
                    ChromeWebStoreExtensionBanner(
                        extensionId = cwsDetectedId,
                        isInstalled = extensions.any { it.id == cwsDetectedId },
                        isInstalling = installingExtensionId == cwsDetectedId,
                        canInstall = installingExtensionId == null,
                        onOpenExtensions = { viewModel.navigateTo(BrowserDestination.EXTENSIONS) },
                        onInstall = { viewModel.installExtensionFromChromeStore(cwsDetectedId) }
                    )
                }
            }

            // WebView + New Tab Home overlay
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (activeTab.isHome) {
                    NewTabHomePage(
                        isIncognito = activeTab.isIncognito,
                        settings = settings,
                        shortcuts = shortcuts,
                        onOpenUrl = { url -> viewModel.submitOmniboxInput(url) },
                        onAddShortcut = viewModel::addCustomShortcut,
                        onCreateFolder = viewModel::createSpeedDialFolder,
                        onUpdateShortcut = viewModel::updateShortcutItem,
                        onMoveShortcutOrder = viewModel::moveShortcutOrder,
                        onReorderTopLevelShortcuts = viewModel::reorderTopLevelShortcuts,
                        onDeleteShortcut = viewModel::deleteShortcut,
                        onResetSpeedDials = viewModel::resetDefaultSpeedDials,
                        onExportSpeedDial = {
                            onExportSpeedDial(setOf(BackupCategory.SPEED_DIAL))
                        },
                        onImportSpeedDial = onImportSpeedDial,
                        onOpenIconEffects = onShowIconEffectSheet,
                        hideBrowseIcons = introActive
                    )
                } else if (activeTab.hasRenderCrash) {
                    RendererCrashCard(
                        onGoHome = { viewModel.goHome() },
                        onReload = { viewModel.reloadOrStop() }
                    )
                } else {
                    BrowserWebViewHost(
                        pool = webViewPool,
                        activeTab = activeTab,
                        settings = settings,
                        audioEffectConfig = audioEffectConfig,
                        customAdRules = customAdRules,
                        siteSettings = siteSettings,
                        cosmeticRules = cosmeticRules,
                        userscripts = userscripts,
                        extensions = extensions,
                        isDarkTheme = isDarkTheme,
                        adBlockEngine = viewModel.adBlockEngine,
                        onPageStarted = viewModel::onPageStarted,
                        onPageFinished = viewModel::onPageFinished,
                        onProgressChanged = viewModel::onProgressChanged,
                        onReceivedTitle = viewModel::onReceivedTitle,
                        onReceivedIcon = viewModel::onReceivedIcon,
                        onNavigationChanged = viewModel::onNavigationStateChanged,
                        onRequestBlocked = viewModel::onRequestBlocked,
                        onResourceCaptured = viewModel::onResourceCaptured,
                        onBulkMediaDiscovered = viewModel::onBulkMediaDiscovered,
                        onDownloadRequested = { url, ua, disp, mime ->
                            viewModel.startDownload(url, ua, disp, mime)
                        },
                        onInstallCrxUrl = { crxUrl ->
                            viewModel.installExtensionFromCrxUrl(crxUrl)
                        },
                        onOpenUrlInNewTab = { url ->
                            viewModel.openUrlInNewTab(url, incognito = false)
                        },
                        onHiddenLinkRequested = onHiddenLinkRequested,
                        onFindMatchesUpdated = viewModel::onFindMatchesUpdated,
                        onLongPressLink = onPendingLinkAction,
                        onElementPicked = viewModel::onElementPickedToHide,
                        onLoginSubmitted = viewModel::onLoginSubmitted,
                        onLoginFormPresence = viewModel::onLoginFormPresence,
                        onMediaPlayingChanged = onMediaPlayingChanged,
                        onWebAudioHookCountChanged = viewModel::onWebAudioHookCountChanged,
                        onShowFullscreenView = onShowFullscreenView,
                        onHideFullscreenView = onHideFullscreenView,
                        onRenderProcessCrashed = { crashedTabId ->
                            viewModel.recoverFromRendererCrash(crashedTabId)
                        },
                        onPageLoadError = viewModel::onPageLoadError,
                        onPullToRefresh = {
                            viewModel.reloadPage()
                        },
                        isHostedActive = visibleWebTabId == activeTab.id
                    )

                    activeTab.webError?.let { loadErr ->
                        WebErrorRecoveryCard(
                            loadError = loadErr,
                            isDesktopMode = activeTab.isDesktopMode,
                            onRetryDoh = { viewModel.retryWithCloudflareDoh(activeTab.id) },
                            onReload = { viewModel.reloadPage() },
                            onToggleDesktopMode = { viewModel.toggleDesktopModeForActiveTab() },
                            onOpenExternal = {
                                openUrlInExternalBrowser(
                                    context = context,
                                    url = loadErr.failingUrl,
                                    chooserTitle = "Open link in browser",
                                    onMessage = viewModel::notifyMessage
                                )
                            }
                        )
                    }
                }

                OmniboxSuggestionOverlay(
                    visible = !isInPictureInPictureMode && !introActive && isOmniboxFocused,
                    query = omniboxText,
                    searchEngine = settings.searchEngine,
                    bookmarks = bookmarks,
                    history = history,
                    isBottomToolbar = bottomOmnibox,
                    isWideLayout = isWideLayout,
                    onSelectUrl = { target ->
                        focusManager.clearFocus()
                        isOmniboxFocused = false
                        viewModel.submitOmniboxInput(target)
                    },
                    onDismiss = {
                        focusManager.clearFocus()
                        isOmniboxFocused = false
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (!isInPictureInPictureMode &&
                !activeTab.isHome &&
                !dismissedAutofillUrl &&
                matchingCredentials.isNotEmpty() &&
                loginFormTabIds.contains(activeTab.id)
            ) {
                AutofillSuggestionBanner(
                    primaryCred = matchingCredentials.first(),
                    totalCount = matchingCredentials.size,
                    onFillNow = { viewModel.autofillCredentialInActiveTab(matchingCredentials.first()) },
                    onOpenAll = { viewModel.navigateTo(BrowserDestination.PASSWORD_MANAGER) },
                    onDismiss = onDismissAutofill
                )
            }

            if (!isInPictureInPictureMode && ttsState.isSpeaking) {
                TtsMiniPlayerBar(
                    state = ttsState,
                    onCycleRate = {
                        val nextRate = when {
                            ttsState.speechRate < 1.0f -> 1.0f
                            ttsState.speechRate < 1.25f -> 1.25f
                            ttsState.speechRate < 1.5f -> 1.5f
                            ttsState.speechRate < 2.0f -> 2.0f
                            else -> 0.75f
                        }
                        viewModel.ttsManager.setSpeechRate(nextRate)
                    },
                    onStop = { viewModel.ttsManager.stop() }
                )
            }

            if (!isInPictureInPictureMode && !introActive && bottomOmnibox) {
                renderAddressBar()
            } else if (!isInPictureInPictureMode && !introActive) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (activeTab.isHome) Modifier
                            else Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = settings.surfaceOpacity))
                        )
                        .navigationBarsPadding()
                )
            }
        }
    }
}

@Composable
private fun ElementPickerBanner(onCancel: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.HideImage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = "Tap any element on the page to hide it",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onCancel) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun ChromeWebStoreExtensionBanner(
    extensionId: String,
    isInstalled: Boolean,
    isInstalling: Boolean,
    canInstall: Boolean,
    onOpenExtensions: () -> Unit,
    onInstall: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Extension,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Chrome Web Store Extension",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "ID: $extensionId",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isInstalling) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp
                )
            } else {
                FilledTonalButton(
                    onClick = if (isInstalled) onOpenExtensions else onInstall,
                    enabled = canInstall
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(if (isInstalled) "  Installed" else "  Add to AA browse")
                }
            }
        }
    }
}

@Composable
private fun RendererCrashCard(
    onGoHome: () -> Unit,
    onReload: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = "Page Renderer Interrupted",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "The page ran out of memory or stopped responding.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onGoHome) {
                    Text("Go Home")
                }
                Button(onClick = onReload) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("  Reload")
                }
            }
        }
    }
}

@Composable
private fun WebErrorRecoveryCard(
    loadError: WebLoadError,
    isDesktopMode: Boolean,
    onRetryDoh: () -> Unit,
    onReload: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onOpenExternal: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("web_error_recovery_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.large
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .padding(14.dp)
                                .size(32.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.web_error_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = loadError.description,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = loadError.failingUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.web_error_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onRetryDoh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("web_error_doh_retry_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.web_error_retry_doh))
                    }
                    FilledTonalButton(
                        onClick = onReload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("web_error_retry_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.web_error_retry))
                    }
                    OutlinedButton(
                        onClick = onToggleDesktopMode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("web_error_toggle_ua_button")
                    ) {
                        Icon(
                            imageVector = if (isDesktopMode) Icons.Rounded.Smartphone else Icons.Rounded.DesktopWindows,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            if (isDesktopMode) {
                                stringResource(R.string.web_error_switch_mobile)
                            } else {
                                stringResource(R.string.web_error_switch_desktop)
                            }
                        )
                    }
                    TextButton(
                        onClick = onOpenExternal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("web_error_external_browser_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.web_error_open_external))
                    }
                }
            }
        }
    }
}

@Composable
private fun AutofillSuggestionBanner(
    primaryCred: SavedCredentialEntity,
    totalCount: Int,
    onFillNow: () -> Unit,
    onOpenAll: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("autofill_suggestion_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Key,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Saved login for ${primaryCred.host}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = primaryCred.username,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = onFillNow,
                modifier = Modifier.testTag("autofill_fill_now_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Login,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Text("  Fill")
            }
            if (totalCount > 1) {
                TextButton(onClick = onOpenAll) {
                    Text("All ($totalCount)")
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss autofill"
                )
            }
        }
    }
}
