package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.audio.AudioEffectConfig
import com.example.browser.DocumentSearchHelper
import com.example.browser.HtmlConsoleEntry
import com.example.browser.HtmlConsoleLevel
import com.example.browser.HtmlPreviewState
import com.example.browser.HtmlPreviewUtils
import com.example.browser.HtmlPreviewViewMode
import kotlinx.coroutines.delay

@Composable
fun HtmlPreviewScreen(
    state: HtmlPreviewState,
    audioEffectConfig: AudioEffectConfig = AudioEffectConfig(enabled = true),
    onCodeChanged: (String) -> Unit,
    onOpenHtmlUri: (Uri) -> Unit,
    onOpenInBrowserTab: (String) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var viewMode by remember { mutableStateOf(HtmlPreviewViewMode.SPLIT) }
    var desktopViewport by remember { mutableStateOf(false) }
    var jsEnabled by remember { mutableStateOf(true) }
    var showConsole by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var previewTitle by remember { mutableStateOf("") }
    val consoleLogs = remember { mutableStateListOf<HtmlConsoleEntry>() }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var findCounts by remember { mutableStateOf(0 to 0) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    BackHandler(enabled = searchVisible) {
        searchVisible = false
        searchQuery = ""
        activeWebView?.clearMatches()
        findCounts = 0 to 0
    }

    var debouncedHtml by remember { mutableStateOf(state.html) }
    LaunchedEffect(state.html) {
        if (state.html != debouncedHtml) {
            delay(220L)
            debouncedHtml = state.html
        }
    }

    LaunchedEffect(activeWebView, searchVisible, searchQuery, debouncedHtml, viewMode) {
        val wv = activeWebView ?: return@LaunchedEffect
        val q = searchQuery.trim()
        if (searchVisible && q.isNotEmpty() && viewMode != HtmlPreviewViewMode.CODE) {
            wv.findAllAsync(q)
        } else {
            wv.clearMatches()
            findCounts = 0 to 0
        }
    }

    val openHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onOpenHtmlUri(uri)
        }
    }

    val saveHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(state.html.toByteArray(Charsets.UTF_8))
                } ?: error("Cannot write file")
            }.onSuccess {
                onMessage("Saved HTML file")
            }.onFailure { err ->
                onMessage("Save failed: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    val lineCount = remember(state.html) {
        if (state.html.isEmpty()) 0 else state.html.count { it == '\n' } + 1
    }
    val errorCount = consoleLogs.count { it.level == HtmlConsoleLevel.ERROR }
    val codeMatches = remember(state.html, searchQuery) {
        DocumentSearchHelper.countOccurrences(state.html, searchQuery.trim())
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            HtmlPreviewTopBar(
                title = previewTitle.takeIf { it.isNotBlank() } ?: state.title,
                lineCount = lineCount,
                charCount = state.html.length,
                sourceUrl = state.baseUrl,
                showMoreMenu = showMoreMenu,
                onShowMoreMenuChange = { showMoreMenu = it },
                onBack = onBack,
                onOpenFile = { openHtmlLauncher.launch(HtmlPreviewUtils.HTML_PICKER_MIMES) },
                onSaveFile = {
                    val suggested = state.title
                        .substringBeforeLast('.')
                        .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        .ifBlank { "preview" } + ".html"
                    saveHtmlLauncher.launch(suggested)
                },
                onCopyHtml = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("HTML", state.html))
                    onMessage("Copied HTML (${state.html.length} chars)")
                },
                onPasteHtml = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clipText = cb.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (clipText.isBlank()) {
                        onMessage("Clipboard is empty")
                    } else {
                        onCodeChanged(clipText)
                        debouncedHtml = clipText
                        onMessage("Pasted ${clipText.length} chars")
                    }
                },
                onResetTemplate = {
                    onCodeChanged(HtmlPreviewUtils.DEFAULT_TEMPLATE)
                    debouncedHtml = HtmlPreviewUtils.DEFAULT_TEMPLATE
                    consoleLogs.clear()
                    reloadTick++
                },
                onClearEditor = {
                    onCodeChanged("")
                    debouncedHtml = ""
                    consoleLogs.clear()
                },
                onOpenSourceUrl = onOpenInBrowserTab
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            HtmlPreviewModeAndChipsBar(
                viewMode = viewMode,
                desktopViewport = desktopViewport,
                jsEnabled = jsEnabled,
                showConsole = showConsole,
                consoleCount = consoleLogs.size,
                errorCount = errorCount,
                searchVisible = searchVisible,
                onSelectViewMode = { viewMode = it },
                onToggleViewport = { desktopViewport = !desktopViewport },
                onToggleJs = { jsEnabled = !jsEnabled },
                onToggleConsole = { showConsole = !showConsole },
                onToggleSearch = {
                    if (searchVisible) {
                        searchVisible = false
                        searchQuery = ""
                        activeWebView?.clearMatches()
                        findCounts = 0 to 0
                    } else {
                        searchVisible = true
                    }
                },
                onRefresh = {
                    debouncedHtml = state.html
                    reloadTick++
                }
            )

            HtmlPreviewSearchBar(
                visible = searchVisible,
                searchQuery = searchQuery,
                viewMode = viewMode,
                findCounts = findCounts,
                codeMatches = codeMatches,
                onQueryChange = { searchQuery = it },
                onPrevMatch = { activeWebView?.findNext(false) },
                onNextMatch = { activeWebView?.findNext(true) },
                onClose = {
                    searchVisible = false
                    searchQuery = ""
                    activeWebView?.clearMatches()
                    findCounts = 0 to 0
                }
            )

            // Main Split / Preview / Code Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWide = maxWidth >= 700.dp

                when (viewMode) {
                    HtmlPreviewViewMode.PREVIEW -> {
                        HtmlWebViewPane(
                            html = debouncedHtml,
                            baseUrl = state.baseUrl,
                            desktopViewport = desktopViewport,
                            jsEnabled = jsEnabled,
                            reloadTick = reloadTick,
                            audioEffectConfig = audioEffectConfig,
                            onTitleChanged = { previewTitle = it },
                            onConsoleEntry = { entry ->
                                if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                                consoleLogs.add(entry)
                            },
                            onReloadStarted = { consoleLogs.clear() },
                            onOpenExternalLink = onOpenInBrowserTab,
                            onFindMatchesUpdated = { active, total -> findCounts = active to total },
                            onWebViewAvailable = { activeWebView = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    HtmlPreviewViewMode.CODE -> {
                        HtmlCodeEditorPane(
                            code = state.html,
                            onCodeChanged = onCodeChanged,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    HtmlPreviewViewMode.SPLIT -> {
                        if (isWide) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                HtmlCodeEditorPane(
                                    code = state.html,
                                    onCodeChanged = onCodeChanged,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                HtmlWebViewPane(
                                    html = debouncedHtml,
                                    baseUrl = state.baseUrl,
                                    desktopViewport = desktopViewport,
                                    jsEnabled = jsEnabled,
                                    reloadTick = reloadTick,
                                    audioEffectConfig = audioEffectConfig,
                                    onTitleChanged = { previewTitle = it },
                                    onConsoleEntry = { entry ->
                                        if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                                        consoleLogs.add(entry)
                                    },
                                    onReloadStarted = { consoleLogs.clear() },
                                    onOpenExternalLink = onOpenInBrowserTab,
                                    onFindMatchesUpdated = { active, total -> findCounts = active to total },
                                    onWebViewAvailable = { activeWebView = it },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                HtmlWebViewPane(
                                    html = debouncedHtml,
                                    baseUrl = state.baseUrl,
                                    desktopViewport = desktopViewport,
                                    jsEnabled = jsEnabled,
                                    reloadTick = reloadTick,
                                    audioEffectConfig = audioEffectConfig,
                                    onTitleChanged = { previewTitle = it },
                                    onConsoleEntry = { entry ->
                                        if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                                        consoleLogs.add(entry)
                                    },
                                    onReloadStarted = { consoleLogs.clear() },
                                    onOpenExternalLink = onOpenInBrowserTab,
                                    onFindMatchesUpdated = { active, total -> findCounts = active to total },
                                    onWebViewAvailable = { activeWebView = it },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                )
                                HorizontalDivider(
                                    thickness = 2.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                )
                                HtmlCodeEditorPane(
                                    code = state.html,
                                    onCodeChanged = onCodeChanged,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            HtmlConsolePanel(
                visible = showConsole,
                consoleLogs = consoleLogs,
                onClearLogs = { consoleLogs.clear() }
            )
        }
    }
}
