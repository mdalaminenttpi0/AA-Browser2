package com.example.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.browser.BackupCategory
import com.example.browser.BackupFileFormat
import com.example.browser.BrowserDestination
import com.example.browser.BrowserTab
import com.example.browser.BrowserViewModel
import com.example.browser.HiddenLinkGuard
import com.example.browser.LinkContextAction
import com.example.browser.PendingCredentialPrompt
import com.example.browser.PendingHiddenLinkPrompt
import com.example.browser.PendingImportReview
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
import com.example.ui.components.AboutBrowserDialog
import com.example.ui.components.BrowserIconEffectSelectorSheet
import com.example.ui.components.BrowserMenuCallbacks
import com.example.ui.components.BrowserMenuSheet
import com.example.ui.components.CustomDnsDialog
import com.example.ui.components.ExportBackupDialog
import com.example.ui.components.ExtensionPopupSheet
import com.example.ui.components.GrabberAndResourcesSheet
import com.example.ui.components.ImportCookiesDialog
import com.example.ui.components.ImportPreviewDialog
import com.example.ui.components.PrivacyShieldSheet
import com.example.ui.components.TranslatePageDialog

@Composable
internal fun AABrowseDialogsAndPrompts(
    context: Context,
    viewModel: BrowserViewModel,
    activeTab: BrowserTab,
    tabs: List<BrowserTab>,
    settings: BrowserSettings,
    siteSettings: List<SiteSettingEntity>,
    extensions: List<ExtensionEntity>,
    canReopenClosedTab: Boolean,
    isDarkTheme: Boolean,
    isBookmarked: Boolean,
    isSiteAllowlisted: Boolean,
    menuCallbacks: BrowserMenuCallbacks,
    showShieldSheet: Boolean,
    onDismissShieldSheet: () -> Unit,
    showMenuSheet: Boolean,
    onDismissMenuSheet: () -> Unit,
    activeExtensionPopup: Pair<ExtensionEntity, Boolean>?,
    onDismissExtensionPopup: () -> Unit,
    showResourcesSheet: Boolean,
    resourcesMediaOnly: Boolean,
    onDismissResourcesSheet: () -> Unit,
    showDnsDialog: Boolean,
    onDismissDnsDialog: () -> Unit,
    showTranslateDialog: Boolean,
    onDismissTranslateDialog: () -> Unit,
    showCookiesDialog: Boolean,
    onDismissCookiesDialog: () -> Unit,
    showAboutDialog: Boolean,
    onDismissAboutDialog: () -> Unit,
    showIconEffectSheet: Boolean,
    onDismissIconEffectSheet: () -> Unit,
    showClearDataDialog: Boolean,
    onDismissClearDataDialog: () -> Unit,
    pendingLinkAction: LinkContextAction?,
    onDismissLinkAction: () -> Unit,
    pendingCredentialPrompt: PendingCredentialPrompt?,
    pendingHiddenLinkPrompt: PendingHiddenLinkPrompt?,
    onDismissHiddenLinkPrompt: () -> Unit,
    exportDialogInitialCategories: Set<BackupCategory>?,
    onDismissExportDialog: () -> Unit,
    onConfirmExport: (Set<BackupCategory>, BackupFileFormat) -> Unit,
    bookmarks: List<BookmarkEntity>,
    shortcuts: List<ShortcutEntity>,
    credentials: List<SavedCredentialEntity>,
    history: List<HistoryEntity>,
    userscripts: List<UserscriptEntity>,
    customAdRules: List<CustomAdRuleEntity>,
    cosmeticRules: List<CosmeticRuleEntity>,
    pendingImportReview: PendingImportReview?
) {
    if (showShieldSheet) {
        PrivacyShieldSheet(
            activeTab = activeTab,
            adBlockEnabled = settings.adBlockEnabled,
            totalAdsBlocked = settings.totalAdsBlocked,
            isSiteAllowlisted = isSiteAllowlisted,
            onToggleGlobalAdBlock = viewModel::setAdBlockEnabled,
            onToggleSiteAllowlist = viewModel::toggleAllowlistForHost,
            onOpenSettings = { viewModel.navigateTo(BrowserDestination.SETTINGS) },
            onDismiss = onDismissShieldSheet
        )
    }

    if (showMenuSheet) {
        val cleanHost = activeTab.displayHost.lowercase().removePrefix("www.")
        val siteOverride = if (activeTab.isHome) null else siteSettings.firstOrNull {
            it.host.equals(cleanHost, ignoreCase = true)
        }
        val effectiveMenuTab = activeTab.copy(
            isDesktopMode = siteOverride?.desktopMode ?: activeTab.isDesktopMode
        )
        val effectiveMenuSettings = settings.copy(
            javaScriptEnabled = siteOverride?.jsEnabled ?: settings.javaScriptEnabled,
            forceContextMenuEnabled = siteOverride?.forceContextMenu ?: settings.forceContextMenuEnabled
        )
        BrowserMenuSheet(
            activeTab = effectiveMenuTab,
            settings = effectiveMenuSettings,
            extensions = extensions,
            canReopenClosedTab = canReopenClosedTab,
            isDarkTheme = isDarkTheme,
            isBookmarked = isBookmarked,
            isSiteAllowlisted = isSiteAllowlisted,
            callbacks = menuCallbacks,
            onDismiss = onDismissMenuSheet
        )
    }

    activeExtensionPopup?.let { (ext, openOptions) ->
        ExtensionPopupSheet(
            extension = ext,
            openOptions = openOptions,
            activeTabUrl = activeTab.url,
            activeTabTitle = activeTab.title,
            onOpenTab = { url -> viewModel.openUrlInNewTab(url, incognito = false) },
            onSendMessageToActiveTab = viewModel::sendExtensionMessageToActiveTab,
            onDismiss = onDismissExtensionPopup
        )
    }

    if (showResourcesSheet) {
        GrabberAndResourcesSheet(
            title = if (resourcesMediaOnly) "Media Grabber" else "Page Resources",
            resources = activeTab.capturedResources,
            mediaOnlyDefault = resourcesMediaOnly,
            onDownloadUrl = { url -> viewModel.startDownload(url) },
            onOpenInNewTab = { url -> viewModel.openUrlInNewTab(url, incognito = false) },
            onMessage = viewModel::notifyMessage,
            onDismiss = onDismissResourcesSheet
        )
    }

    if (showDnsDialog) {
        CustomDnsDialog(
            currentProvider = settings.dnsProvider,
            currentCustomUrl = settings.customDnsUrl,
            currentHost = if (activeTab.isHome) null else activeTab.displayHost,
            onSaveDns = { provider, customUrl ->
                viewModel.setDnsConfig(provider, customUrl)
                viewModel.notifyMessage("Custom DNS set to ${provider.label}")
            },
            onDismiss = onDismissDnsDialog
        )
    }

    if (showTranslateDialog) {
        TranslatePageDialog(
            onSelectLanguage = { langCode -> viewModel.translateCurrentPage(langCode) },
            onDismiss = onDismissTranslateDialog
        )
    }

    if (showCookiesDialog) {
        ImportCookiesDialog(
            host = activeTab.displayHost,
            onImport = { raw -> viewModel.importCookiesForCurrentSite(raw) },
            onDismiss = onDismissCookiesDialog
        )
    }

    if (showAboutDialog) {
        AboutBrowserDialog(
            totalAdsBlocked = settings.totalAdsBlocked,
            iconEffect = settings.iconEffect,
            onDismiss = onDismissAboutDialog
        )
    }

    if (showIconEffectSheet) {
        BrowserIconEffectSelectorSheet(
            currentEffect = settings.iconEffect,
            onSelect = viewModel::setIconEffect,
            onDismiss = onDismissIconEffectSheet
        )
    }

    if (showClearDataDialog) {
        AlertDialog(
            onDismissRequest = onDismissClearDataDialog,
            title = { Text("Clear Browsing Data?") },
            text = {
                Text("This will clear your browsing history, cookies, and cached web files. Bookmarks and downloads stay intact.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllBrowsingData()
                        onDismissClearDataDialog()
                    }
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissClearDataDialog) { Text("Cancel") }
            }
        )
    }

    pendingLinkAction?.let { linkAction ->
        AlertDialog(
            onDismissRequest = onDismissLinkAction,
            title = {
                Text(text = if (linkAction.isImage) "Image Options" else "Link Options")
            },
            text = {
                Text(
                    text = linkAction.url,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            confirmButton = {
                Column {
                    TextButton(
                        onClick = {
                            viewModel.openUrlInNewTab(linkAction.url, incognito = false)
                            onDismissLinkAction()
                        }
                    ) { Text("Open in New Tab") }
                    TextButton(
                        onClick = {
                            viewModel.openUrlInNewTab(linkAction.url, incognito = true)
                            onDismissLinkAction()
                        }
                    ) { Text("Open in Private Tab") }
                    TextButton(
                        onClick = {
                            viewModel.startDownload(linkAction.url)
                            onDismissLinkAction()
                        }
                    ) { Text(if (linkAction.isImage) "Download Image" else "Download Link") }
                    TextButton(
                        onClick = {
                            copyToClipboard(context, "URL", linkAction.url)
                            viewModel.notifyMessage("Link copied to clipboard")
                            onDismissLinkAction()
                        }
                    ) { Text("Copy Link") }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissLinkAction) { Text("Cancel") }
            }
        )
    }

    pendingCredentialPrompt?.let { prompt ->
        SaveCredentialPromptDialog(
            prompt = prompt,
            onSave = { hostInput, userInput, passInput ->
                viewModel.confirmSavePendingCredential(hostInput, userInput, passInput)
            },
            onDismiss = viewModel::dismissPendingCredential
        )
    }

    pendingHiddenLinkPrompt?.let { prompt ->
        HiddenLinkPermissionDialog(
            prompt = prompt,
            onAllow = {
                val targetTab = tabs.firstOrNull { it.id == prompt.tabId } ?: activeTab
                viewModel.openUrlInNewTab(
                    url = prompt.hiddenUrl,
                    incognito = targetTab.isIncognito,
                    switchToTab = true
                )
                onDismissHiddenLinkPrompt()
            },
            onDeny = {
                val mainToOpen = prompt.mainUrl
                val targetTabId = prompt.tabId
                onDismissHiddenLinkPrompt()
                if (!mainToOpen.isNullOrBlank()) {
                    viewModel.openBypassedUrlInTab(targetTabId, mainToOpen)
                }
            },
            onDismissRequest = onDismissHiddenLinkPrompt
        )
    }

    exportDialogInitialCategories?.let { initialCats ->
        val counts = remember(
            bookmarks,
            shortcuts,
            credentials,
            history,
            userscripts,
            customAdRules,
            siteSettings,
            cosmeticRules
        ) {
            mapOf(
                BackupCategory.BOOKMARKS to bookmarks.size,
                BackupCategory.SPEED_DIAL to shortcuts.size,
                BackupCategory.PASSWORDS to credentials.size,
                BackupCategory.HISTORY to history.size,
                BackupCategory.USERSCRIPTS to userscripts.size,
                BackupCategory.AD_RULES to customAdRules.size,
                BackupCategory.SITE_SETTINGS to siteSettings.size,
                BackupCategory.COSMETIC_RULES to cosmeticRules.size,
                BackupCategory.SETTINGS to 1
            )
        }
        ExportBackupDialog(
            initialCategories = initialCats,
            itemCounts = counts,
            onConfirmExport = onConfirmExport,
            onDismiss = onDismissExportDialog
        )
    }

    pendingImportReview?.let { review ->
        ImportPreviewDialog(
            review = review,
            onConfirmImport = { selectedCategories, mode ->
                viewModel.confirmImportBackup(selectedCategories, mode)
            },
            onDismiss = viewModel::dismissPendingImportReview
        )
    }
}

@Composable
private fun SaveCredentialPromptDialog(
    prompt: PendingCredentialPrompt,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var hostInput by remember(prompt) { mutableStateOf(prompt.host) }
    var userInput by remember(prompt) { mutableStateOf(prompt.username) }
    var passInput by remember(prompt) { mutableStateOf(prompt.password) }
    var revealPass by remember(prompt) { mutableStateOf(false) }
    val isUpdate = prompt.existingCredentialId != null

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Key, contentDescription = null) },
        title = {
            Text(if (isUpdate) "Update Saved Password?" else "Save Login Details?")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isUpdate) {
                        "Update the saved password for ${prompt.host}?"
                    } else {
                        "Save your username and password for future autofill, editing, or removal in Password Manager."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it },
                    singleLine = true,
                    label = { Text("Website") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = userInput,
                    onValueChange = { userInput = it },
                    singleLine = true,
                    label = { Text("Username / Email") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_login_username_input")
                )
                OutlinedTextField(
                    value = passInput,
                    onValueChange = { passInput = it },
                    singleLine = true,
                    visualTransformation = if (revealPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { revealPass = !revealPass }) {
                            Icon(
                                imageVector = if (revealPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle password visibility"
                            )
                        }
                    },
                    label = { Text("Password") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_login_password_input")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(hostInput, userInput, passInput) },
                enabled = hostInput.isNotBlank() && userInput.isNotBlank() && passInput.isNotBlank(),
                modifier = Modifier.testTag("confirm_save_login_button")
            ) {
                Text(if (isUpdate) "Update" else "Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_save_login_button")
            ) {
                Text("Not now")
            }
        }
    )
}

