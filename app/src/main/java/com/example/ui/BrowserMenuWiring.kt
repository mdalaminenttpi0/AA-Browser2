package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import com.example.browser.BrowserDestination
import com.example.browser.BrowserTab
import com.example.browser.BrowserViewModel
import com.example.browser.HOME_URL
import com.example.data.local.ExtensionEntity
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.ThemeMode
import com.example.ui.components.BrowserMenuCallbacks

@Composable
internal fun rememberBrowserMenuCallbacks(
    context: Context,
    viewModel: BrowserViewModel,
    activeTab: BrowserTab,
    tabs: List<BrowserTab>,
    settings: BrowserSettings,
    isDarkTheme: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onSetPendingExternalSource: (Boolean) -> Unit,
    onShowFindBar: () -> Unit,
    onOpenLibraryTab: (Int) -> Unit,
    onOpenExtensionPopup: (ExtensionEntity) -> Unit,
    onShowAboutDialog: () -> Unit,
    onShowDnsDialog: () -> Unit,
    onOpenResources: (mediaOnly: Boolean) -> Unit,
    onShowTranslateDialog: () -> Unit,
    onShowCookiesDialog: () -> Unit,
    onShowClearDataDialog: () -> Unit,
    onShowIconEffectSheet: () -> Unit,
    onExitApp: (removeTask: Boolean) -> Unit
): BrowserMenuCallbacks = remember(activeTab, settings, isDarkTheme, tabs) {
    BrowserMenuCallbacks(
        onNewTab = { incognito -> viewModel.openUrlInNewTab(HOME_URL, incognito = incognito) },
        onCloneTab = { viewModel.cloneCurrentTab() },
        onReopenClosedTab = { viewModel.reopenLastClosedTab() },
        onToggleMuteTab = { viewModel.toggleMuteForActiveTab() },
        onBackgroundPlayToggle = { enabled ->
            if (enabled &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                onRequestNotificationPermission()
            }
            viewModel.setBackgroundPlayEnabled(enabled)
        },
        onViewPageSource = {
            onSetPendingExternalSource(false)
            viewModel.requestPageSource()
        },
        onViewPageSourceWith = {
            onSetPendingExternalSource(true)
            viewModel.requestPageSource()
        },
        onPrintPage = { viewModel.requestPrintCurrentPage() },
        onSavePage = { viewModel.saveCurrentPageOffline() },
        onOpenSavedPages = { viewModel.navigateTo(BrowserDestination.SAVED_PAGES) },
        onFindInPage = onShowFindBar,
        onCopyLink = {
            copyToClipboard(context, "URL", activeTab.url)
            viewModel.notifyMessage("Link copied to clipboard")
        },
        onCopyAllTabLinks = {
            val links = tabs.filterNot { it.isHome }.map { it.url }
            if (links.isEmpty()) {
                viewModel.notifyMessage("No web pages open to copy")
            } else {
                copyToClipboard(context, "Tab Links", links.joinToString("\n"))
                viewModel.notifyMessage("Copied ${links.size} tab link(s)")
            }
        },
        onAddToHomescreen = {
            pinShortcutToHomescreen(
                context = context,
                title = activeTab.title.ifBlank { activeTab.displayHost },
                url = activeTab.url,
                onMessage = viewModel::notifyMessage
            )
        },
        onOpenBookmarks = {
            onOpenLibraryTab(0)
            viewModel.navigateTo(BrowserDestination.LIBRARY)
        },
        onOpenHistory = {
            onOpenLibraryTab(1)
            viewModel.navigateTo(BrowserDestination.LIBRARY)
        },
        onShareLink = {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                putExtra(Intent.EXTRA_TEXT, activeTab.url)
            }
            context.startActivity(Intent.createChooser(shareIntent, activeTab.title))
        },
        onShareLinkToBrowser = {
            openUrlInExternalBrowser(
                context = context,
                url = activeTab.url,
                chooserTitle = "Open link in browser",
                onMessage = viewModel::notifyMessage
            )
        },
        onToggleDarkMode = { dark ->
            viewModel.setThemeMode(if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
        },
        onToggleDesktopMode = { viewModel.toggleDesktopModeForActiveTab() },
        onToggleJavaScript = { viewModel.setJavaScriptEnabled(it) },
        onToggleBookmark = { viewModel.toggleBookmarkForCurrentTab() },
        onAddToShortcuts = { viewModel.addCurrentTabToShortcuts() },
        onBookmarkAllTabs = { viewModel.bookmarkAllOpenTabs() },
        onReaderMode = { viewModel.requestReaderMode() },
        onToggleForceContextMenu = { viewModel.setForceContextMenuEnabled(it) },
        onManageAdblockFilters = { viewModel.navigateTo(BrowserDestination.ADBLOCK_FILTERS) },
        onOpenSiteSettings = { viewModel.navigateTo(BrowserDestination.SITE_SETTINGS) },
        onOpenUserscripts = { viewModel.navigateTo(BrowserDestination.USERSCRIPTS) },
        onOpenExtensions = { viewModel.navigateTo(BrowserDestination.EXTENSIONS) },
        onOpenExtensionPopup = onOpenExtensionPopup,
        onOpenThemeStudio = { viewModel.navigateTo(BrowserDestination.THEME_STUDIO) },
        onOpenSettings = { viewModel.navigateTo(BrowserDestination.SETTINGS) },
        onOpenAbout = onShowAboutDialog,
        onOpenPasswordManager = { viewModel.navigateTo(BrowserDestination.PASSWORD_MANAGER) },
        onOpenCustomDns = onShowDnsDialog,
        onRememberTabsAndExit = {
            viewModel.prepareExit(rememberTabs = true)
            onExitApp(false)
        },
        onExitBrowser = {
            viewModel.prepareExit(rememberTabs = false)
            onExitApp(true)
        },
        onToggleBlockAds = { viewModel.setAdBlockEnabled(it) },
        onToggleDisableAdblockOnSite = {
            if (!activeTab.isHome) {
                viewModel.toggleAllowlistForHost(activeTab.displayHost)
            }
        },
        onHideElement = { viewModel.toggleElementPicker() },
        onToggleCaptureMedia = { viewModel.setCaptureMediaEnabled(it) },
        onViewPageResources = { onOpenResources(false) },
        onTranslatePage = onShowTranslateDialog,
        onOpenInApp = {
            openUrlInNativeApp(
                context = context,
                url = activeTab.url,
                onMessage = viewModel::notifyMessage
            )
        },
        onScanQrCode = { viewModel.navigateTo(BrowserDestination.QR_SCANNER) },
        onImportCookies = onShowCookiesDialog,
        onLoginExternalBrowser = {
            openUrlInExternalBrowser(
                context = context,
                url = activeTab.url,
                chooserTitle = "Login using external browser",
                onMessage = viewModel::notifyMessage
            )
        },
        onOpenGrabber = { onOpenResources(true) },
        onOpenClipboardLinks = {
            val links = extractLinksFromClipboard(context)
            viewModel.openLinksInNewTabs(links)
        },
        onClearBrowsingData = onShowClearDataDialog,
        onReadWebpageAloud = { viewModel.requestReadAloud() },
        onForceVideoFullscreen = { viewModel.forceVideoFullscreen() },
        onEnterPip = {
            enterPictureInPicture(context, viewModel::notifyMessage)
        },
        onOpenDownloads = { viewModel.navigateTo(BrowserDestination.DOWNLOADS) },
        onToggleBottomToolbar = viewModel::setBottomAddressBar,
        onToggleSingleLineToolbar = viewModel::setSingleLineToolbar,
        onOpenDocumentReader = { viewModel.openDocumentReaderEmpty() },
        onOpenHtmlPreview = { viewModel.openHtmlPreview() },
        onOpenIconEffects = onShowIconEffectSheet,
        onOpenEqualizerStudio = { viewModel.navigateTo(BrowserDestination.EQUALIZER_STUDIO) }
    )
}
