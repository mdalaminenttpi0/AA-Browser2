package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.browser.BrowserTab
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.SearchEngine
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDBarBevel
import com.example.ui.theme.threeDSurface

@Composable
fun BrowserTopBar(
    activeTab: BrowserTab,
    tabs: List<BrowserTab>,
    searchEngine: SearchEngine,
    isWideLayout: Boolean,
    isBottomToolbar: Boolean,
    singleLineToolbar: Boolean,
    showNavBack: Boolean,
    showNavForward: Boolean,
    showNavHome: Boolean,
    showNavDownload: Boolean,
    adBlockEnabled: Boolean,
    isSiteAllowlisted: Boolean,
    isBookmarked: Boolean,
    activeDownloadCount: Int,
    focusTrigger: Int,
    isOmniboxFocused: Boolean,
    omniboxText: String,
    iconEffect: BrowserIconEffect = BrowserIconEffect.NORMAL,
    onOmniboxFocusChanged: (Boolean) -> Unit,
    onOmniboxTextChanged: (String) -> Unit,
    onSubmitInput: (String) -> Unit,
    onShieldClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onReloadOrStop: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onMoveTab: (tabId: String, targetIndex: Int) -> Unit = { _, _ -> },
    onNewTab: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onOpenMenu: () -> Unit
) {
    val semantic = LocalBrowserColors.current
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    val isFocused = isOmniboxFocused
    val textValue = omniboxText

    LaunchedEffect(focusTrigger) {
        if (focusTrigger > 0) {
            onOmniboxTextChanged(if (activeTab.isHome) "" else activeTab.url)
            focusRequester.requestFocus()
        }
    }

    val progressBar: @Composable () -> Unit = {
        if (activeTab.isLoading) {
            LinearProgressIndicator(
                progress = { (activeTab.progress / 100f).coerceIn(0.05f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        } else {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }

    Surface(
        color = if (activeTab.isIncognito) {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = semantic.surfaceOpacity)
        },
        tonalElevation = 2.dp,
        modifier = Modifier.threeDBarBevel(
            isDark = semantic.isDark,
            highlightTop = !isBottomToolbar
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isBottomToolbar) Modifier.navigationBarsPadding() else Modifier.statusBarsPadding())
        ) {
            if (isBottomToolbar) {
                progressBar()
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy((-14).dp)
            ) {
                TopTabStrip(
                    activeTab = activeTab,
                    tabs = tabs,
                    onSelectTab = onSelectTab,
                    onCloseTab = onCloseTab,
                    onMoveTab = onMoveTab,
                    onNewTab = onNewTab
                )

                val useInlineNav = isWideLayout || singleLineToolbar
                val hideOuterButtonsForTyping = !isWideLayout && isFocused

                // Compact Address / Search Pill Bar Row (with inline Back, Forward, Home, Downloads)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(
                            start = if (isWideLayout) 10.dp else 2.dp,
                            end = if (isWideLayout) 6.dp else 2.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isWideLayout) 2.dp else 0.dp)
                ) {
                    if (useInlineNav && !hideOuterButtonsForTyping) {
                        if (showNavBack) {
                            IconButton(
                                onClick = onBack,
                                enabled = activeTab.canGoBack,
                                modifier = Modifier.testTag("nav_back_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (showNavForward) {
                            IconButton(
                                onClick = onForward,
                                enabled = activeTab.canGoForward,
                                modifier = Modifier.testTag("nav_forward_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = stringResource(R.string.cd_forward),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (showNavHome) {
                            IconButton(
                                onClick = onHome,
                                modifier = Modifier.testTag("nav_home_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Home,
                                    contentDescription = stringResource(R.string.cd_home),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    val shieldActive = adBlockEnabled && !isSiteAllowlisted
                    val showFullPillControls = isWideLayout || isFocused || !useInlineNav
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .threeDSurface(
                                    cornerRadius = 18.dp,
                                    baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.86f),
                                    isPressedOrSelected = isFocused,
                                    extrudeDp = 2.5.dp,
                                    shadowDp = 4.dp
                                )
                        ) {}

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = if (showFullPillControls) 4.dp else 8.dp,
                                    end = if (showFullPillControls) 2.dp else 8.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            // Leading Search Engine / Privacy Shield badge
                            if (showFullPillControls) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(28.dp)
                                        .clickable(onClick = onShieldClick)
                                        .testTag("shield_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    BrowserIconEffectWrapper(
                                        effect = iconEffect,
                                        seed = 11,
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        activeTab.isIncognito -> semantic.privateAccent.copy(alpha = 0.22f)
                                                        !activeTab.isHome && shieldActive -> semantic.shieldGreen.copy(alpha = 0.16f)
                                                        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (activeTab.isHome && !activeTab.isIncognito) {
                                                Text(
                                                    text = searchEngine.label.take(1).uppercase(),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = when {
                                                        activeTab.isIncognito -> Icons.Rounded.VisibilityOff
                                                        activeTab.isSecure && !isFocused -> Icons.Rounded.Shield
                                                        else -> Icons.Rounded.Shield
                                                    },
                                                    contentDescription = stringResource(R.string.cd_shield),
                                                    tint = when {
                                                        activeTab.isIncognito -> semantic.privateAccent
                                                        shieldActive -> semantic.shieldGreen
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Compact status badge inside single-line pill so URL keeps maximum width
                                BrowserIconEffectWrapper(
                                    effect = iconEffect,
                                    seed = 11,
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    activeTab.isIncognito -> semantic.privateAccent.copy(alpha = 0.22f)
                                                    !activeTab.isHome && shieldActive -> semantic.shieldGreen.copy(alpha = 0.16f)
                                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (activeTab.isHome && !activeTab.isIncognito) {
                                            Text(
                                                text = searchEngine.label.take(1).uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (activeTab.isIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Shield,
                                                contentDescription = null,
                                                tint = when {
                                                    activeTab.isIncognito -> semantic.privateAccent
                                                    shieldActive -> semantic.shieldGreen
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (textValue.isEmpty() && (isFocused || activeTab.isHome)) {
                                    Text(
                                        text = stringResource(R.string.omnibox_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = if (isFocused) textValue else if (activeTab.isHome) "" else activeTab.displayHost,
                                    onValueChange = onOmniboxTextChanged,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Go
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onGo = {
                                            val input = textValue.trim()
                                            focusManager.clearFocus()
                                            if (input.isNotEmpty()) onSubmitInput(input)
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                        .onFocusChanged { state ->
                                            if (state.isFocused && !isFocused) {
                                                onOmniboxTextChanged(if (activeTab.isHome) "" else activeTab.url)
                                            }
                                            onOmniboxFocusChanged(state.isFocused)
                                        }
                                        .testTag("omnibox_input")
                                )
                            }

                            if (isFocused && textValue.isNotEmpty()) {
                                IconButton(
                                    onClick = { onOmniboxTextChanged("") },
                                    modifier = Modifier.testTag("omnibox_clear_button")
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_clear_url), modifier = Modifier.size(17.dp))
                                }
                            } else if (showFullPillControls && activeTab.isHome) {
                                IconButton(
                                    onClick = onOpenQrScanner,
                                    modifier = Modifier.testTag("omnibox_qr_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.QrCodeScanner,
                                        contentDescription = "Scan QR code",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            } else if (showFullPillControls) {
                                IconButton(
                                    onClick = onToggleBookmark,
                                    modifier = Modifier.testTag("bookmark_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = stringResource(R.string.cd_bookmark),
                                        tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                IconButton(
                                    onClick = onReloadOrStop,
                                    modifier = Modifier.testTag("reload_stop_button")
                                ) {
                                    Icon(
                                        imageVector = if (activeTab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                        contentDescription = stringResource(if (activeTab.isLoading) R.string.cd_stop else R.string.cd_reload),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (hideOuterButtonsForTyping) {
                        IconButton(
                            onClick = { focusManager.clearFocus() },
                            modifier = Modifier.testTag("omnibox_dismiss_focus_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Done editing address"
                            )
                        }
                    } else {
                        if (useInlineNav && showNavDownload) {
                            DownloadsBadgeButton(
                                activeCount = activeDownloadCount,
                                onClick = onOpenDownloads
                            )
                        }
                        TabsBadgeButton(
                            tabCount = tabs.size,
                            isIncognito = activeTab.isIncognito,
                            onClick = onOpenTabSwitcher
                        )
                        if (!useInlineNav) {
                            IconButton(
                                onClick = onOpenThemeStudio,
                                modifier = Modifier.testTag("top_theme_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = "Customize theme",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        IconButton(onClick = onOpenMenu, modifier = Modifier.testTag("top_menu_button")) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.cd_menu))
                        }
                    }
                }
            }

            val useInlineNav = isWideLayout || singleLineToolbar
            if (!useInlineNav && (showNavBack || showNavForward || showNavHome || showNavDownload)) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showNavBack) {
                        IconButton(
                            onClick = onBack,
                            enabled = activeTab.canGoBack,
                            modifier = Modifier.testTag("nav_back_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    }
                    if (showNavForward) {
                        IconButton(
                            onClick = onForward,
                            enabled = activeTab.canGoForward,
                            modifier = Modifier.testTag("nav_forward_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = stringResource(R.string.cd_forward)
                            )
                        }
                    }
                    if (showNavHome) {
                        IconButton(
                            onClick = onHome,
                            modifier = Modifier.testTag("nav_home_button")
                        ) {
                            Icon(
                                Icons.Rounded.Home,
                                contentDescription = stringResource(R.string.cd_home)
                            )
                        }
                    }
                    if (showNavDownload) {
                        DownloadsBadgeButton(
                            activeCount = activeDownloadCount,
                            onClick = onOpenDownloads
                        )
                    }
                }
            }

            if (!isBottomToolbar) {
                progressBar()
            }
        }
    }
}
