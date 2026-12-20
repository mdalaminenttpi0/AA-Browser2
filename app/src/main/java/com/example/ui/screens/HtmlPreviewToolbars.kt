package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Javascript
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.browser.HtmlPreviewViewMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HtmlPreviewTopBar(
    title: String,
    lineCount: Int,
    charCount: Int,
    sourceUrl: String?,
    showMoreMenu: Boolean,
    onShowMoreMenuChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenFile: () -> Unit,
    onSaveFile: () -> Unit,
    onCopyHtml: () -> Unit,
    onPasteHtml: () -> Unit,
    onResetTemplate: () -> Unit,
    onClearEditor: () -> Unit,
    onOpenSourceUrl: (String) -> Unit
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("html_preview_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
        },
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$lineCount lines • $charCount chars",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        actions = {
            IconButton(
                onClick = onOpenFile,
                modifier = Modifier.testTag("html_preview_open_file_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = "Open HTML file"
                )
            }
            IconButton(
                onClick = onSaveFile,
                modifier = Modifier.testTag("html_preview_save_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SaveAlt,
                    contentDescription = "Save HTML file"
                )
            }
            IconButton(
                onClick = onCopyHtml,
                modifier = Modifier.testTag("html_preview_copy_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy HTML"
                )
            }
            Box {
                IconButton(
                    onClick = { onShowMoreMenuChange(true) },
                    modifier = Modifier.testTag("html_preview_more_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More HTML tools"
                    )
                }
                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { onShowMoreMenuChange(false) }
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null) },
                        text = { Text("Paste HTML from clipboard") },
                        onClick = {
                            onShowMoreMenuChange(false)
                            onPasteHtml()
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                        text = { Text("Reset starter template") },
                        onClick = {
                            onShowMoreMenuChange(false)
                            onResetTemplate()
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.ClearAll, contentDescription = null) },
                        text = { Text("Clear editor") },
                        onClick = {
                            onShowMoreMenuChange(false)
                            onClearEditor()
                        }
                    )
                    val extUrl = sourceUrl?.takeIf {
                        it.startsWith("http://", true) || it.startsWith("https://", true)
                    }
                    if (extUrl != null) {
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                            },
                            text = { Text("Open source URL in tab") },
                            onClick = {
                                onShowMoreMenuChange(false)
                                onOpenSourceUrl(extUrl)
                            }
                        )
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HtmlPreviewModeAndChipsBar(
    viewMode: HtmlPreviewViewMode,
    desktopViewport: Boolean,
    jsEnabled: Boolean,
    showConsole: Boolean,
    consoleCount: Int,
    errorCount: Int,
    searchVisible: Boolean,
    onSelectViewMode: (HtmlPreviewViewMode) -> Unit,
    onToggleViewport: () -> Unit,
    onToggleJs: () -> Unit,
    onToggleConsole: () -> Unit,
    onToggleSearch: () -> Unit,
    onRefresh: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("html_preview_mode_selector")
            ) {
                HtmlPreviewViewMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = viewMode == mode,
                        onClick = { onSelectViewMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = HtmlPreviewViewMode.entries.size
                        ),
                        icon = {
                            SegmentedButtonDefaults.Icon(active = viewMode == mode) {
                                Icon(
                                    imageVector = when (mode) {
                                        HtmlPreviewViewMode.SPLIT -> Icons.Rounded.VerticalSplit
                                        HtmlPreviewViewMode.PREVIEW -> Icons.Rounded.Visibility
                                        HtmlPreviewViewMode.CODE -> Icons.Rounded.Code
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    ) {
                        Text(mode.label, maxLines = 1)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = desktopViewport,
                    onClick = onToggleViewport,
                    modifier = Modifier.testTag("html_preview_viewport_chip"),
                    label = { Text(if (desktopViewport) "Desktop" else "Mobile") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (desktopViewport) Icons.Rounded.DesktopWindows else Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = jsEnabled,
                    onClick = onToggleJs,
                    modifier = Modifier.testTag("html_preview_js_chip"),
                    label = { Text(if (jsEnabled) "JS On" else "JS Off") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Javascript,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                FilterChip(
                    selected = showConsole,
                    onClick = onToggleConsole,
                    modifier = Modifier.testTag("html_preview_console_chip"),
                    label = {
                        val badge = if (consoleCount == 0) "" else " ($consoleCount)"
                        Text(
                            text = "Console$badge",
                            color = if (errorCount > 0 && !showConsole) MaterialTheme.colorScheme.error else Color.Unspecified
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = searchVisible,
                    onClick = onToggleSearch,
                    modifier = Modifier.testTag("html_preview_search_button"),
                    label = { Text("Search") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = false,
                    onClick = onRefresh,
                    modifier = Modifier.testTag("html_preview_reload_chip"),
                    label = { Text("Refresh") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun HtmlPreviewSearchBar(
    visible: Boolean,
    searchQuery: String,
    viewMode: HtmlPreviewViewMode,
    findCounts: Pair<Int, Int>,
    codeMatches: Int,
    onQueryChange: (String) -> Unit,
    onPrevMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onClose: () -> Unit
) {
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        placeholder = { Text("Search in HTML preview...") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else null,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (viewMode != HtmlPreviewViewMode.CODE && findCounts.second > 0) {
                                    onNextMatch()
                                }
                            }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(searchFocusRequester)
                            .testTag("html_preview_search_input")
                    )
                    if (viewMode != HtmlPreviewViewMode.CODE) {
                        IconButton(
                            onClick = onPrevMatch,
                            enabled = findCounts.second > 0
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                        }
                        IconButton(
                            onClick = onNextMatch,
                            enabled = findCounts.second > 0
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close search")
                    }
                }
                if (searchQuery.isNotBlank()) {
                    val status = if (viewMode == HtmlPreviewViewMode.CODE) {
                        "$codeMatches matches in source"
                    } else if (findCounts.second > 0) {
                        "Preview match ${findCounts.first + 1} / ${findCounts.second} • $codeMatches in source"
                    } else {
                        "0 matches in preview • $codeMatches in source"
                    }
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
