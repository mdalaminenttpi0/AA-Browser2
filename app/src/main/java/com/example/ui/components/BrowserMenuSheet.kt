package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddHome
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Javascript
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.browser.BrowserTab
import com.example.data.local.ExtensionEntity
import com.example.data.prefs.BrowserSettings
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDSphere

data class BrowserMenuCallbacks(
    val onNewTab: (Boolean) -> Unit,
    val onCloneTab: () -> Unit,
    val onReopenClosedTab: () -> Unit,
    val onToggleMuteTab: () -> Unit,
    val onBackgroundPlayToggle: (Boolean) -> Unit,
    val onViewPageSource: () -> Unit,
    val onViewPageSourceWith: () -> Unit,
    val onPrintPage: () -> Unit,
    val onSavePage: () -> Unit,
    val onOpenSavedPages: () -> Unit,
    val onFindInPage: () -> Unit,
    val onCopyLink: () -> Unit,
    val onCopyAllTabLinks: () -> Unit,
    val onAddToHomescreen: () -> Unit,
    val onOpenBookmarks: () -> Unit,
    val onOpenHistory: () -> Unit,
    val onShareLink: () -> Unit,
    val onShareLinkToBrowser: () -> Unit,
    val onToggleDarkMode: (Boolean) -> Unit,
    val onToggleDesktopMode: (Boolean) -> Unit,
    val onToggleJavaScript: (Boolean) -> Unit,
    val onToggleBookmark: () -> Unit,
    val onAddToShortcuts: () -> Unit,
    val onBookmarkAllTabs: () -> Unit,
    val onReaderMode: () -> Unit,
    val onToggleForceContextMenu: (Boolean) -> Unit,
    val onManageAdblockFilters: () -> Unit,
    val onOpenSiteSettings: () -> Unit,
    val onOpenUserscripts: () -> Unit,
    val onOpenExtensions: () -> Unit,
    val onOpenExtensionPopup: (ExtensionEntity) -> Unit,
    val onOpenThemeStudio: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenAbout: () -> Unit,
    val onOpenPasswordManager: () -> Unit,
    val onOpenCustomDns: () -> Unit,
    val onRememberTabsAndExit: () -> Unit,
    val onExitBrowser: () -> Unit,
    val onToggleBlockAds: (Boolean) -> Unit,
    val onToggleDisableAdblockOnSite: (Boolean) -> Unit,
    val onHideElement: () -> Unit,
    val onToggleCaptureMedia: (Boolean) -> Unit,
    val onViewPageResources: () -> Unit,
    val onTranslatePage: () -> Unit,
    val onOpenInApp: () -> Unit,
    val onScanQrCode: () -> Unit,
    val onImportCookies: () -> Unit,
    val onLoginExternalBrowser: () -> Unit,
    val onOpenGrabber: () -> Unit,
    val onOpenClipboardLinks: () -> Unit,
    val onClearBrowsingData: () -> Unit,
    val onReadWebpageAloud: () -> Unit,
    val onForceVideoFullscreen: () -> Unit,
    val onEnterPip: () -> Unit,
    val onOpenDownloads: () -> Unit,
    val onToggleBottomToolbar: (Boolean) -> Unit,
    val onToggleSingleLineToolbar: (Boolean) -> Unit,
    val onOpenDocumentReader: () -> Unit,
    val onOpenHtmlPreview: () -> Unit = {},
    val onOpenIconEffects: () -> Unit = {},
    val onOpenEqualizerStudio: () -> Unit = {}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(
    activeTab: BrowserTab,
    settings: BrowserSettings,
    extensions: List<ExtensionEntity>,
    canReopenClosedTab: Boolean,
    isDarkTheme: Boolean,
    isBookmarked: Boolean,
    isSiteAllowlisted: Boolean,
    callbacks: BrowserMenuCallbacks,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Top quick-access grid
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MenuQuickTile(Icons.Rounded.Add, "New Tab", { onDismiss(); callbacks.onNewTab(false) }, Modifier.weight(1f))
                MenuQuickTile(Icons.Rounded.VisibilityOff, "Private", { onDismiss(); callbacks.onNewTab(true) }, Modifier.weight(1f))
                MenuQuickTile(Icons.Rounded.Bookmarks, "Bookmarks", { onDismiss(); callbacks.onOpenBookmarks() }, Modifier.weight(1f))
                MenuQuickTile(Icons.Rounded.Download, "Downloads", { onDismiss(); callbacks.onOpenDownloads() }, Modifier.weight(1f))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Media & Playback
            if (!activeTab.isHome) {
                MenuCheckItem(
                    icon = if (activeTab.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    title = "Mute site audio",
                    checked = activeTab.isMuted,
                    onCheckedChange = { callbacks.onToggleMuteTab() }
                )
            }
            MenuCheckItem(Icons.Rounded.Headphones, "Background play", settings.backgroundPlayEnabled) {
                callbacks.onBackgroundPlayToggle(it)
            }
            MenuCheckItem(Icons.Rounded.VideoLibrary, "Capture audio/video", settings.captureMediaEnabled) {
                callbacks.onToggleCaptureMedia(it)
            }
            MenuItem(Icons.Rounded.GraphicEq, "Equalizer & 3D Sound (${settings.audioEffectConfig.bandCount.title})") {
                onDismiss(); callbacks.onOpenEqualizerStudio()
            }
            MenuItem(Icons.Rounded.SaveAlt, "Grabber") { onDismiss(); callbacks.onOpenGrabber() }
            if (!activeTab.isHome) {
                MenuItem(Icons.Rounded.RecordVoiceOver, "Read webpage aloud") { onDismiss(); callbacks.onReadWebpageAloud() }
                MenuItem(Icons.Rounded.Fullscreen, "Force video fullscreen") { onDismiss(); callbacks.onForceVideoFullscreen() }
            }
            MenuItem(Icons.Rounded.PictureInPictureAlt, "Enter picture-in-picture") { onDismiss(); callbacks.onEnterPip() }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Adblock & Privacy
            MenuBadgeCheckItem(
                icon = Icons.Rounded.Block,
                title = "Block Ads",
                badgeCount = activeTab.blockedCount,
                checked = settings.adBlockEnabled,
                onCheckedChange = callbacks.onToggleBlockAds
            )
            if (!activeTab.isHome) {
                MenuCheckItem(
                    icon = Icons.Rounded.Shield,
                    title = "Disable Adblocker on this website",
                    checked = isSiteAllowlisted,
                    onCheckedChange = callbacks.onToggleDisableAdblockOnSite
                )
                MenuItem(Icons.Rounded.HideImage, "Hide element") { onDismiss(); callbacks.onHideElement() }
            }
            MenuItem(Icons.Rounded.Public, "Manage adblock hosts & filters") { onDismiss(); callbacks.onManageAdblockFilters() }
            MenuItem(Icons.Rounded.Tune, "Site settings list") { onDismiss(); callbacks.onOpenSiteSettings() }
            MenuItem(Icons.Rounded.Key, "Password manager") { onDismiss(); callbacks.onOpenPasswordManager() }
            MenuItem(Icons.Rounded.Dns, "Connect custom DNS") { onDismiss(); callbacks.onOpenCustomDns() }
            MenuItem(Icons.Rounded.CleaningServices, "Clear browsing data") { onDismiss(); callbacks.onClearBrowsingData() }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Page & Display Toggles
            MenuCheckItem(Icons.Rounded.DarkMode, "Dark mode", isDarkTheme) {
                callbacks.onToggleDarkMode(it)
            }
            MenuCheckItem(Icons.Rounded.DesktopWindows, "Desktop mode (off = Mobile)", activeTab.isDesktopMode) {
                callbacks.onToggleDesktopMode(it)
            }
            MenuCheckItem(Icons.Rounded.Javascript, "Enable JavaScript", settings.javaScriptEnabled) {
                callbacks.onToggleJavaScript(it)
            }
            MenuCheckItem(Icons.Rounded.Menu, "Force context menu (long press)", settings.forceContextMenuEnabled) {
                callbacks.onToggleForceContextMenu(it)
            }
            MenuCheckItem(Icons.Rounded.SwapVert, "Bottom address & navigation bar", settings.bottomAddressBar) {
                callbacks.onToggleBottomToolbar(it)
            }
            MenuCheckItem(Icons.Rounded.Tune, "Single-line address & nav bar", settings.singleLineToolbar) {
                callbacks.onToggleSingleLineToolbar(it)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Page Tools & Sharing
            if (!activeTab.isHome) {
                MenuItem(Icons.Rounded.FindInPage, "Find in Page") { onDismiss(); callbacks.onFindInPage() }
                MenuItem(Icons.AutoMirrored.Rounded.MenuBook, "Reader Mode") { onDismiss(); callbacks.onReaderMode() }
                MenuItem(Icons.Rounded.Translate, "Translate page") { onDismiss(); callbacks.onTranslatePage() }
                MenuItem(Icons.Rounded.Code, "View page source") { onDismiss(); callbacks.onViewPageSource() }
                MenuItem(Icons.AutoMirrored.Rounded.OpenInNew, "View page source with") { onDismiss(); callbacks.onViewPageSourceWith() }
                MenuItem(Icons.Rounded.Layers, "View Page Resources") { onDismiss(); callbacks.onViewPageResources() }
                MenuItem(Icons.Rounded.Print, "Print page") { onDismiss(); callbacks.onPrintPage() }
                MenuItem(Icons.Rounded.Save, "Save page") { onDismiss(); callbacks.onSavePage() }
                MenuItem(Icons.Rounded.ContentCopy, "Copy link") { onDismiss(); callbacks.onCopyLink() }
                MenuItem(Icons.Rounded.Share, "Share link") { onDismiss(); callbacks.onShareLink() }
                MenuItem(Icons.Rounded.OpenInBrowser, "Share link to browser") { onDismiss(); callbacks.onShareLinkToBrowser() }
                MenuItem(Icons.Rounded.Apps, "Open in App") { onDismiss(); callbacks.onOpenInApp() }
                MenuItem(Icons.Rounded.OpenInBrowser, "Login using external browser") { onDismiss(); callbacks.onLoginExternalBrowser() }
                MenuItem(Icons.Rounded.Cookie, "Import cookies") { onDismiss(); callbacks.onImportCookies() }
                MenuItem(Icons.Rounded.InstallMobile, "Add to Homescreen") { onDismiss(); callbacks.onAddToHomescreen() }
                MenuItem(
                    icon = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkAdd,
                    title = if (isBookmarked) "Remove Bookmark" else "Add Bookmark"
                ) { onDismiss(); callbacks.onToggleBookmark() }
                MenuItem(Icons.Rounded.AddHome, "Add to Shortcuts") { onDismiss(); callbacks.onAddToShortcuts() }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Tabs, Library & Tools
            MenuItem(Icons.Rounded.FileCopy, "Clone Tab") { onDismiss(); callbacks.onCloneTab() }
            if (canReopenClosedTab) {
                MenuItem(Icons.Rounded.Restore, "Reopen closed tab") {
                    onDismiss(); callbacks.onReopenClosedTab()
                }
            }
            MenuItem(Icons.Rounded.ContentCopy, "Copy all tab links") { onDismiss(); callbacks.onCopyAllTabLinks() }
            MenuItem(Icons.Rounded.Star, "Bookmark all tabs") { onDismiss(); callbacks.onBookmarkAllTabs() }
            MenuItem(Icons.Rounded.ContentPasteGo, "Open tab for all links available in clipboard") {
                onDismiss(); callbacks.onOpenClipboardLinks()
            }
            MenuItem(Icons.Rounded.QrCodeScanner, "Scan QR code") { onDismiss(); callbacks.onScanQrCode() }
            MenuItem(Icons.AutoMirrored.Rounded.MenuBook, "Document Reader (PDF, Word, Excel, PPT)") {
                onDismiss(); callbacks.onOpenDocumentReader()
            }
            MenuItem(Icons.Rounded.Visibility, "HTML Preview (Live Editor & Viewer)") {
                onDismiss(); callbacks.onOpenHtmlPreview()
            }
            MenuItem(Icons.Rounded.SaveAlt, "Saved pages") { onDismiss(); callbacks.onOpenSavedPages() }
            MenuItem(Icons.Rounded.History, "History") { onDismiss(); callbacks.onOpenHistory() }
            MenuItem(Icons.Rounded.Code, "Userscripts") { onDismiss(); callbacks.onOpenUserscripts() }
            val enabledExtCount = extensions.count { it.enabled }
            MenuItem(
                icon = Icons.Rounded.Extension,
                title = if (enabledExtCount > 0) "Extensions ($enabledExtCount active)" else "Extensions (Chrome Web Store)"
            ) { onDismiss(); callbacks.onOpenExtensions() }
            extensions.filter { it.enabled && (!it.popupPath.isNullOrBlank() || !it.optionsPath.isNullOrBlank()) }
                .forEach { ext ->
                    MenuItem(
                        icon = Icons.Rounded.Tune,
                        title = "Open ${ext.name}"
                    ) {
                        onDismiss()
                        callbacks.onOpenExtensionPopup(ext)
                    }
                }
            MenuItem(Icons.Rounded.AutoAwesome, "App icon & animation (${settings.iconEffect.label})") {
                onDismiss(); callbacks.onOpenIconEffects()
            }
            MenuItem(Icons.Rounded.Palette, "Theme Studio (Wallpaper, Fonts & Animations)") {
                onDismiss(); callbacks.onOpenThemeStudio()
            }
            MenuItem(Icons.Rounded.Settings, stringResource(R.string.settings_title)) { onDismiss(); callbacks.onOpenSettings() }
            MenuItem(Icons.Rounded.Info, "About") { onDismiss(); callbacks.onOpenAbout() }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            MenuItem(Icons.AutoMirrored.Rounded.ExitToApp, "Remember tabs & Exit Browser") {
                onDismiss(); callbacks.onRememberTabsAndExit()
            }
            MenuItem(Icons.AutoMirrored.Rounded.ExitToApp, "Exit Browser") {
                onDismiss(); callbacks.onExitBrowser()
            }
        }
    }
}

@Composable
private fun MenuQuickTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .threeDSphere(
                    baseColor = MaterialTheme.colorScheme.primaryContainer,
                    isDark = LocalBrowserColors.current.isDark,
                    shadowOffsetFactor = 0.14f
                )
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun MenuItem(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MenuCheckItem(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MenuBadgeCheckItem(
    icon: ImageVector,
    title: String,
    badgeCount: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BadgedBox(
            badge = {
                if (badgeCount > 0) {
                    Badge { Text(badgeCount.toString()) }
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(text = title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}
