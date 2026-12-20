package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.R
import com.example.browser.PageSourceData
import com.example.browser.ReaderArticle
import com.example.data.prefs.TextStyleOption
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.fontFamiliesForOption
import java.io.File

private enum class ReaderPalette(val label: String, val bg: Color, val fg: Color) {
    LIGHT("Paper", Color(0xFFFAFAFA), Color(0xFF111827)),
    SEPIA("Sepia", Color(0xFFF4ECD8), Color(0xFF3E2F1C)),
    DARK("Night", Color(0xFF0F172A), Color(0xFFE2E8F0))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderModeScreen(
    article: ReaderArticle,
    textStyleOption: TextStyleOption = TextStyleOption.MODERN_SANS,
    onReadAloud: (String, String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var fontSizeSp by remember { mutableIntStateOf(17) }
    var palette by remember { mutableStateOf(ReaderPalette.SEPIA) }
    val (displayFamily, bodyFamily, _) = remember(textStyleOption) {
        fontFamiliesForOption(textStyleOption)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = palette.bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.bg),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = palette.fg
                        )
                    }
                },
                title = {
                    Text(
                        text = "Reader Mode",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.fg
                    )
                },
                actions = {
                    IconButton(onClick = { fontSizeSp = (fontSizeSp - 2).coerceAtLeast(13) }) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease font", tint = palette.fg)
                    }
                    Text(
                        text = "${fontSizeSp}sp",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.fg
                    )
                    IconButton(onClick = { fontSizeSp = (fontSizeSp + 2).coerceAtMost(28) }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase font", tint = palette.fg)
                    }
                    IconButton(
                        onClick = {
                            onReadAloud(article.title, article.paragraphs.joinToString("\n\n"))
                        }
                    ) {
                        Icon(
                            Icons.Rounded.RecordVoiceOver,
                            contentDescription = "Read aloud",
                            tint = palette.fg
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReaderPalette.entries.forEach { p ->
                            FilterChip(
                                selected = palette == p,
                                onClick = { palette = p },
                                label = { Text(p.label) }
                            )
                        }
                    }
                }
                item {
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = displayFamily),
                        fontWeight = FontWeight.Bold,
                        color = palette.fg
                    )
                    if (article.byline.isNotBlank()) {
                        Text(
                            text = article.byline,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFamily),
                            color = palette.fg.copy(alpha = 0.72f),
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 12.dp),
                        color = palette.fg.copy(alpha = 0.16f)
                    )
                }
                items(article.paragraphs) { para ->
                    SelectionContainer {
                        Text(
                            text = para,
                            fontFamily = bodyFamily,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.55f).sp,
                            color = palette.fg
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageSourceScreen(
    sourceData: PageSourceData,
    onPreviewHtml: (PageSourceData) -> Unit = {},
    onMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var searchFilter by remember { mutableStateOf("") }

    val displayedHtml = remember(sourceData.html, searchFilter) {
        if (searchFilter.isBlank()) {
            sourceData.html
        } else {
            sourceData.html.lines()
                .filter { it.contains(searchFilter, ignoreCase = true) }
                .joinToString("\n")
                .ifBlank { "// No lines matched \"$searchFilter\"" }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Page Source",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = sourceData.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onPreviewHtml(sourceData) }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = "Preview HTML"
                        )
                    }
                    IconButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("HTML Source", sourceData.html))
                            onMessage("Copied HTML source (${sourceData.html.length} chars)")
                        }
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy source")
                    }
                    IconButton(
                        onClick = {
                            openSourceWithExternalApp(context, sourceData, onMessage)
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "View page source with external app"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            OutlinedTextField(
                value = searchFilter,
                onValueChange = { searchFilter = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text("Filter HTML lines (e.g. script, meta, href)...") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                SelectionContainer {
                    Text(
                        text = displayedHtml.take(150_000),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(14.dp)
                    )
                }
            }
        }
    }
}

fun openSourceWithExternalApp(
    context: Context,
    sourceData: PageSourceData,
    onMessage: (String) -> Unit
) {
    runCatching {
        val dir = File(context.cacheDir, "shared_source").apply { mkdirs() }
        val file = File(dir, "page_source.html")
        file.writeText(sourceData.html)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "text/plain")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "View page source with"))
    }.onFailure {
        val fallback = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Source: ${sourceData.title}")
            putExtra(Intent.EXTRA_TEXT, sourceData.html.take(90_000))
        }
        runCatching {
            context.startActivity(Intent.createChooser(fallback, "View page source with"))
        }.onFailure {
            onMessage("No external text viewer available")
        }
    }
}