@Composable
private fun HiddenLinkPermissionDialog(
    prompt: PendingHiddenLinkPrompt,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val hiddenHost = HiddenLinkGuard.extractHost(prompt.hiddenUrl) ?: prompt.hiddenUrl
    val mainHost = prompt.mainUrl?.let { HiddenLinkGuard.extractHost(it) ?: it }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(stringResource(R.string.hidden_link_dialog_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "This page attempted to open a hidden link:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = hiddenHost,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = HiddenLinkGuard.formatDisplayHostAndPath(prompt.hiddenUrl),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!prompt.mainUrl.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Main link (${mainHost ?: ""})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = HiddenLinkGuard.formatDisplayHostAndPath(prompt.mainUrl),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = "Choose Yes to open the hidden link in a new tab, or No to block it and open the main link.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Choose Yes to open this hidden link in a new tab, or No to block it and stay on this page.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onAllow,
                modifier = Modifier.testTag("hidden_link_allow_button")
            ) {
                Text(stringResource(R.string.hidden_link_yes_open_new_tab))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDeny,
                modifier = Modifier.testTag("hidden_link_deny_button")
            ) {
                Text(
                    if (!prompt.mainUrl.isNullOrBlank()) {
                        stringResource(R.string.hidden_link_no_open_main)
                    } else {
                        stringResource(R.string.hidden_link_no_block)
                    }
                )
            }
        },
        modifier = Modifier.testTag("hidden_link_permission_dialog")
    )
}
