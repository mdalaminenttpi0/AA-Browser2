package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.example.audio.AudioDspStatus
import com.example.audio.AudioEffectConfig
import com.example.browser.BackupCategory
import com.example.browser.BrowserDestination
import com.example.browser.BrowserTab
import com.example.browser.BrowserViewModel
import com.example.browser.DocumentReaderState
import com.example.browser.HOME_URL
import com.example.browser.HtmlPreviewState
import com.example.browser.PageSourceData
import com.example.browser.ReaderArticle
import com.example.data.local.BookmarkEntity
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.DownloadEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.SavedPageEntity
import com.example.data.local.SiteSettingEntity
import com.example.data.local.UserscriptEntity
import com.example.data.prefs.BrowserSettings
import com.example.ui.screens.AdblockFiltersScreen
import com.example.ui.screens.DocumentReaderScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.EqualizerStudioScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.HtmlPreviewScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PageSourceScreen
import com.example.ui.screens.PasswordManagerScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.ReaderModeScreen
import com.example.ui.screens.SavedPagesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SiteSettingsScreen
import com.example.ui.screens.TabSwitcherScreen
import com.example.ui.screens.ThemeStudioScreen
import com.example.ui.screens.UserscriptsScreen

@Composable
internal fun SecondaryDestinationContent(
    destination: BrowserDestination,
    viewModel: BrowserViewModel,
    tabs: List<BrowserTab>,
    activeTab: BrowserTab,
    canReopenClosedTab: Boolean,
    downloads: List<DownloadEntity>,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    libraryInitialTab: Int,
    settings: BrowserSettings,
    savedPages: List<SavedPageEntity>,
    customAdRules: List<CustomAdRuleEntity>,
    cosmeticRules: List<CosmeticRuleEntity>,
    siteSettings: List<SiteSettingEntity>,
    userscripts: List<UserscriptEntity>,
    credentials: List<SavedCredentialEntity>,
    readerArticle: ReaderArticle?,
    pageSource: PageSourceData?,
    extensions: List<ExtensionEntity>,
    installingExtensionId: String?,
    audioEffectConfig: AudioEffectConfig,
    audioDspStatus: AudioDspStatus,
    isSoundTestPlaying: Boolean = false,
    onToggleSoundTest: () -> Unit = {},
    onStopSoundTest: () -> Unit = {},
    documentReaderState: DocumentReaderState,
    htmlPreviewState: HtmlPreviewState,
    onExportCategories: (Set<BackupCategory>) -> Unit,
    onLaunchImportFilePicker: () -> Unit,
    onOpenExtensionPopup: (Pair<ExtensionEntity, Boolean>) -> Unit
) {
    when (destination) {
        BrowserDestination.BROWSER -> Unit

        BrowserDestination.TAB_SWITCHER -> {
            TabSwitcherScreen(
                tabs = tabs,
                activeTabId = activeTab.id,
                canReopenClosedTab = canReopenClosedTab,
                onSelectTab = { viewModel.selectTab(it) },
                onCloseTab = { viewModel.closeTab(it) },
                onMoveTab = viewModel::moveTab,
                onReopenClosedTab = { viewModel.reopenLastClosedTab() },
                onNewTab = { incognito ->
                    viewModel.openUrlInNewTab(HOME_URL, incognito = incognito)
                },
                onCloseAllTabs = { incognitoOnly ->
                    viewModel.closeAllTabs(incognitoOnly)
                },
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.DOWNLOADS -> {
            DownloadsScreen(
                downloads = downloads,
                onOpenDownload = { viewModel.openDownload(it) },
                onShareDownload = { viewModel.shareDownload(it) },
                onPauseDownload = { viewModel.pauseDownload(it) },
                onResumeDownload = { viewModel.resumeDownload(it) },
                onRenameDownload = { item, newName -> viewModel.renameDownload(item, newName) },
                onCopyDownloadLink = { viewModel.copyDownloadLink(it) },
                onDeleteDownload = { viewModel.deleteDownload(it) },
                onClearCompleted = { viewModel.clearCompletedDownloads() },
                onAddUrlDownload = { url -> viewModel.startDownload(url) },
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.LIBRARY -> {
            LibraryScreen(
                bookmarks = bookmarks,
                history = history,
                initialTab = libraryInitialTab,
                onOpenUrl = { url ->
                    viewModel.submitOmniboxInput(url)
                    viewModel.navigateTo(BrowserDestination.BROWSER)
                },
                onDeleteBookmark = { viewModel.deleteBookmark(it) },
                onDeleteHistoryItem = { viewModel.deleteHistoryItem(it) },
                onClearHistory = { viewModel.clearHistory() },
                onExportBookmarks = {
                    onExportCategories(setOf(BackupCategory.BOOKMARKS))
                },
                onImportBookmarks = onLaunchImportFilePicker,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.SETTINGS -> {
            SettingsScreen(
                settings = settings,
                onSetThemeMode = viewModel::setThemeMode,
                onSetSearchEngine = viewModel::setSearchEngine,
                onSetAdBlockEnabled = viewModel::setAdBlockEnabled,
                onSetCosmeticFilterEnabled = viewModel::setCosmeticFilterEnabled,
                onSetJavaScriptEnabled = viewModel::setJavaScriptEnabled,
                onSetForceDarkWebContent = viewModel::setForceDarkWebContent,
                onSetDesktopModeDefault = viewModel::setDesktopModeDefault,
                onRemoveAllowlistHost = viewModel::removeAllowlistHost,
                onClearAllBrowsingData = viewModel::clearAllBrowsingData,
                onOpenThemeStudio = { viewModel.navigateTo(BrowserDestination.THEME_STUDIO) },
                onSetBottomAddressBar = viewModel::setBottomAddressBar,
                onSetSingleLineToolbar = viewModel::setSingleLineToolbar,
                onSetShowNavBack = viewModel::setShowNavBack,
                onSetShowNavForward = viewModel::setShowNavForward,
                onSetShowNavHome = viewModel::setShowNavHome,
                onSetShowNavDownload = viewModel::setShowNavDownload,
                onSetIconEffect = viewModel::setIconEffect,
                onExportBackup = {
                    onExportCategories(BackupCategory.entries.toSet())
                },
                onImportBackup = onLaunchImportFilePicker,
                onOpenEqualizerStudio = { viewModel.navigateTo(BrowserDestination.EQUALIZER_STUDIO) },
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.SAVED_PAGES -> {
            SavedPagesScreen(
                savedPages = savedPages,
                onOpenSavedPage = { page -> viewModel.openSavedPage(page) },
                onDeleteSavedPage = { page -> viewModel.deleteSavedPage(page) },
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.ADBLOCK_FILTERS -> {
            AdblockFiltersScreen(
                builtinHostCount = viewModel.adBlockEngine.defaultHostCount,
                customRules = customAdRules,
                cosmeticRules = cosmeticRules,
                allowlistedHosts = settings.allowlistedHosts,
                onAddCustomRule = viewModel::addCustomAdRule,
                onDeleteCustomRule = viewModel::deleteCustomAdRule,
                onDeleteCosmeticRule = viewModel::deleteCosmeticRule,
                onRemoveAllowlistHost = viewModel::removeAllowlistHost,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.SITE_SETTINGS -> {
            SiteSettingsScreen(
                currentHost = if (activeTab.isHome) null else activeTab.displayHost.lowercase().removePrefix("www."),
                siteSettings = siteSettings,
                defaultDesktopMode = settings.desktopModeDefault,
                onUpsertSiteSetting = viewModel::upsertSiteSetting,
                onDeleteSiteSetting = viewModel::deleteSiteSetting,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.USERSCRIPTS -> {
            UserscriptsScreen(
                userscripts = userscripts,
                onSaveUserscript = viewModel::saveUserscript,
                onDeleteUserscript = viewModel::deleteUserscript,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.PASSWORD_MANAGER -> {
            PasswordManagerScreen(
                credentials = credentials,
                currentHost = if (activeTab.isHome) null else activeTab.displayHost.lowercase().removePrefix("www."),
                currentUrl = if (activeTab.isHome) null else activeTab.url,
                onSaveCredential = viewModel::saveCredential,
                onDeleteCredential = viewModel::deleteCredential,
                onAutofillCredential = viewModel::autofillCredentialInActiveTab,
                onMessage = viewModel::notifyMessage,
                onExportPasswords = {
                    onExportCategories(setOf(BackupCategory.PASSWORDS))
                },
                onImportPasswords = onLaunchImportFilePicker,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.QR_SCANNER -> {
            QrScannerScreen(
                onQrScanned = { raw ->
                    viewModel.submitOmniboxInput(raw)
                    viewModel.navigateTo(BrowserDestination.BROWSER)
                },
                onMessage = viewModel::notifyMessage,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.READER_MODE -> {
            val article = readerArticle
            if (article != null) {
                ReaderModeScreen(
                    article = article,
                    textStyleOption = settings.textStyleOption,
                    onReadAloud = { title, text ->
                        viewModel.onTextExtractedForTts(title, text)
                    },
                    onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                )
            } else {
                LaunchedEffect(Unit) {
                    viewModel.navigateTo(BrowserDestination.BROWSER)
                }
            }
        }

        BrowserDestination.PAGE_SOURCE -> {
            val source = pageSource
            if (source != null) {
                PageSourceScreen(
                    sourceData = source,
                    onPreviewHtml = { src ->
                        viewModel.openHtmlPreview(
                            title = src.title.ifBlank { "Page HTML" },
                            html = src.html,
                            baseUrl = src.url
                        )
                    },
                    onMessage = viewModel::notifyMessage,
                    onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                )
            } else {
                LaunchedEffect(Unit) {
                    viewModel.navigateTo(BrowserDestination.BROWSER)
                }
            }
        }

        BrowserDestination.EXTENSIONS -> {
            ExtensionsScreen(
                extensions = extensions,
                installingExtId = installingExtensionId,
                onOpenChromeWebStore = {
                    viewModel.openUrlInNewTab(
                        url = "https://chromewebstore.google.com/",
                        incognito = false,
                        switchToTab = true
                    )
                },
                onInstallByIdOrUrl = viewModel::installExtensionFromChromeStore,
                onInstallFromLocalUri = viewModel::installExtensionFromLocalUri,
                onToggleExtension = viewModel::setExtensionEnabled,
                onOpenPopup = { ext, openOptions ->
                    onOpenExtensionPopup(ext to openOptions)
                },
                onDeleteExtension = viewModel::uninstallExtension,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.THEME_STUDIO -> {
            ThemeStudioScreen(
                settings = settings,
                onSetThemeMode = viewModel::setThemeMode,
                onSetOledBlackMode = viewModel::setOledBlackMode,
                onSetThemeAccent = viewModel::setThemeAccent,
                onSetCustomAccentArgb = viewModel::setCustomAccentArgb,
                onSetWallpaperStyle = viewModel::setWallpaperStyle,
                onPickCustomWallpaperUri = viewModel::setCustomWallpaperFromUri,
                onSetWallpaperDim = viewModel::setWallpaperDim,
                onSetWallpaperBlur = viewModel::setWallpaperBlur,
                onSetAnimatedWallpaper = viewModel::setAnimatedWallpaper,
                onSetAnimationStyle = viewModel::setAnimationStyle,
                onSetIconEffect = viewModel::setIconEffect,
                onSetUiTextScale = viewModel::setUiTextScale,
                onSetWebTextZoom = viewModel::setWebTextZoom,
                onSetTextStyleOption = viewModel::setTextStyleOption,
                onSetCornerStyle = viewModel::setCornerStyle,
                onSetSurfaceOpacity = viewModel::setSurfaceOpacity,
                onSetBottomAddressBar = viewModel::setBottomAddressBar,
                onSetSingleLineToolbar = viewModel::setSingleLineToolbar,
                onSetShowNavBack = viewModel::setShowNavBack,
                onSetShowNavForward = viewModel::setShowNavForward,
                onSetShowNavHome = viewModel::setShowNavHome,
                onSetShowNavDownload = viewModel::setShowNavDownload,
                onApplyPreset = viewModel::applyThemePreset,
                onResetDefaults = viewModel::resetThemeToDefaults,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.EQUALIZER_STUDIO -> {
            EqualizerStudioScreen(
                config = audioEffectConfig,
                status = audioDspStatus,
                isSoundTestPlaying = isSoundTestPlaying,
                onToggleSoundTest = onToggleSoundTest,
                onStopSoundTest = onStopSoundTest,
                onSetEnabled = viewModel::setEqEnabled,
                onSetBandCount = viewModel::setEqBandCount,
                onUpdateBandGain = viewModel::updateEqBandGain,
                onSelectPreset = viewModel::selectEqPreset,
                onSaveCustomPreset = viewModel::saveCustomEqPreset,
                onDeleteCustomPreset = viewModel::deleteCustomEqPreset,
                onToggleSpeaker = viewModel::toggleSurroundSpeaker,
                onSetSpeakerMask = viewModel::setSurroundSpeakerMask,
                onSetBassBoost = viewModel::setEqBassBoost,
                onSetVirtualizer3D = viewModel::setEqVirtualizer3D,
                onSetLoudnessGain = viewModel::setEqLoudnessGain,
                onSetReverbRoom = viewModel::setEqReverbRoom,
                onResetAll = viewModel::resetEqAnd3D,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.DOCUMENT_READER -> {
            DocumentReaderScreen(
                state = documentReaderState,
                onOpenDocumentUri = { uri, mime -> viewModel.openDocumentUri(uri, mime) },
                onMessage = viewModel::notifyMessage,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }

        BrowserDestination.HTML_PREVIEW -> {
            HtmlPreviewScreen(
                state = htmlPreviewState,
                audioEffectConfig = audioEffectConfig,
                onCodeChanged = viewModel::updateHtmlPreviewCode,
                onOpenHtmlUri = { uri -> viewModel.openHtmlPreviewFromUri(uri) },
                onOpenInBrowserTab = { url ->
                    viewModel.openUrlInNewTab(url, incognito = false, switchToTab = true)
                },
                onMessage = viewModel::notifyMessage,
                onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
            )
        }
    }
}
